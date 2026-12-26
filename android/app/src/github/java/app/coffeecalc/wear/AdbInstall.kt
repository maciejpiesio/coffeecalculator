package app.coffeecalc.wear

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.compose.runtime.mutableStateListOf
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.cert.KadbCert
import com.flyfishxu.kadb.cert.OkioFilePrivateKeyStore
import java.io.File
import java.net.Inet4Address
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath

data class Endpoint(val name: String, val host: String, val port: Int) {
    val address get() = "$host:$port"
}

/** Wireless debugging endpoints on the local network (the watch advertises them while the screen is open). */
class AdbDiscovery(ctx: Context) {
    private val nsd = ctx.getSystemService(NsdManager::class.java)
    private val exec = ctx.mainExecutor
    val pairing = mutableStateListOf<Endpoint>()
    val connect = mutableStateListOf<Endpoint>()
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val callbacks = mutableListOf<NsdManager.ServiceInfoCallback>()

    fun start() {
        listOf("_adb-tls-pairing._tcp" to pairing, "_adb-tls-connect._tcp" to connect).forEach { (type, list) ->
            val l = object : NsdManager.DiscoveryListener {
                override fun onServiceFound(info: NsdServiceInfo) = resolve(info, list)
                override fun onServiceLost(info: NsdServiceInfo) { list.removeAll { it.name == info.serviceName } }
                override fun onDiscoveryStarted(type: String) {}
                override fun onDiscoveryStopped(type: String) {}
                override fun onStartDiscoveryFailed(type: String, code: Int) {}
                override fun onStopDiscoveryFailed(type: String, code: Int) {}
            }
            runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, null, exec, l); listeners += l }
        }
    }

    private fun resolve(info: NsdServiceInfo, list: MutableList<Endpoint>) {
        val cb = object : NsdManager.ServiceInfoCallback {
            override fun onServiceUpdated(s: NsdServiceInfo) {
                val host = s.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress ?: return
                list.removeAll { it.name == s.serviceName }
                list += Endpoint(s.serviceName, host, s.port)
            }
            override fun onServiceLost() { list.removeAll { it.name == info.serviceName } }
            override fun onServiceInfoCallbackRegistrationFailed(code: Int) {}
            override fun onServiceInfoCallbackUnregistered() {}
        }
        runCatching { nsd.registerServiceInfoCallback(info, exec, cb); callbacks += cb }
    }

    fun stop() {
        listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } }
        callbacks.forEach { runCatching { nsd.unregisterServiceInfoCallback(it) } }
        listeners.clear(); callbacks.clear()
    }
}

/** First install of the watch app over wireless ADB (Kadb: SPAKE2 pairing, TLS, `cmd package install`). */
object AdbInstall {
    @Volatile private var ready = false

    private fun keys(ctx: Context): Unit = synchronized(this) {
        if (ready) return
        val f = File(ctx.filesDir, "adb/adbkey").apply { parentFile?.mkdirs() }
        KadbCert.configure(OkioFilePrivateKeyStore(f.toOkioPath()))
        ready = true
    }

    /** The 6-digit code from the watch's "Pair new device" screen. Throws on a wrong code or an expired port. */
    suspend fun pair(ctx: Context, host: String, port: Int, code: String) {
        withContext(Dispatchers.IO) { keys(ctx) }
        Kadb.pair(host, port, code.trim(), "Dial")
    }

    suspend fun install(ctx: Context, host: String, port: Int) = withContext(Dispatchers.IO) {
        keys(ctx)
        val apk = WearUpdate.apk(ctx)
        Kadb.create(host, port, connectTimeout = 10_000, socketTimeout = 120_000).use { it.install(apk, "-r") }
    }
}

/** "host:port" typed by the user; null when it does not parse. */
fun parseAddress(s: String): Pair<String, Int>? {
    val i = s.trim().lastIndexOf(':')
    if (i <= 0) return null
    val port = s.trim().substring(i + 1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    return s.trim().substring(0, i) to port
}
