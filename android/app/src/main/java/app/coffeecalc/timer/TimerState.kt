package app.coffeecalc.timer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Process-wide timer state shared by the service (notification) and the UI. Timestamp-based. */
object TimerState {
    var recipeId by mutableStateOf<String?>(null)
    var startedAt by mutableStateOf<Long?>(null)
    var total by mutableStateOf(0)

    var snapshot by mutableStateOf<app.coffeecalc.domain.Recipe?>(null)
    var saved by mutableStateOf(0)
    var completed by mutableStateOf(false)
    fun finish() {
        saved = elapsedSec().coerceAtMost(total)
        completed = saved >= total
        startedAt = null
    }
    fun elapsedSec(now: Long = System.currentTimeMillis()) = startedAt?.let { ((now - it) / 1000).toInt() }?.coerceIn(0, total) ?: saved
    fun runningFor(id: String) = startedAt != null && recipeId == id
}
