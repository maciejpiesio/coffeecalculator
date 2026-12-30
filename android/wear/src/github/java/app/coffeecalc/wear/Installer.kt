package app.coffeecalc.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Installs the APK the phone streams over `/dial/apk/<versionCode>/<size>/<sha256>`. */
object Installer {
    fun canInstall(query: () -> Boolean): Boolean = query()

    /** The last install confirmation, for the activity to start in the foreground (works without notifications). */
    @Volatile private var pending: Intent? = null

    fun resumePending(activity: android.app.Activity) {
        val confirm = pending ?: return
        pending = null
        runCatching { activity.startActivity(confirm) }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val CHANNEL = "update"
    private const val ID = 2

    fun receive(ctx: Context, channel: ChannelClient.Channel) {
        val app = ctx.applicationContext
        scope.launch {
            val parts = channel.path.removePrefix(Paths.APK).trim('/').split('/')
            val code = parts.getOrNull(0)?.toLongOrNull()
            val size = parts.getOrNull(1)?.toLongOrNull()
            val sha = parts.getOrNull(2)
            val own = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
            val cc = Wearable.getChannelClient(app)
            val f = File(app.cacheDir, "update.apk")
            runCatching {
                require(code != null && size != null && sha != null && code > own) { "not newer" }
                cc.getInputStream(channel).await().use { i -> f.outputStream().use { i.copyTo(it) } }
                require(f.length() == size && sha256(f) == sha) { "damaged" }
                install(app, f)
            }
            runCatching { cc.close(channel) }
            f.delete()
        }
    }

    private fun install(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(ctx.packageName) }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("dial-wear.apk", 0, apk.length()).use { o -> apk.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            val status = PendingIntent.getBroadcast(ctx, id, Intent(ctx, Result::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            s.commit(status.intentSender)
        }
    }

    private fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").run {
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; update(b, 0, n) } }
        digest().joinToString("") { "%02x".format(it) }
    }

    /** The system needs the user to confirm (and, the first time, to allow Dial to install apps). */
    class Result : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE) != PackageInstaller.STATUS_PENDING_USER_ACTION) return
            @Suppress("DEPRECATION") val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            pending = confirm // opening Dial on the watch shows it, even with notifications off
            // Background activity starts may be blocked, so the notification is the reliable path.
            runCatching { ctx.startActivity(confirm) }
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.update_channel), NotificationManager.IMPORTANCE_HIGH))
            val tap = PendingIntent.getActivity(ctx, 1, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching {
                nm.notify(ID, Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_timer)
                    .setContentTitle(ctx.getString(R.string.update_ready)).setContentIntent(tap).setAutoCancel(true).build())
            }
        }
    }

    /** After an update: tell the phone the new version. */
    class Replaced : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            ctx.getSystemService(NotificationManager::class.java).cancel(ID)
            WatchState.publishVersion(ctx)
        }
    }
}
