@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.coffeecalc.R
import app.coffeecalc.domain.num

/** App-wide navigation actions that do not belong to one screen (search from any tab). */
val LocalOpenSearch = staticCompositionLocalOf<() -> Unit> { {} }

/** Dial mark: ring with a red third and a centre knob, drawn as vectors (docs/brand/mark.svg geometry). */
@Composable
fun Mark(size: Dp = 28.dp) {
    val c = LocalSwiss.current
    Canvas(Modifier.size(size)) {
        val k = this.size.minDimension / 56f
        val r = 24f * k
        val box = Size(2 * r, 2 * r)
        val tl = Offset(center.x - r, center.y - r)
        drawArc(c.ink, -90f + 120f, 240f, false, tl, box, style = Stroke(8f * k))
        drawArc(c.accent, -90f, 120f, false, tl, box, style = Stroke(8f * k))
        drawCircle(c.ink, 4f * k, center)
    }
}

/** 56 dp bar under the status bar: mark + "Dial" on the left, search on the right. */
@Composable
fun SwissBar(onSearch: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(Swiss.bar).padding(start = edge(), end = edge() - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mark()
        Spacer(Modifier.width(8.dp))
        Text("Dial", style = Swiss.wordmark, color = LocalSwiss.current.ink)
        Spacer(Modifier.weight(1f))
        if (onSearch != null) IconButton(onClick = onSearch, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_sp_search), stringResource(R.string.search))
        }
    }
}

/** Screen title 40/44: 12 below the bar, then 16 and a 2 dp rule. Scrolls away with the content. */
@Composable
fun ScreenTitle(text: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(top = 12.dp, bottom = 16.dp).semantics { heading() }, style = Swiss.title, color = LocalSwiss.current.ink)
        Rule()
    }
}

/** Tab screen: the Swiss bar, then the content (which starts with [ScreenTitle]). */
@Composable
fun TabScaffold(content: @Composable (Modifier) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SwissBar(LocalOpenSearch.current)
        content(Modifier.weight(1f).padding(horizontal = edge()))
    }
}

/** Text and outlined buttons use ink: red text on black would fall below 4.5:1. Filled buttons stay dark red. */
@Composable fun inkText() = ButtonDefaults.textButtonColors(contentColor = LocalSwiss.current.ink)
@Composable fun inkOutlined() = ButtonDefaults.outlinedButtonColors(contentColor = LocalSwiss.current.ink)

@Composable fun Rule(modifier: Modifier = Modifier) = HorizontalDivider(modifier, thickness = Swiss.rule, color = LocalSwiss.current.ink)
@Composable fun Hair(modifier: Modifier = Modifier) = HorizontalDivider(modifier, thickness = Swiss.hairline, color = LocalSwiss.current.divider)

/** Language for recipe data, following the app locale. */
@Composable
fun lang(): String = if (LocalConfiguration.current.locales[0].language == "pl") "pl" else "en"

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = LocalSwiss.current.ink, style: TextStyle = Swiss.label) =
    Text(text.uppercase(), modifier.semantics { heading() }, style = style, color = color)

/** Swiss section: heavy rule on top, label, content. 24 dp between sections. The first section under [ScreenTitle] passes rule = false: the title already draws one. */
@Composable
fun Section(title: String? = null, rule: Boolean = true, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        if (rule) Rule()
        if (title != null) Label(title, Modifier.padding(top = 12.dp, bottom = 12.dp))
        content()
    }
}

/**
 * Name on the left, value on the right, hairline below. A long value wraps beside the name, which keeps
 * its words whole (A1); from 130 % text the value goes under the name.
 */
@Composable
fun Kv(name: String, value: String, modifier: Modifier = Modifier, valueStyle: TextStyle = Swiss.row, note: String? = null, footnote: String? = null) {
    val c = LocalSwiss.current
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val values = @Composable { align: TextAlign ->
        Text(value, style = valueStyle, color = valueStyle.color.takeOrElse { c.ink }, textAlign = align)
        if (note != null) Text(note, style = Swiss.caption, color = c.secondary, textAlign = align)
    }
    Column(modifier.fillMaxWidth()) {
        if (stacked) Column(Modifier.fillMaxWidth().heightIn(min = Swiss.hit).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = Swiss.row, color = c.ink)
            values(TextAlign.Start)
        } else Layout({
            Text(name, style = Swiss.row, color = c.ink)
            Column(horizontalAlignment = Alignment.End) { values(TextAlign.End) }
        }, Modifier.fillMaxWidth().heightIn(min = Swiss.hit).padding(vertical = 8.dp)) { (key, v), k ->
            // The value wraps in at most 60 % and never takes the width of the name's longest word.
            val gap = 16.dp.roundToPx()
            val value = v.measure(k.copy(minWidth = 0, minHeight = 0, maxWidth = (k.maxWidth - gap - key.minIntrinsicWidth(k.maxHeight)).coerceIn(0, k.maxWidth * 3 / 5)))
            val name = key.measure(k.copy(minWidth = 0, minHeight = 0, maxWidth = (k.maxWidth - gap - value.width).coerceAtLeast(0)))
            val h = maxOf(name.height, value.height, k.minHeight)
            layout(k.maxWidth, h) { name.place(0, (h - name.height) / 2); value.place(k.maxWidth - value.width, (h - value.height) / 2) }
        }
        if (footnote != null) Text(footnote, Modifier.fillMaxWidth().padding(bottom = 8.dp), style = Swiss.caption, color = c.secondary)
        Hair()
    }
}

/** Window width in dp (the app is full-width; containers are at most this wide). */
@Composable
private fun windowWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/**
 * Options per row for a choice row: all in one row while every word of every label fits its share
 * (labels may wrap to 2 lines, a word never breaks), otherwise one per row (A7).
 * [pad]: an option's own horizontal padding; [between]: the gap between options; [inset]: the row's own horizontal padding.
 */
@Composable
private fun perRow(labels: List<String>, style: TextStyle, pad: Dp, between: Dp, inset: Dp = 0.dp): Int {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val n = labels.size.coerceAtLeast(1)
    val share = (windowWidth() - edge() * 2 - inset - between * (n - 1)) / n - pad
    val widest = remember(labels, style, density) { labels.flatMap { it.split(' ') }.maxOfOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width } ?: 0 }
    return if (with(density) { widest.toDp() } <= share) labels.size.coerceAtLeast(1) else 1
}

@Composable
fun Badge(text: String) = Text(
    text.uppercase(),
    Modifier.border(1.dp, LocalSwiss.current.accent).padding(horizontal = 6.dp, vertical = 2.dp),
    style = Swiss.label.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)), color = LocalSwiss.current.accent, maxLines = 1,
)

/** Expressive connected button group for single choice. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val style = MaterialTheme.typography.labelLarge
    val gap = ButtonGroupDefaults.ConnectedSpaceBetween
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
        maxItemsInEachRow = perRow(options.map { it.second }, style, 16.dp, gap)) {
        options.forEach { (value, label) ->
            ToggleButton(checked = value == selected, onCheckedChange = { onSelect(value) }, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = Swiss.hit),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                Text(label, style = style, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

/**
 * Neutral mode switch: one track (min 48 dp, 4 dp inset), the selection lighter than the track, text 700.
 * Every option is a selectable target with a visible focus ring; red stays for the index, the main action and warnings.
 */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = LocalSwiss.current
    FlowRow(
        modifier.fillMaxWidth().heightIn(min = Swiss.hit).background(c.segTrack, RoundedCornerShape(Swiss.radius)).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.5f) 1 else perRow(options.map { it.second }, Swiss.row, 16.dp, 4.dp, 8.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val source = remember { MutableInteractionSource() }
            val focused by source.collectIsFocusedAsState()
            val shape = RoundedCornerShape(8.dp)
            Box(
                Modifier.weight(1f).heightIn(min = Swiss.hit - 8.dp).clip(shape)
                    .background(if (on) c.segSelection else androidx.compose.ui.graphics.Color.Transparent, shape)
                    .then(if (focused) Modifier.border(2.dp, c.focus, shape) else Modifier)
                    .selectable(on, source, ripple(), enabled, Role.Tab) { onSelect(value) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Swiss.row, color = (if (on) c.segActive else c.segInactive).copy(alpha = if (enabled) 1f else 0.45f), maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Calculator summary row: min 42 dp, regular 16 key on the left, bold 18 tabular value (with an optional prefix) on the right. */
@Composable
fun SumRow(name: String, value: String, prefix: String = "", note: String? = null) {
    val c = LocalSwiss.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = Swiss.summaryRow).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = Swiss.summaryKey, color = c.ink)
            Column(Modifier.padding(start = 16.dp), horizontalAlignment = Alignment.End) {
                Text(prefix + value, style = Swiss.summaryValue, color = c.ink)
                if (note != null) Text(note, style = Swiss.caption, color = c.secondary)
            }
        }
        Hair()
    }
}

/** Decimal field that keeps the user's text while typing and reports parsed values. */
@Composable
fun NumberField(label: String, value: Double, onValue: (Double) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var text by remember { mutableStateOf(if (value.isFinite()) num(value, 1) else "") }
    LaunchedEffect(value) { if (value.isFinite() && text.replace(',', '.').toDoubleOrNull() != value) text = num(value, 1) }
    OutlinedTextField(
        value = text,
        enabled = enabled,
        onValueChange = { t -> text = t; onValue(t.replace(',', '.').toDoubleOrNull() ?: Double.NaN) },
        label = { Text(label) },
        singleLine = true,
        textStyle = Swiss.row,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Read-only dropdown (exposed menu) for one choice from a list; [detail] adds a second line under each option and under the field. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Dropdown(
    label: String?, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit,
    detail: ((T) -> String)? = null, leading: (@Composable (T) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val c = LocalSwiss.current
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = name(selected), onValueChange = {}, readOnly = true, singleLine = true,
            label = if (label != null) { { Text(label) } } else null, textStyle = Swiss.row,
            leadingIcon = if (leading != null) { { leading(selected) } } else null,
            supportingText = if (detail != null) { { Text(detail(selected)) } } else null,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = c.bg,
            shadowElevation = 0.dp, tonalElevation = 0.dp, border = BorderStroke(1.dp, c.ink)) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(name(o), style = Swiss.row, color = c.ink)
                            if (detail != null) Text(detail(o), style = Swiss.caption, color = c.secondary)
                        }
                    },
                    leadingIcon = if (leading != null) { { leading(o) } } else null,
                    trailingIcon = if (o == selected) { { Icon(painterResource(R.drawable.ic_sp_check), null, tint = c.accent) } } else null,
                    onClick = { onSelect(o); open = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}
