package app.coffeecalc.wear

enum class Buzz { NONE, STEP, FINISH }

private const val DONE = Int.MAX_VALUE

/**
 * Which buzz a frame gives after the stored key [last], and the key to store. A 1.7.1+ phone sends the session UUID
 * and the boundary index: within one session only a later boundary (or the end) buzzes, so a repeated or re-delivered
 * frame, pause, resume, a language change, a reconnect or a restart stay quiet, and an older frame after a later one
 * is not a new boundary. An older phone sends neither: its title/step key is kept as before.
 * The planned end (the first overtime frame) and a finish give FINISH, each once; a quiet frame (restored history, the silent
 * 30-minute cap) moves the key without a buzz.
 */
fun decideBuzz(f: Frame, last: String): Pair<String, Buzz> {
    if (f.session.isEmpty()) {
        val key = when { f.active -> "s:${f.title}|${f.step}"; f.status == "done" -> "d:${f.title}"; else -> "" }
        if (key.isEmpty() || key == last) return key to Buzz.NONE
        return key to if (f.status == "done") Buzz.FINISH else Buzz.STEP
    }
    val b = when { f.status == "done" -> DONE; f.active && f.boundary >= 0 -> f.boundary; else -> return last to Buzz.NONE }
    val sep = last.lastIndexOf('|')
    val lastSession = if (sep > 0 && last.startsWith("u:")) last.substring(2, sep) else ""
    val lastBoundary = if (lastSession.isNotEmpty()) last.substring(sep + 1).toIntOrNull() ?: -1 else -1
    if (lastSession == f.session && b <= lastBoundary) return last to Buzz.NONE
    return "u:${f.session}|$b" to when { f.quiet -> Buzz.NONE; b == DONE || f.over -> Buzz.FINISH; else -> Buzz.STEP }
}
