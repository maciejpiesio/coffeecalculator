package app.coffeecalc

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.coffeecalc.timer.TimerState
import org.junit.Test

class BeanStockTest : UiTest() {
    /** QA-003 slice: a tracked 250 g bag, two 15 g V60 brews saved to the journal, 235 g then 220 g left. */
    @Test fun twoBrewsDeductFromTheBag() {
        prefs()
        launch()
        tab(R.string.journal)
        click(str(R.string.bean_add))
        compose.onNode(hasSetTextAction() and hasText(str(R.string.bean_name))).performTextInput("Kenya Test")
        compose.onNode(isToggleable()).also { it.performScrollTo() }.performClick()
        compose.onNode(hasSetTextAction() and hasText(str(R.string.bean_track_grams))).also { it.performScrollTo() }.performTextInput("250")
        click(str(R.string.bean_save))
        text(str(R.string.bean_left, "250 g"), substring = true).assertIsDisplayed()

        for (left in listOf("235 g", "220 g")) {
            tab(R.string.brew)
            openV60()
            click("Kenya Test")
            brewToEnd()
            click(str(R.string.journal_save_finish))
            compose.waitUntil(5_000) { TimerState.session == null }
            text(str(R.string.bean_notice_left, left), substring = true).assertIsDisplayed()
            click(str(R.string.bean_dismiss))
            tab(R.string.journal)
            text(str(R.string.bean_left, left), substring = true).assertIsDisplayed()
        }
    }
}
