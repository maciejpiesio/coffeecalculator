package app.coffeecalc.wear

import app.coffeecalc.domain.Frame
import app.coffeecalc.domain.Session
import app.coffeecalc.domain.Status
import app.coffeecalc.domain.Units
import app.coffeecalc.domain.frame
import app.coffeecalc.domain.stepTarget
import app.coffeecalc.domain.stepTitle
import app.coffeecalc.domain.targetText

/**
 * What the watch shows, rendered on the phone so the watch has no domain logic.
 * Times are wall clock (epoch ms): the two devices share no elapsedRealtime.
 * [stepEnd] is set while running, [stepLeft] while paused.
 * [over]: past the planned end (drawdown); then [stepEnd] is the wall time the end was crossed and [stepLeft] the overtime while paused,
 * so the watch counts "+m:ss" up by itself.
 */
data class WearFrame(
    val status: String,
    val title: String = "",
    val step: String = "",
    val target: String = "",
    val stepEnd: Long = 0,
    val stepLeft: Long = 0,
    val stepLen: Long = 0,
    /** Session UUID and logical boundary index (1-based step, while running or paused), so the watch buzzes once per boundary. */
    val session: String = "",
    val boundary: Int = -1,
    val over: Boolean = false,
    /** The shown boundary (or done) was reached without a live signal: restore catch-up or the silent 30-minute cap. */
    val quiet: Boolean = false,
)

fun wearFrame(s: Session?, now: Long, wall: Long, lang: String, units: Units, quiet: Boolean = false): WearFrame =
    render(s, now, wall, lang, units).let { if (quiet && it.status != "none") it.copy(quiet = true) else it }

private fun render(s: Session?, now: Long, wall: Long, lang: String, units: Units): WearFrame {
    if (s == null) return WearFrame("none")
    val title = s.recipe.name.of(lang)
    val f = frame(s.recipe, s.planMs(now))
    if (s.status == Status.DONE) return WearFrame("done", title, session = s.id)
    val running = s.status == Status.RUNNING
    if (f !is Frame.Running) {
        val over = s.overMs(now)
        return WearFrame(if (running) "running" else "paused", title, target = if (lang == "pl") "Odciek" else "Drawdown",
            stepEnd = if (running) wall - over else 0, stepLeft = if (running) 0 else over, session = s.id, boundary = s.signaled, over = true)
    }
    val target = stepTarget(s.recipe.steps, f.current)?.let { targetText(it, lang, units) }
        ?: stepTitle(s.recipe.steps, f.current, f.index).of(lang)
    val left = f.duration - f.elapsed
    return WearFrame(
        status = if (running) "running" else "paused",
        title = title,
        step = "${f.index}/${f.count}",
        target = target,
        stepEnd = if (running) wall + left else 0,
        stepLeft = if (running) 0 else left,
        stepLen = f.duration,
        session = s.id,
        boundary = f.index,
    )
}
