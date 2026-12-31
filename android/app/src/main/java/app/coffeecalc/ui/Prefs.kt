@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import app.coffeecalc.domain.showName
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
import androidx.compose.material3.Switch
import androidx.compose.material3.RadioButton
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
import app.coffeecalc.ThemeMode
import androidx.compose.foundation.border
import app.coffeecalc.R
import app.coffeecalc.domain.Units
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import app.coffeecalc.domain.moveGear
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background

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

/** Owned grinder control shared by Settings and onboarding. */
@Composable
fun GrinderList(state: AppState) {
    val l = lang()
    val list = state.catalog.grind.grinders
    Column {
        list.forEachIndexed { i, g ->
            val checked = g.id in state.grinders
            // The last owned grinder stays on and reads as on (not greyed out); its row says why.
            val locked = checked && state.grinders.size <= 1
            SegmentedListItem(
                checked = checked,
                onCheckedChange = { on ->
                    if (!locked) state.updateGrinders(if (on) state.grinders + g.id else state.grinders - g.id)
                },
                shapes = ListItemDefaults.segmentedShapes(i, list.size),
                modifier = Modifier.padding(bottom = 2.dp),
                supportingContent = {
                    Column {
                        Text(grinderSummary(g, l))
                        if (locked) Text(stringResource(R.string.grinder_last_one))
                    }
                },
                trailingContent = { Switch(checked = checked, onCheckedChange = null) },
            ) { Text(g.name.showName(), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
fun GrinderDefaultChoice(state: AppState) {
    val last = stringResource(R.string.grinder_last_used)
    Dropdown(stringResource(R.string.grinder_for_recipes), listOf<String?>(null) + state.grinders,
        state.grinderDefault?.takeIf { it in state.grinders },
        { id -> id?.let { state.grinderName(it) } ?: last }, state::updateGrinderDefault)
}

@Composable
fun ThemeChoice(state: AppState) =
    Choice(listOf(ThemeMode.SYSTEM to stringResource(R.string.system), ThemeMode.LIGHT to stringResource(R.string.theme_light), ThemeMode.DARK to stringResource(R.string.theme_dark)), state.themeMode, state::updateThemeMode)

/** Palette dropdown; each option shows its background, ink and accent in the current mode. */
@Composable
fun PaletteChoice(state: AppState) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val swiss = stringResource(R.string.palette_swiss)
    Dropdown(stringResource(R.string.palette), Palettes.keys.toList(), state.palette, { if (it == "swiss") swiss else Palettes.getValue(it).name }, state::updatePalette,
        leading = { id ->
            val p = Palettes.getValue(id).let { if (dark) it.dark else it.light }
            Row(Modifier.border(1.dp, p.divider)) { listOf(p.bg, p.ink, p.accent).forEach { Box(Modifier.size(12.dp, 24.dp).background(it)) } }
        })
}

/** One segmented switch row per method (off hides it from the Brew list), in the user's gear order; "Reorder" swaps the switches for a handle and up/down. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MethodList(state: AppState) {
    val l = lang()
    val list = state.gear
    val allShown = state.hiddenMethods.isEmpty()
    var reorder by rememberSaveable { mutableStateOf(false) }
    Column {
        FlowRow(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // One button flips the whole list: hide all when everything is shown, otherwise show all.
            if (!reorder) OutlinedButton(colors = inkOutlined(),
                onClick = { state.updateHidden(if (allShown) list.map { it.id }.toSet() else emptySet()) },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(if (allShown) R.string.hide_all else R.string.show_all)) }
            OutlinedButton(colors = inkOutlined(), onClick = { reorder = !reorder }, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.semantics { stateDescription = if (reorder) "✓" else "" }) {
                Text(stringResource(if (reorder) R.string.reorder_done else R.string.reorder))
            }
            if (reorder && state.gearOrder != null) OutlinedButton(colors = inkOutlined(), onClick = { state.updateGearOrder(null) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.reset_order))
            }
        }
        if (reorder) ReorderList(state, list, l)
        else list.forEachIndexed { i, m ->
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

/**
 * Drag the handle (every half row moves one place) or use the 48 dp up/down buttons, which TalkBack reads with the method name.
 * The finger is tracked in root coordinates: after a move the row is laid out one place further, so local deltas would jump.
 */
@Composable
private fun ReorderList(state: AppState, list: List<app.coffeecalc.domain.Method>, l: String) {
    val c = LocalSwiss.current
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var startY by remember { mutableFloatStateOf(0f) }
    var shift by remember { mutableFloatStateOf(0f) }
    fun move(id: String, by: Int) = state.updateGearOrder(moveGear(state.gear.map { it.id }, id, by))
    Hint(stringResource(R.string.drag_hint))
    // key: the composition follows the method, so a drag in progress survives the move.
    list.forEachIndexed { i, m -> key(m.id) {
        val name = m.name.of(l)
        val handle = remember(m.id) { arrayOfNulls<LayoutCoordinates>(1) }
        var rowPx by remember(m.id) { mutableIntStateOf(0) }
        Column(Modifier.onSizeChanged { rowPx = it.height }.zIndex(if (dragging == m.id) 1f else 0f).graphicsLayer { translationY = if (dragging == m.id) offset else 0f }.background(c.bg)) {
            Row(Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(Swiss.hit).onGloballyPositioned { handle[0] = it }.pointerInput(m.id) {
                    detectDragGestures(
                        onDragStart = { p -> dragging = m.id; startY = handle[0]?.localToRoot(p)?.y ?: 0f; shift = 0f; offset = 0f },
                        onDragEnd = { dragging = null; offset = 0f },
                        onDragCancel = { dragging = null; offset = 0f },
                    ) { ch, _ ->
                        ch.consume()
                        val y = handle[0]?.localToRoot(ch.position)?.y ?: return@detectDragGestures
                        val row = rowPx.toFloat().coerceAtLeast(1f)
                        offset = y - startY - shift
                        val ids = state.gear.map { it.id }
                        val at = ids.indexOf(m.id)
                        if (offset > row / 2 && at < ids.lastIndex) { move(m.id, 1); shift += row; offset -= row }
                        else if (offset < -row / 2 && at > 0) { move(m.id, -1); shift -= row; offset += row }
                    }
                }, contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_sp_grip), null, tint = c.ink) }
                MethodIcon(m.icon, Modifier.padding(start = 4.dp).size(Swiss.methodIcon))
                Text(name, Modifier.weight(1f).padding(start = 12.dp), style = Swiss.row, color = if (m.id in state.hiddenMethods) c.secondary else c.ink)
                IconButton(onClick = { move(m.id, -1) }, enabled = i > 0, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_sp_up), stringResource(R.string.move_up) + ": " + name)
                }
                IconButton(onClick = { move(m.id, 1) }, enabled = i < list.lastIndex, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_sp_down), stringResource(R.string.move_down) + ": " + name)
                }
            }
            Hair()
        }
    } }
}

@Composable
fun Hint(text: String) = Text(text, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun ModuleChoices(state: AppState) {
    SegmentedListItem(
        checked = state.journalEnabled,
        onCheckedChange = state::updateJournalEnabled,
        shapes = ListItemDefaults.segmentedShapes(0, 2),
        modifier = Modifier.padding(bottom = 2.dp),
        trailingContent = { Switch(state.journalEnabled, onCheckedChange = null) },
    ) { Text(stringResource(R.string.module_journal), style = MaterialTheme.typography.titleMedium) }
    SegmentedListItem(
        checked = state.waterEnabled,
        onCheckedChange = state::updateWaterEnabled,
        shapes = ListItemDefaults.segmentedShapes(1, 2),
        modifier = Modifier.padding(bottom = 2.dp),
        trailingContent = { Switch(state.waterEnabled, onCheckedChange = null) },
    ) { Text(stringResource(R.string.module_water), style = MaterialTheme.typography.titleMedium) }
}

/** Brew screen: 3 s countdown between Start and the running clock (pref brew.countdown). */
@Composable
fun CountdownChoice(state: AppState) = SegmentedListItem(
    checked = state.countdown,
    onCheckedChange = state::updateCountdown,
    shapes = ListItemDefaults.segmentedShapes(0, 1),
    trailingContent = { Switch(state.countdown, onCheckedChange = null) },
) { Text(stringResource(R.string.countdown_setting), style = MaterialTheme.typography.titleMedium) }

/** Scale resolution for the water calculator (pref water.scale); grades every salt and concentrate dose. */
@Composable
fun WaterScaleChoice(state: AppState) =
    Choice(app.coffeecalc.domain.SCALES.map { it to "${app.coffeecalc.domain.num(it, 3)} g" }, state.waterScale, state::updateWaterScale)

/** "My machine's water spec": numbers from the manual, compared as arithmetic only; empty fields are not checked. */
@Composable
fun MachineSpecEditor(state: AppState) {
    val spec = state.machineSpec ?: app.coffeecalc.domain.MachineSpec()
    fun opt(x: Double) = x.takeUnless { it.isNaN() }
    val h = state.hardness
    fun toPpm(x: Double) = opt(x)?.let { app.coffeecalc.domain.hardnessToPpm(when (h) { app.coffeecalc.Hardness.DH -> "dh"; app.coffeecalc.Hardness.GPG -> "gpg"; else -> "ppm" }, it) }
    fun shown(x: Double?) = x?.let { fromPpm(h, it) } ?: Double.NaN
    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.water_machine_hint), style = Swiss.caption, color = LocalSwiss.current.secondary)
        for ((axis, range) in listOf("GH" to spec.gh, "KH" to spec.kh)) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            fun put(r: app.coffeecalc.domain.SpecRange) = state.updateMachineSpec(if (axis == "GH") spec.copy(gh = r) else spec.copy(kh = r))
            val r = range ?: app.coffeecalc.domain.SpecRange()
            NumberField(stringResource(R.string.water_min, axis), shown(r.min), { put(r.copy(min = toPpm(it))) }, Modifier.weight(1f))
            NumberField(stringResource(R.string.water_max, axis), shown(r.max), { put(r.copy(max = toPpm(it))) }, Modifier.weight(1f))
        }
        NumberField("${stringResource(R.string.water_max, "Cl")} · mg/L", spec.chloride?.max ?: Double.NaN,
            { state.updateMachineSpec(spec.copy(chloride = app.coffeecalc.domain.SpecRange(max = opt(it)))) })
        Text(stringResource(R.string.water_machine_copy), style = Swiss.caption, color = LocalSwiss.current.secondary)
    }
}

/** One line per model: the notation, and µm only as a labelled estimated grind size (none for a notation-only model). */
@Composable
fun grinderSummary(g: app.coffeecalc.domain.Grinder, l: String): String = grinderSummary(g, l, LocalContext.current.resources)

fun grinderSummary(g: app.coffeecalc.domain.Grinder, l: String, res: android.content.res.Resources): String {
    val range = app.coffeecalc.domain.maxStep(g)?.let { app.coffeecalc.domain.grindSpan(g, app.coffeecalc.domain.grindLabel(0, g), app.coffeecalc.domain.grindLabel(it, g), l) }
    val um = g.umPerStep?.takeIf { app.coffeecalc.domain.mechanism(g) != "dial" }?.let { res.getString(R.string.grinder_per_step, num(it, 1)) }
    return listOfNotNull(range, um).joinToString(" · ").ifEmpty { g.unit.of(l) }
}
