package app.coffeecalc.timer

import android.app.NotificationManager

/**
 * Channels of the brew notification. 1.7.2 and older posted the running brew on "timer" at IMPORTANCE_HIGH, so it
 * could pop up as a heads-up banner over the brew screen; an app cannot lower a created channel's importance.
 * - "timer_live", IMPORTANCE_LOW: while Dial is on screen. Never a banner, sound, vibration or light, on any device.
 * - "timer_bg", IMPORTANCE_DEFAULT without sound, vibration or light: Dial in the background or the screen locked.
 *   DEFAULT never peeks as a heads-up; unlike LOW it is shown on the lock screen and with its Pause action.
 * - "timer_paused", IMPORTANCE_LOW: a paused brew.
 * Live Updates (promoted ongoing, ProgressStyle) only exclude IMPORTANCE_MIN, so both running channels stay eligible.
 * Migration from "timer": blocked stays blocked on both new channels, the lock-screen visibility carries over, then the
 * old channel is deleted. A channel that exists is never recreated: the user's settings on it rule. Pure: unit tested.
 */
object TimerChannels {
    const val LIVE = "timer_live"
    const val BACKGROUND = "timer_bg"
    const val OLD = "timer"
    const val PAUSED = "timer_paused"
    /** NotificationManager.VISIBILITY_NO_OVERRIDE (hidden constant value). */
    const val NO_OVERRIDE = -1000

    data class Old(val importance: Int, val lockscreenVisibility: Int)
    data class New(val id: String, val importance: Int, val lockscreenVisibility: Int?)
    data class Plan(val create: List<New>, val deleteOld: Boolean)

    fun plan(old: Old?, existing: Set<String>): Plan {
        val blocked = old?.importance == NotificationManager.IMPORTANCE_NONE
        val lock = old?.lockscreenVisibility?.takeIf { it != NO_OVERRIDE }
        val all = listOf(
            New(LIVE, if (blocked) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_LOW, lock),
            New(BACKGROUND, if (blocked) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_DEFAULT, lock),
            New(PAUSED, NotificationManager.IMPORTANCE_LOW, null),
        )
        return Plan(all.filter { it.id !in existing }, deleteOld = old != null)
    }

    /** The running brew: low while Dial is on screen, default (silent) otherwise. */
    fun running(visible: Boolean) = if (visible) LIVE else BACKGROUND
}
