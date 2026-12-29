package app.coffeecalc.domain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

const val REPO_URL = "https://github.com/maciejpiesio/coffeecalculator"
const val WEB_URL = "https://maciejpiesio.github.io/coffeecalculator/"
/** The reviewed community list on main. Fetched only when the user turns community recipes on. */
const val COMMUNITY_URL = "https://raw.githubusercontent.com/maciejpiesio/coffeecalculator/main/shared/community/recipes.json"

/** Same rules as web/src/lib/community.ts: drop invalid, duplicate or catalog-shadowing entries; never trust `verified`. */
fun parseCommunity(raw: String, catalog: List<Recipe>, methods: List<Method>): List<Recipe> {
    val file = json.parseToJsonElement(raw).jsonObject
    require(file["version"]?.jsonPrimitive?.int == 1)
    val seen = catalog.map { it.id }.toMutableSet()
    return file.getValue("recipes").jsonArray.mapNotNull { e: JsonElement ->
        runCatching { json.decodeFromJsonElement(Recipe.serializer(), e) }.getOrNull()
            ?.takeIf { it.id.startsWith("community-") && it.valid(methods) && seen.add(it.id) }
            ?.copy(verified = false)
    }
}

// Exact clock for the form ("m:ss", or "h:mm:ss" past an hour); fmtTime rounds hours for display.
private fun clock(sec: Int) = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec % 3600 / 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)
private fun n(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()

/** Longest prefilled link handed out; past it the recipe data is copied for pasting instead of cut. Same as web. */
const val LINK_BUDGET = 8000

internal fun JsonElement.withoutNulls(): JsonElement = when (this) {
    is JsonObject -> JsonObject(filterValues { it !is JsonNull }.mapValues { it.value.withoutNulls() })
    is JsonArray -> JsonArray(map { it.withoutNulls() })
    else -> this
}

/** "Recipe data (JSON)": the whole recipe except id and trust (the issue sets the id; a submission never verifies itself). */
fun recipePayload(r: Recipe): String {
    val all = json.encodeToJsonElement(Recipe.serializer(), r).withoutNulls().jsonObject
    val recipe = JsonObject(all.filterKeys { it !in setOf("id", "verified", "verification", "scalingPolicy", "submittedBy") })
    return JsonObject(mapOf("v" to JsonPrimitive(1), "recipe" to recipe)).toString()
}

data class SuggestLink(val url: String, val payload: String, val complete: Boolean, val omitted: List<String> = emptyList())

/** Fields that may be left out of a link that is too long: the user pastes the data and the bot reads them from it. */
private val OPTIONAL = listOf("steps", "source", "author", "name_pl", "name_en")

/**
 * Link to the "New community recipe" issue form (field ids from .github/ISSUE_TEMPLATE/recipe.yml), with the full recipe
 * data when it fits LINK_BUDGET. complete = false: the link has no recipe data and payload must be pasted; then the
 * longest optional fields are left out (omitted) until the link fits. Mirrors suggestLink in web/src/lib/community.ts.
 */
fun suggestLink(r: Recipe): SuggestLink {
    val payload = recipePayload(r)
    val fields = formFields(r)
    val full = formUrl(fields + ("recipe_json" to payload))
    if (full.length <= LINK_BUDGET) return SuggestLink(full, payload, true)
    val omitted = mutableListOf<String>()
    var kept = fields
    var url = formUrl(kept)
    while (url.length > LINK_BUDGET && kept.any { it.first in OPTIONAL }) {
        // Longest first; on a tie the earlier one, as reduce does on the web.
        val longest = kept.filter { it.first in OPTIONAL }.reduce { a, b -> if (enc(b.second).length > enc(a.second).length) b else a }
        omitted += longest.first
        kept = kept.filter { it.first != longest.first }
        url = formUrl(kept)
    }
    return SuggestLink(url, payload, false, omitted)
}
fun suggestUrl(r: Recipe) = suggestLink(r).url

// Spaces as %20, the same as the web, so both clients measure the same length.
private fun enc(v: String) = URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")
private fun formUrl(q: List<Pair<String, String>>) = "$REPO_URL/issues/new?" + q.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
// JavaScript's \s, so a step line is the same text on both sides (Kotlin's \s misses no-break and other Unicode spaces).
private val WS = Regex("[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")
private fun squash(s: String) = s.replace(WS, " ").trim(' ')

private fun formFields(r: Recipe): List<Pair<String, String>> = buildList {
    // The issue title only; capped so a long name never decides the length.
    val title = r.name.en.codePoints().limit(100).toArray().let { String(it, 0, it.size) }
    add("template" to "recipe.yml"); add("title" to "Recipe: $title"); add("method" to r.method)
    add("name_pl" to r.name.pl); add("name_en" to r.name.en); add("dose" to n(r.dose)); add("water" to n(r.water))
    r.ice?.let { add("ice" to n(it)) }
    add("temp" to n(r.tempC)); add("grind" to "${r.grindUm[0]}-${r.grindUm[1]}"); add("time" to clock(r.timeSec))
    add("steps" to r.steps.joinToString("\n") { s -> "${clock(s.at)} | ${s.to?.let(::n) ?: ""} | ${squash(s.text.pl)} // ${squash(s.text.en)}" })
    add("author" to r.source.author); add("source" to r.source.url.ifEmpty { "own" })
}

/** Link to the "Report a community recipe" issue form for one recipe. */
fun reportUrl(r: Recipe): String {
    fun e(v: String) = URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")
    return "$REPO_URL/issues/new?template=report.yml&title=${e("Report: ${r.id}")}&recipe_id=${e(r.id)}"
}
