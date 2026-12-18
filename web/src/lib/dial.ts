// Dose dial geometry. Mirrors android domain/Dial.kt; vectors in shared/test-vectors/search-dial.json.
export const SWEEP = 270; // -135°…135°, 0° at twelve o'clock, clockwise
export const clamp01 = (x: number) => Math.min(1, Math.max(0, x));
export const angleFor = (v: number, min: number, max: number) => -SWEEP / 2 + SWEEP * clamp01((v - min) / (max - min));
/** Pointer angle around the centre: 0 at 12 o'clock, clockwise, -180…180. */
export const pointerAngle = (dx: number, dy: number) => (Math.atan2(dx, -dy) * 180) / Math.PI;
/** Shortest signed turn from a to b, so passing six o'clock never jumps by 360°. */
export const turn = (a: number, b: number) => ((((b - a) % 360) + 540) % 360) - 180;
/** Quantises from the gesture's base value (no float drift from repeated additions). */
export const quantize = (base: number, offset: number, step: number) => {
  const decimals = Math.max(0, Math.round(-Math.log10(step)));
  return Number((base + Math.round(offset / step) * step).toFixed(decimals));
};
/** Gesture range around the recipe default b: [0.5b, 1.5b], widened to include a typed value. */
export const dialRange = (b: number, v: number): [number, number] => [Math.min(b * 0.5, v), Math.max(b * 1.5, v)];

/** One drag: frozen range, accumulated turn clamped to the range ends. */
export class Drag {
  private acc = 0;
  private last: number;
  constructor(readonly base: number, readonly min: number, readonly max: number, readonly step: number, start: number) { this.last = start; }
  move(angle: number) {
    this.acc += turn(this.last, angle);
    this.last = angle;
    const k = (this.max - this.min) / SWEEP;
    this.acc = Math.min((this.max - this.base) / k, Math.max((this.min - this.base) / k, this.acc));
    return Math.min(this.max, Math.max(this.min, quantize(this.base, this.acc * k, this.step)));
  }
}
