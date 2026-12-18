@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import android.app.LocaleManager
import android.os.LocaleList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import app.coffeecalc.domain.num
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.Hardness
import app.coffeecalc.R
import app.coffeecalc.domain.Units

// Preference controls shared by Settings and onboarding.

@Composable
fun LanguageChoice() {
    val lm = LocalContext.current.getSystemService(LocaleManager::class.java)
    val current = lm.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language ?: ""
    Choice(listOf("" to stringResource(R.string.system), "pl" to "Polski", "en" to "English"), current, { tag ->
        lm.applicationLocales = if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    })
}

@Composable
fun UnitsChoice(state: AppState) =
    Choice(listOf(Units.METRIC to stringResource(R.string.metric), Units.IMPERIAL to stringResource(R.string.imperial)), state.units, state::updateUnits)

@Composable
fun HardnessChoice(state: AppState) =
    Choice(listOf(Hardness.PPM to "ppm", Hardness.DH to "°dH", Hardness.GPG to "gpg"), state.hardness, state::updateHardness)

/** Segmented radio list: full model names do not fit a connected button group, and the list grows. */
@Composable
fun GrinderList(state: AppState) {
    val list = state.catalog.grind.grinders
    Column(Modifier.selectableGroup()) {
        list.forEachIndexed { i, g ->
            SegmentedListItem(
                selected = g.id == state.grinder,
                onClick = { state.updateGrinder(g.id) },
                shapes = ListItemDefaults.segmentedShapes(i, list.size),
                modifier = Modifier.padding(bottom = 2.dp),
                supportingContent = { Text("${num(g.umPerStep, 1)} µm / ${g.unit.of(lang())}") },
                trailingContent = { RadioButton(selected = g.id == state.grinder, onClick = null) },
            ) { Text(g.name, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** One segmented switch row per method; off hides it from the Brew list. */
@Composable
fun MethodList(state: AppState) {
    val l = lang()
    val list = state.catalog.brew.methods
    val allShown = state.hiddenMethods.isEmpty()
    Column {
        // One button flips the whole list: hide all when everything is shown, otherwise show all.
        OutlinedButton(colors = inkOutlined(), 
            onClick = { state.updateHidden(if (allShown) list.map { it.id }.toSet() else emptySet()) },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(bottom = 12.dp),
        ) { Text(stringResource(if (allShown) R.string.hide_all else R.string.show_all)) }
        list.forEachIndexed { i, m ->
            val shown = m.id !in state.hiddenMethods
            SegmentedListItem(
                checked = shown,
                onCheckedChange = { state.setMethodHidden(m.id, !it) },
                shapes = ListItemDefaults.segmentedShapes(i, list.size),
                modifier = Modifier.padding(bottom = 2.dp),
                leadingContent = { MethodIcon(m.icon) },
                trailingContent = { Switch(checked = shown, onCheckedChange = null) },
            ) { Text(m.name.of(l), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
fun Hint(text: String) = Text(text, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
