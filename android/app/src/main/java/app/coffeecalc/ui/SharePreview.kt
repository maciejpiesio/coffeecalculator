package app.coffeecalc.ui

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.BrewSnapshot
import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.domain.Mode
import app.coffeecalc.domain.REC_TASTE
import app.coffeecalc.domain.ShareGrinder
import app.coffeecalc.domain.ShareWater
import app.coffeecalc.domain.brewCup
import app.coffeecalc.domain.exceedsCapacity
import app.coffeecalc.domain.capacityLimit
import app.coffeecalc.domain.dec
import app.coffeecalc.domain.fmtMass
import app.coffeecalc.domain.fmtTemp
import app.coffeecalc.domain.fmtTime
import app.coffeecalc.domain.readShare
import app.coffeecalc.domain.resolveShare
import app.coffeecalc.domain.savedRecipe
import app.coffeecalc.domain.showName
import app.coffeecalc.feedback.rememberFeedback

/**
 * A received share link (SHARE-005, spec 5): read, shown as data, stored only on Save. Opening it never starts a session, a sound
 * or a vibration and never writes Last or Recent; a running session is not touched.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SharePreview(state: AppState, link: String, onBack: () -> Unit, onClose: () -> Unit, onOpenRecipe: (String) -> Unit,
                 onOpenBrew: (BrewSnapshot) -> Unit, onWater: () -> Unit) {
    val c = LocalSwiss.current
    val l = lang()
    val u = state.units
    val ctx = LocalContext.current
    val fb = rememberFeedback()
    val methods = state.catalog.brew.methods
    // The reason goes to the developer log, never on screen; no payload is logged.
    val read = remember(link) { readShare(link, methods).also { if (it.outcome != "ok") Log.i("Dial", "share link refused: ${it.outcome} ${it.reason ?: ""}") } }
    var savedId by rememberSaveable(link) { mutableStateOf<String?>(null) }
    var failed by rememberSaveable(link) { mutableStateOf<Int?>(null) }
    var addBean by rememberSaveable(link) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().heightIn(min = Swiss.bar).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(R.drawable.ic_sp_back), stringResource(R.string.back), tint = c.ink) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = edge()).windowInsetsPadding(WindowInsets.navigationBars),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val doc = read.doc
            if (doc == null) {
                // One message, nothing stored, one action: Close goes to Brew home.
                Text(when (read.outcome) {
                    "empty" -> stringResource(R.string.share_err_empty)
                    "too-large" -> stringResource(R.string.share_err_too_large)
                    "newer" -> stringResource(R.string.share_err_newer, read.version ?: 0)
                    "unsupported" -> stringResource(R.string.share_err_unsupported)
                    else -> stringResource(R.string.share_err_invalid)
                }, Modifier.padding(vertical = 24.dp), style = Swiss.action, color = c.ink)
                Button(onClick = onClose, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = Swiss.primaryHeight)) { Text(stringResource(R.string.close), style = Swiss.row) }
                return@Column
            }
            val r = doc.content
            val recipe = remember(doc) { r.toRecipe("shared") }
            val method = methods.first { it.id == r.method }
            val match = resolveShare(doc, state.mine.toList(), state.catalog.brew.recipes)
            val catalog = match.match == "catalog"

            Label(stringResource(when (doc.kind) { "brew" -> R.string.share_kind_brew; "roaster" -> R.string.share_kind_roaster; else -> R.string.share_kind_recipe }), color = c.secondary)
            if (!catalog) Badge(stringResource(R.string.share_badge))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MethodIcon(method.icon, Modifier.size(Swiss.methodIcon))
                Text(method.name.of(l), style = Swiss.method, color = c.ink)
            }
            Text(r.name.of(l), style = Swiss.recipe, color = c.ink)

            // Brew: the stored masses and cup (no calc, scaleTo or planBrew); recipe: the recipe's own numbers.
            val snap = doc.snapshot
            val cup = snap?.cup?.toDouble() ?: brewCup(recipe, Mode.DOSE, r.dose, r.water / r.dose, method.absorption).beverage
            val yieldBased = snap?.method?.yieldBased ?: method.yieldBased
            Section {
                SumRow(stringResource(R.string.coffee), fmtMass(r.dose, u))
                SumRow(stringResource(if (yieldBased) R.string.yield_out else R.string.water_in), fmtMass(r.water, u))
                r.ice?.let { SumRow(if (l == "pl") "Lód" else "Ice", fmtMass(it, u)) }
                r.bypass?.let { SumRow("Bypass", fmtMass(it, u)) }
                if (!yieldBased) SumRow(stringResource(R.string.share_cup), fmtMass(cup, u))
                SumRow(stringResource(R.string.ratio), "1:" + dec(snap?.ratio ?: (r.water / r.dose), 1, l))
                SumRow(stringResource(R.string.temp), fmtTemp(r.tempC, u))
                SumRow(stringResource(R.string.grind), "${r.grindUm[0]}–${r.grindUm[1]} µm")
                SumRow(stringResource(R.string.time), fmtTime(r.timeSec))
            }
            // The warnings the recipe screen would show, with the same copy.
            val warnings = listOfNotNull(
                stringResource(R.string.capacity, fmtMass(capacityLimit(recipe) ?: 0.0, u)).takeIf { exceedsCapacity(recipe, r.water) },
                stringResource(R.string.out_of_range).takeIf { r.dose < (r.minDose ?: 0.0) || r.dose > (r.maxDose ?: Double.MAX_VALUE) },
                invertedWarning(r.inverted)?.let { stringResource(it) },
            )
            warnings.forEach { Text(it, style = Swiss.caption, color = c.accent) }

            // Suggestions are text: nothing is preselected or applied.
            @Composable fun grinderLine(g: ShareGrinder) {
                val known = g.model?.let { m -> state.catalog.grind.grinders.firstOrNull { it.id == m } }
                val name = g.name ?: known?.name
                SumRow(stringResource(R.string.grinder), listOfNotNull(name?.showName(), g.setting).joinToString(" · ").ifEmpty { "—" },
                    note = known?.takeIf { it.id in state.grinders }?.let { stringResource(R.string.share_your_grinder, it.name.showName()) })
            }
            @Composable fun waterLine(w: ShareWater) {
                SumRow(stringResource(R.string.share_water_profile), "${w.name} · GH ${dec(w.gh, 1, l)} · KH ${dec(w.kh, 1, l)} ppm", note = w.note)
                val builtin = w.builtin?.takeIf { id -> state.waterEnabled && state.catalog.water.recipes.any { it.id == id } }
                if (builtin != null) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { state.updateWaterPick(builtin); onWater() }) {
                    Text(stringResource(R.string.share_show_water))
                }
            }
            @Composable fun link(url: String) = TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }) { Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis) }

            if (doc.kind == "brew") Section {
                doc.coffee?.name?.let { SumRow(stringResource(R.string.bean_label), it) }
                doc.coffee?.roaster?.let { SumRow(stringResource(R.string.share_roaster), it) }
                doc.grinder?.let { grinderLine(it) }
                doc.water?.let { waterLine(it) }
                doc.result?.rating?.let { SumRow(stringResource(R.string.share_rating), "$it/5") }
                doc.result?.taste?.takeIf { it.isNotEmpty() }?.let { t -> SumRow(stringResource(R.string.share_taste), t.joinToString(", ") { REC_TASTE[it]?.of(l) ?: it }) }
                doc.result?.note?.let { Text(it, style = Swiss.body, color = c.ink) }
            }
            doc.roaster?.let { ro ->
                Section {
                    SumRow(stringResource(R.string.share_roaster), ro.roaster.name)
                    ro.roaster.url?.let { link(it) }
                    SumRow(stringResource(R.string.bean_label), ro.coffee.name)
                    ro.coffee.origin?.let { SumRow(stringResource(R.string.share_origin), it) }
                    ro.coffee.process?.let { SumRow(stringResource(R.string.share_process), it) }
                    ro.coffee.flavorNotes?.takeIf { it.isNotEmpty() }?.let { SumRow(stringResource(R.string.share_notes), it.joinToString(", ")) }
                    SumRow(stringResource(R.string.share_revision, ro.revision), ro.updatedOn ?: "")
                    ro.grinders.orEmpty().forEach { grinderLine(it) }
                    ro.water?.let { waterLine(it) }
                    ro.sourceUrl?.let { link(it) }
                }
            }

            Section(stringResource(R.string.steps)) {
                r.steps.forEach { s ->
                    Row(Modifier.padding(vertical = 12.dp)) {
                        Text(fmtTime(s.at), Modifier.width(56.dp), style = Swiss.row, color = c.ink, softWrap = false)
                        Text(s.to?.let { fmtMass(it, u) } ?: "", Modifier.width(80.dp), style = Swiss.row, color = c.ink, softWrap = false)
                        Text(listOfNotNull(s.valve, s.tempC?.let { fmtTemp(it, u) }, s.text.of(l), s.durationSec?.let { "$it s" }).joinToString(" · "), style = Swiss.body, color = c.ink)
                    }
                    Hair()
                }
            }
            Section(stringResource(R.string.source)) {
                Text(listOf(r.source.author, r.source.title).filter { it.isNotEmpty() }.joinToString(" — "), style = Swiss.body, color = c.ink)
                if (r.source.url.startsWith("https://")) link(r.source.url)
            }

            // Actions. Save always writes a new own recipe; a second Save makes a second one.
            fun save() {
                val copy = savedRecipe(doc)
                if (!state.addMine(copy)) { failed = R.string.share_save_failed; fb(FeedbackEvent.REJECT); return }
                savedId = copy.id; failed = null; fb(FeedbackEvent.SAVE)
                // The coffee goes after the recipe; if it fails, the recipe stays and the error says so.
                if (doc.roaster != null && addBean && state.journalEnabled && !state.saveBean(doc.roaster.bean("bean-${java.util.UUID.randomUUID()}"))) failed = R.string.share_bean_failed
            }
            Spacer(Modifier.height(8.dp))
            val dup = state.mine.firstOrNull { it.id == match.id }?.takeIf { match.match == "duplicate" }
            dup?.let { Text(stringResource(R.string.share_duplicate, it.name.of(l)), style = Swiss.body, color = c.ink) }
            match.basedOn?.let { id -> state.catalog.brew.recipes.firstOrNull { it.id == id } }?.let {
                Text(stringResource(R.string.share_based_on, it.name.of(l)), style = Swiss.body, color = c.secondary)
            }
            if (doc.roaster != null && state.journalEnabled) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = Swiss.hit)) {
                Checkbox(addBean, { addBean = it })
                Text(stringResource(R.string.share_add_bean), style = Swiss.body, color = c.ink)
            }
            @Composable fun primary(text: String, onClick: () -> Unit) = Button(onClick = onClick, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = Swiss.primaryHeight)) { Text(text, style = Swiss.row) }
            @Composable fun secondary(text: String, onClick: () -> Unit) = OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(),
                onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = Swiss.hit)) { Text(text) }
            when {
                catalog -> primary(stringResource(R.string.share_open_recipe)) { onOpenRecipe(match.id!!) }
                snap != null -> {
                    primary(stringResource(R.string.share_open_brew)) { onOpenBrew(snap.copy(recipe = snap.recipe.copy(id = "shared", verified = false, verification = null))) }
                    secondary(stringResource(if (dup != null) R.string.share_save_copy else R.string.share_save), ::save)
                }
                dup != null -> {
                    primary(stringResource(R.string.share_open)) { onOpenRecipe(dup.id) }
                    secondary(stringResource(R.string.share_save_copy), ::save)
                }
                else -> primary(stringResource(R.string.share_save), ::save)
            }
            savedId?.let { id ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.share_saved), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = Swiss.body, color = c.accent)
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { onOpenRecipe(id) }) { Text(stringResource(R.string.share_open)) }
                }
            }
            failed?.let { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = c.accent) }
            Spacer(Modifier.height(24.dp))
        }
    }
}
