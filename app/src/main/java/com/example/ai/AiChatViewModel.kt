package com.example.ai

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiMessageEntity
import com.example.data.AiStyleOption
import com.example.data.AiToneOption
import com.example.data.FileStorageHelper
import com.example.data.MessageKind
import com.example.data.MidoDatabase
import com.example.data.SelectedSendItem
import com.example.data.SettingsDataStore
import com.example.webrtc.TransferProgressItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "AiChatViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_INLINE_MEDIA_BYTES = 18 * 1024 * 1024 // < 20 MB Gemini inline limit

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val partialText: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

class AiChatViewModel(application: Application) : AndroidViewModel(application) {
    private val aiDao = MidoDatabase.getInstance(application).aiChatDao()

    val messages: StateFlow<List<AiMessageEntity>> = aiDao.observeAiMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val uiState: StateFlow<AiUiState> = _uiState.asStateFlow()

    private val _activeTransfers = MutableStateFlow<Map<String, TransferProgressItem>>(emptyMap())
    val activeTransfers: StateFlow<Map<String, TransferProgressItem>> = _activeTransfers.asStateFlow()

    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()

    private val settingsStore = SettingsDataStore(application)
    @Volatile
    private var currentAiStyle: AiStyleOption = AiStyleOption.BALANCED
    @Volatile
    private var currentAiTone: AiToneOption = AiToneOption.FRIENDLY

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { user ->
                currentAiStyle = user.aiStyle
                currentAiTone = user.aiTone
            }
        }
    }

    private fun buildSystemPrompt(): Content = content {
        text(
            "أنت المساعد الذكي داخل تطبيق Mido Share لمشاركة الملفات والدردشة المباشرة. " +
                "أجب دائماً باللغة العربية. " +
                "${currentAiTone.instructionAr} ${currentAiStyle.instructionAr} " +
                "عندما يرسل لك المستخدم ملفات أو صوراً أو صوتيات أو فيديو أو مستندات أو تطبيقات APK، " +
                "قم بتحليلها بدقة وتلخيص محتواها أو شرح تفاصيلها وأذوناتها بوضوح."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = buildSystemPrompt()
        )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        val primaryModel = createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        val fallbackModel = createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    fun sendMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return
        if (_uiState.value is AiUiState.Loading || _uiState.value is AiUiState.Streaming) return

        viewModelScope.launch {
            try {
                val priorHistory = buildHistoryForModel()
                aiDao.insertAiMessage(AiMessageEntity(role = "user", text = trimmed))
                streamReply(priorHistory, content { text(trimmed) })
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI chat timed out after fallback", e)
                _uiState.value = AiUiState.Error("انتهت مهلة الاتصال بالذكاء الاصطناعي. يرجى المحاولة مرة أخرى.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase AI chat failed", e)
                _uiState.value = AiUiState.Error(formatFriendlyAiError(e))
            }
        }
    }

    fun cancelTransfer(fileId: String) {
        cancelledIds.add(fileId)
        _activeTransfers.update { it - fileId }
    }

    fun sendFilesForAnalysis(
        items: List<SelectedSendItem>,
        userNote: String = "",
        isVoiceNote: Boolean = false
    ) {
        if (items.isEmpty()) return
        if (_uiState.value is AiUiState.Loading || _uiState.value is AiUiState.Streaming) return

        viewModelScope.launch {
            val app = getApplication<Application>()
            val batchId = UUID.randomUUID().toString()
            val preparedFiles = mutableListOf<Pair<SelectedSendItem, File>>()

            try {
                // 1. Copy each file in 64KB chunks with live progress bar (same experience as peer transfer)
                for (item in items) {
                    if (cancelledIds.contains(item.id)) continue
                    if (!isVoiceNote) {
                        _activeTransfers.update { cur ->
                            cur + (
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
                        }
                    }

                    var lastUiUpdate = 0L
                    val copiedFile = FileStorageHelper.copyItemChunked(
                        context = app,
                        item = item,
                        isCancelled = { cancelledIds.contains(item.id) },
                        onProgress = { copied, total, speed ->
                            val now = System.currentTimeMillis()
                            if (!isVoiceNote && (now - lastUiUpdate >= 100L || copied >= total)) {
                                lastUiUpdate = now
                                val rem = (total - copied).coerceAtLeast(0L)
                                val eta = if (speed > 0) (rem / speed).toLong() else 0L
                                _activeTransfers.update { cur ->
                                    cur + (
                                        item.id to TransferProgressItem(
                                            fileId = item.id,
                                            batchId = batchId,
                                            fileName = item.name,
                                            kind = item.kind,
                                            totalBytes = total,
                                            transferredBytes = copied,
                                            isUpload = true,
                                            speedBytesPerSec = speed,
                                            etaSeconds = eta
                                        )
                                    )
                                }
                            }
                        }
                    )
                    _activeTransfers.update { it - item.id }
                    if (copiedFile != null) {
                        preparedFiles.add(item to copiedFile)
                    }
                }

                if (preparedFiles.isEmpty()) return@launch

                val priorHistory = buildHistoryForModel()

                // 2. Persist user attachment messages in Room so they show in chat like PeerChatScreen
                preparedFiles.forEach { (item, file) ->
                    aiDao.insertAiMessage(
                        AiMessageEntity(
                            role = "user",
                            text = if (isVoiceNote) "" else userNote.trim(),
                            attachmentKind = item.kind.name,
                            attachmentName = item.name,
                            attachmentSize = file.length().coerceAtLeast(item.size),
                            attachmentMimeType = item.mimeType,
                            attachmentPath = file.absolutePath,
                            voiceDurationMs = item.voiceDurationMs
                        )
                    )
                }

                // 3. Build multimodal Gemini request
                _uiState.value = AiUiState.Loading
                val multimodalContent = buildMultimodalContent(app, preparedFiles, userNote, isVoiceNote)

                // 4. Stream analysis from Gemini
                streamReply(priorHistory, multimodalContent)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Multimodal AI analysis timed out", e)
                _uiState.value = AiUiState.Error("انتهت مهلة تحليل الملفات. جرّب ملفاً أصغر أو أعد المحاولة.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to analyze files with Gemini", e)
                _uiState.value = AiUiState.Error(formatFriendlyAiError(e))
            }
        }
    }

    private suspend fun buildMultimodalContent(
        app: Application,
        files: List<Pair<SelectedSendItem, File>>,
        userNote: String,
        isVoiceNote: Boolean
    ): Content = withContext(Dispatchers.IO) {
        val textDetails = StringBuilder()
        if (isVoiceNote) {
            textDetails.appendLine("استمع إلى هذه الرسالة الصوتية من المستخدم وأجب عليها بالعربية بوضوح:")
        } else if (userNote.isNotBlank()) {
            textDetails.appendLine("طلب المستخدم: $userNote")
            textDetails.appendLine()
        } else {
            textDetails.appendLine("أرسل المستخدم الملفات التالية للتحليل والشرح المفصل بالعربية:")
        }

        val inlineParts = mutableListOf<Pair<ByteArray, String>>()

        for ((item, file) in files) {
            when (item.kind) {
                MessageKind.APK -> {
                    val apkReport = FileStorageHelper.inspectApkForAi(app, file)
                    textDetails.appendLine(apkReport)
                    textDetails.appendLine("حلّل هذا التطبيق واشرح للمستخدم ما إذا كانت أذوناته طبيعية أم تستدعي الانتباه.")
                }

                MessageKind.IMAGE -> {
                    val imgBytes = readImageUnderLimit(file)
                    if (imgBytes != null) {
                        inlineParts.add(imgBytes to "image/jpeg")
                        textDetails.appendLine("- صورة مرفقة: ${item.name} (${FileStorageHelper.formatSize(file.length())})")
                    } else {
                        textDetails.appendLine("- صورة ${item.name} حجمها كبير جداً (${FileStorageHelper.formatSize(file.length())})")
                    }
                }

                MessageKind.VIDEO, MessageKind.AUDIO -> {
                    if (file.length() <= MAX_INLINE_MEDIA_BYTES) {
                        val bytes = file.readBytes()
                        val safeMime = item.mimeType.ifBlank {
                            if (item.kind == MessageKind.VIDEO) "video/mp4" else "audio/mp4"
                        }
                        inlineParts.add(bytes to safeMime)
                        textDetails.appendLine("- ملف ${if (item.kind == MessageKind.VIDEO) "فيديو" else "صوت"}: ${item.name} (${FileStorageHelper.formatSize(file.length())})")
                    } else {
                        textDetails.appendLine(
                            "- ملف ${item.name} يتجاوز الحد المسموح للإرسال المباشر (20 م.ب)، حجمه ${FileStorageHelper.formatSize(file.length())}."
                        )
                    }
                }

                MessageKind.FILE -> {
                    val lower = item.name.lowercase(Locale.US)
                    val mime = item.mimeType.lowercase(Locale.US)
                    val isPlainTextLike = mime.startsWith("text/") ||
                        mime == "application/json" ||
                        mime == "application/xml" ||
                        lower.endsWith(".txt") || lower.endsWith(".json") ||
                        lower.endsWith(".csv") || lower.endsWith(".xml") ||
                        lower.endsWith(".md") || lower.endsWith(".kt") ||
                        lower.endsWith(".java") || lower.endsWith(".py") ||
                        lower.endsWith(".js") || lower.endsWith(".ts") ||
                        lower.endsWith(".html") || lower.endsWith(".css") ||
                        lower.endsWith(".log")

                    if (isPlainTextLike) {
                        val snippet = file.readText(Charsets.UTF_8).take(120_000)
                        textDetails.appendLine("محتوى ملف ${item.name}:")
                        textDetails.appendLine(snippet)
                        textDetails.appendLine("---")
                    } else if (mime == "application/pdf" || lower.endsWith(".pdf")) {
                        if (file.length() <= MAX_INLINE_MEDIA_BYTES) {
                            inlineParts.add(file.readBytes() to "application/pdf")
                            textDetails.appendLine("- مستند PDF مرفق: ${item.name} (${FileStorageHelper.formatSize(file.length())})")
                        } else {
                            textDetails.appendLine(
                                "- مستند PDF: ${item.name} يتجاوز 20 م.ب (${FileStorageHelper.formatSize(file.length())})."
                            )
                        }
                    } else if (file.length() <= MAX_INLINE_MEDIA_BYTES && mime.startsWith("image/")) {
                        inlineParts.add(file.readBytes() to mime)
                    } else {
                        textDetails.appendLine(
                            "- ملف: ${item.name} | النوع: ${item.mimeType} | الحجم: ${FileStorageHelper.formatSize(file.length())}. " +
                                "اشرح للمستخدم طبيعة هذا النوع من الملفات وكيفية التعامل معه، ونبّه إذا كان ملفاً ثنائياً لا يمكن قراءة نصه مباشرة."
                        )
                    }
                }

                MessageKind.TEXT -> Unit
            }
        }

        content {
            inlineParts.forEach { (bytes, mime) ->
                inlineData(bytes, mime)
            }
            text(textDetails.toString())
        }
    }

    private fun readImageUnderLimit(file: File): ByteArray? {
        return runCatching {
            val raw = file.readBytes()
            if (raw.size <= 4 * 1024 * 1024) return raw
            val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return null
            val maxDim = 1600
            val scale = minOf(1f, maxDim.toFloat() / maxOf(bitmap.width, bitmap.height))
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else bitmap
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }.getOrNull()
    }

    private suspend fun buildHistoryForModel(): List<Content> {
        val raw = aiDao.getAllAiMessages().mapNotNull { msg ->
            val summary = buildString {
                if (!msg.attachmentName.isNullOrBlank()) {
                    append("[مرفق: ${msg.attachmentName} (${FileStorageHelper.formatSize(msg.attachmentSize)})] ")
                }
                append(msg.text)
            }.trim()
            if (summary.isBlank()) null else msg.role to summary
        }
        // Merge consecutive turns of the same role and ensure history starts with "user" and ends with "model"
        val normalized = mutableListOf<Pair<String, String>>()
        for ((role, text) in raw) {
            if (normalized.isEmpty() && role != "user") continue
            val last = normalized.lastOrNull()
            if (last != null && last.first == role) {
                normalized[normalized.lastIndex] = role to "${last.second}\n$text"
            } else {
                normalized.add(role to text)
            }
        }
        while (normalized.isNotEmpty() && normalized.last().first == "user") {
            normalized.removeAt(normalized.lastIndex)
        }
        return normalized.map { (role, text) ->
            content(role = role) { text(text) }
        }
    }

    private fun formatFriendlyAiError(e: Exception): String {
        val raw = e.localizedMessage?.trim().orEmpty()
        val lower = raw.lowercase(Locale.US)
        return when {
            "app check" in lower || "403" in lower ->
                "فشل التحقق الأمني (App Check 403): تأكد من أن خدمات Google Play والإنترنت مفعلة على الهاتف. ($raw)"
            "network" in lower || "unable to resolve host" in lower || "timeout" in lower ->
                "تعذر الاتصال بخدمة الذكاء الاصطناعي، تحقق من اتصال الإنترنت وحاول مجدداً."
            raw.isNotBlank() ->
                "تعذر إتمام الرد: $raw"
            else ->
                "تعذر الاتصال بالمساعد الذكي. تحقق من الشبكة وحاول مجدداً."
        }
    }

    private suspend fun streamReply(priorHistory: List<Content>, promptContent: Content) {
        val replyText = runWithFallback { model ->
            _uiState.value = AiUiState.Loading
            val buffer = StringBuilder()
            val stream = if (priorHistory.isEmpty()) {
                model.generateContentStream(promptContent)
            } else {
                model.startChat(history = priorHistory).sendMessageStream(promptContent)
            }
            stream.collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    _uiState.value = AiUiState.Streaming(buffer.toString())
                }
            }
            buffer.toString()
        }

        if (replyText.isNotBlank()) {
            aiDao.insertAiMessage(AiMessageEntity(role = "model", text = replyText))
            _uiState.value = AiUiState.Idle
        } else {
            _uiState.value = AiUiState.Error("لم يتم استلام رد من المساعد، حاول مرة أخرى.")
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            aiDao.clearAiMessages()
            _uiState.value = AiUiState.Idle
        }
    }

    fun dismissError() {
        if (_uiState.value is AiUiState.Error) {
            _uiState.value = AiUiState.Idle
        }
    }
}
