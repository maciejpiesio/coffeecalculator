package app.coffeecalc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModulesTest {
    @Test fun moduleDestinationsFollowTheirOwnSwitchOnly() {
        for (journal in listOf(false, true)) for (water in listOf(false, true)) {
            assertEquals(journal, Dest.Journal.enabled(journal, water))
            assertEquals(water, Dest.Water.enabled(journal, water))
            for (dest in listOf(Dest.Brew, Dest.Mine, Dest.Settings, Dest.Search,
                Dest.AllMethods, Dest.Method("v60"), Dest.SettingsPage("general"), Dest.Recipe("recipe"))) {
                assertTrue(dest.enabled(journal, water))
            }
        }
    }
}
