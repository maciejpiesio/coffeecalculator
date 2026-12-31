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

/** How long a sent version waits for the watch (install or a reported failure) before it is offered again. */
const val PENDING_MS = 24 * 60 * 60_000L

/**
 * Whether autoSync offers [own] to a watch at [watchCode]. Done only once the watch reports that version installed; a version
 * sent to this node ([pending] = "<code>:<sentAt>") waits for the user, unless the watch reported a failure (pending cleared)
 * or [PENDING_MS] passed (a watch up to 1.20 never reports).
 */
fun shouldSend(watchCode: Long?, own: Long, pending: String?, now: Long): Boolean {
    if (watchCode == null || watchCode >= own) return false
    val p = pending?.split(':')
    val code = p?.getOrNull(0)?.toLongOrNull()
    val at = p?.getOrNull(1)?.toLongOrNull()
    return !(code == own && at != null && now - at in 0 until PENDING_MS)
}

/** `/dial/update` payload `v1\n<code>\n<status>\n<reason>` from the watch (wear/.../Update.kt); null when damaged. */
data class UpdateResult(val code: Long, val status: String, val reason: String)
fun parseUpdateResult(data: ByteArray?): UpdateResult? {
    val p = data?.toString(Charsets.UTF_8)?.split('\n', limit = 4) ?: return null
    if (p.size < 4 || p[0] != "v1") return null
    return UpdateResult(p[1].toLongOrNull() ?: return null, p[2], p[3])
}

/** Watch version check and APK delivery over the Data Layer (Bluetooth); the watch installs it itself. */
object WearUpdate {
    var watch by mutableStateOf<WatchInfo?>(null)
        private set
    var sync by mutableStateOf(Sync.IDLE)
        private set
    /** Why the last sent version was not installed, as the watch reported it. */
    var failure by mutableStateOf<String?>(null)
        private set

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("cc", Context.MODE_PRIVATE)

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
    }.getOrNull().also { w ->
        watch = w
        // Installed: the update for this node is done.
        if (w?.code != null && w.code >= ownCode(ctx)) { prefs(ctx).edit().remove("wear.pending.${w.node}").apply(); if (sync == Sync.SENT) sync = Sync.IDLE; failure = null }
    }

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
        // Sent is transfer only: the version waits per node for the watch to install it or report why not.
        if (ok) { prefs(ctx).edit().putString("wear.pending.${w.node}", "${ownCode(ctx)}:${System.currentTimeMillis()}").apply(); failure = null }
        sync = if (ok) Sync.SENT else Sync.FAILED
        return ok
    }

    /** The watch reported that the sent version was declined or failed: it is offered again (next start or Settings). */
    fun onResult(ctx: Context, node: String, data: ByteArray?) {
        val r = parseUpdateResult(data) ?: return
        prefs(ctx).edit().remove("wear.pending.$node").apply()
        if (r.code == ownCode(ctx)) { failure = "${r.status}: ${r.reason}"; sync = Sync.FAILED }
    }

    /** On app start: a watch with an older Dial gets the new one, until it is installed (per watch and version). */
    suspend fun autoSync(ctx: Context) {
        val w = refresh(ctx) ?: return
        prefs(ctx).edit().remove("wear.sent").apply() // up to 1.20: one global flag that suppressed retries
        if (shouldSend(w.code, ownCode(ctx), prefs(ctx).getString("wear.pending.${w.node}", null), System.currentTimeMillis())) send(ctx)
    }

    fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").run {
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; update(b, 0, n) } }
        digest().joinToString("") { "%02x".format(it) }
    }
}
