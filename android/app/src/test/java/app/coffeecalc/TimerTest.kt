package app.coffeecalc

import app.coffeecalc.timer.TimerState
import org.junit.Assert.*
import org.junit.Test

class TimerTest {
    @Test fun stopCompletionAndRestart() {
        TimerState.total = 100
        TimerState.saved = 0
        TimerState.startedAt = System.currentTimeMillis() - 5000
        TimerState.finish()
        assertTrue(TimerState.saved in 5..6)
        assertFalse(TimerState.completed)
        assertEquals(TimerState.saved, TimerState.elapsedSec())
        TimerState.startedAt = System.currentTimeMillis() - 200000
        TimerState.finish()
        assertEquals(100, TimerState.elapsedSec())
        assertTrue(TimerState.completed)
        TimerState.saved = 0
        TimerState.completed = false
        TimerState.startedAt = System.currentTimeMillis()
        assertEquals(0, TimerState.elapsedSec())
        TimerState.finish()
    }
}
