// Water Lab screen copy: numbers in the app language and the explanations the spec words (dilution, blend, scale, machine).
import type { Lang } from './data';
import { num, tr, type Key } from './i18n';
import { fromPpm, UNIT_LABEL, type Dilution, type Hardness, type HardnessUnit, type Level, type MachineRow, type OutOfRange } from './water';

const fill = (s: string, v: Record<string, string>) => s.replace(/\{(\w+)\}/g, (_, k) => v[k] ?? '');
export const hardText = (ppm: number, unit: HardnessUnit, lang: Lang) =>
  `${num(lang, fromPpm(ppm, unit), unit === 'dh' || unit === 'gpg' ? 2 : 1)} ${UNIT_LABEL[unit]}`;
export const gText = (g: number, lang: Lang, digits = 1) => `${num(lang, g, digits)} g`;
const pct = (f: number, lang: Lang) => num(lang, f * 100, 0);

/** "Your base water has more GH (120) than the target (60). Use 500 g of it and 500 g of distilled water, then add the buffer." */
export function dilutionText(d: Dilution, base: Hardness, target: Hardness, baseG: number, distilledG: number, saltsLeft: { hardness: number; buffer: number }, lang: Lang, unit: HardnessUnit) {
  const g = (x: number) => gText(Math.round(x), lang, 0);
  if (d.axis === 'both') return fill(tr(lang, 'diluteBoth'), { base: g(baseG), dist: g(distilledG) });
  const other = d.axis === 'gh' ? saltsLeft.buffer : saltsLeft.hardness;
  return fill(tr(lang, 'dilute'), { axis: d.axis === 'gh' ? 'GH' : 'KH', have: hardText(base[d.axis], unit, lang), want: hardText(target[d.axis], unit, lang),
    base: g(baseG), dist: g(distilledG), then: tr(lang, other > 0 ? (d.axis === 'gh' ? 'thenBuffer' : 'thenHardness') : 'thenNothing') });
}

export function blendText(r: { status: string; aG: number; bG: number; gh: number; kh: number; perAxis: { gh: number | null; kh: number | null }; outOfRange: OutOfRange[] },
  target: Hardness, lang: Lang, unit: HardnessUnit): string | null {
  if (r.status === 'conflict') return fill(tr(lang, 'blendConflict'), { gh: r.perAxis.gh == null ? '—' : pct(r.perAxis.gh, lang), kh: r.perAxis.kh == null ? '—' : pct(r.perAxis.kh, lang),
    f: pct(r.aG / (r.aG + r.bG), lang), res: `${num(lang, fromPpm(r.gh, unit), 0)}/${num(lang, fromPpm(r.kh, unit), 0)}` });
  const o = r.outOfRange[0];
  if (r.status === 'outOfRange' && o) return fill(tr(lang, o.side === 'above' ? 'blendAbove' : 'blendBelow'), { axis: o.axis === 'gh' ? 'GH' : 'KH', v: hardText(target[o.axis], unit, lang) });
  return null;
}

/** A warning for a salt the user's scale cannot weigh well; null when it is fine or there is nothing to weigh. */
export function scaleText(salt: string, grams: number, level: Level, scale: number, lang: Lang): string | null {
  if (level !== 'coarse' && level !== 'unmeasurable') return null;
  return fill(tr(lang, level === 'coarse' ? 'scaleCoarse' : 'scaleUnmeasurable'), { salt, g: gText(grams, lang, 4), scale: gText(scale, lang, 3) });
}
export const levelText = (level: Level, lang: Lang) =>
  level === 'zero' ? '—' : tr(lang, ({ ok: 'levelOk', coarse: 'levelCoarse', unmeasurable: 'levelUnmeasurable' } as const)[level]);

/** "GH 60 is below your machine's 70": arithmetic, never a verdict. */
export function machineText(row: MachineRow, lang: Lang, unit: HardnessUnit) {
  const isCl = row.param === 'chloride';
  const v = (x: number) => (isCl ? `${num(lang, x, 1)} mg/l` : hardText(x, unit, lang));
  const key: Key = row.status === 'below' ? 'machineBelow' : row.status === 'above' ? 'machineAbove' : 'machineIn';
  const text = fill(tr(lang, key), { p: isCl ? tr(lang, 'machineChloride') : row.param.toUpperCase(), v: v(row.value), lim: v((row.status === 'below' ? row.min : row.max) ?? 0) });
  return isCl ? `${text} (${tr(lang, 'machineSaltsOnly')})` : text;
}
