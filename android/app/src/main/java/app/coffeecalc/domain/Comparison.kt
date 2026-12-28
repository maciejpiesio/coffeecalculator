package app.coffeecalc.domain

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

fun equipment(a: JournalEntry, b: JournalEntry): Equipment {
    fun <T> same(x: T?, y: T?): Boolean? = if (x == null || y == null) null else x == y
    val model = same(a.grinderId?.takeIf { it.isNotEmpty() }, b.grinderId?.takeIf { it.isNotEmpty() })
    val instance = same(a.grinderInstanceId, b.grinderInstanceId)
    val revision = same(a.calibrationRev, b.calibrationRev)
    val burrs = a.grinderBurrs != null && b.grinderBurrs != null && a.grinderBurrs != b.grinderBurrs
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

/** Salt additions per litre, zero amounts dropped: concentrate solution as ppm (g/L × strength / 1000), direct dry salt g/L. */
private fun additions(c: WaterComposition): Map<String, Double>? {
    val salts = c.salts ?: return emptyMap<String, Double>().takeIf { c.gramsPerLitre == null }
    val g = c.gramsPerLitre ?: return null
    // Concentrates present: solution g/L (a built-in records no method); absent: direct dry salt g/L.
    val (h, b) = c.concentrates?.let { g.hardness * it.hardness / 1000 to g.buffer * it.buffer / 1000 } ?: (g.hardness to g.buffer)
    return buildMap { if (h != 0.0) put(salts.hardness, h); if (b != 0.0) put(salts.buffer, b) }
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
        // shortcut: direct dry salt vs concentrate solution needs the molar masses; such a pair stays unknown, never assumed equal.
        if ((ca.concentrates == null) != (cb.concentrates == null) && (ca.salts != null || cb.salts != null)) return null
        val xa = additions(ca) ?: return null
        val xb = additions(cb) ?: return null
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
 * [moved], and for a ratio replan the factor the source's own pour targets follow (the re-planned water over the source water): pours
 * are its descendants within the 1 g rounding of two scaling stages, as web transformed() compares them.
 */
private fun intervened(from: BrewSnapshot, to: BrewSnapshot, lever: String?): Pair<BrewSnapshot, Double?>? {
    val t = moved(from, to, lever) ?: return null
    if (lever != "ratio") return t to null
    return t.copy(recipe = t.recipe.copy(steps = from.recipe.steps)) to t.recipe.water / from.recipe.water
}

/** Captured material definitions: method semantics, controls, ordered steps; names, source badges, input UI mode and engine are metadata. */
private fun Collect.snapshots(a: BrewSnapshot, b: BrewSnapshot, scale: Double?) {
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
        val to = if (scale == null) sameQ(s.to, t.to, 1.0) else if (s.to == null || t.to == null) s.to == t.to else Math.abs(t.to - s.to * scale) <= 1 + TOL
        s.at == t.at && to && sameQ(s.tempC, t.tempC, 1.0) && s.valve == t.valve && s.durationSec == t.durationSec && s.text == t.text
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
    if (lever != "temp" && a.tempC != null && b.tempC != null) put("tempC", sameQ(a.tempC, b.tempC, 1.0))
    if (lever != "steep" && a.timeSec != null && b.timeSec != null) put("timeSec", a.timeSec == b.timeSec)
    if (sa == null || sb == null) unknown("recipeDefinition")
    else intervened(sa, sb, lever)?.let { (t, scale) -> snapshots(t, sb, scale) } ?: unknown("recipeDefinition")
}.done()

// ---- intervention outcome ----

/** The recorded movement of [kind] from [source] to [entry] at its registry precision; null when it cannot be measured. */
fun leverMove(kind: String, source: JournalEntry, entry: JournalEntry, grinders: List<Grinder>): Double? = when (kind) {
    "grind" -> source.grinderId?.takeIf { it == entry.grinderId }?.let { m ->
        recordedStep(entry.grind, m, grinders)?.let { x -> recordedStep(source.grind, m, grinders)?.let { y -> (x - y).toDouble() } } }
    "temp" -> if (entry.tempC != null && source.tempC != null) quantize(entry.tempC, 1.0) - quantize(source.tempC, 1.0) else null
    "ratio" -> entry.ratio - source.ratio
    "steep" -> if (entry.timeSec != null && source.timeSec != null) (entry.timeSec - source.timeSec).toDouble() else null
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
    val target = if (shown.kind == "temp") quantize(source.tempC!! + shown.delta, 1.0) - quantize(source.tempC, 1.0) else shown.delta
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
