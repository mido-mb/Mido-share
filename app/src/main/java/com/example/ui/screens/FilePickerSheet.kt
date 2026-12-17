package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileStorageHelper
import com.example.data.InstalledAppItem
import com.example.data.MessageKind
import com.example.data.SelectedSendItem
import com.example.ui.components.SwipeConfirmPanel
import java.util.UUID

private enum class PickerTab(val titleAr: String, val icon: ImageVector) {
    APPS("التطبيقات", Icons.Default.Android),
    IMAGES("الصور", Icons.Default.Image),
    VIDEO("الفيديو", Icons.Default.VideoFile),
    AUDIO("الصوت", Icons.Default.AudioFile),
    DOCS("المستندات", Icons.Default.Description),
    ALL("كل الملفات", Icons.Default.FolderOpen)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilePickerSheet(
    onConfirmSend: (List<SelectedSendItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val selectedItems = remember { mutableStateListOf<SelectedSendItem>() }

    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var appsLoading by remember { mutableStateOf(true) }
    var appSearchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        appsLoading = true
        installedApps = FileStorageHelper.loadLauncherApps(context)
        appsLoading = false
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        uris.forEach { uri ->
            FileStorageHelper.resolveUriMetadata(context, uri, MessageKind.IMAGE)?.let { item ->
                selectedItems.add(item)
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        uris.forEach { uri ->
            FileStorageHelper.resolveUriMetadata(context, uri, MessageKind.VIDEO)?.let { item ->
                selectedItems.add(item)
            }
        }
    }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val tab = PickerTab.entries[selectedTabIndex]
        val forcedKind = when (tab) {
            PickerTab.APPS -> MessageKind.APK
            PickerTab.AUDIO -> MessageKind.AUDIO
            else -> null
        }
        uris.forEach { uri ->
            FileStorageHelper.resolveUriMetadata(context, uri, forcedKind)?.let { item ->
                selectedItems.add(item)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(640.dp)
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "إرسال تطبيقات وملفات",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق")
                }
            }

            // Top Tab Bar: Apps, Images, Video, Audio, Docs, All Files
            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 12.dp,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                PickerTab.entries.forEachIndexed { index, tab ->
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        text = { Text(tab.titleAr, fontWeight = FontWeight.SemiBold) },
                        icon = { Icon(tab.icon, contentDescription = tab.titleAr) }
                    )
                }
            }

            // Tab Content
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (PickerTab.entries[selectedTabIndex]) {
                    PickerTab.APPS -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = appSearchQuery,
                                    onValueChange = { appSearchQuery = it },
                                    placeholder = { Text("ابحث عن تطبيق...") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = {
                                        docPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
                                    },
                                    modifier = Modifier.height(52.dp),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Icon(Icons.Default.UploadFile, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("ملف APK")
                                }
                            }

                            if (appsLoading) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                val filteredApps = remember(installedApps, appSearchQuery) {
                                    if (appSearchQuery.isBlank()) installedApps
                                    else installedApps.filter {
                                        it.appName.contains(appSearchQuery, ignoreCase = true) ||
                                            it.packageName.contains(appSearchQuery, ignoreCase = true)
                                    }
                                }
                                if (filteredApps.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "لم يتم العثور على تطبيقات مطابقة",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(3),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(filteredApps, key = { it.packageName }) { app ->
                                            val isSelected = selectedItems.any { it.localFilePath == app.apkPath }
                                            AppPickerGridCard(
                                                app = app,
                                                isSelected = isSelected,
                                                onToggle = {
                                                    if (isSelected) {
                                                        selectedItems.removeAll { it.localFilePath == app.apkPath }
                                                    } else {
                                                        selectedItems.add(
                                                            SelectedSendItem(
                                                                id = UUID.randomUUID().toString(),
                                                                name = "${app.appName}.apk",
                                                                size = app.apkSize,
                                                                mimeType = "application/vnd.android.package-archive",
                                                                kind = MessageKind.APK,
                                                                localFilePath = app.apkPath
                                                            )
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PickerTab.IMAGES -> {
                        SystemPickerPrompt(
                            icon = Icons.Default.Image,
                            title = "اختيار صور من المعرض",
                            subtitle = "يمكنك اختيار صورة واحدة أو عدة صور معاً بدون أذونات إضافية",
                            buttonLabel = "فتح منتقي الصور",
                            onLaunch = {
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }

                    PickerTab.VIDEO -> {
                        SystemPickerPrompt(
                            icon = Icons.Default.VideoFile,
                            title = "اختيار مقاطع فيديو",
                            subtitle = "اختر فيديو أو أكثر لإرساله بجودته الكاملة",
                            buttonLabel = "فتح منتقي الفيديو",
                            onLaunch = {
                                videoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            }
                        )
                    }

                    PickerTab.AUDIO -> {
                        SystemPickerPrompt(
                            icon = Icons.Default.AudioFile,
                            title = "اختيار ملفات صوتية",
                            subtitle = "اختر مقاطع صوتية (MP3, M4A, WAV...) من جهازك",
                            buttonLabel = "اختيار ملفات صوتية",
                            onLaunch = { docPicker.launch(arrayOf("audio/*")) }
                        )
                    }

                    PickerTab.DOCS -> {
                        SystemPickerPrompt(
                            icon = Icons.Default.Description,
                            title = "اختيار مستندات وملفات مكتبية",
                            subtitle = "PDF، Word، Excel، ملفات مضغوطة، أو ملفات نصية",
                            buttonLabel = "اختيار مستندات",
                            onLaunch = {
                                docPicker.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "text/*",
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/zip"
                                    )
                                )
                            }
                        )
                    }

                    PickerTab.ALL -> {
                        SystemPickerPrompt(
                            icon = Icons.Default.FolderOpen,
                            title = "اختيار أي نوع من الملفات",
                            subtitle = "تصفح مدير الملفات واختر ملفاً واحداً أو عدة ملفات معاً",
                            buttonLabel = "تصفح كل الملفات",
                            onLaunch = { docPicker.launch(arrayOf("*/*")) }
                        )
                    }
                }
            }

            // Selected Items Tray + Exact Swipe Confirm Bar
            if (selectedItems.isNotEmpty()) {
                HorizontalDivider()
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "العناصر المختارة (${selectedItems.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "الحجم الكلي: ${FileStorageHelper.formatSize(selectedItems.sumOf { it.size })}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(selectedItems, key = { it.id }) { item ->
                                FilterChip(
                                    selected = true,
                                    onClick = { selectedItems.remove(item) },
                                    label = {
                                        Text(
                                            text = "${item.name} (${FileStorageHelper.formatSize(item.size)})",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "إزالة ${item.name}",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // EXACT Swipe Confirmation Panel: Cancel above (same size), Swipe Right-to-Left below
                        SwipeConfirmPanel(
                            swipeLabel = "اسحب للإرسال",
                            cancelButtonLabel = "إلغاء",
                            onConfirm = { onConfirmSend(selectedItems.toList()) },
                            onCancel = {
                                selectedItems.clear()
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppPickerGridCard(
    app: InstalledAppItem,
    isSelected: Boolean,
    onToggle: () -> Unit
) {
    val iconBitmap = remember(app.packageName) { app.icon?.toBitmapSafely() }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onToggle)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                shape = RoundedCornerShape(18.dp)
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            }
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "محدد",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.TopEnd)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap.asImageBitmap(),
                        contentDescription = app.appName,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(13.dp))
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(13.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Android, contentDescription = null)
                        }
                    }
                }
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    minLines = 2,
                    lineHeight = 15.sp,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                ) {
                    Text(
                        text = FileStorageHelper.formatSize(app.apkSize),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemPickerPrompt(
    icon: ImageVector,
    title: String,
    subtitle: String,
    buttonLabel: String,
    onLaunch: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(82.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = onLaunch,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("launch_system_picker_button"),
            shape = RoundedCornerShape(18.dp)
        ) {
            Icon(Icons.Default.InsertDriveFile, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = buttonLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun Drawable.toBitmapSafely(): Bitmap? {
    if (this is BitmapDrawable && this.bitmap != null) return this.bitmap
    return runCatching {
        val w = intrinsicWidth.coerceAtLeast(64)
        val h = intrinsicHeight.coerceAtLeast(64)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        bitmap
    }.getOrNull()
}
