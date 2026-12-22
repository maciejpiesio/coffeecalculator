package app.coffeecalc.domain

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Catalog descriptions (shared/data/recipe-descriptions.json, id → {pl, en}), read once. Metadata of the official
 * catalog only: never part of Recipe, exports, Last, the session, the watch or Community; own and community recipes
 * have none. A missing or damaged file gives no descriptions and never blocks the calculator.
 */
class Descriptions(raw: String?, catalogIds: Set<String>) {
    private val map: Map<String, Pair<String, String>> = runCatching {
        json.parseToJsonElement(raw!!).jsonObject.mapNotNull { (id, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            fun t(k: String) = o[k]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (id in catalogIds) id to (t("pl") to t("en")) else null
        }.toMap()
    }.getOrDefault(emptyMap())

    /** The app language, else English, else null (no section at all). */
    fun of(id: String, lang: String): String? = map[id]?.let { (pl, en) -> (if (lang == "pl") pl else en).ifEmpty { en }.ifEmpty { null } }
    val size get() = map.size
}
