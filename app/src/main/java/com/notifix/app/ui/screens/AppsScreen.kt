package com.notifix.app.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.highcapable.anip.sdk.entity.NotificationIcon
import com.notifix.app.data.MonochromeProcessor
import com.notifix.app.data.model.AppRule
import com.notifix.app.ui.AppFilterTab
import com.notifix.app.ui.InstalledAppItem
import com.notifix.app.ui.NotifixViewModel
import com.notifix.app.ui.components.ExpressiveFilterChip
import com.notifix.app.ui.components.ExpressiveSearchBar
import com.notifix.app.ui.components.ExpressiveSegmentedColumn
import com.notifix.app.ui.components.ExpressiveSwitchItem
import com.notifix.app.ui.components.NotificationMockupPreview
import com.notifix.app.ui.components.segmentedItemShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppsScreen(viewModel: NotifixViewModel) {
    val installedApps by viewModel.installedApps.collectAsState()
    val isLoadingApps by viewModel.isLoadingApps.collectAsState()
    val appRules by viewModel.appRules.collectAsState()
    val anipIcons by viewModel.anipIcons.collectAsState()
    val activeFilters by viewModel.appFilters.collectAsState()

    val anipByPkg = remember(anipIcons) { anipIcons.associateBy { it.packageName } }

    var searchQuery by remember { mutableStateOf("") }
    var selectedApp by remember { mutableStateOf<InstalledAppItem?>(null) }

    val filteredApps = remember(installedApps, appRules, anipByPkg, searchQuery, activeFilters) {
        val q = searchQuery.trim().lowercase()
        installedApps.filter { app ->
            val rule = appRules[app.packageName]
            val hasAnip = anipByPkg.containsKey(app.packageName)
            val hasCustom = rule?.hasCustomIcon == true
            val isWhitelist = rule?.noHandle == true

            val matchesSearch = q.isEmpty() ||
                app.labelLower.contains(q) ||
                app.packageNameLower.contains(q)

            if (!matchesSearch) return@filter false

            val showUser = AppFilterTab.USER in activeFilters
            val showSystem = AppFilterTab.SYSTEM in activeFilters
            val typeMatch = when {
                showUser && showSystem -> true
                showUser -> !app.isSystem
                showSystem -> app.isSystem
                else -> true
            }
            if (!typeMatch) return@filter false

            if (AppFilterTab.ANIP_MATCHED in activeFilters && !hasAnip) return@filter false
            if (AppFilterTab.CUSTOMIZED in activeFilters && !hasCustom) return@filter false
            if (AppFilterTab.WHITELIST in activeFilters && !isWhitelist) return@filter false
            true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("应用", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ExpressiveSearchBar(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "搜索应用名称或包名",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppFilterTab.entries.forEach { tab ->
                    val selected = tab in activeFilters
                    ExpressiveFilterChip(
                        selected = selected,
                        onClick = { viewModel.toggleAppFilter(tab) },
                        label = tab.label
                    )
                }
            }

            if (isLoadingApps) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LoadingIndicator(modifier = Modifier.size(52.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "正在扫描已安装应用…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (filteredApps.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "没有符合当前筛选条件的应用",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(
                        items = filteredApps,
                        key = { _, item -> item.packageName }
                    ) { index, app ->
                        val rule = appRules[app.packageName]
                        val anipIcon = anipByPkg[app.packageName]
                        AppListRow(
                            app = app,
                            rule = rule,
                            anipIcon = anipIcon,
                            cachedAnipImage = viewModel.getCachedAnipImage(app.packageName),
                            loadAnipImage = { icon -> viewModel.loadAnipImage(icon) },
                            shape = segmentedItemShape(index, filteredApps.size),
                            onClick = { selectedApp = app }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(20.dp)) }
                }
            }
        }
    }

    selectedApp?.let { app ->
        AppRuleDetailSheet(
            app = app,
            rule = appRules[app.packageName] ?: AppRule(packageName = app.packageName),
            anipIcon = anipByPkg[app.packageName],
            onDismiss = { selectedApp = null },
            onSaveCustomIcon = { bmp -> viewModel.saveCustomIcon(app.packageName, bmp) },
            onDeleteCustomIcon = { viewModel.deleteCustomIcon(app.packageName) },
            onUpdateRule = { transform -> viewModel.updateAppRule(app.packageName, transform) },
            onSendTest = { bmp, color ->
                viewModel.sendTestNotification(
                    title = app.label,
                    previewBitmap = bmp,
                    accentColor = color
                )
            }
        )
    }
}

@Composable
private fun AppListRow(
    app: InstalledAppItem,
    rule: AppRule?,
    anipIcon: NotificationIcon?,
    cachedAnipImage: ImageBitmap?,
    loadAnipImage: suspend (NotificationIcon) -> ImageBitmap?,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit
) {
    val iconImage = app.appIconImage
    var anipImage by remember(anipIcon?.packageName, cachedAnipImage) {
        mutableStateOf(cachedAnipImage)
    }
    LaunchedEffect(anipIcon?.packageName) {
        if (anipImage == null && anipIcon != null) {
            anipImage = loadAnipImage(anipIcon)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (iconImage != null) {
                Image(
                    bitmap = iconImage,
                    contentDescription = app.label,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (app.isSystem) {
                        StatusPill("系统", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (anipIcon != null) {
                        StatusPill("ANIP", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    if (rule?.hasCustomIcon == true) {
                        StatusPill("自定义", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                    if (rule?.noHandle == true) {
                        StatusPill("白名单", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }

            val badgeImage = anipImage
            if (badgeImage != null) {
                Spacer(modifier = Modifier.width(8.dp))
                val badgeColor = anipIcon?.color?.let { Color(it) }
                    ?: MaterialTheme.colorScheme.primary
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeColor),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = badgeImage,
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, container: Color, content: Color) {
    Surface(shape = CircleShape, color = container) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRuleDetailSheet(
    app: InstalledAppItem,
    rule: AppRule,
    anipIcon: NotificationIcon?,
    onDismiss: () -> Unit,
    onSaveCustomIcon: (Bitmap) -> Unit,
    onDeleteCustomIcon: () -> Unit,
    onUpdateRule: ((AppRule) -> AppRule) -> Unit,
    onSendTest: (Bitmap?, Int?) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var anipBitmap by remember(anipIcon?.packageName) { mutableStateOf<Bitmap?>(null) }
    var autoBitmap by remember(app.packageName) { mutableStateOf<Bitmap?>(null) }
    val customBitmap = remember(rule.customIconBase64) {
        rule.customIconBase64?.let { MonochromeProcessor.decodeBase64Bitmap(it) }
    }

    LaunchedEffect(anipIcon?.packageName) {
        anipBitmap = anipIcon?.loadBitmap()
    }
    LaunchedEffect(app.packageName) {
        autoBitmap = withContext(Dispatchers.Default) {
            app.appIconBitmap?.let { MonochromeProcessor.toMonochromeAuto(it) }
        }
    }

    var pickedRawBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val decoded = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
            if (decoded != null) {
                pickedRawBitmap = decoded
            }
        }
    }

    var previewSlot by remember(app.packageName, rule.hasCustomIcon, anipBitmap != null) {
        mutableStateOf(
            when {
                rule.hasCustomIcon -> 2
                anipIcon != null -> 1
                else -> 3
            }
        )
    }

    val effectivePreviewBitmap = when (previewSlot) {
        0 -> app.appIconBitmap
        1 -> anipBitmap ?: customBitmap ?: autoBitmap
        2 -> customBitmap ?: anipBitmap ?: autoBitmap
        else -> autoBitmap ?: anipBitmap ?: customBitmap
    }
    val effectiveAccent = anipIcon?.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary

    val launchPicker = {
        photoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header with clean top-right export icon button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                app.appIconBitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = app.label,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(15.dp))
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${app.packageName} · v${app.versionName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (rule.hasCustomIcon) {
                        FilledTonalIconButton(
                            onClick = onDeleteCustomIcon,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "移除自定义图标",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (effectivePreviewBitmap != null) {
                        FilledTonalButton(
                            onClick = { onSendTest(effectivePreviewBitmap, anipIcon?.color) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = "测试通知",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("测试")
                        }
                    }
                }
            }

            // Unified Status Bar + Notification Mockup
            NotificationMockupPreview(
                appName = app.label,
                iconBitmap = effectivePreviewBitmap,
                accentColor = effectiveAccent
            )

            // Uniform MD3E 4-Tile Icon Picker (Custom tile handles pick & replace directly)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconPreviewSlot(
                    label = "原图标",
                    bitmap = app.appIconBitmap,
                    tintWhite = false,
                    badgeColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    selected = previewSlot == 0,
                    onClick = { previewSlot = 0 },
                    modifier = Modifier.weight(1f)
                )
                IconPreviewSlot(
                    label = "ANIP",
                    bitmap = anipBitmap,
                    tintWhite = true,
                    badgeColor = effectiveAccent,
                    selected = previewSlot == 1,
                    onClick = { if (anipBitmap != null) previewSlot = 1 },
                    modifier = Modifier.weight(1f)
                )
                IconPreviewSlot(
                    label = "自定义",
                    bitmap = customBitmap,
                    tintWhite = true,
                    badgeColor = MaterialTheme.colorScheme.tertiary,
                    selected = previewSlot == 2,
                    emptyIcon = Icons.Rounded.AddPhotoAlternate,
                    onClick = {
                        if (customBitmap != null && previewSlot != 2) {
                            previewSlot = 2
                        } else {
                            launchPicker()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                IconPreviewSlot(
                    label = "算法",
                    bitmap = autoBitmap,
                    tintWhite = true,
                    badgeColor = MaterialTheme.colorScheme.secondary,
                    selected = previewSlot == 3,
                    onClick = { if (autoBitmap != null) previewSlot = 3 },
                    modifier = Modifier.weight(1f)
                )
            }

            // Per-App Behavior Switches (elevated tonal contrast against sheet background)
            ExpressiveSegmentedColumn {
                ExpressiveSwitchItem(
                    title = "加入白名单",
                    checked = rule.noHandle,
                    onCheckedChange = { checked -> onUpdateRule { it.copy(noHandle = checked) } },
                    icon = Icons.Rounded.Block,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = segmentedItemShape(0, 3)
                )
                ExpressiveSwitchItem(
                    title = "展开横幅通知",
                    checked = rule.expandHeadsUp,
                    onCheckedChange = { checked -> onUpdateRule { it.copy(expandHeadsUp = checked) } },
                    icon = Icons.Rounded.ViewAgenda,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = segmentedItemShape(1, 3)
                )
                ExpressiveSwitchItem(
                    title = "展开通知栏卡片",
                    checked = rule.expandStatusBar,
                    onCheckedChange = { checked -> onUpdateRule { it.copy(expandStatusBar = checked) } },
                    icon = Icons.Rounded.UnfoldMore,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = segmentedItemShape(2, 3)
                )
            }
        }
    }

    pickedRawBitmap?.let { raw ->
        CustomIconEditorDialog(
            rawBitmap = raw,
            onDismiss = { pickedRawBitmap = null },
            onConfirm = { processed ->
                pickedRawBitmap = null
                onSaveCustomIcon(processed)
            }
        )
    }
}

@Composable
private fun IconPreviewSlot(
    label: String,
    bitmap: Bitmap?,
    tintWhite: Boolean,
    badgeColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val corner by animateDpAsState(
        targetValue = if (selected) 22.dp else 18.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "slotCorner"
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "slotBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "slotText"
    )
    val shape = RoundedCornerShape(corner)

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = bgColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (bitmap != null) badgeColor
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = label,
                        colorFilter = if (tintWhite) ColorFilter.tint(Color.White) else null,
                        modifier = Modifier.size(if (tintWhite) 22.dp else 34.dp)
                    )
                } else if (emptyIcon != null) {
                    Icon(
                        imageVector = emptyIcon,
                        contentDescription = label,
                        tint = textColor,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        "—",
                        style = MaterialTheme.typography.labelMedium,
                        color = textColor
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = textColor
            )
        }
    }
}

@Composable
private fun CustomIconEditorDialog(
    rawBitmap: Bitmap,
    onDismiss: () -> Unit,
    onConfirm: (Bitmap) -> Unit
) {
    var monochrome by remember { mutableStateOf(true) }
    var invert by remember { mutableStateOf(false) }
    var roundClip by remember { mutableStateOf(false) }
    var trimBorder by remember { mutableStateOf(true) }
    var preview by remember { mutableStateOf(rawBitmap) }

    LaunchedEffect(rawBitmap, monochrome, invert, roundClip, trimBorder) {
        preview = withContext(Dispatchers.Default) {
            MonochromeProcessor.processCustomIcon(
                input = rawBitmap,
                monochrome = monochrome,
                invert = invert,
                roundClip = roundClip,
                trimBorder = trimBorder
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义图标处理") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color(0xFF1A1B24)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = "预览",
                        modifier = Modifier.size(72.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpressiveFilterChip(
                        selected = monochrome,
                        onClick = { monochrome = !monochrome },
                        label = "单色提取",
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveFilterChip(
                        selected = invert,
                        onClick = { invert = !invert },
                        label = "反色",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpressiveFilterChip(
                        selected = trimBorder,
                        onClick = { trimBorder = !trimBorder },
                        label = "裁透明边",
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveFilterChip(
                        selected = roundClip,
                        onClick = { roundClip = !roundClip },
                        label = "圆形裁剪",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(preview) }, shape = CircleShape) {
                Text("保存应用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
