package com.example.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "mido_share_settings")

enum class FontSizeOption(val key: String, val labelAr: String, val scale: Float) {
    SMALL("small", "صغير", 0.88f),
    MEDIUM("medium", "متوسط", 1.0f),
    LARGE("large", "كبير", 1.12f),
    EXTRA_LARGE("xlarge", "كبير جداً", 1.24f);

    companion object {
        fun fromKey(key: String?): FontSizeOption =
            entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}

enum class BubbleStyleOption(val key: String, val labelAr: String, val cornerDp: Int) {
    ROUNDED("rounded", "ناعم دائري", 20),
    CLASSIC("classic", "كلاسيكي", 14),
    SHARP("sharp", "عصري حاد", 6);

    companion object {
        fun fromKey(key: String?): BubbleStyleOption =
            entries.firstOrNull { it.key == key } ?: ROUNDED
    }
}

enum class DefaultTransportOption(val key: String, val labelAr: String) {
    WIFI_DIRECT_5GHZ("wifi_5g", "Wi-Fi Direct 5GHz"),
    WEBRTC_INTERNET("webrtc", "إنترنت WebRTC");

    companion object {
        fun fromKey(key: String?): DefaultTransportOption =
            entries.firstOrNull { it.key == key } ?: WIFI_DIRECT_5GHZ
    }
}

enum class AiStyleOption(val key: String, val labelAr: String, val instructionAr: String) {
    BALANCED("balanced", "متوازن", "قدّم إجابات متوازنة وواضحة ومفيدة."),
    CONCISE("concise", "مختصر وسريع", "اختصر الإجابات في نقاط مركزة ومباشرة بدون إطالة."),
    DETAILED("detailed", "مفصل وشامل", "قدّم شرحاً مفصلاً مع نقاط منظمة وأمثلة عملية.");

    companion object {
        fun fromKey(key: String?): AiStyleOption =
            entries.firstOrNull { it.key == key } ?: BALANCED
    }
}

enum class AiToneOption(val key: String, val labelAr: String, val instructionAr: String) {
    FRIENDLY("friendly", "ودود ومبسط", "استخدم لغة عربية بسيطة وودودة وقريبة من المستخدم."),
    FORMAL("formal", "فصحى احترافية", "استخدم اللغة العربية الفصحى السليمة بأسلوب احترافي.");

    companion object {
        fun fromKey(key: String?): AiToneOption =
            entries.firstOrNull { it.key == key } ?: FRIENDLY
    }
}

data class UserSettings(
    val userName: String = Build.MODEL.takeIf { it.isNotBlank() } ?: "مستخدم Mido",
    val userBio: String = "متاح للمشاركة السريعة عبر Mido Share",
    val avatarIndex: Int = 0,
    val avatarUri: String? = null,
    val darkMode: Boolean = false,
    val dynamicColors: Boolean = false,
    val accentColorKey: String = "sky",
    val fontSize: FontSizeOption = FontSizeOption.MEDIUM,
    val bubbleStyle: BubbleStyleOption = BubbleStyleOption.ROUNDED,
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val showTypingIndicator: Boolean = true,
    val sendReadReceipts: Boolean = true,
    val enterToSend: Boolean = false,
    val defaultTransport: DefaultTransportOption = DefaultTransportOption.WIFI_DIRECT_5GHZ,
    val autoAcceptIncoming: Boolean = false,
    val autoSaveReceivedMedia: Boolean = false,
    val keepScreenOnDuringTransfer: Boolean = true,
    val aiStyle: AiStyleOption = AiStyleOption.BALANCED,
    val aiTone: AiToneOption = AiToneOption.FRIENDLY,
    val autoCheckUpdates: Boolean = true,
    val updateManifestUrl: String = ""
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_BIO = stringPreferencesKey("user_bio")
        val AVATAR_INDEX = intPreferencesKey("avatar_index")
        val AVATAR_URI = stringPreferencesKey("avatar_uri")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val FONT_SIZE = stringPreferencesKey("font_size")
        val BUBBLE_STYLE = stringPreferencesKey("bubble_style")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val SHOW_TYPING = booleanPreferencesKey("show_typing_indicator")
        val SEND_READ_RECEIPTS = booleanPreferencesKey("send_read_receipts")
        val ENTER_TO_SEND = booleanPreferencesKey("enter_to_send")
        val DEFAULT_TRANSPORT = stringPreferencesKey("default_transport")
        val AUTO_ACCEPT_INCOMING = booleanPreferencesKey("auto_accept_incoming")
        val AUTO_SAVE_MEDIA = booleanPreferencesKey("auto_save_received_media")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val AI_STYLE = stringPreferencesKey("ai_style")
        val AI_TONE = stringPreferencesKey("ai_tone")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val UPDATE_MANIFEST_URL = stringPreferencesKey("update_manifest_url")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val defaultName = Build.MODEL.takeIf { it.isNotBlank() } ?: "مستخدم Mido"
        UserSettings(
            userName = prefs[Keys.USER_NAME]?.takeIf { it.isNotBlank() } ?: defaultName,
            userBio = prefs[Keys.USER_BIO]?.takeIf { it.isNotBlank() }
                ?: "متاح للمشاركة السريعة عبر Mido Share",
            avatarIndex = prefs[Keys.AVATAR_INDEX] ?: 0,
            avatarUri = prefs[Keys.AVATAR_URI],
            darkMode = prefs[Keys.DARK_MODE] ?: false,
            dynamicColors = prefs[Keys.DYNAMIC_COLORS] ?: false,
            accentColorKey = prefs[Keys.ACCENT_COLOR] ?: "sky",
            fontSize = FontSizeOption.fromKey(prefs[Keys.FONT_SIZE]),
            bubbleStyle = BubbleStyleOption.fromKey(prefs[Keys.BUBBLE_STYLE]),
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            showTypingIndicator = prefs[Keys.SHOW_TYPING] ?: true,
            sendReadReceipts = prefs[Keys.SEND_READ_RECEIPTS] ?: true,
            enterToSend = prefs[Keys.ENTER_TO_SEND] ?: false,
            defaultTransport = DefaultTransportOption.fromKey(prefs[Keys.DEFAULT_TRANSPORT]),
            autoAcceptIncoming = prefs[Keys.AUTO_ACCEPT_INCOMING] ?: false,
            autoSaveReceivedMedia = prefs[Keys.AUTO_SAVE_MEDIA] ?: false,
            keepScreenOnDuringTransfer = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            aiStyle = AiStyleOption.fromKey(prefs[Keys.AI_STYLE]),
            aiTone = AiToneOption.fromKey(prefs[Keys.AI_TONE]),
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            updateManifestUrl = prefs[Keys.UPDATE_MANIFEST_URL] ?: ""
        )
    }

    suspend fun updateUserName(name: String) {
        context.dataStore.edit { it[Keys.USER_NAME] = name.trim().ifBlank { "مستخدم Mido" } }
    }

    suspend fun updateUserBio(bio: String) {
        context.dataStore.edit {
            it[Keys.USER_BIO] = bio.trim().ifBlank { "متاح للمشاركة السريعة عبر Mido Share" }
        }
    }

    suspend fun updateAvatarIndex(index: Int) {
        context.dataStore.edit {
            it[Keys.AVATAR_INDEX] = index
            it.remove(Keys.AVATAR_URI)
        }
    }

    suspend fun updateAvatarUri(uri: String?) {
        context.dataStore.edit {
            if (uri == null) it.remove(Keys.AVATAR_URI) else it[Keys.AVATAR_URI] = uri
        }
    }

    suspend fun updateDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun updateDynamicColors(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLORS] = enabled }
    }

    suspend fun updateAccentColor(key: String) {
        context.dataStore.edit { it[Keys.ACCENT_COLOR] = key }
    }

    suspend fun updateFontSize(option: FontSizeOption) {
        context.dataStore.edit { it[Keys.FONT_SIZE] = option.key }
    }

    suspend fun updateBubbleStyle(option: BubbleStyleOption) {
        context.dataStore.edit { it[Keys.BUBBLE_STYLE] = option.key }
    }

    suspend fun updateSoundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun updateHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun updateShowTypingIndicator(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_TYPING] = enabled }
    }

    suspend fun updateSendReadReceipts(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SEND_READ_RECEIPTS] = enabled }
    }

    suspend fun updateEnterToSend(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENTER_TO_SEND] = enabled }
    }

    suspend fun updateDefaultTransport(option: DefaultTransportOption) {
        context.dataStore.edit { it[Keys.DEFAULT_TRANSPORT] = option.key }
    }

    suspend fun updateAutoAcceptIncoming(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ACCEPT_INCOMING] = enabled }
    }

    suspend fun updateAutoSaveReceivedMedia(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SAVE_MEDIA] = enabled }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun updateAiStyle(option: AiStyleOption) {
        context.dataStore.edit { it[Keys.AI_STYLE] = option.key }
    }

    suspend fun updateAiTone(option: AiToneOption) {
        context.dataStore.edit { it[Keys.AI_TONE] = option.key }
    }

    suspend fun updateAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun updateUpdateManifestUrl(url: String) {
        context.dataStore.edit { it[Keys.UPDATE_MANIFEST_URL] = url.trim() }
    }

    suspend fun resetToDefaults() {
        context.dataStore.edit { it.clear() }
    }
}
