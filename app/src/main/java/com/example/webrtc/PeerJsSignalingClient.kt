package com.example.webrtc

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "PeerJsSignaling"

sealed interface SignalingEvent {
    data object Open : SignalingEvent
    data class Offer(val fromPeerId: String, val connectionId: String, val sdp: String) : SignalingEvent
    data class Answer(val fromPeerId: String, val connectionId: String, val sdp: String) : SignalingEvent
    data class Candidate(
        val fromPeerId: String,
        val connectionId: String,
        val candidate: String,
        val sdpMid: String,
        val sdpMLineIndex: Int
    ) : SignalingEvent
    data class PeerLeave(val fromPeerId: String) : SignalingEvent
    data class Error(val messageAr: String, val isFatal: Boolean = false) : SignalingEvent
}

class PeerJsSignalingClient(
    private val scope: CoroutineScope,
    private val onEvent: (SignalingEvent) -> Unit
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var currentPeerId: String? = null
    private var isClosedManually = false

    fun connect(peerId: String) {
        disconnect()
        isClosedManually = false
        currentPeerId = peerId
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        val url = "wss://0.peerjs.com/peerjs?key=peerjs&id=$peerId&token=$token"
        val request = Request.Builder().url(url).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WebSocket connected for $peerId")
                startHeartbeat()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "Signaling WebSocket failure", t)
                heartbeatJob?.cancel()
                if (!isClosedManually) {
                    onEvent(
                        SignalingEvent.Error(
                            "تعذر الاتصال بخادم الإشارة، تحقق من اتصال الإنترنت وأعد المحاولة",
                            isFatal = true
                        )
                    )
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closed: $code $reason")
                heartbeatJob?.cancel()
            }
        })
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(20_000L)
                sendRaw(JSONObject().put("type", "HEARTBEAT").toString())
            }
        }
    }

    private fun handleMessage(raw: String) {
        runCatching {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "OPEN" -> onEvent(SignalingEvent.Open)
                "HEARTBEAT" -> Unit
                "OFFER" -> {
                    val src = json.optString("src")
                    val payload = json.optJSONObject("payload") ?: return
                    val connectionId = payload.optString("connectionId", UUID.randomUUID().toString())
                    val sdpObj = payload.optJSONObject("sdp") ?: return
                    val sdp = sdpObj.optString("sdp")
                    if (src.isNotBlank() && sdp.isNotBlank()) {
                        onEvent(SignalingEvent.Offer(src, connectionId, sdp))
                    }
                }
                "ANSWER" -> {
                    val src = json.optString("src")
                    val payload = json.optJSONObject("payload") ?: return
                    val connectionId = payload.optString("connectionId", "")
                    val sdpObj = payload.optJSONObject("sdp") ?: return
                    val sdp = sdpObj.optString("sdp")
                    if (src.isNotBlank() && sdp.isNotBlank()) {
                        onEvent(SignalingEvent.Answer(src, connectionId, sdp))
                    }
                }
                "CANDIDATE" -> {
                    val src = json.optString("src")
                    val payload = json.optJSONObject("payload") ?: return
                    val connectionId = payload.optString("connectionId", "")
                    val candObj = payload.optJSONObject("candidate") ?: return
                    val candidate = candObj.optString("candidate")
                    val sdpMid = candObj.optString("sdpMid", "0")
                    val sdpMLineIndex = candObj.optInt("sdpMLineIndex", 0)
                    if (src.isNotBlank() && candidate.isNotBlank()) {
                        onEvent(SignalingEvent.Candidate(src, connectionId, candidate, sdpMid, sdpMLineIndex))
                    }
                }
                "LEAVE" -> {
                    val src = json.optString("src")
                    if (src.isNotBlank()) {
                        onEvent(SignalingEvent.PeerLeave(src))
                    }
                }
                "ID-TAKEN" -> {
                    onEvent(
                        SignalingEvent.Error(
                            "هذا الكود مستخدم حالياً، يرجى إنشاء كود جديد",
                            isFatal = true
                        )
                    )
                }
                "PEER-UNAVAILABLE" -> {
                    onEvent(
                        SignalingEvent.Error(
                            "تعذر العثور على المضيف بهذا الكود، تأكد أنه ما زال في شاشة الانتظار",
                            isFatal = true
                        )
                    )
                }
                "ERROR", "INVALID-ID", "INVALID-KEY" -> {
                    val msg = json.optJSONObject("payload")?.optString("msg").orEmpty()
                    val arMsg = if (msg.contains("Could not connect to peer", ignoreCase = true)) {
                        "تعذر العثور على المضيف، تأكد من صحة الكود وأن المضيف متصل"
                    } else {
                        "حدث خطأ في خادم الاتصال: ${msg.ifBlank { "يرجى المحاولة مجدداً" }}"
                    }
                    onEvent(SignalingEvent.Error(arMsg, isFatal = true))
                }
            }
        }.onFailure {
            Log.e(TAG, "Failed to parse signaling message: $raw", it)
        }
    }

    fun sendOffer(dstPeerId: String, connectionId: String, sdp: String) {
        val msg = JSONObject().apply {
            put("type", "OFFER")
            put("dst", dstPeerId)
            put("payload", JSONObject().apply {
                put("sdp", JSONObject().apply {
                    put("type", "offer")
                    put("sdp", sdp)
                })
                put("type", "data")
                put("connectionId", connectionId)
                put("label", "mido-data")
                put("serialization", "binary")
                put("reliable", true)
            })
        }
        sendRaw(msg.toString())
    }

    fun sendAnswer(dstPeerId: String, connectionId: String, sdp: String) {
        val msg = JSONObject().apply {
            put("type", "ANSWER")
            put("dst", dstPeerId)
            put("payload", JSONObject().apply {
                put("sdp", JSONObject().apply {
                    put("type", "answer")
                    put("sdp", sdp)
                })
                put("type", "data")
                put("connectionId", connectionId)
            })
        }
        sendRaw(msg.toString())
    }

    fun sendCandidate(
        dstPeerId: String,
        connectionId: String,
        candidate: String,
        sdpMid: String,
        sdpMLineIndex: Int
    ) {
        val msg = JSONObject().apply {
            put("type", "CANDIDATE")
            put("dst", dstPeerId)
            put("payload", JSONObject().apply {
                put("candidate", JSONObject().apply {
                    put("candidate", candidate)
                    put("sdpMid", sdpMid)
                    put("sdpMLineIndex", sdpMLineIndex)
                })
                put("type", "data")
                put("connectionId", connectionId)
            })
        }
        sendRaw(msg.toString())
    }

    fun sendLeave(dstPeerId: String) {
        val msg = JSONObject().apply {
            put("type", "LEAVE")
            put("dst", dstPeerId)
        }
        sendRaw(msg.toString())
    }

    private fun sendRaw(text: String) {
        webSocket?.send(text)
    }

    fun disconnect() {
        isClosedManually = true
        heartbeatJob?.cancel()
        heartbeatJob = null
        webSocket?.close(1000, "Client closed")
        webSocket = null
        currentPeerId = null
    }
}
