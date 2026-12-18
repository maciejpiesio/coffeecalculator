package app.coffeecalc.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import android.content.Intent
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.coffeecalc.AppState
import app.coffeecalc.MainActivity
import app.coffeecalc.R
import app.coffeecalc.domain.fmtMass
import app.coffeecalc.domain.num
import app.coffeecalc.domain.ratio

/** Home screen widget: last opened recipe with dose, water and ratio. Tap opens that recipe. */
class BrewWidget : GlanceAppWidget() {
    companion object { const val EXTRA_RECIPE = "recipe_id" }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = AppState.get(context)
        val r = state.lastRecipeId?.let(state::recipe)
        val pl = context.resources.configuration.locales[0].language == "pl"
        provideContent {
            GlanceTheme {
                Column(
                    GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).padding(16.dp)
                        // Opens the recipe itself; without one, just the app.
                        .clickable(actionStartActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .also { i -> r?.let { i.putExtra(EXTRA_RECIPE, it.id) } })),
                ) {
                    Text(
                        r?.let { if (pl) it.name.pl else it.name.en } ?: context.getString(R.string.app_name),
                        style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp, color = GlanceTheme.colors.onSurface),
                    )
                    if (r != null) {
                        Text(
                            "${fmtMass(r.dose, state.units)} / ${fmtMass(r.water, state.units)}",
                            style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, color = GlanceTheme.colors.primary),
                        )
                        Text("1:${num(r.ratio, 1)} · ${r.tempC.toInt()} °C", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant))
                    }
                }
            }
        }
    }
}

class BrewWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BrewWidget()
}
