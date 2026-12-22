package app.coffeecalc.ui

import android.os.VibratorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.domain.FeedbackPrefs
import app.coffeecalc.feedback.Sensory
import app.coffeecalc.feedback.rememberFeedback

/** Settings → Sound & vibration: five independent switches and one-shot previews. Opening it plays nothing. */
@Composable
fun SoundSection(state: AppState) {
    val c = LocalSwiss.current
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val fb = rememberFeedback()
    val vibrates = remember { ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator?.hasVibrator() == true }
    val p = state.feedback
    // The new value counts at once: switching a category off is silent, switching on confirms with the new setting.
    fun set(v: FeedbackPrefs, on: Boolean) { if (state.updateFeedback(v)) { Sensory.warm(); fb(if (on) FeedbackEvent.ON else FeedbackEvent.OFF) } }
    @Composable fun Toggle(label: Int, checked: Boolean, enabled: Boolean = true, note: String? = null, change: (Boolean) -> FeedbackPrefs) =
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, enabled, Role.Switch) { set(change(it), it) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(label), style = Swiss.row, color = if (enabled) c.ink else c.secondary)
                note?.let { Text(it, style = Swiss.caption, color = c.secondary) }
            }
            Switch(checked, onCheckedChange = null, enabled = enabled) // the row toggles: no second effect from the switch
        }
    val noVibration = if (vibrates) null else stringResource(R.string.fb_no_vibrator)
    Toggle(R.string.fb_touch, p.touchHaptics) { p.copy(touchHaptics = it) }
    Toggle(R.string.fb_ui_sounds, p.uiSounds) { p.copy(uiSounds = it) }
    Toggle(R.string.fb_dial_clicks, p.dialClicks, enabled = p.uiSounds) { p.copy(dialClicks = it) }
    Toggle(R.string.fb_brew_sounds, p.brewSounds) { p.copy(brewSounds = it) }
    Toggle(R.string.fb_brew_vibration, p.brewVibration && vibrates, enabled = vibrates, note = noVibration) { p.copy(brewVibration = it) }
    Hint(stringResource(R.string.fb_hint))
    Text(stringResource(R.string.fb_preview), Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.secondary)
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable fun Try(label: Int, e: FeedbackEvent, vibration: Boolean = false) =
            OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { Sensory.preview(ctx, e, vibration, haptic) }) { Text(stringResource(label)) }
        Try(R.string.fb_try_ui, FeedbackEvent.SAVE)
        Try(R.string.fb_try_dial, FeedbackEvent.MARK)
        Try(R.string.fb_try_brew, FeedbackEvent.STEP)
        if (vibrates) Try(R.string.fb_try_vibration, FeedbackEvent.FINISH, vibration = true)
    }
}
