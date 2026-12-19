package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.rememberAsyncImagePainter
import com.example.data.ChatMessageEntity
import com.example.data.FileStorageHelper
import com.example.data.MessageKind
import com.example.data.MessageStatus
import com.example.data.SelectedSendItem
import com.example.ui.components.AudioPlayerManager
import com.example.ui.components.FullscreenImageDialog
import com.example.ui.components.SwipeConfirmPanel
import com.example.ui.components.UserAvatar
import com.example.ui.components.VideoPlayerDialog
import com.example.ui.components.VoiceRecorderController
import com.example.ui.theme.LocalBubbleCornerDp
import com.example.ui.theme.LocalEnterToSend
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusConnecting
import com.example.ui.theme.StatusDisconnected
import com.example.webrtc.ChatProtocolHandler
import com.example.webrtc.ConnectionPhase
import com.example.webrtc.ConnectionUiState
import com.example.webrtc.IncomingFileOffer
import com.example.webrtc.TransferProgressItem
import com.example.webrtc.TransportMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val QuickEmojis = listOf("👍", "❤️", "😂", "😮", "😢", "🔥")
private val EmojiTrayItems = listOf(
    "😀", "😂", "🥰", "😍", "🤩", "😎", "🥳", "😭",
    "🙏", "👍", "👏", "🔥", "❤️", "💙", "✨", "🎉",
    "💯", "🤝", "⚡", "🚀", "📁", "📱", "🎧", "🎬"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeerChatScreen(
    connectionState: ConnectionUiState,
    messages: List<ChatMessageEntity>,
    onSendText: (String, ChatMessageEntity?) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onMarkRead: () -> Unit,
    onToggleReaction: (String, String) -> Unit,
    onEditMessage: (String, String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onSendFiles: (List<SelectedSendItem>, Boolean) -> Unit,
    onAcceptOffer: () -> Unit,
    onRejectOffer: () -> Unit,
    onCancelTransfer: (String) -> Unit,
    onMarkDownloaded: (String) -> Unit,
    onRetryConnection: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenSettings: () -> Unit,
    onBackHome: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var textInput by remember { mutableStateOf("") }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var showFilePicker by remember { mutableStateOf(false) }
    var replyingTo by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var selectedMessageForActions by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    var previewImageMessage by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var previewVideoMessage by remember { mutableStateOf<ChatMessageEntity?>(null) }

    // Voice Recording
    val voiceRecorder = remember { VoiceRecorderController(context) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }

    // Audio playback
    val audioPlayer = remember { AudioPlayerManager() }
    var playingAudioId by remember { mutableStateOf<String?>(null) }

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

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
            if (connectionState.phase == ConnectionPhase.CONNECTED) {
                onMarkRead()
            }
        }
    }

    // Typing debounce
    LaunchedEffect(textInput) {
        if (connectionState.phase == ConnectionPhase.CONNECTED) {
            if (textInput.isNotBlank()) {
                onTypingChanged(true)
                delay(2000L)
                onTypingChanged(false)
            } else {
                onTypingChanged(false)
            }
        }
    }

    // Modals
    if (showFilePicker) {
        FilePickerSheet(
            onConfirmSend = { items ->
                showFilePicker = false
                onSendFiles(items, false)
            },
            onDismiss = { showFilePicker = false }
        )
    }

    previewImageMessage?.let { msg ->
        val model: Any = msg.mediaPath?.let { path ->
            if (path.startsWith("content://")) Uri.parse(path) else File(path)
        } ?: ""
        FullscreenImageDialog(
            imageModel = model,
            fileName = msg.fileName ?: "صورة",
            canDownload = !msg.senderIsMe && !msg.mediaPath.isNullOrBlank(),
            onDownload = {
                scope.launch {
                    val res = FileStorageHelper.saveToDownloads(
                        context,
                        msg.mediaPath.orEmpty(),
                        msg.fileName ?: "image_${System.currentTimeMillis()}.jpg",
                        msg.mimeType
                    )
                    res.onSuccess {
                        onMarkDownloaded(msg.id)
                        Toast.makeText(context, "تم تنزيل الصورة إلى التنزيلات", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(context, it.message ?: "فشل التنزيل", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { previewImageMessage = null }
        )
    }

    previewVideoMessage?.let { msg ->
        VideoPlayerDialog(
            videoPathOrUri = msg.mediaPath.orEmpty(),
            fileName = msg.fileName ?: "فيديو",
            canDownload = !msg.senderIsMe && !msg.mediaPath.isNullOrBlank(),
            onDownload = {
                scope.launch {
                    val res = FileStorageHelper.saveToDownloads(
                        context,
                        msg.mediaPath.orEmpty(),
                        msg.fileName ?: "video_${System.currentTimeMillis()}.mp4",
                        msg.mimeType
                    )
                    res.onSuccess {
                        onMarkDownloaded(msg.id)
                        Toast.makeText(context, "تم تنزيل الفيديو إلى التنزيلات", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(context, it.message ?: "فشل التنزيل", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { previewVideoMessage = null }
        )
    }

    selectedMessageForActions?.let { msg ->
        ModalBottomSheet(onDismissRequest = { selectedMessageForActions = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                // Quick Emoji Reactions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    QuickEmojis.forEach { emoji ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(48.dp)
                                .clickable {
                                    onToggleReaction(msg.id, emoji)
                                    selectedMessageForActions = null
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emoji, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                HorizontalDivider()

                ActionRow(Icons.AutoMirrored.Filled.Reply, "رد على الرسالة") {
                    replyingTo = msg
                    editingMessage = null
                    selectedMessageForActions = null
                }
                if (msg.text.isNotBlank() && !msg.isDeleted) {
                    ActionRow(Icons.Default.ContentCopy, "نسخ النص") {
                        clipboard.setText(AnnotatedString(msg.text))
                        Toast.makeText(context, "تم النسخ", Toast.LENGTH_SHORT).show()
                        selectedMessageForActions = null
                    }
                }
                if (msg.senderIsMe && !msg.isDeleted && msg.kind == MessageKind.TEXT.name) {
                    ActionRow(Icons.Default.Edit, "تعديل الرسالة") {
                        editingMessage = msg
                        replyingTo = null
                        textInput = msg.text
                        selectedMessageForActions = null
                    }
                }
                if (msg.senderIsMe && !msg.isDeleted) {
                    ActionRow(Icons.Default.Delete, "حذف الرسالة", isDestructive = true) {
                        onDeleteMessage(msg.id)
                        selectedMessageForActions = null
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = { Text("قطع الاتصال") },
            text = { Text("هل تريد إنهاء الاتصال مع ${connectionState.peerName} والعودة للرئيسية؟") },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectConfirm = false
                        onDisconnect()
                        onBackHome()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("قطع الاتصال")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectConfirm = false }) { Text("إلغاء") }
            }
        )
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBackHome) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "الرئيسية")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(
                            avatarIndex = connectionState.peerAvatarIndex,
                            size = 40.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = connectionState.peerName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val modeBadge = if (connectionState.transportMode == TransportMode.WIFI_DIRECT_5GHZ) {
                                    "Wi-Fi Direct ${connectionState.wifiBandLabel}"
                                } else {
                                    "WebRTC"
                                }
                                val (dotColor, statusText) = when {
                                    connectionState.peerIsTyping -> StatusConnected to "قاعد يكتب…"
                                    connectionState.phase == ConnectionPhase.CONNECTED -> StatusConnected to "متصل الآن • $modeBadge"
                                    connectionState.phase == ConnectionPhase.RECONNECTING -> StatusConnecting to "جاري إعادة الاتصال..."
                                    else -> StatusDisconnected to "منقطع"
                                }
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (connectionState.peerIsTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("chat_settings_button")
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "الإعدادات")
                    }
                    IconButton(
                        onClick = { showDisconnectConfirm = true },
                        modifier = Modifier.testTag("chat_disconnect_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.LinkOff,
                            contentDescription = "قطع الاتصال",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Disconnection Warning Banner
                if (connectionState.phase == ConnectionPhase.DISCONNECTED ||
                    connectionState.phase == ConnectionPhase.ERROR
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = connectionState.errorMessage ?: "انقطع الاتصال بالطرف الآخر",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = onRetryConnection,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("إعادة المحاولة")
                            }
                        }
                    }
                }

                // Waiting for peer acceptance banner
                if (connectionState.waitingForPeerAcceptBatchId != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "تم إرسال الطلب... بانتظار موافقة ${connectionState.peerName} على استلام الملفات",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }

                // Active Transfers Progress Cards (skip APKs already displayed inside their chat bubble)
                val topActiveTransfers = remember(connectionState.activeTransfers, messages) {
                    val messageIds = messages.mapTo(HashSet()) { it.id }
                    connectionState.activeTransfers.values.filter { transfer ->
                        transfer.kind != MessageKind.APK || transfer.fileId !in messageIds
                    }
                }
                if (topActiveTransfers.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        topActiveTransfers.forEach { transfer ->
                            TransferProgressCard(
                                item = transfer,
                                onCancel = { onCancelTransfer(transfer.fileId) }
                            )
                        }
                    }
                }

                // Messages List
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (messages.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillParentMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "تم الاتصال بنجاح!\nابدأ المحادثة أو اضغط + لإرسال التطبيقات والملفات",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    items(messages, key = { it.id }) { msg ->
                        ChatBubbleItem(
                            msg = msg,
                            activeTransfer = connectionState.activeTransfers[msg.id],
                            isAudioPlaying = playingAudioId == msg.id,
                            onCancelTransfer = { onCancelTransfer(msg.id) },
                            onLongPress = { selectedMessageForActions = msg },
                            onImageClick = { previewImageMessage = msg },
                            onVideoClick = { previewVideoMessage = msg },
                            onToggleAudio = {
                                val path = msg.mediaPath ?: return@ChatBubbleItem
                                val started = audioPlayer.playOrPause(msg.id, path, context) {
                                    playingAudioId = null
                                }
                                playingAudioId = if (started) msg.id else null
                            },
                            onDownloadFile = {
                                val path = msg.mediaPath ?: return@ChatBubbleItem
                                scope.launch {
                                    val res = FileStorageHelper.saveToDownloads(
                                        context,
                                        path,
                                        msg.fileName ?: "file",
                                        msg.mimeType
                                    )
                                    res.onSuccess { dest ->
                                        onMarkDownloaded(msg.id)
                                        Toast.makeText(context, "تم الحفظ في: $dest", Toast.LENGTH_LONG).show()
                                    }.onFailure {
                                        Toast.makeText(context, it.message ?: "تعذر حفظ الملف", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onOpenFile = {
                                val path = msg.mediaPath ?: return@ChatBubbleItem
                                if (!FileStorageHelper.openFileWithSystem(context, path, msg.mimeType)) {
                                    Toast.makeText(context, "لا يوجد تطبيق مناسب لفتح هذا الملف", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }

                // Reply / Edit Preview Banner
                AnimatedVisibility(visible = replyingTo != null || editingMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (editingMessage != null) Icons.Default.Edit else Icons.AutoMirrored.Filled.Reply,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (editingMessage != null) "تعديل الرسالة"
                                    else "رد على ${if (replyingTo?.senderIsMe == true) "نفسك" else connectionState.peerName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = (editingMessage?.text ?: replyingTo?.text)
                                        ?.ifBlank { replyingTo?.fileName ?: "ملف" }
                                        .orEmpty(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            IconButton(
                                onClick = {
                                    replyingTo = null
                                    if (editingMessage != null) {
                                        editingMessage = null
                                        textInput = ""
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "إلغاء")
                            }
                        }
                    }
                }

                // Emoji Tray
                AnimatedVisibility(visible = showEmojiPicker) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(EmojiTrayItems) { emoji ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable { textInput += emoji }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(emoji, style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Chat Input Bar (or Active Voice Recording Bar)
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
                                            true
                                        )
                                    }
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("إرسال الصوت")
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
                            // "+" Button for Apps & Files
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                IconButton(
                                    onClick = { showFilePicker = true },
                                    modifier = Modifier.testTag("chat_add_attachment_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "إرسال تطبيقات وملفات",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Spacer(Modifier.width(6.dp))

                            val enterToSend = LocalEnterToSend.current
                            OutlinedTextField(
                                value = textInput,
                                onValueChange = { textInput = it },
                                placeholder = { Text("اكتب رسالة...") },
                                maxLines = if (enterToSend) 1 else 4,
                                singleLine = enterToSend,
                                keyboardOptions = KeyboardOptions(
                                    imeAction = if (enterToSend) ImeAction.Send else ImeAction.Default
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (enterToSend && textInput.isNotBlank()) {
                                            val curEdit = editingMessage
                                            if (curEdit != null) {
                                                onEditMessage(curEdit.id, textInput)
                                                editingMessage = null
                                            } else {
                                                onSendText(textInput, replyingTo)
                                                replyingTo = null
                                            }
                                            textInput = ""
                                            showEmojiPicker = false
                                        }
                                    }
                                ),
                                shape = RoundedCornerShape(24.dp),
                                trailingIcon = {
                                    IconButton(onClick = { showEmojiPicker = !showEmojiPicker }) {
                                        Icon(
                                            imageVector = Icons.Default.EmojiEmotions,
                                            contentDescription = "إيموجي",
                                            tint = if (showEmojiPicker) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chat_message_input")
                            )

                            Spacer(Modifier.width(6.dp))

                            if (textInput.isNotBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    IconButton(
                                        onClick = {
                                            val curEdit = editingMessage
                                            if (curEdit != null) {
                                                onEditMessage(curEdit.id, textInput)
                                                editingMessage = null
                                            } else {
                                                onSendText(textInput, replyingTo)
                                                replyingTo = null
                                            }
                                            textInput = ""
                                            showEmojiPicker = false
                                        },
                                        modifier = Modifier.testTag("chat_send_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Send,
                                            contentDescription = "إرسال",
                                            tint = Color.White
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary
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
                                        modifier = Modifier.testTag("chat_record_voice_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Mic,
                                            contentDescription = "تسجيل رسالة صوتية",
                                            tint = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Receiver Incoming File Offer Overlay with EXACT Swipe-to-Accept Bar
            connectionState.pendingIncomingOffer?.let { offer ->
                IncomingOfferOverlay(
                    offer = offer,
                    peerName = connectionState.peerName,
                    onAccept = onAcceptOffer,
                    onReject = onRejectOffer,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

@Composable
private fun IncomingOfferOverlay(
    offer: IncomingFileOffer,
    peerName: String,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 16.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(20.dp)
        ) {
            Text(
                text = "يريد $peerName إرسال ${offer.files.size} ملف",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "الحجم الكلي: ${FileStorageHelper.formatSize(offer.totalSize)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))

            offer.files.take(4).forEach { file ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "• ${file.name}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = FileStorageHelper.formatSize(file.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (offer.files.size > 4) {
                Text(
                    text = "+ ${offer.files.size - 4} ملفات أخرى",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(16.dp))

            // EXACT Receiver Swipe Bar: Reject button above (same width & height), Swipe Right-to-Left below
            SwipeConfirmPanel(
                swipeLabel = "اسحب للقبول",
                cancelButtonLabel = "رفض",
                onConfirm = onAccept,
                onCancel = onReject,
                trackTestTag = "receiver_swipe_accept_bar",
                cancelTestTag = "receiver_reject_button"
            )
        }
    }
}

@Composable
private fun TransferProgressCard(
    item: TransferProgressItem,
    onCancel: () -> Unit
) {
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
                        text = "${if (item.isUpload) "جاري إرسال" else "جاري استقبال"}: ${item.fileName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.percent}% • ${FileStorageHelper.formatSpeed(item.speedBytesPerSec)} • متبقي ${FileStorageHelper.formatEta(item.etaSeconds)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("إلغاء")
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubbleItem(
    msg: ChatMessageEntity,
    activeTransfer: TransferProgressItem?,
    isAudioPlaying: Boolean,
    onCancelTransfer: () -> Unit,
    onLongPress: () -> Unit,
    onImageClick: () -> Unit,
    onVideoClick: () -> Unit,
    onToggleAudio: () -> Unit,
    onDownloadFile: () -> Unit,
    onOpenFile: () -> Unit
) {
    val isMe = msg.senderIsMe
    val bubbleColor = if (isMe) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = if (isMe) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    val reactions = remember(msg.reactionsJson) { ChatProtocolHandler.parseReactionsMap(msg.reactionsJson) }
    val timeStr = remember(msg.timestamp) {
        SimpleDateFormat("hh:mm a", Locale("ar")).format(Date(msg.timestamp))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMe) Alignment.Start else Alignment.End
    ) {
        val bubbleCorner = LocalBubbleCornerDp.current
        val tailCorner = (bubbleCorner / 3f).coerceAtLeast(4.dp)
        Surface(
            shape = RoundedCornerShape(
                topStart = bubbleCorner,
                topEnd = bubbleCorner,
                bottomStart = if (isMe) tailCorner else bubbleCorner,
                bottomEnd = if (isMe) bubbleCorner else tailCorner
            ),
            color = bubbleColor,
            shadowElevation = 1.dp,
            modifier = Modifier
                .widthIn(max = 310.dp)
                .combinedClickable(
                    onClick = {},
                    onLongClick = onLongPress
                )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                // Quoted Reply Block
                if (!msg.replyToText.isNullOrBlank() && !msg.isDeleted) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMe) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = msg.replyToSender ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isMe) Color.White else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = msg.replyToText,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = textColor
                            )
                        }
                    }
                }

                if (msg.isDeleted) {
                    Text(
                        text = "تم حذف هذه الرسالة",
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = textColor.copy(alpha = 0.78f)
                    )
                } else {
                    val kind = runCatching { MessageKind.valueOf(msg.kind) }.getOrDefault(MessageKind.TEXT)
                    when (kind) {
                        MessageKind.TEXT -> {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = textColor
                            )
                        }
                        MessageKind.IMAGE -> {
                            val model: Any? = msg.mediaPath?.let { path ->
                                if (path.startsWith("content://")) Uri.parse(path) else File(path)
                            }
                            if (model != null) {
                                Image(
                                    painter = rememberAsyncImagePainter(model = model),
                                    contentDescription = msg.fileName ?: "صورة",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(onClick = onImageClick)
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                            FileAttachmentFooter(
                                msg = msg,
                                textColor = textColor,
                                isMe = isMe,
                                onDownload = onDownloadFile,
                                onOpen = onImageClick
                            )
                        }
                        MessageKind.VIDEO -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Black.copy(alpha = 0.3f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(130.dp)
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
                                                    .padding(10.dp)
                                                    .size(32.dp)
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "اضغط لمعاينة الفيديو",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            FileAttachmentFooter(
                                msg = msg,
                                textColor = textColor,
                                isMe = isMe,
                                onDownload = onDownloadFile,
                                onOpen = onVideoClick
                            )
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
                                GenericFileBubbleContent(
                                    icon = Icons.Default.AudioFile,
                                    msg = msg,
                                    textColor = textColor,
                                    isMe = isMe,
                                    onDownload = onDownloadFile,
                                    onOpen = onOpenFile
                                )
                            }
                        }
                        MessageKind.APK -> {
                            ApkChatBubbleContent(
                                msg = msg,
                                activeTransfer = activeTransfer,
                                textColor = textColor,
                                isMe = isMe,
                                onCancelTransfer = onCancelTransfer,
                                onDownload = onDownloadFile,
                                onOpen = onOpenFile
                            )
                        }
                        MessageKind.FILE -> {
                            GenericFileBubbleContent(
                                icon = Icons.Default.Description,
                                msg = msg,
                                textColor = textColor,
                                isMe = isMe,
                                onDownload = onDownloadFile,
                                onOpen = onOpenFile
                            )
                        }
                    }
                }

                // Timestamp + Edited + Ticks
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (msg.isEdited && !msg.isDeleted) {
                        Text(
                            text = "معدّلة",
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.75f)
                        )
                    }
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.78f)
                    )
                    if (isMe) {
                        val status = runCatching { MessageStatus.valueOf(msg.status) }
                            .getOrDefault(MessageStatus.SENT)
                        val (tickIcon, tickTint) = when (status) {
                            MessageStatus.SENDING -> Icons.Default.Schedule to textColor.copy(alpha = 0.7f)
                            MessageStatus.SENT -> Icons.Default.Done to textColor.copy(alpha = 0.85f)
                            MessageStatus.DELIVERED -> Icons.Default.DoneAll to textColor.copy(alpha = 0.85f)
                            MessageStatus.READ -> Icons.Default.DoneAll to MaterialTheme.colorScheme.primaryContainer
                            MessageStatus.FAILED -> Icons.Default.ErrorOutline to MaterialTheme.colorScheme.errorContainer
                            MessageStatus.CANCELLED -> Icons.Default.Close to textColor.copy(alpha = 0.75f)
                        }
                        Icon(
                            imageVector = tickIcon,
                            contentDescription = status.name,
                            tint = tickTint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        // Reaction Chips
        if (reactions.isNotEmpty() && !msg.isDeleted) {
            Row(
                modifier = Modifier.padding(top = 3.dp, start = 6.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                reactions.values.distinct().forEach { emoji ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 2.dp
                    ) {
                        Text(
                            text = emoji,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkChatBubbleContent(
    msg: ChatMessageEntity,
    activeTransfer: TransferProgressItem?,
    textColor: Color,
    isMe: Boolean,
    onCancelTransfer: () -> Unit,
    onDownload: () -> Unit,
    onOpen: () -> Unit
) {
    val status = runCatching { MessageStatus.valueOf(msg.status) }.getOrDefault(MessageStatus.SENT)
    val totalBytes = activeTransfer?.totalBytes?.takeIf { it > 0L } ?: msg.fileSize
    val badgeBg = if (isMe) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer
    val badgeTint = if (isMe) Color.White else MaterialTheme.colorScheme.primary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = badgeBg,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Android,
                    contentDescription = "تطبيق",
                    tint = badgeTint,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = msg.fileName ?: "تطبيق.apk",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "تطبيق • ${FileStorageHelper.formatSize(totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = textColor.copy(alpha = 0.85f)
            )
        }
        if (activeTransfer != null) {
            IconButton(
                onClick = onCancelTransfer,
                modifier = Modifier.testTag("apk_cancel_button_${msg.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "إلغاء نقل التطبيق",
                    tint = textColor
                )
            }
        }
    }

    Spacer(Modifier.height(10.dp))

    when {
        activeTransfer != null -> {
            val animatedProgress by animateFloatAsState(
                targetValue = activeTransfer.progress,
                animationSpec = tween(durationMillis = 120),
                label = "apk_progress"
            )
            val progressColor = if (isMe) Color.White else MaterialTheme.colorScheme.primary
            val trackColor = if (isMe) {
                Color.White.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            }
            val labelText = when {
                activeTransfer.transferredBytes <= 0L && isMe -> "جاري بدء الإرسال..."
                activeTransfer.transferredBytes <= 0L && !isMe -> "جاري بدء الاستقبال..."
                isMe -> "جاري إرسال التطبيق..."
                else -> "جاري استقبال التطبيق..."
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor
                )
                Text(
                    text = "${activeTransfer.percent}%",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                color = progressColor,
                trackColor = trackColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .testTag("apk_transfer_progress_${msg.id}")
            )
            Spacer(Modifier.height(6.dp))
            val detailText = buildString {
                append(FileStorageHelper.formatSize(activeTransfer.transferredBytes))
                append(" / ")
                append(FileStorageHelper.formatSize(totalBytes))
                if (activeTransfer.speedBytesPerSec > 0.0) {
                    append(" • ")
                    append(FileStorageHelper.formatSpeed(activeTransfer.speedBytesPerSec))
                }
                if (activeTransfer.etaSeconds > 0L) {
                    append(" • متبقي ")
                    append(FileStorageHelper.formatEta(activeTransfer.etaSeconds))
                }
            }
            Text(
                text = detailText,
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.9f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        status == MessageStatus.FAILED -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = if (isMe) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isMe) "فشل إرسال التطبيق" else "فشل استقبال التطبيق",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isMe) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.error
                )
            }
        }

        status == MessageStatus.CANCELLED -> {
            Text(
                text = "تم إلغاء نقل التطبيق",
                style = MaterialTheme.typography.bodySmall,
                fontStyle = FontStyle.Italic,
                color = textColor.copy(alpha = 0.85f)
            )
        }

        !isMe && !msg.mediaPath.isNullOrBlank() -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onDownload,
                    modifier = Modifier.height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (msg.isDownloadedToDevice) "تم التنزيل" else "تنزيل")
                }
                OutlinedButton(
                    onClick = onOpen,
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("تثبيت")
                }
            }
        }

        isMe && status == MessageStatus.SENDING -> {
            LinearProgressIndicator(
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.28f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "جاري تجهيز الإرسال...",
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.9f)
            )
        }

        else -> {
            Text(
                text = if (isMe) "تم إرسال التطبيق بنجاح" else "جاري تجهيز التطبيق...",
                style = MaterialTheme.typography.bodySmall,
                color = textColor.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GenericFileBubbleContent(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    msg: ChatMessageEntity,
    textColor: Color,
    isMe: Boolean,
    onDownload: () -> Unit,
    onOpen: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isMe) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isMe) Color.White else MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = msg.fileName ?: "ملف",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = FileStorageHelper.formatSize(msg.fileSize),
                style = MaterialTheme.typography.bodySmall,
                color = textColor.copy(alpha = 0.85f)
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    FileAttachmentFooter(
        msg = msg,
        textColor = textColor,
        isMe = isMe,
        onDownload = onDownload,
        onOpen = onOpen
    )
}

@Composable
private fun FileAttachmentFooter(
    msg: ChatMessageEntity,
    textColor: Color,
    isMe: Boolean,
    onDownload: () -> Unit,
    onOpen: () -> Unit
) {
    if (!isMe && !msg.mediaPath.isNullOrBlank()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onDownload,
                modifier = Modifier.height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (msg.isDownloadedToDevice) "تم التنزيل" else "تنزيل")
            }
            OutlinedButton(
                onClick = onOpen,
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("فتح")
            }
        }
    } else {
        Text(
            text = "${msg.fileName ?: "ملف"} • ${FileStorageHelper.formatSize(msg.fileSize)}",
            style = MaterialTheme.typography.bodySmall,
            color = textColor.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
