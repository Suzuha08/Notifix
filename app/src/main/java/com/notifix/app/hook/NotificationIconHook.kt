package com.notifix.app.hook

import android.app.AndroidAppHelper
import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.service.notification.StatusBarNotification
import com.notifix.app.data.MonochromeProcessor
import com.notifix.app.data.model.FixStrategyType
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.util.Collections
import java.util.WeakHashMap

/**
 * Hooks notification inflation and status-bar icon creation in SystemUI (Android 10–17)
 * to replace non-compliant small icons using the user's configured priority pipeline.
 */
internal object NotificationIconHook {

    private val processedNotifications =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Notification, Boolean>()))

    fun install(classLoader: ClassLoader) {
        val entryClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.notification.collection.NotificationEntry"
        )
        if (entryClass == null) {
            HookLogger.e("NotificationEntry class not found")
            return
        }

        // 1. Primary hook: NotificationRowBinderImpl#inflateViews
        val rowBinderClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.notification.collection.inflation.NotificationRowBinderImpl",
            "com.android.systemui.statusbar.notification.collection.NotificationRowBinderImpl"
        )
        if (rowBinderClass != null) {
            val methods = ReflectionCompat.findMethodsByName(rowBinderClass, "inflateViews")
                .filter { method -> method.parameterTypes.any { it.isAssignableFrom(entryClass) || it == entryClass } }
            methods.forEach { method ->
                XposedBridge.hookMethod(method, createEntryHook(entryClass))
            }
            HookLogger.i("Hooked ${methods.size} NotificationRowBinderImpl#inflateViews overload(s)")
        } else {
            HookLogger.e("NotificationRowBinderImpl not found")
        }

        // 2. Secondary hook: IconManager#createIcons / updateIcons (ensures status-bar / AOD icons on Android 16/17)
        val iconManagerClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.notification.icon.IconManager"
        )
        if (iconManagerClass != null) {
            val iconMethods = (ReflectionCompat.findMethodsByName(iconManagerClass, "createIcons") +
                ReflectionCompat.findMethodsByName(iconManagerClass, "updateIcons"))
                .filter { method -> method.parameterTypes.any { it == entryClass || it.isAssignableFrom(entryClass) } }
            iconMethods.forEach { method ->
                XposedBridge.hookMethod(method, createEntryHook(entryClass))
            }
            HookLogger.i("Hooked ${iconMethods.size} IconManager icon lifecycle method(s)")
        }
    }

    private fun createEntryHook(entryClass: Class<*>): XC_MethodHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            val app = AndroidAppHelper.currentApplication() ?: return
            SystemUiConfigBridge.ensureLoaded(app)
            if (!SystemUiConfigBridge.isLoaded) return

            val entry = param.args.firstOrNull { it != null && entryClass.isInstance(it) } ?: return
            val sbn = ReflectionCompat.extractSbnFromNotificationEntry(entry) ?: return
            val hostContext = (ReflectionCompat.getFieldValue(param.thisObject, "mContext") as? Context)
                ?: app
            fixNotificationIcon(sbn, hostContext)
        }
    }

    fun clearProcessedCache() {
        processedNotifications.clear()
    }

    private fun fixNotificationIcon(sbn: StatusBarNotification, hostContext: Context) {
        val notification = sbn.notification ?: return
        if (processedNotifications.contains(notification)) return

        val packageName = sbn.packageName ?: return
        if (packageName == "com.notifix.app") {
            val extras = notification.extras
            if (extras?.getString(Notification.EXTRA_TITLE) == "notifix-reload" ||
                extras?.getBoolean("notifix.is_preview", false) == true
            ) {
                return
            }
        }

        val config = SystemUiConfigBridge.config
        if (config.forceMonochromeSmallIcon) {
            enforcePreferSmallIcon(notification)
        }
        val rule = SystemUiConfigBridge.getRule(packageName)
        val anipIcon = SystemUiConfigBridge.getAnipIcon(packageName)
        val anipBitmap = SystemUiConfigBridge.getAnipBitmap(packageName)
        val legacyEntry = SystemUiConfigBridge.getLegacyEntry(packageName)

        val pkgContext = runCatching {
            hostContext.createPackageContext(
                packageName,
                Context.CONTEXT_IGNORE_SECURITY
            )
        }.getOrDefault(hostContext)

        val smallIcon = notification.smallIcon
        val originalBitmap by lazy {
            smallIcon?.let { extractBitmap(it, pkgContext) }
        }
        val isGrayscale by lazy {
            val bmp = originalBitmap ?: return@lazy true
            MonochromeProcessor.isGrayscale(bmp)
        }

        val input = ResolutionInput(
            packageName = packageName,
            opPackageName = runCatching { sbn.opPkg }.getOrDefault(packageName),
            isOriginalGrayscale = if (config.skipGrayscale || config.normalizedStrategies().any {
                    it.enabled && it.type == FixStrategyType.AUTO_MONOCHROME
                }
            ) isGrayscale else false,
            hasCustomIcon = rule?.hasCustomIcon == true,
            hasAnipIcon = anipIcon != null && anipBitmap != null,
            anipOverlay = anipIcon?.overlay == true,
            hasLegacyIcon = legacyEntry != null
        )

        when (val decision = StrategyResolver.resolve(config, rule, input)) {
            ResolutionDecision.Skip -> return

            is ResolutionDecision.Apply -> {
                when (decision.strategy) {
                    FixStrategyType.CUSTOM -> {
                        val bmp = SystemUiConfigBridge.getCustomBitmap(packageName) ?: return
                        if (replaceSmallIcon(notification, Icon.createWithBitmap(bmp))) {
                            processedNotifications.add(notification)
                        }
                    }

                    FixStrategyType.ANIP_LIBRARY -> {
                        if (!decision.useLegacyFallback && anipBitmap != null) {
                            if (config.applyAnipColor) {
                                anipIcon?.color?.let { notification.color = it }
                            }
                            if (replaceSmallIcon(notification, Icon.createWithBitmap(anipBitmap))) {
                                processedNotifications.add(notification)
                                HookLogger.i("Applied ANIP icon for $packageName")
                            }
                        } else if (legacyEntry != null) {
                            val bmp = SystemUiConfigBridge.getLegacyBitmap(packageName) ?: return
                            if (config.applyAnipColor) {
                                SystemUiConfigBridge.parseLegacyColor(legacyEntry)?.let {
                                    notification.color = it
                                }
                            }
                            if (replaceSmallIcon(notification, Icon.createWithBitmap(bmp))) {
                                processedNotifications.add(notification)
                            }
                        }
                    }

                    FixStrategyType.AUTO_MONOCHROME -> {
                        val bmp = originalBitmap ?: return
                        val mono = MonochromeProcessor.toMonochromeAuto(bmp)
                        if (replaceSmallIcon(notification, Icon.createWithBitmap(mono))) {
                            processedNotifications.add(notification)
                        }
                    }
                }
            }
        }
    }

    private fun enforcePreferSmallIcon(notification: Notification) {
        try {
            notification.extras?.putBoolean("android.app.preferSmallIcon", true)
            notification.extras?.remove("android.appIcon")
        } catch (_: Throwable) {
        }
        ReflectionCompat.setFieldValue(notification, "mAppIcon", null)
    }

    private fun replaceSmallIcon(notification: Notification, icon: Icon): Boolean {
        return ReflectionCompat.setFieldValue(notification, "mSmallIcon", icon)
    }

    private fun extractBitmap(icon: Icon, context: Context): Bitmap? = runCatching {
        when (icon.type) {
            Icon.TYPE_BITMAP, Icon.TYPE_ADAPTIVE_BITMAP -> {
                (ReflectionCompat.getFieldValue(icon, "mObj1") as? Bitmap)
                    ?: icon.loadDrawable(context)?.let { MonochromeProcessor.drawableToBitmap(it) }
            }

            Icon.TYPE_DATA -> {
                val bytes = ReflectionCompat.getFieldValue(icon, "mObj1") as? ByteArray
                val length = ReflectionCompat.getFieldValue(icon, "mInt1") as? Int
                val offset = ReflectionCompat.getFieldValue(icon, "mInt2") as? Int
                if (bytes != null && length != null && offset != null) {
                    BitmapFactory.decodeByteArray(bytes, offset, length)
                } else {
                    icon.loadDrawable(context)?.let { MonochromeProcessor.drawableToBitmap(it) }
                }
            }

            else -> {
                icon.loadDrawable(context)?.let { MonochromeProcessor.drawableToBitmap(it) }
            }
        }
    }.getOrNull()
}
