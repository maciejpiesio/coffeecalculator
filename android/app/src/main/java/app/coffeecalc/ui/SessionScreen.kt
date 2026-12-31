package app.coffeecalc.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import app.coffeecalc.domain.withBurrs
import app.coffeecalc.domain.boundaries
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.feedback.rememberFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.sp
import app.coffeecalc.domain.stepCopy
import app.coffeecalc.domain.nextNote
import app.coffeecalc.domain.Change
import app.coffeecalc.domain.changeText
import app.coffeecalc.domain.extraText
import app.coffeecalc.domain.incrementText
import app.coffeecalc.domain.segmentClock
import app.coffeecalc.domain.stepChanges
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.journalSnapshot
import app.coffeecalc.domain.BrewSnapshot
import app.coffeecalc.domain.WaterSnapshot
import app.coffeecalc.domain.brewCup
import app.coffeecalc.domain.Mode
import app.coffeecalc.domain.ratio
import app.coffeecalc.domain.Frame
import app.coffeecalc.domain.Status
import app.coffeecalc.domain.Step
import app.coffeecalc.domain.fmtClock
import app.coffeecalc.domain.fmtMass
import app.coffeecalc.domain.fmtTemp
import app.coffeecalc.domain.frame
import app.coffeecalc.domain.stepTarget
import app.coffeecalc.domain.stepTitle
import app.coffeecalc.domain.targetText
import app.coffeecalc.timer.TimerState
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen brew session on black: smaller ring, plan progress bar, the list of all steps.
 * A pending start (from the recipe screen) shows the same layout at 0:00 with Start (and its 3 s countdown);
 * Back or X cancels it. Back on a session hides it (the session goes on); X asks before ending.
 * After the planned end the clock keeps counting (overtime) until "Drawdown done".
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SessionScreen(state: AppState, onRepeat: (String, BrewSnapshot?, WaterSnapshot?) -> Unit, onDone: () -> Unit) {
    val pending = TimerState.pending
    // A pending start wins over a finished session that was never closed.
    val s = TimerState.session.takeIf { pending == null }
    val recipe = pending?.recipe ?: s?.recipe ?: return
    val c = LocalSwiss.current
    val l = lang()
    val u = state.units
    val fb = rememberFeedback()
    // A snapshot session keeps its historical method semantics, also when the method is gone from today's catalog.
    val snapshot = pending?.snapshot ?: s?.brewSnapshot
    val method = snapshot?.method?.let { m ->
        (state.catalog.brew.methods.firstOrNull { it.id == m.id } ?: app.coffeecalc.domain.Method(m.id, "", app.coffeecalc.domain.Txt(m.id, m.id), "", 0.0))
            .copy(absorption = m.absorption, yieldBased = m.yieldBased)
    } ?: state.catalog.method(recipe.method)
    val yieldBased = method.yieldBased
    // 3, 2, 1 before the clock starts; null = not counting.
    var count by rememberSaveable(pending) { mutableStateOf<Int?>(null) }
    BackHandler { if (pending != null) { count = null; TimerState.cancelPending(); TimerState.visible = false } else TimerState.visible = false }

    val status = s?.status
    // Text needs a few updates a second; the arc redraws only while this screen is visible.
    LaunchedEffect(status) { while (TimerState.session?.status == Status.RUNNING) { TimerState.tick(); delay(250) } ; TimerState.now = TimerState.clock() }
    val view = LocalView.current
    DisposableEffect(status) { view.keepScreenOn = status == Status.RUNNING; onDispose { view.keepScreenOn = false } }
    // Light system bar icons on the black brew screen; restored when it closes.
    DisposableEffect(Unit) {
        val bars = (view.context as? android.app.Activity)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false; bars?.isAppearanceLightNavigationBars = false
        onDispose { before?.let { bars.isAppearanceLightStatusBars = it; bars.isAppearanceLightNavigationBars = it } }
    }
    fun go() { if (TimerState.confirmStart()) fb(FeedbackEvent.START) } // a session was really created: one start
    // One select tick per number, START at go; the clock is not running yet.
    LaunchedEffect(count) { val n = count ?: return@LaunchedEffect; fb(FeedbackEvent.SELECT); delay(1000); if (n > 1) count = n - 1 else { count = null; go() } }

    val now = TimerState.now
    val plan = s?.planMs(now) ?: 0L
    val f = frame(recipe, plan)
    val paused = status == Status.PAUSED
    val over = s != null && status != Status.DONE && f is Frame.Done
    // shortcut: pre-journal sessions have no wall-clock start; estimate only for those legacy records.
    val legacyStart = rememberSaveable(s?.id) { System.currentTimeMillis() - (s?.activeMs(TimerState.clock()) ?: 0L) }
    var ask by remember { mutableStateOf<String?>(null) } // "end" or "finish"

    fun details(x: Step, duration: Boolean = true, shown: List<Change> = emptyList()) = listOfNotNull(
        x.valve?.takeIf { shown.none { it is Change.Valve } }?.let { if (l == "pl") (if (it == "open") "Zawór otwarty" else "Zawór zamknięty") else (if (it == "open") "Valve open" else "Valve closed") },
        x.tempC?.takeIf { shown.none { it is Change.Temp } }?.let { fmtTemp(it, u) },
        x.durationSec?.takeIf { duration }?.let { if (l == "pl") "nalewaj $it s" else "pour for $it s" },
    ).joinToString(" · ")

    Column(Modifier.fillMaxSize().background(c.bg).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = edge())) {
        Row(Modifier.fillMaxWidth().heightIn(min = Swiss.bar), verticalAlignment = Alignment.CenterVertically) {
            Text("${method.name.of(l)} · ${recipe.name.of(l)}", Modifier.weight(1f), style = Swiss.row, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = { when {
                pending != null -> { count = null; TimerState.cancelPending(); TimerState.visible = false } // never fall back to an older finished session
                status == Status.DONE -> { TimerState.end(); onDone() }
                else -> ask = "end"
            } }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.padding(end = 0.dp)) {
                Icon(painterResource(R.drawable.ic_sp_close), stringResource(R.string.close), tint = c.ink)
            }
        }
        if (s != null && status == Status.DONE) {
            val entryId = "journal-${s.id}"
            val entry = if (state.journalEnabled) state.journal.firstOrNull { it.id == entryId } ?: s.journalSnapshot(
                brewCup(recipe, Mode.DOSE, recipe.dose, recipe.ratio, method.absorption).beverage, legacyStart).withBurrs(state.grinderInstances) else null
            val save = remember(entryId) { mutableStateOf<(() -> Unit)?>(null) }
            fun repeat() { val id = recipe.id; val snap = s.brewSnapshot; val water = s.brewWater; TimerState.end(); onRepeat(id, snap, water) }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(stringResource(R.string.brew_done), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = c.accent)
                // The recipe is the title; the terminal step ("Drawdown done") is detail, not a heading (A5).
                Text(recipe.name.of(l), Modifier.semantics { heading() }, style = Swiss.action, color = c.ink)
                recipe.steps.filter { it.at * 1000L >= s.end }.forEach { x ->
                    val t = stepTarget(recipe.steps, listOf(x))
                    Text(t?.let { targetText(it, l, u, yieldBased) } ?: x.text.of(l), style = Swiss.body, color = c.ink)
                    if (t != null) Text(x.text.of(l), style = Swiss.caption, color = c.secondary)
                    details(x).takeIf { it.isNotEmpty() }?.let { Text(it, style = Swiss.caption, color = c.secondary) }
                }
                recipe.bypass?.let { Text("Bypass · ${fmtMass(it, u)}", style = Swiss.body, color = c.ink) }
                Rule(Modifier.padding(top = 12.dp))
                Label(stringResource(R.string.total_time), color = c.secondary)
                Text(fmtClock(s.activeMs(now)), style = Swiss.clock, color = c.ink)
                if (entry != null) {
                    JournalForm(state, entry, sessionEnd = true, saveAction = save) { TimerState.end(); onDone() }
                    // Save and finish ends the session, so Repeat and the Brew Passport stay here, under the form.
                    var sharing by remember { mutableStateOf(false) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(colors = inkOutlined(), onClick = ::repeat, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = Swiss.hit)) { Text(stringResource(R.string.repeat)) }
                        OutlinedButton(colors = inkOutlined(), onClick = { sharing = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = Swiss.hit)) { Text(stringResource(R.string.share_brew)) }
                    }
                    if (sharing) ShareSheet(state, entryShareSource(state, entry)) { sharing = false }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val wide = Modifier.weight(1f).heightIn(min = Swiss.primaryHeight)
                val outline = androidx.compose.foundation.BorderStroke(2.dp, c.ink)
                if (entry != null) {
                    // The form's primary action sits in the fixed bar, not three swipes down (A5, web F7).
                    // Skip takes its own width, so "Zapisz i zakończ" stays on one line at 360 dp.
                    OutlinedButton(colors = inkOutlined(), onClick = { TimerState.end(); onDone() }, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = Swiss.primaryHeight), border = outline) {
                        Text(stringResource(R.string.skip), style = Swiss.row, color = c.ink)
                    }
                    Button(onClick = { save.value?.invoke() }, shapes = ButtonDefaults.shapes(), modifier = wide) {
                        Text(stringResource(R.string.journal_save_finish), style = Swiss.row, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                } else {
                    OutlinedButton(colors = inkOutlined(), onClick = ::repeat, shapes = ButtonDefaults.shapes(), modifier = wide, border = outline) {
                        Text(stringResource(R.string.repeat), style = Swiss.row, color = c.ink)
                    }
                    Button(onClick = { TimerState.end(); onDone() }, shapes = ButtonDefaults.shapes(), modifier = wide) {
                        Icon(painterResource(R.drawable.ic_sp_check), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.done), style = Swiss.row)
                    }
                }
            }
            return@Column
        }

        val endMs = recipe.timeSec * 1000L
        // Ring: what the current segment shows (pending 0:00, countdown 3-2-1, overtime +m:ss).
        val running = f as? Frame.Running
        val stepT = if (yieldBased || running == null) null else stepTarget(recipe.steps, running.current)
        val pour = running != null && (yieldBased || stepT != null)
        val ring: Triple<Float, String, String> = when {
            count != null -> Triple(0f, "${count}", "")
            pending != null -> Triple(0f, fmtClock(0), "${stringResource(R.string.of)} ${fmtClock(endMs)}")
            over -> Triple(1f, "+" + fmtClock(s!!.overMs(now)), stringResource(R.string.over_plan))
            running != null -> segmentClock(running.elapsed, running.duration, pour).let { k ->
                Triple(running.progress.toFloat(), fmtClock(k.ms), if (k.left) stringResource(R.string.time_left) else "${stringResource(R.string.of)} ${fmtClock(running.duration)}") }
            else -> Triple(1f, fmtClock(plan), "")
        }
        // One row per plan segment (equal `at` values together, as in frame()), then the steps at the end.
        val segments = remember(recipe) { boundaries(recipe).map { at -> at to recipe.steps.filter { it.at * 1000L == at } } +
            listOfNotNull(recipe.steps.filter { it.at * 1000L >= endMs }.takeIf { it.isNotEmpty() }?.let { endMs to it }) }
        // Current row: the running segment; in overtime the terminal row (or the last one); none before the start.
        val current = when { pending != null -> -1; running != null -> running.index - 1; else -> segments.lastIndex }
        val listState = rememberLazyListState()

        val head = @Composable {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val stepLabel = when {
                    count != null -> stringResource(R.string.countdown_left, count!!)
                    running != null -> "${stringResource(R.string.step)} ${running.index} / ${running.count}"
                    over -> stringResource(R.string.over_plan)
                    else -> "${stringResource(R.string.step)} 1 / ${boundaries(recipe).size}"
                } + if (paused) " · ${stringResource(R.string.paused)}" else ""
                // The live region also reads this step's temperature and valve changes.
                val changes = running?.let { stepChanges(recipe.steps, recipe.tempC, it.current) }.orEmpty()
                val spoken = stepLabel + changes.joinToString("") { ". " + changeText(it, l, u) }
                Label(stepLabel, Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = spoken }, color = if (paused || over) c.accent else c.ink)
                Text("${stringResource(R.string.total)} ${fmtClock(s?.activeMs(now) ?: 0L)}", style = Swiss.meta, color = c.secondary)
            }
        }
        // The cumulative target of the running pour, the number to stop at, right under the ring (A9, web F9).
        val activeTarget = stepT?.let { targetText(it, l, u) }
        val bar = @Composable { PlanBar(if (over) 1f else plan.toFloat() / maxOf(1L, endMs), segments.map { it.first }.filter { it in 1 until endMs }.map { it.toFloat() / endMs },
            fmtClock(maxOf(0L, endMs - plan))) }
        val rows: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            segments.forEachIndexed { i, (at, group) ->
                item(key = "step-$i") {
                    val title = stepTitle(recipe.steps, group, i + 1).of(l)
                    val t = if (yieldBased) null else stepTarget(recipe.steps, group)
                    val ch = stepChanges(recipe.steps, recipe.tempC, group)
                    val copies = group.map { x -> x to stepCopy(x, l, title, t != null) }
                    // Espresso: no pour targets; the shot yield is the one mass to stop at (as the old screen showed it).
                    val target = if (yieldBased) targetText(app.coffeecalc.domain.Target(recipe.water, true, null), l, u, true).takeIf { i == 0 } else t?.let { targetText(it, l, u) }
                    StepRow(fmtClock(at), target, incrementText(t?.delta, l, u),
                        copies.mapNotNull { it.second.text }.ifEmpty { if (group.isEmpty()) listOf(stringResource(R.string.waiting)) else emptyList() },
                        ch.map { changeText(it, l, u) }, copies.map { (x, cp) -> details(x, cp.duration, ch) }.filter { it.isNotEmpty() }.joinToString(" · "),
                        when { i < current -> RowState.DONE; i == current -> RowState.CURRENT; else -> RowState.NEXT })
                }
            }
            extraText(recipe.ice, recipe.bypass, l, u)?.let { item(key = "extra") { Text(it, Modifier.padding(top = 12.dp, bottom = 8.dp), style = Swiss.meta, color = c.secondary) } }
        }

        BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth >= 640.dp && maxWidth > maxHeight
            val density = LocalDensity.current
            // Head above the ring and target + bar under it, measured (first frame: an estimate from the font scale).
            var headH by remember { mutableStateOf(24.dp * density.fontScale) }
            var footH by remember { mutableStateOf(80.dp * density.fontScale) }
            // Floor: 160, grown with the font scale so the clock never ends up smaller than the text around it.
            val floor = minOf(160.dp * density.fontScale, maxWidth)
            // Ring, clock and bar never scroll (A3, A6). Landscape: head + ring on the left, target + bar above the list
            // on the right. Portrait: head, ring, target and bar above at least 160 dp of list.
            val d = if (wide) minOf(maxWidth * 0.36f, RING_MAX, maxHeight - headH - 16.dp).coerceAtLeast(96.dp)
                else minOf(maxOf(floor, minOf(with(density) { LocalWindowInfo.current.containerSize.width.toDp() } * RING_FRACTION, RING_MAX, maxWidth)), maxHeight - headH - footH - 16.dp - 160.dp)
            // shortcut: a portrait window too short even for a 112 dp ring (split screen) scrolls everything, as before 1.21.
            val fixed = wide || d >= 112.dp
            val first = if (fixed) 0 else 3
            // The current step comes into view on every change; the user may scroll freely in between.
            // One red rule glides from the previous current row to the new one (300 ms, standard easing); it jumps when animations are off.
            var from by remember { mutableIntStateOf(-1) }
            var to by remember { mutableIntStateOf(current) }
            val glide = remember { Animatable(1f) }
            LaunchedEffect(current) {
                if (current == to) return@LaunchedEffect
                from = to; to = current
                if (android.animation.ValueAnimator.areAnimatorsEnabled() && from >= 0 && current >= 0) {
                    glide.snapTo(0f); glide.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
                } else glide.snapTo(1f)
            }
            val hair = with(density) { Swiss.hairline.toPx() }
            val ruleW = with(density) { 4.dp.toPx() }
            val accent = c.accent
            val marker = Modifier.clipToBounds().drawWithContent {
                drawContent()
                val seen = listState.layoutInfo.visibleItemsInfo
                fun span(i: Int) = seen.firstOrNull { it.key == "step-$i" }?.let { it.offset to it.size - hair.toInt() }
                stepMarker(span(from), span(to), glide.value)?.let { (y, h) -> drawRect(accent, Offset(0f, y), Size(ruleW, h)) }
            }
            LaunchedEffect(current) {
                if (current < 0) return@LaunchedEffect
                val target = first + current // the current row at the top, never pushed out by a long previous one
                if (android.animation.ValueAnimator.areAnimatorsEnabled()) listState.animateScrollToItem(target) else listState.scrollToItem(target)
            }
            val dd = if (fixed) d else floor
            val top = @Composable { Box(Modifier.onSizeChanged { headH = with(density) { it.height.toDp() } }) { head() } }
            val dial = @Composable { Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { TimerDial(dd, ring.first, ring.second, ring.third, paused || pending != null && count == null) } }
            val foot = @Composable {
                Column(Modifier.onSizeChanged { footH = with(density) { it.height.toDp() } }) {
                    // Always one line tall (also pending), so the ring keeps its size on rows without a target.
                    // Already 34 sp: it grows only to 130 % so large text leaves room for the ring and the list.
                    val k = minOf(density.fontScale, 1.3f) / density.fontScale
                    Text(activeTarget.orEmpty(), Modifier.fillMaxWidth().padding(top = 4.dp).then(if (activeTarget == null) Modifier.clearAndSetSemantics {} else Modifier),
                        style = Swiss.activeTarget.copy(fontSize = Swiss.activeTarget.fontSize * k, lineHeight = Swiss.activeTarget.lineHeight * k), color = c.ink,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    bar()
                }
            }
            when {
                wide -> Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Column(Modifier.width(maxOf(d, 200.dp))) { top(); dial() }
                    Column(Modifier.weight(1f)) { foot(); LazyColumn(Modifier.weight(1f).padding(top = 8.dp).then(marker), listState) { rows() } }
                }
                fixed -> Column {
                    top(); dial(); foot()
                    LazyColumn(Modifier.weight(1f).padding(top = 8.dp).then(marker), listState) { rows() }
                }
                else -> LazyColumn(Modifier.fillMaxSize().then(marker), listState) {
                    item(key = "head") { top() }
                    item(key = "dial") { dial() }
                    item(key = "bar") { Column(Modifier.padding(bottom = 8.dp)) { foot() } }
                    rows()
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val wide = Modifier.weight(1f).heightIn(min = Swiss.primaryHeight)
            when {
                count != null -> OutlinedButton(colors = inkOutlined(), onClick = { count = null }, shapes = ButtonDefaults.shapes(), modifier = wide,
                    border = androidx.compose.foundation.BorderStroke(2.dp, c.ink)) { Text(stringResource(R.string.countdown_cancel), style = Swiss.row, color = c.ink) }
                pending != null -> Button(onClick = { if (state.countdown) count = 3 else go() }, shapes = ButtonDefaults.shapes(), modifier = wide) {
                    Icon(painterResource(R.drawable.ic_sp_play), null); Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.brew_start), style = Swiss.row.copy(fontSize = Swiss.row.fontSize * 1.2f))
                }
                else -> {
                    OutlinedButton(colors = inkOutlined(),
                        onClick = { if (paused) { if (TimerState.resume()) fb(FeedbackEvent.RESUME) } else if (TimerState.pause()) fb(FeedbackEvent.PAUSE) },
                        shapes = ButtonDefaults.shapes(RoundedCornerShape(Swiss.radius), RoundedCornerShape(8.dp)), modifier = if (over) Modifier.heightIn(min = Swiss.primaryHeight) else wide,
                        border = androidx.compose.foundation.BorderStroke(2.dp, c.ink),
                    ) {
                        Icon(painterResource(if (paused) R.drawable.ic_sp_play else R.drawable.ic_sp_pause), if (over) stringResource(if (paused) R.string.resume else R.string.pause) else null, tint = c.ink)
                        if (!over) { Spacer(Modifier.width(12.dp)); Text(stringResource(if (paused) R.string.resume else R.string.pause), style = Swiss.row.copy(fontSize = Swiss.row.fontSize * 1.2f), color = c.ink) }
                    }
                    if (over) Button(onClick = { TimerState.finish() }, shapes = ButtonDefaults.shapes(), modifier = wide) {
                        Icon(painterResource(R.drawable.ic_sp_check), null); Spacer(Modifier.width(12.dp)); Text(stringResource(R.string.drawdown_done), style = Swiss.row)
                    } else IconButton(
                        onClick = { if (TimerState.next()) ask = "finish" },
                        shapes = IconButtonDefaults.shapes(RoundedCornerShape(Swiss.radius), RoundedCornerShape(8.dp)),
                        modifier = Modifier.size(Swiss.primaryHeight).border(2.dp, c.ink, RoundedCornerShape(Swiss.radius)),
                    ) { Icon(painterResource(R.drawable.ic_sp_next), stringResource(R.string.next_step), tint = c.ink) }
                }
            }
        }
    }

    ask?.let { intent ->
        AlertDialog(
            onDismissRequest = { ask = null }, // cancelling never resets
            title = { Text(stringResource(R.string.end_q)) },
            confirmButton = { TextButton(colors = inkText(), onClick = { ask = null; if (intent == "finish") TimerState.finish() else { TimerState.end(); onDone() } }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.end)) } },
            dismissButton = { TextButton(colors = inkText(), onClick = { ask = null }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.continue_brew)) } },
        )
    }
}

// Brew screen v2: the ring is about 0.55 of the window width (was 0.78), capped below the old 336.
private const val RING_FRACTION = 0.55f
private val RING_MAX = 260.dp

private enum class RowState { DONE, CURRENT, NEXT }

/** One step of the plan: start time, cumulative target and increment, instruction, accent change lines. */
@Composable
private fun StepRow(at: String, target: String?, increment: String?, texts: List<String>, changes: List<String>, details: String, state: RowState) {
    val c = LocalSwiss.current
    val ink = if (state == RowState.DONE) c.secondary else c.ink
    val bold = state == RowState.CURRENT
    val stateText = when (state) { RowState.CURRENT -> stringResource(R.string.step_current); RowState.DONE -> stringResource(R.string.step_completed); RowState.NEXT -> "" }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (stateText.isNotEmpty()) stateDescription = stateText }) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            // Room for the one red rule, drawn over the list by SessionScreen so it can glide between rows.
            Box(Modifier.width(4.dp).fillMaxHeight().background(c.bg))
            Text(at, Modifier.widthIn(min = 64.dp).padding(start = 12.dp, top = 12.dp, end = 12.dp), style = Swiss.meta, color = if (bold) c.ink else c.secondary, maxLines = 1, softWrap = false)
            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                target?.let { Text(it, style = if (bold) Swiss.nextTarget.copy(fontWeight = FontWeight.Bold) else Swiss.row.copy(fontWeight = FontWeight.SemiBold), color = ink) }
                increment?.let { Text(it, style = Swiss.meta, color = c.secondary) }
                texts.forEach { Text(it, style = if (bold) Swiss.body.copy(fontWeight = FontWeight.SemiBold) else Swiss.body, color = ink) }
                changes.forEach { Text(it, style = Swiss.meta.copy(fontWeight = FontWeight.Bold), color = if (state == RowState.DONE) c.secondary else c.accent) }
                if (details.isNotEmpty()) Text(details, style = Swiss.meta, color = c.secondary)
            }
            if (state == RowState.DONE) Icon(painterResource(R.drawable.ic_sp_check), null, Modifier.padding(top = 12.dp).size(20.dp), tint = c.secondary)
        }
        Hair()
    }
}

/** The red rule's top and height in the list: [to] (offset, size) eased from [from] by [t]; [to] alone if [from] is off screen; none if [to] is. */
internal fun stepMarker(from: Pair<Int, Int>?, to: Pair<Int, Int>?, t: Float): Pair<Float, Float>? {
    to ?: return null
    val (y0, h0) = from ?: to
    val k = t.coerceIn(0f, 1f)
    return (y0 + (to.first - y0) * k) to (h0 + (to.second - h0) * k)
}

/** Planned elapsed over the plan, one gap per step boundary; "NN %" and the time left under it. */
@Composable
private fun PlanBar(progress: Float, marks: List<Float>, left: String) {
    val c = LocalSwiss.current
    val p = progress.coerceIn(0f, 1f)
    val pct = (p * 100).toInt()
    val spoken = stringResource(R.string.plan_progress, pct, left)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clearAndSetSemantics { contentDescription = spoken; progressBarRangeInfo = ProgressBarRangeInfo(p, 0f..1f) }) {
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            drawRect(c.segTrack)
            drawRect(c.accent, size = Size(size.width * p, size.height))
            val gap = 2.dp.toPx()
            marks.forEach { m -> drawRect(c.bg, Offset(size.width * m - gap / 2, 0f), Size(gap, size.height)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$pct %", style = Swiss.meta, color = c.ink)
            Text("$left ${stringResource(R.string.time_left)}", style = Swiss.meta, color = c.secondary)
        }
    }
}

/** 360° dial: 60 cached ticks (no second 12 o'clock), red progress arc from the top, segment time in the centre. */
@Composable
private fun TimerDial(d: Dp, progress: Float, time: String, of: String, paused: Boolean) {
    val c = LocalSwiss.current
    Box(Modifier.size(d), contentAlignment = Alignment.Center) {
        Box(Modifier.size(d).clearAndSetSemantics {}.drawWithCache {
            val r = size.minDimension / 2f - 4.dp.toPx()
            val inner = r - 10.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)
            val major = Path(); val minor = Path()
            for (i in 0 until 60) {
                val a = Math.toRadians(i * 6.0)
                val len = (if (i % 5 == 0) 12 else 6).dp.toPx()
                val p = if (i % 5 == 0) major else minor
                p.moveTo(center.x + inner * sin(a).toFloat(), center.y - inner * cos(a).toFloat())
                p.lineTo(center.x + (inner - len) * sin(a).toFloat(), center.y - (inner - len) * cos(a).toFloat())
            }
            onDrawBehind {
                drawPath(major, c.ink, style = Stroke(2.dp.toPx()))
                drawPath(minor, c.ink, style = Stroke(1.dp.toPx()))
            }
        })
        Canvas(Modifier.size(d).clearAndSetSemantics {}) {
            val r = size.minDimension / 2f - 4.dp.toPx() - 3.dp.toPx()
            drawArc(c.accent, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(6.dp.toPx(), cap = StrokeCap.Butt))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // The clock fits the inner ring: tabular digits ≈ 0.62 em, colons ≈ 0.32 em, scaled with the user's font size.
            val em = time.sumOf { if (it == ':') 0.32 else 0.62 }.toFloat()
            val font = Swiss.clock.fontSize.value * LocalDensity.current.fontScale
            val k = minOf(1f, ((d.value - 52f) * 0.9f) / (em * font))
            Text(time, style = Swiss.clock.copy(fontSize = Swiss.clock.fontSize * k, lineHeight = Swiss.clock.lineHeight * k), color = if (paused) c.secondary else c.ink, maxLines = 1, softWrap = false)
            // The segment length scales with the clock (24 at 76), so large text never leaves the ring.
            Text(of, style = Swiss.nextTarget.copy(fontSize = 24.sp * k, lineHeight = 30.sp * k), color = c.secondary, maxLines = 1, softWrap = false)
        }
    }
}
