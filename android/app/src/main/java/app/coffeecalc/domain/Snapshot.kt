package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.*

// Immutable brew start configuration (shared/schema/brew-snapshot.schema.json, docs/superpowers/specs/2026-12-26-brew-snapshot.md).
// Captured at manual draft creation or session start; unchanged Repeat shows and starts it as stored, never re-planned.

@Serializable
data class SnapInput(val mode: String, val value: Double) {
    val brewMode get() = Mode.valueOf(mode.uppercase())
}

@Serializable
data class SnapMethod(val id: String, val absorption: Double, val yieldBased: Boolean)

@Serializable
data class SnapGrinder(val id: String? = null, val name: String? = null, val settingText: String? = null)

@Serializable
data class SnapBean(val id: String? = null, val name: String)

@Serializable
data class BrewSnapshot(
    val version: Int,
    val engine: Int,
    val recipe: Recipe,
    val ratio: Double,
    val input: SnapInput,
    val method: SnapMethod,
    val cup: Int,
    val retention: Double,
    val kasuya: Kasuya? = null,
    val grinder: SnapGrinder? = null,
    val bean: SnapBean? = null,
) {
    /** Semantic checks on top of the schema (spec, Validation). No catalog lookup: the recipe and method may be gone today. */
    fun valid(): Boolean {
        val r = recipe
        fun whole(x: Double?) = x == null || x == Math.floor(x)
        val extract = Math.round(r.water - r.dose * retention)
        return version == 1 && engine >= 1 && r.validShape() &&
            listOf(ratio, input.value, retention, method.absorption).all { it.isFinite() } &&
            ratio > 0 && input.value > 0 && input.mode in listOf("dose", "water", "beverage") &&
            method.absorption >= 0 && retention >= 0 && method.id.isNotEmpty() && method.id == r.method &&
            (kasuya == null || kasuya.valid()) && (grinder?.id == null || grinder.id.isNotEmpty()) && (bean?.id == null || bean.id.isNotEmpty()) &&
            Math.abs(r.dose - Math.round(r.dose * 10) / 10.0) <= 1e-9 && listOf(r.water, r.ice, r.bypass, r.targetYield).all(::whole) &&
            (!method.yieldBased || method.absorption == 0.0 && retention == 0.0 && r.targetYield == null) &&
            (r.targetYield != null || Math.abs(retention - method.absorption) <= 1e-9) &&
            ratio > retention && extract > 0 &&
            (r.targetYield == null || r.targetYield == extract.toDouble()) &&
            cup.toDouble() == extract + (r.bypass ?: 0.0) + (r.ice ?: 0.0)
    }

    /** The journal entry this start configuration makes; its summary always agrees with the snapshot. */
    fun journal(origin: String, brewedAt: Long, id: String, actualSec: Int? = null, suggestion: JournalSuggestion? = null) = JournalEntry(
        id, brewedAt, origin, recipe.id, recipe.name, recipe.method, recipe.dose, recipe.water, ratio,
        cup.toDouble(), recipe.grindUm.map { it.toDouble() }, recipe.tempC, recipe.timeSec,
        bean = bean?.name, grind = grinder?.settingText, grinderId = grinder?.id, grinderName = grinder?.name,
        actualSec = actualSec, beanId = bean?.id, suggestion = suggestion, brewSnapshot = this,
    )

    /** A deliberate mass or ratio edit: plans again from the captured recipe with the stored retention, never today's recipe. */
    fun replan(base: Recipe, mode: Mode, value: Double, ratio: Double): BrewPlan =
        planWith(base, mode, value, ratio, retention) { it.validShape() }

    /** The plan an unchanged preview shows: the stored masses and cup, no calculation. */
    val plan get() = BrewPlan(BrewResult(recipe.dose, recipe.water, cup.toDouble()), true, recipe)

    /**
     * "Brew again with this change" on the stored start (spec, Repeat and deliberate changes). Returns the preview and whether it
     * really changed. Temperature shifts the overall and every explicit step temperature together or not at all; grind moves only
     * the recorded setting text of a recorded grinder that still exists; ratio plans again with the input field fixed.
     */
    fun repeat(change: NextChange?, grinders: List<Grinder>, l: String): Pair<BrewSnapshot, Boolean> = when (change?.kind) {
        "temp" -> shiftTemps(recipe, recipe.tempC + change.delta)?.takeIf { change.delta != 0.0 }
            ?.let { copy(recipe = it) to true } ?: (this to false)
        "grind" -> {
            val text = grinder?.settingText
            val g = grinders.firstOrNull { it.id == grinder?.id }
            val next = shiftGrind(text, g, change, l)
            // A clamped step is no change, even when the label text is written differently.
            if (next == text || g == null || grindStep(next, g) == grindStep(text, g)) this to false else copy(grinder = grinder!!.copy(settingText = next)) to true
        }
        "ratio" -> {
            val r = ratio + change.delta
            val p = replan(recipe, input.brewMode, input.value, r)
            if (change.delta == 0.0 || !p.ok) this to false else withPlan(p, r, input.brewMode, input.value) to true
        }
        // 1.17.0 levers: the steep moves the end and every step after the last pour; dilution grams change only the cup
        // (whole grams, so the cup's rounded parts move by exactly the delta, as brewCup sums them).
        "steep" -> recipe.shiftSteep(Math.round(change.delta).toInt())?.let { copy(recipe = it) to true } ?: (this to false)
        "bypass", "ice" -> {
            val d = Math.round(change.delta).toDouble()
            val g = (if (change.kind == "bypass") recipe.bypass else recipe.ice) ?: 0.0
            if (d == 0.0 || g + d < 0) this to false
            else copy(recipe = if (change.kind == "bypass") recipe.copy(bypass = g + d) else recipe.copy(ice = g + d), cup = cup + d.toInt()) to true
        }
        else -> this to false
    }

    /** A new start configuration from a deliberate replan: the ENGINE that produced it is recorded. */
    fun withPlan(p: BrewPlan, ratio: Double, mode: Mode, value: Double) = copy(engine = ENGINE, recipe = p.recipe, ratio = ratio,
        input = SnapInput(mode.name.lowercase(), value), cup = Math.round(p.res.beverage).toInt())

    companion object {
        /** Capture from a valid plan of [base] (after Kasuya and temperature overrides). Manual draft and session start use this one call. */
        fun capture(base: Recipe, plan: BrewPlan, ratio: Double, mode: Mode, value: Double, method: Method,
                    kasuya: Kasuya?, grinder: SnapGrinder?, bean: SnapBean?) = BrewSnapshot(
            1, ENGINE, plan.recipe, ratio, SnapInput(mode.name.lowercase(), value),
            SnapMethod(method.id, method.absorption, method.yieldBased), Math.round(plan.res.beverage).toInt(),
            if (method.yieldBased) 0.0 else retention(base, method.absorption), kasuya, grinder, bean,
        )
    }
}

/**
 * Journal "Brew again with this change" (BUG-008): a grind change starts from the recorded actual [JournalEntry.grind], parsed on the
 * entry's own model, never from the start snapshot's setting text. The source entry and snapshot are never changed. Unavailable
 * (actual missing or unparseable, another or unknown model, a clamped target) returns the start unchanged with false and a reason code.
 */
fun JournalEntry.repeatStart(change: NextChange?, grinders: List<Grinder>, l: String): Triple<BrewSnapshot, Boolean, String?>? {
    val start = brewSnapshot ?: return null
    if (change?.kind != "grind" || change.delta == 0.0) return start.repeat(change, grinders, l).let { Triple(it.first, it.second, null) }
    val model = start.grinder?.id
    val g = grinders.firstOrNull { it.id == model && it.id == grinderId }
        ?: return Triple(start, false, "grinder")
    val from = grindStep(grind, g)?.takeIf { it >= 0 } ?: return Triple(start, false, "noGrind")
    val next = shiftGrind(grind, g, change, l)
    if (!change.delta.isFinite() || grindStep(next, g)?.toDouble() != from + change.delta) return Triple(start, false, "range")
    return Triple(start.copy(grinder = start.grinder!!.copy(settingText = next)), true, null)
}

/** Repeat with a snapshot opens it exactly; a legacy entry may only be rebuilt from today's recipe, after a disclosure. */
enum class RepeatSource { EXACT, RECONSTRUCT, UNAVAILABLE }

fun JournalEntry.repeatSource(current: Recipe?) = when {
    brewSnapshot != null -> RepeatSource.EXACT
    current != null -> RepeatSource.RECONSTRUCT
    else -> RepeatSource.UNAVAILABLE
}

/** The bean a Repeat opens with: a snapshot keeps its own (even absent); a later journal observation never substitutes. */
fun repeatBeanId(start: BrewSnapshot?, entry: JournalEntry?) = if (start != null) start.bean?.id else entry?.beanId

/** Required summary fields equal the snapshot; optional ones equal it when present. Editable observations are never compared. */
fun JournalEntry.agreesWithSnapshot(): Boolean {
    val s = brewSnapshot ?: return true
    val r = s.recipe
    return recipeId == r.id && recipeName == r.name && method == r.method && dose == r.dose && water == r.water && ratio == s.ratio &&
        (cup == null || cup == s.cup.toDouble()) && (tempC == null || tempC == r.tempC) &&
        (grindUm == null || grindUm == r.grindUm.map { it.toDouble() }) && (timeSec == null || timeSec == r.timeSec)
}

private val STRICT = setOf("app.coffeecalc.domain.BrewSnapshot", "app.coffeecalc.domain.SnapInput", "app.coffeecalc.domain.SnapMethod",
    "app.coffeecalc.domain.SnapGrinder", "app.coffeecalc.domain.SnapBean")

/**
 * JSON types as the schema states them: no quoted numbers, no fractional or non-finite integers, no numbers as strings.
 * The snapshot's own objects refuse unknown keys (additionalProperties false); the nested recipe drops them as everywhere else.
 */
internal fun strictTypes(d: SerialDescriptor, e: JsonElement, strict: Set<String> = STRICT): Boolean {
    if (e is JsonNull) return d.isNullable
    return when (d.kind) {
        PrimitiveKind.STRING -> e is JsonPrimitive && e.isString
        PrimitiveKind.BOOLEAN -> e is JsonPrimitive && !e.isString && e.booleanOrNull != null
        PrimitiveKind.INT, PrimitiveKind.LONG, PrimitiveKind.SHORT, PrimitiveKind.BYTE -> e is JsonPrimitive && !e.isString && e.content.toLongOrNull() != null
        PrimitiveKind.DOUBLE, PrimitiveKind.FLOAT -> e is JsonPrimitive && !e.isString && e.doubleOrNull?.isFinite() == true
        StructureKind.LIST -> e is JsonArray && e.all { strictTypes(d.getElementDescriptor(0), it, strict) }
        StructureKind.CLASS -> e is JsonObject &&
            (d.serialName.removeSuffix("?") !in strict || e.keys.all { d.getElementIndex(it) >= 0 }) &&
            (0 until d.elementsCount).all { i -> e[d.getElementName(i)]?.let { strictTypes(d.getElementDescriptor(i), it, strict) } ?: true }
        else -> true
    }
}

/** Schema layer and semantics as stored: null when any type, unknown key, required value, version or semantic check fails. */
fun validBrewSnapshot(raw: JsonElement): BrewSnapshot? = runCatching {
    require(strictTypes(BrewSnapshot.serializer().descriptor, raw))
    json.decodeFromJsonElement<BrewSnapshot>(raw).takeIf { it.valid() }
}.getOrNull()

/** Drops unknown keys of the snapshot's own objects, recursively, as web normalizeSnapshot does; types are left for the check. */
internal fun known(d: SerialDescriptor, e: JsonElement, strict: Set<String> = STRICT): JsonElement =
    if (e !is JsonObject || d.serialName.removeSuffix("?") !in strict) e
    else JsonObject(e.filterKeys { d.getElementIndex(it) >= 0 }.mapValues { (k, v) -> known(d.getElementDescriptor(d.getElementIndex(k)), v, strict) })

/** A supplied snapshot at a read boundary: unknown fields dropped first, then the strict check as a unit. */
fun readBrewSnapshot(raw: JsonElement): BrewSnapshot? = validBrewSnapshot(known(BrewSnapshot.serializer().descriptor, raw))
