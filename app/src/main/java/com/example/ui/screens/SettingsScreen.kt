package com.example.ui.screens

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.AiStyleOption
import com.example.data.AiToneOption
import com.example.data.BubbleStyleOption
import com.example.data.DefaultTransportOption
import com.example.data.FileStorageHelper
import com.example.data.FontSizeOption
import com.example.data.UserSettings
import com.example.ui.components.AvatarPresets
import com.example.ui.components.UserAvatar
import com.example.ui.theme.ChatAccentOptions
import com.example.update.UpdateUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    updateState: UpdateUiState,
    isConnected: Boolean,
    onUpdateName: (String) -> Unit,
    onUpdateBio: (String) -> Unit,
    onUpdateAvatarIndex: (Int) -> Unit,
    onUpdateAvatarUri: (String?) -> Unit,
    onUpdateDarkMode: (Boolean) -> Unit,
    onUpdateDynamicColors: (Boolean) -> Unit,
    onUpdateAccent: (String) -> Unit,
    onUpdateFontSize: (FontSizeOption) -> Unit,
    onUpdateBubbleStyle: (BubbleStyleOption) -> Unit,
    onUpdateSound: (Boolean) -> Unit,
    onUpdateHaptics: (Boolean) -> Unit,
    onUpdateShowTyping: (Boolean) -> Unit,
    onUpdateSendReadReceipts: (Boolean) -> Unit,
    onUpdateEnterToSend: (Boolean) -> Unit,
    onUpdateDefaultTransport: (DefaultTransportOption) -> Unit,
    onUpdateAutoAcceptIncoming: (Boolean) -> Unit,
    onUpdateAutoSaveMedia: (Boolean) -> Unit,
    onUpdateKeepScreenOn: (Boolean) -> Unit,
    onUpdateAiStyle: (AiStyleOption) -> Unit,
    onUpdateAiTone: (AiToneOption) -> Unit,
    onUpdateAutoCheckUpdates: (Boolean) -> Unit,
    onUpdateManifestUrl: (String) -> Unit,
    onCheckForUpdatesNow: (String) -> Unit,
    onPreviewLiveUpdate: () -> Unit,
    onClearPeerChat: () -> Unit,
    onClearAiChat: () -> Unit,
    onResetSettings: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var nameField by remember(settings.userName) { mutableStateOf(settings.userName) }
    var bioField by remember(settings.userBio) { mutableStateOf(settings.userBio) }
    var manifestUrlField by remember(settings.updateManifestUrl) {
        mutableStateOf(
            settings.updateManifestUrl.ifBlank { BuildConfig.DEFAULT_UPDATE_MANIFEST_URL }
        )
    }

    var showClearPeerDialog by remember { mutableStateOf(false) }
    var showClearAiDialog by remember { mutableStateOf(false) }
    var showResetSettingsDialog by remember { mutableStateOf(false) }

    var storageStats by remember { mutableStateOf(FileStorageHelper.AppStorageStats()) }
    var storageRefreshTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(storageRefreshTrigger) {
        storageStats = FileStorageHelper.calculateAppStorageStats(context)
    }

    val avatarPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val path = FileStorageHelper.copyLocalAvatar(context, uri)
                if (path != null) {
                    onUpdateAvatarUri(path)
                    Toast.makeText(context, "تم تحديث صورة البروفايل", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    if (showClearPeerDialog) {
        AlertDialog(
            onDismissRequest = { showClearPeerDialog = false },
            title = { Text("مسح سجل المحادثة المباشرة") },
            text = { Text("هل أنت متأكد من مسح جميع رسائل المحادثة مع الطرف الآخر المحفوظة في الجهاز؟") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearPeerDialog = false
                        onClearPeerChat()
                        storageRefreshTrigger++
                        Toast.makeText(context, "تم مسح سجل المحادثة", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("مسح") }
            },
            dismissButton = {
                TextButton(onClick = { showClearPeerDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showClearAiDialog) {
        AlertDialog(
            onDismissRequest = { showClearAiDialog = false },
            title = { Text("مسح محادثة الذكاء الاصطناعي") },
            text = { Text("سيتم حذف جميع الأسئلة والملفات المرسلة وردود المساعد الذكي من الجهاز.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAiDialog = false
                        onClearAiChat()
                        storageRefreshTrigger++
                        Toast.makeText(context, "تم مسح محادثة الذكاء الاصطناعي", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("مسح") }
            },
            dismissButton = {
                TextButton(onClick = { showClearAiDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showResetSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showResetSettingsDialog = false },
            title = { Text("استعادة الإعدادات الافتراضية") },
            text = { Text("سيتم إرجاع المظهر والألوان والخيارات إلى الإعدادات الأصلية دون حذف رسائلك.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetSettingsDialog = false
                        onResetSettings()
                        Toast.makeText(context, "تمت استعادة الإعدادات الافتراضية", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("استعادة") }
            },
            dismissButton = {
                TextButton(onClick = { showResetSettingsDialog = false }) { Text("إلغاء") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                title = {
                    Column {
                        Text("الإعدادات والتخصيص", fontWeight = FontWeight.Bold)
                        Text(
                            text = "تحكم كامل في المظهر والنقل والذكاء الاصطناعي",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1) Profile Banner + Editor Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // Gradient identity banner
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primaryContainer,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        )
                                    )
                                )
                                .padding(18.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                UserAvatar(
                                    avatarIndex = settings.avatarIndex,
                                    avatarUri = settings.avatarUri,
                                    size = 68.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = settings.userName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = settings.userBio,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                    ) {
                                        Text(
                                            text = settings.defaultTransport.labelAr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SettingsSectionTitle(Icons.Default.Person, "تعديل الهوية والملف الشخصي")

                            OutlinedButton(
                                onClick = {
                                    avatarPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("اختيار صورة شخصية من المعرض")
                            }

                            Text(
                                text = "أو اختر أيقونة رمزية:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                itemsIndexed(AvatarPresets) { index, _ ->
                                    val selected = settings.avatarUri == null && settings.avatarIndex == index
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (selected) 3.dp else 0.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .padding(3.dp)
                                            .clickable { onUpdateAvatarIndex(index) }
                                    ) {
                                        UserAvatar(avatarIndex = index, size = 44.dp)
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = nameField,
                                onValueChange = { nameField = it },
                                label = { Text("الاسم الظاهر للطرف الآخر") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_name_input")
                            )

                            OutlinedTextField(
                                value = bioField,
                                onValueChange = { bioField = it },
                                label = { Text("النبذة / الحالة القصيرة") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    onUpdateName(nameField)
                                    onUpdateBio(bioField)
                                    Toast.makeText(context, "تم حفظ بيانات الملف الشخصي", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("حفظ الاسم والحالة", fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }

                // 2) Appearance & Customization Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SettingsSectionTitle(Icons.Default.ColorLens, "المظهر والتخصيص")

                        SettingsSwitchRow(
                            icon = Icons.Default.DarkMode,
                            title = "الوضع الداكن",
                            subtitle = "تبديل ألوان التطبيق بين المظهر الفاتح والداكن",
                            checked = settings.darkMode,
                            onCheckedChange = onUpdateDarkMode,
                            switchModifier = Modifier.testTag("settings_dark_mode_switch")
                        )

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            SettingsSwitchRow(
                                icon = Icons.Default.ColorLens,
                                title = "ألوان ديناميكية للنظام (Material You)",
                                subtitle = "استلهام ألوان التطبيق من خلفية جهازك تلقائياً",
                                checked = settings.dynamicColors,
                                onCheckedChange = onUpdateDynamicColors
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("لون المحادثة والأزرار", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                itemsIndexed(ChatAccentOptions) { _, option ->
                                    val selected = !settings.dynamicColors && option.key == settings.accentColorKey
                                    Surface(
                                        shape = CircleShape,
                                        color = option.primary,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .border(
                                                width = if (selected) 3.dp else 0.dp,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                if (settings.dynamicColors) onUpdateDynamicColors(false)
                                                onUpdateAccent(option.key)
                                            }
                                    ) {
                                        if (selected) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = option.labelAr,
                                                    tint = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.TextFields, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Text("حجم الخط", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FontSizeOption.entries.forEach { opt ->
                                    FilterChip(
                                        selected = settings.fontSize == opt,
                                        onClick = { onUpdateFontSize(opt) },
                                        label = { Text(opt.labelAr) }
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Text("شكل فقاعات الرسائل", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BubbleStyleOption.entries.forEach { styleOpt ->
                                    FilterChip(
                                        selected = settings.bubbleStyle == styleOpt,
                                        onClick = { onUpdateBubbleStyle(styleOpt) },
                                        label = { Text(styleOpt.labelAr) }
                                    )
                                }
                            }
                            // Live mini bubble preview
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = settings.bubbleStyle.cornerDp.dp,
                                    topEnd = settings.bubbleStyle.cornerDp.dp,
                                    bottomStart = (settings.bubbleStyle.cornerDp / 3f).coerceAtLeast(4f).dp,
                                    bottomEnd = settings.bubbleStyle.cornerDp.dp
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Text(
                                    text = "معاينة شكل وحجم الخط في فقاعة الدردشة",
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                // 3) Connection & High-Speed Transfer Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SettingsSectionTitle(Icons.Default.Wifi, "الاتصال ونقل الملفات")

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("طريقة الاتصال الافتراضية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DefaultTransportOption.entries.forEach { opt ->
                                    FilterChip(
                                        selected = settings.defaultTransport == opt,
                                        onClick = { onUpdateDefaultTransport(opt) },
                                        label = { Text(opt.labelAr) }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            icon = Icons.Default.Bolt,
                            title = "قبول الملفات تلقائياً",
                            subtitle = "بدء استقبال الملفات مباشرة من الطرف المتصل دون انتظار السحب",
                            checked = settings.autoAcceptIncoming,
                            onCheckedChange = onUpdateAutoAcceptIncoming
                        )

                        SettingsSwitchRow(
                            icon = Icons.Default.DownloadDone,
                            title = "حفظ الملفات المستلمة تلقائياً",
                            subtitle = "نسخ الصور والفيديو والمستندات المستلمة فوراً إلى مجلد التنزيلات",
                            checked = settings.autoSaveReceivedMedia,
                            onCheckedChange = onUpdateAutoSaveMedia
                        )

                        SettingsSwitchRow(
                            icon = Icons.Default.BrightnessHigh,
                            title = "إبقاء الشاشة مضاءة أثناء النقل",
                            subtitle = "منع إطفاء الشاشة تلقائياً أثناء إرسال أو استقبال الملفات الكبيرة",
                            checked = settings.keepScreenOnDuringTransfer,
                            onCheckedChange = onUpdateKeepScreenOn
                        )
                    }
                }

                // 4) Privacy, Chat & Tactile Feedback Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SettingsSectionTitle(Icons.Default.Visibility, "الخصوصية والدردشة والتفاعل")

                        SettingsSwitchRow(
                            icon = Icons.Default.Visibility,
                            title = "مؤشر \"قاعد يكتب…\"",
                            subtitle = "إظهار حالة الكتابة للطرف الآخر أثناء كتابة الرسالة",
                            checked = settings.showTypingIndicator,
                            onCheckedChange = onUpdateShowTyping
                        )

                        SettingsSwitchRow(
                            icon = Icons.Default.DoneAll,
                            title = "إيصالات القراءة (✓✓)",
                            subtitle = "إعلام الطرف الآخر عند قراءتك لرسائله",
                            checked = settings.sendReadReceipts,
                            onCheckedChange = onUpdateSendReadReceipts
                        )

                        SettingsSwitchRow(
                            icon = Icons.AutoMirrored.Filled.Send,
                            title = "الإرسال بزر الإدخال (Enter)",
                            subtitle = "إرسال الرسالة مباشرة عند الضغط على زر الإرسال في لوحة المفاتيح",
                            checked = settings.enterToSend,
                            onCheckedChange = onUpdateEnterToSend
                        )

                        SettingsSwitchRow(
                            icon = Icons.Default.Notifications,
                            title = "أصوات الإشعارات",
                            subtitle = "تشغيل نغمة خفيفة عند وصول رسالة أو ملف جديد",
                            checked = settings.soundEnabled,
                            onCheckedChange = onUpdateSound
                        )

                        SettingsSwitchRow(
                            icon = Icons.Default.Vibration,
                            title = "الاهتزاز التفاعلي",
                            subtitle = "اهتزاز لطيف عند سحب شريط التأكيد وتفاعل الأزرار",
                            checked = settings.hapticsEnabled,
                            onCheckedChange = onUpdateHaptics
                        )
                    }
                }

                // 5) AI Assistant Preferences Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SettingsSectionTitle(Icons.Default.AutoAwesome, "تفضيلات الذكاء الاصطناعي")

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("أسلوب التحليل والرد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AiStyleOption.entries.forEach { opt ->
                                    FilterChip(
                                        selected = settings.aiStyle == opt,
                                        onClick = { onUpdateAiStyle(opt) },
                                        label = { Text(opt.labelAr) }
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("نبرة اللغة العربية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AiToneOption.entries.forEach { opt ->
                                    FilterChip(
                                        selected = settings.aiTone == opt,
                                        onClick = { onUpdateAiTone(opt) },
                                        label = { Text(opt.labelAr) }
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { showClearAiDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("مسح سجل محادثة الذكاء الاصطناعي")
                        }
                    }
                }

                // 6) Storage, Cache & Session Management Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsSectionTitle(Icons.Default.Storage, "التخزين وإدارة البيانات")

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("المساحة المستخدمة داخل التطبيق", fontWeight = FontWeight.Bold)
                                    Text(
                                        FileStorageHelper.formatSize(storageStats.totalBytes),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                val totalSafe = storageStats.totalBytes.coerceAtLeast(1L).toFloat()
                                LinearProgressIndicator(
                                    progress = {
                                        ((storageStats.receivedBytes + storageStats.aiAttachmentsBytes) / totalSafe)
                                            .coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                                StorageRowItem("ملفات الدردشة المستلمة", storageStats.receivedBytes)
                                StorageRowItem("مرفقات الذكاء الاصطناعي", storageStats.aiAttachmentsBytes)
                                StorageRowItem("الملفات المؤقتة والصوت", storageStats.tempAndVoiceBytes)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val freed = FileStorageHelper.clearTemporaryCache(context)
                                    storageRefreshTrigger++
                                    Toast.makeText(
                                        context,
                                        "تم تنظيف ${FileStorageHelper.formatSize(freed)} من الملفات المؤقتة",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("تنظيف الملفات المؤقتة (الكاش)")
                        }

                        OutlinedButton(
                            onClick = { showClearPeerDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("settings_clear_chat_button"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("مسح المحادثة المباشرة المحفوظة")
                        }

                        OutlinedButton(
                            onClick = { showResetSettingsDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("استعادة الإعدادات الافتراضية")
                        }

                        if (isConnected) {
                            Button(
                                onClick = {
                                    onDisconnect()
                                    onBack()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("settings_disconnect_button"),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Default.LinkOff, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("قطع الاتصال الحالي")
                            }
                        }
                    }
                }

                // 7) Live Updates Center Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsSectionTitle(Icons.Default.SystemUpdate, "مركز التحديثات المباشرة")

                        Text(
                            text = "عندما تنشر تحديثاً جديداً عبر version.json أو تتصل بطرف يملك نسخة أحدث، تظهر شاشة التحديث المباشر تلقائياً لمن يستخدم الإصدار القديم.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        SettingsSwitchRow(
                            icon = Icons.Default.Refresh,
                            title = "الفحص التلقائي عند الدخول",
                            subtitle = "التحقق من وجود تحديثات جديدة فور فتح التطبيق",
                            checked = settings.autoCheckUpdates,
                            onCheckedChange = onUpdateAutoCheckUpdates
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = manifestUrlField,
                                onValueChange = { manifestUrlField = it },
                                label = { Text("رابط التحديث المباشر (version.json)") },
                                placeholder = { Text("https://raw.githubusercontent.com/.../version.json") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    onUpdateManifestUrl(manifestUrlField)
                                    Toast.makeText(context, "تم حفظ رابط التحديثات", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.height(54.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text("حفظ")
                            }
                        }

                        if (!updateState.lastCheckMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = updateState.lastCheckMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Button(
                            onClick = {
                                onUpdateManifestUrl(manifestUrlField)
                                onCheckForUpdatesNow(manifestUrlField)
                            },
                            enabled = !updateState.isChecking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            if (updateState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("جاري الفحص...")
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("التحقق من وجود تحديث الآن", fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedButton(
                            onClick = onPreviewLiveUpdate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("settings_preview_update_button"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Default.Preview, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("معاينة شاشة التحديث المباشر")
                        }
                    }
                }

                // 8) About Card
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Column {
                            Text(
                                "Mido Share • الإصدار ${BuildConfig.VERSION_NAME} (بناء ${BuildConfig.VERSION_CODE})",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "مشاركة فورية عبر Wi-Fi Direct 5GHz و WebRTC بتقسيم 64KB ومساعد ذكي متكامل",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(icon: ImageVector, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchModifier: Modifier = Modifier
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(21.dp)
            )
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = switchModifier
        )
    }
}

@Composable
private fun StorageRowItem(label: String, bytes: Long) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = FileStorageHelper.formatSize(bytes),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}
