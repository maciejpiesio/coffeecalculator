package app.coffeecalc

import android.app.LocaleManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import app.coffeecalc.domain.Status
import app.coffeecalc.timer.TimerState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

class ConfigTest : UiTest() {
    private val locales get() = context.getSystemService(LocaleManager::class.java)
    // Per-app locales live in the system, not in app data: the orchestrator's clear does not reset them.
    @Before @After fun systemLocale() { locales.applicationLocales = LocaleList.getEmptyLocaleList() }

    private fun pl(id: Int) = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("pl")) }).getString(id)

    /** Settings, General, Polski: the activity is recreated in Polish on the same page; English brings it back. */
    @Test fun languageSwitchKeepsThePage() {
        prefs()
        launch()
        tab(R.string.settings)
        click(str(R.string.general))
        click(str(R.string.imperial)) // a setting changed before the switch must survive it
        click("Polski")
        text(pl(R.string.language)).assertIsDisplayed()
        text(pl(R.string.general)).assertIsDisplayed()
        assertEquals("pl", locales.applicationLocales[0].language)
        assertEquals(app.coffeecalc.domain.Units.IMPERIAL, AppState.get(context).units)
        click("English")
        text(str(R.string.language)).assertIsDisplayed()
        text(str(R.string.general)).assertIsDisplayed()
    }

    private fun rotate(orientation: Int) {
        scenario!!.onActivity { it.requestedOrientation = orientation }
        compose.waitUntil(10_000) {
            var ok = false
            scenario!!.onActivity { ok = (it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) == (orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) }
            ok
        }
        compose.waitForIdle()
    }

    /** A typed dose and the open recipe survive landscape and back. */
    @Test fun rotationKeepsTheRecipe() {
        prefs()
        launch()
        openV60()
        clickDesc("${str(R.string.edit_value)}: Coffee 15 g")
        compose.onNode(isFocused()).performTextReplacement("18")
        compose.onNode(isFocused()).performImeAction()
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        desc("${str(R.string.edit_value)}: Coffee 18 g").assertExists()
        text("Better 1-cup V60").assertExists()
        rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        desc("${str(R.string.edit_value)}: Coffee 18 g").assertIsDisplayed()
    }

    /** A paused session stays paused, on screen, at the same step, through both rotations. */
    @Test fun rotationKeepsTheSession() {
        prefs()
        launch()
        openV60()
        click(str(R.string.start_brew))
        click(str(R.string.brew_start))
        compose.waitUntil(5_000) { TimerState.session != null }
        clickDesc(str(R.string.next_step))
        click(str(R.string.pause))
        val before = TimerState.session!!
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        text(str(R.string.resume)).assertExists()
        rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        text(str(R.string.resume)).assertIsDisplayed()
        assertEquals(Status.PAUSED, TimerState.session!!.status)
        assertEquals(before, TimerState.session)
        click(str(R.string.resume))
        text(str(R.string.pause)).assertIsDisplayed()
    }
}
