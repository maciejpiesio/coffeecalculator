package app.coffeecalc.ui

import app.coffeecalc.domain.showName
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
import androidx.compose.foundation.layout.widthIn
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
import app.coffeecalc.domain.BrewSnapshot
import app.coffeecalc.domain.repeatBeanId
import app.coffeecalc.domain.Method
import app.coffeecalc.domain.SnapBean
import app.coffeecalc.domain.Grinder
import app.coffeecalc.domain.grindRangeLabel
import app.coffeecalc.domain.SnapGrinder
import app.coffeecalc.domain.json
import app.coffeecalc.domain.Kasuya
import app.coffeecalc.domain.restoreGrinder
import app.coffeecalc.domain.restoreBrew
import app.coffeecalc.domain.recorded
import app.coffeecalc.domain.repeatGrindFor
import app.coffeecalc.domain.repeatStart
import app.coffeecalc.domain.withBurrs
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
import app.coffeecalc.domain.ShareParts
import app.coffeecalc.domain.brewDoc
import app.coffeecalc.domain.recipeDoc
import app.coffeecalc.domain.share
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontFamily
import app.coffeecalc.domain.toGrams
import app.coffeecalc.domain.capacityLimit
import app.coffeecalc.domain.exceedsCapacity
import app.coffeecalc.domain.scalingContext
import app.coffeecalc.domain.verificationOf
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
fun RecipeScreen(state: AppState, id: String, restore: Boolean, onBack: () -> Unit, onSaved: () -> Unit, journalEntry: JournalEntry? = null, applyChange: Boolean = false, completed: BrewSnapshot? = null, completedWater: app.coffeecalc.domain.WaterSnapshot? = null) {
    // Exact Repeat (FIX-006): the stored start configuration of a journal entry or of the session just finished. It opens as it
    // was captured, without today's recipe, method or Recent; only a deliberate edit plans again (from the captured recipe).
    val snap = journalEntry?.brewSnapshot ?: completed
    val original = snap?.recipe ?: state.recipe(id) ?: return
    val change = journalEntry?.takeIf { applyChange }?.let { state.currentRecommendationFor(it).change }?.takeIf { it.kind in app.coffeecalc.domain.LEVER_KINDS }
    val c = LocalSwiss.current
    val l = lang()
    // A ratio change plans again through the edit path below, so an invalid result keeps Start and Save disabled.
    val ratioChange = snap != null && change?.kind == "ratio"
    val (start, applied, unavailable) = remember(snap, change, l) {
        if (snap == null) Triple(null, false, null) else if (ratioChange) Triple(snap, true, null)
        else journalEntry?.repeatStart(change, state.catalog.grind.grinders, l) ?: snap.repeat(change, state.catalog.grind.grinders, l).let { Triple(it.first, it.second, null) }
    }
    // "Recent" restores the last started configuration; a plain open starts from the recipe.
    // A brew on one of the user's grinders restores that grinder (while it is in use); the snapshot itself records its model.
    val ownInstance = app.coffeecalc.domain.repeatInstance(journalEntry, start?.grinder?.id, state.grinderInstances)
    val repeatGrinder = if (start != null) ownInstance ?: start.grinder?.id.orEmpty()
        else journalEntry?.restoreGrinder(state.catalog.grind.grinders, state.recipeGrinder, state.grinderInstances)
    var selectedGrinder by rememberSaveable(id) { mutableStateOf(repeatGrinder ?: state.recipeGrinder) }
    var selectedBeanId by rememberSaveable(id) { mutableStateOf(repeatBeanId(start, journalEntry)) }
    // Water (1.15.0): None by default (pref water.brew); a Repeat preselects the recorded water while it still exists.
    // The water to repeat: a journal entry's, or the session just finished (completion Repeat).
    val repeatedWater = journalEntry?.waterSnapshot ?: completedWater
    val waterRepeat = remember(journalEntry?.id, completedWater) { app.coffeecalc.domain.repeatWater(repeatedWater, state.waterProfiles.toList(), state.catalog.water.recipes) }
    var brewWaterId by rememberSaveable(id) { mutableStateOf(initialBrewWater(repeatedWater, waterRepeat, state.brewWater)) }
    // Picking a bean applies that bean's best brew, so the repeated entry's grind no longer applies.
    var beanPicked by rememberSaveable(id) { mutableStateOf(false) }
    val availableBeans = unfinishedBeans(state.beans.toList())
    val selectedBean = availableBeans.firstOrNull { it.id == selectedBeanId }
    val last = remember(id) {
        start?.let { Last(it.recipe.id, it.input.mode, it.input.value, it.ratio + if (ratioChange) change!!.delta else 0.0, it.kasuya) }
            ?: journalEntry?.restoreBrew(change) ?: state.last?.takeIf { restore && it.recipeId == id }
    }
    // Any dial, ratio or bean edit of a snapshot preview: plan again from the captured recipe. Switching the shown field is not an edit.
    var edited by rememberSaveable(id) { mutableStateOf(ratioChange) }
    var balance by rememberSaveable(id) { mutableIntStateOf(last?.kasuya?.balance ?: 60) }
    var strength by rememberSaveable(id) { mutableIntStateOf((last?.kasuya?.strength ?: 3).coerceAtMost(3)) }
    var roast by rememberSaveable(id) { mutableIntStateOf(last?.kasuya?.roast ?: 93) }
    val kasuyaNow = if (original.id == "v60-kasuya-46") Kasuya(balance, strength, roast) else null
    // Kasuya options of a snapshot are kept for the controls; its timeline is regenerated only when they are changed.
    val kasuyaEdited = start?.kasuya != null && kasuyaNow != start.kasuya.copy(strength = start.kasuya.strength.coerceAtMost(3))
    val base = when {
        start != null -> if (kasuyaEdited) kasuya(start.recipe, balance, strength, roast) else start.recipe
        else -> kasuya(original, balance, strength, roast).let { cfg -> journalEntry?.let { cfg.forJournalRepeat(it, change) } ?: cfg }
    }
    val replan = start != null && (edited || kasuyaEdited)
    // Calculation uses the method semantics stored in the snapshot; the catalog only names the method (it may be gone).
    val method = start?.let { s ->
        (state.catalog.brew.methods.firstOrNull { it.id == s.method.id } ?: Method(s.method.id, "", Txt(s.method.id, s.method.id), "", 0.0))
            .copy(absorption = s.method.absorption, yieldBased = s.method.yieldBased)
    } ?: state.catalog.method(base.method)
    val u = state.units
    val ctx = LocalContext.current
    val fb = rememberFeedback()
    fun instruction(step: app.coffeecalc.domain.Step) = buildList {
        step.valve?.let { add(if (l != "pl") it else if (it == "open") "Otwarty" else "Zamknięty") }
        step.tempC?.let { add(fmtTemp(it, u)) }
        add(step.text.of(l))
        step.durationSec?.let { add("$it s") }
    }.joinToString(" · ")

    // A shared brew (id "shared") is no recipe of this device: the widget keeps the last real one.
    LaunchedEffect(id) { if (state.recipe(id) != null) { state.lastRecipeId = id; runCatching { BrewWidget().updateAll(ctx) } } }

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
    // Set by any dial edit after the "Brew again with this change" preview; a mass edit back to the same grams still counts.
    var massEdited by rememberSaveable(id) { mutableStateOf(false) }
    // One plan for the preview, Start, Save and Recent; invalid input (or a scaled copy that would not read back) blocks.
    val entry = Entry(inputMode, valueG, mode)
    val plan = when {
        start == null -> planBrew(base, inputMode, valueG, r, method.absorption, state.catalog.brew.methods)
        replan -> start.replan(base, inputMode, valueG, r)
        else -> start.plan // stored masses and cup: 15.1 g / 251 g stays 251 g, never round(15.1 × ratio)
    }
    val res = plan.res
    val valid = !badText && plan.ok
    val overCapacity = valid && exceedsCapacity(base, res.water)
    val scalingNote = if (valid) scalingContext(base, res.dose, res.water) else null
    // Capacity and dose range only warn; only invalid input blocks start and save.
    val canStart = valid
    val scaled = if (valid) plan.recipe else base
    val yieldBased = method.yieldBased
    fun fieldLabel(m: Mode) = when (m) { Mode.DOSE -> R.string.coffee; Mode.WATER -> if (yieldBased) R.string.yield_out else R.string.water_in; Mode.BEVERAGE -> R.string.beverage }
    val step = if (u == Units.IMPERIAL) 0.01 else if (mode == Mode.DOSE) 0.1 else 1.0
    fun display(g: Double) = fromGrams(g, u).let { v -> val p = if (u == Units.IMPERIAL) 100.0 else if (mode == Mode.DOSE) 10.0 else 1.0; Math.round(v * p) / p }
    val defaultG = when (mode) { Mode.DOSE -> base.dose; Mode.WATER -> base.water; Mode.BEVERAGE -> brewCup(base, Mode.DOSE, base.dose, base.ratio, method.absorption).beverage }
    // A snapshot keeps its recorded grinder and coffee, even when they are gone today; picking others is an explicit substitution.
    val grinderChanged = start != null && selectedGrinder != repeatGrinder
    val beanChanged = start != null && selectedBeanId != start.bean?.id
    val repeatGrind = if (start != null) start.grinder?.settingText?.takeIf { !grinderChanged && !beanPicked }
        else journalEntry?.repeatGrindFor(state.catalog.grind.grinders, selectedGrinder, change, l, beanPicked, state.grinderInstances)
    // Recorded only while the change is still applied: a bean pick (its best brew), another grinder, or a ratio or mass edit drops it.
    val suggestion = journalEntry?.let { e -> change?.takeIf { !beanPicked && selectedGrinder == repeatGrinder && (start == null || applied) &&
        suggestionApplies(last, massEdited, inputMode, valueG, ratioTouched) }?.recorded(e.id) }
    val session = TimerState.session
    val active = session != null && session.status != Status.DONE

    /** The start configuration of what the screen shows; captured once, at Start or when the journal draft is made. */
    fun snapshotNow(): BrewSnapshot {
        // The snapshot and grinderId keep the model; the instance and its calibration revision go to the entry (journal revision 8).
        val ref = state.grinderRef(selectedGrinder)
        val grinder = capturedGrinder(start?.grinder, start != null, if (start != null && !grinderChanged) start.grinder?.id.orEmpty() else ref.grinderId.orEmpty(),
            ref.grinderName, repeatGrind)
        val bean = if (start != null && !beanChanged) start.bean else selectedBean?.let { SnapBean(it.id, it.name) }
        return when {
            start == null -> BrewSnapshot.capture(base, plan, r, inputMode, valueG, method, kasuyaNow, grinder, bean)
            replan -> start.withPlan(plan, r, inputMode, valueG).copy(kasuya = kasuyaNow ?: start.kasuya, grinder = grinder, bean = bean)
            else -> start.copy(grinder = grinder, bean = bean)
        }
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // A denied permission never blocks brewing; only the Live Update stays hidden.
        val s = snapshotNow()
        val ref = state.grinderRef(selectedGrinder).takeIf { it.grinderId == s.grinder?.id }
        // The brew screen opens on its Start button (and countdown); START sounds there, when the clock really starts.
        val last = Last(id, inputMode.name.lowercase(), valueG, ratioToKeep(ratioText, ratioTouched, restoredRatio), kasuyaNow)
        TimerState.prepare(s.recipe, s.ratio, s.grinder?.id, s.grinder?.name, s.bean?.id, s.bean?.name, s.grinder?.settingText, suggestion, s, state.waterSnapshot(brewWaterId),
                ref?.grinderInstanceId, ref?.calibrationRev) {
            // Recent only once the brew really started (a cancelled countdown leaves it), like web startBrew.
            state.recordStart(last)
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
            if (journalEntry != null && snap == null) Text(stringResource(R.string.journal_rebuilt), Modifier.padding(top = 4.dp), style = Swiss.caption, color = c.secondary)
            // The base recipe's catalog description, in full; none for own or community recipes.
            state.descriptions.of(original.id, l)?.let { Column(Modifier.onSizeChanged { s -> descPx = s.height }.padding(top = 8.dp)) { Description(it, id) } }
            FlowRow(Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RecipeBadge(base)
                if (verificationOf(base) == "unverified") Text(stringResource(R.string.unverified_long),
                    Modifier.weight(1f).widthIn(min = 160.dp * density.fontScale), style = Swiss.caption, color = c.secondary)
            }

            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (base.id == "v60-kasuya-46") {
                    Label(if (l == "pl") "Smak (pierwsze 40%)" else "Taste (first 40%)", color = c.secondary)
                    Choice(listOf(70 to (if (l == "pl") "Kwaskowa" else "Bright"), 60 to (if (l == "pl") "Balans" else "Balanced"), 50 to (if (l == "pl") "Słodka" else "Sweet")), balance, { if (it != balance) { balance = it; fb(FeedbackEvent.SELECT) } }, enabled = !active)
                    Label(if (l == "pl") "Moc (ostatnie 60%)" else "Strength (last 60%)", color = c.secondary)
                    Choice(listOf(1 to stringResource(R.string.kasuya_light), 2 to stringResource(R.string.kasuya_medium), 3 to stringResource(R.string.kasuya_strong)), strength, { if (it != strength) { strength = it; fb(FeedbackEvent.SELECT) } }, enabled = !active)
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
                    onValue = { setField(entry, toGrams(it, u)).let { e -> inputMode = e.mode; valueG = e.value; edited = true; massEdited = true } }, onInvalid = { badText = it }, maxDiameter = budget, valuePrefix = if (mode == Mode.BEVERAGE) "≈ " else "",
                )
            }

            Column(Modifier.onSizeChanged { sumPx = it.height }) {
            val msg = when {
                !valid -> stringResource(R.string.invalid)
                overCapacity -> stringResource(R.string.capacity, fmtMass(capacityLimit(base)!!, u))
                else -> null
            }
            if (msg != null) Text(msg, Modifier.padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = Swiss.caption, color = if (!valid) c.accent else c.ink)

            scalingNote?.let { note ->
                val text = when (note) {
                    "scalingRange" -> R.string.scaling_range
                    "scalingFixed" -> R.string.scaling_fixed
                    "scalingEquipment" -> R.string.scaling_equipment
                    "scalingOxo" -> R.string.scaling_oxo
                    "scalingMoka" -> R.string.scaling_moka
                    else -> R.string.scaling_times
                }
                Text(stringResource(text), Modifier.padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Swiss.caption, color = c.secondary)
            }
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
                    BasicTextField(ratioText, { ratioText = it; ratioTouched = true; edited = true }, Modifier.width(IntrinsicSize.Min).widthIn(min = 24.dp).focusRequester(ratioFocus)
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
                // 24 dp above like other sections, 8 dp to the chips; chips wrap with an 8 dp gap both ways.
                Label(stringResource(R.string.bean_label), Modifier.padding(top = 24.dp, bottom = 8.dp))
                FlowRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = selectedBean == null, enabled = !active, onClick = { selectedBeanId = null },
                        label = { Text(stringResource(R.string.bean_none)) }, modifier = Modifier.heightIn(min = Swiss.hit))
                    availableBeans.forEach { bean ->
                        FilterChip(selected = selectedBeanId == bean.id, enabled = !active, onClick = {
                            selectedBeanId = bean.id
                            beanPicked = true
                            bestFor(state.journal.toList(), id, bean.id)?.let { best ->
                                edited = true
                                inputMode = Mode.DOSE; mode = Mode.DOSE; valueG = best.dose
                                restoredRatio = best.ratio; ratioText = num(ratioShown(original, best.ratio), 1)
                                ratioTouched = false; badText = false
                                selectedGrinder = best.restoreGrinder(state.catalog.grind.grinders, selectedGrinder, state.grinderInstances)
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
            if (state.waterEnabled) {
                val none = stringResource(R.string.water_none)
                val waters = listOf<String?>(null) + state.catalog.water.recipes.map { it.id } + app.coffeecalc.domain.activeProfiles(state.waterProfiles).map { it.id }
                val waterName = { w: String? -> w?.let { i -> state.catalog.water.recipes.firstOrNull { it.id == i }?.name ?: state.waterProfiles.firstOrNull { it.id == i }?.name } ?: none }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.water_brew), Modifier.weight(1f), style = Swiss.summaryKey)
                    Box(Modifier.weight(2f)) {
                        Dropdown(null, waters, brewWaterId?.takeIf { it in waters }, waterName, { brewWaterId = it; state.updateBrewWater(it); fb(FeedbackEvent.SELECT) })
                    }
                }
                // STATS-004: this recipe's journal across waters, only with ≥ 2 water groups (and the journal module on).
                if (state.journalEnabled) {
                    val journalNow = state.journal.toList()
                    val acrossWater = remember(id, journalNow) { app.coffeecalc.domain.groupCompare(journalNow, "recipeAcrossWater", listOf(id), state.catalog.grind.grinders) }
                    var across by rememberSaveable(id) { mutableStateOf(false) }
                    if (acrossWater.shown) {
                        TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { across = !across }) { Text(stringResource(R.string.stats_across_waters)) }
                        if (across) GroupCompareView(state, acrossWater, l) { it }
                    }
                }
                repeatedWater?.let { s ->
                    val stored = "GH ${fmtHard(state.hardness, s.result.gh)} · KH ${fmtHard(state.hardness, s.result.kh)}"
                    when (waterRepeat.note) {
                        "changed" -> state.waterSnapshot(waterRepeat.pick)?.result?.let { now ->
                            Text(stringResource(R.string.water_repeat_changed, stored, "GH ${fmtHard(state.hardness, now.gh)} · KH ${fmtHard(state.hardness, now.kh)}"), style = Swiss.caption)
                        }
                        "archived", "missing" -> Text(stringResource(R.string.water_repeat_gone, s.name, stored), style = Swiss.caption)
                    }
                }
            }
            start?.bean?.takeIf { !beanChanged }?.let { b ->
                val gone = b.id != null && availableBeans.none { it.id == b.id }
                SumRow(stringResource(R.string.bean_label), if (gone) stringResource(R.string.snapshot_unavailable, b.name) else b.name)
            }
            start?.grinder?.takeIf { !grinderChanged && state.catalog.grind.grinders.none { g -> g.id == it.id } }?.let { gr ->
                SumRow(stringResource(R.string.grinder), stringResource(R.string.snapshot_unavailable, gr.name?.showName() ?: "—"), note = gr.settingText)
            }
            val ownedIds = state.grinders
            if (showGrinderPicker(ownedIds, start != null, repeatGrinder)) {
                val owned = (ownedIds + listOf(selectedGrinder).filter { state.grinderModel(it) != null }).distinct()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.grinder), Modifier.weight(1f), style = Swiss.summaryKey)
                    Box(Modifier.weight(2f)) {
                        // A recorded grinder gone from the catalog has no option: "—" until one is picked (its row above names it).
                        Dropdown<String?>(null, owned, selectedGrinder.takeIf { it in owned }, { it?.let { state.grinderName(it) } ?: "—" }, { it?.let {
                            state.updateGrinder(it)
                            if (state.grinder == it) selectedGrinder = it
                        } })
                    }
                }
            }
            if (change?.kind == "grind" && !beanPicked) Text(
                nextChangeText(journalEntry, change, journalEntry.entryGrinder(state.catalog.grind.grinders), u, l), style = Swiss.body)
            if (!beanPicked && !grinderChanged) unavailable?.let { reason ->
                Text(stringResource(when (reason) {
                    "noGrind" -> R.string.change_unavailable_no_grind
                    "grinder" -> R.string.change_unavailable_grinder
                    else -> R.string.change_unavailable_range
                }), style = Swiss.body)
            }
            val was = snap?.grinder?.settingText ?: journalEntry?.grind
            GrindPanel(state, selectedGrinder, base, selectedBeanId, repeatGrind,
                repeatGrind?.takeIf { change?.kind == "grind" && it != was }?.let { if (l == "pl") "było $was" else "was $was" },
                calibrationHint(state, journalEntry?.takeIf { selectedGrinder == it.grinderInstanceId || it.grinderInstanceId != null && selectedGrinder == ownInstance }))

            if (state.journalEnabled) OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), enabled = valid,
                onClick = {
                    val s = snapshotNow()
                    val ref = state.grinderRef(selectedGrinder).takeIf { it.grinderId == s.grinder?.id }
                    journalDraft = json.encodeToString(s.journal("manual", System.currentTimeMillis(), "journal-${java.util.UUID.randomUUID()}", suggestion = suggestion)
                        .copy(waterSnapshot = state.waterSnapshot(brewWaterId), grinderInstanceId = ref?.grinderInstanceId, calibrationRev = ref?.calibrationRev).withBurrs(state.grinderInstances)) }) {
                Text(stringResource(R.string.journal_add))
            }
            if (state.journalEnabled) journalDraft?.let { raw ->
                JournalForm(state, json.decodeFromString<JournalEntry>(raw)) { journalDraft = null }
            }

            Section(stringResource(R.string.steps)) {
                // Columns grow with the system font size, so times and masses never wrap at 200 %.
                val fs = LocalDensity.current.fontScale
                // From 130 % the instruction goes under time and mass at full width, so it never wraps one syllable per line (A2).
                val stacked = fs >= 1.3f
                scaled.steps.forEach { s ->
                    val numbers = @Composable {
                        Text(fmtTime(s.at), Modifier.width(56.dp * fs), style = Swiss.row, color = c.ink, softWrap = false)
                        Text(s.to?.let { fmtMass(it, u) } ?: "", Modifier.width(80.dp * fs), style = Swiss.row, color = c.ink, softWrap = false)
                    }
                    if (stacked) Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row { numbers() }
                        Text(instruction(s), style = Swiss.body, color = c.ink)
                    } else Row(Modifier.padding(vertical = 12.dp)) {
                        numbers()
                        Text(instruction(s), style = Swiss.body, color = c.ink)
                    }
                    Hair()
                }
            }

            Section(stringResource(R.string.source)) {
                if (state.storageError) Text(if (l == "pl") "Błąd odczytu lub zapisu danych" else "Data read or write failed", color = c.accent)
                RecipeBadge(base)
                if (verificationOf(base) == "verified-core") Text(stringResource(when (base.id) {
                    "iced-hoffmann" -> R.string.recipe_core_pours
                    "v60-hedrick-121" -> R.string.recipe_core_dose
                    "oxo-soupacano" -> R.string.recipe_core_bypass
                    else -> R.string.recipe_core_estimates
                }), Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.secondary)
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
                        DropdownMenu(saveMenu, onDismissRequest = { saveMenu = false }, containerColor = c.bg,
                            shadowElevation = 0.dp, tonalElevation = 0.dp, border = androidx.compose.foundation.BorderStroke(1.dp, c.ink)) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.save_stay)) }, onClick = { save(open = false) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.save_open)) }, onClick = { save(open = true) })
                        }
                    }
                    if (savedNote) Text(stringResource(R.string.saved), Modifier.padding(start = 16.dp), color = c.accent)
                }
                // Brew Passport (1.18.0): untouched, the recipe itself; any change with a valid plan, the brew as a snapshot. Never starts or saves.
                var sharing by remember { mutableStateOf(false) }
                OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp), enabled = valid, onClick = { sharing = true }) {
                    Text(stringResource(R.string.share))
                }
                if (sharing) {
                    val catalogId = original.id.takeIf { rid -> state.catalog.brew.recipes.any { it.id == rid } }
                    ShareSheet(state, ShareSource { fields ->
                        if (start == null && scaled.share() == original.share()) recipeDoc(original, catalogId)
                        else snapshotNow().let { s ->
                            brewDoc(s, catalogId, ShareParts(s.bean?.name, selectedBean?.roaster, s.grinder?.id?.takeIf { g -> state.catalog.grind.grinders.any { it.id == g } },
                                s.grinder?.name, s.grinder?.settingText, state.waterSnapshot(brewWaterId)?.share()), fields)
                        }
                    }) { sharing = false }
                }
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


/**
 * The grinder a capture records. A snapshot preview keeps the recorded grinder's identity while it is selected, but
 * records the setting the preview shows (null after a bean pick); any other selected grinder is an explicit substitution.
 */
/** The preview's input mode, value and ratio are still on screen: no dial edit and no ratio edit, even one that types the old ratio back.
 *  Untouched, the ratio in use is the preview's (`ratioInUse` returns the restored ratio). */
internal fun suggestionApplies(preview: Last?, massEdited: Boolean, mode: Mode, value: Double, ratioTouched: Boolean): Boolean =
    preview != null && !massEdited && !ratioTouched && mode == preview.brewMode && value == preview.value

internal fun capturedGrinder(recorded: SnapGrinder?, snapshot: Boolean, selected: String, name: String?, shown: String?): SnapGrinder? =
    if (snapshot && selected == recorded?.id.orEmpty()) recorded?.copy(settingText = shown)
    else SnapGrinder(selected.takeIf { it.isNotEmpty() }, name, shown)

/** More than one owned grinder; in a snapshot preview also a single owned one that differs from the recorded grinder. */
internal fun showGrinderPicker(owned: List<String>, snapshot: Boolean, recorded: String?): Boolean =
    owned.size > 1 || snapshot && owned.any { it != recorded.orEmpty() }

internal fun invertedWarning(inverted: Boolean?): Int? =
    if (inverted == true) R.string.inverted_warning else null

internal fun recipeParameterLine(water: Double?, tempC: Double, timeSec: Int, units: Units, waterLabel: String): String =
    "${water?.let { fmtMass(it, units) } ?: "—"} $waterLabel · ${fmtTemp(tempC, units)} · ${fmtTime(timeSec)}"

/** A Repeat (journal or session completion) with a water snapshot preselects that water; otherwise the remembered preference. */
internal fun initialBrewWater(repeated: app.coffeecalc.domain.WaterSnapshot?, repeat: app.coffeecalc.domain.RepeatWater, preference: String?): String? =
    if (repeated != null) repeat.pick else preference
