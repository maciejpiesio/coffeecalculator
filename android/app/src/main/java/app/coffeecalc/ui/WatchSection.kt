package app.coffeecalc.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.coffeecalc.R
import app.coffeecalc.wear.WearUpdate

/** Settings → Watch: version on the watch, then how Dial gets there ([WatchInstall] differs per store flavor). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WatchSection() {
    val c = LocalSwiss.current
    val ctx = LocalContext.current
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
    WatchInstall(w?.code, own)
}
