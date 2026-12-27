package app.coffeecalc.domain

// My gear order. Mirrors web/src/lib/gear.ts; vectors in shared/test-vectors/gear-order.json.

/** Stored ids first (unknown and repeated ids dropped), then methods not in it, in catalog order. null = catalog order. */
fun orderGear(methods: List<Method>, order: List<String>?): List<Method> {
    if (order == null) return methods
    val first = order.distinct().mapNotNull { id -> methods.firstOrNull { it.id == id } }
    return first + methods.filter { it !in first }
}

/** Moves one id by ±1; the ends and unknown ids leave the list as it is. */
fun moveGear(ids: List<String>, id: String, by: Int): List<String> {
    val i = ids.indexOf(id)
    val j = i + by
    if (i < 0 || j < 0 || j >= ids.size) return ids
    return ids.toMutableList().also { it[i] = ids[j]; it[j] = ids[i] }
}

/** Known catalog ids in catalog order, then known non-archived instance ids in instance order; none left keeps the catalog default. */
fun ownedGrinders(grinders: List<Grinder>, ids: List<String>, instances: List<GrinderInstance> = emptyList()): List<String> =
    (grinders.filter { it.id in ids }.map { it.id } + instances.filter { it.archived != true && it.id in ids }.map { it.id }).ifEmpty { listOf("c40") }

fun pickGrinder(grinders: List<Grinder>, owned: List<String>, default: String?, last: String?, instances: List<GrinderInstance> = emptyList()): String {
    val ids = ownedGrinders(grinders, owned, instances)
    return default?.takeIf { it in ids } ?: last?.takeIf { it in ids } ?: ids.first()
}
