import { grinders, type Recipe } from './data';
import { maxStep } from './grinder';
import { grindStep, sortJournal, type JournalEntry } from './journal';
import { replanSnapshot } from './snapshot';
import { waterDiff, WATER_FIELDS, type WaterField } from './waterProfiles';
// Moved to snapshot.ts so snapshot.ts never imports insight.ts (no cycle); re-exported for callers.
export { repeatTemps } from './snapshot';

/** rating: only for reason 'best', the rating of the brew whose grind it goes back to. */
export type Change = { kind: 'none' | 'keep' | 'grind' | 'temp' | 'ratio'; delta: number; reason: string; rating?: number };
export type Suggestion = { kind: 'grind' | 'temp' | 'ratio'; delta: number; reason: string; from: string };
export type Outcome = { applied: 'applied' | 'partial' | 'ignored' | 'mixed' | 'unknown'; result: 'improved' | 'unchanged' | 'worsened' | 'unknown' };
export type RatioPolicy = { step: number; min: number; max: number };

const none = (reason: string): Change => ({ kind: 'none', delta: 0, reason });
const POLICY: Record<string, [min: number, max: number]> = {
  ...Object.fromEntries(['v60', 'kalita', 'chemex', 'origami', 'orea', 'april', 'melitta'].map(m => [m, [12, 20]])),
  ...Object.fromEntries(['aeropress', 'frenchpress', 'clever', 'switch', 'siphon', 'phin'].map(m => [m, [3, 20]])),
  oxo: [3, 12], coldbrew: [4, 20]
};

/** Ratio lever per method (heuristic, spec "Ratio policy"); null = strength is not set by the ratio. */
export function ratioPolicy(method: string, ratio: number, recipe: Recipe | null = null): RatioPolicy | null {
  if ((recipe?.bypass ?? 0) > 0 || (recipe?.ice ?? 0) > 0) return null;
  if (method === 'espresso') return { step: 0.2, min: 1, max: 5 };
  const range = POLICY[method];
  return range ? { step: ratio < 10 ? 0.5 : 1, min: range[0], max: range[1] } : null;
}

/** Rule 10: every value the apply path would produce stays within limits. */
function tempValid(entry: JournalEntry, delta: number, recipe: Recipe | null): boolean {
  if (entry.tempC == null || entry.tempC < 50) return false;
  const t = entry.tempC + delta;
  if (t < 70 - EPS || t > 100 + EPS) return false;
  // Every shifted step stays within repeatTemps' 0–100 °C, or the apply path would drop the change.
  return !recipe || recipe.steps.every(s => s.tempC == null || (s.tempC + t - recipe.tempC >= 0 && s.tempC + t - recipe.tempC <= 100));
}
function grindValid(entry: JournalEntry, delta: number): boolean {
  const step = grindStep(entry.grind, entry.grinderId);
  if (step == null) return true; // free text: a hint turned by hand
  const g = grinders.find(x => x.id === entry.grinderId)!;
  return step + delta >= 0 && step + delta <= (maxStep(g) ?? Infinity);
}
const EPS = 1e-9; // float tolerance, same as Android (1.2 - 0.2 must reach 1)
const outside = (r: number, p: RatioPolicy) => { const d = Math.max(p.min - r, 0, r - p.max); return d <= EPS ? 0 : d; };
function ratioValid(entry: JournalEntry, delta: number, recipe: Recipe | null): boolean {
  const p = ratioPolicy(entry.method, entry.ratio, recipe)!;
  const r = entry.ratio + delta;
  if (outside(r, p) > 0 && outside(r, p) >= outside(entry.ratio, p)) return false;
  // The water the apply path produces: a snapshot re-plans with its captured input mode and retention (Repeat, applyChange).
  // A replan that fails makes the suggestion invalid, with or without maxWater (same as Android).
  const s = entry.brewSnapshot;
  const plan = s ? replanSnapshot(s, s.input.mode, s.input.value, s.ratio + delta) : null;
  if (plan && !plan.ok) return false;
  if (recipe?.maxWater == null) return true;
  return (plan ? plan.recipe.water : Math.round(entry.dose * r)) <= recipe.maxWater;
}
const valid = (entry: JournalEntry, c: Change, recipe: Recipe | null) =>
  c.kind === 'temp' ? tempValid(entry, c.delta, recipe) : c.kind === 'grind' ? grindValid(entry, c.delta) : c.kind === 'ratio' ? ratioValid(entry, c.delta, recipe) : true;

/** Rules 1–7 with rule 10 applied. */
function baseChange(entry: JournalEntry, recipe: Recipe | null): Change {
  const taste = entry.taste ?? [];
  const under = taste.includes('sour') || taste.includes('flat');
  const over = taste.includes('bitter') || taste.includes('astringent');
  const time = entry.actualSec == null || entry.timeSec == null ? 0 : entry.actualSec - entry.timeSec;
  if (!taste.length) return none('noTaste');
  if (taste.length === 1 && taste[0] === 'balanced') return { kind: 'keep', delta: 0, reason: 'balanced' };
  if (under && over) return none('mixed');
  let change: Change;
  if (under) change = time >= 15
    ? tempValid(entry, 2, recipe) ? { kind: 'temp', delta: 2, reason: 'sourSlow' } : { kind: 'grind', delta: -1, reason: 'sourSlowHot' }
    : { kind: 'grind', delta: -1, reason: time <= -15 ? 'sourFast' : 'sour' };
  else if (over) change = time <= -15
    ? tempValid(entry, -2, recipe) ? { kind: 'temp', delta: -2, reason: 'bitterFast' } : { kind: 'grind', delta: 1, reason: 'bitterFastCool' }
    : { kind: 'grind', delta: 1, reason: time >= 15 ? 'bitterSlow' : 'bitter' };
  else {
    const weak = taste.includes('weak'), strong = taste.includes('strong');
    if (weak === strong) return none('mixed');
    const policy = ratioPolicy(entry.method, entry.ratio, recipe);
    if (!policy) return none('notAdjustable');
    change = { kind: 'ratio', delta: weak ? -policy.step : policy.step, reason: weak ? 'weak' : 'strong' };
  }
  if (valid(entry, change, recipe)) return change;
  if (change.kind === 'grind') {
    const temp: Change = { kind: 'temp', delta: -2 * Math.sign(change.delta), reason: 'grindLimit' };
    return change.reason !== 'sourSlowHot' && change.reason !== 'bitterFastCool' && tempValid(entry, temp.delta, recipe) ? temp : none('atLimit');
  }
  return none('atLimit');
}

/** Same coffee: both entries have a beanId and it is equal (FIX-004). */
const sameCoffee = (a: JournalEntry, b: JournalEntry) => !!a.beanId && a.beanId === b.beanId;
const step = (e: JournalEntry, grinderId: string | null | undefined) => grindStep(e.grind, grinderId);
const r1 = (n: number) => Math.round(n * 10) / 10;

export function nextChange(entry: JournalEntry, history: JournalEntry[] = [], recipe: Recipe | null = null): Change {
  let change = baseChange(entry, recipe);
  const earlier = sortJournal(history.filter(e => e.brewedAt < entry.brewedAt && e.recipeId === entry.recipeId && sameCoffee(e, entry)));
  // Rule 9: back to the best-rated grind of this coffee, when it lies in the suggested direction.
  const at = change.kind === 'grind' ? step(entry, entry.grinderId) : null;
  if (at != null) {
    const best = earlier.filter(e => (e.rating ?? 0) > (entry.rating ?? 0) && (e.grinderId == null || e.grinderId === entry.grinderId) && step(e, entry.grinderId) != null)
      .sort((a, b) => b.rating! - a.rating! || b.brewedAt - a.brewedAt)[0];
    const delta = best ? step(best, entry.grinderId)! - at : 0;
    if (delta && Math.sign(delta) === Math.sign(change.delta)) return { kind: 'grind', delta, reason: 'best', rating: best.rating! };
  }
  // Rule 8: the same change was made for this coffee and did not help: switch the lever.
  if (change.kind === 'grind' || change.kind === 'temp') {
    const source = entry.suggestion ? earlier.find(e => e.id === entry.suggestion!.from) : earlier[0];
    const shown = !source ? null : entry.suggestion ?? nextChange(source, [], recipe);
    if (source && shown && shown.kind === change.kind && Math.sign(shown.delta) === Math.sign(change.delta)) {
      const outcome = suggestionOutcome(entry, source, shown);
      const switched: Change = change.kind === 'grind'
        ? { kind: 'temp', delta: -2 * Math.sign(change.delta), reason: 'switchLever' }
        : { kind: 'grind', delta: -Math.sign(change.delta), reason: 'switchLever' };
      if (outcome.applied === 'applied' && outcome.result !== 'improved' && outcome.result !== 'unknown' && valid(entry, switched, recipe)) change = switched;
    }
  }
  return change;
}

/** Was the shown change made between source and entry, and did the rating move? (FIX-002) */
export function suggestionOutcome(entry: JournalEntry, source: JournalEntry, shown: Pick<Change, 'kind' | 'delta'>): Outcome {
  const result: Outcome['result'] = entry.rating == null || source.rating == null ? 'unknown'
    : entry.rating > source.rating ? 'improved' : entry.rating < source.rating ? 'worsened' : 'unchanged';
  let d: number | null = null;
  if (shown.kind === 'grind') {
    const a = step(entry, entry.grinderId), b = step(source, entry.grinderId);
    if (a != null && b != null && source.grinderId === entry.grinderId) d = a - b;
  } else if (shown.kind === 'temp') d = entry.tempC != null && source.tempC != null ? entry.tempC - source.tempC : null;
  else if (shown.kind === 'ratio') d = entry.ratio - source.ratio;
  if (d == null) return { applied: 'unknown', result };
  if (Math.abs(d) < 1e-9 || Math.sign(d) !== Math.sign(shown.delta)) return { applied: 'ignored', result };
  const grindOf = (e: JournalEntry) => step(e, e.grinderId) ?? e.grind?.trim() ?? null;
  const others = [
    shown.kind !== 'grind' && grindOf(entry) !== grindOf(source),
    (entry.grinderId ?? null) !== (source.grinderId ?? null),
    shown.kind !== 'temp' && (entry.tempC ?? null) !== (source.tempC ?? null),
    shown.kind !== 'ratio' && r1(entry.ratio) !== r1(source.ratio),
    r1(entry.dose) !== r1(source.dose)
  ];
  if (others.some(Boolean)) return { applied: 'mixed', result };
  const exact = shown.kind === 'grind' ? d === shown.delta : Math.abs(d - shown.delta) <= 0.05 + 1e-9;
  return { applied: exact ? 'applied' : 'partial', result };
}

/** Descriptive "Changes since last time": same recipe and the same bean state (FIX-004). */
export function previousEntry(entries: JournalEntry[], entry: JournalEntry): JournalEntry | null {
  return sortJournal(entries.filter(e => e.brewedAt < entry.brewedAt && e.recipeId === entry.recipeId && (e.beanId || null) === (entry.beanId || null)))[0] ?? null;
}
export const DIFF_FIELDS = ['bean', 'grinder', 'grind', 'dose', 'water', 'ratio', 'tempC', 'actualSec', 'rating', 'taste'] as const;
export type DiffField = typeof DIFF_FIELDS[number];
export function diffEntries(a: JournalEntry, b: JournalEntry) {
  const value = (e: JournalEntry, field: DiffField): string | number | string[] | null => {
    if (field === 'bean') return e.beanId || e.bean || null;
    if (field === 'grinder') return e.grinderId || null;
    if (field === 'taste') return e.taste?.length ? [...e.taste].sort() : null;
    const v = e[field];
    if (v == null || v === '') return null;
    if (field === 'dose' || field === 'ratio') return r1(v as number);
    if (field === 'water') return Math.round(v as number);
    return v;
  };
  const rows: { field: DiffField | WaterField; a: unknown; b: unknown }[] = DIFF_FIELDS.flatMap(field => {
    const av = value(a, field), bv = value(b, field);
    return JSON.stringify(av) === JSON.stringify(bv) ? [] : [{ field, a: av, b: bv }];
  });
  return [...rows, ...waterDiff(a.waterSnapshot, b.waterSnapshot)];
}
/** The fields a comparison looks at: the water rows only when either entry recorded a water. */
export const comparedFields = (a: JournalEntry, b: JournalEntry) => (a.waterSnapshot || b.waterSnapshot ? DIFF_FIELDS.length + WATER_FIELDS.length : DIFF_FIELDS.length);
