package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64
import java.util.zip.Deflater

/** SHARE-001..005: shared/test-vectors/share-link.json, share-import.json, share-card.json, share-passport.json. Mirrors web share.test.ts. */
class ShareTest {
    private val shared = File("../../shared")
    private val catalog = Catalog(File(shared, "data/methods.json").readText(), File(shared, "data/grinders.json").readText(), File(shared, "data/water.json").readText())
    private val methods = catalog.brew.methods
    private fun vectors(name: String) = json.parseToJsonElement(File(shared, "test-vectors/$name").readText()).jsonObject
    private val JsonElement.str get() = jsonPrimitive.content
    private fun JsonObject.opt(k: String) = (get(k)?.takeUnless { it is JsonNull } as? JsonPrimitive)?.content

    /** Deep equality with null = absent and numbers compared by value (15 = 15.0). */
    private fun same(a: JsonElement?, b: JsonElement?): Boolean {
        val x = a.takeUnless { it is JsonNull }; val y = b.takeUnless { it is JsonNull }
        return when {
            x == null || y == null -> x == null && y == null
            x is JsonObject && y is JsonObject -> (x.keys + y.keys).all { same(x[it], y[it]) }
            x is JsonArray && y is JsonArray -> x.size == y.size && x.indices.all { same(x[it], y[it]) }
            x is JsonPrimitive && y is JsonPrimitive -> if (x.isString || y.isString) x.isString == y.isString && x.content == y.content
                else x.booleanOrNull?.let { it == y.booleanOrNull } ?: (x.doubleOrNull == y.doubleOrNull)
            else -> false
        }
    }
    private fun doc(e: JsonElement) = json.decodeFromJsonElement(ShareDoc.serializer(), e)

    @Test fun constants() {
        val c = vectors("share-link.json").getValue("constants").jsonObject
        assertEquals(SHARE_BASE, c.getValue("base").str)
        assertEquals(SHARE_ENVELOPE, c.getValue("envelope").jsonPrimitive.int)
        assertEquals(SHARE_DOCUMENT, c.getValue("document").jsonPrimitive.int)
        assertEquals(SHARE_LINK_BUDGET, c.getValue("budget").jsonPrimitive.int)
        assertEquals(MAX_FRAGMENT, c.getValue("maxFragment").jsonPrimitive.int)
        assertEquals(MAX_JSON, c.getValue("maxJson").jsonPrimitive.int)
        assertEquals(MAX_NAME, c.getValue("maxName").jsonPrimitive.int)
        assertEquals(MAX_TEXT, c.getValue("maxText").jsonPrimitive.int)
        assertEquals(MAX_STEPS, c.getValue("maxSteps").jsonPrimitive.int)
        val card = vectors("share-card.json")
        assertEquals(card.getValue("fields").jsonArray.map { it.str }, SHARE_FIELDS)
        assertEquals(card.getValue("defaultOff").jsonArray.map { it.str }.toSet(), SHARE_DEFAULT_OFF)
        for (f in ShareFormat.entries) {
            val v = card.getValue("formats").jsonObject.getValue(f.id).jsonObject
            assertEquals(f.id, v.getValue("width").jsonPrimitive.int, f.width)
            assertEquals(f.id, v.getValue("height").jsonPrimitive.int, f.height)
            assertEquals(f.id, v.getValue("maxRows").jsonPrimitive.int, f.maxRows)
            assertEquals(f.id, v["safeTop"]?.jsonPrimitive?.int ?: 0, f.safeTop)
        }
    }

    @Test fun decode() {
        for (c in vectors("share-link.json").getValue("decode").jsonArray.map { it.jsonObject }) {
            val name = c.getValue("name").str
            val got = readShare(c.getValue("url").str, methods)
            assertEquals(name, c.getValue("outcome").str, got.outcome)
            assertEquals(name, c["reason"]?.str, got.reason)
            assertEquals(name, c["version"]?.jsonPrimitive?.int, got.version)
            if (got.outcome == "ok") {
                assertTrue("$name: ${got.json}", same(c["doc"], got.json))
                assertNotNull(name, got.doc)
            } else assertNull(name, got.doc)
        }
    }

    @Test fun encodeRoundTrip() {
        for (c in vectors("share-link.json").getValue("encode").jsonArray.map { it.jsonObject }) {
            val name = c.getValue("name").str
            val link = shareLink(doc(c.getValue("doc")))
            assertTrue(name, link.url.startsWith("$SHARE_BASE#1z."))
            assertEquals(name, c.getValue("fits").jsonPrimitive.boolean, link.fits)
            assertEquals(name, link.url.length <= SHARE_LINK_BUDGET, link.fits)
            if (!link.fits) continue // never handed out; past MAX_FRAGMENT a reader refuses it anyway
            val back = readShare(link.url, methods)
            assertEquals(name, "ok", back.outcome)
            assertTrue(name, same(c["doc"], back.json))
            assertEquals(name, doc(c.getValue("doc")), back.doc)
        }
    }

    @Test fun inflateStopsAtTheLimit() {
        // 70 kB of one byte compresses to a few hundred bytes; the reader refuses it without inflating it all.
        val raw = """{"v":1,"kind":"recipe","x":"${"a".repeat(70_000)}"}""".toByteArray()
        val d = Deflater(9, true).apply { setInput(raw); finish() }
        val buf = ByteArray(100_000); val n = d.deflate(buf); d.end()
        val url = "$SHARE_BASE#1z." + Base64.getUrlEncoder().withoutPadding().encodeToString(buf.copyOf(n))
        assertEquals("too-large", readShare(url, methods).outcome)
        val plain = "$SHARE_BASE#1j." + Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
        assertEquals("too-large", readShare(plain, methods).outcome)
    }

    @Test fun resolution() {
        val v = vectors("share-import.json")
        val own = v.getValue("own").jsonArray.map { json.decodeFromJsonElement(Recipe.serializer(), it) }
        for (c in v.getValue("cases").jsonArray.map { it.jsonObject }) {
            val name = c.getValue("name").str
            val read = readShare(shareLink(doc(c.getValue("doc"))).url, methods)
            assertEquals(name, "ok", read.outcome)
            val d = read.doc!!
            val mine = c["own"]?.jsonArray?.map { json.decodeFromJsonElement(Recipe.serializer(), it) } ?: own
            val got = resolveShare(d, mine, catalog.brew.recipes)
            assertEquals(name, c.getValue("match").str, got.match)
            assertEquals(name, c.opt("id"), got.id)
            if ("basedOn" in c) assertEquals(name, c.opt("basedOn"), got.basedOn)
            c["saved"]?.let { expect ->
                val saved = savedRecipe(d)
                assertTrue(name, saved.id.startsWith("mine-") && saved.id.length > 10 && !saved.verified && saved.verification == null)
                assertTrue(name, saved.valid(methods))
                val gotJson = json.encodeToJsonElement(Recipe.serializer(), saved).jsonObject
                assertTrue("$name: $gotJson", same(JsonObject(expect.jsonObject - "id"), JsonObject(gotJson - "id")))
                assertTrue(name, savedRecipe(d).id != saved.id) // a second Save makes a second recipe
            }
        }
    }

    private fun cards() = vectors("share-card.json").getValue("cases").jsonArray.map { it.jsonObject }
    private fun card(c: JsonObject): ShareCard = shareRows(doc(c.getValue("doc")), c.getValue("fields").jsonArray.map { it.str }.toSet(), c.getValue("lang").str,
        if (c.getValue("units").str == "imperial") Units.IMPERIAL else Units.METRIC, methods)

    @Test fun cardRows() {
        for (c in cards()) {
            val name = c.getValue("name").str
            val got = card(c)
            val e = c.getValue("expect").jsonObject
            assertEquals(name, e.getValue("title").str, got.title)
            assertEquals(name, e.getValue("subtitle").str, got.subtitle)
            assertEquals(name, e.getValue("rows").jsonArray.map { r -> r.jsonObject.let { ShareRow(it.getValue("key").str, it.getValue("label").str, it.getValue("value").str) } }, got.rows)
            assertEquals(name, e.getValue("brand").jsonPrimitive.boolean, got.brand)
            for ((f, fits) in c.getValue("fits").jsonObject) assertEquals("$name $f", fits.jsonPrimitive.boolean, got.fits(ShareFormat.entries.first { it.id == f }))
        }
    }

    @Test fun passport() {
        val byName = cards().associateBy { it.getValue("name").str }
        for (c in vectors("share-passport.json").getValue("cases").jsonArray.map { it.jsonObject }) {
            val name = c.getValue("name").str
            val source = byName.getValue(c.getValue("case").str)
            val vectorLink = c.opt("link")
            // The vector's link is its generator's own deflate output: compare with this platform's link of the same document.
            val link = vectorLink?.let { shareLink(doc(source.getValue("doc"))).url }
            val expect = c.getValue("expect").str.let { if (vectorLink != null) it.replace(vectorLink, link!!) else it }
            assertEquals(name, expect, passportText(card(source), source.getValue("lang").str, link))
            if (vectorLink != null) assertTrue(name, same(readShare(vectorLink, methods).json, readShare(link!!, methods).json))
        }
    }

    @Test fun roasterFileImportsAsKindRoaster() {
        val raw = File("../../docs/sharing/roaster-example.json").readText()
        val read = readRoasterFile(raw, methods)!!
        assertEquals("ok", read.outcome)
        assertEquals("roaster", read.doc!!.kind)
        assertNull(readRoasterFile("""{"version":1,"recipes":[]}""", methods))
        val bean = read.doc!!.roaster!!.bean("bean-x")
        assertTrue(validBean(bean))
        assertEquals("Palarnia Przykładowa", bean.roaster)
        assertEquals("newer", readRoasterFile(raw.replace("\"version\": 1", "\"version\": 2"), methods)!!.outcome)
    }

    @Test fun privacyFieldsDecideTheParts() {
        val entry = vectors("share-card.json").getValue("cases").jsonArray.first().jsonObject.getValue("doc").let(::doc).snapshot!!
        val parts = ShareParts("Kenia", "Palarnia", "c40", "Comandante C40", "22", ShareWater("holy-water", "Holy Water", 62.0, 23.0), 4, listOf("balanced"), "prywatna notatka")
        val none = brewDoc(entry, "v60-hoffmann-ultimate", parts, SHARE_DEFAULT_FIELDS - PRIVACY_FIELDS)
        assertNull(none.coffee); assertNull(none.grinder); assertNull(none.water); assertNull(none.result)
        assertNull(none.snapshot!!.bean); assertNull(none.snapshot!!.grinder)
        assertEquals("v60-hoffmann-ultimate", none.snapshot!!.recipe.id)
        val defaults = brewDoc(entry, null, parts, shareFieldsOnOpen(SHARE_FIELDS.toSet()))
        assertNull("note is off on open", defaults.result!!.note)
        assertEquals("shared", defaults.snapshot!!.recipe.id)
        assertEquals("ok", readShare(shareLink(defaults).url, methods).outcome)
        val text = json.encodeToJsonElement(ShareDoc.serializer(), defaults).withoutNulls().toString()
        for (secret in listOf("brewedAt", "beanId", "actualSec", "price", "stock", "grinderInstanceId", "submittedBy")) assertTrue(secret, secret !in text)
    }

    @Test fun cardFileNames() {
        assertEquals("dial-zazolc-gesla-jazn-portrait.png", cardFileName("Zażółć gęślą jaźń", ShareFormat.PORTRAIT))
        assertEquals("dial-kenia-kiambu-aa-story.png", cardFileName("Kenia Kiambu AA", ShareFormat.STORY))
        assertTrue(cardFileName("x".repeat(80), ShareFormat.SQUARE).length <= "dial-".length + 40 + "-square.png".length)
    }

    // ---------- 1.18.0 review: card layout and privacy of outputs (mirrors web card.test.ts) ----------

    private val measure: CardMeasure = { t, _, size, _ -> t.codePointCount(0, t.length) * size * 0.56f }

    @Test fun everyVectorCaseLaysOutWithinItsFormatExactlyWhenItFits() {
        for (c in cards()) for ((f, fits) in c.getValue("fits").jsonObject)
            assertEquals("${c.getValue("name").str} $f", !fits.jsonPrimitive.boolean, layoutCard(card(c), ShareFormat.entries.first { it.id == f }, measure).overflow)
    }

    @Test fun longTitleStepsDownAndEndsWithEllipsis() {
        val titles = layoutCard(ShareCard("Zażółć gęślą jaźń ".repeat(20), "", emptyList(), false), ShareFormat.PORTRAIT, measure).texts.filter { it.weight == 800 }
        assertEquals(3, titles.size)
        assertEquals(72f, titles[0].size)
        assertTrue(titles[2].text.endsWith("…"))
    }

    @Test fun longValueWrapsToTwoLinesAndTwoRows() {
        val m = ShareCard("X", "", listOf(ShareRow("grinder", "Młynek", "Comandante C40 · " + "bardzo długie ustawienie ".repeat(3))), false)
        val l = layoutCard(m, ShareFormat.STORY, measure)
        val values = l.texts.filter { it.weight == 700 }
        assertEquals(2, values.size)
        assertEquals(Math.round(values[0].size * 64f / 56f).toFloat(), values[1].y - values[0].y, 1e-3f)
        assertEquals(values[0].y, l.texts.first { it.text == "Młynek" }.y, 1e-3f)
    }

    /** P2: within the row count but wrapped rows, a long title and the footer do not fit: the format is not offered. */
    @Test fun rowCountFitsButMeasuredLayoutOverflows() {
        val long = "bardzo długie ustawienie młynka ".repeat(3)
        val m = ShareCard("Zażółć gęślą jaźń ".repeat(6), "Podtytuł", List(6) { ShareRow("setting", "Mielenie", long) }, true)
        assertTrue(m.fits(ShareFormat.SQUARE))
        assertTrue(layoutCard(m, ShareFormat.SQUARE, measure).overflow)
        // Every drawn element of a layout that does not overflow stays above the footer.
        val ok = layoutCard(m.copy(rows = m.rows.take(2)), ShareFormat.STORY, measure)
        assertTrue(!ok.overflow)
        assertTrue(ok.texts.filter { it.text != "Dial" && it.text != "coffee.piesio.cloud" }.all { it.y <= ShareFormat.STORY.height - 240f - 48f })
    }

    /** P1: an image made for one card is never handed out for another (a field deselected while rendering). */
    @Test fun stampedOutputOnlyForItsInputs() {
        val with = ShareCard("Kenia", "", listOf(ShareRow("note", "Notatka", "prywatna")), false)
        val without = with.copy(rows = emptyList())
        val img = Stamped(listOf(with, ShareFormat.PORTRAIT, false, "swiss"), "bitmap")
        assertEquals("bitmap", img.valueFor(listOf(with, ShareFormat.PORTRAIT, false, "swiss")))
        assertNull(img.valueFor(listOf(without, ShareFormat.PORTRAIT, false, "swiss")))
        assertNull(img.valueFor(listOf(with, ShareFormat.SQUARE, false, "swiss")))
        assertNull(img.valueFor(listOf(with, ShareFormat.PORTRAIT, true, "swiss")))
    }

    /** P1 (link): the link is made from the current document, so a deselected note or coffee is never in it. */
    @Test fun linkFollowsDeselectedFields() {
        val entry = vectors("share-card.json").getValue("cases").jsonArray.first().jsonObject.getValue("doc").let(::doc).snapshot!!
        val parts = ShareParts("Kenia", "Palarnia", "c40", "Comandante C40", "22", null, 4, listOf("balanced"), "prywatna notatka")
        val all = SHARE_FIELDS.toSet()
        val before = readShare(shareLink(brewDoc(entry, null, parts, all)).url, methods).doc!!
        assertEquals("prywatna notatka", before.result!!.note)
        val after = readShare(shareLink(brewDoc(entry, null, parts, all - "note" - "coffee")).url, methods).doc!!
        assertNull(after.result?.note)
        assertNull(after.coffee?.name) // roaster is its own field
        assertNull(after.snapshot!!.bean)
    }
}
