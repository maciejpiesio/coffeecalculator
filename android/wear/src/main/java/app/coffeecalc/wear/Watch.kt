package app.coffeecalc.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.tasks.await

/** Same strings as app/.../wear/WearSync.kt `Paths`. */
object Paths {
    const val SESSION = "/dial/session"
    const val WATCH = "/dial/watch"
    const val PAUSE = "/dial/pause"
    const val RESUME = "/dial/resume"
    const val APK = "/dial/apk"
    const val STATE = "/dial/state"
    /** GitHub flavor: an install that did not happen (declined, failed), for the phone to retry. */
    const val UPDATE = "/dial/update"
}

/** The phone's session as rendered by the phone (see app/.../wear/WearFrame.kt). */
data class Frame(
    val status: String, val title: String, val step: String, val target: String, val stepEnd: Long, val stepLeft: Long, val stepLen: Long,
    /** The phone's session UUID and the logical boundary index shown (1.7.1+); empty / -1 from an older phone. */
    val session: String = "", val boundary: Int = -1,
    /** Past the planned end (1.20.0): stepEnd is when the end was crossed, stepLeft the overtime while paused. */
    val over: Boolean = false,
    /** Reached silently on the phone (restore catch-up, the 30-minute cap): recorded without a haptic. Missing = false. */
    val quiet: Boolean = false,
) {
    val active get() = status == "running" || status == "paused"
    /** Remaining step time at wall clock [now]. */
    fun left(now: Long) = if (status == "running") maxOf(0L, stepEnd - now) else stepLeft
    /** Overtime at wall clock [now], counting up. */
    fun overtime(now: Long) = if (status == "running") maxOf(0L, now - stepEnd) else stepLeft

    companion object {
        fun of(m: DataMap) = Frame(
            m.getString("status") ?: "none", m.getString("title") ?: "", m.getString("step") ?: "", m.getString("target") ?: "",
            m.getLong("stepEnd"), m.getLong("stepLeft"), m.getLong("stepLen"),
            m.getString("session") ?: "", m.getInt("boundary", -1), m.getBoolean("over", false), m.getBoolean("quiet", false),
        )
    }
}

/** Same format as app/.../wear/WearSync.kt `parseCommand`. */
fun commandPayload(session: String, rev: Long) = "v1\n$session\n$rev".toByteArray(Charsets.UTF_8)

object WatchState {
    var mirror by mutableStateOf(Mirror())
        private set
    val frame get() = mirror.shown?.frame
    /** The shown frame's revision, the phone's expected revision for a command. */
    val rev get() = mirror.shown?.seq ?: 0L

    /** The selected phone is connected; false = the shown frame is only the last known state (a mirror, no timer here). */
    var connected by mutableStateOf(true)
        private set
    var command by mutableStateOf(CommandState())
        private set

    /** Applies [change] to the mirror; false when it rejected the frame (stale or another producer). */
    @Synchronized fun update(change: (Mirror) -> Mirror?): Boolean {
        val n = change(mirror) ?: return false
        val before = mirror.shown
        mirror = n
        n.shown?.let { if (it !== before) command = command.seen(it.seq) }
        return true
    }

    fun expireCommand() { command = command.expire(System.currentTimeMillis()) }

    /** A /dial/session item: the producer is the item's node, its order the phone's revision `seq`. */
    fun put(item: DataItem): Boolean = update { it.put(item.uri.host ?: "", DataMapItem.fromDataItem(item).dataMap.getLong("seq", 0), Frame.of(DataMapItem.fromDataItem(item).dataMap)) }

    /** The selected phone: a connected node, nearby first. Null while none is connected (the last known phone stays selected). */
    suspend fun refreshNodes(ctx: Context): String? {
        val nodes = runCatching { Wearable.getNodeClient(ctx).connectedNodes.await() }.getOrNull() ?: return null
        val node = (nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull())?.id
        if (node != null) update { it.select(node) }
        val was = connected
        connected = node != null && node == mirror.selected
        if (connected && !was) requestState(ctx) // reconnected: the phone may have moved on meanwhile
        return node
    }

    /** Asks the selected phone to republish its current state (the cached item may predate a phone restart). */
    suspend fun requestState(ctx: Context) {
        val node = mirror.selected ?: return
        runCatching { Wearable.getMessageClient(ctx).sendMessage(node, Paths.STATE, byteArrayOf()).await() }
    }

    /** Latest frames on the Data Layer, for an app opened after the brew started; ordered like callbacks. */
    suspend fun load(ctx: Context) {
        refreshNodes(ctx)
        requestState(ctx)
        val items = runCatching { Wearable.getDataClient(ctx).getDataItems(Uri.Builder().scheme("wear").path(Paths.SESSION).build()).await() }.getOrNull() ?: return
        try { items.forEach { put(it) } } finally { items.release() }
    }

    /**
     * Pause/Resume for the shown session, to the phone that produced it only, naming the session and the frame revision seen:
     * the phone ignores a command for another session or an older revision and replies with its current state.
     */
    suspend fun send(ctx: Context, path: String): Boolean {
        val node = mirror.shownNode
        val rev = rev
        val payload = commandPayload(frame?.session ?: "", rev)
        // sendMessage only queues: fail now when the phone is not connected instead of reporting success.
        val ok = node != null && refreshNodes(ctx) == node &&
            runCatching { Wearable.getMessageClient(ctx).sendMessage(node, path, payload).await() }.isSuccess
        command = command.sent(ok, rev, System.currentTimeMillis())
        return ok
    }

    /** Tells the phone which Dial is installed here, so it can send a newer one. */
    fun publishVersion(ctx: Context) = runCatching {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val req = PutDataMapRequest.create(Paths.WATCH).apply {
            dataMap.putLong("versionCode", info.longVersionCode)
            dataMap.putString("versionName", info.versionName ?: "")
            dataMap.putBoolean("canInstall", Installer.canInstall { ctx.packageManager.canRequestPackageInstalls() })
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(ctx).putDataItem(req)
    }
}

/** Woken by the Data Layer while the app is closed: vibrates on steps and keeps an ongoing notification. */
class WatchService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        val before = WatchState.mirror.shown
        events.filter { it.dataItem.uri.path == Paths.SESSION }.forEach { e ->
            if (e.type == DataEvent.TYPE_DELETED) WatchState.update { it.delete(e.dataItem.uri.host ?: "") } else WatchState.put(e.dataItem)
        }
        val shown = WatchState.mirror.shown
        if (shown === before) return // stale, repeated or from another phone: no signal, no notification
        val f = shown?.frame ?: Frame("none", "", "", "", 0, 0, 0)
        signal(this, f)
        notify(this, f)
    }

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (channel.path.startsWith(Paths.APK)) Installer.receive(this, channel)
    }

    companion object {
        const val CHANNEL = "brew"
        private const val ID = 1

        /** Watch-only switch (Settings on the idle screen); the protocol carries no phone preference. */
        fun vibrates(ctx: Context) = ctx.getSharedPreferences("watch", Context.MODE_PRIVATE).getBoolean("vibrate", true)
        fun setVibrates(ctx: Context, on: Boolean) = ctx.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putBoolean("vibrate", on).apply()

        /**
         * One buzz per new step, a two-pulse rhythm at the planned end and at a manual finish (shared/feedback/feedback.json timerPatterns.wear).
         * The last key survives process death in prefs, so a reconnect, an app start or a repeated DataItem stays quiet.
         */
        fun signal(ctx: Context, f: Frame) {
            val prefs = ctx.getSharedPreferences("watch", Context.MODE_PRIVATE)
            val (key, buzz) = decideBuzz(f, prefs.getString("last", "") ?: "")
            prefs.edit().putString("last", key).apply()
            if (buzz == Buzz.NONE || !vibrates(ctx)) return // pause/resume keep the key: no buzz
            val v = ctx.getSystemService(Vibrator::class.java) ?: return
            runCatching {
                v.vibrate(
                    if (buzz == Buzz.FINISH) VibrationEffect.createWaveform(longArrayOf(0, 38, 105, 52), -1)
                    else VibrationEffect.createWaveform(longArrayOf(0, 32), -1),
                    VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION),
                )
            }
        }

        fun createChannel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.channel), NotificationManager.IMPORTANCE_LOW))

        /** Notifications allowed for the app and the brew channel not turned off. */
        fun notificationsUsable(ctx: Context): Boolean {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        fun notify(ctx: Context, f: Frame) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (!f.active) { nm.cancel(ID); return }
            createChannel(ctx)
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val n = Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_timer)
                .setContentTitle(f.title)
                .setContentText("${f.step} · ${f.target}")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .build()
            runCatching { nm.notify(ID, n) }
        }
    }
}
