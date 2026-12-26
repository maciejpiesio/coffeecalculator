package app.coffeecalc.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import app.coffeecalc.domain.dialEvent
import app.coffeecalc.domain.dialIndex
import app.coffeecalc.feedback.rememberFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.coffeecalc.R
import app.coffeecalc.domain.Drag
import app.coffeecalc.domain.SWEEP
import app.coffeecalc.domain.angleFor
import app.coffeecalc.domain.dialRange
import app.coffeecalc.domain.num
import app.coffeecalc.domain.parseDecimal
import app.coffeecalc.domain.pointerAngle
import app.coffeecalc.domain.quantize
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin

/**
 * Dose dial: a closed face of 60 ticks (every 6°, 0° at the top; the bottom 90° outside the 270° range dimmed)
 * and a marker at the exact angle. Gesture only on the ring (48 dp band, touch slop respected), a typed value,
 * − and +, and slider semantics. value/base/step are in display units (g or oz).
 * [maxDiameter] is the height the screen can spare so the summary stays above the start button.
 */
@Composable
fun DialControl(
    value: Double, base: Double, step: Double, unit: String, label: String, enabled: Boolean,
    minus: String, plus: String, edit: String, onValue: (Double) -> Unit, onInvalid: (Boolean) -> Unit,
    maxDiameter: Dp = 300.dp, valuePrefix: String = "",
) {
    val c = LocalSwiss.current
    val fb = rememberFeedback()
    val decimals = maxOf(0, Math.round(-log10(step)).toInt())
    var frozen by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val range = frozen ?: dialRange(base, value)
    val current by rememberUpdatedState(value)
    val currentBase by rememberUpdatedState(base)
    // Drag, +/- and the TalkBack slider share this path; typing stays quiet (half-typed numbers are not positions).
    // The event comes from the quantised value's index, never from pixels or the angle; Feedback rate-limits it.
    fun emit(v: Double) {
        if (v == current) return // no events without a change
        val e = dialEvent(dialIndex(current, step), dialIndex(v, step), dialIndex(currentBase, step))
        onValue(v)
        e?.let(fb)
    }
    val emitNow by rememberUpdatedState(::emit)
    val shown = num(value, decimals)
    val unitStyle = Swiss.dialValue.copy(fontSize = Swiss.dialValue.fontSize * 0.5f, lineHeight = Swiss.dialValue.lineHeight * 0.6f, letterSpacing = Swiss.action.letterSpacing)

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = false) {
            contentDescription = label
            stateDescription = "$valuePrefix$shown $unit"
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.second.toFloat())
            if (enabled) setProgress { t -> emit(quantize(t.toDouble(), 0.0, step).coerceAtLeast(step)); true }
        },
        contentAlignment = Alignment.Center,
    ) {
        val conf = LocalConfiguration.current
        // Diameter: min(content width, 300, height budget), never below 224 because of height: a short screen scrolls the
        // summary instead of losing the dial. Only a narrow width (or very large text) gives the linear editor.
        val d = minOf(maxWidth, 300.dp, maxOf(224.dp, maxDiameter))
        val ring = d >= 224.dp && conf.fontScale <= 1.3f && base > 0
        if (ring) {
            val band = with(LocalDensity.current) { 24.dp.toPx() }
            Canvas(
                Modifier.size(d).clearAndSetSemantics {}.pointerInput(enabled, range.first, range.second) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val r = size.width / 2f - 2.dp.toPx() - 9.dp.toPx()
                        val o = Offset(size.width / 2f, size.height / 2f)
                        fun angle(p: Offset) = pointerAngle((p.x - o.x).toDouble(), (p.y - o.y).toDouble())
                        // Only a gesture that starts on the ring is taken; the centre and the page keep scrolling.
                        if (abs(hypot(down.position.x - o.x, down.position.y - o.y) - r) > band) return@awaitEachGesture
                        val start = awaitTouchSlopOrCancellation(down.id) { ch, _ -> ch.consume() } ?: return@awaitEachGesture
                        val fr = dialRange(base, current)
                        frozen = fr
                        val g = Drag(current, fr.first, fr.second, step, angle(down.position))
                        emitNow(g.move(angle(start.position)))
                        drag(start.id) { ch -> emitNow(g.move(angle(ch.position))); ch.consume() }
                        frozen = null
                    }
                },
            ) {
                val radius = size.width / 2f - 2.dp.toPx()
                fun tick(deg: Double, len: Float, w: Float, color: androidx.compose.ui.graphics.Color) {
                    val a = Math.toRadians(deg)
                    val s = sin(a).toFloat(); val k = -cos(a).toFloat()
                    drawLine(color, Offset(center.x + radius * s, center.y + radius * k), Offset(center.x + (radius - len) * s, center.y + (radius - len) * k), w)
                }
                for (i in 0 until 60) {
                    val deg = 6.0 * i
                    val dim = deg > SWEEP / 2 && deg < 360 - SWEEP / 2
                    val alpha = (if (enabled) 1f else 0.45f) * (if (dim) 0.35f else 1f)
                    tick(deg, (if (i % 5 == 0) 12 else 6).dp.toPx(), (if (i % 5 == 0) 2 else 1).dp.toPx(), c.ink.copy(alpha = alpha))
                }
                tick(angleFor(value, range.first, range.second), 18.dp.toPx(), 4.dp.toPx(), c.accent)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            var editing by remember { mutableStateOf(false) }
            if (editing) {
                var text by remember { mutableStateOf(shown) }
                var hadFocus by remember { mutableStateOf(false) }
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(valuePrefix, style = Swiss.dialValue, color = c.ink)
                    BasicTextField(
                        text, { t ->
                            text = t
                            val v = parseDecimal(t)
                            val ok = v != null && v.isFinite() && v > 0
                            onInvalid(!ok)
                            if (ok) onValue(quantize(v!!, 0.0, step))
                        },
                        Modifier.width(150.dp).focusRequester(focus).onFocusChanged {
                    // The first callback reports the initial, unfocused state; close only after real focus was lost.
                    if (it.isFocused) hadFocus = true else if (hadFocus && editing) { editing = false; onInvalid(false) }
                },
                        textStyle = Swiss.dialValue.copy(color = c.ink, textAlign = TextAlign.End), singleLine = true, cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { editing = false; onInvalid(false) }),
                    )
                    Text(unit, Modifier.padding(start = 6.dp, bottom = 10.dp), style = unitStyle, color = c.ink)
                }
            } else {
                TextButton(colors = inkText(), onClick = { editing = true }, enabled = enabled, shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.semantics { contentDescription = "$edit: $label $valuePrefix$shown $unit" }) {
                    Text(valuePrefix + shown, style = Swiss.dialValue, color = c.ink)
                    Text(unit, Modifier.padding(start = 6.dp), style = unitStyle, color = c.ink)
                }
            }
            Text(label, style = Swiss.body, color = c.secondary)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                for ((dir, icon, desc) in listOf(Triple(-1, R.drawable.ic_sp_minus, minus), Triple(1, R.drawable.ic_sp_plus, plus))) {
                    IconButton(
                        onClick = { emit(quantize(value, dir * step, step).coerceAtLeast(step)) }, enabled = enabled, shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(Swiss.hit).border(2.dp, c.ink.copy(alpha = if (enabled) 1f else 0.45f), CircleShape),
                    ) { Icon(painterResource(icon), "$desc $label") }
                }
            }
        }
    }
}
