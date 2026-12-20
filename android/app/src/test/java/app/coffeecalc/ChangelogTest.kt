package app.coffeecalc

import app.coffeecalc.domain.parseChangelog
import app.coffeecalc.domain.whatsNew
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangelogTest {
    private val log = parseChangelog(File("../../shared/data/changelog.json").readText())

    @Test fun shippedFileIsValid() {
        assertTrue(log.isNotEmpty())
        assertEquals(log.size, log.map { it.version }.distinct().size)
        // Newest first, dates never go up.
        assertEquals(log.map { it.date }.sortedDescending(), log.map { it.date })
        log.forEach { r -> assertTrue(r.version, r.items.isNotEmpty() && r.items.all { it.pl.isNotBlank() && it.en.isNotBlank() }) }
    }

    @Test fun currentVersionHasAnEntry() {
        val v = File("../gradle.properties").readLines().first { it.startsWith("dialVersionName=") }.substringAfter('=')
        // Bumping dialVersionName without a changelog entry fails here (and in release.sh).
        assertTrue("no changelog entry for $v", log.any { it.version == v })
    }

    @Test fun showsOnceAfterUpdate() {
        val v = log.first().version
        assertEquals(v, whatsNew(log, v, seen = null, enabled = true)?.version)
        assertEquals(v, whatsNew(log, v, seen = "1.0.0", enabled = true)?.version)
        assertNull(whatsNew(log, v, seen = v, enabled = true))
        assertNull(whatsNew(log, v, seen = null, enabled = false))
        assertNull(whatsNew(log, "9.9.9", seen = null, enabled = true))
    }
}
