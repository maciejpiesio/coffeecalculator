package app.coffeecalc.wear

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** The watch as the Data Layer sees it. [code] is null while Dial is not on the watch (or too old to report). */
data class WatchInfo(val node: String, val name: String, val code: Long?, val versionName: String?, val canInstall: Boolean)

enum class Sync { IDLE, SENDING, SENT, FAILED }

/** Watch version check and APK delivery over the Data Layer (Bluetooth); the watch installs it itself. */
object WearUpdate {
    var watch by mutableStateOf<WatchInfo?>(null)
        private set
    var sync by mutableStateOf(Sync.IDLE)
        private set

    fun ownCode(ctx: Context) = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode

    /** The bundled watch APK, copied once per version to cache (Kadb and the channel need a file and its size). */
    suspend fun apk(ctx: Context): File = withContext(Dispatchers.IO) {
        val f = File(ctx.cacheDir, "dial-wear-${ownCode(ctx)}.apk")
        if (!f.exists()) {
            ctx.cacheDir.listFiles { x -> x.name.startsWith("dial-wear-") }?.forEach { it.delete() }
            val tmp = File(ctx.cacheDir, "dial-wear.tmp")
            ctx.assets.open("wear/dial-wear.apk").use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.renameTo(f)
        }
        f
    }

    suspend fun refresh(ctx: Context): WatchInfo? = runCatching {
        val node = Wearable.getNodeClient(ctx).connectedNodes.await().firstOrNull { it.isNearby }
            ?: Wearable.getNodeClient(ctx).connectedNodes.await().firstOrNull()
        node?.let { n ->
            val items = Wearable.getDataClient(ctx).getDataItems(Uri.Builder().scheme("wear").path(Paths.WATCH).build()).await()
            val map = try { items.firstOrNull { it.uri.host == n.id }?.let { DataMapItem.fromDataItem(it).dataMap } } finally { items.release() }
            WatchInfo(n.id, n.displayName, map?.getLong("versionCode"), map?.getString("versionName"), map?.getBoolean("canInstall") ?: false)
        }
    }.getOrNull().also { watch = it }

    fun outdated(ctx: Context) = watch?.code?.let { it < ownCode(ctx) } == true

    /** Streams the APK to the watch, which checks size and SHA-256 and asks the user to install. */
    suspend fun send(ctx: Context): Boolean {
        val w = watch ?: return false
        sync = Sync.SENDING
        val ok = runCatching {
            val f = apk(ctx)
            val path = "${Paths.APK}/${ownCode(ctx)}/${f.length()}/${withContext(Dispatchers.IO) { sha256(f) }}"
            val cc = Wearable.getChannelClient(ctx)
            val ch = cc.openChannel(w.node, path).await()
            try {
                val out = cc.getOutputStream(ch).await()
                withContext(Dispatchers.IO) { out.use { o -> f.inputStream().use { it.copyTo(o) } } }
            } finally { runCatching { cc.close(ch) } }
        }.isSuccess
        sync = if (ok) Sync.SENT else Sync.FAILED
        return ok
    }

    /** On app start: a watch with an older Dial gets the new one, once per version. */
    suspend fun autoSync(ctx: Context) {
        val w = refresh(ctx) ?: return
        val prefs = ctx.getSharedPreferences("cc", Context.MODE_PRIVATE)
        val own = ownCode(ctx)
        if (w.code == null || w.code >= own || prefs.getLong("wear.sent", 0) == own) return
        if (send(ctx)) prefs.edit().putLong("wear.sent", own).apply()
    }

    fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").run {
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; update(b, 0, n) } }
        digest().joinToString("") { "%02x".format(it) }
    }
}
