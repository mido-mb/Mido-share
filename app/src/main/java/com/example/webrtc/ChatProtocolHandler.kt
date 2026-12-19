package com.example.webrtc

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.ChatDao
import com.example.data.ChatMessageEntity
import com.example.data.FileStorageHelper
import com.example.data.MessageKind
import com.example.data.MessageStatus
import com.example.data.SelectedSendItem
import com.example.data.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "ChatProtocolHandler"
private const val CHUNK_SIZE = 65_536 // 64 KB
private const val BINARY_HEADER_SIZE = 24 // 16 bytes UUID + 4 bytes chunkIdx + 4 bytes payloadLen

enum class TransportMode {
    WIFI_DIRECT_5GHZ,
    WEBRTC_INTERNET
}

enum class ConnectionPhase {
    IDLE,
    HOST_WAIT_SIGNALING,
    HOST_WAITING_FOR_GUEST,
    GUEST_CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTED,
    ERROR
}

data class WifiDirectPeerItem(
    val deviceName: String,
    val deviceAddress: String,
    val statusLabelAr: String
)

data class TransferProgressItem(
    val fileId: String,
    val batchId: String,
    val fileName: String,
    val kind: MessageKind,
    val totalBytes: Long,
    val transferredBytes: Long,
    val isUpload: Boolean,
    val speedBytesPerSec: Double = 0.0,
    val etaSeconds: Long = 0L,
    val isCancelled: Boolean = false
) {
    val progress: Float
        get() = if (totalBytes > 0L) (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val percent: Int get() = (progress * 100).toInt()
}

data class IncomingFileOffer(
    val batchId: String,
    val files: List<OfferedFileMeta>
) {
    val totalSize: Long get() = files.sumOf { it.size }
}

data class OfferedFileMeta(
    val fileId: String,
    val name: String,
    val size: Long,
    val mimeType: String,
    val kind: MessageKind,
    val voiceDurationMs: Long = 0L
)

data class ConnectionUiState(
    val transportMode: TransportMode = TransportMode.WIFI_DIRECT_5GHZ,
    val phase: ConnectionPhase = ConnectionPhase.IDLE,
    val isHost: Boolean = false,
    val roomCode: String = "",
    val qrPayload: String = "",
    val wifiBandLabel: String = "5 GHz",
    val wifiGroupSsid: String = "",
    val wifiGroupPassphrase: String = "",
    val discoveredPeers: List<WifiDirectPeerItem> = emptyList(),
    val isDiscoveringPeers: Boolean = false,
    val peerName: String = "الطرف الآخر",
    val peerAvatarIndex: Int = 1,
    val peerIsTyping: Boolean = false,
    val errorMessage: String? = null,
    val activeTransfers: Map<String, TransferProgressItem> = emptyMap(),
    val pendingIncomingOffer: IncomingFileOffer? = null,
    val waitingForPeerAcceptBatchId: String? = null
)

sealed interface PeerUiEvent {
    data class Toast(val message: String) : PeerUiEvent
    data object PlayIncomingSound : PeerUiEvent
    data object NavigateToChat : PeerUiEvent
    data class NewerPeerVersionDetected(val versionCode: Int, val versionName: String) : PeerUiEvent
}

interface PacketSender {
    fun isReady(): Boolean
    fun sendTextControl(jsonString: String): Boolean
    fun sendBinaryChunk(bytes: ByteArray): Boolean
    suspend fun waitForBackpressure() {}
}

class ChatProtocolHandler(
    private val context: Context,
    private val chatDao: ChatDao,
    val state: MutableStateFlow<ConnectionUiState>,
    private val events: MutableSharedFlow<PeerUiEvent>
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var sender: PacketSender? = null
    private var myName: String = "مستخدم Mido"
    private var myAvatarIndex: Int = 0
    private var showTypingIndicator: Boolean = true
    private var sendReadReceipts: Boolean = true
    private var autoAcceptIncoming: Boolean = false
    private var autoSaveReceivedMedia: Boolean = false

    private val pendingOutgoingBatches = ConcurrentHashMap<String, List<SelectedSendItem>>()
    private val cancelledFileIds = ConcurrentHashMap.newKeySet<String>()
    private val activeSendJobs = ConcurrentHashMap<String, Job>()
    private val sendMutex = Mutex()

    private data class IncomingFileState(
        val meta: OfferedFileMeta,
        val batchId: String,
        val tempFile: File,
        val outputStream: FileOutputStream,
        var bytesReceived: Long = 0L,
        val startTimeMs: Long = System.currentTimeMillis(),
        var lastUiUpdateMs: Long = 0L
    )

    private val incomingByUuidKey = ConcurrentHashMap<String, IncomingFileState>()

    fun attachSender(packetSender: PacketSender?) {
        sender = packetSender
    }

    fun resetSessionState() {
        activeSendJobs.values.forEach { it.cancel() }
        activeSendJobs.clear()
        pendingOutgoingBatches.clear()
        incomingByUuidKey.values.forEach { runCatching { it.outputStream.close() } }
        incomingByUuidKey.clear()
        cancelledFileIds.clear()
    }

    fun applySettings(user: UserSettings) {
        showTypingIndicator = user.showTypingIndicator
        sendReadReceipts = user.sendReadReceipts
        autoAcceptIncoming = user.autoAcceptIncoming
        autoSaveReceivedMedia = user.autoSaveReceivedMedia
        updateLocalProfile(user.userName, user.avatarIndex)
    }

    fun updateLocalProfile(name: String, avatarIndex: Int) {
        val changed = (myName != name || myAvatarIndex != avatarIndex)
        myName = name
        myAvatarIndex = avatarIndex
        if (changed && state.value.phase == ConnectionPhase.CONNECTED) {
            sendHello()
        }
    }

    fun sendHello() {
        sendControlJson(
            JSONObject().apply {
                put("type", "HELLO")
                put("name", myName)
                put("avatarIndex", myAvatarIndex)
                put("appVersionCode", BuildConfig.VERSION_CODE)
                put("appVersionName", BuildConfig.VERSION_NAME)
            }
        )
    }

    fun sendBye() {
        sendControlJson(JSONObject().put("type", "BYE"))
    }

    private fun sendControlJson(json: JSONObject): Boolean {
        val s = sender ?: return false
        if (!s.isReady()) return false
        return s.sendTextControl(json.toString())
    }

    fun sendTextMessage(text: String, replyTo: ChatMessageEntity? = null) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val msgId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val entity = ChatMessageEntity(
            id = msgId,
            text = trimmed,
            senderIsMe = true,
            timestamp = now,
            kind = MessageKind.TEXT.name,
            status = MessageStatus.SENDING.name,
            replyToId = replyTo?.id,
            replyToText = replyTo?.let {
                if (it.text.isNotBlank()) it.text else it.fileName ?: "ملف مرفق"
            },
            replyToSender = replyTo?.let {
                if (it.senderIsMe) "أنت" else state.value.peerName
            }
        )
        scope.launch {
            chatDao.upsert(entity)
            val sent = sendControlJson(
                JSONObject().apply {
                    put("type", "TEXT")
                    put("msgId", msgId)
                    put("text", trimmed)
                    put("timestamp", now)
                    if (entity.replyToId != null) {
                        put("replyToId", entity.replyToId)
                        put("replyToText", entity.replyToText)
                        put("replyToSender", entity.replyToSender)
                    }
                }
            )
            if (sent) {
                chatDao.updateStatus(msgId, MessageStatus.SENT.name)
            } else {
                events.tryEmit(PeerUiEvent.Toast("تعذر إرسال الرسالة: الاتصال غير متاح"))
            }
        }
    }

    fun sendTyping(isTyping: Boolean) {
        if (isTyping && !showTypingIndicator) return
        sendControlJson(
            JSONObject().apply {
                put("type", "TYPING")
                put("isTyping", isTyping)
            }
        )
    }

    fun markMessagesAsRead() {
        if (!sendReadReceipts) return
        sendControlJson(JSONObject().put("type", "ACK_READ"))
    }

    fun toggleReaction(messageId: String, emoji: String) {
        scope.launch {
            val msg = chatDao.getById(messageId) ?: return@launch
            val map = parseReactionsMap(msg.reactionsJson).toMutableMap()
            val current = map["me"]
            if (current == emoji) map.remove("me") else map["me"] = emoji
            chatDao.updateReactions(messageId, serializeReactionsMap(map))
            sendControlJson(
                JSONObject().apply {
                    put("type", "REACTION")
                    put("msgId", messageId)
                    put("emoji", if (current == emoji) "" else emoji)
                }
            )
        }
    }

    fun editMyMessage(messageId: String, newText: String) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) return
        scope.launch {
            chatDao.editMessage(messageId, trimmed)
            sendControlJson(
                JSONObject().apply {
                    put("type", "EDIT_MSG")
                    put("msgId", messageId)
                    put("newText", trimmed)
                }
            )
        }
    }

    fun deleteMyMessage(messageId: String) {
        scope.launch {
            chatDao.markDeleted(messageId)
            sendControlJson(
                JSONObject().apply {
                    put("type", "DELETE_MSG")
                    put("msgId", messageId)
                }
            )
        }
    }

    fun offerFilesToPeer(items: List<SelectedSendItem>, autoAcceptVoice: Boolean = false) {
        if (items.isEmpty()) return
        if (sender?.isReady() != true) {
            events.tryEmit(PeerUiEvent.Toast("يجب أن يكون الاتصال نشطاً لإرسال الملفات"))
            return
        }

        if (autoAcceptVoice) {
            val batchId = UUID.randomUUID().toString()
            pendingOutgoingBatches[batchId] = items
            sendFileOfferControl(batchId, items, autoAccept = true)
            startSendingBatch(batchId)
            return
        }

        val apkItems = items.filter { it.kind == MessageKind.APK }
        val otherItems = items.filter { it.kind != MessageKind.APK }

        if (apkItems.isNotEmpty()) {
            val apkBatchId = UUID.randomUUID().toString()
            pendingOutgoingBatches[apkBatchId] = apkItems
            val baseNow = System.currentTimeMillis()

            // Immediately display APK transfer progress inside the chat
            state.update { st ->
                val added = apkItems.associate { item ->
                    item.id to TransferProgressItem(
                        fileId = item.id,
                        batchId = apkBatchId,
                        fileName = item.name,
                        kind = item.kind,
                        totalBytes = item.size,
                        transferredBytes = 0L,
                        isUpload = true
                    )
                }
                st.copy(activeTransfers = st.activeTransfers + added)
            }

            scope.launch {
                apkItems.forEachIndexed { index, item ->
                    val senderPath = item.localFilePath ?: item.uri?.toString()
                    chatDao.upsert(
                        ChatMessageEntity(
                            id = item.id,
                            text = "",
                            senderIsMe = true,
                            timestamp = baseNow + index,
                            kind = item.kind.name,
                            mediaPath = senderPath,
                            fileName = item.name,
                            fileSize = item.size,
                            mimeType = item.mimeType,
                            status = MessageStatus.SENDING.name,
                            voiceDurationMs = item.voiceDurationMs
                        )
                    )
                }
            }

            sendFileOfferControl(apkBatchId, apkItems, autoAccept = true)
            startSendingBatch(apkBatchId)
        }

        if (otherItems.isNotEmpty()) {
            val batchId = UUID.randomUUID().toString()
            pendingOutgoingBatches[batchId] = otherItems
            state.update { it.copy(waitingForPeerAcceptBatchId = batchId) }
            sendFileOfferControl(batchId, otherItems, autoAccept = false)
        }
    }

    private fun sendFileOfferControl(
        batchId: String,
        items: List<SelectedSendItem>,
        autoAccept: Boolean
    ) {
        val filesJson = JSONArray()
        items.forEach { item ->
            filesJson.put(
                JSONObject().apply {
                    put("fileId", item.id)
                    put("name", item.name)
                    put("size", item.size)
                    put("mimeType", item.mimeType)
                    put("kind", item.kind.name)
                    put("voiceDurationMs", item.voiceDurationMs)
                }
            )
        }
        sendControlJson(
            JSONObject().apply {
                put("type", "FILE_OFFER")
                put("batchId", batchId)
                put("autoAccept", autoAccept)
                put("files", filesJson)
            }
        )
    }

    fun acceptIncomingOffer() {
        val offer = state.value.pendingIncomingOffer ?: return
        state.update { it.copy(pendingIncomingOffer = null) }
        prepareIncomingFiles(offer)
        sendControlJson(
            JSONObject().apply {
                put("type", "FILE_ACCEPT")
                put("batchId", offer.batchId)
            }
        )
    }

    fun rejectIncomingOffer() {
        val offer = state.value.pendingIncomingOffer ?: return
        state.update { it.copy(pendingIncomingOffer = null) }
        sendControlJson(
            JSONObject().apply {
                put("type", "FILE_REJECT")
                put("batchId", offer.batchId)
            }
        )
    }

    fun cancelTransfer(fileId: String) {
        cancelledFileIds.add(fileId)
        sendControlJson(
            JSONObject().apply {
                put("type", "FILE_CANCEL")
                put("fileId", fileId)
            }
        )
        val uuidKey = uuidKeyFromString(fileId)
        incomingByUuidKey.remove(uuidKey)?.let { st ->
            runCatching {
                st.outputStream.close()
                st.tempFile.delete()
            }
        }
        scope.launch {
            chatDao.updateStatus(fileId, MessageStatus.CANCELLED.name)
        }
        state.update { st -> st.copy(activeTransfers = st.activeTransfers - fileId) }
    }

    private fun prepareIncomingFiles(offer: IncomingFileOffer) {
        val baseNow = System.currentTimeMillis()
        offer.files.forEachIndexed { index, meta ->
            val isVoice = meta.kind == MessageKind.AUDIO && meta.voiceDurationMs > 0L
            val dir = if (isVoice) FileStorageHelper.voiceDir(context) else FileStorageHelper.receivedDir(context)
            val targetFile = FileStorageHelper.uniqueTargetFile(dir, meta.name)
            val stream = FileOutputStream(targetFile)
            val key = uuidKeyFromString(meta.fileId)
            incomingByUuidKey[key] = IncomingFileState(
                meta = meta,
                batchId = offer.batchId,
                tempFile = targetFile,
                outputStream = stream
            )
            if (!isVoice) {
                state.update { st ->
                    st.copy(
                        activeTransfers = st.activeTransfers + (
                            meta.fileId to TransferProgressItem(
                                fileId = meta.fileId,
                                batchId = offer.batchId,
                                fileName = meta.name,
                                kind = meta.kind,
                                totalBytes = meta.size,
                                transferredBytes = 0L,
                                isUpload = false
                            )
                        )
                    )
                }
            }
            if (meta.kind == MessageKind.APK) {
                scope.launch {
                    chatDao.upsert(
                        ChatMessageEntity(
                            id = meta.fileId,
                            text = "",
                            senderIsMe = false,
                            timestamp = baseNow + index,
                            kind = meta.kind.name,
                            mediaPath = null,
                            fileName = meta.name,
                            fileSize = meta.size,
                            mimeType = meta.mimeType,
                            status = MessageStatus.SENDING.name,
                            voiceDurationMs = meta.voiceDurationMs
                        )
                    )
                }
            }
        }
    }

    private fun startSendingBatch(batchId: String) {
        val items = pendingOutgoingBatches.remove(batchId) ?: return
        val job = scope.launch {
            try {
                for (item in items) {
                    if (!isActive || cancelledFileIds.contains(item.id)) continue
                    sendSingleFileInChunks(batchId, item)
                }
            } finally {
                activeSendJobs.remove(batchId)
            }
        }
        activeSendJobs[batchId] = job
    }

    private suspend fun sendSingleFileInChunks(batchId: String, item: SelectedSendItem) = sendMutex.withLock {
        if (cancelledFileIds.contains(item.id)) {
            chatDao.updateStatus(item.id, MessageStatus.CANCELLED.name)
            state.update { it.copy(activeTransfers = it.activeTransfers - item.id) }
            return@withLock
        }

        val currentSender = sender ?: run {
            chatDao.updateStatus(item.id, MessageStatus.FAILED.name)
            state.update { it.copy(activeTransfers = it.activeTransfers - item.id) }
            return@withLock
        }
        val isVoice = item.kind == MessageKind.AUDIO && item.voiceDurationMs > 0L
        val uuid = runCatching { UUID.fromString(item.id) }.getOrElse { UUID.randomUUID() }
        val startTime = System.currentTimeMillis()
        var totalSent = 0L
        var chunkIndex = 0
        var lastUiUpdate = 0L

        if (!isVoice) {
            state.update { st ->
                st.copy(
                    activeTransfers = st.activeTransfers + (
                        item.id to TransferProgressItem(
                            fileId = item.id,
                            batchId = batchId,
                            fileName = item.name,
                            kind = item.kind,
                            totalBytes = item.size,
                            transferredBytes = 0L,
                            isUpload = true
                        )
                    )
                )
            }
        }

        val inputStream = when {
            item.localFilePath != null -> FileInputStream(File(item.localFilePath))
            item.uri != null -> context.contentResolver.openInputStream(item.uri)
            else -> null
        }

        if (inputStream == null) {
            events.tryEmit(PeerUiEvent.Toast("تعذر قراءة الملف: ${item.name}"))
            chatDao.updateStatus(item.id, MessageStatus.FAILED.name)
            state.update { it.copy(activeTransfers = it.activeTransfers - item.id) }
            return@withLock
        }

        try {
            inputStream.use { stream ->
                val buffer = ByteArray(CHUNK_SIZE)
                while (true) {
                    if (cancelledFileIds.contains(item.id)) {
                        chatDao.updateStatus(item.id, MessageStatus.CANCELLED.name)
                        state.update { it.copy(activeTransfers = it.activeTransfers - item.id) }
                        return@withLock
                    }
                    if (!currentSender.isReady()) {
                        events.tryEmit(PeerUiEvent.Toast("انقطع الاتصال أثناء إرسال ${item.name}"))
                        chatDao.updateStatus(item.id, MessageStatus.FAILED.name)
                        state.update { it.copy(activeTransfers = it.activeTransfers - item.id) }
                        return@withLock
                    }
                    currentSender.waitForBackpressure()
                    val read = stream.read(buffer)
                    if (read <= 0) break

                    val packet = ByteBuffer.allocate(BINARY_HEADER_SIZE + read).apply {
                        putLong(uuid.mostSignificantBits)
                        putLong(uuid.leastSignificantBits)
                        putInt(chunkIndex)
                        putInt(read)
                        put(buffer, 0, read)
                    }.array()

                    if (!currentSender.sendBinaryChunk(packet)) {
                        events.tryEmit(PeerUiEvent.Toast("انقطع الاتصال أثناء إرسال ${item.name}"))
                        chatDao.updateStatus(item.id, MessageStatus.FAILED.name)
                        state.update { it.copy(activeTransfers = it.activeTransfers - item.id) }
                        return@withLock
                    }
                    totalSent += read
                    chunkIndex++

                    val now = System.currentTimeMillis()
                    if (!isVoice && (now - lastUiUpdate >= 100L || totalSent >= item.size)) {
                        lastUiUpdate = now
                        val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                        val speed = totalSent / elapsedSec
                        val remaining = (item.size - totalSent).coerceAtLeast(0L)
                        val eta = if (speed > 0) (remaining / speed).toLong() else 0L
                        state.update { st ->
                            st.copy(
                                activeTransfers = st.activeTransfers + (
                                    item.id to TransferProgressItem(
                                        fileId = item.id,
                                        batchId = batchId,
                                        fileName = item.name,
                                        kind = item.kind,
                                        totalBytes = item.size,
                                        transferredBytes = totalSent,
                                        isUpload = true,
                                        speedBytesPerSec = speed,
                                        etaSeconds = eta
                                    )
                                )
                            )
                        }
                    }
                }
            }

            val savedSenderPath = if (item.localFilePath != null) {
                item.localFilePath
            } else if (item.kind == MessageKind.IMAGE || item.kind == MessageKind.VIDEO) {
                item.uri?.toString()
            } else null

            sendControlJson(
                JSONObject().apply {
                    put("type", "FILE_DONE")
                    put("fileId", item.id)
                    put("finalSize", totalSent)
                }
            )

            val existing = chatDao.getById(item.id)
            chatDao.upsert(
                ChatMessageEntity(
                    id = item.id,
                    text = "",
                    senderIsMe = true,
                    timestamp = existing?.timestamp ?: System.currentTimeMillis(),
                    kind = item.kind.name,
                    mediaPath = savedSenderPath,
                    fileName = item.name,
                    fileSize = totalSent.coerceAtLeast(item.size),
                    mimeType = item.mimeType,
                    status = MessageStatus.SENT.name,
                    voiceDurationMs = item.voiceDurationMs
                )
            )
            state.update { it.copy(activeTransfers = it.activeTransfers - item.id) }
        } catch (e: Exception) {
            Log.e(TAG, "Error sending file ${item.name}", e)
            events.tryEmit(PeerUiEvent.Toast("فشل إرسال ${item.name}"))
            chatDao.updateStatus(item.id, MessageStatus.FAILED.name)
            state.update { it.copy(activeTransfers = it.activeTransfers - item.id) }
        }
    }

    fun handleBinaryChunk(bytes: ByteArray) {
        if (bytes.size < BINARY_HEADER_SIZE) return
        val bb = ByteBuffer.wrap(bytes)
        val msb = bb.getLong()
        val lsb = bb.getLong()
        val key = "$msb:$lsb"
        bb.getInt()
        val payloadLen = bb.getInt()
        if (payloadLen <= 0 || BINARY_HEADER_SIZE + payloadLen > bytes.size) return

        val st = incomingByUuidKey[key] ?: return
        if (cancelledFileIds.contains(st.meta.fileId)) return

        runCatching {
            st.outputStream.write(bytes, BINARY_HEADER_SIZE, payloadLen)
            st.bytesReceived += payloadLen

            val isVoice = st.meta.kind == MessageKind.AUDIO && st.meta.voiceDurationMs > 0L
            val now = System.currentTimeMillis()
            if (!isVoice && (now - st.lastUiUpdateMs >= 100L || st.bytesReceived >= st.meta.size)) {
                st.lastUiUpdateMs = now
                val elapsedSec = ((now - st.startTimeMs).coerceAtLeast(1L)) / 1000.0
                val speed = st.bytesReceived / elapsedSec
                val remaining = (st.meta.size - st.bytesReceived).coerceAtLeast(0L)
                val eta = if (speed > 0) (remaining / speed).toLong() else 0L
                state.update { cur ->
                    cur.copy(
                        activeTransfers = cur.activeTransfers + (
                            st.meta.fileId to TransferProgressItem(
                                fileId = st.meta.fileId,
                                batchId = st.batchId,
                                fileName = st.meta.name,
                                kind = st.meta.kind,
                                totalBytes = st.meta.size,
                                transferredBytes = st.bytesReceived,
                                isUpload = false,
                                speedBytesPerSec = speed,
                                etaSeconds = eta
                            )
                        )
                    )
                }
            }
        }
    }

    fun handleControlMessage(raw: String, onRemoteBye: (String) -> Unit) {
        runCatching {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "HELLO" -> {
                    val name = json.optString("name", "الطرف الآخر").ifBlank { "الطرف الآخر" }
                    val avatar = json.optInt("avatarIndex", 1)
                    val peerVersionCode = json.optInt("appVersionCode", 0)
                    val peerVersionName = json.optString("appVersionName", "")
                    state.update { it.copy(peerName = name, peerAvatarIndex = avatar) }
                    if (peerVersionCode > BuildConfig.VERSION_CODE) {
                        events.tryEmit(
                            PeerUiEvent.NewerPeerVersionDetected(
                                versionCode = peerVersionCode,
                                versionName = peerVersionName.ifBlank { peerVersionCode.toString() }
                            )
                        )
                    }
                }
                "TEXT" -> {
                    val msgId = json.optString("msgId")
                    val text = json.optString("text")
                    val timestamp = json.optLong("timestamp", System.currentTimeMillis())
                    val replyToId = json.optString("replyToId").takeIf { it.isNotBlank() }
                    val replyToText = json.optString("replyToText").takeIf { it.isNotBlank() }
                    val replyToSender = json.optString("replyToSender").takeIf { it.isNotBlank() }
                    scope.launch {
                        chatDao.upsert(
                            ChatMessageEntity(
                                id = msgId,
                                text = text,
                                senderIsMe = false,
                                timestamp = timestamp,
                                kind = MessageKind.TEXT.name,
                                status = MessageStatus.DELIVERED.name,
                                replyToId = replyToId,
                                replyToText = replyToText,
                                replyToSender = replyToSender
                            )
                        )
                        sendControlJson(
                            JSONObject().apply {
                                put("type", "ACK_DELIVERED")
                                put("msgId", msgId)
                            }
                        )
                        events.tryEmit(PeerUiEvent.PlayIncomingSound)
                    }
                }
                "ACK_DELIVERED" -> {
                    val msgId = json.optString("msgId")
                    scope.launch {
                        val cur = chatDao.getById(msgId)
                        if (cur != null && cur.status != MessageStatus.READ.name) {
                            chatDao.updateStatus(msgId, MessageStatus.DELIVERED.name)
                        }
                    }
                }
                "ACK_READ" -> {
                    scope.launch { chatDao.markAllSentAsRead() }
                }
                "TYPING" -> {
                    val isTyping = json.optBoolean("isTyping", false)
                    state.update { it.copy(peerIsTyping = isTyping) }
                }
                "REACTION" -> {
                    val msgId = json.optString("msgId")
                    val emoji = json.optString("emoji")
                    scope.launch {
                        val msg = chatDao.getById(msgId) ?: return@launch
                        val map = parseReactionsMap(msg.reactionsJson).toMutableMap()
                        if (emoji.isBlank()) map.remove("peer") else map["peer"] = emoji
                        chatDao.updateReactions(msgId, serializeReactionsMap(map))
                    }
                }
                "EDIT_MSG" -> {
                    val msgId = json.optString("msgId")
                    val newText = json.optString("newText")
                    scope.launch { chatDao.editMessage(msgId, newText) }
                }
                "DELETE_MSG" -> {
                    val msgId = json.optString("msgId")
                    scope.launch { chatDao.markDeleted(msgId) }
                }
                "FILE_OFFER" -> {
                    val batchId = json.optString("batchId")
                    val autoAccept = json.optBoolean("autoAccept", false)
                    val arr = json.optJSONArray("files") ?: JSONArray()
                    val list = (0 until arr.length()).map { i ->
                        val obj = arr.getJSONObject(i)
                        OfferedFileMeta(
                            fileId = obj.getString("fileId"),
                            name = obj.getString("name"),
                            size = obj.getLong("size"),
                            mimeType = obj.optString("mimeType", "application/octet-stream"),
                            kind = runCatching { MessageKind.valueOf(obj.optString("kind")) }
                                .getOrDefault(MessageKind.FILE),
                            voiceDurationMs = obj.optLong("voiceDurationMs", 0L)
                        )
                    }
                    val offer = IncomingFileOffer(batchId, list)
                    val isVoiceOnly = list.isNotEmpty() && list.all { it.kind == MessageKind.AUDIO && it.voiceDurationMs > 0L }
                    val hasApk = list.any { it.kind == MessageKind.APK }
                    if (autoAccept || hasApk || autoAcceptIncoming) {
                        prepareIncomingFiles(offer)
                        if (!autoAccept) {
                            sendControlJson(
                                JSONObject().apply {
                                    put("type", "FILE_ACCEPT")
                                    put("batchId", offer.batchId)
                                }
                            )
                        }
                        if (!isVoiceOnly) {
                            events.tryEmit(PeerUiEvent.PlayIncomingSound)
                        }
                    } else {
                        state.update { it.copy(pendingIncomingOffer = offer) }
                        events.tryEmit(PeerUiEvent.PlayIncomingSound)
                    }
                }
                "FILE_ACCEPT" -> {
                    val batchId = json.optString("batchId")
                    if (state.value.waitingForPeerAcceptBatchId == batchId) {
                        state.update { it.copy(waitingForPeerAcceptBatchId = null) }
                    }
                    startSendingBatch(batchId)
                }
                "FILE_REJECT" -> {
                    val batchId = json.optString("batchId")
                    pendingOutgoingBatches.remove(batchId)
                    if (state.value.waitingForPeerAcceptBatchId == batchId) {
                        state.update { it.copy(waitingForPeerAcceptBatchId = null) }
                    }
                    events.tryEmit(PeerUiEvent.Toast("رفض الطرف الآخر استلام الملفات"))
                }
                "FILE_DONE" -> {
                    val fileId = json.optString("fileId")
                    val key = uuidKeyFromString(fileId)
                    val st = incomingByUuidKey.remove(key) ?: return
                    runCatching {
                        st.outputStream.flush()
                        st.outputStream.close()
                    }
                    val finalSize = st.tempFile.length().coerceAtLeast(st.meta.size)
                    scope.launch {
                        var autoSaved = false
                        if (autoSaveReceivedMedia && st.meta.kind != MessageKind.AUDIO) {
                            autoSaved = FileStorageHelper.saveToDownloads(
                                context,
                                st.tempFile.absolutePath,
                                st.meta.name,
                                st.meta.mimeType
                            ).isSuccess
                        }
                        val existing = chatDao.getById(st.meta.fileId)
                        chatDao.upsert(
                            ChatMessageEntity(
                                id = st.meta.fileId,
                                text = "",
                                senderIsMe = false,
                                timestamp = existing?.timestamp ?: System.currentTimeMillis(),
                                kind = st.meta.kind.name,
                                mediaPath = st.tempFile.absolutePath,
                                fileName = st.meta.name,
                                fileSize = finalSize,
                                mimeType = st.meta.mimeType,
                                status = MessageStatus.DELIVERED.name,
                                voiceDurationMs = st.meta.voiceDurationMs,
                                isDownloadedToDevice = autoSaved
                            )
                        )
                        sendControlJson(
                            JSONObject().apply {
                                put("type", "ACK_DELIVERED")
                                put("msgId", st.meta.fileId)
                            }
                        )
                        if (st.meta.kind != MessageKind.APK) {
                            events.tryEmit(PeerUiEvent.PlayIncomingSound)
                        }
                    }
                    state.update { cur -> cur.copy(activeTransfers = cur.activeTransfers - fileId) }
                }
                "FILE_CANCEL" -> {
                    val fileId = json.optString("fileId")
                    cancelledFileIds.add(fileId)
                    val key = uuidKeyFromString(fileId)
                    incomingByUuidKey.remove(key)?.let { st ->
                        runCatching {
                            st.outputStream.close()
                            st.tempFile.delete()
                        }
                    }
                    scope.launch {
                        chatDao.updateStatus(fileId, MessageStatus.CANCELLED.name)
                    }
                    state.update { cur -> cur.copy(activeTransfers = cur.activeTransfers - fileId) }
                    events.tryEmit(PeerUiEvent.Toast("تم إلغاء نقل الملف من الطرف الآخر"))
                }
                "BYE" -> {
                    onRemoteBye("قام الطرف الآخر بإنهاء الاتصال")
                }
            }
        }.onFailure {
            Log.e(TAG, "Error handling control message: $raw", it)
        }
    }

    private fun uuidKeyFromString(id: String): String {
        val uuid = runCatching { UUID.fromString(id) }.getOrElse { UUID.nameUUIDFromBytes(id.toByteArray()) }
        return "${uuid.mostSignificantBits}:${uuid.leastSignificantBits}"
    }

    companion object {
        fun parseReactionsMap(jsonStr: String): Map<String, String> {
            val map = linkedMapOf<String, String>()
            runCatching {
                val obj = JSONObject(jsonStr)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k)
                    if (v.isNotBlank()) map[k] = v
                }
            }
            return map
        }

        fun serializeReactionsMap(map: Map<String, String>): String {
            val obj = JSONObject()
            map.forEach { (k, v) -> if (v.isNotBlank()) obj.put(k, v) }
            return obj.toString()
        }
    }
}
