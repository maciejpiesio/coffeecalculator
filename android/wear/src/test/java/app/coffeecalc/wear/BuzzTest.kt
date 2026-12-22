package app.coffeecalc.wear

import org.junit.Assert.assertEquals
import org.junit.Test

/** 1.7.1 fix 4: the watch buzzes once per real boundary of a session, identified by its UUID and boundary index. */
class BuzzTest {
    private fun run(s: String, title: String, step: String, session: String = "", boundary: Int = -1) =
        Frame(s, title, step, "t", 0, 0, 1000, session, boundary)
    /** Replays frames from a stored key; returns the buzzes. */
    private fun play(vararg fs: Frame, start: String = ""): List<Buzz> {
        var last = start
        return fs.map { f -> val (k, b) = decideBuzz(f, last); last = k; b }.filter { it != Buzz.NONE }
    }

    @Test fun sameTitleTwoSessions() = assertEquals(listOf(Buzz.STEP, Buzz.STEP),
        play(run("running", "V60", "1/4", "u1", 1), run("running", "V60", "1/4", "u2", 1)))

    @Test fun repeatedStepAndDoneFramesBuzzOnce() = assertEquals(listOf(Buzz.STEP, Buzz.FINISH),
        play(run("running", "V60", "2/4", "u1", 2), run("running", "V60", "2/4", "u1", 2), run("done", "V60", "", "u1"), run("done", "V60", "", "u1")))

    @Test fun pauseResumeAndLanguageChangeStayQuiet() = assertEquals(listOf(Buzz.STEP),
        play(run("running", "Ultimate V60", "2/4", "u1", 2), run("paused", "Ultimate V60", "2/4", "u1", 2),
            run("running", "Ultimate V60 (PL)", "2/4", "u1", 2)))

    @Test fun doneWithoutAnyRunningFrameStillFinishes() = assertEquals(listOf(Buzz.FINISH), play(run("done", "V60", "", "u1")))

    @Test fun restartAndReconnectReplayTheLastFrameQuietly() {
        val (k, _) = decideBuzz(run("running", "V60", "3/4", "u1", 3), "")
        assertEquals(Buzz.NONE, decideBuzz(run("running", "V60", "3/4", "u1", 3), k).second) // stored key survives the restart
    }

    @Test fun anOlderFrameAfterALaterOneIsNotANewBoundary() = assertEquals(listOf(Buzz.STEP, Buzz.FINISH),
        play(run("running", "V60", "3/4", "u1", 3), run("done", "V60", "", "u1"), run("running", "V60", "3/4", "u1", 3)))

    @Test fun nextBoundaryBuzzes() = assertEquals(listOf(Buzz.STEP, Buzz.STEP),
        play(run("running", "V60", "1/4", "u1", 1), run("running", "V60", "2/4", "u1", 2)))

    /** An older phone sends no session and no boundary: the title/step key still works. */
    @Test fun olderPhoneWithoutNewFields() = assertEquals(listOf(Buzz.STEP, Buzz.STEP, Buzz.FINISH),
        play(run("running", "V60", "1/4"), run("running", "V60", "1/4"), run("running", "V60", "2/4"), run("done", "V60", "")))
}
