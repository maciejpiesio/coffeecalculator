package app.coffeecalc.wear

import org.junit.Assert.*
import org.junit.Test

/** W4: frames are ordered by the phone's revision per producer; the selected phone's newest frame is shown. */
class MirrorTest {
    private fun f(step: String) = Frame("running", "V60", step, "t", 0, 0, 1000, "u1", step.first().digitToInt())

    @Test fun anOlderFrameNeverReplacesANewerOne() {
        val m = Mirror().put("phone", 11, f("2/4"))!!
        assertNull(m.put("phone", 10, f("1/4"))) // a load completing after a newer callback
        assertNull(m.put("phone", 11, f("2/4"))) // the same item again
        assertEquals("2/4", m.shown!!.frame.step)
        assertEquals("3/4", m.put("phone", 12, f("3/4"))!!.shown!!.frame.step)
    }

    @Test fun aFrameWithoutRevisionIsTakenAsLegacy() {
        val m = Mirror().put("phone", 0, f("1/4"))!!
        assertEquals("2/4", m.put("phone", 0, f("2/4"))!!.shown!!.frame.step)
    }

    @Test fun theSelectedPhoneWinsOverAnotherProducer() {
        val m = Mirror().put("a", 5, f("1/4"))!!.put("b", 900, f("3/4"))!!
        assertNull(m.shown) // two producers, none selected: nothing is guessed
        assertEquals("1/4", m.select("a").shown!!.frame.step)
        assertEquals("3/4", m.select("b").shown!!.frame.step)
        assertNull(m.select("c").shown) // the selected phone has published nothing
    }

    @Test fun aDeletedItemIsForgotten() {
        val m = Mirror().put("a", 5, f("1/4"))!!.select("a")
        assertNull(m.delete("a").shown)
        assertEquals("1/4", m.delete("a").put("a", 1, f("1/4"))!!.shown!!.frame.step) // a replaced phone starts over
    }
}

class CommandPayloadTest {
    @Test fun payloadMatchesThePhoneFormat() = assertEquals("v1\nu1\n42", String(commandPayload("u1", 42), Charsets.UTF_8))
}

/** W5: a command is pending until the phone's newer frame arrives, failed when nobody received it or no reply came. */
class CommandStateTest {
    @Test fun pendingUntilANewerFrame() {
        val c = CommandState().sent(true, 10, 1000)
        assertEquals(Command.PENDING, c.state)
        assertEquals(Command.PENDING, c.seen(10).state) // the frame the command was based on
        assertEquals(Command.IDLE, c.seen(11).state)
        assertEquals(Command.IDLE, c.seen(0).state) // a legacy phone's frame
    }

    @Test fun failedWhenNotDeliveredOrUnanswered() {
        assertEquals(Command.FAILED, CommandState().sent(false, 10, 1000).state)
        val c = CommandState().sent(true, 10, 1000)
        assertEquals(Command.PENDING, c.expire(1000 + CommandState.TIMEOUT_MS - 1).state)
        assertEquals(Command.FAILED, c.expire(1000 + CommandState.TIMEOUT_MS).state)
        assertEquals(Command.IDLE, CommandState(Command.FAILED).seen(12).state) // the phone is back
    }
}
