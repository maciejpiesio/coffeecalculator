package app.coffeecalc.domain

import kotlin.math.atan2
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

// Dose dial geometry. Mirrors web/src/lib/dial.ts; vectors in shared/test-vectors/search-dial.json.

const val SWEEP = 270.0 // -135°…135°, 0° at twelve o'clock, clockwise

fun angleFor(v: Double, min: Double, max: Double) = -SWEEP / 2 + SWEEP * ((v - min) / (max - min)).coerceIn(0.0, 1.0)

/** Pointer angle around the centre: 0 at 12 o'clock, clockwise, -180…180. */
fun pointerAngle(dx: Double, dy: Double) = Math.toDegrees(atan2(dx, -dy))

/** Shortest signed turn from a to b, so passing six o'clock never jumps by 360°. */
fun turn(a: Double, b: Double) = (((b - a) % 360) + 540) % 360 - 180

/** Quantises from the gesture's base value (no float drift from repeated additions). */
fun quantize(base: Double, offset: Double, step: Double): Double {
    val p = 10.0.pow(maxOf(0, Math.round(-log10(step)).toInt()))
    return ((base + Math.round(offset / step) * step) * p).roundToLong() / p
}

/** Gesture range around the recipe default b: [0.5b, 1.5b], widened to include a typed value. */
fun dialRange(b: Double, v: Double) = minOf(b * 0.5, v) to maxOf(b * 1.5, v)

/** One drag: frozen range, accumulated turn clamped to the range ends. */
class Drag(val base: Double, val min: Double, val max: Double, val step: Double, start: Double) {
    private var acc = 0.0
    private var last = start
    fun move(angle: Double): Double {
        acc += turn(last, angle)
        last = angle
        val k = (max - min) / SWEEP
        acc = acc.coerceIn((min - base) / k, (max - base) / k)
        return quantize(base, acc * k, step).coerceIn(min, max)
    }
}
