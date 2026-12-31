package app.coffeecalc.wear

import android.content.Context
import com.google.android.gms.wearable.ChannelClient

/** play flavor: Google Play updates the watch app, so an APK from the phone is ignored. */
object Installer {
    @Suppress("UNUSED_PARAMETER")
    fun canInstall(query: () -> Boolean): Boolean = false

    fun receive(ctx: Context, channel: ChannelClient.Channel) {}

    @Suppress("UNUSED_PARAMETER")
    fun resumePending(activity: android.app.Activity) {}
}
