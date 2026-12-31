package app.coffeecalc

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings, Watch differs per store flavor: github installs over wireless ADB, play points to Google Play only. */
class WatchPageTest : UiTest() {
    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    @Test fun watchPageMatchesTheFlavor() {
        prefs()
        launch()
        tab(R.string.settings)
        click(str(R.string.watch))
        text(str(R.string.watch_none)).assertIsDisplayed() // no paired watch on the emulator
        compose.waitForIdle()
        if (BuildConfig.SIDELOAD) {
            click(str(R.string.watch_adb))
            text(str(R.string.watch_code)).assertExists()
            assertEquals(0, count(str(R.string.watch_play)))
        } else {
            text(str(R.string.watch_play)).assertIsDisplayed()
            assertEquals(0, count(str(R.string.watch_adb)))
        }
    }
}
