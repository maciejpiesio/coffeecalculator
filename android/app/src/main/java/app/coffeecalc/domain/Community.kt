package app.coffeecalc.domain

import kotlinx.serialization.json.JsonElement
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

/** Link to the "New community recipe" issue form, prefilled from a recipe (field ids from .github/ISSUE_TEMPLATE/recipe.yml). */
fun suggestUrl(r: Recipe): String {
    val q = buildList {
        add("template" to "recipe.yml"); add("title" to "Recipe: ${r.name.en}"); add("method" to r.method)
        add("name_pl" to r.name.pl); add("name_en" to r.name.en); add("dose" to n(r.dose)); add("water" to n(r.water))
        r.ice?.let { add("ice" to n(it)) }
        add("temp" to n(r.tempC)); add("grind" to "${r.grindUm[0]}-${r.grindUm[1]}"); add("time" to clock(r.timeSec))
        add("steps" to r.steps.joinToString("\n") { s -> "${clock(s.at)} | ${s.to?.let(::n) ?: ""} | ${s.text.pl} // ${s.text.en}" })
        add("author" to r.source.author); add("source" to r.source.url.ifEmpty { "own" })
    }
    return "$REPO_URL/issues/new?" + q.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20") }
}

/** Link to the "Report a community recipe" issue form for one recipe. */
fun reportUrl(r: Recipe): String {
    fun e(v: String) = URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")
    return "$REPO_URL/issues/new?template=report.yml&title=${e("Report: ${r.id}")}&recipe_id=${e(r.id)}"
}
