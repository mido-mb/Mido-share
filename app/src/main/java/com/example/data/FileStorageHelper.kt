package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val apkPath: String,
    val apkSize: Long,
    val icon: Drawable?
)

data class SelectedSendItem(
    val id: String,
    val name: String,
    val size: Long,
    val mimeType: String,
    val kind: MessageKind,
    val uri: Uri? = null,
    val localFilePath: String? = null,
    val voiceDurationMs: Long = 0L
)

object FileStorageHelper {

    fun formatSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes بايت"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f ك.ب", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f م.ب", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f ج.ب", gb)
    }

    fun formatSpeed(bytesPerSec: Double): String {
        if (bytesPerSec <= 0) return "0 ك.ب/ث"
        val kb = bytesPerSec / 1024.0
        return if (kb < 1024.0) {
            String.format(Locale.US, "%.0f ك.ب/ث", kb)
        } else {
            String.format(Locale.US, "%.1f م.ب/ث", kb / 1024.0)
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0) return "ثوانٍ..."
        return when {
            seconds < 60 -> "$seconds ثانية"
            else -> "${seconds / 60} د ${seconds % 60} ث"
        }
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val min = totalSec / 60
        val sec = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", min, sec)
    }

    fun receivedDir(context: Context): File {
        val dir = File(context.filesDir, "received")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun voiceDir(context: Context): File {
        val dir = File(context.filesDir, "voice")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun aiAttachmentsDir(context: Context): File {
        val dir = File(context.filesDir, "ai_attachments")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun copyItemChunked(
        context: Context,
        item: SelectedSendItem,
        isCancelled: () -> Boolean,
        onProgress: (bytesCopied: Long, totalBytes: Long, speedBps: Double) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        val target = uniqueTargetFile(aiAttachmentsDir(context), item.name)
        val inputStream = when {
            item.localFilePath != null -> FileInputStream(File(item.localFilePath))
            item.uri != null -> context.contentResolver.openInputStream(item.uri)
            else -> null
        } ?: return@withContext null

        val startTime = System.currentTimeMillis()
        var copied = 0L
        val buffer = ByteArray(65_536) // 64 KB chunks
        try {
            inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        if (isCancelled()) {
                            target.delete()
                            return@withContext null
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        val elapsedSec = ((System.currentTimeMillis() - startTime).coerceAtLeast(1L)) / 1000.0
                        onProgress(copied, item.size.coerceAtLeast(copied), copied / elapsedSec)
                    }
                }
            }
            target
        } catch (_: Exception) {
            target.delete()
            null
        }
    }

    fun inspectApkForAi(context: Context, apkFile: File): String {
        return runCatching {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val flags = PackageManager.GET_PERMISSIONS
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }
            val appInfo = pkgInfo?.applicationInfo?.apply {
                sourceDir = apkFile.absolutePath
                publicSourceDir = apkFile.absolutePath
            }
            val appLabel = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
                ?: apkFile.nameWithoutExtension
            val pkgName = pkgInfo?.packageName ?: "غير معروف"
            val versionName = pkgInfo?.versionName ?: "غير معروف"
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo?.longVersionCode ?: 0L
            } else {
                @Suppress("DEPRECATION")
                pkgInfo?.versionCode?.toLong() ?: 0L
            }
            val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo?.minSdkVersion ?: 0 else 0
            val targetSdk = appInfo?.targetSdkVersion ?: 0
            val permissions = pkgInfo?.requestedPermissions?.toList().orEmpty()

            buildString {
                appendLine("تقرير فحص ملف APK:")
                appendLine("- اسم الملف: ${apkFile.name}")
                appendLine("- اسم التطبيق: $appLabel")
                appendLine("- معرف الحزمة (Package): $pkgName")
                appendLine("- الإصدار: $versionName (Code: $versionCode)")
                appendLine("- الحجم: ${formatSize(apkFile.length())}")
                if (minSdk > 0) appendLine("- أقل إصدار أندرويد (minSdk): $minSdk")
                if (targetSdk > 0) appendLine("- الإصدار المستهدف (targetSdk): $targetSdk")
                appendLine("- عدد الأذونات المطلوبة: ${permissions.size}")
                if (permissions.isNotEmpty()) {
                    appendLine("- أبرز الأذونات:")
                    permissions.take(25).forEach { perm ->
                        appendLine("  • $perm")
                    }
                    if (permissions.size > 25) {
                        appendLine("  • (+ ${permissions.size - 25} أذونات أخرى)")
                    }
                }
            }
        }.getOrElse {
            "ملف APK: ${apkFile.name} (الحجم: ${formatSize(apkFile.length())})"
        }
    }

    fun uniqueTargetFile(dir: File, originalName: String): File {
        val sanitized = originalName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }
        var candidate = File(dir, sanitized)
        if (!candidate.exists()) return candidate
        val dot = sanitized.lastIndexOf('.')
        val base = if (dot > 0) sanitized.substring(0, dot) else sanitized
        val ext = if (dot > 0) sanitized.substring(dot) else ""
        var count = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$count$ext")
            count++
        }
        return candidate
    }

    fun inferKind(name: String, mimeType: String?): MessageKind {
        val lowerName = name.lowercase(Locale.US)
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        return when {
            lowerName.endsWith(".apk") || mime == "application/vnd.android.package-archive" -> MessageKind.APK
            mime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".webp") || lowerName.endsWith(".gif") -> MessageKind.IMAGE
            mime.startsWith("video/") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") ||
                lowerName.endsWith(".webm") || lowerName.endsWith(".mov") -> MessageKind.VIDEO
            mime.startsWith("audio/") || lowerName.endsWith(".mp3") || lowerName.endsWith(".m4a") ||
                lowerName.endsWith(".wav") || lowerName.endsWith(".ogg") -> MessageKind.AUDIO
            else -> MessageKind.FILE
        }
    }

    fun resolveUriMetadata(context: Context, uri: Uri, fallbackKind: MessageKind? = null): SelectedSendItem? {
        val cr = context.contentResolver
        var name = "ملف"
        var size = 0L
        cr.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        if (size <= 0L) {
            runCatching {
                cr.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length > 0) size = afd.length
                }
            }
        }
        val mime = cr.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                name.substringAfterLast('.', "").lowercase(Locale.US)
            )
            ?: "application/octet-stream"
        val kind = fallbackKind ?: inferKind(name, mime)
        return SelectedSendItem(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            size = size.coerceAtLeast(1L),
            mimeType = mime,
            kind = kind,
            uri = uri
        )
    }

    suspend fun loadLauncherApps(context: Context): List<InstalledAppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val seen = HashSet<String>()
        resolveList.mapNotNull { info ->
            val appInfo: ApplicationInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
            if (!seen.add(appInfo.packageName)) return@mapNotNull null
            if (appInfo.packageName == context.packageName) return@mapNotNull null
            val apkFile = File(appInfo.sourceDir)
            if (!apkFile.exists() || !apkFile.canRead()) return@mapNotNull null
            val label = pm.getApplicationLabel(appInfo).toString()
            val icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
            InstalledAppItem(
                packageName = appInfo.packageName,
                appName = label,
                apkPath = apkFile.absolutePath,
                apkSize = apkFile.length(),
                icon = icon
            )
        }.sortedBy { it.appName.lowercase(Locale.getDefault()) }
    }

    suspend fun copyLocalAvatar(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dest = File(context.filesDir, "my_avatar.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            }
            dest.absolutePath
        }.getOrNull()
    }

    suspend fun saveToDownloads(
        context: Context,
        sourcePath: String,
        displayName: String,
        mimeType: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val srcFile = File(sourcePath)
            require(srcFile.exists()) { "الملف غير موجود على الجهاز" }
            val resolvedMime = mimeType ?: "application/octet-stream"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Mido Share")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("تعذر إنشاء الملف في مجلد التنزيلات")
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(srcFile).use { input -> input.copyTo(out) }
                } ?: error("تعذر فتح مجرى الحفظ")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                "Downloads/Mido Share/$displayName"
            } else {
                @Suppress("DEPRECATION")
                val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val targetDir = File(downloads, "Mido Share").apply { mkdirs() }
                val targetFile = uniqueTargetFile(targetDir, displayName)
                srcFile.copyTo(targetFile, overwrite = true)
                targetFile.absolutePath
            }
        }
    }

    fun openFileWithSystem(context: Context, filePath: String, mimeType: String?): Boolean {
        return runCatching {
            val file = File(filePath)
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "فتح باستخدام"))
            true
        }.getOrDefault(false)
    }

    data class AppStorageStats(
        val receivedBytes: Long = 0L,
        val aiAttachmentsBytes: Long = 0L,
        val tempAndVoiceBytes: Long = 0L
    ) {
        val totalBytes: Long get() = receivedBytes + aiAttachmentsBytes + tempAndVoiceBytes
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }

    suspend fun calculateAppStorageStats(context: Context): AppStorageStats = withContext(Dispatchers.IO) {
        AppStorageStats(
            receivedBytes = dirSize(File(context.filesDir, "received")),
            aiAttachmentsBytes = dirSize(File(context.filesDir, "ai_attachments")),
            tempAndVoiceBytes = dirSize(context.cacheDir) + dirSize(File(context.filesDir, "voice"))
        )
    }

    suspend fun clearTemporaryCache(context: Context): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        context.cacheDir?.listFiles()?.forEach { child ->
            freed += dirSize(child)
            child.deleteRecursively()
        }
        freed
    }
}
