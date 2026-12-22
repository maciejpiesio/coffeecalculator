package app.coffeecalc.feedback

import android.app.NotificationManager
import android.media.AudioManager

/**
 * System limits on Dial's own sounds (interface and brew), without Android objects so it is unit tested. Dial's
 * interface sounds follow Dial's switches, not Android's touch sounds setting (that one is for system UI clicks):
 * the user asked for app sounds with system touch sounds off. Silent and vibrate mode, Do Not Disturb and a zero
 * volume on the stream the sample plays on still mean no sound; haptics never depend on this.
 * Returns why a sound is suppressed, or null when it may play.
 */
object AudioPolicy {
    fun block(ringerMode: Int, interruptionFilter: Int, streamVolume: Int): String? = when {
        ringerMode == AudioManager.RINGER_MODE_SILENT -> "silent mode"
        ringerMode == AudioManager.RINGER_MODE_VIBRATE -> "vibrate mode"
        interruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL -> "do not disturb"
        streamVolume <= 0 -> "volume 0"
        else -> null
    }

    /** What warm() loads for these switches: (brew pool, interface pool). Dial clicks add TICK and MARK at once. */
    fun toLoad(p: app.coffeecalc.domain.FeedbackPrefs): Pair<List<app.coffeecalc.domain.FeedbackEvent>, List<app.coffeecalc.domain.FeedbackEvent>> =
        (if (p.brewSounds) listOf(app.coffeecalc.domain.FeedbackEvent.STEP, app.coffeecalc.domain.FeedbackEvent.FINISH) else emptyList()) to
            (if (p.uiSounds) app.coffeecalc.domain.FeedbackEvent.entries.filter { !it.timer && (!it.dial || p.dialClicks) } else emptyList())

    /** Interface samples play as media sonification (the media volume the user sets); brew samples as notification events. */
    const val UI_STREAM = AudioManager.STREAM_MUSIC
    const val BREW_STREAM = AudioManager.STREAM_NOTIFICATION
}
