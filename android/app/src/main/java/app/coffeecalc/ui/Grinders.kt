package app.coffeecalc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.*
import app.coffeecalc.feedback.rememberFeedback

// Grinder Lab UI (1.16.0). The setting is the primary value; µm are secondary, always "≈" and "estimated grind size",
// a catalog particle-size estimate, and never in the accent colour. A notation-only model shows no µm at all.

@Composable
fun confidenceText(c: String) = stringResource(when (c) { "high" -> R.string.confidence_high; "medium" -> R.string.confidence_medium; else -> R.string.confidence_low })

@Composable
fun basisText(basis: String?) = stringResource(when (basis) {
    "manufacturer" -> R.string.basis_manufacturer
    "measured" -> R.string.basis_measured
    "community" -> R.string.basis_community
    "estimate" -> R.string.basis_estimate
    "personal" -> R.string.basis_personal
    else -> R.string.basis_unknown
})

/** "≈ 540–600 µm · estimated grind size (low confidence)": one tap opens what it means, the basis and the source. */
@Composable
fun EstimateLine(g: Grinder, um: List<Double>, confidence: String, basis: String?, extrapolated: Boolean = false) {
    val c = LocalSwiss.current
    var open by remember { mutableStateOf(false) }
    val lo = Math.round(um.first()); val hi = Math.round(um.last())
    val text = stringResource(R.string.grind_estimate, if (lo == hi) "$lo" else "$lo–$hi", confidenceText(confidence))
    Text(text, Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { open = true }.padding(vertical = 12.dp),
        style = Swiss.caption, color = c.secondary)
    if (open) EstimateSheet(g, confidence, if (basis == "personal") basis else g.basis, extrapolated) { open = false }
}

@Composable
fun EstimateSheet(g: Grinder, confidence: String, basis: String?, extrapolated: Boolean, onClose: () -> Unit) {
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(R.string.grind_estimate_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.grind_estimate_body), style = Swiss.body)
                Text("${stringResource(R.string.grind_basis)}: ${basisText(basis)} · ${confidenceText(confidence)}", style = Swiss.body)
                if (extrapolated) Text(stringResource(R.string.grind_extrapolated), style = Swiss.body)
                if (!g.verified) Text(stringResource(R.string.grind_unverified), style = Swiss.body)
            }
        },
        confirmButton = { TextButton(onClick = onClose, colors = inkText(), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.close)) } })
}

@Composable
fun levelText(level: String) = stringResource(when (level) {
    "bean" -> R.string.level_bean; "recipe-roast" -> R.string.level_recipe_roast; "recipe" -> R.string.level_recipe
    "method-roast" -> R.string.level_method_roast; else -> R.string.level_method
})

/** The recipe screen grind block: recommendation, estimate, the personal range, each naming its basis. */
@Composable
fun GrindPanel(state: AppState, grinderId: String, recipe: Recipe, beanId: String?, repeat: String?, repeatNote: String?, calibrationHint: String?) {
    val l = lang()
    val c = LocalSwiss.current
    val g = state.grinderModel(grinderId)
    val inst = state.grinderInstance(grinderId)
    val advice = g?.let { grindAdvice(it, inst?.current, recipe.grindUm) }
    val descriptor = state.catalog.descriptor((recipe.grindUm[0] + recipe.grindUm[1]) / 2).text.of(l)
    val setting = if (g == null || advice == null) null
        else "${if (advice.lo == advice.hi) grindLabel(advice.lo, g) else "${grindLabel(advice.lo, g)}–${grindLabel(advice.hi, g)}"} ${g.unit.of(l)}"
    SumRow(stringResource(R.string.grind), repeat ?: setting ?: descriptor,
        note = listOfNotNull(repeatNote, if (repeat != null) setting?.let { stringResource(R.string.grind_recipe_setting, it) } else null,
            if (setting != null) descriptor else null, calibrationHint).joinToString(" · ").ifEmpty { null })
    if (g != null && advice?.um != null) EstimateLine(g, advice.um, advice.confidence!!, advice.basis, advice.extrapolated)
    // A pinned setting is the user's own, tied to the revision it was set on; an older revision is carried with "≈".
    if (g != null) inst?.preferred?.firstOrNull { it.method == recipe.method }?.let { p ->
        val shown = if (p.rev == inst.current.rev) grindLabel(p.step, g) else carry(g, inst, p.rev, p.step)?.let { (if (it.exact) "" else "≈ ") + it.label }
        shown?.let { Text(stringResource(R.string.grind_pinned, "$it ${g.unit.of(l)}"), Modifier.padding(vertical = 8.dp), style = Swiss.caption, color = c.secondary) }
    }
    if (g != null && state.journalEnabled) {
        val observed = observedRange(state.catalog.grind.grinders, state.grinderInstances, state.beans.toList(), state.journal.toList(),
            ObservedQuery(g.id, inst?.id, null, recipe.method, recipe.id, beanId))
        val line = if (observed.level != null) stringResource(R.string.grind_yours,
                observed.labels!!.distinct().joinToString("–"), pluralStringResource(R.plurals.brews, observed.n, observed.n), levelText(observed.level),
                confidenceText(observed.confidence!!))
            else if (observed.n > 0) stringResource(R.string.grind_yours_few, observed.n, observed.needed) else null
        line?.let { Text(it, Modifier.padding(vertical = 8.dp), style = Swiss.caption, color = c.secondary) }
    }
}

/** "Calibration changed: today ≈ 22" for a Repeat brewed on an older revision; "calibration unknown" when the grinder is gone. */
@Composable
fun calibrationHint(state: AppState, entry: JournalEntry?): String? {
    val id = entry?.grinderInstanceId ?: return null
    val inst = state.grinderInstance(id) ?: return stringResource(R.string.calibration_unknown)
    val rev = entry.calibrationRev ?: return null
    if (rev == inst.current.rev) return null
    if (inst.calibration(rev) == null) return stringResource(R.string.calibration_unknown)
    val g = state.grinderModel(id) ?: return null
    val step = parseSetting(g, entry.grind) ?: return null
    val to = carry(g, inst, rev, step) ?: return null
    return stringResource(R.string.calibration_changed, (if (to.exact) "" else "≈ ") + to.label)
}

/** Finer / coarser by one click, sub-step or increment, next to the free text; the text stays editable. */
@Composable
fun GrindStepper(g: Grinder, text: String, start: Int?, onText: (String) -> Unit) {
    val l = lang()
    val c = LocalSwiss.current
    val fb = rememberFeedback()
    val step = parseSetting(g, text)
    val max = maxStep(g)
    fun go(by: Int) {
        val from = step ?: start ?: 0
        val to = (if (step == null) from else from + by).coerceIn(0, max ?: Int.MAX_VALUE)
        if (step != null && to == step) { fb(FeedbackEvent.REJECT); return }
        onText("${grindLabel(to, g)} ${g.unit.of(l)}")
        fb(if (to == 0 || to == max) FeedbackEvent.MARK else FeedbackEvent.TICK)
    }
    val finer = stringResource(R.string.grind_finer)
    val coarser = stringResource(R.string.grind_coarser)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { go(-1) }, shapes = ButtonDefaults.shapes(), colors = inkOutlined(), border = BorderStroke(1.dp, c.ink),
            modifier = Modifier.size(48.dp).semantics { contentDescription = finer }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("−", style = Swiss.row) }
        Text(step?.let { grindLabel(it, g) } ?: "—", Modifier.weight(1f, fill = false).padding(horizontal = 8.dp), style = Swiss.row, color = c.ink)
        OutlinedButton(onClick = { go(1) }, shapes = ButtonDefaults.shapes(), colors = inkOutlined(), border = BorderStroke(1.dp, c.ink),
            modifier = Modifier.size(48.dp).semantics { contentDescription = coarser }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("+", style = Swiss.row) }
    }
}

// --- Settings → Grinders -------------------------------------------------------------------------------------------------------

@Composable
fun MyGrindersSection(state: AppState) {
    val c = LocalSwiss.current
    val l = lang()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    Section(stringResource(R.string.grinder_instances)) {
        Hint(stringResource(R.string.grinder_instances_hint))
        val list = state.grinderInstances.sortedBy { it.archived == true }
        for (i in list) {
            val model = state.catalog.grind.grinders.firstOrNull { it.id == i.model }
            Column(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button) { editing = i.id }.padding(vertical = 8.dp)) {
                Text(i.name.showName() + if (i.archived == true) " · ${stringResource(R.string.grinder_archived)}" else "", style = Swiss.row, color = c.ink)
                Text(listOfNotNull((model?.name ?: i.model).showName(), i.burrs, stringResource(R.string.calibration_rev, i.current.rev)).joinToString(" · "),
                    style = Swiss.caption, color = c.secondary)
            }
            Hair()
        }
        OutlinedButton(onClick = { adding = true }, colors = inkOutlined(), shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.grinder_add))
        }
    }
    if (adding) AddGrinderDialog(state, l) { adding = false }
    editing?.let { id -> state.grinderInstance(id)?.let { GrinderEditor(state, it) { editing = null } } }
}

@Composable
private fun AddGrinderDialog(state: AppState, l: String, onClose: () -> Unit) {
    val fb = rememberFeedback()
    val models = state.catalog.grind.grinders
    var model by rememberSaveable { mutableStateOf(state.grinderModel(state.recipeGrinder)?.id ?: models.first().id) }
    var name by rememberSaveable { mutableStateOf("") }
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(R.string.grinder_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Dropdown(stringResource(R.string.grinder_model), models.map { it.id }, model, { id -> models.first { it.id == id }.name.showName() }, { model = it },
                    detail = { id -> grinderSummary(models.first { it.id == id }, l, res) })
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.grinder_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(shapes = ButtonDefaults.shapes(), enabled = name.isNotBlank(), onClick = {
                if (state.addGrinderInstance(models.first { it.id == model }, name) != null) { fb(FeedbackEvent.SAVE); onClose() } else fb(FeedbackEvent.REJECT)
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onClose, colors = inkText(), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.close)) } })
}

/** Name, burrs, notes; a new calibration (zero offset, reference points) is appended, never edited in place. */
@Composable
private fun GrinderEditor(state: AppState, i: GrinderInstance, onClose: () -> Unit) {
    val c = LocalSwiss.current
    val fb = rememberFeedback()
    val l = lang()
    val g = state.catalog.grind.grinders.firstOrNull { it.id == i.model }
    var name by rememberSaveable(i.id) { mutableStateOf(i.name) }
    var burrs by rememberSaveable(i.id) { mutableStateOf(i.burrs.orEmpty()) }
    var notes by rememberSaveable(i.id) { mutableStateOf(i.notes.orEmpty()) }
    var offset by rememberSaveable(i.id) { mutableStateOf((i.current.zeroOffset ?: 0).toString()) }
    val shownPoints = i.current.points.orEmpty()
    var p1 by rememberSaveable(i.id) { mutableStateOf(shownPoints.getOrNull(0)?.let { g?.let { m -> grindLabel(it.step, m) } }.orEmpty()) }
    var u1 by rememberSaveable(i.id) { mutableStateOf(shownPoints.getOrNull(0)?.um?.let { num(it, 1) }.orEmpty()) }
    var p2 by rememberSaveable(i.id) { mutableStateOf(shownPoints.getOrNull(1)?.let { g?.let { m -> grindLabel(it.step, m) } }.orEmpty()) }
    var u2 by rememberSaveable(i.id) { mutableStateOf(shownPoints.getOrNull(1)?.um?.let { num(it, 1) }.orEmpty()) }
    var calNote by rememberSaveable(i.id) { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    fun point(reading: String, um: String): CalPoint? {
        val step = g?.let { parseSetting(it, reading) } ?: return null
        val v = um.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        return CalPoint(step, v)
    }
    val offsetValue = offset.trim().toIntOrNull()
    val points = listOfNotNull(point(p1, u1), point(p2, u2)).sortedBy { it.step }
    val pointsBad = (p1.isNotBlank() || u1.isNotBlank()) && point(p1, u1) == null || (p2.isNotBlank() || u2.isNotBlank()) && point(p2, u2) == null ||
        points.zipWithNext().any { (a, b) -> b.step <= a.step || b.um <= a.um }
    val calibrationChanged = offsetValue != null && (offsetValue != (i.current.zeroOffset ?: 0) || points != shownPoints.map { it.copy(note = null) })
    AlertDialog(onDismissRequest = onClose, title = { Text(i.name.showName()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(g?.let { grinderSummary(it, l) } ?: stringResource(R.string.grinder_unknown_model, i.model), style = Swiss.caption, color = c.secondary)
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.grinder_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(burrs, { burrs = it }, label = { Text(stringResource(R.string.grinder_burrs)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text(stringResource(R.string.grinder_burrs_hint)) })
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.grinder_notes)) }, modifier = Modifier.fillMaxWidth())
                if (g != null) {
                    Label(stringResource(R.string.calibration_rev, i.current.rev))
                    OutlinedTextField(offset, { offset = it }, label = { Text(stringResource(R.string.zero_offset)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = offsetValue == null,
                        supportingText = { Text(stringResource(R.string.zero_offset_hint)) }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.reference_points_hint), style = Swiss.caption, color = c.secondary)
                    PointRow(p1, { p1 = it }, u1, { u1 = it })
                    PointRow(p2, { p2 = it }, u2, { u2 = it })
                    if (pointsBad) Text(stringResource(R.string.reference_points_bad), style = Swiss.caption, color = c.ink)
                    if (calibrationChanged) OutlinedTextField(calNote, { calNote = it }, label = { Text(stringResource(R.string.calibration_note)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Label(stringResource(R.string.calibration_history))
                for (cal in i.calibrations.asReversed()) Text(listOfNotNull(stringResource(R.string.calibration_rev, cal.rev), journalDate(cal.at),
                    stringResource(R.string.zero_offset_short, cal.zeroOffset ?: 0),
                    cal.points?.takeIf { it.isNotEmpty() }?.let { pluralStringResource(R.plurals.reference_points, it.size, it.size) },
                    if (cal.reason == "burrs") stringResource(R.string.calibration_burrs) else null, cal.note).joinToString(" · "),
                    style = Swiss.caption, color = c.secondary)
                if (failed) Text(stringResource(R.string.journal_write_failed), color = c.ink)
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                    if (state.saveGrinderInstance(archiveGrinder(i, i.archived != true, System.currentTimeMillis()))) {
                        if (i.archived != true) state.updateGrinders(state.grinders - i.id) else state.updateGrinders(state.grinders + i.id)
                        fb(FeedbackEvent.SAVE); onClose()
                    } else failed = true
                }) { Text(stringResource(if (i.archived == true) R.string.grinder_restore else R.string.grinder_archive)) }
            }
        },
        confirmButton = {
            Button(shapes = ButtonDefaults.shapes(), enabled = name.isNotBlank() && offsetValue != null && !pointsBad, onClick = {
                val now = System.currentTimeMillis()
                var next = editGrinder(i, now, name = name.trim(), burrs = burrs.trim().ifEmpty { null }, notes = notes.trim().ifEmpty { null })
                // A burrs change already appended a revision (no points); a new zero or new points append the user's own after it.
                if (calibrationChanged) next = recalibrate(next, offsetValue, points, calNote, now)
                if (state.saveGrinderInstance(next)) { fb(FeedbackEvent.SAVE); onClose() } else { failed = true; fb(FeedbackEvent.REJECT) }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onClose, colors = inkText(), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.close)) } })
}

@Composable
private fun PointRow(reading: String, onReading: (String) -> Unit, um: String, onUm: (String) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(reading, onReading, label = { Text(stringResource(R.string.reference_reading)) }, singleLine = true, modifier = Modifier.weight(1f))
        OutlinedTextField(um, onUm, label = { Text("µm") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
    }

@Composable
private fun reasonText(code: String) = stringResource(when (code) {
    "burr-geometry" -> R.string.reason_burr_geometry
    "measure-unknown" -> R.string.reason_measure_unknown
    "measure-differs" -> R.string.reason_measure_differs
    "unverified" -> R.string.reason_unverified
    "extrapolated" -> R.string.reason_extrapolated
    "clamped" -> R.string.reason_clamped
    else -> R.string.reason_no_estimate
})

/** Settings → Grinders → Convert: an approximate range on another grinder, never one number; nothing is applied. */
@Composable
fun ConverterSection(state: AppState) {
    val c = LocalSwiss.current
    val l = lang()
    val owned = state.grinders
    val models = state.catalog.grind.grinders
    var from by rememberSaveable { mutableStateOf(state.recipeGrinder) }
    var text by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf(models.first { it.id != state.grinderModel(state.recipeGrinder)?.id }.id) }
    val toOptions = owned + models.map { it.id }.filter { it !in owned }
    Section(stringResource(R.string.convert_title)) {
        Hint(stringResource(R.string.convert_hint))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Dropdown(stringResource(R.string.convert_from), owned, from, { state.grinderName(it) ?: it }, { from = it })
            val src = state.grinderModel(from)
            OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.convert_setting)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = src?.let { g -> { Text("${grindLabel(0, g)}… ${g.unit.of(l)}") } })
            Dropdown(stringResource(R.string.convert_to), toOptions, to, { state.grinderName(it) ?: it }, { to = it })
            val step = src?.let { parseSetting(it, text) }
            val dst = state.grinderModel(to)
            if (src != null && dst != null && step != null) {
                val r = convertGrind(models, src.id, step, state.grinderInstance(from)?.current, dst.id, state.grinderInstance(to)?.current)
                r.result?.let { res ->
                    val range = res.labels.distinct().joinToString("–")
                    Text(stringResource(R.string.convert_result, range, dst.unit.of(l), confidenceText(res.confidence)), style = Swiss.row, color = c.ink)
                    Text(stringResource(R.string.grind_estimate, "${res.um[0]}–${res.um[1]}", confidenceText(res.confidence)), style = Swiss.caption, color = c.secondary)
                    Text(basisText(if (!state.grinderInstance(to)?.current?.points.isNullOrEmpty()) "personal" else dst.basis), style = Swiss.caption, color = c.secondary)
                }
                for (code in r.reasons) Text(reasonText(code), style = Swiss.caption, color = c.secondary)
                if (r.result != null) Text(stringResource(R.string.convert_note), style = Swiss.caption, color = c.secondary)
            } else if (text.isNotBlank() && src != null) Text(stringResource(R.string.convert_unparsed), style = Swiss.caption, color = c.secondary)
        }
    }
}
