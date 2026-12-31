package app.coffeecalc

import androidx.compose.ui.test.assertIsDisplayed
import androidx.lifecycle.Lifecycle
import app.coffeecalc.domain.journalSnapshot
import app.coffeecalc.domain.localDate
import app.coffeecalc.ui.statsPollMs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.util.TimeZone

/** Lifecycle adapter coverage; these tests keep the same StatsScreen composition mounted. */
class StatsTimeTest : UiTest() {
    private val originalZone = TimeZone.getDefault()
    @After fun resetZone() { TimeZone.setDefault(originalZone); statsPollMs = 30_000L }

    private fun openStats() {
        prefs()
        TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
        launch()
        compose.runOnIdle {
            val state = AppState.get(context)
            val now = System.currentTimeMillis()
            val high = ZoneId.of("Pacific/Kiritimati")
            val low = ZoneId.of("Etc/GMT+12")
            val highStart = localDate(now, high.id).minusDays(6).atStartOfDay(high).toInstant().toEpochMilli()
            val lowStart = localDate(now, low.id).minusDays(6).atStartOfDay(low).toInstant().toEpochMilli()
            val cutoff = if (lowStart < highStart) lowStart else localDate(now, low.id).plusDays(1).atStartOfDay(low).toInstant().toEpochMilli() - 1
            val recipe = state.catalog.brew.recipes.first()
            assertTrue(state.saveJournal(journalSnapshot(recipe, 200.0, 16.0, "manual", now, "journal-now")))
            assertTrue(state.saveJournal(journalSnapshot(recipe, 200.0, 16.0, "manual", cutoff, "journal-cutoff")))
            state.updateStatsPeriod("7d")
        }
        tab(R.string.journal)
        click(str(R.string.stats))
        text("1").assertIsDisplayed()
    }

    @Test fun timezoneChangeOnResumeRecomputesTheMountedRange() {
        openStats()
        scenario!!.moveToState(Lifecycle.State.CREATED)
        TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT+12"))
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        text("2").assertIsDisplayed()
    }

    @Test fun timezoneAndLocalDayChangeWhileVisibleRecomputeWithoutRemounting() {
        statsPollMs = 200L // the production poll is 30 s; each poll reads this value (T-157)
        openStats()
        TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT+12"))
        waitText("2", timeout = 5_000)
        text("2").assertIsDisplayed()
    }
}
