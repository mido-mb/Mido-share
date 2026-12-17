package com.example.update

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val mandatory: Boolean,
    val title: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val publishedAt: String,
    val isPeerUpdate: Boolean = false
)

data class UpdateUiState(
    val isChecking: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val dismissedVersionCode: Int = 0,
    val lastCheckMessage: String? = null,
    val isPreviewMode: Boolean = false
) {
    val shouldShowUpdateScreen: Boolean
        get() {
            val upd = availableUpdate ?: return false
            if (isPreviewMode || upd.mandatory) return true
            return upd.versionCode != dismissedVersionCode
        }
}

object UpdateManager {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun resolveEffectiveUrl(userConfiguredUrl: String): String {
        val custom = userConfiguredUrl.trim()
        if (custom.isNotEmpty()) return custom
        return BuildConfig.DEFAULT_UPDATE_MANIFEST_URL.trim()
    }

    suspend fun checkRemoteManifest(manifestUrl: String): Result<AppUpdateInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = manifestUrl.trim()
                require(trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    "يرجى إدخال رابط تحديث صالح يبدأ بـ https://"
                }
                val separator = if ('?' in trimmed) '&' else '?'
                val freshUrl = "$trimmed${separator}_ts=${System.currentTimeMillis()}"

                val request = Request.Builder()
                    .url(freshUrl)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Accept", "application/json")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("تعذر الوصول إلى خادم التحديثات (رمز ${response.code})")
                    }
                    val body = response.body?.string()?.trim().orEmpty()
                    require(body.startsWith("{")) { "صيغة ملف التحديث غير صالحة (يجب أن يكون JSON)" }

                    val json = JSONObject(body)
                    val remoteCode = json.optInt("versionCode", 0)
                    val remoteName = json.optString("versionName", "جديد").ifBlank { "جديد" }

                    if (remoteCode <= BuildConfig.VERSION_CODE) {
                        return@runCatching null
                    }

                    AppUpdateInfo(
                        versionCode = remoteCode,
                        versionName = remoteName,
                        mandatory = json.optBoolean("mandatory", true),
                        title = json.optString("title", "تحديث جديد متوفر لـ Mido Share")
                            .ifBlank { "تحديث جديد متوفر لـ Mido Share" },
                        releaseNotes = json.optString(
                            "releaseNotes",
                            "يتضمن هذا التحديث ميزات جديدة وتحسينات في الأداء والاستقرار."
                        ),
                        downloadUrl = json.optString("downloadUrl", BuildConfig.SHARED_APP_URL)
                            .ifBlank { BuildConfig.SHARED_APP_URL },
                        publishedAt = json.optString("publishedAt", "")
                    )
                }
            }
        }

    fun createSamplePreview(): AppUpdateInfo = AppUpdateInfo(
        versionCode = BuildConfig.VERSION_CODE + 1,
        versionName = "${BuildConfig.VERSION_NAME}.1",
        mandatory = true,
        title = "تحديث مباشر جديد متوفر الآن",
        releaseNotes = "• ميزات وتحسينات جديدة في Mido Share\n• تحسين سرعة النقل عبر Wi-Fi Direct 5GHz\n• تحديث فوري للإصدارات الأقدم فور نشر النسخة الجديدة",
        downloadUrl = BuildConfig.SHARED_APP_URL,
        publishedAt = "اليوم"
    )
}
