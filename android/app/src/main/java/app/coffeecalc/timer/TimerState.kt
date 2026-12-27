package app.coffeecalc.timer

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coffeecalc.domain.BrewSnapshot
import app.coffeecalc.domain.WaterSnapshot
import app.coffeecalc.domain.JournalSuggestion
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.Session
import app.coffeecalc.domain.Signal
import app.coffeecalc.domain.Status
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.domain.Origin
import app.coffeecalc.feedback.Sensory
import app.coffeecalc.wear.WearSync
import java.util.UUID

/**
 * The one brew session of the process. Compose, the notification and the brew signals all read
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
        // What passed while the process was gone is history: no step or finish for it (1.7.1 fix 3).
        if (restored != null) {
            val now = clock()
            session = restored.settle(now)
            this.recovered = recovered
            if (session != restored) store(session)
        }
    }

    fun clock() = SystemClock.elapsedRealtime()

    private fun set(s: Session?) {
        session = s
        now = clock()
        store(s) // recovery parameters on every state change, never per frame
        app?.let { TimerService.sync(it); WearSync.push(it) }
    }

    /** Validated, already scaled recipe. Returns false when another session is still active (never two clocks). */
    fun start(recipe: Recipe, ratio: Double = recipe.water / recipe.dose, grinder: String? = null, grinderName: String? = null, beanId: String? = null, bean: String? = null, grind: String? = null, suggestion: JournalSuggestion? = null, snapshot: BrewSnapshot? = null, water: WaterSnapshot? = null, instance: String? = null, calibrationRev: Int? = null): Boolean {
        if (!ratio.isFinite() || ratio <= 0) return false
        if (session?.status.let { it == Status.RUNNING || it == Status.PAUSED }) return false
        set(Session.begin(recipe, clock(), UUID.randomUUID().toString()).copy(brewedAt = System.currentTimeMillis(), brewRatio = ratio, brewGrinder = grinder, brewGrinderName = grinderName, brewBeanId = beanId, brewBean = bean, brewGrind = grind, brewSuggestion = suggestion, brewSnapshot = snapshot, brewWater = water, brewGrinderInstance = instance, brewCalibrationRev = calibrationRev))
        recovered = false
        visible = true
        return true // the screen gives the one start signal; the first step needs none
    }
    /** True when the state changed. Callers confirm only their own command (the watch and the notification stay quiet). */
    fun pause(): Boolean { val s = session ?: return false; val n = s.pause(clock()); if (n == s) return false; set(n); return true }
    fun resume(): Boolean { val s = session ?: return false; val n = s.resume(clock()); if (n == s) return false; recovered = false; set(n); return true }
    /** True when the plan is on its last segment and finishing needs confirmation. */
    fun next(): Boolean {
        val r = session?.next(clock()) ?: return false
        if (r.confirm) return true
        set(r.s)
        r.signal?.let { signal(it, Origin.USER) }
        return false
    }
    fun finish() { session?.let { val n = it.finish(clock()); if (n != it) { set(n); signal(Signal.END, Origin.USER) } } }
    fun end() { visible = false; recovered = false; set(null) }

    /** Called by the service and by the visible screen. At most one signal per boundary, no backlog. */
    fun tick(): Session? {
        val s = session ?: return null
        val (n, sig) = s.tick(clock())
        if (n !== s) set(n)
        sig?.let { signal(it, Origin.TIMER) }
        now = clock()
        return session
    }

    /** One signal per boundary: the key is the session id + target index, or done, so Next and the clock never both sound. */
    private fun signal(kind: Signal, origin: Origin) {
        val c = app ?: return
        val s = session ?: return
        val key = "${s.id}:${if (s.status == Status.DONE) "done" else s.signaled}"
        Sensory.emit(c, if (kind == Signal.END) FeedbackEvent.FINISH else FeedbackEvent.STEP, origin, key = key)
    }
}
