package app.coffeecalc.domain

// Mirrors web/src/lib/brew.ts. Both are checked by /shared/test-vectors/brew.json.

enum class Mode { DOSE, WATER, BEVERAGE }

data class BrewResult(val dose: Double, val water: Double, val beverage: Double)

private fun r1(x: Double) = Math.round(x * 10) / 10.0
private fun r0(x: Double) = Math.round(x).toDouble()

/** Beverage = water - dose × absorption. For espresso absorption = 0 and "water" is the yield. */
fun calc(mode: Mode, value: Double, ratio: Double, absorption: Double): BrewResult {
    val dose = when (mode) {
        Mode.DOSE -> value
        Mode.WATER -> value / ratio
        Mode.BEVERAGE -> value / (ratio - absorption)
    }
    val water = dose * ratio
    return BrewResult(r1(dose), r0(water), r0(water - dose * absorption))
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

/** Scale by dose, then stretch pours so the last one hits the requested water (ratio change). */
fun scaleTo(recipe: Recipe, res: BrewResult): Recipe {
    if (res.dose <= 0) return recipe
    val s = scale(recipe, res.dose)
    val k = if (s.water > 0) res.water / s.water else 0.0
    return s.copy(water = res.water, steps = s.steps.map { st -> st.to?.let { st.copy(to = r0(it * k)) } ?: st })
}

val Recipe.ratio get() = water / dose

fun grindSetting(um: Int, umPerStep: Double) = Math.round(um / umPerStep).toInt()

/** Water above maxWater (e.g. OXO 160 ml standard server) only warns: a bigger vessel or topping up mid-brew is fine. Never blocks. */
fun exceedsCapacity(r: Recipe, water: Double) = r.maxWater != null && water > r.maxWater

/** A typed decimal with a comma or a dot; empty or malformed text is null (never 0). */
fun parseDecimal(text: String): Double? = text.trim().replace(',', '.').takeIf { Regex("-?(\\d+\\.?\\d*|\\.\\d+)").matches(it) }?.toDouble()

fun validBrew(value: Double, ratio: Double, absorption: Double) =
    value.isFinite() && ratio.isFinite() && absorption.isFinite() && value > 0 && absorption >= 0 && ratio > absorption

fun brewCup(recipe: Recipe, mode: Mode, value: Double, ratio: Double, absorption: Double): BrewResult {
    val retained = recipe.targetYield?.let { (recipe.water - it) / recipe.dose } ?: absorption
    val added = ((recipe.bypass ?: 0.0) + (recipe.ice ?: 0.0)) / recipe.dose
    return calc(mode, value, ratio, retained - added)
}

fun kasuya(base: Recipe, balance: Int, strength: Int, temp: Int): Recipe {
    if (base.id != "v60-kasuya-46") return base
    val count = 2 + strength
    val pours = List(count) { i ->
        val fraction = if (i == 0) balance / 300.0 else 0.4 + (i - 1) * 0.6 / strength
        Step(i * 45, r0(base.water * fraction), Txt("Nalewanie ${i+1}", "Pour ${i+1}"))
    }
    val time = (count - 1) * 45 + 30
    return base.copy(tempC = temp.toDouble(), timeSec = time,
        steps = pours + Step(time, text = Txt("Zdejmij dripper", "Remove dripper")))
}
