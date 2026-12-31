package com.notifix.app.hook

import android.annotation.SuppressLint
import android.app.AndroidAppHelper
import android.app.Notification
import android.content.Context
import android.graphics.drawable.Icon
import android.service.notification.StatusBarNotification
import android.view.View
import android.widget.RemoteViews
import com.notifix.app.data.MonochromeProcessor
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * Handles:
 * 1. Android 16/17 monochrome small-icon enforcement (prevents SystemUI from overriding
 *    adapted monochrome small icons with full-color launcher icons via `shouldUseAppIcon`).
 * 2. Optional colored icon rendering in the status bar and notification header (`showColoredIcons`).
 */
internal object ColorAndAppIconHook {

    fun install(classLoader: ClassLoader) {
        hookAndroid16And17AppIconOverride(classLoader)
        hookStatusBarIconColor(classLoader)
        hookNotificationBuilderSmallIconColor(classLoader)
    }

    private fun hookAndroid16And17AppIconOverride(classLoader: ClassLoader) {
        val falseOverrideHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!SystemUiConfigBridge.isLoaded) {
                    AndroidAppHelper.currentApplication()?.let {
                        SystemUiConfigBridge.ensureLoaded(it)
                    }
                }
                if (SystemUiConfigBridge.isLoaded &&
                    SystemUiConfigBridge.config.forceMonochromeSmallIcon
                ) {
                    param.result = false
                }
            }
        }
        val trueOverrideHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!SystemUiConfigBridge.isLoaded) {
                    AndroidAppHelper.currentApplication()?.let {
                        SystemUiConfigBridge.ensureLoaded(it)
                    }
                }
                if (SystemUiConfigBridge.isLoaded &&
                    SystemUiConfigBridge.config.forceMonochromeSmallIcon
                ) {
                    param.result = true
                }
            }
        }

        val iconStyleProviderClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.notification.row.icon.NotificationIconStyleProviderImpl"
        )
        val iconFactoryClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.notification.row.icon.NotificationRowIconViewInflaterFactory"
        )
        val rowIconViewClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.internal.widget.NotificationRowIconView"
        )

        // 1. Hook app-icon / preferSmallIcon checks across Framework & Android 17 SystemUI
        //    (includes Android 17's NotificationIconStyleProviderImpl#shouldShowAppIcon)
        val targetClasses = listOfNotNull(
            Notification::class.java,
            Notification.Builder::class.java,
            ReflectionCompat.findFirstClass(classLoader, "android.app.Flags"),
            ReflectionCompat.findFirstClass(classLoader, "com.android.systemui.Flags"),
            iconStyleProviderClass,
            iconFactoryClass,
            rowIconViewClass
        )

        val matchedNames = mutableListOf<String>()
        for (clazz in targetClasses) {
            for (method in clazz.declaredMethods) {
                val returnsBoolean = method.returnType == Boolean::class.javaPrimitiveType ||
                    method.returnType == Boolean::class.javaObjectType
                if (!returnsBoolean) continue

                val lower = method.name.lowercase()
                when {
                    lower.contains("prefersmallicon") -> {
                        method.isAccessible = true
                        XposedBridge.hookMethod(method, trueOverrideHook)
                        matchedNames += "${clazz.simpleName}#${method.name}(->true)"
                    }

                    lower.contains("useappicon") ||
                        lower.contains("showappicon") ||
                        lower.contains("redesignappicon") -> {
                        method.isAccessible = true
                        XposedBridge.hookMethod(method, falseOverrideHook)
                        matchedNames += "${clazz.simpleName}#${method.name}(->false)"
                    }
                }
            }
        }

        // 1b. Fallback for ROMs where NotificationIconStyleProviderImpl isn't matched:
        //     passing null to NotificationRowIconView#setIconProvider disables launcher icon loading.
        if (matchedNames.isEmpty() && rowIconViewClass != null) {
            val providerMethods = ReflectionCompat.findMethodsByName(rowIconViewClass, "setIconProvider")
            providerMethods.forEach { method ->
                XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (SystemUiConfigBridge.isLoaded &&
                            SystemUiConfigBridge.config.forceMonochromeSmallIcon &&
                            param.args.isNotEmpty()
                        ) {
                            param.args[0] = null
                        }
                    }
                })
            }
            HookLogger.i("Fallback NotificationRowIconView hooked setIconProvider=${providerMethods.size}")
        }

        // 2. Hook Notification.Builder#bindSmallIcon to force EXTRA_PREFER_SMALL_ICON before inflation
        val bindMethods = ReflectionCompat.findMethodsByName(
            Notification.Builder::class.java,
            "bindSmallIcon"
        )
        bindMethods.forEach { method ->
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!SystemUiConfigBridge.isLoaded ||
                        !SystemUiConfigBridge.config.forceMonochromeSmallIcon
                    ) {
                        return
                    }
                    val n = ReflectionCompat.getFieldValue(param.thisObject, "mN") as? Notification
                        ?: return
                    try {
                        n.extras?.putBoolean("android.app.preferSmallIcon", true)
                    } catch (_: Throwable) {
                    }
                    ReflectionCompat.setFieldValue(n, "mAppIcon", null)
                }
            })
        }

        HookLogger.i(
            "Android 16/17 app-icon override hooked: " +
                "${matchedNames.size} toggle(s) [${matchedNames.joinToString()}], " +
                "${bindMethods.size} bindSmallIcon(s)"
        )
    }

    @SuppressLint("DiscouragedApi")
    private fun hookStatusBarIconColor(classLoader: ClassLoader) {
        val iconManagerClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.notification.icon.IconManager"
        )
        val statusBarIconViewClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.StatusBarIconView"
        )

        if (iconManagerClass != null && statusBarIconViewClass != null) {
            val setIconMethods = ReflectionCompat.findMethodsByName(iconManagerClass, "setIcon")
                .filter { method -> method.parameterTypes.any { it == statusBarIconViewClass } }
            setIconMethods.forEach { method ->
                XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!SystemUiConfigBridge.isLoaded ||
                            !SystemUiConfigBridge.config.showColoredIcons
                        ) {
                            return
                        }
                        val app = AndroidAppHelper.currentApplication() ?: return
                        val preLTag = app.resources.getIdentifier(
                            "icon_is_pre_L",
                            "id",
                            "com.android.systemui"
                        )
                        if (preLTag == 0) return
                        param.args.filterIsInstance<View>().forEach { view ->
                            view.setTag(preLTag, true)
                        }
                    }
                })
            }
            HookLogger.i("Hooked ${setIconMethods.size} IconManager#setIcon overload(s)")
        }

        if (statusBarIconViewClass != null) {
            val updateColorMethods =
                ReflectionCompat.findMethodsByName(statusBarIconViewClass, "updateIconColor")
            updateColorMethods.forEach { method ->
                XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!SystemUiConfigBridge.isLoaded ||
                            !SystemUiConfigBridge.config.showColoredIcons
                        ) {
                            return
                        }
                        val sbn = ReflectionCompat.getFieldValue(
                            param.thisObject,
                            "mNotification"
                        ) as? StatusBarNotification ?: return
                        val pkg = sbn.packageName ?: return
                        if (pkg == "android") return

                        val app = AndroidAppHelper.currentApplication() ?: return
                        val pkgCtx = runCatching {
                            app.createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY)
                        }.getOrDefault(app)
                        val smallIcon = sbn.notification?.smallIcon ?: return
                        if (!isIconGrayscale(smallIcon, pkgCtx, classLoader)) {
                            ReflectionCompat.setFieldValue(param.thisObject, "mCurrentSetColor", 0)
                        }
                    }
                })
            }
            HookLogger.i("Hooked ${updateColorMethods.size} StatusBarIconView#updateIconColor method(s)")
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun hookNotificationBuilderSmallIconColor(classLoader: ClassLoader) {
        val methods = ReflectionCompat.findMethodsByName(
            Notification.Builder::class.java,
            "processSmallIconColor"
        ).filter { method ->
            method.parameterTypes.size >= 2 &&
                method.parameterTypes[0] == Icon::class.java &&
                method.parameterTypes[1] == RemoteViews::class.java
        }

        methods.forEach { method ->
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!SystemUiConfigBridge.isLoaded ||
                        !SystemUiConfigBridge.config.showColoredIcons
                    ) {
                        return
                    }
                    val mContext = ReflectionCompat.getFieldValue(param.thisObject, "mContext") as? Context
                        ?: return
                    val smallIcon = param.args[0] as? Icon ?: return
                    val contentView = param.args[1] as? RemoteViews ?: return
                    if (!isIconGrayscale(smallIcon, mContext, classLoader)) {
                        contentView.setInt(
                            android.R.id.icon,
                            "setOriginalIconColor",
                            android.R.color.transparent
                        )
                        param.result = true
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!SystemUiConfigBridge.isLoaded ||
                        !SystemUiConfigBridge.config.showColoredIcons
                    ) {
                        return
                    }
                    val mContext = ReflectionCompat.getFieldValue(param.thisObject, "mContext") as? Context
                        ?: return
                    val smallIcon = param.args[0] as? Icon ?: return
                    val contentView = param.args[1] as? RemoteViews ?: return
                    if (!isIconGrayscale(smallIcon, mContext, classLoader)) {
                        contentView.setInt(
                            android.R.id.icon,
                            "setBackgroundResource",
                            android.R.color.transparent
                        )
                        contentView.setViewPadding(android.R.id.icon, 0, 0, 0, 0)
                        val app = AndroidAppHelper.currentApplication()
                        val leftIconId = app?.resources?.getIdentifier(
                            "left_icon",
                            "id",
                            "com.android.systemui"
                        ) ?: 0
                        if (leftIconId != 0) {
                            contentView.setViewPadding(leftIconId, 0, 0, 0, 0)
                        }
                    }
                }
            })
        }
        HookLogger.i("Hooked ${methods.size} Notification.Builder#processSmallIconColor method(s)")
    }

    private fun isIconGrayscale(icon: Icon, context: Context, classLoader: ClassLoader): Boolean {
        try {
            val contrastClass = XposedHelpers.findClassIfExists(
                "com.android.internal.util.ContrastColorUtil",
                classLoader
            )
            if (contrastClass != null) {
                val instance = XposedHelpers.callStaticMethod(contrastClass, "getInstance", context)
                val result = XposedHelpers.callMethod(instance, "isGrayscaleIcon", context, icon)
                if (result is Boolean) return result
            }
        } catch (_: Throwable) {
        }
        return runCatching {
            val drawable = icon.loadDrawable(context) ?: return@runCatching true
            val bmp = MonochromeProcessor.drawableToBitmap(drawable)
            MonochromeProcessor.isGrayscale(bmp)
        }.getOrDefault(true)
    }
}
