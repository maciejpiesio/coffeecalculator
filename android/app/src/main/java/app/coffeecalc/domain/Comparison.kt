package app.coffeecalc.domain

import kotlinx.serialization.json.*

// Recorded brew comparison (docs/architecture/comparison.md, shared/test-vectors/comparison.json). Every value comes from the two
// entries as recorded; nothing is filled from today's recipe, water profile, bean or grinder.

private const val TOL = 1e-9

/** Half-up quantization at a stored precision: floor(value / precision + 0.5). */
fun quantize(x: Double, precision: Double) = Math.floor(x / precision + 0.5)

private fun near(a: Double?, b: Double?) = if (a == null || b == null) a == b else Math.abs(a - b) <= TOL
private fun sameQ(a: Double?, b: Double?, p: Double) = if (a == null || b == null) a == b else quantize(a, p) == quantize(b, p)

/** Known differences and unknown essential controls of two entries, in registry order. */
class Evidence(val different: List<String>, val unknown: List<String>) {
    val equal get() = different.isEmpty() && unknown.isEmpty()
}

private class Collect {
    val different = mutableListOf<String>()
    val unknown = mutableListOf<String>()
    fun diff(field: String) { if (field !in different) different += field }
    fun unknown(field: String) { if (field !in unknown) unknown += field }
    /** true = equal, false = different, null = unknown. */
    fun put(field: String, same: Boolean?) { when (same) { false -> diff(field); null -> unknown(field); else -> {} } }
    fun done() = Evidence(different, unknown)
}

// ---- bean ----

/** The bean an entry recorded; a start snapshot bean that disagrees makes the coffee unknown. */
private fun beanOf(e: JournalEntry): String? {
    val id = e.beanId?.takeIf { it.isNotEmpty() }
    val start = e.brewSnapshot?.bean?.id?.takeIf { it.isNotEmpty() }
    return if (id != null && start != null && id != start) null else id
}

/** Equal known, nonempty beanIds; missing ids or equal names never establish the same coffee. */
fun sameBean(a: JournalEntry, b: JournalEntry): Boolean? {
    val x = beanOf(a) ?: return null
    val y = beanOf(b) ?: return null
    return x == y
}

// ---- grinder ----

/** Model, physical instance, calibration revision and burrs, as recorded. Missing instance/revision is unknown, never revision 1. */
class Equipment(val model: Boolean?, val instance: Boolean?, val revision: Boolean?, val burrsConflict: Boolean, val legacy: Boolean) {
    val known get() = model == true && instance == true && revision == true && !burrsConflict
    val different get() = model == false || instance == false || revision == false || burrsConflict
}

private fun grinderModel(e: JournalEntry): String? {
    val id = e.grinderId?.takeIf { it.isNotEmpty() }
    val start = e.brewSnapshot?.grinder?.id?.takeIf { it.isNotEmpty() }
    return if (id != null && start != null && id != start) null else id
}

fun equipment(a: JournalEntry, b: JournalEntry): Equipment {
    fun <T> same(x: T?, y: T?): Boolean? = if (x == null || y == null) null else x == y
    val model = same(grinderModel(a), grinderModel(b))
    val instance = same(a.grinderInstanceId, b.grinderInstanceId)
    val revision = same(a.calibrationRev, b.calibrationRev)
    val burrs = !a.grinderBurrs.isNullOrBlank() && !b.grinderBurrs.isNullOrBlank() && a.grinderBurrs != b.grinderBurrs
    return Equipment(model, instance, revision, burrs, a.grinderInstanceId == null && b.grinderInstanceId == null)
}

/** A recorded grind setting as native steps on the recorded model; null when the model is unknown or the text does not parse. */
fun recordedStep(text: String?, model: String?, grinders: List<Grinder>): Int? =
    grinders.firstOrNull { it.id == model }?.let { g -> grindStep(text, g) }

/** Held grind: steps when both parse, else the exact trimmed text; missing is unknown. */
private fun sameGrind(a: String?, b: String?, model: String?, grinders: List<Grinder>): Boolean? {
    val x = a?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val y = b?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val sa = recordedStep(x, model, grinders)
    val sb = recordedStep(y, model, grinders)
    return if (sa != null && sb != null) sa == sb else x == y
}

// ---- water ----

private fun sameSource(a: BaseWater?, b: BaseWater?) = if (a == null || b == null) a == b else
    a.kind == b.kind && near(a.gh, b.gh) && near(a.kh, b.kh) && near(a.tds, b.tds) && a.basis == b.basis

private fun sameBlend(a: WaterBlend?, b: WaterBlend?) = if (a == null || b == null) a == b else
    sameSource(a.with, b.with) && near(a.fractionBase, b.fractionBase)

// Chemical constants from shared/data/water.json; the comparison test checks every salt against WaterLab.spl.
private val comparisonWater = WaterLab(mapOf("CaCO3" to 100.087, "MgSO4_7H2O" to 246.47,
    "CaCl2_2H2O" to 147.01, "NaHCO3" to 84.007, "KHCO3" to 100.115))

/** Recorded additions per litre, normalized to ppm as CaCO3, just like web spl. */
private fun additions(s: WaterSnapshot): Map<String, Double>? {
    val c = s.composition ?: return null
    val g = c.gramsPerLitre ?: return emptyMap<String, Double>().takeIf { s.method == "blend" }
    val salts = c.salts ?: return null
    val amounts = mutableMapOf<String, Double>()
    for ((id, grams, strength) in listOf(Triple(salts.hardness, g.hardness, c.concentrates?.hardness),
        Triple(salts.buffer, g.buffer, c.concentrates?.buffer))) {
        if (SALTS.none { it.id == id }) return null
        val ppm = if (s.method == "direct") grams * 1000 / comparisonWater.spl(id)
            else strength?.let { grams * it / 1000 } ?: return null
        if (!ppm.isFinite()) return null
        if (ppm > TOL) amounts[id] = (amounts[id] ?: 0.0) + ppm
    }
    return amounts
}

/**
 * Same recorded water plan: equal composition (base share, normalized additions, blend source, achieved result), or the same trusted
 * legacy profile + revision with no composition on either side. Known different GH/KH, base or blend is different; else unknown.
 */
fun sameWater(a: WaterSnapshot?, b: WaterSnapshot?): Boolean? {
    if (a == null || b == null) return null
    val visible = near(a.result.gh, b.result.gh) && near(a.result.kh, b.result.kh) && near(a.target.gh, b.target.gh) &&
        near(a.target.kh, b.target.kh) && sameSource(a.base, b.base) && sameBlend(a.blend, b.blend)
    val ca = a.composition
    val cb = b.composition
    if (ca != null && cb != null) {
        if (!visible || !sameSource(ca.base, cb.base) || !near(ca.baseGramsPerLitre, cb.baseGramsPerLitre)) return false
        val xa = additions(a) ?: return null
        val xb = additions(b) ?: return null
        return xa.keys == xb.keys && xa.all { (k, v) -> near(v, xb.getValue(k)) }
    }
    if (!visible) return false
    if (ca == null && cb == null && a.builtin == b.builtin && a.profileId == b.profileId && a.revision == b.revision) return true
    return null
}

// ---- recipe ----

private fun shiftedTemps(r: Recipe, t: Double) = r.copy(tempC = t, steps = r.steps.map { it.copy(tempC = it.tempC?.plus(t - r.tempC)) })

/**
 * [from] with the intervention moved to [to]'s recorded value of [lever], descendants included (pours, cup, derived dose); null when
 * the transform cannot be reproduced from the captured plan.
 */
private fun moved(from: BrewSnapshot, to: BrewSnapshot, lever: String?): BrewSnapshot? = when (lever) {
    "temp" -> from.copy(recipe = shiftedTemps(from.recipe, to.recipe.tempC))
    "ratio" -> from.replan(from.recipe, from.input.brewMode, from.input.value, to.ratio).takeIf { it.ok }
        ?.let { from.withPlan(it, to.ratio, from.input.brewMode, from.input.value) }
    "dose" -> from.replan(from.recipe, Mode.DOSE, to.recipe.dose, from.ratio).takeIf { it.ok }
        ?.let { from.withPlan(it, from.ratio, Mode.DOSE, to.recipe.dose) }
    "grind" -> from.copy(grinder = (from.grinder ?: SnapGrinder()).copy(settingText = to.grinder?.settingText))
    "steep" -> if (to.recipe.timeSec == from.recipe.timeSec) from else from.recipe.shiftSteep(to.recipe.timeSec - from.recipe.timeSec)?.let { from.copy(recipe = it) }
    "bypass", "ice" -> {
        val pick: (Recipe) -> Double = { r -> (if (lever == "bypass") r.bypass else r.ice) ?: 0.0 }
        val d = quantize(pick(to.recipe), 1.0) - quantize(pick(from.recipe), 1.0)
        val r = if (lever == "bypass") from.recipe.copy(bypass = pick(from.recipe) + d) else from.recipe.copy(ice = pick(from.recipe) + d)
        from.copy(recipe = r, cup = from.cup + d.toInt())
    }
    else -> from
}

/**
 * [s] replanned at [t]'s ratio with the captured input that reproduces [t]'s masses (contract "Recipe"): [s]'s own input first, so a ratio
 * alone or an equal resolved brew in another UI input mode adds no mass control; else [t]'s input, one mass control. Null when unexplained.
 */
private fun inputPlan(s: BrewSnapshot, t: BrewSnapshot): Pair<BrewSnapshot, Boolean>? {
    for ((mode, value, input) in listOf(Triple(s.input.brewMode, s.input.value, false), Triple(t.input.brewMode, t.input.value, true))) {
        val plan = s.replan(s.recipe, mode, value, t.ratio).takeIf { it.ok } ?: continue
        if (sameQ(plan.recipe.dose, t.recipe.dose, 0.1) && sameQ(plan.recipe.water, t.recipe.water, 1.0)) return s.withPlan(plan, t.ratio, mode, value) to input
    }
    return null
}

private fun massesMoved(s: BrewSnapshot, t: BrewSnapshot) =
    !near(s.ratio, t.ratio) || !sameQ(s.recipe.dose, t.recipe.dose, 0.1) || !sameQ(s.recipe.water, t.recipe.water, 1.0)

/** Whether [b]'s captured input is a mass control beyond the ratio: false when derived, true for one input lever, null when unexplained or legacy. */
fun inputLever(a: JournalEntry, b: JournalEntry): Boolean? {
    val s = a.brewSnapshot ?: return null
    val t = b.brewSnapshot ?: return null
    return inputPlan(s, t)?.second
}

/** Captured material definitions: method semantics, controls, ordered steps; names, source badges, input UI mode and engine are metadata. */
private fun Collect.snapshots(a: BrewSnapshot, b: BrewSnapshot) {
    val x = a.recipe
    val y = b.recipe
    put("recipe", x.id == y.id && x.method == y.method)
    put("method", a.method.id == b.method.id && near(a.method.absorption, b.method.absorption) && a.method.yieldBased == b.method.yieldBased &&
        near(a.retention, b.retention))
    put("dose", sameQ(x.dose, y.dose, 0.1))
    put("ratio", near(a.ratio, b.ratio))
    put("waterGrams", sameQ(x.water, y.water, 1.0))
    put("cup", a.cup == b.cup)
    put("tempC", sameQ(x.tempC, y.tempC, 1.0))
    put("steps", x.steps.size == y.steps.size && x.steps.zip(y.steps).all { (s, t) ->
        s.at == t.at && sameQ(s.to, t.to, 1.0) && sameQ(s.tempC, t.tempC, 1.0) && s.valve == t.valve && s.durationSec == t.durationSec && s.text == t.text
    })
    put("ice", sameQ(x.ice ?: 0.0, y.ice ?: 0.0, 1.0))
    put("bypass", sameQ(x.bypass ?: 0.0, y.bypass ?: 0.0, 1.0))
    put("timeSec", x.timeSec == y.timeSec)
    put("options", (x.inverted ?: false) == (y.inverted ?: false) && a.kasuya == b.kasuya)
}

/**
 * Every recorded control of [a] (earlier) and [b] (later) except [lever] and its verified descendants. Equipment is reported per part
 * (grinderModel, grinderInstance, calibration, burrs); the actual grind is held unless [lever] is grind.
 */
fun controls(a: JournalEntry, b: JournalEntry, lever: String?, grinders: List<Grinder>): Evidence = Collect().apply {
    put("recipe", a.recipeId == b.recipeId && a.method == b.method)
    put("bean", sameBean(a, b))
    put("water", sameWater(a.waterSnapshot, b.waterSnapshot))
    val eq = equipment(a, b)
    put("grinderModel", eq.model)
    put("grinderInstance", eq.instance)
    if (eq.instance != false) put("calibration", eq.revision)
    if (eq.burrsConflict) diff("burrs")
    if (lever != "grind") {
        val model = a.grinderId.takeIf { eq.model == true }
        put("grind", sameGrind(a.grind, b.grind, model, grinders))
        // The start setting is separate evidence; only a known disagreement counts.
        if (sameGrind(a.brewSnapshot?.grinder?.settingText, b.brewSnapshot?.grinder?.settingText, model, grinders) == false) diff("grind")
    }
    val sa = a.brewSnapshot
    val sb = b.brewSnapshot
    // Summary values: known differences count even for legacy entries; the snapshot below decides the rest.
    if (lever == "ratio") {
        // A ratio change derives the other mass; without the captured input mode only one mass may move.
        if ((sa == null || sb == null) && !sameQ(a.dose, b.dose, 0.1) && !sameQ(a.water, b.water, 1.0)) diff("dose")
    } else {
        put("dose", sameQ(a.dose, b.dose, 0.1))
        put("waterGrams", sameQ(a.water, b.water, 1.0))
        put("ratio", near(a.ratio, b.ratio))
        if ((sa == null || sb == null) && a.cup != null && b.cup != null && lever != "bypass" && lever != "ice") put("cup", sameQ(a.cup, b.cup, 1.0))
    }
    val ta = a.tempC ?: sa?.recipe?.tempC
    val tb = b.tempC ?: sb?.recipe?.tempC
    if (lever != "temp" && ta != null && tb != null) put("tempC", sameQ(ta, tb, 1.0))
    if (lever != "steep" && a.timeSec != null && b.timeSec != null) put("timeSec", a.timeSec == b.timeSec)
    if (sa == null || sb == null) unknown("recipeDefinition")
    else moved(sa, sb, lever)?.let { snapshots(it, sb) } ?: unknown("recipeDefinition")
}.done()

// ---- intervention outcome ----

/** Additional recorded controls for the human comparison, using the same transforms as learning. */
fun comparisonDetails(a: JournalEntry, b: JournalEntry): List<EntryDiff> = buildList {
    fun text(s: String?) = s?.let { JsonPrimitive(it) } ?: JsonNull
    fun row(field: String, x: String?, y: String?) { add(EntryDiff(field, text(x), text(y))) }
    val sa = a.brewSnapshot
    val sb = b.brewSnapshot
    if (a.recipeId != b.recipeId || (sa?.recipe?.id ?: a.recipeId) != (sb?.recipe?.id ?: b.recipeId))
        row("recipe", a.recipeId, b.recipeId)
    else if (sa != null && sb != null) {
        // Every value equal to the captured-input replan is a descendant; only a residual edit remains for the transforms below.
        var s: BrewSnapshot = (if (massesMoved(sa, sb)) inputPlan(sa, sb)?.first else null) ?: sa
        for (lever in listOf("ratio", "dose", "temp", "steep", "bypass", "ice")) {
            val changed = when (lever) {
                "ratio" -> !near(s.ratio, sb.ratio)
                "dose" -> !sameQ(s.recipe.dose, sb.recipe.dose, 0.1)
                "temp" -> s.recipe.tempC != sb.recipe.tempC
                "steep" -> s.recipe.timeSec != sb.recipe.timeSec
                "bypass" -> (s.recipe.bypass ?: 0.0) != (sb.recipe.bypass ?: 0.0)
                else -> (s.recipe.ice ?: 0.0) != (sb.recipe.ice ?: 0.0)
            }
            if (changed) {
                if (lever == "bypass" || lever == "ice") {
                    val x = if (lever == "bypass") sa.recipe.bypass else sa.recipe.ice
                    val y = if (lever == "bypass") sb.recipe.bypass else sb.recipe.ice
                    add(EntryDiff(lever, JsonPrimitive(quantize(x ?: 0.0, 1.0)), JsonPrimitive(quantize(y ?: 0.0, 1.0))))
                }
                s = moved(s, sb, lever) ?: break
            }
        }
        if (Collect().apply { snapshots(s, sb) }.done().different.isNotEmpty()) row("recipeDefinition", "recorded", "different")
    }
    val eq = equipment(a, b)
    if (eq.instance == false) row("grinderInstance", a.grinderInstanceId, b.grinderInstanceId)
    if (eq.revision == false) add(EntryDiff("calibrationRev", a.calibrationRev?.let { JsonPrimitive(it) } ?: JsonNull,
        b.calibrationRev?.let { JsonPrimitive(it) } ?: JsonNull))
    if (eq.burrsConflict) row("grinderBurrs", a.grinderBurrs, b.grinderBurrs)
    val x = sa?.grinder?.settingText?.takeIf { it.isNotEmpty() }
    val y = sb?.grinder?.settingText?.takeIf { it.isNotEmpty() }
    if (a.grind.orEmpty() == b.grind.orEmpty() && x != null && y != null && x != y) row("grindStart", x, y)
    val ta = a.timeSec ?: sa?.recipe?.timeSec
    val tb = b.timeSec ?: sb?.recipe?.timeSec
    if (ta != null && tb != null && ta != tb) add(EntryDiff("timeSec", JsonPrimitive(ta), JsonPrimitive(tb)))
    if (sameWater(a.waterSnapshot, b.waterSnapshot) == false && waterDiff(a.waterSnapshot, b.waterSnapshot).isEmpty())
        row("waterPlan", "recorded", "different")
}

/** The recorded movement of [kind] from [source] to [entry] at its registry precision; null when it cannot be measured. */
fun leverMove(kind: String, source: JournalEntry, entry: JournalEntry, grinders: List<Grinder>): Double? = when (kind) {
    "grind" -> source.grinderId?.takeIf { it == entry.grinderId }?.let { m ->
        recordedStep(entry.grind, m, grinders)?.let { x -> recordedStep(source.grind, m, grinders)?.let { y -> (x - y).toDouble() } } }
    "temp" -> (entry.tempC ?: entry.brewSnapshot?.recipe?.tempC)?.let { x ->
        (source.tempC ?: source.brewSnapshot?.recipe?.tempC)?.let { y -> quantize(x, 1.0) - quantize(y, 1.0) } }
    "ratio" -> entry.ratio - source.ratio
    "steep" -> (entry.timeSec ?: entry.brewSnapshot?.recipe?.timeSec)?.let { x ->
        (source.timeSec ?: source.brewSnapshot?.recipe?.timeSec)?.let { y -> (x - y).toDouble() } }
    "bypass" -> entry.brewSnapshot?.recipe?.let { a -> source.brewSnapshot?.recipe?.let { b -> quantize(a.bypass ?: 0.0, 1.0) - quantize(b.bypass ?: 0.0, 1.0) } }
    "ice" -> entry.brewSnapshot?.recipe?.let { a -> source.brewSnapshot?.recipe?.let { b -> quantize(a.ice ?: 0.0, 1.0) - quantize(b.ice ?: 0.0, 1.0) } }
    else -> null
}

/**
 * Application precedence (contract, Intervention outcome): a known unrelated change is mixed; then missing essential context or an
 * unmeasurable lever is unknown; then zero/opposite is ignored, the exact target applied, any other same-direction move partial.
 */
fun interventionApplied(entry: JournalEntry, source: JournalEntry, shown: NextChange, grinders: List<Grinder>): String {
    val ev = controls(source, entry, shown.kind, grinders)
    if (ev.different.isNotEmpty()) return "mixed"
    if (ev.unknown.isNotEmpty() || !shown.delta.isFinite() || shown.delta == 0.0) return "unknown"
    val d = leverMove(shown.kind, source, entry, grinders) ?: return "unknown"
    // Temperature: the target is the stored-precision value of source + delta (95.6 reaches 96 from 94 + 2).
    val target = if (shown.kind == "temp") (source.tempC ?: source.brewSnapshot!!.recipe.tempC).let { quantize(it + shown.delta, 1.0) - quantize(it, 1.0) } else shown.delta
    return when {
        Math.abs(d) <= TOL || Math.signum(d) != Math.signum(shown.delta) -> "ignored"
        Math.abs(d - target) <= TOL -> "applied"
        else -> "partial"
    }
}

/** Hardware scope of a pair: both physical instances, model-only on both sides (legacyModel), else mixed. */
fun grinderScope(a: JournalEntry, b: JournalEntry) = when {
    a.grinderInstanceId != null && b.grinderInstanceId != null -> "instance"
    a.grinderInstanceId == null && b.grinderInstanceId == null -> "legacyModel"
    else -> "mixed"
}

/** H9 equipment: the same model, instance and revision without a burr conflict, or both model-only (labelled legacy model scope). */
fun h9Equipment(a: JournalEntry, b: JournalEntry): Boolean {
    val eq = equipment(a, b)
    return eq.model == true && (eq.known || eq.legacy)
}

/** A learning comparison of [a] and [b] around [lever]: every other control equal; [legacyGrinder] lets model-only equipment pass (H9 only). */
fun learningComparable(a: JournalEntry, b: JournalEntry, lever: String, grinders: List<Grinder>, legacyGrinder: Boolean = false): Boolean {
    val ev = controls(a, b, lever, grinders)
    if (ev.different.isNotEmpty()) return false
    val allowed = if (legacyGrinder && h9Equipment(a, b)) setOf("grinderInstance", "calibration") else emptySet()
    return ev.unknown.all { it in allowed }
}
