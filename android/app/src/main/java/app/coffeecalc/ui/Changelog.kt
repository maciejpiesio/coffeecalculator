@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.coffeecalc.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.Release
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A release's items as dashed lines. */
@Composable
private fun Notes(r: Release) {
    val c = LocalSwiss.current
    val l = lang()
    Column {
        r.items.forEach { item ->
            Row(Modifier.padding(top = 8.dp)) {
                Text("–", Modifier.padding(end = 8.dp), style = Swiss.body, color = c.secondary)
                Text(item.of(l), style = Swiss.body, color = c.ink)
            }
        }
    }
}

private fun date(iso: String) = runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrDefault(iso)

/** Pops up once after an update. "Don't show again" turns the pref off; any close marks the version seen. */
@Composable
fun WhatsNewDialog(state: AppState) {
    val r = state.pendingWhatsNew ?: return
    AlertDialog(
        onDismissRequest = state::markWhatsNewSeen,
        title = { Text(stringResource(R.string.whats_new_in, r.version)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Notes(r) } },
        confirmButton = { TextButton(colors = inkText(), onClick = state::markWhatsNewSeen, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.ok)) } },
        dismissButton = {
            TextButton(colors = inkText(), onClick = { state.updateWhatsNewEnabled(false); state.markWhatsNewSeen() }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.dont_show_again))
            }
        },
    )
}

/** Settings: the pop-up switch and every release, newest first. */
@Composable
fun ChangelogSection(state: AppState) {
    val c = LocalSwiss.current
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.whats_new_show), Modifier.weight(1f), style = Swiss.row, color = c.ink)
        Switch(state.whatsNewEnabled, state::updateWhatsNewEnabled)
    }
    TextButton(colors = inkText(), onClick = { open = !open }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
        Text(stringResource(if (open) R.string.changelog_hide else R.string.changelog_all))
    }
    if (open) state.changelog.forEach { r ->
        Column(Modifier.padding(top = 16.dp)) {
            Text(r.version, Modifier.semantics { heading() }, style = Swiss.row, color = c.ink)
            Text(date(r.date), style = Swiss.caption, color = c.secondary)
            Notes(r)
        }
    }
}
