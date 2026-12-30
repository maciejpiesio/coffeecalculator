package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.FileOutputStream

// Water Lab (1.15.0), docs/superpowers/specs/2026-12-28-water-lab.md. Mirrors web/src/lib/water.ts.
// Vectors: shared/test-vectors/water-base.json, water-blend.json, water-units.json, water-profile.json, water-brew.json.
// Every hardness value is ppm as CaCO3; other units exist only on screen.

@Serializable
data class WaterHardness(val gh: Double, val kh: Double)

@Serializable
data class BaseWater(val kind: String, val name: String? = null, val gh: Double, val kh: Double, val tds: Double? = null, val basis: String? = null)

@Serializable
data class WaterSalts(val hardness: String, val buffer: String)
val DEFAULT_SALTS = WaterSalts("MgSO4_7H2O", "NaHCO3")

@Serializable
data class WaterConcentrates(val hardness: Double, val buffer: Double)
val DEFAULT_CONC = WaterConcentrates(1000.0, 1000.0)

@Serializable
data class WaterBlend(val with: BaseWater, val fractionBase: Double? = null)

@Serializable
data class WaterProfile(
    val id: String, val name: String, val revision: Int, val createdAt: Long, val updatedAt: Long,
    val archived: Boolean? = null, val from: String? = null, val notes: String? = null,
    val base: BaseWater, val target: WaterHardness, val method: String,
    val salts: WaterSalts, val concentrates: WaterConcentrates, val liters: Double,
    val blend: WaterBlend? = null,
)

/** JournalEntry.waterSnapshot (revision 7): the water a brew was planned with, never edited after the save. */
@Serializable
data class WaterSnapshot(
    val version: Int = 1, val profileId: String, val builtin: Boolean, val revision: Int, val name: String,
    val method: String? = null, val base: BaseWater, val target: WaterHardness, val result: WaterHardness,
    val blend: WaterBlend? = null,
    val composition: WaterComposition? = null,
)

@Serializable
data class WaterComposition(
    val base: BaseWater, val baseGramsPerLitre: Double,
    val salts: WaterSalts? = null, val concentrates: WaterConcentrates? = null,
    val gramsPerLitre: WaterConcentrates? = null,
)

val DISTILLED = BaseWater("distilled", gh = 0.0, kh = 0.0)
val BASE_KINDS = listOf("distilled", "ro", "filtered", "bottled", "custom")
val BASES = listOf("measured", "label", "estimate")
val WATER_METHODS = listOf("concentrate", "direct", "blend")

/** The one salt table: axis, mol per mol CaCO3 equivalent, and the ions it adds (mol of ion per mol CaCO3 eq.). */
data class Salt(val id: String, val axis: String, val k: Int, val ions: Map<String, Int>)

val SALTS = listOf(
    Salt("MgSO4_7H2O", "hardness", 1, mapOf("Mg" to 1, "SO4" to 1)),
    Salt("CaCl2_2H2O", "hardness", 1, mapOf("Ca" to 1, "Cl" to 2)),
    Salt("NaHCO3", "buffer", 2, mapOf("Na" to 2, "HCO3" to 2)),
    Salt("KHCO3", "buffer", 2, mapOf("K" to 2, "HCO3" to 2)),
)
fun salt(id: String) = SALTS.first { it.id == id }
fun saltsFor(axis: String) = SALTS.filter { it.axis == axis }.map { it.id }

data class WaterPlan(
    val status: String, val errors: List<String> = emptyList(),
    /** concentrate method: grams of each 1000 ppm (or stronger) bottle; direct: null. */
    val concentrateG: WaterConcentrates? = null,
    /** direct method: grams of each salt; concentrate: null. */
    val saltG: WaterConcentrates? = null,
    val baseG: Double = 0.0, val distilledG: Double = 0.0, val result: WaterHardness? = null, val dilution: Dilution? = null,
)
data class Dilution(val axis: String, val baseFraction: Double)

data class Blend(val gh: Double, val kh: Double, val aG: Double, val bG: Double)
data class BlendSolve(val status: String, val fractionA: Double, val blend: Blend, val perAxis: Pair<Double?, Double?>, val outOfRange: List<Pair<String, String>>)

data class Measure(val steps: Long, val value: Double, val level: String)
data class Advice(val direct: Pair<String, String>, val offerConcentrate: Boolean, val concentrate: Pair<String, String>?)

@Serializable
data class SpecRange(val min: Double? = null, val max: Double? = null)

/** "My machine's water spec" (pref water.machine): user numbers only, never exported. */
@Serializable
data class MachineSpec(val gh: SpecRange? = null, val kh: SpecRange? = null, val chloride: SpecRange? = null)
data class MachineRow(val param: String, val value: Double, val min: Double?, val max: Double?, val status: String, val basis: String? = null)

fun copySuffix(lang: String) = if (lang == "pl") " (kopia)" else " (copy)"

/** Largest source share with nonnegative stocks and top-up: d = 1 - targetLoad - f * (1 - baseLoad). */
private fun concentrateBase(base: BaseWater, target: WaterHardness, conc: WaterConcentrates): Double? {
    val space = 1 - target.gh / conc.hardness - target.kh / conc.buffer
    val slope = 1 - base.gh / conc.hardness - base.kh / conc.buffer
    var f = minOf(1.0, if (base.gh > 0) target.gh / base.gh else Double.POSITIVE_INFINITY, if (base.kh > 0) target.kh / base.kh else Double.POSITIVE_INFINITY)
    if (slope > 0) f = minOf(f, space / slope)
    return if (f < -1e-12 || space - f * slope < -1e-12) null else maxOf(0.0, f)
}

/** Shared checks of prepareWater and validWaterProfile; codes sorted. */
fun waterErrors(base: BaseWater, target: WaterHardness, method: String, liters: Double?, conc: WaterConcentrates, blend: WaterBlend? = null): List<String> {
    val e = sortedSetOf<String>()
    val ppm = listOfNotNull(base.gh, base.kh, target.gh, target.kh, blend?.with?.gh, blend?.with?.kh)
    if (ppm.any { !it.isFinite() || it < 0 || it > 1000 }) e += "ppm"
    if (base.kind == "distilled" && (base.gh != 0.0 || base.kh != 0.0) || blend?.with?.let { it.kind == "distilled" && (it.gh != 0.0 || it.kh != 0.0) } == true) e += "distilledNotZero"
    if (liters == null || !liters.isFinite() || liters < 0.05 || liters > 100) e += "batch"
    val strengthOk = listOf(conc.hardness, conc.buffer).all { it.isFinite() && it in 100.0..10000.0 }
    if (!strengthOk) e += "concentrate"
    if (method == "concentrate" && strengthOk && "ppm" !in e && concentrateBase(base, target, conc) == null) e += "concentrateFull"
    if (method == "blend" && blend == null) e += "blendMissing"
    if (method != "blend" && blend != null) e += "blendUnexpected"
    if (blend?.fractionBase?.let { !it.isFinite() || it < 0 || it > 1 } == true) e += "fraction"
    return e.toList()
}

class WaterLab(private val molarMass: Map<String, Double>) {
    private fun m(id: String) = molarMass.getValue(id)
    private val caco3 = m("CaCO3")

    /** Salt topped up with distilled water to 1000 g finished 1000 ppm concentrate (≈ 1 L; 1.14 saltPerLitre). */
    fun spl(id: String) = 1000 / caco3 * salt(id).k * m(id) / 1000

    /** WATER-002: exact mass balance; the base is diluted when an axis is above its target. */
    fun prepareWater(base: BaseWater, target: WaterHardness, method: String, liters: Double?,
        conc: WaterConcentrates = DEFAULT_CONC, salts: WaterSalts = DEFAULT_SALTS): WaterPlan {
        val errors = waterErrors(base, target, method, liters, conc)
        if (errors.isNotEmpty() || liters == null || method == "blend") return WaterPlan("invalid", errors.ifEmpty { listOf("blendMissing") })
        val w = 1000 * liters
        val (g0, k0, gt, kt) = listOf(base.gh, base.kh, target.gh, target.kh)
        val direct = method == "direct"
        val limits = listOf("gh" to (if (g0 > 0) w * gt / g0 else Double.POSITIVE_INFINITY), "kh" to (if (k0 > 0) w * kt / k0 else Double.POSITIVE_INFINITY))
        val bMax = limits.minOf { it.second }
        val b = if (direct) minOf(w, bMax) else w * concentrateBase(base, target, conc)!!
        val addH = maxOf(0.0, w * gt - b * g0)
        val addB = maxOf(0.0, w * kt - b * k0)
        val h = if (direct) 0.0 else addH / conc.hardness
        val bf = if (direct) 0.0 else addB / conc.buffer
        val distilledG = maxOf(0.0, w - b - h - bf)
        val dilute = distilledG > 1e-9 * w
        val dilution = if (!dilute) null else {
            val axes = limits.filter { abs(it.second - b) <= 1e-9 * maxOf(1.0, w) }.map { it.first }
            Dilution(if (axes.size == 2) "both" else axes.first(), b / w)
        }
        return if (direct) {
            val salt = WaterConcentrates(addH / 1000 * spl(salts.hardness) / 1000, addB / 1000 * spl(salts.buffer) / 1000)
            WaterPlan(if (dilute) "dilute" else "ok", saltG = salt, baseG = b, distilledG = distilledG,
                result = WaterHardness((b * g0 + addH) / w, (b * k0 + addB) / w), dilution = dilution)
        } else {
            WaterPlan(if (dilute) "dilute" else "ok", concentrateG = WaterConcentrates(h, bf), baseG = b, distilledG = distilledG,
                result = WaterHardness((b * g0 + h * conc.hardness) / w, (b * k0 + bf * conc.buffer) / w), dilution = dilution)
        }
    }

    /** Salt for a bottle topped up to [liters] * 1000 g finished concentrate at [ppm]. */
    fun concentrateSalt(id: String, ppm: Double, liters: Double) = spl(id) * ppm / 1000 * liters

    /** The smallest bottle, in 0.1 L steps, whose salt weighs ok on [scale]. */
    fun minConcentrateL(id: String, ppm: Double, scale: Double) =
        kotlin.math.ceil(10 * scale / concentrateSalt(id, ppm, 0.1) - 1e-9) / 10

    /** WATER-005: a bottled-water label (mg/L) to ppm as CaCO3; null when an ion is negative or not a number. */
    fun ionsToPpm(ca: Double, mg: Double, hco3: Double, co3: Double = 0.0): WaterHardness? {
        if (listOf(ca, mg, hco3, co3).any { !it.isFinite() || it < 0 }) return null
        return WaterHardness(ca * caco3 / m("Ca") + mg * caco3 / m("Mg"), hco3 * caco3 / (2 * m("HCO3")) + co3 * caco3 / m("CO3"))
    }

    /** mg/L of the ions the salts add for an added GH/KH, keys sorted; never the whole water's composition. */
    fun addedIons(gh: Double, kh: Double, salts: WaterSalts): Map<String, Double> {
        val out = sortedMapOf<String, Double>()
        for ((ppm, id) in listOf(gh to salts.hardness, kh to salts.buffer))
            for ((ion, n) in salt(id).ions) out[ion] = (out[ion] ?: 0.0) + ppm * n * m(ion) / caco3
        return out
    }

    /** Levels of a direct plan; when a salt is too fine for the scale, the same water as concentrates. */
    fun advice(base: BaseWater, target: WaterHardness, liters: Double, scale: Double, salts: WaterSalts = DEFAULT_SALTS): Advice? {
        val d = prepareWater(base, target, "direct", liters, salts = salts).saltG ?: return null
        val direct = measure(d.hardness, scale).level to measure(d.buffer, scale).level
        val offer = listOf(direct.first, direct.second).any { it == "coarse" || it == "unmeasurable" }
        val c = if (!offer) null else prepareWater(base, target, "concentrate", liters, salts = salts).concentrateG
        return Advice(direct, offer, c?.let { measure(it.hardness, scale).level to measure(it.buffer, scale).level })
    }

    /** WATER-001: profile from a water.json recipe, read as distilled base, concentrate, 1000/1000 ppm, 1 L. */
    fun profileFromBuiltin(r: WaterRecipe, newId: String, now: Long, lang: String) = WaterProfile(
        newId, r.name + copySuffix(lang), 1, now, now, from = r.id, base = DISTILLED, target = WaterHardness(r.gh, r.kh),
        method = "concentrate", salts = DEFAULT_SALTS, concentrates = DEFAULT_CONC, liters = 1.0)

    /** The GH/KH a profile's plan reaches; null when its numbers cannot be made. */
    fun result(p: WaterProfile): WaterHardness? = when (p.method) {
        "blend" -> p.blend?.let { b ->
            val f = b.fractionBase
            if (f != null) blendWater(p.base, b.with, f, p.liters).let { WaterHardness(it.gh, it.kh) }
            else blendFor(p.base, b.with, p.target, p.liters).blend.let { WaterHardness(it.gh, it.kh) }
        }
        else -> prepareWater(p.base, p.target, p.method, p.liters, p.concentrates, p.salts).result
    }

    /** WATER-006: snapshot of a user profile at plan time. */
    fun snapshot(p: WaterProfile): WaterSnapshot {
        val c = composition(p.base, p.target, p.method, p.liters, p.concentrates, p.salts, p.blend)
        val blend = if (p.method == "blend") p.blend?.copy(fractionBase = c?.baseGramsPerLitre?.div(1000)) else null
        return WaterSnapshot(1, p.id, false, p.revision, p.name, p.method, p.base, p.target, result(p) ?: p.target, blend, c)
    }

    /** A built-in is a 1000 ppm concentrate recipe with the default salts on distilled water. */
    fun snapshot(r: WaterRecipe) = WaterSnapshot(1, r.id, true, 0, r.name, null, DISTILLED, WaterHardness(r.gh, r.kh), WaterHardness(r.gh, r.kh),
        composition = WaterComposition(DISTILLED, 1000 - r.gh - r.kh, DEFAULT_SALTS, DEFAULT_CONC, WaterConcentrates(r.gh, r.kh)))

    /** The recorded preparation per litre, before display rounding (water-profile.schema.json composition); null when it cannot be made. */
    fun composition(base: BaseWater, target: WaterHardness, method: String, liters: Double, conc: WaterConcentrates, salts: WaterSalts,
                    blend: WaterBlend?): WaterComposition? {
        if (method == "blend") {
            val b = blend ?: return null
            if (waterErrors(base, target, method, liters, conc, b).isNotEmpty()) return null
            val mix = b.fractionBase?.let { blendWater(base, b.with, it, liters) } ?: blendFor(base, b.with, target, liters).blend
            return WaterComposition(base, mix.aG / liters)
        }
        val plan = prepareWater(base, target, method, liters, conc, salts)
        if (plan.status == "invalid") return null
        return if (method == "direct") plan.saltG?.let { WaterComposition(base, plan.baseG / liters, salts, null, WaterConcentrates(it.hardness / liters, it.buffer / liters)) }
            else plan.concentrateG?.let { WaterComposition(base, plan.baseG / liters, salts, conc, WaterConcentrates(it.hardness / liters, it.buffer / liters)) }
    }
}

private fun abs(x: Double) = kotlin.math.abs(x)

/** WATER-003: achieved blend; batch and A round half-up to 0.1 g below 1 L, whole grams otherwise. */
fun blendWater(a: BaseWater, b: BaseWater, f: Double, liters: Double): Blend {
    val steps = if (liters < 1) 10.0 else 1.0
    // Remove binary noise at half-step ties before half-up rounding.
    val w = Math.round(1000 * liters * steps + 1e-10) / steps
    val aG = Math.round(f * w * steps + 1e-10) / steps
    val bG = Math.round((w - aG) * steps) / steps
    return Blend((aG * a.gh + bG * b.gh) / w, (aG * a.kh + bG * b.kh) / w, aG, bG)
}

/** Least-squares share over the axes where A and B differ, clamped to [0, 1]. */
fun blendFor(a: BaseWater, b: BaseWater, target: WaterHardness, liters: Double): BlendSolve {
    val axes = listOf(Triple(a.gh, b.gh, target.gh), Triple(a.kh, b.kh, target.kh))
    val varying = axes.filter { it.first != it.second }
    val f = if (varying.isEmpty()) 1.0 else (varying.sumOf { (x, y, t) -> (x - y) * (t - y) } / varying.sumOf { (x, y, _) -> (x - y) * (x - y) }).coerceIn(0.0, 1.0)
    val per = axes.map { (x, y, t) -> if (x == y) null else ((t - y) / (x - y)).takeIf { it in -1e-12..1 + 1e-12 } }
    val out = listOf("gh", "kh").zip(axes).mapNotNull { (axis, v) ->
        val (x, y, t) = v
        when { t > maxOf(x, y) + 1 -> axis to "above"; t < minOf(x, y) - 1 -> axis to "below"; else -> null }
    }
    val mix = blendWater(a, b, f, liters)
    val status = when {
        abs(mix.gh - target.gh) <= 1 + 1e-9 && abs(mix.kh - target.kh) <= 1 + 1e-9 -> "ok"
        out.isNotEmpty() -> "outOfRange"
        else -> "conflict"
    }
    return BlendSolve(status, f, mix, per[0] to per[1], out)
}

/** WATER-005: what a scale of [scale] g shows for [grams], and whether that is precise enough. */
fun measure(grams: Double, scale: Double): Measure {
    val steps = Math.round(grams / scale)
    val level = when { grams == 0.0 -> "zero"; grams < scale -> "unmeasurable"; grams < 10 * scale -> "coarse"; else -> "ok" }
    return Measure(steps, steps * scale, level)
}

val SCALES = listOf(1.0, 0.1, 0.01, 0.001)

/** A unit value to ppm as CaCO3 (dh, gpg, mgLCaCO3, ppm). */
fun hardnessToPpm(unit: String, value: Double) = when (unit) { "dh" -> value * 17.848; "gpg" -> value * 17.118; else -> value }

/** One row per parameter the user entered; chloride counts only the salts (basis added). Arithmetic, never a verdict. */
fun machineCheck(water: WaterHardness, added: Map<String, Double>, spec: MachineSpec): List<MachineRow> {
    fun row(param: String, value: Double, r: SpecRange?, basis: String? = null) = r?.let {
        MachineRow(param, value, it.min, it.max, when { it.min != null && value < it.min -> "below"; it.max != null && value > it.max -> "above"; else -> "in" }, basis)
    }
    return listOfNotNull(row("gh", water.gh, spec.gh), row("kh", water.kh, spec.kh), row("chloride", added["Cl"] ?: 0.0, spec.chloride, "added"))
}

// --- Profiles (WATER-001) -------------------------------------------------------------------------------------------------------

/** Schema layer: types, unknown keys (additionalProperties false), enums and bounds; null when refused. */
fun readWaterProfile(raw: JsonElement): WaterProfile? = runCatching {
    require(strictTypes(WaterProfile.serializer().descriptor, raw, WATER_STRICT))
    json.decodeFromJsonElement<WaterProfile>(raw).takeIf { schemaOk(it) }
}.getOrNull()

private val WATER_STRICT = setOf("app.coffeecalc.domain.WaterProfile", "app.coffeecalc.domain.BaseWater", "app.coffeecalc.domain.WaterHardness",
    "app.coffeecalc.domain.WaterSalts", "app.coffeecalc.domain.WaterConcentrates", "app.coffeecalc.domain.WaterBlend", "app.coffeecalc.domain.WaterSnapshot", "app.coffeecalc.domain.WaterComposition")

private fun sourceOk(s: BaseWater) = s.kind in BASE_KINDS && s.gh >= 0 && s.kh >= 0 && (s.tds == null || s.tds >= 0) && (s.basis == null || s.basis in BASES)
private fun hardOk(h: WaterHardness) = h.gh >= 0 && h.kh >= 0

private fun schemaOk(p: WaterProfile) = p.id.startsWith("water-") && p.id.length > 6 && p.name.isNotEmpty() && p.revision >= 1 &&
    p.createdAt >= 0 && p.updatedAt >= 0 && (p.from == null || p.from.isNotEmpty()) && sourceOk(p.base) && hardOk(p.target) &&
    p.method in WATER_METHODS && p.salts.hardness in saltsFor("hardness") && p.salts.buffer in saltsFor("buffer") &&
    p.concentrates.hardness > 0 && p.concentrates.buffer > 0 && p.liters > 0 &&
    (p.blend == null || sourceOk(p.blend.with) && (p.blend.fractionBase == null || p.blend.fractionBase >= 0))

/** Semantic layer after the schema; codes sorted, empty = valid. */
fun validWaterProfile(p: WaterProfile): List<String> =
    (waterErrors(p.base, p.target, p.method, p.liters, p.concentrates, p.blend) + listOfNotNull("name".takeIf { p.name.isBlank() })).sorted()

fun acceptWaterProfile(p: WaterProfile) = schemaOk(p) && validWaterProfile(p).isEmpty()

/** Content = everything except id, revision, createdAt, updatedAt, archived and from. A save with no change returns [p]. */
fun editProfile(p: WaterProfile, edited: WaterProfile, now: Long): WaterProfile {
    val next = edited.copy(id = p.id, revision = p.revision, createdAt = p.createdAt, updatedAt = p.updatedAt, archived = p.archived, from = p.from)
    return if (next == p) p else next.copy(revision = p.revision + 1, updatedAt = now)
}

fun duplicateProfile(p: WaterProfile, newId: String, now: Long, lang: String) =
    p.copy(id = newId, name = p.name + copySuffix(lang), revision = 1, createdAt = now, updatedAt = now, from = p.id, archived = null)

/** Only archived and updatedAt change; the revision stays, so a journal snapshot still counts as the same water. */
fun archiveProfile(p: WaterProfile, archived: Boolean, now: Long) =
    if ((p.archived == true) == archived) p else p.copy(archived = archived.takeIf { it }, updatedAt = now)

/** Active profiles by createdAt, then id (the built-ins come first on screen). */
fun activeProfiles(ps: List<WaterProfile>) = ps.filter { it.archived != true }.sortedWith(compareBy<WaterProfile> { it.createdAt }.thenBy { it.id })
fun archivedProfiles(ps: List<WaterProfile>) = ps.filter { it.archived == true }.sortedWith(compareBy<WaterProfile> { it.createdAt }.thenBy { it.id })

data class WaterMerge(val profiles: List<WaterProfile>, val added: Int, val replaced: Int, val kept: Int, val rejected: Int)

/** Import: a higher revision, or the same one with a newer updatedAt, replaces; never deletes; new ids appended in file order. */
fun mergeWaterProfiles(existing: List<WaterProfile>, imported: List<JsonElement>): WaterMerge {
    val out = existing.associateByTo(linkedMapOf()) { it.id }
    var added = 0; var replaced = 0; var kept = 0; var rejected = 0
    for (raw in imported) {
        val p = readWaterProfile(raw)?.takeIf { validWaterProfile(it).isEmpty() }
        val old = p?.let { out[it.id] }
        when {
            p == null -> rejected++
            old == null -> { out[p.id] = p; added++ }
            p.revision > old.revision || p.revision == old.revision && p.updatedAt > old.updatedAt -> { out[p.id] = p; replaced++ }
            else -> kept++
        }
    }
    return WaterMerge(out.values.toList(), added, replaced, kept, rejected)
}

/** Selection: a built-in or profile id; unknown or archived falls back to [fallback]. */
fun pickWater(id: String?, builtins: List<WaterRecipe>, profiles: List<WaterProfile>, fallback: String?): String? =
    id?.takeIf { i -> builtins.any { it.id == i } || profiles.any { it.id == i && it.archived != true } } ?: fallback

// --- Brew integration (WATER-006) -----------------------------------------------------------------------------------------------

/** Schema layer of a supplied snapshot (unknown keys dropped first, as for brewSnapshot). */
fun readWaterSnapshot(raw: JsonElement): WaterSnapshot? = runCatching {
    val clean = known(WaterSnapshot.serializer().descriptor, raw, WATER_STRICT)
    require(strictTypes(WaterSnapshot.serializer().descriptor, clean, WATER_STRICT))
    json.decodeFromJsonElement<WaterSnapshot>(clean).takeIf { validWaterSnapshot(it) }
}.getOrNull()

fun validWaterSnapshot(s: WaterSnapshot) = s.version == 1 && s.profileId.isNotEmpty() && s.revision >= 0 && snapshotSourceOk(s.base) &&
    hardOk(s.target) && hardOk(s.result) && listOf(s.base.gh, s.base.kh, s.target.gh, s.target.kh, s.result.gh, s.result.kh).all { it.isFinite() } &&
    (s.method == null || s.method in WATER_METHODS) && (s.blend == null || snapshotSourceOk(s.blend.with) &&
        (s.blend.fractionBase == null || s.blend.fractionBase.isFinite() && s.blend.fractionBase >= 0)) && compositionOk(s)

private fun snapshotSourceOk(s: BaseWater) = sourceOk(s) && listOfNotNull(s.gh, s.kh, s.tds).all { it.isFinite() }

/** Direct preparation uses the writer's dilute-solution approximation; absent composition remains legacy evidence. */
private fun compositionOk(s: WaterSnapshot): Boolean {
    val c = s.composition ?: return true
    if (c.base.kind != s.base.kind || c.base.basis != s.base.basis ||
        listOf(c.base.gh to s.base.gh, c.base.kh to s.base.kh, c.base.tds to s.base.tds).any { (a, b) ->
            if (a == null || b == null) a != b else abs(a - b) > 1e-9
        }) return false
    if (!snapshotSourceOk(c.base) || !c.baseGramsPerLitre.isFinite() || c.baseGramsPerLitre < 0) return false
    val salts = c.salts
    if (salts != null && (salts.hardness !in saltsFor("hardness") || salts.buffer !in saltsFor("buffer"))) return false
    val conc = c.concentrates
    if (conc != null && listOf(conc.hardness, conc.buffer).any { !it.isFinite() || it <= 0 }) return false
    val g = c.gramsPerLitre
    if (g != null && listOf(g.hardness, g.buffer).any { !it.isFinite() || it < 0 }) return false
    if (s.method == "blend") {
        val f = s.blend?.fractionBase ?: return false
        return f <= 1 && salts == null && conc == null && g == null && abs(c.baseGramsPerLitre - 1000 * f) <= 1e-9
    }
    return salts != null && g != null && (if (s.method == "direct") conc == null else conc != null) &&
        (if (s.method == "direct") c.baseGramsPerLitre <= 1000 + 1e-9 && g.hardness + g.buffer <= 50
        else c.baseGramsPerLitre + g.hardness + g.buffer <= 1000 + 1e-9)
}

private fun r1(x: Double) = Math.round(x * 10) / 10.0

/** The rows diffEntries appends: profile identity, then rounded GH/KH. Absent and null are equal. */
fun waterDiff(a: WaterSnapshot?, b: WaterSnapshot?): List<EntryDiff> {
    fun id(s: WaterSnapshot?): JsonElement = s?.let { JsonObject(mapOf("name" to JsonPrimitive(it.name), "revision" to JsonPrimitive(it.revision))) } ?: JsonNull
    val rows = mutableListOf<EntryDiff>()
    if (a?.profileId to a?.revision != b?.profileId to b?.revision) rows += EntryDiff("waterProfile", id(a), id(b))
    for ((field, pick) in listOf<Pair<String, (WaterHardness) -> Double>>("waterGh" to { it.gh }, "waterKh" to { it.kh })) {
        val x = a?.result?.let { JsonPrimitive(r1(pick(it))) } ?: JsonNull
        val y = b?.result?.let { JsonPrimitive(r1(pick(it))) } ?: JsonNull
        if (x != y) rows += EntryDiff(field, x, y)
    }
    return rows
}

private fun chem(s: WaterSnapshot) = r1(s.result.gh) to r1(s.result.kh)

/** Same coffee, other water: same non-null beanId, different rounded result, newest first. Compared by chemistry, not by name. */
fun sameBeanOtherWater(entries: List<JournalEntry>, entry: JournalEntry): List<JournalEntry> {
    val bean = entry.beanId ?: return emptyList()
    val water = entry.waterSnapshot ?: return emptyList()
    return sortJournal(entries.filter { it.id != entry.id && it.beanId == bean && it.waterSnapshot != null && chem(it.waterSnapshot) != chem(water) })
}

data class RepeatWater(val pick: String?, val note: String?)

/** Repeat: same (preselected), changed (edited since, preselected), archived or missing (None); no snapshot: nothing. */
fun repeatWater(s: WaterSnapshot?, profiles: List<WaterProfile>, builtins: List<WaterRecipe>): RepeatWater {
    if (s == null) return RepeatWater(null, null)
    if (s.builtin) return if (builtins.any { it.id == s.profileId }) RepeatWater(s.profileId, "same") else RepeatWater(null, "missing")
    val p = profiles.firstOrNull { it.id == s.profileId } ?: return RepeatWater(null, "missing")
    return when {
        p.archived == true -> RepeatWater(null, "archived")
        p.revision == s.revision -> RepeatWater(p.id, "same")
        else -> RepeatWater(p.id, "changed")
    }
}

/** Temp file and rename (filesDir/water-profiles.json); a damaged file is backed up once, then replaced by its valid profiles. */
class WaterStore(private val file: File) {
    private val temp get() = File(file.parentFile, "${file.name}.tmp")
    fun write(profiles: List<WaterProfile>) {
        require(profiles.distinctBy { it.id }.size == profiles.size && profiles.all(::acceptWaterProfile))
        try {
            FileOutputStream(temp).use { out ->
                out.write(json.encodeToString(profiles).toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            check(temp.renameTo(file)) { "Water rename failed" }
        } finally { temp.delete() }
    }

    fun load(): Pair<List<WaterProfile>, Boolean> {
        if (!file.exists()) return emptyList<WaterProfile>() to false
        val raw = runCatching { json.parseToJsonElement(file.readText()) as kotlinx.serialization.json.JsonArray }.getOrNull()
        val merged = mergeWaterProfiles(emptyList(), raw.orEmpty())
        val damaged = raw == null || merged.rejected > 0 || merged.profiles.size != raw.size
        if (damaged) {
            val backup = File.createTempFile("${file.name}.damaged.", ".json", file.parentFile)
            file.copyTo(backup, overwrite = true)
            write(merged.profiles)
        }
        return merged.profiles to damaged
    }
}

/** Called after recipe validation, before any store is changed. */
fun importWater(raw: String, existing: List<WaterProfile>): WaterMerge {
    val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrElse { throw FileError("invalid") }
    val list = root["water"]?.takeUnless { it is JsonNull } ?: return WaterMerge(existing, 0, 0, 0, 0)
    if (list !is kotlinx.serialization.json.JsonArray) throw FileError("invalid")
    return mergeWaterProfiles(existing, list)
}
