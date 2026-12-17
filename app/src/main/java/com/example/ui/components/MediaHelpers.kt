package com.example.ui.components

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.rememberAsyncImagePainter
import com.example.data.FileStorageHelper
import java.io.File

data class AvatarPreset(
    val icon: ImageVector,
    val bgColor: Color
)

val AvatarPresets = listOf(
    AvatarPreset(Icons.Default.RocketLaunch, Color(0xFF0EA5E9)),
    AvatarPreset(Icons.Default.Bolt, Color(0xFF6366F1)),
    AvatarPreset(Icons.Default.Face, Color(0xFF14B8A6)),
    AvatarPreset(Icons.Default.Star, Color(0xFFF59E0B)),
    AvatarPreset(Icons.Default.Pets, Color(0xFFEC4899)),
    AvatarPreset(Icons.Default.Explore, Color(0xFF10B981)),
    AvatarPreset(Icons.Default.SmartToy, Color(0xFF8B5CF6)),
    AvatarPreset(Icons.Default.Favorite, Color(0xFFF43F5E))
)

@Composable
fun UserAvatar(
    avatarIndex: Int,
    avatarUri: String? = null,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val preset = AvatarPresets[avatarIndex.coerceIn(0, AvatarPresets.lastIndex)]
    if (!avatarUri.isNullOrBlank()) {
        Image(
            painter = rememberAsyncImagePainter(model = File(avatarUri).takeIf { it.exists() } ?: avatarUri),
            contentDescription = "صورة الملف الشخصي",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
        )
    } else {
        Surface(
            modifier = modifier.size(size),
            shape = CircleShape,
            color = preset.bgColor
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = preset.icon,
                    contentDescription = "صورة رمزية",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.56f)
                )
            }
        }
    }
}

class VoiceRecorderController(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startMs: Long = 0L

    fun startRecording(): Boolean {
        return runCatching {
            val file = FileStorageHelper.uniqueTargetFile(
                FileStorageHelper.voiceDir(context),
                "voice_${System.currentTimeMillis()}.m4a"
            )
            outputFile = file
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            startMs = System.currentTimeMillis()
            true
        }.getOrDefault(false)
    }

    fun stopRecording(save: Boolean): Pair<File, Long>? {
        val duration = (System.currentTimeMillis() - startMs).coerceAtLeast(500L)
        val file = outputFile
        runCatching {
            recorder?.stop()
        }
        runCatching {
            recorder?.release()
        }
        recorder = null
        outputFile = null
        if (!save || file == null || !file.exists() || file.length() == 0L) {
            file?.delete()
            return null
        }
        return file to duration
    }
}

object SoundEffectsHelper {
    fun playMessageTone(enabled: Boolean) {
        if (!enabled) return
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        }
    }
}

@Composable
fun FullscreenImageDialog(
    imageModel: Any,
    fileName: String,
    canDownload: Boolean,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
        ) {
            Image(
                painter = rememberAsyncImagePainter(model = imageModel),
                contentDescription = fileName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onDismiss)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.6f)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق",
                            tint = Color.White
                        )
                    }
                }
                if (canDownload) {
                    Button(onClick = onDownload) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("تنزيل")
                    }
                }
            }
        }
    }
}

@Composable
fun VideoPlayerDialog(
    videoPathOrUri: String,
    fileName: String,
    canDownload: Boolean,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color.Black
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق الفيديو",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = fileName,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    if (canDownload) {
                        Button(onClick = onDownload) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("تنزيل")
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val uri = remember(videoPathOrUri) {
                        if (videoPathOrUri.startsWith("content://")) {
                            Uri.parse(videoPathOrUri)
                        } else {
                            Uri.fromFile(File(videoPathOrUri))
                        }
                    }
                    var videoViewRef: VideoView? = remember { null }
                    DisposableEffect(Unit) {
                        onDispose {
                            runCatching { videoViewRef?.stopPlayback() }
                        }
                    }
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                videoViewRef = this
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoURI(uri)
                                setOnPreparedListener { mp ->
                                    mp.isLooping = false
                                    start()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp)
                    )
                }
            }
        }
    }
}

class AudioPlayerManager {
    private var player: MediaPlayer? = null
    var currentPlayingId: String? = null
        private set

    fun playOrPause(
        id: String,
        pathOrUri: String,
        context: Context,
        onCompletion: () -> Unit
    ): Boolean {
        if (currentPlayingId == id && player?.isPlaying == true) {
            stop()
            return false
        }
        stop()
        return runCatching {
            val mp = MediaPlayer()
            if (pathOrUri.startsWith("content://")) {
                mp.setDataSource(context, Uri.parse(pathOrUri))
            } else {
                mp.setDataSource(pathOrUri)
            }
            mp.setOnCompletionListener {
                currentPlayingId = null
                onCompletion()
            }
            mp.prepare()
            mp.start()
            player = mp
            currentPlayingId = id
            true
        }.getOrDefault(false)
    }

    fun stop() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        currentPlayingId = null
    }
}
