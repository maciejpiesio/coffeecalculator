package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Session
import app.coffeecalc.domain.Status
import app.coffeecalc.wear.Paths
import app.coffeecalc.wear.WearAction
import app.coffeecalc.wear.WearCommand
import app.coffeecalc.wear.wearAction
import app.coffeecalc.wear.commandApplies
import app.coffeecalc.wear.parseCommand
import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** W2: a watch command names its session and the frame revision it saw; stale or foreign commands are ignored. */
class WearCommandTest {
    private fun read(p: String) = File("../../shared/$p").readText()
    private val recipe = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json")).brew.recipes.first()

    @Test fun payloadRoundTripsAndLegacyIsNull() {
        assertEquals(WearCommand("u1", 42), parseCommand("v1\nu1\n42".toByteArray()))
        assertNull(parseCommand(byteArrayOf())) // watch up to 1.20
        assertNull(parseCommand(null))
        assertNull(parseCommand("v2\nu1\n42".toByteArray()))
        assertNull(parseCommand("v1\nu1\nx".toByteArray()))
    }

    @Test fun delayedPauseAfterResumeIsIgnored() {
        var s = Session.begin(recipe, 0, "a")
        val pauseA = WearCommand("a", 10) // sent at revision 10
        assertTrue(commandApplies(pauseA, s, 10))
        s = s.pause(1000) // revision 11
        s = s.resume(2000) // revision 12
        assertFalse(commandApplies(pauseA, s, 12)) // the duplicate Pause A arrives late
        assertEquals(Status.RUNNING, s.status)
    }

    @Test fun anOldSessionCommandNeverTouchesANewSession() {
        val b = Session.begin(recipe, 0, "b")
        assertFalse(commandApplies(WearCommand("a", 7), b, 7))
        assertFalse(commandApplies(WearCommand("a", 7), null, 7))
    }

    @Test fun legacyCommandAppliesToTheOnlySession() {
        assertTrue(commandApplies(null, Session.begin(recipe, 0, "a"), 3))
        assertFalse(commandApplies(null, null, 3))
    }

    /** W3: an ignored command and a state request both get the current state; the restored session is republished on request. */
    @Test fun ignoredCommandsAndStateRequestsRepublish() {
        val s = Session.begin(recipe, 0, "a")
        assertEquals(WearAction.PAUSE, wearAction(Paths.PAUSE, "v1\na\n5".toByteArray(), s, 5))
        assertEquals(WearAction.RESUME, wearAction(Paths.RESUME, byteArrayOf(), s, 5))
        assertEquals(WearAction.PUBLISH, wearAction(Paths.PAUSE, "v1\na\n4".toByteArray(), s, 5))
        assertEquals(WearAction.PUBLISH, wearAction(Paths.RESUME, byteArrayOf(), null, 5)) // no session: the watch learns "none"
        assertEquals(WearAction.PUBLISH, wearAction(Paths.STATE, null, null, 0))
        assertEquals(WearAction.NONE, wearAction("/dial/other", null, s, 5))
    }
}
