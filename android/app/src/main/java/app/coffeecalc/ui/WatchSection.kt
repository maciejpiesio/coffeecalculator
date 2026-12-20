package app.coffeecalc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.coffeecalc.R
import app.coffeecalc.wear.AdbDiscovery
import app.coffeecalc.wear.AdbInstall
import app.coffeecalc.wear.Sync
import app.coffeecalc.wear.WearUpdate
import app.coffeecalc.wear.parseAddress
import kotlinx.coroutines.launch

private enum class Adb { PAIRING, INSTALLING, DONE, FAILED }

/** Settings → Watch: version on the watch, update over the Data Layer, first install over wireless ADB. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WatchSection() {
    val c = LocalSwiss.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { WearUpdate.refresh(ctx) }
    val w = WearUpdate.watch
    val own = remember { WearUpdate.ownCode(ctx) }

    Text(
        when {
            w == null -> stringResource(R.string.watch_none)
            w.code == null -> stringResource(R.string.watch_missing, w.name)
            else -> stringResource(R.string.watch_has, w.name, w.versionName ?: "?")
        },
        style = Swiss.row, color = c.ink,
    )
    if (w?.code != null && w.code < own) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(shapes = ButtonDefaults.shapes(), enabled = WearUpdate.sync != Sync.SENDING, onClick = { scope.launch { WearUpdate.send(ctx) } }) {
            Text(stringResource(R.string.watch_update))
        }
        when (WearUpdate.sync) {
            Sync.SENDING -> ContainedLoadingIndicator(Modifier.size(40.dp))
            Sync.SENT -> Text(stringResource(R.string.watch_sent), style = Swiss.caption, color = c.secondary)
            Sync.FAILED -> Text(stringResource(R.string.watch_send_failed), style = Swiss.caption, color = c.accent)
            Sync.IDLE -> {}
        }
    }

    var open by remember { mutableStateOf(false) }
    OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp), onClick = { open = !open }) {
        Text(stringResource(R.string.watch_adb))
    }
    if (open) AdbForm()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AdbForm() {
    val c = LocalSwiss.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val nsd = remember { AdbDiscovery(ctx) }
    DisposableEffect(Unit) { nsd.start(); onDispose { nsd.stop() } }
    var pairAddr by remember { mutableStateOf("") }
    var connAddr by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<Adb?>(null) }
    var error by remember { mutableStateOf("") }
    // Fill in what discovery finds, unless the user typed something.
    LaunchedEffect(nsd.pairing.lastOrNull()) { nsd.pairing.lastOrNull()?.let { if (pairAddr.isBlank()) pairAddr = it.address } }
    LaunchedEffect(nsd.connect.toList(), pairAddr) {
        val host = parseAddress(pairAddr)?.first
        (nsd.connect.firstOrNull { it.host == host } ?: nsd.connect.singleOrNull())?.let { if (connAddr.isBlank()) connAddr = it.address }
    }

    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.watch_adb_steps), style = Swiss.caption, color = c.secondary)
        OutlinedTextField(pairAddr, { pairAddr = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.watch_pair_addr)) }, singleLine = true, textStyle = Swiss.row,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.watch_code)) }, singleLine = true, textStyle = Swiss.row,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        OutlinedTextField(connAddr, { connAddr = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.watch_conn_addr)) }, singleLine = true, textStyle = Swiss.row,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        val busy = state == Adb.PAIRING || state == Adb.INSTALLING
        val pair = parseAddress(pairAddr)
        val conn = parseAddress(connAddr)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Pairing is needed once per watch; after that the code can stay empty.
            Button(shapes = ButtonDefaults.shapes(), enabled = !busy && conn != null && (code.isEmpty() || (code.length == 6 && pair != null)), onClick = {
                scope.launch {
                    error = ""
                    runCatching {
                        if (code.length == 6 && pair != null) { state = Adb.PAIRING; AdbInstall.pair(ctx, pair.first, pair.second, code) }
                        state = Adb.INSTALLING
                        AdbInstall.install(ctx, conn!!.first, conn.second)
                    }.onSuccess { state = Adb.DONE; WearUpdate.refresh(ctx) }
                        .onFailure { state = Adb.FAILED; error = it.message ?: it.javaClass.simpleName }
                }
            }) { Text(stringResource(R.string.watch_install)) }
            if (busy) ContainedLoadingIndicator(Modifier.size(40.dp))
        }
        when (state) {
            Adb.PAIRING -> Text(stringResource(R.string.watch_pairing), style = Swiss.caption, color = c.secondary)
            Adb.INSTALLING -> Text(stringResource(R.string.watch_installing), style = Swiss.caption, color = c.secondary)
            Adb.DONE -> Text(stringResource(R.string.watch_installed), style = Swiss.caption, color = c.ink)
            Adb.FAILED -> Text(stringResource(R.string.watch_failed, error), style = Swiss.caption, color = c.accent)
            null -> {}
        }
    }
}
