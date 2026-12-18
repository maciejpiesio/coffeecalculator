package app.coffeecalc.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.coffeecalc.R

// Swiss Precision tokens (design package assets/tokens.json): one red accent, three roles.
@Immutable
data class SwissColors(
    val bg: Color, val ink: Color, val secondary: Color, val divider: Color,
    val accent: Color, val button: Color, val onButton: Color, val focus: Color,
    /** Neutral mode switch (Polish tokens.json `segment`): selection lighter than the track. */
    val segTrack: Color, val segSelection: Color, val segActive: Color, val segInactive: Color,
)

val LightSwiss = SwissColors(Color(0xFFFFFFFF), Color(0xFF0A0A0A), Color(0xFF606060), Color(0xFFD9D9D9), Color(0xFFE10600), Color(0xFFE10600), Color.White, Color(0xFFA80000),
    Color(0xFFEDEDED), Color(0xFFFFFFFF), Color(0xFF101010), Color(0xFF545454))
val DarkSwiss = SwissColors(Color(0xFF0A0A0A), Color(0xFFF5F5F5), Color(0xFFB4B4B4), Color(0xFF363636), Color(0xFFFF574B), Color(0xFFE10600), Color.White, Color(0xFFFF8279),
    Color(0xFF1E1E1E), Color(0xFF414141), Color(0xFFFFFFFF), Color(0xFFC7C7C7))
/** Active brew: black in both system modes; the lighter red is for text and graphics, buttons stay dark red. */
val BrewSwiss = SwissColors(Color(0xFF000000), Color(0xFFFFFFFF), Color(0xFFB4B4B4), Color(0xFF363636), Color(0xFFFF493C), Color(0xFFE10600), Color.White, Color(0xFFFF8279),
    Color(0xFF1E1E1E), Color(0xFF414141), Color(0xFFFFFFFF), Color(0xFFC7C7C7))

val LocalSwiss = staticCompositionLocalOf { LightSwiss }

val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
    Font(R.font.inter_800, FontWeight.ExtraBold),
)

/** Type scale [size, line height, weight]; tabular figures; titles −0.035 em, labels +0.06 em. */
object Swiss {
    private fun s(size: Int, line: Int, w: FontWeight, track: Double = 0.0) =
        TextStyle(fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = (track * size).sp, fontFeatureSettings = "tnum")
    val title = s(40, 44, FontWeight.ExtraBold, -0.035)
    val recipe = s(34, 40, FontWeight.ExtraBold, -0.035)
    val action = s(28, 34, FontWeight.Bold, -0.02)
    val row = s(18, 24, FontWeight.Bold)
    val body = s(16, 24, FontWeight.Normal)
    val caption = s(14, 20, FontWeight.SemiBold)
    val label = s(12, 16, FontWeight.Bold, 0.06)
    val dose = s(60, 68, FontWeight.ExtraBold, -0.035)
    val clock = s(76, 84, FontWeight.ExtraBold, -0.035)
    // Precision Polish roles (tokens.json typeSizeLineWeight); t-action/Swiss.action stays for dialogs and results.
    val recentMethod = s(14, 20, FontWeight.SemiBold)
    val recentTitle = s(32, 36, FontWeight.ExtraBold, -0.035)
    val method = s(20, 26, FontWeight.Bold)
    val counter = s(14, 20, FontWeight.SemiBold)
    val section = s(13, 18, FontWeight.Bold, 0.06)
    val summaryKey = s(16, 22, FontWeight.Normal)
    val summaryValue = s(18, 24, FontWeight.Bold)
    val activeTarget = s(34, 40, FontWeight.Bold, -0.02)
    val nextTarget = s(22, 28, FontWeight.SemiBold)
    val instruction = s(17, 23, FontWeight.Normal)
    val meta = s(14, 20, FontWeight.SemiBold)
    val dialValue = s(64, 70, FontWeight.ExtraBold, -0.035)
    val wordmark = s(26, 32, FontWeight.ExtraBold, -0.035)

    val hit = 48.dp
    val methodRow = 64.dp
    val methodIcon = 26.dp
    val summaryRow = 42.dp
    val timerFraction = 0.78f
    val timerMax = 336.dp
    val nav = 72.dp
    val bar = 56.dp
    val primaryHeight = 56.dp
    val radius = 12.dp
    val rule = 2.dp
    val hairline = 1.dp
}

/** Edge padding: 16 below 360 dp, 20 from 360, 24 from 480. */
@Composable
fun edge() = LocalConfiguration.current.screenWidthDp.let { if (it < 360) 16.dp else if (it < 480) 20.dp else 24.dp }

private val base = Typography()
private fun TextStyle.inter() = copy(fontFamily = Inter, fontFeatureSettings = "tnum")
val SwissType = Typography(
    displayLarge = Swiss.title.copy(fontSize = 56.sp, lineHeight = 60.sp), displayMedium = Swiss.title, displaySmall = Swiss.recipe,
    headlineLarge = Swiss.title, headlineMedium = Swiss.action, headlineSmall = base.headlineSmall.inter().copy(fontWeight = FontWeight.Bold),
    titleLarge = Swiss.row.copy(fontSize = 20.sp, lineHeight = 28.sp), titleMedium = Swiss.row, titleSmall = Swiss.caption,
    bodyLarge = Swiss.body, bodyMedium = base.bodyMedium.inter(), bodySmall = base.bodySmall.inter(),
    labelLarge = base.labelLarge.inter().copy(fontWeight = FontWeight.Bold), labelMedium = Swiss.label, labelSmall = Swiss.label.copy(fontSize = 11.sp),
    // Emphasized styles carry the key numbers (dose, timer).
    displayLargeEmphasized = Swiss.clock, displayMediumEmphasized = Swiss.dose, displaySmallEmphasized = Swiss.recipe,
    headlineMediumEmphasized = Swiss.action, titleLargeEmphasized = Swiss.row,
)

private fun scheme(c: SwissColors, dark: Boolean): ColorScheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
    primary = c.button, onPrimary = c.onButton, primaryContainer = c.ink, onPrimaryContainer = c.bg,
    secondary = c.ink, onSecondary = c.bg, secondaryContainer = c.divider, onSecondaryContainer = c.ink,
    tertiary = c.accent, background = c.bg, onBackground = c.ink, surface = c.bg, onSurface = c.ink,
    surfaceContainerLowest = c.bg, surfaceContainerLow = c.bg, surfaceContainer = c.bg, surfaceContainerHigh = c.divider.copy(alpha = 0.5f),
    surfaceContainerHighest = c.divider, onSurfaceVariant = c.secondary, outline = c.ink, outlineVariant = c.divider, error = c.accent,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CoffeeTheme(dynamic: Boolean, brew: Boolean = false, content: @Composable () -> Unit) {
    val dark = brew || isSystemInDarkTheme()
    val ctx = LocalContext.current
    val swiss = if (brew) BrewSwiss else if (dark) DarkSwiss else LightSwiss
    val colors = when {
        brew -> scheme(BrewSwiss, true)
        dynamic && dark -> dynamicDarkColorScheme(ctx)
        dynamic -> dynamicLightColorScheme(ctx)
        else -> scheme(swiss, dark)
    }
    CompositionLocalProvider(LocalSwiss provides swiss) {
        MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), typography = SwissType, content = content)
    }
}
