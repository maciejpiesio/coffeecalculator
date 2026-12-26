package app.coffeecalc

import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Units
import app.coffeecalc.ui.invertedWarning
import app.coffeecalc.ui.recipeParameterLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.Locale

class RecipeScreenTest {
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
}
