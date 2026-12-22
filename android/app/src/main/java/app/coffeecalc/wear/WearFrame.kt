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
)

fun wearFrame(s: Session?, now: Long, wall: Long, lang: String, units: Units): WearFrame {
    if (s == null) return WearFrame("none")
    val title = s.recipe.name.of(lang)
    val f = frame(s.recipe, s.planMs(now))
    if (s.status == Status.DONE || f !is Frame.Running) return WearFrame("done", title, session = s.id)
    val target = stepTarget(s.recipe.steps, f.current)?.let { targetText(it, lang, units) }
        ?: stepTitle(s.recipe.steps, f.current, f.index).of(lang)
    val left = f.duration - f.elapsed
    val running = s.status == Status.RUNNING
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
