package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ui.components.QrCodeImage
import com.example.ui.components.QrScannerDialog
import com.example.webrtc.ConnectionPhase
import com.example.webrtc.ConnectionUiState
import com.example.webrtc.TransportMode
import com.example.webrtc.WebRtcManager
import com.example.webrtc.WifiDirectPeerItem

private enum class ConnectStep {
    CHOOSE_ROLE,
    HOST_WAIT,
    GUEST_JOIN
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectScreen(
    connectionState: ConnectionUiState,
    is5GhzSupported: Boolean,
    onSelectTransport: (TransportMode) -> Unit,
    onStartHost: () -> Unit,
    onDiscoverWifiPeers: () -> Unit,
    onConnectWifiPeer: (String) -> Unit,
    onJoinGuest: (String) -> Unit,
    onRetry: () -> Unit,
    onCancelSession: () -> Unit,
    onBack: () -> Unit
) {
    var step by remember {
        mutableStateOf(
            when (connectionState.phase) {
                ConnectionPhase.HOST_WAIT_SIGNALING,
                ConnectionPhase.HOST_WAITING_FOR_GUEST -> ConnectStep.HOST_WAIT
                ConnectionPhase.GUEST_CONNECTING -> ConnectStep.GUEST_JOIN
                else -> ConnectStep.CHOOSE_ROLE
            }
        )
    }
    var codeInput by remember { mutableStateOf("") }
    var showQrScanner by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val requiredWifiPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
    }

    var pendingWifiAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val wifiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingWifiAction?.invoke()
        } else {
            Toast.makeText(
                context,
                "يلزم السماح بالوصول للأجهزة القريبة لتشغيل Wi-Fi Direct 5GHz",
                Toast.LENGTH_LONG
            ).show()
        }
        pendingWifiAction = null
    }

    fun runWithWifiPermission(action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(context, requiredWifiPermission) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingWifiAction = action
            wifiPermissionLauncher.launch(requiredWifiPermission)
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            onCodeScanned = { raw ->
                showQrScanner = false
                if (raw.trim().startsWith("{")) {
                    runWithWifiPermission {
                        onJoinGuest(raw)
                    }
                } else {
                    val normalized = WebRtcManager.normalizeCode(raw)
                    codeInput = normalized
                    onJoinGuest(normalized)
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    BackHandler(enabled = step != ConnectStep.CHOOSE_ROLE) {
        onCancelSession()
        step = ConnectStep.CHOOSE_ROLE
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = when (step) {
                            ConnectStep.CHOOSE_ROLE -> "اتصال بجهاز آخر"
                            ConnectStep.HOST_WAIT -> "وضع المضيف"
                            ConnectStep.GUEST_JOIN -> "وضع الضيف"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (step == ConnectStep.CHOOSE_ROLE) {
                                onBack()
                            } else {
                                onCancelSession()
                                step = ConnectStep.CHOOSE_ROLE
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Transport Mode Switcher (Wi-Fi Direct 5GHz vs WebRTC Internet)
            if (step == ConnectStep.CHOOSE_ROLE) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp)
                ) {
                    SegmentedButton(
                        selected = connectionState.transportMode == TransportMode.WIFI_DIRECT_5GHZ,
                        onClick = { onSelectTransport(TransportMode.WIFI_DIRECT_5GHZ) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = { Icon(Icons.Default.Wifi, contentDescription = null) },
                        modifier = Modifier.testTag("mode_wifi_direct_5ghz")
                    ) {
                        Text("واي فاي مباشر 5GHz", fontWeight = FontWeight.Bold)
                    }
                    SegmentedButton(
                        selected = connectionState.transportMode == TransportMode.WEBRTC_INTERNET,
                        onClick = { onSelectTransport(TransportMode.WEBRTC_INTERNET) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = { Icon(Icons.Default.Public, contentDescription = null) },
                        modifier = Modifier.testTag("mode_webrtc_internet")
                    ) {
                        Text("عبر الإنترنت WebRTC", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 5GHz Frequency Badge
                if (connectionState.transportMode == TransportMode.WIFI_DIRECT_5GHZ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (is5GhzSupported) {
                                    "يدعم الجهاز تردد 5 GHz فائق السرعة بدون إنترنت"
                                } else {
                                    "Wi-Fi Direct مباشر بدون إنترنت (تردد تلقائي)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            when (step) {
                ConnectStep.CHOOSE_ROLE -> {
                    val isWifiDirect = connectionState.transportMode == TransportMode.WIFI_DIRECT_5GHZ
                    Text(
                        text = "اختر دورك في الاتصال",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isWifiDirect) {
                            "ربط مباشر فائق السرعة عبر Wi-Fi Direct 5GHz بدون استهلاك بيانات"
                        } else {
                            "ربط مباشر عبر WebRTC للاتصال عن بُعد في أي مكان"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(24.dp))

                    RoleCard(
                        title = "مضيف",
                        description = if (isWifiDirect) {
                            "إنشاء مجموعة Wi-Fi Direct 5GHz وإظهار رمز QR للانضمام الفوري"
                        } else {
                            "إنشاء جلسة جديدة ومشاركة رمز QR أو الكود القصير للطرف الآخر"
                        },
                        icon = Icons.Default.QrCode2,
                        testTag = "role_host_button",
                        onClick = {
                            if (isWifiDirect) {
                                runWithWifiPermission {
                                    step = ConnectStep.HOST_WAIT
                                    onStartHost()
                                }
                            } else {
                                step = ConnectStep.HOST_WAIT
                                onStartHost()
                            }
                        }
                    )

                    Spacer(Modifier.height(16.dp))

                    RoleCard(
                        title = "ضيف",
                        description = if (isWifiDirect) {
                            "امسح رمز QR من جهاز المضيف أو اختره من الأجهزة القريبة"
                        } else {
                            "امسح رمز QR بكاميرا هاتفك أو أدخل الكود القصير يدوياً"
                        },
                        icon = Icons.Default.PersonAdd,
                        testTag = "role_guest_button",
                        onClick = {
                            if (isWifiDirect) {
                                runWithWifiPermission {
                                    step = ConnectStep.GUEST_JOIN
                                    onDiscoverWifiPeers()
                                }
                            } else {
                                step = ConnectStep.GUEST_JOIN
                            }
                        }
                    )
                }

                ConnectStep.HOST_WAIT -> {
                    val isWifiDirect = connectionState.transportMode == TransportMode.WIFI_DIRECT_5GHZ
                    val isReady = connectionState.phase == ConnectionPhase.HOST_WAITING_FOR_GUEST
                    val isError = connectionState.phase == ConnectionPhase.ERROR

                    if (isWifiDirect) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(bottom = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Wi-Fi Direct • النطاق: ${connectionState.wifiBandLabel}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    if (connectionState.qrPayload.isNotBlank()) {
                        QrCodeImage(
                            content = connectionState.qrPayload,
                            size = 220.dp
                        )
                        Spacer(Modifier.height(18.dp))
                    }

                    if (isWifiDirect) {
                        if (connectionState.wifiGroupSsid.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 460.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "شبكة Wi-Fi Direct 5GHz",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = connectionState.wifiGroupSsid,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (connectionState.wifiGroupPassphrase.isNotBlank()) {
                                        Text(
                                            text = "كلمة المرور: ${connectionState.wifiGroupPassphrase}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    } else if (connectionState.roomCode.isNotBlank()) {
                        Text(
                            text = "كود الجلسة القصير",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.widthIn(min = 220.dp)
                        ) {
                            Text(
                                text = connectionState.roomCode,
                                style = MaterialTheme.typography.displayLarge.copy(letterSpacing = 6.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 460.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = {
                                    clipboard.setText(AnnotatedString(connectionState.roomCode))
                                    Toast.makeText(context, "تم نسخ الكود: ${connectionState.roomCode}", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("copy_code_button"),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("نسخ الكود")
                            }

                            OutlinedButton(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "انضم إلى جلستي على Mido Share باستخدام الكود: ${connectionState.roomCode}"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "مشاركة الكود"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("share_code_button"),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("مشاركة")
                            }
                        }
                    }

                    Spacer(Modifier.height(22.dp))

                    if (isError) {
                        ErrorBanner(
                            message = connectionState.errorMessage ?: "حدث خطأ في إنشاء الجلسة",
                            onRetry = onRetry
                        )
                    } else {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 460.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = if (isReady) {
                                        "في انتظار انضمام الضيف..."
                                    } else {
                                        "جاري تجهيز نقطة اتصال 5GHz..."
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                ConnectStep.GUEST_JOIN -> {
                    val isWifiDirect = connectionState.transportMode == TransportMode.WIFI_DIRECT_5GHZ
                    val isConnecting = connectionState.phase == ConnectionPhase.GUEST_CONNECTING
                    val isError = connectionState.phase == ConnectionPhase.ERROR

                    Spacer(Modifier.height(6.dp))

                    Button(
                        onClick = { showQrScanner = true },
                        enabled = !isConnecting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 500.dp)
                            .height(62.dp)
                            .testTag("scan_qr_button"),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (isWifiDirect) "مسح رمز QR للاتصال الفوري (5GHz)" else "مسح رمز QR بالكاميرا",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (isWifiDirect) {
                        Spacer(Modifier.height(22.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 500.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "الأجهزة القريبة (Wi-Fi Direct)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedButton(
                                onClick = { runWithWifiPermission { onDiscoverWifiPeers() } },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("تحديث البحث")
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        if (isConnecting) {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 500.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = "جاري الربط عبر Wi-Fi Direct 5GHz...",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                        }

                        if (connectionState.discoveredPeers.isEmpty()) {
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 500.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Devices,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = if (connectionState.isDiscoveringPeers) {
                                            "جاري البحث عن أجهزة Mido Share القريبة..."
                                        } else {
                                            "لم يتم العثور على أجهزة قريبة بعد"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 500.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                connectionState.discoveredPeers.forEach { peer ->
                                    WifiPeerRow(
                                        peer = peer,
                                        onClick = { onConnectWifiPeer(peer.deviceAddress) }
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(24.dp))
                        Text(
                            text = "أو أدخل الكود يدوياً",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { raw ->
                                codeInput = WebRtcManager.normalizeCode(raw).take(6)
                            },
                            label = { Text("كود الجلسة (6 أحرف أو أرقام)") },
                            placeholder = { Text("مثال: K7M4P9") },
                            singleLine = true,
                            enabled = !isConnecting,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { onJoinGuest(codeInput) }
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 500.dp)
                                .testTag("guest_code_input")
                        )

                        Spacer(Modifier.height(16.dp))

                        Button(
                            onClick = { onJoinGuest(codeInput) },
                            enabled = !isConnecting && codeInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 500.dp)
                                .height(58.dp)
                                .testTag("guest_join_button"),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(12.dp))
                                Text("جاري الاتصال بالمضيف...")
                            } else {
                                Text(
                                    text = "اتصال الآن",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (isError && connectionState.errorMessage != null) {
                        Spacer(Modifier.height(20.dp))
                        ErrorBanner(
                            message = connectionState.errorMessage,
                            onRetry = onRetry
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WifiPeerRow(
    peer: WifiDirectPeerItem,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = peer.deviceName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = peer.statusLabelAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = "اتصال",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun RoleCard(
    title: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 540.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onRetry: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 500.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("إعادة المحاولة")
            }
        }
    }
}
