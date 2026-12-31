package com.notifix.app.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.notifix.app.MainActivity
import com.notifix.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object SystemUiActions {

    const val RELOAD_NOTIFICATION_ID = 19960324
    const val TEST_NOTIFICATION_ID = 19960325
    const val RELOAD_SIGNAL_TITLE = "notifix-reload"
    const val RELOAD_ALL_TOKEN = "*"

    private const val CHANNEL_SYNC = "notifix_sync_signal"
    private const val CHANNEL_TEST = "notifix_test_preview"

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_SYNC) == null) {
            val syncChannel = NotificationChannel(
                CHANNEL_SYNC,
                context.getString(R.string.channel_sync_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }
            manager.createNotificationChannel(syncChannel)
        }
        if (manager.getNotificationChannel(CHANNEL_TEST) == null) {
            val testChannel = NotificationChannel(
                CHANNEL_TEST,
                context.getString(R.string.channel_test_name),
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(testChannel)
        }
    }

    /**
     * Emits a lightweight signal notification intercepted and cancelled inside SystemUI
     * by [com.notifix.app.hook.HotReloadHook], forcing an immediate config/ANIP reload
     * and re-inflation of active notifications without restarting SystemUI.
     */
    fun triggerHotReload(context: Context, targetPackage: String? = null): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val notification = NotificationCompat.Builder(context, CHANNEL_SYNC)
            .setSmallIcon(R.drawable.ic_notify_fix)
            .setContentTitle(RELOAD_SIGNAL_TITLE)
            .setContentText(targetPackage ?: RELOAD_ALL_TOKEN)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(1500L)
            .build()
        return runCatching {
            manager.notify(RELOAD_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    /**
     * Posts a minimal test notification (no body text) with Android 17 `EXTRA_PREFER_SMALL_ICON`
     * enabled so the small icon is rendered directly in both the status bar and shade.
     */
    fun sendTestNotification(
        context: Context,
        title: String = "Notifix",
        previewBitmap: Bitmap? = null,
        accentColor: Int? = null
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val openIntent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val smallIcon = if (previewBitmap != null) {
            Icon.createWithBitmap(previewBitmap)
        } else {
            Icon.createWithBitmap(createColorfulDemoBitmap())
        }

        val extras = Bundle().apply {
            putBoolean("android.app.preferSmallIcon", true)
            if (previewBitmap != null) {
                putBoolean("notifix.is_preview", true)
            }
        }

        val builder = android.app.Notification.Builder(context, CHANNEL_TEST)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .addExtras(extras)
            .setColor(accentColor ?: Color.parseColor("#3F62F6"))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        val notificationId = if (previewBitmap != null) {
            TEST_NOTIFICATION_ID + (title.hashCode() and 0x0FFF)
        } else {
            TEST_NOTIFICATION_ID
        }

        return runCatching {
            manager.notify(notificationId, builder.build())
            true
        }.getOrDefault(false)
    }

    private fun createColorfulDemoBitmap(): Bitmap {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4F46E5") }
        canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), 24f, 24f, bgPaint)
        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(size / 2f, size * 0.44f, 20f, fgPaint)
        canvas.drawRoundRect(size * 0.24f, size * 0.64f, size * 0.76f, size * 0.78f, 8f, 8f, fgPaint)
        return bmp
    }

    suspend fun restartSystemUi(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val process = ProcessBuilder(
                "su",
                "-c",
                "pid=\$(pidof com.android.systemui); if [ -n \"\$pid\" ]; then kill \$pid; else pkill -x com.android.systemui; fi"
            ).redirectErrorStream(true).start()
            val finished = process.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                error("Root command timed out")
            }
            val exitCode = process.exitValue()
            if (exitCode != 0) {
                val output = process.inputStream.bufferedReader().readText().trim()
                error(output.ifEmpty { "Root permission denied (exit=$exitCode)" })
            }
        }
    }
}
