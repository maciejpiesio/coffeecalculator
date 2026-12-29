@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Money: 2 decimals, a decimal comma in Polish. */
internal fun money(x: Double, l: String): String {
    val t = Math.round(x * 100)
    return "${if (t < 0) "-" else ""}${kotlin.math.abs(t) / 100}${if (l == "pl") "," else "."}${"%02d".format(kotlin.math.abs(t) % 100)}"
}

internal fun percent(share: Double) = "${Math.round(share * 100)} %"

@Composable
private fun methodName(state: AppState, id: String, l: String) = state.catalog.brew.methods.firstOrNull { it.id == id }?.name?.of(l) ?: id

@Composable
private fun brews(n: Int, l: String) = "$n ${brewsWord(n, l)}"

@Composable
private fun ratedText(avg: Double, n: Int, l: String) = stringResource(R.string.stats_rated_value, decimal1(avg, l), n)

/**
 * STATS-001…006: statistics in the Journal tab (hidden with the journal module). Everything is recomputed from the stored data on open;
 * nothing here is stored except the chosen period (pref stats.period).
 */
@Composable
fun StatsScreen(state: AppState, list: LazyListState, onBack: () -> Unit) {
    val c = LocalSwiss.current
    val l = lang()
    var tz by remember { mutableStateOf(ZoneId.systemDefault().id) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val today = localDate(now, tz)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            tz = ZoneId.systemDefault().id
            now = System.currentTimeMillis()
            while (true) {
                delay(30_000)
                val zone = ZoneId.systemDefault().id
                val at = System.currentTimeMillis()
                if (zone != tz || localDate(at, zone) != localDate(now, tz)) { tz = zone; now = at }
            }
        }
    }
    val entries = state.journal.toList()
    val beans = state.beans.toList()
    val grinders = state.catalog.grind.grinders
    val kind = state.statsPeriod
    var fromText by rememberSaveable { mutableStateOf(state.statsCustom?.from.orEmpty()) }
    var toText by rememberSaveable { mutableStateOf(state.statsCustom?.to.orEmpty()) }
    val customTry = if (kind == "custom") period("custom", now, tz, StatsRange(fromText.trim(), toText.trim())) else null
    // An invalid custom range keeps the last valid one and shows the error inline.
    LaunchedEffect(customTry?.range) { customTry?.range?.let { if (it != state.statsCustom) state.updateStatsCustom(it) } }
    val range = if (kind == "custom") customTry?.range ?: state.statsCustom ?: period("30d", now, tz).range!! else period(kind, now, tz).range!!
    val ov = remember(entries, beans, range, today, tz, now) { overview(entries, beans, range, tz) }
    val tr = remember(entries, beans, range, today, tz, now) { trends(entries, range, tz, now, grinders, beans) }
    val ins = remember(entries, beans, range, today, tz, now) { insights(entries, beans, range, tz, grinders) }
    val year = remember(entries, beans, today, tz, now) { listOf(today.year, today.year - 1).map { yearSummary(entries, beans, it, tz, now) }.firstOrNull { it.available } }

    SubScreen(stringResource(R.string.stats), onBack, list) {
        year?.let { y -> item { YearSection(state, y, l) } }
        item {
            Section(stringResource(R.string.stats_period), rule = year != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((k, label) in listOf("7d" to R.string.stats_p_7d, "30d" to R.string.stats_p_30d, "90d" to R.string.stats_p_90d,
                        "year" to R.string.stats_p_year, "all" to R.string.stats_p_all, "custom" to R.string.stats_p_custom)) {
                        ToggleButton(checked = kind == k, onCheckedChange = { state.updateStatsPeriod(k) }, modifier = Modifier.heightIn(min = Swiss.hit)) {
                            Text(stringResource(label), maxLines = 1)
                        }
                    }
                }
                if (kind == "custom") {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DateField(fromText, { fromText = it }, stringResource(R.string.stats_from), customTry?.error != null, Modifier.weight(1f))
                        DateField(toText, { toText = it }, stringResource(R.string.stats_to), customTry?.error != null, Modifier.weight(1f))
                    }
                    customTry?.error?.let { e ->
                        if (fromText.isNotBlank() || toText.isNotBlank())
                            Text(stringResource(if (e == "order") R.string.stats_err_order else R.string.stats_err_date), style = Swiss.body, color = c.accent)
                    }
                    Text("${range.from} – ${range.to}", style = Swiss.caption, color = c.secondary)
                }
            }
        }
        item { OverviewSection(state, ov, l) }
        if (ov.brews > 0) {
            item { TrendsSection(state, tr, entries, grinders, l) }
            item { InsightsSection(state, ins, l) }
        }
    }
}

/** Picker millis (UTC midnight) for a typed YYYY-MM-DD, null when it does not parse. */
internal fun pickerMillis(text: String): Long? = runCatching { LocalDate.parse(text.trim()).toEpochDay() * 86_400_000L }.getOrNull()

/** The YYYY-MM-DD the date picker's UTC millis stand for. */
internal fun pickerDate(ms: Long): String = LocalDate.ofEpochDay(Math.floorDiv(ms, 86_400_000L)).toString()

/** A YYYY-MM-DD field: a text keyboard (numeric ones may lack "-") plus the platform date picker behind the trailing button. */
@Composable
private fun DateField(text: String, onText: (String) -> Unit, label: String, isError: Boolean, modifier: Modifier) {
    var picking by remember { mutableStateOf(false) }
    OutlinedTextField(text, onText, modifier, label = { Text(label) }, singleLine = true, isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        trailingIcon = {
            IconButton(onClick = { picking = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(R.drawable.ic_sp_down), label)
            }
        })
    if (picking) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = pickerMillis(text))
        DatePickerDialog(onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                    picker.selectedDateMillis?.let { onText(pickerDate(it)) }
                    picking = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { picking = false }) { Text(stringResource(R.string.close)) }
            }) { DatePicker(picker) }
    }
}

@Composable
private fun OverviewSection(state: AppState, ov: Overview, l: String) {
    val c = LocalSwiss.current
    Section(stringResource(R.string.stats_overview)) {
        Text("${ov.brews}", style = Swiss.dose, color = c.ink)
        Text(stringResource(R.string.stats_brews), style = Swiss.caption, color = c.secondary)
        if (ov.brews == 0) { Text(stringResource(R.string.stats_no_brews), Modifier.padding(top = 12.dp), style = Swiss.body, color = c.ink); return@Section }
        Spacer(Modifier.height(12.dp))
        Hair()
        Kv(stringResource(R.string.stats_rating), ov.avgRating?.let { ratedText(it, ov.rated, l) } ?: "—")
        Kv(stringResource(R.string.stats_coffee), stockMass(ov.coffeeGrams, state.units))
        for (s in ov.spend) WideKv(stringResource(R.string.stats_spend),
            stringResource(R.string.stats_spend_value, money(s.amount, l), s.currency.orEmpty()).trim(),
            note = stringResource(R.string.stats_per_brew, money(s.perBrew, l), s.currency.orEmpty()).trim() + " · " + brews(s.brews, l))
        if (ov.unpriced > 0) Text(stringResource(R.string.stats_priced, ov.brews - ov.unpriced, ov.brews), Modifier.padding(vertical = 8.dp), style = Swiss.caption, color = c.secondary)
        if (ov.methods.isNotEmpty()) WideKv(stringResource(R.string.stats_c_methods), ov.methods.map { "${methodName(state, it.method, l)} ${percent(it.share)}" }.joinToString(", "))
        ov.grinder?.let { Kv(stringResource(R.string.stats_grinder), "${(it.name ?: it.grinderId ?: it.key).showName()} · ${brews(it.brews, l)}") }
        ov.bean?.let { Kv(stringResource(R.string.stats_bean), "${it.name ?: it.beanId} · ${brews(it.brews, l)}") }
        Kv(stringResource(R.string.stats_best_bean), ov.bestBean?.let { "${it.name ?: it.beanId} · ${ratedText(it.avgRating, it.rated, l)}" } ?: stringResource(R.string.stats_best_none))
        Label(stringResource(R.string.stats_best_recipes), Modifier.padding(top = 16.dp, bottom = 4.dp))
        if (ov.recipes.isEmpty()) Text(stringResource(R.string.stats_best_none), style = Swiss.body, color = c.secondary)
        for (r in ov.recipes) Kv(r.name.of(l), ratedText(r.avgRating, r.rated, l))
    }
}

// ---- charts: drawn on Canvas, ink lines 2 dp, hairline axes, one red element, values table as the text alternative ----

private fun steps(a: LocalDate, b: LocalDate, g: String) = when (g) {
    "week" -> ChronoUnit.WEEKS.between(a, b); "month" -> ChronoUnit.MONTHS.between(a, b); else -> ChronoUnit.DAYS.between(a, b)
}.toInt()

/** Means per bucket; an empty bucket between two is a gap, never a zero. The latest bucket is the one red point. */
@Composable
private fun LineChart(buckets: List<Bucket>, g: String, lo: Double, hi: Double, description: String, fmt: (Double) -> String) {
    val c = LocalSwiss.current
    val first = LocalDate.parse(buckets.first().start)
    val x = buckets.map { steps(first, LocalDate.parse(it.start), g) }
    val span = maxOf(1, x.last())
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(fmt(hi), style = Swiss.meta, color = c.secondary)
        Canvas(Modifier.fillMaxWidth().height(144.dp).clearAndSetSemantics { contentDescription = description }) {
            val pad = 6.dp.toPx()
            val w = size.width - 2 * pad; val h = size.height - 2 * pad
            fun px(i: Int) = pad + w * i / span
            fun py(v: Double) = pad + h * (1f - ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f))
            drawLine(c.divider, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
            drawLine(c.divider, Offset(0.5f, 0f), Offset(0.5f, size.height), 1.dp.toPx())
            for (k in 1 until buckets.size) if (x[k] - x[k - 1] == 1)
                drawLine(c.ink, Offset(px(x[k - 1]), py(buckets[k - 1].mean)), Offset(px(x[k]), py(buckets[k].mean)), 2.dp.toPx(), StrokeCap.Round)
            buckets.forEachIndexed { k, b -> drawCircle(if (k == buckets.lastIndex) c.accent else c.ink, 3.dp.toPx(), Offset(px(x[k]), py(b.mean))) }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(fmt(lo), Modifier.weight(1f), style = Swiss.meta, color = c.secondary)
        }
        Row(Modifier.fillMaxWidth()) {
            Text(buckets.first().start, Modifier.weight(1f), style = Swiss.meta, color = c.secondary)
            Text(buckets.last().start, style = Swiss.meta, color = c.secondary)
        }
    }
}

/** Vertical bars from zero (grams, brews per month); [red] is the one accent bar. */
@Composable
private fun Columns(values: List<Double>, red: Int?, description: String, first: String, last: String) {
    val c = LocalSwiss.current
    val top = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(96.dp).clearAndSetSemantics { contentDescription = description }) {
            val gap = 2.dp.toPx()
            val bw = (size.width - gap * (values.size - 1)) / values.size
            values.forEachIndexed { i, v ->
                val bh = (size.height * v / top).toFloat()
                drawRect(if (i == red) c.accent else c.ink, Offset(i * (bw + gap), size.height - bh), androidx.compose.ui.geometry.Size(bw, bh))
            }
            drawLine(c.divider, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
        }
        Row(Modifier.fillMaxWidth()) {
            Text(first, Modifier.weight(1f), style = Swiss.meta, color = c.secondary)
            Text(last, style = Swiss.meta, color = c.secondary)
        }
    }
}

/** A horizontal bar list (never a pie): label, ink bar, exact value. */
@Composable
private fun BarList(rows: List<Triple<String, Double, String>>) {
    val c = LocalSwiss.current
    val top = rows.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1.0
    for ((label, v, value) in rows) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(label, Modifier.weight(1f), style = Swiss.body, color = c.ink)
                Text(value, style = Swiss.body, color = c.ink)
            }
            Box(Modifier.fillMaxWidth((v / top).toFloat().coerceIn(0.01f, 1f)).height(8.dp).padding(top = 2.dp).background(c.ink).clearAndSetSemantics { })
        }
        Hair()
    }
}

/** "Show values": the exact table, the same rounding as the UI; read by screen readers as plain rows. */
@Composable
private fun ValuesTable(header: List<String>, rows: List<List<String>>) {
    val c = LocalSwiss.current
    var open by rememberSaveable(header, rows.size) { mutableStateOf(false) }
    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { open = !open }) {
        Text(stringResource(if (open) R.string.stats_hide_values else R.string.stats_show_values))
    }
    if (open) {
        Row(Modifier.fillMaxWidth()) { header.forEachIndexed { i, h -> Text(h, Modifier.weight(if (i == 0) 2f else 1f), style = Swiss.label, color = c.secondary) } }
        Hair()
        for (r in rows) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { r.forEachIndexed { i, v -> Text(v, Modifier.weight(if (i == 0) 2f else 1f), style = Swiss.meta, color = c.ink) } }
            Hair()
        }
    }
}

@Composable
private fun ChartTitle(text: String) = Text(text, Modifier.padding(top = 16.dp, bottom = 4.dp), style = Swiss.row, color = LocalSwiss.current.ink)

@Composable
private fun SeriesView(label: String?, s: Series, g: String, lo: Double, hi: Double, fmt: (Double) -> String, few: String) {
    val c = LocalSwiss.current
    if (label != null) Text(label, style = Swiss.caption, color = c.secondary)
    when (s.reason) {
        "few" -> Text(few, style = Swiss.body, color = c.secondary)
        "flat" -> Text(stringResource(R.string.stats_flat, fmt(s.value!!), s.n), style = Swiss.body, color = c.ink)
        else -> {
            val header = listOf(stringResource(R.string.stats_t_start), "n", stringResource(R.string.stats_t_mean), "min", "max")
            val rows = s.buckets.map { listOf(it.start, "${it.n}", fmt(it.mean), fmt(it.min), fmt(it.max)) }
            LineChart(s.buckets, g, lo, hi, (listOfNotNull(label) + rows.map { "${it[0]}: ${it[2]} (n ${it[1]})" }).joinToString("; "), fmt)
            ValuesTable(header, rows)
        }
    }
}

@Composable
private fun TrendsSection(state: AppState, tr: Trends, entries: List<JournalEntry>, grinders: List<Grinder>, l: String) {
    val c = LocalSwiss.current
    val g = tr.granularity ?: "day"
    val u = state.units
    @Composable fun few(s: Series, rating: Boolean) = stringResource(if (rating) R.string.stats_few_rating else R.string.stats_few_values, s.n, s.buckets.size)
    fun bounds(s: Series) = s.buckets.minOf { it.min } to s.buckets.maxOf { it.max }
    Section(stringResource(R.string.stats_trends)) {
        ChartTitle(stringResource(R.string.stats_c_rating))
        tr.rating.series.forEach { s -> SeriesView(null, s, g, 1.0, 5.0, { decimal1(it, l) }, few(s, true)) }

        if (tr.grind.series.isNotEmpty()) ChartTitle(stringResource(R.string.stats_c_grind))
        tr.grind.series.forEach { s ->
            val method = s.key.substringBefore('|'); val key = s.key.substringAfter('|')
            val newest = sortJournal(entries.filter { it.method == method && grinderKey(it) == key }).firstOrNull()
            val model = newest?.entryGrinder(grinders)
            val (a, b) = bounds(s)
            val lo = maxOf(0.0, a - 1); val hi = (b + 1).let { h -> model?.let(::maxStep)?.let { minOf(h, it.toDouble()) } ?: h }
            SeriesView("${methodName(state, method, l)} · ${(newest?.grinderName ?: model?.name ?: key).showName()}", s, g, lo, hi, { num(it, 1) }, few(s, false))
            Text(stringResource(if ('#' in key) R.string.cmp_instance_scope else R.string.cmp_legacy_model), style = Swiss.caption, color = c.secondary)
            var across by rememberSaveable(s.key) { mutableStateOf(false) }
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { across = !across }) { Text(stringResource(R.string.stats_across_settings)) }
            if (across) GroupCompareView(state, groupCompare(entries, "methodAcrossGrind", listOf(method, key), grinders), l) { it }
            Hair()
        }

        if (tr.time.series.isNotEmpty()) ChartTitle(stringResource(R.string.stats_c_time))
        tr.time.series.forEach { s ->
            val (a, b) = bounds(s)
            SeriesView(methodName(state, s.key, l), s, g, a * 0.95, b * 1.05, { fmtTime(Math.round(it).toInt()) }, few(s, false))
        }
        if (tr.temp.series.isNotEmpty()) ChartTitle(stringResource(R.string.stats_c_temp))
        tr.temp.series.forEach { s ->
            val (a, b) = bounds(s)
            SeriesView(methodName(state, s.key, l), s, g, a * 0.95, b * 1.05, { fmtTemp(it, u) }, few(s, false))
        }

        ChartTitle(stringResource(R.string.stats_c_changes))
        Text(stringResource(R.string.stats_changes_count, tr.changes.n), style = Swiss.body, color = c.secondary)
        if (tr.changes.events.any { it.beanScope == "unidentified" }) Text(stringResource(R.string.cmp_unidentified), style = Swiss.caption, color = c.secondary)
        if (tr.changes.shown) {
            val rows = tr.changes.bars.map { Triple(PARAM_NAMES.getValue(it.param).of(l), it.n.toDouble(), "${it.n}") }
            BarList(rows)
        }

        ChartTitle(stringResource(R.string.stats_c_beans))
        if (tr.beans.shown) {
            val busiest = tr.beans.buckets.lastIndex
            Columns(tr.beans.buckets.map { it.grams }, busiest, tr.beans.buckets.joinToString("; ") { "${it.start}: ${stockMass(it.grams, u)}" },
                tr.beans.buckets.first().start, tr.beans.buckets.last().start)
            ValuesTable(listOf(stringResource(R.string.stats_t_start), "n", stringResource(R.string.stats_c_beans)),
                tr.beans.buckets.map { listOf(it.start, "${it.n}", stockMass(it.grams, u)) })
        } else Text(stringResource(R.string.stats_few_list, tr.beans.n), style = Swiss.body, color = c.secondary)
        for (b in tr.beans.beans) Kv(b.name ?: stringResource(R.string.stats_no_bean), "${stockMass(b.grams, u)} · ${brews(b.n, l)}")

        ChartTitle(stringResource(R.string.stats_c_methods))
        val methodRows = tr.methods.bars.map { Triple(methodName(state, it.method, l), it.share, "${brews(it.brews, l)} · ${percent(it.share)}") }
        if (tr.methods.shown) BarList(methodRows) else methodRows.forEach { Kv(it.first, it.third) }

        ChartTitle(stringResource(R.string.stats_c_taste))
        val tasteRows = tr.taste.bars.map { Triple(tasteName(it.tag, l), it.n.toDouble(), "${it.n}") }
        if (tr.taste.shown) BarList(tasteRows) else {
            Text(stringResource(R.string.stats_few_list, tr.taste.n), style = Swiss.body, color = c.secondary)
            tasteRows.forEach { Kv(it.first, it.third) }
        }

        if (state.waterEnabled && tr.water.groups.isNotEmpty()) {
            ChartTitle(stringResource(R.string.stats_c_water))
            Text(stringResource(R.string.cmp_water_basis), style = Swiss.caption, color = c.secondary)
            for (w in tr.water.groups) Kv("${w.name ?: w.key} (${w.key})",
                if (w.enough && w.avgRating != null) ratedText(w.avgRating, w.rated, l) else stringResource(R.string.stats_group_few, w.rated))
            if (tr.water.shown && tr.water.confounders.isNotEmpty())
                Text(stringResource(R.string.stats_indicative, tr.water.confounders.joinToString(", ") { PARAM_NAMES.getValue(it).of(l) }), style = Swiss.caption, color = c.secondary)
        }
    }
}

@Composable
private fun InsightsSection(state: AppState, ins: List<StatsInsight>, l: String) {
    val c = LocalSwiss.current
    var more by rememberSaveable { mutableStateOf(false) }
    val names = state.catalog.brew.methods.associate { it.id to it.name.of(l) }
    Section(stringResource(R.string.stats_insights)) {
        if (ins.isEmpty()) Text(stringResource(R.string.stats_no_insights), style = Swiss.body, color = c.secondary)
        for (i in if (more) ins else ins.take(3)) {
            Text(insightText(i, l) { names[it] ?: it }.showName(), Modifier.padding(vertical = 8.dp), style = Swiss.body, color = c.ink)
            Hair()
        }
        if (ins.size > 3) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { more = !more }) {
            Text(stringResource(if (more) R.string.stats_less else R.string.stats_more))
        }
        Text(stringResource(R.string.stats_footnote), Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.secondary)
    }
}

@Composable
private fun YearSection(state: AppState, y: YearSummary, l: String) {
    val c = LocalSwiss.current
    var open by rememberSaveable { mutableStateOf(false) }
    Section(rule = false) {
        OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { open = !open }) {
            Text(stringResource(R.string.stats_year_title, y.year!!))
        }
        if (!open) return@Section
        Text("${y.brews}", Modifier.padding(top = 12.dp), style = Swiss.dose, color = c.ink)
        Text(stringResource(R.string.stats_brews), style = Swiss.caption, color = c.secondary)
        Spacer(Modifier.height(12.dp))
        Hair()
        Kv(stringResource(R.string.stats_year_days), "${y.days}")
        Kv(stringResource(R.string.stats_coffee), stockMass(y.coffeeGrams!!, state.units))
        Kv(stringResource(R.string.stats_year_coffees), "${y.beans}")
        Kv(stringResource(R.string.stats_year_recipes), "${y.recipes}")
        for (m in y.methods.orEmpty()) Kv(methodName(state, m.method, l), "${brews(m.brews, l)} · ${percent(m.share)}")
        y.topRecipe?.let { Kv(stringResource(R.string.stats_year_top), "${it.name.of(l)} · ${brews(it.brews, l)}") }
        y.bestBean?.let { Kv(stringResource(R.string.stats_best_bean), "${it.name ?: it.beanId} · ${ratedText(it.avgRating, it.rated, l)}") }
        y.avgRating?.let { Kv(stringResource(R.string.stats_rating), ratedText(it, y.rated!!, l)) }
        for (s in y.spend.orEmpty()) Kv(stringResource(R.string.stats_spend), stringResource(R.string.stats_spend_value, money(s.amount, l), s.currency.orEmpty()).trim())
        if ((y.unpriced ?: 0) > 0) Text(stringResource(R.string.stats_priced, y.brews!! - y.unpriced!!, y.brews), Modifier.padding(vertical = 8.dp), style = Swiss.caption, color = c.secondary)
        y.first?.let { Kv(stringResource(R.string.stats_year_first), it) }
        val months = json.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(MonthCount.serializer()), y.months!!)
        Label(stringResource(R.string.stats_year_months), Modifier.padding(top = 16.dp))
        val busiest = months.indices.maxByOrNull { months[it].brews }
        Columns(months.map { it.brews.toDouble() }, busiest, months.joinToString("; ") { "${it.month}: ${it.brews}" }, months.first().month, months.last().month)
        ValuesTable(listOf(stringResource(R.string.stats_t_start), stringResource(R.string.stats_brews)), months.map { listOf(it.month, "${it.brews}") })
    }
}

// ---- STATS-004 comparisons, shared by the journal, the bean screen, the recipe screen and the grind chart ----

/** Groups with their count; a mean only with ≥ 3 rated; the confounders caption when other parameters differed too. */
@Composable
internal fun GroupCompareView(state: AppState, r: GroupCompare, l: String, name: (String) -> String) {
    val c = LocalSwiss.current
    if (!r.shown) { Text(stringResource(R.string.stats_group_one), style = Swiss.body, color = c.secondary); return }
    if (r.basis == "similarRecordedGhKh") Text(stringResource(R.string.cmp_water_basis), style = Swiss.caption, color = c.secondary)
    for (g in r.groups) {
        val label = when (val n = g.name) {
            is kotlinx.serialization.json.JsonObject -> json.decodeFromJsonElement(Txt.serializer(), n).of(l)
            is kotlinx.serialization.json.JsonPrimitive -> "${n.content} (${g.key})"
            else -> name(g.key)
        }
        Kv(label, if (g.enough && g.avgRating != null) ratedText(g.avgRating, g.rated, l) else stringResource(R.string.stats_group_few, g.rated),
            note = brews(g.n, l))
    }
    if (r.confounders.isNotEmpty())
        Text(stringResource(R.string.stats_indicative, r.confounders.joinToString(", ") { PARAM_NAMES.getValue(it).of(l) }), style = Swiss.caption, color = c.secondary)
}

/** A pair: the confounded warning above the table, the outcome rows (labelled Outcome) last. */
@Composable
internal fun PairCompareView(state: AppState, a: JournalEntry, b: JournalEntry) {
    val l = lang()
    val p = comparePair(a, b, state.catalog.grind.grinders)
    val (first, second) = if (p.older == a.id) a to b else b to a
    JournalComparison(state, first, second, manual = true, skip = OUTCOME_FIELDS)
    if (p.outcomes.isNotEmpty()) {
        Label(stringResource(R.string.stats_outcome), Modifier.padding(top = 8.dp))
        val byId = mapOf(a.id to a, b.id to b)
        val older = byId.getValue(p.older); val newer = byId.getValue(p.newer)
        for (o in p.outcomes) {
            fun v(e: JournalEntry) = when (o.field) {
                "actualSec" -> e.actualSec?.let(::fmtTime) ?: "—"
                "rating" -> e.rating?.let { "$it/5" } ?: "—"
                else -> (e.taste.orEmpty() + e.tasteDetail.orEmpty()).joinToString(", ") { tasteName(it, l) }.ifEmpty { "—" }
            }
            Kv(stringResource(comparisonLabel(o.field)), "${v(older)} → ${v(newer)}")
        }
    }
}

/** Journal detail: "Compare with best" (bestFor of the entry's recipe and coffee). */
@Composable
internal fun CompareWithBest(state: AppState, entry: JournalEntry) {
    val c = LocalSwiss.current
    var open by rememberSaveable(entry.id) { mutableStateOf(false) }
    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { open = !open }) { Text(stringResource(R.string.stats_compare_best)) }
    if (!open) return
    val entries = state.journal.toList()
    val r = lastVsBest(entries, entry.id, state.catalog.grind.grinders) ?: return
    when (r.reason) {
        "noBean" -> Text(stringResource(R.string.stats_best_nobean), style = Swiss.body, color = c.secondary)
        "noRated" -> Text(stringResource(R.string.stats_best_norated), style = Swiss.body, color = c.secondary)
        "same" -> Text(stringResource(R.string.stats_best_same), style = Swiss.body, color = c.ink)
        else -> entries.firstOrNull { it.id == r.best }?.let { best ->
            PairCompareView(state, best, entry)
        }
    }
}

/** Kv whose long value wraps beside its label instead of pushing the label out of the row. */
@Composable
private fun WideKv(name: String, value: String, note: String? = null) {
    val c = LocalSwiss.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = Swiss.hit).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = Swiss.row, color = c.ink)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(value, style = Swiss.row, color = c.ink, textAlign = TextAlign.End)
                if (note != null) Text(note, style = Swiss.caption, color = c.secondary, textAlign = TextAlign.End)
            }
        }
        Hair()
    }
}
