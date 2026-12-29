package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

@Serializable
data class JournalEntry(
    val id: String,
    val brewedAt: Long,
    val origin: String,
    val recipeId: String,
    val recipeName: Txt,
    val method: String,
    val dose: Double,
    val water: Double,
    val ratio: Double,
    val cup: Double? = null,
    val grindUm: List<Double>? = null,
    val tempC: Double? = null,
    val timeSec: Int? = null,
    val bean: String? = null,
    val rating: Int? = null,
    val note: String? = null,
    val grind: String? = null,
    val grinderId: String? = null,
    val grinderName: String? = null,
    val actualSec: Int? = null,
    val beanId: String? = null,
    val taste: List<String>? = null,
    /** Revision 5: the suggestion this brew was started with ("Brew again with this change"); written once by the snapshot. */
    val suggestion: JournalSuggestion? = null,
    /** Revision 6: the immutable start configuration; null = legacy entry, Repeat rebuilds from today's recipe after a disclosure. */
    val brewSnapshot: BrewSnapshot? = null,
    /** Revision 7: the water the brew was planned with (not [water], the brew water in grams); null = no water picked. */
    val waterSnapshot: WaterSnapshot? = null,
    /** Revision 8: the user's grinder (GrinderInstance id) and its calibration revision at brew start; never rewritten. */
    val grinderInstanceId: String? = null,
    val calibrationRev: Int? = null,
    val grinderBurrs: String? = null,
    /** Revision 9: the 1.17.0 taste tags (hollow, heavy, sweet, clean, acidity), apart from [taste] so a revision 8 reader keeps the entry. */
    val tasteDetail: List<String>? = null,
    /** Revision 9: the dial-in record for this entry, stored once the user acted on it; only its events change. */
    val recommendation: Recommendation? = null,
)

@Serializable
data class JournalSuggestion(val kind: String, val delta: Double, val reason: String, val from: String)

fun validEntry(e: JournalEntry): Boolean = e.id.isNotEmpty() && e.brewedAt in 0..253402300799999L &&
    e.origin in listOf("session", "manual") && e.recipeId.isNotEmpty() && e.method.isNotEmpty() &&
    listOf(e.dose, e.water, e.ratio).all { it.isFinite() && it > 0 } &&
    (e.cup == null || e.cup.isFinite() && e.cup >= 0) &&
    (e.grindUm == null || e.grindUm.size == 2 && e.grindUm.all { it.isFinite() && it >= 0 }) &&
    (e.tempC == null || e.tempC.isFinite()) && (e.timeSec == null || e.timeSec >= 0) && (e.actualSec == null || e.actualSec >= 0) &&
    (e.rating == null || e.rating in 1..5) &&
    (e.beanId == null || e.beanId.isNotEmpty()) &&
    (e.taste == null || e.taste.all { it in TASTES } && e.taste.distinct().size == e.taste.size) &&
    (e.suggestion == null || e.suggestion.kind in listOf("grind", "temp", "ratio") && e.suggestion.delta.isFinite() &&
        e.suggestion.reason.isNotEmpty() && e.suggestion.from.isNotEmpty()) &&
    (e.brewSnapshot == null || e.brewSnapshot.valid() && e.agreesWithSnapshot()) &&
    (e.waterSnapshot == null || validWaterSnapshot(e.waterSnapshot)) &&
    (e.grinderInstanceId == null || e.grinderInstanceId.startsWith("grinder-") && e.grinderInstanceId.length > 8) &&
    (e.calibrationRev == null || e.calibrationRev >= 1) &&
    (e.tasteDetail == null || e.tasteDetail.all { it in TASTE_DETAILS } && e.tasteDetail.distinct().size == e.tasteDetail.size) &&
    (e.recommendation == null || validRecommendation(e.recommendation) && e.recommendation.from == e.id)

/** Check JSON types too: serialization otherwise accepts quoted numbers and numbers as strings. */
fun readJournalEntry(raw: JsonElement): JournalEntry? = runCatching {
    val o = raw.jsonObject
    fun text(k: String) = (o[k] as? JsonPrimitive)?.isString == true
    fun number(k: String) = (o[k] as? JsonPrimitive)?.let { !it.isString && it.doubleOrNull?.isFinite() == true } == true
    require(listOf("id", "origin", "recipeId", "method").all(::text))
    require(listOf("brewedAt", "dose", "water", "ratio").all(::number))
    val name = o.getValue("recipeName").jsonObject
    require(listOf("pl", "en").all { (name[it] as? JsonPrimitive)?.isString == true })
    for (k in listOf("cup", "tempC", "timeSec", "actualSec", "rating", "calibrationRev")) if (o[k] != null && o[k] != JsonNull) require(number(k))
    for (k in listOf("bean", "note", "grind", "grinderId", "grinderName", "beanId", "grinderInstanceId")) if (o[k] != null && o[k] != JsonNull) require(text(k))
    o["grindUm"]?.takeUnless { it == JsonNull }?.jsonArray?.forEach {
        require(it is JsonPrimitive && !it.isString && it.doubleOrNull?.isFinite() == true)
    }
    o["taste"]?.takeUnless { it == JsonNull }?.jsonArray?.forEach {
        require(it is JsonPrimitive && it.isString && it.content in TASTES)
    }
    o["tasteDetail"]?.takeUnless { it == JsonNull }?.jsonArray?.forEach {
        require(it is JsonPrimitive && it.isString && it.content in TASTE_DETAILS)
    }
    o["suggestion"]?.takeUnless { it == JsonNull }?.jsonObject?.let { sg ->
        require(listOf("kind", "reason", "from").all { (sg[it] as? JsonPrimitive)?.isString == true })
        require((sg["delta"] as? JsonPrimitive)?.let { !it.isString && it.doubleOrNull?.isFinite() == true } == true)
    }
    // A supplied snapshot that fails is a rejected entry, never quietly a legacy one.
    o["brewSnapshot"]?.takeUnless { it == JsonNull }?.let { require(readBrewSnapshot(it) != null) }
    o["recommendation"]?.takeUnless { it == JsonNull }?.let { require(readRecommendation(it) != null) }
    val normalized = o.toMutableMap()
    o["waterSnapshot"]?.takeUnless { it == JsonNull }?.let { normalized["waterSnapshot"] = requireNotNull(readWaterSnapshot(it)).let { s -> json.encodeToJsonElement(s) } }
    for (key in listOf("brewedAt", "timeSec", "actualSec", "rating", "calibrationRev")) {
        o[key]?.takeUnless { it == JsonNull }?.jsonPrimitive?.let { value ->
            val integer = value.longOrNull ?: value.double.let { n ->
                require(n % 1.0 == 0.0 && n >= 0 && n < Long.MAX_VALUE.toDouble())
                n.toLong()
            }
            normalized[key] = JsonPrimitive(integer)
        }
    }
    json.decodeFromJsonElement<JournalEntry>(JsonObject(normalized)).also { require(validEntry(it)) }
}.getOrNull()

fun validEntry(raw: JsonElement) = readJournalEntry(raw) != null
fun sortJournal(entries: List<JournalEntry>) = entries.sortedWith(compareByDescending<JournalEntry> { it.brewedAt }.thenBy { it.id })

/** Saving again edits only the tasting fields, never the brew scalars or brewSnapshot, even when a stale caller sends another snapshot. */
fun upsertJournal(entries: List<JournalEntry>, entry: JournalEntry): List<JournalEntry> {
    val previous = entries.firstOrNull { it.id == entry.id }
    val saved = previous?.copy(bean = entry.bean, rating = entry.rating, note = entry.note, grind = entry.grind, beanId = entry.beanId, taste = entry.taste, tasteDetail = entry.tasteDetail) ?: entry
    require(validEntry(saved))
    return sortJournal(entries.filterNot { it.id == saved.id } + saved)
}

/** Accept or dismiss (ENGINE-001): appends one event to the source entry's stored record; its brew values never change. */
fun recordRecommendation(entries: List<JournalEntry>, computed: Recommendation, status: String, at: Long): List<JournalEntry> {
    val source = entries.firstOrNull { it.id == computed.from } ?: return entries
    val saved = source.withRecommendationEvent(computed, status, at)
    require(validEntry(saved))
    return sortJournal(entries.filterNot { it.id == saved.id } + saved)
}

/** Same half-up rounding as grindSetting; at most five settings across the range; none for a notation-only grinder. */
fun grindSuggestions(grindUm: List<Double>, grinder: Grinder): List<Int> {
    val lo = grindSetting(grindUm[0], grinder) ?: return emptyList()
    val hi = grindSetting(grindUm[1], grinder) ?: return emptyList()
    return spreadSettings(lo, hi)
}

internal fun spreadSettings(lo: Int, hi: Int): List<Int> = if (hi - lo + 1 <= 5) (lo..hi).toList()
    else (0..4).map { lo + Math.round(it * (hi - lo) / 4.0).toInt() }.distinct()

data class JournalMerge(val entries: List<JournalEntry>, val added: Int, val rejected: Int)

fun mergeJournal(existing: List<JournalEntry>, imported: List<JsonElement>): JournalMerge {
    val entries = existing.associateByTo(linkedMapOf()) { it.id }
    var added = 0
    var rejected = 0
    for (raw in imported) {
        val entry = readJournalEntry(raw)
        if (entry == null) rejected++
        else if (entry.id !in entries) { entries[entry.id] = entry; added++ }
    }
    return JournalMerge(sortJournal(entries.values.toList()), added, rejected)
}

fun journalSnapshot(recipe: Recipe, cup: Double, ratio: Double, origin: String, brewedAt: Long,
    id: String = "journal-${UUID.randomUUID()}", grinderId: String? = null, grinderName: String? = null, actualSec: Int? = null,
    grinderInstanceId: String? = null, calibrationRev: Int? = null) = JournalEntry(
    id, brewedAt, origin, recipe.id, recipe.name, recipe.method, recipe.dose, recipe.water, ratio,
    cup, recipe.grindUm.map { it.toDouble() }, recipe.tempC, recipe.timeSec,
    grinderId = grinderId, grinderName = grinderName, actualSec = actualSec,
    grinderInstanceId = grinderInstanceId, calibrationRev = calibrationRev,
)

@Serializable
data class JournalRecord(val id: String, val revision: Long, val entry: JournalEntry? = null)

/** Local deletions never travel in the portable export, but survive imports and stale forms on this device. */
fun journalRecords(existing: List<JournalRecord>, entries: List<JournalEntry>): List<JournalRecord> {
    require(entries.all(::validEntry) && entries.distinctBy { it.id }.size == entries.size)
    return journalRecordsForValidatedEntries(existing, entries)
}

/** AppState edits an already validated in-memory journal; only upsert's changed entry needs validation. */
internal fun journalRecordsForValidatedEntries(existing: List<JournalRecord>, entries: List<JournalEntry>): List<JournalRecord> {
    val incoming = entries.associateBy { it.id }
    val known = existing.map { it.id }.toSet()
    return existing.map { r ->
        val next = incoming[r.id]
        if (r.entry == null || r.entry == next) r else JournalRecord(r.id, r.revision + 1, next)
    } + entries.filter { it.id !in known }.map { JournalRecord(it.id, 1, it) }
}

/**
 * journal.json stays the plain entry array 1.20.0 reads (a downgraded app keeps the journal);
 * local deletions live next to it in journal-deleted.json as [{"id","revision"}].
 * Live entry revisions are kept in memory only and load as 1. Temp file and rename keep the previous file intact if a write fails.
 */
class JournalStore(private val file: File) {
    private val deleted = File(file.parentFile, file.name.removeSuffix(".json") + "-deleted.json")

    @Serializable
    private data class Deletion(val id: String, val revision: Long)

    fun write(entries: List<JournalEntry>) = writeRecords(journalRecords(loadRecords().first, entries))

    fun writeRecords(records: List<JournalRecord>) {
        require(records.distinctBy { it.id }.size == records.size)
        require(records.all { it.id.isNotEmpty() && it.revision > 0 && (it.entry == null || it.entry.id == it.id && validEntry(it.entry)) })
        writeValidatedRecords(records)
    }

    /** Internal persistence path for records derived from the validated in-memory list. */
    internal fun writeValidatedRecords(records: List<JournalRecord>) {
        val tombstones = records.filter { it.entry == null }.map { Deletion(it.id, it.revision) }
        // Deletions first: a crash between the two writes finishes the delete instead of letting an old import revive it.
        if (tombstones.isNotEmpty() || deleted.exists()) atomicWrite(deleted, json.encodeToString(tombstones))
        atomicWrite(file, json.encodeToString(sortJournal(records.mapNotNull { it.entry })))
    }

    fun load(): Pair<List<JournalEntry>, Boolean> = loadRecords().let { (records, damaged) ->
        sortJournal(records.mapNotNull { it.entry }) to damaged
    }

    /** Tombstones first, then live entries; a deleted id hides a live one. Damage is backed up once, then replaced by the cleaned value. */
    fun loadRecords(): Pair<List<JournalRecord>, Boolean> {
        val (tombstones, deletedDamaged) = loadDeleted()
        val (entries, journalDamaged) = loadEntries()
        val gone = tombstones.map { it.id }.toSet()
        val live = entries.filter { it.id !in gone }
        if (live.size != entries.size) atomicWrite(file, json.encodeToString(sortJournal(live)))
        return tombstones.map { JournalRecord(it.id, it.revision) } + live.map { JournalRecord(it.id, 1, it) } to (journalDamaged || deletedDamaged)
    }

    private fun loadEntries(): Pair<List<JournalEntry>, Boolean> {
        if (!file.exists()) return emptyList<JournalEntry>() to false
        val parsed = runCatching { json.parseToJsonElement(file.readText()).jsonArray }.getOrNull()
        val merged = parsed?.let { mergeJournal(emptyList(), it) }
        val clean = merged?.entries ?: emptyList()
        val damaged = parsed == null || merged!!.rejected > 0 || clean.size != parsed.size
        if (damaged) {
            backup(file)
            atomicWrite(file, json.encodeToString(sortJournal(clean)))
        }
        return clean to damaged
    }

    /** A missing or damaged deletions file means no (or fewer) deletions; it never blocks the journal. */
    private fun loadDeleted(): Pair<List<Deletion>, Boolean> {
        if (!deleted.exists()) return emptyList<Deletion>() to false
        val parsed = runCatching { json.parseToJsonElement(deleted.readText()).jsonArray }.getOrNull()
        val clean = parsed.orEmpty().mapNotNull { raw -> runCatching {
            val o = raw.jsonObject
            val id = o.getValue("id").jsonPrimitive.also { require(it.isString && it.content.isNotEmpty()) }.content
            val revision = o.getValue("revision").jsonPrimitive.also { require(!it.isString) }.long.also { require(it > 0) }
            Deletion(id, revision)
        }.getOrNull() }.distinctBy { it.id }
        val damaged = parsed == null || clean.size != parsed.size
        if (damaged) {
            runCatching { backup(deleted) }
            runCatching { atomicWrite(deleted, json.encodeToString(clean)) }
        }
        return clean to damaged
    }

    private fun backup(source: File) = source.copyTo(File.createTempFile("${source.name}.damaged.", ".json", source.parentFile), overwrite = true)

    private fun atomicWrite(target: File, text: String) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        try {
            FileOutputStream(temp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            check(temp.renameTo(target)) { "Journal rename failed" }
        } finally { temp.delete() }
    }
}

fun JournalEntry.restoreBrew(change: NextChange? = null) = Last(recipeId, "dose", dose, ratio + if (change?.kind == "ratio") change.delta else 0.0)

fun JournalEntry.entryGrinder(grinders: List<Grinder>) = grinders.firstOrNull { it.id == grinderId }

fun JournalEntry.showCup(yieldBased: Boolean) = !yieldBased && cup != null

/** The grinder a Repeat restores: the entry's own instance while it is still in use, else its model, else [fallback]. */
fun JournalEntry.restoreGrinder(grinders: List<Grinder>, fallback: String, instances: List<GrinderInstance> = emptyList()) =
    grinderInstanceId?.takeIf { id -> instances.any { it.id == id && it.archived != true } } ?: entryGrinder(grinders)?.id ?: fallback

/** The entry of a finished session: from the snapshot captured at Start when there is one (never recaptured here). */
fun Session.journalSnapshot(cup: Double, legacyStart: Long) = (brewSnapshot?.journal("session", brewedAt ?: legacyStart, "journal-$id",
    Math.round(active / 1000.0).toInt(), brewSuggestion)?.copy(waterSnapshot = brewWater) ?: journalSnapshot(
    recipe, cup, brewRatio ?: recipe.ratio, "session", brewedAt ?: legacyStart, "journal-$id",
    brewGrinder, brewGrinderName, Math.round(active / 1000.0).toInt(),
).copy(beanId = brewBeanId, bean = brewBean, grind = brewGrind, suggestion = brewSuggestion, waterSnapshot = brewWater))
    .copy(grinderInstanceId = brewGrinderInstance, calibrationRev = brewCalibrationRev)
