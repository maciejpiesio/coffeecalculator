package app.coffeecalc

import app.coffeecalc.domain.Bean
import app.coffeecalc.domain.BeanImage
import app.coffeecalc.domain.BeanStock
import app.coffeecalc.domain.AdjustEvent
import app.coffeecalc.domain.WasteEvent
import app.coffeecalc.domain.BagEvent
import app.coffeecalc.domain.SkipEvent
import app.coffeecalc.domain.UndoEvent
import app.coffeecalc.domain.FileImages
import app.coffeecalc.domain.FileImage
import app.coffeecalc.domain.BrewSnapshot
import app.coffeecalc.domain.SnapBean
import app.coffeecalc.domain.SnapGrinder
import app.coffeecalc.domain.SnapInput
import app.coffeecalc.domain.SnapMethod
import app.coffeecalc.domain.JournalEntry
import app.coffeecalc.domain.JournalSuggestion
import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Concentrate
import app.coffeecalc.domain.Descriptor
import app.coffeecalc.domain.FileError
import app.coffeecalc.domain.Grinder
import app.coffeecalc.domain.Group
import app.coffeecalc.domain.Kasuya
import app.coffeecalc.domain.Last
import app.coffeecalc.domain.Method
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.RecipeFile
import app.coffeecalc.domain.Source
import app.coffeecalc.domain.Step
import app.coffeecalc.domain.SwissPrefs
import app.coffeecalc.domain.WaterRecipe
import app.coffeecalc.domain.WaterSource
import app.coffeecalc.domain.scalingContext
import app.coffeecalc.domain.planBrew
import app.coffeecalc.domain.verificationOf
import app.coffeecalc.domain.RECIPE_VERIFICATIONS
import app.coffeecalc.domain.importRecipes
import app.coffeecalc.domain.json
import app.coffeecalc.wear.WearFrame
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** Data contracts (roadmap PR 05): the models follow shared/schema; file versions; unknown fields. Mirrors web contracts.test.ts. */
class ContractsTest {
    private val shared = File("../../shared")
    private val catalog = Catalog(File(shared, "data/methods.json").readText(), File(shared, "data/grinders.json").readText(), File(shared, "data/water.json").readText())
    private val methods = catalog.brew.methods
    private val recipes = catalog.brew.recipes
    private fun schema(name: String) = json.parseToJsonElement(File(shared, "schema/$name").readText()).jsonObject
    private fun JsonObject.at(vararg path: String) = path.fold(this) { o, k -> o.getValue(k).jsonObject }
    private fun props(o: JsonObject) = o.getValue("properties").jsonObject.keys

    /** Fields of a serializable model, as it reads and writes them. */
    private fun fields(s: KSerializer<*>) = (0 until s.descriptor.elementsCount).map { s.descriptor.getElementName(it) }.toSet()
    private fun same(what: String, schemaProps: Set<String>, model: Set<String>, ignored: Set<String> = emptySet()) =
        assertEquals("$what: model fields vs schema properties", schemaProps - ignored, model)

    @Test fun recipeContentEqualityVectors() {
        val vectors = json.parseToJsonElement(File(shared, "test-vectors/recipe-equality.json").readText()).jsonObject
        val base = vectors.getValue("base").jsonObject
        val existing = listOf(json.decodeFromString<Recipe>(base.toString()))
        for (c in vectors.getValue("cases").jsonArray.map { it.jsonObject }) {
            val other = JsonObject(base + ("id" to JsonPrimitive("mine-other")) + c.getValue("patch").jsonObject)
            val raw = JsonObject(mapOf("version" to JsonPrimitive(1), "recipes" to kotlinx.serialization.json.JsonArray(listOf(other)))).toString()
            assertEquals(c.getValue("name").jsonPrimitive.content, c.getValue("expectedCount").jsonPrimitive.content.toInt(),
                importRecipes(raw, existing, methods).size)
        }
    }

    @Test fun scalingPolicyVectors() {
        val vectors = json.parseToJsonElement(File(shared, "test-vectors/scaling-policy.json").readText()).jsonObject
        for (c in vectors.getValue("cases").jsonArray.map { it.jsonObject }) {
            val name = c.getValue("name").jsonPrimitive.content
            val original = recipes.first { it.id == c.getValue("id").jsonPrimitive.content }
            val patch = c["patch"]?.jsonObject ?: JsonObject(emptyMap())
            val base = json.decodeFromString<Recipe>(JsonObject(json.encodeToJsonElement(Recipe.serializer(), original).jsonObject + patch).toString())
            val dose = c.getValue("dose").jsonPrimitive.double
            val water = c.getValue("water").jsonPrimitive.double
            val expected = c.getValue("expected").jsonPrimitive.contentOrNull
            assertEquals(name, expected, scalingContext(base, dose, water))
            val plan = planBrew(base, app.coffeecalc.domain.Mode.DOSE, dose, water / dose, methods.first { it.id == base.method }.absorption, methods)
            assertTrue(name, plan.ok)
            assertEquals(name, expected, plan.scalingContext)
            assertEquals(name, base.steps.map { it.at }, plan.recipe.steps.map { it.at })
        }
    }

    @Test fun verificationStatesAndFallback() {
        for (v in RECIPE_VERIFICATIONS + "future") {
            val original = recipes.first().copy(verification = v)
            val read = json.decodeFromString<Recipe>(json.encodeToString(Recipe.serializer(), original))
            assertEquals(if (v == "future") "unverified" else v, read.verification)
            assertEquals(if (v == "future") "unverified" else v, verificationOf(read))
            assertEquals("community", verificationOf(read.copy(id = "community-example")))
            assertTrue(read.validForTest())
        }
        val original = recipes.first().copy(verification = null, scalingPolicy = null)
        assertEquals(original, json.decodeFromString<Recipe>(json.encodeToString(Recipe.serializer(), original)))
    }

    private fun Recipe.validForTest() = app.coffeecalc.domain.planBrew(this, app.coffeecalc.domain.Mode.DOSE, dose, water / dose,
        methods.first { it.id == method }.absorption, methods).ok

    @Test fun modelsFollowTheSchema() {
        val recipe = schema("recipe.schema.json")
        same("Recipe", props(recipe), fields(Recipe.serializer()))
        same("Step", props(recipe.at("\$defs", "step")), fields(Step.serializer()))
        same("Source", props(recipe.at("\$defs", "source")), fields(Source.serializer()))
        val m = schema("methods.schema.json")
        same("Method", props(m.at("\$defs", "method")), fields(Method.serializer()))
        same("Group", props(m.at("\$defs", "group")), fields(Group.serializer()))
        val g = schema("grinders.schema.json")
        // The apps do not read where umPerStep comes from (CLAUDE.md); schema keeps it for the data file.
        same("Grinder", props(g.at("\$defs", "grinder")), fields(Grinder.serializer()), ignored = setOf("source"))
        same("Descriptor", props(g.at("\$defs", "descriptor")), fields(Descriptor.serializer()))
        val w = schema("water.schema.json")
        same("WaterRecipe", props(w.at("\$defs", "recipe")), fields(WaterRecipe.serializer()))
        same("WaterSource", props(w.at("\$defs", "recipe", "properties", "source")), fields(WaterSource.serializer()))
        same("Concentrate", props(w.at("\$defs", "concentrate")), fields(Concentrate.serializer()))
        val bean = schema("bean.schema.json")
        same("Bean", props(bean), fields(Bean.serializer()))
        same("BeanImage", props(bean.at("\$defs", "image")), fields(BeanImage.serializer()))
        same("BeanStock", props(bean.at("\$defs", "stock")), fields(BeanStock.serializer()))
        val kinds = bean.at("\$defs", "event").getValue("anyOf").jsonArray.map { it.jsonObject }
        val models = mapOf("adjust" to AdjustEvent.serializer(), "waste" to WasteEvent.serializer(), "bag" to BagEvent.serializer(),
            "skip" to SkipEvent.serializer(), "undo" to UndoEvent.serializer())
        assertEquals(models.keys, kinds.map { it.at("properties", "kind").getValue("const").jsonPrimitive.content }.toSet())
        for (k in kinds) {
            val kind = k.at("properties", "kind").getValue("const").jsonPrimitive.content
            same("StockEvent $kind", props(k), fields(models.getValue(kind)), ignored = setOf("kind"))
        }
        val file = schema("recipe-file.schema.json")
        same("FileImages", props(file.at("properties", "images")), fields(FileImages.serializer()))
        same("FileImage", props(file.at("\$defs", "imageData")), fields(FileImage.serializer()))
        same("JournalEntry", props(schema("journal.schema.json")), fields(JournalEntry.serializer()))
        val suggestion = schema("journal.schema.json").at("properties", "suggestion").getValue("anyOf").jsonArray.first().jsonObject
        same("JournalSuggestion", props(suggestion), fields(JournalSuggestion.serializer()))
        val snap = schema("brew-snapshot.schema.json")
        same("BrewSnapshot", props(snap), fields(BrewSnapshot.serializer()))
        same("SnapInput", props(snap.at("\$defs", "input")), fields(SnapInput.serializer()))
        same("SnapMethod", props(snap.at("\$defs", "method")), fields(SnapMethod.serializer()))
        same("SnapGrinder", props(snap.at("\$defs", "grinder")), fields(SnapGrinder.serializer()))
        same("SnapBean", props(snap.at("\$defs", "bean")), fields(SnapBean.serializer()))
        assertTrue(JournalEntry.serializer().descriptor.isElementOptional(JournalEntry.serializer().descriptor.getElementIndex("grind")))
        same("RecipeFile", props(schema("recipe-file.schema.json")), fields(RecipeFile.serializer()))
        val wp = schema("water-profile.schema.json")
        same("WaterProfile", props(wp), fields(app.coffeecalc.domain.WaterProfile.serializer()))
        same("BaseWater", props(wp.at("\$defs", "source")), fields(app.coffeecalc.domain.BaseWater.serializer()))
        same("WaterHardness", props(wp.at("\$defs", "hardness")), fields(app.coffeecalc.domain.WaterHardness.serializer()))
        same("WaterSnapshot", props(wp.at("\$defs", "snapshot")), fields(app.coffeecalc.domain.WaterSnapshot.serializer()))
        same("WaterComposition", props(wp.at("\$defs", "composition")), fields(app.coffeecalc.domain.WaterComposition.serializer()))
        assertTrue(JournalEntry.serializer().descriptor.isElementOptional(JournalEntry.serializer().descriptor.getElementIndex("grinderBurrs")))
        assertTrue(app.coffeecalc.domain.WaterSnapshot.serializer().descriptor.isElementOptional(app.coffeecalc.domain.WaterSnapshot.serializer().descriptor.getElementIndex("composition")))
        same("WaterSalts", props(wp.at("properties", "salts")), fields(app.coffeecalc.domain.WaterSalts.serializer()))
        same("WaterConcentrates", props(wp.at("properties", "concentrates")), fields(app.coffeecalc.domain.WaterConcentrates.serializer()))
        same("WaterBlend", props(wp.at("properties", "blend").getValue("anyOf").jsonArray.first().jsonObject), fields(app.coffeecalc.domain.WaterBlend.serializer()))
        same("WaterSnapshot.blend", props(wp.at("\$defs", "snapshot", "properties", "blend").getValue("anyOf").jsonArray.first().jsonObject), fields(app.coffeecalc.domain.WaterBlend.serializer()))
        // The salt table follows the schema enums (one change adds a salt to both).
        val salts = wp.at("properties", "salts", "properties")
        for (axis in listOf("hardness", "buffer"))
            assertEquals(axis, salts.getValue(axis).jsonObject.getValue("enum").jsonArray.map { it.jsonPrimitive.content }.toSet(), app.coffeecalc.domain.saltsFor(axis).toSet())
        // Sharing (1.18.0): the share document parts and the roaster recipe.
        val share = schema("share.schema.json")
        same("ShareDoc", props(share), fields(app.coffeecalc.domain.ShareDoc.serializer()))
        same("ShareRecipe", props(share.at("\$defs", "recipe")), fields(app.coffeecalc.domain.ShareRecipe.serializer()))
        same("ShareRef", props(share.at("\$defs", "ref")), fields(app.coffeecalc.domain.ShareRef.serializer()))
        same("ShareCoffee", props(share.at("\$defs", "coffee")), fields(app.coffeecalc.domain.ShareCoffee.serializer()))
        same("ShareGrinder", props(share.at("\$defs", "grinder")), fields(app.coffeecalc.domain.ShareGrinder.serializer()))
        same("ShareWater", props(share.at("\$defs", "water")), fields(app.coffeecalc.domain.ShareWater.serializer()))
        same("ShareResult", props(share.at("\$defs", "result")), fields(app.coffeecalc.domain.ShareResult.serializer()))
        val roaster = schema("roaster-recipe.schema.json")
        same("RoasterRecipe", props(roaster), fields(app.coffeecalc.domain.RoasterRecipe.serializer()))
        same("RoasterInfo", props(roaster.at("properties", "roaster")), fields(app.coffeecalc.domain.RoasterInfo.serializer()))
        same("RoasterCoffee", props(roaster.at("properties", "coffee")), fields(app.coffeecalc.domain.RoasterCoffee.serializer()))
        val c = schema("config.schema.json")
        same("SwissPrefs", props(c), fields(SwissPrefs.serializer()))
        same("Last", props(c.at("\$defs", "last")), fields(Last.serializer()))
        same("Kasuya", props(c.at("\$defs", "kasuya")), fields(Kasuya.serializer()))
        // The session DataMap is WearFrame plus seq (WearSync.push).
        val frame = WearFrame::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
        same("WearFrame", props(schema("wear.schema.json").at("\$defs", "session")), frame + "seq")
    }

    @Test fun schemaEnumsMatchTheValidator() {
        val recipeProps = schema("recipe.schema.json").getValue("properties").jsonObject
        assertEquals(RECIPE_VERIFICATIONS, recipeProps.getValue("verification").jsonObject.getValue("enum").jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }.toSet())
        for (v in recipeProps.getValue("scalingPolicy").jsonObject.getValue("enum").jsonArray) {
            val r = recipes.first().copy(scalingPolicy = v.jsonPrimitive.contentOrNull)
            assertTrue("scalingPolicy $v", r.validForTest())
        }
        assertTrue(!recipes.first().copy(scalingPolicy = "future").validForTest())
        val step = schema("recipe.schema.json").at("\$defs", "step", "properties", "valve")
        assertEquals(setOf("open", "closed"), step.getValue("enum").toString().let { Regex("\"(\\w+)\"").findAll(it).map { m -> m.groupValues[1] }.toSet() })
    }

    @Test fun aNewerFileIsRefusedByName() {
        val existing = listOf(recipes[0].copy(id = "mine-a"))
        val raw = """{"version":2,"recipes":[{"id":"x","shape":"from the future"}]}"""
        try { importRecipes(raw, existing, methods, recipes); fail("imported a newer file") }
        catch (e: FileError) { assertEquals("newer", e.reason); assertEquals(2, e.version) }
        assertEquals(listOf(recipes[0].copy(id = "mine-a")), existing)
    }

    @Test fun aDamagedFileIsInvalidNotNewer() {
        for (raw in listOf("""{"version":1,"recipes":[{"id":1}]}""", "not json", """{"version":0,"recipes":[]}""", """{"recipes":[]}"""))
            try { importRecipes(raw, emptyList(), methods, recipes); fail(raw) } catch (e: FileError) { assertEquals(raw, "invalid", e.reason) }
    }

    @Test fun unknownFieldsAreDroppedAndAbsentMeansNull() {
        val r = recipes[0]
        val o = json.encodeToJsonElement(Recipe.serializer(), r.copy(id = "mine-x")).jsonObject
        // A web export leaves missing values out; a newer client may add fields.
        val web = JsonObject(o.filterValues { it.toString() != "null" } + ("futureField" to JsonPrimitive(1)))
        val got = importRecipes("""{"version":1,"recipes":[$web]}""", emptyList(), methods, recipes)
        assertEquals(listOf(r.copy(id = "mine-x")), got)
        assertTrue(!json.encodeToString(RecipeFile.serializer(), RecipeFile(1, got)).contains("futureField"))
    }
}
