package com.notifix.app.hook

import com.notifix.app.xposed.XposedStatus
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Main Xposed entry point declared in `assets/xposed_init`.
 */
class NotifixEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        when (lpparam.packageName) {
            "com.notifix.app" -> hookSelfActivation(lpparam.classLoader)
            "com.android.systemui" -> {
                if (lpparam.processName == "com.android.systemui") {
                    hookSystemUi(lpparam.classLoader)
                }
            }
        }
    }

    private fun hookSelfActivation(classLoader: ClassLoader) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                XposedStatus::class.java.name,
                classLoader,
                "isModuleActive",
                XC_MethodReplacement.returnConstant(true)
            )
            HookLogger.i("Self-activation hook installed")
        }.onFailure {
            HookLogger.e("Failed to install self-activation hook", it)
        }
    }

    private fun hookSystemUi(classLoader: ClassLoader) {
        HookLogger.i("Initializing Android 17 SystemUI hooks")
        runCatching { HotReloadHook.install(classLoader) }
            .onFailure { HookLogger.e("HotReloadHook failed", it) }

        runCatching { NotificationIconHook.install(classLoader) }
            .onFailure { HookLogger.e("NotificationIconHook failed", it) }

        runCatching { ColorAndAppIconHook.install(classLoader) }
            .onFailure { HookLogger.e("ColorAndAppIconHook failed", it) }

        runCatching { NotificationExpandHook.install(classLoader) }
            .onFailure { HookLogger.e("NotificationExpandHook failed", it) }
    }
}
