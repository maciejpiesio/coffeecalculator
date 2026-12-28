package app.coffeecalc

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import app.coffeecalc.timer.TimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class BrewFlowTest : UiTest() {
    @Test fun typeDoseOnV60() {
        prefs()
        launch()
        openV60()
        clickDesc("${str(R.string.edit_value)}: Coffee 15 g")
        compose.onNode(isFocused()).performTextReplacement("20")
        compose.onNode(isFocused()).performImeAction()
        // 20 g at the exact 250/15 ratio: 333 g water.
        text("333 g").assertIsDisplayed()
        desc("${str(R.string.edit_value)}: Coffee 20 g").assertIsDisplayed()
    }

    @Test fun startPauseResumeNextFinish() {
        prefs()
        launch()
        openV60()
        click(str(R.string.start_brew))
        click(str(R.string.brew_start))
        compose.waitUntil(5_000) { TimerState.session != null }
        click(str(R.string.pause))
        text(str(R.string.resume)).assertIsDisplayed()
        assertEquals(app.coffeecalc.domain.Status.PAUSED, TimerState.session!!.status)
        click(str(R.string.resume))
        text(str(R.string.pause)).assertIsDisplayed()
        // Next through every step; past the last one the session runs over plan until Drawdown done.
        var taps = 0
        while (compose.onAllNodesWithText(str(R.string.drawdown_done)).fetchSemanticsNodes().isEmpty()) {
            check(++taps <= 8) { "no overtime after $taps Next taps" }
            clickDesc(str(R.string.next_step))
        }
        assertEquals(5, taps) // Better 1-cup V60: five pours, then the 3:00 drawdown end
        click(str(R.string.drawdown_done))
        text(str(R.string.brew_done)).assertIsDisplayed()
        assertNotNull(TimerState.session)
    }
}
