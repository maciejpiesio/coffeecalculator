package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LegacyDataTest {
    private val dir = File("../../shared/test-vectors/legacy")
    private val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
    private val sections = listOf("recipes", "journal", "beans", "water", "grinders")
    private fun canonical(v: JsonElement): JsonElement = when (v) {
        is JsonArray -> JsonArray(v.map(::canonical))
        is JsonObject -> JsonObject(v.filterValues { it != JsonNull }.mapValues { canonical(it.value) })
        // Web writes integers where Kotlin writes 15.0; compare their numeric value, not JSON spelling.
        is JsonPrimitive -> if (!v.isString && v.doubleOrNull != null) JsonPrimitive(v.double) else v
        else -> v
    }
    private fun content(file: JsonObject, missingImages: Boolean = false) = JsonObject(sections.associateWith { section ->
        val records = (file[section] as? JsonArray).orEmpty().distinctBy { it.jsonObject.getValue("id").jsonPrimitive.content }.map { r ->
            canonical(if (section == "beans" && missingImages) JsonObject(r.jsonObject - "image") else r)
        }.sortedBy { it.jsonObject.getValue("id").jsonPrimitive.content }
        JsonArray(records)
    })
    private fun exchange(raw: String): JsonObject {
        val recipes = importRecipes(raw, emptyList(), catalog.brew.methods, catalog.brew.recipes)
        val journal = importJournal(raw, emptyList())
        val beans = importBeans(raw, emptyList())
        val water = importWater(raw, emptyList())
        val grinders = importGrinders(raw, emptyList())
        assertEquals(listOf(0, 0, 0, 0), listOf(journal.rejected, beans.rejected, water.rejected, grinders.rejected))
        val input = json.parseToJsonElement(raw).jsonObject
        val pictured = (input["beans"] as? JsonArray).orEmpty().count { it.jsonObject["image"]?.let { image -> image != JsonNull } == true }
        if (pictured > 0) assertEquals(pictured, beans.imagesMissing)
        return json.encodeToJsonElement(exportFile(recipes, journal.entries, beans.beans, null, water.profiles, grinders.instances)).jsonObject
    }

    @Test fun everyHistoricalProducerKeepsEveryRecognizedField() {
        val manifest = json.parseToJsonElement(File(dir, "manifest.json").readText()).jsonArray
        assertEquals(9, manifest.size)
        for (fixture in manifest.map { it.jsonObject }) {
            val name = fixture.getValue("file").jsonPrimitive.content
            val raw = File(dir, name).readText()
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
            assertEquals(fixture.getValue("sha256").jsonPrimitive.content, hash)
            val input = json.parseToJsonElement(raw).jsonObject
            val output = exchange(raw)
            assertEquals(name, content(input, true), content(output))
            for ((section, count) in fixture.getValue("sections").jsonObject) {
                assertEquals("$name/$section", count.jsonPrimitive.int, (input[section] as? JsonArray).orEmpty().size)
            }
        }
    }

    private val android = File(dir, "android")
    private fun sha256(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun androidFixtures() = json.parseToJsonElement(File(android, "manifest.json").readText()).jsonArray.map { it.jsonObject }.also { list ->
        for (fixture in list) {
            val tag = fixture.getValue("tag").jsonPrimitive.content
            for ((name, hash) in fixture.getValue("files").jsonObject) assertEquals("$tag/$name", hash.jsonPrimitive.content, sha256(File(android, "$tag/$name").readBytes()))
        }
    }

    @Test fun everyOldAndroidExportKeepsEveryRecognizedField() {
        val fixtures = androidFixtures()
        assertEquals(7, fixtures.size)
        for (fixture in fixtures) {
            val raw = File(android, fixture.getValue("tag").jsonPrimitive.content + "/coffee-recipes.json").readText()
            assertEquals(fixture.toString(), content(json.parseToJsonElement(raw).jsonObject, true), content(exchange(raw)))
        }
    }

    /** filesDir as the old version left it: the current stores load it unchanged, undamaged, with the same records the export carried. */
    @Test fun everyOldAndroidInternalFileLoadsUnchanged() {
        for (fixture in androidFixtures()) {
            val tag = fixture.getValue("tag").jsonPrimitive.content
            val files = java.nio.file.Files.createTempDirectory("legacy-$tag").toFile()
            try {
                File(android, tag).copyRecursively(files)
                val before = files.listFiles()!!.associate { it.name to it.readBytes().toList() }
                val (journal, journalDamaged) = JournalStore(File(files, "journal.json")).load()
                val (beans, beansDamaged) = BeanStore(File(files, "beans.json")).load()
                val (water, waterDamaged) = WaterStore(File(files, "water-profiles.json")).load()
                val (grinders, grindersDamaged) = GrinderStore(File(files, "grinders.json")).load()
                assertEquals(tag, listOf(false, false, false, false), listOf(journalDamaged, beansDamaged, waterDamaged, grindersDamaged))
                assertEquals("$tag: no backup, no rewrite", before, files.listFiles()!!.associate { it.name to it.readBytes().toList() })
                if (File(files, "beans.json").exists()) assertEquals(tag, BeanRecord("bean-deleted-audit", 2), beans.single { it.bean == null })
                val loaded = json.encodeToJsonElement(exportFile(emptyList(), journal, beans.mapNotNull { it.bean }, null, water, grinders)).jsonObject
                val exported = json.parseToJsonElement(File(files, "coffee-recipes.json").readText()).jsonObject
                assertEquals(tag, JsonObject(content(exported) - "recipes"), JsonObject(content(loaded) - "recipes"))
            } finally { files.deleteRecursively() }
        }
    }

    /** Android-written data through the web importer/exporter (committed by the web test) and back into Android. */
    @Test fun androidToWebToAndroidRoundTrip() {
        val source = json.parseToJsonElement(File(android, "v1.17.0/coffee-recipes.json").readText()).jsonObject
        val web = File(android, "v1.17.0-android-web.json").readText()
        assertEquals(content(source, true), content(json.parseToJsonElement(web).jsonObject))
        assertEquals(content(source, true), content(exchange(web)))
    }

    @Test fun webToKotlinReturnVectorMatchesCurrentExporter() {
        val input = json.parseToJsonElement(File(dir, "current-web-rich.json").readText()).jsonObject
        val output = exchange(input.toString())
        File("build/data-roundtrip/current-web-rich-kotlin.json").apply { parentFile.mkdirs(); writeText(output.toString()) }
        val committed = json.parseToJsonElement(File(dir, "current-web-rich-kotlin.json").readText()).jsonObject
        assertEquals(content(input, true), content(output))
        assertEquals(content(committed), content(output))
    }
}
