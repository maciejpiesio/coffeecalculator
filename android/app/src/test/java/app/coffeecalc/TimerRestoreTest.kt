package app.coffeecalc

import android.app.Service
import app.coffeecalc.domain.Status
import app.coffeecalc.timer.TimerService
import org.junit.Assert.assertEquals
import org.junit.Test

class TimerRestoreTest {
    @Test fun onlyRunningSessionsRequestProcessRestart() {
        assertEquals(Service.START_STICKY, TimerService.restartMode(Status.RUNNING))
        listOf(null, Status.PAUSED, Status.DONE).forEach {
            assertEquals(Service.START_NOT_STICKY, TimerService.restartMode(it))
        }
    }
}
