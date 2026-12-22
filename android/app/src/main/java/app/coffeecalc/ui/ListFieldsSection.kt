package app.coffeecalc.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.ListField

/** Settings → Recipe list: which numbers each recipe row shows (any combination, none allowed). */
@Composable
fun ListFieldsSection(state: AppState) {
    val c = LocalSwiss.current
    Hint(stringResource(R.string.recipe_list_hint))
    for (f in ListField.entries) {
        val on = f in state.listFields
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(on, role = Role.Switch) { v -> state.updateListFields(if (v) state.listFields + f else state.listFields - f) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(when (f) {
                ListField.DOSE -> R.string.coffee; ListField.WATER -> R.string.water; ListField.BEVERAGE -> R.string.beverage
                ListField.RATIO -> R.string.ratio; ListField.TIME -> R.string.time; ListField.GRIND -> R.string.grind
            }), Modifier.weight(1f), style = Swiss.row, color = c.ink)
            Switch(on, onCheckedChange = null)
        }
    }
}
