// Grinder Lab (1.16.0): mechanisms, personal calibration, observed ranges and the converter.
// Spec docs/superpowers/specs/2026-12-28-grinder-lab.md; vectors grinder-model.json, grinder-calibration.json,
// grinder-observed.json, grinder-convert.json. Android mirrors this in its domain. Every µm here is an estimated grind size.
import type { Grinder } from './data';
import grindersSchema from '../../../shared/schema/grinders.schema.json';
import instanceSchema from '../../../shared/schema/grinder-instance.schema.json';
import commonSchema from '../../../shared/schema/common.schema.json';
import { makeValidator } from './jsonschema';

export type Mechanism = 'linear' | 'dial' | 'rotation' | 'stepless';
export type Confidence = 'high' | 'medium' | 'low';
export type Point = { step: number; um: number; note?: string | null };
export type Calibration = { rev: number; at: number; zeroOffset?: number | null; points?: Point[] | null; reason?: 'calibration' | 'burrs' | null; note?: string | null };
export type Preferred = { method: string; step: number; rev: number; note?: string | null };
export type GrinderInstance = {
  id: string; model: string; name: string; burrs?: string | null; notes?: string | null; legacy?: boolean | null;
  revision: number; createdAt: number; updatedAt: number; archived?: boolean | null;
  calibrations: Calibration[]; preferred?: Preferred[] | null;
};
export type Estimate = { um: number; basis: 'model' | 'personal'; extrapolated: boolean; confidence: Confidence };
export type StepResult = { step: number; clamped: 'low' | 'high' | null };

const RANK: Record<Confidence, number> = { low: 0, medium: 1, high: 2 };
export const minConfidence = (...cs: Confidence[]): Confidence => cs.reduce((a, b) => (RANK[b] < RANK[a] ? b : a));

export const mechanism = (g: Grinder): Mechanism => g.mechanism ?? (g.numbers != null ? 'dial' : 'linear');
/** No µm data at all: labels, parsing and personal ranges only. */
export const notationOnly = (g: Grinder) => g.umPerStep == null && !g.points?.length;
const dialMax = (g: Grinder) => (g.numbers! - 1) * g.subLabels!.length;
/** Coarsest valid step; null = no upper bound. */
export function maxStep(g: Grinder): number | null {
  if (mechanism(g) === 'dial' && g.numbers != null && g.subLabels?.length) return dialMax(g);
  return g.maxStep ?? g.points?.at(-1)?.step ?? null;
}
/** Model confidence; null on a notation-only model. */
export const confidence = (g: Grinder): Confidence | null => (notationOnly(g) ? null : g.confidence ?? (g.verified ? 'medium' : 'low'));

const decimals = (n: number) => { const s = String(n); return s.includes('e-') ? Number(s.split('e-')[1]) : (s.split('.')[1]?.length ?? 0); };
/** A quotient rounded half-up, after dropping binary noise (0.35 / 0.1 is 3.4999…). */
const roundQ = (q: number) => Math.round(Number(q.toFixed(9)));

export function label(g: Grinder, step: number): string {
  switch (mechanism(g)) {
    case 'dial': { const s = g.subLabels!; return `${1 + Math.floor(step / s.length)}${s[step % s.length]}`; }
    case 'rotation': {
      const S = g.stepsPerRotation!, r = (g.firstRotation ?? 0) + Math.floor(step / S), w = step % S;
      return g.marks ? `${r}.${Math.floor(w / g.marks)}.${w % g.marks}` : `${r}.${w}`;
    }
    case 'stepless': { const inc = g.increment!; return String(Number(((g.scaleMin ?? 0) + step * inc).toFixed(decimals(inc)))); }
    default: return String(step);
  }
}

/** round((value − min) / inc) half-up (Math.round) in exact decimals, as BigDecimal on Android: doubles turn 0.35 / 0.1 into 3.4999…. */
function steplessStep(value: string, min: number, inc: number): number {
  const d = Math.max(value.split('.')[1]?.length ?? 0, decimals(min), decimals(inc));
  const big = (s: string | number) => { const [i, f = ''] = (typeof s === 'number' ? s.toFixed(decimals(s)) : s).split('.'); return BigInt(i + f.padEnd(d, '0')); };
  const n = 2n * (big(value) - big(min)) + big(inc), q = 2n * big(inc);
  return Number(n / q - (n % q < 0n ? 1n : 0n)); // floor((x + inc/2) / inc)
}

const inRange =(g: Grinder, step: number | null) => {
  if (step == null || !Number.isInteger(step) || step < 0) return null;
  const max = maxStep(g);
  return max != null && step > max ? null : step;
};
/** The step a free-text setting names (first token), else null: free text that nothing adjusts. */
export function parseSetting(g: Grinder, text: string | null | undefined): number | null {
  const token = (text ?? '').trim().split(/\s+/)[0];
  if (!token) return null;
  switch (mechanism(g)) {
    case 'linear': return /^\d+$/.test(token) ? inRange(g, Number(token)) : null;
    case 'dial': {
      const max = maxStep(g);
      if (max == null) return null;
      for (let n = 0; n <= max; n++) if (label(g, n) === token) return n;
      return null;
    }
    case 'rotation': {
      // Canonical labels only: a bare integer could be total clicks, a turn or a printed number.
      const m = (g.marks ? /^(\d+)\.(\d+)\.(\d+)$/ : /^(\d+)\.(\d+)$/).exec(token);
      if (!m) return null;
      const [r, a, c] = m.slice(1).map(Number), S = g.stepsPerRotation!;
      const step = (r - (g.firstRotation ?? 0)) * S + (g.marks ? a * g.marks + c : a);
      return inRange(g, step) != null && label(g, step) === token ? step : null;
    }
    case 'stepless': {
      if (!/^\d+(?:[.,]\d+)?$/.test(token)) return null;
      return inRange(g, steplessStep(token.replace(',', '.'), g.scaleMin ?? 0, g.increment!));
    }
  }
}

const lerp = (x: number, x0: number, x1: number, y0: number, y1: number) => y0 + (x - x0) * (y1 - y0) / (x1 - x0);
/** Model µm at a (fractional) step; null outside 0..maxStep, outside a table, or without µm data. */
export function umAt(g: Grinder, step: number): number | null {
  const max = maxStep(g);
  if (step < 0 || (max != null && step > max)) return null;
  const p = g.points;
  if (p?.length) {
    if (step < p[0].step || step > p.at(-1)!.step) return null;
    const i = Math.max(1, p.findIndex(x => x.step >= step));
    return lerp(step, p[i - 1].step, p[i].step, p[i - 1].um, p[i].um);
  }
  return g.umPerStep == null ? null : (g.firstUm ?? 0) + step * g.umPerStep;
}
/** Nearest step (half-up) for µm, clamped to the table's ends or to 0..maxStep; step null without µm data. */
export function stepFor(g: Grinder, um: number): { step: number | null; clamped: 'low' | 'high' | null } {
  const p = g.points;
  if (p?.length) {
    if (um < p[0].um) return { step: p[0].step, clamped: 'low' };
    if (um > p.at(-1)!.um) return { step: p.at(-1)!.step, clamped: 'high' };
    const i = Math.max(1, p.findIndex(x => x.um >= um));
    return { step: roundQ(lerp(um, p[i - 1].um, p[i].um, p[i - 1].step, p[i].step)), clamped: null };
  }
  if (g.umPerStep == null) return { step: null, clamped: null };
  const s = roundQ((um - (g.firstUm ?? 0)) / g.umPerStep), max = maxStep(g);
  if (s < 0) return { step: 0, clamped: 'low' };
  if (max != null && s > max) return { step: max, clamped: 'high' };
  return { step: s, clamped: null };
}

// ── validation ──────────────────────────────────────────────────────────────────────────────────────────────
const validate = makeValidator({ 'grinders.schema.json': grindersSchema, 'grinder-instance.schema.json': instanceSchema, 'common.schema.json': commonSchema });
export type GrinderError = 'calibrationBoth' | 'pointsOrder' | 'pointsRange' | 'dialFields' | 'maxStep' | 'rotationFields' | 'marks' | 'steplessFields' | 'mechanismFields' | 'confidence';
const increasing = (p: Point[]) => p.every((x, i) => i === 0 || (x.step > p[i - 1].step && x.um > p[i - 1].um));
const FIELDS: Record<Exclude<Mechanism, 'linear'>, (keyof Grinder)[]> = { dial: ['numbers', 'subLabels'], rotation: ['stepsPerRotation', 'marks', 'firstRotation'], stepless: ['increment', 'scaleMin'] };
/** The schema first (layer schema), then the rules no schema states (layer semantic, codes sorted). */
export function grinderErrors(value: unknown): { layer: 'schema' | 'semantic' | null; errors: GrinderError[] } {
  if (validate((grindersSchema.$defs as any).grinder, value, 'grinders.schema.json').length) return { layer: 'schema', errors: [] };
  const g = value as Grinder, m = mechanism(g), e = new Set<GrinderError>();
  if (g.umPerStep != null && g.points != null) e.add('calibrationBoth');
  if (g.points && !increasing(g.points)) e.add('pointsOrder');
  if (g.points && g.maxStep != null && g.points.some(p => p.step > g.maxStep!)) e.add('pointsRange');
  if (m === 'dial' && (g.numbers == null || !g.subLabels || (g.umPerStep != null && g.firstUm == null))) e.add('dialFields');
  if (m === 'dial' && g.numbers != null && g.subLabels && g.maxStep != null && g.maxStep !== dialMax(g)) e.add('maxStep');
  if (m === 'rotation' && g.stepsPerRotation == null) e.add('rotationFields');
  if (m === 'rotation' && g.stepsPerRotation != null && g.marks != null && g.stepsPerRotation % g.marks !== 0) e.add('marks');
  if (m === 'stepless' && g.increment == null) e.add('steplessFields');
  if (Object.entries(FIELDS).some(([k, fs]) => k !== m && fs.some(f => g[f] != null))) e.add('mechanismFields');
  if (g.confidence != null && (notationOnly(g) || (g.confidence === 'high' && !(g.verified && (g.basis === 'manufacturer' || g.basis === 'measured'))))) e.add('confidence');
  const errors = [...e].sort();
  return { layer: errors.length ? 'semantic' : null, errors };
}
export const validGrinder = (g: unknown): g is Grinder => grinderErrors(g).layer === null;

export type InstanceError = 'name' | 'calibrationRev' | 'pointsOrder' | 'preferredRev';
export function instanceErrors(value: unknown): { layer: 'schema' | 'semantic' | null; errors: InstanceError[] } {
  if (validate(instanceSchema, value, 'grinder-instance.schema.json').length) return { layer: 'schema', errors: [] };
  const x = value as GrinderInstance, e = new Set<InstanceError>();
  if (!x.name.trim()) e.add('name');
  if (x.calibrations.some((c, i) => c.rev !== i + 1)) e.add('calibrationRev');
  if (x.calibrations.some(c => c.points && !increasing(c.points))) e.add('pointsOrder');
  if (x.preferred?.some(p => !x.calibrations.some(c => c.rev === p.rev))) e.add('preferredRev');
  const errors = [...e].sort();
  return { layer: errors.length ? 'semantic' : null, errors };
}
export const validGrinderInstance = (x: unknown): x is GrinderInstance => instanceErrors(x).layer === null;
const INSTANCE_KEYS = Object.keys(instanceSchema.properties);
const CAL_KEYS = Object.keys(instanceSchema.$defs.calibration.properties);
/** Readers drop unknown fields (also inside calibrations); null and absent stay as written. */
export function normalizeInstance(v: unknown): unknown {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return v;
  const o: any = Object.fromEntries(Object.entries(v).filter(([k]) => INSTANCE_KEYS.includes(k)));
  if (Array.isArray(o.calibrations)) o.calibrations = o.calibrations.map((c: unknown) =>
    c && typeof c === 'object' && !Array.isArray(c) ? Object.fromEntries(Object.entries(c).filter(([k]) => CAL_KEYS.includes(k))) : c);
  return o;
}

// ── a physical grinder's calibration ────────────────────────────────────────────────────────────────────────
/** The calibration with the newest `at` (ties: higher rev); an imported older revision appended later never becomes current. */
export const current = (x: GrinderInstance) => x.calibrations.reduce((a, c) => c.at > a.at || (c.at === a.at && c.rev > a.rev) ? c : a);
export const calibrationOf = (x: GrinderInstance, rev: number) => x.calibrations.find(c => c.rev === rev) ?? null;
const pts = (c: Calibration) => c.points ?? [];
/** One personal point shifts the model curve through it: µm added at every reading. */
function shift(g: Grinder, c: Calibration): number | null {
  const p = pts(c)[0], m = umAt(g, p.step - (c.zeroOffset ?? 0));
  return m == null ? null : p.um - m;
}
/** µm behind a physical reading on one calibration revision; null outside the range or without any curve. */
export function readingUm(g: Grinder, c: Calibration, reading: number): Estimate | null {
  const max = maxStep(g), off = c.zeroOffset ?? 0, p = pts(c);
  if (!Number.isFinite(reading) || reading < 0 || (max != null && reading > max)) return null;
  if (p.length >= 2) {
    const i = reading < p[0].step ? 1 : reading > p.at(-1)!.step ? p.length - 1 : Math.max(1, p.findIndex(x => x.step >= reading));
    const um = lerp(reading, p[i - 1].step, p[i].step, p[i - 1].um, p[i].um);
    const extrapolated = reading < p[0].step || reading > p.at(-1)!.step;
    return um <= 0 ? null : { um, basis: 'personal', extrapolated, confidence: extrapolated ? 'low' : 'medium' };
  }
  const m = umAt(g, reading - off), conf = confidence(g);
  if (m == null || conf == null) return null;
  if (p.length === 1) {
    const s = shift(g, c);
    const extrapolated = reading !== p[0].step;
    return s == null || m + s <= 0 ? null : { um: m + s, basis: 'personal', extrapolated, confidence: extrapolated ? 'low' : minConfidence(conf, 'medium') };
  }
  return m <= 0 ? null : { um: m, basis: 'model', extrapolated: false, confidence: conf };
}
/** Confidence of a revision's curve as a whole (the converter's target side); null = no curve. */
export function curveConfidence(g: Grinder, c: Calibration | null): Confidence | null {
  const conf = confidence(g), n = c ? pts(c).length : 0;
  if (n >= 2) return 'medium';
  if (conf == null) return null;
  return n === 1 ? 'low' : conf;
}
/** The reading for µm on one revision (half-up, clamped to 0..maxStep); null without a curve. */
export function readingFor(g: Grinder, c: Calibration, um: number): (StepResult & { extrapolated: boolean }) | null {
  if (!Number.isFinite(um) || um <= 0) return null;
  const off = c.zeroOffset ?? 0, p = pts(c), max = maxStep(g);
  const clamp = (s: number, clamped: 'low' | 'high' | null, extrapolated: boolean) =>
    s < 0 ? { step: 0, clamped: 'low' as const, extrapolated } : max != null && s > max ? { step: max, clamped: 'high' as const, extrapolated } : { step: s, clamped, extrapolated };
  if (p.length >= 2) {
    const i = um < p[0].um ? 1 : um > p.at(-1)!.um ? p.length - 1 : Math.max(1, p.findIndex(x => x.um >= um));
    return clamp(roundQ(lerp(um, p[i - 1].um, p[i].um, p[i - 1].step, p[i].step)), null, um < p[0].um || um > p.at(-1)!.um);
  }
  if (notationOnly(g)) return null;
  const s = p.length === 1 ? shift(g, c) : 0;
  if (s == null) return null;
  const r = stepFor(g, um - s);
  return clamp(r.step! + off, r.clamped, p.length === 1 && um !== p[0].um);
}
export type Carry = { step: number; label: string; exact: boolean; clamped: 'low' | 'high' | null };
/** The reading on the current revision that matches a reading of an older one. */
export function carry(g: Grinder, x: GrinderInstance, fromRev: number, step: number): Carry | null {
  const old = calibrationOf(x, fromRev), now = current(x);
  if (!old) return null;
  if (!pts(old).length && !pts(now).length && !x.calibrations.some(c => c.rev > fromRev && (c.reason === 'burrs' || pts(c).length))) {
    const s = step - (old.zeroOffset ?? 0) + (now.zeroOffset ?? 0), max = maxStep(g);
    const [t, clamped] = s < 0 ? [0, 'low' as const] : max != null && s > max ? [max, 'high' as const] : [s, null];
    return { step: t, label: label(g, t), exact: true, clamped };
  }
  const u = readingUm(g, old, step), r = u && readingFor(g, now, u.um);
  return r ? { step: r.step, label: label(g, r.step), exact: false, clamped: r.clamped } : null;
}

// ── lifecycle ──────────────────────────────────────────────────────────────────────────────────────────────
const defined = <T extends object>(o: T) => Object.fromEntries(Object.entries(o).filter(([, v]) => v != null)) as Partial<T>;
export function newInstance(model: string, name: string, now: number, id = 'grinder-' + crypto.randomUUID(), legacy = false): GrinderInstance {
  return { id, model, name: name.trim(), revision: 1, createdAt: now, updatedAt: now, calibrations: [{ rev: 1, at: now, zeroOffset: 0 }], ...(legacy ? { legacy: true } : {}) };
}
/** Appends a revision; earlier ones are never edited. */
export function recalibrate(x: GrinderInstance, c: { zeroOffset?: number | null; points?: Point[] | null; note?: string | null; reason?: Calibration['reason'] }, now: number): GrinderInstance {
  return { ...x, revision: x.revision + 1, updatedAt: now, calibrations: [...x.calibrations, { rev: x.calibrations.length + 1, at: now, ...defined(c) }] };
}
type Patch = Partial<Pick<GrinderInstance, 'name' | 'burrs' | 'notes' | 'legacy' | 'preferred' | 'model'>>;
/** Changes revision and updatedAt only when a field changes; a burrs change appends a revision (last offset, no points). */
export function edit(x: GrinderInstance, patch: Patch, now: number): GrinderInstance {
  const changed = (Object.keys(patch) as (keyof Patch)[]).filter(k => canon(patch[k]) !== canon(x[k]));
  if (!changed.length) return x;
  const next = { ...x, ...patch, revision: x.revision + 1, updatedAt: now };
  if (!changed.includes('burrs')) return next;
  return { ...next, calibrations: [...x.calibrations, { rev: x.calibrations.length + 1, at: now, zeroOffset: current(x).zeroOffset ?? 0, reason: 'burrs' }] };
}
export const archive = (x: GrinderInstance, archived: boolean, now: number): GrinderInstance => ({ ...x, archived, updatedAt: now });

/** The grinder a snapshot Repeat runs on: the entry's physical grinder while it is mine, not archived and still of the snapshot's model; else the model. */
export function snapshotGrinderId(model: string | null, instanceId: string | null | undefined, instances: readonly GrinderInstance[]): string | null {
  const x = instanceId ? instances.find(i => i.id === instanceId) : undefined;
  return x && !x.archived && x.model === model ? x.id : model;
}

/** What a journal entry records about the grinder at capture; no instance = the model only (nothing new). */
export function journalGrinder(model: Grinder | null, x: GrinderInstance | null) {
  if (!x) return { grinderId: model?.id ?? null, grinderName: model?.name ?? null };
  // Burrs are captured as recorded today and never recovered later (comparison.md "Grinder").
  return { grinderId: x.model, grinderName: x.name, grinderInstanceId: x.id, calibrationRev: current(x).rev, ...(x.burrs?.trim() ? { grinderBurrs: x.burrs } : {}) };
}

/** Catalog ids in catalog order, then non-archived instances in instance order; ['c40'] when none is left. */
export function ownedIds(catalog: readonly { id: string }[], ids: readonly string[], instances?: readonly GrinderInstance[]): string[] {
  const own = catalog.filter(g => ids.includes(g.id)).map(g => g.id);
  // Without the instance list (settings load, before storage opens) instance-shaped ids are kept as stored.
  const mine = instances ? instances.filter(x => !x.archived && ids.includes(x.id)).map(x => x.id) : [...new Set(ids.filter(id => id.startsWith('grinder-')))];
  const out = [...own, ...mine];
  return out.length ? out : ['c40'];
}

// ── import merge ───────────────────────────────────────────────────────────────────────────────────────────
/** Stable text of a value with null = absent and sorted keys. */
export function canon(v: unknown): string {
  const strip = (x: any): any => Array.isArray(x) ? x.map(strip) : x && typeof x === 'object'
    ? Object.fromEntries(Object.keys(x).sort().filter(k => x[k] != null).map(k => [k, strip(x[k])])) : x;
  return JSON.stringify(strip(v ?? null));
}
export type CalibrationRemap = { id: string; fromRev: number; toRev: number };
export type MergeResult = { remapped: CalibrationRemap[]; instances: GrinderInstance[]; rejected: number; legacyCleared: string[]; conflicts: { id: string; rev: number }[] };
export function mergeGrinderInstances(existing: GrinderInstance[], imported: unknown[]): MergeResult {
  const out = [...existing], conflicts: { id: string; rev: number }[] = [];
  const remapped: CalibrationRemap[] = [];
  let rejected = 0;
  for (const raw of imported) {
    const x = normalizeInstance(raw);
    if (!validGrinderInstance(x)) { rejected++; continue; }
    const i = out.findIndex(e => e.id === x.id);
    if (i < 0) { out.push(x); continue; }
    const e = out[i];
    const win = x.revision > e.revision || (x.revision === e.revision && x.updatedAt > e.updatedAt) ? x : e;
    const calibrations = [...e.calibrations], revisions = new Map<number, number>();
    for (const c of x.calibrations) {
      const same = calibrations.find(have => canon(have) === canon(c))
        ?? calibrations.find(have => canon({ ...have, rev: 0 }) === canon({ ...c, rev: 0 }));
      const rev = same?.rev ?? calibrations.length + 1;
      if (!same) {
        if (e.calibrations.some(have => have.rev === c.rev)) conflicts.push({ id: x.id, rev: c.rev });
        calibrations.push({ ...c, rev });
      }
      revisions.set(c.rev, rev);
      if (rev !== c.rev) remapped.push({ id: x.id, fromRev: c.rev, toRev: rev });
    }
    const preferred = win === x ? x.preferred?.map(p => ({ ...p, rev: revisions.get(p.rev)! })) : win.preferred;
    out[i] = canon(calibrations) === canon(win.calibrations) && canon(preferred) === canon(win.preferred) ? win
      : { ...win, ...(preferred != null ? { preferred } : {}), calibrations, revision: Math.max(e.revision, x.revision) + 1, updatedAt: Math.max(e.updatedAt, x.updatedAt) };
  }
  const legacyCleared: string[] = [], seen = new Set<string>();
  const instances = out.map(x => {
    if (!x.legacy) return x;
    if (!seen.has(x.model)) { seen.add(x.model); return x; }
    legacyCleared.push(x.id);
    return { ...x, legacy: false };
  });
  return { instances, rejected, legacyCleared, conflicts, remapped };
}

/** Remap incoming entries before journal merge; existing entries keep their original calibration. */
export function remapGrinderJournal(imported: unknown[], revisions: CalibrationRemap[]): unknown[] {
  return imported.map(raw => {
    if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return raw;
    const e = raw as { grinderInstanceId?: unknown; calibrationRev?: unknown };
    const r = revisions.find(r => r.id === e.grinderInstanceId && r.fromRev === e.calibrationRev);
    return r ? { ...e, calibrationRev: r.toRev } : raw;
  });
}

// ── observed personal range ────────────────────────────────────────────────────────────────────────────────
type ObsEntry = { id: string; recipeId: string; method: string; dose: number; grinderId?: string | null; grinderInstanceId?: string | null;
  calibrationRev?: number | null; beanId?: string | null; grind?: string | null; rating?: number | null };
export type RangeQuery = { grinderId: string; instanceId?: string | null; calibrationRev?: number | null; method: string; recipeId: string; beanId?: string | null };
export type RangeLevel = 'bean' | 'recipe-roast' | 'recipe' | 'method-roast' | 'method';
export type ObservedRange =
  | { level: RangeLevel; n: number; median: number; q1: number; q3: number; lo: number; hi: number; labels: [string, string]; dose: [number, number]; confidence: Confidence; entries: string[] }
  | { level: null; n: number; needed: 3 };
export const RANGE_NEEDED = 3;
const quantile = (xs: number[], p: number) => { const h = (xs.length - 1) * p, i = Math.floor(h); return i + 1 < xs.length ? xs[i] + (h - i) * (xs[i + 1] - xs[i]) : xs[i]; };
export function observedRange(grinders: readonly Grinder[], instances: readonly GrinderInstance[], beans: readonly { id: string; roast?: string | null }[],
  entries: readonly ObsEntry[], q: RangeQuery): ObservedRange {
  const g = grinders.find(x => x.id === q.grinderId);
  const x = q.instanceId ? instances.find(i => i.id === q.instanceId) ?? null : null;
  if (!g || (q.instanceId && !x)) return { level: null, n: 0, needed: RANGE_NEEDED };
  const rev = x ? q.calibrationRev ?? current(x).rev : null;
  const mine = (e: ObsEntry) => x ? (e.grinderInstanceId === x.id && e.calibrationRev === rev) || (!!x.legacy && !e.grinderInstanceId && rev === 1) : !e.grinderInstanceId;
  const obs = entries.flatMap(e => {
    if (e.grinderId !== g.id || e.method !== q.method || (e.rating ?? 0) < 4 || !mine(e)) return [];
    const step = parseSetting(g, e.grind);
    return step == null ? [] : [{ e, step }];
  });
  const roastOf = (id: string | null | undefined) => (id ? beans.find(b => b.id === id)?.roast ?? null : null);
  const roast = roastOf(q.beanId);
  const levels: [RangeLevel, boolean, (e: ObsEntry) => boolean][] = [
    ['bean', !!q.beanId, e => e.recipeId === q.recipeId && e.beanId === q.beanId],
    ['recipe-roast', !!roast, e => e.recipeId === q.recipeId && roastOf(e.beanId) === roast],
    ['recipe', true, e => e.recipeId === q.recipeId],
    ['method-roast', !!roast, e => roastOf(e.beanId) === roast],
    ['method', true, () => true]
  ];
  for (const [level, usable, match] of levels) {
    if (!usable) continue;
    const hit = obs.filter(o => match(o.e));
    if (hit.length < RANGE_NEEDED) continue;
    const xs = hit.map(o => o.step).sort((a, b) => a - b), doses = hit.map(o => o.e.dose);
    const q1 = quantile(xs, 0.25), q3 = quantile(xs, 0.75), lo = Math.round(q1), hi = Math.round(q3), n = hit.length;
    const confidence: Confidence = n < 5 ? 'low' : n >= 10 && ['bean', 'recipe-roast', 'recipe'].includes(level) && hi - lo <= 2 ? 'high' : 'medium';
    return { level, n, median: quantile(xs, 0.5), q1, q3, lo, hi, labels: [label(g, lo), label(g, hi)], dose: [Math.min(...doses), Math.max(...doses)], confidence, entries: hit.map(o => o.e.id) };
  }
  return { level: null, n: obs.length, needed: RANGE_NEEDED };
}

// ── converter ──────────────────────────────────────────────────────────────────────────────────────────────
export type ConvertReason = 'burr-geometry' | 'measure-unknown' | 'measure-differs' | 'unverified' | 'extrapolated' | 'clamped' | 'no-estimate';
export type Conversion = { result: { um: [number, number]; steps: [number, number]; labels: [string, string]; confidence: Confidence } | null; reasons: ConvertReason[] };
const WIDEN: Record<Confidence, number> = { high: 0.05, medium: 0.1, low: 0.2 };
const NONE: Conversion = { result: null, reasons: ['no-estimate'] };
/** An approximate range on another grinder, never one number. Nothing is applied automatically. */
export function convertGrind(grinders: readonly Grinder[], from: { grinderId: string; step: number; calibration?: Calibration | null },
  to: { grinderId: string; calibration?: Calibration | null }): Conversion {
  const g = grinders.find(x => x.id === from.grinderId), t = grinders.find(x => x.id === to.grinderId);
  if (!g || !t) return NONE;
  const src = (s: number): Estimate | null => {
    if (from.calibration) return readingUm(g, from.calibration, s);
    const um = umAt(g, s), c = confidence(g);
    return um == null || c == null ? null : { um, basis: 'model', extrapolated: false, confidence: c };
  };
  const max = maxStep(g) ?? Infinity;
  const a = src(Math.max(from.step - 0.5, 0)), b = src(Math.min(from.step + 0.5, max)), mid = src(from.step);
  const tc = curveConfidence(t, to.calibration ?? null);
  if (!a || !b || !mid || tc == null) return NONE;
  const measured = g.measure != null && t.measure != null;
  const conf = measured && g.measure === t.measure ? minConfidence(a.confidence, b.confidence, mid.confidence, tc) : 'low';
  const w = WIDEN[conf], A = a.um * (1 - w), B = b.um * (1 + w);
  const map = (um: number) => to.calibration ? readingFor(t, to.calibration, um) : stepFor(t, um) as StepResult;
  const lo = map(A), hi = map(B);
  if (!lo || !hi) return NONE;
  const reasons = new Set<ConvertReason>(['burr-geometry']);
  if (!measured) reasons.add('measure-unknown'); else if (g.measure !== t.measure) reasons.add('measure-differs');
  if (!g.verified || !t.verified) reasons.add('unverified');
  if (a.extrapolated || b.extrapolated || ('extrapolated' in lo && lo.extrapolated) || ('extrapolated' in hi && hi.extrapolated)) reasons.add('extrapolated');
  if (lo.clamped || hi.clamped) reasons.add('clamped');
  return { result: { um: [Math.round(A), Math.round(B)], steps: [lo.step, hi.step], labels: [label(t, lo.step), label(t, hi.step)], confidence: conf }, reasons: [...reasons].sort() };
}

/** "≈ 600 µm" text; the caller adds the grind-size estimate wording and confidence. */
export const umText = (um: number) => `≈ ${Math.round(um)} µm`;
