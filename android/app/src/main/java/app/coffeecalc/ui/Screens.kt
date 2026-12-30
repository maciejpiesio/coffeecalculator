@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import app.coffeecalc.domain.remapJournal
import app.coffeecalc.ThemeMode
import app.coffeecalc.Hardness
import app.coffeecalc.domain.JournalEntry
import app.coffeecalc.domain.HomeBean
import app.coffeecalc.domain.favoritesFirst
import app.coffeecalc.domain.HomeEntry
import app.coffeecalc.domain.HomeInput
import app.coffeecalc.domain.homeSections
import app.coffeecalc.domain.recentStart
import app.coffeecalc.domain.entryStart
import app.coffeecalc.domain.Units

import app.coffeecalc.domain.ListField
import app.coffeecalc.domain.grindSpan
import app.coffeecalc.domain.listParts
import app.coffeecalc.domain.grindLabel

import app.coffeecalc.domain.FeedbackEvent
import app.coffeecalc.feedback.rememberFeedback

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.Method
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.verificationOf
import app.coffeecalc.domain.Status
import app.coffeecalc.domain.fmtClock
import app.coffeecalc.domain.fmtMass
import app.coffeecalc.domain.fmtTime
import app.coffeecalc.domain.FileError
import app.coffeecalc.domain.importBeans
import app.coffeecalc.domain.exportFile
import app.coffeecalc.domain.imagesExportSize
import androidx.compose.material3.AlertDialog
import app.coffeecalc.domain.importJournal
import androidx.compose.runtime.saveable.rememberSaveable
import app.coffeecalc.domain.importRecipes
import app.coffeecalc.domain.json
import app.coffeecalc.domain.normalize
import app.coffeecalc.domain.num
import app.coffeecalc.domain.ratio
import app.coffeecalc.domain.search
import app.coffeecalc.timer.TimerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Recipes per method: catalog plus community (when on). */
private fun AppState.listOf(m: Method) = (catalog.brew.recipes + communityVisible).filter { it.method == m.id }

/** A running or paused session: one row that only brings the session back. */
@Composable
fun ResumeRow() {
    val s = TimerState.session ?: return
    val c = LocalSwiss.current
    val l = lang()
    LaunchedEffect(s.status) { while (TimerState.session?.status == Status.RUNNING) { TimerState.now = TimerState.clock(); kotlinx.coroutines.delay(1000) } }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow).clickable { TimerState.visible = true }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(12.dp).background(c.accent, CircleShape))
        Column(Modifier.weight(1f)) {
            Label(stringResource(when (s.status) { Status.DONE -> R.string.brew_done; Status.PAUSED -> R.string.paused; else -> R.string.resume_brew }), color = c.accent)
            Text(s.recipe.name.of(l), style = Swiss.row, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(fmtClock(s.planMs(TimerState.now)), style = Swiss.row, color = c.ink)
        Icon(painterResource(R.drawable.ic_sp_chevron), null, tint = c.ink)
    }
    Rule()
}

/** Gear row shared by My gear and the full catalogue: icon 26, name, tabular count, chevron 20; one target read as one phrase. */
@Composable
private fun MethodRow(m: Method, count: Int, onClick: () -> Unit) {
    val c = LocalSwiss.current
    val name = m.name.of(lang())
    val phrase = "$name, ${pluralStringResource(R.plurals.recipes_n, count, count)}"
    val go = onClick
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow).clickable(onClick = onClick).clearAndSetSemantics { contentDescription = phrase; role = Role.Button; onClick { go(); true } }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MethodIcon(m.icon, Modifier.size(Swiss.methodIcon))
            Text(name, Modifier.weight(1f).padding(start = 12.dp), style = Swiss.method, color = c.ink)
            Text(count.toString(), Modifier.padding(start = 12.dp), style = Swiss.counter, color = c.secondary)
            Icon(painterResource(R.drawable.ic_sp_chevron), null, Modifier.padding(start = 12.dp).size(20.dp), tint = c.ink)
        }
        Hair()
    }
}

/** Title, author, ratio and time; the star is a separate target. */
@Composable
fun RecipeRow(r: Recipe, state: AppState, onOpen: (String) -> Unit, showMethod: Boolean = false, outside: Boolean = false, summary: Boolean = false, trailing: (@Composable () -> Unit)? = null) {
    val fb = rememberFeedback()
    val c = LocalSwiss.current
    val l = lang()
    val fav = state.isFavorite(r.id)
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { onOpen(r.id) }.padding(vertical = 12.dp)) {
                Text((if (showMethod) state.catalog.method(r.method).name.of(l) + " · " else "") + r.name.of(l), style = Swiss.row, color = c.ink)
                if (r.source.author.isNotEmpty()) Text(r.source.author, style = Swiss.caption, color = c.secondary)
                val line = listLine(r, state, l)
                if (line.isNotEmpty()) Text(line, style = Swiss.caption.copy(fontFeatureSettings = "tnum"), color = c.secondary)
                // A method's recipe list only: at most two lines of the catalog description.
                if (summary) state.descriptions.of(r.id, l)?.let { Text(it, Modifier.padding(top = 2.dp), style = Swiss.caption, color = c.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RecipeBadge(r)
                    if (outside) Badge(stringResource(R.string.outside_gear))
                }
            }
            if (trailing != null) trailing()
            else IconButton(onClick = { state.toggleFavorite(r.id); fb(if (state.isFavorite(r.id)) FeedbackEvent.ON else FeedbackEvent.OFF) }, shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(Swiss.hit).semantics { stateDescription = if (fav) "★" else "☆" }) {
                Icon(painterResource(if (fav) R.drawable.ic_star_filled else R.drawable.ic_sp_star),
                    stringResource(if (fav) R.string.remove_favorite else R.string.add_favorite) + ": " + r.name.of(l), tint = if (fav) c.accent else c.ink)
            }
        }
        Hair()
    }
}

private fun LazyListScope.grouped(state: AppState, list: List<Method>, l: String, onMethod: (Method) -> Unit) {
    state.catalog.brew.groups.filter { g -> list.any { it.group == g.id } }.forEachIndexed { gi, g ->
        val inGroup = list.filter { it.group == g.id }
        // A group with one method of the same name (OXO) needs no separate heading.
        val same = inGroup.size == 1 && (inGroup[0].id == g.id || normalize(inGroup[0].name.of(l)).startsWith(normalize(g.name.of(l))))
        if (!same) item("group-${g.id}") { Label(g.name.of(l), Modifier.padding(top = if (gi == 0) 0.dp else 24.dp, bottom = 8.dp), color = LocalSwiss.current.secondary) }
        items(inGroup, key = { "method-${it.id}" }) { m -> MethodRow(m, state.listOf(m).size) { onMethod(m) } }
    }
}

/** Recent / best card: label, device, recipe and a third line on their own lines, never cut; one target, arrow centred on the block. */
@Composable
private fun HomeCard(label: String, labelColor: androidx.compose.ui.graphics.Color, method: String, title: String, third: String, primary: Boolean, onClick: () -> Unit) {
    val c = LocalSwiss.current
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(label, Modifier.padding(bottom = 6.dp), color = labelColor, style = Swiss.section)
                Text(method, style = Swiss.recentMethod, color = c.secondary)
                Text(title, style = Swiss.recentTitle, color = c.ink)
                if (third.isNotBlank()) Text(third, style = Swiss.summaryKey.copy(fontFeatureSettings = "tnum"), color = c.secondary)
            }
            // One red action per screen: only Recent's arrow is filled.
            val circle = if (primary) Modifier.background(c.button, CircleShape) else Modifier.border(1.dp, c.ink, CircleShape)
            Box(Modifier.padding(start = 12.dp).size(48.dp).then(circle), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_sp_arrow), null, tint = if (primary) c.onButton else c.ink)
            }
        }
        Rule()
    }
}

/** Home favourites disclosure: section label, tabular count and a chevron (down closed, up open); one focus stop. */
@Composable
private fun FavoritesHeader(count: Int, open: Boolean, onToggle: () -> Unit) {
    val c = LocalSwiss.current
    val label = stringResource(R.string.favorites)
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    val action = stringResource(if (open) R.string.favorites_hide else R.string.favorites_show)
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onToggle)
            .clearAndSetSemantics { contentDescription = "$label, $count"; stateDescription = state; role = Role.Button; onClick(action) { onToggle(); true } },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(label, Modifier.weight(1f), style = Swiss.section)
        Text(count.toString(), Modifier.padding(start = 12.dp), style = Swiss.counter, color = c.secondary)
        Icon(painterResource(R.drawable.ic_sp_chevron), null, Modifier.padding(start = 12.dp).size(20.dp).rotate(if (open) -90f else 90f), tint = c.ink)
    }
}

@Composable
fun BrewScreen(state: AppState, list: LazyListState, onOpen: (String, Boolean) -> Unit, onRepeat: (JournalEntry) -> Unit, onMethod: (Method) -> Unit, onAll: () -> Unit, onSettings: () -> Unit) {
    val l = lang()
    val c = LocalSwiss.current
    // My gear: the user's order (if any), then the hidden filter.
    val visible = state.gear.filter { it.id !in state.hiddenMethods }
    val personal = state.hiddenMethods.isNotEmpty() || state.gearOrder != null
    val recent = state.last?.let { state.available(it.recipeId) }
    // Returning user (UX-002): active brew (ResumeRow), last brew, best for the bean in use, favourites, gear, catalogue.
    val sections = homeSections(HomeInput(
        active = TimerState.session != null, journal = state.journalEnabled, recent = recent?.id, recentStart = recent?.let { r -> state.last?.let { recentStart(it, r) } }, personal = personal,
        entries = state.journal.map { HomeEntry(it.id, it.recipeId, it.brewedAt, it.beanId, it.rating, it.brewSnapshot != null, state.available(it.recipeId) != null, entryStart(it.brewSnapshot)) },
        beans = state.beans.map { HomeBean(it.id, it.finished, it.archived) }, favorites = state.favorites.filter { state.available(it) != null },
    ))
    val lastSec = sections.firstOrNull { it.kind == "last" }
    val bestSec = sections.firstOrNull { it.kind == "best" }
    val favSec = sections.firstOrNull { it.kind == "favorites" }
    val entryOf = { id: String? -> state.journal.firstOrNull { it.id == id } }
    // Favourites start collapsed on every app start; only rotation and config changes keep the state.
    var favOpen by rememberSaveable { mutableStateOf(false) }
    TabScaffold { mod ->
        LazyColumn(mod, state = list) {
            item("resume") { ResumeRow() }
            item("title") { ScreenTitle(stringResource(R.string.brew)) }
            if (lastSec != null) item("recent") {
                val e = entryOf(lastSec.entry)
                val r = state.available(lastSec.recipe!!)
                // One target, three lines never cut: device, recipe, author. A journal entry opens its exact Repeat (Start is the second tap).
                HomeCard(stringResource(R.string.recent), c.accent, state.catalog.method(e?.method ?: r!!.method).name.of(l), e?.recipeName?.of(l) ?: r!!.name.of(l),
                    e?.brewSnapshot?.recipe?.source?.author ?: r?.source?.author ?: "", primary = true) { if (e != null) onRepeat(e) else onOpen(lastSec.recipe, true) }
            }
            if (bestSec != null) item("best") {
                val e = entryOf(bestSec.entry)!!
                val bean = state.beans.firstOrNull { it.id == bestSec.bean }?.name ?: ""
                HomeCard(stringResource(R.string.home_best), c.ink, state.catalog.method(e.method).name.of(l), e.recipeName.of(l), "$bean  ${e.rating}/5", primary = false) { onRepeat(e) }
            }
            if (favSec != null) {
                val favIds = favSec.ids!!
                item("favorites") { FavoritesHeader(favIds.size, favOpen) { favOpen = !favOpen } }
                if (favOpen) items(favIds, key = { "fav-$it" }) { id -> state.available(id)?.let { r -> RecipeRow(r, state, { onOpen(it, false) }, showMethod = true, outside = r.method in state.hiddenMethods) } }
            }
            item("gear") { Label(stringResource(R.string.my_gear), Modifier.padding(top = 24.dp, bottom = 8.dp), style = Swiss.section) }
            val open = { m: Method -> state.listOf(m).let { if (it.size == 1) onOpen(it[0].id, false) else onMethod(m) } }
            when {
                visible.isEmpty() -> item("choose") {
                    Row(Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow).clickable(onClick = onSettings), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.choose_gear), Modifier.weight(1f), style = Swiss.row, color = c.ink)
                        Icon(painterResource(R.drawable.ic_sp_chevron), null, tint = c.ink)
                    }
                }
                personal -> items(visible, key = { "method-${it.id}" }) { m -> MethodRow(m, state.listOf(m).size) { open(m) } }
                else -> grouped(state, visible, l, open)
            }
            if (personal) item("all") {
                TextButton(colors = inkText(), onClick = onAll, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(R.string.all_methods), style = Swiss.row.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c.ink)
                    Spacer(Modifier.width(8.dp)); Icon(painterResource(R.drawable.ic_sp_arrow), null, tint = c.ink, modifier = Modifier.size(20.dp))
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
internal fun SubScreen(title: String, onBack: () -> Unit, list: LazyListState, content: LazyListScope.() -> Unit) {
    TabScaffold { mod ->
        LazyColumn(mod, state = list) {
            item {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes(), modifier = Modifier.padding(start = 0.dp)) {
                    Icon(painterResource(R.drawable.ic_sp_back), stringResource(R.string.back), tint = LocalSwiss.current.ink)
                }
                ScreenTitle(title)
            }
            content()
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun MethodScreen(state: AppState, id: String, list: LazyListState, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val m = state.catalog.brew.methods.firstOrNull { it.id == id } ?: return
    SubScreen(m.name.of(lang()), onBack, list) {
        items(favoritesFirst(state.listOf(m), state.favorites) { it.id }, key = { "recipe-${it.id}" }) { r -> RecipeRow(r, state, onOpen, summary = true) }
    }
}

@Composable
fun AllMethodsScreen(state: AppState, list: LazyListState, onBack: () -> Unit, onMethod: (Method) -> Unit, onOpen: (String) -> Unit) {
    val l = lang()
    SubScreen(stringResource(R.string.all_methods), onBack, list) {
        grouped(state, state.catalog.brew.methods, l) { m -> state.listOf(m).let { if (it.size == 1) onOpen(it[0].id) else onMethod(m) } }
    }
}

/** Local search: catalog, my recipes and enabled community recipes. Back closes it first. */
@Composable
fun SearchScreen(state: AppState, query: String, onQuery: (String) -> Unit, list: LazyListState, onClose: () -> Unit, onOpen: (String) -> Unit) {
    val c = LocalSwiss.current
    val results = remember(query, state.mine.size, state.communityVisible.size) {
        search(query, state.catalog.brew.recipes + state.mine + state.communityVisible, state.catalog.brew.methods)
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(Swiss.bar).padding(start = edge(), end = edge() - 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_sp_search), null, tint = c.ink)
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                val hint = stringResource(R.string.search_hint)
                // The placeholder sits inside the field, so TalkBack reads it as the field's hint, not "Edit box" (A8).
                BasicTextField(query, onQuery, Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true, textStyle = Swiss.row.copy(color = c.ink), cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    decorationBox = { field ->
                        Box {
                            if (query.isEmpty()) Text(hint, style = Swiss.row.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = c.secondary)
                            field()
                        }
                    })
            }
            IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(R.drawable.ic_sp_close), stringResource(R.string.close_search), tint = c.ink) }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = edge()), state = list) {
            item { Rule() }
            if (query.isNotBlank() && results.isEmpty()) item {
                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(stringResource(R.string.no_results), Modifier.padding(vertical = 16.dp), style = Swiss.body, color = c.ink)
                    OutlinedButton(colors = inkOutlined(), onClick = { onQuery("") }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.clear)) }
                }
            }
            items(results, key = { "r-${it.id}" }) { r -> RecipeRow(r, state, onOpen, showMethod = true, outside = r.method in state.hiddenMethods) }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun MineScreen(state: AppState, onOpen: (String) -> Unit, onPreview: (String) -> Unit = {}, onSearch: () -> Unit) {
    var sharing by remember { mutableStateOf<app.coffeecalc.domain.Recipe?>(null) }
    sharing?.let { r -> ShareSheet(state, ShareSource { app.coffeecalc.domain.recipeDoc(r, null) }) { sharing = null } }
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val c = LocalSwiss.current
    val l = lang()
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // File IO runs off the main thread; the loading indicator shows while it works.
    val fb = rememberFeedback()
    fun work(ok: String, fail: String, onFail: () -> Unit = {}, block: suspend () -> String?) = scope.launch {
        busy = true
        message = runCatching { withContext(Dispatchers.IO) { block() } ?: ok }.getOrElse { e ->
            onFail()
            if (e is FileError && e.reason == "newer")
                if (l == "pl") "Plik z nowszej wersji Dial (format ${e.version}). Zaktualizuj aplikację. Nic nie zmieniono."
                else "This file is from a newer Dial (format ${e.version}). Update the app. Nothing was changed."
            else fail
        }
        busy = false
    }
    var withImages by remember { mutableStateOf(false) }
    var askExport by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work(if (l == "pl") "Wyeksportowano" else "Exported", if (l == "pl") "Błąd eksportu" else "Export failed") {
            // Images only when the user switched them on after seeing the size; otherwise the file says they are not included.
            val beans = state.beans.toList()
            val bytes = if (withImages) beans.mapNotNull { it.image }.mapNotNull { i -> state.imageBytes(i.id)?.let { i.id to it } }.toMap() else null
            val raw = json.encodeToString(exportFile(state.mine.toList(), state.journal.toList(), beans, bytes, state.waterProfiles.toList(), state.grinderInstances.toList()))
            requireNotNull(ctx.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(raw) }
            null
        }
    }
    // STATS-005: read-only spreadsheets next to the JSON backup; each file on its own through the system picker.
    var csvKind by rememberSaveable { mutableStateOf("journal") }
    val csvExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) work(if (l == "pl") "Wyeksportowano" else "Exported", if (l == "pl") "Błąd eksportu" else "Export failed") {
            val tz = java.time.ZoneId.systemDefault().id
            val (entries, beans) = withContext(Dispatchers.Main) { state.journal.toList() to state.beans.toList() }
            val grinders = state.catalog.grind.grinders
            val text = when (csvKind) {
                "history" -> app.coffeecalc.domain.historyCsv(entries, beans, grinders, tz)
                "beans" -> app.coffeecalc.domain.beansCsv(beans, entries)
                "grinder-observations" -> app.coffeecalc.domain.grinderCsv(entries, beans, grinders, withContext(Dispatchers.Main) { state.grinderInstances.toList() }, tz)
                else -> app.coffeecalc.domain.journalCsv(entries, tz)
            }
            requireNotNull(ctx.contentResolver.openOutputStream(uri)).use { it.write(text.toByteArray(Charsets.UTF_8)) }
            null
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // save once the store committed a complete import; a refused file or write rejects; only duplicates: quiet.
        if (uri != null) work(if (l == "pl") "Zaimportowano" else "Imported", if (l == "pl") "Błąd importu" else "Import failed", { fb(FeedbackEvent.REJECT) }) {
            val raw = requireNotNull(ctx.contentResolver.openInputStream(uri)).bufferedReader().use { it.readText() }
            // A dial-roaster file opens the share preview (Save there); any other file goes through the recipe-file import, unchanged.
            app.coffeecalc.domain.readRoasterFile(raw, state.catalog.brew.methods)?.let { read ->
                return@work withContext(Dispatchers.Main) {
                    if (read.doc != null) { onPreview(app.coffeecalc.domain.shareLink(read.doc).url); "" }
                    else { fb(FeedbackEvent.REJECT); resources.getString(when (read.outcome) { "newer" -> R.string.share_err_newer; "too-large" -> R.string.share_err_too_large; else -> R.string.share_err_invalid }, read.version ?: 0) }
                }
            }
            // Merge against the latest state: an edit made while the file was read must survive.
            withContext(Dispatchers.Main) {
                val before = state.mine.size
                val merged = importRecipes(raw, state.mine.toList(), state.catalog.brew.methods, state.catalog.brew.recipes)
                val journal = importJournal(raw, state.journal.toList())
                val beans = importBeans(raw, state.beans.toList(), state.deletedBeanIds, state.localImages)
                val water = app.coffeecalc.domain.importWater(raw, state.waterProfiles.toList())
                val grinders = app.coffeecalc.domain.importGrinders(raw, state.grinderInstances.toList())
                val grindersChanged = grinders.instances.count { it !in state.grinderInstances }
                check(state.importData(merged, grinders.remapJournal(journal.entries, state.journal.map { it.id }.toSet()), beans.beans, beans.imageData, water.profiles, grinders.instances))
                if (merged.size > before || journal.added > 0 || beans.added > 0 || beans.eventsAdded > 0 || water.added + water.replaced > 0 || grindersChanged > 0) fb(FeedbackEvent.SAVE)
                // Image loss is never silent: beans kept without their picture are counted.
                (listOfNotNull(resources.getString(R.string.journal_imported, journal.added, journal.rejected), resources.getString(R.string.beans_imported, beans.added, beans.rejected),
                    beans.eventsAdded.takeIf { it > 0 }?.let { resources.getString(R.string.beans_events_added, it) },
                    beans.imagesMissing.takeIf { it > 0 }?.let { resources.getString(R.string.beans_images_missing, it) },
                    (water.added + water.replaced + water.rejected).takeIf { it > 0 }?.let { resources.getString(R.string.water_imported, water.added + water.replaced, water.rejected) },
                    (grindersChanged + grinders.rejected).takeIf { it > 0 }?.let { resources.getString(R.string.grinders_imported, grindersChanged, grinders.rejected) }) +
                    // Conflicting imported calibrations are retained under new revisions; the summary identifies the conflict.
                    grinders.conflicts.map { k -> resources.getString(R.string.import_grinder_conflict, grinders.instances.firstOrNull { it.id == k.id }?.name ?: k.id, k.rev) }).joinToString(" · ")
            }
        }
    }
    if (askExport) AlertDialog(
        onDismissRequest = { askExport = false },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.export_images_off), style = Swiss.body)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(withImages, { withImages = it })
                    Text(stringResource(R.string.export_images_on, fmtBytes(imagesExportSize(state.beans.toList()))), style = Swiss.body)
                }
            }
        },
        confirmButton = { TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { askExport = false; export.launch("coffee-recipes.json") }) { Text(stringResource(R.string.export_go)) } },
        dismissButton = { TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { askExport = false }) { Text(stringResource(R.string.close)) } },
    )
    // Favourites are ids; a deleted copy or a switched-off community recipe is skipped (no dead links).
    val favorites = state.favorites.mapNotNull { state.available(it) }
    TabScaffold { mod ->
        LazyColumn(mod) {
            item { ResumeRow() }
            item { ScreenTitle(stringResource(R.string.mine)) }
            item { Label(stringResource(R.string.favorites), Modifier.padding(top = 24.dp, bottom = 8.dp)) }
            if (favorites.isEmpty()) item {
                Text(stringResource(R.string.no_favorites), style = Swiss.body, color = c.secondary)
                TextButton(colors = inkText(), onClick = onSearch, shapes = ButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_sp_search), null, Modifier.size(20.dp), tint = c.ink); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.find_recipe), style = Swiss.row, color = c.ink)
                }
            }
            items(favorites, key = { "fav-${it.id}" }) { r -> RecipeRow(r, state, onOpen, showMethod = true) }
            item { Rule(Modifier.padding(top = 24.dp)) }
            item {
                Label(stringResource(R.string.own_recipes), Modifier.padding(top = 24.dp, bottom = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), enabled = !busy && (state.mine.isNotEmpty() || state.journal.isNotEmpty() || state.beans.isNotEmpty() || state.waterProfiles.isNotEmpty() || state.grinderInstances.isNotEmpty()), onClick = {
                        if (state.beans.any { it.image != null }) askExport = true else { withImages = false; export.launch("coffee-recipes.json") }
                    }) { Text(if (l == "pl") "Eksport JSON" else "Export JSON") }
                    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), enabled = !busy, onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Import JSON") }
                }
                Text(stringResource(R.string.stats_export_backup), style = Swiss.caption, color = c.secondary)
                Label(stringResource(R.string.stats_export_sheets), Modifier.padding(top = 16.dp, bottom = 4.dp))
                Text(stringResource(R.string.stats_export_readonly), style = Swiss.caption, color = c.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((kind, label) in listOf("journal" to R.string.csv_journal, "history" to R.string.csv_history, "beans" to R.string.csv_beans,
                        "grinder-observations" to R.string.csv_grinder)) {
                        OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), enabled = !busy && (if (kind == "beans") state.beans.isNotEmpty() else state.journal.isNotEmpty()),
                            onClick = { csvKind = kind; csvExport.launch(app.coffeecalc.domain.csvName(kind, System.currentTimeMillis(), java.time.ZoneId.systemDefault().id)) }) { Text(stringResource(label)) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (busy) ContainedLoadingIndicator(Modifier.size(40.dp))
                    Text(if (busy) stringResource(R.string.working) else message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = c.secondary)
                }
                if (state.storageError) Text(if (l == "pl") "Błąd odczytu lub zapisu danych" else "Data read or write failed", color = c.accent)
            }
            if (state.mine.isEmpty()) item { Text(stringResource(R.string.no_mine), Modifier.padding(top = 8.dp), style = Swiss.body, color = c.secondary) }
            items(state.mine.toList(), key = { it.id }) { r ->
                RecipeRow(r, state, onOpen) {
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { sharing = r }) { Text(stringResource(R.string.share)) }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { state.removeMine(r) }) { Text(stringResource(R.string.delete)) }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun JournalScreen(state: AppState, onBean: (String) -> Unit, onStats: () -> Unit = {}, onRepeat: (JournalEntry, Boolean) -> Unit) {
    val c = LocalSwiss.current
    var expandedJournal by rememberSaveable { mutableStateOf<String?>(null) }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val pair = selected.mapNotNull { id -> state.journal.firstOrNull { it.id == id } }.sortedBy { it.brewedAt }
    androidx.activity.compose.BackHandler(enabled = comparing) { comparing = false; selected = arrayListOf() }
    TabScaffold { mod ->
        LazyColumn(mod) {
            item { ResumeRow() }
            item { ScreenTitle(stringResource(R.string.journal)) }
            // Statistics: optional, only once there is a brew; the journal works the same without ever opening it.
            if (state.journal.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow).clickable(role = Role.Button, onClick = onStats).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.stats), Modifier.weight(1f), style = Swiss.method, color = c.ink)
                    Icon(painterResource(R.drawable.ic_sp_chevron), null, Modifier.size(20.dp), tint = c.ink)
                }
                Hair()
            }
            item { BeansSection(state, onBean) }
            item {
                if (state.journal.size >= 2 || comparing) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                    comparing = !comparing; selected = arrayListOf(); expandedJournal = null
                }) { Text(stringResource(if (comparing) R.string.journal_cancel_compare else R.string.journal_compare)) }
                if (comparing && pair.size < 2) Text(stringResource(R.string.journal_select_two, pair.size), style = Swiss.body)
            }
            if (comparing && pair.size == 2) item {
                PairCompareView(state, pair[0], pair[1])
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                    comparing = false; selected = arrayListOf()
                }) { Text(stringResource(R.string.back)) }
            }
            if (state.journal.isEmpty()) item { Text(stringResource(R.string.journal_empty), style = Swiss.body, color = c.secondary) }
            if (!comparing || pair.size < 2) items(state.journal.toList(), key = { "journal-${it.id}" }) { entry ->
                JournalRow(state, entry, !comparing && expandedJournal == entry.id,
                    onToggle = {
                        if (comparing) selected = ArrayList(if (entry.id in selected) selected - entry.id else selected + entry.id)
                        else expandedJournal = if (expandedJournal == entry.id) null else entry.id
                    }, selected = entry.id in selected, selecting = comparing,
                    onClose = { expandedJournal = null }, onRepeat = { change -> onRepeat(entry, change) }, onRepeatOther = { onRepeat(it, false) })
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** Settings index: one 64 dp row per page with its current values; the controls live on the pages (same as before, grouped). */
@Composable
fun SettingsScreen(state: AppState, onOnboarding: () -> Unit, onPage: (String) -> Unit) {
    val c = LocalSwiss.current
    val l = lang()
    TabScaffold { mod ->
        Column(mod.verticalScroll(rememberScrollState())) {
            ResumeRow()
            ScreenTitle(stringResource(R.string.settings))
            Rule()
            for ((id, title, summary) in settingsPages(state, l)) {
                Row(Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow).clickable(role = Role.Button) { onPage(id) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = Swiss.method, color = c.ink)
                        if (summary.isNotEmpty()) Text(summary, style = Swiss.caption, color = c.secondary)
                    }
                    Icon(painterResource(R.drawable.ic_sp_chevron), null, Modifier.size(20.dp), tint = c.ink)
                }
                Hair()
            }
            OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = onOnboarding, modifier = Modifier.padding(top = 24.dp, bottom = 48.dp)) { Text(stringResource(R.string.show_onboarding)) }
        }
    }
}

/** id, title, one-line summary of the current values. */
@Composable
private fun settingsPages(state: AppState, l: String): List<Triple<String, String, String>> {
    val on = stringResource(R.string.on); val off = stringResource(R.string.off)
    val theme = stringResource(when (state.themeMode) { ThemeMode.SYSTEM -> R.string.system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark })
    val palette = if (state.palette == "swiss") stringResource(R.string.palette_swiss) else Palettes[state.palette]?.name ?: state.palette
    val fields = ListField.entries.filter { it in state.listFields }.map { stringResource(listFieldName(it)) }
    val p = state.feedback
    val sound = listOfNotNull(stringResource(R.string.fb_touch).takeIf { p.touchHaptics }, stringResource(R.string.fb_ui_sounds).takeIf { p.uiSounds },
        stringResource(R.string.fb_brew_sounds).takeIf { p.brewSounds }, stringResource(R.string.fb_brew_vibration).takeIf { p.brewVibration })
    val owned = state.grinders.mapNotNull { state.grinderName(it) }
    val grinder = if (owned.size > 2) stringResource(R.string.grinders_count, owned.size) else owned.joinToString(", ")
    val recipeGrinder = state.grinderDefault?.let { state.grinderName(it) } ?: stringResource(R.string.grinder_last_used)
    return listOf(
        Triple("general", stringResource(R.string.general), listOf(if (l == "pl") "Polski" else "English", stringResource(if (state.units == Units.METRIC) R.string.metric else R.string.imperial),
            if (state.hardness == Hardness.DH) "°dH" else state.hardness.name.lowercase(),
            listOfNotNull(stringResource(R.string.journal).takeIf { state.journalEnabled }, stringResource(R.string.water).takeIf { state.waterEnabled }).joinToString(", ").ifEmpty { off }).joinToString(" · ")),
        Triple("grinders", stringResource(R.string.grinders), "$grinder · ${stringResource(R.string.grinder_for_recipes)}: $recipeGrinder"),
        Triple("water", stringResource(R.string.water), "${num(state.waterScale, 3)} g · ${stringResource(R.string.water_machine)}: ${if (state.machineSpec != null) on else off}"),
        Triple("appearance", stringResource(R.string.appearance), "$theme · $palette"),
        Triple("list", stringResource(R.string.recipe_list), fields.joinToString(", ").ifEmpty { "—" }),
        Triple("sound", stringResource(R.string.sound_vibration), sound.joinToString(" · ").ifEmpty { off }),
        Triple("methods", stringResource(R.string.methods), stringResource(R.string.shown_count, state.catalog.brew.methods.size - state.hiddenMethods.size)),
        Triple("community", stringResource(R.string.community), if (state.communityEnabled) on else off),
        Triple("watch", stringResource(R.string.watch), stringResource(R.string.watch_summary)),
        Triple("about", stringResource(R.string.about), "${state.version} · ${stringResource(R.string.whats_new)} · ${stringResource(R.string.licenses)}"),
    )
}

/** One settings page; unknown ids go back to the index. */
@Composable
fun SettingsPage(state: AppState, id: String, list: LazyListState, onBack: () -> Unit) {
    val c = LocalSwiss.current
    val ctx = LocalContext.current
    val l = lang()
    val title = settingsPages(state, l).firstOrNull { it.first == id }?.second ?: run { LaunchedEffect(Unit) { onBack() }; return }
    var license by remember { mutableStateOf(false) }
    SubScreen(title, onBack, list) {
        item {
            Column(Modifier.padding(bottom = 24.dp)) {
                when (id) {
                    "general" -> {
                        Section(stringResource(R.string.language), rule = false) { LanguageChoice() }
                        Section(stringResource(R.string.units)) { UnitsChoice(state) }
                        Section(stringResource(R.string.hardness_unit)) { HardnessChoice(state) }
                        Section(stringResource(R.string.water_scale)) { WaterScaleChoice(state) }
                        Section(stringResource(R.string.modules)) { ModuleChoices(state) }
                        Section(stringResource(R.string.brew_screen)) { CountdownChoice(state) }
                    }
                    "grinders" -> Column {
                        Section(stringResource(R.string.my_grinders), rule = false) { GrinderList(state); GrinderDefaultChoice(state) }
                        MyGrindersSection(state)
                        ConverterSection(state)
                    }
                    "water" -> Section(stringResource(R.string.water_machine), rule = false) { MachineSpecEditor(state) }
                    "appearance" -> Section(rule = false) {
                        ThemeChoice(state)
                        Column(Modifier.padding(top = 16.dp)) { PaletteChoice(state) }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.dynamic_color), Modifier.weight(1f), style = Swiss.row, color = c.ink)
                            Switch(state.dynamicColor, state::updateDynamicColor)
                        }
                    }
                    "list" -> Section(rule = false) { ListFieldsSection(state) }
                    "sound" -> Section(rule = false) { SoundSection(state) }
                    "methods" -> Section(rule = false) { Hint(stringResource(R.string.methods_hint)); MethodList(state) }
                    "community" -> Section(rule = false) {
                Hint(stringResource(R.string.community_hint))
                val scope = rememberCoroutineScope()
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.community_on), Modifier.weight(1f), style = Swiss.row, color = c.ink)
                    Switch(state.communityEnabled, { on -> state.updateCommunityEnabled(on); if (on) scope.launch { state.refreshCommunity(force = true) } })
                }
                if (state.communityEnabled) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), enabled = !state.communityLoading, onClick = { scope.launch { state.refreshCommunity(force = true) } }) {
                        Text(stringResource(R.string.refresh))
                    }
                    if (state.communityLoading) ContainedLoadingIndicator(Modifier.size(40.dp))
                    else Text(
                        if (state.communityError) stringResource(R.string.community_error)
                        else stringResource(R.string.community_count, state.community.size,
                            if (state.communityAt == 0L) "—" else java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(state.communityAt))),
                        style = Swiss.caption, color = c.secondary,
                    )
                }
                    }
                    "watch" -> Section(rule = false) { WatchSection() }
                    "about" -> {
                        Section(rule = false) {
                val code = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode }
                Text(stringResource(R.string.about_version, state.version, code), style = Swiss.row, color = c.ink)
                Text(stringResource(R.string.about_author), Modifier.padding(top = 4.dp), style = Swiss.body, color = c.secondary)
                val uri = androidx.compose.ui.platform.LocalUriHandler.current
                Column(Modifier.padding(top = 8.dp)) {
                    TextButton(colors = inkText(), onClick = { uri.openUri(app.coffeecalc.domain.REPO_URL) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.about_github) + " ↗") }
                    TextButton(colors = inkText(), onClick = { uri.openUri(app.coffeecalc.domain.WEB_URL) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.about_web) + " ↗") }
                    // Share links (1.18.0): only while this device does not open coffee.piesio.cloud/s in Dial (not verified, not chosen).
                    val linksOff = remember {
                        runCatching { ctx.getSystemService(android.content.pm.verify.domain.DomainVerificationManager::class.java)
                            .getDomainVerificationUserState(ctx.packageName)?.hostToStateMap?.get("coffee.piesio.cloud") ==
                            android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_NONE }.getOrDefault(false)
                    }
                    if (linksOff) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                        runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))) }
                    }) { Text(stringResource(R.string.app_links_open)) }
                }
                        }
                        Section(stringResource(R.string.whats_new)) { ChangelogSection(state) }
                        Section(stringResource(R.string.licenses)) {
                TextButton(colors = inkText(), onClick = { license = !license }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.font_license)) }
                if (license) {
                    // Inter TTF (SIL OFL 1.1) and the @expo-google-fonts/inter packaging (MIT) ship inside the app.
                    val text = remember { listOf(R.raw.license_inter_ofl, R.raw.license_expo_fonts_mit).joinToString("\n\n") { id -> ctx.resources.openRawResource(id).bufferedReader().use { it.readText() } } }
                    Text(text, style = Swiss.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = c.secondary)
                }
                        }
                    }
                }
            }
        }
    }
}

@androidx.annotation.StringRes
fun listFieldName(f: ListField) = when (f) {
    ListField.DOSE -> R.string.coffee; ListField.WATER -> R.string.water; ListField.BEVERAGE -> R.string.beverage
    ListField.RATIO -> R.string.ratio; ListField.TIME -> R.string.time; ListField.GRIND -> R.string.grind
}

/** The row's numbers, as chosen in Settings → Recipe list (domain/ListLine.kt). */
@Composable
private fun listLine(r: Recipe, state: AppState, l: String): String {
    val m = state.catalog.method(r.method)
    val g = state.catalog.grind.grinders.firstOrNull { it.id == state.recipeGrinder }
    val coffee = stringResource(R.string.coffee)
    val water = stringResource(if (m.yieldBased) R.string.list_yield else R.string.water)
    val cup = stringResource(R.string.beverage)
    // A value never breaks inside (no-break space, word joiners round the dash); the line breaks between values.
    return listParts(r, state.listFields, m.absorption, m.yieldBased, g).joinToString(" · ") { p ->
        when (p.field) {
            ListField.DOSE -> (if (p.labeled) "$coffee " else "") + fmtMass(p.value, state.units)
            ListField.WATER -> (if (p.labeled) "$water " else "") + fmtMass(p.value, state.units)
            ListField.BEVERAGE -> (if (p.labeled) "$cup " else "") + "≈ " + fmtMass(p.value, state.units)
            ListField.RATIO -> "1:${num(p.value, 1)}"
            ListField.TIME -> fmtTime(p.value.toInt())
            ListField.GRIND -> {
                val lo = grindLabel(p.value.toInt(), g!!)
                val hi = grindLabel(p.to!!, g)
                grindSpan(g, lo, hi, l, "\u2060–\u2060")
            }
        }.replace(' ', '\u00A0')
    }
}


@Composable
fun RecipeBadge(r: Recipe) {
    val state = verificationOf(r)
    val color = if (state == "unverified") LocalSwiss.current.accent else LocalSwiss.current.secondary
    val label = when (state) {
        "primary" -> R.string.recipe_primary
        "verified-core" -> R.string.recipe_core
        "secondary" -> R.string.recipe_secondary
        "adapted" -> R.string.recipe_adapted
        "generic" -> R.string.recipe_generic
        "experimental" -> R.string.recipe_experimental
        "community" -> R.string.community_badge
        else -> R.string.recipe_unverified
    }
    Text(stringResource(label).uppercase(), Modifier.border(1.dp, color).padding(horizontal = 6.dp, vertical = 2.dp),
        style = Swiss.label.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)), color = color)
}
