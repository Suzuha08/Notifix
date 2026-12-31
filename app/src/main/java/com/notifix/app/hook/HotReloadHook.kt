package com.notifix.app.hook

import android.app.AndroidAppHelper
import android.app.Notification
import android.app.NotificationManager
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.notifix.app.util.SystemUiActions
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * Intercepts NoticeFix's silent sync signal notification inside SystemUI's NotificationListener,
 * reloads the latest config + ANIP bundle from [com.notifix.app.provider.NotifixProvider],
 * and re-posts active notifications for instant hot-reload without restarting SystemUI.
 */
internal object HotReloadHook {

    private val mainHandler = Handler(Looper.getMainLooper())

    fun install(classLoader: ClassLoader) {
        val listenerClass = ReflectionCompat.findFirstClass(
            classLoader,
            "com.android.systemui.statusbar.NotificationListener"
        ) ?: run {
            HookLogger.e("NotificationListener class not found; hot reload unavailable")
            return
        }

        val methods = ReflectionCompat.findMethodsByName(listenerClass, "onNotificationPosted")
            .filter { method ->
                method.parameterTypes.size == 2 &&
                    method.parameterTypes[0] == StatusBarNotification::class.java &&
                    method.parameterTypes[1] == NotificationListenerService.RankingMap::class.java
            }

        methods.forEach { method ->
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val sbn = param.args[0] as? StatusBarNotification ?: return
                    if (sbn.packageName != "com.notifix.app") return

                    val title = sbn.notification?.extras?.getString(Notification.EXTRA_TITLE).orEmpty()
                    if (title != SystemUiActions.RELOAD_SIGNAL_TITLE) return

                    // Swallow the control signal so it never appears in the shade
                    param.result = null

                    val targetPkg = sbn.notification?.extras?.getString(Notification.EXTRA_TEXT)
                        .orEmpty()
                        .ifBlank { SystemUiActions.RELOAD_ALL_TOKEN }

                    val listenerInstance = param.thisObject
                    val nm = ReflectionCompat.getFieldValue(listenerInstance, "mNotificationManager")
                        as? NotificationManager
                    try {
                        nm?.cancel(SystemUiActions.RELOAD_NOTIFICATION_ID)
                    } catch (_: Throwable) {
                    }

                    val app = AndroidAppHelper.currentApplication() ?: return
                    NotificationIconHook.clearProcessedCache()
                    SystemUiConfigBridge.reloadAsync(app) {
                        mainHandler.post {
                            repostActiveNotifications(listenerInstance, targetPkg)
                        }
                    }
                }
            })
        }
        HookLogger.i("Hooked ${methods.size} NotificationListener#onNotificationPosted method(s)")
    }

    private fun repostActiveNotifications(listenerInstance: Any, targetPkg: String) {
        runCatching {
            val active = ReflectionCompat.invokeZeroArg(listenerInstance, "getActiveNotifications")
                as? Array<*> ?: return
            val ranking = ReflectionCompat.invokeZeroArg(listenerInstance, "getCurrentRanking")
            for (item in active) {
                val sbn = item as? StatusBarNotification ?: continue
                if (sbn.packageName == "com.notifix.app" &&
                    sbn.id == SystemUiActions.RELOAD_NOTIFICATION_ID
                ) {
                    continue
                }
                if (targetPkg == SystemUiActions.RELOAD_ALL_TOKEN || sbn.packageName == targetPkg) {
                    XposedHelpers.callMethod(listenerInstance, "onNotificationPosted", sbn, ranking)
                }
            }
        }.onFailure {
            HookLogger.e("Hot-reload repost failed", it)
        }
    }
}
