package app.coffeecalc.wear

/** One phone's newest frame. [seq] is the phone's persisted revision (wall-clock ms from phones up to 1.20; 0 = none). */
data class Produced(val seq: Long, val frame: Frame)

/**
 * The newest frame per producer (phone node); the watch shows the selected phone's. Cached loads and Data Layer callbacks
 * both go through [put], so a load finishing after a newer callback, a re-delivered item or another phone never wins.
 */
data class Mirror(val byNode: Map<String, Produced> = emptyMap(), val selected: String? = null) {
    /** Null when [seq] is not newer than what [node] already gave. A frame without a revision (seq 0) is always taken. */
    fun put(node: String, seq: Long, f: Frame): Mirror? {
        val cur = byNode[node]
        if (cur != null && seq > 0 && seq <= cur.seq) return null
        return copy(byNode = byNode + (node to Produced(seq, f)))
    }
    /** The phone deleted its item (or the node's data was removed): nothing is known from it any more. */
    fun delete(node: String) = copy(byNode = byNode - node)
    fun select(node: String?) = copy(selected = node)
    /** The selected phone; before a node list is known (or when the selected phone gave nothing), the only producer. */
    val shownNode: String? get() = selected?.takeIf { it in byNode } ?: if (selected == null) byNode.keys.singleOrNull() else null
    val shown: Produced? get() = shownNode?.let { byNode[it] }
}
