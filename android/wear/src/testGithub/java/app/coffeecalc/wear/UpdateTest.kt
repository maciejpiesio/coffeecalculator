package app.coffeecalc.wear

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

/** W8: the offered APK is bounded before and while it is stored. */
class UpdateTest {
    private val sha = "a".repeat(64)

    @Test fun parsesAValidOffer() = assertEquals(ApkOffer(42, 1000, sha), parseApkPath("/dial/apk/42/1000/$sha"))

    @Test fun refusesDamagedOrOversizedOffers() {
        assertNull(parseApkPath("/dial/apk/42/1000"))
        assertNull(parseApkPath("/dial/apk/x/1000/$sha"))
        assertNull(parseApkPath("/dial/apk/42/0/$sha"))
        assertNull(parseApkPath("/dial/apk/42/${MAX_APK + 1}/$sha"))
        assertNull(parseApkPath("/dial/apk/42/1000/NOTHEX"))
    }

    @Test fun copyStopsPastTheDeclaredSize() {
        val out = ByteArrayOutputStream()
        assertEquals(10L, copyBounded(ByteArrayInputStream(ByteArray(10)), out, 10))
        assertThrows(IOException::class.java) { copyBounded(ByteArrayInputStream(ByteArray(200_000)), ByteArrayOutputStream(), 100_000) }
    }

    @Test fun payloadMatchesThePhoneFormat() = assertEquals("v1\n42\ndeclined\nabort", String(updatePayload(42, "declined", "abort"), Charsets.UTF_8))
}
