package app.coffeecalc.ui

import android.app.LocaleManager
import android.os.LocaleList
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.Hardness
import app.coffeecalc.R
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.Units
import app.coffeecalc.domain.fmtMass
import app.coffeecalc.domain.num
import app.coffeecalc.domain.ratio

@Composable
fun Title(text: String) = Text(text, Modifier.padding(top = 32.dp, bottom = 8.dp), style = MaterialTheme.typography.displaySmall)

@Composable
private fun RecipeRow(r: Recipe, state: AppState, onOpen: (String) -> Unit, trailing: @Composable () -> Unit = {}) {
    val l = lang()
    Row(Modifier.fillMaxWidth().clickable { onOpen(r.id) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(r.name.of(l), style = MaterialTheme.typography.titleMedium)
            Text("1:${num(r.ratio, 1)} · ${fmtMass(r.dose, state.units)} · ${r.source.author}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!r.verified) Badge(stringResource(R.string.unverified))
        trailing()
    }
}

@Composable
fun BrewScreen(state: AppState, onOpen: (String) -> Unit) {
    val l = lang()
    val c = state.catalog.brew
    // Methods start collapsed; expanded ids survive rotation.
    var expanded by rememberSaveable { mutableStateOf(setOf<String>()) }
    LazyColumn(Modifier.padding(horizontal = 24.dp)) {
        item { Title(stringResource(R.string.brew)) }
        c.groups.forEach { g ->
            item(g.id) { Section(g.name.of(l)) {} }
            c.methods.filter { it.group == g.id }.forEach { m ->
                val list = c.recipes.filter { it.method == m.id }
                val open = m.id in expanded
                item(m.id) {
                    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
                    Row(
                        Modifier.fillMaxWidth().animateItem()
                            .clickable { expanded = if (open) expanded - m.id else expanded + m.id }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        MethodIcon(m.icon)
                        Text(m.name.of(l), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        Text("${list.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.rotate(turn))
                    }
                }
                if (open) items(list, key = { it.id }) { r ->
                    Column(Modifier.animateItem().padding(start = 44.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        RecipeRow(r, state, onOpen)
                    }
                }
                item("${m.id}-rule") { HorizontalDivider(Modifier.animateItem(), color = MaterialTheme.colorScheme.outlineVariant) }
            }
        }
        item { Spacer(Modifier.height(48.dp)) }
    }
}

@Composable
fun MineScreen(state: AppState, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.padding(horizontal = 24.dp)) {
        item { Title(stringResource(R.string.mine)) }
        item { Section {} }
        if (state.mine.isEmpty()) item { Text(stringResource(R.string.no_mine), Modifier.padding(top = 16.dp)) }
        items(state.mine.toList(), key = { it.id }) { r ->
            RecipeRow(r, state, onOpen) {
                TextButton(onClick = { state.removeMine(r) }) { Text(stringResource(R.string.delete)) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
fun SettingsScreen(state: AppState) {
    val ctx = LocalContext.current
    val lm = ctx.getSystemService(LocaleManager::class.java)
    val current = lm.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language ?: ""
    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Title(stringResource(R.string.settings))
        Section(stringResource(R.string.language)) {
            Choice(listOf("" to stringResource(R.string.system), "pl" to "Polski", "en" to "English"), current, { tag ->
                lm.applicationLocales = if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
            })
        }
        Section(stringResource(R.string.units)) {
            Choice(listOf(Units.METRIC to stringResource(R.string.metric), Units.IMPERIAL to stringResource(R.string.imperial)), state.units, state::updateUnits)
        }
        Section(stringResource(R.string.hardness_unit)) {
            Choice(listOf(Hardness.PPM to "ppm", Hardness.DH to "°dH", Hardness.GPG to "gpg"), state.hardness, state::updateHardness)
        }
        Section(stringResource(R.string.grinder)) {
            Choice(state.catalog.grind.grinders.map { it.id to it.name }, state.grinder, state::updateGrinder)
        }
        Section {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dynamic_color), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(state.dynamicColor, state::updateDynamicColor)
            }
        }
    }
}
