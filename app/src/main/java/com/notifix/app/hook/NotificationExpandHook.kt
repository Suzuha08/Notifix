package com.notifix.app.hook

import android.app.AndroidAppHelper
import android.app.KeyguardManager
import android.content.Context
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

/**
 * Hooks notification shade expansion (`ExpandableNotificationRow#setSystemExpanded`)
 * and Heads-Up banner auto-expansion across Android 10–17 SystemUI architectures.
 */
internal object NotificationExpandHook {

    fun install(classLoader: ClassLoader) {
        hookShadeExpansion(classLoader)
        hookHeadsUpExpansion(classLoader)
    }

    private fun hookShadeExpansion(classLoader: ClassLoader) {
        val rowClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"
        ) ?: return

        val methods = ReflectionCompat.findMethodsByName(rowClass, "setSystemExpanded")
            .filter { it.parameterTypes.size == 1 && it.parameterTypes[0] == Boolean::class.javaPrimitiveType }

        methods.forEach { method ->
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!SystemUiConfigBridge.isLoaded) return
                    val entry = ReflectionCompat.getFieldValue(param.thisObject, "mEntry")
                    val sbn = ReflectionCompat.extractSbnFromNotificationEntry(entry) ?: return
                    val pkg = sbn.packageName ?: return
                    val rule = SystemUiConfigBridge.getRule(pkg)
                    if (SystemUiConfigBridge.config.expandAllNotice || rule?.expandStatusBar == true) {
                        param.args[0] = true
                    }
                }
            })
        }
        HookLogger.i("Hooked ${methods.size} ExpandableNotificationRow#setSystemExpanded method(s)")
    }

    private fun hookHeadsUpExpansion(classLoader: ClassLoader) {
        // Android 15/16/17 refactored HeadsUpManager into HeadsUpManagerImpl / BaseHeadsUpManager
        val managerClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl",
            "com.android.systemui.statusbar.policy.BaseHeadsUpManager",
            "com.android.systemui.statusbar.phone.HeadsUpManagerPhone",
            "com.android.systemui.statusbar.policy.HeadsUpManager"
        ) ?: run {
            HookLogger.i("No HeadsUpManager class found; heads-up auto-expand skipped")
            return
        }

        val candidates = (ReflectionCompat.findMethodsByName(managerClass, "onAlertEntryAdded") +
            ReflectionCompat.findMethodsByName(managerClass, "onEntryAdded"))
            .filter { it.parameterTypes.size == 1 }
            .distinctBy { it.name + it.parameterTypes.contentToString() }

        candidates.forEach { method ->
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!SystemUiConfigBridge.isLoaded) return
                    val app = AndroidAppHelper.currentApplication() ?: return
                    val keyguard = app.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    if (keyguard?.isKeyguardLocked == true) return

                    val alertEntry = param.args.firstOrNull() ?: return
                    val entry = ReflectionCompat.getFieldValue(alertEntry, "mEntry") ?: return
                    val sbn = ReflectionCompat.extractSbnFromNotificationEntry(entry) ?: return
                    val pkg = sbn.packageName ?: return
                    val rule = SystemUiConfigBridge.getRule(pkg)

                    if (SystemUiConfigBridge.config.expandAllNotice || rule?.expandHeadsUp == true) {
                        val row = ReflectionCompat.getFieldValue(entry, "row")
                            ?: ReflectionCompat.invokeZeroArg(entry, "getRow")
                        if (row != null) {
                            val expanded = runCatching {
                                ReflectionCompat.invokeZeroArg(row, "expandNotification")
                                true
                            }.getOrDefault(false)
                            if (expanded) {
                                try {
                                    de.robv.android.xposed.XposedHelpers.callMethod(
                                        alertEntry,
                                        "setExpanded",
                                        false
                                    )
                                } catch (_: Throwable) {
                                }
                            }
                        }
                    }
                }
            })
        }
        HookLogger.i("Hooked ${candidates.size} ${managerClass.simpleName} heads-up method(s)")
    }
}
