package app.coffeecalc.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import app.coffeecalc.domain.RecipeFile
import app.coffeecalc.domain.importRecipes
import app.coffeecalc.domain.json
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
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
            item("group-${g.id}") { Section(g.name.of(l)) {} }
            c.methods.filter { it.group == g.id }.forEach { m ->
                val list = c.recipes.filter { it.method == m.id }
                val open = m.id in expanded
                item("method-${m.id}") {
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
                if (open) items(list, key = { "recipe-${it.id}" }) { r ->
                    Column(Modifier.animateItem().padding(start = 44.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        RecipeRow(r, state, onOpen)
                    }
                }
                item("rule-${m.id}") { HorizontalDivider(Modifier.animateItem(), color = MaterialTheme.colorScheme.outlineVariant) }
            }
        }
        item { Spacer(Modifier.height(48.dp)) }
    }
}

@Composable
fun MineScreen(state: AppState, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val l = lang()
    var message by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            message = runCatching {
                val raw = json.encodeToString(RecipeFile(1, state.mine.toList()))
                requireNotNull(ctx.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(raw) }
                if (l == "pl") "Wyeksportowano" else "Exported"
            }.getOrElse { if (l == "pl") "Błąd eksportu" else "Export failed" }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            message = runCatching {
                val raw = requireNotNull(ctx.contentResolver.openInputStream(uri)).bufferedReader().use { it.readText() }
                check(state.replaceMine(importRecipes(raw, state.mine.toList(), state.catalog.brew.methods, state.catalog.brew.recipes)))
                if (l == "pl") "Zaimportowano" else "Imported"
            }.getOrElse { if (l == "pl") "Błąd importu" else "Import failed" }
        }
    }
    LazyColumn(Modifier.padding(horizontal = 24.dp)) {
        item { Title(stringResource(R.string.mine)) }
        item {
            Row {
                TextButton(onClick = { export.launch("coffee-recipes.json") }) { Text(if (l == "pl") "Eksport JSON" else "Export JSON") }
                TextButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Import JSON") }
            }
            Text(message)
            if (state.storageError) Text(if (l == "pl") "Błąd odczytu lub zapisu danych" else "Data read or write failed")
        }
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
            // A vertical list: full model names do not fit a connected button group, and the list will grow.
            Column(Modifier.selectableGroup().padding(top = 8.dp)) {
                state.catalog.grind.grinders.forEachIndexed { i, g ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(selected = g.id == state.grinder, role = Role.RadioButton) { state.updateGrinder(g.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(g.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        RadioButton(selected = g.id == state.grinder, onClick = null)
                    }
                }
            }
        }
        Section {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dynamic_color), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(state.dynamicColor, state::updateDynamicColor)
            }
        }
    }
}
