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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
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
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SessionScreen(state: AppState, onRepeat: (String) -> Unit, onDone: () -> Unit) {
    val s = TimerState.session ?: return
    val c = LocalSwiss.current
    val l = lang()
    val u = state.units
    val haptic = LocalHapticFeedback.current
    val method = state.catalog.method(s.recipe.method)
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
    var ask by remember { mutableStateOf<String?>(null) } // "end" or "finish"

    fun details(x: Step) = listOfNotNull(
        x.valve?.let { if (l == "pl") (if (it == "open") "Zawór otwarty" else "Zawór zamknięty") else (if (it == "open") "Valve open" else "Valve closed") },
        x.tempC?.let { fmtTemp(it, u) },
        x.durationSec?.let { if (l == "pl") "nalewaj $it s" else "pour for $it s" },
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
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedButton(colors = inkOutlined(), onClick = { val id = s.recipe.id; TimerState.end(); onRepeat(id) }, shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).heightIn(min = Swiss.primaryHeight), border = androidx.compose.foundation.BorderStroke(2.dp, c.ink)) {
                        Text(stringResource(R.string.repeat), style = Swiss.row, color = c.ink)
                    }
                    Button(onClick = { TimerState.end(); onDone() }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).heightIn(min = Swiss.primaryHeight)) {
                        Icon(painterResource(R.drawable.ic_sp_check), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.done), style = Swiss.row)
                    }
                }
            }
            is Frame.Running -> BoxWithConstraints(Modifier.weight(1f)) {
                val wide = maxWidth >= 640.dp && maxWidth > maxHeight
                val d = maxOf(160.dp, minOf(if (wide) maxWidth * 0.42f else maxWidth, 320.dp, maxHeight * (if (wide) 0.75f else 0.42f)))
                val title = stepTitle(s.recipe.steps, f.current, f.index).of(l)
                val head = @Composable {
                    Label("${stringResource(R.string.step)} ${f.index} / ${f.count}" + if (paused) " · ${stringResource(R.string.paused)}" else "",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = if (paused) c.accent else c.ink)
                    Text(title, style = Swiss.title, color = c.ink)
                }
                val dial = @Composable { TimerDial(d, f.progress.toFloat(), fmtClock(f.elapsed), "${stringResource(R.string.of)} ${fmtClock(f.duration)}", paused) }
                val info = @Composable {
                    Text("${stringResource(R.string.since_start)} ${fmtClock(plan)}", style = Swiss.caption, color = c.secondary)
                    val target = if (yieldBased) targetText(app.coffeecalc.domain.Target(s.recipe.water, true, null), l, u, true)
                        else stepTarget(s.recipe.steps, f.current)?.let { targetText(it, l, u) }
                    target?.let { Text(it, Modifier.padding(top = 4.dp), style = Swiss.action, color = c.ink) }
                    if (!yieldBased) stepTarget(s.recipe.steps, f.current)?.delta?.let { Text("+${fmtMass(it, u)}", style = Swiss.caption, color = c.secondary) }
                    if (f.current.isEmpty()) Text(stringResource(R.string.waiting), style = Swiss.body, color = c.ink)
                    f.current.forEach { x ->
                        Text(x.text.of(l), style = Swiss.body, color = c.ink)
                        details(x).takeIf { it.isNotEmpty() }?.let { Text(it, style = Swiss.caption, color = c.secondary) }
                    }
                    val terminal = f.nextAt >= s.end
                    val nt = stepTarget(s.recipe.steps, f.next)
                    if (f.next.isNotEmpty()) {
                        Rule(Modifier.padding(top = 12.dp, bottom = 4.dp))
                        Label(stringResource(if (terminal) R.string.at_the_end else R.string.then))
                        if (nt != null && !yieldBased) {
                            Text(targetText(nt, l, u), style = Swiss.action, color = c.ink)
                            Text(f.next.joinToString(" ") { it.text.of(l) }, style = Swiss.body, color = c.secondary)
                        } else Text(f.next.joinToString(" ") { it.text.of(l) }, style = Swiss.action, color = c.ink)
                    }
                }
                if (wide) Column {
                    head()
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        dial()
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { info() }
                    }
                } else Column(Modifier.verticalScroll(rememberScrollState())) {
                    head()
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { dial() }
                    info()
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
        if (f is Frame.Running) Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(colors = inkOutlined(), 
                onClick = { haptic.performHapticFeedback(HapticFeedbackType.ToggleOn); if (paused) TimerState.resume() else TimerState.pause() },
                shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).heightIn(min = Swiss.primaryHeight),
                border = androidx.compose.foundation.BorderStroke(2.dp, c.ink),
            ) {
                Icon(painterResource(if (paused) R.drawable.ic_sp_play else R.drawable.ic_sp_pause), null, tint = c.ink)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(if (paused) R.string.resume else R.string.pause), style = Swiss.row.copy(fontSize = Swiss.row.fontSize * 1.2f), color = c.ink)
            }
            IconButton(
                onClick = { if (TimerState.next()) ask = "finish" },
                shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(64.dp).border(2.dp, c.ink, CircleShape),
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
            // h:mm:ss and small dials get a smaller clock so digits never overflow the ring.
            val k = minOf(1f, d.value / 300f) * (if (time.length > 5) 0.72f else 1f)
            Text(time, style = Swiss.clock.copy(fontSize = Swiss.clock.fontSize * k, lineHeight = Swiss.clock.lineHeight * k), color = if (paused) c.secondary else c.ink, maxLines = 1)
            Text(of, style = Swiss.action, color = c.secondary)
        }
    }
}
