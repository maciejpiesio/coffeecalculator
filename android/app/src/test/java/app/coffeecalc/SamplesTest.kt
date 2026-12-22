package app.coffeecalc

import app.coffeecalc.domain.Caps
import app.coffeecalc.domain.Feedback
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.domain.FeedbackEvent.FINISH
import app.coffeecalc.domain.FeedbackEvent.MARK
import app.coffeecalc.domain.FeedbackEvent.SAVE
import app.coffeecalc.domain.FeedbackEvent.STEP
import app.coffeecalc.domain.FeedbackPrefs
import app.coffeecalc.domain.Origin
import app.coffeecalc.feedback.Samples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.7.1 fix 5: SoundPool failures (constructor, id 0, async error, play) never stop signals and are retried. */
class SamplesTest {
    private var t = 0L
    private class FakePool : Samples.Port {
        var cb: (Int, Boolean) -> Unit = { _, _ -> }
        var next = 1
        val loads = mutableListOf<FeedbackEvent>()
        val played = mutableListOf<Int>()
        var refuse = mutableSetOf<FeedbackEvent>() // load returns 0
        var playFails = false
        val ids = mutableMapOf<Int, FeedbackEvent>()
        override fun load(e: FeedbackEvent): Int { loads += e; if (e in refuse) return 0; return next++.also { ids[it] = e } }
        override fun play(id: Int): Boolean { if (playFails) error("AudioTrack"); played += id; return true }
        override fun onLoaded(cb: (Int, Boolean) -> Unit) { this.cb = cb }
        val unloaded = mutableListOf<Int>()
        override fun unload(id: Int) { unloaded += id }
        fun complete(e: FeedbackEvent, ok: Boolean = true) = cb(ids.entries.last { it.value == e }.key, ok)
    }
    private val pool = FakePool()
    private var creates = 0
    private var createFails = 0
    private val s = Samples({ creates++; if (createFails-- > 0) error("SoundPool") else pool }, { t })

    @Test fun constructorFailureIsRetriedAfterBackoff() {
        createFails = 1
        s.load(listOf(STEP))
        assertEquals(1, creates)
        t = 500; s.load(listOf(STEP))
        assertEquals("inside the backoff", 1, creates)
        t = 1500; s.load(listOf(STEP)); pool.complete(STEP)
        assertEquals(2, creates)
        assertTrue(s.play(STEP))
    }

    @Test fun idZeroIsFailedAndRetried() {
        pool.refuse += STEP
        s.load(listOf(STEP))
        assertEquals("failed", s.state(STEP))
        pool.refuse.clear()
        t = 1000; s.load(listOf(STEP)); pool.complete(STEP)
        assertEquals("ready", s.state(STEP))
    }

    @Test fun asyncLoadErrorDropsTheIdAndRetries() {
        s.load(listOf(STEP)); pool.complete(STEP, ok = false)
        assertEquals("failed", s.state(STEP))
        assertEquals("a failed load is freed", listOf(1), pool.unloaded)
        assertFalse(s.play(STEP))
        t = 1000; s.load(listOf(STEP)); pool.complete(STEP)
        assertTrue(s.play(STEP))
        assertEquals(listOf(STEP, STEP), pool.loads)
    }

    @Test fun lateCallbackForADroppedIdIsIgnored() {
        s.load(listOf(STEP)); val first = pool.ids.keys.first()
        pool.cb(first, false) // dropped
        pool.cb(first, true) // late success for the dropped id
        assertEquals("failed", s.state(STEP))
    }

    @Test fun backoffIsBounded() = assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 30_000L), listOf(1, 2, 3, 4, 10).map(Samples::backoff))

    @Test fun loadAndWarmAreIdempotent() {
        repeat(5) { s.load(listOf(STEP, FINISH)) }
        assertEquals(1, creates)
        assertEquals(listOf(STEP, FINISH), pool.loads)
    }

    @Test fun aFailingPlayReturnsFalseAndNeverThrows() {
        s.load(listOf(STEP)); pool.complete(STEP)
        pool.playFails = true
        assertFalse(s.play(STEP))
    }

    @Test fun notReadyIsSkippedNeverQueued() {
        s.load(listOf(FINISH))
        assertFalse(s.play(FINISH))
        pool.complete(FINISH)
        assertEquals("the boundary passed while loading: nothing plays later", emptyList<Int>(), pool.played)
    }

    @Test fun previewWaitsOnlyForItsSampleAndClearsOnFailure() {
        pool.refuse += SAVE
        s.load(listOf(SAVE))
        s.playWhenLoaded(MARK) { true }
        pool.complete(MARK)
        assertEquals(1, pool.played.size)
        s.playWhenLoaded(STEP) { true }
        pool.complete(STEP, ok = false)
        assertEquals("a failed preview sample clears its wait", 1, pool.played.size)
        t = 100; pool.refuse.clear(); s.playWhenLoaded(SAVE) { true }; pool.complete(SAVE)
        assertEquals("an explicit preview retries inside the backoff", 2, pool.played.size)
    }

    /** The service keeps vibrating when audio is unavailable: the pool never even builds. */
    @Test fun vibrationWorksWithoutAudio() {
        val dead = Samples({ error("no audio device") }, { t })
        var buzzed = 0
        val f = Feedback({ FeedbackPrefs(brewSounds = true) }, { Caps(true, true, true) }, { t },
            { e -> dead.load(listOf(e)); check(dead.play(e)) }, { buzzed++ })
        f.emit(STEP, Origin.TIMER, key = "s:1")
        f.emit(FINISH, Origin.TIMER, key = "s:done")
        assertEquals(2, buzzed)
    }
}
