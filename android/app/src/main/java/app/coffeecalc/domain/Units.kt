package app.coffeecalc.domain

import java.util.Locale

enum class Units { METRIC, IMPERIAL }

/** Display only: Inter's tnum maps U+002D to a wide figure hyphen ("J - Ultra"); U+2011 is not remapped. Stored names keep U+002D. */
fun String.showName(): String = replace('-', '\u2011')

private const val G_PER_OZ = 28.3495

fun num(x: Double, digits: Int): String {
    val s = String.format(Locale.getDefault(), "%.${digits}f", x)
    return if (digits == 0) s else s.trimEnd('0').trimEnd(',', '.')
}

fun fmtMass(g: Double, u: Units) =
    if (u == Units.METRIC) "${num(g, if (g < 100) 1 else 0)} g" else "${num(g / G_PER_OZ, 2)} oz"

fun fmtTemp(c: Double, u: Units) =
    if (u == Units.METRIC) "${num(c, 0)} °C" else "${num(c * 9 / 5 + 32, 0)} °F"

fun toGrams(v: Double, u: Units) = if (u == Units.METRIC) v else v * G_PER_OZ
fun fromGrams(g: Double, u: Units) = if (u == Units.METRIC) g else g / G_PER_OZ

fun fmtTime(sec: Int): String =
    if (sec >= 3600) "${Math.round(sec / 3600.0)} h" else "%d:%02d".format(sec / 60, sec % 60)
