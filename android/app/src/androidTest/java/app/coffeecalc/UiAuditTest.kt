package app.coffeecalc

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import app.coffeecalc.domain.journalSnapshot
import app.coffeecalc.timer.TimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards for the Android UI audit (c-uxand A1-A15) at the sizes where they failed on dial36 (sw361dp). */
class UiAuditTest : UiTest() {
    private fun layout(text: String, substring: Boolean = false): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onAllNodes(hasText(text, substring), useUnmergedTree = true).onFirst()
            .also { runCatching { it.performScrollTo() }; it.assertIsDisplayed() }
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    /** Every line ends at a space or at the end: no word is broken across lines, nothing is cut or ellipsized. */
    private fun assertWholeWords(l: TextLayoutResult) {
        val t = l.layoutInput.text.text
        assertFalse("Truncated $t", l.multiParagraph.didExceedMaxLines)
        assertEquals("Missing text $t", t.length, l.getLineEnd(l.lineCount - 1))
        for (i in 0 until l.lineCount - 1) {
            val end = l.getLineEnd(i)
            assertTrue("Split word in \"$t\" at $end", t[end - 1].isWhitespace() || t.getOrNull(end)?.isWhitespace() == true || t[end - 1] in ",·–-")
        }
    }

    private fun withFontScale(scale: Float, body: () -> Unit) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val old = context.resources.configuration.fontScale
        automation.executeShellCommand("settings put system font_scale $scale").close()
        try { body() } finally { automation.executeShellCommand("settings put system font_scale $old").close() }
    }

    /** A1: a long value next to "Most used grinder" wraps beside it; the key keeps whole words. */
    @Test fun statisticsKeysKeepWholeWords() {
        prefs()
        launch()
        compose.runOnIdle {
            val state = AppState.get(context)
            val recipe = state.catalog.brew.recipes.first()
            val now = System.currentTimeMillis()
            for (i in 0 until 3) assertTrue(state.saveJournal(journalSnapshot(recipe, 250.0, 16.6, "manual", now - i * 60_000L, "journal-a1-$i")
                .copy(grinderId = "c40", grinderName = "Comandante C40 MK4 Nitro Blade with a long name")))
        }
        tab(R.string.journal)
        click(str(R.string.stats))
        assertWholeWords(layout(str(R.string.stats_grinder)))
        assertWholeWords(layout("Comandante C40", substring = true))
    }

    /** A3 + A9: at 200 % the ring clock, the cumulative target and the plan bar stay on screen after a step change. */
    @Test fun brewAtTwoHundredPercentKeepsClockAndBarAfterStepChange() = withFontScale(2f) {
        prefs()
        launch()
        compose.waitUntil(5_000) { context.resources.configuration.fontScale == 2f }
        openV60()
        click(str(R.string.start_brew))
        click(str(R.string.brew_start))
        compose.waitUntil(5_000) { TimerState.session != null }
        clickDesc(str(R.string.next_step))
        compose.waitForIdle()
        compose.onNode(hasContentDescription(str(R.string.plan_progress, 0, "").substringAfter("0").substringBefore(","), substring = true)).assertIsDisplayed()
        compose.onAllNodes(hasText("${str(R.string.of)} 0:25"), useUnmergedTree = true).onFirst().assertIsDisplayed()
        // The target under the ring and the current row both show the cumulative target.
        assertTrue(compose.onAllNodes(hasText("100 g", substring = true), useUnmergedTree = true).fetchSemanticsNodes().size >= 2)
        assertWholeWords(layout("Hario V60 · Better 1-cup V60"))
    }

    /** A5: with the journal on, Save and finish and Skip are in the fixed bar, visible without scrolling the form. */
    @Test fun brewEndPrimaryActionIsInTheBar() {
        prefs()
        launch()
        openV60()
        brewToEnd()
        compose.onNode(hasText(str(R.string.journal_save_finish))).assertIsDisplayed()
        compose.onNode(hasText(str(R.string.skip))).assertIsDisplayed()
        text("Better 1-cup V60").assertIsDisplayed()
        click(str(R.string.journal_save_finish))
        compose.waitUntil(5_000) { TimerState.session == null }
        assertEquals(1, AppState.get(context).journal.size)
    }

    /** A4: the screen under the brew overlay is hidden from accessibility services while the overlay shows. */
    @Test fun brewOverlayHidesTheCoveredScreen() {
        prefs()
        launch()
        openV60()
        click(str(R.string.start_brew))
        waitText(str(R.string.brew_start))
        val covered = compose.onAllNodes(hasText(str(R.string.start_brew)), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(covered.isNotEmpty())
        fun hidden(n: SemanticsNode?): Boolean = n != null && (SemanticsProperties.HideFromAccessibility in n.config || hidden(n.parent))
        covered.forEach { assertTrue("Covered node exposed", hidden(it)) }
    }

    /** A7: connected choice labels are never cut ("0.001 g", "System"). */
    @Test fun choiceLabelsAreNotCut() {
        prefs()
        launch()
        tab(R.string.settings)
        click(str(R.string.general))
        for (label in listOf("0.001 g", str(R.string.system))) assertWholeWords(layout(label))
    }
}
