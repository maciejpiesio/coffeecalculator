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
}

/** The phone's session as rendered by the phone (see app/.../wear/WearFrame.kt). */
data class Frame(
    val status: String, val title: String, val step: String, val target: String, val stepEnd: Long, val stepLeft: Long, val stepLen: Long,
    /** The phone's session UUID and the logical boundary index shown (1.7.1+); empty / -1 from an older phone. */
    val session: String = "", val boundary: Int = -1,
    /** Past the planned end (1.20.0): stepEnd is when the end was crossed, stepLeft the overtime while paused. */
    val over: Boolean = false,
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
            m.getString("session") ?: "", m.getInt("boundary", -1), m.getBoolean("over", false),
        )
    }
}

object WatchState {
    var frame by mutableStateOf<Frame?>(null)

    /** Latest frame on the Data Layer, for an app opened after the brew started. */
    suspend fun load(ctx: Context) {
        val items = runCatching { Wearable.getDataClient(ctx).getDataItems(Uri.Builder().scheme("wear").path(Paths.SESSION).build()).await() }.getOrNull() ?: return
        try { items.firstOrNull()?.let { frame = Frame.of(DataMapItem.fromDataItem(it).dataMap) } } finally { items.release() }
    }

    suspend fun send(ctx: Context, path: String) = runCatching {
        Wearable.getNodeClient(ctx).connectedNodes.await().forEach { Wearable.getMessageClient(ctx).sendMessage(it.id, path, byteArrayOf()).await() }
    }.isSuccess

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
        events.filter { it.dataItem.uri.path == Paths.SESSION }.lastOrNull()?.let { e ->
            val f = Frame.of(DataMapItem.fromDataItem(e.dataItem).dataMap)
            WatchState.frame = f
            signal(this, f)
            notify(this, f)
        }
    }

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (channel.path.startsWith(Paths.APK)) Installer.receive(this, channel)
    }

    companion object {
        private const val CHANNEL = "brew"
        private const val ID = 1

        /** Watch-only switch (Settings on the idle screen); the protocol carries no phone preference. */
        fun vibrates(ctx: Context) = ctx.getSharedPreferences("watch", Context.MODE_PRIVATE).getBoolean("vibrate", true)
        fun setVibrates(ctx: Context, on: Boolean) = ctx.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putBoolean("vibrate", on).apply()

        /**
         * One buzz per new step, a two-pulse rhythm at the end (shared/feedback/feedback.json timerPatterns.wear).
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
                    if (f.status == "done") VibrationEffect.createWaveform(longArrayOf(0, 38, 105, 52), -1)
                    else VibrationEffect.createWaveform(longArrayOf(0, 32), -1),
                    VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION),
                )
            }
        }

        fun notify(ctx: Context, f: Frame) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (!f.active) { nm.cancel(ID); return }
            nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.channel), NotificationManager.IMPORTANCE_LOW))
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
