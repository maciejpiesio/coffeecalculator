package app.coffeecalc.feedback

import android.app.NotificationManager
import android.media.AudioManager

/**
 * System limits on Dial's own sounds (interface and brew), without Android objects so it is unit tested. Dial's
 * interface sounds follow Dial's switches, not Android's touch sounds setting (that one is for system UI clicks):
 * the user asked for app sounds with system touch sounds off. Silent mode, Do Not Disturb and a zero media volume
 * still mean no sound; vibrate mode does not (the owner wants Dial's sounds there, 1.21.x). Haptics never depend on this.
 * Returns why a sound is suppressed, or null when it may play.
 */
object AudioPolicy {
    fun block(ringerMode: Int, interruptionFilter: Int, streamVolume: Int): String? = when {
        ringerMode == AudioManager.RINGER_MODE_SILENT -> "silent mode"
        interruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL -> "do not disturb"
        streamVolume <= 0 -> "volume 0"
        else -> null
    }

    /** What warm() loads for these switches: (brew pool, interface pool). Dial clicks add TICK and MARK at once. */
    fun toLoad(p: app.coffeecalc.domain.FeedbackPrefs): Pair<List<app.coffeecalc.domain.FeedbackEvent>, List<app.coffeecalc.domain.FeedbackEvent>> =
        (if (p.brewSounds) listOf(app.coffeecalc.domain.FeedbackEvent.STEP, app.coffeecalc.domain.FeedbackEvent.FINISH) else emptyList()) to
            (if (p.uiSounds) app.coffeecalc.domain.FeedbackEvent.entries.filter { !it.timer && (!it.dial || p.dialClicks) } else emptyList())

    /** Interface and brew samples both play as media sonification, so the media volume the user sets decides. */
    const val STREAM = AudioManager.STREAM_MUSIC
}
