package app.coffeecalc.timer

import android.content.Context
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.Session
import app.coffeecalc.domain.Signal
import app.coffeecalc.domain.Status
import app.coffeecalc.wear.WearSync
import java.util.UUID

/**
 * The one brew session of the process. Compose, the notification and the vibration all read
 * position and signals from here, computed from SystemClock.elapsedRealtime (never from tick counts).
 * The state machine itself is the tested domain [Session]; this object only stores, persists and signals.
 */
object TimerState {
    var session by mutableStateOf<Session?>(null)
        private set
    /** Full-screen brew view shown. Back hides it; the session keeps running. */
    var visible by mutableStateOf(false)
    /** Restored after a reboot or an inconsistent clock: the user chooses to resume or discard. */
    var recovered by mutableStateOf(false)
    /** Clock for the UI; updated by the visible screen only. */
    var now by mutableLongStateOf(SystemClock.elapsedRealtime())

    private var app: Context? = null
    private var store: (Session?) -> Unit = {}
    val attached get() = app != null

    fun attach(ctx: Context, restored: Session?, recovered: Boolean, store: (Session?) -> Unit) {
        app = ctx.applicationContext
        this.store = store
        if (restored != null) { session = restored; this.recovered = recovered }
    }

    fun clock() = SystemClock.elapsedRealtime()

    private fun set(s: Session?) {
        session = s
        now = clock()
        store(s) // recovery parameters on every state change, never per frame
        app?.let { TimerService.sync(it); WearSync.push(it) }
    }

    /** Validated, already scaled recipe. Returns false when another session is still active (never two clocks). */
    fun start(recipe: Recipe): Boolean {
        if (session?.status.let { it == Status.RUNNING || it == Status.PAUSED }) return false
        set(Session.begin(recipe, clock(), UUID.randomUUID().toString()))
        recovered = false
        visible = true
        signal(Signal.STEP)
        return true
    }
    fun pause() { session?.let { set(it.pause(clock())) } }
    fun resume() { session?.let { recovered = false; set(it.resume(clock())) } }
    /** True when the plan is on its last segment and finishing needs confirmation. */
    fun next(): Boolean {
        val r = session?.next(clock()) ?: return false
        if (r.confirm) return true
        set(r.s)
        r.signal?.let(::signal)
        return false
    }
    fun finish() { session?.let { set(it.finish(clock())); signal(Signal.END) } }
    fun end() { visible = false; recovered = false; set(null) }

    /** Called by the service and by the visible screen. At most one signal per boundary, no backlog. */
    fun tick(): Session? {
        val s = session ?: return null
        val (n, sig) = s.tick(clock())
        if (n !== s) set(n)
        sig?.let(::signal)
        now = clock()
        return session
    }

    private fun signal(kind: Signal) {
        runCatching {
            app?.getSystemService(VibratorManager::class.java)?.defaultVibrator?.vibrate(
                if (kind == Signal.END) VibrationEffect.createWaveform(longArrayOf(0, 200, 100, 200, 100, 400), -1)
                else VibrationEffect.createWaveform(longArrayOf(0, 120, 80, 120), -1),
            )
        }
    }
}
