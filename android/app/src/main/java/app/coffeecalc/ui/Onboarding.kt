package app.coffeecalc.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private const val PAGES = 6

/** First-run setup: welcome, language + units, grinder, methods, features, done. Also reachable from Settings. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Onboarding(state: AppState, onDone: () -> Unit) {
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.motionScheme
    val last = pager.currentPage == PAGES - 1
    BackHandler(pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1, animationSpec = motion.defaultSpatialSpec()) } }

    // Surface supplies onSurface as the content colour; without it text and icons default to black.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        // Progress: Swiss rules that grow with a spring as the user advances.
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(PAGES) { i ->
                    val active = i == pager.currentPage
                    val w by animateDpAsState(if (active) 40.dp else 16.dp, motion.defaultSpatialSpec(), label = "dot")
                    val c by animateColorAsState(
                        if (i <= pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        motion.defaultEffectsSpec(), label = "dotColor")
                    Box(Modifier.width(w).height(4.dp).background(c))
                }
            }
            // Fades out on the last page but keeps its height, so the header does not jump up.
            val skip by animateFloatAsState(if (last) 0f else 1f, motion.defaultEffectsSpec(), label = "skip")
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), enabled = !last, onClick = onDone,
                modifier = Modifier.alpha(skip).then(if (last) Modifier.clearAndSetSemantics {} else Modifier)) { Text(stringResource(R.string.skip)) }
        }

        HorizontalPager(pager, Modifier.weight(1f), pageSpacing = 24.dp) { page ->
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
                    0 -> Welcome(state)
                    1 -> {
                        Big(stringResource(R.string.ob_basics))
                        Section(stringResource(R.string.language)) { LanguageChoice() }
                        Section(stringResource(R.string.units)) { UnitsChoice(state) }
                        Section(stringResource(R.string.hardness_unit)) { HardnessChoice(state) }
                    }
                    2 -> {
                        Big(stringResource(R.string.ob_grinder))
                        Hint(stringResource(R.string.ob_grinder_body))
                        Section { GrinderRadioList(state) }
                    }
                    3 -> {
                        Big(stringResource(R.string.ob_methods))
                        Hint(stringResource(R.string.ob_methods_body))
                        Section { MethodList(state) }
                    }
                    4 -> {
                        Big(stringResource(R.string.ob_features))
                        Section { ModuleChoices(state) }
                    }
                    else -> {
                        Big(stringResource(R.string.ob_done_title))
                        Text(stringResource(R.string.ob_done_body), style = MaterialTheme.typography.headlineSmall)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(pager.currentPage > 0, enter = fadeIn(), exit = fadeOut()) {
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1, animationSpec = motion.defaultSpatialSpec()) } }) {
                    Text(stringResource(R.string.back))
                }
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1, animationSpec = motion.defaultSpatialSpec()) } },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                modifier = Modifier.height(ButtonDefaults.MediumContainerHeight),
            ) {
                AnimatedContent(last, label = "cta", transitionSpec = {
                    (slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn()) togetherWith (slideOutVertically(motion.defaultSpatialSpec()) { -it } + fadeOut())
                }) { end ->
                    Text(stringResource(if (end) R.string.start_brewing else R.string.next), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    }
}

@Composable
private fun Big(text: String) =
    Text(text, Modifier.padding(top = 40.dp, bottom = 16.dp), style = MaterialTheme.typography.displayMedium, maxLines = 2,
        autoSize = TextAutoSize.StepBased(minFontSize = 32.sp, maxFontSize = MaterialTheme.typography.displayMedium.fontSize))

/** Huge type plus the method icons popping in one by one with the expressive spring. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Welcome(state: AppState) {
    val icons = state.catalog.brew.methods.map { it.icon }.distinct().take(8)
    val motion = MaterialTheme.motionScheme
    val anims = remember { icons.map { Animatable(0f) } }
    LaunchedEffect(Unit) {
        anims.forEachIndexed { i, a -> launch { delay(120L + i * 70L); a.animateTo(1f, motion.slowSpatialSpec()) } }
    }
    Spacer(Modifier.height(56.dp))
    // Shrinks until the two lines fit, so a long word never breaks mid-word.
    Text(stringResource(R.string.ob_welcome_title), style = MaterialTheme.typography.displayLarge, maxLines = 2,
        autoSize = TextAutoSize.StepBased(minFontSize = 40.sp, maxFontSize = MaterialTheme.typography.displayLarge.fontSize))
    Box(Modifier.padding(vertical = 24.dp).width(64.dp).height(6.dp).background(MaterialTheme.colorScheme.primary))
    Text(stringResource(R.string.ob_welcome_body), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(48.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        icons.forEachIndexed { i, path ->
            MethodIcon(path, Modifier.size(32.dp).graphicsLayer {
                val v = anims[i].value
                alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * 40f; scaleX = 0.6f + 0.4f * v; scaleY = scaleX
            })
        }
    }
}
