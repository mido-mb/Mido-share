package com.example

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiStyleOption
import com.example.data.AiToneOption
import com.example.data.BubbleStyleOption
import com.example.data.ChatMessageEntity
import com.example.data.DefaultTransportOption
import com.example.data.FontSizeOption
import com.example.data.MidoDatabase
import com.example.data.SelectedSendItem
import com.example.data.SettingsDataStore
import com.example.data.UserSettings
import com.example.update.AppUpdateInfo
import com.example.update.UpdateManager
import com.example.update.UpdateUiState
import com.example.webrtc.ChatProtocolHandler
import com.example.webrtc.ConnectionPhase
import com.example.webrtc.ConnectionUiState
import com.example.webrtc.PeerUiEvent
import com.example.webrtc.TransportMode
import com.example.webrtc.WebRtcManager
import com.example.webrtc.WifiDirectManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MidoShareViewModel(application: Application) : AndroidViewModel(application) {
    private val db = MidoDatabase.getInstance(application)
    private val chatDao = db.chatDao()
    private val settingsStore = SettingsDataStore(application)

    private val _connectionState = MutableStateFlow(ConnectionUiState())
    val connectionState: StateFlow<ConnectionUiState> = _connectionState.asStateFlow()

    private val _peerEvents = MutableSharedFlow<PeerUiEvent>(extraBufferCapacity = 32)
    val peerEvents: SharedFlow<PeerUiEvent> = _peerEvents.asSharedFlow()

    private val protocol = ChatProtocolHandler(
        context = application,
        chatDao = chatDao,
        state = _connectionState,
        events = _peerEvents
    )

    private val wifiDirectManager = WifiDirectManager(
        context = application,
        state = _connectionState,
        events = _peerEvents,
        protocol = protocol
    )

    private val webRtcManager = WebRtcManager(
        context = application,
        state = _connectionState,
        events = _peerEvents,
        protocol = protocol
    )

    val is5GhzSupported: Boolean get() = wifiDirectManager.is5GhzSupportedByDevice

    val settings: StateFlow<UserSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val chatMessages: StateFlow<List<ChatMessageEntity>> = chatDao.observeMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private var appliedInitialTransport = false
    private var hasRunStartupUpdateCheck = false
    private var lastUpdateCheckTimeMs = 0L

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collectLatest { user ->
                protocol.applySettings(user)
                if (!appliedInitialTransport && _connectionState.value.phase == ConnectionPhase.IDLE) {
                    appliedInitialTransport = true
                    val preferredMode = when (user.defaultTransport) {
                        DefaultTransportOption.WIFI_DIRECT_5GHZ -> TransportMode.WIFI_DIRECT_5GHZ
                        DefaultTransportOption.WEBRTC_INTERNET -> TransportMode.WEBRTC_INTERNET
                    }
                    _connectionState.update { it.copy(transportMode = preferredMode) }
                }
                if (!hasRunStartupUpdateCheck && user.autoCheckUpdates) {
                    val effectiveUrl = UpdateManager.resolveEffectiveUrl(user.updateManifestUrl)
                    if (effectiveUrl.isNotBlank()) {
                        hasRunStartupUpdateCheck = true
                        checkForUpdates(customUrl = effectiveUrl, showUpToDateMessage = false)
                    }
                }
            }
        }
    }

    fun selectTransportMode(mode: TransportMode) {
        if (_connectionState.value.transportMode == mode) return
        disconnect()
        _connectionState.update { ConnectionUiState(transportMode = mode) }
    }

    fun startHost() {
        when (_connectionState.value.transportMode) {
            TransportMode.WIFI_DIRECT_5GHZ -> {
                webRtcManager.disconnect()
                wifiDirectManager.startAsHost5Ghz()
            }
            TransportMode.WEBRTC_INTERNET -> {
                wifiDirectManager.disconnect()
                webRtcManager.startAsHost()
            }
        }
    }

    fun discoverWifiDirectPeers() {
        wifiDirectManager.startPeerDiscovery()
    }

    fun connectWifiDirectPeer(deviceAddress: String) {
        webRtcManager.disconnect()
        wifiDirectManager.connectToPeer(deviceAddress)
    }

    fun joinWithQrOrCode(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.startsWith("{") && wifiDirectManager.connectWithQrPayload(trimmed)) {
            return
        }
        webRtcManager.joinAsGuest(trimmed)
    }

    fun retryConnection() {
        when (_connectionState.value.transportMode) {
            TransportMode.WIFI_DIRECT_5GHZ -> {
                if (_connectionState.value.isHost) {
                    wifiDirectManager.startAsHost5Ghz()
                } else {
                    wifiDirectManager.startPeerDiscovery()
                }
            }
            TransportMode.WEBRTC_INTERNET -> webRtcManager.retryConnection()
        }
    }

    fun disconnect() {
        if (_connectionState.value.phase == ConnectionPhase.CONNECTED) {
            protocol.sendBye()
        }
        protocol.resetSessionState()
        protocol.attachSender(null)
        wifiDirectManager.disconnect()
        webRtcManager.disconnect()
        val mode = _connectionState.value.transportMode
        _connectionState.update { ConnectionUiState(transportMode = mode, phase = ConnectionPhase.IDLE) }
    }

    fun sendText(text: String, replyTo: ChatMessageEntity?) =
        protocol.sendTextMessage(text, replyTo)

    fun setTyping(isTyping: Boolean) = protocol.sendTyping(isTyping)
    fun markMessagesAsRead() = protocol.markMessagesAsRead()
    fun toggleReaction(msgId: String, emoji: String) = protocol.toggleReaction(msgId, emoji)
    fun editMessage(msgId: String, newText: String) = protocol.editMyMessage(msgId, newText)
    fun deleteMessage(msgId: String) = protocol.deleteMyMessage(msgId)

    fun offerFiles(items: List<SelectedSendItem>, autoAcceptVoice: Boolean) =
        protocol.offerFilesToPeer(items, autoAcceptVoice)

    fun acceptIncomingOffer() = protocol.acceptIncomingOffer()
    fun rejectIncomingOffer() = protocol.rejectIncomingOffer()
    fun cancelTransfer(fileId: String) = protocol.cancelTransfer(fileId)

    fun markMessageDownloaded(msgId: String) {
        viewModelScope.launch { chatDao.markDownloaded(msgId) }
    }

    fun clearPeerChat() {
        viewModelScope.launch { chatDao.clearAll() }
    }

    fun updateUserName(name: String) {
        viewModelScope.launch { settingsStore.updateUserName(name) }
    }

    fun updateUserBio(bio: String) {
        viewModelScope.launch { settingsStore.updateUserBio(bio) }
    }

    fun updateAvatarIndex(index: Int) {
        viewModelScope.launch { settingsStore.updateAvatarIndex(index) }
    }

    fun updateAvatarUri(uri: String?) {
        viewModelScope.launch { settingsStore.updateAvatarUri(uri) }
    }

    fun updateDarkMode(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateDarkMode(enabled) }
    }

    fun updateDynamicColors(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateDynamicColors(enabled) }
    }

    fun updateAccentColor(key: String) {
        viewModelScope.launch { settingsStore.updateAccentColor(key) }
    }

    fun updateFontSize(option: FontSizeOption) {
        viewModelScope.launch { settingsStore.updateFontSize(option) }
    }

    fun updateBubbleStyle(option: BubbleStyleOption) {
        viewModelScope.launch { settingsStore.updateBubbleStyle(option) }
    }

    fun updateSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateSoundEnabled(enabled) }
    }

    fun updateHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateHapticsEnabled(enabled) }
    }

    fun updateShowTypingIndicator(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateShowTypingIndicator(enabled) }
    }

    fun updateSendReadReceipts(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateSendReadReceipts(enabled) }
    }

    fun updateEnterToSend(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateEnterToSend(enabled) }
    }

    fun updateDefaultTransport(option: DefaultTransportOption) {
        viewModelScope.launch {
            settingsStore.updateDefaultTransport(option)
            if (_connectionState.value.phase == ConnectionPhase.IDLE) {
                val targetMode = when (option) {
                    DefaultTransportOption.WIFI_DIRECT_5GHZ -> TransportMode.WIFI_DIRECT_5GHZ
                    DefaultTransportOption.WEBRTC_INTERNET -> TransportMode.WEBRTC_INTERNET
                }
                _connectionState.update { it.copy(transportMode = targetMode) }
            }
        }
    }

    fun updateAutoAcceptIncoming(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateAutoAcceptIncoming(enabled) }
    }

    fun updateAutoSaveReceivedMedia(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateAutoSaveReceivedMedia(enabled) }
    }

    fun updateKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateKeepScreenOn(enabled) }
    }

    fun updateAiStyle(option: AiStyleOption) {
        viewModelScope.launch { settingsStore.updateAiStyle(option) }
    }

    fun updateAiTone(option: AiToneOption) {
        viewModelScope.launch { settingsStore.updateAiTone(option) }
    }

    fun updateAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateAutoCheckUpdates(enabled) }
    }

    fun updateUpdateManifestUrl(url: String) {
        viewModelScope.launch { settingsStore.updateUpdateManifestUrl(url) }
    }

    fun onAppResumed() {
        if (!hasRunStartupUpdateCheck) return
        val user = settings.value
        if (!user.autoCheckUpdates) return
        if (_updateState.value.isChecking || _updateState.value.shouldShowUpdateScreen) return
        val now = System.currentTimeMillis()
        if (now - lastUpdateCheckTimeMs < 20_000L) return
        val url = UpdateManager.resolveEffectiveUrl(user.updateManifestUrl)
        if (url.isBlank()) return
        checkForUpdates(customUrl = url, showUpToDateMessage = false)
    }

    fun checkForUpdates(customUrl: String? = null, showUpToDateMessage: Boolean = true) {
        val url = UpdateManager.resolveEffectiveUrl(customUrl ?: settings.value.updateManifestUrl)
        if (url.isBlank()) {
            if (showUpToDateMessage) {
                _updateState.update {
                    it.copy(lastCheckMessage = "أضف رابط ملف التحديث المباشر (version.json) أولاً")
                }
            }
            return
        }
        lastUpdateCheckTimeMs = System.currentTimeMillis()
        viewModelScope.launch {
            _updateState.update { it.copy(isChecking = true, lastCheckMessage = null) }
            val result = UpdateManager.checkRemoteManifest(url)
            result.onSuccess { info ->
                if (info != null) {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = info,
                            dismissedVersionCode = 0,
                            isPreviewMode = false,
                            lastCheckMessage = "يتوفر تحديث جديد: v${info.versionName}"
                        )
                    }
                } else {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = null,
                            isPreviewMode = false,
                            lastCheckMessage = if (showUpToDateMessage) "أنت تستخدم أحدث إصدار حالياً ✓" else null
                        )
                    }
                }
            }.onFailure { err ->
                _updateState.update {
                    it.copy(
                        isChecking = false,
                        lastCheckMessage = if (showUpToDateMessage) (err.message ?: "تعذر التحقق من التحديثات") else null
                    )
                }
            }
        }
    }

    fun notifyNewerPeerVersion(versionCode: Int, versionName: String) {
        val current = _updateState.value.availableUpdate
        if (current != null && !current.isPeerUpdate && current.versionCode >= versionCode) return
        _updateState.update {
            it.copy(
                availableUpdate = AppUpdateInfo(
                    versionCode = versionCode,
                    versionName = versionName,
                    mandatory = false,
                    title = "يتوفر تحديث أحدث لدى الطرف المتصل",
                    releaseNotes = "• يستخدم الطرف المتصل إصداراً أحدث (v$versionName) من تطبيق Mido Share.\n• يمكنك استلام التحديث مباشرة منه عبر الواي فاي المباشر!",
                    downloadUrl = BuildConfig.SHARED_APP_URL,
                    publishedAt = "",
                    isPeerUpdate = true
                ),
                isPreviewMode = false
            )
        }
    }

    fun previewLiveUpdateScreen() {
        _updateState.update {
            it.copy(
                availableUpdate = UpdateManager.createSamplePreview(),
                isPreviewMode = true
            )
        }
    }

    fun dismissUpdateScreen() {
        _updateState.update { st ->
            val code = st.availableUpdate?.versionCode ?: st.dismissedVersionCode
            st.copy(
                dismissedVersionCode = code,
                availableUpdate = if (st.isPreviewMode || st.availableUpdate?.isPeerUpdate == true) null else st.availableUpdate,
                isPreviewMode = false
            )
        }
    }

    fun resetSettingsToDefaults() {
        viewModelScope.launch { settingsStore.resetToDefaults() }
    }

    override fun onCleared() {
        super.onCleared()
        disconnect()
    }
}
