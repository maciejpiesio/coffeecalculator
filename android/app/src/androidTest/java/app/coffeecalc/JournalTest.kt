package app.coffeecalc

import androidx.compose.ui.test.assertIsDisplayed
import app.coffeecalc.timer.TimerState
import org.junit.Assert.assertEquals
import org.junit.Test

class JournalTest : UiTest() {
    /** V60 brew to the end, rating 4, Save and finish; the Journal tab shows it and Repeat opens the recipe again. */
    @Test fun saveWithRatingThenRepeat() {
        prefs()
        launch()
        openV60()
        brewToEnd()
        clickDesc(str(R.string.journal_rating_value, 4))
        click(str(R.string.journal_save_finish))
        compose.waitUntil(5_000) { TimerState.session == null }
        val state = AppState.get(context)
        assertEquals(1, state.journal.size)
        assertEquals(4, state.journal.single().rating)
        assertEquals("v60-hoffmann-1cup", state.journal.single().recipeId)

        tab(R.string.journal)
        click("Better 1-cup V60")
        click(str(R.string.journal_repeat))
        text(str(R.string.start_brew)).assertIsDisplayed()
        desc("${str(R.string.edit_value)}: Coffee 15 g").assertIsDisplayed()
    }
}

/** Start, Next through every step, Drawdown done: the session ends on Brew complete with the journal form. */
fun UiTest.brewToEnd() {
    click(str(R.string.start_brew))
    click(str(R.string.brew_start))
    compose.waitUntil(5_000) { TimerState.session != null }
    repeat(8) {
        if (compose.onAllNodes(androidx.compose.ui.test.hasText(str(R.string.drawdown_done))).fetchSemanticsNodes().isNotEmpty()) return@repeat
        clickDesc(str(R.string.next_step))
    }
    click(str(R.string.drawdown_done))
    text(str(R.string.brew_done))
}
