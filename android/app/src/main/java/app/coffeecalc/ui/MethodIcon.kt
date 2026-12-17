package app.coffeecalc.ui

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Line-only glyph from methods.json (24×24 SVG path, stroke only), same source as the web. */
@Composable
fun MethodIcon(path: String, modifier: Modifier = Modifier) {
    val vector = remember(path) {
        ImageVector.Builder(defaultWidth = 28.dp, defaultHeight = 28.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Square,
                strokeLineJoin = StrokeJoin.Miter,
            )
            .build()
    }
    Icon(vector, contentDescription = null, modifier = modifier)
}
