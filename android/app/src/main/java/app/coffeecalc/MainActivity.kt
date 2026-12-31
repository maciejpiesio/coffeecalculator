package app.coffeecalc

import android.os.Bundle
import android.content.Intent
import androidx.compose.animation.core.tween
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.unit.sp
import app.coffeecalc.timer.TimerService
import app.coffeecalc.domain.json
import app.coffeecalc.domain.readBrewSnapshot
import app.coffeecalc.domain.readWaterSnapshot
import app.coffeecalc.timer.TimerState
import app.coffeecalc.ui.AllMethodsScreen
import app.coffeecalc.ui.LocalOpenSearch
import app.coffeecalc.ui.LocalSwiss
import app.coffeecalc.ui.MethodScreen
import app.coffeecalc.ui.SearchScreen
import app.coffeecalc.ui.SessionScreen
import app.coffeecalc.ui.Swiss
import app.coffeecalc.ui.inkText
import app.coffeecalc.widget.BrewWidget
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import app.coffeecalc.wear.WearUpdate
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.coffeecalc.ui.BrewScreen
import app.coffeecalc.ui.CoffeeTheme
import app.coffeecalc.ui.JournalScreen
import app.coffeecalc.ui.MineScreen
import app.coffeecalc.ui.Onboarding
import app.coffeecalc.ui.WhatsNewDialog
import app.coffeecalc.ui.RecipeScreen
import app.coffeecalc.ui.SettingsScreen
import app.coffeecalc.ui.SettingsPage
import app.coffeecalc.ui.WaterScreen
import app.coffeecalc.ui.BeanScreen
import app.coffeecalc.ui.DeductionNotice

/** Navigation keys. The back stack is a plain list (same model as Navigation 3). */
sealed interface Dest {
    data object Brew : Dest
    data object Journal : Dest
    data object Water : Dest
    data object Mine : Dest
    data object Settings : Dest
    data object Search : Dest
    data object AllMethods : Dest
    data class Method(val id: String) : Dest
    data class SettingsPage(val id: String) : Dest
    data class Bean(val id: String) : Dest
    /** Statistics (1.19.0), opened from the Journal tab; follows the journal module. */
    data object Stats : Dest
    /** A received share link (1.18.0), with its fragment; the tab bar is hidden, as on Recipe. */
    data class SharePreview(val link: String) : Dest
    data class Recipe(val id: String, val restore: Boolean = false, val journalId: String? = null, val applyChange: Boolean = false,
        /** Session-completion Repeat: the finished session's start snapshot as JSON (FIX-006), never Recent. */
        val snapshot: String? = null,
        /** Session-completion Repeat: the finished session's water snapshot as JSON, preselected like a journal Repeat. */
        val water: String? = null) : Dest
}

/** Pending request from an intent: the widget opens a recipe, the notification opens the session. */
object Launch {
    var recipe by mutableStateOf<String?>(null)
    /** A share link from a VIEW intent (App Link); the whole URL, fragment included, goes to readShare. */
    var share by mutableStateOf<String?>(null)
    fun handle(i: Intent?) {
        if (i == null) return
        if (i.action == Intent.ACTION_VIEW) i.data?.takeIf { it.scheme == "https" }?.let { share = it.toString() }
        i.getStringExtra(BrewWidget.EXTRA_RECIPE)?.let { recipe = it }
        if (i.getBooleanExtra(TimerService.EXTRA_OPEN_SESSION, false) && TimerState.session != null) TimerState.visible = true
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        holdSplash()
        enableEdgeToEdge()
        val state = AppState.get(this)
        app.coffeecalc.feedback.Sensory.attach(this) // preloads switched-on sounds
        // The callback lives for the process: it captures the Application only, never this Activity.
        val application = application
        app.coffeecalc.timer.AppVisibility.install(application) { app.coffeecalc.timer.TimerService.visibilityChanged(application) }
        // Only a fresh launch: on recreation (rotation, theme, language) the intent was already handled and the back stack is restored.
        if (savedInstanceState == null) Launch.handle(intent)
        // A session restored after process death keeps its foreground service and Live Update.
        TimerService.sync(this)
        setContent { CoffeeTheme(dynamic = state.dynamicColor, palette = state.palette) { Root(state) } }
        // A watch with an older Dial gets this version over the Data Layer (once per version).
        if (savedInstanceState == null && BuildConfig.SIDELOAD) lifecycleScope.launch { WearUpdate.autoSync(applicationContext) }
    }

    override fun onStop() {
        super.onStop()
        AppState.get(this).flushJournal()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Launch.handle(intent)
    }

    /** Keeps the splash until the 1000 ms dial animation has played, then zooms and fades it out in 500 ms (1.5 s in total). */
    private fun holdSplash() {
        val start = SystemClock.uptimeMillis()
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (SystemClock.uptimeMillis() - start < 1000) { content.postInvalidateOnAnimation(); return false }
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        splashScreen.setOnExitAnimationListener { view ->
            // Exit (500 ms): the dial zooms towards the viewer (4×, accelerating) while the whole splash fades out with it.
            view.iconView?.animate()?.scaleX(4f)?.scaleY(4f)?.setDuration(500)
                ?.setInterpolator(android.view.animation.PathInterpolator(0.4f, 0f, 0.9f, 0.4f))?.start()
            view.animate().alpha(0f).setStartDelay(100).setDuration(400)
                .setInterpolator(android.view.animation.PathInterpolator(0.4f, 0f, 1f, 1f))
                .withEndAction { view.remove() }.start()
        }
    }
}

/** Onboarding on first run (or on request from Settings), otherwise the app. Saveable: a language change recreates the activity. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Root(state: AppState) {
    var onboarding by rememberSaveable { mutableStateOf(!state.onboarded) }
    val motion = MaterialTheme.motionScheme
    AnimatedContent(onboarding, label = "root", transitionSpec = {
        (fadeIn(motion.slowEffectsSpec()) + scaleIn(motion.slowSpatialSpec(), 1.04f)) togetherWith
            (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.slowSpatialSpec(), 0.96f))
    }) { show ->
        if (show) Onboarding(state) { id -> state.finishOnboarding(); onboarding = false; if (id != null) Launch.recipe = id }
        else App(state) { onboarding = true }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun App(state: AppState, onOnboarding: () -> Unit) {
    // Opt-in only: refreshCommunity() returns at once unless community recipes are turned on (and a day has passed).
    LaunchedEffect(state.communityEnabled) { state.refreshCommunity() }
    WhatsNewDialog(state)
    // Saveable: rotation and other configuration changes keep the screen the user is on.
    val stack = rememberSaveable(saver = DestSaver) { mutableStateListOf<Dest>(Dest.Brew) }
    val disabledModule = stack.any { !it.enabled(state.journalEnabled, state.waterEnabled) }
    val top = if (disabledModule) Dest.Brew else stack.last()
    LaunchedEffect(disabledModule) {
        if (disabledModule) { stack.clear(); stack.add(Dest.Brew) }
    }
    BackHandler(stack.size > 1) { stack.removeAt(stack.lastIndex) }
    fun open(d: Dest) = stack.add(d)
    fun tab(d: Dest) { stack.clear(); stack.add(d) }
    // Lists and the query live here, so returning from a recipe keeps position and text.
    val home = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val methodLists = remember { mutableMapOf<String, LazyListState>() }
    val settingsLists = remember { mutableMapOf<String, LazyListState>() }
    val beanLists = remember { mutableMapOf<String, LazyListState>() }
    val statsList = remember { LazyListState() }
    val allList = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val searchList = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    var query by rememberSaveable { mutableStateOf("") }
    // Opening a link shows the preview over the app; a running session is not touched and nothing starts.
    LaunchedEffect(Launch.share) { Launch.share?.let { open(Dest.SharePreview(it)); Launch.share = null } }
    LaunchedEffect(Launch.recipe) { Launch.recipe?.let { id -> if (state.recipe(id) != null) open(Dest.Recipe(id)); Launch.recipe = null } }

    val tabs = listOf(
        Triple(Dest.Brew, R.string.brew, R.drawable.ic_sp_brew),
        Triple(Dest.Water, R.string.water, R.drawable.ic_sp_water),
        Triple(Dest.Journal, R.string.journal, R.drawable.ic_sp_journal),
        Triple(Dest.Mine, R.string.mine, R.drawable.ic_sp_mine),
        Triple(Dest.Settings, R.string.settings, R.drawable.ic_sp_settings),
    ).filter { it.first.enabled(state.journalEnabled, state.waterEnabled) }
    val session = TimerState.visible && TimerState.session != null || TimerState.pending != null
    val c = LocalSwiss.current
    CompositionLocalProvider(LocalOpenSearch provides { if (stack.last() != Dest.Search) { if (stack.first() != Dest.Brew) tab(Dest.Brew); open(Dest.Search) } }) {
    Scaffold(
        // The brew screen covers the app: TalkBack must not swipe into the screen under it (A4).
        modifier = Modifier.semantics { if (session) hideFromAccessibility() },
        containerColor = c.bg,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            val motion = MaterialTheme.motionScheme
            AnimatedVisibility(
                top !is Dest.Recipe && top !is Dest.SharePreview && !session,
                enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
                exit = slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec()),
            ) {
                Column {
                    if (top !is Dest.Recipe) DeductionNotice(state)
                    HorizontalDivider(thickness = Swiss.rule, color = c.ink)
                    val names = tabs.map { stringResource(it.second) }
                    var barWidth by remember { mutableStateOf(0) }
                    val labelStyle = navLabelStyle(names, barWidth)
                    ShortNavigationBar(containerColor = c.bg, modifier = Modifier.heightIn(min = Swiss.nav).onSizeChanged { barWidth = it.width }) {
                        tabs.forEach { (d, label, icon) ->
                            val selected = stack.first() == d
                            ShortNavigationBarItem(
                                selected = selected,
                                onClick = { tab(d) },
                                icon = { Icon(painterResource(if (selected && d == Dest.Brew) R.drawable.ic_brew_filled else icon), contentDescription = null) },
                                // The item measures its label intrinsically: no BoxWithConstraints/SubcomposeLayout here (release crash).
                                label = { Text(stringResource(label), style = labelStyle, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                // selected icon, selected text, indicator (none: colour and weight mark the tab), unselected icon/text, disabled.
                                colors = ShortNavigationBarItemDefaults.colors(
                                    selectedIconColor = c.accent, selectedTextColorTopIconPosition = c.accent, selectedTextColorStartIconPosition = c.accent,
                                    selectedIndicatorColor = c.bg, unselectedIconColor = c.ink, unselectedTextColor = c.ink,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { pad ->
        val motion = MaterialTheme.motionScheme
        // Each screen pads for the status bar itself; only the bottom bar padding comes from here.
        AnimatedContent(top, Modifier.padding(bottom = pad.calculateBottomPadding()).background(c.bg), label = "nav", transitionSpec = {
            // Short, functional transitions: open 200 ms, fade 120 ms (system animation scale applies).
            val from = initialState; val to = targetState
            val push = to is Dest.Recipe || to is Dest.SharePreview || to is Dest.Method || to is Dest.AllMethods || to is Dest.Search || to is Dest.SettingsPage || to is Dest.Bean || to is Dest.Stats
            val pop = from is Dest.Recipe || from is Dest.SharePreview || from is Dest.Method || from is Dest.AllMethods || from is Dest.Search || from is Dest.SettingsPage || from is Dest.Bean || from is Dest.Stats
            when {
                push && !pop || to is Dest.Recipe && from !is Dest.Recipe ->
                    (slideInHorizontally(tween(200)) { it / 4 } + fadeIn(tween(200))) togetherWith fadeOut(tween(120))
                pop -> fadeIn(tween(200)) togetherWith (slideOutHorizontally(tween(200)) { it / 4 } + fadeOut(tween(120)))
                else -> fadeIn(tween(200)) togetherWith fadeOut(tween(120))
            }.let { ContentTransform(it.targetContentEnter, it.initialContentExit, sizeTransform = null) }
        }) { d ->
            val openRecipe = { id: String -> open(Dest.Recipe(id)); Unit }
            when (d) {
                Dest.Brew -> BrewScreen(state, home, onOpen = { id, restore -> open(Dest.Recipe(id, restore)) }, onRepeat = { open(Dest.Recipe(it.recipeId, journalId = it.id)) }, onMethod = { open(Dest.Method(it.id)) },
                    onAll = { open(Dest.AllMethods) }, onSettings = { tab(Dest.Settings) })
                Dest.Water -> WaterScreen(state)
                is Dest.Bean -> BeanScreen(state, d.id, beanLists.getOrPut(d.id) { LazyListState() }, { stack.removeAt(stack.lastIndex) },
                    onRepeat = { open(Dest.Recipe(it.recipeId, journalId = it.id)) }, onBrew = { tab(Dest.Brew) })
                Dest.Stats -> app.coffeecalc.ui.StatsScreen(state, statsList) { stack.removeAt(stack.lastIndex) }
                Dest.Journal -> JournalScreen(state, onBean = { open(Dest.Bean(it)) }, onStats = { open(Dest.Stats) }) { entry, change -> open(Dest.Recipe(entry.recipeId, journalId = entry.id, applyChange = change)) }
                Dest.Mine -> MineScreen(state, openRecipe, onPreview = { open(Dest.SharePreview(it)) }) { tab(Dest.Brew); open(Dest.Search) }
                is Dest.SharePreview -> app.coffeecalc.ui.SharePreview(state, d.link, onBack = { stack.removeAt(stack.lastIndex) }, onClose = { tab(Dest.Brew) },
                    onOpenRecipe = { id -> stack.removeAt(stack.lastIndex); open(Dest.Recipe(id)) },
                    // The Repeat preview of the snapshot exactly as stored; Start stays the user's tap there.
                    onOpenBrew = { snap -> stack.removeAt(stack.lastIndex); open(Dest.Recipe("shared", restore = true, snapshot = json.encodeToString(snap))) },
                    onWater = { tab(Dest.Water) })
                Dest.Settings -> SettingsScreen(state, onOnboarding) { open(Dest.SettingsPage(it)) }
                is Dest.SettingsPage -> SettingsPage(state, d.id, settingsLists.getOrPut(d.id) { LazyListState() }) { stack.removeAt(stack.lastIndex) }
                Dest.Search -> SearchScreen(state, query, { query = it }, searchList, onClose = { query = ""; stack.removeAt(stack.lastIndex) }, onOpen = openRecipe)
                Dest.AllMethods -> AllMethodsScreen(state, allList, { stack.removeAt(stack.lastIndex) }, { open(Dest.Method(it.id)) }, openRecipe)
                is Dest.Method -> MethodScreen(state, d.id, methodLists.getOrPut(d.id) { LazyListState() }, { stack.removeAt(stack.lastIndex) }, openRecipe)
                is Dest.Recipe -> RecipeScreen(state, d.id, d.restore, journalEntry = state.journal.firstOrNull { it.id == d.journalId }, applyChange = d.applyChange,
                    completed = remember(d.snapshot) { d.snapshot?.let { runCatching { readBrewSnapshot(json.parseToJsonElement(it)) }.getOrNull() } },
                    completedWater = remember(d.water) { d.water?.let { runCatching { readWaterSnapshot(json.parseToJsonElement(it)) }.getOrNull() } }, onBack = { stack.removeAt(stack.lastIndex) }, onSaved = { tab(Dest.Mine) })
            }
        }
    }
    }

    // The session covers the app on black; Back hides it and the resume row brings it back.
    // Slides up from the recipe screen; the system animation scale applies (0 = no motion).
    AnimatedVisibility(session, enter = slideInVertically(tween(280)) { it / 6 } + fadeIn(tween(200)), exit = slideOutVertically(tween(160)) { it / 8 } + fadeOut(tween(120))) {
        CoffeeTheme(dynamic = false, palette = state.palette, brew = true) {
            SessionScreen(state,
                onRepeat = { id, snap, water -> while (stack.size > 1) stack.removeAt(stack.lastIndex); if (stack.first() != Dest.Brew) tab(Dest.Brew); open(Dest.Recipe(id, restore = true, snapshot = snap?.let { json.encodeToString(it) }, water = water?.let { json.encodeToString(it) })) },
                onDone = { tab(Dest.Brew) })
        }
    }
    if (TimerState.recovered && TimerState.session != null) AlertDialog(
        onDismissRequest = {},
        text = { Text(stringResource(R.string.recovered)) },
        confirmButton = { TextButton(colors = inkText(), onClick = { TimerState.recovered = false; TimerState.visible = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.resume_brew)) } },
        dismissButton = { TextButton(colors = inkText(), onClick = { TimerState.end() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.discard)) } },
    )
}

private val DestSaver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<Dest>, String>(
    save = { list -> list.map { d -> when (d) {
        Dest.Brew -> "brew"; Dest.Water -> "water"; Dest.Journal -> "journal"; Dest.Mine -> "mine"; Dest.Settings -> "settings"; Dest.Search -> "search"; Dest.AllMethods -> "all"; Dest.Stats -> "stats"
        is Dest.Method -> "m:${d.id}"; is Dest.SettingsPage -> "s:${d.id}"; is Dest.Bean -> "b:${d.id}"; is Dest.SharePreview -> "sh:${android.net.Uri.encode(d.link)}"; is Dest.Recipe -> d.snapshot?.let { "x:${android.net.Uri.encode(d.id)}:${android.net.Uri.encode(it)}" + d.water?.let { w -> ":${android.net.Uri.encode(w)}" }.orEmpty() } ?: d.journalId?.let { "${if (d.applyChange) "jc" else "j"}:${android.net.Uri.encode(d.id)}:$it" } ?: "r:${if (d.restore) 1 else 0}:${d.id}"
    } } },
    restore = { saved -> mutableStateListOf<Dest>().apply { saved.forEach { k -> add(when {
        k == "water" -> Dest.Water; k == "journal" -> Dest.Journal; k == "mine" -> Dest.Mine; k == "settings" -> Dest.Settings; k == "search" -> Dest.Search; k == "all" -> Dest.AllMethods; k == "stats" -> Dest.Stats
        k.startsWith("sh:") -> Dest.SharePreview(android.net.Uri.decode(k.drop(3)))
        k.startsWith("x:") -> k.drop(2).split(':').map { android.net.Uri.decode(it) }.let { p -> Dest.Recipe(p[0], restore = true, snapshot = p[1], water = p.getOrNull(2)) }
        k.startsWith("jc:") -> Dest.Recipe(android.net.Uri.decode(k.drop(3).substringBefore(':')), journalId = k.drop(3).substringAfter(':'), applyChange = true)
        k.startsWith("j:") -> Dest.Recipe(android.net.Uri.decode(k.drop(2).substringBefore(':')), journalId = k.drop(2).substringAfter(':')); k.startsWith("m:") -> Dest.Method(k.drop(2)); k.startsWith("b:") -> Dest.Bean(k.drop(2)); k.startsWith("s:") -> Dest.SettingsPage(k.drop(2)); k.startsWith("r:") -> Dest.Recipe(k.drop(4), k[2] == '1'); else -> Dest.Brew
    }) } } },
)

internal fun Dest.enabled(journal: Boolean, water: Boolean): Boolean = when (this) {
    Dest.Journal, is Dest.Bean, Dest.Stats -> journal
    Dest.Water -> water
    else -> true
}

/**
 * One size for every bar label: the largest (up to Swiss.label) at which the widest visible name fits a tab
 * (bar width / tabs minus 8 dp padding each side). The floor is 10 dp in absolute terms (font scale does not
 * multiply it); a name that still does not fit ends with an ellipsis. Width 0 (not measured yet): Swiss.label.
 */
@Composable
private fun navLabelStyle(names: List<String>, barWidth: Int): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = Swiss.label.copy(letterSpacing = 0.sp)
    val size = remember(names, barWidth, density.density, density.fontScale) {
        val max = base.fontSize.value
        if (barWidth <= 0 || names.isEmpty()) return@remember max
        val width = barWidth / names.size - with(density) { 16.dp.roundToPx() }
        val floor = with(density) { 10.dp.toSp() }.value.coerceAtMost(max)
        fun fits(v: Float) = names.all { measurer.measure(it, base.copy(fontSize = v.sp), maxLines = 1, softWrap = false).size.width <= width }
        var v = max
        while (v > floor && !fits(v)) v = (v - 0.25f).coerceAtLeast(floor)
        v
    }
    return base.copy(fontSize = size.sp)
}
