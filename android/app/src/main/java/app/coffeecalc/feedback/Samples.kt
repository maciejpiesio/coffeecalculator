package app.coffeecalc.feedback

import app.coffeecalc.domain.FeedbackEvent

/**
 * Sample bookkeeping for one SoundPool, without Android types so it runs in unit tests. Every pool call is isolated:
 * a pool that cannot be created, a load that returns id 0, a load callback with an error status and a failing play
 * leave a failed sample that is retried with a bounded backoff on a later warm or preview (an explicit preview at
 * once). A callback for an id that is no longer tracked is ignored. Nothing is queued: a sample not ready is skipped.
 * The pool lives as long as the process; it is never released on a screen change.
 */
class Samples(private val create: () -> Port, private val now: () -> Long) {
    interface Port {
        /** The pool's sample id, or 0 when it refused the load. */
        fun load(e: FeedbackEvent): Int
        /** False when the pool refused to play. */
        fun play(id: Int): Boolean
        fun onLoaded(cb: (id: Int, ok: Boolean) -> Unit)
        /** Frees a sample that is dropped, so a reload never leaves the old copy in native memory. */
        fun unload(id: Int)
    }

    private var port: Port? = null
    private var portFailedAt = 0L
    private var portTries = 0
    private val ids = mutableMapOf<FeedbackEvent, Int>()
    private val ready = mutableSetOf<Int>()
    private val failed = mutableMapOf<FeedbackEvent, Pair<Long, Int>>() // at, tries in a row
    private var waiting: Pair<Int, () -> Boolean>? = null

    @Synchronized private fun port(force: Boolean): Port? {
        port?.let { return it }
        if (!force && portTries > 0 && now() - portFailedAt < backoff(portTries)) return null
        return runCatching { create().also { p -> p.onLoaded(::loaded); port = p; portTries = 0 } }
            .getOrElse { portFailedAt = now(); portTries++; null }
    }

    /** Starts loading the samples that are missing; force: ignore the backoff (an explicit preview). */
    @Synchronized fun load(events: List<FeedbackEvent>, force: Boolean = false) {
        val p = port(force) ?: return
        for (e in events) {
            if (e in ids) continue
            val f = failed[e]
            if (f != null && !force && now() - f.first < backoff(f.second)) continue
            val id = runCatching { p.load(e) }.getOrDefault(0)
            if (id > 0) ids[e] = id else fail(e)
        }
    }

    @Synchronized private fun loaded(id: Int, ok: Boolean) {
        val e = ids.entries.firstOrNull { it.value == id }?.key ?: return // late callback for a dropped id
        val w = waiting?.takeIf { it.first == id }
        if (w != null) waiting = null
        if (!ok) { ids.remove(e); runCatching { port?.unload(id) }; fail(e); return }
        ready += id
        failed.remove(e)
        if (w != null && w.second()) runCatching { port?.play(id) }
    }

    private fun fail(e: FeedbackEvent) { failed[e] = now() to ((failed[e]?.second ?: 0) + 1) }

    /**
     * Plays a loaded sample at once; false when it is not ready or the pool refused. A refused play drops the sample
     * (it is never left "ready" but unusable) and a missing one is requested again, within the backoff; nothing waits.
     */
    @Synchronized fun play(e: FeedbackEvent): Boolean {
        val id = ids[e]?.takeIf { it in ready } ?: run { if (e !in ids) load(listOf(e)); return false }
        if (runCatching { port?.play(id) == true }.getOrDefault(false)) return true
        ids.remove(e); ready.remove(id); runCatching { port?.unload(id) }; fail(e)
        return false
    }

    /** Preview only: an explicit test may wait for its own sample; another sample failing does not matter. */
    @Synchronized fun playWhenLoaded(e: FeedbackEvent, allowed: () -> Boolean) {
        load(listOf(e), force = true)
        val id = ids[e] ?: return
        if (id in ready) { if (allowed()) runCatching { port?.play(id) } } else waiting = id to allowed
    }

    fun state(e: FeedbackEvent): String = synchronized(this) {
        when { ids[e]?.let { it in ready } == true -> "ready"; e in ids -> "loading"; e in failed -> "failed"; else -> "none" }
    }

    companion object {
        /** Wait after the n-th failure in a row: 1, 2, 4 … s, at most 30 s (the same bounds as the PWA). */
        fun backoff(tries: Int): Long = minOf(30_000L, 1000L shl (tries - 1).coerceIn(0, 5))
    }
}
