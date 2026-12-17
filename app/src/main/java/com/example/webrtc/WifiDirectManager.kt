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
        runCatching {
            context.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
        }.getOrNull()
    private val wifiManager: WifiManager? =
        runCatching {
            context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        }.getOrNull()

    private var channel: WifiP2pManager.Channel? = null
    private val receiverRegistered = AtomicBoolean(false)

    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var outStream: DataOutputStream? = null
    private val writeLock = Any()
    private var socketJob: Job? = null
    @Volatile
    private var activeSession = false

    val is5GhzSupportedByDevice: Boolean
        get() = runCatching { wifiManager?.is5GHzBandSupported ?: false }.getOrDefault(false)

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
                    try {
                        mgr.requestPeers(ch) { peerList ->
                            val mapped = peerList?.deviceList?.map { dev ->
                                WifiDirectPeerItem(
                                    deviceName = dev.deviceName.ifBlank { dev.deviceAddress },
                                    deviceAddress = dev.deviceAddress,
                                    statusLabelAr = statusToArabic(dev.status)
                                )
                            }.orEmpty()
                            state.update { it.copy(discoveredPeers = mapped) }
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "requestPeers failed safely", t)
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val mgr = wifiP2pManager ?: return
                    val ch = channel ?: return
                    @Suppress("DEPRECATION")
                    val networkInfo = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java)
                        } else {
                            intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                        }
                    }.getOrNull()

                    if (networkInfo?.isConnected == true) {
                        try {
                            mgr.requestConnectionInfo(ch) { info ->
                                handleConnectionInfo(info)
                            }
                            mgr.requestGroupInfo(ch) { group ->
                                updateGroupMetadata(group)
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "requestConnectionInfo/GroupInfo failed safely", t)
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
            channel = runCatching {
                mgr.initialize(context.applicationContext, Looper.getMainLooper()) {
                    Log.w(TAG, "Wi-Fi P2P channel disconnected")
                    channel = null
                }
            }.onFailure { e ->
                Log.e(TAG, "WifiP2pManager.initialize failed", e)
            }.getOrNull()
        }
        if (channel == null) {
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "تعذر تهيئة خدمة Wi-Fi Direct على هذا الجهاز"
                )
            }
            return false
        }
        if (receiverRegistered.compareAndSet(false, true)) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.applicationContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    context.applicationContext.registerReceiver(receiver, intentFilter)
                }
            }.onFailure { e ->
                receiverRegistered.set(false)
                Log.e(TAG, "registerReceiver failed", e)
            }
        }
        return true
    }

    fun startAsHost5Ghz() {
        if (!ensureInitialized()) return
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return

        val wifiEnabled = runCatching { wifiManager?.isWifiEnabled ?: true }.getOrDefault(true)
        if (!wifiEnabled) {
            state.update {
                ConnectionUiState(
                    transportMode = TransportMode.WIFI_DIRECT_5GHZ,
                    phase = ConnectionPhase.ERROR,
                    isHost = true,
                    errorMessage = "الواي فاي مغلق! يرجى تشغيل الواي فاي أولاً ثم الضغط على إعادة المحاولة"
                )
            }
            return
        }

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

        // Safely clear any lingering P2P group before creating a fresh 5GHz group
        try {
            mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    if (activeSession) create5GhzGroup(mgr, ch)
                }

                override fun onFailure(reason: Int) {
                    if (activeSession) create5GhzGroup(mgr, ch)
                }
            })
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException on removeGroup", se)
            emitHostPermissionOrStateError(
                "يرجى منح صلاحية الأجهزة القريبة والموقع وتفعيل الواي فاي للمتابعة"
            )
        } catch (t: Throwable) {
            Log.w(TAG, "removeGroup threw, continuing to create5GhzGroup", t)
            if (activeSession) create5GhzGroup(mgr, ch)
        }
    }

    private fun create5GhzGroup(mgr: WifiP2pManager, ch: WifiP2pManager.Channel) {
        if (!activeSession) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val (ssid, pass) = generateDirectCredentials()
            val config5Ghz = runCatching {
                WifiP2pConfig.Builder()
                    .setNetworkName(ssid)
                    .setPassphrase(pass)
                    .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_5GHZ)
                    .build()
            }.onFailure { e ->
                Log.w(TAG, "WifiP2pConfig 5GHz Builder failed", e)
            }.getOrNull()

            if (config5Ghz != null) {
                try {
                    mgr.createGroup(ch, config5Ghz, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() {
                            if (activeSession) {
                                onGroupCreated(mgr, ch, bandFallback = false, presetSsid = ssid, presetPass = pass)
                            }
                        }

                        override fun onFailure(reason: Int) {
                            Log.w(TAG, "5GHz createGroup failed ($reason), falling back to auto band")
                            if (activeSession) createAutoBandOrLegacyGroup(mgr, ch, ssid, pass)
                        }
                    })
                    return
                } catch (se: SecurityException) {
                    Log.e(TAG, "SecurityException on 5GHz createGroup", se)
                    emitHostPermissionOrStateError(
                        "تعذر تشغيل المضيف: تأكد من منح صلاحية الأجهزة القريبة (Wi-Fi) والموقع"
                    )
                    return
                } catch (t: Throwable) {
                    Log.w(TAG, "5GHz createGroup threw, falling back", t)
                }
            }
            createAutoBandOrLegacyGroup(mgr, ch, ssid, pass)
        } else {
            createLegacyGroup(mgr, ch)
        }
    }

    private fun createAutoBandOrLegacyGroup(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        ssid: String,
        pass: String
    ) {
        if (!activeSession) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val autoConfig = runCatching {
                WifiP2pConfig.Builder()
                    .setNetworkName(ssid)
                    .setPassphrase(pass)
                    .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_AUTO)
                    .build()
            }.getOrNull()

            if (autoConfig != null) {
                try {
                    mgr.createGroup(ch, autoConfig, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() {
                            if (activeSession) {
                                onGroupCreated(mgr, ch, bandFallback = true, presetSsid = ssid, presetPass = pass)
                            }
                        }

                        override fun onFailure(fallbackReason: Int) {
                            Log.w(TAG, "Auto band createGroup failed ($fallbackReason), trying legacy createGroup")
                            if (activeSession) createLegacyGroup(mgr, ch)
                        }
                    })
                    return
                } catch (se: SecurityException) {
                    Log.e(TAG, "SecurityException on auto createGroup", se)
                    emitHostPermissionOrStateError(
                        "تعذر تشغيل المضيف: تأكد من منح صلاحية الأجهزة القريبة (Wi-Fi) والموقع"
                    )
                    return
                } catch (t: Throwable) {
                    Log.w(TAG, "Auto band createGroup threw, trying legacy createGroup", t)
                }
            }
        }
        createLegacyGroup(mgr, ch)
    }

    private fun createLegacyGroup(mgr: WifiP2pManager, ch: WifiP2pManager.Channel) {
        if (!activeSession) return
        try {
            mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    if (activeSession) {
                        onGroupCreated(mgr, ch, bandFallback = true, presetSsid = null, presetPass = null)
                    }
                }

                override fun onFailure(reason: Int) {
                    emitHostPermissionOrStateError(
                        p2pErrorToArabic("تعذر إنشاء نقطة اتصال Wi-Fi Direct", reason)
                    )
                }
            })
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException on legacy createGroup", se)
            emitHostPermissionOrStateError(
                "تعذر تشغيل المضيف: تأكد من منح صلاحية الأجهزة القريبة وتفعيل الموقع والواي فاي"
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Throwable on legacy createGroup", t)
            emitHostPermissionOrStateError("تعذر إنشاء نقطة اتصال Wi-Fi Direct على هذا الجهاز")
        }
    }

    private fun emitHostPermissionOrStateError(message: String) {
        state.update {
            it.copy(
                phase = ConnectionPhase.ERROR,
                errorMessage = message
            )
        }
    }

    private fun generateDirectCredentials(): Pair<String, String> {
        val alphaNum = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val tag = "${alphaNum.random()}${alphaNum.random()}"
        // Android WifiP2pConfig requires prefix matching ^DIRECT-[a-zA-Z0-9]{2} and <= 32 UTF-8 chars
        val ssid = "DIRECT-$tag-MidoShare"
        val passChars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789"
        val pass = (1..10).map { passChars.random() }.joinToString("")
        return ssid to pass
    }

    private fun onGroupCreated(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        bandFallback: Boolean,
        presetSsid: String?,
        presetPass: String?
    ) {
        val initialQr = if (!presetSsid.isNullOrBlank() && !presetPass.isNullOrBlank()) {
            buildQrJson(presetSsid, presetPass)
        } else {
            ""
        }

        state.update {
            it.copy(
                phase = ConnectionPhase.HOST_WAITING_FOR_GUEST,
                wifiBandLabel = if (bandFallback) "تلقائي (2.4/5 GHz)" else "5 GHz",
                wifiGroupSsid = presetSsid ?: it.wifiGroupSsid,
                wifiGroupPassphrase = presetPass ?: it.wifiGroupPassphrase,
                roomCode = presetSsid ?: it.roomCode,
                qrPayload = initialQr.ifBlank { it.qrPayload },
                errorMessage = null
            )
        }
        startServerSocket()
        scope.launch {
            repeat(5) {
                delay(450L)
                if (!activeSession) return@launch
                try {
                    mgr.requestGroupInfo(ch) { group ->
                        updateGroupMetadata(group)
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "requestGroupInfo failed safely", t)
                }
            }
        }
        // Also make device discoverable for peer-list connections
        runCatching { mgr.discoverPeers(ch, null) }
    }

    private fun buildQrJson(ssid: String, pass: String): String {
        return JSONObject().apply {
            put("t", "wfd")
            put("ssid", ssid)
            put("pass", pass)
            put("port", P2P_SOCKET_PORT)
        }.toString()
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
        val qrJson = if (ssid.isNotBlank() && pass.isNotBlank()) buildQrJson(ssid, pass) else ""

        state.update {
            it.copy(
                wifiGroupSsid = ssid.ifBlank { it.wifiGroupSsid },
                wifiGroupPassphrase = pass.ifBlank { it.wifiGroupPassphrase },
                wifiBandLabel = bandText,
                roomCode = ssid.ifBlank { it.roomCode },
                qrPayload = qrJson.ifBlank { it.qrPayload }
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
        try {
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
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException on discoverPeers", se)
            state.update {
                it.copy(
                    isDiscoveringPeers = false,
                    errorMessage = "يرجى منح صلاحية الأجهزة القريبة والموقع للبحث عبر Wi-Fi Direct"
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Throwable on discoverPeers", t)
            state.update {
                it.copy(
                    isDiscoveringPeers = false,
                    errorMessage = "تعذر بدء البحث عن الأجهزة القريبة"
                )
            }
        }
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
        try {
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
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException on connectToPeer", se)
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "يلزم منح صلاحية الأجهزة القريبة للاتصال بالجهاز"
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Throwable on connectToPeer", t)
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "فشل بدء الاتصال بالجهاز المحدد"
                )
            }
        }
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

        val config = runCatching {
            WifiP2pConfig.Builder()
                .setNetworkName(ssid)
                .setPassphrase(pass)
                .build()
        }.onFailure { e ->
            Log.e(TAG, "Invalid Wi-Fi Direct QR credentials", e)
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "رمز QR غير صالح للانضمام المباشر، جرب الاتصال من قائمة الأجهزة القريبة"
                )
            }
        }.getOrNull() ?: return true

        try {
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
        } catch (t: Throwable) {
            Log.e(TAG, "Throwable on connectWithQrPayload", t)
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "تعذر الانضمام عبر QR، جرب اختيار الجهاز من القائمة"
                )
            }
        }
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
            var ss: ServerSocket? = null
            for (attempt in 1..3) {
                if (!isActive || !activeSession) return@launch
                val bound = runCatching {
                    serverSocket?.close()
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(P2P_SOCKET_PORT))
                    }
                }
                if (bound.isSuccess) {
                    ss = bound.getOrNull()
                    break
                }
                delay(300L)
            }
            if (ss == null) {
                if (activeSession) {
                    Log.e(TAG, "Failed to bind ServerSocket on $P2P_SOCKET_PORT")
                }
                return@launch
            }
            serverSocket = ss
            Log.d(TAG, "Wi-Fi Direct 5GHz ServerSocket listening on $P2P_SOCKET_PORT")
            runCatching {
                val socket = ss.accept()
                configureAndAttachSocket(socket)
            }.onFailure { e ->
                if (activeSession) {
                    Log.e(TAG, "ServerSocket accept error", e)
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
