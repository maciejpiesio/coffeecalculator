package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

fun Recipe.valid(methods: List<Method>): Boolean = methods.any { it.id == method } && validShape()

/** Every recipe rule except catalog membership: a stored brew snapshot may name a method that is gone today. */
fun Recipe.validShape(): Boolean = id.isNotBlank() &&
    dose.isFinite() && dose > 0 && water.isFinite() && water > 0 && (ice == null || ice.isFinite() && ice >= 0) &&
    listOfNotNull(bypass, targetYield, minDose, maxDose, maxWater).all { it.isFinite() && it >= 0 } &&
    (targetYield == null || targetYield > 0 && targetYield <= water) &&
    (verification == null || verification in RECIPE_VERIFICATIONS) &&
    (scalingPolicy == null || scalingPolicy in listOf("fully-scalable", "range", "equipment-limited", "fixed-dose", "yield-based", "concentrate-dilution", "cold-brew", "experimental")) &&
    steps.all { (it.tempC == null || it.tempC.isFinite()) && (it.valve == null || it.valve in listOf("open", "closed")) &&
        (it.durationSec == null || it.durationSec > 0) } &&
    tempC.isFinite() && grindUm.size == 2 && grindUm.all { it > 0 } && grindUm[0] <= grindUm[1] && timeSec > 0 && steps.isNotEmpty() &&
    steps.all { it.at in 0..timeSec && (it.to == null || it.to.isFinite() && it.to >= 0) } &&
    steps.zipWithNext().all { (a,b) -> a.at <= b.at } &&
    steps.mapNotNull { it.to }.let { it.lastOrNull() == water && it.zipWithNext().all { (a,b) -> a <= b } } &&
    // Source links open in a browser intent; only https (or none) is allowed.
    (source.url.isEmpty() || Regex("^https://\\S+$").matches(source.url))

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
data class RecipeFile(val version: Int, val recipes: List<Recipe>, val journal: List<JournalEntry> = emptyList(), val beans: List<Bean> = emptyList(),
    /** Revision 5: the user's water profiles, archived included; absent when there are none. Built-ins are never exported. */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val water: List<WaterProfile>? = null,
    /** Revision 4: written whenever an exported bean has an image; never null in the file. */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val images: FileImages? = null,
    /** Revision 6: the user's grinders, archived included; absent when there are none. Catalog models are never exported. */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val grinders: List<GrinderInstance>? = null)

/** included false (the default export): no bytes, the beans keep their metadata. included true: the bytes in base64. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
data class FileImages(val included: Boolean,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val items: List<FileImage>? = null)

@Serializable
data class FileImage(val id: String, val type: String, val bytes: Long, val data: String)

/** The recipe-file version this client reads and writes (shared/schema/recipe-file.schema.json). */
const val FILE_VERSION = 1

/** A refused file. newer: written by a newer Dial ([version] says which), so update the app; invalid: damaged or not a recipe file. */
class FileError(val reason: String, val version: Int? = null) :
    IllegalArgumentException(if (reason == "newer") "Recipe file version $version is newer than $FILE_VERSION" else "Invalid recipe file")

/** Reads a recipe file: version 1 only; a newer version is refused by name before its recipes are read. Unknown fields are dropped. */
fun importRecipes(raw: String, existing: List<Recipe>, methods: List<Method>, catalog: List<Recipe> = emptyList()): List<Recipe> {
    val v = runCatching { json.parseToJsonElement(raw).jsonObject["version"]?.jsonPrimitive?.intOrNull }.getOrElse { throw FileError("invalid") }
    if (v != null && v > FILE_VERSION) throw FileError("newer", v)
    val file = runCatching { json.decodeFromString<RecipeFile>(JsonObject(json.parseToJsonElement(raw).jsonObject - "journal" - "beans" - "images" - "water" - "grinders").toString()) }.getOrElse { throw FileError("invalid") }
    if (file.version != FILE_VERSION || !file.recipes.all { it.valid(methods) }) throw FileError("invalid")
    val result = existing.toMutableList()
    for (r in file.recipes) {
        if (result.any { it.copy(id = r.id) == r }) continue
        // A catalog id would be shadowed by the built-in recipe on open, so it counts as a conflict too.
        result.add(if (result.any { it.id == r.id } || catalog.any { it.id == r.id }) r.copy(id = "mine-${UUID.randomUUID()}") else r)
    }
    return result
}

/**
 * One result for preview, save, start and Recent: the cup shown, whether it may be used, and the recipe to save or brew.
 * Valid only when the extract left after retention, rounded and before bypass and ice, is above 0 g, and the scaled copy passes the same
 * check it meets when read back, so an accepted configuration is never refused later. Mirrors planBrew in web/src/lib/recipes.ts.
 */
data class BrewPlan(val res: BrewResult, val ok: Boolean, val recipe: Recipe, val scalingContext: String? = null)

fun planBrew(base: Recipe, mode: Mode, value: Double, ratio: Double, absorption: Double, methods: List<Method>): BrewPlan =
    planWith(base, mode, value, ratio, retention(base, absorption)) { it.valid(methods) }

/** planBrew with an explicit retention ([ret]) and recipe check, for a snapshot's stored retention (never re-derived from rounded targetYield). */
fun planWith(base: Recipe, mode: Mode, value: Double, ratio: Double, ret: Double, check: (Recipe) -> Boolean): BrewPlan {
    val res = brewCup(base, mode, value, ratio, ret, ret)
    // The extract, rounded as the saved copy stores it, before bypass and ice: 0 g is no brew (V60 15 g at 1:2.01).
    val extract = Math.round(res.water - res.dose * ret)
    if (!validBrew(value, ratio, ret) || !(res.dose > 0 && res.water > 0 && extract > 0)) return BrewPlan(res, false, base)
    val recipe = scaleTo(base, res, ret)
    return BrewPlan(res, check(recipe), recipe, scalingContext(base, res.dose, res.water))
}

/** Called after recipe validation, before either store is changed. */
fun importJournal(raw: String, existing: List<JournalEntry>): JournalMerge {
    val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrElse { throw FileError("invalid") }
    val entries = root["journal"]?.takeUnless { it is JsonNull } ?: return JournalMerge(sortJournal(existing), 0, 0)
    if (entries !is JsonArray) throw FileError("invalid")
    return mergeJournal(existing, entries)
}

/** Called after recipe validation, before any store is changed. */
fun importBeans(raw: String, existing: List<Bean>, deleted: Set<String> = emptySet(), localImages: Set<String> = emptySet()): BeanMerge {
    val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrElse { throw FileError("invalid") }
    val beans = root["beans"]?.takeUnless { it is JsonNull } ?: return BeanMerge(existing, 0, 0)
    val images = root["images"]?.takeUnless { it is JsonNull }
    if (beans !is JsonArray || images != null && images !is JsonObject) throw FileError("invalid")
    // A deleted bean stays deleted: its row, ledger and image are not brought back.
    return mergeBeans(existing, beans.filterNot { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull in deleted }, images, localImages)
}

/** The export (BEAN-005): images are metadata only unless [withImages] gives their bytes by id. */
fun exportFile(recipes: List<Recipe>, journal: List<JournalEntry>, beans: List<Bean>, withImages: Map<String, ByteArray>? = null, water: List<WaterProfile> = emptyList(),
    grinders: List<GrinderInstance> = emptyList()): RecipeFile {
    val pictured = beans.mapNotNull { it.image }
    val images = if (pictured.isEmpty()) null else if (withImages == null) FileImages(false) else FileImages(true,
        pictured.mapNotNull { i -> withImages[i.id]?.let { FileImage(i.id, i.type, it.size.toLong(), java.util.Base64.getEncoder().encodeToString(it)) } })
    return RecipeFile(FILE_VERSION, recipes, sortJournal(journal), beans, water.ifEmpty { null }, images, grinders.ifEmpty { null })
}

/** What "include images" adds to the file, from the metadata only. */
fun imagesExportSize(beans: List<Bean>) = beans.mapNotNull { it.image }.sumOf { base64Length(it.bytes) }
