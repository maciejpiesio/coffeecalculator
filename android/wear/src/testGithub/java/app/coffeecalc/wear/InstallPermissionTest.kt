package app.coffeecalc.wear

import org.junit.Assert.*
import org.junit.Test

class InstallPermissionTest {
    @Test fun githubPublishesTheActualPermission() {
        assertTrue(Installer.canInstall { true })
        assertFalse(Installer.canInstall { false })
    }
}
