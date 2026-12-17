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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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

/** Vertical radio list: full model names do not fit a connected button group, and the list grows. */
@Composable
fun GrinderList(state: AppState) {
    Column(Modifier.selectableGroup()) {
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

/** One switch per method; off hides it from the Brew list. */
@Composable
fun MethodList(state: AppState) {
    val l = lang()
    Column {
        state.catalog.brew.methods.forEachIndexed { i, m ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val shown = m.id !in state.hiddenMethods
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .toggleable(value = shown, role = Role.Switch) { state.setMethodHidden(m.id, !it) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MethodIcon(m.icon)
                Text(m.name.of(l), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(checked = shown, onCheckedChange = null)
            }
        }
    }
}

@Composable
fun Hint(text: String) = Text(text, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
