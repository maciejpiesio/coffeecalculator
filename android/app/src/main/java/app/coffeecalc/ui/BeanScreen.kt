@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.*
import app.coffeecalc.feedback.rememberFeedback
import java.time.LocalDate

/** One stock form at a time on the bean screen. */
private enum class StockAction { SET, WASTE, BAG, REVIEW }

/**
 * BEAN-004: current bag and stock (with the Check stock flag and its three resolutions), statistics, best and latest brew,
 * timeline of brews and stock events, compare, Start, Archive/Finish. Compact: Kv rows under 2 dp section rules.
 */
@Composable
fun BeanScreen(state: AppState, id: String, list: LazyListState, onBack: () -> Unit, onRepeat: (JournalEntry) -> Unit, onBrew: () -> Unit) {
    val bean = state.bean(id) ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val c = LocalSwiss.current
    val u = state.units
    val l = lang()
    val fb = rememberFeedback()
    val journal = state.journal.toList()
    val ledger = remember(bean, journal) { beanLedger(bean, journal) }
    val today = remember { LocalDate.now() }
    val stats = remember(bean, journal, today) { beanStats(bean, journal, today) }
    val brews = remember(bean, journal) { journal.filter { it.beanId == id } }
    val bag = currentBag(bean)
    var editing by rememberSaveable(id) { mutableStateOf(false) }
    var action by rememberSaveable(id) { mutableStateOf<StockAction?>(null) }
    var comparing by rememberSaveable(id) { mutableStateOf(false) }
    var deleting by rememberSaveable(id) { mutableStateOf(false) }
    var all by rememberSaveable(id) { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun done(ok: Boolean) { if (ok) { fb(FeedbackEvent.SAVE); action = null; failed = false } else failed = true }
    fun now() = System.currentTimeMillis()

    SubScreen(bean.name, onBack, list) {
        item {
            val line = listOfNotNull(bean.roaster, bean.origin, bean.region, bean.process).filter { it.isNotBlank() }.joinToString(" · ")
            if (line.isNotEmpty()) Text(line, Modifier.padding(top = 12.dp), style = Swiss.body, color = c.secondary)
            val states = listOfNotNull(if (bean.finished == true) stringResource(R.string.bean_finished) else null,
                if (bean.archived == true) stringResource(R.string.bean_archived) else null)
            if (states.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { states.forEach { Badge(it) } }
            bean.flavorNotes?.let { Text(it.joinToString(", "), Modifier.padding(top = 8.dp), style = Swiss.body, color = c.ink) }
            bean.notes?.let { Text(it, Modifier.padding(top = 8.dp), style = Swiss.body, color = c.secondary) }
            if (bean.image != null) Box(Modifier.padding(top = 12.dp)) { BeanPhoto(state, bean, show = true) }
        }
        if (editing) item {
            Box(Modifier.padding(top = 16.dp)) {
                BeanForm(state, bean, { b -> state.saveBean(b).also { if (it) { editing = false; fb(FeedbackEvent.SAVE) } } }, { editing = false })
            }
        }
        // Stock: only for a tracked bean; a name-only bean shows none of it.
        if (ledger.tracked) item {
            Section(stringResource(R.string.bean_stock)) {
                Text(stockMass(ledger.remaining!!, u), style = Swiss.dose, color = if (ledger.negative) c.accent else c.ink)
                if (ledger.negative) {
                    Text(stringResource(R.string.bean_check), style = Swiss.row, color = c.accent)
                    Text(stringResource(R.string.bean_check_body, stockMass(-ledger.remaining, u)), style = Swiss.body)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { action = StockAction.SET }) {
                        Text(stringResource(if (ledger.negative) R.string.bean_weigh else R.string.bean_set_remaining))
                    }
                    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { action = StockAction.BAG }) { Text(stringResource(R.string.bean_new_bag)) }
                    if (ledger.negative) OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { action = StockAction.REVIEW }) { Text(stringResource(R.string.bean_review)) }
                    else OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { action = StockAction.WASTE }) { Text(stringResource(R.string.bean_waste)) }
                }
                when (action) {
                    StockAction.SET -> GramsForm(stringResource(R.string.bean_set_remaining), if (ledger.negative) "0" else num(ledger.remaining, 1), stringResource(R.string.bean_set), { it >= 0 }, { action = null }) { x ->
                        // "Set remaining to X" records X − remaining, in tenths like the ledger; equal means nothing to record.
                        val delta = (Math.round(x * 10) - Math.round(ledger.remaining * 10)) / 10.0
                        if (delta == 0.0) action = null
                        else done(state.addStockEvent(id, AdjustEvent(state.newEventId(), now(), delta, "${num(x, 1)} g")))
                    }
                    StockAction.WASTE -> GramsForm(stringResource(R.string.bean_waste_hint), "", stringResource(R.string.bean_add_waste), { it > 0 }, { action = null }) { g ->
                        done(state.addStockEvent(id, WasteEvent(state.newEventId(), now(), g)))
                    }
                    StockAction.BAG -> BagForm(onClose = { action = null }) { done(state.addStockEvent(id, it.copy(id = state.newEventId(), at = now()))) }
                    StockAction.REVIEW -> Column {
                        ledger.counted.mapNotNull { e -> brews.firstOrNull { it.id == e } }.forEach { e ->
                            Row(Modifier.fillMaxWidth().heightIn(min = Swiss.hit), verticalAlignment = Alignment.CenterVertically) {
                                Text("${journalDate(e.brewedAt)}  ${e.recipeName.of(l)}  ${stockMass(e.dose, u)}", Modifier.weight(1f), style = Swiss.body)
                                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                                    done(state.addStockEvent(id, SkipEvent(state.newEventId(), now(), e.id)))
                                }) { Text(stringResource(R.string.bean_skip)) }
                            }
                            Hair()
                        }
                        TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { action = null }) { Text(stringResource(R.string.close)) }
                    }
                    null -> {}
                }
                if (failed) Text(stringResource(R.string.journal_write_failed), color = c.accent)
            }
        }
        // Current bag and statistics: facts about typed dates, estimates labelled as such.
        item {
            Section(stringResource(R.string.bean_current_bag)) {
                if (ledger.tracked) bag.grams?.let { Kv(stringResource(R.string.bean_bag_grams), stockMass(it, u)) }
                bag.roastedOn?.let { Kv(stringResource(R.string.bean_roasted_on).substringBefore(" ("), it, note = stats.daysSinceRoast?.let { d -> stringResource(R.string.bean_days_roast, d.toInt()) }) }
                bag.openedOn?.let { Kv(stringResource(R.string.bean_opened_on).substringBefore(" ("), it, note = stats.daysSinceOpening?.let { d -> stringResource(R.string.bean_days_open, d.toInt()) }) }
                bag.price?.let { Kv(stringResource(R.string.bean_price), money(it, bag.currency)) }
                stats.costPerGram?.let { Kv(stringResource(R.string.bean_price), stringResource(R.string.bean_cost_gram, money(it, stats.currency))) }
                stats.costPerBrew?.let { Kv("", stringResource(R.string.bean_cost_brew, money(it, stats.currency))) }
                stats.brewsLeft?.let { Kv(stringResource(R.string.bean_stock), stringResource(R.string.bean_estimate, it.toInt()), note = stringResource(R.string.bean_estimate_basis)) }
                Kv(stringResource(R.string.journal), stringResource(R.string.bean_brews, stats.brews))
                stats.avgRating?.let { Kv(stringResource(R.string.journal_rating), stringResource(R.string.bean_rating, num(it, 1), stats.rated)) }
            }
        }
        val best = stats.best?.let { b -> brews.firstOrNull { it.id == b.entryId } }
        val latest = brews.firstOrNull()
        if (best != null || latest != null) item {
            Section(stringResource(R.string.bean_best_recipe)) {
                if (best != null) {
                    Kv(state.catalog.method(best.method).name.of(l), best.recipeName.of(l), note = "${best.rating}/5 · ${journalDate(best.brewedAt)}")
                    stats.bestGrind?.let { g ->
                        val grinder = state.catalog.grind.grinders.firstOrNull { it.id == g.grinderId }?.name?.showName()
                        Kv(stringResource(R.string.bean_best_grind), listOfNotNull(g.grind, grinder).joinToString(" · "), note = "${g.rating}/5")
                    }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { onRepeat(best) }) { Text(stringResource(R.string.bean_repeat_best)) }
                }
                if (latest != null) {
                    Label(stringResource(R.string.bean_latest), Modifier.padding(top = 8.dp))
                    Kv(latest.recipeName.of(l), stockMass(latest.dose, u), note = journalDate(latest.brewedAt) + (latest.rating?.let { " · $it/5" } ?: ""))
                }
                if (brews.size >= 2) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { comparing = !comparing }) {
                    Text(stringResource(if (comparing) R.string.journal_cancel_compare else R.string.bean_compare))
                }
                if (comparing && brews.size >= 2) JournalComparison(state, brews[1], brews[0], manual = true)
                var across by rememberSaveable(id) { mutableStateOf(false) }
                val acrossRecipes = remember(bean, journal) { groupCompare(journal, "beanAcrossRecipes", listOf(id), state.catalog.grind.grinders) }
                if (acrossRecipes.shown) {
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { across = !across }) { Text(stringResource(R.string.stats_across_recipes)) }
                    if (across) GroupCompareView(state, acrossRecipes, l) { it }
                }
            }
        }
        // Timeline: brews and stock events, newest first; an active event can be undone (an undo event, never a deletion).
        val undone = bean.stock?.let { undoneEvents(it.events) }.orEmpty()
        val events = bean.stock?.events.orEmpty().filter { it !is UndoEvent }
        val timeline = (brews.map { it.brewedAt to (it as Any) } + events.map { it.at to (it as Any) }).sortedByDescending { it.first }
        if (timeline.isNotEmpty()) item {
            Section(stringResource(R.string.bean_timeline)) {
                (if (all) timeline else timeline.take(8)).forEach { (at, item) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = Swiss.hit), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(journalDate(at), style = Swiss.caption, color = c.secondary)
                            when (item) {
                                is JournalEntry -> Text("${item.recipeName.of(l)}  ${stockMass(item.dose, u)}" + (item.rating?.let { "  $it/5" } ?: "") +
                                    (if (item.id in ledger.skipped) "  · ${stringResource(R.string.bean_ev_skip, "")}".trimEnd(' ', ':') else ""), style = Swiss.body)
                                is StockEvent -> Text(eventText(item, u) + if (item.id in undone) " · ${stringResource(R.string.bean_ev_undone)}" else "",
                                    style = Swiss.body, color = if (item.id in undone) c.secondary else c.ink)
                            }
                        }
                        if (item is StockEvent && item.id !in undone) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                            done(state.addStockEvent(id, UndoEvent(state.newEventId(), now(), item.id)))
                        }) { Text(stringResource(R.string.bean_undo)) }
                    }
                    Hair()
                }
                if (timeline.size > 8 && !all) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { all = true }) { Text(stringResource(R.string.bean_more_actions)) }
            }
        }
        item {
            Rule(Modifier.padding(top = 24.dp))
            Button(shapes = ButtonDefaults.shapes(), onClick = { if (latest != null) onRepeat(latest) else onBrew() },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = Swiss.primaryHeight)) { Text(stringResource(R.string.bean_start), style = Swiss.row) }
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { editing = !editing }) { Text(stringResource(R.string.bean_edit)) }
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { done(state.saveBean(bean.copy(finished = bean.finished != true))) }) {
                    Text(stringResource(if (bean.finished == true) R.string.bean_reopen else R.string.bean_finish))
                }
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { done(state.saveBean(bean.copy(archived = bean.archived != true))) }) {
                    Text(stringResource(if (bean.archived == true) R.string.bean_unarchive else R.string.bean_archive))
                }
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { deleting = true }) { Text(stringResource(R.string.delete)) }
            }
            if (deleting) {
                Text(stringResource(R.string.bean_delete_q), style = Swiss.body)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { if (state.deleteBean(id)) { fb(FeedbackEvent.SAVE); onBack() } else failed = true }) { Text(stringResource(R.string.delete)) }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { deleting = false }) { Text(stringResource(R.string.close)) }
                }
            }
        }
    }
}

@Composable
private fun eventText(e: StockEvent, u: Units): String = when (e) {
    is AdjustEvent -> stringResource(R.string.bean_ev_adjust, (if (e.grams > 0) "+" else "") + stockMass(e.grams, u))
    is WasteEvent -> stringResource(R.string.bean_ev_waste, "−" + stockMass(e.grams, u))
    is BagEvent -> stringResource(R.string.bean_ev_bag, "+" + stockMass(e.grams, u))
    is SkipEvent -> stringResource(R.string.bean_ev_skip, e.entryId)
    is UndoEvent -> ""
}

@Composable
private fun GramsForm(label: String, initial: String, action: String, valid: (Double) -> Boolean, onClose: () -> Unit, onDone: (Double) -> Unit) {
    var value by rememberSaveable(label) { mutableStateOf(initial) }
    val g = value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && valid(it) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value, { value = it }, label = { Text(label) }, singleLine = true, isError = value.isNotBlank() && g == null, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(shapes = ButtonDefaults.shapes(), enabled = g != null, onClick = { onDone(g!!) }) { Text(action) }
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = onClose) { Text(stringResource(R.string.close)) }
        }
    }
}

/** A new bag carries its own weight, dates and price; it never borrows the first bag's values. */
@Composable
private fun BagForm(onClose: () -> Unit, onDone: (BagEvent) -> Unit) {
    var grams by rememberSaveable { mutableStateOf("") }
    var roasted by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf<String?>(null) }
    fun parse(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    val date = Regex("\\d{4}-\\d{2}-\\d{2}")
    val event = BagEvent("", 0, parse(grams) ?: 0.0, roasted.trim().ifEmpty { null }, null, opened.trim().ifEmpty { null },
        parse(price), currency)
    val ok = event.grams > 0 && listOf(roasted, opened).all { it.isBlank() || date.matches(it.trim()) } && (price.isBlank() || (event.price ?: -1.0) >= 0)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(grams, { grams = it }, label = { Text(stringResource(R.string.bean_bag_grams)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(roasted, { roasted = it }, label = { Text(stringResource(R.string.bean_roasted_on)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(opened, { opened = it }, label = { Text(stringResource(R.string.bean_opened_on)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(price, { price = it }, label = { Text(stringResource(R.string.bean_price)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        val none = stringResource(R.string.bean_no_currency)
        Dropdown(stringResource(R.string.bean_currency), CURRENCIES, currency, { it ?: none }, { currency = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(shapes = ButtonDefaults.shapes(), enabled = ok, onClick = { onDone(event) }) { Text(stringResource(R.string.bean_add_bag)) }
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = onClose) { Text(stringResource(R.string.close)) }
        }
    }
}
