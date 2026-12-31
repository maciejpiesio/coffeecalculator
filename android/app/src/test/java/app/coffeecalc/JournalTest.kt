package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.io.File
import java.nio.file.Files

class JournalTest {
    private val vectors = json.parseToJsonElement(File("../../shared/test-vectors/journal.json").readText()).jsonObject
    private fun entries(raw: JsonElement) = raw.jsonArray.map { requireNotNull(readJournalEntry(it)) }
    private val sample get() = entries(vectors.getValue("sort").jsonObject.getValue("input")).first()

    private val catalog get() = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())

    @Test fun unsupportedTimestampDoesNotDiscardOtherRecords() {
        val dir = Files.createTempDirectory("journal-time-bound").toFile()
        try {
            val bad = sample.copy(id = "journal-future", brewedAt = 253402300800000L)
            val raw = json.encodeToString(listOf(sample, bad))
            val merged = mergeJournal(emptyList(), json.parseToJsonElement(raw).jsonArray)
            assertEquals(1, merged.rejected)
            assertEquals(listOf(sample), merged.entries)
            val file = File(dir, "journal.json").apply { writeText(raw) }
            assertEquals(listOf(sample) to true, JournalStore(file).load())
            assertEquals(raw, dir.listFiles()!!.single { it.name.startsWith("journal.json.damaged.") }.readText())
            assertEquals(listOf(sample) to false, JournalStore(file).load())
        } finally { dir.deleteRecursively() }
    }

    @Test fun queuedWritesStayOrderedAndContinueAfterFailure() = runBlocking {
        val dir = Files.createTempDirectory("journal-queue").toFile()
        val release = CountDownLatch(1)
        try {
            val file = File(dir, "journal.json")
            val store = JournalStore(file)
            store.write(listOf(sample))
            val queue = JournalIoQueue()
            val started = CountDownLatch(1)
            val order = mutableListOf<Int>()
            val first = queue.submit {
                started.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                order.add(1)
                store.writeValidatedRecords(listOf(JournalRecord(sample.id, 2, sample.copy(note = "first"))))
            }
            assertTrue(started.await(10, TimeUnit.SECONDS))
            val failed = queue.submit {
                order.add(2)
                val previous = file.readText()
                val temp = File(dir, "journal.json.tmp")
                check(temp.mkdir())
                File(temp, "blocked").writeText("occupied")
                try {
                    assertTrue(runCatching { store.writeValidatedRecords(listOf(JournalRecord(sample.id, 3, sample.copy(note = "failed")))) }.isFailure)
                    assertEquals(previous, file.readText())
                    error("write failed")
                } finally { temp.deleteRecursively() }
            }
            val last = queue.submit {
                order.add(3)
                assertEquals("first", store.load().first.single().note)
                store.writeValidatedRecords(listOf(JournalRecord(sample.id, 4, sample.copy(note = "last"))))
            }
            release.countDown()
            first.await()
            assertTrue(runCatching { failed.await() }.isFailure)
            last.await()
            assertEquals(listOf(1, 2, 3), order)
            assertEquals("last", store.load().first.single().note)
        } finally { release.countDown(); dir.deleteRecursively() }
    }

    @Test fun flushWaitsForQueuedWrites() {
        val dir = Files.createTempDirectory("journal-flush").toFile()
        val release = CountDownLatch(1)
        try {
            val store = JournalStore(File(dir, "journal.json"))
            store.write(listOf(sample))
            val queue = JournalIoQueue()
            queue.submit { check(release.await(10, TimeUnit.SECONDS)) }
            queue.submit { store.writeValidatedRecords(listOf(JournalRecord(sample.id, 2, sample.copy(note = "queued")))) }
            assertFalse(queue.flush(100))
            assertEquals(sample.note, store.load().first.single().note)
            release.countDown()
            assertTrue(queue.flush(10_000))
            assertEquals("queued", store.load().first.single().note)
        } finally { release.countDown(); dir.deleteRecursively() }
    }

    @Test fun trustedWritesMatchCheckedWritesAndImportsStillRejectInvalidEntries() {
        val dir = Files.createTempDirectory("journal-validation").toFile()
        try {
            val checked = JournalStore(File(dir, "checked.json"))
            val trusted = JournalStore(File(dir, "trusted.json"))
            val entries = listOf(sample, sample.copy(id = "other"))
            val records = journalRecords(emptyList(), entries)
            checked.writeRecords(records)
            trusted.writeValidatedRecords(journalRecordsForValidatedEntries(emptyList(), entries))
            assertEquals(checked.load(), trusted.load())
            val invalid = sample.copy(dose = -1.0)
            assertTrue(runCatching { journalRecords(records, listOf(invalid)) }.isFailure)
            assertTrue(runCatching { checked.writeRecords(listOf(JournalRecord(invalid.id, 2, invalid))) }.isFailure)
            assertEquals(entries.sortedBy { it.id }, checked.load().first.sortedBy { it.id })
        } finally { dir.deleteRecursively() }
    }

    @Test fun deletionSurvivesOldImportStaleSaveAndRestart() {
        val dir = Files.createTempDirectory("journal-delete").toFile()
        try {
            val file = File(dir, "journal.json")
            file.writeText(json.encodeToString(listOf(sample)))
            val store = JournalStore(file)
            assertEquals(listOf(sample) to false, store.load())
            store.write(emptyList())
            val restarted = JournalStore(file)
            assertEquals(emptyList<JournalEntry>() to false, restarted.load())
            restarted.write(importJournal(json.encodeToString(RecipeFile(1, emptyList(), listOf(sample))), emptyList()).entries)
            assertEquals(emptyList<JournalEntry>() to false, restarted.load())
            restarted.write(upsertJournal(emptyList(), sample.copy(note = "stale")))
            assertEquals(emptyList<JournalEntry>() to false, JournalStore(file).load())
        } finally { dir.deleteRecursively() }
    }

    @Test fun journalFileStaysThePlainArrayThe1200ReaderParses() {
        val dir = Files.createTempDirectory("journal-compat").toFile()
        try {
            val file = File(dir, "journal.json")
            val other = sample.copy(id = "journal-other", brewedAt = sample.brewedAt + 1)
            JournalStore(file).write(listOf(sample, other))
            JournalStore(file).write(listOf(other))
            // 1.20.0 JournalStore.load: a JSON array of entries, merged with nothing rejected.
            val raw = json.parseToJsonElement(file.readText()).jsonArray
            val merged = mergeJournal(emptyList(), raw)
            assertEquals(0, merged.rejected)
            assertEquals(listOf(other), merged.entries)
            assertEquals(listOf(other), json.decodeFromString<List<JournalEntry>>(file.readText()))
            assertEquals(listOf(sample.id), json.parseToJsonElement(File(dir, "journal-deleted.json").readText()).jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content })
        } finally { dir.deleteRecursively() }
    }

    @Test fun damagedDeletionsFileNeverBlocksTheJournalAndIsBackedUpOnce() {
        val dir = Files.createTempDirectory("journal-deleted").toFile()
        try {
            val file = File(dir, "journal.json")
            val deleted = File(dir, "journal-deleted.json")
            file.writeText(json.encodeToString(listOf(sample)))
            deleted.writeText("broken")
            assertEquals(listOf(sample) to true, JournalStore(file).load())
            assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("journal-deleted.json.damaged.") })
            assertEquals("[]", deleted.readText())
            assertEquals(listOf(sample) to false, JournalStore(file).load())
            assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("journal-deleted.json.damaged.") })
            // One bad record is dropped, the valid deletion still applies.
            deleted.writeText("""[{"id":"${sample.id}","revision":2},{"id":"","revision":1}]""")
            assertEquals(emptyList<JournalEntry>() to true, JournalStore(file).load())
            assertEquals(emptyList<JournalEntry>(), json.decodeFromString<List<JournalEntry>>(file.readText()))
            assertEquals(2, dir.listFiles()!!.count { it.name.startsWith("journal-deleted.json.damaged.") })
            assertEquals(listOf(sample.id), json.parseToJsonElement(deleted.readText()).jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content })
            assertFalse(File(dir, "journal.json.damaged").exists())
            assertEquals(0, dir.listFiles()!!.count { it.name.startsWith("journal.json.damaged.") })
        } finally { dir.deleteRecursively() }
    }

    @Test fun espressoHasOneYieldAndFilterKeepsItsCup() {
        assertFalse(sample.copy(cup = 36.0).showCup(true))
        assertTrue(sample.copy(cup = 220.0).showCup(false))
        assertFalse(sample.copy(cup = null).showCup(false))
    }

    @Test fun snapshotGrinderAndActualTimeSurviveStorageAndExport() {
        val recipe = catalog.brew.recipes.first()
        val grinder = catalog.grind.grinders.last()
        val manual = journalSnapshot(recipe, 200.0, recipe.ratio, "manual", 100,
            grinderId = grinder.id, grinderName = grinder.name)
        assertNull(manual.actualSec)
        val session = Session.begin(recipe, 1000, "timed").copy(brewedAt = 100, brewGrinder = grinder.id, brewGrinderName = grinder.name)
            .pause(2250).resume(9000).finish(10250)
        val recovered = json.decodeFromString<Session>(json.encodeToString(session))
        val entry = recovered.journalSnapshot(200.0, 0)
        assertEquals(3, entry.actualSec)
        assertEquals(recipe.timeSec, entry.timeSec)
        val skipped = Session.begin(recipe, 0, "skipped").next(1000).s.finish(2500).journalSnapshot(200.0, 0)
        assertEquals(3, skipped.actualSec)
        val automatic = Session.begin(recipe, 0, "automatic").pause(1000).resume(9000).tick(recipe.timeSec * 1000L + 8000 + Session.OVERTIME_LIMIT_MS).first // the overtime auto-stop records the planned time
        assertEquals(recipe.timeSec, automatic.journalSnapshot(200.0, 0).actualSec)
        assertEquals(grinder.id, entry.grinderId)
        assertEquals(grinder.name, entry.grinderName)
        assertEquals(listOf(entry), importJournal(json.encodeToString(RecipeFile(1, emptyList(), listOf(entry))), emptyList()).entries)
        val dir = Files.createTempDirectory("journal-metadata").toFile()
        try {
            val store = JournalStore(File(dir, "journal.json"))
            store.write(listOf(entry))
            assertEquals(listOf(entry) to false, store.load())
        } finally { dir.deleteRecursively() }
    }

    @Test fun grinderUsesEntryAndRepeatRestoresDoseRatioAndGrinder() {
        val grinder = catalog.grind.grinders.last()
        val entry = sample.copy(dose = 17.3, ratio = 15.123456, grinderId = grinder.id, grinderName = grinder.name)
        val last = entry.restoreBrew()
        assertEquals(Mode.DOSE, last.brewMode)
        assertEquals(entry.dose, last.value, 0.0)
        assertEquals(entry.ratio, last.ratio!!, 0.0)
        assertEquals(grinder, entry.entryGrinder(catalog.grind.grinders))
        assertEquals(grinder.id, entry.restoreGrinder(catalog.grind.grinders, "c40"))
        assertNull(entry.copy(grinderId = null).entryGrinder(catalog.grind.grinders))
        assertNull(entry.copy(grinderId = "removed").entryGrinder(catalog.grind.grinders))
        assertEquals("c40", entry.copy(grinderId = "removed").restoreGrinder(catalog.grind.grinders, "c40"))
    }

    @Test fun newMetadataRejectsWrongJsonTypesAndAcceptsIntegralDecimals() {
        val raw = json.encodeToJsonElement(sample).jsonObject
        for ((key, value) in listOf("grinderId" to JsonPrimitive(123), "grinderName" to JsonPrimitive(123),
            "actualSec" to JsonPrimitive("12"), "actualSec" to JsonPrimitive(1.5), "actualSec" to JsonPrimitive(-1))) {
            assertNull(key, readJournalEntry(JsonObject(raw + (key to value))))
        }
        assertEquals(12, readJournalEntry(JsonObject(raw + ("actualSec" to JsonPrimitive(12.0))))!!.actualSec)
    }

    @Test fun validationVectors() {
        for (case in vectors.getValue("valid").jsonArray) {
            val c = case.jsonObject
            assertEquals(c.getValue("name").jsonPrimitive.content, c.getValue("valid").jsonPrimitive.boolean,
                validEntry(c.getValue("entry")))
        }
    }
    @Test fun grindSuggestionVectors() {
        val cases = json.parseToJsonElement(File("../../shared/test-vectors/journal-grind.json").readText()).jsonObject.getValue("cases").jsonArray
        for (raw in cases) {
            val c = raw.jsonObject
            val values = grindSuggestions(c.getValue("grindUm").jsonArray.map { it.jsonPrimitive.double }, Grinder("linear", "Linear", c.getValue("umPerStep").jsonPrimitive.double, Txt("", ""), false))
            assertEquals(c.getValue("expected").jsonArray.map { it.jsonPrimitive.int }, values)
            for (language in listOf("pl", "en")) {
                val unit = c.getValue("unit").jsonObject.getValue(language).jsonPrimitive.content
                assertEquals(c.getValue("text").jsonObject.getValue(language).jsonArray.map { it.jsonPrimitive.content }, values.map { "$it $unit" })
            }
        }
    }
    @Test fun grindRoundTripAndLegacyReader() {
        val entry = sample.copy(grind = "medium / 23 clicks")
        val exported = json.encodeToString(RecipeFile(1, emptyList(), listOf(entry)))
        assertEquals(listOf(entry), importJournal(exported, emptyList()).entries)
        val raw = json.encodeToJsonElement(entry).jsonObject
        assertNull(readJournalEntry(JsonObject(raw - "grind"))!!.grind)
        assertNull(readJournalEntry(JsonObject(raw + ("grind" to JsonNull)))!!.grind)
        assertEquals(listOf(entry.copy(grind = null)), upsertJournal(listOf(entry), entry.copy(grind = null)))
    }
    @Test fun sortingVectors() {
        val c = vectors.getValue("sort").jsonObject
        assertEquals(c.getValue("expected").jsonArray.map { it.jsonPrimitive.content }, sortJournal(entries(c.getValue("input"))).map { it.id })
    }
    @Test fun mergeVectors() {
        val c = vectors.getValue("merge").jsonObject
        val result = mergeJournal(entries(c.getValue("existing")), c.getValue("imported").jsonArray)
        assertEquals(c.getValue("expected").jsonArray.map { it.jsonPrimitive.content }, result.entries.map { it.id })
        assertEquals(c.getValue("rejected").jsonPrimitive.int, result.rejected)
        assertEquals(1, result.added)
        c.getValue("expectedNotes").jsonObject.forEach { (id, note) -> assertEquals(note.jsonPrimitive.content, result.entries.first { it.id == id }.note) }
    }
    @Test fun numbersAreFiniteAndJsonTypesAreStrict() {
        assertFalse(validEntry(sample.copy(dose = Double.NaN)))
        assertFalse(validEntry(sample.copy(cup = Double.POSITIVE_INFINITY)))
        assertFalse(validEntry(sample.copy(grindUm = listOf(1.0, Double.NaN))))
        val raw = json.encodeToJsonElement(sample).jsonObject
        for ((key, value) in listOf("dose" to JsonPrimitive("15"), "bean" to JsonPrimitive(123), "grind" to JsonPrimitive(123), "rating" to JsonPrimitive(3.5))) {
            assertFalse(key, validEntry(JsonObject(raw + (key to value))))
        }
    }
    @Test fun savingASessionAgainUpdatesDetailsAndKeepsItsSnapshot() {
        val first = sample.copy(id = "journal-session", note = "first")
        val changed = first.copy(dose = 99.0, brewedAt = 999, recipeName = Txt("changed", "changed"), bean = "Kenya", rating = 5, note = "second", grind = "23 clicks")
        val saved = upsertJournal(upsertJournal(emptyList(), first), changed)
        assertEquals(listOf(first.copy(bean = "Kenya", rating = 5, note = "second", grind = "23 clicks")), saved)
    }
    @Test fun integralJsonNumbersMayHaveDecimalOrExponentNotation() {
        val raw = json.encodeToJsonElement(sample).jsonObject
        val decimal = JsonObject(raw + mapOf("brewedAt" to JsonPrimitive(100.0), "rating" to JsonPrimitive(4.0), "timeSec" to JsonPrimitive(210.0)))
        assertTrue(validEntry(decimal))
    }
    @Test fun exportRoundTripAndLegacyImport() {
        val raw = json.encodeToString(RecipeFile(1, emptyList(), listOf(sample)))
        assertEquals(listOf(sample), importJournal(raw, emptyList()).entries)
        assertEquals(emptyList<Recipe>(), importRecipes(raw, emptyList(), emptyList()))
        assertEquals(listOf(sample), importJournal("""{"version":1,"recipes":[]}""", listOf(sample)).entries)
        assertEquals(listOf(sample), importJournal("""{"version":1,"recipes":[],"journal":null}""", listOf(sample)).entries)
        val bad = """{"version":1,"recipes":[],"journal":[{},${json.encodeToString(sample)}]}"""
        assertEquals(1, importJournal(bad, emptyList()).rejected)
        assertEquals(listOf(sample), importJournal(bad, emptyList()).entries)
    }
    @Test fun snapshotKeepsPlanPrecisionAndSessionMetadataSurvivesRecovery() {
        val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
        val recipe = catalog.brew.recipes.first()
        val ratio = 16.666666666666668
        val plan = planBrew(recipe, Mode.DOSE, 15.15, ratio, catalog.method(recipe.method).absorption, catalog.brew.methods)
        assertTrue(plan.ok)
        val snapshot = journalSnapshot(plan.recipe, plan.res.beverage, ratio, "manual", 123)
        assertEquals(plan.res.dose, snapshot.dose, 0.0)
        assertEquals(plan.res.water, snapshot.water, 0.0)
        assertEquals(ratio, snapshot.ratio, 0.0)
        val session = Session.begin(plan.recipe, 100, "session").copy(brewedAt = 123, brewRatio = ratio).pause(200).resume(300).finish(400)
        val restored = json.decodeFromString<Session>(json.encodeToString(session))
        assertEquals(123L, restored.brewedAt)
        assertEquals(ratio, restored.brewRatio!!, 0.0)
    }
    @Test fun failedRenameKeepsTheDestinationAndCleansTheTemp() {
        val dir = Files.createTempDirectory("journal-failure").toFile()
        try {
            val destination = File(dir, "journal.json").apply { mkdir() }
            File(destination, "keep").writeText("original")
            assertTrue(runCatching { JournalStore(destination).write(listOf(sample)) }.isFailure)
            assertEquals("original", File(destination, "keep").readText())
            assertFalse(File(dir, "journal.json.tmp").exists())
        } finally { dir.deleteRecursively() }
    }
    @Test fun storageRepairsDamageOnceAndRejectsBadWrites() {
        val dir = Files.createTempDirectory("journal-test").toFile()
        try {
            val file = File(dir, "journal.json")
            val store = JournalStore(file)
            store.write(listOf(sample))
            val original = file.readText()
            assertEquals(listOf(sample) to false, store.load())
            assertTrue(runCatching { store.write(listOf(sample.copy(rating = 0))) }.isFailure)
            assertEquals(original, file.readText())
            file.writeText("""[${json.encodeToString(sample)},{}]""")
            assertEquals(listOf(sample) to true, store.load())
            val backup = dir.listFiles()!!.single { it.name.startsWith("journal.json.damaged.") }
            val originalDamage = backup.readText()
            assertEquals(listOf(sample) to false, store.load())
            assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("journal.json.damaged.") })
            file.writeText("broken")
            assertEquals(emptyList<JournalEntry>() to true, store.load())
            assertEquals(originalDamage, backup.readText())
            assertEquals(2, dir.listFiles()!!.count { it.name.startsWith("journal.json.damaged.") })
            assertFalse(File(dir, "journal.json.tmp").exists())
        } finally { dir.deleteRecursively() }
    }
}
