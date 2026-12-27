package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Base64
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.Inflater

// Sharing (1.18.0, SHARE-001..005): share links, import, brew cards and the Brew Passport text.
// Spec docs/superpowers/specs/2026-12-29-sharing.md; vectors shared/test-vectors/share-*.json. Mirrors web/src/lib/share.ts.

const val SHARE_BASE = "https://coffee.piesio.cloud/s"
const val SHARE_ENVELOPE = 1
const val SHARE_DOCUMENT = 1
/** Longest whole URL a writer hands out; past it no link is made (never a cut one). */
const val SHARE_LINK_BUDGET = 4000
/** Longest fragment a reader looks at; a longer one is refused before decoding. */
const val MAX_FRAGMENT = 16384
/** Most bytes a reader inflates; it stops at the limit, so a small link cannot inflate to megabytes. */
const val MAX_JSON = 65536
const val MAX_NAME = 200
const val MAX_TEXT = 500
const val MAX_STEPS = 64

/** One list of field ids, the same on both platforms (share-card.json fields); every one on by default except note. */
val SHARE_FIELDS = listOf("coffee", "roaster", "method", "recipe", "dose", "water", "ratio", "temp", "grinder", "setting", "time",
    "waterProfile", "taste", "rating", "note", "branding")
val SHARE_DEFAULT_OFF = setOf("note")
val SHARE_DEFAULT_FIELDS = SHARE_FIELDS.toSet() - SHARE_DEFAULT_OFF
/** These also decide which parts a link carries; the rest only change the card and the text. */
val PRIVACY_FIELDS = setOf("coffee", "roaster", "grinder", "setting", "waterProfile", "taste", "rating", "note")

/** The kept choice (pref share.fields): unknown ids dropped; missing means the default. Note is off whenever the sheet opens. */
fun shareFieldsOnOpen(saved: Set<String>?): Set<String> = (saved?.filterTo(mutableSetOf()) { it in SHARE_FIELDS } ?: SHARE_DEFAULT_FIELDS) - "note"

/** A recipe without id, verified, verification and submittedBy: the community recipePayload shape (share.schema.json $defs/recipe). */
@Serializable
data class ShareRecipe(
    val method: String, val name: Txt, val dose: Double, val water: Double,
    val ice: Double? = null, val bypass: Double? = null, val targetYield: Double? = null, val inverted: Boolean? = null,
    val minDose: Double? = null, val maxDose: Double? = null, val maxWater: Double? = null,
    val tempC: Double, val grindUm: List<Int>, val timeSec: Int, val steps: List<Step>, val source: Source,
) {
    /** An own copy, or a placeholder for the recipe checks: never verified, no verification, no submitter. */
    fun toRecipe(id: String) = Recipe(id, method, false, name, dose, water, ice, tempC, grindUm, timeSec, steps, source,
        bypass = bypass, targetYield = targetYield, minDose = minDose, maxDose = maxDose, maxWater = maxWater, inverted = inverted)
}

/** Content without trust and identity: what content equality compares. */
fun Recipe.share() = ShareRecipe(method, name, dose, water, ice, bypass, targetYield, inverted, minDose, maxDose, maxWater, tempC, grindUm, timeSec, steps, source)

@Serializable data class ShareRef(val id: String, val edited: Boolean? = null)
@Serializable data class ShareCoffee(val name: String? = null, val roaster: String? = null)
@Serializable data class ShareGrinder(val model: String? = null, val name: String? = null, val setting: String? = null)
@Serializable data class ShareWater(val builtin: String? = null, val name: String, val gh: Double, val kh: Double, val note: String? = null)
@Serializable data class ShareResult(val rating: Int? = null, val taste: List<String>? = null, val note: String? = null)

@Serializable data class RoasterInfo(val name: String, val url: String? = null)
@Serializable data class RoasterCoffee(val name: String, val origin: String? = null, val process: String? = null, val flavorNotes: List<String>? = null)

/** A roaster's published recipe (roaster-recipe.schema.json, SHARE-004). */
@Serializable
data class RoasterRecipe(
    val format: String, val version: Int, val id: String, val revision: Int, val updatedOn: String? = null,
    val roaster: RoasterInfo, val coffee: RoasterCoffee, val recipe: ShareRecipe,
    val grinders: List<ShareGrinder>? = null, val water: ShareWater? = null, val sourceUrl: String? = null,
) {
    /** "Also add the coffee to My coffees": a new bean with no stock. */
    fun bean(id: String) = Bean(id, coffee.name, roaster = roaster.name, origin = coffee.origin, process = coffee.process, flavorNotes = coffee.flavorNotes)
}

/** The JSON inside a share link (share.schema.json). */
@Serializable
data class ShareDoc(
    val v: Int = SHARE_DOCUMENT, val kind: String,
    val ref: ShareRef? = null, val recipe: ShareRecipe? = null, val snapshot: BrewSnapshot? = null, val roaster: RoasterRecipe? = null,
    val coffee: ShareCoffee? = null, val grinder: ShareGrinder? = null, val water: ShareWater? = null, val result: ShareResult? = null,
) {
    /** The recipe the document plans: the recipe part, the snapshot's recipe or the roaster's. */
    val content: ShareRecipe get() = when (kind) {
        "brew" -> snapshot!!.recipe.share()
        "roaster" -> roaster!!.recipe
        else -> recipe!!
    }
}

val SHARE_KINDS = listOf("recipe", "brew", "roaster")
private val PARTS = mapOf("recipe" to setOf("ref", "recipe"), "brew" to setOf("ref", "snapshot", "coffee", "grinder", "water", "result"), "roaster" to setOf("roaster"))

// ---------- Writing ----------

data class ShareLink(val url: String, val fits: Boolean)

private fun JsonElement.compact() = withoutNulls().toString()

/** The link of [doc]: codec z (raw DEFLATE, java.util.zip), base64url without padding. fits = within SHARE_LINK_BUDGET. */
fun shareLink(doc: ShareDoc): ShareLink {
    val bytes = json.encodeToJsonElement(ShareDoc.serializer(), doc).compact().toByteArray(Charsets.UTF_8)
    val d = Deflater(9, true)
    val out = ByteArrayOutputStream()
    try {
        d.setInput(bytes); d.finish()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
    } finally { d.end() }
    val url = "$SHARE_BASE#${SHARE_ENVELOPE}z." + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    return ShareLink(url, url.length <= SHARE_LINK_BUDGET)
}

/** Kind recipe (recipe screen untouched, My recipes): a catalog recipe carries ref {id, edited false}; an own one carries none. */
fun recipeDoc(r: Recipe, catalogId: String?) = ShareDoc(kind = "recipe", ref = catalogId?.let { ShareRef(it, false) }, recipe = r.share())

/** The parts a brew may carry; each enters the document only when its field is picked. */
data class ShareParts(
    val coffee: String? = null, val roaster: String? = null, val grinderModel: String? = null, val grinderName: String? = null,
    val setting: String? = null, val water: ShareWater? = null, val rating: Int? = null, val taste: List<String>? = null, val note: String? = null,
)

fun WaterSnapshot.share() = ShareWater(if (builtin) profileId else null, name, result.gh, result.kh)

/**
 * Kind brew: the snapshot with bean and grinder null, recipe id = the catalog id or "shared", never verified; then only the picked parts.
 * Dates, ids, actual time, prices, stock, images, instances and calibration never enter it (spec 3.1).
 */
fun brewDoc(s: BrewSnapshot, catalogId: String?, parts: ShareParts, fields: Set<String>): ShareDoc {
    fun String?.picked(f: String) = this?.takeIf { f in fields && it.isNotBlank() }
    val coffee = ShareCoffee(parts.coffee.picked("coffee"), parts.roaster.picked("roaster")).takeIf { it.name != null || it.roaster != null }
    val grinder = ShareGrinder(parts.grinderModel.picked("grinder"), parts.grinderName.picked("grinder"), parts.setting.picked("setting"))
        .takeIf { it.model != null || it.name != null || it.setting != null }
    val result = ShareResult(parts.rating?.takeIf { "rating" in fields }, parts.taste?.takeIf { "taste" in fields && it.isNotEmpty() }, parts.note.picked("note"))
        .takeIf { it.rating != null || it.taste != null || it.note != null }
    return ShareDoc(kind = "brew", ref = catalogId?.let { ShareRef(it) },
        snapshot = s.copy(bean = null, grinder = null, recipe = s.recipe.copy(id = catalogId ?: "shared", verified = false, verification = null, submittedBy = null)),
        coffee = coffee, grinder = grinder, water = parts.water?.takeIf { "waterProfile" in fields }, result = result)
}

/** The parts of a journal entry: its coffee and that bean's roaster, grinder name and setting, water, rating, taste, note. */
fun JournalEntry.shareParts(grinders: List<Grinder>, beanRoaster: String?) = ShareParts(
    bean, beanRoaster, grinderId?.takeIf { id -> grinders.any { it.id == id } }, grinderName, grind, waterSnapshot?.share(), rating, taste, note)

/**
 * The card of a journal entry without a brew record: never a link (nothing is fabricated), only its own summary values.
 * Missing temperature or time are left out of the card.
 */
fun legacyCardDoc(e: JournalEntry, method: Method?, parts: ShareParts, fields: Set<String>): ShareDoc {
    val r = Recipe("shared", e.method, false, e.recipeName, e.dose, e.water, null, e.tempC ?: Double.NaN,
        e.grindUm?.map { Math.round(it).toInt() } ?: listOf(1, 1), e.timeSec ?: 0, emptyList(), Source(""))
    val s = BrewSnapshot(1, ENGINE, r, e.ratio, SnapInput("dose", e.dose), SnapMethod(e.method, method?.absorption ?: 0.0, method?.yieldBased ?: false),
        Math.round(e.cup ?: 0.0).toInt(), 0.0)
    return brewDoc(s, null, parts, fields)
}

/** "This recipe is too long for a link": the recipe file of the existing export, with the recipe only. */
fun shareFileJson(doc: ShareDoc): String = json.encodeToString(RecipeFile.serializer(), exportFile(listOf(doc.content.toRecipe("mine-${UUID.randomUUID()}")), emptyList(), emptyList()))

// ---------- Reading (SHARE-005) ----------

/** outcome: ok, empty, too-large, invalid, newer, unsupported. reason is for the developer log only; json is the normalised document. */
data class ShareRead(val outcome: String, val reason: String? = null, val version: Int? = null, val doc: ShareDoc? = null, val json: JsonObject? = null)

private fun refuse(outcome: String, reason: String? = null, version: Int? = null) = ShareRead(outcome, reason, version)
private val ENVELOPE = Regex("^(\\d+)([a-z])\\.(.+)$")
private val B64URL = Regex("^[A-Za-z0-9_-]*$")
private val HTTPS = Regex("^https://\\S+$")
private fun big(s: String) = s.toBigInteger().min(Int.MAX_VALUE.toBigInteger()).toInt()

/** Reads a share link: the checks run in the spec order (4) and the first failure decides. Nothing is stored or changed. */
fun readShare(url: String, methods: List<Method>): ShareRead {
    val frag = url.substringAfter('#', "")
    if (frag.isEmpty()) return refuse("empty")
    if (frag.length > MAX_FRAGMENT) return refuse("too-large")
    val m = ENVELOPE.matchEntire(frag) ?: return refuse("invalid", "envelope")
    val (envelope, codec, data) = m.destructured
    val env = big(envelope)
    if (env == 0) return refuse("invalid", "envelope")
    if (env > SHARE_ENVELOPE) return refuse("newer", version = env)
    if (codec != "z" && codec != "j") return refuse("unsupported", "codec")
    if (!B64URL.matches(data) || data.length % 4 == 1) return refuse("invalid", "base64")
    val raw = runCatching { Base64.getUrlDecoder().decode(data) }.getOrElse { return refuse("invalid", "base64") }
    val bytes = if (codec == "z") inflate(raw) ?: return refuse("invalid", "deflate") else raw
    if (bytes.size > MAX_JSON) return refuse("too-large")
    val text = runCatching {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    }.getOrElse { return refuse("invalid", "utf8") }
    return readText(text, methods)
}

/** Raw DEFLATE, stopped past MAX_JSON (the result is then longer than the limit); null when it is not a complete stream. */
private fun inflate(input: ByteArray): ByteArray? {
    val inf = Inflater(true)
    return try {
        inf.setInput(input)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) return null
            out.write(buf, 0, n)
            if (out.size() > MAX_JSON) break
        }
        out.toByteArray()
    } catch (_: java.util.zip.DataFormatException) { null } finally { inf.end() }
}

/** From JSON text on (rules 9 to 20); also reads an imported roaster file wrapped as kind roaster. */
fun readText(text: String, methods: List<Method>): ShareRead {
    val obj = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return refuse("invalid", "json")
    return readDocument(obj, methods)
}

private fun number(e: JsonElement?) = (e as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

private fun readDocument(obj: JsonObject, methods: List<Method>): ShareRead {
    val v = number(obj["v"])
    if (v != null && v > SHARE_DOCUMENT) return refuse("newer", version = v.toInt())
    if (v != SHARE_DOCUMENT.toDouble()) return refuse("invalid", "version")
    val kindEl = obj["kind"]
    val kind = (kindEl as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (kind != null && kind !in SHARE_KINDS) return refuse("unsupported", "kind")
    // Normalise: only this kind's parts, unknown fields dropped at every modelled level, null = absent.
    val keep = setOf("kind") + PARTS[kind].orEmpty()
    val top = JsonObject(mapOf("v" to JsonPrimitive(SHARE_DOCUMENT)) + obj.filterKeys { it in keep })
    val norm = prune(ShareDoc.serializer().descriptor, top) as JsonObject
    if (kind == "roaster") number((norm["roaster"] as? JsonObject)?.get("version"))?.let { if (it > 1) return refuse("newer", version = it.toInt()) }
    val d = ShareDoc.serializer().descriptor
    val doc = if (strictTypes(d, norm, emptySet()) && required(d, norm)) runCatching { json.decodeFromJsonElement(ShareDoc.serializer(), norm) }.getOrNull() else null
    if (doc == null || !doc.schemaOk()) return refuse("invalid", "schema")
    if (!withinLimits(norm, doc)) return refuse("invalid", "limits")
    if (doc.roaster != null && listOfNotNull(doc.roaster.roaster.url, doc.roaster.sourceUrl).any { !HTTPS.matches(it) }) return refuse("invalid", "url")
    val placeholder = doc.snapshot?.let { s -> s.copy(recipe = s.recipe.copy(id = "shared", verified = false, verification = null, submittedBy = null)) }
    if (!(placeholder?.recipe ?: doc.content.toRecipe("shared")).validShape()) return refuse("invalid", "recipe")
    if (placeholder != null && !placeholder.valid()) return refuse("invalid", "snapshot")
    if (methods.none { it.id == doc.content.method }) return refuse("unsupported", "method")
    return ShareRead("ok", doc = doc, json = norm)
}

/** Drops keys a model does not know, recursively, and nulls (null = absent). Types are left for the schema check. */
private fun prune(d: SerialDescriptor, e: JsonElement): JsonElement? = when {
    e is JsonNull -> null
    d.kind == StructureKind.CLASS && e is JsonObject -> JsonObject(e.entries.mapNotNull { (k, v) ->
        val i = d.getElementIndex(k)
        if (i < 0) null else prune(d.getElementDescriptor(i), v)?.let { k to it }
    }.toMap())
    d.kind == StructureKind.LIST && e is JsonArray -> JsonArray(e.map { prune(d.getElementDescriptor(0), it) ?: JsonNull })
    else -> e
}

private const val SOURCE = "app.coffeecalc.domain.Source"

/** Required properties as the schemas state them (Kotlin defaults would otherwise fill a missing source title or url). */
private fun required(d: SerialDescriptor, e: JsonElement): Boolean = when (d.kind) {
    StructureKind.CLASS -> e is JsonObject && (0 until d.elementsCount).all { i ->
        val v = e[d.getElementName(i)]
        if (v == null) d.isElementOptional(i) && d.serialName.removeSuffix("?") != SOURCE else required(d.getElementDescriptor(i), v)
    }
    StructureKind.LIST -> e is JsonArray && e.all { required(d.getElementDescriptor(0), it) }
    else -> true
}

private val VALVES = listOf("open", "closed")
private val VERIFICATIONS = listOf("primary", "secondary", "adapted", "generic", "unverified")
private val ROASTER_ID = Regex("^[a-z0-9][a-z0-9-]*$")
private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

private fun Step.schemaOk() = at >= 0 && (to == null || to >= 0) && (valve == null || valve in VALVES) && (durationSec == null || durationSec > 0)
private fun ShareRecipe.schemaOk() = method.isNotEmpty() && dose > 0 && water > 0 && listOfNotNull(ice, bypass, minDose, maxDose, maxWater).all { it >= 0 } &&
    (targetYield == null || targetYield > 0) && grindUm.size == 2 && grindUm.all { it > 0 } && timeSec > 0 && steps.isNotEmpty() && steps.all { it.schemaOk() }
private fun ShareGrinder.schemaOk() = model == null || model.isNotEmpty()
private fun ShareWater.schemaOk() = (builtin == null || builtin.isNotEmpty()) && gh >= 0 && kh >= 0
private fun BrewSnapshot.schemaOk() = version == 1 && engine >= 1 && recipe.id.isNotEmpty() && recipe.share().schemaOk() &&
    (recipe.verification == null || recipe.verification in VERIFICATIONS) && ratio > 0 && input.mode in listOf("dose", "water", "beverage") && input.value > 0 &&
    method.id.isNotEmpty() && method.absorption >= 0 && cup > 0 && retention >= 0 && grinder?.id?.isEmpty() != true && bean?.id?.isEmpty() != true
private fun RoasterRecipe.schemaOk() = format == "dial-roaster" && version == 1 && ROASTER_ID.matches(id) && revision >= 1 &&
    (updatedOn == null || DATE.matches(updatedOn)) && roaster.name.isNotEmpty() && coffee.name.isNotEmpty() &&
    coffee.flavorNotes.orEmpty().let { n -> n.size <= 12 && n.all { it.isNotEmpty() } } &&
    (grinders == null || grinders.size in 1..8 && grinders.all { it.schemaOk() }) && water?.schemaOk() != false && recipe.schemaOk()
private fun ShareDoc.schemaOk() = v == 1 && kind.isNotEmpty() && ref?.id?.isEmpty() != true &&
    when (kind) { "recipe" -> recipe?.schemaOk() == true; "brew" -> snapshot?.schemaOk() == true; "roaster" -> roaster?.schemaOk() == true; else -> false } &&
    grinder?.schemaOk() != false && water?.schemaOk() != false &&
    (result == null || (result.rating == null || result.rating in 1..5) && result.taste.orEmpty().let { t -> t.size <= 7 && t.all { it in TASTES } })

private fun strings(e: JsonElement): Sequence<String> = when (e) {
    is JsonObject -> e.values.asSequence().flatMap(::strings)
    is JsonArray -> e.asSequence().flatMap(::strings)
    is JsonPrimitive -> if (e.isString) sequenceOf(e.content) else emptySequence()
}

/** Names at most 200 UTF-16 units, every other string at most 500, at most 64 steps. */
private fun withinLimits(norm: JsonObject, doc: ShareDoc): Boolean {
    val r = doc.content
    val names = listOfNotNull(r.name.pl, r.name.en, doc.coffee?.name, doc.coffee?.roaster, doc.grinder?.name,
        doc.roaster?.roaster?.name, doc.roaster?.coffee?.name) + doc.roaster?.grinders.orEmpty().mapNotNull { it.name }
    return strings(norm).all { it.length <= MAX_TEXT } && names.all { it.length <= MAX_NAME } && r.steps.size <= MAX_STEPS
}

/** A dial-roaster file (My recipes → Import): read as a kind roaster document; null when the file is not one. */
fun readRoasterFile(raw: String, methods: List<Method>): ShareRead? {
    val obj = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return null
    if ((obj["format"] as? JsonPrimitive)?.content != "dial-roaster") return null
    if (raw.toByteArray(Charsets.UTF_8).size > MAX_JSON) return refuse("too-large")
    return readDocument(JsonObject(mapOf("v" to JsonPrimitive(1), "kind" to JsonPrimitive("roaster"), "roaster" to obj)), methods)
}

// ---------- Matching and import ----------

/** match: catalog (open that catalog recipe), duplicate (an own recipe has this content), new (Save makes an own recipe). */
data class ShareMatch(val match: String, val id: String? = null, val basedOn: String? = null)

/** Content equality: the recipe without id, verified, verification and submittedBy; null = absent; step order kept. ref is a hint. */
fun resolveShare(doc: ShareDoc, own: List<Recipe>, catalog: List<Recipe>): ShareMatch {
    val content = doc.content
    val base = doc.ref?.id?.let { id -> catalog.firstOrNull { it.id == id } }
    if (doc.kind == "recipe" && base?.share() == content) return ShareMatch("catalog", base.id)
    // Spec 5.2: content equal to an own recipe is a duplicate, with or without a ref (lead decision 1.18.0).
    own.firstOrNull { it.share() == content }?.let { return ShareMatch("duplicate", it.id) }
    return ShareMatch("new", basedOn = base?.takeIf { it.share() != content }?.id)
}

/** What Save writes: always a new own recipe (mine-<uuid>), never verified; it never edits or replaces one. */
fun savedRecipe(doc: ShareDoc) = doc.content.toRecipe("mine-${UUID.randomUUID()}")

// ---------- Cards and the Brew Passport (SHARE-002, SHARE-003) ----------

data class ShareRow(val key: String, val label: String, val value: String)
data class ShareCard(val title: String, val subtitle: String, val rows: List<ShareRow>, val brand: Boolean)

enum class ShareFormat(val id: String, val width: Int, val height: Int, val maxRows: Int, val safeTop: Int = 0, val safeBottom: Int = 0) {
    PORTRAIT("portrait", 1080, 1350, 9), STORY("story", 1080, 1920, 12, 240, 240), SQUARE("square", 1080, 1080, 6),
}
fun ShareCard.fits(f: ShareFormat) = rows.size <= f.maxRows

private val LABELS = mapOf(
    "dose" to Txt("Kawa", "Coffee"), "water" to Txt("Woda", "Water"), "yield" to Txt("Uzysk", "Yield"), "ice" to Txt("Lód", "Ice"),
    "bypass" to Txt("Bypass", "Bypass"), "ratio" to Txt("Proporcja", "Ratio"), "temp" to Txt("Temperatura", "Temperature"),
    "grinder" to Txt("Młynek", "Grinder"), "setting" to Txt("Mielenie", "Grind"), "time" to Txt("Czas", "Time"),
    "waterProfile" to Txt("Profil wody", "Water profile"), "taste" to Txt("Smak", "Taste"), "rating" to Txt("Ocena", "Rating"), "note" to Txt("Notatka", "Note"),
)

/** Fixed formatting, never locale-driven: half-up, no grouping, decimal comma in pl, at most [digits] decimals. */
internal fun dec(x: Double, digits: Int, lang: String): String {
    val p = Math.pow(10.0, digits.toDouble()).toLong()
    val r = Math.round(x * p)
    val whole = r / p
    val frac = (r % p).toString().padStart(digits, '0').trimEnd('0')
    return if (frac.isEmpty()) whole.toString() else "$whole${if (lang == "pl") "," else "."}$frac"
}
private const val G_PER_OZ = 28.3495
private fun mass(g: Double, u: Units, lang: String) =
    if (u == Units.IMPERIAL) "${dec(g / G_PER_OZ, 2, lang)} oz" else "${dec(g, if (g < 100) 1 else 0, lang)} g"
private fun temp(c: Double, u: Units) = if (u == Units.IMPERIAL) "${Math.round(c * 9 / 5 + 32)} °F" else "${Math.round(c)} °C"
// JavaScript's \s, as squash in Community.kt, so a note is one line on both sides.
private val WS = Regex("[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")

/** The one content model behind the card image and the Brew Passport text. */
fun shareRows(doc: ShareDoc, fields: Set<String>, lang: String, units: Units, methods: List<Method>): ShareCard {
    val r = doc.content
    val method = methods.firstOrNull { it.id == r.method }
    val yieldBased = doc.snapshot?.method?.yieldBased ?: method?.yieldBased ?: false
    val coffee = doc.roaster?.coffee?.name ?: doc.coffee?.name
    val roaster = doc.roaster?.roaster?.name ?: doc.coffee?.roaster
    val grinder = doc.roaster?.grinders?.firstOrNull() ?: doc.grinder
    val water = doc.roaster?.water ?: doc.water
    val recipeName = r.name.of(lang)
    val coffeeTitle = coffee?.takeIf { "coffee" in fields && it.isNotBlank() }
    val title = coffeeTitle ?: recipeName
    val subtitle = listOfNotNull(roaster?.takeIf { "roaster" in fields && it.isNotBlank() },
        (method?.name?.of(lang) ?: r.method).takeIf { "method" in fields }, recipeName.takeIf { "recipe" in fields && coffeeTitle != null }).joinToString(" · ")
    val rows = mutableListOf<ShareRow>()
    fun row(key: String, value: String) { rows += ShareRow(key, LABELS.getValue(key).of(lang), value) }
    if ("dose" in fields) row("dose", mass(r.dose, units, lang))
    if ("water" in fields) {
        row(if (yieldBased) "yield" else "water", mass(r.water, units, lang))
        r.ice?.let { row("ice", mass(it, units, lang)) }
        r.bypass?.let { row("bypass", mass(it, units, lang)) }
    }
    if ("ratio" in fields) row("ratio", "1:" + dec(doc.snapshot?.ratio ?: (r.water / r.dose), 1, lang))
    if ("temp" in fields && r.tempC.isFinite()) row("temp", temp(r.tempC, units))
    val name = grinder?.name?.takeIf { it.isNotBlank() }
    val setting = grinder?.setting?.takeIf { "setting" in fields && it.isNotBlank() }
    if ("grinder" in fields && name != null) row("grinder", name + (setting?.let { " · $it" } ?: ""))
    else if (setting != null) row("setting", setting)
    if ("time" in fields && r.timeSec > 0) row("time", fmtTime(r.timeSec))
    if ("waterProfile" in fields && water != null) row("waterProfile", "${water.name} · GH ${dec(water.gh, 1, lang)} · KH ${dec(water.kh, 1, lang)} ppm")
    val result = doc.result
    result?.taste?.takeIf { "taste" in fields && it.isNotEmpty() }?.let { t -> row("taste", t.joinToString(", ") { REC_TASTE[it]?.of(lang) ?: it }) }
    result?.rating?.takeIf { "rating" in fields }?.let { row("rating", "$it/5") }
    result?.note?.replace(WS, " ")?.trim(' ')?.takeIf { "note" in fields && it.isNotEmpty() }?.let { row("note", it) }
    return ShareCard(title, subtitle, rows, "branding" in fields)
}

/** Groups (header, title, rows, link), each dropped when empty, one empty line between them, no trailing newline. */
fun passportText(card: ShareCard, lang: String, link: String?): String = listOfNotNull(
    if (card.brand) (if (lang == "pl") "Dial · Paszport parzenia" else "Dial · Brew Passport") else null,
    listOf(card.title, card.subtitle).filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { null },
    card.rows.joinToString("\n") { "${it.label}: ${it.value}" }.ifEmpty { null },
    link,
).joinToString("\n\n")

/** dial-<slug>-<format>.png: the title in lower case, diacritics folded, non-alphanumerics as "-", at most 40 characters. */
fun cardFileName(title: String, format: ShareFormat): String {
    val folded = Normalizer.normalize(title.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    val slug = folded.replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trim('-').ifEmpty { "brew" }
    return "dial-$slug-${format.id}.png"
}

// ---------- Card layout (spec 7.2), the same rules as web card.ts layoutCard ----------

/** Width in px of one line of text at the given weight and size (tabular figures for values). */
typealias CardMeasure = (text: String, weight: Int, size: Float, tnum: Boolean) -> Float

/** One line of text at baseline [y]; [end] = right-aligned at [x]. fill is a palette role: bg, fg, muted, hair, accent. */
data class CardText(val x: Float, val y: Float, val text: String, val weight: Int, val size: Float, val fill: String, val end: Boolean = false, val tnum: Boolean = false)
data class CardRect(val x: Float, val y: Float, val w: Float, val h: Float, val fill: String)
/** [overflow]: the content does not fit the format; such a card is never offered as an image. */
data class CardLayout(val width: Int, val height: Int, val texts: List<CardText>, val rects: List<CardRect>, val markY: Float?, val overflow: Boolean)

private const val C_M = 72f; private const val C_GRID = 24f; private const val C_RULE = 6f; private const val C_HAIR = 3f; private const val C_ROW = 96f
private const val ELLIPSIS = "…"

private fun String.codePointStrings(): List<String> = codePoints().toArray().map { String(Character.toChars(it)) }

/** Greedy word wrap; a word wider than the line is broken by characters. */
private fun wrap(text: String, weight: Int, size: Float, width: Float, m: CardMeasure, tnum: Boolean = false): List<String> {
    val lines = mutableListOf<String>()
    var line = ""
    for (word in text.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
        val next = if (line.isNotEmpty()) "$line $word" else word
        if (m(next, weight, size, tnum) <= width) { line = next; continue }
        if (line.isNotEmpty()) lines += line
        var part = ""
        for (ch in word.codePointStrings()) {
            if (m(part + ch, weight, size, tnum) > width && part.isNotEmpty()) { lines += part; part = "" }
            part += ch
        }
        line = part
    }
    if (line.isNotEmpty()) lines += line
    return lines.ifEmpty { listOf("") }
}

/** Keeps [max] lines; the last one ends with "…" when text was cut. */
private fun clamp(lines: List<String>, max: Int, weight: Int, size: Float, width: Float, m: CardMeasure, tnum: Boolean = false): List<String> {
    if (lines.size <= max) return lines
    var last = lines[max - 1]
    while (last.isNotEmpty() && m(last + ELLIPSIS, weight, size, tnum) > width) last = last.codePointStrings().dropLast(1).joinToString("").trimEnd()
    return lines.take(max - 1) + (last + ELLIPSIS)
}

// Baseline inside a line box: Inter's ascender and descender split the half-leading evenly.
private fun base(top: Float, line: Float, size: Float) = top + (line - size) / 2 + size * 0.82f

/** The largest title (112 down to 72) with which everything fits; the smallest one when nothing does (then overflow). */
fun layoutCard(card: ShareCard, format: ShareFormat, m: CardMeasure): CardLayout {
    var l = buildCard(card, format, m, 112f)
    var size = 104f
    while (l.overflow && card.fits(format) && size >= 72f) { l = buildCard(card, format, m, size); size -= 8f }
    return l
}

private fun buildCard(card: ShareCard, format: ShareFormat, m: CardMeasure, start: Float): CardLayout {
    val w = format.width; val h = format.height; val inner = w - 2 * C_M
    val top = if (format.safeTop > 0) format.safeTop.toFloat() else C_M
    val bottom = h - if (format.safeBottom > 0) format.safeBottom.toFloat() else C_M
    val texts = mutableListOf<CardText>(); val rects = mutableListOf<CardRect>()
    var y = top
    rects += CardRect(C_M, y, inner, C_RULE, "fg")
    y += C_RULE + C_GRID
    // Title: 112/120 up to 3 lines, then 8 px smaller down to 72, then the last line ends with "…".
    var size = start
    var lines = listOf<String>()
    while (size >= 72f) { lines = wrap(card.title, 800, size, inner, m); if (lines.size <= 3) break; size -= 8f }
    size = maxOf(size, 72f)
    lines = clamp(lines, 3, 800, size, inner, m)
    val tLine = Math.round(size * 120f / 112f).toFloat()
    for (t in lines) { texts += CardText(C_M, base(y, tLine, size), t, 800, size, "fg"); y += tLine }
    if (card.subtitle.isNotEmpty()) {
        for (t in clamp(wrap(card.subtitle, 600, 40f, inner, m), 2, 600, 40f, inner, m)) { texts += CardText(C_M, base(y, 56f, 40f), t, 600, 40f, "muted"); y += 56f }
    }
    y += C_GRID
    val footer = if (card.brand) bottom - 48f else bottom
    var overflow = !card.fits(format)
    for (r in card.rows) {
        val room = inner - m(r.label, 600, 32f, false) - C_GRID
        var vs = 56f
        var v = listOf(r.value)
        while (vs > 40f && m(r.value, 700, vs, true) > room) vs -= 8f
        if (m(r.value, 700, vs, true) > room) v = clamp(wrap(r.value, 700, vs, room, m, true), 2, 700, vs, room, m, true)
        val rowH = if (v.size > 1) 2 * C_ROW else C_ROW
        rects += CardRect(C_M, y, inner, C_HAIR, "hair")
        val box = (C_ROW - C_HAIR - 64f) / 2
        // Two lines keep the value's 56/64 leading, centred in the two rows; the label sits on the first line's baseline.
        val vLine = if (v.size > 1) Math.round(vs * 64f / 56f).toFloat() else 64f
        val vTop = if (v.size > 1) y + C_HAIR + (rowH - C_HAIR - 2 * vLine) / 2 else y + C_HAIR + box
        texts += CardText(C_M, if (v.size > 1) base(vTop, vLine, vs) else base(y + C_HAIR + box, 64f, 32f), r.label, 600, 32f, "muted")
        v.forEachIndexed { i, t -> texts += CardText(w - C_M, base(vTop + i * vLine, vLine, vs), t, 700, vs, "fg", end = true, tnum = true) }
        y += rowH
    }
    if (y > footer - if (card.brand) C_GRID else 0f) overflow = true
    if (card.brand) {
        texts += CardText(C_M + 48f + 16f, base(footer + 4f, 40f, 32f), "Dial", 700, 32f, "fg")
        texts += CardText(w - C_M, base(footer + 4f, 40f, 32f), "coffee.piesio.cloud", 600, 32f, "muted", end = true)
    }
    return CardLayout(w, h, texts, rects, footer.takeIf { card.brand }, overflow)
}

/**
 * An output (the card bitmap) with the inputs it was made from. [valueFor] hands it out only for exactly those inputs,
 * so an image rendered before a field was deselected can never be shared or saved (privacy).
 */
class Stamped<K, V>(val key: K, val value: V) { fun valueFor(k: K): V? = value.takeIf { key == k } }
