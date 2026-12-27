package app.coffeecalc

import app.coffeecalc.domain.*
import app.coffeecalc.ui.*
import org.junit.Assert.*
import org.junit.Test

/** 1.19.0 review: custom-range date picker round trip; pair comparisons show outcomes only under Outcome. */
class Review1190Test {
    private val a = JournalEntry("a", 1, "manual", "v60", Txt("V60", "V60"), "v60", 15.0, 240.0, 16.0,
        tempC = 96.0, grind = "22", taste = listOf("sour"), rating = 3, actualSec = 180)

    @Test fun pickerDateRoundTrips() {
        assertEquals("2026-03-29", pickerDate(pickerMillis("2026-03-29")!!))
        assertEquals("1969-12-31", pickerDate(-1))
        assertNull(pickerMillis("2026-13-01"))
        assertNull(pickerMillis(""))
    }

    @Test fun pairTableLeavesOutcomesOut() {
        val b = a.copy(id = "b", tempC = 94.0, taste = listOf("bitter"), rating = 4, actualSec = 200)
        assertEquals(listOf("tempC", "actualSec", "rating", "taste"), tableChanges(a, b).map { it.field })
        assertEquals(listOf("tempC"), tableChanges(a, b, OUTCOME_FIELDS).map { it.field })
        assertEquals(setOf("actualSec", "rating", "taste"), comparePair(a, b, emptyList()).outcomes.map { it.field }.toSet())
    }
}
