package app.coffeecalc.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Swiss palette: black/white + one red accent. Dynamic colour is opt-in in settings.
private val Red = Color(0xFFE10600)
private val Ink = Color(0xFF0A0A0A)
private val Paper = Color(0xFFFFFFFF)

private val Light = lightColorScheme(
    primary = Red, onPrimary = Paper, primaryContainer = Ink, onPrimaryContainer = Paper,
    secondary = Ink, onSecondary = Paper, secondaryContainer = Color(0xFFEDEDED), onSecondaryContainer = Ink,
    background = Paper, onBackground = Ink, surface = Paper, onSurface = Ink,
    surfaceContainer = Color(0xFFF4F4F4), surfaceContainerHigh = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFF6B6B6B), outline = Ink, outlineVariant = Color(0xFFD9D9D9),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFFF3B30), onPrimary = Paper, primaryContainer = Paper, onPrimaryContainer = Ink,
    secondary = Paper, onSecondary = Ink, secondaryContainer = Color(0xFF2A2A2A), onSecondaryContainer = Paper,
    background = Ink, onBackground = Paper, surface = Ink, onSurface = Paper,
    surfaceContainer = Color(0xFF161616), surfaceContainerHigh = Color(0xFF1F1F1F),
    onSurfaceVariant = Color(0xFF9A9A9A), outline = Paper, outlineVariant = Color(0xFF2A2A2A),
)

private val base = Typography()
private fun TextStyle.tight(size: Int, w: FontWeight = FontWeight.Bold) =
    copy(fontSize = size.sp, lineHeight = (size * 1.0).sp, fontWeight = w, letterSpacing = (-0.03).em)

val SwissType = base.copy(
    displayLarge = base.displayLarge.tight(88),
    displayMedium = base.displayMedium.tight(64),
    displaySmall = base.displaySmall.tight(44),
    headlineLarge = base.headlineLarge.tight(36),
    headlineMedium = base.headlineMedium.tight(28, FontWeight.SemiBold),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.08.em),
    // Emphasized styles carry the key numbers (dose, water, timer): same sizes, heaviest weight.
    displayLargeEmphasized = base.displayLarge.tight(88, FontWeight.Black),
    displayMediumEmphasized = base.displayMedium.tight(64, FontWeight.Black),
    displaySmallEmphasized = base.displaySmall.tight(44, FontWeight.Black),
    headlineMediumEmphasized = base.headlineMedium.tight(28, FontWeight.Bold),
    titleLargeEmphasized = base.titleLarge.copy(fontWeight = FontWeight.Bold),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CoffeeTheme(dynamic: Boolean, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && dark -> dynamicDarkColorScheme(ctx)
        dynamic -> dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), typography = SwissType, content = content)
}
