package app.coffeecalc.wear

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.coffeecalc.AppState
import app.coffeecalc.domain.Session
import app.coffeecalc.timer.TimerState
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService

/** Data Layer paths shared with the :wear module (wear/.../Paths.kt keeps the same strings). */
object Paths {
    const val SESSION = "/dial/session"
    const val WATCH = "/dial/watch"
    const val PAUSE = "/dial/pause"
    const val RESUME = "/dial/resume"
    const val APK = "/dial/apk"
}

/** A watch command's intent: the session it saw and that frame's revision. Null payload = a watch up to 1.20 (legacy). */
data class WearCommand(val session: String, val rev: Long)

/** Payload `v1\n<session>\n<rev>` (same as wear/.../Watch.kt `commandPayload`); empty or unknown = legacy, null. */
fun parseCommand(data: ByteArray?): WearCommand? {
    val p = data?.toString(Charsets.UTF_8)?.split('\n') ?: return null
    if (p.size < 3 || p[0] != "v1") return null
    return WearCommand(p[1], p[2].toLongOrNull() ?: return null)
}

/**
 * Whether a command acts on [current]: only for the session the watch saw at the phone's last revision [rev], so a delayed or
 * repeated command never alters another session or overrides a newer action. A legacy command applies to the current
 * session (the phone has only one).
 */
fun commandApplies(c: WearCommand?, current: Session?, rev: Long) = current != null && (c == null || c.session == current.id && c.rev == rev)

/**
 * The next frame revision: a persisted counter, so it only grows across process death and wall-clock changes. The first one
 * starts at the wall clock, above the wall-clock `seq` phones up to 1.20 sent, so a watch that saw those keeps taking frames.
 */
fun nextRev(stored: Long, wall: Long) = if (stored <= 0) wall else stored + 1

object WearSync {
    /** Revision of the last frame put, the one watch commands must name. */
    fun rev(ctx: Context) = ctx.getSharedPreferences("wear", Context.MODE_PRIVATE).getLong("rev", 0)

    private fun advance(ctx: Context): Long {
        val prefs = ctx.getSharedPreferences("wear", Context.MODE_PRIVATE)
        val rev = nextRev(prefs.getLong("rev", 0), System.currentTimeMillis())
        prefs.edit().putLong("rev", rev).commit() // committed before the put: a reused revision would read as stale
        return rev
    }

    /** Puts the current session frame on the Data Layer. Without a watch or Play services the task just fails. */
    fun push(ctx: Context) {
        val lang = if (ctx.resources.configuration.locales[0].language == "pl") "pl" else "en"
        val f = wearFrame(TimerState.session, TimerState.clock(), System.currentTimeMillis(), lang, AppState.get(ctx).units)
        val req = PutDataMapRequest.create(Paths.SESSION).apply {
            dataMap.putString("status", f.status)
            dataMap.putString("title", f.title)
            dataMap.putString("step", f.step)
            dataMap.putString("target", f.target)
            dataMap.putLong("stepEnd", f.stepEnd)
            dataMap.putLong("stepLeft", f.stepLeft)
            dataMap.putLong("stepLen", f.stepLen)
            // Added in 1.7.1; an older watch ignores them, a newer watch without them falls back to title/step.
            if (f.session.isNotEmpty()) dataMap.putString("session", f.session)
            if (f.boundary >= 0) dataMap.putInt("boundary", f.boundary)
            if (f.over) dataMap.putBoolean("over", true) // 1.20.0: an older watch shows 0:00 and the Drawdown text
            dataMap.putLong("seq", advance(ctx)) // the watch keeps the newest per phone; equal maps are not re-delivered
        }.asPutDataRequest().setUrgent()
        runCatching { Wearable.getDataClient(ctx).putDataItem(req).addOnFailureListener { } }
    }
}

/** Pause and resume pressed on the watch. */
class PhoneWearService : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) {
        val app = applicationContext
        Handler(Looper.getMainLooper()).post {
            AppState.get(app) // attaches TimerState after process death
            when (e.path) {
                Paths.PAUSE, Paths.RESUME -> {
                    val ok = commandApplies(parseCommand(e.data), TimerState.session, WearSync.rev(app)) &&
                        if (e.path == Paths.PAUSE) TimerState.pause() else TimerState.resume()
                    if (!ok) WearSync.push(app) // ignored or no change: the watch gets the current state as the reply
                }
            }
        }
    }
}
