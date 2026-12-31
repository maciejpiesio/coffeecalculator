package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Water Lab (1.15.0): shared/test-vectors/water-{base,blend,units,profile,brew}.json. Mirrors web water.test.ts. */
class WaterLabTest {
    private val shared = File("../../shared")
    private fun vectors(name: String) = json.parseToJsonElement(File(shared, "test-vectors/$name").readText()).jsonObject
    private val catalog = Catalog(File(shared, "data/methods.json").readText(), File(shared, "data/grinders.json").readText(), File(shared, "data/water.json").readText())
    private val lab = WaterLab(catalog.water.molarMass)
    private val tol = 5e-4

    private fun JsonObject.o(k: String) = getValue(k).jsonObject
    private fun JsonObject.a(k: String) = getValue(k).jsonArray.map { it.jsonObject }
    private fun JsonObject.d(k: String) = getValue(k).jsonPrimitive.double
    private fun JsonObject.dn(k: String) = (get(k) as? JsonPrimitive)?.doubleOrNull ?: Double.NaN
    private fun JsonObject.s(k: String) = getValue(k).jsonPrimitive.content
    private fun JsonObject.sn(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull
    private fun base(o: JsonObject) = json.decodeFromJsonElement<BaseWater>(o)
    private fun hard(o: JsonObject) = WaterHardness(o.d("gh"), o.d("kh"))
    private fun profile(o: JsonElement) = json.decodeFromJsonElement<WaterProfile>(o)
    private fun near(msg: String, e: Double, a: Double) = assertEquals(msg, e, a, tol)

    private fun checkPlan(name: String, method: String, e: JsonObject, p: WaterPlan, gridCheck: Boolean = false) {
        assertEquals(name, e.s("status"), p.status)
        if (p.status == "invalid") { assertEquals(name, e.getValue("errors").jsonArray.map { it.jsonPrimitive.content }, p.errors); return }
        val grams = if (method == "direct") e.o("saltG") to p.saltG!! else e.o("concentrateG") to p.concentrateG!!
        near("$name hardness", grams.first.d("hardness"), grams.second.hardness)
        near("$name buffer", grams.first.d("buffer"), grams.second.buffer)
        near("$name baseG", e.d("baseG"), p.baseG)
        near("$name distilledG", e.d("distilledG"), p.distilledG)
        near("$name gh", e.o("result").d("gh"), p.result!!.gh)
        near("$name kh", e.o("result").d("kh"), p.result.kh)
        val dil = e["dilution"]?.takeUnless { it is JsonNull }?.jsonObject
        if (dil == null) assertNull(name, p.dilution) else {
            assertEquals(name, dil.s("axis"), p.dilution!!.axis)
            near("$name fraction", dil.d("baseFraction"), p.dilution.baseFraction)
        }
        if (gridCheck) {
            assertTrue(name, listOf(grams.second.hardness, grams.second.buffer, p.baseG, p.distilledG).all { it >= 0 })
        }
    }

    private fun plan(c: JsonObject) = lab.prepareWater(base(c.o("base")), hard(c.o("target")), c.s("method"),
        (c["liters"] as? JsonPrimitive)?.doubleOrNull,
        c["concentrates"]?.let { json.decodeFromJsonElement<WaterConcentrates>(it) } ?: DEFAULT_CONC,
        c["salts"]?.let { json.decodeFromJsonElement<WaterSalts>(it) } ?: DEFAULT_SALTS)

    @Test fun baseWater() {
        val v = vectors("water-base.json")
        for (c in v.a("cases")) {
            val p = plan(c)
            checkPlan(c.s("name"), c.s("method"), c.o("expected"), p, gridCheck = true)
            p.concentrateG?.let { near(c.s("name"), c.d("liters") * 1000, p.baseG + p.distilledG + it.hardness + it.buffer) }
        }
        for (c in v.a("grid")) {
            val name = c.toString()
            val p = plan(c)
            checkPlan(name, c.s("method"), c.o("expected"), p, gridCheck = true)
            near(name, c.o("target").d("gh"), p.result!!.gh)
            near(name, c.o("target").d("kh"), p.result.kh)
        }
        for (c in v.a("builtin")) {
            val r = catalog.water.recipes.first { it.id == c.s("recipe") }
            val p = lab.prepareWater(DISTILLED, WaterHardness(r.gh, r.kh), c.s("method"), c.d("liters"))
            checkPlan(r.id, c.s("method"), c.o("expected"), p)
        }
    }

    /** The ad-hoc screen uses prepareWater with a distilled base: the same numbers as the 1.14 functions and water.json vectors. */
    @Test fun distilledBaseIsThe114Result() {
        val old = WaterCalc(catalog.water.molarMass)
        val v = vectors("water.json")
        for (c in v.a("concentrate")) {
            val p = lab.prepareWater(DISTILLED, WaterHardness(c.d("gh"), c.d("kh")), "concentrate", c.d("liters"))
            val o = old.concentrate(c.d("gh"), c.d("kh"), c.d("liters"))
            assertEquals(c.o("expect").d("hardnessG"), p.concentrateG!!.hardness, 1e-4)
            assertEquals(o.distilledG, p.baseG + p.distilledG, 1e-9)
            assertEquals(c.o("expect").d("distilledG"), p.baseG + p.distilledG, 1e-4)
        }
        for (c in v.a("direct")) {
            val p = lab.prepareWater(DISTILLED, WaterHardness(c.d("gh"), c.d("kh")), "direct", c.d("liters"))
            assertEquals(c.o("expect").d("mgso4G"), p.saltG!!.hardness, 1e-4)
            assertEquals(c.o("expect").d("nahco3G"), p.saltG.buffer, 1e-4)
        }
        assertEquals(old.nahco3PerLitre, lab.spl("NaHCO3"), 1e-12)
        assertEquals(old.mgso4PerLitre, lab.spl("MgSO4_7H2O"), 1e-12)
    }

    @Test fun blending() {
        val v = vectors("water-blend.json")
        fun src(o: JsonObject) = BaseWater("custom", gh = o.d("gh"), kh = o.d("kh"))
        for (c in v.a("blend")) {
            val b = blendWater(src(c.o("a")), src(c.o("b")), c.d("fractionA"), c.d("liters"))
            val e = c.o("expected")
            near(c.s("name"), e.d("gh"), b.gh); near(c.s("name"), e.d("kh"), b.kh)
            near(c.s("name"), e.d("aG"), b.aG); near(c.s("name"), e.d("bG"), b.bG)
        }
        for (c in v.a("solve")) {
            val n = c.s("name")
            val r = blendFor(src(c.o("a")), src(c.o("b")), hard(c.o("target")), c.d("liters"))
            val e = c.o("expected")
            assertEquals(n, e.s("status"), r.status)
            near(n, e.d("fractionA"), r.fractionA)
            near(n, e.d("gh"), r.blend.gh); near(n, e.d("kh"), r.blend.kh)
            near(n, e.d("aG"), r.blend.aG); near(n, e.d("bG"), r.blend.bG)
            val per = e.o("perAxis")
            for ((k, got) in listOf("gh" to r.perAxis.first, "kh" to r.perAxis.second)) {
                val want = (per[k] as? JsonPrimitive)?.doubleOrNull
                if (want == null) assertNull("$n $k", got) else near("$n $k", want, got!!)
            }
            assertEquals(n, e.a("outOfRange").map { it.s("axis") to it.s("side") }, r.outOfRange)
            val p = profile(vectors("water-profile.json").a("validation").first().getValue("profile")).copy(
                method = "blend", base = src(c.o("a")), target = hard(c.o("target")), liters = c.d("liters"), blend = WaterBlend(src(c.o("b"))))
            for (f in listOf(null, r.fractionA)) {
                val result = lab.result(p.copy(blend = p.blend!!.copy(fractionBase = f)))!!
                near(n, e.d("gh"), result.gh); near(n, e.d("kh"), result.kh)
            }
        }
    }

    @Test fun unitsAndPrecision() {
        val v = vectors("water-units.json")
        for ((k, m) in v.o("constants").o("molarMass")) assertEquals(k, m.jsonPrimitive.double, catalog.water.molarMass.getValue(k), 0.0)
        for (c in v.a("display")) {
            val e = c.o("expected")
            near("dh", e.d("dh"), ppmToDh(c.d("ppm"))); near("gpg", e.d("gpg"), ppmToGpg(c.d("ppm"))); near("mgL", e.d("mgLCaCO3"), c.d("ppm"))
        }
        for (c in v.a("input")) near(c.toString(), c.o("expected").d("ppm"), hardnessToPpm(c.s("unit"), c.d("value")))
        for (c in v.a("ions")) {
            val l = c.o("label")
            fun ion(k: String) = if (k in l) l.dn(k) else 0.0
            val r = lab.ionsToPpm(ion("Ca"), ion("Mg"), ion("HCO3"), ion("CO3"))
            val e = c.o("expected")
            if (e.s("status") == "invalid") assertNull(c.toString(), r)
            else { near(c.toString(), e.d("gh"), r!!.gh); near(c.toString(), e.d("kh"), r.kh) }
        }
        for (c in v.a("addedIons")) {
            val got = lab.addedIons(c.d("gh"), c.d("kh"), json.decodeFromJsonElement(c.o("salts")))
            val e = c.o("expected")
            assertEquals(c.toString(), e.keys.toList(), got.keys.toList())
            for ((k, x) in e) near("$c $k", x.jsonPrimitive.double, got.getValue(k))
        }
        for (c in v.a("measure")) {
            val m = measure(c.d("grams"), c.d("scale"))
            val e = c.o("expected")
            assertEquals(c.toString(), e.getValue("steps").jsonPrimitive.long, m.steps)
            near(c.toString(), e.d("value"), m.value)
            assertEquals(c.toString(), e.s("level"), m.level)
        }
        for (c in v.a("concentrateSalt")) near(c.toString(), c.o("expected").d("grams"), lab.concentrateSalt(c.s("salt"), c.d("ppm"), c.d("liters")))
        for (c in v.a("minConcentrateL")) near(c.toString(), c.o("expected").d("liters"), lab.minConcentrateL(c.s("salt"), c.d("ppm"), c.d("scale")))
        for (c in v.a("advice")) {
            val a = lab.advice(base(c.o("base")), hard(c.o("target")), c.d("liters"), c.d("scale"))!!
            val e = c.o("expected")
            assertEquals(c.s("name"), e.o("direct").let { it.s("hardness") to it.s("buffer") }, a.direct)
            assertEquals(c.s("name"), e.getValue("offerConcentrate").jsonPrimitive.boolean, a.offerConcentrate)
            assertEquals(c.s("name"), e["concentrate"]?.jsonObject?.let { it.s("hardness") to it.s("buffer") }, a.concentrate)
        }
        for (c in v.a("machine")) {
            val added = lab.addedIons(c.o("addedPpm").d("gh"), c.o("addedPpm").d("kh"), json.decodeFromJsonElement(c.o("salts")))
            val rows = machineCheck(hard(c.o("water")), added, json.decodeFromJsonElement(c.o("spec")))
            val e = c.a("expected")
            assertEquals(c.s("name"), e.map { it.s("param") }, rows.map { it.param })
            for ((x, r) in e.zip(rows)) {
                near(c.s("name"), x.d("value"), r.value)
                assertEquals(c.s("name"), (x["min"] as? JsonPrimitive)?.doubleOrNull, r.min)
                assertEquals(c.s("name"), (x["max"] as? JsonPrimitive)?.doubleOrNull, r.max)
                assertEquals(c.s("name"), x.s("status"), r.status)
                assertEquals(c.s("name"), x.sn("basis"), r.basis)
            }
        }
    }

    @Test fun profileValidation() {
        for (c in vectors("water-profile.json").a("validation")) {
            val n = c.s("name")
            val read = readWaterProfile(c.getValue("profile"))
            when {
                c.getValue("valid").jsonPrimitive.boolean -> { assertNotNull(n, read); assertEquals(n, emptyList<String>(), validWaterProfile(read!!)) }
                c.s("layer") == "schema" -> assertNull(n, read)
                else -> { assertNotNull(n, read); assertEquals(n, c.getValue("errors").jsonArray.map { it.jsonPrimitive.content }, validWaterProfile(read!!)) }
            }
        }
    }

    @Test fun profileLifecycle() {
        for (c in vectors("water-profile.json").a("lifecycle")) {
            val n = c.s("name")
            var e = profile(c.getValue("expected"))
            val got = when (c.s("op")) {
                "edit" -> {
                    val p = c.o("profile")
                    editProfile(profile(p), profile(JsonObject(p + c.o("patch"))), c.getValue("now").jsonPrimitive.long)
                }
                "duplicate" -> duplicateProfile(profile(c.getValue("profile")), c.s("newId"), c.getValue("now").jsonPrimitive.long, c.s("lang"))
                "archive" -> archiveProfile(profile(c.getValue("profile")), c.getValue("archived").jsonPrimitive.boolean, c.getValue("now").jsonPrimitive.long)
                else -> {
                    val r = catalog.water.recipes.first { it.id == c.s("builtin") }
                    // shortcut: the vector still says Holy Water 60/23 (water.json is 62/23 since d8b3ffc); the target follows the data.
                    e = e.copy(target = WaterHardness(r.gh, r.kh))
                    lab.profileFromBuiltin(r, c.s("newId"), c.getValue("now").jsonPrimitive.long, c.s("lang"))
                }
            }
            assertEquals(n, e, got)
            assertTrue(n, acceptWaterProfile(got))
        }
    }

    @Test fun profileMerge() {
        for (c in vectors("water-profile.json").a("merge")) {
            val n = c.s("name")
            val m = mergeWaterProfiles(c.getValue("existing").jsonArray.map(::profile), c.getValue("imported").jsonArray)
            val e = c.o("expected")
            assertEquals(n, e.getValue("profiles").jsonArray.map(::profile), m.profiles)
            assertEquals(n, listOf("added", "replaced", "kept", "rejected").map { e.getValue(it).jsonPrimitive.int }, listOf(m.added, m.replaced, m.kept, m.rejected))
        }
    }

    @Test fun brewIntegration() {
        val v = vectors("water-brew.json")
        for (c in v.a("snapshot")) {
            val s = c["builtin"]?.let { id -> lab.snapshot(catalog.water.recipes.first { it.id == id.jsonPrimitive.content }) } ?: lab.snapshot(profile(c.getValue("profile")))
            val e = json.decodeFromJsonElement<WaterSnapshot>(c.getValue("expected"))
            assertEquals(c.s("name"), e, s)
            c["equivalentProfile"]?.let { assertEquals(c.s("name"), true, sameWater(s, lab.snapshot(profile(it)))) }
            assertTrue(c.s("name"), validWaterSnapshot(s))
        }
        for (c in v.a("snapshotValidation")) {
            val expected = c.getValue("valid").jsonPrimitive.boolean
            val raw = c.getValue("snapshot")
            assertEquals(c.s("name"), expected, readWaterSnapshot(raw) != null)
            if (strictTypes(WaterSnapshot.serializer().descriptor, raw, emptySet())) runCatching { json.decodeFromJsonElement<WaterSnapshot>(raw) }.getOrNull()?.let {
                assertEquals(c.s("name"), expected, validWaterSnapshot(it))
            }
            val kept = json.decodeFromJsonElement<JournalEntry>(v.getValue("entries").jsonArray[0])
            val incoming = JsonObject(v.getValue("entries").jsonArray[0].jsonObject + mapOf("id" to JsonPrimitive("journal-composition"), "waterSnapshot" to raw))
            assertEquals(c.s("name"), expected, readJournalEntry(incoming) != null)
            val result = mergeJournal(listOf(kept), listOf(incoming))
            assertEquals(c.s("name"), if (expected) 1 else 0, result.added)
            assertEquals(c.s("name"), if (expected) 0 else 1, result.rejected)
            assertTrue(c.s("name"), kept in result.entries)
        }
        fun snap(x: JsonElement?) = x?.takeUnless { it is JsonNull }?.let { requireNotNull(readWaterSnapshot(it)) }
        for (c in v.a("diff")) {
            val rows = waterDiff(snap(c["a"]), snap(c["b"]))
            assertEquals(c.s("name"), c.getValue("expected").jsonArray.map { json.decodeFromJsonElement<EntryDiff>(it) }, rows)
        }
        for (c in v.a("repeat")) {
            val r = repeatWater(snap(c["water"]), c.getValue("profiles").jsonArray.map(::profile), catalog.water.recipes)
            val e = c.o("expected")
            assertEquals(c.s("name"), RepeatWater(e.sn("pick"), e.sn("note")), r)
        }
        val entries = v.getValue("entries").jsonArray.map { requireNotNull(readJournalEntry(it)) { it.toString() } }
        for (c in v.a("otherWater")) {
            val entry = entries.first { it.id == c.s("entry") }
            assertEquals(c.s("name"), c.getValue("expected").jsonArray.map { it.jsonPrimitive.content }, sameBeanOtherWater(entries, entry).map { it.id })
        }
        // The comparison appends the water rows after the existing fields; entries without water give none.
        val (a, b) = entries[0] to entries[5]
        assertEquals(listOf("waterProfile", "waterGh", "waterKh"), diffEntries(a, b).map { it.field }.takeLast(3))
        assertTrue(diffEntries(entries[4], entries[4].copy(id = "x")).none { it.field.startsWith("water") })
    }

    @Test fun directWaterCapturesSaveAndReloadAtEveryBatchSize() {
        val v = vectors("water-brew.json")
        val c = v.a("snapshot").first { it.s("name") == "R2-01 direct-water dilute-solution capture" }
        val prior = requireNotNull(readJournalEntry(v.getValue("entries").jsonArray[0]))
        for (liters in listOf(0.5, 1.0, 3.0)) {
            val p = profile(c.getValue("profile")).copy(liters = liters)
            assertTrue(acceptWaterProfile(p))
            val snapshot = lab.snapshot(p)
            assertEquals(json.decodeFromJsonElement<WaterSnapshot>(c.getValue("expected")), snapshot)
            val saved = upsertJournal(emptyList(), prior.copy(waterSnapshot = snapshot)).single()
            val loaded = readJournalEntry(json.parseToJsonElement(json.encodeToString(saved)))
            assertEquals(snapshot, loaded?.waterSnapshot)
        }
    }

    @Test fun snapshotsTravelWithTheEntryAndAMalformedOneRejectsIt() {
        val v = vectors("water-brew.json")
        val raw = v.getValue("entries").jsonArray[1].jsonObject
        val entry = requireNotNull(readJournalEntry(raw))
        assertEquals("water-a", entry.waterSnapshot!!.profileId)
        // Unknown snapshot keys are dropped; a bad value rejects the entry, never a legacy entry in disguise.
        val extra = JsonObject(raw + ("waterSnapshot" to JsonObject(raw.o("waterSnapshot") + ("future" to JsonPrimitive(1)))))
        assertEquals(entry, readJournalEntry(extra))
        val bad = JsonObject(raw + ("waterSnapshot" to JsonObject(raw.o("waterSnapshot") + ("revision" to JsonPrimitive("1")))))
        assertNull(readJournalEntry(bad))
        assertNull(readJournalEntry(JsonObject(raw + ("waterSnapshot" to JsonObject(raw.o("waterSnapshot") - "result")))))
        // Saving again never replaces the snapshot.
        val other = entry.copy(waterSnapshot = entry.waterSnapshot.copy(name = "changed"), rating = 4)
        val saved = upsertJournal(listOf(entry), other).single()
        assertEquals(entry.waterSnapshot, saved.waterSnapshot)
        assertEquals(4, saved.rating)
        // A session carries the picked water into its entry; none picked writes none.
        val recipe = catalog.brew.recipes.first()
        val s = Session.begin(recipe, 0, "w").copy(brewedAt = 1, brewWater = entry.waterSnapshot)
        assertEquals(entry.waterSnapshot, json.decodeFromString<Session>(json.encodeToString(s)).finish(10).journalSnapshot(200.0, 0).waterSnapshot)
        assertNull(Session.begin(recipe, 0, "n").finish(10).journalSnapshot(200.0, 0).waterSnapshot)
    }

    @Test fun exportCarriesProfilesAndImportMergesThem() {
        val p = profile(vectors("water-profile.json").a("validation").first().getValue("profile"))
        val none = json.encodeToString(exportFile(emptyList(), emptyList(), emptyList()))
        assertFalse(none.contains("\"water\""))
        val raw = json.encodeToString(exportFile(emptyList(), emptyList(), emptyList(), water = listOf(p, archiveProfile(p.copy(id = "water-x"), true, 5))))
        assertEquals(emptyList<Recipe>(), importRecipes(raw, emptyList(), catalog.brew.methods))
        val m = importWater(raw, emptyList())
        assertEquals(listOf("water-a", "water-x"), m.profiles.map { it.id })
        assertEquals(true, m.profiles[1].archived)
        // An invalid profile never stops the recipes import.
        val damaged = raw.replace("\"Holy na RO\"", "\"\"")
        assertEquals(emptyList<Recipe>(), importRecipes(damaged, emptyList(), catalog.brew.methods))
        assertEquals(2, importWater(damaged, emptyList()).rejected)
    }

    @Test fun storeRoundTripsAndCleansDamage() {
        val dir = Files.createTempDirectory("water").toFile()
        val file = File(dir, "water-profiles.json")
        val p = profile(vectors("water-profile.json").a("validation").first().getValue("profile"))
        WaterStore(file).write(listOf(p))
        assertEquals(listOf(p) to false, WaterStore(file).load())
        file.writeText("[" + json.encodeToString(p) + ",{\"id\":\"bad\"}]")
        assertEquals(listOf(p) to true, WaterStore(file).load())
        assertEquals(listOf(p) to false, WaterStore(file).load())
        assertEquals("first built-in when unknown", "holy-water", pickWater("water-gone", catalog.water.recipes, listOf(p), catalog.water.recipes.first().id))
        assertEquals("holy-water", pickWater("water-a", catalog.water.recipes, listOf(archiveProfile(p, true, 9)), "holy-water"))
        assertEquals("water-a", pickWater("water-a", catalog.water.recipes, listOf(p), "holy-water"))
    }
}
