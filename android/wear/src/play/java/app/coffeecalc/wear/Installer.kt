package app.coffeecalc.wear

import android.content.Context
import com.google.android.gms.wearable.ChannelClient

/** play flavor: Google Play updates the watch app, so an APK from the phone is ignored. */
object Installer {
    fun receive(ctx: Context, channel: ChannelClient.Channel) {}
}
