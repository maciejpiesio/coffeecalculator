@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.*
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

internal fun tasteName(taste: String, l: String) = when (taste) {
    "sour" -> if (l == "pl") "Kwaśne" else "Sour"
    "bitter" -> if (l == "pl") "Gorzkie" else "Bitter"
    "weak" -> if (l == "pl") "Wodniste" else "Weak"
    "strong" -> if (l == "pl") "Za mocne" else "Strong"
    "astringent" -> if (l == "pl") "Cierpkie" else "Astringent"
    "flat" -> if (l == "pl") "Płaskie" else "Flat"
    "balanced" -> if (l == "pl") "Zrównoważone" else "Balanced"
    "hollow" -> if (l == "pl") "Puste" else "Hollow"
    "heavy" -> if (l == "pl") "Zbyt ciężkie" else "Too heavy"
    "sweet" -> if (l == "pl") "Słodkie" else "Sweet"
    "clean" -> if (l == "pl") "Czyste" else "Clean"
    "acidity" -> if (l == "pl") "Przyjemna kwasowość" else "Pleasant acidity"
    else -> taste
}

internal fun nextChangeText(e: JournalEntry, change: NextChange, grinder: Grinder?, units: Units, l: String): String {
    val pl = l == "pl"
    fun tempDelta(signed: Boolean): String {
        val value = num(kotlin.math.abs(change.delta) * if (units == Units.IMPERIAL) 1.8 else 1.0, 1)
        val sign = if (!signed) "" else if (change.delta > 0) "+" else "−"
        return "$sign$value${if (units == Units.IMPERIAL) "°F" else "°C"}"
    }
    val text = when {
        change.reason == "grindLimit" -> if (pl) "Młynek jest na skraju zakresu: zmień temperaturę o ${tempDelta(true)}"
            else "The grinder is at the end of its range: change the temperature by ${tempDelta(true)}"
        change.reason == "atLimit" -> if (pl) "Ta zmiana wyszłaby poza bezpieczny zakres; zostaw ustawienia albo zmień je ręcznie"
            else "This change would leave the safe range; keep the settings or change them by hand"
        change.reason == "notAdjustable" -> if (pl) "W tej metodzie moc zmienia się dawką lub rozcieńczeniem, nie proporcją"
            else "In this method strength comes from the dose or dilution, not the ratio"
        change.kind == "keep" -> if (pl) "Zostaw tak samo" else "Keep the same settings"
        change.kind == "grind" -> if (change.reason == "best" && grinder != null) {
            val target = e.repeatGrind(grinder, change, l)
            if (pl) "Wróć do $target z najlepszego parzenia (${change.rating}/5)"
            else "Go back to $target from your best brew (${change.rating}/5)"
        } else {
            val setting = e.grind?.takeIf { it.isNotEmpty() } ?: if (pl) "użyte ustawienie" else "the setting used"
            val unit = when (grinder?.unit?.of(l)) {
                "klików" -> "klik"
                "clicks" -> "click"
                "na tarczy" -> "krok na tarczy"
                "on the dial" -> "step on the dial"
                else -> if (pl) "krok" else "step"
            }
            val action = if (pl) "Zmiel o 1 $unit ${if (change.delta < 0) "drobniej" else "grubiej"} niż $setting"
                else "Grind 1 $unit ${if (change.delta < 0) "finer" else "coarser"} than $setting"
            if (change.reason != "bitterFastCool") action
            else (if (pl) "Gorzka i za szybko, temperatury nie da się obniżyć: " else "Bitter and fast, the temperature cannot go lower: ") +
                action.replaceFirstChar { it.lowercase() }
        }
        change.kind == "temp" -> {
            val unit = if (units == Units.IMPERIAL) "°F" else "°C"
            val range = e.tempC?.let { " (${num(if (units == Units.IMPERIAL) it * 1.8 + 32 else it, 0)} → ${num(if (units == Units.IMPERIAL) (it + change.delta) * 1.8 + 32 else it + change.delta, 0)}$unit)" }.orEmpty()
            if (pl) "${if (change.delta > 0) "Podnieś" else "Obniż"} temperaturę o ${tempDelta(false)}$range"
            else "${if (change.delta > 0) "Raise" else "Lower"} temperature by ${tempDelta(false)}$range"
        }
        change.kind == "ratio" -> "${if (pl) { if (change.delta < 0) "Mocniej" else "Słabiej" } else { if (change.delta < 0) "Stronger" else "Weaker" }}: 1:${num(e.ratio, 1)} → 1:${num(e.ratio + change.delta, 1)}"
        change.reason == "noTaste" -> if (pl) "Dodaj smak, żeby dostać podpowiedź" else "Add taste to get a suggestion"
        else -> if (pl) "Kwaśne i gorzkie naraz: zostaw ustawienia, popraw równomierność zalewania"
            else "Sour and bitter together: keep the settings and pour more evenly"
    }
    return if (change.reason != "switchLever") text
    else (if (pl) "Poprzednia zmiana nie pomogła; " else "The previous change did not help; ") + text.replaceFirstChar { it.lowercase() }
}

internal fun comparisonValue(field: String, e: JournalEntry, grinders: List<Grinder>, units: Units, l: String): String = when (field) {
    "bean" -> e.bean?.takeIf { it.isNotEmpty() } ?: e.beanId
    "grinder" -> (e.entryGrinder(grinders)?.name ?: e.grinderName ?: e.grinderId)?.showName()
    "grind" -> e.grind?.takeIf { it.isNotEmpty() }
    "dose" -> fmtMass(Math.round(e.dose * 10) / 10.0, units)
    "water" -> fmtMass(Math.round(e.water).toDouble(), units)
    "bypass", "ice" -> e.brewSnapshot?.recipe?.let { r -> fmtMass(Math.round((if (field == "bypass") r.bypass else r.ice) ?: 0.0).toDouble(), units) }
    "ratio" -> "1:${num(Math.round(e.ratio * 10) / 10.0, 1)}"
    "tempC" -> (e.tempC ?: e.brewSnapshot?.recipe?.tempC)?.let { fmtTemp(it, units) }
    "recipe" -> e.recipeName.of(l)
    "recipeDefinition", "waterPlan" -> null
    "grinderInstance" -> e.grinderInstanceId
    "calibrationRev" -> e.calibrationRev?.toString()
    "grinderBurrs" -> e.grinderBurrs
    "grindStart" -> e.brewSnapshot?.grinder?.settingText
    "timeSec" -> (e.timeSec ?: e.brewSnapshot?.recipe?.timeSec)?.let(::fmtTime)
    "actualSec" -> e.actualSec?.let(::fmtTime)
    "rating" -> e.rating?.let { "$it/5" }
    "taste" -> TASTES.filter { it in e.taste.orEmpty() }.joinToString(", ") { tasteName(it, l) }.takeIf { it.isNotEmpty() }
    "waterProfile" -> e.waterSnapshot?.let { if (it.builtin) it.name else "${it.name} · ${if (l == "pl") "wer." else "rev."} ${it.revision}" }
    "waterGh" -> e.waterSnapshot?.let { "${num(Math.round(it.result.gh * 10) / 10.0, 1)} ppm" }
    "waterKh" -> e.waterSnapshot?.let { "${num(Math.round(it.result.kh * 10) / 10.0, 1)} ppm" }
    else -> null
} ?: "—"

internal fun comparisonSummary(changed: Int, manual: Boolean, l: String, fields: Int = 10) =
    if (manual) "${fields - changed} ${if (l == "pl") "bez zmian" else "unchanged"}"
    else if (changed == 0) { if (l == "pl") "Bez zmian" else "No changes" } else ""

/** The pair view lists these under its own Outcome heading, so its table leaves them out. */
internal val OUTCOME_FIELDS = setOf("actualSec", "rating", "taste")

/** A water/beverage captured-input edit: its own control row, labelled by the newer entry's mode; the older side is its equivalent amount. */
internal data class InputRow(val water: Boolean, val older: String, val from: Long, val to: Long)

internal fun inputRow(a: JournalEntry, b: JournalEntry, p: PairCompare): InputRow? {
    if ("input" !in p.changed) return null
    val (o, n) = if (p.older == a.id) a to b else b to a
    val s = o.brewSnapshot!!
    val t = n.brewSnapshot!!
    val water = t.input.brewMode == Mode.WATER
    return InputRow(water, o.id, Math.round(if (water) s.recipe.water else s.cup.toDouble()), Math.round(t.input.value))
}

/** [skip]: fields shown elsewhere; they leave the table and the unchanged count. A Water row repeating a water [input] row's numbers is left out too. */
internal fun tableChanges(a: JournalEntry, b: JournalEntry, skip: Set<String> = emptySet(), input: InputRow? = null) = diffEntries(a, b).filter {
    it.field !in skip && !(input?.water == true && it.field == "water" &&
        listOf(it.a, it.b).map { v -> v.jsonPrimitive.longOrNull } == if (input.older == a.id) listOf(input.from, input.to) else listOf(input.to, input.from))
}

@Composable
internal fun JournalComparison(state: AppState, a: JournalEntry, b: JournalEntry, manual: Boolean = false, skip: Set<String> = emptySet()) {
    val l = lang()
    val p = comparePair(a, b, state.catalog.grind.grinders)
    val input = inputRow(a, b, p)
    val changes = tableChanges(a, b, skip, input)
    if (p.confounded) Text(stringResource(R.string.stats_confounded), Modifier.padding(vertical = 8.dp), style = Swiss.body, color = LocalSwiss.current.accent)
    if (p.unknownInputs.isNotEmpty()) {
        val unknown = p.unknownInputs.map { stringResource(when (it) {
            "recipeDefinition" -> R.string.cmp_recipe_plan
            "bean" -> R.string.coffee
            "grinder" -> R.string.grinder
            "grinderInstance" -> R.string.cmp_grinder_unit
            "calibrationRev" -> R.string.cmp_calibration
            else -> R.string.water
        }) }
        Text("${stringResource(R.string.cmp_unknown)}: ${unknown.joinToString(", ")}", style = Swiss.body)
    }
    Text(stringResource(when (p.grinderScope) {
        "legacyModel" -> R.string.cmp_legacy_model
        "instance" -> R.string.cmp_instance_scope
        else -> R.string.cmp_mixed_scope
    }) + " · " + stringResource(when {
        a.beanId.isNullOrEmpty() || b.beanId.isNullOrEmpty() -> R.string.cmp_unidentified
        a.beanId == b.beanId -> R.string.cmp_bean_profile
        else -> R.string.cmp_different_beans
    }), style = Swiss.caption)
    if (input != null)
        Kv(stringResource(if (input.water) R.string.cmp_input_water else R.string.cmp_input_cup), "${fmtMass(input.from.toDouble(), state.units)} → ${fmtMass(input.to.toDouble(), state.units)}")
    if (manual) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for (entry in listOf(a, b)) Column(Modifier.weight(1f)) {
                Text(journalDate(entry.brewedAt), style = Swiss.meta)
                Text(entry.recipeName.of(l), style = Swiss.body)
            }
        }
    }
    for (change in changes) {
        val label = stringResource(comparisonLabel(change.field))
        val summary = change.field in listOf("recipeDefinition", "waterPlan")
        val old = if (summary) stringResource(R.string.cmp_recorded) else comparisonValue(change.field, a, state.catalog.grind.grinders, state.units, l)
        val new = if (summary) stringResource(R.string.cmp_different) else comparisonValue(change.field, b, state.catalog.grind.grinders, state.units, l)
        if (manual) {
            Label(label)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(old, Modifier.weight(1f), style = Swiss.body)
                Text(new, Modifier.weight(1f), style = Swiss.body)
            }
            Hair()
        } else Kv(label, "$old → $new")
    }
    val summary = if (manual) "" else comparisonSummary(changes.size + (if (input != null) 1 else 0), false, l)
    if (summary.isNotEmpty()) Text(summary, style = Swiss.body)
}

internal fun comparisonLabel(field: String): Int = when (field) {
    "bean" -> R.string.coffee; "grinder" -> R.string.grinder; "grind" -> R.string.grind
    "dose" -> R.string.coffee; "water" -> R.string.water_in; "ratio" -> R.string.ratio
    "tempC" -> R.string.temp; "actualSec" -> R.string.time; "rating" -> R.string.journal_rating_short
    "waterProfile" -> R.string.water_profile_short; "waterGh" -> R.string.water_gh; "waterKh" -> R.string.water_kh
    "recipe" -> R.string.recipe_water
    "recipeDefinition" -> R.string.cmp_recipe_plan; "waterPlan" -> R.string.cmp_water_plan
    "grinderInstance" -> R.string.cmp_grinder_unit; "calibrationRev" -> R.string.cmp_calibration
    "grinderBurrs" -> R.string.cmp_burrs; "timeSec" -> R.string.cmp_planned_time
    "grindStart" -> R.string.cmp_start_grind
    "bypass" -> R.string.cmp_bypass; "ice" -> R.string.ice
    else -> R.string.journal_taste_short
}
