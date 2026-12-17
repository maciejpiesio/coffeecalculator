@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.coffeecalc.domain.num

/** Tab screen: a large flexible top app bar that collapses as the content scrolls. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TabScaffold(title: String, content: @Composable (PaddingValues, Modifier) -> Unit) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        topBar = { LargeFlexibleTopAppBar(title = { Text(title) }, scrollBehavior = scroll) },
        // The activity's Scaffold already pads for the navigation bar.
        contentWindowInsets = WindowInsets(0),
    ) { pad -> content(pad, Modifier.nestedScroll(scroll.nestedScrollConnection)) }
}

/** Language for recipe data, following the app locale. */
@Composable
fun lang(): String = if (LocalConfiguration.current.locales[0].language == "pl") "pl" else "en"

@Composable
fun Label(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Swiss section: heavy rule on top, label, content. */
@Composable
fun Section(title: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 32.dp)) {
        HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.onSurface)
        if (title != null) Label(title, Modifier.padding(top = 12.dp, bottom = 16.dp))
        content()
    }
}

@Composable
fun Badge(text: String) = Text(
    text.uppercase(),
    Modifier.border(1.dp, MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
)

/** Expressive connected button group for single choice. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEach { (value, label) ->
            ToggleButton(checked = value == selected, onCheckedChange = { onSelect(value) }, modifier = Modifier.weight(1f)) {
                Text(label, maxLines = 1)
            }
        }
    }
}

/** Decimal field that keeps the user's text while typing and reports parsed values. */
@Composable
fun NumberField(label: String, value: Double, onValue: (Double) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var text by remember { mutableStateOf(num(value, 1)) }
    LaunchedEffect(value) { if (value.isFinite() && text.replace(',', '.').toDoubleOrNull() != value) text = num(value, 1) }
    OutlinedTextField(
        value = text,
        enabled = enabled,
        onValueChange = { t -> text = t; onValue(t.replace(',', '.').toDoubleOrNull() ?: Double.NaN) },
        label = { Text(label) },
        singleLine = true,
        textStyle = MaterialTheme.typography.headlineMedium,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}
