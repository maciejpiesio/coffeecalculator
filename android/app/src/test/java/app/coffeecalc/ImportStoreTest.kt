package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ImportStoreTest {
    private val before = ImportedData(emptyList(), emptyList(), emptyList())
    private val after = before.copy(beans = listOf(BeanRecord("bean-a", 1, Bean("bean-a", "Kenya"))))

    @Test fun journalRollbackAndReplayKeepLocalTombstonesExactly() {
        val dir = Files.createTempDirectory("import-journal").toFile()
        try {
            val entry = readJournalEntry(json.parseToJsonElement(File("../../shared/test-vectors/journal.json").readText())
                .jsonObject.getValue("sort").jsonObject.getValue("input").jsonArray.first())!!
            val journal = JournalStore(File(dir, "journal.json"))
            val tombstone = JournalRecord("journal-deleted", 2)
            val original = before.copy(journalRecords = listOf(tombstone))
            val imported = original.copy(journal = listOf(entry), journalRecords = listOf(tombstone, JournalRecord(entry.id, 1, entry)))
            journal.writeRecords(original.journalRecords!!)
            val pending = File(dir, "import.json")
            val store = ImportStore(pending)
            assertTrue(runCatching {
                store.commit(original, imported) { data ->
                    journal.writeRecords(data.journalRecords!!)
                    if (data == imported) error("later store failed")
                }
            }.isFailure)
            assertEquals(original.journalRecords, journal.loadRecords().first)
            pending.writeText(json.encodeToString(imported))
            store.recover { journal.writeRecords(it.journalRecords!!) }
            assertEquals(imported.journalRecords, JournalStore(File(dir, "journal.json")).loadRecords().first)
        } finally { dir.deleteRecursively() }
    }

    @Test fun commitAndInterruptedCommitRecoverAllStoresTogether() {
        val dir = Files.createTempDirectory("import").toFile()
        try {
            val file = File(dir, "import.json")
            val store = ImportStore(file)
            var applied = before
            store.commit(before, after) { applied = it }
            assertEquals(after, applied)
            assertFalse(store.pending)
            // Process death after the single commit point, before all target stores were written.
            file.writeText(json.encodeToString(after))
            store.recover { applied = it }
            assertEquals(after, applied)
            assertFalse(store.pending)
            store.recover { fail("replayed completed import") }
        } finally { dir.deleteRecursively() }
    }

    @Test fun failedWriteRollsBackAndFailedRollbackIsRetriedOnStartup() {
        val dir = Files.createTempDirectory("import-failure").toFile()
        try {
            val file = File(dir, "import.json")
            val store = ImportStore(file)
            var applied = after
            assertTrue(runCatching { store.commit(before, after) {
                if (it == after) error("preferences failed")
                applied = it
            } }.isFailure)
            assertEquals(before, applied)
            assertFalse(store.pending)
            assertTrue(runCatching { store.commit(before, after) { error("disk unavailable") } }.isFailure)
            assertTrue(store.pending)
            store.recover { applied = it }
            assertEquals(before, applied)
            assertFalse(store.pending)
            assertFalse(File(dir, "import.json.tmp").exists())
        } finally { dir.deleteRecursively() }
    }

    @Test fun failedCommitPointNeverChangesTheStores() {
        val dir = Files.createTempDirectory("import-rename").toFile()
        try {
            val file = File(dir, "import.json").apply { mkdir() }
            File(file, "keep").writeText("original")
            assertTrue(runCatching { ImportStore(file).commit(before, after) { fail("applied before commit") } }.isFailure)
            assertEquals("original", File(file, "keep").readText())
        } finally { dir.deleteRecursively() }
    }
}
