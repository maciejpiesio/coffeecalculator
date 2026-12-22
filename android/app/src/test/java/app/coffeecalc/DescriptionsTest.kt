package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Descriptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Same file as web/src/lib/descriptions.test.ts; checked against the catalog's real ids. */
class DescriptionsTest {
    private fun read(p: String) = File("../../shared/$p").readText()
    private val catalog = Catalog(read("data/methods.json"), read("data/grinders.json"), read("data/water.json"))
    private val ids = catalog.brew.recipes.map { it.id }.toSet()
    private val d = Descriptions(read("data/recipe-descriptions.json"), ids)

    @Test fun everyCatalogRecipeHasBothLanguages() {
        assertEquals(ids.size, d.size)
        for (id in ids) for (l in listOf("pl", "en")) {
            val t = d.of(id, l)!!
            assertTrue("$id $l", t.length in 21..160 && '\n' !in t && '<' !in t)
        }
        assertFalse(d.of("v60-hoffmann-ultimate", "pl") == d.of("v60-hoffmann-ultimate", "en"))
    }

    @Test fun ownCommunityAndDamagedHaveNone() {
        assertNull(d.of("mine-1", "pl"))
        assertNull(d.of("community-v60-x-3", "en"))
        assertEquals(0, Descriptions("{not json", ids).size)
        assertEquals(0, Descriptions(null, ids).size)
    }

    @Test fun englishIsTheFallback() {
        val one = Descriptions("""{"v60-rao": {"pl": "", "en": "After the bloom."}, "nope": {"pl": "x", "en": "y"}}""", ids)
        assertEquals("After the bloom.", one.of("v60-rao", "pl"))
        assertEquals("an id outside the catalog is dropped", 1, one.size)
    }

    @Test fun theRecipeModelHasNoDescription() =
        assertFalse(read("data/methods.json").contains("\"description\""))
}
