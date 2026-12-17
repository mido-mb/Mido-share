package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.ai.AiUiState
import com.example.data.AiMessageEntity
import com.example.data.FileStorageHelper
import com.example.data.MessageKind
import com.example.data.SelectedSendItem
import com.example.ui.components.AudioPlayerManager
import com.example.ui.components.FullscreenImageDialog
import com.example.ui.components.VideoPlayerDialog
import com.example.ui.components.VoiceRecorderController
import com.example.ui.theme.LocalBubbleCornerDp
import com.example.ui.theme.LocalEnterToSend
import com.example.webrtc.TransferProgressItem
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID

private val AiSuggestions = listOf(
    "حلّل لي صورة أو ملفاً",
    "افحص أذونات تطبيق APK",
    "لخّص لي مستند PDF",
    "ما هي مميزات النقل المباشر 5GHz؟"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(
    messages: List<AiMessageEntity>,
    uiState: AiUiState,
    activeTransfers: Map<String, TransferProgressItem>,
    onSend: (String) -> Unit,
    onSendFiles: (List<SelectedSendItem>, String, Boolean) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismissError: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }
    var showFilePicker by remember { mutableStateOf(false) }
    var previewImageMsg by remember { mutableStateOf<AiMessageEntity?>(null) }
    var previewVideoMsg by remember { mutableStateOf<AiMessageEntity?>(null) }

    val voiceRecorder = remember { VoiceRecorderController(context) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }

    val audioPlayer = remember { AudioPlayerManager() }
    var playingAudioId by remember { mutableStateOf<Long?>(null) }

    val listState = rememberLazyListState()
    val isBusy = uiState is AiUiState.Loading || uiState is AiUiState.Streaming

    DisposableEffect(Unit) {
        onDispose {
            audioPlayer.stop()
            if (isRecordingVoice) voiceRecorder.stopRecording(save = false)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (voiceRecorder.startRecording()) {
                isRecordingVoice = true
                recordingSeconds = 0L
            } else {
                Toast.makeText(context, "تعذر بدء التسجيل الصوتي", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "يرجى منح إذن الميكروفون لتسجيل الرسائل الصوتية", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(isRecordingVoice) {
        while (isRecordingVoice) {
            delay(1000L)
            recordingSeconds++
        }
    }

    LaunchedEffect(messages.size, uiState) {
        val total = messages.size + if (uiState is AiUiState.Streaming || uiState is AiUiState.Loading) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem((total - 1).coerceAtLeast(0))
        }
    }

    // Same 6-tab FilePickerSheet + Exact SwipeConfirmPanel as PeerChatScreen!
    if (showFilePicker) {
        FilePickerSheet(
            onConfirmSend = { items ->
                showFilePicker = false
                val note = input.trim()
                input = ""
                onSendFiles(items, note, false)
            },
            onDismiss = { showFilePicker = false }
        )
    }

    previewImageMsg?.let { msg ->
        msg.attachmentPath?.let { path ->
            FullscreenImageDialog(
                imageModel = File(path),
                fileName = msg.attachmentName ?: "صورة",
                canDownload = false,
                onDownload = {},
                onDismiss = { previewImageMsg = null }
            )
        }
    }

    previewVideoMsg?.let { msg ->
        msg.attachmentPath?.let { path ->
            VideoPlayerDialog(
                videoPathOrUri = path,
                fileName = msg.attachmentName ?: "فيديو",
                canDownload = false,
                onDownload = {},
                onDismiss = { previewVideoMsg = null }
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("مسح محادثة الذكاء الاصطناعي") },
            text = { Text("سيتم حذف جميع الرسائل والملفات المحفوظة مع المساعد الذكي على جهازك.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("مسح")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("إلغاء") }
            }
        )
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.img_ai_avatar_1797532505852),
                            contentDescription = "الذكاء الاصطناعي",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "مساعد Mido الذكي",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "يستقبل ويحلل الصور والفيديو والصوت والملفات والتطبيقات",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (messages.isNotEmpty()) {
                        IconButton(
                            onClick = { showClearDialog = true },
                            modifier = Modifier.testTag("ai_clear_button")
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "مسح المحادثة")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Active File Preparation / Upload Progress Cards
            if (activeTransfers.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    activeTransfers.values.forEach { transfer ->
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "جاري تجهيز وإرسال: ${transfer.fileName}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${transfer.percent}% • ${FileStorageHelper.formatSpeed(transfer.speedBytesPerSec)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onCancelTransfer(transfer.fileId) },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("إلغاء")
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { transfer.progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (messages.isEmpty() && uiState is AiUiState.Idle) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillParentMaxWidth()
                                .padding(top = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_ai_avatar_1797532505852),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "أهلاً بك! أرسل أي ملف أو اسألني",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "اضغط + بجانب مربع الكتابة لإرسال الصور أو المستندات أو تطبيقات APK أو الصوت والفيديو بنفس طريقة الإرسال للأصدقاء لتحليلها فوراً.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(20.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(AiSuggestions) { suggestion ->
                                    AssistChip(
                                        onClick = { onSend(suggestion) },
                                        label = { Text(suggestion) }
                                    )
                                }
                            }
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    AiMessageBubble(
                        msg = msg,
                        isUser = isUser,
                        isAudioPlaying = playingAudioId == msg.id,
                        onImageClick = { previewImageMsg = msg },
                        onVideoClick = { previewVideoMsg = msg },
                        onToggleAudio = {
                            val path = msg.attachmentPath ?: return@AiMessageBubble
                            val started = audioPlayer.playOrPause("ai_${msg.id}", path, context) {
                                playingAudioId = null
                            }
                            playingAudioId = if (started) msg.id else null
                        }
                    )
                }

                if (uiState is AiUiState.Loading) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("جاري التحليل والكتابة...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                if (uiState is AiUiState.Streaming) {
                    item {
                        AiTextBubble(text = uiState.partialText, isUser = false)
                    }
                }
            }

            if (uiState is AiUiState.Error) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = uiState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissError) {
                            Text("إغلاق")
                        }
                    }
                }
            }

            // Bottom Input Bar: "+" File Picker + Text Field + Mic / Send
            Surface(
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRecordingVoice) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                voiceRecorder.stopRecording(save = false)
                                isRecordingVoice = false
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "إلغاء التسجيل",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "جاري التسجيل... ${FileStorageHelper.formatDuration(recordingSeconds * 1000)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val result = voiceRecorder.stopRecording(save = true)
                                isRecordingVoice = false
                                if (result != null) {
                                    val (file, durationMs) = result
                                    onSendFiles(
                                        listOf(
                                            SelectedSendItem(
                                                id = UUID.randomUUID().toString(),
                                                name = file.name,
                                                size = file.length(),
                                                mimeType = "audio/mp4",
                                                kind = MessageKind.AUDIO,
                                                localFilePath = file.absolutePath,
                                                voiceDurationMs = durationMs
                                            )
                                        ),
                                        "",
                                        true
                                    )
                                }
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("إرسال للتحليل")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // "+" Button opening the exact same FilePickerSheet + SwipeConfirmPanel
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            IconButton(
                                onClick = { if (!isBusy) showFilePicker = true },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("ai_add_attachment_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "إرسال تطبيقات وملفات للتحليل",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Spacer(Modifier.width(6.dp))

                        val enterToSend = LocalEnterToSend.current
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text("اسأل أو أرفق ملفات عبر + ...") },
                            maxLines = if (enterToSend) 1 else 4,
                            singleLine = enterToSend,
                            keyboardOptions = KeyboardOptions(
                                imeAction = if (enterToSend) ImeAction.Send else ImeAction.Default
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (enterToSend && input.isNotBlank() && !isBusy) {
                                        val prompt = input
                                        input = ""
                                        onSend(prompt)
                                    }
                                }
                            ),
                            enabled = !isBusy,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_input_field")
                        )

                        Spacer(Modifier.width(6.dp))

                        if (input.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = if (!isBusy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                IconButton(
                                    onClick = {
                                        if (input.isNotBlank() && !isBusy) {
                                            val prompt = input
                                            input = ""
                                            onSend(prompt)
                                        }
                                    },
                                    enabled = !isBusy,
                                    modifier = Modifier.testTag("ai_send_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "إرسال",
                                        tint = if (!isBusy) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = if (!isBusy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                IconButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            if (voiceRecorder.startRecording()) {
                                                isRecordingVoice = true
                                                recordingSeconds = 0L
                                            }
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    enabled = !isBusy,
                                    modifier = Modifier.testTag("ai_record_voice_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = "تسجيل رسالة صوتية للذكاء الاصطناعي",
                                        tint = if (!isBusy) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiMessageBubble(
    msg: AiMessageEntity,
    isUser: Boolean,
    isAudioPlaying: Boolean,
    onImageClick: () -> Unit,
    onVideoClick: () -> Unit,
    onToggleAudio: () -> Unit
) {
    val hasAttachment = !msg.attachmentKind.isNullOrBlank()
    if (!hasAttachment) {
        AiTextBubble(text = msg.text, isUser = isUser)
        return
    }

    val bubbleColor = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (isUser) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    val kind = runCatching { MessageKind.valueOf(msg.attachmentKind.orEmpty()) }.getOrDefault(MessageKind.FILE)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.Start else Alignment.End
    ) {
        val bubbleCorner = LocalBubbleCornerDp.current
        val tailCorner = (bubbleCorner / 3f).coerceAtLeast(4.dp)
        Surface(
            shape = RoundedCornerShape(
                topStart = bubbleCorner,
                topEnd = bubbleCorner,
                bottomStart = if (isUser) tailCorner else bubbleCorner,
                bottomEnd = if (isUser) bubbleCorner else tailCorner
            ),
            color = bubbleColor,
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                when (kind) {
                    MessageKind.IMAGE -> {
                        val file = msg.attachmentPath?.let { File(it) }
                        if (file != null && file.exists()) {
                            Image(
                                painter = rememberAsyncImagePainter(model = file),
                                contentDescription = msg.attachmentName ?: "صورة",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onImageClick)
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            text = "${msg.attachmentName ?: "صورة"} • ${FileStorageHelper.formatSize(msg.attachmentSize)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor.copy(alpha = 0.9f)
                        )
                    }

                    MessageKind.VIDEO -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Black.copy(alpha = 0.35f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clickable(onClick = onVideoClick)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.9f)) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "تشغيل الفيديو",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(8.dp)
                                                .size(28.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = msg.attachmentName ?: "فيديو",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    MessageKind.AUDIO -> {
                        if (msg.voiceDurationMs > 0L) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                IconButton(onClick = onToggleAudio) {
                                    Icon(
                                        imageVector = if (isAudioPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "تشغيل الصوت",
                                        tint = textColor
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "رسالة صوتية",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = textColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = FileStorageHelper.formatDuration(msg.voiceDurationMs),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = textColor.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        } else {
                            AiAttachmentRow(Icons.Default.AudioFile, msg, textColor)
                        }
                    }

                    MessageKind.APK -> {
                        AiAttachmentRow(Icons.Default.Android, msg, textColor)
                    }

                    else -> {
                        AiAttachmentRow(Icons.Default.Description, msg, textColor)
                    }
                }

                if (msg.text.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor
                    )
                }
            }
        }
    }
}

@Composable
private fun AiAttachmentRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    msg: AiMessageEntity,
    textColor: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.2f),
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(imageVector = icon, contentDescription = null, tint = textColor)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = msg.attachmentName ?: "ملف",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = FileStorageHelper.formatSize(msg.attachmentSize),
                style = MaterialTheme.typography.bodySmall,
                color = textColor.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun AiTextBubble(text: String, isUser: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.Start else Alignment.End
    ) {
        val bubbleCorner = LocalBubbleCornerDp.current
        val tailCorner = (bubbleCorner / 3f).coerceAtLeast(4.dp)
        Surface(
            shape = RoundedCornerShape(
                topStart = bubbleCorner,
                topEnd = bubbleCorner,
                bottomStart = if (isUser) tailCorner else bubbleCorner,
                bottomEnd = if (isUser) bubbleCorner else tailCorner
            ),
            color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}
