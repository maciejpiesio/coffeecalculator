package app.coffeecalc.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.RoundingMode

// Grinder Lab (1.16.0): mechanisms, personal calibration, observed ranges, converter.
// Contract docs/superpowers/specs/2026-12-28-grinder-lab.md; vectors grinder-model.json, grinder-calibration.json,
// grinder-observed.json, grinder-convert.json. Every µm value is an estimated grind size, a catalog particle-size estimate.

val MECHANISMS = listOf("linear", "dial", "rotation", "stepless")
private val CONFIDENCE = listOf("low", "medium", "high")
private fun rank(c: String) = CONFIDENCE.indexOf(c)
fun minConfidence(vararg c: String) = c.minBy(::rank)

/** Absent: dial when numbers is present, else linear (every revision 2 entry). Never detect the dial by firstUm. */
fun mechanism(g: Grinder) = g.mechanism ?: if (g.numbers != null) "dial" else "linear"

/** No umPerStep and no points: labels and parsing, no µm anywhere. */
fun notationOnly(g: Grinder) = g.umPerStep == null && g.points == null

/** Coarsest valid step: derived for a dial, else maxStep, else the last table point, else null (no upper bound). */
fun maxStep(g: Grinder): Int? = when {
    mechanism(g) == "dial" && g.numbers != null && g.subLabels != null -> (g.numbers - 1) * g.subLabels.size
    g.maxStep != null -> g.maxStep
    g.points != null -> g.points.last().step
    else -> null
}

/** Absent: medium when verified, else low; null for a notation-only model. */
fun modelConfidence(g: Grinder): String? = if (notationOnly(g)) null else g.confidence ?: if (g.verified) "medium" else "low"

private fun plain(d: Double) = BigDecimal(d.toString())

fun grindLabel(step: Int, grinder: Grinder): String = when (mechanism(grinder)) {
    "dial" -> grinder.subLabels?.let { "${1 + step / it.size}${it[step % it.size]}" } ?: step.toString()
    "rotation" -> {
        val s = grinder.stepsPerRotation ?: 1
        val r = (grinder.firstRotation ?: 0) + step / s
        val w = step % s
        grinder.marks?.let { "$r.${w / it}.${w % it}" } ?: "$r.$w"
    }
    "stepless" -> {
        val inc = plain(grinder.increment ?: 1.0)
        val value = plain(grinder.scaleMin ?: 0.0) + inc * BigDecimal(step)
        value.setScale(inc.stripTrailingZeros().scale().coerceAtLeast(0), RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
    else -> step.toString()
}

private val DIGITS = Regex("\\d+")
private val DECIMAL = Regex("\\d+([.,]\\d+)?")

/** The step a free-text grind names (its first word) in the grinder's notation, or null: free text, nothing adjusts it. */
fun parseSetting(grinder: Grinder, text: String?): Int? {
    val token = text?.trim()?.split(Regex("\\s+"), limit = 2)?.first()?.takeIf { it.isNotEmpty() } ?: return null
    val max = maxStep(grinder)
    val step = when (mechanism(grinder)) {
        "dial" -> max?.let { (0..it).firstOrNull { s -> grindLabel(s, grinder) == token } }
        "rotation" -> {
            val s = grinder.stepsPerRotation ?: return null
            val parts = token.split('.')
            // A bare integer is refused: it could be total clicks, a turn or a printed number.
            if (parts.size != (if (grinder.marks != null) 3 else 2) || !parts.all { DIGITS.matches(it) }) return null
            val n = parts.map { it.toIntOrNull() ?: return null }
            val r = n[0] - (grinder.firstRotation ?: 0)
            val w = grinder.marks?.let { m -> if (n[2] >= m) return null else n[1] * m + n[2] } ?: n[1]
            if (r < 0 || w >= s) return null
            (r * s + w).takeIf { grindLabel(it, grinder) == token }
        }
        "stepless" -> {
            if (!DECIMAL.matches(token)) return null
            val v = BigDecimal(token.replace(',', '.'))
            val inc = plain(grinder.increment ?: return null)
            // Half-up toward +infinity as Math.round: HALF_UP would round -0.5 away from zero.
            (v - plain(grinder.scaleMin ?: 0.0) + inc.divide(BigDecimal(2))).divide(inc, 0, RoundingMode.FLOOR).toInt()
        }
        else -> token.takeIf { DIGITS.matches(it) }?.toIntOrNull()
    }
    return step?.takeIf { it >= 0 && (max == null || it <= max) }
}

/** The grinder step a free-text grind names, or null when it is not recognised (repeat-grind.json). */
fun grindStep(grind: String?, grinder: Grinder): Int? = parseSetting(grinder, grind)

private fun interpolate(points: List<CalPoint>, x: Double): Double? {
    if (x < points.first().step || x > points.last().step) return null
    val i = points.indexOfLast { it.step <= x }.coerceAtMost(points.size - 2)
    val a = points[i]; val b = points[i + 1]
    return a.um + (x - a.step) * (b.um - a.um) / (b.step - a.step)
}

/** Estimated grind size in µm at a (fractional) step; null outside 0..maxStep, outside a table, or for a notation-only model. */
fun umAt(g: Grinder, step: Double): Double? {
    if (step < 0 || maxStep(g)?.let { step > it } == true) return null
    g.points?.let { return interpolate(it, step) }
    val ups = g.umPerStep ?: return null
    return (g.firstUm ?: 0.0) + step * ups
}

data class StepFor(val step: Int, val clamped: String?)

/** Half-up step for a µm value, clamped to the range (a table's ends); null for a notation-only model. */
fun stepFor(g: Grinder, um: Double): StepFor? {
    g.points?.let { p ->
        if (um < p.first().um) return StepFor(p.first().step, "low")
        if (um > p.last().um) return StepFor(p.last().step, "high")
        val i = p.indexOfLast { it.um <= um }.coerceAtMost(p.size - 2)
        val a = p[i]; val b = p[i + 1]
        return StepFor(Math.round(a.step + (um - a.um) * (b.step - a.step) / (b.um - a.um)).toInt(), null)
    }
    val ups = g.umPerStep ?: return null
    val raw = Math.round((um - (g.firstUm ?: 0.0)) / ups).toInt()
    val max = maxStep(g)
    return when {
        raw < 0 -> StepFor(0, "low")
        max != null && raw > max -> StepFor(max, "high")
        else -> StepFor(raw, null)
    }
}

/** Today's grindSetting for linear and dial; null for a notation-only model (show the descriptor instead). */
fun grindSetting(um: Double, grinder: Grinder): Int? = stepFor(grinder, um)?.step

/** A recipe's grindUm as "lo–hi" settings on [g] (one label when equal), or null for a notation-only grinder. */
fun grindRangeLabel(grindUm: List<Number>, g: Grinder): String? {
    val lo = grindSetting(grindUm[0].toDouble(), g) ?: return null
    val hi = grindSetting(grindUm[1].toDouble(), g) ?: return null
    return if (lo == hi) grindLabel(lo, g) else "${grindLabel(lo, g)}–${grindLabel(hi, g)}"
}

private val DIAL_FIELDS = listOf<(Grinder) -> Any?>({ it.numbers }, { it.subLabels })
private val ROTATION_FIELDS = listOf<(Grinder) -> Any?>({ it.stepsPerRotation }, { it.marks }, { it.firstRotation })
private val STEPLESS_FIELDS = listOf<(Grinder) -> Any?>({ it.increment }, { it.scaleMin })

/** Schema layer the serializer cannot state. */
private fun grinderSchemaOk(g: Grinder) = g.id.isNotEmpty() &&
    (g.mechanism == null || g.mechanism in MECHANISMS) && (g.adjustment == null || g.adjustment in listOf("external", "internal")) &&
    (g.basis == null || g.basis in listOf("manufacturer", "measured", "community", "estimate")) &&
    (g.confidence == null || g.confidence in CONFIDENCE) && (g.measure == null || g.measure in listOf("gap", "particle")) &&
    (g.zero == null || g.zero in listOf("burrs-touch", "dial-start", "scale-start")) &&
    (g.umPerStep == null || g.umPerStep > 0) && (g.maxStep == null || g.maxStep >= 1) && (g.firstUm == null || g.firstUm >= 0) &&
    (g.numbers == null || g.numbers >= 1) && (g.subLabels == null || g.subLabels.isNotEmpty()) &&
    (g.stepsPerRotation == null || g.stepsPerRotation >= 2) && (g.marks == null || g.marks >= 1) &&
    (g.firstRotation == null || g.firstRotation in 0..1) && (g.increment == null || g.increment > 0) && (g.scaleMin == null || g.scaleMin >= 0) &&
    (g.points == null || g.points.size >= 2 && g.points.all { it.step >= 0 && it.um > 0 })

/** A grinder model at a read boundary: types and the schema's limits; null = refused by the schema. */
fun readGrinder(raw: JsonElement): Grinder? = runCatching {
    require(strictTypes(Grinder.serializer().descriptor, raw))
    json.decodeFromJsonElement<Grinder>(raw).takeIf(::grinderSchemaOk)
}.getOrNull()

/** Semantic layer after the schema; codes sorted, empty = valid. */
fun validGrinder(g: Grinder): List<String> {
    val e = sortedSetOf<String>()
    val mech = mechanism(g)
    if (g.umPerStep != null && g.points != null) e += "calibrationBoth"
    g.points?.let { p ->
        if (p.zipWithNext().any { (a, b) -> b.step <= a.step || b.um <= a.um }) e += "pointsOrder"
        val max = if (mech == "dial") maxStep(g) else g.maxStep
        if (max != null && p.any { it.step > max }) e += "pointsRange"
    }
    if (mech == "dial") {
        if (g.numbers == null || g.subLabels == null || g.umPerStep != null && g.firstUm == null) e += "dialFields"
        else if (g.maxStep != null && g.maxStep != (g.numbers - 1) * g.subLabels.size) e += "maxStep"
    }
    if (mech == "rotation") {
        if (g.stepsPerRotation == null) e += "rotationFields"
        else if (g.marks != null && g.stepsPerRotation % g.marks != 0) e += "marks"
    }
    if (mech == "stepless" && g.increment == null) e += "steplessFields"
    val foreign = (if (mech != "dial") DIAL_FIELDS else emptyList()) + (if (mech != "rotation") ROTATION_FIELDS else emptyList()) +
        (if (mech != "stepless") STEPLESS_FIELDS else emptyList())
    if (foreign.any { it(g) != null }) e += "mechanismFields"
    if (notationOnly(g) && g.confidence != null ||
        g.confidence == "high" && !(g.verified && g.basis in listOf("manufacturer", "measured"))) e += "confidence"
    return e.toList()
}

// --- My grinders (GRIND-003) ---------------------------------------------------------------------------------------------------

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Calibration(val rev: Int, val at: Long,
    /** The reading of this grinder at the model's step 0 (default 0). The schema allows no null here. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val zeroOffset: Int? = null,
    val points: List<CalPoint>? = null, val reason: String? = null, val note: String? = null)

@Serializable
data class PreferredSetting(val method: String, val step: Int, val rev: Int, val note: String? = null)

/** One physical grinder (grinder-instance.schema.json). Calibrations are append-only; the last is current. */
@Serializable
data class GrinderInstance(val id: String, val model: String, val name: String, val burrs: String? = null, val notes: String? = null,
    val legacy: Boolean? = null, val revision: Int, val createdAt: Long, val updatedAt: Long, val archived: Boolean? = null,
    val calibrations: List<Calibration>, val preferred: List<PreferredSetting>? = null) {
    /** The calibration with the newest `at` (ties: higher rev); an imported older revision appended later never becomes current. */
    val current get() = calibrations.maxWith(compareBy<Calibration>({ it.at }, { it.rev }))
    fun calibration(rev: Int) = calibrations.firstOrNull { it.rev == rev }
}

/** An estimated grind size. basis model (the catalog curve) or personal (the user's points). */
data class Estimate(val um: Double, val basis: String, val extrapolated: Boolean, val confidence: String)

/** µm behind a physical [reading] on calibration [c]; null outside the range, below the model's zero or with no curve. */
fun calibratedUm(g: Grinder, c: Calibration, reading: Double): Estimate? {
    if (!reading.isFinite() || reading < 0 || maxStep(g)?.let { reading > it } == true) return null
    val pts = c.points.orEmpty()
    val off = c.zeroOffset ?: 0
    if (pts.size >= 2) {
        interpolate(pts, reading)?.let { return Estimate(it, "personal", false, "medium") }
        val (a, b) = if (reading < pts.first().step) pts[0] to pts[1] else pts[pts.size - 2] to pts.last()
        val um = a.um + (reading - a.step) * (b.um - a.um) / (b.step - a.step)
        return if (um <= 0) null else Estimate(um, "personal", true, "low")
    }
    val model = modelConfidence(g) ?: return null
    val um = umAt(g, reading - off) ?: return null
    if (pts.size == 1) {
        val at = umAt(g, (pts[0].step - off).toDouble()) ?: return null
        val shifted = um + pts[0].um - at
        val extrapolated = reading != pts[0].step.toDouble()
        return if (shifted <= 0) null else Estimate(shifted, "personal", extrapolated, if (extrapolated) "low" else minConfidence(model, "medium"))
    }
    return if (um <= 0) null else Estimate(um, "model", false, model)
}

data class CalStep(val step: Int, val clamped: String?, val extrapolated: Boolean)

/** The reading for a µm value on calibration [c], half-up, clamped to 0..maxStep; null with no curve. */
fun calibratedStep(g: Grinder, c: Calibration, um: Double): CalStep? {
    if (!um.isFinite() || um <= 0) return null
    val max = maxStep(g)
    val pts = c.points.orEmpty()
    val off = c.zeroOffset ?: 0
    fun clamp(raw: Int, flag: String?, extrapolated: Boolean) = when {
        raw < 0 -> CalStep(0, "low", extrapolated)
        max != null && raw > max -> CalStep(max, "high", extrapolated)
        else -> CalStep(raw, flag, extrapolated)
    }
    if (pts.size >= 2) {
        val outside = um < pts.first().um || um > pts.last().um
        val (a, b) = when {
            um < pts.first().um -> pts[0] to pts[1]
            um > pts.last().um -> pts[pts.size - 2] to pts.last()
            else -> pts.indexOfLast { it.um <= um }.coerceAtMost(pts.size - 2).let { pts[it] to pts[it + 1] }
        }
        return clamp(Math.round(a.step + (um - a.um) * (b.step - a.step) / (b.um - a.um)).toInt(), null, outside)
    }
    if (modelConfidence(g) == null) return null
    val shift = if (pts.size == 1) pts[0].um - (umAt(g, (pts[0].step - off).toDouble()) ?: return null) else 0.0
    val model = stepFor(g, um - shift) ?: return null
    return clamp(model.step + off, model.clamped, pts.size == 1 && um != pts[0].um)
}

data class Carry(val step: Int, val label: String, val exact: Boolean, val clamped: String?)

/** The reading on the current revision that matches [step] of revision [fromRev]; null when unknown or not estimable. */
fun carry(g: Grinder, instance: GrinderInstance, fromRev: Int, step: Int): Carry? {
    val old = instance.calibration(fromRev) ?: return null
    val now = instance.current
    if (old.points.isNullOrEmpty() && now.points.isNullOrEmpty() &&
        instance.calibrations.none { it.rev > fromRev && (it.reason == "burrs" || !it.points.isNullOrEmpty()) }) {
        val raw = step - (old.zeroOffset ?: 0) + (now.zeroOffset ?: 0)
        val max = maxStep(g)
        val s = when { raw < 0 -> StepFor(0, "low"); max != null && raw > max -> StepFor(max, "high"); else -> StepFor(raw, null) }
        return Carry(s.step, grindLabel(s.step, g), true, s.clamped)
    }
    val um = calibratedUm(g, old, step.toDouble()) ?: return null
    val s = calibratedStep(g, now, um.um) ?: return null
    return Carry(s.step, grindLabel(s.step, g), false, s.clamped)
}

/** Repeat: the entry's physical grinder, while it is in use and still the recorded model (a snapshot records only the model id). */
fun repeatInstance(entry: JournalEntry?, model: String?, instances: List<GrinderInstance>): String? =
    entry?.grinderInstanceId?.takeIf { id -> instances.any { it.id == id && it.archived != true && it.model == (model ?: entry.grinderId) } }

fun newGrinderInstance(id: String, model: Grinder, name: String, now: Long, legacy: Boolean) =
    GrinderInstance(id, model.id, name, legacy = legacy.takeIf { it }, revision = 1, createdAt = now, updatedAt = now,
        calibrations = listOf(Calibration(1, now, zeroOffset = 0)))

/** Appends rev = last + 1; earlier revisions never change. */
fun recalibrate(i: GrinderInstance, zeroOffset: Int?, points: List<CalPoint>?, note: String?, now: Long) =
    i.copy(revision = i.revision + 1, updatedAt = now,
        calibrations = i.calibrations + Calibration(i.calibrations.size + 1, now, zeroOffset, points?.ifEmpty { null }, note = note?.ifBlank { null }))

/** Changes revision/updatedAt only when a field changes; other burrs append a revision (last zeroOffset, no points, reason burrs). */
fun editGrinder(i: GrinderInstance, now: Long, name: String = i.name, burrs: String? = i.burrs, notes: String? = i.notes,
    legacy: Boolean? = i.legacy, preferred: List<PreferredSetting>? = i.preferred): GrinderInstance {
    val next = i.copy(name = name, burrs = burrs, notes = notes, legacy = legacy, preferred = preferred)
    if (next == i) return i
    val cals = if (burrs != i.burrs) i.calibrations + Calibration(i.calibrations.size + 1, now, i.current.zeroOffset, reason = "burrs") else i.calibrations
    return next.copy(revision = i.revision + 1, updatedAt = now, calibrations = cals)
}

/** Pins [step] (a reading on revision [rev]) as this grinder's setting for [method]; one per method. */
fun pinPreferred(i: GrinderInstance, method: String, step: Int, rev: Int, now: Long) =
    editGrinder(i, now, preferred = i.preferred.orEmpty().filter { it.method != method } + PreferredSetting(method, step, rev))

/** Never changes revision or calibrations. */
fun archiveGrinder(i: GrinderInstance, archived: Boolean, now: Long) = i.copy(archived = archived, updatedAt = now)

private fun instanceSchemaOk(i: GrinderInstance) = i.id.startsWith("grinder-") && i.id.length > 8 && i.model.isNotEmpty() &&
    i.name.isNotEmpty() && i.revision >= 1 && i.createdAt >= 0 && i.updatedAt >= 0 && i.calibrations.isNotEmpty() &&
    i.calibrations.all { c -> c.rev >= 1 && c.at >= 0 && (c.reason == null || c.reason in listOf("calibration", "burrs")) &&
        c.points.orEmpty().all { it.step >= 0 && it.um > 0 } } &&
    i.preferred.orEmpty().all { it.method.isNotEmpty() && it.step >= 0 && it.rev >= 1 }

/** An instance at a read boundary (types and schema limits; unknown fields dropped); null = refused by the schema. */
fun readGrinderInstance(raw: JsonElement): GrinderInstance? = runCatching {
    require(strictTypes(GrinderInstance.serializer().descriptor, raw))
    json.decodeFromJsonElement<GrinderInstance>(raw).takeIf(::instanceSchemaOk)
}.getOrNull()

fun validGrinderInstance(i: GrinderInstance): List<String> {
    val e = sortedSetOf<String>()
    if (i.name.isBlank()) e += "name"
    if (i.calibrations.map { it.rev } != (1..i.calibrations.size).toList()) e += "calibrationRev"
    if (i.calibrations.any { c -> c.points.orEmpty().zipWithNext().any { (a, b) -> b.step <= a.step || b.um <= a.um } }) e += "pointsOrder"
    if (i.preferred.orEmpty().any { p -> i.calibrations.none { it.rev == p.rev } }) e += "preferredRev"
    return e.toList()
}

data class RevConflict(val id: String, val rev: Int)
data class CalibrationRemap(val id: String, val fromRev: Int, val toRev: Int)
data class GrinderMerge(val instances: List<GrinderInstance>, val rejected: Int, val legacyCleared: List<String>, val conflicts: List<RevConflict>,
    val added: Int = 0, val remapped: List<CalibrationRemap> = emptyList())

/** Winner by revision then updatedAt for metadata; conflicting imported calibrations are appended and references remapped. */
fun mergeGrinderInstances(existing: List<GrinderInstance>, imported: List<JsonElement>): GrinderMerge {
    val out = existing.associateByTo(linkedMapOf()) { it.id }
    var rejected = 0
    var added = 0
    val conflicts = mutableListOf<RevConflict>()
    val remapped = mutableListOf<CalibrationRemap>()
    for (raw in imported) {
        val i = readGrinderInstance(raw)?.takeIf { validGrinderInstance(it).isEmpty() }
        val old = i?.let { out[it.id] }
        when {
            i == null -> rejected++
            old == null -> { out[i.id] = i; added++ }
            else -> {
                val winner = if (i.revision > old.revision || i.revision == old.revision && i.updatedAt > old.updatedAt) i else old
                val cals = old.calibrations.toMutableList()
                val revisions = mutableMapOf<Int, Int>()
                for (c in i.calibrations) {
                    val same = cals.firstOrNull { it == c } ?: cals.firstOrNull { it.copy(rev = 0) == c.copy(rev = 0) }
                    val rev = same?.rev ?: (cals.size + 1)
                    if (same == null) {
                        if (old.calibrations.any { it.rev == c.rev }) conflicts += RevConflict(i.id, c.rev)
                        cals += c.copy(rev = rev)
                    }
                    revisions[c.rev] = rev
                    if (rev != c.rev) remapped += CalibrationRemap(i.id, c.rev, rev)
                }
                val preferred = if (winner === i) i.preferred?.map { it.copy(rev = revisions.getValue(it.rev)) } else winner.preferred
                out[i.id] = if (cals == winner.calibrations && preferred == winner.preferred) winner
                    else winner.copy(calibrations = cals, preferred = preferred, revision = maxOf(i.revision, old.revision) + 1, updatedAt = maxOf(i.updatedAt, old.updatedAt))
            }
        }
    }
    val legacyModels = mutableSetOf<String>()
    val cleared = mutableListOf<String>()
    val instances = out.values.map { i ->
        if (i.legacy != true) i
        else if (legacyModels.add(i.model)) i
        else { cleared += i.id; i.copy(legacy = false) }
    }
    return GrinderMerge(instances, rejected, cleared, conflicts, added, remapped)
}

/** Only new imported entries are remapped; an existing journal id always keeps its calibration. */
fun GrinderMerge.remapJournal(entries: List<JournalEntry>, existingIds: Set<String>): List<JournalEntry> = entries.map { e ->
    val r = remapped.firstOrNull { it.id == e.grinderInstanceId && it.fromRev == e.calibrationRev }
    if (e.id in existingIds || r == null) e else e.copy(calibrationRev = r.toRev)
}

/** Called after recipe validation, before any store is changed. */
fun importGrinders(raw: String, existing: List<GrinderInstance>): GrinderMerge {
    val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrElse { throw FileError("invalid") }
    val list = root["grinders"]?.takeUnless { it is JsonNull } ?: return GrinderMerge(existing, 0, emptyList(), emptyList())
    if (list !is JsonArray) throw FileError("invalid")
    return mergeGrinderInstances(existing, list)
}

/** Temp file and rename keep the previous list intact if a write fails. */
class GrinderStore(private val file: File) {
    private val temp get() = File(file.parentFile, "${file.name}.tmp")
    fun write(instances: List<GrinderInstance>) {
        require(instances.distinctBy { it.id }.size == instances.size && instances.all { validGrinderInstance(it).isEmpty() })
        try {
            FileOutputStream(temp).use { out ->
                out.write(json.encodeToString(instances).toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            check(temp.renameTo(file)) { "Grinders rename failed" }
        } finally { temp.delete() }
    }

    /** Damage is backed up once, then replaced by the cleaned list. */
    fun load(): Pair<List<GrinderInstance>, Boolean> {
        if (!file.exists()) return emptyList<GrinderInstance>() to false
        val raw = runCatching { json.parseToJsonElement(file.readText()) as JsonArray }.getOrNull()
        val merged = mergeGrinderInstances(emptyList(), raw.orEmpty())
        val damaged = raw == null || merged.rejected > 0 || merged.instances.size != raw.size || merged.legacyCleared.isNotEmpty()
        if (damaged) {
            val backup = File.createTempFile("${file.name}.damaged.", ".json", file.parentFile)
            file.copyTo(backup, overwrite = true)
            write(merged.instances)
        }
        return merged.instances to damaged
    }
}

/** What a journal entry stores at brew start: the model id, the name, and with an instance its id and current revision. */
data class GrinderRef(val grinderId: String?, val grinderName: String?, val grinderInstanceId: String? = null, val calibrationRev: Int? = null)

fun grinderRef(grinders: List<Grinder>, instances: List<GrinderInstance>, id: String?): GrinderRef {
    instances.firstOrNull { it.id == id }?.let { return GrinderRef(it.model, it.name, it.id, it.current.rev) }
    val g = grinders.firstOrNull { it.id == id } ?: return GrinderRef(null, null)
    return GrinderRef(g.id, g.name)
}

/** The burrs a new entry records: the instance's text, only while its current revision is the entry's (a burrs edit appends a revision). */
fun JournalEntry.withBurrs(instances: List<GrinderInstance>): JournalEntry {
    val i = instances.firstOrNull { it.id == grinderInstanceId } ?: return this
    return if (grinderBurrs == null && calibrationRev == i.current.rev) copy(grinderBurrs = i.burrs?.takeIf { it.isNotBlank() }) else this
}

/** The model behind an owned id (catalog id or instance id); null for an unknown id or an unknown model. */
fun modelOf(grinders: List<Grinder>, instances: List<GrinderInstance>, id: String?): Grinder? =
    grinders.firstOrNull { it.id == id } ?: instances.firstOrNull { it.id == id }?.let { i -> grinders.firstOrNull { it.id == i.model } }

/** A recipe's grindUm as settings on [g] read through calibration [cal] (null = the model), with the estimated grind size behind them. */
data class GrindAdvice(val lo: Int, val hi: Int, val um: List<Double>?, val basis: String?, val confidence: String?, val extrapolated: Boolean)

fun grindAdvice(g: Grinder, cal: Calibration?, grindUm: List<Number>): GrindAdvice? {
    val c = cal ?: Calibration(1, 0)
    val lo = calibratedStep(g, c, grindUm[0].toDouble())?.step ?: return null
    val hi = calibratedStep(g, c, grindUm[1].toDouble())?.step ?: return null
    val a = calibratedUm(g, c, lo.toDouble())
    val b = calibratedUm(g, c, hi.toDouble())
    if (a == null || b == null) return GrindAdvice(lo, hi, null, null, null, false)
    return GrindAdvice(lo, hi, listOf(a.um, b.um), if (a.basis == "personal" || b.basis == "personal") "personal" else "model",
        minConfidence(a.confidence, b.confidence), a.extrapolated || b.extrapolated)
}

/** grindSuggestions on a calibration (an instance's reading); the model's when [cal] is null. */
fun calibratedSuggestions(grindUm: List<Double>, g: Grinder, cal: Calibration?): List<Int> =
    if (cal == null) grindSuggestions(grindUm, g) else grindAdvice(g, cal, grindUm)?.let { spreadSettings(it.lo, it.hi) }.orEmpty()

// --- Observed personal range (GRIND-004) ---------------------------------------------------------------------------------------

data class ObservedQuery(val grinderId: String, val instanceId: String? = null, val calibrationRev: Int? = null, val method: String,
    val recipeId: String, val beanId: String? = null)

data class Observed(val level: String?, val n: Int, val needed: Int = 3, val median: Double? = null, val q1: Double? = null, val q3: Double? = null,
    val lo: Int? = null, val hi: Int? = null, val labels: List<String>? = null, val dose: List<Double>? = null, val confidence: String? = null,
    val entries: List<String> = emptyList())

private fun quantile(sorted: List<Int>, p: Double): Double {
    val h = (sorted.size - 1) * p
    val i = kotlin.math.floor(h).toInt()
    return if (i + 1 >= sorted.size) sorted[i].toDouble() else sorted[i] + (h - i) * (sorted[i + 1] - sorted[i])
}

/** Rated (4–5) brews of one grinder, revision and method; the first level with 3 observations gives the range. Never a recommendation. */
fun observedRange(grinders: List<Grinder>, instances: List<GrinderInstance>, beans: List<Bean>, entries: List<JournalEntry>, q: ObservedQuery): Observed {
    val g = grinders.firstOrNull { it.id == q.grinderId } ?: return Observed(null, 0)
    val inst = q.instanceId?.let { id -> instances.firstOrNull { it.id == id } ?: return Observed(null, 0) }
    val rev = q.calibrationRev ?: inst?.current?.rev
    val pool = entries.filter { e -> e.grinderId == q.grinderId && e.method == q.method && (e.rating ?: 0) >= 4 &&
        if (inst == null) e.grinderInstanceId == null
        else e.grinderInstanceId == inst.id && e.calibrationRev == rev || e.grinderInstanceId == null && inst.legacy == true && rev == 1
    }.mapNotNull { e -> parseSetting(g, e.grind)?.let { e to it } }
    val roastOf = { id: String? -> id?.let { b -> beans.firstOrNull { it.id == b }?.roast } }
    val roast = roastOf(q.beanId)
    val levels = listOfNotNull(
        q.beanId?.let { b -> "bean" to { e: JournalEntry -> e.recipeId == q.recipeId && e.beanId == b } },
        roast?.let { r -> "recipe-roast" to { e: JournalEntry -> e.recipeId == q.recipeId && roastOf(e.beanId) == r } },
        "recipe" to { e: JournalEntry -> e.recipeId == q.recipeId },
        roast?.let { r -> "method-roast" to { e: JournalEntry -> roastOf(e.beanId) == r } },
        "method" to { _: JournalEntry -> true })
    for ((level, match) in levels) {
        val obs = pool.filter { match(it.first) }
        if (obs.size < 3) continue
        val steps = obs.map { it.second }.sorted()
        val q1 = quantile(steps, 0.25); val q3 = quantile(steps, 0.75)
        val lo = Math.round(q1).toInt(); val hi = Math.round(q3).toInt()
        val n = obs.size
        val confidence = when {
            n < 5 -> "low"
            n >= 10 && level in listOf("bean", "recipe-roast", "recipe") && hi - lo <= 2 -> "high"
            else -> "medium"
        }
        return Observed(level, n, 3, quantile(steps, 0.5), q1, q3, lo, hi, listOf(grindLabel(lo, g), grindLabel(hi, g)),
            listOf(obs.minOf { it.first.dose }, obs.maxOf { it.first.dose }), confidence, obs.map { it.first.id })
    }
    return Observed(null, pool.size)
}

// --- Converter (GRIND-005) -----------------------------------------------------------------------------------------------------

data class Conversion(val um: List<Long>, val steps: List<Int>, val labels: List<String>, val confidence: String)
data class ConvertResult(val result: Conversion?, val reasons: List<String>)

private val NO_ESTIMATE = ConvertResult(null, listOf("no-estimate"))

private fun curveConfidence(g: Grinder, c: Calibration?): String? {
    val n = c?.points.orEmpty().size
    return when {
        n >= 2 -> "medium"
        n == 1 -> modelConfidence(g)?.let { "low" }
        else -> modelConfidence(g)
    }
}

/** An approximate range on [toId] for [step] of [fromId], never one number; nothing is applied automatically. */
fun convertGrind(grinders: List<Grinder>, fromId: String, step: Int, fromCal: Calibration?, toId: String, toCal: Calibration?): ConvertResult {
    val src = grinders.firstOrNull { it.id == fromId } ?: return NO_ESTIMATE
    val dst = grinders.firstOrNull { it.id == toId } ?: return NO_ESTIMATE
    fun at(x: Double) = if (fromCal != null) calibratedUm(src, fromCal, x)
        else umAt(src, x)?.let { Estimate(it, "model", false, modelConfidence(src)!!) }
    val a = at(maxOf(step - 0.5, 0.0)) ?: return NO_ESTIMATE
    val b = at(minOf(step + 0.5, maxStep(src)?.toDouble() ?: Double.MAX_VALUE)) ?: return NO_ESTIMATE
    val mid = at(step.toDouble()) ?: return NO_ESTIMATE
    val target = curveConfidence(dst, toCal) ?: return NO_ESTIMATE
    val reasons = sortedSetOf("burr-geometry")
    var confidence = minConfidence(a.confidence, b.confidence, mid.confidence, target)
    if (src.measure == null || dst.measure == null) { confidence = "low"; reasons += "measure-unknown" }
    else if (src.measure != dst.measure) { confidence = "low"; reasons += "measure-differs" }
    if (!src.verified || !dst.verified) reasons += "unverified"
    if (a.extrapolated || b.extrapolated) reasons += "extrapolated"
    val w = when (confidence) { "high" -> 0.05; "medium" -> 0.10; else -> 0.20 }
    val ends = listOf(a.um * (1 - w), b.um * (1 + w))
    val steps = ends.map { um ->
        if (toCal != null) calibratedStep(dst, toCal, um)?.let {
            if (it.extrapolated) reasons += "extrapolated"
            StepFor(it.step, it.clamped)
        } else stepFor(dst, um)
    }
    if (steps.any { it == null }) return NO_ESTIMATE
    if (steps.any { it!!.clamped != null }) reasons += "clamped"
    val s = steps.map { it!!.step }
    return ConvertResult(Conversion(ends.map { Math.round(it) }, s, s.map { grindLabel(it, dst) }, confidence), reasons.toList())
}
