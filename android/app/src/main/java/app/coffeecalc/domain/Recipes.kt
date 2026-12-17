package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import java.util.UUID

fun Recipe.valid(methods: List<Method>): Boolean = id.isNotBlank() && methods.any { it.id == method } &&
    dose.isFinite() && dose > 0 && water.isFinite() && water > 0 && (ice == null || ice.isFinite() && ice >= 0) &&
    listOfNotNull(bypass, targetYield, minDose, maxDose, maxWater).all { it.isFinite() && it >= 0 } &&
    (targetYield == null || targetYield > 0 && targetYield <= water) &&
    (verification == null || verification in listOf("generic", "primary", "secondary", "adapted", "unverified")) &&
    steps.all { (it.tempC == null || it.tempC.isFinite()) && (it.valve == null || it.valve in listOf("open", "closed")) &&
        (it.durationSec == null || it.durationSec > 0) } &&
    tempC.isFinite() && grindUm.size == 2 && grindUm.all { it > 0 } && grindUm[0] <= grindUm[1] && timeSec > 0 && steps.isNotEmpty() &&
    steps.all { it.at in 0..timeSec && (it.to == null || it.to.isFinite() && it.to >= 0) } &&
    steps.zipWithNext().all { (a,b) -> a.at <= b.at } &&
    steps.mapNotNull { it.to }.let { it.lastOrNull() == water && it.zipWithNext().all { (a,b) -> a <= b } } &&
    // Source links open in a browser intent; only https (or none) is allowed.
    (source.url.isEmpty() || Regex("^https://\\S+$").matches(source.url))

@Serializable
data class RecipeFile(val version: Int, val recipes: List<Recipe>)

fun importRecipes(raw: String, existing: List<Recipe>, methods: List<Method>, catalog: List<Recipe> = emptyList()): List<Recipe> {
    val file = json.decodeFromString<RecipeFile>(raw)
    require(file.version == 1 && file.recipes.all { it.valid(methods) })
    val result = existing.toMutableList()
    for (r in file.recipes) {
        if (result.any { it.copy(id = r.id) == r }) continue
        // A catalog id would be shadowed by the built-in recipe on open, so it counts as a conflict too.
        result.add(if (result.any { it.id == r.id } || catalog.any { it.id == r.id }) r.copy(id = "mine-${UUID.randomUUID()}") else r)
    }
    return result
}
