package com.notifix.app.data

import android.content.Context
import android.graphics.Bitmap
import com.highcapable.anip.sdk.Anip
import com.highcapable.anip.sdk.config.AnipConfig
import com.highcapable.anip.sdk.entity.NotificationIcon
import com.highcapable.anip.sdk.type.IconCategory
import com.notifix.app.data.model.AppRule
import com.notifix.app.data.model.FixStrategyType
import com.notifix.app.data.model.LegacyIconEntry
import com.notifix.app.data.model.NotifixConfig
import com.notifix.app.data.model.NotifixSyncPayload
import com.notifix.app.util.SystemUiActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.InputStream

sealed interface AnipSyncState {
    data object Idle : AnipSyncState
    data object Syncing : AnipSyncState
    data class Success(val message: String, val upToDate: Boolean) : AnipSyncState
    data class Error(val message: String) : AnipSyncState
}

class NotifixRepository(private val appContext: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val storageDir: File = File(appContext.filesDir, "notifix").apply { mkdirs() }
    private val configFile: File = File(storageDir, "config.json")
    private val rulesFile: File = File(storageDir, "app_rules.json")
    private val legacyIconsFile: File = File(storageDir, "legacy_icons.json")
    val anipCacheDir: File = File(appContext.cacheDir, "anip").apply { mkdirs() }

    private val ioMutex = Mutex()

    private val _config = MutableStateFlow(loadConfigFromDisk())
    val config: StateFlow<NotifixConfig> = _config.asStateFlow()

    private val _appRules = MutableStateFlow(loadRulesFromDisk())
    val appRules: StateFlow<Map<String, AppRule>> = _appRules.asStateFlow()

    private val _legacyIcons = MutableStateFlow(loadLegacyIconsFromDisk())
    val legacyIcons: StateFlow<Map<String, LegacyIconEntry>> = _legacyIcons.asStateFlow()

    private val _anipIcons = MutableStateFlow<List<NotificationIcon>>(emptyList())
    val anipIcons: StateFlow<List<NotificationIcon>> = _anipIcons.asStateFlow()

    private val _anipTimestamp = MutableStateFlow(0L)
    val anipTimestamp: StateFlow<Long> = _anipTimestamp.asStateFlow()

    private val _anipSyncState = MutableStateFlow<AnipSyncState>(AnipSyncState.Idle)
    val anipSyncState: StateFlow<AnipSyncState> = _anipSyncState.asStateFlow()

    private val anipConfig = AnipConfig(
        systemVariant = _config.value.anipSystemVariant.toAnipVariant(),
        cacheDirectory = anipCacheDir,
        source = AnipRemoteSourceBuilder.build(_config.value)
    )

    val anip: Anip = Anip(appContext, anipConfig)

    fun getAnipBundleFile(): File = File(anipCacheDir, "anip-bundle")

    /**
     * Ensures the built-in offline ANIP bundle asset is extracted into [anipCacheDir]
     * when no local cache exists yet, so both the app and SystemUI work offline out of the box.
     */
    @Synchronized
    fun ensureSeedBundlePresent(): Pair<File, Boolean> {
        val target = getAnipBundleFile()
        if (target.exists() && target.isFile && target.length() > 1024L) {
            return target to false
        }
        val seeded = runCatching {
            anipCacheDir.mkdirs()
            val temp = File(anipCacheDir, "anip-bundle.seed.tmp")
            appContext.assets.open(SEED_BUNDLE_ASSET_PATH).use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (temp.length() > 1024L && (temp.renameTo(target) || target.exists())) {
                true
            } else {
                temp.delete()
                false
            }
        }.getOrDefault(false)
        return target to seeded
    }

    fun getAnipIcon(packageName: String): NotificationIcon? = anip.getIcon(packageName)

    fun getAnipIconsByCategory(category: IconCategory): List<NotificationIcon> =
        anip.getIcons(category)

    suspend fun initializeAnipFromCache(): Boolean = withContext(Dispatchers.IO) {
        val (_, seeded) = ensureSeedBundlePresent()
        syncAnipConfigFromState()
        val loaded = runCatching { anip.reload() }.getOrDefault(false)
        refreshAnipSnapshots()
        if (seeded && loaded) {
            SystemUiActions.triggerHotReload(appContext)
        }
        loaded
    }

    suspend fun syncAnip(): Anip.FetchResult = withContext(Dispatchers.IO) {
        _anipSyncState.value = AnipSyncState.Syncing
        ensureSeedBundlePresent()
        syncAnipConfigFromState()

        val currentConfig = _config.value
        val primarySource = AnipRemoteSourceBuilder.build(currentConfig)
        val fallbackSources = AnipRemoteSourceBuilder.buildFallbackCandidates(currentConfig)

        // 1. Try primary configured source (with one quick retry on transient network glitch)
        anipConfig.source = primarySource
        var result = attemptFetchOnce()
        if (result.status == Anip.FetchResult.Status.FAILED) {
            delay(500L)
            result = attemptFetchOnce()
        }

        // 2. If primary still fails, cascade through fallback mirror/direct candidates
        if (result.status == Anip.FetchResult.Status.FAILED && fallbackSources.isNotEmpty()) {
            for (candidate in fallbackSources) {
                anipConfig.source = candidate
                val fallbackResult = attemptFetchOnce()
                if (fallbackResult.status != Anip.FetchResult.Status.FAILED) {
                    result = fallbackResult
                    break
                }
            }
            anipConfig.source = primarySource
        }

        if (_anipIcons.value.isEmpty()) {
            val reloaded = runCatching { anip.reload() }.getOrDefault(false)
            if (!reloaded) {
                refreshAnipSnapshots()
            }
        }
        refreshAnipSnapshots()

        val localCount = _anipIcons.value.size
        _anipSyncState.value = when (result.status) {
            Anip.FetchResult.Status.SUCCESS -> {
                SystemUiActions.triggerHotReload(appContext)
                AnipSyncState.Success(result.message, upToDate = false)
            }

            Anip.FetchResult.Status.UP_TO_DATE -> {
                AnipSyncState.Success(result.message, upToDate = true)
            }

            Anip.FetchResult.Status.FAILED -> {
                val friendlyMessage = if (localCount > 0) {
                    "连接 GitHub 超时，已保留本地 $localCount 个图标（请检查代理分流或在设置切换镜像源）"
                } else {
                    "连接 GitHub 超时，请检查代理分流或在设置切换镜像源"
                }
                AnipSyncState.Error(friendlyMessage)
            }
        }
        result
    }

    private suspend fun attemptFetchOnce(): Anip.FetchResult {
        return runCatching { anip.fetch() }.getOrElse { error ->
            Anip.FetchResult(
                message = error.localizedMessage ?: "Failed to sync ANIP resources",
                status = Anip.FetchResult.Status.FAILED
            )
        }
    }

    suspend fun updateConfig(
        triggerReload: Boolean = true,
        transform: (NotifixConfig) -> NotifixConfig
    ) {
        val updated = ioMutex.withLock {
            val next = transform(_config.value).let {
                it.copy(strategies = it.normalizedStrategies())
            }
            _config.value = next
            writeAtomically(configFile, json.encodeToString(NotifixConfig.serializer(), next))
            next
        }
        val prevVariant = anipConfig.systemVariant
        syncAnipConfigFromState()
        if (prevVariant != updated.anipSystemVariant.toAnipVariant()) {
            initializeAnipFromCache()
        }
        if (triggerReload) {
            SystemUiActions.triggerHotReload(appContext)
        }
    }

    suspend fun moveStrategy(fromIndex: Int, toIndex: Int) {
        updateConfig { current ->
            val list = current.normalizedStrategies().toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@updateConfig current
            }
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            current.copy(strategies = list)
        }
    }

    suspend fun toggleStrategy(type: FixStrategyType, enabled: Boolean) {
        updateConfig { current ->
            val updated = current.normalizedStrategies().map { item ->
                if (item.type == type) item.copy(enabled = enabled) else item
            }
            current.copy(strategies = updated)
        }
    }

    suspend fun updateAppRule(packageName: String, transform: (AppRule) -> AppRule) {
        ioMutex.withLock {
            val currentMap = _appRules.value.toMutableMap()
            val existing = currentMap[packageName] ?: AppRule(packageName = packageName)
            val updated = transform(existing)
            if (updated.isDefault) {
                currentMap.remove(packageName)
            } else {
                currentMap[packageName] = updated
            }
            _appRules.value = currentMap.toMap()
            writeAtomically(rulesFile, json.encodeToString(currentMap))
        }
        SystemUiActions.triggerHotReload(appContext, targetPackage = packageName)
    }

    suspend fun saveCustomIcon(packageName: String, bitmap: Bitmap) {
        val encoded = withContext(Dispatchers.Default) {
            MonochromeProcessor.encodePngBase64(bitmap)
        }
        updateAppRule(packageName) { it.copy(customIconBase64 = encoded) }
    }

    suspend fun deleteCustomIcon(packageName: String) {
        updateAppRule(packageName) { it.copy(customIconBase64 = null) }
    }

    /**
     * Imports legacy NoticeFix icon_lib JSON packs (format: `{ "pkg": { "iconBitmap": "...", "iconColor": "#...", "appName": "..." } }`).
     */
    suspend fun importLegacyJson(inputStream: InputStream): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = inputStream.bufferedReader().use { it.readText() }
            val root = json.parseToJsonElement(raw).jsonObject
            val parsed = mutableMapOf<String, LegacyIconEntry>()
            for ((pkg, element) in root) {
                val obj = element as? JsonObject ?: continue
                val iconBitmap = obj["iconBitmap"]?.jsonPrimitive?.contentOrNull
                    ?: obj["iconBase64"]?.jsonPrimitive?.contentOrNull
                    ?: continue
                if (iconBitmap.isBlank()) continue
                val appName = obj["appName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val iconColor = obj["iconColor"]?.jsonPrimitive?.contentOrNull
                parsed[pkg] = LegacyIconEntry(
                    packageName = pkg,
                    appName = appName,
                    iconBase64 = iconBitmap,
                    iconColor = iconColor
                )
            }
            ioMutex.withLock {
                val merged = _legacyIcons.value.toMutableMap().apply { putAll(parsed) }
                _legacyIcons.value = merged.toMap()
                writeAtomically(legacyIconsFile, json.encodeToString(merged))
            }
            SystemUiActions.triggerHotReload(appContext)
            parsed.size
        }
    }

    fun buildSyncPayloadJson(): String {
        val payload = NotifixSyncPayload(
            config = _config.value,
            appRules = _appRules.value,
            legacyIcons = _legacyIcons.value,
            anipTimestamp = _anipTimestamp.value
        )
        return json.encodeToString(NotifixSyncPayload.serializer(), payload)
    }

    private fun syncAnipConfigFromState() {
        val current = _config.value
        anipConfig.systemVariant = current.anipSystemVariant.toAnipVariant()
        anipConfig.source = AnipRemoteSourceBuilder.build(current)
    }

    private fun refreshAnipSnapshots() {
        _anipIcons.value = anip.getIcons(IconCategory.ALL)
        _anipTimestamp.value = anip.timestamp
    }

    private fun loadConfigFromDisk(): NotifixConfig {
        if (!configFile.exists()) return NotifixConfig()
        return runCatching {
            json.decodeFromString(NotifixConfig.serializer(), configFile.readText())
                .let { it.copy(strategies = it.normalizedStrategies()) }
        }.getOrDefault(NotifixConfig())
    }

    private fun loadRulesFromDisk(): Map<String, AppRule> {
        if (!rulesFile.exists()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, AppRule>>(rulesFile.readText())
        }.getOrDefault(emptyMap())
    }

    private fun loadLegacyIconsFromDisk(): Map<String, LegacyIconEntry> {
        if (!legacyIconsFile.exists()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, LegacyIconEntry>>(legacyIconsFile.readText())
        }.getOrDefault(emptyMap())
    }

    private fun writeAtomically(target: File, content: String) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeText(content)
        if (!temp.renameTo(target)) {
            target.writeText(content)
            temp.delete()
        }
    }

    companion object {
        private const val SEED_BUNDLE_ASSET_PATH = "anip/anip-bundle"
    }
}
