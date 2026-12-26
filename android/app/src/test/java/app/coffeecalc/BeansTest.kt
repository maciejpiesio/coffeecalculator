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

    @Test fun bestForVectors() {
        val vectors = json.parseToJsonElement(File("../../shared/test-vectors/journal-compare.json").readText()).jsonObject
        for (raw in vectors.getValue("best").jsonArray) {
            val c = raw.jsonObject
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
}
