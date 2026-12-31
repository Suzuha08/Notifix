package com.notifix.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.highcapable.anip.sdk.entity.NotificationIcon
import com.highcapable.anip.sdk.type.IconCategory
import com.notifix.app.data.AnipSyncState
import com.notifix.app.ui.NotifixViewModel
import com.notifix.app.ui.components.ExpressiveConnectedSegmentedRow
import com.notifix.app.ui.components.ExpressiveSearchBar
import com.notifix.app.ui.components.NotificationMockupPreview

private val categoryTabs = listOf(
    IconCategory.ALL to "全部",
    IconCategory.APP to "应用",
    IconCategory.GAME to "游戏",
    IconCategory.SYSTEM to "系统"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(viewModel: NotifixViewModel) {
    val anipIcons by viewModel.anipIcons.collectAsState()
    val syncState by viewModel.anipSyncState.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()

    val installedPkgSet = remember(installedApps) { installedApps.mapTo(HashSet()) { it.packageName } }

    var selectedCategory by remember { mutableStateOf(IconCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedIcon by remember { mutableStateOf<NotificationIcon?>(null) }

    val categoryIcons = remember(anipIcons, selectedCategory) {
        viewModel.getAnipIconsByCategory(selectedCategory)
    }

    val filteredIcons = remember(categoryIcons, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) categoryIcons
        else categoryIcons.filter { icon ->
            icon.label.lowercase().contains(q) ||
                icon.packageName.lowercase().contains(q) ||
                icon.availableLabels.values.any { it.lowercase().contains(q) } ||
                icon.contributors.any { it.lowercase().contains(q) }
        }
    }

    val isSyncing = syncState is AnipSyncState.Syncing
    val syncButtonRadius by animateDpAsState(
        targetValue = if (isSyncing) 28.dp else 20.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "syncRadius"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Unified Top Search + Redesigned Expressive Sync Action (no redundant top-left title)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ExpressiveSearchBar(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "搜索图标或包名",
                modifier = Modifier.weight(1f)
            )

            Surface(
                modifier = Modifier
                    .height(56.dp)
                    .clip(RoundedCornerShape(syncButtonRadius))
                    .clickable(enabled = !isSyncing) { viewModel.syncAnip() },
                shape = RoundedCornerShape(syncButtonRadius),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isSyncing,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "syncActionContent"
                    ) { syncing ->
                        if (syncing) {
                            LoadingIndicator(
                                modifier = Modifier.size(28.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = "同步 ANIP",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "同步",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Borderless MD3E Connected Category Tabs
        ExpressiveConnectedSegmentedRow(
            items = categoryTabs,
            selected = selectedCategory,
            onSelect = { selectedCategory = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        if (filteredIcons.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    if (isSyncing) {
                        LoadingIndicator(modifier = Modifier.size(56.dp))
                        Text("正在同步 ANIP 资源…")
                    } else if (anipIcons.isEmpty()) {
                        Text(
                            "尚未同步 ANIP 图标库",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Button(
                            onClick = { viewModel.syncAnip() },
                            shape = CircleShape
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("同步 ANIP")
                        }
                    } else {
                        Text(
                            "没有匹配的图标",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = filteredIcons,
                    key = { it.packageName }
                ) { icon ->
                    AnipIconGridCard(
                        icon = icon,
                        isInstalled = icon.packageName in installedPkgSet,
                        cachedImage = viewModel.getCachedAnipImage(icon.packageName),
                        loadImage = { viewModel.loadAnipImage(icon) },
                        onClick = { selectedIcon = icon }
                    )
                }
            }
        }
    }

    selectedIcon?.let { icon ->
        AnipIconDetailSheet(
            icon = icon,
            isInstalled = icon.packageName in installedPkgSet,
            onDismiss = { selectedIcon = null },
            onSavePng = { bmp -> viewModel.saveBitmapToGallery(bmp, "anip_${icon.packageName}") }
        )
    }
}

@Composable
private fun AnipIconGridCard(
    icon: NotificationIcon,
    isInstalled: Boolean,
    cachedImage: ImageBitmap?,
    loadImage: suspend () -> ImageBitmap?,
    onClick: () -> Unit
) {
    var image by remember(icon.packageName, cachedImage) { mutableStateOf(cachedImage) }
    LaunchedEffect(icon.packageName) {
        if (image == null) {
            image = loadImage()
        }
    }
    val accent = icon.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    image?.let { img ->
                        Image(
                            bitmap = img,
                            contentDescription = icon.label,
                            colorFilter = ColorFilter.tint(Color.White),
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isInstalled) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                "已安装",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (icon.overlay) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                "强制替换",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Column {
                Text(
                    text = icon.label.ifBlank { icon.packageName },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = icon.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnipIconDetailSheet(
    icon: NotificationIcon,
    isInstalled: Boolean,
    onDismiss: () -> Unit,
    onSavePng: (Bitmap) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var bitmap by remember(icon.packageName) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(icon.packageName) {
        bitmap = icon.loadBitmap()
    }
    val accent = icon.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    val colorHex = remember(icon.color) {
        icon.color?.let { String.format("#%06X", 0xFFFFFF and it) } ?: "默认主题色"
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
            Column {
                Text(
                    text = icon.label.ifBlank { icon.packageName },
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = icon.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            NotificationMockupPreview(
                appName = icon.label.ifBlank { icon.packageName },
                iconBitmap = bitmap,
                accentColor = accent
            )

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetadataLine("应用主题色", colorHex)
                    MetadataLine("强制覆盖灰度", if (icon.overlay) "是" else "否")
                    MetadataLine("本机安装", if (isInstalled) "已安装" else "未安装")
                    MetadataLine(
                        "贡献者",
                        icon.contributors.joinToString(", ").ifBlank { "ANIP Community" }
                    )
                }
            }

            bitmap?.let { bmp ->
                FilledTonalButton(
                    onClick = { onSavePng(bmp) },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导出 PNG")
                }
            }
        }
    }
}

@Composable
private fun MetadataLine(label: String, value: String) {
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
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
