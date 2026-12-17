package com.example.webrtc

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WifiManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "WifiDirectManager"
private const val P2P_SOCKET_PORT = 8988
private const val FRAME_JSON: Byte = 0
private const val FRAME_BINARY: Byte = 1

@SuppressLint("MissingPermission")
class WifiDirectManager(
    private val context: Context,
    private val state: MutableStateFlow<ConnectionUiState>,
    private val events: MutableSharedFlow<PeerUiEvent>,
    private val protocol: ChatProtocolHandler
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wifiP2pManager: WifiP2pManager? =
        context.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private var channel: WifiP2pManager.Channel? = null
    private var receiverRegistered = AtomicBoolean(false)

    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var outStream: DataOutputStream? = null
    private val writeLock = Any()
    private var socketJob: Job? = null
    private var activeSession = false

    val is5GhzSupportedByDevice: Boolean
        get() = wifiManager?.is5GHzBandSupported ?: false

    private val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val p2pState = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    if (p2pState != WifiP2pManager.WIFI_P2P_STATE_ENABLED && activeSession) {
                        state.update {
                            it.copy(
                                phase = ConnectionPhase.ERROR,
                                errorMessage = "الواي فاي مغلق. يرجى تفعيل الواي فاي لاستخدام Wi-Fi Direct 5GHz"
                            )
                        }
                    }
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    val mgr = wifiP2pManager ?: return
                    val ch = channel ?: return
                    runCatching {
                        mgr.requestPeers(ch) { peerList ->
                            val mapped = peerList.deviceList.map { dev ->
                                WifiDirectPeerItem(
                                    deviceName = dev.deviceName.ifBlank { dev.deviceAddress },
                                    deviceAddress = dev.deviceAddress,
                                    statusLabelAr = statusToArabic(dev.status)
                                )
                            }
                            state.update { it.copy(discoveredPeers = mapped) }
                        }
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val mgr = wifiP2pManager ?: return
                    val ch = channel ?: return
                    @Suppress("DEPRECATION")
                    val networkInfo = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                    if (networkInfo?.isConnected == true) {
                        mgr.requestConnectionInfo(ch) { info ->
                            handleConnectionInfo(info)
                        }
                        mgr.requestGroupInfo(ch) { group ->
                            updateGroupMetadata(group)
                        }
                    } else if (state.value.phase == ConnectionPhase.CONNECTED &&
                        state.value.transportMode == TransportMode.WIFI_DIRECT_5GHZ
                    ) {
                        handleSocketDisconnected("انقطع اتصال Wi-Fi Direct")
                    }
                }
            }
        }
    }

    private fun ensureInitialized(): Boolean {
        val mgr = wifiP2pManager ?: run {
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "هذا الجهاز لا يدعم تقنية Wi-Fi Direct"
                )
            }
            return false
        }
        if (channel == null) {
            channel = mgr.initialize(context.applicationContext, Looper.getMainLooper()) {
                Log.w(TAG, "Wi-Fi P2P channel disconnected")
            }
        }
        if (receiverRegistered.compareAndSet(false, true)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.applicationContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.applicationContext.registerReceiver(receiver, intentFilter)
            }
        }
        return true
    }

    fun startAsHost5Ghz() {
        if (!ensureInitialized()) return
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return

        closeSocketsOnly()
        activeSession = true
        state.update {
            ConnectionUiState(
                transportMode = TransportMode.WIFI_DIRECT_5GHZ,
                phase = ConnectionPhase.HOST_WAIT_SIGNALING,
                isHost = true,
                wifiBandLabel = if (is5GhzSupportedByDevice) "5 GHz" else "تلقائي (5GHz غير مدعوم)"
            )
        }

        // Remove any lingering P2P group before creating a fresh 5GHz group
        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                create5GhzGroup(mgr, ch)
            }

            override fun onFailure(reason: Int) {
                create5GhzGroup(mgr, ch)
            }
        })
    }

    private fun create5GhzGroup(mgr: WifiP2pManager, ch: WifiP2pManager.Channel) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val config5Ghz = WifiP2pConfig.Builder()
                .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_5GHZ)
                .build()
            mgr.createGroup(ch, config5Ghz, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onGroupCreated(mgr, ch, bandFallback = false)
                }

                override fun onFailure(reason: Int) {
                    Log.w(TAG, "5GHz createGroup failed ($reason), falling back to auto band")
                    val autoConfig = WifiP2pConfig.Builder()
                        .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_AUTO)
                        .build()
                    mgr.createGroup(ch, autoConfig, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() {
                            onGroupCreated(mgr, ch, bandFallback = true)
                        }

                        override fun onFailure(fallbackReason: Int) {
                            state.update {
                                it.copy(
                                    phase = ConnectionPhase.ERROR,
                                    errorMessage = p2pErrorToArabic("تعذر إنشاء نقطة اتصال Wi-Fi Direct", fallbackReason)
                                )
                            }
                        }
                    })
                }
            })
        } else {
            mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onGroupCreated(mgr, ch, bandFallback = true)
                }

                override fun onFailure(reason: Int) {
                    state.update {
                        it.copy(
                            phase = ConnectionPhase.ERROR,
                            errorMessage = p2pErrorToArabic("تعذر إنشاء نقطة اتصال Wi-Fi Direct", reason)
                        )
                    }
                }
            })
        }
    }

    private fun onGroupCreated(mgr: WifiP2pManager, ch: WifiP2pManager.Channel, bandFallback: Boolean) {
        state.update {
            it.copy(
                phase = ConnectionPhase.HOST_WAITING_FOR_GUEST,
                wifiBandLabel = if (bandFallback) "تلقائي (2.4/5 GHz)" else "5 GHz",
                errorMessage = null
            )
        }
        startServerSocket()
        scope.launch {
            repeat(5) {
                delay(450L)
                if (!activeSession) return@launch
                mgr.requestGroupInfo(ch) { group ->
                    updateGroupMetadata(group)
                }
            }
        }
        // Also make device discoverable for peer-list connections
        runCatching { mgr.discoverPeers(ch, null) }
    }

    private fun updateGroupMetadata(group: WifiP2pGroup?) {
        if (group == null) return
        val ssid = group.networkName.orEmpty()
        val pass = group.passphrase.orEmpty()
        val freq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) group.frequency else 0
        val bandText = when {
            freq >= 5000 -> "5 GHz ($freq MHz)"
            freq in 2400..2500 -> "2.4 GHz ($freq MHz)"
            else -> state.value.wifiBandLabel
        }
        val qrJson = JSONObject().apply {
            put("t", "wfd")
            put("ssid", ssid)
            put("pass", pass)
            put("port", P2P_SOCKET_PORT)
        }.toString()

        state.update {
            it.copy(
                wifiGroupSsid = ssid,
                wifiGroupPassphrase = pass,
                wifiBandLabel = bandText,
                roomCode = ssid.ifBlank { it.roomCode },
                qrPayload = if (ssid.isNotBlank() && pass.isNotBlank()) qrJson else it.qrPayload
            )
        }
    }

    fun startPeerDiscovery() {
        if (!ensureInitialized()) return
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        activeSession = true
        state.update {
            it.copy(
                transportMode = TransportMode.WIFI_DIRECT_5GHZ,
                isDiscoveringPeers = true,
                errorMessage = null
            )
        }
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                state.update { it.copy(isDiscoveringPeers = true) }
            }

            override fun onFailure(reason: Int) {
                state.update {
                    it.copy(
                        isDiscoveringPeers = false,
                        errorMessage = p2pErrorToArabic("تعذر البحث عن الأجهزة القريبة", reason)
                    )
                }
            }
        })
    }

    fun connectToPeer(deviceAddress: String) {
        if (!ensureInitialized()) return
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        activeSession = true
        state.update {
            it.copy(
                transportMode = TransportMode.WIFI_DIRECT_5GHZ,
                phase = ConnectionPhase.GUEST_CONNECTING,
                isHost = false,
                errorMessage = null
            )
        }
        val config = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0
        }
        mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "Peer connect initiated to $deviceAddress")
            }

            override fun onFailure(reason: Int) {
                state.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        errorMessage = p2pErrorToArabic("فشل الاتصال بالجهاز المحدد", reason)
                    )
                }
            }
        })
    }

    fun connectWithQrPayload(rawQr: String): Boolean {
        val json = runCatching { JSONObject(rawQr) }.getOrNull() ?: return false
        if (json.optString("t") != "wfd") return false
        val ssid = json.optString("ssid")
        val pass = json.optString("pass")
        if (ssid.isBlank() || pass.isBlank()) return false

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "يتطلب الانضمام السريع بالـQR نظام أندرويد 10 فأعلى، اختر الجهاز من قائمة الأجهزة القريبة"
                )
            }
            return true
        }
        if (!ensureInitialized()) return true
        val mgr = wifiP2pManager ?: return true
        val ch = channel ?: return true

        activeSession = true
        state.update {
            it.copy(
                transportMode = TransportMode.WIFI_DIRECT_5GHZ,
                phase = ConnectionPhase.GUEST_CONNECTING,
                isHost = false,
                roomCode = ssid,
                errorMessage = null
            )
        }

        val config = WifiP2pConfig.Builder()
            .setNetworkName(ssid)
            .setPassphrase(pass)
            .build()

        mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "Direct QR join initiated for $ssid")
            }

            override fun onFailure(reason: Int) {
                state.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        errorMessage = p2pErrorToArabic("تعذر الانضمام لمجموعة 5GHz عبر QR", reason)
                    )
                }
            }
        })
        return true
    }

    private fun handleConnectionInfo(info: WifiP2pInfo?) {
        if (info == null || !info.groupFormed) return
        val hostAddr = info.groupOwnerAddress?.hostAddress ?: return
        Log.d(TAG, "Group formed! isGroupOwner=${info.isGroupOwner}, GO=$hostAddr")
        if (info.isGroupOwner) {
            if (serverSocket == null || serverSocket?.isClosed == true) {
                startServerSocket()
            }
        } else {
            connectClientSocket(hostAddr)
        }
    }

    private fun startServerSocket() {
        socketJob?.cancel()
        socketJob = scope.launch {
            runCatching {
                serverSocket?.close()
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(P2P_SOCKET_PORT))
                }
                serverSocket = ss
                Log.d(TAG, "Wi-Fi Direct 5GHz ServerSocket listening on $P2P_SOCKET_PORT")
                val socket = ss.accept()
                configureAndAttachSocket(socket)
            }.onFailure { e ->
                if (activeSession) {
                    Log.e(TAG, "ServerSocket error", e)
                }
            }
        }
    }

    private fun connectClientSocket(hostAddress: String) {
        socketJob?.cancel()
        socketJob = scope.launch {
            var connectedSocket: Socket? = null
            for (attempt in 1..6) {
                if (!isActive || !activeSession) return@launch
                val attemptRes = runCatching {
                    Socket().apply {
                        tcpNoDelay = true
                        sendBufferSize = 262_144
                        receiveBufferSize = 262_144
                        connect(InetSocketAddress(hostAddress, P2P_SOCKET_PORT), 5000)
                    }
                }
                if (attemptRes.isSuccess) {
                    connectedSocket = attemptRes.getOrNull()
                    break
                }
                delay(500L)
            }
            if (connectedSocket != null) {
                configureAndAttachSocket(connectedSocket)
            } else if (activeSession) {
                handleSocketDisconnected("تعذر فتح قناة النقل عبر Wi-Fi Direct")
            }
        }
    }

    private fun configureAndAttachSocket(socket: Socket) {
        runCatching {
            socket.tcpNoDelay = true
            socket.sendBufferSize = 262_144
            socket.receiveBufferSize = 262_144
            clientSocket = socket
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 65_536))
            outStream = output
            val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 65_536))

            protocol.attachSender(object : PacketSender {
                override fun isReady(): Boolean = clientSocket?.isConnected == true && clientSocket?.isClosed == false

                override fun sendTextControl(jsonString: String): Boolean =
                    writeFrame(FRAME_JSON, jsonString.toByteArray(Charsets.UTF_8))

                override fun sendBinaryChunk(bytes: ByteArray): Boolean =
                    writeFrame(FRAME_BINARY, bytes)
            })

            val wasConnected = state.value.phase == ConnectionPhase.CONNECTED
            state.update {
                it.copy(
                    transportMode = TransportMode.WIFI_DIRECT_5GHZ,
                    phase = ConnectionPhase.CONNECTED,
                    errorMessage = null
                )
            }
            protocol.sendHello()
            if (!wasConnected) {
                events.tryEmit(PeerUiEvent.NavigateToChat)
            }

            // Read loop
            while (socket.isConnected && !socket.isClosed && activeSession) {
                val frameType = input.readByte()
                val length = input.readInt()
                if (length <= 0 || length > 1_048_576) break
                val payload = ByteArray(length)
                input.readFully(payload)
                if (frameType == FRAME_JSON) {
                    protocol.handleControlMessage(String(payload, Charsets.UTF_8)) { reason ->
                        handleSocketDisconnected(reason)
                    }
                } else if (frameType == FRAME_BINARY) {
                    protocol.handleBinaryChunk(payload)
                }
            }
        }.onFailure { e ->
            if (activeSession && state.value.phase == ConnectionPhase.CONNECTED) {
                Log.e(TAG, "Socket read loop ended", e)
                handleSocketDisconnected("انقطع اتصال Wi-Fi Direct 5GHz")
            }
        }
    }

    private fun writeFrame(type: Byte, payload: ByteArray): Boolean {
        val out = outStream ?: return false
        return runCatching {
            synchronized(writeLock) {
                out.writeByte(type.toInt())
                out.writeInt(payload.size)
                out.write(payload)
                out.flush()
            }
            true
        }.getOrDefault(false)
    }

    private fun handleSocketDisconnected(reason: String) {
        closeSocketsOnly()
        state.update {
            it.copy(
                phase = ConnectionPhase.DISCONNECTED,
                peerIsTyping = false,
                errorMessage = reason
            )
        }
    }

    private fun closeSocketsOnly() {
        socketJob?.cancel()
        socketJob = null
        runCatching { outStream?.close() }
        outStream = null
        runCatching { clientSocket?.close() }
        clientSocket = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    fun disconnect() {
        activeSession = false
        closeSocketsOnly()
        val mgr = wifiP2pManager
        val ch = channel
        if (mgr != null && ch != null) {
            runCatching { mgr.stopPeerDiscovery(ch, null) }
            runCatching { mgr.cancelConnect(ch, null) }
            runCatching { mgr.removeGroup(ch, null) }
        }
        if (receiverRegistered.compareAndSet(true, false)) {
            runCatching { context.applicationContext.unregisterReceiver(receiver) }
        }
    }

    private fun statusToArabic(status: Int): String = when (status) {
        WifiP2pDevice.AVAILABLE -> "متاح"
        WifiP2pDevice.INVITED -> "تمت الدعوة"
        WifiP2pDevice.CONNECTED -> "متصل"
        WifiP2pDevice.FAILED -> "فشل"
        else -> "غير متاح"
    }

    private fun p2pErrorToArabic(prefix: String, reason: Int): String {
        val detail = when (reason) {
            WifiP2pManager.P2P_UNSUPPORTED -> "الجهاز لا يدعم Wi-Fi Direct"
            WifiP2pManager.BUSY -> "الشريحة مشغولة حالياً، أعد المحاولة"
            else -> "تأكد من تفعيل الواي فاي والموقع"
        }
        return "$prefix ($detail)"
    }
}
