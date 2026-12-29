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
        return restartMode(s.status)
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = TimerState.tick() ?: return
            if (s.status != Status.RUNNING) return // sync() stops the service
            getSystemService(NotificationManager::class.java).notify(ID, build(this@TimerService, s, true))
            handler.postDelayed(this, 1000)
        }
    }

    private fun placeholder() = Notification.Builder(this, TimerChannels.running(AppVisibility.visible)).setSmallIcon(R.drawable.ic_timer).setContentTitle(getString(R.string.app_name)).build()

    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }

    companion object {
        // A killed running service restores through AppState and TimerState.attach, without replaying signals.
        internal fun restartMode(status: Status?) = if (status == Status.RUNNING) START_STICKY else START_NOT_STICKY

        private const val CHANNEL_PAUSED = TimerChannels.PAUSED // low importance: a paused brew never pops up
        private const val ID = 1
        private const val ACTION_PAUSE = "pause"
        const val EXTRA_OPEN_SESSION = "open_session"

        /** Creates the channels before the first post (so startForeground is already quiet) and migrates 1.7.2's HIGH one. */
        private fun channel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val old = nm.getNotificationChannel(TimerChannels.OLD)?.let { TimerChannels.Old(it.importance, it.lockscreenVisibility) }
            val existing = listOf(TimerChannels.LIVE, TimerChannels.BACKGROUND, TimerChannels.PAUSED).filter { nm.getNotificationChannel(it) != null }.toSet()
            val plan = TimerChannels.plan(old, existing)
            val names = mapOf(TimerChannels.LIVE to R.string.timer_channel_open, TimerChannels.BACKGROUND to R.string.timer_channel, TimerChannels.PAUSED to R.string.paused)
            for (c in plan.create) nm.createNotificationChannel(NotificationChannel(c.id, ctx.getString(names.getValue(c.id)), c.importance).apply {
                // Dial gives its own brew signals: no sound, vibration or light from the channel.
                setSound(null, null); enableVibration(false); enableLights(false)
                c.lockscreenVisibility?.let { lockscreenVisibility = it }
            })
            if (plan.deleteOld) nm.deleteNotificationChannel(TimerChannels.OLD)
        }

        /** Dial came to the screen or left it: present the running brew on the matching channel now, not at the next tick. */
        fun visibilityChanged(ctx: Context) {
            val s = TimerState.session ?: return
            if (s.status != Status.RUNNING) return
            channel(ctx)
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID, build(ctx, s, true)) }
        }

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
            val over = s.status != Status.DONE && f is Frame.Done // past the planned end, until "Drawdown done"
            val text = when (f) {
                is Frame.Done -> ctx.getString(if (over) R.string.drawdown else R.string.brew_done)
                is Frame.Running -> {
                    val t = stepTarget(s.recipe.steps, f.current)
                    "${ctx.getString(R.string.step)} ${f.index}/${f.count} · " + (t?.let { targetText(it, l, AppState.get(ctx).units) } ?: stepTitle(s.recipe.steps, f.current, f.index).of(l))
                }
            }
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN_SESSION, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val b = Notification.Builder(ctx, TimerChannels.running(AppVisibility.visible)) // one notification id, two presentations
                .setSmallIcon(R.drawable.ic_timer)
                .setContentTitle(s.recipe.name.of(l))
                .setContentText(if (running) text else "${ctx.getString(R.string.paused)} · $text")
                .setOnlyAlertOnce(true) // the low channel never alerts; this keeps a user-raised channel to one alert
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
                .setShortCriticalText(if (over) "+" + fmtClock(s.overMs(now)) else fmtClock(left))
                .addAction(Notification.Action.Builder(null, ctx.getString(R.string.pause), pause).build())
                .build()
        }
    }
}
