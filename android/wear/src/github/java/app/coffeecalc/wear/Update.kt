package app.coffeecalc.wear

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** An APK offered over `/dial/apk/<versionCode>/<size>/<sha256>`. */
data class ApkOffer(val code: Long, val size: Long, val sha: String)

/** Largest APK accepted (a debug build is ~30 MB): a bigger declared size is refused before any byte is stored. */
const val MAX_APK = 128L * 1024 * 1024

fun parseApkPath(path: String): ApkOffer? {
    val p = path.removePrefix(Paths.APK).trim('/').split('/')
    if (p.size != 3) return null
    val code = p[0].toLongOrNull() ?: return null
    val size = p[1].toLongOrNull()?.takeIf { it in 1..MAX_APK } ?: return null
    val sha = p[2].takeIf { Regex("[0-9a-f]{64}").matches(it) } ?: return null
    return ApkOffer(code, size, sha)
}

/** Copies at most [limit] bytes; a longer stream fails at once instead of filling storage. Returns the bytes copied. */
fun copyBounded(i: InputStream, o: OutputStream, limit: Long): Long {
    val b = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = i.read(b)
        if (n < 0) return total
        total += n
        if (total > limit) throw IOException("longer than declared")
        o.write(b, 0, n)
    }
}

/** Install outcome for the phone, message `/dial/update`: `v1\n<versionCode>\n<declined|failed>\n<reason>` (app/.../WearUpdate.kt). */
fun updatePayload(code: Long, status: String, reason: String) = "v1\n$code\n$status\n$reason".toByteArray(Charsets.UTF_8)
