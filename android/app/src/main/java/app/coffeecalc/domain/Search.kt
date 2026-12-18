package app.coffeecalc.domain

import java.text.Normalizer

// Local recipe search. Mirrors web/src/lib/search.ts; vectors in shared/test-vectors/search-dial.json.

private val marks = Regex("\\p{M}+")
private val nonWord = Regex("[^\\p{L}\\p{N}]+")

/** Lower case, no diacritics (ł too), no spaces, hyphens or punctuation: "1-2-1" → "121", "Gagné" → "gagne". */
fun normalize(s: String): String =
    Normalizer.normalize(s.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(marks, "").replace(nonWord, "")

/** Every query word must match some field. Exact title first, then title prefix, then catalog order. */
fun search(query: String, recipes: List<Recipe>, methods: List<Method>): List<Recipe> {
    val words = query.split(Regex("\\s+")).map(::normalize).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val whole = normalize(query)
    return recipes.withIndex().mapNotNull { (i, r) ->
        val m = methods.firstOrNull { it.id == r.method }
        val fields = listOf(r.name.pl, r.name.en, r.source.author, r.method, m?.name?.pl ?: "", m?.name?.en ?: "").map(::normalize)
        if (!words.all { w -> fields.any { it.contains(w) } }) return@mapNotNull null
        val title = listOf(normalize(r.name.pl), normalize(r.name.en))
        val rank = if (whole in title) 0 else if (title.any { it.startsWith(whole) }) 1 else 2
        Triple(r, rank, methods.indexOfFirst { it.id == r.method } to i)
    }.sortedWith(compareBy({ it.second }, { it.third.first }, { it.third.second })).map { it.first }
}
