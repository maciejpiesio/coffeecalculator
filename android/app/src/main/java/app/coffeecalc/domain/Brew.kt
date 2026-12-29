package app.coffeecalc.domain

// Mirrors web/src/lib/brew.ts. Both are checked by /shared/test-vectors/brew.json.

/**
 * Version of the brew math (calc, brewCup, scaleTo, planBrew). Bump it, here and in brew.ts, when the same input gives another
 * shown result, and regenerate shared/test-vectors/properties.json. Separate from file versions and schema revisions.
 */
const val ENGINE = 2

enum class Mode { DOSE, WATER, BEVERAGE }

data class BrewResult(val dose: Double, val water: Double, val beverage: Double) {
    fun of(m: Mode) = when (m) { Mode.DOSE -> dose; Mode.WATER -> water; Mode.BEVERAGE -> beverage }
}

/**
 * The recipe screen's field state. mode/value: the field the user last set and its exact grams, which plan the brew.
 * shown: the field on the dial. Showing another field never rewrites the input, so the recipe stays as it was
 * (OXO Soupacano 15.6 g stays 15.6 g, not 15.7 g re-planned from a rounded 57 g). Mirrors Entry in web/src/lib/brew.ts.
 */
data class Entry(val mode: Mode, val value: Double, val shown: Mode = mode)
fun showField(e: Entry, m: Mode) = e.copy(shown = m)
/** An edit on the dial: the shown field becomes the input. */
fun setField(e: Entry, value: Double) = Entry(e.shown, value, e.shown)
/** What the dial shows: the exact input in its own field, else the plan's rounded result. */
fun fieldValue(e: Entry, res: BrewResult) = if (e.shown == e.mode) e.value else res.of(e.shown)

private fun r1(x: Double) = Math.round(x * 10) / 10.0
private fun r0(x: Double) = Math.round(x).toDouble()

/** Beverage = water - dose × absorption. For espresso absorption = 0 and "water" is the yield. */
fun calc(mode: Mode, value: Double, ratio: Double, absorption: Double): BrewResult {
    val dose = when (mode) {
        Mode.DOSE -> value
        Mode.WATER -> value / ratio
        Mode.BEVERAGE -> value / (ratio - absorption)
    }
    // No number (malformed ratio, a zero denominator): all three are NaN, never Long.MAX_VALUE or 0 g (Math.round(NaN) = 0). Same in brew.ts.
    if (!dose.isFinite() || !(dose * ratio).isFinite()) return BrewResult(Double.NaN, Double.NaN, Double.NaN)
    // The cup comes from the rounded dose and water that are shown, saved and brewed, so a saved copy reopens to the same cup.
    val d = r1(dose)
    val w = r0(dose * ratio)
    return BrewResult(d, w, r0(w - d * absorption))
}

/** Scales water, ice and every cumulative pour target linearly; step times stay fixed. */
fun scale(recipe: Recipe, dose: Double): Recipe {
    val f = dose / recipe.dose
    return recipe.copy(
        dose = r1(dose),
        water = r0(recipe.water * f),
        ice = recipe.ice?.let { r0(it * f) },
        bypass = recipe.bypass?.let { r0(it * f) },
        targetYield = recipe.targetYield?.let { r0(it * f) },
        steps = recipe.steps.map { s -> s.to?.let { s.copy(to = r0(it * f)) } ?: s },
    )
}

/** Grams of water each gram of coffee keeps: a concentrate target fixes it per recipe, otherwise the method's absorption. */
fun retention(r: Recipe, absorption: Double) = r.targetYield?.let { (r.water - it) / r.dose } ?: absorption

/**
 * Scale by dose, then stretch the pours so the last one is exactly the new water. A concentrate target follows
 * the water with the base recipe's retention, so the saved copy keeps the cup it showed (WAC 30/120: 80 g, not 60).
 */
fun scaleTo(recipe: Recipe, res: BrewResult, ret: Double = retention(recipe, 0.0)): Recipe {
    if (res.dose <= 0) return recipe
    val s = scale(recipe, res.dose)
    val k = if (s.water > 0) res.water / s.water else 0.0
    val last = s.steps.indexOfLast { it.to != null }
    val steps = s.steps.mapIndexed { i, st -> st.to?.let { st.copy(to = if (i == last) res.water else r0(it * k)) } ?: st }
    val targetYield = recipe.targetYield?.let { r0(res.water - res.dose * ret) }
    return s.copy(water = res.water, targetYield = targetYield, steps = steps)
}

val Recipe.ratio get() = water / dose

// grindSetting, grindLabel: GrinderLab.kt (every mechanism).

/** OXO's ~160 ml chamber fill line is a nominal 160 g warning a recipe may lower but never raise; other methods use maxWater. Not a server capacity or a safety bound. */
const val OXO_LIMIT = 160.0
fun capacityLimit(r: Recipe): Double? =
    if (r.method == "oxo") minOf(r.maxWater ?: OXO_LIMIT, OXO_LIMIT) else r.maxWater

/** Planned extraction water (not bypass, ice or cup) above capacityLimit only warns. Never blocks Start or Save. */
fun exceedsCapacity(r: Recipe, water: Double) = capacityLimit(r)?.let { water > it } ?: false

/** Advisory only; mirrors web scalingContext. Amounts and times are unchanged. */
fun scalingContext(r: Recipe, dose: Double, water: Double): String? = when {
    !dose.isFinite() || !water.isFinite() || dose <= 0 || water <= 0 -> null
    r.method == "oxo" -> "scalingOxo"
    r.method == "moka" -> "scalingMoka"
    dose < (r.minDose ?: 0.0) || dose > (r.maxDose ?: Double.POSITIVE_INFINITY) -> "scalingRange"
    r.scalingPolicy == "fixed-dose" -> "scalingFixed"
    r.scalingPolicy == "equipment-limited" -> "scalingEquipment"
    r.scalingPolicy == "experimental" && (dose != r.dose || water != r.water) -> "scalingTimes"
    else -> null
}

/** A typed decimal with a comma or a dot; empty or malformed text is null (never 0). */
fun parseDecimal(text: String): Double? = text.trim().replace(',', '.').takeIf { Regex("-?(\\d+\\.?\\d*|\\.\\d+)").matches(it) }?.toDouble()

fun validBrew(value: Double, ratio: Double, absorption: Double) =
    value.isFinite() && ratio.isFinite() && absorption.isFinite() && value > 0 && absorption >= 0 && ratio > absorption

// The cup is the sum of the rounded parts a saved copy stores: extract (or concentrate) + bypass + ice.
fun brewCup(recipe: Recipe, mode: Mode, value: Double, ratio: Double, absorption: Double, ret: Double = retention(recipe, absorption)): BrewResult {
    val added = ((recipe.bypass ?: 0.0) + (recipe.ice ?: 0.0)) / recipe.dose
    val r = calc(mode, value, ratio, ret - added) // the cup-mode inverse uses the exact shares
    if (!r.dose.isFinite()) return r
    val f = r.dose / recipe.dose
    return r.copy(beverage = r0(r.water - r.dose * ret) + r0((recipe.bypass ?: 0.0) * f) + r0((recipe.ice ?: 0.0) * f))
}

/**
 * The ratio in force. Untouched, the field means the restored Recent ratio or the recipe's exact one (30/500 stays 500 g
 * although the field shows 16.7). Once the user edits it, the typed number counts, even when it equals the rounded default.
 */
fun ratioInUse(base: Recipe, text: String, touched: Boolean, restored: Double?) =
    if (touched) parseDecimal(text) ?: Double.NaN else restored ?: base.ratio
/** Last.ratio: the number in force, or null while it is still the recipe's own. Never re-read from the 1-decimal field. */
fun ratioToKeep(text: String, touched: Boolean, restored: Double?) = if (touched) parseDecimal(text) else restored
/** The number the untouched field shows: a restored ratio in full (16.25 stays 16.25), else the recipe's rounded to 1 decimal. */
fun ratioShown(base: Recipe, restored: Double?) = restored ?: (Math.round(base.ratio * 10) / 10.0)

fun kasuya(base: Recipe, balance: Int, strength: Int, temp: Int): Recipe {
    if (base.id != "v60-kasuya-46") return base
    val finalPours = if (strength == 4) 3 else strength // Legacy saved option; at most three final pours.
    val count = 2 + finalPours
    val pours = List(count) { i ->
        val fraction = if (i == 0) balance / 300.0 else 0.4 + (i - 1) * 0.6 / finalPours
        Step(if (i == 4) 165 else i * 45, r0(base.water * fraction), Txt("Nalewanie ${i+1}", "Pour ${i+1}"))
    }
    val time = 210
    return base.copy(tempC = temp.toDouble(), timeSec = time,
        steps = pours + Step(time, text = Txt("Zdejmij dripper", "Remove dripper")))
}
