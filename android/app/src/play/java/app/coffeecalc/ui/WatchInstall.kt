package app.coffeecalc.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.coffeecalc.R

/** play flavor: Google Play installs and updates the watch app. */
@Composable
fun WatchInstall(watchCode: Long?, own: Long) {
    // The play watch bundle's versionCode is dialVersionCode + 1000000 (android/wear/build.gradle.kts).
    if (watchCode == null || watchCode % 1_000_000 < own) Text(stringResource(R.string.watch_play), Modifier.padding(top = 8.dp), style = Swiss.caption, color = LocalSwiss.current.secondary)
}
