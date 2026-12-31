package app.coffeecalc.wear

enum class NotifyAction { NONE, REQUEST, SETTINGS }

/**
 * What the watch offers for notifications: nothing while they work, the system prompt while it can still show (never asked, or
 * a rationale is due), else the app's notification settings (denied twice, or the app/channel was turned off there).
 */
fun notifyAction(usable: Boolean, granted: Boolean, asked: Boolean, rationale: Boolean) = when {
    usable -> NotifyAction.NONE
    !granted && (!asked || rationale) -> NotifyAction.REQUEST
    else -> NotifyAction.SETTINGS
}
