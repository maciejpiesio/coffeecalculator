package app.coffeecalc.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import app.coffeecalc.domain.Recipe
import app.coffeecalc.AppState
import app.coffeecalc.R
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private const val PAGES = 3

/**
 * One starter recipe per method id, in the given order: its first verified recipe in catalog order, else its first
 * recipe; methods without recipes are skipped. Mirrors web/src/lib/onboarding.ts; vectors shared/test-vectors/starter-recipes.json.
 */
fun starterRecipes(methodIds: List<String>, recipes: List<Recipe>): List<Recipe> = methodIds.mapNotNull { id ->
    val own = recipes.filter { it.method == id }
    own.firstOrNull { it.verified } ?: own.firstOrNull()
}

/**
 * First-run setup: three optional pages (methods, grinder, modules + preferences), then one starter recipe per chosen
 * method. Skip ends it at once. Also reachable from Settings. onDone gets the starter recipe to open, or null.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Onboarding(state: AppState, onDone: (String?) -> Unit) {
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.motionScheme
    var starters by rememberSaveable { mutableStateOf(false) }
    val lastPage = pager.currentPage == PAGES - 1
    fun back() { if (starters) starters = false else scope.launch { pager.animateScrollToPage(pager.currentPage - 1, animationSpec = motion.defaultSpatialSpec()) } }
    BackHandler(starters || pager.currentPage > 0) { back() }

    // Surface supplies onSurface as the content colour; without it text and icons default to black.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        // Progress: Swiss rules that grow with a spring as the user advances; Skip on every setup page.
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 24.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!starters) repeat(PAGES) { i ->
                    val active = i == pager.currentPage
                    val w by animateDpAsState(if (active) 40.dp else 16.dp, motion.defaultSpatialSpec(), label = "dot")
                    val c by animateColorAsState(
                        if (i <= pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        motion.defaultEffectsSpec(), label = "dotColor")
                    Box(Modifier.width(w).height(4.dp).background(c))
                }
            }
            if (!starters) TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { onDone(null) }) { Text(stringResource(R.string.skip)) }
        }

        if (starters) Starters(state, Modifier.weight(1f), onDone)
        else HorizontalPager(pager, Modifier.weight(1f), pageSpacing = 24.dp) { page ->
            // The pager already moves pages; only fade and shrink the leaving one, so pages never overlap.
            val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
            Column(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val f = offset.absoluteValue.coerceIn(0f, 1f)
                        alpha = 1f - f
                        scaleX = 1f - f * 0.08f; scaleY = scaleX
                    }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
            ) {
                when (page) {
                    0 -> {
                        Big(stringResource(R.string.ob_methods))
                        Hint(stringResource(R.string.ob_methods_body))
                        Section { MethodList(state) }
                    }
                    1 -> {
                        Big(stringResource(R.string.ob_grinder))
                        Hint(stringResource(R.string.ob_grinder_body))
                        Section { GrinderList(state) }
                    }
                    else -> {
                        Big(stringResource(R.string.ob_prefs))
                        Section(stringResource(R.string.modules)) { ModuleChoices(state) }
                        Section(stringResource(R.string.language)) { LanguageChoice() }
                        Section(stringResource(R.string.units)) { UnitsChoice(state) }
                        Section(stringResource(R.string.hardness_unit)) { HardnessChoice(state) }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(starters || pager.currentPage > 0, enter = fadeIn(), exit = fadeOut()) {
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = ::back) { Text(stringResource(R.string.back)) }
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { if (starters) onDone(null) else if (lastPage) starters = true else scope.launch { pager.animateScrollToPage(pager.currentPage + 1, animationSpec = motion.defaultSpatialSpec()) } },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                modifier = Modifier.height(ButtonDefaults.MediumContainerHeight),
            ) {
                val cta = if (starters) R.string.ob_open_app else if (lastPage) R.string.ob_finish else R.string.next
                AnimatedContent(cta, label = "cta", transitionSpec = {
                    (slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn()) togetherWith (slideOutVertically(motion.defaultSpatialSpec()) { -it } + fadeOut())
                }) { id -> Text(stringResource(id), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
    }
}

/** The recommended recipe per chosen method; a tap finishes setup and opens it. Flat rows with hairlines. */
@Composable
private fun Starters(state: AppState, modifier: Modifier, onDone: (String?) -> Unit) {
    val l = lang()
    val methods = state.gear.filter { it.id !in state.hiddenMethods }
    val list = starterRecipes(methods.map { it.id }, state.catalog.brew.recipes)
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Big(stringResource(R.string.ob_starters))
        Hint(stringResource(if (list.isEmpty()) R.string.ob_no_starters else R.string.ob_starters_body))
        if (list.isNotEmpty()) Section {
            list.forEachIndexed { i, r ->
                val m = methods.first { it.id == r.method }
                if (i > 0) Hair()
                Row(Modifier.fillMaxWidth().heightIn(min = Swiss.methodRow).clickable(role = Role.Button) { onDone(r.id) }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    MethodIcon(m.icon, Modifier.size(Swiss.methodIcon))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(m.name.of(l), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(r.name.of(l), style = MaterialTheme.typography.titleMedium)
                        if (r.source.author.isNotEmpty()) Text(r.source.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Big(text: String) =
    Text(text, Modifier.padding(top = 40.dp, bottom = 16.dp), style = MaterialTheme.typography.displayMedium, maxLines = 2,
        autoSize = TextAutoSize.StepBased(minFontSize = 32.sp, maxFontSize = MaterialTheme.typography.displayMedium.fontSize))
