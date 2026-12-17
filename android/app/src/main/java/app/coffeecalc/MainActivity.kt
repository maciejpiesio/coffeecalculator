package app.coffeecalc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.coffeecalc.ui.BrewScreen
import app.coffeecalc.ui.CoffeeTheme
import app.coffeecalc.ui.MineScreen
import app.coffeecalc.ui.RecipeScreen
import app.coffeecalc.ui.SettingsScreen
import app.coffeecalc.ui.WaterScreen

/** Navigation keys. The back stack is a plain list (same model as Navigation 3). */
sealed interface Dest {
    data object Brew : Dest
    data object Water : Dest
    data object Mine : Dest
    data object Settings : Dest
    data class Recipe(val id: String) : Dest
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val state = AppState.get(this)
        setContent { CoffeeTheme(dynamic = state.dynamicColor) { App(state) } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun App(state: AppState) {
    val stack = remember { mutableStateListOf<Dest>(Dest.Brew) }
    val top = stack.last()
    BackHandler(stack.size > 1) { stack.removeAt(stack.lastIndex) }
    fun open(d: Dest) = stack.add(d)
    fun tab(d: Dest) { stack.clear(); stack.add(d) }

    val tabs = listOf(
        Triple(Dest.Brew, R.string.brew, R.drawable.ic_brew),
        Triple(Dest.Water, R.string.water, R.drawable.ic_water),
        Triple(Dest.Mine, R.string.mine, R.drawable.ic_mine),
        Triple(Dest.Settings, R.string.settings, R.drawable.ic_settings),
    )
    Scaffold(
        bottomBar = {
            if (top !is Dest.Recipe) ShortNavigationBar {
                tabs.forEach { (d, label, icon) ->
                    ShortNavigationBarItem(
                        selected = stack.first() == d,
                        onClick = { tab(d) },
                        icon = { Icon(painterResource(icon), contentDescription = null) },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
        },
    ) { pad ->
        AnimatedContent(top, Modifier.padding(pad), label = "nav") { d ->
            when (d) {
                Dest.Brew -> BrewScreen(state) { open(Dest.Recipe(it)) }
                Dest.Water -> WaterScreen(state)
                Dest.Mine -> MineScreen(state) { open(Dest.Recipe(it)) }
                Dest.Settings -> SettingsScreen(state)
                is Dest.Recipe -> RecipeScreen(state, d.id, onBack = { stack.removeAt(stack.lastIndex) }, onSaved = { tab(Dest.Mine) })
            }
        }
    }
}
