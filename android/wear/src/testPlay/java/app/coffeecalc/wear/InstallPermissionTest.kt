package app.coffeecalc.wear

import org.junit.Assert.*
import org.junit.Test

class InstallPermissionTest {
    @Test fun playNeverQueriesInstallPermission() {
        assertFalse(Installer.canInstall { error("Play has no REQUEST_INSTALL_PACKAGES permission") })
    }
}
