@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.coffeecalc.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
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

/**
 * Pops up once after an update. "Don't show again" turns the pref off; any close marks the version seen.
 * Own scrim and card instead of AlertDialog, so both animate in and out with the expressive motion scheme.
 */
@Composable
fun WhatsNewDialog(state: AppState) {
    val r = state.pendingWhatsNew ?: return
    val motion = MaterialTheme.motionScheme
    val shown = remember(r.version) { MutableTransitionState(false) }
    var after by remember(r.version) { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(r.version) { shown.targetState = true }
    // The action runs once the exit animation has finished; it hides the dialog by marking the version seen.
    LaunchedEffect(shown.isIdle, shown.currentState) { if (shown.isIdle && !shown.currentState) after?.invoke() }
    fun close(action: () -> Unit) { if (after == null) { after = action; shown.targetState = false } }
    val seen = { close(state::markWhatsNewSeen) }

    Dialog(onDismissRequest = seen, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) } // the scrim below fades instead of the platform dim
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AnimatedVisibility(shown, enter = fadeIn(motion.slowEffectsSpec()), exit = fadeOut(motion.fastEffectsSpec())) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                    .clickable(interactionSource = null, indication = null, onClick = seen).clearAndSetSemantics {})
            }
            AnimatedVisibility(
                shown,
                enter = fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.88f) +
                    slideInVertically(motion.defaultSpatialSpec()) { it / 6 },
                exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.94f),
            ) {
                Surface(
                    Modifier.padding(horizontal = 24.dp, vertical = 48.dp).widthIn(max = 560.dp).systemBarsPadding(),
                    shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor,
                ) {
                    Column(Modifier.padding(top = 24.dp, start = 24.dp, end = 24.dp, bottom = 16.dp).semantics { paneTitle = r.version }) {
                        Text(stringResource(R.string.whats_new_in, r.version), style = MaterialTheme.typography.headlineSmall, color = LocalSwiss.current.ink)
                        Column(Modifier.weight(1f, fill = false).padding(top = 8.dp).verticalScroll(rememberScrollState())) { Notes(r) }
                        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                            TextButton(colors = inkText(), onClick = { close { state.updateWhatsNewEnabled(false); state.markWhatsNewSeen() } }, shapes = ButtonDefaults.shapes()) {
                                Text(stringResource(R.string.dont_show_again))
                            }
                            TextButton(colors = inkText(), onClick = seen, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.ok)) }
                        }
                    }
                }
            }
        }
    }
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
