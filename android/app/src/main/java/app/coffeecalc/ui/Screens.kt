@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import app.coffeecalc.domain.RecipeFile
import app.coffeecalc.domain.importRecipes
import app.coffeecalc.domain.json
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ButtonDefaults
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
import app.coffeecalc.R
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.fmtMass
import app.coffeecalc.domain.num
import app.coffeecalc.domain.ratio


/** Expressive segmented row: rows of one list share a container, corners round only at the group's ends. */
@Composable
private fun RecipeRow(r: Recipe, state: AppState, onOpen: (String) -> Unit, index: Int, count: Int, trailing: @Composable () -> Unit = {}) {
    val l = lang()
    SegmentedListItem(
        onClick = { onOpen(r.id) },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = Modifier.padding(bottom = 2.dp),
        supportingContent = {
            Text("1:${num(r.ratio, 1)} · ${fmtMass(r.dose, state.units)} · ${r.source.author}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.id.startsWith("community-")) Badge(stringResource(R.string.community_badge))
                else if (!r.verified) Badge(stringResource(R.string.unverified))
                trailing()
            }
        },
    ) { Text(r.name.of(l), style = MaterialTheme.typography.titleMedium) }
}

@Composable
fun BrewScreen(state: AppState, onOpen: (String) -> Unit) {
    val l = lang()
    val c = state.catalog.brew
    // Methods start collapsed; expanded ids survive rotation.
    var expanded by rememberSaveable { mutableStateOf(setOf<String>()) }
    TabScaffold(stringResource(R.string.brew)) { pad, scroll ->
    LazyColumn(scroll.padding(pad).padding(horizontal = 24.dp)) {
        val visible = c.methods.filter { it.id !in state.hiddenMethods }
        if (visible.isEmpty()) item { Hint(stringResource(R.string.all_hidden)) }
        c.groups.forEach { g ->
            val inGroup = visible.filter { it.group == g.id }
            if (inGroup.isEmpty()) return@forEach
            item("group-${g.id}") { Section(g.name.of(l)) {} }
            inGroup.forEach { m ->
                val list = (c.recipes + state.communityVisible).filter { it.method == m.id }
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
                if (open) itemsIndexed(list, key = { _, r -> "recipe-${r.id}" }) { i, r ->
                    Column(Modifier.animateItem().padding(bottom = if (i == list.lastIndex) 12.dp else 0.dp)) {
                        RecipeRow(r, state, onOpen, i, list.size)
                    }
                }
                item("rule-${m.id}") { HorizontalDivider(Modifier.animateItem(), color = MaterialTheme.colorScheme.outlineVariant) }
            }
        }
        item { Spacer(Modifier.height(48.dp)) }
    }
    }
}

@Composable
fun MineScreen(state: AppState, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val l = lang()
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // File IO runs off the main thread; the loading indicator shows while it works.
    fun work(ok: String, fail: String, block: suspend () -> Unit) = scope.launch {
        busy = true
        message = runCatching { withContext(Dispatchers.IO) { block() }; ok }.getOrElse { fail }
        busy = false
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work(if (l == "pl") "Wyeksportowano" else "Exported", if (l == "pl") "Błąd eksportu" else "Export failed") {
            val raw = json.encodeToString(RecipeFile(1, state.mine.toList()))
            requireNotNull(ctx.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(raw) }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work(if (l == "pl") "Zaimportowano" else "Imported", if (l == "pl") "Błąd importu" else "Import failed") {
            val raw = requireNotNull(ctx.contentResolver.openInputStream(uri)).bufferedReader().use { it.readText() }
            val merged = importRecipes(raw, state.mine.toList(), state.catalog.brew.methods, state.catalog.brew.recipes)
            withContext(Dispatchers.Main) { check(state.replaceMine(merged)) }
        }
    }
    TabScaffold(stringResource(R.string.mine)) { pad, scroll ->
    LazyColumn(scroll.padding(pad).padding(horizontal = 24.dp)) {
        item {
            Row {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { export.launch("coffee-recipes.json") }) { Text(if (l == "pl") "Eksport JSON" else "Export JSON") }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Import JSON") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (busy) ContainedLoadingIndicator(Modifier.size(40.dp))
                Text(if (busy) stringResource(R.string.working) else message)
            }
            if (state.storageError) Text(if (l == "pl") "Błąd odczytu lub zapisu danych" else "Data read or write failed")
        }
        item { Section {} }
        if (state.mine.isEmpty()) item { Text(stringResource(R.string.no_mine), Modifier.padding(top = 16.dp)) }
        val list = state.mine.toList()
        itemsIndexed(list, key = { _, r -> r.id }) { i, r ->
            RecipeRow(r, state, onOpen, i, list.size) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { state.removeMine(r) }) { Text(stringResource(R.string.delete)) }
            }
        }
    }
    }
}

@Composable
fun SettingsScreen(state: AppState, onOnboarding: () -> Unit) {
    TabScaffold(stringResource(R.string.settings)) { pad, scroll ->
    Column(scroll.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Section(stringResource(R.string.language)) { LanguageChoice() }
        Section(stringResource(R.string.units)) { UnitsChoice(state) }
        Section(stringResource(R.string.hardness_unit)) { HardnessChoice(state) }
        Section(stringResource(R.string.grinder)) { GrinderList(state) }
        Section(stringResource(R.string.community)) {
            Hint(stringResource(R.string.community_hint))
            val scope = rememberCoroutineScope()
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.community_on), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(state.communityEnabled, { on -> state.updateCommunityEnabled(on); if (on) scope.launch { state.refreshCommunity(force = true) } })
            }
            if (state.communityEnabled) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(shapes = ButtonDefaults.shapes(), enabled = !state.communityLoading, onClick = { scope.launch { state.refreshCommunity(force = true) } }) {
                    Text(stringResource(R.string.refresh))
                }
                if (state.communityLoading) ContainedLoadingIndicator(Modifier.size(40.dp))
                else Text(
                    if (state.communityError) stringResource(R.string.community_error)
                    else stringResource(R.string.community_count, state.community.size,
                        if (state.communityAt == 0L) "—" else java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(state.communityAt))),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Section(stringResource(R.string.methods)) { Hint(stringResource(R.string.methods_hint)); MethodList(state) }
        Section {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dynamic_color), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(state.dynamicColor, state::updateDynamicColor)
            }
        }
        Section {
            OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = onOnboarding, modifier = Modifier.padding(top = 16.dp, bottom = 48.dp)) { Text(stringResource(R.string.show_onboarding)) }
        }
    }
    }
}
