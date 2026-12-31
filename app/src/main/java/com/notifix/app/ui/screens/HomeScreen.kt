package com.notifix.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.zIndex
import com.notifix.app.BuildConfig
import com.notifix.app.R
import com.notifix.app.data.AnipSyncState
import com.notifix.app.data.model.FixStrategyType
import com.notifix.app.data.model.StrategyItem
import com.notifix.app.ui.AppFilterTab
import com.notifix.app.ui.NotifixViewModel
import com.notifix.app.ui.components.ExpressiveSectionHeader
import com.notifix.app.ui.components.ExpressiveSegmentedColumn
import com.notifix.app.ui.components.ExpressiveStatTile
import com.notifix.app.ui.components.segmentedItemShape
import com.notifix.app.ui.theme.NotifixDisplayFont
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    viewModel: NotifixViewModel,
    onNavigateToLibrary: () -> Unit,
    onNavigateToApps: (AppFilterTab?) -> Unit
) {
    val config by viewModel.config.collectAsState()
    val appRules by viewModel.appRules.collectAsState()
    val anipIcons by viewModel.anipIcons.collectAsState()
    val anipSyncState by viewModel.anipSyncState.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()

    val strategies = remember(config.strategies) { config.normalizedStrategies() }
    val matchedInstalledCount = remember(installedApps, anipIcons) {
        if (anipIcons.isEmpty()) 0
        else {
            val anipPkgs = anipIcons.mapTo(HashSet()) { it.packageName }
            installedApps.count { it.packageName in anipPkgs }
        }
    }
    val customCount = remember(appRules) { appRules.values.count { it.hasCustomIcon } }
    val whitelistCount = remember(appRules) { appRules.values.count { it.noHandle } }

    var showRestartDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Centered geometric display wordmark
        item(key = "wordmark") {
            Text(
                text = stringResource(R.string.app_name),
                fontFamily = NotifixDisplayFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 36.sp,
                letterSpacing = (-0.6).sp,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 6.dp)
            )
        }

        // 2. Refined High-Contrast Expressive Status Card
        item(key = "hero") {
            HeroStatusBanner(
                isActive = viewModel.isXposedActive,
                onRestartSystemUi = { showRestartDialog = true }
            )
        }

        // 3. First-run ANIP sync prompt if cache is empty
        item(key = "anip_prompt") {
            AnimatedVisibility(visible = anipIcons.isEmpty()) {
                AnipQuickSyncCard(
                    syncState = anipSyncState,
                    onSyncClick = { viewModel.syncAnip() }
                )
            }
        }

        // 4. Interactive 2x2 Stats Grid (spring transitions to Library / filtered Apps)
        item(key = "stats") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ExpressiveStatTile(
                        value = anipIcons.size.toString(),
                        label = "ANIP 图标",
                        icon = Icons.Rounded.Collections,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = onNavigateToLibrary,
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveStatTile(
                        value = matchedInstalledCount.toString(),
                        label = "已匹配",
                        icon = Icons.Rounded.Apps,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { onNavigateToApps(AppFilterTab.ANIP_MATCHED) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ExpressiveStatTile(
                        value = customCount.toString(),
                        label = "自定义",
                        icon = Icons.Rounded.Image,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        onClick = { onNavigateToApps(AppFilterTab.CUSTOMIZED) },
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveStatTile(
                        value = whitelistCount.toString(),
                        label = "白名单",
                        icon = Icons.Rounded.Block,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        onClick = { onNavigateToApps(AppFilterTab.WHITELIST) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 5. Spacious, Anti-Mistap Flat MD3E Priority List (Left = Drag Handle, Right = Switch)
        item(key = "pipeline") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlatVisualPrioritySection(
                    strategies = strategies,
                    onMove = { from, to -> viewModel.moveStrategy(from, to) },
                    onToggle = { type, enabled -> viewModel.toggleStrategy(type, enabled) }
                )
                AnipHelpBubbleHint()
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
            title = { Text("重启 SystemUI？") },
            text = { Text("需要 Root 权限，屏幕会短暂重新加载。") },
            confirmButton = {
                Button(
                    onClick = {
                        showRestartDialog = false
                        viewModel.restartSystemUi()
                    },
                    shape = CircleShape
                ) {
                    Text("重启")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun HeroStatusBanner(
    isActive: Boolean,
    onRestartSystemUi: () -> Unit
) {
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }
    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onError
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (isActive) R.string.status_active else R.string.status_inactive
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isActive) {
                        "v${BuildConfig.VERSION_NAME}"
                    } else {
                        "v${BuildConfig.VERSION_NAME} · 请在 LSPosed 勾选系统界面"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.82f)
                )
            }
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onRestartSystemUi),
                shape = CircleShape,
                color = contentColor.copy(alpha = 0.16f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = stringResource(R.string.action_restart_systemui),
                        tint = contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "重启",
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnipQuickSyncCard(
    syncState: AnipSyncState,
    onSyncClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (syncState is AnipSyncState.Syncing) {
                LoadingIndicator(modifier = Modifier.size(36.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Text(
                text = "同步 ANIP 图标库",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onSyncClick,
                enabled = syncState !is AnipSyncState.Syncing,
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (syncState is AnipSyncState.Syncing) "同步中" else "同步")
            }
        }
    }
}

/**
 * Spacious, zero-nesting MD3E priority list with physically separated interaction zones:
 * - Far Left: Large dedicated drag handle (vertical drag to reorder, zero mistap with toggle)
 * - Middle: Strategy icon + title
 * - Far Right: Clean toggle switch (opposite end from drag handle)
 */
@Composable
private fun FlatVisualPrioritySection(
    strategies: List<StrategyItem>,
    onMove: (from: Int, to: Int) -> Unit,
    onToggle: (FixStrategyType, Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val rowStepPx = remember(density) { with(density) { 72.dp.toPx() } }

    var draggingType by remember { mutableStateOf<FixStrategyType?>(null) }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ExpressiveSectionHeader(title = "替换优先级")

        ExpressiveSegmentedColumn {
            strategies.forEachIndexed { index, item ->
                val meta = strategyMeta(item.type)
                val isDragging = draggingType == item.type
                val shape = segmentedItemShape(index, strategies.size)

                val containerColor by animateColorAsState(
                    targetValue = if (item.enabled) {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "strategySurfaceColor"
                )
                val badgeBg by animateColorAsState(
                    targetValue = if (item.enabled) {
                        meta.containerColor
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "strategyBadgeBg"
                )
                val badgeFg by animateColorAsState(
                    targetValue = if (item.enabled) {
                        meta.contentColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "strategyBadgeFg"
                )
                val dragScale by animateFloatAsState(
                    targetValue = if (isDragging) 1.025f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    label = "dragScale"
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 2f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetY else 0f
                            scaleX = dragScale
                            scaleY = dragScale
                        }
                        .clip(shape)
                        .pointerInput(strategies) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingType = item.type
                                    draggingIndex = strategies.indexOfFirst { it.type == item.type }
                                    dragOffsetY = 0f
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDragEnd = {
                                    draggingType = null
                                    draggingIndex = -1
                                    dragOffsetY = 0f
                                },
                                onDragCancel = {
                                    draggingType = null
                                    draggingIndex = -1
                                    dragOffsetY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetY += dragAmount.y
                                    val cur = draggingIndex
                                    if (cur >= 0) {
                                        if (dragOffsetY > rowStepPx * 0.55f && cur < strategies.lastIndex) {
                                            onMove(cur, cur + 1)
                                            draggingIndex = cur + 1
                                            dragOffsetY -= rowStepPx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        } else if (dragOffsetY < -rowStepPx * 0.55f && cur > 0) {
                                            onMove(cur, cur - 1)
                                            draggingIndex = cur - 1
                                            dragOffsetY += rowStepPx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                            )
                        },
                    shape = shape,
                    color = containerColor,
                    shadowElevation = if (isDragging) 6.dp else 0.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(68.dp)
                            .padding(start = 6.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Dedicated Far-Left Drag Grab Zone (physically isolated from Switch)
                        Box(
                            modifier = Modifier
                                .size(width = 44.dp, height = 56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .pointerInput(strategies) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            draggingType = item.type
                                            draggingIndex = strategies.indexOfFirst { it.type == item.type }
                                            dragOffsetY = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        },
                                        onDragEnd = {
                                            draggingType = null
                                            draggingIndex = -1
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggingType = null
                                            draggingIndex = -1
                                            dragOffsetY = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount
                                            val cur = draggingIndex
                                            if (cur >= 0) {
                                                if (dragOffsetY > rowStepPx * 0.55f && cur < strategies.lastIndex) {
                                                    onMove(cur, cur + 1)
                                                    draggingIndex = cur + 1
                                                    dragOffsetY -= rowStepPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                } else if (dragOffsetY < -rowStepPx * 0.55f && cur > 0) {
                                                    onMove(cur, cur - 1)
                                                    draggingIndex = cur - 1
                                                    dragOffsetY += rowStepPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = "拖动排序",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = meta.icon,
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = meta.fullLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (item.enabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                text = "优先级 ${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Dedicated Far-Right Switch (impossible to mistap with left drag zone)
                        Switch(
                            checked = item.enabled,
                            onCheckedChange = { enabled ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggle(item.type, enabled)
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnipHelpBubbleHint() {
    val scope = rememberCoroutineScope()
    val tooltipState = rememberTooltipState(isPersistent = true)
    val density = LocalDensity.current
    val horizontalMarginPx = remember(density) { with(density) { 20.dp.roundToPx() } }
    val basePositionProvider = TooltipDefaults.rememberTooltipPositionProvider(
        positioning = TooltipAnchorPosition.Above,
        spacingBetweenTooltipAndAnchor = 10.dp
    )
    val insetPositionProvider = remember(basePositionProvider, horizontalMarginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val base = basePositionProvider.calculatePosition(
                    anchorBounds = anchorBounds,
                    windowSize = windowSize,
                    layoutDirection = layoutDirection,
                    popupContentSize = popupContentSize
                )
                val maxX = (windowSize.width - popupContentSize.width - horizontalMarginPx)
                    .coerceAtLeast(horizontalMarginPx)
                val clampedX = base.x.coerceIn(horizontalMarginPx, maxX)
                return IntOffset(clampedX, base.y)
            }
        }
    }

    TooltipBox(
        positionProvider = insetPositionProvider,
        tooltip = {
            RichTooltip(
                modifier = Modifier.widthIn(max = 296.dp),
                title = { Text("什么是 ANIP？") },
                caretShape = TooltipDefaults.caretShape(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    "Android Notification Icon Project 是社区维护的开源单色通知图标适配计划，为未适配规范的应用提供统一透明单色通知图标与应用配色。"
                )
            }
        },
        state = tooltipState
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .clickable {
                    scope.launch {
                        if (tooltipState.isVisible) tooltipState.dismiss() else tooltipState.show()
                    }
                }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = "ANIP 说明",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "ANIP 是什么",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class StrategyVisualMeta(
    val fullLabel: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
)

@Composable
private fun strategyMeta(type: FixStrategyType): StrategyVisualMeta = when (type) {
    FixStrategyType.CUSTOM -> StrategyVisualMeta(
        fullLabel = "自定义图标",
        icon = Icons.Rounded.Image,
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    )
    FixStrategyType.ANIP_LIBRARY -> StrategyVisualMeta(
        fullLabel = "ANIP 图标库",
        icon = Icons.Rounded.Collections,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    )
    FixStrategyType.AUTO_MONOCHROME -> StrategyVisualMeta(
        fullLabel = "单色算法",
        icon = Icons.Rounded.AutoAwesome,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )
}
