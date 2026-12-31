package com.notifix.app.hook

import de.robv.android.xposed.XposedBridge

internal object HookLogger {
    private const val TAG = "[Notifix]"

    fun i(message: String) {
        XposedBridge.log("$TAG $message")
    }

    fun e(message: String, throwable: Throwable? = null) {
        XposedBridge.log("$TAG ERROR: $message")
        if (throwable != null) {
            XposedBridge.log(throwable)
        }
    }
}
