package com.example

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ai.AiChatViewModel
import com.example.ai.configureAppCheck
import com.example.ui.components.SoundEffectsHelper
import com.example.ui.screens.AiChatScreen
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.HelloSplashScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveUpdateScreen
import com.example.ui.screens.PeerChatScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MidoShareTheme
import com.example.webrtc.ConnectionPhase
import com.example.webrtc.PeerUiEvent

private const val ROUTE_HOME = "home"
private const val ROUTE_CONNECT = "connect"
private const val ROUTE_PEER_CHAT = "peer_chat"
private const val ROUTE_AI_CHAT = "ai_chat"
private const val ROUTE_SETTINGS = "settings"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch Intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val mainVm: MidoShareViewModel = viewModel()
            val aiVm: AiChatViewModel = viewModel()

            val settings by mainVm.settings.collectAsStateWithLifecycle()
            val connectionState by mainVm.connectionState.collectAsStateWithLifecycle()
            val chatMessages by mainVm.chatMessages.collectAsStateWithLifecycle()
            val aiMessages by aiVm.messages.collectAsStateWithLifecycle()
            val aiUiState by aiVm.uiState.collectAsStateWithLifecycle()
            val aiActiveTransfers by aiVm.activeTransfers.collectAsStateWithLifecycle()
            val updateState by mainVm.updateState.collectAsStateWithLifecycle()

            val navController = rememberNavController()
            val context = LocalContext.current
            var showHelloSplash by rememberSaveable { mutableStateOf(true) }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                mainVm.onAppResumed()
            }

            LaunchedEffect(Unit) {
                mainVm.peerEvents.collect { event ->
                    when (event) {
                        is PeerUiEvent.NavigateToChat -> {
                            navController.navigate(ROUTE_PEER_CHAT) {
                                popUpTo(ROUTE_HOME)
                            }
                        }
                        is PeerUiEvent.PlayIncomingSound -> {
                            SoundEffectsHelper.playMessageTone(settings.soundEnabled)
                        }
                        is PeerUiEvent.Toast -> {
                            Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                        }
                        is PeerUiEvent.NewerPeerVersionDetected -> {
                            mainVm.notifyNewerPeerVersion(event.versionCode, event.versionName)
                        }
                    }
                }
            }

            val shouldKeepScreenOn = settings.keepScreenOnDuringTransfer &&
                (connectionState.activeTransfers.isNotEmpty() ||
                    aiActiveTransfers.isNotEmpty() ||
                    connectionState.phase == ConnectionPhase.CONNECTED)

            DisposableEffect(shouldKeepScreenOn) {
                if (shouldKeepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            MidoShareTheme(
                darkTheme = settings.darkMode,
                dynamicColors = settings.dynamicColors,
                accentKey = settings.accentColorKey,
                fontScale = settings.fontSize.scale,
                bubbleCornerDp = settings.bubbleStyle.cornerDp.dp,
                hapticsEnabled = settings.hapticsEnabled,
                enterToSend = settings.enterToSend
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME
                ) {
                    composable(ROUTE_HOME) {
                        HomeScreen(
                            settings = settings,
                            connectionPhase = connectionState.phase,
                            peerName = connectionState.peerName,
                            onConnectClick = { navController.navigate(ROUTE_CONNECT) },
                            onResumeChatClick = { navController.navigate(ROUTE_PEER_CHAT) },
                            onAiChatClick = { navController.navigate(ROUTE_AI_CHAT) },
                            onSettingsClick = { navController.navigate(ROUTE_SETTINGS) }
                        )
                    }

                    composable(ROUTE_CONNECT) {
                        ConnectScreen(
                            connectionState = connectionState,
                            is5GhzSupported = mainVm.is5GhzSupported,
                            onSelectTransport = { mode -> mainVm.selectTransportMode(mode) },
                            onStartHost = { mainVm.startHost() },
                            onDiscoverWifiPeers = { mainVm.discoverWifiDirectPeers() },
                            onConnectWifiPeer = { addr -> mainVm.connectWifiDirectPeer(addr) },
                            onJoinGuest = { code -> mainVm.joinWithQrOrCode(code) },
                            onRetry = { mainVm.retryConnection() },
                            onCancelSession = { mainVm.disconnect() },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_PEER_CHAT) {
                        PeerChatScreen(
                            connectionState = connectionState,
                            messages = chatMessages,
                            onSendText = { text, reply -> mainVm.sendText(text, reply) },
                            onTypingChanged = { typing -> mainVm.setTyping(typing) },
                            onMarkRead = { mainVm.markMessagesAsRead() },
                            onToggleReaction = { id, emoji -> mainVm.toggleReaction(id, emoji) },
                            onEditMessage = { id, newText -> mainVm.editMessage(id, newText) },
                            onDeleteMessage = { id -> mainVm.deleteMessage(id) },
                            onSendFiles = { items, autoVoice -> mainVm.offerFiles(items, autoVoice) },
                            onAcceptOffer = { mainVm.acceptIncomingOffer() },
                            onRejectOffer = { mainVm.rejectIncomingOffer() },
                            onCancelTransfer = { fileId -> mainVm.cancelTransfer(fileId) },
                            onMarkDownloaded = { msgId -> mainVm.markMessageDownloaded(msgId) },
                            onRetryConnection = { mainVm.retryConnection() },
                            onDisconnect = { mainVm.disconnect() },
                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                            onBackHome = {
                                navController.popBackStack(ROUTE_HOME, inclusive = false)
                            }
                        )
                    }

                    composable(ROUTE_AI_CHAT) {
                        AiChatScreen(
                            messages = aiMessages,
                            uiState = aiUiState,
                            activeTransfers = aiActiveTransfers,
                            onSend = { prompt -> aiVm.sendMessage(prompt) },
                            onSendFiles = { items, note, isVoice -> aiVm.sendFilesForAnalysis(items, note, isVoice) },
                            onCancelTransfer = { id -> aiVm.cancelTransfer(id) },
                            onClearHistory = { aiVm.clearHistory() },
                            onDismissError = { aiVm.dismissError() },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            updateState = updateState,
                            isConnected = connectionState.phase == ConnectionPhase.CONNECTED,
                            onUpdateName = { mainVm.updateUserName(it) },
                            onUpdateBio = { mainVm.updateUserBio(it) },
                            onUpdateAvatarIndex = { mainVm.updateAvatarIndex(it) },
                            onUpdateAvatarUri = { mainVm.updateAvatarUri(it) },
                            onUpdateDarkMode = { mainVm.updateDarkMode(it) },
                            onUpdateDynamicColors = { mainVm.updateDynamicColors(it) },
                            onUpdateAccent = { mainVm.updateAccentColor(it) },
                            onUpdateFontSize = { mainVm.updateFontSize(it) },
                            onUpdateBubbleStyle = { mainVm.updateBubbleStyle(it) },
                            onUpdateSound = { mainVm.updateSoundEnabled(it) },
                            onUpdateHaptics = { mainVm.updateHapticsEnabled(it) },
                            onUpdateShowTyping = { mainVm.updateShowTypingIndicator(it) },
                            onUpdateSendReadReceipts = { mainVm.updateSendReadReceipts(it) },
                            onUpdateEnterToSend = { mainVm.updateEnterToSend(it) },
                            onUpdateDefaultTransport = { mainVm.updateDefaultTransport(it) },
                            onUpdateAutoAcceptIncoming = { mainVm.updateAutoAcceptIncoming(it) },
                            onUpdateAutoSaveMedia = { mainVm.updateAutoSaveReceivedMedia(it) },
                            onUpdateKeepScreenOn = { mainVm.updateKeepScreenOn(it) },
                            onUpdateAiStyle = { mainVm.updateAiStyle(it) },
                            onUpdateAiTone = { mainVm.updateAiTone(it) },
                            onUpdateAutoCheckUpdates = { mainVm.updateAutoCheckUpdates(it) },
                            onUpdateManifestUrl = { mainVm.updateUpdateManifestUrl(it) },
                            onCheckForUpdatesNow = { url -> mainVm.checkForUpdates(customUrl = url, showUpToDateMessage = true) },
                            onPreviewLiveUpdate = { mainVm.previewLiveUpdateScreen() },
                            onClearPeerChat = { mainVm.clearPeerChat() },
                            onClearAiChat = { aiVm.clearHistory() },
                            onResetSettings = { mainVm.resetSettingsToDefaults() },
                            onDisconnect = { mainVm.disconnect() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                val pendingUpdate = updateState.availableUpdate
                if (!showHelloSplash && updateState.shouldShowUpdateScreen && pendingUpdate != null) {
                    LiveUpdateScreen(
                        updateInfo = pendingUpdate,
                        isChecking = updateState.isChecking,
                        isPreviewMode = updateState.isPreviewMode,
                        onCheckAgain = { mainVm.checkForUpdates(showUpToDateMessage = true) },
                        onDismissOptional = { mainVm.dismissUpdateScreen() }
                    )
                }

                AnimatedVisibility(
                    visible = showHelloSplash,
                    exit = fadeOut(animationSpec = tween(durationMillis = 420))
                ) {
                    HelloSplashScreen(
                        onFinished = { showHelloSplash = false }
                    )
                }
                }
            }
        }
    }
}
