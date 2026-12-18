@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.Hardness
import app.coffeecalc.R
import app.coffeecalc.domain.validWater
import app.coffeecalc.domain.num
import app.coffeecalc.domain.ppmToDh
import app.coffeecalc.domain.ppmToGpg

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaterScreen(state: AppState) {
    val l = lang()
    val recipes = state.catalog.water.recipes
    // The first recipe in water.json is the default (Holy Water, the app creator's pick).
    var pick by remember { mutableStateOf(recipes.first().id) }
    var gh by remember { mutableDoubleStateOf(recipes.first().gh) }
    var kh by remember { mutableDoubleStateOf(recipes.first().kh) }
    var liters by remember { mutableDoubleStateOf(1.0) }
    var direct by remember { mutableStateOf(false) }
    fun hard(ppm: Double) = when (state.hardness) {
        Hardness.PPM -> "${num(ppm, 1)} ppm"
        Hardness.DH -> "${num(ppmToDh(ppm), 2)} °dH"
        Hardness.GPG -> "${num(ppmToGpg(ppm), 2)} gpg"
    }
    val w = state.water

    TabScaffold { mod ->
    Column(mod.verticalScroll(rememberScrollState())) {
        ResumeRow()
        ScreenTitle(stringResource(R.string.water))
        Section(stringResource(R.string.recipe_water), rule = false) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recipes.forEach { r ->
                    FilterChip(
                        selected = pick == r.id,
                        onClick = { pick = r.id; gh = r.gh; kh = r.kh },
                        label = { Text(r.name + if (r.verified) "" else " *") },
                    )
                }
                FilterChip(selected = pick == "custom", onClick = { pick = "custom" }, label = { Text(stringResource(R.string.custom)) })
            }
            recipes.firstOrNull { it.id == pick }?.let { r ->
                Text(listOf(r.note.of(l), "GH ${hard(r.gh)}", "KH ${hard(r.kh)}", r.source.author).filter { it.isNotEmpty() }.joinToString(" · "),
                    Modifier.padding(top = 8.dp), style = Swiss.caption, color = LocalSwiss.current.secondary)
                if (!r.verified) Row(Modifier.padding(top = 8.dp)) { Badge(stringResource(R.string.unverified)) }
            }
        }
        Section(stringResource(R.string.ppm_note)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                NumberField("GH", gh, { gh = it; pick = "custom" }, Modifier.weight(1f))
                NumberField("KH", kh, { kh = it; pick = "custom" }, Modifier.weight(1f))
            }
            NumberField(stringResource(R.string.volume), liters, { liters = it }, Modifier.padding(top = 8.dp))
            Choice(listOf(false to stringResource(R.string.concentrates), true to stringResource(R.string.direct_salts)), direct, { direct = it },
                Modifier.padding(top = 16.dp))
        }
        Section {
            if (!validWater(gh, kh, liters, direct)) Text(if (l == "pl") "Niepoprawne wartości: GH/KH ≥ 0, litry > 0; suma koncentratów ≤ 1000 ppm." else "Invalid values: GH/KH ≥ 0, litres > 0; concentrate sum ≤ 1000 ppm.")
            else if (!direct) {
                val c = w.concentrate(gh, kh, liters)
                Big(stringResource(R.string.hardness_conc), "${num(c.hardnessG, 1)} g", "≈ ${num(c.hardnessG, 1)} ml")
                Big(stringResource(R.string.buffer_conc), "${num(c.bufferG, 1)} g", "≈ ${num(c.bufferG, 1)} ml")
                Big(stringResource(R.string.distilled), "${num(c.distilledG, 0)} g", accent = true)
            } else {
                val d = w.direct(gh, kh, liters)
                Big("MgSO4·7H2O", "${num(d.mgso4G, 3)} g")
                Big("NaHCO3", "${num(d.nahco3G, 3)} g")
                Big(stringResource(R.string.distilled), "${num(liters * 1000, 0)} g", accent = true)
                if (d.mgso4G < 0.1 || d.nahco3G < 0.1) Text(stringResource(R.string.small_dose), Modifier.padding(top = 12.dp), color = LocalSwiss.current.accent)
            }
        }
        Section(stringResource(R.string.prepare)) {
            Text("${stringResource(R.string.hardness_conc)}: ${num(w.mgso4PerLitre, 2)} g MgSO4·7H2O ${stringResource(R.string.per_litre)}", style = Swiss.body, color = LocalSwiss.current.ink)
            Text("${stringResource(R.string.buffer_conc)}: ${num(w.nahco3PerLitre, 2)} g NaHCO3 ${stringResource(R.string.per_litre)}",
                Modifier.padding(top = 8.dp, bottom = 48.dp), style = Swiss.body, color = LocalSwiss.current.ink)
        }
    }
    }
}

/** Name left, value right in stronger type (no dial per field). */
@Composable
private fun Big(label: String, value: String, note: String? = null, accent: Boolean = false) {
    Kv(label, value, valueStyle = Swiss.action.copy(color = if (accent) LocalSwiss.current.accent else LocalSwiss.current.ink), note = note)
}
