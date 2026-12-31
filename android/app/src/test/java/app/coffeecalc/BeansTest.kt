package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BeansTest {
    private val bean = Bean("bean-kenya", "Kenya", "Roaster", "light", "2026-12-01", "Kenya", "washed", false)
    private val catalog get() = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
    private val entry get() = journalSnapshot(catalog.brew.recipes.first(), 200.0, 16.666666666666668, "manual", 123)
        .copy(beanId = bean.id, bean = bean.name, taste = listOf("balanced"), rating = 4)

    @Test fun batchLedgersKeepGlobalFirstEntryAndRefreshAfterEdits() {
        val a = bean.copy(id = "a", stock = BeanStock(0, 100.0, emptyList()))
        val b = a.copy(id = "b")
        val beans = listOf(a, b, Bean("c", "Untracked"))
        val entries = mutableListOf(entry.copy(id = "same", beanId = "a", dose = 10.0),
            entry.copy(id = "same", beanId = "b", dose = 50.0), entry.copy(id = "b-only", beanId = "b", dose = 20.0))
        val batch = beanLedgers(entries, beans)
        for (bean in beans) assertEquals(beanLedger(bean, entries), batch[bean.id])
        assertEquals(80.0, batch.getValue("b").remaining!!, 0.0)
        entries[0] = entries[0].copy(dose = 30.0)
        assertEquals(70.0, beanLedgers(entries, beans).getValue("a").remaining!!, 0.0)
    }

    @Test fun bestForVectors() {
        val vectors = json.parseToJsonElement(File("../../shared/test-vectors/journal-compare.json").readText()).jsonObject
        for (raw in vectors.getValue("best").jsonArray) {
            val c = raw.jsonObject
            if (c.skipPending()) continue
            val entries = c.getValue("entries").jsonArray.map { requireNotNull(readJournalEntry(it)) }
            assertEquals(c.getValue("name").jsonPrimitive.content, c.getValue("expected").jsonPrimitive.contentOrNull,
                bestFor(entries, c.getValue("recipeId").jsonPrimitive.content, c.getValue("beanId").jsonPrimitive.contentOrNull)?.id)
        }
        assertNull(bestFor(listOf(entry), "other", bean.id))
    }

    @Test fun strictBeanReaderAndOptionalFields() {
        assertEquals(bean, readBean(json.encodeToJsonElement(bean)))
        assertEquals(Bean("bean-a", "A"), readBean(json.parseToJsonElement("""{"id":"bean-a","name":"A"}""")))
        val raw = json.encodeToJsonElement(bean).jsonObject
        for ((key, value) in listOf("name" to JsonPrimitive(123), "name" to JsonPrimitive(""), "id" to JsonPrimitive(""),
            "roaster" to JsonPrimitive(1), "roast" to JsonPrimitive("burnt"), "roastedOn" to JsonPrimitive("2026-1-2"),
            "origin" to JsonPrimitive(true), "process" to JsonArray(emptyList()), "finished" to JsonPrimitive("true"))) {
            assertNull(key, readBean(JsonObject(raw + (key to value))))
        }
        assertEquals(bean, readBean(JsonObject(raw + ("future" to JsonPrimitive(true)))))
    }

    @Test fun journalBeanAndTasteAreStrictAndEditableWithoutChangingSnapshot() {
        val original = entry
        val raw = json.encodeToJsonElement(original).jsonObject
        for ((key, value) in listOf("beanId" to JsonPrimitive(1), "beanId" to JsonPrimitive(""),
            "taste" to JsonPrimitive("sour"), "taste" to JsonArray(listOf(JsonPrimitive("sour"), JsonPrimitive("sour"))),
            "taste" to JsonArray(listOf(JsonPrimitive(1))), "taste" to JsonArray(listOf(JsonPrimitive("unknown"))))) {
            assertNull(key, readJournalEntry(JsonObject(raw + (key to value))))
        }
        val edited = original.copy(bean = "Free text", beanId = null, taste = listOf("sour", "weak"), dose = 99.0)
        assertEquals(listOf(edited.copy(dose = original.dose)), upsertJournal(listOf(original), edited))
        assertEquals(original, readJournalEntry(json.encodeToJsonElement(original)))
    }

    @Test fun exportImportMergeKeepsExistingAndDropsDamage() {
        val original = entry
        val file = json.encodeToString(RecipeFile(FILE_VERSION, emptyList(), listOf(original), listOf(bean)))
        assertEquals(listOf(bean), importBeans(file, emptyList()).beans)
        assertEquals(listOf(original), importJournal(file, emptyList()).entries)
        assertEquals(emptyList<Recipe>(), importRecipes(file, emptyList(), catalog.brew.methods))
        val existing = bean.copy(name = "Edited locally")
        assertEquals(BeanMerge(listOf(existing), 0, 0), importBeans(file, listOf(existing)))
        assertEquals(BeanMerge(emptyList(), 0, 0), importBeans(file, emptyList(), setOf(bean.id)))
        val damaged = """{"version":1,"recipes":[],"beans":[{},${json.encodeToString(bean)}]}"""
        assertEquals(BeanMerge(listOf(bean), 1, 1), importBeans(damaged, emptyList()))
        assertEquals(emptyList<Recipe>(), importRecipes(damaged, emptyList(), catalog.brew.methods))
        for (legacy in listOf("""{"version":1,"recipes":[]}""", """{"version":1,"recipes":[],"beans":null}"""))
            assertEquals(listOf(bean), importBeans(legacy, listOf(bean)).beans)
    }

    @Test fun sessionRecoveryKeepsBeanSnapshotAfterBagIsRenamedOrDeleted() {
        val session = Session.begin(catalog.brew.recipes.first(), 100, "bean-session")
            .copy(brewBeanId = bean.id, brewBean = bean.name)
        val recovered = json.decodeFromString<Session>(json.encodeToString(session))
        val snapshot = recovered.journalSnapshot(200.0, 0)
        assertEquals(bean.id, snapshot.beanId)
        assertEquals(bean.name, snapshot.bean)
        assertEquals(snapshot, readJournalEntry(json.encodeToJsonElement(snapshot)))
    }

    @Test fun noBeansOrOnlyFinishedBeansMeansNoPickerChoices() {
        assertTrue(unfinishedBeans(emptyList()).isEmpty())
        assertTrue(unfinishedBeans(listOf(bean.copy(finished = true))).isEmpty())
        assertEquals(listOf(bean), unfinishedBeans(listOf(bean, bean.copy(id = "finished", finished = true))))
        assertEquals(listOf(bean.copy(finished = null)), unfinishedBeans(listOf(bean.copy(finished = null))))
    }

    @Test fun storageKeepsRevisionsAndTombstonesAndRepairsDamageOnce() {
        val dir = Files.createTempDirectory("beans").toFile()
        try {
            val file = File(dir, "beans.json")
            val store = BeanStore(file)
            assertEquals(emptyList<BeanRecord>() to false, store.load())
            val records = listOf(BeanRecord(bean.id, 2, bean), BeanRecord("bean-deleted", 3))
            store.write(records)
            assertEquals(records to false, store.load())
            val before = file.readText()
            assertTrue(runCatching { store.write(listOf(BeanRecord(bean.id, 0, bean))) }.isFailure)
            assertEquals(before, file.readText())
            file.writeText("[${json.encodeToString(records.first())},{\"id\":\"bad\",\"revision\":1,\"bean\":{}},${json.encodeToString(records.last())}]")
            assertEquals(records to true, store.load())
            assertEquals(records to false, store.load())
            assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("beans.json.damaged.") })
            file.writeText("broken")
            assertEquals(emptyList<BeanRecord>() to true, store.load())
            val destination = File(dir, "cannot-rename").apply { mkdir() }
            File(destination, "keep").writeText("original")
            assertTrue(runCatching { BeanStore(destination).write(records) }.isFailure)
            assertEquals("original", File(destination, "keep").readText())
            assertFalse(File(dir, "cannot-rename.tmp").exists())
        } finally { dir.deleteRecursively() }
    }

    private fun vectors(name: String) = json.parseToJsonElement(File("../../shared/test-vectors/$name").readText()).jsonObject
    private fun entries(raw: JsonElement?) = raw!!.jsonArray.map { requireNotNull(readJournalEntry(it)) { it.toString() } }
    private fun ids(raw: JsonElement) = raw.jsonArray.map { it.jsonPrimitive.content }
    private fun num(raw: JsonElement?) = (raw as? JsonPrimitive)?.takeUnless { it is JsonNull }?.double
    private fun near(what: String, expected: JsonElement?, actual: Double?) {
        val e = num(expected)
        if (e == null) assertNull(what, actual) else assertEquals(what, e, actual!!, 1e-9)
    }

    @Test fun profileVectors() {
        for (raw in vectors("bean-profile.json").getValue("valid").jsonArray) {
            val c = raw.jsonObject
            val name = c.getValue("name").jsonPrimitive.content
            val read = readBean(c.getValue("bean"))
            if (c.getValue("valid").jsonPrimitive.boolean) {
                val normalized = requireNotNull(readBean(c.getValue("normalized"))) { name }
                assertEquals(name, normalized, read)
                // What this client writes reads back the same (Android writes null for absent values).
                assertEquals(name, read, readBean(json.encodeToJsonElement(read!!)))
            } else assertNull(name, read)
        }
    }

    private fun assertLedger(name: String, expected: JsonObject, got: Ledger) {
        assertEquals(name, expected.getValue("tracked").jsonPrimitive.boolean, got.tracked)
        near(name, expected["remaining"], got.remaining)
        assertEquals(name, expected.getValue("negative").jsonPrimitive.boolean, got.negative)
        near(name, expected["used"], got.used)
        assertEquals(name, ids(expected.getValue("counted")), got.counted)
        assertEquals(name, ids(expected.getValue("skipped")), got.skipped)
        assertEquals(name, ids(expected.getValue("undone")), got.undone)
        if (got.remaining == 0.0) assertEquals(name, "0.0", got.remaining.toString())
    }

    @Test fun inventoryVectors() {
        val v = vectors("bean-inventory.json")
        for (raw in v.getValue("ledger").jsonArray) {
            val c = raw.jsonObject
            val name = c.getValue("name").jsonPrimitive.content
            val bean = requireNotNull(readBean(c.getValue("bean"))) { name }
            assertLedger(name, c.getValue("expected").jsonObject, beanLedger(bean, entries(c["entries"])))
            assertEquals(beanLedger(bean, entries(c["entries"])), beanLedgers(entries(c["entries"]), listOf(bean))[bean.id])
        }
        for (raw in v.getValue("remainingAfter").jsonArray) {
            val c = raw.jsonObject
            val name = c.getValue("name").jsonPrimitive.content
            val bean = requireNotNull(readBean(c.getValue("bean"))) { name }
            assertLedger(name, c.getValue("expected").jsonObject,
                remainingAfter(bean, entries(c["entries"]), requireNotNull(readJournalEntry(c.getValue("draft")))))
        }
    }

    @Test fun statsVectors() {
        for (raw in vectors("bean-stats.json").getValue("stats").jsonArray) {
            val c = raw.jsonObject
            val n = c.getValue("name").jsonPrimitive.content
            val e = c.getValue("expected").jsonObject
            val s = beanStats(requireNotNull(readBean(c.getValue("bean"))) { n }, entries(c["entries"]), java.time.LocalDate.parse(c.getValue("today").jsonPrimitive.content))
            near("$n remaining", e["remaining"], s.remaining)
            assertEquals(n, e.getValue("negative").jsonPrimitive.boolean, s.negative)
            near("$n avgDose", e["avgDose"], s.avgDose)
            near("$n brewsLeft", e["brewsLeft"], s.brewsLeft?.toDouble())
            near("$n roast", e["daysSinceRoast"], s.daysSinceRoast?.toDouble())
            near("$n opening", e["daysSinceOpening"], s.daysSinceOpening?.toDouble())
            assertEquals(n, e.getValue("brews").jsonPrimitive.int, s.brews)
            assertEquals(n, e.getValue("rated").jsonPrimitive.int, s.rated)
            near("$n avgRating", e["avgRating"], s.avgRating)
            assertEquals(n, (e["best"] as? JsonObject)?.let { BestEntry(it.getValue("entryId").jsonPrimitive.content, it.getValue("recipeId").jsonPrimitive.content, it.getValue("rating").jsonPrimitive.int) }, s.best)
            assertEquals(n, (e["bestGrind"] as? JsonObject)?.let { BestGrind(it.getValue("entryId").jsonPrimitive.content, it.getValue("grinderId").jsonPrimitive.contentOrNull,
                it.getValue("grind").jsonPrimitive.content, it.getValue("rating").jsonPrimitive.int) }, s.bestGrind)
            near("$n costPerGram", e["costPerGram"], s.costPerGram)
            near("$n costPerBrew", e["costPerBrew"], s.costPerBrew)
            assertEquals(n, e["currency"]?.jsonPrimitive?.contentOrNull, s.currency)
        }
    }

    @Test fun exportVectors() {
        val v = vectors("bean-export.json")
        for (raw in v.getValue("sizes").jsonArray) {
            val c = raw.jsonObject
            assertEquals(c.getValue("base64").jsonPrimitive.long, base64Length(c.getValue("bytes").jsonPrimitive.long))
        }
        for (raw in v.getValue("merge").jsonArray) {
            val c = raw.jsonObject
            val n = c.getValue("name").jsonPrimitive.content
            val e = c.getValue("expected").jsonObject
            val existing = c.getValue("existing").jsonArray.map { requireNotNull(readBean(it)) }
            val got = mergeBeans(existing, c.getValue("imported").jsonArray, c["images"]?.takeUnless { it is JsonNull }, ids(c.getValue("localImages")).toSet())
            assertEquals(n, e.getValue("beans").jsonArray.map { requireNotNull(readBean(it)) }, got.beans)
            assertEquals(n, e.getValue("added").jsonPrimitive.int, got.added)
            assertEquals(n, e.getValue("rejected").jsonPrimitive.int, got.rejected)
            assertEquals(n, e.getValue("eventsAdded").jsonPrimitive.int, got.eventsAdded)
            assertEquals(n, e.getValue("imagesMissing").jsonPrimitive.int, got.imagesMissing)
            assertEquals(n, ids(e.getValue("imagesAdded")), got.imagesAdded)
            assertEquals(n, got.imagesAdded.toSet(), got.imageData.keys)
        }
    }

    @Test fun exportWritesImagesOnlyWhenAskedAndRoundTrips() {
        val pictured = bean.copy(image = BeanImage("img-1", "image/png", 3, 1, 1))
        val plain = json.encodeToJsonElement(exportFile(emptyList(), emptyList(), listOf(pictured))).jsonObject
        assertEquals(JsonObject(mapOf("included" to JsonPrimitive(false))), plain["images"])
        assertFalse(json.encodeToJsonElement(exportFile(emptyList(), emptyList(), listOf(bean))).jsonObject.containsKey("images"))
        assertEquals(4L, imagesExportSize(listOf(pictured, bean)))
        val full = json.encodeToString(exportFile(emptyList(), emptyList(), listOf(pictured), mapOf("img-1" to byteArrayOf(0, 1, 2))))
        val got = importBeans(full, emptyList())
        assertEquals(listOf(pictured), got.beans)
        assertEquals(mapOf("img-1" to "AAEC"), got.imageData)
        assertEquals(0, importBeans(json.encodeToString(json.encodeToJsonElement(plain)), emptyList(), localImages = setOf("img-1")).imagesMissing)
        assertEquals(1, importBeans(json.encodeToString(json.encodeToJsonElement(plain)), emptyList()).imagesMissing)
    }

    @Test fun stockEventsSerializeWithKindAndOnlyTheirFields() {
        val stocked = bean.copy(stock = BeanStock(1, 250.0, listOf(SkipEvent("ev-1", 2, "journal-1"), UndoEvent("ev-2", 3, "ev-1"))))
        val events = json.encodeToJsonElement(stocked).jsonObject.getValue("stock").jsonObject.getValue("events").jsonArray
        assertEquals(setOf("id", "at", "kind", "entryId"), events[0].jsonObject.keys)
        assertEquals("undo", events[1].jsonObject.getValue("kind").jsonPrimitive.content)
        assertEquals(stocked, readBean(json.encodeToJsonElement(stocked)))
        val dir = Files.createTempDirectory("img").toFile()
        try {
            val store = BeanImageStore(dir)
            store.write("img-1", byteArrayOf(1, 2))
            assertArrayEquals(byteArrayOf(1, 2), store.read("img-1"))
            assertEquals(setOf("img-1"), store.ids())
            store.delete("img-1")
            assertNull(store.read("img-1"))
            assertTrue(runCatching { store.write("", byteArrayOf(1)) }.isFailure)
        } finally { dir.deleteRecursively() }
    }

    @Test fun anySchemaValidImageIdIsStoredInsideTheDirectory() {
        val dir = Files.createTempDirectory("img").toFile()
        try {
            val store = BeanImageStore(dir)
            val ids = listOf("img_1", "../x", "a/b", "kawa ☕", "img-2", ".tmp", "_61")
            ids.forEachIndexed { i, id -> store.write(id, byteArrayOf(i.toByte())) }
            ids.forEachIndexed { i, id -> assertArrayEquals(byteArrayOf(i.toByte()), store.read(id)) }
            assertEquals(ids.toSet(), store.ids())
            assertEquals(ids.size, dir.listFiles()!!.count { it.isFile })
            store.delete("img_1")
            assertNull(store.read("img_1"))
            assertArrayEquals(byteArrayOf(6), store.read("_61"))
        } finally { dir.deleteRecursively() }
    }
}
