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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.drawWithCache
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

/** Full-screen brew session on black. Back hides it (the session goes on); X asks before ending. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SessionScreen(state: AppState, onRepeat: (String, BrewSnapshot?, WaterSnapshot?) -> Unit, onDone: () -> Unit) {
    val s = TimerState.session ?: return
    val c = LocalSwiss.current
    val l = lang()
    val u = state.units
    val fb = rememberFeedback()
    // A snapshot session keeps its historical method semantics, also when the method is gone from today's catalog.
    val method = s.brewSnapshot?.method?.let { m ->
        (state.catalog.brew.methods.firstOrNull { it.id == m.id } ?: app.coffeecalc.domain.Method(m.id, "", app.coffeecalc.domain.Txt(m.id, m.id), "", 0.0))
            .copy(absorption = m.absorption, yieldBased = m.yieldBased)
    } ?: state.catalog.method(s.recipe.method)
    val yieldBased = method.yieldBased
    BackHandler { TimerState.visible = false }

    // Text needs a few updates a second; the arc redraws only while this screen is visible.
    LaunchedEffect(s.status) { while (TimerState.session?.status == Status.RUNNING) { TimerState.tick(); delay(250) } ; TimerState.now = TimerState.clock() }
    val view = LocalView.current
    DisposableEffect(s.status) { view.keepScreenOn = s.status == Status.RUNNING; onDispose { view.keepScreenOn = false } }
    // Light system bar icons on the black brew screen; restored when it closes.
    DisposableEffect(Unit) {
        val bars = (view.context as? android.app.Activity)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false; bars?.isAppearanceLightNavigationBars = false
        onDispose { before?.let { bars.isAppearanceLightStatusBars = it; bars.isAppearanceLightNavigationBars = it } }
    }

    val now = TimerState.now
    val plan = s.planMs(now)
    val f = frame(s.recipe, plan)
    val paused = s.status == Status.PAUSED
    // shortcut: pre-journal sessions have no wall-clock start; estimate only for those legacy records.
    val legacyStart = rememberSaveable(s.id) { System.currentTimeMillis() - s.activeMs(TimerState.clock()) }
    var ask by remember { mutableStateOf<String?>(null) } // "end" or "finish"

    fun details(x: Step, duration: Boolean = true, shown: List<Change> = emptyList()) = listOfNotNull(
        x.valve?.takeIf { shown.none { it is Change.Valve } }?.let { if (l == "pl") (if (it == "open") "Zawór otwarty" else "Zawór zamknięty") else (if (it == "open") "Valve open" else "Valve closed") },
        x.tempC?.takeIf { shown.none { it is Change.Temp } }?.let { fmtTemp(it, u) },
        x.durationSec?.takeIf { duration }?.let { if (l == "pl") "nalewaj $it s" else "pour for $it s" },
    ).joinToString(" · ")

    Column(Modifier.fillMaxSize().background(c.bg).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = edge())) {
        Row(Modifier.fillMaxWidth().height(Swiss.bar), verticalAlignment = Alignment.CenterVertically) {
            Text("${method.name.of(l)} · ${s.recipe.name.of(l)}", Modifier.weight(1f), style = Swiss.row, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = { if (s.status == Status.DONE) { TimerState.end(); onDone() } else ask = "end" }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.padding(end = 0.dp)) {
                Icon(painterResource(R.drawable.ic_sp_close), stringResource(R.string.close), tint = c.ink)
            }
        }
        when (f) {
            is Frame.Done -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label(stringResource(R.string.brew_done), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = c.accent)
                    f.terminal.forEach { x ->
                        val t = stepTarget(s.recipe.steps, listOf(x))
                        Text(t?.let { targetText(it, l, u, yieldBased) } ?: x.text.of(l), style = Swiss.action, color = c.ink)
                        if (t != null) Text(x.text.of(l), style = Swiss.body, color = c.secondary)
                        details(x).takeIf { it.isNotEmpty() }?.let { Text(it, style = Swiss.caption, color = c.secondary) }
                    }
                    s.recipe.bypass?.let { Text("Bypass · ${fmtMass(it, u)}", style = Swiss.action, color = c.ink) }
                    Rule(Modifier.padding(top = 12.dp))
                    Label(stringResource(R.string.total_time), color = c.secondary)
                    Text(fmtClock(s.activeMs(now)), style = Swiss.clock, color = c.ink)
                    if (state.journalEnabled) {
                        val entryId = "journal-${s.id}"
                        val entry = state.journal.firstOrNull { it.id == entryId } ?: s.journalSnapshot(
                            brewCup(s.recipe, Mode.DOSE, s.recipe.dose, s.recipe.ratio, method.absorption).beverage, legacyStart)
                        JournalForm(state, entry, sessionEnd = true) { TimerState.end(); onDone() }
                        // Brew Passport of this brew: the saved entry when there is one, else the session's own record.
                        var sharing by remember { mutableStateOf(false) }
                        OutlinedButton(colors = inkOutlined(), onClick = { sharing = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.share_brew)) }
                        if (sharing) ShareSheet(state, entryShareSource(state, entry)) { sharing = false }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedButton(colors = inkOutlined(), onClick = { val id = s.recipe.id; val snap = s.brewSnapshot; val water = s.brewWater; TimerState.end(); onRepeat(id, snap, water) }, shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).heightIn(min = Swiss.primaryHeight), border = androidx.compose.foundation.BorderStroke(2.dp, c.ink)) {
                        Text(stringResource(R.string.repeat), style = Swiss.row, color = c.ink)
                    }
                    if (!state.journalEnabled) Button(onClick = { TimerState.end(); onDone() }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).heightIn(min = Swiss.primaryHeight)) {
                        Icon(painterResource(R.drawable.ic_sp_check), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.done), style = Swiss.row)
                    }
                }
            }
            is Frame.Running -> BoxWithConstraints(Modifier.weight(1f)) {
                val wide = maxWidth >= 640.dp && maxWidth > maxHeight
                // Portrait: 78 % of the full window width, at most 336, the content width and the height left after
                // the step head and the instruction blocks (measured; the bar and buttons are outside this box).
                var headPx by remember { mutableIntStateOf(0) }
                var infoPx by remember { mutableIntStateOf(0) }
                // The dial keeps its size across steps: it is sized for the tallest instruction block seen at this width.
                var infoMax by remember(maxWidth) { mutableIntStateOf(0) }
                val density = LocalDensity.current
                val left = with(density) { maxHeight - headPx.toDp() - maxOf(infoPx, infoMax).toDp() - 16.dp }
                // Floor: 160, grown with the font scale so the clock never ends up smaller than the text around it (200 % scrolls instead).
                val floor = minOf(160.dp * density.fontScale, maxWidth)
                val d = maxOf(floor, if (wide) minOf(maxWidth * 0.42f, Swiss.timerMax, with(density) { maxHeight - headPx.toDp() - 8.dp })
                    else minOf(with(density) { LocalWindowInfo.current.containerSize.width.toDp() } * Swiss.timerFraction, Swiss.timerMax, maxWidth, left))
                val title = stepTitle(s.recipe.steps, f.current, f.index).of(l)
                val stepT = if (yieldBased) null else stepTarget(s.recipe.steps, f.current)
                val target = if (yieldBased) targetText(app.coffeecalc.domain.Target(s.recipe.water, true, null), l, u, true) else stepT?.let { targetText(it, l, u) }
                // A pour (or an espresso shot) counts up to its target; every other segment counts down the time left.
                val clock = segmentClock(f.elapsed, f.duration, target != null)
                // Temperature and valve changes get their own line; the quiet details keep only what did not change.
                val changes = stepChanges(s.recipe.steps, s.recipe.tempC, f.current)
                val head = @Composable {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val stepLabel = "${stringResource(R.string.step)} ${f.index} / ${f.count}" + if (paused) " · ${stringResource(R.string.paused)}" else ""
                        // The live region also reads this step's temperature and valve changes.
                        val spoken = stepLabel + changes.joinToString("") { ". " + changeText(it, l, u) }
                        Label(stepLabel, Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = spoken }, color = if (paused) c.accent else c.ink)
                        Text("${stringResource(R.string.total)} ${fmtClock(s.activeMs(now))}", style = Swiss.meta, color = c.secondary)
                    }
                    Text(title, style = Swiss.title, color = c.ink)
                }
                val dial = @Composable { TimerDial(d, f.progress.toFloat(), fmtClock(clock.ms), if (clock.left) stringResource(R.string.time_left) else "${stringResource(R.string.of)} ${fmtClock(f.duration)}", paused) }
                val info = @Composable {
                    target?.let { Text(it, style = Swiss.activeTarget, color = c.ink) }
                    incrementText(stepT?.delta, l, u)?.let { Text(it, style = Swiss.nextTarget, color = c.ink) }
                    changes.forEach { Text(changeText(it, l, u), style = Swiss.nextTarget.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = c.accent) }
                    // One instruction per current step (recognised templates only), then one quiet line with the increment and details.
                    val copies = f.current.map { x -> x to stepCopy(x, l, title, stepT != null) }
                    copies.forEach { (_, cp) -> cp.text?.let { Text(it, Modifier.padding(top = 4.dp), style = Swiss.instruction, color = c.ink) } }
                    if (f.current.isEmpty()) Text(stringResource(R.string.waiting), Modifier.padding(top = 4.dp), style = Swiss.instruction, color = c.ink)
                    val meta = copies.map { (x, cp) -> details(x, cp.duration, changes) }.filter { it.isNotEmpty() }
                    if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = Swiss.meta, color = c.secondary)
                    val terminal = f.nextAt >= s.end
                    val nt = stepTarget(s.recipe.steps, f.next)
                    if (f.next.isNotEmpty()) {
                        val nextCh = stepChanges(s.recipe.steps, s.recipe.tempC, f.next).map { changeText(it, l, u) }
                        // The last 5 s before the next step: the next action turns full ink (colour only, nothing moves).
                        val nextColor = if (!paused && f.duration - f.elapsed <= 5000) c.ink else c.segInactive
                        Rule(Modifier.padding(top = 16.dp, bottom = 12.dp))
                        Label("${stringResource(if (terminal) R.string.at_the_end else R.string.then)} · ${stringResource(R.string.in_time)} ${fmtClock(segmentClock(f.elapsed, f.duration, false).ms)}", Modifier.padding(bottom = 4.dp))
                        if (nt != null && !yieldBased) {
                            Text(targetText(nt, l, u), style = Swiss.nextTarget, color = nextColor)
                            (nextCh + nextNote(f.next, l, true)).filter { it.isNotEmpty() }.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" · "), style = Swiss.meta, color = c.secondary) }
                        } else {
                            Text(f.next.joinToString(" ") { it.text.of(l) }, style = Swiss.nextTarget, color = nextColor)
                            nextCh.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" · "), style = Swiss.meta, color = c.secondary) }
                        }
                    }
                    extraText(s.recipe.ice, s.recipe.bypass, l, u)?.let { Text(it, Modifier.padding(top = 12.dp), style = Swiss.meta, color = c.secondary) }
                }
                if (wide) Column {
                    Column(Modifier.onSizeChanged { headPx = it.height }) { head() }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        dial()
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { info() }
                    }
                } else Column(Modifier.verticalScroll(rememberScrollState())) {
                    Column(Modifier.onSizeChanged { headPx = it.height }) { head() }
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { dial() }
                    Column(Modifier.onSizeChanged { infoPx = it.height; if (it.height > infoMax) infoMax = it.height }) { info() }
                }
            }
        }
        if (f is Frame.Running) Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(colors = inkOutlined(),
                onClick = { if (paused) { if (TimerState.resume()) fb(FeedbackEvent.RESUME) } else if (TimerState.pause()) fb(FeedbackEvent.PAUSE) },
                shapes = ButtonDefaults.shapes(RoundedCornerShape(Swiss.radius), RoundedCornerShape(8.dp)), modifier = Modifier.weight(1f).heightIn(min = Swiss.primaryHeight),
                border = androidx.compose.foundation.BorderStroke(2.dp, c.ink),
            ) {
                Icon(painterResource(if (paused) R.drawable.ic_sp_play else R.drawable.ic_sp_pause), null, tint = c.ink)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(if (paused) R.string.resume else R.string.pause), style = Swiss.row.copy(fontSize = Swiss.row.fontSize * 1.2f), color = c.ink)
            }
            IconButton(
                onClick = { if (TimerState.next()) ask = "finish" },
                shapes = IconButtonDefaults.shapes(RoundedCornerShape(Swiss.radius), RoundedCornerShape(8.dp)),
                modifier = Modifier.size(Swiss.primaryHeight).border(2.dp, c.ink, RoundedCornerShape(Swiss.radius)),
            ) { Icon(painterResource(R.drawable.ic_sp_next), stringResource(R.string.next_step), tint = c.ink) }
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
