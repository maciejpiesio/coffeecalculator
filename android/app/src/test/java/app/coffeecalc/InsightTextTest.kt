package app.coffeecalc

import app.coffeecalc.domain.*
import app.coffeecalc.ui.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Locale

class InsightTextTest {
    private val sample = JournalEntry("j", 1, "manual", "v60", Txt("V60", "V60"), "v60", 15.0, 240.0, 16.0,
        tempC = 96.0, grind = "22 clicks", taste = listOf("sour"))

    @Test fun suggestionSentencesNameTheActualChangeInBothLanguages() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            fun read(name: String) = File("../../shared/data/$name.json").readText()
            val grinder = Catalog(read("methods"), read("grinders"), read("water")).grind.grinders.first { it.id == "c40" }
            assertEquals("Grind 1 click finer than 22 clicks", nextChangeText(sample, NextChange("grind", -1, "sour"), grinder, Units.METRIC, "en"))
            assertEquals("Grind 1 step finer than 22 clicks", nextChangeText(sample, NextChange("grind", -1, "sour"), null, Units.METRIC, "en"))
            assertEquals("Podnieś temperaturę o 2°C (96 → 98°C)", nextChangeText(sample, NextChange("temp", 2, "sourSlow"), null, Units.METRIC, "pl"))
            assertEquals("Stronger: 1:16 → 1:15", nextChangeText(sample, NextChange("ratio", -1, "weak"), null, Units.METRIC, "en"))
            assertEquals("Zostaw tak samo", nextChangeText(sample, NextChange("keep", 0, "balanced"), null, Units.METRIC, "pl"))
            assertEquals("Add taste to get a suggestion", nextChangeText(sample, NextChange("none", 0, "noTaste"), null, Units.METRIC, "en"))
            assertTrue(nextChangeText(sample, NextChange("none", 0, "mixed"), null, Units.METRIC, "pl").contains("równomierność"))
            assertTrue(nextChangeText(sample, NextChange("temp", -2, "switchLever"), null, Units.METRIC, "en").startsWith("The previous change did not help; lower"))
            assertTrue(nextChangeText(sample.copy(grind = null), NextChange("grind", 1, "bitter"), null, Units.METRIC, "en").endsWith("the setting used"))
        } finally { Locale.setDefault(previous) }
    }

    @Test fun comparisonFormatsUnitsBeanNamesTasteNamesAndMissingValues() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("15 g", comparisonValue("dose", sample, emptyList(), Units.METRIC, "en"))
            assertEquals("205 °F", comparisonValue("tempC", sample, emptyList(), Units.IMPERIAL, "en"))
            assertEquals("Kwaśne", comparisonValue("taste", sample, emptyList(), Units.METRIC, "pl"))
            assertEquals("—", comparisonValue("rating", sample, emptyList(), Units.METRIC, "en"))
            assertEquals("Kenya", comparisonValue("bean", sample.copy(beanId = "bean-k", bean = "Kenya"), emptyList(), Units.METRIC, "en"))
            assertEquals("No changes", comparisonSummary(0, false, "en"))
            assertEquals("7 bez zmian", comparisonSummary(3, true, "pl"))
        } finally { Locale.setDefault(old) }
    }
}
