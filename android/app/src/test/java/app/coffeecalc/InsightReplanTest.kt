package app.coffeecalc

import app.coffeecalc.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Codex review 1.12.2 round 2: ratio validity uses the water the snapshot replan produces; Repeat keeps a snapshot's absent bean. */
class InsightReplanTest {
    private val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
    private val oxo = catalog.brew.recipes.first { it.id == "oxo-hot-concentrate" }
    private val method = catalog.method("oxo")

    private fun entry(mode: Mode, value: Double): JournalEntry {
        val plan = planBrew(oxo, mode, value, 8.0, method.absorption, catalog.brew.methods)
        assertTrue(plan.ok)
        val snap = BrewSnapshot.capture(oxo, plan, 8.0, mode, value, method, null, null, null)
        assertEquals(20.0, snap.recipe.dose, 1e-9); assertEquals(160.0, snap.recipe.water, 1e-9); assertEquals(130, snap.cup)
        return snap.journal("manual", 1000, "journal-x").copy(taste = listOf("weak"))
    }

    @Test fun beverageModeRatioDownThatOverflowsIsAtLimit() {
        val e = entry(Mode.BEVERAGE, 130.0)
        // Cup fixed at 130 g, ratio 7.5: dose rises and water ≈ 163 g > maxWater 160.
        assertTrue(e.brewSnapshot!!.replan(oxo, Mode.BEVERAGE, 130.0, 7.5).recipe.water > 160)
        assertEquals(NextChange("none", 0, "atLimit"), nextChange(e, emptyList(), e.brewSnapshot!!.recipe))
    }

    @Test fun waterModeRatioDownStaysValid() {
        val e = entry(Mode.WATER, 160.0)
        assertEquals(NextChange("ratio", -0.5, "weak"), nextChange(e, emptyList(), e.brewSnapshot!!.recipe))
    }

    @Test fun repeatKeepsTheSnapshotsAbsentBean() {
        val e = entry(Mode.DOSE, 20.0).copy(beanId = "bean-later", bean = "Later")
        assertNull(repeatBeanId(e.brewSnapshot, e))
        assertEquals("bean-later", repeatBeanId(null, e))
        val withBean = e.brewSnapshot!!.copy(bean = SnapBean("bean-start", "Start"))
        assertEquals("bean-start", repeatBeanId(withBean, e))
    }
}
