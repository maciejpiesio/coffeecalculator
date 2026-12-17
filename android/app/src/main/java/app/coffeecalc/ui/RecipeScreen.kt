package app.coffeecalc.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Slider
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import app.coffeecalc.domain.num
import app.coffeecalc.domain.suggestUrl
import app.coffeecalc.domain.reportUrl
import androidx.compose.material3.OutlinedButton
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.ceil
import kotlin.math.floor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.Mode
import app.coffeecalc.domain.Txt
import app.coffeecalc.domain.validBrew
import app.coffeecalc.domain.brewCup
import app.coffeecalc.domain.kasuya
import app.coffeecalc.domain.fmtMass
import app.coffeecalc.domain.fmtTemp
import app.coffeecalc.domain.fmtTime
import app.coffeecalc.domain.fromGrams
import app.coffeecalc.domain.grindSetting
import app.coffeecalc.domain.ratio
import app.coffeecalc.domain.scaleTo
import app.coffeecalc.domain.toGrams
import app.coffeecalc.timer.TimerService
import app.coffeecalc.timer.TimerState
import app.coffeecalc.widget.BrewWidget
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecipeScreen(state: AppState, id: String, onBack: () -> Unit, onSaved: () -> Unit) {
    val original = state.recipe(id) ?: return
    var balance by remember(id) { mutableIntStateOf(60) }
    var strength by remember(id) { mutableIntStateOf(3) }
    var roast by remember(id) { mutableIntStateOf(93) }
    val base = kasuya(original, balance, strength, roast)
    val method = state.catalog.method(base.method)
    val l = lang()
    val u = state.units
    fun instruction(step: app.coffeecalc.domain.Step) = buildList {
        step.valve?.let { add(if (l != "pl") it else if (it == "open") "Otwarty" else "Zamknięty") }
        step.tempC?.let { add(fmtTemp(it, u)) }
        add(step.text.of(l))
        step.durationSec?.let { add("$it s") }
    }.joinToString(" · ")
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(id) { state.lastRecipeId = id; BrewWidget().updateAll(ctx) }

    var mode by remember { mutableStateOf(Mode.DOSE) }
    val shownRatio = (base.ratio * 10).roundToInt() / 10.0
    var ratio by remember { mutableStateOf(shownRatio) }
    // The slider shows 1 decimal; while it still holds the recipe's value, compute with the exact ratio (30 g → 500 g, not 501 g).
    val r = if (ratio == shownRatio) base.ratio else ratio
    var input by remember { mutableStateOf(fromGrams(base.dose, u)) }
    val res = brewCup(base, mode, toGrams(input, u), r, method.absorption)
    val valid = res.dose > 0 && res.water > 0 && validBrew(toGrams(input, u), r, method.absorption)
    val scaled = if (TimerState.runningFor(id)) TimerState.snapshot ?: scaleTo(base, res) else scaleTo(base, res)

    // Ticks the UI while the timer runs.
    var elapsed by remember { mutableIntStateOf(TimerState.elapsedSec()) }
    val running = TimerState.runningFor(id)
    LaunchedEffect(running) { elapsed = TimerState.elapsedSec(); while (running) { elapsed = TimerState.elapsedSec(); delay(250) } }
    val shown = if (TimerState.recipeId == id) elapsed else 0
    val current = scaled.steps.indexOfLast { it.at <= shown }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        TimerState.snapshot = scaled
        TimerService.start(
            ctx, id, scaled.name.of(l),
            scaled.steps.map { it.at }.toIntArray(),
            scaled.steps.map { s -> (s.to?.let { fmtMass(it, u) + " · " } ?: "") + instruction(s) }.toTypedArray(),
            scaled.timeSec,
        )
    }
    fun toggleTimer(on: Boolean) {
        haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        if (on) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) else TimerService.stop(ctx)
    }

    var name by remember { mutableStateOf(base.name.of(l)) }
    var saveMenu by remember { mutableStateOf(false) }
    var savedNote by remember { mutableStateOf(false) }
    val savedText = stringResource(R.string.saved)
    fun save(open: Boolean) {
        saveMenu = false
        if (state.addMine(scaled.copy(id = "mine-${System.currentTimeMillis()}", name = Txt(name, name)))) {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            if (open) onSaved() else savedNote = true
        }
    }

    val yieldBased = method.yieldBased
    val waterLabel = stringResource(if (yieldBased) R.string.yield_out else R.string.water_in)

    // Predictive back: the screen shrinks and drifts with the back gesture, and pops when it completes.
    var back by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler { progress ->
        try { progress.collect { back = it.progress }; onBack() } catch (e: CancellationException) { back = 0f; throw e }
    }

    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var toolbar by remember { mutableStateOf(true) }
    val stepsView = remember { BringIntoViewRequester() }
    Scaffold(
        modifier = Modifier
            .graphicsLayer {
                scaleX = 1f - back * 0.1f; scaleY = scaleX
                translationX = back * 32.dp.toPx()
                shape = RoundedCornerShape((back * 32).dp); clip = back > 0f
            }
            .nestedScroll(bar.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(base.name.of(l)) },
                subtitle = { Text(method.name.of(l)) },
                navigationIcon = { IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
                scrollBehavior = bar,
            )
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            Column(
                // Scrolling down tucks the floating toolbar away; scrolling up brings it back.
                with(FloatingToolbarDefaults) {
                    Modifier.fillMaxSize().floatingToolbarVerticalNestedScroll(expanded = toolbar, onExpand = { toolbar = true }, onCollapse = { toolbar = false })
                }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                if (!base.verified) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Badge(stringResource(R.string.unverified))
                    Text(stringResource(R.string.unverified_long), style = MaterialTheme.typography.bodySmall)
                }

                Section(stringResource(R.string.from)) {
                    if (base.id == "v60-kasuya-46") {
                        Label(if (l == "pl") "Smak (pierwsze 40%)" else "Taste (first 40%)", Modifier.padding(bottom = 8.dp))
                        Choice(listOf(70 to (if (l == "pl") "Kwaskowa" else "Bright"), 60 to (if (l == "pl") "Balans" else "Balanced"), 50 to (if (l == "pl") "Słodka" else "Sweet")), balance, { if (!running) balance = it })
                        Label(if (l == "pl") "Moc (ostatnie 60%)" else "Strength (last 60%)", Modifier.padding(top = 12.dp, bottom = 8.dp))
                        Choice(listOf(2 to (if (l == "pl") "Lekka" else "Light"), 3 to (if (l == "pl") "Średnia" else "Medium"), 4 to (if (l == "pl") "Mocna" else "Strong")), strength, { if (!running) strength = it })
                        Label(if (l == "pl") "Palenie" else "Roast", Modifier.padding(top = 12.dp, bottom = 8.dp))
                        Choice(listOf(93 to (if (l == "pl") "Jasne" else "Light roast"), 88 to (if (l == "pl") "Średnie" else "Medium roast"), 83 to (if (l == "pl") "Ciemne" else "Dark roast")), roast, { if (!running) roast = it })
                    }
                    val options = buildList {
                        add(Mode.DOSE to stringResource(R.string.coffee))
                        add(Mode.WATER to waterLabel)
                        if (!yieldBased) add(Mode.BEVERAGE to stringResource(R.string.beverage))
                    }
                    Choice(options, mode, { m ->
                        if (!running) input = fromGrams(when (m) { Mode.DOSE -> res.dose; Mode.WATER -> res.water; Mode.BEVERAGE -> res.beverage }, u)
                        if (!running) mode = m
                    })
                    NumberField(if (u.name == "METRIC") "g" else "oz", input, { input = it }, Modifier.padding(top = 16.dp), enabled = !running)
                    RatioSlider(ratio, base.ratio, method.absorption, enabled = !running) { ratio = it }
                }

                if (!valid) Text(if (l == "pl") "Podaj poprawne dodatnie wartości; ratio musi przekraczać absorpcję." else "Enter valid positive values; ratio must exceed absorption.")
                if (res.water > (base.maxWater ?: Double.MAX_VALUE) || res.dose < (base.minDose ?: 0.0) || res.dose > (base.maxDose ?: Double.MAX_VALUE))
                    Text(if (l == "pl") "Poza zakresem przepisu. Sprawdź pojemność sprzętu." else "Outside recipe range. Check brewer capacity.")
                if (valid) Section {
                    scaled.bypass?.let { Text("Bypass · " + fmtMass(it, u)) }
                    scaled.targetYield?.let { Text((if (l == "pl") "Koncentrat · " else "Concentrate · ") + fmtMass(it, u)) }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        Column(Modifier.weight(1f)) {
                            Label(stringResource(R.string.coffee))
                            Text(fmtMass(res.dose, u), style = MaterialTheme.typography.displayMediumEmphasized)
                        }
                        Column(Modifier.weight(1f)) {
                            Label(waterLabel)
                            Text(fmtMass(res.water, u), style = MaterialTheme.typography.displayMediumEmphasized, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        scaled.ice?.let {
                            Column(Modifier.weight(1f)) {
                                Label(stringResource(R.string.ice))
                                Text(fmtMass(it, u), style = MaterialTheme.typography.headlineMedium)
                            }
                        }
                        if (!yieldBased) Column(Modifier.weight(1f)) {
                            Label(stringResource(R.string.beverage) + " ≈")
                            Text(fmtMass(res.beverage, u), style = MaterialTheme.typography.headlineMedium)
                        }
                    }
                }

                Section {
                    val g = state.catalog.grind.grinders.firstOrNull { it.id == state.grinder }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        Fact(stringResource(R.string.temp), fmtTemp(base.tempC, u), Modifier.weight(1f))
                        Fact(stringResource(R.string.time), fmtTime(base.timeSec), Modifier.weight(1f))
                    }
                    Fact(
                        stringResource(R.string.grind), "≈ ${base.grindUm[0]}–${base.grindUm[1]} µm",
                        Modifier.padding(top = 16.dp),
                        state.catalog.descriptor((base.grindUm[0] + base.grindUm[1]) / 2).text.of(l) +
                            (g?.let { " · ${it.name}: ${grindSetting(base.grindUm[0], it.umPerStep)}–${grindSetting(base.grindUm[1], it.umPerStep)} ${it.unit.of(l)}" } ?: ""),
                    )
                }

                Column(Modifier.bringIntoViewRequester(stepsView)) {
                    Section(stringResource(R.string.steps)) {
                        if (TimerState.recipeId == id && TimerState.completed) Text(if (l == "pl") "Parzenie zakończone" else "Brew completed")
                        TimerDial(shown, scaled.timeSec, running, scaled.steps.getOrNull(current)?.let { instruction(it) })
                        ToggleButton(
                            checked = running,
                            onCheckedChange = ::toggleTimer,
                            enabled = valid || running,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 16.dp).height(ButtonDefaults.LargeContainerHeight),
                            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.LargeContainerHeight),
                        ) {
                            Icon(painterResource(if (running) R.drawable.ic_stop else R.drawable.ic_play), null, Modifier.size(ButtonDefaults.LargeIconSize))
                            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(ButtonDefaults.LargeContainerHeight)))
                            Text(stringResource(if (running) R.string.stop else R.string.start), style = MaterialTheme.typography.headlineSmall)
                        }
                        scaled.steps.forEachIndexed { i, s ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            val active = running && i == current
                            val color = when {
                                active -> MaterialTheme.colorScheme.primary
                                running && i < current -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Row(Modifier.padding(vertical = 12.dp)) {
                                Text(fmtTime(s.at), Modifier.width(56.dp), color = color, fontWeight = FontWeight.SemiBold)
                                Text(s.to?.let { fmtMass(it, u) } ?: "", Modifier.width(88.dp), color = color, fontWeight = FontWeight.SemiBold)
                                Text(instruction(s), color = color, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                }

                Section(stringResource(R.string.source)) {
                    if (state.storageError) Text(if (l == "pl") "Błąd odczytu lub zapisu danych" else "Data read or write failed")
                    base.verification?.let { v ->
                        val label = mapOf("primary" to ("źródło pierwotne" to "primary source"), "secondary" to ("źródło wtórne" to "secondary source"),
                            "adapted" to ("adaptacja" to "adaptation"), "generic" to ("punkt startowy" to "starting point"), "unverified" to ("niesprawdzone" to "unverified"))[v]
                        Badge(label?.let { if (l == "pl") it.first else it.second } ?: v)
                    }
                    Text("${base.source.author} — ${base.source.title}", Modifier.padding(top = 8.dp))
                    if (base.source.url.startsWith("https://")) TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(base.source.url)))
                    }) { Text(base.source.url, maxLines = 1) }

                    OutlinedTextField(name, { name = it; savedNote = false }, label = { Text(stringResource(R.string.name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            // Split button: the main action saves and opens My recipes; the menu offers "save and stay".
                            SplitButtonLayout(
                                leadingButton = {
                                    SplitButtonDefaults.LeadingButton(onClick = { save(open = true) }, enabled = valid) { Text(stringResource(R.string.save_mine)) }
                                },
                                trailingButton = {
                                    SplitButtonDefaults.TrailingButton(checked = saveMenu, onCheckedChange = { saveMenu = it }, enabled = valid) {
                                        val turn by animateFloatAsState(if (saveMenu) 180f else 0f, label = "saveMenu")
                                        Icon(painterResource(R.drawable.ic_chevron), stringResource(R.string.save_more), Modifier.rotate(turn))
                                    }
                                },
                            )
                            DropdownMenu(saveMenu, onDismissRequest = { saveMenu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.save_stay)) }, onClick = { save(open = false) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.save_open)) }, onClick = { save(open = true) })
                            }
                        }
                        if (savedNote) Text(savedText, Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.primary)
                    }
                    if (id.startsWith("community-")) {
                        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(reportUrl(base))))
                        }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.report)) }
                        Text(stringResource(R.string.suggest_hint), Modifier.padding(top = 4.dp, bottom = 8.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (id.startsWith("mine-")) {
                        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(suggestUrl(base))))
                        }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.suggest)) }
                        Text(stringResource(R.string.suggest_hint), Modifier.padding(top = 4.dp, bottom = 8.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // Room for the floating toolbar.
                    Spacer(Modifier.height(120.dp))
                }
            }

            HorizontalFloatingToolbar(
                expanded = toolbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            ) {
                IconButton(shapes = IconButtonDefaults.shapes(), enabled = valid || running, onClick = { toggleTimer(!running) }) {
                    Icon(painterResource(if (running) R.drawable.ic_stop else R.drawable.ic_play), stringResource(if (running) R.string.stop else R.string.start))
                }
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { scope.launch { stepsView.bringIntoView() } }) {
                    Icon(painterResource(R.drawable.ic_steps), stringResource(R.string.jump_steps))
                }
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                    val text = buildString {
                        appendLine("${scaled.name.of(l)} · ${method.name.of(l)}")
                        appendLine("${fmtMass(res.dose, u)} → ${fmtMass(res.water, u)} · ${fmtTemp(base.tempC, u)} · ${base.grindUm[0]}–${base.grindUm[1]} µm")
                        scaled.steps.forEach { s -> appendLine("${fmtTime(s.at)}  ${s.to?.let { fmtMass(it, u) + "  " } ?: ""}${instruction(s)}") }
                        if (base.source.url.isNotEmpty()) append(base.source.url)
                    }
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                }) { Icon(painterResource(R.drawable.ic_share), stringResource(R.string.share)) }
            }
        }
    }
}

/** Expressive slider for the ratio, with the value in emphasized type. Snaps to 0.1. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RatioSlider(ratio: Double, recipeRatio: Double, absorption: Double, enabled: Boolean, onChange: (Double) -> Unit) {
    // Range around the recipe; the lower end stays above absorption, so the result is always valid.
    val lo = maxOf(absorption + 0.5, floor(recipeRatio * 0.6)).toFloat()
    val hi = ceil(recipeRatio * 1.5).toFloat()
    Row(Modifier.fillMaxWidth().padding(top = 24.dp), verticalAlignment = Alignment.Bottom) {
        Label(stringResource(R.string.ratio), Modifier.weight(1f))
        Text("1:${num(ratio, 1)}", style = MaterialTheme.typography.headlineMediumEmphasized)
    }
    Slider(
        value = ratio.toFloat().coerceIn(lo, hi),
        onValueChange = { onChange((it * 10).roundToInt() / 10.0) },
        valueRange = lo..hi,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

/** Wavy ring around the elapsed time; the wave only moves while the timer runs. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimerDial(elapsed: Int, total: Int, running: Boolean, step: String?) {
    val stroke = with(LocalDensity.current) { Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round) }
    Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { elapsed.toFloat() / total.coerceAtLeast(1) },
            modifier = Modifier.size(264.dp),
            stroke = stroke,
            trackStroke = stroke,
            amplitude = { if (running) 1f else 0f },
            wavelength = 40.dp,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(fmtTime(elapsed), style = MaterialTheme.typography.displayMediumEmphasized)
            if (running && step != null) Text(step, Modifier.padding(horizontal = 48.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier = Modifier, note: String? = null) {
    Column(modifier) {
        Label(label)
        Text(value, style = MaterialTheme.typography.headlineMedium)
        if (note != null) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

