package app.coffeecalc

import android.Manifest
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.After
import org.junit.Rule

/**
 * Base for the phone UI tests. The orchestrator clears app data and starts a new process before every test,
 * so AppState, TimerState and Launch start fresh; prefs written here land before AppState reads them.
 */
abstract class UiTest {
    @get:Rule(order = 0) val notifications: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    @get:Rule(order = 1) val compose: ComposeTestRule = createEmptyComposeRule()
    protected var scenario: ActivityScenario<MainActivity>? = null
    protected val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After fun closeScenario() {
        scenario?.close()
        // Activities started like the launcher or a link (not through ActivityScenario) are finished here.
        InstrumentationRegistry.getInstrumentation().runOnMainSync { live().forEach { it.finish() } }
    }

    /** Every MainActivity instance that is not destroyed (main thread only). */
    fun live(): List<MainActivity> = androidx.test.runner.lifecycle.Stage.entries.filter { it != androidx.test.runner.lifecycle.Stage.DESTROYED }
        .flatMap { androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }.filterIsInstance<MainActivity>().distinct()

    fun resumed(): List<MainActivity> {
        var list = emptyList<MainActivity>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            list = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<MainActivity>()
        }
        return list
    }

    /** Starts Dial the way the launcher does (new task, MainActivity as its root) and waits until it is resumed. */
    fun launchFromLauncher(intent: Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)): MainActivity {
        context.startActivity(intent.setClass(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        compose.waitUntil(10_000) { resumed().isNotEmpty() }
        return resumed().single()
    }

    fun str(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)

    /** Skips onboarding and What's new, and turns the 3 s countdown off unless a test needs it. */
    fun prefs(onboarded: Boolean = true, countdown: Boolean = false) {
        context.getSharedPreferences("cc", 0).edit().putBoolean("onboarded", onboarded).putBoolean("whatsnew", false)
            .putBoolean("brew.countdown", countdown).commit()
    }

    fun launch(intent: Intent? = null): ActivityScenario<MainActivity> =
        (if (intent == null) ActivityScenario.launch(MainActivity::class.java) else ActivityScenario.launch<MainActivity>(intent)).also { scenario = it }

    fun waitText(text: String, substring: Boolean = false, timeout: Long = 10_000) =
        compose.waitUntil(timeout) { compose.onAllNodes(hasText(text, substring, ignoreCase = true)).fetchSemanticsNodes().isNotEmpty() }

    fun waitDesc(text: String, substring: Boolean = false, timeout: Long = 10_000) =
        compose.waitUntil(timeout) { compose.onAllNodes(hasContentDescription(text, substring)).fetchSemanticsNodes().isNotEmpty() }

    fun text(text: String, substring: Boolean = false): SemanticsNodeInteraction { waitText(text, substring); return compose.onAllNodes(hasText(text, substring, ignoreCase = true)).onFirst() }
    fun desc(text: String, substring: Boolean = false): SemanticsNodeInteraction { waitDesc(text, substring); return compose.onNodeWithContentDescription(text, substring) }
    /** Scrolls a composed node into view first when it sits in a scrollable column (no-op otherwise), then taps it. */
    fun click(text: String, substring: Boolean = false) { text(text, substring).also { runCatching { it.performScrollTo() } }.performClick(); compose.waitForIdle() }
    fun clickDesc(text: String, substring: Boolean = false) { desc(text, substring).also { runCatching { it.performScrollTo() } }.performClick(); compose.waitForIdle() }

    /** Scrolls the first scrollable container that holds a node with this text, then returns it. */
    fun scrollTo(text: String, substring: Boolean = false): SemanticsNodeInteraction {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text, substring, ignoreCase = true))
        return compose.onNodeWithText(text, substring, ignoreCase = true)
    }

    /** A bottom navigation tab by its label (never a screen title with the same text). */
    fun tab(@StringRes label: Int) {
        val name = str(label)
        val m = hasText(name) and androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)
        compose.waitUntil(10_000) { compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(m).performClick(); compose.waitForIdle()
    }

    /** Brew tab, Hario V60, Better 1-cup V60 (James Hoffmann, 15 g / 250 g, 5 steps). */
    fun openV60() {
        clickDesc("Hario V60", substring = true)
        click("Better 1-cup V60")
        waitText(str(R.string.start_brew))
    }
}
