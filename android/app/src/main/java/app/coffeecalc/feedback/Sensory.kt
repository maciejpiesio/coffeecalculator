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
    private val ui = pool(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, 2)
    private val brew = pool(AudioAttributes.USAGE_NOTIFICATION_EVENT, 1)
    /** The composable's haptic handle for the event being decided; null outside a UI action. */
    private var touch: HapticFeedback? = null

    private val core = Feedback(
        prefs = { app?.let { AppState.get(it).feedback } ?: error("not attached") },
        caps = { Caps(audio = true, haptics = touch != null, vibration = vibrator()?.hasVibrator() == true) },
        now = SystemClock::elapsedRealtime,
        play = ::play,
        haptic = ::haptic,
    )

    /** Idempotent; safe in Activity and TimerService start: an audio failure never escapes. */
    fun attach(ctx: Context) { if (app == null) app = ctx.applicationContext; warm() }

    /** Loads the pools a switched-on category needs, in the background; retries failed samples after their backoff. */
    fun warm() {
        runCatching {
            val p = AppState.get(app ?: return).feedback
            if (p.brewSounds) brew.load(listOf(STEP, FINISH))
            if (p.uiSounds) ui.load(FeedbackEvent.entries.filter { !it.timer && (!it.dial || p.dialClicks) })
        }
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
        runCatching { (if (e.timer) brew else ui).playWhenLoaded(e) { allowed(e) } }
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

    /** A SoundPool behind [Samples]: created lazily on the application context, kept for the process. */
    private fun pool(usage: Int, streams: Int) = Samples(create = {
        val c = app ?: error("not attached")
        val attrs = AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val sp = SoundPool.Builder().setMaxStreams(streams).setAudioAttributes(attrs).build()
        object : Samples.Port {
            override fun load(e: FeedbackEvent) = sp.load(c, raw(e), 1)
            override fun play(id: Int) = sp.play(id, 1f, 1f, 1, 0, 1f) != 0
            override fun onLoaded(cb: (Int, Boolean) -> Unit) = sp.setOnLoadCompleteListener { _, id, status -> cb(id, status == 0) }
        }
    }, now = SystemClock::elapsedRealtime)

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
