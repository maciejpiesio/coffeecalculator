package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.SnapGrinder
import app.coffeecalc.domain.Units
import app.coffeecalc.ui.capturedGrinder
import app.coffeecalc.ui.invertedWarning
import app.coffeecalc.ui.recipeParameterLine
import app.coffeecalc.ui.showGrinderPicker
import app.coffeecalc.ui.suggestionApplies
import app.coffeecalc.domain.Last
import app.coffeecalc.domain.Mode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.Locale

class RecipeScreenTest {
    // Codex review 3: a ratio suggestion stays recorded only while the preview's mode, value and ratio are on screen.
    @Test fun suggestionDropsOnAnyRatioOrMassEdit() {
        val preview = Last("v60", "dose", 15.0, 17.0) // "Brew again with this change": 16 → 17
        assertTrue(suggestionApplies(preview, false, Mode.DOSE, 15.0, false))
        // The user types the original ratio back (or any ratio): dropped.
        assertFalse(suggestionApplies(preview, false, Mode.DOSE, 15.0, true))
        // A dial edit, even back to the same grams: dropped.
        assertFalse(suggestionApplies(preview, true, Mode.DOSE, 15.0, false))
        assertFalse(suggestionApplies(preview, false, Mode.DOSE, 16.0, false))
        assertFalse(suggestionApplies(preview, false, Mode.WATER, 15.0, false))
        assertFalse(suggestionApplies(null, false, Mode.DOSE, 15.0, false))
    }

    @Test fun warningIsOnlyForInvertedRecipes() {
        assertEquals(R.string.inverted_warning, invertedWarning(true))
        assertNull(invertedWarning(false))
        assertNull(invertedWarning(null))
        fun read(name: String) = File("../../shared/data/$name.json").readText()
        val catalog = Catalog(read("methods"), read("grinders"), read("water"))
        assertEquals(4, catalog.brew.recipes.count { invertedWarning(it.inverted) != null })
    }

    @Test fun parameterLineUsesCurrentWaterUnitsAndLabel() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("80 g wody · 99 °C · 0:40", recipeParameterLine(80.0, 99.0, 40, Units.METRIC, "wody"))
            assertEquals("36 g yield · 93 °C · 0:28", recipeParameterLine(36.0, 93.0, 28, Units.METRIC, "yield"))
            assertEquals("2.82 oz water · 210 °F · 0:40", recipeParameterLine(80.0, 99.0, 40, Units.IMPERIAL, "water"))
            assertEquals("160 g water · 99 °C · 0:40", recipeParameterLine(160.0, 99.0, 40, Units.METRIC, "water"))
            assertEquals("— water · 99 °C · 0:40", recipeParameterLine(null, 99.0, 40, Units.METRIC, "water"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    // Codex review 1.12.2 (1): a bean pick drops the shown setting; the capture keeps the grinder but not the old setting.
    @Test fun capturedGrinderRecordsShownSetting() {
        val recorded = SnapGrinder("gone-grinder", "Old grinder", "18")
        assertEquals(SnapGrinder("gone-grinder", "Old grinder", null), capturedGrinder(recorded, true, "gone-grinder", null, null))
        assertEquals(recorded, capturedGrinder(recorded, true, "gone-grinder", null, "18"))
        assertEquals(SnapGrinder("gone-grinder", "Old grinder", "19"), capturedGrinder(recorded, true, "gone-grinder", null, "19"))
        assertNull(capturedGrinder(null, true, "", null, null))
    }

    // (2): a bean whose best brew restores another grinder wins over the recorded one; so does a manual pick.
    @Test fun restoredOrPickedGrinderReplacesRecorded() {
        val recorded = SnapGrinder("c40", "Comandante C40", "18")
        assertEquals(SnapGrinder("k6", "KINGrinder K6", null), capturedGrinder(recorded, true, "k6", "KINGrinder K6", null))
        assertEquals(SnapGrinder("c40", "Comandante C40", "20"), capturedGrinder(null, false, "c40", "Comandante C40", "20"))
    }

    // (3): one owned grinder other than the recorded one is enough to substitute it in a snapshot preview.
    @Test fun grinderPickerInSnapshotPreview() {
        assertTrue(showGrinderPicker(listOf("k6"), true, "gone-grinder"))
        assertTrue(showGrinderPicker(listOf("k6"), true, ""))
        assertFalse(showGrinderPicker(listOf("c40"), true, "c40"))
        assertFalse(showGrinderPicker(listOf("c40"), false, "c40"))
        assertFalse(showGrinderPicker(listOf("k6"), false, ""))
        assertTrue(showGrinderPicker(listOf("c40", "k6"), false, null))
        assertFalse(showGrinderPicker(emptyList(), true, "c40"))
    }
}
