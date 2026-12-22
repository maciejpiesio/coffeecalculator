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
import app.coffeecalc.MainActivity
import app.coffeecalc.R
import app.coffeecalc.AppState
import app.coffeecalc.domain.Frame
import app.coffeecalc.domain.Session
import app.coffeecalc.domain.Status
import app.coffeecalc.domain.boundaries
import app.coffeecalc.domain.fmtClock
import app.coffeecalc.domain.frame
import app.coffeecalc.domain.stepTarget
import app.coffeecalc.domain.stepTitle
import app.coffeecalc.domain.targetText

/**
 * Foreground service while a brew runs. Posts an Android 16 Live Update (ProgressStyle, one segment
 * per step) and keeps TimerState ticking in the background. It never changes the session on its own
 * stop: pausing stops the service and leaves a plain notification; onDestroy keeps the pause.
 */
class TimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppState.get(this) // restores the session if the process was started by the notification
        app.coffeecalc.feedback.Sensory.attach(this) // brew signals also without an activity
        if (intent?.action == ACTION_PAUSE) { TimerState.pause(); return START_NOT_STICKY }
        val s = TimerState.session
        channel(this)
        // startForeground must follow startForegroundService even when the session ended meanwhile.
        startForeground(ID, if (s != null) build(this, s, true) else placeholder(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (s?.status != Status.RUNNING) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
        handler.removeCallbacksAndMessages(null)
        handler.post(tick)
        return START_NOT_STICKY
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = TimerState.tick() ?: return
            if (s.status != Status.RUNNING) return // sync() stops the service
            getSystemService(NotificationManager::class.java).notify(ID, build(this@TimerService, s, true))
            handler.postDelayed(this, 1000)
        }
    }

    private fun placeholder() = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_timer).setContentTitle(getString(R.string.app_name)).build()

    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }

    companion object {
        private const val CHANNEL = "timer"
        private const val CHANNEL_PAUSED = "timer_paused" // low importance: a paused brew never pops up
        private const val ID = 1
        private const val ACTION_PAUSE = "pause"
        const val EXTRA_OPEN_SESSION = "open_session"

        private fun channel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            // Dial gives its own brew signals: a new channel has no sound or vibration of its own. An existing channel
            // keeps the user's settings (Android ignores these on update); every post is silent anyway.
            NotificationChannel(CHANNEL, ctx.getString(R.string.timer_channel), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) },
            NotificationChannel(CHANNEL_PAUSED, ctx.getString(R.string.paused), NotificationManager.IMPORTANCE_LOW),
        ))

        /** Follows the session status: running → foreground service; paused → plain notification; otherwise nothing. */
        fun sync(ctx: Context) {
            val s = TimerState.session
            val nm = ctx.getSystemService(NotificationManager::class.java)
            when (s?.status) {
                Status.RUNNING -> runCatching { ctx.startForegroundService(Intent(ctx, TimerService::class.java)) }
                Status.PAUSED -> { ctx.stopService(Intent(ctx, TimerService::class.java)); channel(ctx); runCatching { nm.notify(ID, build(ctx, s, false)) } }
                else -> { ctx.stopService(Intent(ctx, TimerService::class.java)); nm.cancel(ID) }
            }
        }

        private fun build(ctx: Context, s: Session, running: Boolean): Notification {
            val pl = ctx.resources.configuration.locales[0].language == "pl"
            val l = if (pl) "pl" else "en"
            val now = TimerState.clock()
            val plan = s.planMs(now)
            val f = frame(s.recipe, plan)
            val text = when (f) {
                is Frame.Done -> ctx.getString(R.string.brew_done)
                is Frame.Running -> {
                    val t = stepTarget(s.recipe.steps, f.current)
                    "${ctx.getString(R.string.step)} ${f.index}/${f.count} · " + (t?.let { targetText(it, l, AppState.get(ctx).units) } ?: stepTitle(s.recipe.steps, f.current, f.index).of(l))
                }
            }
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN_SESSION, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val b = Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_timer)
                .setContentTitle(s.recipe.name.of(l))
                .setContentText(if (running) text else "${ctx.getString(R.string.paused)} · $text")
                .setOnlyAlertOnce(true)
                // Silent like NotificationCompat.setSilent: a group child that never alerts, so no second sound or buzz.
                .setGroup("dial-timer").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
                .setContentIntent(open)
            if (!running) return b.setOngoing(false).setChannelId(CHANNEL_PAUSED).build()
            val ends = boundaries(s.recipe).map { it / 1000 } + s.recipe.timeSec.toLong()
            val segments = ends.zipWithNext { a, c -> Notification.ProgressStyle.Segment((c - a).toInt().coerceAtLeast(1)) }
            val pause = PendingIntent.getService(ctx, 1, Intent(ctx, TimerService::class.java).setAction(ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE)
            val left = if (f is Frame.Running) f.duration - f.elapsed else 0L
            return b.setStyle(Notification.ProgressStyle().setProgressSegments(segments).setProgress((plan / 1000).toInt()))
                .setOngoing(true)
                // Live Update request; SDK 36 has no setter, this is the extra NotificationCompat sets.
                .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
                .setShortCriticalText(fmtClock(left))
                .addAction(Notification.Action.Builder(null, ctx.getString(R.string.pause), pause).build())
                .build()
        }
    }
}
