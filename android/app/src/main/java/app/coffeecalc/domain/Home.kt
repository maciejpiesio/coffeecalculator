package app.coffeecalc.domain

import kotlinx.serialization.Serializable

// What the Brew home shows, in order, empty sections left out (UX-002; web home.ts, vectors home-sections.json).

/** How a brew was started: the input field (dose, water, beverage), its exact grams and the exact ratio in force. */
@Serializable
data class HomeStart(val mode: String, val value: Double, val ratio: Double, val kasuya: Kasuya? = null)

/** A journal entry as the home needs it: exact = has a brew snapshot, available = its recipe still exists, start = the snapshot's input and ratio. */
@Serializable
data class HomeEntry(val id: String, val recipeId: String, val brewedAt: Long, val beanId: String? = null, val rating: Int? = null, val exact: Boolean, val available: Boolean, val start: HomeStart? = null)

@Serializable
data class HomeBean(val id: String, val finished: Boolean? = null, val archived: Boolean? = null)

/** recent: the last started configuration's recipe id, only when available; recentStart: its input and exact ratio in force; favorites: available ids in stored order. */
@Serializable
data class HomeInput(val active: Boolean, val journal: Boolean, val entries: List<HomeEntry>, val recent: String?, val beans: List<HomeBean>, val favorites: List<String>, val personal: Boolean, val recentStart: HomeStart? = null)

/** kind: active, last (recipe, entry or null for Recent), best (entry, recipe, bean), favorites (ids), gear, catalog. */
@Serializable
data class HomeSection(val kind: String, val recipe: String? = null, val entry: String? = null, val bean: String? = null, val ids: List<String>? = null)

/** Recent's start: the stored input and value, and the stored ratio or, untouched (null), the recipe's exact one. */
fun recentStart(last: Last, recipe: Recipe) = HomeStart(last.mode, last.value, ratioInUse(recipe, "", false, last.ratio), last.kasuya)
/** An entry's start: its brew snapshot's input and exact ratio; none without a snapshot. */
fun entryStart(s: BrewSnapshot?) = s?.let { HomeStart(it.input.mode, it.input.value, it.ratio, it.kasuya) }

private fun near(a: Double, b: Double) = Math.abs(a - b) <= 1e-9
private fun sameStart(a: HomeStart?, b: HomeStart?) = a != null && b != null && a.mode == b.mode && near(a.value, b.value) && near(a.ratio, b.ratio) &&
    a.kasuya == b.kasuya // Kasuya 4:6 options change the pours and temperature: a different choice is a different start.

private val newestFirst = compareByDescending<HomeEntry> { it.brewedAt }.thenBy { it.id }

fun homeSections(i: HomeInput): List<HomeSection> {
    val out = mutableListOf<HomeSection>()
    if (i.active) out += HomeSection("active")
    val entries = if (i.journal) i.entries.sortedWith(newestFirst) else emptyList()
    // The newest entry repeats exactly when Recent is absent or is that same start (recipe, input, ratio); otherwise Recent is the newer brew.
    val newest = entries.firstOrNull()
    val last = when {
        newest != null && newest.exact && (i.recent == null || i.recent == newest.recipeId && sameStart(i.recentStart, newest.start)) -> HomeSection("last", recipe = newest.recipeId, entry = newest.id)
        i.recent != null -> HomeSection("last", recipe = i.recent)
        else -> null
    }
    if (last != null) out += last
    val open = i.beans.filter { it.finished != true && it.archived != true }.map { it.id }.toSet()
    val bean = entries.firstOrNull { it.beanId != null && it.beanId in open }?.beanId
    val best = if (bean == null) null else entries.filter { it.beanId == bean && it.rating != null && (it.exact || it.available) }
        .sortedWith(compareByDescending<HomeEntry> { it.rating }.then(newestFirst)).firstOrNull()
    if (best != null && best.id != last?.entry) out += HomeSection("best", recipe = best.recipeId, entry = best.id, bean = bean)
    if (i.favorites.isNotEmpty()) out += HomeSection("favorites", ids = i.favorites)
    out += HomeSection("gear")
    if (i.personal) out += HomeSection("catalog")
    return out
}

/** A method's recipe list: the favourites first, then the rest, each part in the list's own order (web favoritesFirst). */
fun <T> favoritesFirst(list: List<T>, favorites: Collection<String>, id: (T) -> String): List<T> {
    val fav = favorites.toSet()
    val (first, rest) = list.partition { id(it) in fav }
    return first + rest
}
