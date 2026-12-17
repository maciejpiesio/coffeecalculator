package app.coffeecalc.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import app.coffeecalc.domain.calc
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
    val base = state.recipe(id) ?: return
    val method = state.catalog.method(base.method)
    val l = lang()
    val u = state.units
    val ctx = LocalContext.current

    LaunchedEffect(id) { state.lastRecipeId = id; BrewWidget().updateAll(ctx) }

    var mode by remember { mutableStateOf(Mode.DOSE) }
    val shownRatio = (base.ratio * 10).roundToInt() / 10.0
    var ratio by remember { mutableStateOf(shownRatio) }
    // The field shows 1 decimal; while it still holds the recipe's value, compute with the exact ratio (30 g → 500 g, not 501 g).
    val r = if (ratio == shownRatio) base.ratio else ratio
    var input by remember { mutableStateOf(fromGrams(base.dose, u)) }
    val valid = validBrew(toGrams(input, u), r, method.absorption)
    val res = calc(mode, toGrams(input, u), r, method.absorption)
    val scaled = if (TimerState.runningFor(id)) TimerState.snapshot ?: scaleTo(base, res) else scaleTo(base, res)

    // Ticks the UI while the timer runs.
    var elapsed by remember { mutableIntStateOf(TimerState.elapsedSec()) }
    val running = TimerState.runningFor(id)
    LaunchedEffect(running) { elapsed = TimerState.elapsedSec(); while (running) { elapsed = TimerState.elapsedSec(); delay(250) } }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        TimerState.snapshot = scaled
        TimerService.start(
            ctx, id, scaled.name.of(l),
            scaled.steps.map { it.at }.toIntArray(),
            scaled.steps.map { s -> (s.to?.let { fmtMass(it, u) + " · " } ?: "") + s.text.of(l) }.toTypedArray(),
            scaled.timeSec,
        )
    }

    val yieldBased = method.yieldBased
    val waterLabel = stringResource(if (yieldBased) R.string.yield_out else R.string.water_in)

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(base.name.of(l)) },
                subtitle = { Text(method.name.of(l)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            if (!base.verified) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Badge(stringResource(R.string.unverified))
                Text(stringResource(R.string.unverified_long), style = MaterialTheme.typography.bodySmall)
            }

            Section(stringResource(R.string.from)) {
                val options = buildList {
                    add(Mode.DOSE to stringResource(R.string.coffee))
                    add(Mode.WATER to waterLabel)
                    if (!yieldBased) add(Mode.BEVERAGE to stringResource(R.string.beverage))
                }
                Choice(options, mode, { m ->
                    if (!running) input = fromGrams(when (m) { Mode.DOSE -> res.dose; Mode.WATER -> res.water; Mode.BEVERAGE -> res.beverage }, u)
                    if (!running) mode = m
                })
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    NumberField(if (u.name == "METRIC") "g" else "oz", input, { input = it }, Modifier.weight(1f), enabled = !running)
                    NumberField(stringResource(R.string.ratio), ratio, { ratio = it }, Modifier.weight(1f), enabled = !running)
                }
            }

            if (!valid) Text(if (l == "pl") "Podaj poprawne dodatnie wartości; ratio musi przekraczać absorpcję." else "Enter valid positive values; ratio must exceed absorption.")
            if (valid) Section {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Label(stringResource(R.string.coffee))
                        Text(fmtMass(res.dose, u), style = MaterialTheme.typography.displayMedium)
                    }
                    Column(Modifier.weight(1f)) {
                        Label(waterLabel)
                        Text(fmtMass(res.water, u), style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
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
                        Text(fmtMass(res.beverage + (scaled.ice ?: 0.0), u), style = MaterialTheme.typography.headlineMedium)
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
                    stringResource(R.string.grind), "${base.grindUm[0]}–${base.grindUm[1]} µm",
                    Modifier.padding(top = 16.dp),
                    state.catalog.descriptor((base.grindUm[0] + base.grindUm[1]) / 2).text.of(l) +
                        (g?.let { " · ${it.name}: ${grindSetting(base.grindUm[0], it.umPerStep)}–${grindSetting(base.grindUm[1], it.umPerStep)} ${it.unit.of(l)}" } ?: ""),
                )
            }

            Section(stringResource(R.string.steps)) {
                if (TimerState.recipeId == id && TimerState.completed) Text(if (l == "pl") "Parzenie zakończone" else "Brew completed")
                Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                    Text(fmtTime(if (TimerState.recipeId == id) elapsed else 0), style = MaterialTheme.typography.displayLarge, modifier = Modifier.weight(1f))
                    if (running) OutlinedButton(onClick = { TimerService.stop(ctx) }) { Text(stringResource(R.string.stop)) }
                    else Button(enabled = valid, onClick = { notifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text(stringResource(R.string.start)) }
                }
                if (running) LinearWavyProgressIndicator(
                    progress = { elapsed.toFloat() / scaled.timeSec.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
                val current = scaled.steps.indexOfLast { it.at <= elapsed }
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
                        Text(s.text.of(l), color = color, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }

            Section(stringResource(R.string.source)) {
                if (state.storageError) Text(if (l == "pl") "Błąd odczytu lub zapisu danych" else "Data read or write failed")
                Text("${base.source.author} — ${base.source.title}")
                if (base.source.url.isNotEmpty()) TextButton(onClick = {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(base.source.url)))
                }) { Text(base.source.url, maxLines = 1) }

                var name by remember { mutableStateOf(base.name.of(l)) }
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                Button(enabled = valid, onClick = {
                    if (state.addMine(scaled.copy(id = "mine-${System.currentTimeMillis()}", name = Txt(name, name)))) onSaved()
                }, modifier = Modifier.padding(top = 8.dp, bottom = 48.dp)) { Text(stringResource(R.string.save_mine)) }
            }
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

