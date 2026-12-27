package app.coffeecalc.domain

/**
 * The numbers a recipe row shows in a list, chosen in Settings. Mirrors web/src/lib/listline.ts;
 * vectors in shared/test-vectors/list-fields.json. Values are the base recipe's, never a scaled brew.
 */
enum class ListField { DOSE, WATER, BEVERAGE, RATIO, TIME, GRIND;
    val id get() = name.lowercase()
    val mass get() = this == DOSE || this == WATER || this == BEVERAGE
    companion object {
        val DEFAULT = setOf(DOSE, WATER, RATIO, TIME)
        fun of(id: String) = entries.firstOrNull { it.id == id }
    }
}

/** [value]: grams, ratio, seconds or the first grinder step; [to]: the last grinder step. Masses get a name when more than one shows. */
data class ListPart(val field: ListField, val value: Double, val to: Int? = null, val labeled: Boolean = false)

/** In the canonical order; the cup is skipped for yield-based (espresso) recipes, where it equals the yield; grind needs a grinder. */
fun listParts(r: Recipe, fields: Set<ListField>, absorption: Double, yieldBased: Boolean, grinder: Grinder?): List<ListPart> {
    val on = ListField.entries.filter { it in fields && !(it == ListField.BEVERAGE && yieldBased) && !(it == ListField.GRIND && (grinder == null || notationOnly(grinder))) }
    val labeled = on.count { it.mass } > 1
    return on.map { f ->
        when (f) {
            ListField.DOSE -> ListPart(f, r.dose, labeled = labeled)
            ListField.WATER -> ListPart(f, r.water, labeled = labeled)
            ListField.BEVERAGE -> ListPart(f, brewCup(r, Mode.DOSE, r.dose, r.ratio, absorption).beverage, labeled = labeled)
            ListField.RATIO -> ListPart(f, r.ratio)
            ListField.TIME -> ListPart(f, r.timeSec.toDouble())
            ListField.GRIND -> ListPart(f, grindSetting(r.grindUm[0].toDouble(), grinder!!)!!.toDouble(), grindSetting(r.grindUm[1].toDouble(), grinder))
        }
    }
}
