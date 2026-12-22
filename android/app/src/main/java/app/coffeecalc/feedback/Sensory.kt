package app.coffeecalc.feedback

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.Caps
import app.coffeecalc.domain.Feedback
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.domain.FeedbackEvent.*
import app.coffeecalc.domain.Origin
import app.coffeecalc.domain.TimerPatterns

/**
 * Android adapters for domain/Feedback.kt, on the application context so the timer service signals without an
 * activity. UI haptics go through the composable's semantic HapticFeedback (the system touch setting applies);
 * timer waveforms through VibratorManager. Two SoundPools: interface sounds (sonification, only with system touch
 * sounds on) and brew sounds (notification event). Neither plays in silent/vibrate mode or under Do Not Disturb,
 * neither takes audio focus or changes a volume. A sample that is not loaded yet is skipped, never queued.
 */
object Sensory {
    private var app: Context? = null
    private val ui = Pool(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, 2)
    private val brew = Pool(AudioAttributes.USAGE_NOTIFICATION_EVENT, 1)
    /** The composable's haptic handle for the event being decided; null outside a UI action. */
    private var touch: HapticFeedback? = null

    private val core = Feedback(
        prefs = { app?.let { AppState.get(it).feedback } ?: error("not attached") },
        caps = { Caps(audio = true, haptics = touch != null, vibration = vibrator()?.hasVibrator() == true) },
        now = SystemClock::elapsedRealtime,
        play = ::play,
        haptic = ::haptic,
    )

    fun attach(ctx: Context) { if (app == null) app = ctx.applicationContext; warm() }

    /** Loads the pools a switched-on category needs, in the background. */
    fun warm() {
        val c = app ?: return
        val p = AppState.get(c).feedback
        if (p.uiSounds) ui.load(c, FeedbackEvent.entries.filter { !it.timer })
        if (p.brewSounds) brew.load(c, listOf(STEP, FINISH))
    }

    /** One entry point. [touch]: the screen's HapticFeedback for a UI action; timer and remote events pass null. */
    @Synchronized
    fun emit(ctx: Context, e: FeedbackEvent, origin: Origin = Origin.USER, ok: Boolean = true, key: String = "", touch: HapticFeedback? = null) {
        attach(ctx)
        this.touch = touch
        try { core.emit(e, origin, ok, key) } finally { this.touch = null }
    }

    /** Settings → Preview: one sample, regardless of its switch; no timer, no history. */
    fun preview(ctx: Context, e: FeedbackEvent, vibration: Boolean, touch: HapticFeedback?) {
        attach(ctx)
        if (vibration) { runCatching { if (e.timer) haptic(e) else touch?.performHapticFeedback(type(e)) }; return }
        val pool = if (e.timer) brew else ui
        pool.load(app!!, if (e.timer) listOf(STEP, FINISH) else FeedbackEvent.entries.filter { !it.timer })
        pool.playWhenLoaded(e) { allowed(e) }
    }

    private fun vibrator(): Vibrator? = app?.getSystemService(VibratorManager::class.java)?.defaultVibrator

    private fun allowed(e: FeedbackEvent): Boolean {
        val c = app ?: return false
        val am = c.getSystemService(AudioManager::class.java) ?: return false
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false // silent or vibrate: no sound, haptics stay
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm != null && nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return false // DND
        if (!e.timer && Settings.System.getInt(c.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0) return false
        return true
    }

    private fun play(e: FeedbackEvent) { if (allowed(e)) (if (e.timer) brew else ui).play(e) }

    private fun haptic(e: FeedbackEvent) {
        if (!e.timer) { touch?.performHapticFeedback(type(e)); return }
        val v = vibrator() ?: return
        val pattern = if (e == FINISH) TimerPatterns.phoneFinish else TimerPatterns.phoneStep
        // Default amplitude: works the same with and without amplitude control.
        v.vibrate(VibrationEffect.createWaveform(pattern, -1), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
    }

    fun type(e: FeedbackEvent) = when (e) {
        TICK -> HapticFeedbackType.SegmentFrequentTick
        MARK, SELECT -> HapticFeedbackType.SegmentTick
        ON, RESUME -> HapticFeedbackType.ToggleOn
        OFF, PAUSE -> HapticFeedbackType.ToggleOff
        SAVE, START -> HapticFeedbackType.Confirm
        REJECT -> HapticFeedbackType.Reject
        STEP, FINISH -> HapticFeedbackType.Confirm // never used: timer events use the waveforms above
    }

    private class Pool(usage: Int, streams: Int) {
        private val attrs = AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        private var pool: SoundPool? = null
        private val ids = mutableMapOf<FeedbackEvent, Int>()
        private val ready = mutableSetOf<Int>()
        private var waiting: Pair<Int, () -> Boolean>? = null
        private val maxStreams = streams

        @Synchronized fun load(c: Context, events: List<FeedbackEvent>) {
            val p = pool ?: SoundPool.Builder().setMaxStreams(maxStreams).setAudioAttributes(attrs).build().also { sp ->
                pool = sp
                sp.setOnLoadCompleteListener { s, id, status ->
                    synchronized(this) {
                        if (status == 0) ready += id
                        val w = waiting
                        if (w != null && w.first == id) { waiting = null; if (status == 0 && w.second()) s.play(id, 1f, 1f, 1, 0, 1f) }
                    }
                }
            }
            for (e in events) if (e !in ids) ids[e] = p.load(c, raw(e), 1)
        }
        @Synchronized fun play(e: FeedbackEvent) {
            val id = ids[e] ?: return
            if (id in ready) pool?.play(id, 1f, 1f, 1, 0, 1f)
        }
        /** Preview only: an explicit test may wait for its sample. */
        @Synchronized fun playWhenLoaded(e: FeedbackEvent, allowed: () -> Boolean) {
            val id = ids[e] ?: return
            if (id in ready) { if (allowed()) pool?.play(id, 1f, 1f, 1, 0, 1f) } else waiting = id to allowed
        }
    }

    private fun raw(e: FeedbackEvent) = when (e) {
        TICK -> R.raw.dial_tick; MARK -> R.raw.dial_mark; SELECT -> R.raw.dial_select; ON -> R.raw.dial_on
        OFF -> R.raw.dial_off; SAVE -> R.raw.dial_save; REJECT -> R.raw.dial_reject; START -> R.raw.dial_start
        PAUSE -> R.raw.dial_pause; RESUME -> R.raw.dial_resume; STEP -> R.raw.dial_step; FINISH -> R.raw.dial_finish
    }
}

/** For screens: `val fb = rememberFeedback(); fb(FeedbackEvent.SAVE)` after the action succeeded. */
@Composable
fun rememberFeedback(): (FeedbackEvent) -> Unit {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    return remember(ctx, haptic) { { e -> Sensory.emit(ctx, e, touch = haptic) } }
}
