package com.notifix.app.ui

import android.app.Application
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.highcapable.anip.sdk.Anip
import com.highcapable.anip.sdk.entity.NotificationIcon
import com.highcapable.anip.sdk.type.IconCategory
import com.notifix.app.NotifixApp
import com.notifix.app.data.AnipSyncState
import com.notifix.app.data.MonochromeProcessor
import com.notifix.app.data.NotifixRepository
import com.notifix.app.data.model.AppRule
import com.notifix.app.data.model.FixStrategyType
import com.notifix.app.data.model.LegacyIconEntry
import com.notifix.app.data.model.NotifixConfig
import com.notifix.app.util.SystemUiActions
import com.notifix.app.xposed.XposedStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

enum class AppFilterTab(val label: String) {
    USER("用户应用"),
    SYSTEM("系统应用"),
    ANIP_MATCHED("ANIP 匹配"),
    CUSTOMIZED("已自定义"),
    WHITELIST("白名单")
}

@Immutable
data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val labelLower: String,
    val packageNameLower: String,
    val versionName: String,
    val isSystem: Boolean,
    val appIconBitmap: Bitmap?,
    val appIconImage: ImageBitmap?
)

class NotifixViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: NotifixRepository =
        (application as NotifixApp).repository

    val isXposedActive: Boolean = XposedStatus.isModuleActive()

    val config: StateFlow<NotifixConfig> = repository.config
    val appRules: StateFlow<Map<String, AppRule>> = repository.appRules
    val legacyIcons: StateFlow<Map<String, LegacyIconEntry>> = repository.legacyIcons
    val anipIcons: StateFlow<List<NotificationIcon>> = repository.anipIcons
    val anipTimestamp: StateFlow<Long> = repository.anipTimestamp
    val anipSyncState: StateFlow<AnipSyncState> = repository.anipSyncState

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(true)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _appFilters = MutableStateFlow(setOf(AppFilterTab.USER))
    val appFilters: StateFlow<Set<AppFilterTab>> = _appFilters.asStateFlow()

    private val anipImageCache = ConcurrentHashMap<String, ImageBitmap>()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun getCachedAnipImage(packageName: String): ImageBitmap? = anipImageCache[packageName]

    suspend fun loadAnipImage(icon: NotificationIcon): ImageBitmap? {
        anipImageCache[icon.packageName]?.let { return it }
        val bmp = icon.loadBitmap() ?: return null
        val image = withContext(Dispatchers.Default) { bmp.asImageBitmap() }
        anipImageCache[icon.packageName] = image
        return image
    }

    fun toggleAppFilter(tab: AppFilterTab) {
        val current = _appFilters.value
        _appFilters.value = if (tab in current) current - tab else current + tab
    }

    fun applyQuickAppFilter(tab: AppFilterTab) {
        _appFilters.value = setOf(tab)
    }

    init {
        refreshInstalledApps()
        // Pre-warm ImageBitmap cache for installed ANIP-matched apps off the main thread
        // so jumping from Home stat cards to Apps renders instantly without frame drops.
        viewModelScope.launch(Dispatchers.IO) {
            combine(installedApps, anipIcons) { apps, icons -> apps to icons }
                .collect { (apps, icons) ->
                    if (apps.isEmpty() || icons.isEmpty()) return@collect
                    val byPkg = icons.associateBy { it.packageName }
                    for (app in apps) {
                        val icon = byPkg[app.packageName] ?: continue
                        if (!anipImageCache.containsKey(app.packageName)) {
                            icon.loadBitmap()?.let { bmp ->
                                anipImageCache[app.packageName] = bmp.asImageBitmap()
                            }
                        }
                    }
                }
        }
    }

    fun getAnipIcon(packageName: String): NotificationIcon? =
        repository.getAnipIcon(packageName)

    fun getAnipIconsByCategory(category: IconCategory): List<NotificationIcon> =
        repository.getAnipIconsByCategory(category)

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            val list = withContext(Dispatchers.IO) {
                val pm = getApplication<Application>().packageManager
                val packages = pm.getInstalledPackages(0)
                packages.mapNotNull { pkgInfo ->
                    val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                    val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val label = runCatching {
                        pm.getApplicationLabel(appInfo).toString()
                    }.getOrDefault(pkgInfo.packageName)
                    val iconBmp = runCatching {
                        val drawable = pm.getApplicationIcon(appInfo)
                        val raw = MonochromeProcessor.drawableToBitmap(drawable, defaultSize = 96)
                        if (raw.width > 96 || raw.height > 96) {
                            Bitmap.createScaledBitmap(raw, 96, 96, true)
                        } else {
                            raw
                        }
                    }.getOrNull()
                    InstalledAppItem(
                        packageName = pkgInfo.packageName,
                        label = label,
                        labelLower = label.lowercase(),
                        packageNameLower = pkgInfo.packageName.lowercase(),
                        versionName = pkgInfo.versionName ?: "—",
                        isSystem = isSystem,
                        appIconBitmap = iconBmp,
                        appIconImage = iconBmp?.asImageBitmap()
                    )
                }.sortedWith(
                    compareBy<InstalledAppItem> { it.isSystem }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
                )
            }
            _installedApps.value = list
            _isLoadingApps.value = false
        }
    }

    fun syncAnip() {
        viewModelScope.launch {
            val result = repository.syncAnip()
            val message = when (result.status) {
                Anip.FetchResult.Status.SUCCESS ->
                    "ANIP 图标库已更新，共载入 ${repository.anipIcons.value.size} 个图标"
                Anip.FetchResult.Status.UP_TO_DATE ->
                    "ANIP 图标库已是最新版本（${repository.anipIcons.value.size} 个图标）"
                Anip.FetchResult.Status.FAILED -> {
                    val state = repository.anipSyncState.value
                    if (state is AnipSyncState.Error) state.message else "同步失败：${result.message}"
                }
            }
            _events.tryEmit(message)
        }
    }

    fun moveStrategy(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.moveStrategy(fromIndex, toIndex)
        }
    }

    fun toggleStrategy(type: FixStrategyType, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleStrategy(type, enabled)
        }
    }

    fun updateConfig(transform: (NotifixConfig) -> NotifixConfig) {
        viewModelScope.launch {
            repository.updateConfig(transform = transform)
        }
    }

    fun updateAppRule(packageName: String, transform: (AppRule) -> AppRule) {
        viewModelScope.launch {
            repository.updateAppRule(packageName, transform)
        }
    }

    fun saveCustomIcon(packageName: String, bitmap: Bitmap) {
        viewModelScope.launch {
            repository.saveCustomIcon(packageName, bitmap)
            _events.tryEmit("已保存自定义通知图标")
        }
    }

    fun deleteCustomIcon(packageName: String) {
        viewModelScope.launch {
            repository.deleteCustomIcon(packageName)
            _events.tryEmit("已移除自定义图标")
        }
    }

    fun saveBitmapToGallery(bitmap: Bitmap, name: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                MonochromeProcessor.saveBitmapToGallery(getApplication(), bitmap, name)
            }
            result.onSuccess {
                _events.tryEmit("已保存 PNG 到相册 Pictures/Notifix")
            }.onFailure {
                _events.tryEmit("保存失败：${it.localizedMessage}")
            }
        }
    }

    fun importLegacyJson(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val stream = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?: return@withContext Result.failure<Int>(IllegalStateException("无法打开文件"))
                stream.use { repository.importLegacyJson(it) }
            }
            result.onSuccess { count ->
                _events.tryEmit("已导入 $count 个兼容图标条目")
            }.onFailure {
                _events.tryEmit("导入失败：${it.localizedMessage}")
            }
        }
    }

    fun triggerHotReload() {
        val ok = SystemUiActions.triggerHotReload(getApplication())
        _events.tryEmit(
            if (ok) "已发送 SystemUI 热刷新信号"
            else "请先授予通知权限以启用热刷新"
        )
    }

    fun sendTestNotification(
        title: String = "Notifix",
        previewBitmap: Bitmap? = null,
        accentColor: Int? = null
    ) {
        val ok = SystemUiActions.sendTestNotification(
            context = getApplication(),
            title = title,
            previewBitmap = previewBitmap,
            accentColor = accentColor
        )
        _events.tryEmit(
            if (ok) "测试通知已发送，请查看状态栏与通知栏"
            else "请先授予通知权限"
        )
    }

    fun restartSystemUi() {
        viewModelScope.launch {
            val result = SystemUiActions.restartSystemUi()
            result.onSuccess {
                _events.tryEmit("正在重启 SystemUI…")
            }.onFailure {
                _events.tryEmit("重启失败（需要 Root 权限）：${it.localizedMessage}")
            }
        }
    }
}
