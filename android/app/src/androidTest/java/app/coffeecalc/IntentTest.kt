package app.coffeecalc

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import app.coffeecalc.timer.TimerService
import app.coffeecalc.timer.TimerState
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

class IntentTest : UiTest() {
    /** shared/test-vectors/share-link.json, decode case "catalog-recipe": an unmodified Ultimate V60 (deflate-raw). */
    private val link = "https://coffee.piesio.cloud/s#1z.fZLbbhMxEIZfxbLE3bZxSJNKKyEEVOIkIVBbQEJcmN1Z7O7aXnyIm0R7U4mH4F162bwX4z1UJQLurDl8_4zn39E1zecZraUuaU4tFLIFmuGjovmOyhRcr9iRMFWluNZHofFScZ9qoJQesKDijYMum5qxTYEXZmzFQs1VH24bDF2OAPKxz4E-jCGpNA4bFiyjEaOW5kuGbw-qfYHTpvd3iwNfKpp_SalTxr5iXio4h4Lmj-dYofj1p6F5lRqch9Zh-Y5yT_NEMymTqNf-frjnjTEqI1uuJLgtvyKmtne_9rdawjTrWOKitA3tumwAniwH4oIdIt_xBiKSSkNW7BGJZMGIm2DvTbDEjxnphdRD-p57OnKX_-Pij_wLPKT-Rp6z5QHxDBpZc4-7PviA_c1mf1vf_SQSg7hzuJokXoL2zYY4L22vQDhxrTE6I16APvyg_iZ_yL01qFRgD0rEMFHPLI-liZpUUksn0F9dh7d1uE_Rm4gH9BZelb5BVznyajQmTff3DZbQCwHkoaPIBRRCyx8h3TDYpC28b10-m8UYjzcm-PANjgujZmi3QjxdP3n2-mSjP2_r8w8G9bvf"

    // Explicit component: the debug build is not verified for the domain, so an implicit VIEW would open a chooser.
    private fun view() = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setClass(context, MainActivity::class.java)

    private fun assertPreview() {
        text(str(R.string.share_kind_recipe)).assertIsDisplayed()
        text("Ultimate V60").assertIsDisplayed()
    }

    @Test fun shareLinkColdStart() {
        prefs()
        launchFromLauncher(view())
        assertPreview()
    }

    /** Dial already open on another tab: the link reaches the same activity (singleTop, onNewIntent), no second copy. */
    @Test fun shareLinkWarmStart() {
        prefs()
        val first = launchFromLauncher()
        tab(R.string.journal)
        context.startActivity(view().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertPreview()
        assertSame(first, resumed().single())
    }

    /** The running brew's own notification: hide the session with Back, then send its content intent. */
    @Test fun notificationOpensTheSession() {
        prefs()
        val first = launchFromLauncher()
        openV60()
        click(str(R.string.start_brew))
        click(str(R.string.brew_start))
        compose.waitUntil(5_000) { TimerState.session != null }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { first.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { !TimerState.visible }
        val nm = context.getSystemService(NotificationManager::class.java)
        compose.waitUntil(5_000) { nm.activeNotifications.any { it.notification.contentIntent != null } }
        nm.activeNotifications.first { it.notification.contentIntent != null }.notification.contentIntent.send()
        compose.waitUntil(5_000) { TimerState.visible }
        text(str(R.string.pause)).assertIsDisplayed()
        assertTrue(TimerState.session != null)
        assertSame(first, resumed().single())
    }

    /** open_session with no session does nothing: the app stays on Brew. */
    @Test fun openSessionWithoutSession() {
        prefs()
        launch(Intent(context, MainActivity::class.java).putExtra(TimerService.EXTRA_OPEN_SESSION, true))
        desc("Hario V60", substring = true).assertIsDisplayed()
        assertFalse(TimerState.visible)
    }
}
