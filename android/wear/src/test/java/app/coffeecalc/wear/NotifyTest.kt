package app.coffeecalc.wear

import org.junit.Assert.assertEquals
import org.junit.Test

/** W7: fresh install asks, a denial asks again once, then settings; a blocked app or channel goes to settings. */
class NotifyTest {
    @Test fun freshInstallAsks() = assertEquals(NotifyAction.REQUEST, notifyAction(usable = false, granted = false, asked = false, rationale = false))
    @Test fun firstDenialAsksAgain() = assertEquals(NotifyAction.REQUEST, notifyAction(usable = false, granted = false, asked = true, rationale = true))
    @Test fun permanentDenialOpensSettings() = assertEquals(NotifyAction.SETTINGS, notifyAction(usable = false, granted = false, asked = true, rationale = false))
    @Test fun blockedChannelOpensSettings() = assertEquals(NotifyAction.SETTINGS, notifyAction(usable = false, granted = true, asked = true, rationale = false))
    @Test fun reEnabledNeedsNothing() = assertEquals(NotifyAction.NONE, notifyAction(usable = true, granted = true, asked = true, rationale = false))
}
