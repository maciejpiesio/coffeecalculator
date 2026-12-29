// Immutable brew start configuration (FIX-006, docs/superpowers/specs/2026-12-26-brew-snapshot.md,
// shared/schema/brew-snapshot.schema.json, vectors shared/test-vectors/brew-snapshot.json). Unchanged Repeat shows and starts
// the stored recipe and cup directly; only a deliberate edit re-plans, from the captured recipe and retention.
import type { Recipe, Step, Text } from './data';
import { calc, ENGINE, scaleTo, validBrew, type BrewResult, type Mode } from './brew';
import { normalizeRecipe, validRecipeShape } from './recipes';
import { grindStep, repeatGrind, type JournalEntry } from './journal';
import { normalizeWaterSnapshot, validWaterSnapshot, type WaterSnapshot } from './waterProfiles';
import schema from '../../../shared/schema/brew-snapshot.schema.json';
import recipeSchema from '../../../shared/schema/recipe.schema.json';

export type Kasuya = { balance: number; strength: number; roast: number };
export type BrewSnapshot = {
  version: 1; engine: number; recipe: Recipe; ratio: number; input: { mode: Mode; value: number };
  method: { id: string; absorption: number; yieldBased: boolean }; cup: number; retention: number;
  kasuya?: Kasuya | null;
  grinder?: { id?: string | null; name?: string | null; settingText?: string | null } | null;
  bean?: { id?: string | null; name: string } | null;
};

const KEYS = Object.keys(schema.properties);
const RECIPE_KEYS = Object.keys(recipeSchema.properties);
const STEP_KEYS = Object.keys(recipeSchema.$defs.step.properties);
const obj = (v: unknown): v is Record<string, any> => !!v && typeof v === 'object' && !Array.isArray(v);
const only = (v: Record<string, unknown>, keys: string[]) => Object.keys(v).every(k => keys.includes(k));
const finite = (n: unknown): n is number => typeof n === 'number' && Number.isFinite(n);
const optId = (v: unknown) => v == null || typeof v === 'string' && v.length > 0;
const optStr = (v: unknown) => v == null || typeof v === 'string';
const near = (a: number, b: number) => Math.abs(a - b) <= 1e-9;
const whole = (n: unknown) => n == null || Number.isInteger(n);
/** The extract a saved copy stores, rounded half-up as both clients round (Math.round). */
const extractOf = (r: Recipe, retention: number) => Math.floor(r.water - r.dose * retention + 0.5);
const pick = (o: unknown, keys: string[]) => (obj(o) ? Object.fromEntries(keys.filter(k => o[k] != null).map(k => [k, o[k]])) : o);

/** Schema shape plus the semantic invariants of the spec. Strict: unknown fields fail (readers normalize first). */
export function validSnapshot(s: any): s is BrewSnapshot {
  if (!obj(s) || !only(s, KEYS) || s.version !== 1 || !Number.isInteger(s.engine) || s.engine < 1) return false;
  const r = s.recipe, m = s.method, i = s.input;
  if (!obj(r) || !only(r, RECIPE_KEYS) || !Array.isArray(r.steps) || !r.steps.every((x: unknown) => obj(x) && only(x, STEP_KEYS))) return false;
  if (!validRecipeShape(r)) return false;
  if (!obj(i) || !only(i, ['mode', 'value']) || !['dose', 'water', 'beverage'].includes(i.mode) || !finite(i.value) || i.value <= 0) return false;
  if (!obj(m) || !only(m, ['id', 'absorption', 'yieldBased']) || typeof m.id !== 'string' || !m.id || !finite(m.absorption) || m.absorption < 0 || typeof m.yieldBased !== 'boolean') return false;
  if (!finite(s.ratio) || s.ratio <= 0 || !finite(s.retention) || s.retention < 0 || !Number.isInteger(s.cup) || s.cup <= 0) return false;
  const k = s.kasuya;
  if (k != null && !(obj(k) && only(k, ['balance', 'strength', 'roast']) && [50, 60, 70].includes(k.balance) && [1, 2, 3, 4].includes(k.strength) && [83, 88, 93].includes(k.roast))) return false;
  const g = s.grinder;
  if (g != null && !(obj(g) && only(g, ['id', 'name', 'settingText']) && optId(g.id) && optStr(g.name) && optStr(g.settingText))) return false;
  const b = s.bean;
  if (b != null && !(obj(b) && only(b, ['id', 'name']) && optId(b.id) && typeof b.name === 'string')) return false;
  // Semantic checks: resolved, quantized values that agree with each other; never a re-plan through today's engine.
  if (!near(r.dose * 10, Math.round(r.dose * 10)) || ![r.water, r.ice, r.bypass, r.targetYield].every(whole)) return false;
  if (m.id !== r.method || !(s.ratio > s.retention)) return false;
  if (m.yieldBased && (m.absorption !== 0 || s.retention !== 0 || r.targetYield != null)) return false;
  if (r.targetYield == null && !near(s.retention, m.absorption)) return false;
  const extract = extractOf(r, s.retention);
  if (!(extract > 0) || s.cup !== extract + (r.bypass ?? 0) + (r.ice ?? 0)) return false;
  return r.targetYield == null || r.targetYield === extract;
}

/** Readers: known fields only, null = absent, recursively (as normalizeRecipe / normalizeEntry). Validate afterwards. */
export function normalizeSnapshot(v: unknown): unknown {
  const s = pick(v, KEYS);
  if (!obj(s)) return s;
  if ('recipe' in s) s.recipe = normalizeRecipe(s.recipe);
  if ('input' in s) s.input = pick(s.input, ['mode', 'value']);
  if ('method' in s) s.method = pick(s.method, ['id', 'absorption', 'yieldBased']);
  if ('kasuya' in s) s.kasuya = pick(s.kasuya, ['balance', 'strength', 'roast']);
  if ('grinder' in s) s.grinder = pick(s.grinder, ['id', 'name', 'settingText']);
  if ('bean' in s) s.bean = pick(s.bean, ['id', 'name']);
  return s;
}

/** A deep copy with no shared arrays or objects; undefined members are dropped as a writer drops them. */
export const copySnapshot = <T>(v: T): T => JSON.parse(JSON.stringify(v));

/** Capture at manual draft creation or Start, from the completed plan. Same input, same snapshot, for both origins. */
export function captureSnapshot(c: Omit<BrewSnapshot, 'version' | 'engine'> & { engine?: number }): BrewSnapshot {
  const { engine = ENGINE, ...rest } = c;
  // Writers emit only schema fields: an own recipe stored by an older client may carry others.
  return normalizeSnapshot(copySnapshot({ version: 1, engine, ...rest })) as BrewSnapshot;
}

/** The journal summary a new entry carries next to its snapshot (lists, old clients); equal by construction. */
export const snapshotSummary = (s: BrewSnapshot) => ({
  recipeId: s.recipe.id, recipeName: { ...s.recipe.name }, method: s.recipe.method, dose: s.recipe.dose, water: s.recipe.water,
  ratio: s.ratio, cup: s.cup, tempC: s.recipe.tempC, grindUm: [s.recipe.grindUm[0], s.recipe.grindUm[1]] as [number, number], timeSec: s.recipe.timeSec
});
const sameText = (a: Text, b: Text) => a.pl === b.pl && a.en === b.en;
/** An attached snapshot and the entry's summary must agree; optional summary fields may be missing. Observations are free. */
export function summaryMatches(e: JournalEntry, s: BrewSnapshot): boolean {
  const r = s.recipe;
  return e.recipeId === r.id && sameText(e.recipeName, r.name) && e.method === r.method && e.dose === r.dose && e.water === r.water &&
    e.ratio === s.ratio && (e.cup == null || e.cup === s.cup) && (e.tempC == null || e.tempC === r.tempC) &&
    (e.timeSec == null || e.timeSec === r.timeSec) && (e.grindUm == null || e.grindUm[0] === r.grindUm[0] && e.grindUm[1] === r.grindUm[1]);
}

/** Plan shape the recipe screen uses: the stored result as it is. Never calc / scaleTo / planBrew to reopen it. */
export const directPlan = (s: BrewSnapshot): { res: BrewResult; ok: boolean; recipe: Recipe } =>
  ({ res: { dose: s.recipe.dose, water: s.recipe.water, beverage: s.cup }, ok: true, recipe: s.recipe });

/**
 * A deliberate mass or ratio edit: re-plan the captured recipe with its stored retention and method, the controlling field
 * fixed. Timeline, text, temperatures, valves, grind range and warnings stay; only masses, targets and cup follow.
 */
export function replanSnapshot(s: BrewSnapshot, mode: Mode, value: number, ratio: number): { res: BrewResult; ok: boolean; recipe: Recipe } {
  const base = s.recipe, ret = s.retention;
  const added = ((base.bypass ?? 0) + (base.ice ?? 0)) / base.dose;
  const { dose, water } = calc(mode, value, ratio, ret - added);
  const bad = { res: { dose, water, beverage: NaN }, ok: false, recipe: base };
  if (!validBrew(value, ratio, ret) || !(dose > 0 && water > 0)) return bad;
  const scaled = scaleTo(base, { dose, water, beverage: 0 });
  const extract = Math.round(water - dose * ret);
  if (!(extract > 0)) return bad;
  const recipe: Recipe = { ...scaled, targetYield: base.targetYield == null ? undefined : extract };
  const beverage = extract + (recipe.bypass ?? 0) + (recipe.ice ?? 0);
  const next = { ...s, recipe, ratio, cup: beverage, input: { mode, value } };
  return { res: { dose, water, beverage }, ok: validSnapshot(copySnapshot(next)), recipe };
}

/** Temperatures "Brew again" applies: entry temp (+ a temp change), steps shifted alike; never above 100 or below 0. */
export function repeatTemps(entry: JournalEntry, recipe: Recipe, change: { kind: string; delta: number } | null): { tempC: number; steps: (number | null)[] } {
  const attempt = (delta: number) => {
    const tempC = (entry.tempC ?? recipe.tempC) + delta;
    const steps = recipe.steps.map(s => s.tempC == null ? null : s.tempC + tempC - recipe.tempC);
    return [tempC, ...steps].every(t => t == null || (t >= 0 && t <= 100)) ? { tempC, steps } : null;
  };
  return (change?.kind === 'temp' ? attempt(change.delta) : null) ?? attempt(0) ?? { tempC: recipe.tempC, steps: recipe.steps.map(s => s.tempC ?? null) };
}

/** The `at` of the last step with a pour target, null without one (steep changes need it). */
export function lastPourAt(steps: readonly Step[]): number | null {
  const pours = steps.filter(s => s.to != null);
  return pours.length ? pours.at(-1)!.at : null;
}
/** A steep change: the plan and every step after the last pour (the end marker included) move by delta; pours stay. */
export function shiftSteep(r: Recipe, delta: number): Recipe {
  const pour = lastPourAt(r.steps);
  if (pour == null || r.timeSec == null) return r;
  return { ...r, timeSec: r.timeSec + delta, steps: r.steps.map(s => (s.at > pour ? { ...s, at: s.at + delta } : s)) };
}

export type SnapshotChange = { kind: 'grind' | 'temp' | 'ratio' | 'steep' | 'bypass' | 'ice'; delta: number };
/**
 * "Brew again with this change" on a snapshot: a new preview, the source untouched. applied: the preview really changed.
 * temp: every explicit temperature moves alike or none does (repeatTemps range); grind: setting text only, through the
 * recorded grinder; ratio: a re-plan with the controlling field fixed.
 */
export function applyChange(s: BrewSnapshot, change: SnapshotChange | null, lang: keyof Text = 'en'): { snapshot: BrewSnapshot; applied: boolean } {
  const out = copySnapshot(s);
  if (!change || !change.delta) return { snapshot: out, applied: false };
  if (change.kind === 'temp') {
    const r = out.recipe;
    const t = repeatTemps({ tempC: r.tempC } as JournalEntry, r, change);
    if (t.tempC === r.tempC) return { snapshot: out, applied: false };
    out.recipe = { ...r, tempC: t.tempC, steps: r.steps.map((st, i) => (t.steps[i] == null ? st : { ...st, tempC: t.steps[i]! })) };
    return { snapshot: out, applied: true };
  }
  if (change.kind === 'grind') {
    const g = out.grinder, text = g?.settingText ?? null;
    const next = g ? repeatGrind({ grind: text, grinderId: g.id } as JournalEntry, change.delta, lang) : text;
    // A clamped step is no change, even when the label text is written differently (same as Android).
    if (!g || next == null || next === text || grindStep(next, g.id) === grindStep(text, g.id)) return { snapshot: out, applied: false };
    out.grinder = { ...g, settingText: next };
    return { snapshot: out, applied: true };
  }
  if (change.kind === 'steep') {
    const recipe = shiftSteep(out.recipe, change.delta);
    if (recipe === out.recipe) return { snapshot: out, applied: false };
    const next = { ...out, recipe };
    return validSnapshot(copySnapshot(next)) ? { snapshot: next, applied: true } : { snapshot: out, applied: false };
  }
  if (change.kind === 'bypass' || change.kind === 'ice') {
    // Dilution is outside the extraction: water and steps stay, the cup is the sum of the rounded parts (brewCup).
    const r = out.recipe, grams = (r[change.kind] ?? 0) + change.delta;
    if (grams < 0) return { snapshot: out, applied: false };
    const recipe = { ...r, [change.kind]: grams };
    const cup = Math.round(r.water - r.dose * out.retention) + Math.round(recipe.bypass ?? 0) + Math.round(recipe.ice ?? 0);
    const next = { ...out, recipe, cup };
    return validSnapshot(copySnapshot(next)) ? { snapshot: next, applied: true } : { snapshot: out, applied: false };
  }
  const ratio = s.ratio + change.delta;
  const plan = replanSnapshot(s, s.input.mode, s.input.value, ratio);
  if (!plan.ok) return { snapshot: out, applied: false };
  return { snapshot: copySnapshot({ ...s, engine: ENGINE, recipe: plan.recipe, ratio, cup: plan.res.beverage }), applied: true };
}

export type Unavailable = 'noGrind' | 'grinder' | 'range';
/**
 * Journal "Brew again with this change" (BUG-008): a grind change starts from the recorded actual JournalEntry.grind, parsed on
 * the entry's own grinder, never from the start text alone. The start snapshot is cloned; the entry and its snapshot never change.
 * Missing or unparseable actual grind, other recorded equipment or a clamped target: not applied, with the reason.
 */
export function applyEntryChange(e: JournalEntry & { brewSnapshot: BrewSnapshot }, change: SnapshotChange | null, lang: keyof Text = 'en'): { snapshot: BrewSnapshot; applied: boolean; unavailable?: Unavailable } {
  if (change?.kind !== 'grind' || !change.delta) return applyChange(e.brewSnapshot, change, lang);
  const out = copySnapshot(e.brewSnapshot), g = out.grinder;
  if (!g || !g.id || g.id !== e.grinderId) return { snapshot: out, applied: false, unavailable: 'grinder' };
  const from = grindStep(e.grind, e.grinderId);
  if (from == null || !Number.isInteger(from) || from < 0) return { snapshot: out, applied: false, unavailable: 'noGrind' };
  const next = repeatGrind(e, change.delta, lang);
  if (next == null || !Number.isFinite(change.delta) || grindStep(next, g.id) !== from + change.delta) return { snapshot: out, applied: false, unavailable: 'range' };
  out.grinder = { ...g, settingText: next };
  return { snapshot: out, applied: true };
}

/** What Repeat offers: exact (a snapshot), a disclosed reconstruction from today's recipe, or nothing. */
export function repeatMode(e: JournalEntry, recipeExists: boolean): 'exact' | 'reconstruct' | 'unavailable' {
  return e.brewSnapshot ? 'exact' : recipeExists ? 'reconstruct' : 'unavailable';
}

// Session-completion Repeat: the ended session's snapshot, per tab (never Recent, never another tab's state).
const REPEAT = 'cc.swiss.repeat.v1', REPEAT_WATER = 'cc.swiss.repeat.water.v1';
let pending: BrewSnapshot | null = null, pendingWater: WaterSnapshot | null = null;
/** The session's water goes with it, so Repeat preselects that water as journal Repeat does (none: the preference). */
export function keepRepeat(s: BrewSnapshot, water?: WaterSnapshot | null) {
  pending = copySnapshot(s);
  pendingWater = water && validWaterSnapshot(water) ? copySnapshot(water) : null;
  try {
    sessionStorage.setItem(REPEAT, JSON.stringify(pending));
    if (pendingWater) sessionStorage.setItem(REPEAT_WATER, JSON.stringify(pendingWater)); else sessionStorage.removeItem(REPEAT_WATER);
  } catch { /* memory only */ }
}
export function takeRepeat(): BrewSnapshot | null {
  if (pending) return copySnapshot(pending);
  try { const v = normalizeSnapshot(JSON.parse(sessionStorage.getItem(REPEAT) ?? 'null')); return validSnapshot(v) ? v : null; } catch { return null; }
}
export function takeRepeatWater(): WaterSnapshot | null {
  if (pending) return pendingWater && copySnapshot(pendingWater);
  try { const v = normalizeWaterSnapshot(JSON.parse(sessionStorage.getItem(REPEAT_WATER) ?? 'null')); return validWaterSnapshot(v) ? v : null; } catch { return null; }
}
