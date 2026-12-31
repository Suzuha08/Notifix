package com.notifix.app.hook

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.highcapable.anip.sdk.Anip
import com.highcapable.anip.sdk.config.AnipConfig
import com.highcapable.anip.sdk.entity.NotificationIcon
import com.highcapable.anip.sdk.entity.NotificationIconSnapshot
import com.highcapable.anip.sdk.type.IconCategory
import com.notifix.app.data.MonochromeProcessor
import com.notifix.app.data.model.AppRule
import com.notifix.app.data.model.LegacyIconEntry
import com.notifix.app.data.model.NotifixConfig
import com.notifix.app.data.model.NotifixSyncPayload
import com.notifix.app.provider.NotifixProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * In-SystemUI configuration & ANIP bundle bridge.
 *
 * Uses [NotifixProvider] for zero-root IPC:
 * - Config + per-app rules are queried via ContentProvider cursor JSON.
 * - ANIP icon bundle is loaded read-only via [AnipConfig.CacheDescriptor] backed by
 *   `ContentResolver.openFileDescriptor(ANIP_BUNDLE_URI, "r")`, then compiled into an immutable
 *   [NotificationIconSnapshot] for lock-free O(1) lookup on SystemUI's inflation threads.
 */
internal object SystemUiConfigBridge {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reloadInFlight = AtomicBoolean(false)

    @Volatile
    var isLoaded: Boolean = false
        private set

    @Volatile
    var config: NotifixConfig = NotifixConfig()
        private set

    @Volatile
    var appRules: Map<String, AppRule> = emptyMap()
        private set

    @Volatile
    private var legacyIcons: Map<String, LegacyIconEntry> = emptyMap()

    @Volatile
    private var anipSnapshot: NotificationIconSnapshot? = null

    @Volatile
    private var anipInstance: Anip? = null

    @Volatile
    private var lastLoadAttemptMs: Long = 0L

    private val customBitmapCache = ConcurrentHashMap<String, Bitmap>()
    private val legacyBitmapCache = ConcurrentHashMap<String, Bitmap>()

    fun ensureLoaded(context: Context) {
        if (isLoaded) return
        val now = System.currentTimeMillis()
        if (now - lastLoadAttemptMs < 3_000L) return
        lastLoadAttemptMs = now
        reloadAsync(context)
    }

    fun reloadAsync(context: Context, onComplete: (() -> Unit)? = null) {
        if (!reloadInFlight.compareAndSet(false, true)) {
            onComplete?.invoke()
            return
        }
        val appContext = context.applicationContext ?: context
        bridgeScope.launch {
            try {
                loadFromProvider(appContext)
            } catch (t: Throwable) {
                HookLogger.e("Failed to reload config/ANIP from NotifixProvider", t)
            } finally {
                reloadInFlight.set(false)
                onComplete?.invoke()
            }
        }
    }

    private suspend fun loadFromProvider(context: Context) {
        val resolver = context.contentResolver
        val payloadJson = resolver.query(
            NotifixProvider.CONFIG_URI,
            null,
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

        if (!payloadJson.isNullOrBlank()) {
            val payload = json.decodeFromString(NotifixSyncPayload.serializer(), payloadJson)
            config = payload.config.copy(strategies = payload.config.normalizedStrategies())
            appRules = payload.appRules
            legacyIcons = payload.legacyIcons
            customBitmapCache.clear()
            legacyBitmapCache.clear()
            isLoaded = true
        }

        val anip = getOrCreateAnip(context)
        anip.config.systemVariant = config.anipSystemVariant.toAnipVariant()
        val reloaded = runCatching { anip.reload() }.getOrElse {
            HookLogger.i("ANIP bundle reload skipped: ${it.message}")
            false
        }
        if (reloaded) {
            val snapshot = runCatching { anip.createSnapshot(IconCategory.ALL) }.getOrNull()
            if (snapshot != null) {
                anipSnapshot = snapshot
                HookLogger.i(
                    "Loaded ANIP snapshot: ${snapshot.icons.size} icons " +
                        "(${snapshot.memorySizeBytes / 1024} KB)"
                )
            }
        }
    }

    private fun getOrCreateAnip(context: Context): Anip {
        anipInstance?.let { return it }
        val appContext = context.applicationContext ?: context
        val anipConfig = AnipConfig(
            systemVariant = config.anipSystemVariant.toAnipVariant(),
            cacheDescriptor = AnipConfig.CacheDescriptor(isReadOnly = true) {
                appContext.contentResolver.openFileDescriptor(
                    NotifixProvider.ANIP_BUNDLE_URI,
                    "r"
                ) ?: throw FileNotFoundException("ANIP bundle descriptor unavailable")
            }
        )
        return Anip(appContext, anipConfig).also { anipInstance = it }
    }

    fun getRule(packageName: String): AppRule? = appRules[packageName]

    fun getCustomBitmap(packageName: String): Bitmap? {
        val rule = appRules[packageName] ?: return null
        val encoded = rule.customIconBase64 ?: return null
        return customBitmapCache.getOrPut(packageName) {
            MonochromeProcessor.decodeBase64Bitmap(encoded) ?: return null
        }
    }

    fun getAnipIcon(packageName: String): NotificationIcon? =
        anipSnapshot?.getIcon(packageName)

    fun getAnipBitmap(packageName: String): Bitmap? =
        anipSnapshot?.getBitmap(packageName)

    fun getLegacyEntry(packageName: String): LegacyIconEntry? = legacyIcons[packageName]

    fun getLegacyBitmap(packageName: String): Bitmap? {
        val entry = legacyIcons[packageName] ?: return null
        return legacyBitmapCache.getOrPut(packageName) {
            MonochromeProcessor.decodeBase64Bitmap(entry.iconBase64) ?: return null
        }
    }

    fun parseLegacyColor(entry: LegacyIconEntry): Int? {
        val raw = entry.iconColor?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return runCatching { Color.parseColor(raw) }.getOrNull()
    }
}
