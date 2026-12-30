package app.coffeecalc

import android.app.NotificationManager
import android.media.AudioManager
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.domain.FeedbackEvent.*
import app.coffeecalc.domain.FeedbackPrefs
import app.coffeecalc.feedback.AudioPolicy
import app.coffeecalc.feedback.Samples
import app.coffeecalc.timer.TimerChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.7.3: interface sounds independent of Android's touch sounds; the running brew never pops up as a banner. */
class HotfixTest {
    private val normal = AudioManager.RINGER_MODE_NORMAL
    private val all = NotificationManager.INTERRUPTION_FILTER_ALL

    @Test fun normalModeWithVolumePlays() = assertNull(AudioPolicy.block(normal, all, 7))

    @Test fun silentDndAndZeroVolumeSuppress() {
        assertEquals("silent mode", AudioPolicy.block(AudioManager.RINGER_MODE_SILENT, all, 7))
        for (f in listOf(NotificationManager.INTERRUPTION_FILTER_PRIORITY, NotificationManager.INTERRUPTION_FILTER_ALARMS, NotificationManager.INTERRUPTION_FILTER_NONE))
            assertEquals("do not disturb", AudioPolicy.block(normal, f, 7))
        assertEquals("volume 0", AudioPolicy.block(normal, all, 0))
    }

    /** Owner report (1.21.0, CPH2581): vibrate mode with media volume up must play Dial's sounds; volume 0 still blocks. */
    @Test fun vibrateModePlaysOnTheMediaStream() {
        assertNull(AudioPolicy.block(AudioManager.RINGER_MODE_VIBRATE, all, 7))
        assertEquals("volume 0", AudioPolicy.block(AudioManager.RINGER_MODE_VIBRATE, all, 0))
        assertEquals(AudioManager.STREAM_MUSIC, AudioPolicy.STREAM)
        val src = File("src/main/java/app/coffeecalc/feedback/Sensory.kt").readText()
        assertTrue("brew pool on media sonification", src.contains("pool(AudioAttributes.USAGE_MEDIA, 1)"))
        assertFalse("no notification usage for samples", src.contains("USAGE_NOTIFICATION_EVENT"))
    }

    /** The bug: Sensory.allowed() returned false whenever Settings.System.SOUND_EFFECTS_ENABLED was 0. */
    @Test fun noTouchSoundsSettingInTheAudioPath() {
        for (f in listOf("feedback/Sensory.kt", "feedback/AudioPolicy.kt", "feedback/Samples.kt"))
            assertFalse(f, File("src/main/java/app/coffeecalc/$f").readText().contains("SOUND_EFFECTS_ENABLED"))
        assertTrue("interface pool on media sonification", File("src/main/java/app/coffeecalc/feedback/Sensory.kt").readText().contains("pool(AudioAttributes.USAGE_MEDIA, 2)"))
    }

    @Test fun whatWarmLoads() {
        assertEquals(emptyList<FeedbackEvent>() to emptyList<FeedbackEvent>(), AudioPolicy.toLoad(FeedbackPrefs(brewSounds = false)))
        val ui = AudioPolicy.toLoad(FeedbackPrefs(uiSounds = true, dialClicks = false)).second
        assertTrue(SAVE in ui && ON in ui && OFF in ui && START in ui && TICK !in ui && MARK !in ui)
        val clicks = AudioPolicy.toLoad(FeedbackPrefs(uiSounds = true, dialClicks = true)).second
        assertEquals(listOf(TICK, MARK, SELECT, ON, OFF, SAVE, REJECT, START, PAUSE, RESUME), clicks)
        assertEquals(listOf(STEP, FINISH), AudioPolicy.toLoad(FeedbackPrefs(brewSounds = true)).first)
    }

    @Test fun aRefusedPlayDropsTheSampleAndReloadsIt() {
        var t = 0L
        var refuse = true
        var cb: (Int, Boolean) -> Unit = { _, _ -> }
        var next = 1
        val loads = mutableListOf<FeedbackEvent>()
        val unloaded = mutableListOf<Int>()
        val s = Samples({ object : Samples.Port {
            override fun unload(id: Int) { unloaded += id }
            override fun load(e: FeedbackEvent): Int { loads += e; return next++ }
            override fun play(id: Int) = !refuse
            override fun onLoaded(cb2: (Int, Boolean) -> Unit) { cb = cb2 }
        } }, { t })
        s.load(listOf(MARK)); cb(1, true)
        assertFalse("SoundPool.play returned 0", s.play(MARK))
        assertEquals("not left ready", "failed", s.state(MARK))
        assertEquals("the refused copy is freed before a reload", listOf(1), unloaded)
        refuse = false
        t = 1500; assertFalse("the next play requests it again", s.play(MARK)); cb(2, true)
        assertTrue(s.play(MARK))
        assertEquals(listOf(MARK, MARK), loads)
        assertEquals("only the dropped copy was freed", listOf(1), unloaded)
    }

    private val low = NotificationManager.IMPORTANCE_LOW
    private val def = NotificationManager.IMPORTANCE_DEFAULT
    private fun imp(p: TimerChannels.Plan) = p.create.associate { it.id to it.importance }

    @Test fun newInstall() {
        val p = TimerChannels.plan(null, emptySet())
        assertEquals(mapOf(TimerChannels.LIVE to low, TimerChannels.BACKGROUND to def, TimerChannels.PAUSED to low), imp(p))
        assertFalse(p.deleteOld)
    }

    @Test fun upgradeFromTheHighChannel() {
        val p = TimerChannels.plan(TimerChannels.Old(NotificationManager.IMPORTANCE_HIGH, android.app.Notification.VISIBILITY_SECRET), setOf(TimerChannels.PAUSED))
        assertEquals("never HIGH again; paused kept as the user set it", mapOf(TimerChannels.LIVE to low, TimerChannels.BACKGROUND to def), imp(p))
        assertTrue("lock-screen choice carried over", p.create.all { it.lockscreenVisibility == android.app.Notification.VISIBILITY_SECRET })
        assertTrue(p.deleteOld)
    }

    @Test fun aBlockedOldChannelStaysBlocked() {
        val p = TimerChannels.plan(TimerChannels.Old(NotificationManager.IMPORTANCE_NONE, TimerChannels.NO_OVERRIDE), emptySet())
        assertEquals(NotificationManager.IMPORTANCE_NONE, imp(p)[TimerChannels.LIVE])
        assertEquals(NotificationManager.IMPORTANCE_NONE, imp(p)[TimerChannels.BACKGROUND])
        assertTrue(p.create.all { it.lockscreenVisibility == null })
    }

    @Test fun existingNewChannelsAreNeverRecreated() =
        assertEquals(emptyList<TimerChannels.New>(), TimerChannels.plan(null, setOf(TimerChannels.LIVE, TimerChannels.BACKGROUND, TimerChannels.PAUSED)).create)

    @Test fun onScreenLowElsewhereDefault() {
        assertEquals(TimerChannels.LIVE, TimerChannels.running(visible = true))
        assertEquals(TimerChannels.BACKGROUND, TimerChannels.running(visible = false))
    }

    /** Codex review: the process-wide visibility callback must not capture MainActivity. */
    @Test fun visibilityCallbackCapturesTheApplicationOnly() {
        val line = File("src/main/java/app/coffeecalc/MainActivity.kt").readLines().first { "AppVisibility.install" in it }
        assertFalse(line, "applicationContext" in line || "this@" in line)
        assertTrue(line, "visibilityChanged(application)" in line)
    }

    @Test fun noHighImportanceOrGroupTrickInTheService() {
        val src = File("src/main/java/app/coffeecalc/timer/TimerService.kt").readText()
        assertFalse(src.contains("IMPORTANCE_HIGH"))
        assertFalse(src.contains("GROUP_ALERT_SUMMARY"))
        assertTrue(src.contains("requestPromotedOngoing") && src.contains("ProgressStyle") && src.contains("setShortCriticalText"))
    }
}
