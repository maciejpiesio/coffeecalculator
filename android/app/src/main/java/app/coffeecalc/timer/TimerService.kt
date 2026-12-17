package app.coffeecalc.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import app.coffeecalc.MainActivity
import app.coffeecalc.R

/**
 * Foreground service for the brew timer. Posts an Android 16 Live Update (ProgressStyle,
 * one segment per step) and vibrates when each step starts.
 */
class TimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var title: String
    private lateinit var ats: IntArray
    private lateinit var texts: Array<String>
    private var fired = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stop(); return START_NOT_STICKY }
        title = intent?.getStringExtra(EXTRA_TITLE) ?: ""
        ats = intent?.getIntArrayExtra(EXTRA_ATS) ?: intArrayOf(0)
        texts = intent?.getStringArrayExtra(EXTRA_TEXTS) ?: arrayOf("")
        fired = 0
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.timer_channel), NotificationManager.IMPORTANCE_HIGH),
        )
        startForeground(ID, build(0), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        handler.removeCallbacksAndMessages(null)
        handler.post(tick)
        return START_NOT_STICKY
    }

    private val tick = object : Runnable {
        override fun run() {
            val e = TimerState.elapsedSec()
            while (fired < ats.size && ats[fired] <= e) {
                if (ats[fired] > 0) vibrate()
                fired++
            }
            if (TimerState.startedAt == null || e >= TimerState.total) { stop(); return }
            getSystemService(NotificationManager::class.java).notify(ID, build(e))
            handler.postDelayed(this, 1000)
        }
    }

    private fun build(elapsed: Int): Notification {
        val total = TimerState.total.coerceAtLeast(1)
        val idx = (ats.indexOfLast { it <= elapsed }).coerceAtLeast(0)
        // Segment i spans from step i to step i+1 (last one to the end).
        val bounds = ats.toList() + total
        val segments = bounds.zipWithNext { a, b -> Notification.ProgressStyle.Segment((b - a).coerceAtLeast(1)) }
        val style = Notification.ProgressStyle()
            .setProgressSegments(segments)
            .setProgress(elapsed.coerceAtMost(total))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, TimerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val remaining = total - elapsed
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(title)
            .setContentText(texts.getOrElse(idx) { "" })
            .setStyle(style)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // Live Update request; SDK 36 has no setter, this is the extra NotificationCompat sets.
            .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            .setShortCriticalText("%d:%02d".format(remaining / 60, remaining % 60))
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), stopIntent).build())
            .build()
    }

    private fun vibrate() {
        getSystemService(VibratorManager::class.java).defaultVibrator
            .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 80, 120), -1))
    }

    private fun stop() {
        handler.removeCallbacksAndMessages(null)
        TimerState.finish()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "timer"
        private const val ID = 1
        private const val ACTION_STOP = "stop"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ATS = "ats"
        private const val EXTRA_TEXTS = "texts"

        fun start(ctx: Context, recipeId: String, title: String, ats: IntArray, texts: Array<String>, total: Int) {
            TimerState.saved = 0
            TimerState.completed = false
            TimerState.recipeId = recipeId
            TimerState.total = total
            TimerState.startedAt = System.currentTimeMillis()
            ctx.startForegroundService(
                Intent(ctx, TimerService::class.java)
                    .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_ATS, ats).putExtra(EXTRA_TEXTS, texts),
            )
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, TimerService::class.java).setAction(ACTION_STOP))
        }
    }
}
