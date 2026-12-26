package app.coffeecalc.domain

import kotlinx.serialization.Serializable

// What the Brew home shows, in order, empty sections left out (UX-002; web home.ts, vectors home-sections.json).

/** A journal entry as the home needs it: exact = has a brew snapshot, available = its recipe still exists. */
@Serializable
data class HomeEntry(val id: String, val recipeId: String, val brewedAt: Long, val beanId: String? = null, val rating: Int? = null, val exact: Boolean, val available: Boolean)

@Serializable
data class HomeBean(val id: String, val finished: Boolean? = null)

/** recent: the last started configuration's recipe id, only when available; favorites: available ids in stored order. */
@Serializable
data class HomeInput(val active: Boolean, val journal: Boolean, val entries: List<HomeEntry>, val recent: String?, val beans: List<HomeBean>, val favorites: List<String>, val personal: Boolean)

/** kind: active, last (recipe, entry or null for Recent), best (entry, recipe, bean), favorites (ids), gear, catalog. */
@Serializable
data class HomeSection(val kind: String, val recipe: String? = null, val entry: String? = null, val bean: String? = null, val ids: List<String>? = null)

private val newestFirst = compareByDescending<HomeEntry> { it.brewedAt }.thenBy { it.id }

fun homeSections(i: HomeInput): List<HomeSection> {
    val out = mutableListOf<HomeSection>()
    if (i.active) out += HomeSection("active")
    val entries = if (i.journal) i.entries.sortedWith(newestFirst) else emptyList()
    // The newest entry repeats exactly when Recent is absent or names the same recipe; otherwise Recent is the newer brew.
    val newest = entries.firstOrNull()
    val last = when {
        newest != null && newest.exact && (i.recent == null || i.recent == newest.recipeId) -> HomeSection("last", recipe = newest.recipeId, entry = newest.id)
        i.recent != null -> HomeSection("last", recipe = i.recent)
        else -> null
    }
    if (last != null) out += last
    val open = i.beans.filter { it.finished != true }.map { it.id }.toSet()
    val bean = entries.firstOrNull { it.beanId != null && it.beanId in open }?.beanId
    val best = if (bean == null) null else entries.filter { it.beanId == bean && it.rating != null && (it.exact || it.available) }
        .sortedWith(compareByDescending<HomeEntry> { it.rating }.then(newestFirst)).firstOrNull()
    if (best != null && best.id != last?.entry) out += HomeSection("best", recipe = best.recipeId, entry = best.id, bean = bean)
    if (i.favorites.isNotEmpty()) out += HomeSection("favorites", ids = i.favorites)
    out += HomeSection("gear")
    if (i.personal) out += HomeSection("catalog")
    return out
}
