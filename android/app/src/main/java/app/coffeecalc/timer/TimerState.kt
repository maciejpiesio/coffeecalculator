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

/** Callback-gap policy: elapsed time catches up, historical alerts stay silent. */
internal fun Session.liveTick(now: Long, previous: Long): Pair<Session, Signal?> {
    val (next, signal) = tick(now)
    return next to signal.takeIf { now - previous in 0 until 2500 }
}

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
    /** A start waiting for the brew screen's Start (and countdown). In process only: process death drops it. */
    var pending by mutableStateOf<PendingStart?>(null)
        private set
    /** Clock for the UI; updated by the visible screen only. */
    var now by mutableLongStateOf(SystemClock.elapsedRealtime())

    private var lastTick = 0L
    /** Boundary key ([boundaryKey]) reached without a live signal; the watch frame for it is quiet. */
    private var quietKey: String? = null
    /** The current boundary was reached silently (restored history or the 30-minute cap): the watch must not buzz for it. */
    val quiet get() = session?.let { boundaryKey(it) == quietKey } == true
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
            quietKey = session?.let(::boundaryKey) // whatever the restored session shows is history
            lastTick = now
            this.recovered = recovered
            if (session != restored) store(session)
        }
    }

    fun clock() = SystemClock.elapsedRealtime()

    /**
     * Puts the settled session (running, paused, done or none) on the Data Layer. Called once AppState has finished init (never
     * from [attach], which runs inside it) and when the watch asks, so a restart never leaves the watch on an obsolete frame.
     */
    fun publish() { app?.let { WearSync.push(it) } }

    private fun set(s: Session?) {
        if (s?.status == Status.RUNNING && (session?.status != Status.RUNNING || s.id != session?.id)) lastTick = clock()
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
    /** Opens the brew screen for a start that runs on [confirmStart]. False (and the running brew shown) while another session is active. */
    fun prepare(recipe: Recipe, ratio: Double = recipe.water / recipe.dose, grinder: String? = null, grinderName: String? = null, beanId: String? = null, bean: String? = null, grind: String? = null, suggestion: JournalSuggestion? = null, snapshot: BrewSnapshot? = null, water: WaterSnapshot? = null, instance: String? = null, calibrationRev: Int? = null, onStarted: (() -> Unit)? = null): Boolean {
        if (!ratio.isFinite() || ratio <= 0) return false
        visible = true
        if (session?.status.let { it == Status.RUNNING || it == Status.PAUSED }) return false
        pending = PendingStart(recipe, ratio, grinder, grinderName, beanId, bean, grind, suggestion, snapshot, water, instance, calibrationRev, onStarted)
        return true
    }
    /** Starts the pending brew (after the countdown); false when there is none or another session started meanwhile. */
    fun confirmStart(): Boolean {
        val p = pending ?: return false
        // Cleared only after start() set the session, so the overlay never sees neither.
        val ok = start(p.recipe, p.ratio, p.grinder, p.grinderName, p.beanId, p.bean, p.grind, p.suggestion, p.snapshot, p.water, p.instance, p.calibrationRev)
        pending = null
        if (ok) p.onStarted?.invoke()
        return ok
    }
    /** Drops the pending start; the screen decides what to show. */
    fun cancelPending() { pending = null }

    /** True when the state changed. Callers confirm only their own command (the watch and the notification stay quiet). */
    fun pause(): Boolean { val s = session ?: return false; val n = s.pause(clock()); if (n == s) return false; set(n); return true }
    fun resume(): Boolean { val s = session ?: return false; val n = s.resume(clock()); if (n == s) return false; recovered = false; set(n); return true }
    /** Next step; on the last one it moves to the planned end (overtime). Always false: no confirmation any more (kept for callers). */
    fun next(): Boolean {
        val r = session?.next(clock()) ?: return false
        if (r.s == session) return false
        set(r.s)
        r.signal?.let { signal(it, Origin.USER) }
        return false
    }
    fun finish() { session?.let { val n = it.finish(clock()); if (n != it) { set(n); signal(Signal.END, Origin.USER) } } }
    fun end() { visible = false; recovered = false; set(null) }

    /** Called by the service and by the visible screen. At most one signal per boundary, no backlog. */
    fun tick(): Session? {
        val s = session ?: return null
        val at = clock()
        val (n, sig) = s.liveTick(at, lastTick)
        lastTick = at
        if (sig == null && boundaryKey(n) != boundaryKey(s)) quietKey = boundaryKey(n) // catch-up after a gap, or the cap
        if (n !== s) set(n)
        sig?.let { signal(it, Origin.TIMER) }
        now = clock()
        return session
    }

    /** Session id + signaled boundary, or done. */
    private fun boundaryKey(s: Session) = "${s.id}:${if (s.status == Status.DONE) "done" else s.signaled}"

    /** One signal per boundary: the key is the session id + target index, or done, so Next and the clock never both sound. */
    private fun signal(kind: Signal, origin: Origin) {
        val c = app ?: return
        val s = session ?: return
        val key = boundaryKey(s)
        Sensory.emit(c, if (kind == Signal.END) FeedbackEvent.FINISH else FeedbackEvent.STEP, origin, key = key)
    }
}

/** The arguments of [TimerState.start], held until the brew screen's Start. */
data class PendingStart(
    val recipe: Recipe, val ratio: Double, val grinder: String?, val grinderName: String?, val beanId: String?, val bean: String?,
    val grind: String?, val suggestion: JournalSuggestion?, val snapshot: BrewSnapshot?, val water: WaterSnapshot?, val instance: String?, val calibrationRev: Int?,
    /** Runs once start() succeeded (the recipe screen records Recent here, so a cancelled start never does). */
    val onStarted: (() -> Unit)?,
)
