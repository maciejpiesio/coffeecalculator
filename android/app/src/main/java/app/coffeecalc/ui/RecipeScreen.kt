package app.coffeecalc.ui

import androidx.compose.foundation.layout.defaultMinSize

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.PaddingValues

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.feedback.rememberFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.clickable
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.bestFor
import app.coffeecalc.domain.unfinishedBeans
import app.coffeecalc.domain.JournalEntry
import app.coffeecalc.domain.journalSnapshot
import app.coffeecalc.domain.json
import app.coffeecalc.domain.Kasuya
import app.coffeecalc.domain.restoreGrinder
import app.coffeecalc.domain.restoreBrew
import app.coffeecalc.domain.nextChange
import app.coffeecalc.domain.recorded
import app.coffeecalc.domain.repeatGrindFor
import app.coffeecalc.domain.forJournalRepeat
import app.coffeecalc.domain.entryGrinder
import app.coffeecalc.domain.Last
import app.coffeecalc.domain.Mode
import app.coffeecalc.domain.Status
import app.coffeecalc.domain.Txt
import app.coffeecalc.domain.Units
import app.coffeecalc.domain.brewCup
import app.coffeecalc.domain.fmtMass
import app.coffeecalc.domain.fmtTemp
import app.coffeecalc.domain.fmtTime
import app.coffeecalc.domain.fromGrams
import app.coffeecalc.domain.grindSetting
import app.coffeecalc.domain.grindLabel
import app.coffeecalc.domain.kasuya
import app.coffeecalc.domain.num
import app.coffeecalc.domain.ratio
import app.coffeecalc.domain.reportUrl
import app.coffeecalc.domain.suggestLink
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontFamily
import app.coffeecalc.domain.toGrams
import app.coffeecalc.domain.capacityLimit
import app.coffeecalc.domain.exceedsCapacity
import app.coffeecalc.domain.planBrew
import app.coffeecalc.domain.Entry
import app.coffeecalc.domain.fieldValue
import app.coffeecalc.domain.setField
import app.coffeecalc.domain.showField
import app.coffeecalc.domain.ratioInUse
import app.coffeecalc.domain.ratioShown
import app.coffeecalc.domain.ratioToKeep
import app.coffeecalc.timer.TimerState
import app.coffeecalc.widget.BrewWidget
import kotlin.coroutines.cancellation.CancellationException

@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RecipeScreen(state: AppState, id: String, restore: Boolean, onBack: () -> Unit, onSaved: () -> Unit, journalEntry: JournalEntry? = null, applyChange: Boolean = false) {
    val original = state.recipe(id) ?: return
    val change = journalEntry?.takeIf { applyChange }?.let { nextChange(it, state.journal.toList(), state.recipe(it.recipeId), state.catalog.grind.grinders) }
    val c = LocalSwiss.current
    // "Recent" restores the last started configuration; a plain open starts from the recipe.
    val repeatGrinder = journalEntry?.restoreGrinder(state.catalog.grind.grinders, state.recipeGrinder)
    var selectedGrinder by rememberSaveable(id) { mutableStateOf(repeatGrinder ?: state.recipeGrinder) }
    var selectedBeanId by rememberSaveable(id) { mutableStateOf(journalEntry?.beanId) }
    // Picking a bean applies that bean's best brew, so the repeated entry's grind no longer applies.
    var beanPicked by rememberSaveable(id) { mutableStateOf(false) }
    val availableBeans = unfinishedBeans(state.beans.toList())
    val selectedBean = availableBeans.firstOrNull { it.id == selectedBeanId }
    val last = remember(id) { journalEntry?.let { it.restoreBrew(change) } ?: state.last?.takeIf { restore && it.recipeId == id } }
    var balance by rememberSaveable(id) { mutableIntStateOf(last?.kasuya?.balance ?: 60) }
    var strength by rememberSaveable(id) { mutableIntStateOf(last?.kasuya?.strength ?: 3) }
    var roast by rememberSaveable(id) { mutableIntStateOf(last?.kasuya?.roast ?: 93) }
    val configured = kasuya(original, balance, strength, roast)
    val base = journalEntry?.let { configured.forJournalRepeat(it, change) } ?: configured
    val method = state.catalog.method(base.method)
    val l = lang()
    val u = state.units
    val ctx = LocalContext.current
    val fb = rememberFeedback()
    fun instruction(step: app.coffeecalc.domain.Step) = buildList {
        step.valve?.let { add(if (l != "pl") it else if (it == "open") "Otwarty" else "Zamknięty") }
        step.tempC?.let { add(fmtTemp(it, u)) }
        add(step.text.of(l))
        step.durationSec?.let { add("$it s") }
    }.joinToString(" · ")

    LaunchedEffect(id) { state.lastRecipeId = id; runCatching { BrewWidget().updateAll(ctx) } }

    // inputMode/valueG: the field the user last set and its exact grams, which plan the brew. mode: the field the dial
    // shows. Switching Coffee / Water / Cup without an edit never changes the recipe (Entry in domain/Brew.kt).
    var inputMode by rememberSaveable(id) { mutableStateOf(last?.brewMode ?: Mode.DOSE) }
    var mode by rememberSaveable(id) { mutableStateOf(last?.brewMode ?: Mode.DOSE) }
    // Untouched, the field stands for the restored or the recipe's exact ratio (30 g → 500 g although it shows 16.7);
    // once edited, the typed number counts. The 1-decimal text is never parsed back into the calculation.
    var restoredRatio by rememberSaveable(id) { mutableStateOf(last?.ratio) }
    var ratioText by rememberSaveable(id) { mutableStateOf(num(ratioShown(original, restoredRatio), 1)) }
    var ratioTouched by rememberSaveable(id) { mutableStateOf(false) }
    val r = ratioInUse(base, ratioText, ratioTouched, restoredRatio)
    // Canonical grams of the controlled field; units change only the presentation.
    var valueG by rememberSaveable(id) { mutableDoubleStateOf(last?.value ?: original.dose) }
    var badText by remember { mutableStateOf(false) }
    // One plan for the preview, Start, Save and Recent; invalid input (or a scaled copy that would not read back) blocks.
    val entry = Entry(inputMode, valueG, mode)
    val plan = planBrew(base, inputMode, valueG, r, method.absorption, state.catalog.brew.methods)
    val res = plan.res
    val valid = !badText && plan.ok
    val overCapacity = valid && exceedsCapacity(base, res.water)
    val outOfRange = valid && (res.dose < (base.minDose ?: 0.0) || res.dose > (base.maxDose ?: Double.MAX_VALUE))
    // Capacity and dose range only warn; only invalid input blocks start and save.
    val canStart = valid
    val scaled = if (valid) plan.recipe else base
    val yieldBased = method.yieldBased
    fun fieldLabel(m: Mode) = when (m) { Mode.DOSE -> R.string.coffee; Mode.WATER -> if (yieldBased) R.string.yield_out else R.string.water_in; Mode.BEVERAGE -> R.string.beverage }
    val step = if (u == Units.IMPERIAL) 0.01 else if (mode == Mode.DOSE) 0.1 else 1.0
    fun display(g: Double) = fromGrams(g, u).let { v -> val p = if (u == Units.IMPERIAL) 100.0 else if (mode == Mode.DOSE) 10.0 else 1.0; Math.round(v * p) / p }
    val defaultG = when (mode) { Mode.DOSE -> base.dose; Mode.WATER -> base.water; Mode.BEVERAGE -> brewCup(base, Mode.DOSE, base.dose, base.ratio, method.absorption).beverage }
    val repeatGrind = journalEntry?.repeatGrindFor(state.catalog.grind.grinders, selectedGrinder, change, l, beanPicked)
    // Recorded only while the change is still applied: a bean pick (its best brew) or another grinder drops it.
    val suggestion = journalEntry?.let { e -> change?.takeIf { !beanPicked && selectedGrinder == repeatGrinder }?.recorded(e.id) }
    val session = TimerState.session
    val active = session != null && session.status != Status.DONE

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // A denied permission never blocks brewing; only the Live Update stays hidden.
        if (TimerState.start(scaled, r, selectedGrinder, state.catalog.grind.grinders.firstOrNull { it.id == selectedGrinder }?.name, selectedBean?.id, selectedBean?.name, repeatGrind, suggestion)) {
            fb(FeedbackEvent.START) // a session was really created: one start
            state.recordStart(Last(id, inputMode.name.lowercase(), valueG, ratioToKeep(ratioText, ratioTouched, restoredRatio),
                if (original.id == "v60-kasuya-46") Kasuya(balance, strength, roast) else null))
        }
    }
    fun start() {
        if (active) { TimerState.visible = true; return }
        if (!canStart) return
        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    var name by rememberSaveable(id) { mutableStateOf(base.name.of(l)) }
    var journalDraft by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var saveMenu by remember { mutableStateOf(false) }
    var savedNote by remember { mutableStateOf(false) }
    fun save(open: Boolean) {
        saveMenu = false
        if (!canStart) return
        // save once the preferences commit confirmed it; a failed write rejects.
        if (state.addMine(scaled.copy(id = "mine-${System.currentTimeMillis()}", name = Txt(name, name)))) {
            fb(FeedbackEvent.SAVE)
            if (open) onSaved() else savedNote = true
        } else fb(FeedbackEvent.REJECT)
    }

    // Predictive back: the screen shrinks and drifts with the back gesture, and pops when it completes.
    var back by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler { progress ->
        try { progress.collect { back = it.progress }; onBack() } catch (e: CancellationException) { back = 0f; throw e }
    }
    val fav = state.isFavorite(id)
    val ime = WindowInsets.isImeVisible
    @Composable fun Cta(inline: Boolean = false) {
        Column(if (inline) Modifier.padding(vertical = 16.dp) else Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = edge(), vertical = 16.dp)) {
            invertedWarning(base.inverted)?.let {
                Text(stringResource(it), Modifier.padding(bottom = 16.dp), style = Swiss.caption, color = c.accent)
            }
            CtaButton(active, active || canStart, ::start, Modifier)
        }
    }

    Column(
        Modifier.fillMaxSize().graphicsLayer {
            scaleX = 1f - back * 0.1f; scaleY = scaleX
            translationX = back * 32.dp.toPx()
            shape = RoundedCornerShape((back * 32).dp); clip = back > 0f
        }.windowInsetsPadding(WindowInsets.statusBars),
    ) {
        // Bar: Back / method / favourite.
        Row(Modifier.fillMaxWidth().height(Swiss.bar).padding(horizontal = edge() - 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) { Icon(painterResource(R.drawable.ic_sp_back), stringResource(R.string.back)) }
            Text(method.name.of(l), Modifier.weight(1f).padding(start = 4.dp), style = Swiss.row, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { state.toggleFavorite(id); fb(if (state.isFavorite(id)) FeedbackEvent.ON else FeedbackEvent.OFF) }) {
                Icon(painterResource(if (fav) R.drawable.ic_star_filled else R.drawable.ic_sp_star),
                    stringResource(if (fav) R.string.remove_favorite else R.string.add_favorite), tint = if (fav) c.accent else c.ink)
            }
        }
        // Ring budget: the visible document height minus the head and the summary through Time, so Water…Time stay
        // above Start. Measured from this column (the bottom action and its insets are outside it); frozen while the keyboard is open.
        // The catalog description does not count: it scrolls away, the dial keeps its size (1.7.1 lost the ring otherwise).
        var headPx by remember { mutableIntStateOf(0) }
        var descPx by remember(id) { mutableIntStateOf(0) }
        var sumPx by remember { mutableIntStateOf(0) }
        var viewport by remember { mutableStateOf(0.dp) }
        BoxWithConstraints(Modifier.weight(1f)) {
        if (!ime || viewport == 0.dp) viewport = maxHeight
        val density = LocalDensity.current
        val budget = with(density) { viewport - (headPx - descPx).toDp() - sumPx.toDp() - 16.dp }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = edge())) {
            Column(Modifier.onSizeChanged { headPx = it.height }) {
            Text(base.name.of(l), Modifier.padding(top = 8.dp), style = Swiss.recipe, color = c.ink)
            if (base.source.author.isNotEmpty()) Text(base.source.author, Modifier.padding(top = 4.dp), style = Swiss.body, color = c.secondary)
            // The base recipe's catalog description, in full; none for own or community recipes.
            state.descriptions.of(original.id, l)?.let { Column(Modifier.onSizeChanged { s -> descPx = s.height }.padding(top = 8.dp)) { Description(it, id) } }
            if (!base.verified) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Badge(stringResource(R.string.unverified))
                Text(stringResource(R.string.unverified_long), style = Swiss.caption, color = c.secondary)
            }

            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (base.id == "v60-kasuya-46") {
                    Label(if (l == "pl") "Smak (pierwsze 40%)" else "Taste (first 40%)", color = c.secondary)
                    Choice(listOf(70 to (if (l == "pl") "Kwaskowa" else "Bright"), 60 to (if (l == "pl") "Balans" else "Balanced"), 50 to (if (l == "pl") "Słodka" else "Sweet")), balance, { if (it != balance) { balance = it; fb(FeedbackEvent.SELECT) } }, enabled = !active)
                    Label(if (l == "pl") "Moc (ostatnie 60%)" else "Strength (last 60%)", color = c.secondary)
                    Choice(listOf(2 to (if (l == "pl") "Lekka" else "Light"), 3 to (if (l == "pl") "Średnia" else "Medium"), 4 to (if (l == "pl") "Mocna" else "Strong")), strength, { if (it != strength) { strength = it; fb(FeedbackEvent.SELECT) } }, enabled = !active)
                    Label(if (l == "pl") "Palenie" else "Roast", color = c.secondary)
                    Choice(listOf(93 to (if (l == "pl") "Jasne" else "Light roast"), 88 to (if (l == "pl") "Średnie" else "Medium roast"), 83 to (if (l == "pl") "Ciemne" else "Dark roast")), roast, { if (it != roast) { roast = it; fb(FeedbackEvent.SELECT) } }, enabled = !active)
                }
                val options = buildList {
                    add(Mode.DOSE to stringResource(R.string.coffee))
                    add(Mode.WATER to stringResource(fieldLabel(Mode.WATER)))
                    if (!yieldBased) add(Mode.BEVERAGE to stringResource(R.string.beverage))
                }
                Segmented(options, mode, { m ->
                    if (m != mode) { mode = showField(entry, m).shown; fb(FeedbackEvent.SELECT) }
                }, enabled = !active)
                Text(recipeParameterLine(if (valid) res.water else null, base.tempC, base.timeSec, u,
                    stringResource(if (yieldBased) R.string.parameter_yield else R.string.parameter_water)),
                    style = Swiss.caption, color = c.ink)
            }
            }

            androidx.compose.runtime.key(mode, u) {
                DialControl(
                    display(if (valid || mode == inputMode) fieldValue(entry, res) else defaultG), display(defaultG), step, if (u == Units.METRIC) "g" else "oz", stringResource(fieldLabel(mode)), !active,
                    stringResource(R.string.decrease), stringResource(R.string.increase), stringResource(R.string.edit_value),
                    onValue = { setField(entry, toGrams(it, u)).let { e -> inputMode = e.mode; valueG = e.value } }, onInvalid = { badText = it }, maxDiameter = budget, valuePrefix = if (mode == Mode.BEVERAGE) "≈ " else "",
                )
            }

            Column(Modifier.onSizeChanged { sumPx = it.height }) {
            val msg = when {
                !valid -> stringResource(R.string.invalid)
                overCapacity -> stringResource(R.string.capacity, fmtMass(capacityLimit(base)!!, u)) + if (outOfRange) "\n" + stringResource(R.string.out_of_range) else ""
                outOfRange -> stringResource(R.string.out_of_range)
                else -> null
            }
            if (msg != null) Text(msg, Modifier.padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = Swiss.caption, color = if (!valid) c.accent else c.ink)

            Rule()
            val dash = "—"
            if (mode != Mode.DOSE) SumRow(stringResource(R.string.coffee), if (valid) fmtMass(res.dose, u) else dash)
            if (mode != Mode.WATER) SumRow(stringResource(fieldLabel(Mode.WATER)), if (valid) fmtMass(res.water, u) else dash)
            if (!yieldBased && mode != Mode.BEVERAGE) SumRow(stringResource(R.string.beverage), if (valid) fmtMass(res.beverage, u) else dash, if (valid) "≈ " else "")
            scaled.ice?.let { SumRow(stringResource(R.string.ice), fmtMass(it, u)) }
            scaled.targetYield?.let { SumRow(stringResource(R.string.concentrate), fmtMass(it, u)) }
            scaled.bypass?.let { SumRow("Bypass", fmtMass(it, u)) }
            // Ratio: "1:" is a visual prefix joined to the field; only the number is parsed (comma or dot).
            // The exact recipe ratio is used while the field shows its rounded value.
            Column {
                val ratioFocus = remember { FocusRequester() }
                val ratioName = stringResource(R.string.ratio)
                Row(Modifier.fillMaxWidth().heightIn(min = Swiss.hit).clickable(enabled = !active) { ratioFocus.requestFocus() }, verticalAlignment = Alignment.CenterVertically) {
                    Text(ratioName, Modifier.weight(1f), style = Swiss.summaryKey, color = c.ink)
                    Text("1:", Modifier.clearAndSetSemantics {}, style = Swiss.summaryValue, color = c.ink)
                    BasicTextField(ratioText, { ratioText = it; ratioTouched = true }, Modifier.width(IntrinsicSize.Min).widthIn(min = 24.dp).focusRequester(ratioFocus)
                        .semantics { contentDescription = "$ratioName 1:" },
                        enabled = !active, singleLine = true, textStyle = Swiss.summaryValue.copy(color = c.ink), cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                Hair()
            }
            SumRow(stringResource(R.string.temp), fmtTemp(base.tempC, u))
            SumRow(stringResource(R.string.time), fmtTime(base.timeSec))
            }
            if (availableBeans.isNotEmpty()) {
                Label(stringResource(R.string.bean_label))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = selectedBean == null, enabled = !active, onClick = { selectedBeanId = null },
                        label = { Text(stringResource(R.string.bean_none)) }, modifier = Modifier.heightIn(min = Swiss.hit))
                    availableBeans.forEach { bean ->
                        FilterChip(selected = selectedBeanId == bean.id, enabled = !active, onClick = {
                            selectedBeanId = bean.id
                            beanPicked = true
                            bestFor(state.journal.toList(), id, bean.id)?.let { best ->
                                inputMode = Mode.DOSE; mode = Mode.DOSE; valueG = best.dose
                                restoredRatio = best.ratio; ratioText = num(ratioShown(original, best.ratio), 1)
                                ratioTouched = false; badText = false
                                selectedGrinder = best.restoreGrinder(state.catalog.grind.grinders, selectedGrinder)
                            }
                            fb(FeedbackEvent.SELECT)
                        }, label = { Text(bean.name) }, modifier = Modifier.heightIn(min = Swiss.hit))
                    }
                }
                selectedBean?.let { bean ->
                    val best = bestFor(state.journal.toList(), id, bean.id)
                    Text(if (best == null) stringResource(R.string.bean_no_best) else stringResource(R.string.bean_best,
                        best.grind?.takeIf { it.isNotBlank() } ?: "—", best.rating!!,
                        java.text.SimpleDateFormat("dd.MM", LocalConfiguration.current.locales[0]).format(java.util.Date(best.brewedAt))), style = Swiss.caption)
                }
            }
            val g = state.catalog.grind.grinders.firstOrNull { it.id == selectedGrinder }
            if (state.grinders.size > 1) {
                val owned = state.catalog.grind.grinders.filter { it.id in state.grinders || it.id == selectedGrinder }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.grinder), Modifier.weight(1f), style = Swiss.summaryKey)
                    Box(Modifier.weight(2f)) {
                        Dropdown(null, owned, owned.firstOrNull { it.id == selectedGrinder } ?: owned.first(), { it.name }, {
                            state.updateGrinder(it.id)
                            if (state.grinder == it.id) selectedGrinder = it.id
                        })
                    }
                }
            }
            if (change?.kind == "grind" && !beanPicked) Text(
                nextChangeText(journalEntry, change, journalEntry.entryGrinder(state.catalog.grind.grinders), u, l), style = Swiss.body)
            SumRow(stringResource(R.string.grind), "${base.grindUm[0]}–${base.grindUm[1]} µm" + if (repeatGrind == null) " ≈" else "",
                note = repeatGrind?.let { target ->
                    if (change?.kind == "grind" && target != journalEntry?.grind)
                        if (l == "pl") "Cel: $target · było ${journalEntry?.grind}" else "Target: $target · was ${journalEntry?.grind}"
                    else target
                } ?: (state.catalog.descriptor((base.grindUm[0] + base.grindUm[1]) / 2).text.of(l) +
                    (g?.let { " · ${it.name}: ${grindLabel(grindSetting(base.grindUm[0].toDouble(), it), it)}–${grindLabel(grindSetting(base.grindUm[1].toDouble(), it), it)} ${it.unit.of(l)}" } ?: "")))

            if (state.journalEnabled) OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), enabled = valid,
                onClick = { journalDraft = json.encodeToString(journalSnapshot(plan.recipe, res.beverage, r, "manual", System.currentTimeMillis(), grinderId = selectedGrinder, grinderName = g?.name).copy(beanId = selectedBean?.id, bean = selectedBean?.name, grind = repeatGrind, suggestion = suggestion)) }) {
                Text(stringResource(R.string.journal_add))
            }
            if (state.journalEnabled) journalDraft?.let { raw ->
                JournalForm(state, json.decodeFromString<JournalEntry>(raw)) { journalDraft = null }
            }

            Section(stringResource(R.string.steps)) {
                // Columns grow with the system font size, so times and masses never wrap at 200 %.
                val fs = LocalDensity.current.fontScale
                scaled.steps.forEach { s ->
                    Row(Modifier.padding(vertical = 12.dp)) {
                        Text(fmtTime(s.at), Modifier.width(56.dp * fs), style = Swiss.row, color = c.ink, softWrap = false)
                        Text(s.to?.let { fmtMass(it, u) } ?: "", Modifier.width(80.dp * fs), style = Swiss.row, color = c.ink, softWrap = false)
                        Text(instruction(s), style = Swiss.body, color = c.ink)
                    }
                    Hair()
                }
            }

            Section(stringResource(R.string.source)) {
                if (state.storageError) Text(if (l == "pl") "Błąd odczytu lub zapisu danych" else "Data read or write failed", color = c.accent)
                base.verification?.let { v ->
                    val label = mapOf("primary" to ("źródło pierwotne" to "primary source"), "secondary" to ("źródło wtórne" to "secondary source"),
                        "adapted" to ("adaptacja" to "adaptation"), "generic" to ("Punkt startowy Dial" to "Dial starting point"), "unverified" to ("niesprawdzone" to "unverified"))[v]
                    Badge(label?.let { if (l == "pl") it.first else it.second } ?: v)
                }
                Text("${base.source.author} — ${base.source.title}", Modifier.padding(top = 8.dp), style = Swiss.body, color = c.ink)
                if (base.source.url.startsWith("https://")) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(base.source.url)))
                }) { Text(base.source.url, maxLines = 1, overflow = TextOverflow.Ellipsis) }

                OutlinedTextField(name, { name = it; savedNote = false }, label = { Text(stringResource(R.string.name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        // Split button: the main action saves and opens My recipes; the menu offers "save and stay".
                        SplitButtonLayout(
                            leadingButton = { SplitButtonDefaults.LeadingButton(onClick = { save(open = true) }, enabled = canStart) { Text(stringResource(R.string.save_mine)) } },
                            trailingButton = {
                                SplitButtonDefaults.TrailingButton(checked = saveMenu, onCheckedChange = { saveMenu = it }, enabled = canStart) {
                                    val turn by animateFloatAsState(if (saveMenu) 270f else 90f, label = "saveMenu")
                                    Icon(painterResource(R.drawable.ic_sp_chevron), stringResource(R.string.save_more), Modifier.rotate(turn))
                                }
                            },
                        )
                        DropdownMenu(saveMenu, onDismissRequest = { saveMenu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.save_stay)) }, onClick = { save(open = false) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.save_open)) }, onClick = { save(open = true) })
                        }
                    }
                    if (savedNote) Text(stringResource(R.string.saved), Modifier.padding(start = 16.dp), color = c.accent)
                }
                OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp), onClick = {
                    val text = buildString {
                        appendLine("${scaled.name.of(l)} · ${method.name.of(l)}")
                        appendLine("${fmtMass(res.dose, u)} → ${fmtMass(res.water, u)} · ${fmtTemp(base.tempC, u)} · ${base.grindUm[0]}–${base.grindUm[1]} µm")
                        scaled.steps.forEach { s -> appendLine("${fmtTime(s.at)}  ${s.to?.let { fmtMass(it, u) + "  " } ?: ""}${instruction(s)}") }
                        if (base.source.url.isNotEmpty()) append(base.source.url)
                    }
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                }) { Text(stringResource(R.string.share)) }
                if (id.startsWith("community-")) {
                    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(reportUrl(base)))) },
                        modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.report)) }
                    Text(stringResource(R.string.suggest_hint), Modifier.padding(top = 4.dp, bottom = 8.dp), style = Swiss.caption, color = c.secondary)
                }
                if (id.startsWith("mine-")) {
                    val link = remember(base) { suggestLink(base) }
                    // Too long for a link: the readable fields go in the link, the full recipe data is copied for pasting.
                    var copied by remember(base) { mutableStateOf<Boolean?>(null) }
                    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                        if (uri != null) runCatching { requireNotNull(ctx.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(link.payload) } }
                    }
                    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = {
                        // The clipboard may be refused (work profile, OEM policy): the data stays below to copy or save.
                        if (!link.complete) copied = runCatching {
                            ctx.getSystemService(android.content.ClipboardManager::class.java)
                                .setPrimaryClip(android.content.ClipData.newPlainText("Recipe data (JSON)", link.payload))
                        }.isSuccess
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) }
                    }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.suggest)) }
                    Text(stringResource(if (link.complete) R.string.suggest_hint else R.string.suggest_paste), Modifier.padding(top = 4.dp, bottom = 8.dp), style = Swiss.caption, color = c.secondary)
                    if (!link.complete) {
                        copied?.let { ok ->
                            Text(stringResource(if (ok) R.string.suggest_copied else R.string.suggest_copy_failed), Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                style = Swiss.caption, color = c.secondary)
                        }
                        Label(stringResource(R.string.recipe_data), color = c.secondary)
                        SelectionContainer(Modifier.fillMaxWidth().heightIn(max = 160.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                            Text(link.payload, style = Swiss.caption.copy(fontFamily = FontFamily.Monospace))
                        }
                        OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { saveJson.launch("dial-recipe.json") },
                            modifier = Modifier.padding(bottom = 8.dp)) { Text(stringResource(R.string.save_json)) }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
            if (ime) Cta(inline = true)
        }
        }
        // Bottom action: at least 56 dp, 16 dp above the safe edge. While the keyboard is open it moves into the document.
        if (!ime) Cta()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CtaButton(active: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Button(
        onClick = onClick, enabled = enabled, shapes = ButtonDefaults.shapes(RoundedCornerShape(Swiss.radius), RoundedCornerShape(8.dp)),
        modifier = modifier.fillMaxWidth().heightIn(min = Swiss.primaryHeight),
    ) {
        Icon(painterResource(if (active) R.drawable.ic_sp_arrow else R.drawable.ic_sp_play), null, Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(if (active) R.string.resume_brew else R.string.start_brew), style = Swiss.row.copy(fontSize = Swiss.row.fontSize * 1.1f))
    }
}

/**
 * The catalog description, collapsed to 3 lines: the end of the third line fades out and More / Less follows, only
 * when the text does not fit. TalkBack reads the whole text either way; expanding gives no sound or haptic.
 */
@Composable
private fun Description(text: String, id: String) {
    val c = LocalSwiss.current
    var open by rememberSaveable(id) { mutableStateOf(false) }
    var long by remember(id, text) { mutableStateOf(false) }
    var lastLine by remember(id, text) { mutableStateOf<Pair<Float, Float>?>(null) }
    Text(
        text,
        Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
            drawContent()
            val band = lastLine
            if (!open && long && band != null) drawRect(
                Brush.horizontalGradient(0.55f to Color.Black, 1f to Color.Transparent, startX = 0f, endX = size.width),
                topLeft = Offset(0f, band.first), size = Size(size.width, band.second - band.first), blendMode = BlendMode.DstIn,
            )
        },
        style = Swiss.body, color = c.secondary,
        maxLines = if (open) Int.MAX_VALUE else 3,
        onTextLayout = { r ->
            if (!open) {
                long = r.hasVisualOverflow
                lastLine = if (r.lineCount >= 3) r.getLineTop(2) to r.getLineBottom(2) else null
            }
        },
    )
    if (long) TextButton(onClick = { open = !open }, colors = inkText(), shapes = ButtonDefaults.shapes(),
        contentPadding = PaddingValues(0.dp), modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)) { // flush with the text
        Text(stringResource(if (open) R.string.desc_less else R.string.desc_more), style = Swiss.row)
    }
}


internal fun invertedWarning(inverted: Boolean?): Int? =
    if (inverted == true) R.string.inverted_warning else null

internal fun recipeParameterLine(water: Double?, tempC: Double, timeSec: Int, units: Units, waterLabel: String): String =
    "${water?.let { fmtMass(it, units) } ?: "—"} $waterLabel · ${fmtTemp(tempC, units)} · ${fmtTime(timeSec)}"
