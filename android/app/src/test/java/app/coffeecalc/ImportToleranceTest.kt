package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ImportToleranceTest {
    private val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
    private val file = json.parseToJsonElement(File("../../shared/test-vectors/import-tolerance.json").readText()).jsonObject.getValue("file").jsonObject

    @Test fun allSectionsPassTheCallerPipelineAndCommitTogether() {
        val raw = file.toString()
        // Same order as the file picker: recipe validation precedes every tolerant section.
        val recipes = importRecipes(raw, emptyList(), catalog.brew.methods, catalog.brew.recipes)
        val journal = importJournal(raw, emptyList())
        val beans = importBeans(raw, emptyList())
        val water = importWater(raw, emptyList())
        val grinders = importGrinders(raw, emptyList())
        assertEquals(listOf(2, 2, 2, 2), listOf(journal.rejected, beans.rejected, water.rejected, grinders.rejected))
        assertEquals(1, recipes.size)
        assertEquals(1, journal.entries.size)
        assertEquals(1, beans.beans.size)
        assertEquals(1, water.profiles.size)
        assertEquals(1, grinders.instances.size)
        assertEquals("dGVzdA==", beans.imageData["img-tolerance"])
        val dir = Files.createTempDirectory("import-pipeline").toFile()
        try {
            val journalStore = JournalStore(File(dir, "journal.json"))
            val beanStore = BeanStore(File(dir, "beans.json"))
            val waterStore = WaterStore(File(dir, "water.json"))
            val grinderStore = GrinderStore(File(dir, "grinders.json"))
            val images = BeanImageStore(File(dir, "images"))
            beans.imageData.forEach { (id, bytes) -> images.write(id, java.util.Base64.getDecoder().decode(bytes)) }
            val after = ImportedData(recipes, journal.entries, beans.beans.map { BeanRecord(it.id, 1, it) }, water.profiles, grinders.instances,
                journalRecords(emptyList(), journal.entries))
            ImportStore(File(dir, "import.json")).commit(ImportedData(emptyList(), emptyList(), emptyList()), after) { data ->
                journalStore.writeRecords(data.journalRecords!!)
                beanStore.write(data.beans)
                waterStore.write(data.water!!)
                grinderStore.write(data.grinders!!)
                File(dir, "recipes.json").writeText(json.encodeToString(data.recipes))
            }
            assertEquals(journal.entries, journalStore.load().first)
            assertEquals(after.beans, beanStore.load().first)
            assertEquals(water.profiles, waterStore.load().first)
            assertEquals(grinders.instances, grinderStore.load().first)
            assertArrayEquals("test".toByteArray(), images.read("img-tolerance"))
            assertEquals(recipes, json.decodeFromString<List<Recipe>>(File(dir, "recipes.json").readText()))
            assertEquals(journal.entries, importJournal(raw, journal.entries).entries)
            assertEquals(beans.beans, importBeans(raw, beans.beans, localImages = setOf("img-tolerance")).beans)
            assertEquals(water.profiles, importWater(raw, water.profiles).profiles)
            assertEquals(grinders.instances, importGrinders(raw, grinders.instances).instances)
        } finally { dir.deleteRecursively() }
    }

    @Test fun malformedSectionShapesAndRecipesAreStillRefused() {
        val readers = mapOf<String, (String) -> Unit>(
            "journal" to { importJournal(it, emptyList()) }, "beans" to { importBeans(it, emptyList()) },
            "water" to { importWater(it, emptyList()) }, "grinders" to { importGrinders(it, emptyList()) })
        for ((key, read) in readers) {
            assertTrue(key, runCatching { read(JsonObject(file + (key to JsonObject(emptyMap()))).toString()) }.exceptionOrNull() is FileError)
        }
        assertTrue(runCatching { importRecipes(JsonObject(file + ("recipes" to JsonArray(listOf(JsonObject(emptyMap()))))).toString(), emptyList(), catalog.brew.methods) }.exceptionOrNull() is FileError)
    }
}
