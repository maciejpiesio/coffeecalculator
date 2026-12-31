package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** shared/test-vectors/brew-snapshot.json (FIX-006). Mirrors the web runner of the same vectors. */
class BrewSnapshotTest {
    private val v = json.parseToJsonElement(File("../../shared/test-vectors/brew-snapshot.json").readText()).jsonObject
    private val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
    private val grinders = catalog.grind.grinders
    private fun raw(name: String) = v.getValue("snapshots").jsonObject.getValue(name)
    private fun snap(name: String) = requireNotNull(readBrewSnapshot(raw(name))) { name }
    private fun cases(k: String) = v.getValue(k).jsonArray.map { it.jsonObject }
    private fun JsonObject.str(k: String) = getValue(k).jsonPrimitive.content

    // JSON Pointer patches: set creates or replaces object members, array indices must exist; remove deletes.
    private fun keys(p: String) = p.removePrefix("/").split("/").map { it.replace("~1", "/").replace("~0", "~") }
    private fun put(e: JsonElement, path: List<String>, value: JsonElement?): JsonElement {
        val k = path.first()
        val rest = path.drop(1)
        return when (e) {
            is JsonObject -> JsonObject(e.toMutableMap().apply {
                if (rest.isEmpty()) { if (value == null) remove(k) else this[k] = value } else this[k] = put(getValue(k), rest, value)
            })
            is JsonArray -> JsonArray(e.toMutableList().apply {
                val i = k.toInt(); require(i in indices)
                if (rest.isEmpty()) { if (value == null) removeAt(i) else this[i] = value } else this[i] = put(this[i], rest, value)
            })
            else -> error("no member $k")
        }
    }
    private fun patch(e: JsonElement, case: JsonObject, setKey: String = "set", removeKey: String = "remove"): JsonElement {
        var out = e
        case[setKey]?.jsonObject?.forEach { (p, value) -> out = put(out, keys(p), value) }
        case[removeKey]?.jsonArray?.forEach { out = put(out, keys(it.jsonPrimitive.content), null) }
        return out
    }
    /** absent = null, 251 = 251.0: the comparison the contract asks for. */
    private fun norm(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.filterValues { it != JsonNull }.mapValues { norm(it.value) })
        is JsonArray -> JsonArray(e.map(::norm))
        is JsonPrimitive -> if (!e.isString && e.doubleOrNull != null && e.booleanOrNull == null) JsonPrimitive(e.double) else e
        else -> e
    }
    /** What the web writes: missing values left out. */
    private fun dropNulls(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.filterValues { it != JsonNull }.mapValues { dropNulls(it.value) })
        is JsonArray -> JsonArray(e.map(::dropNulls))
        else -> e
    }
    private fun same(msg: String, a: JsonElement, b: JsonElement) = assertEquals(msg, norm(a), norm(b))
    private fun enc(s: BrewSnapshot) = json.encodeToJsonElement(BrewSnapshot.serializer(), s)
    private fun enc(e: JournalEntry) = json.encodeToJsonElement(JournalEntry.serializer(), e).jsonObject
    private fun method(s: BrewSnapshot) = Method(s.method.id, "", Txt(s.method.id, s.method.id), "", s.method.absorption, s.method.yieldBased)

    @Test fun validationCases() {
        for (c in cases("validation")) {
            val got = validBrewSnapshot(patch(raw(c.str("snapshot")), c)) // the schema layer as stored, like web validSnapshot
            assertEquals(c.str("name"), c.getValue("valid").jsonPrimitive.boolean, got != null)
        }
    }

    @Test fun nonFiniteNumbersAreRejected() {
        for (p in v.getValue("nonFinitePaths").jsonArray.map { it.jsonPrimitive.content })
            for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
                val base = if (p.startsWith("/recipe/steps/0/tempC")) put(raw("roundedWater"), keys(p), JsonPrimitive(90)) else raw("roundedWater")
                assertNotNull(p, readBrewSnapshot(base))
                assertNull("$p = $bad", readBrewSnapshot(put(base, keys(p), JsonPrimitive(bad))))
            }
        // In memory too: a decoded snapshot with a non-finite number fails the semantic check.
        val s = snap("roundedWater")
        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertFalse(s.copy(ratio = bad).valid()); assertFalse(s.copy(retention = bad).valid())
            assertFalse(s.copy(input = s.input.copy(value = bad)).valid()); assertFalse(s.copy(method = s.method.copy(absorption = bad)).valid())
            assertFalse(s.copy(recipe = s.recipe.copy(dose = bad)).valid()); assertFalse(s.copy(recipe = s.recipe.copy(tempC = bad)).valid())
            assertFalse(s.copy(recipe = s.recipe.copy(maxWater = bad)).valid())
        }
    }

    private fun entryFor(c: JsonObject): JsonElement {
        val base = v.getValue("journalBase").jsonObject
        var e: JsonElement = when {
            "snapshot" !in c -> base
            c["snapshot"] == JsonNull -> JsonObject(base + ("brewSnapshot" to JsonNull))
            else -> JsonObject(base + ("brewSnapshot" to patch(raw(c.str("snapshot")), c, "snapshotSet", "snapshotRemove")))
        }
        e = patch(e, c)
        return e
    }

    @Test fun journalValidationCases() {
        for (c in cases("journalValidation")) {
            val e = entryFor(c)
            assertEquals(c.str("name"), c.getValue("valid").jsonPrimitive.boolean, readJournalEntry(e) != null)
            c["expectedRejected"]?.let {
                val keep = readJournalEntry(v.getValue("journalBase"))!!.copy(id = "journal-kept")
                val m = mergeJournal(listOf(keep), listOf(e))
                assertEquals(it.jsonPrimitive.int, m.rejected)
                assertEquals(listOf(keep), m.entries)
            }
        }
    }

    @Test fun manualAndSessionCaptureAgree() {
        for (c in cases("capture")) {
            val s = snap(c.str("snapshot"))
            val base = s.recipe // the fixture is already resolved (kasuyaOptionsAreCapturedAndReplayed runs the resolver)
            val plan = planWith(base, s.input.brewMode, s.input.value, s.ratio, s.retention) { it.validShape() }
            assertTrue(c.str("name"), plan.ok)
            val captured = BrewSnapshot.capture(base, plan, s.ratio, s.input.brewMode, s.input.value, method(s), s.kasuya, s.grinder, s.bean)
            same(c.str("name"), enc(snap(c.str("expectedSnapshot")).copy(engine = ENGINE)), enc(captured))
            val manual = captured.journal("manual", 100, "journal-m")
            val session = Session.begin(captured.recipe, 0, "sid").copy(brewedAt = 100, brewRatio = captured.ratio, brewSnapshot = captured).finish(5000)
            val restored = json.decodeFromString<Session>(json.encodeToString(session))
            for (entry in listOf(manual, restored.journalSnapshot(999.0, 0))) {
                assertTrue(c.str("name"), validEntry(entry))
                val o = enc(entry)
                c.getValue("expectedSummary").jsonObject.forEach { (k, value) -> same("${c.str("name")} $k", value, o.getValue(k)) }
                same(c.str("name"), enc(captured), o.getValue("brewSnapshot"))
            }
        }
    }

    @Test fun unchangedRepeatIsTheStoredSnapshot() {
        for (c in cases("repeat")) {
            val s = snap(c.str("snapshot"))
            val expected = enc(snap(c.str("expectedSnapshot")))
            val obs = c["observations"]?.jsonObject
            val entry = s.journal("session", 100, "journal-x").let { e ->
                if (obs == null) e else e.copy(bean = obs["bean"]?.jsonPrimitive?.content, beanId = obs["beanId"]?.jsonPrimitive?.content, grind = obs["grind"]?.jsonPrimitive?.content)
            }
            val available = c["availableGrinderIds"]?.jsonArray?.map { it.jsonPrimitive.content }?.let { ids -> grinders.filter { it.id in ids } } ?: grinders
            // Journal Repeat: from the saved entry, through storage.
            val stored = readJournalEntry(enc(entry))!!.brewSnapshot!!
            // Session-completion Repeat: the session's own snapshot after process death, never Recent.
            val session = json.decodeFromString<StoredSession>(json.encodeToString(StoredSession(Session.begin(s.recipe, 0, "sid").copy(brewSnapshot = s).finish(10), 1))).session.brewSnapshot!!
            for (src in listOf(stored, session)) {
                val (preview, applied) = src.repeat(null, available, "en")
                assertFalse(applied)
                same(c.str("name"), expected, enc(preview))
                assertEquals(BrewResult(s.recipe.dose, s.recipe.water, s.cup.toDouble()), preview.plan.res)
            }
        }
        // The regression: 15.1 g at the exact ratio re-planned from dose gives 252 g; the snapshot stays 251 g / 221 g.
        val s = snap("roundedWater")
        assertEquals(252.0, calc(Mode.DOSE, 15.1, s.ratio, 2.0).water, 0.0)
        assertEquals(251.0, s.plan.res.water, 0.0)
        assertEquals(221.0, s.plan.res.beverage, 0.0)
    }

    @Test fun suggestionsChangeOnlyTheirFields() {
        for (c in cases("changes")) {
            val source = requireNotNull(readBrewSnapshot(patch(raw(c.str("snapshot")), c)))
            val ch = c.getValue("change").jsonObject
            val change = NextChange(ch.str("kind"), ch.getValue("delta").jsonPrimitive.double, ch.str("reason"))
            val available = c["availableGrinderIds"]?.jsonArray?.map { it.jsonPrimitive.content }?.let { ids -> grinders.filter { it.id in ids } } ?: grinders
            val before = enc(source)
            val (result, applied) = source.repeat(change, available, c["lang"]?.jsonPrimitive?.content ?: "en")
            assertEquals(c.str("name"), c.getValue("applied").jsonPrimitive.boolean, applied)
            val expected = c.getValue("expectedSet").jsonObject.entries.fold(before) { e, (p, value) -> put(e, keys(p), value) }
            same(c.str("name"), expected, enc(result))
            same("${c.str("name")} source untouched", before, enc(source))
            assertTrue(c.str("name"), result.valid())
        }
    }

    @Test fun observationEditsKeepTheStartPlan() {
        for (c in cases("observationEdits")) {
            val s = snap(c.str("snapshot"))
            val entry = s.journal("session", 100, "journal-x")
            val edit = readJournalEntry(patch(enc(entry), c))!!.copy(brewSnapshot = snap(c.str("attemptedSnapshot")))
            val saved = upsertJournal(listOf(entry), edit).single()
            same(c.str("name"), enc(snap(c.str("expectedSnapshot"))), enc(saved.brewSnapshot!!))
            assertEquals("Corrected", saved.bean); assertEquals("24 clicks", saved.grind); assertEquals(5, saved.rating)
            assertEquals(s.grinder?.settingText, saved.brewSnapshot!!.grinder?.settingText)
        }
    }

    @Test fun kasuyaStrengthOneAndLegacyFourLoadWithoutChangingTimeline() {
        for (strength in listOf(1, 4)) {
            val s = snap("kasuya").copy(kasuya = Kasuya(60, strength, 93))
            val back = json.decodeFromString<BrewSnapshot>(json.encodeToString(s))
            assertTrue(back.valid())
            assertEquals(s, back)
        }
    }

    @Test fun kasuyaOptionsAreCapturedAndReplayed() {
        val k = snap("kasuya")
        assertEquals(27, cases("kasuya").size)
        for (c in cases("kasuya")) {
            val o = c.getValue("options").jsonObject
            val opts = Kasuya(o.getValue("balance").jsonPrimitive.int, o.getValue("strength").jsonPrimitive.int, o.getValue("roast").jsonPrimitive.int)
            val base = kasuya(k.recipe, opts.balance, opts.strength, opts.roast)
            val plan = planWith(base, Mode.DOSE, 20.0, 15.0, retention(base, 2.0)) { it.validShape() }
            val s = BrewSnapshot.capture(base, plan, 15.0, Mode.DOSE, 20.0, method(k), opts, null, null)
            val e = c.getValue("expected").jsonObject
            assertTrue("$opts", s.valid())
            assertEquals(e.getValue("dose").jsonPrimitive.double, s.recipe.dose, 0.0)
            assertEquals(e.getValue("water").jsonPrimitive.double, s.recipe.water, 0.0)
            assertEquals(e.getValue("cup").jsonPrimitive.int, s.cup)
            assertEquals(e.getValue("tempC").jsonPrimitive.double, s.recipe.tempC, 0.0)
            assertEquals(e.getValue("timeSec").jsonPrimitive.int, s.recipe.timeSec)
            assertEquals(e.getValue("targets").jsonArray.map { it.jsonPrimitive.double }, s.recipe.steps.mapNotNull { it.to })
            assertEquals(e.getValue("at").jsonArray.map { it.jsonPrimitive.int }, s.recipe.steps.map { it.at })
            // Unchanged replay keeps the captured timeline and options; defaults never regenerate it.
            val replay = readJournalEntry(enc(s.journal("manual", 1, "journal-k")))!!.brewSnapshot!!.repeat(null, grinders, "en").first
            assertEquals(s, replay)
            assertEquals(opts, replay.kasuya)
        }
    }

    @Test fun legacyEntriesDiscloseAndNeverGetASnapshot() {
        for (c in cases("legacy")) {
            val entry = readJournalEntry(c.getValue("entry"))!!
            assertNull(entry.brewSnapshot)
            val current = c["currentRecipe"]?.takeUnless { it == JsonNull }?.let { json.decodeFromJsonElement<Recipe>(it) }
            val expected = if (c.getValue("canReconstruct").jsonPrimitive.boolean) RepeatSource.RECONSTRUCT else RepeatSource.UNAVAILABLE
            assertEquals(c.str("name"), expected, entry.repeatSource(current))
        }
        assertEquals(RepeatSource.EXACT, snap("roundedWater").journal("manual", 1, "j").repeatSource(null))
    }

    @Test fun roundTripsKeepTheSnapshot() {
        for (c in cases("roundTrip")) {
            val s = requireNotNull(readBrewSnapshot(patch(raw(c.str("snapshot")), c)))
            val entry = s.journal("session", 100, "journal-rt")
            val file = json.encodeToString(RecipeFile(1, emptyList(), listOf(entry)))
            if (c["expectedLegacy"]?.jsonPrimitive?.boolean == true) {
                // A pre-snapshot client drops the unknown field and re-exports without it: the entry comes back legacy.
                val root = json.parseToJsonElement(file).jsonObject
                val stripped = JsonObject(root + ("journal" to JsonArray(root.getValue("journal").jsonArray.map { JsonObject(it.jsonObject - "brewSnapshot") })))
                val back = importJournal(stripped.toString(), emptyList()).entries.single()
                assertNull(back.brewSnapshot)
                assertEquals(RepeatSource.UNAVAILABLE, back.repeatSource(null))
                continue
            }
            // Export → import (null optionals written by Android, absent by the web: the same).
            val back = importJournal(file, emptyList()).entries.single()
            assertEquals(c.str("name"), s, back.brewSnapshot)
            val web = JsonObject(mapOf("version" to JsonPrimitive(1), "recipes" to JsonArray(emptyList()), "journal" to JsonArray(listOf(dropNulls(enc(entry))))))
            assertEquals(s, importJournal(web.toString(), emptyList()).entries.single().brewSnapshot)
            // Session persistence, process death, finish, save, repeat.
            val dir = Files.createTempDirectory("snapshot-rt").toFile()
            try {
                val stored = json.decodeFromString<StoredSession>(json.encodeToString(StoredSession(Session.begin(s.recipe, 0, "sid").copy(brewedAt = 5, brewSnapshot = s), 3)))
                val (restored, _) = restoreSession(stored, 3, 100)
                assertTrue(restored.valid(catalog.brew.methods))
                val saved = restored.finish(200).journalSnapshot(1.0, 0)
                val store = JournalStore(File(dir, "journal.json"))
                store.write(listOf(saved))
                val (loaded, damaged) = store.load()
                assertFalse(damaged)
                assertEquals(s, loaded.single().brewSnapshot!!.repeat(null, grinders, "en").first)
            } finally { dir.deleteRecursively() }
        }
        // An old recovered session stays legacy.
        val old = Session.begin(snap("roundedWater").recipe.copy(id = catalog.brew.recipes.first().id, method = "v60"), 0, "old")
        assertNull(json.decodeFromString<Session>(json.encodeToString(old)).brewSnapshot)
    }

    @Test fun aSnapshotSessionWithAGoneMethodStillRestores() {
        val s = requireNotNull(readBrewSnapshot(put(put(raw("roundedWater"), keys("/recipe/method"), JsonPrimitive("removed-method")), keys("/method/id"), JsonPrimitive("removed-method"))))
        assertTrue(Session.begin(s.recipe, 0, "x").copy(brewSnapshot = s).valid(catalog.brew.methods))
        assertFalse(Session.begin(s.recipe, 0, "x").valid(catalog.brew.methods))
    }
}
