package app.coffeecalc.domain

import kotlinx.serialization.Serializable

// Versioned Swiss Precision state (prefs "swiss.v1"), same fields as the web's cc.swiss.v1.

@Serializable
data class Kasuya(val balance: Int, val strength: Int, val roast: Int) {
    fun valid() = balance in setOf(50, 60, 70) && strength in 2..4 && roast in setOf(83, 88, 93)
}

/** Last started configuration. value: canonical grams of the controlled field; ratio null = the recipe's own exact ratio. */
@Serializable
data class Last(val recipeId: String, val mode: String, val value: Double, val ratio: Double? = null, val kasuya: Kasuya? = null) {
    fun valid() = recipeId.isNotEmpty() && mode in setOf("dose", "water", "beverage") && value.isFinite() && value > 0 &&
        (ratio == null || ratio.isFinite() && ratio > 0) && (kasuya == null || kasuya.valid())
    val brewMode get() = Mode.valueOf(mode.uppercase())
}

@Serializable
data class SwissPrefs(val v: Int = 1, val favorites: List<String> = emptyList(), val last: Last? = null) {
    fun valid() = v == 1 && (last == null || last.valid())
}

/** A session snapshot with the boot it was written in: elapsedRealtime is only meaningful within one boot. */
@Serializable
data class StoredSession(val session: Session, val boot: Int)

/** Restores a stored session. Same boot and a sane clock: as it was. Otherwise paused at the stored brewing time, flagged for the user. */
fun restoreSession(stored: StoredSession, boot: Int, now: Long): Pair<Session, Boolean> {
    val s = stored.session
    val trusted = stored.boot == boot && (s.anchor == null || s.anchor <= now)
    if (trusted) return s to false
    // After a reboot (or a clock that went back) never resume on our own: pause and ask.
    return (if (s.status == Status.RUNNING) s.copy(status = Status.PAUSED, anchor = null) else s) to (s.status != Status.DONE)
}
