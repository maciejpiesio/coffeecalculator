package app.coffeecalc.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.domain.SHARE_FIELDS
import app.coffeecalc.domain.ShareDoc
import app.coffeecalc.domain.ShareFormat
import app.coffeecalc.domain.Stamped
import app.coffeecalc.domain.cardFileName
import app.coffeecalc.domain.fits
import app.coffeecalc.domain.passportText
import app.coffeecalc.domain.shareFieldsOnOpen
import app.coffeecalc.domain.shareFileJson
import app.coffeecalc.domain.shareLink
import app.coffeecalc.domain.shareParts
import app.coffeecalc.domain.shareRows
import app.coffeecalc.feedback.rememberFeedback
import app.coffeecalc.share.CardRenderer
import app.coffeecalc.share.ShareOut
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What one share sheet shares. [doc] makes the document for the picked fields (the privacy fields decide its parts);
 * [noLink] is the reason a link cannot exist (a journal entry without a brew record), else null.
 */
class ShareSource(val noLink: Int? = null, val doc: (Set<String>) -> ShareDoc)

private val FIELD_LABELS = mapOf(
    "coffee" to R.string.share_f_coffee, "roaster" to R.string.share_f_roaster, "method" to R.string.share_f_method, "recipe" to R.string.share_f_recipe,
    "dose" to R.string.share_f_dose, "water" to R.string.share_f_water, "ratio" to R.string.share_f_ratio, "temp" to R.string.share_f_temp,
    "grinder" to R.string.share_f_grinder, "setting" to R.string.share_f_setting, "time" to R.string.share_f_time, "waterProfile" to R.string.share_f_waterProfile,
    "taste" to R.string.share_f_taste, "rating" to R.string.share_f_rating, "note" to R.string.share_f_note, "branding" to R.string.share_f_branding,
)
private val FORMAT_LABELS = mapOf(ShareFormat.PORTRAIT to R.string.share_format_portrait, ShareFormat.STORY to R.string.share_format_story, ShareFormat.SQUARE to R.string.share_format_square)

/**
 * The Brew Passport sheet (SHARE-003): field picker with a live card preview, format, Light / Dark, the Link switch and the actions.
 * Nothing is uploaded: the image and the text leave the device only through the share sheet or the clipboard.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun ShareSheet(state: AppState, source: ShareSource, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val c = LocalSwiss.current
    val l = lang()
    val fb = rememberFeedback()
    val systemDark = isSystemInDarkTheme()
    var fields by remember { mutableStateOf(shareFieldsOnOpen(state.shareFields)) }
    var format by remember { mutableStateOf(ShareFormat.PORTRAIT) }
    var dark by remember { mutableStateOf(systemDark) }
    var linkOn by remember { mutableStateOf(source.noLink == null) }
    var imageOn by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    val doc = remember(fields) { source.doc(fields) }
    val card = remember(doc, fields, l, state.units) { shareRows(doc, fields, l, state.units, state.catalog.brew.methods) }
    val link = remember(doc) { if (source.noLink == null) shareLink(doc) else null }
    val url = link?.takeIf { it.fits && linkOn }?.url
    val text = passportText(card, l, url)
    // A format is offered only when its full measured layout (title lines, wrapped rows, footer) fits; else disabled with the reason.
    val fitOf = remember(card) { ShareFormat.entries.associateWith { f -> card.fits(f) && runCatching { !CardRenderer.layout(ctx, card, f).overflow }.getOrDefault(false) } }
    LaunchedEffect(fitOf) { if (fitOf[format] != true) ShareFormat.entries.firstOrNull { fitOf[it] == true }?.let { format = it } }
    val fits = fitOf[format] == true
    val imageOk = imageOn && fits
    val palette = Palettes[state.palette] ?: Palettes.getValue("swiss")
    // The image is handed out only for exactly the card, format and colours it was drawn from (privacy: never an older card).
    val cardKey = listOf(card, format, dark, state.palette)
    var rendered by remember { mutableStateOf<Stamped<List<Any>, android.graphics.Bitmap>?>(null) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(cardKey, fits) {
        rendered = null; preview = null; failed = false
        if (!fits) return@LaunchedEffect
        // Off the main thread; nothing is emitted from rendering.
        try {
            val bmp = withContext(Dispatchers.Default) { CardRenderer.render(ctx, card, format, if (dark) palette.dark else palette.light) }
            rendered = Stamped(cardKey, bmp); preview = bmp.asImageBitmap()
        } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    val bitmap = rendered?.valueFor(cardKey)?.takeIf { imageOk && !failed }
    fun pick(f: String, on: Boolean) { fields = if (on) fields + f else fields - f; state.updateShareFields(fields) }
    fun done(ok: Boolean, note: String? = null) { fb(if (ok) FeedbackEvent.SAVE else FeedbackEvent.REJECT); message = note }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.bg) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = edge(), vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.share_brew), style = Swiss.action, color = c.ink)
            // The card preview; screen readers hear the passport text instead.
            Box(Modifier.fillMaxWidth().aspectRatio(format.width.toFloat() / format.height).heightIn(max = 480.dp).semantics { contentDescription = text }, contentAlignment = Alignment.Center) {
                when {
                    bitmap != null && preview != null -> Image(preview!!, null, Modifier.fillMaxWidth())
                    failed -> Text(stringResource(R.string.share_image_failed), style = Swiss.body, color = c.secondary)
                    fits -> ContainedLoadingIndicator(Modifier.size(48.dp))
                }
            }
            Label(stringResource(R.string.share_format))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShareFormat.entries.forEach { f ->
                    FilterChip(selected = format == f, onClick = { format = f }, enabled = fitOf[f] == true, label = { Text(stringResource(FORMAT_LABELS.getValue(f))) })
                }
            }
            ShareFormat.entries.filter { fitOf[it] != true }.forEach { f ->
                val why = if (card.fits(f)) stringResource(R.string.share_format_long) else stringResource(R.string.share_format_full, card.rows.size, f.maxRows)
                Text("${stringResource(FORMAT_LABELS.getValue(f))}: $why", style = Swiss.caption, color = c.secondary)
            }
            Segmented(listOf(false to stringResource(R.string.theme_light), true to stringResource(R.string.theme_dark)), dark, { dark = it })
            Label(stringResource(R.string.share_fields))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SHARE_FIELDS.forEach { f -> FilterChip(selected = f in fields, onClick = { pick(f, f !in fields) }, label = { Text(stringResource(FIELD_LABELS.getValue(f))) }) }
            }
            Text(stringResource(R.string.share_link_whole), style = Swiss.caption, color = c.secondary)
            SwitchRow(stringResource(R.string.share_link), linkOn && link?.fits == true, link?.fits == true) { linkOn = it }
            val linkReason = source.noLink ?: R.string.share_too_long.takeIf { link?.fits == false }
            linkReason?.let { Text(stringResource(it), style = Swiss.caption, color = c.secondary) }
            SwitchRow(stringResource(R.string.share_image), imageOk, fits && !failed) { imageOn = it }

            Button(onClick = {
                done(runCatching { ShareOut.send(ctx, text, bitmap?.let { ShareOut.png(ctx, it, cardFileName(card.title, format)) }, "image/png") }.isSuccess)
            }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = Swiss.primaryHeight)) {
                Text(stringResource(R.string.share_action), style = Swiss.row)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { done(ShareOut.copy(ctx, text)) }) { Text(stringResource(R.string.share_copy_text)) }
                if (url != null) OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { done(ShareOut.copy(ctx, url)) }) { Text(stringResource(R.string.share_copy_link)) }
                if (bitmap != null) OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = {
                    val ok = ShareOut.savePicture(ctx, bitmap, cardFileName(card.title, format))
                    done(ok, resources.getString(if (ok) R.string.share_image_saved else R.string.share_save_failed))
                }) { Text(stringResource(R.string.share_save_image)) }
                // Past the budget a recipe goes as the recipe file of the existing export (the recipe only).
                if (link?.fits == false && doc.kind != "brew") OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = {
                    done(runCatching {
                        val raw = shareFileJson(doc)
                        ShareOut.send(ctx, null, ShareOut.cacheFile(ctx, cardFileName(card.title, format).removeSuffix("-${format.id}.png") + ".json") { it.write(raw.toByteArray()) }, "application/json")
                    }.isSuccess)
                }) { Text(stringResource(R.string.share_share_file)) }
            }
            message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Swiss.caption, color = c.secondary) }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Swiss.hit), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Switch(checked, onChange, enabled = enabled)
        Text(label, style = Swiss.body, color = LocalSwiss.current.ink)
    }
}

/** A journal entry: its snapshot and the picked parts; without a brew record only the card and text (Link off and disabled). */
fun entryShareSource(state: AppState, e: app.coffeecalc.domain.JournalEntry): ShareSource {
    val grinders = state.catalog.grind.grinders
    val parts = e.shareParts(grinders, e.beanId?.let { state.bean(it)?.roaster })
    val snap = e.brewSnapshot
    return if (snap == null) ShareSource(R.string.share_no_record) { f ->
        app.coffeecalc.domain.legacyCardDoc(e, state.catalog.brew.methods.firstOrNull { it.id == e.method }, parts, f)
    } else ShareSource { f ->
        app.coffeecalc.domain.brewDoc(snap, snap.recipe.id.takeIf { id -> state.catalog.brew.recipes.any { it.id == id } }, parts, f)
    }
}
