package app.coffeecalc.wear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Red = Color(0xFFE10600)
private val Ink = Color.White
private val Secondary = Color(0xFFB3B3B3)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchState.publishVersion(this)
        lifecycleScope.launch { WatchState.load(this@MainActivity) }
        setContent {
            MaterialTheme(colorScheme = ColorScheme(primary = Red, onPrimary = Color.White, background = Color.Black, onBackground = Ink, onSurface = Ink)) {
                AppScaffold { ScreenScaffold { Brew() } }
            }
        }
    }

    @Composable
    private fun Brew() {
        val f = WatchState.frame
        val resumed = lifecycle.currentStateFlow.collectAsState().value.isAtLeast(Lifecycle.State.RESUMED)
        // Polls the phone's connection while shown; a disconnected watch is a stale mirror, not a timer.
        LaunchedEffect(resumed) { while (resumed) { WatchState.refreshNodes(this@MainActivity); delay(5_000) } }
        val live = resumed && WatchState.connected && f?.status == "running"
        // Keep the screen on only while a connected brew runs and is shown, as the phone's brew screen does.
        LaunchedEffect(live) {
            if (live) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(f, live) { while (live) { now = System.currentTimeMillis(); delay(200) } }
        val command = WatchState.command
        LaunchedEffect(command) { if (command.state == Command.PENDING) { delay(CommandState.TIMEOUT_MS); WatchState.expireCommand() } }
        Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            if (f == null || !f.active) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (f?.status == "done") stringResource(R.string.done) else stringResource(R.string.idle),
                        textAlign = TextAlign.Center, color = Ink, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    var vibrate by remember { mutableStateOf(WatchService.vibrates(this@MainActivity)) }
                    SwitchButton(checked = vibrate, onCheckedChange = { vibrate = it; WatchService.setVibrates(this@MainActivity, it) },
                        modifier = Modifier.padding(horizontal = 16.dp), label = { Text(stringResource(R.string.brew_vibration)) })
                }
                return@Box
            }
            val left = f.left(now)
            val progress = if (f.over) 1f else if (f.stepLen > 0) 1f - left.toFloat() / f.stepLen else 0f
            CircularProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxSize(),
                colors = ProgressIndicatorDefaults.colors(indicatorColor = Red, trackColor = Color(0xFF333333)),
                strokeWidth = 6.dp,
            )
            Controls(f, left, now)
        }
    }

    @Composable
    private fun Controls(f: Frame, left: Long, now: Long) {
        val scope = rememberCoroutineScope()
        val running = f.status == "running"
        Column(Modifier.padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!WatchState.connected) Text(stringResource(R.string.last_known), color = Red, fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center)
            Text(f.title, color = Secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (!f.over) Text("${stringResource(R.string.step)} ${f.step}", color = Secondary, fontSize = 12.sp)
            Text(if (f.over) "+" + clock(f.overtime(now)) else clock(left), color = Ink, style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
            Text(f.target, color = Ink, fontSize = 14.sp, maxLines = 2, textAlign = TextAlign.Center)
            val command = WatchState.command.state
            FilledIconButton(
                onClick = { scope.launch { WatchState.send(this@MainActivity, if (running) Paths.PAUSE else Paths.RESUME) } },
                enabled = command != Command.PENDING,
                modifier = Modifier.padding(top = 4.dp).size(40.dp),
            ) {
                Icon(painterResource(if (running) R.drawable.ic_sp_pause else R.drawable.ic_sp_play), stringResource(if (running) R.string.pause else R.string.resume))
            }
            when (command) {
                Command.PENDING -> Text(stringResource(R.string.sending), color = Secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
                Command.FAILED -> Text(stringResource(R.string.not_reached), color = Red, fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center)
                Command.IDLE -> {}
            }
        }
    }
}

/** m:ss, same rounding as the phone's fmtClock (whole seconds down). */
fun clock(ms: Long): String {
    val s = maxOf(0L, ms) / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
