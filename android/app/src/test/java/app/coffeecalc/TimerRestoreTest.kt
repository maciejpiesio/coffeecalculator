package app.coffeecalc

import android.app.Service
import app.coffeecalc.domain.*
import app.coffeecalc.timer.liveTick
import java.io.File
import app.coffeecalc.timer.TimerService
import org.junit.Assert.assertEquals
import org.junit.Test

class TimerRestoreTest {
    @Test fun delayedCallbackCatchesUpSilentlyThenSignalsTheNextLiveBoundaryOnce() {
        val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
        val base = catalog.brew.recipes.first()
        val recipe = base.copy(timeSec = 120, steps = listOf(0, 30, 60, 90, 120).map { base.steps.first().copy(at = it) })
        val first = Session.begin(recipe, 0, "sleep")
        val (caughtUp, oldSignal) = first.liveTick(65_000, 1000)
        assertEquals(65_000L, caughtUp.activeMs(65_000))
        assertEquals(3, caughtUp.signaled)
        assertEquals(null, oldSignal)
        val before = caughtUp.liveTick(89_900, 65_000).first
        val (next, signal) = before.liveTick(90_000, 89_900)
        assertEquals(Signal.STEP, signal)
        assertEquals(null, next.liveTick(90_250, 90_000).second)
        assertEquals(null, next.liveTick(120_000, 90_250).second)
        assertEquals(Signal.END, next.liveTick(120_000, 119_900).second)
    }

    @Test fun onlyRunningSessionsRequestProcessRestart() {
        assertEquals(Service.START_STICKY, TimerService.restartMode(Status.RUNNING))
        listOf(null, Status.PAUSED, Status.DONE).forEach {
            assertEquals(Service.START_NOT_STICKY, TimerService.restartMode(it))
        }
    }
}
