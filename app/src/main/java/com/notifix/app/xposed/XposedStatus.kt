package com.notifix.app.xposed

/**
 * Runtime Xposed activation probe.
 * [com.notifix.app.hook.NotifixEntry] hooks [isModuleActive] in the module's own process
 * to return true when LSPosed / Xposed is active.
 */
object XposedStatus {

    @JvmStatic
    fun isModuleActive(): Boolean = false
}
