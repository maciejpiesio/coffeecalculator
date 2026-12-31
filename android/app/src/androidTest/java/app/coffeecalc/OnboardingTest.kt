package app.coffeecalc

import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTest : UiTest() {
    @Test fun skipOpensTheApp() {
        prefs(onboarded = false)
        launch()
        click(str(R.string.skip))
        text(str(R.string.settings)).assertIsDisplayed()
        assertTrue(context.getSharedPreferences("cc", 0).getBoolean("onboarded", false))
    }

    @Test fun finishThroughEveryPage() {
        prefs(onboarded = false)
        launch()
        text(str(R.string.ob_methods)).assertIsDisplayed()
        click(str(R.string.next))
        text(str(R.string.ob_grinder)).assertIsDisplayed()
        click(str(R.string.next))
        text(str(R.string.ob_prefs)).assertIsDisplayed()
        click(str(R.string.ob_finish))
        text(str(R.string.ob_starters)).assertIsDisplayed()
        click(str(R.string.ob_open_app))
        text(str(R.string.settings)).assertIsDisplayed()
        assertTrue(context.getSharedPreferences("cc", 0).getBoolean("onboarded", false))
    }
}
