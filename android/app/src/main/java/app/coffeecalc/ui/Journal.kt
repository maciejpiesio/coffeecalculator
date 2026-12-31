@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.*
import app.coffeecalc.feedback.rememberFeedback
import java.text.DateFormat
import java.util.Date

@Composable
internal fun journalDate(at: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale).format(Date(at))
}

/**
 * Used by session, manual creation and editing; only annotations can change.
 * With [saveAction] the caller draws Save/Skip itself (brew end bar) and calls the save stored there.
 */
@Composable
fun JournalForm(state: AppState, entry: JournalEntry, sessionEnd: Boolean = false, saveAction: MutableState<(() -> Unit)?>? = null, onClose: () -> Unit) {
    val c = LocalSwiss.current
    val fb = rememberFeedback()
    var beanId by rememberSaveable(entry.id) { mutableStateOf(entry.beanId) }
    var bean by rememberSaveable(entry.id) { mutableStateOf(entry.bean.orEmpty()) }
    var grind by rememberSaveable(entry.id) { mutableStateOf(entry.grind.orEmpty()) }
    val grinder = entry.entryGrinder(state.catalog.grind.grinders)
    val l = lang()
    var taste by rememberSaveable(entry.id) { mutableStateOf(ArrayList(entry.taste.orEmpty())) }
    var detail by rememberSaveable(entry.id) { mutableStateOf(ArrayList(entry.tasteDetail.orEmpty())) }
    var rating by rememberSaveable(entry.id) { mutableStateOf(entry.rating) }
    var note by rememberSaveable(entry.id) { mutableStateOf(entry.note.orEmpty()) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label(stringResource(R.string.journal_rating))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (value in 1..5) {
                val checked = rating == value
                val description = stringResource(R.string.journal_rating_value, value)
                OutlinedButton(
                    onClick = { rating = if (checked) null else value },
                    shapes = ButtonDefaults.shapes(), contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = if (checked) c.accent else Color.Transparent,
                        contentColor = if (checked) c.onButton else c.ink),
                    border = BorderStroke(2.dp, if (checked) c.accent else c.ink),
                    modifier = Modifier.size(48.dp).semantics { selected = checked; contentDescription = description },
                ) { Text("$value", style = Swiss.row) }
            }
        }
        Label(stringResource(R.string.journal_taste))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (tag in TASTES) FilterChip(selected = tag in taste,
                onClick = {
                    taste = ArrayList(if (tag in taste) taste - tag else taste + tag)
                    // Too acidic and pleasant acidity are exclusive chips (ENGINE-003).
                    if (tag == "sour" && "sour" in taste) detail = ArrayList(detail - "acidity")
                },
                label = { Text(tasteName(tag, l)) }, modifier = Modifier.heightIn(min = 48.dp))
        }
        Label(stringResource(R.string.journal_taste_more))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (tag in TASTE_DETAILS) FilterChip(selected = tag in detail,
                onClick = {
                    detail = ArrayList(if (tag in detail) detail - tag else detail + tag)
                    if (tag == "acidity" && "acidity" in detail) taste = ArrayList(taste - "sour")
                },
                label = { Text(tasteName(tag, l)) }, modifier = Modifier.heightIn(min = 48.dp))
        }
        OutlinedTextField(bean, { bean = it; beanId = null }, label = { Text(stringResource(R.string.journal_bean)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = Swiss.body)
        BeanChoices(state.beans.toList(), beanId) { beanId = it.id; bean = it.name }
        RemainingPreview(state, entry, beanId)
        // The calibration the brew was made with (journal revision 8); suggestions are readings on that grinder.
        val cal = entry.grinderInstanceId?.let { state.grinderInstance(it) }?.let { i -> entry.calibrationRev?.let(i::calibration) }
        val suggestions = if (entry.grindUm != null && grinder != null) calibratedSuggestions(entry.grindUm, grinder, cal) else emptyList()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(grind, { grind = it }, label = { Text(stringResource(R.string.grind)) },
                singleLine = true, modifier = Modifier.weight(1f), textStyle = Swiss.body)
            if (grinder != null) GrindStepper(grinder, grind, suggestions.getOrNull(suggestions.size / 2)) { grind = it }
        }
        val pinInstance = entry.grinderInstanceId?.let { state.grinderInstance(it) }?.takeIf { it.archived != true }
        val pinStep = grinder?.let { parseSetting(it, grind) }
        val pinRev = entry.calibrationRev?.takeIf { r -> pinInstance?.calibration(r) != null }
        if (pinInstance != null && pinStep != null && pinRev != null) {
            val method = state.catalog.brew.methods.firstOrNull { it.id == entry.method }?.name?.of(l) ?: entry.method
            val pinned = pinInstance.preferred.orEmpty().any { it.method == entry.method && it.step == pinStep && it.rev == pinRev }
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), enabled = !pinned, onClick = {
                if (state.saveGrinderInstance(pinPreferred(pinInstance, entry.method, pinStep, pinRev, System.currentTimeMillis()))) fb(FeedbackEvent.SAVE)
                else fb(FeedbackEvent.REJECT)
            }) { Text(stringResource(R.string.grind_pin, pinInstance.name, method)) }
        }
        if (suggestions.isNotEmpty() && grinder != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (value in suggestions) {
                    val text = grindSpan(grinder, grindLabel(value, grinder), grindLabel(value, grinder), l)
                    OutlinedButton(onClick = { grind = text }, shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink),
                        border = BorderStroke(1.dp, c.ink),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)) { Text(text) }
                }
            }
        }
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.journal_note)) },
            minLines = 3, modifier = Modifier.fillMaxWidth(), textStyle = Swiss.body)
        if (failed) Text(stringResource(R.string.journal_write_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = c.accent)
        val save = {
            if (state.saveJournal(entry.copy(bean = bean, beanId = beanId, rating = rating, note = note, taste = taste.takeIf { it.isNotEmpty() }, tasteDetail = detail.takeIf { it.isNotEmpty() }, grind = grind.takeIf { it.isNotEmpty() }))) {
                fb(FeedbackEvent.SAVE)
                onClose()
            } else failed = true
        }
        if (saveAction != null) SideEffect { saveAction.value = save }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(shapes = ButtonDefaults.shapes(), onClick = save) { Text(stringResource(if (sessionEnd) R.string.journal_save_finish else R.string.journal_save)) }
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = onClose) { Text(stringResource(if (sessionEnd) R.string.skip else R.string.close)) }
        }
    }
}

@Composable
private fun JournalParameters(state: AppState, entry: JournalEntry) {
    val l = lang()
    val u = state.units
    val method = state.catalog.brew.methods.firstOrNull { it.id == entry.method }
    Kv(stringResource(R.string.journal_brewed_at), journalDate(entry.brewedAt))
    Kv(stringResource(R.string.journal_origin), stringResource(if (entry.origin == "session") R.string.journal_session else R.string.journal_manual))
    Kv(stringResource(R.string.journal_method), method?.name?.of(l) ?: entry.method)
    Kv(stringResource(R.string.coffee), fmtMass(entry.dose, u))
    Kv(stringResource(if (method?.yieldBased == true) R.string.yield_out else R.string.water_in), fmtMass(entry.water, u))
    if (entry.showCup(method?.yieldBased == true)) Kv(stringResource(R.string.beverage), fmtMass(entry.cup!!, u))
    Kv(stringResource(R.string.ratio), "1:${num(entry.ratio, 1)}")
    // An instance entry keeps the name it was brewed with; its revision is unknown when the grinder is not on this device.
    val instance = entry.grinderInstanceId?.let { state.grinderInstance(it) }
    Kv(stringResource(R.string.grinder), ((if (entry.grinderInstanceId != null) entry.grinderName else null)
        ?: entry.entryGrinder(state.catalog.grind.grinders)?.name ?: entry.grinderName)?.showName() ?: stringResource(R.string.journal_unknown_grinder),
        note = entry.grinderInstanceId?.let { if (instance?.calibration(entry.calibrationRev ?: 0) == null) stringResource(R.string.calibration_unknown)
            else stringResource(R.string.calibration_rev, entry.calibrationRev!!) })
    entry.grindUm?.let { range ->
        val grinder = entry.entryGrinder(state.catalog.grind.grinders)
        val descriptor = state.catalog.descriptor(((range[0] + range[1]) / 2).toInt()).text.of(l)
        val advice = grinder?.let { grindAdvice(it, entry.calibrationRev?.let { r -> instance?.calibration(r) }, range) }
        // The setting is primary; µm only as a labelled estimated grind size, never for a notation-only grinder.
        Kv(stringResource(R.string.grind), advice?.let { a -> grindSpan(grinder, grindLabel(a.lo, grinder), grindLabel(a.hi, grinder), l) } ?: descriptor,
            note = listOfNotNull(advice?.let { descriptor }, advice?.um?.let { um ->
                stringResource(R.string.grind_estimate, "${Math.round(um[0])}–${Math.round(um[1])}", confidenceText(advice.confidence!!)) }).joinToString(" · ").ifEmpty { null })
    }
    entry.grind?.takeIf { it.isNotEmpty() }?.let { Kv(stringResource(R.string.grind), it) }
    entry.tempC?.let { Kv(stringResource(R.string.temp), fmtTemp(it, u)) }
    if (entry.actualSec != null) Kv(stringResource(R.string.time), fmtTime(entry.actualSec) + (entry.timeSec?.let { " · ${stringResource(R.string.journal_plan).lowercase()} ${fmtTime(it)}" } ?: ""))
    else entry.timeSec?.let { Kv(stringResource(R.string.journal_plan), fmtTime(it)) }
    // Shown even with the water module off: the snapshot is the record of that brew, never today's profile.
    entry.waterSnapshot?.let { w ->
        Kv(stringResource(R.string.water_brew), w.name + if (w.builtin) "" else " · ${stringResource(R.string.water_revision, w.revision)}",
            note = "GH ${fmtHard(state.hardness, w.result.gh)} · KH ${fmtHard(state.hardness, w.result.kh)}")
    }
}

@Composable
fun JournalRow(state: AppState, entry: JournalEntry, expanded: Boolean, onToggle: () -> Unit, onClose: () -> Unit, onRepeat: (Boolean) -> Unit, selected: Boolean = false, selecting: Boolean = false, onRepeatOther: (JournalEntry) -> Unit = {}) {
    val c = LocalSwiss.current
    val l = lang()
    var deleting by rememberSaveable(entry.id) { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = Swiss.hit).semantics { this.selected = selected }.clickable(role = Role.Button, onClick = onToggle).padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
            if (selecting) Checkbox(checked = selected, onCheckedChange = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(journalDate(entry.brewedAt), style = Swiss.meta, color = c.secondary)
                Text(entry.recipeName.of(l), style = Swiss.row, color = c.ink)
                entry.bean?.takeIf { it.isNotEmpty() }?.let { Text(it, style = Swiss.body, color = c.ink) }
                entry.note?.lineSequence()?.firstOrNull()?.takeIf { it.isNotEmpty() }?.let {
                    Text(it, style = Swiss.body, color = c.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(Modifier.widthIn(max = 180.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                entry.rating?.let { Text("$it/5", style = Swiss.row, color = c.accent, maxLines = 1, softWrap = false) }
                Text("${fmtMass(entry.dose, state.units)} → ${if (state.catalog.brew.methods.firstOrNull { it.id == entry.method }?.yieldBased == true) stringResource(R.string.yield_out) + " " else ""}${fmtMass(entry.water, state.units)}",
                    style = Swiss.meta, color = c.secondary, maxLines = 1, softWrap = false)
                Text("1:${num(entry.ratio, 1)}", style = Swiss.meta, color = c.secondary, maxLines = 1, softWrap = false)
                entry.grind?.takeIf { it.isNotEmpty() }?.let {
                    Text("${stringResource(R.string.grind)} $it", style = Swiss.meta, color = c.secondary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (expanded) {
            val current = state.recipe(entry.recipeId)
            // A snapshot repeats exactly, even with its recipe deleted; a legacy entry is rebuilt only after the disclosure.
            val source = entry.repeatSource(current)
            var rebuild by remember(entry.id) { mutableStateOf<Boolean?>(null) }
            fun repeat(withChange: Boolean) { if (source == RepeatSource.EXACT) onRepeat(withChange) else rebuild = withChange }
            Label(stringResource(R.string.journal_next_time))
            // One Repeat: the plain button only when the card does not offer "Repeat unchanged" (no taste, dismissed, recipe gone).
            if (!RecommendationCard(state, entry, source != RepeatSource.UNAVAILABLE, ::repeat, onRepeatOther))
                Button(onClick = { repeat(false) }, enabled = source != RepeatSource.UNAVAILABLE, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.journal_repeat)) }
            rebuild?.let { withChange ->
                Text(stringResource(R.string.journal_rebuild_note), style = Swiss.body, color = c.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { rebuild = null; onRepeat(withChange) }) { Text(stringResource(R.string.journal_rebuild_continue)) }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { rebuild = null }) { Text(stringResource(R.string.close)) }
                }
            }
            previousEntry(state.journal.toList(), entry)?.let { previous ->
                Spacer(Modifier.height(16.dp))
                Label(stringResource(R.string.journal_changes))
                JournalComparison(state, previous, entry)
            }
            Spacer(Modifier.height(16.dp))
            CompareWithBest(state, entry)
            app.coffeecalc.domain.sameBeanOtherWater(state.journal.toList(), entry).firstOrNull()?.let { other ->
                Spacer(Modifier.height(16.dp))
                Label(stringResource(R.string.water_other))
                JournalComparison(state, other, entry, manual = true)
            }
            if (source == RepeatSource.UNAVAILABLE) Text(stringResource(R.string.journal_recipe_missing), style = Swiss.body, color = c.secondary)
            JournalParameters(state, entry)
            var sharing by remember(entry.id) { mutableStateOf(false) }
            OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { sharing = true }) { Text(stringResource(R.string.share_brew)) }
            if (sharing) ShareSheet(state, entryShareSource(state, entry)) { sharing = false }
            JournalForm(state, entry, onClose = onClose)
            if (deleting) {
                Text(stringResource(R.string.journal_delete_q), style = Swiss.body, color = c.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                        if (state.deleteJournal(entry.id)) onClose() else failed = true
                    }) { Text(stringResource(R.string.delete)) }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { deleting = false }) { Text(stringResource(R.string.close)) }
                }
            } else TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { deleting = true }) { Text(stringResource(R.string.delete)) }
            if (failed) Text(stringResource(R.string.journal_write_failed), color = c.accent)
        }
        Hair()
    }
}

/** The dial-in result card (ENGINE-007): Try X / Previously Y / reason / keep the rest, then the actions in contract order. Returns whether it offered "Repeat unchanged". */
@Composable
internal fun RecommendationCard(state: AppState, entry: JournalEntry, canRepeat: Boolean, repeat: (Boolean) -> Unit, onRepeatOther: (JournalEntry) -> Unit): Boolean {
    val c = LocalSwiss.current
    val l = lang()
    val journal = state.journal.toList()
    val grinders = state.catalog.grind.grinders
    // A stored record stands while its inputs hold; otherwise a fresh one is computed (status superseded).
    val record = state.currentRecommendationFor(entry)
    val status = recommendationStatus(record, journal, grinders).status
    var explain by rememberSaveable(entry.id) { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val revertTo = revertTarget(record, journal)
    val revertOk = revertTo?.repeatSource(state.recipe(revertTo.recipeId))?.let { it != RepeatSource.UNAVAILABLE } ?: false
    if (status == "dismissed") {
        Text(stringResource(R.string.rec_dismissed), style = Swiss.body, color = c.secondary)
        return false
    }
    val text = recommendationText(record, l, state.units, grinders, state.ruleRationale)
    val actions = recommendationActions(record, canRepeat)
    Text(text.title, style = Swiss.row, color = c.ink)
    text.previous?.let { Text(it, style = Swiss.body, color = c.secondary) }
    for (line in listOfNotNull(text.reason, text.keep, text.positives, text.ask)) Text(line, style = Swiss.body, color = c.ink)
    if (explain) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (line in listOfNotNull(text.confidence, text.basis) + text.observations) Text(line, style = Swiss.meta, color = c.secondary)
        text.rationale?.let { Text(it, style = Swiss.meta, color = c.ink) }
    }
    fun act(status: String) { if (!state.recordRecommendation(record, status)) failed = true }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (action in actions) when (action) {
            "brewWith" -> Button(shapes = ButtonDefaults.shapes(), enabled = record.kind != "revert" || revertOk, onClick = {
                act("accepted")
                if (record.kind == "revert") revertTo?.let(onRepeatOther) else repeat(true)
            }) { Text(stringResource(if (record.kind == "revert") R.string.rec_brew_with_revert else R.string.rec_brew_with)) }
            "repeat" -> OutlinedButton(onClick = { repeat(false) }, shapes = ButtonDefaults.shapes(), colors = inkOutlined()) { Text(stringResource(R.string.rec_repeat)) }
            "edit" -> TextButton(onClick = { repeat(false) }, enabled = canRepeat, shapes = ButtonDefaults.shapes(), colors = inkText()) { Text(stringResource(R.string.rec_edit)) }
            "explain" -> TextButton(onClick = { explain = !explain }, shapes = ButtonDefaults.shapes(), colors = inkText()) { Text(stringResource(R.string.rec_explain)) }
            "dismiss" -> TextButton(onClick = { act("dismissed") }, shapes = ButtonDefaults.shapes(), colors = inkText()) { Text(stringResource(R.string.rec_dismiss)) }
        }
    }
    if (record.kind == "revert" && "brewWith" in actions && !revertOk) Text(stringResource(R.string.rec_revert_gone), style = Swiss.meta, color = c.secondary)
    if (failed) Text(stringResource(R.string.journal_write_failed), color = c.accent)
    return "repeat" in actions
}
