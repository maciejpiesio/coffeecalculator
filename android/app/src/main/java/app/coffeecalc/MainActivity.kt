package app.coffeecalc

import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.coffeecalc.ui.BrewScreen
import app.coffeecalc.ui.CoffeeTheme
import app.coffeecalc.ui.MineScreen
import app.coffeecalc.ui.Onboarding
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
        holdSplash()
        enableEdgeToEdge()
        val state = AppState.get(this)
        setContent { CoffeeTheme(dynamic = state.dynamicColor) { Root(state) } }
    }

    /** Keeps the splash until the 1000 ms dial animation has played, then zooms and fades it out in 500 ms (1.5 s in total). */
    private fun holdSplash() {
        val start = SystemClock.uptimeMillis()
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (SystemClock.uptimeMillis() - start < 1000) { content.postInvalidateOnAnimation(); return false }
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        splashScreen.setOnExitAnimationListener { view ->
            // Exit (500 ms): the dial zooms towards the viewer (4×, accelerating) while the whole splash fades out with it.
            view.iconView?.animate()?.scaleX(4f)?.scaleY(4f)?.setDuration(500)
                ?.setInterpolator(android.view.animation.PathInterpolator(0.4f, 0f, 0.9f, 0.4f))?.start()
            view.animate().alpha(0f).setStartDelay(100).setDuration(400)
                .setInterpolator(android.view.animation.PathInterpolator(0.4f, 0f, 1f, 1f))
                .withEndAction { view.remove() }.start()
        }
    }
}

/** Onboarding on first run (or on request from Settings), otherwise the app. Saveable: a language change recreates the activity. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Root(state: AppState) {
    var onboarding by rememberSaveable { mutableStateOf(!state.onboarded) }
    val motion = MaterialTheme.motionScheme
    AnimatedContent(onboarding, label = "root", transitionSpec = {
        (fadeIn(motion.slowEffectsSpec()) + scaleIn(motion.slowSpatialSpec(), 1.04f)) togetherWith
            (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.slowSpatialSpec(), 0.96f))
    }) { show ->
        if (show) Onboarding(state) { state.finishOnboarding(); onboarding = false }
        else App(state) { onboarding = true }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun App(state: AppState, onOnboarding: () -> Unit) {
    // Opt-in only: refreshCommunity() returns at once unless community recipes are turned on (and a day has passed).
    LaunchedEffect(state.communityEnabled) { state.refreshCommunity() }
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
            val motion = MaterialTheme.motionScheme
            AnimatedVisibility(
                top !is Dest.Recipe,
                enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
                exit = slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec()),
            ) { ShortNavigationBar {
                tabs.forEach { (d, label, icon) ->
                    ShortNavigationBarItem(
                        selected = stack.first() == d,
                        onClick = { tab(d) },
                        icon = { Icon(painterResource(icon), contentDescription = null) },
                        label = { Text(stringResource(label)) },
                    )
                }
            } }
        },
    ) { pad ->
        val motion = MaterialTheme.motionScheme
        // Each screen draws its own top app bar (with status bar insets); only the bottom bar padding comes from here.
        AnimatedContent(top, Modifier.padding(bottom = pad.calculateBottomPadding()), label = "nav", transitionSpec = {
            // Expressive springs from the theme's MotionScheme: they overshoot slightly and follow the gesture's direction.
            val spatial = motion.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
            val scale = motion.defaultSpatialSpec<Float>()
            val fadeIn = fadeIn(motion.defaultEffectsSpec())
            val fadeOut = fadeOut(motion.fastEffectsSpec())
            val from = initialState; val to = targetState
            when {
                // Push: the recipe slides in over the list, which drifts back and shrinks a little.
                to is Dest.Recipe && from !is Dest.Recipe ->
                    (slideInHorizontally(spatial) { it } + fadeIn) togetherWith
                        (slideOutHorizontally(spatial) { -it / 4 } + scaleOut(scale, 0.94f) + fadeOut)
                // Pop: the reverse.
                from is Dest.Recipe && to !is Dest.Recipe ->
                    (slideInHorizontally(spatial) { -it / 4 } + scaleIn(scale, 0.94f) + fadeIn) togetherWith
                        (slideOutHorizontally(spatial) { it } + fadeOut)
                // Tabs: a short shared-axis move in the direction of the tapped tab.
                else -> {
                    val dir = if (tabIndex(to) >= tabIndex(from)) 1 else -1
                    (slideInHorizontally(spatial) { dir * it / 5 } + scaleIn(scale, 0.97f) + fadeIn) togetherWith
                        (slideOutHorizontally(spatial) { -dir * it / 5 } + scaleOut(scale, 0.97f) + fadeOut)
                }
            }.let { ContentTransform(it.targetContentEnter, it.initialContentExit, sizeTransform = null) }
        }) { d ->
            when (d) {
                Dest.Brew -> BrewScreen(state) { open(Dest.Recipe(it)) }
                Dest.Water -> WaterScreen(state)
                Dest.Mine -> MineScreen(state) { open(Dest.Recipe(it)) }
                Dest.Settings -> SettingsScreen(state, onOnboarding)
                is Dest.Recipe -> RecipeScreen(state, d.id, onBack = { stack.removeAt(stack.lastIndex) }, onSaved = { tab(Dest.Mine) })
            }
        }
    }
}

private fun tabIndex(d: Dest) = when (d) { Dest.Brew -> 0; Dest.Water -> 1; Dest.Mine -> 2; Dest.Settings -> 3; is Dest.Recipe -> 0 }
