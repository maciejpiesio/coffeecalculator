package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Grinder Lab 1.16.0: grinder-model.json, grinder-calibration.json, grinder-observed.json, grinder-convert.json. Mirrors web grinder tests. */
class GrinderLabTest {
    private fun vectors(name: String) = json.parseToJsonElement(File("../../shared/test-vectors/$name").readText()).jsonObject
    private fun JsonObject.list(k: String) = getValue(k).jsonArray.map { it.jsonObject }
    private fun JsonObject.str(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(k: String) = (get(k) as? JsonPrimitive)?.intOrNull
    private fun JsonObject.dbl(k: String) = (get(k) as? JsonPrimitive)?.doubleOrNull
    private fun grinders(v: JsonObject) = v.getValue("grinders").jsonArray.map { json.decodeFromJsonElement<Grinder>(it) }
    private fun instances(v: JsonObject) = v.getValue("instances").jsonArray.map { json.decodeFromJsonElement<GrinderInstance>(it) }
    private fun near(what: String, expected: Double?, actual: Double?) {
        if (expected == null) assertNull(what, actual) else assertEquals(what, expected, actual!!, 5e-4)
    }

    @Test fun model() {
        val v = vectors("grinder-model.json")
        val gs = grinders(v).associateBy { it.id }
        for (c in v.list("label")) assertEquals(c.toString(), c.str("label"), grindLabel(c.int("step")!!, gs.getValue(c.str("grinder")!!)))
        for (c in v.list("parse")) assertEquals(c.toString(), c.int("step"), parseSetting(gs.getValue(c.str("grinder")!!), c.str("text")))
        for (c in v.list("um")) near(c.toString(), c.dbl("um"), umAt(gs.getValue(c.str("grinder")!!), c.dbl("step")!!))
        for (c in v.list("step")) {
            val r = stepFor(gs.getValue(c.str("grinder")!!), c.dbl("um")!!)
            assertEquals(c.toString(), c.int("step"), r?.step)
            assertEquals(c.toString(), c.str("clamped"), r?.clamped)
        }
        for (c in v.list("range")) {
            val g = gs.getValue(c.str("grinder")!!)
            assertEquals(c.toString(), c.str("mechanism"), mechanism(g))
            assertEquals(c.toString(), c.int("maxStep"), maxStep(g))
            assertEquals(c.toString(), c.str("confidence"), modelConfidence(g))
        }
        for (c in v.list("validation")) {
            val g = readGrinder(c.getValue("grinder"))
            val errors = g?.let(::validGrinder)
            when {
                c.getValue("valid").jsonPrimitive.boolean -> assertEquals(c.str("name"), emptyList<String>(), errors)
                c.str("layer") == "schema" -> assertNull(c.str("name"), g)
                else -> assertEquals(c.str("name"), c.getValue("errors").jsonArray.map { it.jsonPrimitive.content }, errors)
            }
        }
    }

    @Test fun calibration() {
        val v = vectors("grinder-calibration.json")
        val gs = grinders(v)
        val ins = instances(v).associateBy { it.id }
        fun model(i: GrinderInstance) = gs.first { it.id == i.model }
        for (c in v.list("um")) {
            val i = ins.getValue(c.str("instance")!!)
            val e = calibratedUm(model(i), i.calibration(c.int("rev")!!)!!, c.dbl("step")!!)
            val x = c["expect"] as? JsonObject
            if (x == null) { assertNull(c.toString(), e); continue }
            near(c.toString(), x.dbl("um"), e?.um)
            assertEquals(c.toString(), Estimate(e!!.um, x.str("basis")!!, x.getValue("extrapolated").jsonPrimitive.boolean, x.str("confidence")!!), e)
        }
        for (c in v.list("step")) {
            val i = ins.getValue(c.str("instance")!!)
            val s = calibratedStep(model(i), i.calibration(c.int("rev")!!)!!, c.dbl("um")!!)
            val x = c["expect"] as? JsonObject
            assertEquals(c.toString(), x?.let { CalStep(it.int("step")!!, it.str("clamped"), it.getValue("extrapolated").jsonPrimitive.boolean) }, s)
        }
        for (c in v.list("carry")) {
            val i = ins.getValue(c.str("instance")!!)
            val x = c["expect"] as? JsonObject
            assertEquals(c.toString(), x?.let { Carry(it.int("step")!!, it.str("label")!!, it.getValue("exact").jsonPrimitive.boolean, it.str("clamped")) },
                carry(model(i), i, c.int("fromRev")!!, c.int("step")!!))
        }
        for (c in v.list("lifecycle")) {
            val i = ins.getValue(c.str("instance")!!)
            val now = c.getValue("now").jsonPrimitive.long
            val out = when (c.str("op")) {
                "recalibrate" -> c.getValue("calibration").jsonObject.let { k ->
                    recalibrate(i, k.int("zeroOffset"), k["points"]?.takeUnless { it is JsonNull }?.let { json.decodeFromJsonElement<List<CalPoint>>(it) }, k.str("note"), now)
                }
                "edit" -> c.getValue("patch").jsonObject.let { p ->
                    editGrinder(i, now, name = p.str("name") ?: i.name, burrs = if ("burrs" in p) p.str("burrs") else i.burrs,
                        notes = if ("notes" in p) p.str("notes") else i.notes)
                }
                else -> archiveGrinder(i, c.getValue("archived").jsonPrimitive.boolean, now)
            }
            assertEquals(c.toString(), json.decodeFromJsonElement<GrinderInstance>(c.getValue("expect")), out)
            assertTrue(validGrinderInstance(out).isEmpty())
            assertEquals(i.calibrations, out.calibrations.take(i.calibrations.size))
        }
        for (c in v.list("journal")) {
            val ref = grinderRef(gs, ins.values.toList(), c.str("instance") ?: c.str("grinder"))
            val x = c.getValue("expect").jsonObject
            assertEquals(c.toString(), GrinderRef(x.str("grinderId"), x.str("grinderName"), x.str("grinderInstanceId"), x.int("calibrationRev")), ref)
            val recipe = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(),
                File("../../shared/data/water.json").readText()).brew.recipes.first()
            val entry = journalSnapshot(recipe, recipe.water, recipe.ratio, "session", 1, "journal-g", ref.grinderId, ref.grinderName,
                grinderInstanceId = ref.grinderInstanceId, calibrationRev = ref.calibrationRev).copy(grind = c.str("grind"))
            assertTrue(validEntry(entry))
            assertEquals(x.str("grind"), readJournalEntry(json.encodeToJsonElement(entry))!!.grind)
            assertEquals(entry, readJournalEntry(json.encodeToJsonElement(entry)))
        }
        for (c in v.list("owned")) {
            val archived = c["archived"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
            val list = ins.values.map { if (it.id in archived) it.copy(archived = true) else it }
            assertEquals(c.toString(), c.getValue("expect").jsonArray.map { it.jsonPrimitive.content },
                ownedGrinders(gs, c.getValue("ids").jsonArray.map { it.jsonPrimitive.content }, list))
        }
        for (c in v.list("validation")) {
            val i = readGrinderInstance(c.getValue("instance"))
            val errors = i?.let(::validGrinderInstance)
            when {
                c.getValue("valid").jsonPrimitive.boolean -> assertEquals(c.str("name"), emptyList<String>(), errors)
                c.str("layer") == "schema" -> assertNull(c.str("name"), i)
                else -> assertEquals(c.str("name"), c.getValue("errors").jsonArray.map { it.jsonPrimitive.content }, errors)
            }
        }
        for (c in v.list("merge")) {
            val existing = c.getValue("existing").jsonArray.map { ins.getValue(it.jsonPrimitive.content) }
            val m = mergeGrinderInstances(existing, c.getValue("imported").jsonArray)
            val x = c.getValue("expect").jsonObject
            val name = c.str("name") ?: "merge"
            assertEquals(name, x.getValue("instances").jsonArray.map { json.decodeFromJsonElement<GrinderInstance>(it) }, m.instances)
            assertEquals(name, x.int("rejected"), m.rejected)
            assertEquals(name, x.getValue("legacyCleared").jsonArray.map { it.jsonPrimitive.content }, m.legacyCleared)
            assertEquals(name, x.getValue("conflicts").jsonArray.map { RevConflict(it.jsonObject.str("id")!!, it.jsonObject.int("rev")!!) }, m.conflicts)
            assertEquals(name, x.getValue("remapped").jsonArray.map { it.jsonObject.let { r -> CalibrationRemap(r.str("id")!!, r.int("fromRev")!!, r.int("toRev")!!) } }, m.remapped)
            // Importing the result again changes nothing.
            assertEquals(name, m.instances, mergeGrinderInstances(m.instances, json.encodeToJsonElement(m.instances).jsonArray).instances)
        }
    }

    @Test fun importKeepsBothHistoriesAndRemapsOnlyImportedJournal() {
        val v = vectors("grinder-import.json")
        val old = v.getValue("existing").jsonArray.map { json.decodeFromJsonElement<GrinderInstance>(it) }
        val imported = v.getValue("imported").jsonArray
        val merged = mergeGrinderInstances(old, imported)
        val x = v.getValue("expect").jsonObject
        assertEquals(x.getValue("instances").jsonArray.map { json.decodeFromJsonElement<GrinderInstance>(it) }, merged.instances)
        assertEquals(x.getValue("remapped").jsonArray.map { it.jsonObject.let { r -> CalibrationRemap(r.str("id")!!, r.int("fromRev")!!, r.int("toRev")!!) } }, merged.remapped)
        val existing = v.getValue("existingJournal").jsonArray.map { json.decodeFromJsonElement<JournalEntry>(it) }
        val journal = mergeJournal(existing, v.getValue("journal").jsonArray).entries
        assertEquals(x.getValue("journal").jsonArray.map { json.decodeFromJsonElement<JournalEntry>(it) }.sortedBy { it.id },
            merged.remapJournal(journal, existing.map { it.id }.toSet()).sortedBy { it.id })
        val again = mergeGrinderInstances(merged.instances, imported)
        assertEquals(merged.instances, again.instances)
        assertEquals(merged.remapped, again.remapped)
    }

    @Test fun importLocalWinsKeepsTheLocalCurrentCalibration() {
        val v = vectors("grinder-import.json").getValue("localWins").jsonObject
        val merged = mergeGrinderInstances(v.getValue("existing").jsonArray.map { json.decodeFromJsonElement<GrinderInstance>(it) }, v.getValue("imported").jsonArray)
        val x = v.getValue("expect").jsonObject
        assertEquals(x.getValue("instances").jsonArray.map { json.decodeFromJsonElement<GrinderInstance>(it) }, merged.instances)
        assertEquals(x.getValue("remapped").jsonArray.map { it.jsonObject.let { r -> CalibrationRemap(r.str("id")!!, r.int("fromRev")!!, r.int("toRev")!!) } }, merged.remapped)
        val inst = merged.instances.single()
        assertEquals(x.int("currentRev"), inst.current.rev)
        assertEquals(x.int("nextRev"), recalibrate(inst, 1, null, null, 9).current.rev)
        val c = x.getValue("carry").jsonObject
        val e = c.getValue("expect").jsonObject
        val g = json.parseToJsonElement(File("../../shared/data/grinders.json").readText()).jsonObject.getValue("grinders").jsonArray
            .map { json.decodeFromJsonElement<Grinder>(it) }.first { it.id == inst.model }
        assertEquals(Carry(e.int("step")!!, e.str("label")!!, e.getValue("exact").jsonPrimitive.boolean, e.str("clamped")), carry(g, inst, c.int("fromRev")!!, c.int("step")!!))
    }

    @Test fun observed() {
        val v = vectors("grinder-observed.json")
        val gs = grinders(v)
        val ins = instances(v)
        val beans = v.getValue("beans").jsonArray.map { json.decodeFromJsonElement<Bean>(it) }
        val entries = v.list("entries").map { e ->
            JournalEntry(e.str("id")!!, e.getValue("brewedAt").jsonPrimitive.long, "manual", e.str("recipeId")!!, Txt("r", "r"), e.str("method")!!,
                e.dbl("dose")!!, 250.0, 250.0 / e.dbl("dose")!!, grind = e.str("grind"), rating = e.int("rating"), grinderId = e.str("grinderId"),
                beanId = e.str("beanId"), grinderInstanceId = e.str("grinderInstanceId"), calibrationRev = e.int("calibrationRev"))
        }
        for (c in v.list("cases")) {
            val q = c.getValue("query").jsonObject
            val r = observedRange(gs, ins, beans, entries, ObservedQuery(q.str("grinderId")!!, q.str("instanceId"), q.int("calibrationRev"),
                q.str("method")!!, q.str("recipeId")!!, q.str("beanId")))
            val x = c.getValue("expect").jsonObject
            val name = c.str("name")!!
            assertEquals(name, x.str("level"), r.level)
            assertEquals(name, x.int("n"), r.n)
            if (r.level == null) { assertEquals(name, x.int("needed"), r.needed); assertNull(name, r.lo); continue }
            near(name, x.dbl("median"), r.median); near(name, x.dbl("q1"), r.q1); near(name, x.dbl("q3"), r.q3)
            assertEquals(name, listOf(x.int("lo"), x.int("hi")), listOf(r.lo, r.hi))
            assertEquals(name, x.getValue("labels").jsonArray.map { it.jsonPrimitive.content }, r.labels)
            assertEquals(name, x.getValue("dose").jsonArray.map { it.jsonPrimitive.double }, r.dose)
            assertEquals(name, x.str("confidence"), r.confidence)
            assertEquals(name, x.getValue("entries").jsonArray.map { it.jsonPrimitive.content }, r.entries)
        }
    }

    @Test fun convert() {
        val v = vectors("grinder-convert.json")
        val gs = grinders(v)
        fun cal(o: JsonObject) = o["calibration"]?.let { json.decodeFromJsonElement<Calibration>(it) }
        for (c in v.list("cases")) {
            val from = c.getValue("from").jsonObject
            val to = c.getValue("to").jsonObject
            val r = convertGrind(gs, from.str("grinderId")!!, from.int("step")!!, cal(from), to.str("grinderId")!!, cal(to))
            val x = c.getValue("expect").jsonObject
            val name = c.str("name")!!
            assertEquals(name, x.getValue("reasons").jsonArray.map { it.jsonPrimitive.content }, r.reasons)
            val e = x["result"] as? JsonObject
            if (e == null) { assertNull(name, r.result); continue }
            assertEquals(name, Conversion(e.getValue("um").jsonArray.map { it.jsonPrimitive.long }, e.getValue("steps").jsonArray.map { it.jsonPrimitive.int },
                e.getValue("labels").jsonArray.map { it.jsonPrimitive.content }, e.str("confidence")!!), r.result)
        }
    }

    @Test fun catalogMeasureSemantics() {
        val v = vectors("grinder-semantics.json")
        val gs = json.parseToJsonElement(File("../../shared/data/grinders.json").readText()).jsonObject.getValue("grinders").jsonArray
            .map { json.decodeFromJsonElement<Grinder>(it) }.associateBy { it.id }
        for (c in v.list("notation")) {
            val g = gs.getValue(c.str("id")!!)
            assertEquals(c.str("mechanism"), mechanism(g))
            assertEquals(c.int("maxStep"), maxStep(g))
            for (p in c.list("parse")) assertEquals(p.toString(), p.int("step"), parseSetting(g, p.str("text")))
        }
        for (c in v.list("measure")) assertEquals(c.toString(), c.str("measure"), gs.getValue(c.str("id")!!).measure)
        for (id in v.getValue("dialEstimates").jsonArray.map { it.jsonPrimitive.content }) {
            assertEquals("estimate", gs.getValue(id).basis)
            assertFalse(gs.getValue(id).verified)
        }
        val r = v.getValue("relation").jsonObject
        assertEquals(r.int("targetStep"), stepFor(gs.getValue(r.str("to")!!), umAt(gs.getValue(r.str("from")!!), r.dbl("step")!!)!!)!!.step)
        for ((dir, lang) in listOf("values" to "en", "values-pl" to "pl")) {
            val strings = File("src/main/res/$dir/strings.xml").readText()
            assertTrue(strings.substringAfter("name=\"grind_estimate\">").substringBefore("</string>").contains(v.getValue("copy").jsonObject.str(lang)!!))
            assertTrue(strings.contains(if (lang == "en") "interpolated from recommended grind ranges" else "interpolacja zalecanych zakresów mielenia"))
        }
    }

    @Test fun catalogEntriesAreValid() {
        val raw = json.parseToJsonElement(File("../../shared/data/grinders.json").readText()).jsonObject.getValue("grinders").jsonArray
        for (g in raw) {
            val read = readGrinder(g)
            assertNotNull(g.toString(), read)
            assertEquals(read!!.id, emptyList<String>(), validGrinder(read))
        }
    }

    @Test fun storeRoundTripsAndBacksUpDamage() {
        val v = vectors("grinder-calibration.json")
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val store = GrinderStore(File(dir, "grinders.json"))
        val list = instances(v)
        store.write(list)
        assertEquals(list to false, store.load())
        File(dir, "grinders.json").writeText("[" + json.encodeToString(list.first()) + """,{"id":"bad"}]""")
        assertEquals(listOf(list.first()) to true, store.load())
        assertTrue(dir.listFiles()!!.any { it.name.contains("damaged") })
    }

    @Test fun exportCarriesGrindersAndAnOlderFileHasNone() {
        val list = instances(vectors("grinder-calibration.json"))
        val raw = json.encodeToString(exportFile(emptyList(), emptyList(), emptyList(), grinders = list))
        assertEquals(list, importGrinders(raw, emptyList()).instances)
        assertFalse(json.encodeToString(exportFile(emptyList(), emptyList(), emptyList())).contains("\"grinders\""))
        assertEquals(list, importGrinders("""{"version":1,"recipes":[]}""", list).instances)
        // zeroOffset is never written as null (the schema allows only an integer).
        assertFalse(json.encodeToString(Calibration(1, 1)).contains("zeroOffset"))
    }

    @Test fun adviceReadsThroughTheInstanceAndPinsKeepTheirRevision() {
        val v = vectors("grinder-calibration.json")
        val gs = grinders(v)
        val home = instances(v).first { it.id == "grinder-home" }
        val c40 = gs.first { it.id == "c40" }
        // Zero offset 2: the recipe's 600 µm is reading 22 on this grinder, 20 on the bare model.
        assertEquals(22, grindAdvice(c40, home.current, listOf(600, 600))!!.lo)
        assertEquals(20, grindAdvice(c40, null, listOf(600, 600))!!.lo)
        assertEquals(listOf(600.0, 600.0), grindAdvice(c40, home.current, listOf(600, 600))!!.um)
        // A notation-only grinder gives no setting from µm and no estimate.
        assertNull(grindAdvice(gs.first { it.id == "t-n-lin" }, null, listOf(600, 700)))
        assertEquals(emptyList<Int>(), calibratedSuggestions(listOf(600.0, 700.0), gs.first { it.id == "t-n-lin" }, null))
        val pinned = pinPreferred(home, "v60", 22, 2, 9000)
        assertEquals(listOf(PreferredSetting("v60", 22, 2)), pinned.preferred)
        assertEquals(home.revision + 1, pinned.revision)
        assertEquals(home.calibrations, pinned.calibrations)
        assertTrue(validGrinderInstance(pinned).isEmpty())
        assertEquals(pinned, pinPreferred(pinned, "v60", 22, 2, 9999))
    }

    @Test fun carryClampsAtTheTopOfABoundedDial() {
        // Same numbers as the web vector: Ode Gen 2 reading 30 (the last, "11") moved from offset 0 to 1 stays 30, flagged high.
        val raw = json.parseToJsonElement(File("../../shared/data/grinders.json").readText()).jsonObject.getValue("grinders").jsonArray
        val ode = raw.mapNotNull { readGrinder(it) }.first { it.id == "fellow-ode2" }
        assertEquals(30, maxStep(ode))
        val i = recalibrate(newGrinderInstance("grinder-ode", ode, "Ode", 1, false), 1, null, null, 2)
        assertEquals(Carry(30, "11", true, "high"), carry(ode, i, 1, 30))
        assertEquals(Carry(0, grindLabel(0, ode), true, null), carry(ode, recalibrate(i, 0, null, null, 3), 2, 1))
    }

    @Test fun repeatKeepsThePhysicalGrinderOfASnapshotEntry() {
        val home = instances(vectors("grinder-calibration.json")).first { it.id == "grinder-home" }
        val e = JournalEntry(id = "j1", brewedAt = 1, origin = "manual", recipeId = "r", recipeName = Txt("r", "r"), method = "v60",
            dose = 15.0, water = 250.0, ratio = 16.7, grinderId = home.model, grinderInstanceId = home.id, calibrationRev = 2)
        // The snapshot names the catalog model; the instance is still restored.
        assertEquals(home.id, repeatInstance(e, home.model, listOf(home)))
        assertEquals(home.id, repeatInstance(e, null, listOf(home)))
        assertNull(repeatInstance(e, "fellow-ode2", listOf(home)))
        assertNull(repeatInstance(e, home.model, listOf(home.copy(archived = true))))
        assertNull(repeatInstance(e.copy(grinderInstanceId = null), home.model, listOf(home)))
    }
}
