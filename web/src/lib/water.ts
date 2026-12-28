import { water } from './data';

// Water Lab math (docs/superpowers/specs/2026-12-28-water-lab.md, vectors shared/test-vectors/water-*.json).
// Every hardness value is ppm as CaCO3; grams are g (= ml). Android mirrors this in domain/Water.kt.

const M = water.molarMass as Record<string, number>;
const CONC_PPM = 1000;

export type SaltId = 'MgSO4_7H2O' | 'CaCl2_2H2O' | 'NaHCO3' | 'KHCO3';
export type Axis = 'hardness' | 'buffer';
export type Salts = { hardness: SaltId; buffer: SaltId };
export type Hardness = { gh: number; kh: number };
export type BaseKind = 'distilled' | 'ro' | 'filtered' | 'bottled' | 'custom';
export type Basis = 'measured' | 'label' | 'estimate';
export type Source = { kind: BaseKind; name?: string | null; gh: number; kh: number; tds?: number | null; basis?: Basis | null };
export type Concentrates = { hardness: number; buffer: number };

/**
 * The one salt table: axis, mol of salt per mol CaCO3 equivalent (k) and the ions it adds (mol per mol CaCO3).
 * A salt is used only through this table; a new one needs a chemistry review, the schema enum, water.json and both sides.
 */
export const SALTS: Record<SaltId, { axis: Axis; k: number; ions: Record<string, number> }> = {
  MgSO4_7H2O: { axis: 'hardness', k: 1, ions: { Mg: 1, SO4: 1 } },
  CaCl2_2H2O: { axis: 'hardness', k: 1, ions: { Ca: 1, Cl: 2 } },
  NaHCO3: { axis: 'buffer', k: 2, ions: { Na: 2, HCO3: 2 } },
  KHCO3: { axis: 'buffer', k: 2, ions: { K: 2, HCO3: 2 } }
};
export const HARDNESS_SALTS: SaltId[] = ['MgSO4_7H2O', 'CaCl2_2H2O'];
export const BUFFER_SALTS: SaltId[] = ['NaHCO3', 'KHCO3'];
export const DEFAULT_SALTS: Salts = { hardness: 'MgSO4_7H2O', buffer: 'NaHCO3' };
export const DEFAULT_CONCENTRATES: Concentrates = { hardness: 1000, buffer: 1000 };
/** Salt formula as printed: MgSO4·7H2O. */
export const saltFormula = (s: SaltId) => s.replace('_2H2O', '·2H2O').replace('_7H2O', '·7H2O');

/** g of salt topped up with distilled water to 1000 g of finished 1000 ppm concentrate (≈ 1 L). */
export const spl = (salt: SaltId) => (CONC_PPM / M.CaCO3) * SALTS[salt].k * M[salt] / 1000;

/** Salt per 1000 g of finished 1000 ppm concentrate (1.14 names). */
export const saltPerLitre = { nahco3: spl('NaHCO3'), mgso4: spl('MgSO4_7H2O') };

/** Two-bottle method: grams of each concentrate, topped up to `liters * 1000` g finished water (1.14). */
export function concentrate(gh: number, kh: number, liters: number) {
  const hardnessG = (gh * liters * 1000) / CONC_PPM;
  const bufferG = (kh * liters * 1000) / CONC_PPM;
  return { hardnessG, bufferG, distilledG: liters * 1000 - hardnessG - bufferG };
}

/** Salts straight into the batch (1.14). */
export function direct(gh: number, kh: number, liters: number) {
  return {
    mgso4G: (gh * liters * saltPerLitre.mgso4) / CONC_PPM,
    nahco3G: (kh * liters * saltPerLitre.nahco3) / CONC_PPM
  };
}

export const ppmToDh = (ppm: number) => ppm / 17.848;
export const ppmToGpg = (ppm: number) => ppm / 17.118;

export const validWater = (gh: number, kh: number, liters: number, direct: boolean) =>
  [gh, kh, liters].every(Number.isFinite) && gh >= 0 && kh >= 0 && liters > 0 && (direct || gh + kh <= 1000);

// ---- Units (WATER-005) ----

export type HardnessUnit = 'ppm' | 'mgl' | 'dh' | 'gpg';
export const UNIT_LABEL: Record<HardnessUnit, string> = { ppm: 'ppm', mgl: 'mg/l', dh: '°dH', gpg: 'gpg' };
const UNIT_FACTOR: Record<string, number> = { ppm: 1, mgl: 1, mgLCaCO3: 1, dh: 17.848, gpg: 17.118 };
/** A value in the display unit → ppm as CaCO3. */
export const toPpm = (value: number, unit: string) => value * UNIT_FACTOR[unit];
/** ppm as CaCO3 → the display unit. */
export const fromPpm = (ppm: number, unit: string) => ppm / UNIT_FACTOR[unit];

const finite = (n: unknown): n is number => typeof n === 'number' && Number.isFinite(n);

/** A bottled-water label in mg/L of the ions → GH/KH in ppm as CaCO3. A missing ion counts 0; negative or null: invalid. */
export function ionsToPpm(label: { Ca?: number | null; Mg?: number | null; HCO3?: number | null; CO3?: number | null }):
  { status: 'ok'; gh: number; kh: number } | { status: 'invalid' } {
  const v = (k: keyof typeof label) => (k in label ? label[k] : 0);
  const ions = (['Ca', 'Mg', 'HCO3', 'CO3'] as const).map(v);
  if (!ions.every(x => finite(x) && x >= 0)) return { status: 'invalid' };
  const [ca, mg, hco3, co3] = ions as number[];
  return { status: 'ok', gh: ca * M.CaCO3 / M.Ca + mg * M.CaCO3 / M.Mg, kh: hco3 * M.CaCO3 / (2 * M.HCO3) + co3 * M.CaCO3 / M.CO3 };
}

/** Label form text to ionsToPpm input: a blank field is left out, so the ion counts as 0 (labels often omit one). */
export function labelIons(fields: { Ca: string; Mg: string; HCO3: string; CO3: string }) {
  return Object.fromEntries(Object.entries(fields).filter(([, t]) => t.trim() !== '').map(([k, t]) => [k, Number(t.replace(',', '.'))]));
}

/** mg/L of the ions the chosen salts add for an added GH/KH (never the whole water), keys sorted. */
export function addedIons(gh: number, kh: number, salts: Salts): Record<string, number> {
  const out: Record<string, number> = {};
  for (const [salt, ppm] of [[salts.hardness, gh], [salts.buffer, kh]] as const)
    for (const [ion, n] of Object.entries(SALTS[salt].ions)) out[ion] = (out[ion] ?? 0) + ppm * n * M[ion] / M.CaCO3;
  return Object.fromEntries(Object.keys(out).sort().map(k => [k, out[k]]));
}

export const SCALES = [1, 0.1, 0.01, 0.001] as const;
export type Level = 'zero' | 'unmeasurable' | 'coarse' | 'ok';
/** What a scale with `scale` g steps shows for `grams`, and whether that is precise enough. */
export function measure(grams: number, scale: number): { steps: number; value: number; level: Level } {
  const steps = Math.round(grams / scale);
  const level: Level = grams === 0 ? 'zero' : grams < scale ? 'unmeasurable' : grams < 10 * scale ? 'coarse' : 'ok';
  return { steps, value: steps * scale, level };
}
/** Salt for a bottle topped up to `liters * 1000` g finished concentrate at `ppm`. */
export const concentrateSalt = (salt: SaltId, ppm: number, liters: number) => spl(salt) * ppm / 1000 * liters;
/** The smallest bottle, in 0.1 L steps, whose salt weighs ok on the scale. */
export const minConcentrateL = (salt: SaltId, ppm: number, scale: number) =>
  Math.ceil(10 * scale / concentrateSalt(salt, ppm, 0.1) - 1e-9) / 10;

// ---- Base water (WATER-002) ----

export type WaterError = 'ppm' | 'batch' | 'concentrate' | 'concentrateFull' | 'distilledNotZero';
export type Dilution = { axis: 'gh' | 'kh' | 'both'; baseFraction: number };
export type Plan =
  | { status: 'invalid'; errors: WaterError[] }
  | { status: 'ok' | 'dilute'; method: 'concentrate' | 'direct'; concentrateG?: Concentrates; saltG?: Concentrates;
      baseG: number; distilledG: number; result: Hardness; dilution: Dilution | null };
export type PlanInput = { base: Source; target: Hardness; method: 'concentrate' | 'direct'; liters: number | null;
  concentrates?: Concentrates; salts?: Salts };

const ppmOk = (x: unknown) => finite(x) && x >= 0 && x <= 1000;
/** Largest source share with nonnegative stocks and top-up: d = 1 - targetLoad - f * (1 - baseLoad). */
function concentrateBase(base: Hardness, target: Hardness, c: Concentrates): number | null {
  const space = 1 - target.gh / c.hardness - target.kh / c.buffer;
  const slope = 1 - base.gh / c.hardness - base.kh / c.buffer;
  let f = Math.min(1, base.gh > 0 ? target.gh / base.gh : Infinity, base.kh > 0 ? target.kh / base.kh : Infinity);
  if (slope > 0) f = Math.min(f, space / slope);
  return f < -1e-12 || space - f * slope < -1e-12 ? null : Math.max(0, f);
}
/** The input checks shared by prepareWater and validWaterProfile; codes sorted. */
export function waterErrors(i: { base: Source; target: Hardness; method: string; liters: number | null; concentrates?: Concentrates }): WaterError[] {
  const errs = new Set<WaterError>();
  const c = i.concentrates ?? DEFAULT_CONCENTRATES;
  const vals = [i.base?.gh, i.base?.kh, i.target?.gh, i.target?.kh];
  if (!vals.every(ppmOk)) errs.add('ppm');
  if (!(finite(i.liters) && i.liters >= 0.05 && i.liters <= 100)) errs.add('batch');
  const cOk = [c.hardness, c.buffer].every(x => finite(x) && x >= 100 && x <= 10000);
  if (!cOk) errs.add('concentrate');
  if (i.base?.kind === 'distilled' && (i.base.gh !== 0 || i.base.kh !== 0)) errs.add('distilledNotZero');
  if (i.method === 'concentrate' && cOk && vals.every(ppmOk) && concentrateBase(i.base, i.target, c) === null) errs.add('concentrateFull');
  return [...errs].sort();
}

const nz = (x: number) => (Math.abs(x) < 1e-9 ? 0 : x); // float noise only; the solve never goes below 0

/**
 * Exact mass balance: the concentrates replace part of the base water; a base above the target on an axis is
 * diluted with distilled water until that axis meets it, and the other axis gets salt after the dilution.
 */
export function prepareWater(i: PlanInput): Plan {
  const errors = waterErrors(i);
  if (errors.length) return { status: 'invalid', errors };
  const c = i.concentrates ?? DEFAULT_CONCENTRATES, salts = i.salts ?? DEFAULT_SALTS;
  const W = 1000 * i.liters!, { gh: g0, kh: k0 } = i.base, { gh: Gt, kh: Kt } = i.target;
  const conc = i.method === 'concentrate';
  const limG = g0 > 0 ? W * Gt / g0 : Infinity, limK = k0 > 0 ? W * Kt / k0 : Infinity;
  const B = conc ? W * concentrateBase(i.base, i.target, c)! : Math.min(W, limG, limK);
  const addG = Math.max(0, W * Gt - B * g0), addK = Math.max(0, W * Kt - B * k0);
  const h = conc ? addG / c.hardness : 0, b = conc ? addK / c.buffer : 0;
  const distilledG = Math.max(0, nz(W - B - h - b));
  const eps = 1e-9 * W;
  const dilution: Dilution | null = distilledG > eps
    ? { axis: Math.abs(limG - limK) <= eps ? 'both' : limG < limK ? 'gh' : 'kh', baseFraction: B / W } : null;
  const common = { status: dilution ? 'dilute' as const : 'ok' as const, baseG: B, distilledG, dilution };
  if (conc) {
    return { ...common, method: 'concentrate', concentrateG: { hardness: h, buffer: b },
      result: { gh: (B * g0 + h * c.hardness) / W, kh: (B * k0 + b * c.buffer) / W } };
  }
  return { ...common, method: 'direct', saltG: { hardness: addG / 1000 * spl(salts.hardness) / 1000, buffer: addK / 1000 * spl(salts.buffer) / 1000 },
    result: { gh: (B * g0 + addG) / W, kh: (B * k0 + addK) / W } };
}

/** GH/KH the salts add to the batch (what a machine chloride check may count). */
export const addedPpm = (p: Extract<Plan, { result: Hardness }>, base: Source, liters: number): Hardness => {
  const W = 1000 * liters;
  return { gh: (W * p.result.gh - p.baseG * base.gh) / W, kh: (W * p.result.kh - p.baseG * base.kh) / W };
};

/** Levels of a direct plan; when a salt is coarse or unmeasurable, the same water as concentrates with their levels. */
export function advice(i: { base: Source; target: Hardness; liters: number; scale: number; salts?: Salts }) {
  const d = prepareWater({ ...i, method: 'direct' });
  if (d.status === 'invalid') return null;
  const lv = (g: Concentrates) => ({ hardness: measure(g.hardness, i.scale).level, buffer: measure(g.buffer, i.scale).level });
  const direct = lv(d.saltG!);
  const offerConcentrate = [direct.hardness, direct.buffer].some(l => l === 'coarse' || l === 'unmeasurable');
  if (!offerConcentrate) return { direct, offerConcentrate };
  const c = prepareWater({ ...i, method: 'concentrate' });
  return { direct, offerConcentrate, concentrate: c.status === 'invalid' ? null : lv(c.concentrateG!) };
}

// ---- Blending (WATER-003) ----

export function blendWater(a: Hardness, b: Hardness, fractionA: number, liters: number) {
  const steps = liters < 1 ? 10 : 1;
  // Remove binary noise at half-step ties before half-up rounding.
  const W = Math.round(1000 * liters * steps + 1e-10) / steps, aG = Math.round(fractionA * W * steps + 1e-10) / steps;
  const bG = Math.round((W - aG) * steps) / steps;
  return { gh: (aG * a.gh + bG * b.gh) / W, kh: (aG * a.kh + bG * b.kh) / W, aG, bG };
}
export type BlendStatus = 'ok' | 'outOfRange' | 'conflict';
export type OutOfRange = { axis: 'gh' | 'kh'; side: 'above' | 'below' };
/** The least-squares share of A over the axes where A and B differ, clamped to [0, 1]. */
export function blendFor(a: Hardness, b: Hardness, target: Hardness, liters: number) {
  const axes = (['gh', 'kh'] as const);
  let num = 0, den = 0;
  for (const x of axes) { const d = a[x] - b[x]; if (d !== 0) { num += (target[x] - b[x]) * d; den += d * d; } }
  const fractionA = den === 0 ? 1 : Math.min(1, Math.max(0, num / den));
  const mix = blendWater(a, b, fractionA, liters);
  const perAxis = Object.fromEntries(axes.map(x => {
    const d = a[x] - b[x], f = d === 0 ? NaN : (target[x] - b[x]) / d;
    return [x, f >= 0 && f <= 1 ? f : null];
  })) as { gh: number | null; kh: number | null };
  const outOfRange: OutOfRange[] = axes.flatMap((x): OutOfRange[] =>
    target[x] > Math.max(a[x], b[x]) + 1 ? [{ axis: x, side: 'above' }] : target[x] < Math.min(a[x], b[x]) - 1 ? [{ axis: x, side: 'below' }] : []);
  const status: BlendStatus = axes.every(x => Math.abs(mix[x] - target[x]) <= 1 + 1e-9) ? 'ok' : outOfRange.length ? 'outOfRange' : 'conflict';
  return { status, fractionA, ...mix, perAxis, outOfRange };
}

// ---- Machine spec (WATER-007): arithmetic only, never a verdict ----

export type Range = { min?: number | null; max?: number | null };
export type MachineSpec = { gh?: Range | null; kh?: Range | null; chloride?: { max?: number | null } | null };
export type MachineRow = { param: 'gh' | 'kh' | 'chloride'; value: number; min: number | null; max: number | null; status: 'below' | 'above' | 'in'; basis?: 'added' };
export function machineCheck(result: Hardness, ions: Record<string, number>, spec: MachineSpec | null): MachineRow[] {
  if (!spec) return [];
  const row = (param: MachineRow['param'], value: number, r: Range): MachineRow => {
    const min = r.min ?? null, max = r.max ?? null;
    return { param, value, min, max, status: min != null && value < min ? 'below' : max != null && value > max ? 'above' : 'in' };
  };
  const rows: MachineRow[] = [];
  if (spec.gh) rows.push(row('gh', result.gh, spec.gh));
  if (spec.kh) rows.push(row('kh', result.kh, spec.kh));
  if (spec.chloride) rows.push({ ...row('chloride', ions.Cl ?? 0, { max: spec.chloride.max }), basis: 'added' });
  return rows;
}
export function validMachineSpec(v: any): v is MachineSpec {
  const num = (x: unknown) => x == null || finite(x) && x >= 0;
  const range = (r: any, keys: string[]) => r == null || typeof r === 'object' && !Array.isArray(r) && Object.keys(r).every(k => keys.includes(k)) && keys.every(k => num(r[k]));
  return !!v && typeof v === 'object' && !Array.isArray(v) && Object.keys(v).every(k => ['gh', 'kh', 'chloride'].includes(k)) &&
    range(v.gh, ['min', 'max']) && range(v.kh, ['min', 'max']) && range(v.chloride, ['max']);
}
