package app.coffeecalc.domain

// Mirrors web/src/lib/water.ts. Both are checked by /shared/test-vectors/water.json.

private const val CONC_PPM = 1000.0

class WaterCalc(molarMass: Map<String, Double>) {
    private val caco3 = molarMass.getValue("CaCO3")

    /** Salt topped up with distilled water to 1000 g finished 1000 ppm concentrate (≈ 1 L). HCO3-: 2 mol per CaCO3 eq. */
    val nahco3PerLitre = CONC_PPM / caco3 * 2 * molarMass.getValue("NaHCO3") / 1000
    val mgso4PerLitre = CONC_PPM / caco3 * molarMass.getValue("MgSO4_7H2O") / 1000

    data class Conc(val hardnessG: Double, val bufferG: Double, val distilledG: Double)
    data class Direct(val mgso4G: Double, val nahco3G: Double)

    fun concentrate(gh: Double, kh: Double, liters: Double): Conc {
        val h = gh * liters * 1000 / CONC_PPM
        val b = kh * liters * 1000 / CONC_PPM
        return Conc(h, b, liters * 1000 - h - b)
    }

    fun direct(gh: Double, kh: Double, liters: Double) =
        Direct(gh * liters * mgso4PerLitre / CONC_PPM, kh * liters * nahco3PerLitre / CONC_PPM)
}

fun ppmToDh(ppm: Double) = ppm / 17.848
fun ppmToGpg(ppm: Double) = ppm / 17.118

fun validWater(gh: Double, kh: Double, liters: Double, direct: Boolean) =
    gh.isFinite() && kh.isFinite() && liters.isFinite() && gh >= 0 && kh >= 0 && liters > 0 && (direct || gh + kh <= 1000)
