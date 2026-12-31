package com.notifix.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ForwardToInbox
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notifix.app.BuildConfig
import com.notifix.app.data.model.AnipSourceMode
import com.notifix.app.data.model.SystemVariantOption
import com.notifix.app.ui.NotifixViewModel
import com.notifix.app.ui.components.ExpressiveActionItem
import com.notifix.app.ui.components.ExpressiveSectionHeader
import com.notifix.app.ui.components.ExpressiveSegmentedColumn
import com.notifix.app.ui.components.ExpressiveSwitchItem
import com.notifix.app.ui.components.ExpressiveTextField
import com.notifix.app.ui.components.segmentedItemShape
import com.notifix.app.util.SystemUiActions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: NotifixViewModel) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsState()
    val legacyIcons by viewModel.legacyIcons.collectAsState()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var showVariantDialog by remember { mutableStateOf(false) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }

    val legacyJsonPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLegacyJson(uri)
        }
    }

    val notificationGranted = remember(context) {
        SystemUiActions.hasNotificationPermission(context)
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("设置", fontWeight = FontWeight.Bold) },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Section 1: Core Fix Engine
            item {
                Column {
                    ExpressiveSectionHeader(title = "图标策略")
                    Spacer(modifier = Modifier.height(4.dp))
                    ExpressiveSegmentedColumn {
                        ExpressiveSwitchItem(
                            title = "跳过原生灰度图标",
                            checked = config.skipGrayscale,
                            onCheckedChange = { checked ->
                                viewModel.updateConfig { it.copy(skipGrayscale = checked) }
                            },
                            icon = Icons.Rounded.FilterBAndW,
                            shape = segmentedItemShape(0, 4)
                        )
                        ExpressiveSwitchItem(
                            title = "强制覆盖原生灰度图标",
                            subtitle = "对 ANIP 标记为需强制替换的应用忽略上一项",
                            checked = config.respectAnipOverlay,
                            onCheckedChange = { checked ->
                                viewModel.updateConfig { it.copy(respectAnipOverlay = checked) }
                            },
                            icon = Icons.Rounded.Layers,
                            shape = segmentedItemShape(1, 4)
                        )
                        ExpressiveSwitchItem(
                            title = "通知强调色跟随应用",
                            subtitle = "通知栏图标底色自动同步 ANIP 应用配色",
                            checked = config.applyAnipColor,
                            onCheckedChange = { checked ->
                                viewModel.updateConfig { it.copy(applyAnipColor = checked) }
                            },
                            icon = Icons.Rounded.Palette,
                            shape = segmentedItemShape(2, 4)
                        )
                        ExpressiveSwitchItem(
                            title = "始终处理代理推送",
                            subtitle = "HMS / MiPush / FCM 忽略白名单",
                            checked = config.alwaysHandleProxyNotice,
                            onCheckedChange = { checked ->
                                viewModel.updateConfig { it.copy(alwaysHandleProxyNotice = checked) }
                            },
                            icon = Icons.AutoMirrored.Rounded.ForwardToInbox,
                            shape = segmentedItemShape(3, 4)
                        )
                    }
                }
            }

            // Section 2: Android 16/17 SystemUI Enhancements
            item {
                Column {
                    ExpressiveSectionHeader(title = "SystemUI")
                    Spacer(modifier = Modifier.height(4.dp))
                    ExpressiveSegmentedColumn {
                        ExpressiveSwitchItem(
                            title = "强制单色小图标",
                            subtitle = "抑制 Android 16/17 桌面图标替代",
                            checked = config.forceMonochromeSmallIcon,
                            onCheckedChange = { checked ->
                                viewModel.updateConfig { it.copy(forceMonochromeSmallIcon = checked) }
                            },
                            icon = Icons.Rounded.AutoFixHigh,
                            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = segmentedItemShape(0, 3)
                        )
                        ExpressiveSwitchItem(
                            title = "允许彩色通知图标",
                            checked = config.showColoredIcons,
                            onCheckedChange = { checked ->
                                viewModel.updateConfig { it.copy(showColoredIcons = checked) }
                            },
                            icon = Icons.Rounded.ColorLens,
                            shape = segmentedItemShape(1, 3)
                        )
                        ExpressiveSwitchItem(
                            title = "全局自动展开通知",
                            checked = config.expandAllNotice,
                            onCheckedChange = { checked ->
                                viewModel.updateConfig { it.copy(expandAllNotice = checked) }
                            },
                            icon = Icons.Rounded.UnfoldMore,
                            shape = segmentedItemShape(2, 3)
                        )
                    }
                }
            }

            // Section 3: ANIP Source & Legacy Import
            item {
                Column {
                    ExpressiveSectionHeader(title = "ANIP 图标源")
                    Spacer(modifier = Modifier.height(4.dp))
                    ExpressiveSegmentedColumn {
                        ExpressiveActionItem(
                            title = "系统图标变体",
                            trailingText = variantDisplayName(config.anipSystemVariant),
                            icon = Icons.Rounded.Devices,
                            shape = segmentedItemShape(0, 3),
                            onClick = { showVariantDialog = true }
                        )
                        ExpressiveActionItem(
                            title = "远程更新源",
                            subtitle = sourceSummary(
                                config.anipSourceMode,
                                config.anipMirrorPrefix,
                                config.anipCustomManifestUrl
                            ),
                            trailingText = sourceShortLabel(config.anipSourceMode),
                            icon = Icons.Rounded.CloudSync,
                            shape = segmentedItemShape(1, 3),
                            onClick = { showSourceDialog = true }
                        )
                        ExpressiveActionItem(
                            title = "导入旧版 JSON 图标包",
                            trailingText = if (legacyIcons.isEmpty()) null else "${legacyIcons.size}",
                            icon = Icons.Rounded.FileUpload,
                            shape = segmentedItemShape(2, 3),
                            onClick = { legacyJsonPicker.launch(arrayOf("application/json", "*/*")) }
                        )
                    }
                }
            }

            // Section 4: System & Diagnostics
            item {
                Column {
                    ExpressiveSectionHeader(title = "诊断")
                    Spacer(modifier = Modifier.height(4.dp))
                    ExpressiveSegmentedColumn {
                        ExpressiveActionItem(
                            title = "通知权限",
                            trailingText = if (notificationGranted) "已授权" else "去开启",
                            icon = Icons.Rounded.Shield,
                            shape = segmentedItemShape(0, 3),
                            onClick = {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                try {
                                    context.startActivity(intent)
                                } catch (_: Throwable) {
                                }
                            }
                        )
                        ExpressiveActionItem(
                            title = "发送测试通知",
                            icon = Icons.Rounded.NotificationsActive,
                            shape = segmentedItemShape(1, 3),
                            onClick = { viewModel.sendTestNotification() }
                        )
                        ExpressiveActionItem(
                            title = "重启 SystemUI",
                            icon = Icons.Rounded.RestartAlt,
                            iconContainerColor = MaterialTheme.colorScheme.errorContainer,
                            iconTint = MaterialTheme.colorScheme.onErrorContainer,
                            shape = segmentedItemShape(2, 3),
                            onClick = { showRestartDialog = true }
                        )
                    }
                }
            }

            // Compact About Row (opens GitHub project homepage)
            item {
                val aboutShape = RoundedCornerShape(24.dp)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(aboutShape)
                        .clickable {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/Suzuha08/Notifix")
                            )
                            try {
                                context.startActivity(intent)
                            } catch (_: Throwable) {
                            }
                        },
                    shape = aboutShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Notifix v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "GitHub · AGPL-3.0 · ANIP (Apache-2.0)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "打开 GitHub",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    if (showVariantDialog) {
        AlertDialog(
            onDismissRequest = { showVariantDialog = false },
            title = { Text("系统图标变体") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SystemVariantOption.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateConfig { it.copy(anipSystemVariant = option) }
                                    showVariantDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = config.anipSystemVariant == option,
                                onClick = {
                                    viewModel.updateConfig { it.copy(anipSystemVariant = option) }
                                    showVariantDialog = false
                                }
                            )
                            Text(variantDisplayName(option), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVariantDialog = false }) { Text("关闭") }
            }
        )
    }

    if (showSourceDialog) {
        AnipSourceDialog(
            currentMode = config.anipSourceMode,
            currentMirror = config.anipMirrorPrefix,
            currentCustomUrl = config.anipCustomManifestUrl,
            onDismiss = { showSourceDialog = false },
            onSave = { mode, mirror, customUrl ->
                viewModel.updateConfig {
                    it.copy(
                        anipSourceMode = mode,
                        anipMirrorPrefix = mirror.trim(),
                        anipCustomManifestUrl = customUrl.trim()
                    )
                }
                showSourceDialog = false
            }
        )
    }

    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            title = { Text("重启 SystemUI？") },
            text = { Text("需要 Root 权限，屏幕会短暂重新加载。") },
            confirmButton = {
                Button(
                    onClick = {
                        showRestartDialog = false
                        viewModel.restartSystemUi()
                    },
                    shape = CircleShape
                ) { Text("重启") }
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun AnipSourceDialog(
    currentMode: AnipSourceMode,
    currentMirror: String,
    currentCustomUrl: String,
    onDismiss: () -> Unit,
    onSave: (AnipSourceMode, String, String) -> Unit
) {
    var mode by remember { mutableStateOf(currentMode) }
    var mirror by remember { mutableStateOf(currentMirror) }
    var customUrl by remember { mutableStateOf(currentCustomUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("远程更新源") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AnipSourceMode.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { mode = option }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = mode == option, onClick = { mode = option })
                        Text(sourceShortLabel(option), style = MaterialTheme.typography.titleSmall)
                    }
                }
                if (mode == AnipSourceMode.GITHUB_MIRROR) {
                    ExpressiveTextField(
                        value = mirror,
                        onValueChange = { mirror = it },
                        label = "镜像前缀 URL",
                        placeholder = "https://gh-proxy.org/"
                    )
                }
                if (mode == AnipSourceMode.CUSTOM_MANIFEST) {
                    ExpressiveTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        label = "anip-release.json URL",
                        placeholder = "https://example.com/anip-release.json"
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(mode, mirror, customUrl) },
                shape = CircleShape
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private fun variantDisplayName(option: SystemVariantOption): String = when (option) {
    SystemVariantOption.NONE -> "无"
    SystemVariantOption.COMMON -> "Common"
    SystemVariantOption.MIOS -> "MiOS / HyperOS"
    SystemVariantOption.COLOROS -> "ColorOS"
}

private fun sourceShortLabel(mode: AnipSourceMode): String = when (mode) {
    AnipSourceMode.GITHUB_OFFICIAL -> "GitHub"
    AnipSourceMode.GITHUB_MIRROR -> "镜像代理"
    AnipSourceMode.CUSTOM_MANIFEST -> "自定义"
}

private fun sourceSummary(mode: AnipSourceMode, mirror: String, customUrl: String): String? = when (mode) {
    AnipSourceMode.GITHUB_OFFICIAL -> null
    AnipSourceMode.GITHUB_MIRROR -> mirror.ifBlank { null }
    AnipSourceMode.CUSTOM_MANIFEST -> customUrl.ifBlank { null }
}
