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
            val best = NextChange("grind", -3, "best", 5)
            val twenty = sample.copy(grind = "20 klików", grinderId = "c40")
            assertEquals("Wróć do 17 klików z najlepszego parzenia (5/5)", nextChangeText(twenty, best, grinder, Units.METRIC, "pl"))
            assertEquals("Go back to 17 clicks from your best brew (5/5)", nextChangeText(twenty, best, grinder, Units.METRIC, "en"))
            assertEquals("17 klików", twenty.repeatGrindFor(listOf(grinder), "c40", best, "pl", beanPicked = false))
            assertTrue(nextChangeText(sample.copy(grind = null), NextChange("grind", 1, "bitter"), null, Units.METRIC, "en").endsWith("the setting used"))
            assertEquals("Stronger: 1:5 → 1:4.5", nextChangeText(sample.copy(ratio = 5.0), NextChange("ratio", -0.5, "weak"), null, Units.METRIC, "en"))
            assertEquals("Gorzka i za szybko, temperatury nie da się obniżyć: zmiel o 1 klik grubiej niż 20 klików", nextChangeText(sample.copy(grind = "20 klików"), NextChange("grind", 1, "bitterFastCool"), grinder, Units.METRIC, "pl"))
            assertEquals("Bitter and fast, the temperature cannot go lower: grind 1 click coarser than 22 clicks", nextChangeText(sample, NextChange("grind", 1, "bitterFastCool"), grinder, Units.METRIC, "en"))
            assertEquals("The grinder is at the end of its range: change the temperature by +3.6°F", nextChangeText(sample, NextChange("temp", 2, "grindLimit"), grinder, Units.IMPERIAL, "en"))
            assertEquals("The grinder is at the end of its range: change the temperature by +2°C", nextChangeText(sample, NextChange("temp", 2, "grindLimit"), grinder, Units.METRIC, "en"))
            assertEquals("Młynek jest na skraju zakresu: zmień temperaturę o −2°C", nextChangeText(sample, NextChange("temp", -2, "grindLimit"), grinder, Units.METRIC, "pl"))
            assertEquals("This change would leave the safe range; keep the settings or change them by hand", nextChangeText(sample, NextChange("none", 0, "atLimit"), null, Units.METRIC, "en"))
            assertEquals("W tej metodzie moc zmienia się dawką lub rozcieńczeniem, nie proporcją", nextChangeText(sample, NextChange("none", 0, "notAdjustable"), null, Units.METRIC, "pl"))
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

    @Test fun comparisonShowsSeparateDilutionMasses() {
        val v = json.parseToJsonElement(File("../../shared/test-vectors/comparison.json").readText()).jsonObject
        val source = json.decodeFromJsonElement<JournalEntry>(v.getValue("base").jsonObject.getValue("source"))
        val s = source.brewSnapshot!!
        val entry = source.copy(brewSnapshot = s.copy(recipe = s.recipe.copy(bypass = 10.0, ice = 20.0)))
        assertEquals("0 g", comparisonValue("bypass", source, emptyList(), Units.METRIC, "en"))
        assertEquals("10 g", comparisonValue("bypass", entry, emptyList(), Units.METRIC, "en"))
        assertEquals("20 g", comparisonValue("ice", entry, emptyList(), Units.METRIC, "en"))
        assertEquals("—", comparisonValue("ice", entry.copy(brewSnapshot = null), emptyList(), Units.METRIC, "en"))
    }

    @Test fun repeatRatioTextRoundsWithoutChangingThePlan() {
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        val recipe = Catalog(read("methods"), read("grinders"), read("water")).brew.recipes.first()
        val e = sample.copy(dose = 22.0, water = 80.0, ratio = 80.0 / 22)
        val restored = e.restoreBrew().ratio
        assertEquals(e.ratio, ratioShown(recipe, restored), 0.0)
        val old = Locale.getDefault()
        try {
            for ((locale, text) in listOf(Locale.US to "3.6", Locale.forLanguageTag("pl") to "3,6")) {
                Locale.setDefault(locale)
                val shown = num(ratioShown(recipe, restored), 1)
                assertEquals(text, shown)
                assertEquals("1:$text", comparisonValue("ratio", e, emptyList(), Units.METRIC, locale.language))
                assertEquals(e.ratio, ratioInUse(recipe, shown, false, restored), 0.0)
                assertEquals(restored, ratioToKeep(shown, false, restored))
                assertEquals(3.6, ratioInUse(recipe, shown, true, restored), 0.0)
            }
        } finally { Locale.setDefault(old) }
    }

    @Test fun repeatGrindReachesTheTimedSessionJournalAndIsDroppedAfterABeanPick() {
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        val catalog = Catalog(read("methods"), read("grinders"), read("water"))
        val grinders = catalog.grind.grinders
        val finer = NextChange("grind", -1, "sour")
        val e = sample.copy(grind = "20 klików", grinderId = "c40", grinderName = "Comandante C40", beanId = "bean-a", bean = "A")
        val target = e.repeatGrindFor(grinders, "c40", finer, "pl", beanPicked = false)
        assertEquals("19 klików", target)
        assertEquals("20 klików", e.repeatGrindFor(grinders, "c40", null, "pl", beanPicked = false))
        // Another bean's best brew replaces the repeat: bean A's grind never reaches bean B.
        assertNull(e.repeatGrindFor(grinders, "c40", finer, "pl", beanPicked = true))
        assertNull(e.repeatGrindFor(grinders, grinders.first { it.id != "c40" }.id, finer, "pl", beanPicked = false))
        // The timed session carries the same grind into its journal snapshot, also after process death.
        val recipe = catalog.brew.recipes.first()
        val session = Session.begin(recipe, 0, "repeat").copy(brewGrinder = "c40", brewGrind = target).finish(1000)
        val recovered = json.decodeFromString<Session>(json.encodeToString(session))
        assertEquals(target, recovered.journalSnapshot(200.0, 0).grind)
        assertNull(Session.begin(recipe, 0, "plain").finish(1000).journalSnapshot(200.0, 0).grind)
    }

    @Test fun repeatGrindUsesLinearAndDialStepsAndPreservesUnknownText() {
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        val grinders = Catalog(read("methods"), read("grinders"), read("water")).grind.grinders
        val c40 = grinders.first { it.id == "c40" }
        val finer = NextChange("grind", -1, "sour")
        val e = sample.copy(grind = "20 klików")
        assertEquals("20 klików", e.repeatGrind(c40, l = "pl"))
        assertEquals("19 klików", e.repeatGrind(c40, finer, "pl"))
        assertEquals("19 clicks", e.repeatGrind(c40, finer, "en"))
        assertEquals("0 clicks", e.copy(grind = "0").repeatGrind(c40, finer, "en"))
        assertEquals("fine", e.copy(grind = "fine").repeatGrind(c40, finer, "en"))
        assertNull(e.copy(grind = null).repeatGrind(c40, finer, "en"))
        assertEquals(e.grind, e.repeatGrind(null, finer, "en"))
        for (dial in grinders.filter { it.firstUm != null }) {
            val entry = e.copy(grind = "${grindLabel(5, dial)} ${dial.unit.en}")
            assertEquals("${grindLabel(4, dial)} ${dial.unit.en}", entry.repeatGrind(dial, finer, "en"))
        }
    }

    @Test fun repeatGrindMatchesEverySharedVector() {
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        val grinders = Catalog(read("methods"), read("grinders"), read("water")).grind.grinders
        val cases = Json.parseToJsonElement(File("../../shared/test-vectors/repeat-grind.json").readText())
            .jsonObject.getValue("cases").jsonArray
        for (case in cases) {
            val c = case.jsonObject
            val grinder = grinders.firstOrNull { it.id == c.getValue("grinderId").jsonPrimitive.content }
            val entry = sample.copy(grind = c.getValue("grind").jsonPrimitive.contentOrNull)
            val change = NextChange("grind", c.getValue("delta").jsonPrimitive.double, "sour")
            assertEquals(case.toString(), c.getValue("expect").jsonPrimitive.contentOrNull,
                entry.repeatGrind(grinder, change, c.getValue("lang").jsonPrimitive.content))
        }
        val c40 = grinders.first { it.id == "c40" }
        assertEquals("19 clicks", sample.copy(grind = " 20\tclicks ")
            .repeatGrind(c40, NextChange("grind", -1, "sour"), "en"))
    }

    @Test fun comparisonLabelsDoNotReuseOptionalFormHints() {
        assertEquals(R.string.coffee, comparisonLabel("bean"))
        assertEquals(R.string.grinder, comparisonLabel("grinder"))
        assertEquals(R.string.grind, comparisonLabel("grind"))
        assertEquals(R.string.time, comparisonLabel("actualSec"))
        assertEquals(R.string.journal_rating_short, comparisonLabel("rating"))
        assertEquals(R.string.journal_taste_short, comparisonLabel("taste"))
    }
}
