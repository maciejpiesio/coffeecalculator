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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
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

    /** One transfer at a time; each in its own temp file, bounded by the declared size and [TIMEOUT_MS]. */
    private val busy = Mutex()
    private const val TIMEOUT_MS = 5 * 60_000L

    fun receive(ctx: Context, channel: ChannelClient.Channel) {
        val app = ctx.applicationContext
        scope.launch {
            val offer = parseApkPath(channel.path)
            val own = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
            val cc = Wearable.getChannelClient(app)
            busy.withLock {
                val f = File.createTempFile("update-", ".apk", app.cacheDir)
                val r = runCatching {
                    require(offer != null && offer.code > own) { "not newer" }
                    // A blocked read ignores coroutine cancellation; closing the channel ends it.
                    val watchdog = scope.launch { delay(TIMEOUT_MS); runCatching { cc.close(channel) } }
                    try { cc.getInputStream(channel).await().use { i -> f.outputStream().use { copyBounded(i, it, offer.size) } } }
                    finally { watchdog.cancel() }
                    require(f.length() == offer.size && sha256(f) == offer.sha) { "damaged" }
                    install(app, f, offer.code, channel.nodeId)
                }
                runCatching { cc.close(channel) }
                f.delete()
                // An older offer is no failure (nothing to retry); anything else lets the phone retry.
                r.exceptionOrNull()?.takeIf { offer == null || offer.code > own }?.let { report(app, channel.nodeId, offer?.code ?: 0, "failed", it.message ?: it.javaClass.simpleName) }
            }
        }
    }

    /** Tells the phone that installing [code] did not happen, so it offers the update again. */
    fun report(ctx: Context, node: String, code: Long, status: String, reason: String) {
        if (node.isEmpty()) return
        scope.launch { runCatching { Wearable.getMessageClient(ctx).sendMessage(node, Paths.UPDATE, updatePayload(code, status, reason.take(200))).await() } }
    }

    private fun install(ctx: Context, apk: File, code: Long, node: String) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(ctx.packageName) }
        val id = pi.createSession(params)
        try {
            pi.openSession(id).use { s ->
                s.openWrite("dial-wear.apk", 0, apk.length()).use { o -> apk.inputStream().use { it.copyTo(o) }; s.fsync(o) }
                val result = Intent(ctx, Result::class.java).putExtra("code", code).putExtra("node", node)
                val status = PendingIntent.getBroadcast(ctx, id, result, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                s.commit(status.intentSender)
            }
        } catch (e: Exception) {
            runCatching { pi.abandonSession(id) } // a failed write or commit leaves no session behind
            throw e
        }
    }

    private fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").run {
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; update(b, 0, n) } }
        digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * The install outcome. Pending: the user must confirm (and, the first time, allow Dial to install apps). Declined or failed:
     * the phone hears it and may offer the update again. Success replaces this app; [Replaced] then publishes the new version.
     */
    class Result : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            if (status == PackageInstaller.STATUS_SUCCESS) return
            if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
                ctx.getSystemService(NotificationManager::class.java).cancel(ID)
                report(ctx.applicationContext, intent.getStringExtra("node") ?: "", intent.getLongExtra("code", 0),
                    if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "declined" else "failed",
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $status")
                return
            }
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
