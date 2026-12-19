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
        val builtIn = BuildConfig.DEFAULT_UPDATE_MANIFEST_URL.trim()
        if (builtIn.isNotEmpty()) return builtIn
        return userConfiguredUrl.trim()
    }

    /**
     * Accepts:
     * - Direct JSON URL: https://raw.githubusercontent.com/.../version.json
     * - GitHub repo URL: https://github.com/owner/repo(.git)
     * - Short GitHub slug: owner/repo
     * Returns candidate raw manifest URLs + optional owner/repo slug for release APK lookup.
     */
    private fun resolveManifestCandidates(input: String): Pair<List<String>, String?> {
        val clean = input.trim().removeSuffix("/")
        if (clean.isEmpty()) return emptyList<String>() to null

        // Direct JSON / raw URL
        if (clean.startsWith("http://") || clean.startsWith("https://")) {
            val githubMatch = Regex("^https?://(?:www\\.)?github\\.com/([^/]+)/([^/]+?)(?:\\.git)?(?:/.*)?$")
                .find(clean)
            if (githubMatch != null) {
                val owner = githubMatch.groupValues[1]
                val repo = githubMatch.groupValues[2]
                return listOf(
                    "https://raw.githubusercontent.com/$owner/$repo/main/version.json",
                    "https://raw.githubusercontent.com/$owner/$repo/master/version.json"
                ) to "$owner/$repo"
            }
            val rawMatch = Regex("^https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/.*")
                .find(clean)
            val slug = rawMatch?.let { "${it.groupValues[1]}/${it.groupValues[2]}" }
            return listOf(clean) to slug
        }

        // Short owner/repo format
        val slugMatch = Regex("^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\\.git)?$").find(clean)
        if (slugMatch != null) {
            val owner = slugMatch.groupValues[1]
            val repo = slugMatch.groupValues[2]
            return listOf(
                "https://raw.githubusercontent.com/$owner/$repo/main/version.json",
                "https://raw.githubusercontent.com/$owner/$repo/master/version.json"
            ) to "$owner/$repo"
        }

        return emptyList<String>() to null
    }

    suspend fun checkRemoteManifest(manifestInput: String): Result<AppUpdateInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (candidates, githubSlug) = resolveManifestCandidates(manifestInput)
                require(candidates.isNotEmpty()) {
                    "أدخل اسم مستودع GitHub مثل username/repo أو رابط version.json يبدأ بـ https://"
                }

                var lastError: String? = null
                var parsedJson: JSONObject? = null

                for (candidate in candidates) {
                    val result = fetchManifestJson(candidate, isGithubApiRaw = false)
                    result.onSuccess { json ->
                        if (parsedJson == null || json.optInt("versionCode", 0) > parsedJson!!.optInt("versionCode", 0)) {
                            parsedJson = json
                        }
                    }.onFailure { err ->
                        lastError = err.message
                    }
                    if ((parsedJson?.optInt("versionCode", 0) ?: 0) > BuildConfig.VERSION_CODE) {
                        break
                    }
                }

                // raw.githubusercontent.com caches responses for up to 5 minutes (max-age=300).
                // If raw returned no update or failed, check the GitHub Contents API directly for fresh data.
                if (githubSlug != null && (parsedJson == null || parsedJson!!.optInt("versionCode", 0) <= BuildConfig.VERSION_CODE)) {
                    val apiUrl = "https://api.github.com/repos/$githubSlug/contents/version.json"
                    fetchManifestJson(apiUrl, isGithubApiRaw = true).onSuccess { apiJson ->
                        if (parsedJson == null || apiJson.optInt("versionCode", 0) > parsedJson!!.optInt("versionCode", 0)) {
                            parsedJson = apiJson
                        }
                    }.onFailure { err ->
                        if (parsedJson == null) lastError = err.message
                    }
                }

                val json = parsedJson ?: error(lastError ?: "تعذر الوصول إلى مستودع التحديثات")
                val remoteCode = json.optInt("versionCode", 0)
                val remoteName = json.optString("versionName", "جديد").ifBlank { "جديد" }

                if (remoteCode <= BuildConfig.VERSION_CODE) {
                    return@runCatching null
                }

                val defaultFallbackUrl = githubSlug?.let { "https://github.com/$it/releases/latest" }
                    ?: BuildConfig.SHARED_APP_URL
                var downloadUrl = json.optString("downloadUrl", "").trim()
                    .ifBlank { defaultFallbackUrl }

                // If linked to GitHub and downloadUrl isn't already a direct APK, prefer latest release .apk asset if published
                if (githubSlug != null && !downloadUrl.endsWith(".apk", ignoreCase = true)) {
                    findLatestGithubApkAsset(githubSlug)?.let { apkUrl ->
                        downloadUrl = apkUrl
                    }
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
                    downloadUrl = downloadUrl,
                    publishedAt = json.optString("publishedAt", "")
                )
            }
        }

    private fun fetchManifestJson(url: String, isGithubApiRaw: Boolean): Result<JSONObject> = runCatching {
        val separator = if ('?' in url) '&' else '?'
        val freshUrl = "$url${separator}_ts=${System.currentTimeMillis()}"
        val request = Request.Builder()
            .url(freshUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
            .header(
                "Accept",
                if (isGithubApiRaw) "application/vnd.github.raw+json" else "application/json"
            )
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("تعذر العثور على ملف التحديث (رمز ${response.code})")
            }
            val body = response.body?.string()?.trim().orEmpty()
            if (!body.startsWith("{")) {
                error("صيغة ملف التحديث غير صالحة (يجب أن يكون JSON)")
            }
            JSONObject(body)
        }
    }

    private fun findLatestGithubApkAsset(slug: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$slug/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val assets = json.optJSONArray("assets") ?: return null
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        return url
                    }
                }
                json.optString("html_url").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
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
