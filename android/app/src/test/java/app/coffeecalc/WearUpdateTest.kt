package app.coffeecalc

import app.coffeecalc.wear.PENDING_MS
import app.coffeecalc.wear.UpdateResult
import app.coffeecalc.wear.parseUpdateResult
import app.coffeecalc.wear.shouldSend
import org.junit.Assert.*
import org.junit.Test

/** W8: an update counts as done only once the watch runs that version; decline, failure or silence lead to a retry. */
class WearUpdateTest {
    @Test fun installedOrAbsentNeedsNothing() {
        assertFalse(shouldSend(null, 40, null, 0)) // Dial not on the watch
        assertFalse(shouldSend(40, 40, null, 0))
        assertFalse(shouldSend(41, 40, null, 0))
    }

    @Test fun sentVersionWaitsForTheWatch() {
        assertTrue(shouldSend(39, 40, null, 1000))
        assertFalse(shouldSend(39, 40, "40:1000", 2000)) // the user has not confirmed yet
        assertTrue(shouldSend(39, 40, "40:1000", 1000 + PENDING_MS)) // a watch up to 1.20 never reports
        assertTrue(shouldSend(39, 41, "40:1000", 2000)) // a newer phone version
        assertTrue(shouldSend(39, 40, "garbage", 2000))
    }

    @Test fun resultPayload() {
        assertEquals(UpdateResult(40, "declined", "a: b\nc"), parseUpdateResult("v1\n40\ndeclined\na: b\nc".toByteArray()))
        assertNull(parseUpdateResult("v1\nx\nfailed\n".toByteArray()))
        assertNull(parseUpdateResult(null))
    }
}
