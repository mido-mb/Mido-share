package com.example.webrtc

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "WebRtcManager"
private const val MAX_BUFFERED_AMOUNT = 1_048_576L // 1 MB backpressure limit

class WebRtcManager(
    private val context: Context,
    private val state: MutableStateFlow<ConnectionUiState>,
    private val events: MutableSharedFlow<PeerUiEvent>,
    private val protocol: ChatProtocolHandler
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var dataChannel: DataChannel? = null

    private var myPeerId: String = ""
    private var remotePeerId: String? = null
    private var activeConnectionId: String = ""
    private var lastAttemptedHostCode: String? = null

    private val factoryInitialized = AtomicBoolean(false)

    private val signalingClient = PeerJsSignalingClient(scope) { event ->
        handleSignalingEvent(event)
    }

    private fun ensureFactory(): PeerConnectionFactory? {
        return runCatching {
            if (factoryInitialized.compareAndSet(false, true)) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                        .createInitializationOptions()
                )
            }
            factory ?: PeerConnectionFactory.builder()
                .createPeerConnectionFactory()
                .also { factory = it }
        }.onFailure { e ->
            factoryInitialized.set(false)
            Log.e(TAG, "Failed to initialize WebRTC PeerConnectionFactory", e)
        }.getOrNull()
    }

    fun startAsHost() {
        cleanupConnectionOnly()
        val code = generateShortCode()
        myPeerId = "midoshare-$code"
        remotePeerId = null
        activeConnectionId = ""
        state.update {
            ConnectionUiState(
                transportMode = TransportMode.WEBRTC_INTERNET,
                phase = ConnectionPhase.HOST_WAIT_SIGNALING,
                isHost = true,
                roomCode = code,
                qrPayload = "midoshare:$code",
                errorMessage = null
            )
        }
        runCatching {
            signalingClient.connect(myPeerId)
        }.onFailure { e ->
            Log.e(TAG, "WebRTC signaling connect failed", e)
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "تعذر بدء جلسة WebRTC، تحقق من الإنترنت وأعد المحاولة"
                )
            }
        }
    }

    fun joinAsGuest(rawCode: String) {
        val code = normalizeCode(rawCode)
        if (code.length != 6) {
            state.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    errorMessage = "الكود غير صحيح، يجب أن يتكون من 6 أحرف أو أرقام"
                )
            }
            return
        }
        cleanupConnectionOnly()
        lastAttemptedHostCode = code
        val randomSuffix = UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
        myPeerId = "midoshare-g-$randomSuffix"
        remotePeerId = "midoshare-$code"
        activeConnectionId = "dc_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        state.update {
            ConnectionUiState(
                transportMode = TransportMode.WEBRTC_INTERNET,
                phase = ConnectionPhase.GUEST_CONNECTING,
                isHost = false,
                roomCode = code,
                errorMessage = null
            )
        }
        signalingClient.connect(myPeerId)
    }

    fun retryConnection() {
        val current = state.value
        if (current.isHost) {
            startAsHost()
        } else {
            val code = lastAttemptedHostCode ?: current.roomCode
            if (code.length == 6) {
                joinAsGuest(code)
            } else {
                state.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        errorMessage = "لا يوجد كود اتصال سابق لإعادة المحاولة"
                    )
                }
            }
        }
    }

    fun disconnect() {
        remotePeerId?.let { signalingClient.sendLeave(it) }
        cleanupConnectionOnly()
        signalingClient.disconnect()
    }

    private fun cleanupConnectionOnly() {
        runCatching { dataChannel?.unregisterObserver(); dataChannel?.close() }
        dataChannel = null
        runCatching { peerConnection?.close(); peerConnection?.dispose() }
        peerConnection = null
    }

    private fun handleSignalingEvent(event: SignalingEvent) {
        when (event) {
            is SignalingEvent.Open -> {
                val cur = state.value
                if (cur.isHost) {
                    state.update { it.copy(phase = ConnectionPhase.HOST_WAITING_FOR_GUEST, errorMessage = null) }
                } else {
                    initiateGuestOffer()
                }
            }
            is SignalingEvent.Offer -> {
                remotePeerId = event.fromPeerId
                activeConnectionId = event.connectionId
                handleIncomingOffer(event.fromPeerId, event.connectionId, event.sdp)
            }
            is SignalingEvent.Answer -> {
                val pc = peerConnection ?: return
                val desc = SessionDescription(SessionDescription.Type.ANSWER, event.sdp)
                pc.setRemoteDescription(SimpleSdpObserver(), desc)
            }
            is SignalingEvent.Candidate -> {
                val pc = peerConnection ?: return
                pc.addIceCandidate(IceCandidate(event.sdpMid, event.sdpMLineIndex, event.candidate))
            }
            is SignalingEvent.PeerLeave -> {
                if (event.fromPeerId == remotePeerId) {
                    handlePeerDisconnected("غادر الطرف الآخر الجلسة")
                }
            }
            is SignalingEvent.Error -> {
                if (state.value.phase != ConnectionPhase.CONNECTED) {
                    state.update {
                        it.copy(
                            phase = ConnectionPhase.ERROR,
                            errorMessage = event.messageAr
                        )
                    }
                } else {
                    events.tryEmit(PeerUiEvent.Toast(event.messageAr))
                }
            }
        }
    }

    private fun createPeerConnection(): PeerConnection? {
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
        )
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            iceTransportsType = PeerConnection.IceTransportsType.ALL
        }
        return ensureFactory()?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                when (newState) {
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        if (state.value.phase == ConnectionPhase.CONNECTED) {
                            state.update { it.copy(phase = ConnectionPhase.RECONNECTING) }
                        }
                    }
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        if (dataChannel?.state() == DataChannel.State.OPEN) {
                            state.update { it.copy(phase = ConnectionPhase.CONNECTED, errorMessage = null) }
                        }
                    }
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED -> {
                        if (state.value.phase == ConnectionPhase.CONNECTED ||
                            state.value.phase == ConnectionPhase.RECONNECTING ||
                            state.value.phase == ConnectionPhase.GUEST_CONNECTING
                        ) {
                            handlePeerDisconnected("انقطع الاتصال المباشر بين الجهازين")
                        }
                    }
                    else -> Unit
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                val dst = remotePeerId ?: return
                if (candidate != null) {
                    signalingClient.sendCandidate(
                        dstPeerId = dst,
                        connectionId = activeConnectionId,
                        candidate = candidate.sdp,
                        sdpMid = candidate.sdpMid ?: "0",
                        sdpMLineIndex = candidate.sdpMLineIndex
                    )
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {
                if (dc != null) attachDataChannel(dc)
            }
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {}
        })
    }

    private fun initiateGuestOffer() {
        val pc = createPeerConnection() ?: run {
            state.update { it.copy(phase = ConnectionPhase.ERROR, errorMessage = "تعذر تهيئة WebRTC على هذا الجهاز") }
            return
        }
        peerConnection = pc
        val init = DataChannel.Init().apply { ordered = true }
        val dc = pc.createDataChannel("mido-data", init)
        if (dc != null) attachDataChannel(dc)
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) return
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        val dst = remotePeerId ?: return
                        signalingClient.sendOffer(dst, activeConnectionId, sdp.description)
                    }
                }, sdp)
            }

            override fun onCreateFailure(error: String?) {
                state.update { it.copy(phase = ConnectionPhase.ERROR, errorMessage = "فشل إنشاء عرض الاتصال") }
            }
        }, MediaConstraints())
    }

    private fun handleIncomingOffer(fromPeerId: String, connectionId: String, offerSdp: String) {
        val pc = createPeerConnection() ?: return
        peerConnection = pc
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(answerSdp: SessionDescription?) {
                        if (answerSdp == null) return
                        pc.setLocalDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                signalingClient.sendAnswer(fromPeerId, connectionId, answerSdp.description)
                            }
                        }, answerSdp)
                    }
                }, MediaConstraints())
            }

            override fun onSetFailure(error: String?) {
                state.update { it.copy(phase = ConnectionPhase.ERROR, errorMessage = "فشل قبول عرض الاتصال") }
            }
        }, remoteDesc)
    }

    private fun attachDataChannel(dc: DataChannel) {
        dataChannel = dc
        protocol.attachSender(object : PacketSender {
            override fun isReady(): Boolean = dataChannel?.state() == DataChannel.State.OPEN

            override fun sendTextControl(jsonString: String): Boolean {
                val ch = dataChannel ?: return false
                if (ch.state() != DataChannel.State.OPEN) return false
                val bytes = jsonString.toByteArray(Charsets.UTF_8)
                return ch.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))
            }

            override fun sendBinaryChunk(bytes: ByteArray): Boolean {
                val ch = dataChannel ?: return false
                if (ch.state() != DataChannel.State.OPEN) return false
                return ch.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), true))
            }

            override suspend fun waitForBackpressure() {
                val ch = dataChannel ?: return
                while (ch.bufferedAmount() > MAX_BUFFERED_AMOUNT && ch.state() == DataChannel.State.OPEN) {
                    delay(15L)
                }
            }
        })

        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}

            override fun onStateChange() {
                when (dc.state()) {
                    DataChannel.State.OPEN -> {
                        val wasConnected = state.value.phase == ConnectionPhase.CONNECTED
                        state.update {
                            it.copy(
                                transportMode = TransportMode.WEBRTC_INTERNET,
                                phase = ConnectionPhase.CONNECTED,
                                errorMessage = null
                            )
                        }
                        protocol.sendHello()
                        if (!wasConnected) {
                            events.tryEmit(PeerUiEvent.NavigateToChat)
                        }
                    }
                    DataChannel.State.CLOSED -> {
                        if (state.value.phase == ConnectionPhase.CONNECTED ||
                            state.value.phase == ConnectionPhase.RECONNECTING
                        ) {
                            handlePeerDisconnected("تم إغلاق قناة الاتصال مع الطرف الآخر")
                        }
                    }
                    else -> Unit
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                val byteBuffer = buffer.data
                val bytes = ByteArray(byteBuffer.remaining())
                byteBuffer.get(bytes)
                if (buffer.binary) {
                    protocol.handleBinaryChunk(bytes)
                } else {
                    protocol.handleControlMessage(String(bytes, Charsets.UTF_8)) { reason ->
                        handlePeerDisconnected(reason)
                    }
                }
            }
        })
    }

    private fun handlePeerDisconnected(reason: String) {
        state.update {
            it.copy(
                phase = ConnectionPhase.DISCONNECTED,
                peerIsTyping = false,
                errorMessage = reason
            )
        }
    }

    private fun generateShortCode(): String {
        val chars = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
        return (1..6).map { chars.random() }.joinToString("")
    }

    companion object {
        fun normalizeCode(raw: String): String {
            return raw
                .replace("midoshare:", "", ignoreCase = true)
                .trim()
                .map { ch ->
                    when (ch) {
                        in '٠'..'٩' -> ('0' + (ch - '٠'))
                        in '۰'..'۹' -> ('0' + (ch - '۰'))
                        else -> ch
                    }
                }
                .joinToString("")
                .uppercase()
                .filter { it.isLetterOrDigit() }
        }
    }
}

private open class SimpleSdpObserver : SdpObserver {
    override fun onCreateSuccess(sdp: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String?) {
        Log.e(TAG, "SDP create failure: $error")
    }
    override fun onSetFailure(error: String?) {
        Log.e(TAG, "SDP set failure: $error")
    }
}
