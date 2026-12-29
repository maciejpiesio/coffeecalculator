@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.*
import app.coffeecalc.feedback.rememberFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Stock is shown to 0.1 g ("182,4 g"); imperial users get ounces as elsewhere. */
fun stockMass(g: Double, u: Units) = if (u == Units.METRIC) "${num(g, 1)} g" else fmtMass(g, u)

/** Plain number with the currency code as typed; never converted, no symbol parsing. */
fun money(x: Double, currency: String?) = String.format(Locale.getDefault(), "%.2f", x) + (currency?.let { " $it" } ?: "")

fun fmtBytes(n: Long) = if (n >= 1_000_000) "${num(n / 1e6, 1)} MB" else "${num(n / 1e3, 0)} kB"

val CURRENCIES = listOf(null, "PLN", "EUR", "USD", "GBP", "CZK", "CHF", "SEK", "NOK", "DKK", "JPY")

@Composable
fun BeanChoices(beans: List<Bean>, selectedId: String?, onPick: (Bean) -> Unit) {
    val available = unfinishedBeans(beans)
    if (available.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        available.forEach { bean ->
            FilterChip(selected = selectedId == bean.id, onClick = { onPick(bean) }, label = { Text(bean.name) }, modifier = Modifier.heightIn(min = Swiss.hit))
        }
    }
}

/** Beans in the Journal tab: one row per coffee (opens its detail), archived ones folded away, and the add form. */
@Composable
fun BeansSection(state: AppState, onOpen: (String) -> Unit) {
    val fb = rememberFeedback()
    var adding by rememberSaveable { mutableStateOf(false) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val journal = state.journal.toList()
    val beans = state.beans.toList()
    val ledgers = remember(journal, beans) { beanLedgers(journal, beans) }
    val active = state.beans.filter { it.archived != true }
    val archived = state.beans.filter { it.archived == true }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(stringResource(R.string.beans), Modifier.padding(top = 16.dp))
        if (state.beans.isEmpty() && !adding) Text(stringResource(R.string.beans_empty), style = Swiss.body)
        Column { active.forEach { BeanRow(state, it, ledgers.getValue(it.id), onOpen) } }
        if (archived.isNotEmpty()) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { showArchived = !showArchived }) {
            Text(stringResource(R.string.bean_archived_count, archived.size))
        }
        if (showArchived) Column { archived.forEach { BeanRow(state, it, ledgers.getValue(it.id), onOpen) } }
        if (adding) {
            val id = rememberSaveable { "bean-${UUID.randomUUID()}" }
            BeanForm(state, Bean(id, ""), { if (state.saveBean(it)) { adding = false; fb(FeedbackEvent.SAVE); true } else false }, { adding = false })
        } else TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { adding = true }) { Text(stringResource(R.string.bean_add)) }
        Rule()
    }
}

@Composable
private fun BeanRow(state: AppState, bean: Bean, ledger: Ledger, onOpen: (String) -> Unit) {
    val c = LocalSwiss.current
    val line = listOfNotNull(bean.roaster?.takeIf { it.isNotBlank() },
        if (bean.finished == true) stringResource(R.string.bean_finished) else null,
        ledger.remaining?.let { stringResource(R.string.bean_left, stockMass(it, state.units)) }).joinToString("  ")
    Row(Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow).clickable(role = Role.Button, onClick = { onOpen(bean.id) }).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(bean.name, style = Swiss.row, color = c.ink)
            if (line.isNotEmpty()) Text(line, style = Swiss.caption, color = c.secondary)
        }
        if (ledger.negative) Text(stringResource(R.string.bean_check), style = Swiss.caption, color = c.accent, modifier = Modifier.padding(horizontal = 8.dp))
        Icon(painterResource(R.drawable.ic_sp_chevron), null, Modifier.size(20.dp), tint = c.ink)
    }
    Hair()
}

private fun text(s: String) = s.trim().takeIf { it.isNotEmpty() }
private fun grams(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
private val DATE_TEXT = Regex("\\d{4}-\\d{2}-\\d{2}")

@Composable
private fun DateField(value: String, label: String, onValue: (String) -> Unit) =
    OutlinedTextField(value, onValue, label = { Text(label) }, singleLine = true, isError = value.isNotBlank() && !DATE_TEXT.matches(value.trim()), modifier = Modifier.fillMaxWidth())

/** Only Name at first; everything else under More details; inventory in its own optional block. Edits the current bag only while it is the first bag. */
@Composable
fun BeanForm(state: AppState, bean: Bean, onSave: (Bean) -> Boolean, onClose: () -> Unit) {
    val k = bean.id
    var name by rememberSaveable(k) { mutableStateOf(bean.name) }
    var roaster by rememberSaveable(k) { mutableStateOf(bean.roaster.orEmpty()) }
    var roast by rememberSaveable(k) { mutableStateOf(bean.roast) }
    var origin by rememberSaveable(k) { mutableStateOf(bean.origin.orEmpty()) }
    var region by rememberSaveable(k) { mutableStateOf(bean.region.orEmpty()) }
    var producer by rememberSaveable(k) { mutableStateOf(bean.producer.orEmpty()) }
    var variety by rememberSaveable(k) { mutableStateOf(bean.variety.orEmpty()) }
    var process by rememberSaveable(k) { mutableStateOf(bean.process.orEmpty()) }
    var flavor by rememberSaveable(k) { mutableStateOf(bean.flavorNotes.orEmpty().joinToString(", ")) }
    var notes by rememberSaveable(k) { mutableStateOf(bean.notes.orEmpty()) }
    var roasted by rememberSaveable(k) { mutableStateOf(bean.roastedOn.orEmpty()) }
    var purchased by rememberSaveable(k) { mutableStateOf(bean.purchasedOn.orEmpty()) }
    var opened by rememberSaveable(k) { mutableStateOf(bean.openedOn.orEmpty()) }
    var price by rememberSaveable(k) { mutableStateOf(bean.price?.let { num(it, 2) }.orEmpty()) }
    var currency by rememberSaveable(k) { mutableStateOf(bean.currency) }
    var more by rememberSaveable(k) { mutableStateOf(false) }
    var track by rememberSaveable(k) { mutableStateOf(false) }
    var trackGrams by rememberSaveable(k) { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val laterBag = bean.stock?.let { s -> activeEvents(s).any { it is BagEvent } } == true
    val priceValue = grams(price)
    val gramsValue = grams(trackGrams)
    val draft = bean.copy(name = name.trim(), roaster = text(roaster), roast = roast, origin = text(origin), region = text(region),
        producer = text(producer), variety = text(variety), process = text(process),
        flavorNotes = flavor.split(',').mapNotNull(::text).takeIf { it.isNotEmpty() }, notes = text(notes),
        roastedOn = if (laterBag) bean.roastedOn else text(roasted), purchasedOn = if (laterBag) bean.purchasedOn else text(purchased),
        openedOn = if (laterBag) bean.openedOn else text(opened), price = if (laterBag) bean.price else priceValue,
        currency = if (laterBag) bean.currency else currency)
    val ok = validBean(draft) && (price.isBlank() || priceValue != null) && (!track || gramsValue != null && gramsValue > 0)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.bean_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { more = !more }) {
            Text(stringResource(if (more) R.string.bean_less else R.string.bean_more))
        }
        if (more) {
            OutlinedTextField(roaster, { roaster = it }, label = { Text(stringResource(R.string.bean_roaster)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(origin, { origin = it }, label = { Text(stringResource(R.string.bean_origin)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(region, { region = it }, label = { Text(stringResource(R.string.bean_region)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(producer, { producer = it }, label = { Text(stringResource(R.string.bean_producer)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(variety, { variety = it }, label = { Text(stringResource(R.string.bean_variety)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(process, { process = it }, label = { Text(stringResource(R.string.bean_process)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Label(stringResource(R.string.bean_roast))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("light" to R.string.bean_light, "medium" to R.string.bean_medium, "dark" to R.string.bean_dark).forEach { (value, label) ->
                    FilterChip(selected = roast == value, onClick = { roast = if (roast == value) null else value }, label = { Text(stringResource(label)) }, modifier = Modifier.heightIn(min = Swiss.hit))
                }
            }
            OutlinedTextField(flavor, { flavor = it }, label = { Text(stringResource(R.string.bean_flavor)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (laterBag) Text(stringResource(R.string.bean_bag_note), style = Swiss.body, color = LocalSwiss.current.secondary)
            else {
                DateField(roasted, stringResource(R.string.bean_roasted_on)) { roasted = it }
                DateField(purchased, stringResource(R.string.bean_purchased_on)) { purchased = it }
                DateField(opened, stringResource(R.string.bean_opened_on)) { opened = it }
            }
            OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.bean_notes)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
            if (state.bean(bean.id) != null) BeanPhoto(state, bean)
        }
        if (bean.stock == null || !laterBag) {
            Label(stringResource(R.string.bean_track), Modifier.padding(top = 8.dp))
            if (bean.stock == null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(track, { track = it })
                Text(stringResource(R.string.bean_track), style = Swiss.body)
            }
            if (track) OutlinedTextField(trackGrams, { trackGrams = it }, label = { Text(stringResource(R.string.bean_track_grams)) }, singleLine = true,
                isError = trackGrams.isNotBlank() && (gramsValue == null || gramsValue <= 0), modifier = Modifier.fillMaxWidth())
            if (track || bean.stock != null) {
                OutlinedTextField(price, { price = it }, label = { Text(stringResource(R.string.bean_price)) }, singleLine = true,
                    isError = price.isNotBlank() && (priceValue == null || priceValue < 0), modifier = Modifier.fillMaxWidth())
                val none = stringResource(R.string.bean_no_currency)
                Dropdown(stringResource(R.string.bean_currency), (CURRENCIES + currency).distinct(), currency, { it ?: none }, { currency = it })
            }
        }
        if (failed) Text(stringResource(R.string.journal_write_failed), color = LocalSwiss.current.accent)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(shapes = ButtonDefaults.shapes(), enabled = ok, onClick = {
                // Tracking starts now with what is in the bag now: older brews are never deducted.
                val saved = if (track && bean.stock == null) draft.copy(stock = BeanStock(System.currentTimeMillis(), gramsValue!!, emptyList())) else draft
                failed = !onSave(saved)
            }) { Text(stringResource(R.string.bean_save)) }
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = onClose) { Text(stringResource(R.string.close)) }
        }
    }
}

/** At most 1280 px on the long edge, JPEG at the highest quality that fits about 300 KB. */
internal fun downscale(ctx: Context, uri: Uri): Triple<ByteArray, Int, Int> {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
        val w = info.size.width; val h = info.size.height
        val long = max(w, h)
        if (long > 1280) decoder.setTargetSize(max(1, (w * 1280.0 / long).roundToInt()), max(1, (h * 1280.0 / long).roundToInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    var quality = 85
    var out: ByteArray
    do {
        out = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
        quality -= 10
    } while (out.size > 300_000 && quality >= 45)
    check(out.size <= MAX_IMAGE_BYTES)
    return Triple(out, bitmap.width, bitmap.height)
}

/** The system photo picker needs no permission; the picture is stored on this device only. */
@Composable
fun BeanPhoto(state: AppState, bean: Bean, show: Boolean = false) {
    val ctx = LocalContext.current
    val c = LocalSwiss.current
    val scope = rememberCoroutineScope()
    val fb = rememberFeedback()
    var failed by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val picture = withContext(Dispatchers.IO) { runCatching { downscale(ctx, uri) }.getOrNull() }
            failed = picture == null || !state.saveBeanImage(bean.id, picture.first, "image/jpeg", picture.second, picture.third)
            if (!failed) fb(FeedbackEvent.SAVE)
        }
    }
    val image = state.bean(bean.id)?.image
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (show && image != null) {
            val bitmap = remember(image.id) { state.imageBytes(image.id)?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }
            if (bitmap != null) androidx.compose.foundation.Image(bitmap.asImageBitmap(), stringResource(R.string.bean_photo),
                Modifier.fillMaxWidth().heightIn(max = 240.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit, alignment = Alignment.CenterStart)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text(stringResource(if (image == null) R.string.bean_photo_add else R.string.bean_photo_change)) }
            if (image != null) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                if (state.removeBeanImage(bean.id)) fb(FeedbackEvent.SAVE) else failed = true
            }) { Text(stringResource(R.string.bean_photo_remove)) }
        }
        if (failed) Text(stringResource(R.string.bean_photo_failed), color = c.accent)
    }
}

/** After Save: "−15 g from Kenya · Undo" (a skip event, the brew stays in the journal); Mark finished is offered at 0 g, never set alone. */
@Composable
fun DeductionNotice(state: AppState) {
    val d = state.deduction ?: return
    val c = LocalSwiss.current
    val fb = rememberFeedback()
    val bean = state.bean(d.beanId) ?: return
    Column(Modifier.fillMaxWidth().background(c.bg).padding(horizontal = edge(), vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Hair()
        Text(stringResource(R.string.bean_deducted, stockMass(d.grams, state.units), d.beanName) + "  " +
            if (d.negative) stringResource(R.string.bean_shortfall, stockMass(-d.remaining, state.units)) else stringResource(R.string.bean_notice_left, stockMass(d.remaining, state.units)),
            style = Swiss.body, color = if (d.negative) c.accent else c.ink, modifier = Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                if (state.addStockEvent(d.beanId, SkipEvent(state.newEventId(), System.currentTimeMillis(), d.entryId))) { fb(FeedbackEvent.SAVE); state.deduction = null }
            }) { Text(stringResource(R.string.bean_undo)) }
            if (d.remaining <= 0 && bean.finished != true) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                if (state.saveBean(bean.copy(finished = true))) { fb(FeedbackEvent.SAVE); state.deduction = null }
            }) { Text(stringResource(R.string.bean_finish)) }
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { state.deduction = null }) { Text(stringResource(R.string.bean_dismiss)) }
        }
    }
}

/** The journal form's warning before Save: what will be left, or the shortfall. Saving is never blocked. */
@Composable
fun RemainingPreview(state: AppState, entry: JournalEntry, beanId: String?) {
    val bean = beanId?.let(state::bean)?.takeIf { it.stock != null } ?: return
    val after = remainingAfter(bean, state.journal.toList(), entry.copy(beanId = beanId))
    val left = after.remaining ?: return
    Text(if (after.negative) stringResource(R.string.bean_shortfall, stockMass(-left, state.units)) else stringResource(R.string.bean_will_leave, stockMass(left, state.units)),
        style = Swiss.body, color = if (after.negative) LocalSwiss.current.accent else LocalSwiss.current.secondary)
}
