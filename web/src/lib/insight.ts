import { grinders, type Recipe } from './data';
import { maxStep } from './grinder';
import { grindStep, sortJournal, type JournalEntry } from './journal';
import { lastPourAt, replanSnapshot } from './snapshot';
import { grindLabel } from './brew';
import { waterDiff, WATER_FIELDS, type WaterField } from './waterProfiles';
import { comparisonDetails, controls, quantize, sameGrinder, settingStep } from './comparison';
// Moved to snapshot.ts so snapshot.ts never imports insight.ts (no cycle); re-exported for callers.
export { repeatTemps } from './snapshot';

/** rating: for reason 'best' and 'revert', the rating of the brew the change goes back to. */
export type Change = { kind: Kind; delta: number; reason: string; rating?: number };
export type Kind = 'none' | 'keep' | Lever | 'revert';
export type Suggestion = { kind: 'grind' | 'temp' | 'ratio'; delta: number; reason: string; from: string };
export type Outcome = { applied: 'applied' | 'partial' | 'ignored' | 'mixed' | 'unknown'; result: 'improved' | 'unchanged' | 'worsened' | 'unknown' };
export type RatioPolicy = { step: number; min: number; max: number };

// 1.17.0 dial-in engine (spec docs/superpowers/specs/2026-12-29-dial-in-engine.md, ENGINE-001…008). Android: domain/Insight.kt.
/** Dial-in rules version stored in a record (1.12.2 counts as 1); provenance only. */
export const DIAL_IN = 2;
export type Lever = 'grind' | 'temp' | 'ratio' | 'steep' | 'bypass' | 'ice';
export type StrategyId = 'pourOver' | 'immersion' | 'hybrid' | 'aeropress' | 'oxo' | 'espresso' | 'moka' | 'coldBrew' | 'iced' | 'unknown';
export type TimeRule = { signal: 'drawdown' | 'total' | 'shot' | 'none'; minSec: number | null; fraction: number | null; decides: boolean };
export type Strategy = { strategy: StrategyId; levers: Lever[]; time: TimeRule; ratioPolicy: string | null };
export type Observation = { kind: 'taste' | 'time' | 'rating' | 'water' | 'history' | 'roast' | 'age' | 'equipment'; code: string; value?: number | null; entry?: string | null };
export type Constraint = { lever: Lever; code: 'equipment' | 'noValue' | 'range' | 'capacity' | 'notAdjustable' | 'tried' };
export type GrindValue = { step: number | null; text: string | null };
export type RecEvent = { status: 'accepted' | 'dismissed'; at: number };
export type Ask = 'taste' | 'time' | 'rating' | 'repeat' | 'flow';
export type Recommendation = {
  version: 1; id: string; from: string; engine: number; rule: string; kind: Kind; delta: number; reason: string;
  previous: number | GrindValue | null; proposed: number | GrindValue | null; revertTo: string | null; rating: number | null;
  ask: Ask | null; confidence: 'high' | 'medium' | 'low' | null; basis: 'evidence' | 'heuristic' | 'personal' | null;
  observations: Observation[]; constraints: Constraint[];
  equipment: { method: string; strategy: StrategyId; grinderId: string | null; grinderInstanceId: string | null; calibrationRev: number | null };
  inputs: { rating: number | null; taste: string[] | null; tasteDetail: string[] | null; actualSec: number | null };
  events: RecEvent[];
};
export type DialInBean = { id: string; roast?: string | null; roastedOn?: string | null };
export type DialInContext = { bean?: DialInBean | null } | null;
export type RecStatus = 'proposed' | 'accepted' | 'applied' | 'ignored' | 'dismissed' | 'superseded' | 'improved' | 'unchanged' | 'worsened' | 'inconclusive';

const POLICY: Record<string, [min: number, max: number]> = {
  ...Object.fromEntries(['v60', 'kalita', 'chemex', 'origami', 'orea', 'april', 'melitta'].map(m => [m, [12, 20]])),
  ...Object.fromEntries(['aeropress', 'frenchpress', 'clever', 'switch', 'siphon', 'phin'].map(m => [m, [3, 20]])),
  oxo: [3, 12], coldbrew: [4, 20]
};
/** R3 relative notch: 6 % of the ratio, one decimal, at least 0.1; espresso 0.2 (yield). */
const ratioStep = (method: string, ratio: number) => (method === 'espresso' ? 0.2 : Math.max(0.1, Math.round(ratio * 0.6) / 10));

/** Ratio lever per method (heuristic, spec "Ratio policy"); null = strength is not set by the ratio. */
export function ratioPolicy(method: string, ratio: number, recipe: Recipe | null = null): RatioPolicy | null {
  if ((recipe?.bypass ?? 0) > 0 || (recipe?.ice ?? 0) > 0) return null;
  if (method === 'espresso') return { step: 0.2, min: 1, max: 5 };
  const range = POLICY[method];
  return range ? { step: ratioStep(method, ratio), min: range[0], max: range[1] } : null;
}

const STRATEGY: Record<string, StrategyId> = {
  ...Object.fromEntries(['v60', 'kalita', 'chemex', 'origami', 'orea', 'april', 'melitta', 'phin'].map(m => [m, 'pourOver'])),
  frenchpress: 'immersion', siphon: 'immersion', clever: 'hybrid', switch: 'hybrid',
  aeropress: 'aeropress', oxo: 'oxo', espresso: 'espresso', moka: 'moka', coldbrew: 'coldBrew', iced: 'iced'
};
const LEVERS: Record<StrategyId, Lever[]> = {
  pourOver: ['grind', 'temp'], immersion: ['grind', 'temp', 'steep'], hybrid: ['grind', 'temp', 'steep'], aeropress: ['grind', 'temp', 'steep'],
  oxo: ['grind', 'temp'], espresso: ['grind'], moka: ['grind'], coldBrew: ['grind', 'steep'], iced: ['grind', 'temp'], unknown: ['grind', 'temp']
};
const ORDER: Lever[] = ['grind', 'temp', 'ratio', 'steep', 'bypass', 'ice'];
const flowTime = (signal: 'drawdown' | 'total'): TimeRule => ({ signal, minSec: 15, fraction: 0.1, decides: true });
const NO_TIME: TimeRule = { signal: 'none', minSec: null, fraction: null, decides: false };
const TIME: Record<StrategyId, TimeRule> = {
  pourOver: flowTime('drawdown'), immersion: NO_TIME, hybrid: flowTime('drawdown'), aeropress: NO_TIME, oxo: flowTime('total'),
  espresso: { signal: 'shot', minSec: 5, fraction: 0, decides: false }, moka: NO_TIME, coldBrew: NO_TIME, iced: flowTime('drawdown'), unknown: flowTime('total')
};
/** ENGINE-002. bypass, ice: grams of the brew snapshot's recipe (null without a snapshot). */
export function strategyFor(method: string, bypass: number | null, ice: number | null): Strategy {
  const strategy = STRATEGY[method] ?? 'unknown';
  const strength: Lever | null = strategy === 'espresso' ? 'ratio' : (bypass ?? 0) > 0 ? 'bypass' : (ice ?? 0) > 0 ? 'ice' : POLICY[method] ? 'ratio' : null;
  const levers = ORDER.filter(l => LEVERS[strategy].includes(l) || l === strength);
  return { strategy, levers, time: { ...TIME[strategy] }, ratioPolicy: strength === 'ratio' ? method : null };
}
const strategyOf = (e: JournalEntry) => {
  const r = e.brewSnapshot?.recipe;
  return strategyFor(e.method, r ? r.bypass ?? null : null, r ? r.ice ?? null : null);
};

const DEFECTS = ['sour', 'flat', 'bitter', 'astringent', 'weak', 'strong', 'hollow', 'heavy'];
const POSITIVES = ['balanced', 'sweet', 'clean', 'acidity'];
export type TasteModel = { defects: string[]; positives: string[]; extraction: 'under' | 'over' | 'mixed' | 'none'; strength: 'strong' | 'weak' | 'mixed' | 'none' };
/** ENGINE-003: flat and astringent are no extraction direction; heavy counts as strong; positives never trigger a change. */
export function tasteModel(taste: readonly string[] | null | undefined, tasteDetail: readonly string[] | null | undefined): TasteModel {
  const tags = new Set([...(taste ?? []), ...(tasteDetail ?? [])]);
  const has = (t: string) => tags.has(t);
  const strong = has('strong') || has('heavy');
  return {
    defects: DEFECTS.filter(has), positives: POSITIVES.filter(has),
    extraction: has('sour') && has('bitter') ? 'mixed' : has('sour') ? 'under' : has('bitter') ? 'over' : 'none',
    strength: strong && has('weak') ? 'mixed' : strong ? 'strong' : has('weak') ? 'weak' : 'none'
  };
}
const modelOf = (e: JournalEntry) => tasteModel(e.taste, e.tasteDetail);

export type TimeSignal = { code: 'slow' | 'fast' | 'onTarget' | 'unknown' | 'none'; value: number | null };
/** ENGINE-004 C1: slow at or above max(minSec, fraction × plan), fast at or below its negative. */
export function timeSignal(e: Pick<JournalEntry, 'timeSec' | 'actualSec'>, s: Strategy): TimeSignal {
  if (s.time.signal === 'none') return { code: 'none', value: null };
  if (e.actualSec == null || e.timeSec == null) return { code: 'unknown', value: null };
  const d = e.actualSec - e.timeSec, limit = Math.max(s.time.minSec!, s.time.fraction! * e.timeSec);
  return { code: d >= limit - EPS ? 'slow' : d <= -limit + EPS ? 'fast' : 'onTarget', value: d };
}
/** Whole UTC days from roastedOn 00:00 UTC to the brew; null for no date, a malformed one or one after the brew. */
export function beanAge(brewedAt: number, roastedOn: string | null | undefined): { days: number; code: 'fresh' | 'old' | null } | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(roastedOn ?? '');
  if (!m) return null;
  const t = Date.UTC(+m[1], +m[2] - 1, +m[3]);
  if (new Date(t).toISOString().slice(0, 10) !== roastedOn || brewedAt < t) return null;
  const days = Math.floor((brewedAt - t) / 86_400_000);
  return { days, code: days <= 3 ? 'fresh' : days >= 42 ? 'old' : null };
}
export type Param = 'recipe' | 'bean' | 'grinder' | 'grind' | 'tempC' | 'ratio' | 'dose' | 'water';
/** The significant parameters that differ (time, rating and taste are outcomes, water mass is not compared). */
export function comparable(a: JournalEntry, b: JournalEntry): Param[] {
  const out: Param[] = [];
  if (a.recipeId !== b.recipeId) out.push('recipe');
  if ((a.beanId ?? null) !== (b.beanId ?? null)) out.push('bean');
  const otherGrinder = (a.grinderId ?? null) !== (b.grinderId ?? null);
  if (otherGrinder) out.push('grinder');
  const sa = step(a, a.grinderId), sb = step(b, a.grinderId);
  if (otherGrinder || (sa != null && sb != null ? sa !== sb : (a.grind?.trim() ?? '') !== (b.grind?.trim() ?? ''))) out.push('grind');
  if ((a.tempC ?? null) !== (b.tempC ?? null)) out.push('tempC');
  if (r1(a.ratio) !== r1(b.ratio)) out.push('ratio');
  if (r1(a.dose) !== r1(b.dose)) out.push('dose');
  const water = (e: JournalEntry) => (e.waterSnapshot ? `${e.waterSnapshot.profileId}#${e.waterSnapshot.revision}` : null);
  if (water(a) !== water(b)) out.push('water');
  return out;
}
/** N1: steps for a 40 µm change (15 µm espresso); 1 without a µm model, for free text or an unknown grinder. */
export function grindNotch(e: JournalEntry): number {
  const g = grinders.find(x => x.id === e.grinderId);
  if (!g || step(e, e.grinderId) == null) return 1;
  const target = strategyFor(e.method, null, null).strategy === 'espresso' ? 15 : 40;
  const pts = g.points ?? [];
  const per = g.umPerStep ?? (pts.length >= 2 ? (pts.at(-1)!.um - pts[0].um) / (pts.at(-1)!.step - pts[0].step) : null);
  return per && per > 0 ? Math.max(1, Math.round(target / per)) : 1;
}
const kh = (e: JournalEntry) => e.waterSnapshot?.result?.kh ?? null;
/** Taste, time, rating, water, roast and age facts in the spec's order; the bean counts only when it is the entry's. */
export function observations(e: JournalEntry, bean: DialInBean | null): Observation[] {
  const b = bean && bean.id === e.beanId ? bean : null, m = modelOf(e), t = timeSignal(e, strategyOf(e));
  const age = beanAge(e.brewedAt, b?.roastedOn);
  const out: Observation[] = [...m.defects, ...m.positives].map(code => ({ kind: 'taste' as const, code }));
  if (t.code !== 'none') out.push({ kind: 'time', code: t.code, value: t.value });
  if (e.rating != null) out.push({ kind: 'rating', code: 'rating', value: e.rating });
  const k = kh(e);
  if (k != null && k > 40) out.push({ kind: 'water', code: 'highKh', value: k });
  if (b?.roast === 'light' || b?.roast === 'dark') out.push({ kind: 'roast', code: b.roast });
  if (age?.code) out.push({ kind: 'age', code: age.code, value: age.days });
  return out;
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
function ratioCheck(entry: JournalEntry, delta: number, recipe: Recipe | null): Constraint['code'] | null {
  const p = ratioPolicy(entry.method, entry.ratio, recipe);
  if (!p) return 'notAdjustable';
  const r = entry.ratio + delta;
  if (outside(r, p) > 0 && outside(r, p) >= outside(entry.ratio, p)) return 'range';
  // The water the apply path produces: a snapshot re-plans with its captured input mode and retention (Repeat, applyChange).
  // A replan that fails makes the suggestion invalid, with or without maxWater (same as Android).
  const s = entry.brewSnapshot;
  const plan = s ? replanSnapshot(s, s.input.mode, s.input.value, s.ratio + delta) : null;
  if (plan && !plan.ok) return 'range';
  if (recipe?.maxWater == null) return null;
  return (plan ? plan.recipe.water : Math.round(entry.dose * r)) <= recipe.maxWater ? null : 'capacity';
}
/** Steep: needs steps with a last pour; every later step stays after it; plan within 20 min (cold brew 24 h). */
function steepCheck(entry: JournalEntry, delta: number, recipe: Recipe | null, cold: boolean): Constraint['code'] | null {
  const steps = (entry.brewSnapshot?.recipe ?? recipe)?.steps;
  const pour = steps ? lastPourAt(steps) : null;
  if (pour == null || entry.timeSec == null) return 'noValue';
  const plan = entry.timeSec + delta;
  if (plan > (cold ? 86_400 : 1200) || plan <= pour || steps!.some(s => s.at > pour && s.at + delta <= pour)) return 'range';
  return null;
}
function dilutionCheck(entry: JournalEntry, lever: 'bypass' | 'ice', delta: number): Constraint['code'] | null {
  const r = entry.brewSnapshot?.recipe;
  if (!r) return 'notAdjustable';
  const grams = r[lever] ?? 0;
  if (grams + delta < 0) return 'range';
  return (r.water + (r.bypass ?? 0) + (r.ice ?? 0) + delta) / r.dose <= (POLICY[entry.method]?.[1] ?? 20) + EPS ? null : 'range';
}
const dilutionNotch = (grams: number) => Math.max(1, Math.round(grams * 0.1));

const sameCoffee = (a: JournalEntry, b: JournalEntry) => !!a.beanId && a.beanId === b.beanId;
const step = (e: JournalEntry, grinderId: string | null | undefined) => grindStep(e.grind, grinderId);
const r1 = (n: number) => Math.round(n * 10) / 10;
const sign = Math.sign;

type Cand = { lever: Lever; delta: number; reason: string; rule: string };
type Fixed = { kind: 'none' | 'keep'; reason: string; rule: string; ask?: Ask | null };
const EVIDENCE = new Set(['weak', 'strong', 'sour', 'sourFast', 'sourSteep', 'bitterSteep', 'astringent']);
const PERSONAL = new Set(['best', 'switchLever', 'tried', 'oscillation', 'revert']);
const SOURISH = new Set(['sour', 'sourFast', 'sourSteep', 'sourYield']);
const BITTERISH = new Set(['bitter', 'bitterSlow', 'bitterRatio', 'bitterSteep', 'bitterYield']);
const PERCOLATION: StrategyId[] = ['pourOver', 'oxo', 'iced', 'unknown'];

/** ENGINE-005/006: at most one explainable change for the next brew of this entry, with its reasons and limits. */
export function recommend(entry: JournalEntry, history: JournalEntry[] = [], recipe: Recipe | null = null, context: DialInContext = null): Recommendation {
  const s = strategyOf(entry), st = s.strategy, model = modelOf(entry), time = timeSignal(entry, s);
  const bean = context?.bean && context.bean.id === entry.beanId ? context.bean : null;
  const age = beanAge(entry.brewedAt, bean?.roastedOn);
  const notch = grindNotch(entry), at = step(entry, entry.grinderId);
  const snap = entry.brewSnapshot?.recipe ?? null;
  const constraints: Constraint[] = [], history$: Observation[] = [];
  const reject = (lever: Lever, code: Constraint['code']) => {
    if (!constraints.some(c => c.lever === lever && c.code === code)) constraints.push({ lever, code });
  };
  const check = (lever: Lever, delta: number): Constraint['code'] | null => {
    if (!s.levers.includes(lever)) return 'notAdjustable';
    switch (lever) {
      case 'grind': return grindValid(entry, delta) ? null : 'range';
      case 'temp': return entry.tempC == null ? 'noValue' : entry.tempC < 50 ? 'equipment' : tempValid(entry, delta, recipe) ? null : 'range';
      case 'ratio': return ratioCheck(entry, delta, recipe);
      case 'steep': return steepCheck(entry, delta, recipe, st === 'coldBrew');
      default: return dilutionCheck(entry, lever, delta);
    }
  };
  const strengthLever: Lever = s.levers.find(l => l === 'ratio' || l === 'bypass' || l === 'ice') ?? 'ratio';
  const strengthDelta = (dir: number) => dir * (strengthLever === 'ratio' ? ratioStep(entry.method, entry.ratio) : dilutionNotch(snap?.[strengthLever] ?? 0));
  const strength = (dir: number, reason: string, rule: string): Cand => ({ lever: strengthLever, delta: strengthDelta(dir), reason, rule });
  // A rejected grind notch tries the paired temperature (R12), where the strategy has one.
  const grind = (dir: number, reason: string, rule: string): Cand[] => [{ lever: 'grind', delta: dir * notch, reason, rule },
    ...(s.levers.includes('temp') ? [{ lever: 'temp' as const, delta: -2 * dir, reason: 'grindLimit', rule: 'R12' }] : [])];
  const pick = (cands: Cand[]): Cand | null => {
    for (const c of cands) { const code = check(c.lever, c.delta); if (!code) return c; reject(c.lever, code); }
    return null;
  };
  const exhausted = (): Fixed => ({ kind: 'none', reason: constraints.some(c => c.code === 'range' || c.code === 'capacity') ? 'atLimit' : 'notAdjustable', rule: 'L10' });

  function decide(): Cand | Fixed {
    const { defects, positives } = model, has = (t: string) => defects.includes(t);
    const sour = has('sour'), bitter = has('bitter'), astringent = has('astringent'), extraction = sour || bitter || astringent;
    if (!defects.length && !positives.length) return { kind: 'none', reason: 'noTaste', rule: 'R1', ask: 'taste' };
    if (!defects.length) return { kind: 'keep', reason: positives.includes('balanced') ? 'balanced' : 'positive', rule: 'R2' };
    if (sour && positives.includes('acidity')) return { kind: 'none', reason: 'mixedAcidity', rule: 'R2', ask: 'repeat' };
    // R3: strength first.
    if (model.strength === 'mixed') return { kind: 'none', reason: 'mixed', rule: 'R3', ask: 'repeat' };
    if (model.strength === 'strong' || (model.strength === 'weak' && !extraction)) {
      const dir = model.strength === 'strong' ? 1 : -1;
      const suffix = strengthLever === 'bypass' ? 'Bypass' : strengthLever === 'ice' ? 'Ice' : '';
      const c = pick([strength(dir, model.strength + suffix, suffix ? 'R9' : 'R3')]);
      if (c) return c;
      if (!extraction) return exhausted();
    }
    // R7: astringency is fines or channeling where the flow decides, else the bean.
    if (astringent) {
      if (PERCOLATION.includes(st) || st === 'espresso' || st === 'moka' || (st === 'hybrid' && time.code === 'slow'))
        return pick([{ lever: 'grind', delta: notch, reason: 'astringent', rule: 'R7' }]) ?? exhausted();
      if (!sour && !bitter) return { kind: 'keep', reason: 'astringentBean', rule: 'R7' };
    }
    // R6: these combinations point to uneven flow, not one setting.
    if (s.time.decides) {
      if ((sour && time.code === 'slow') || (bitter && time.code === 'fast') || (sour && bitter)) return { kind: 'none', reason: 'uneven', rule: 'R6', ask: 'flow' };
    } else if (sour && bitter) return { kind: 'none', reason: 'mixed', rule: 'R6', ask: 'repeat' };
    if (sour) {
      if (PERCOLATION.includes(st)) return pick(grind(-1, time.code === 'fast' ? 'sourFast' : 'sour', 'R4')) ?? exhausted();
      if (st === 'immersion' || st === 'aeropress' || st === 'hybrid')
        return pick([{ lever: 'steep', delta: 30, reason: 'sourSteep', rule: 'R10' }, ...grind(-1, 'sour', 'R10')]) ?? exhausted();
      if (st === 'coldBrew') {
        const steps = (snap ?? recipe)?.steps;
        if (steps && lastPourAt(steps) != null && entry.timeSec != null && entry.timeSec >= 25_200) return { kind: 'none', reason: 'atEquilibrium', rule: 'R10' };
        return pick([{ lever: 'steep', delta: 3600, reason: 'sourSteep', rule: 'R10' }, ...grind(-1, 'sour', 'R10')]) ?? exhausted();
      }
      if (st === 'espresso') return pick([{ lever: 'ratio', delta: 0.2, reason: 'sourYield', rule: 'R8' }]) ?? exhausted();
      return { kind: 'none', reason: 'notModelled', rule: 'R8' }; // moka
    }
    if (bitter) {
      const coarser = time.code === 'slow' ? 'bitterSlow' : 'bitter';
      if (st === 'pourOver' || st === 'iced' || st === 'unknown')
        return pick([...(bean?.roast === 'dark' ? [strength(1, 'bitterDark', 'R5')] : []), ...grind(1, coarser, 'R5')]) ?? exhausted();
      if (st === 'oxo' || st === 'hybrid') return pick([strength(1, 'bitterRatio', 'R5'), ...grind(1, coarser, 'R5')]) ?? exhausted();
      if (st === 'immersion' || st === 'aeropress')
        return pick([{ lever: 'steep', delta: -30, reason: 'bitterSteep', rule: 'R10' }, strength(1, 'bitterRatio', 'R10'), ...grind(1, 'bitter', 'R10')]) ?? exhausted();
      if (st === 'coldBrew') return pick([strength(1, 'bitterRatio', 'R10'), ...grind(1, 'bitter', 'R10')]) ?? exhausted();
      if (st === 'espresso') return pick([{ lever: 'ratio', delta: -0.2, reason: 'bitterYield', rule: 'R8' }]) ?? exhausted();
      return pick(grind(1, 'bitter', 'R5')) ?? exhausted(); // moka
    }
    // R11: flat alone is not under-extraction; hollow (alone or with flat) has no direction.
    if (defects.length === 1 && has('flat')) {
      const k = kh(entry);
      if (k != null && k > 40) return { kind: 'none', reason: 'flatWater', rule: 'R11' };
      if (age?.code === 'old') return { kind: 'none', reason: 'flatBean', rule: 'R11' };
      return { kind: 'none', reason: 'flat', rule: 'R11', ask: 'repeat' };
    }
    return extraction ? exhausted() : { kind: 'none', reason: 'unclear', rule: 'R11', ask: 'repeat' };
  }

  let result: Cand | Fixed | { kind: 'revert'; reason: 'revert'; rule: 'L2'; revertTo: string; rating: number } = decide();
  let rating: number | null = null;
  const earlier = sortJournal(history.filter(e => e.brewedAt < entry.brewedAt && e.recipeId === entry.recipeId && sameCoffee(e, entry)));
  if ('lever' in result) {
    let c: Cand = result;
    // H9: back to the best-rated grind of this coffee, when it lies in the suggested direction.
    let best = false;
    if (c.lever === 'grind' && at != null) {
      // Same model and physical tuple (or model-only on both sides), and every other recorded control comparable.
      const top = earlier.filter(e => (e.rating ?? 0) > (entry.rating ?? 0) && step(e, entry.grinderId) != null && h9Comparable(e, entry))
        .filter(e => { const d = step(e, entry.grinderId)! - at; return d !== 0 && sign(d) === sign(c.delta) && !check('grind', d); })
        .sort((a, b) => b.rating! - a.rating! || b.brewedAt - a.brewedAt || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))[0];
      const delta = top ? step(top, entry.grinderId)! - at : 0;
      if (delta && sign(delta) === sign(c.delta)) {
        c = { lever: 'grind', delta, reason: 'best', rule: 'H9' }; rating = top.rating!; best = true;
        history$.push({ kind: 'history', code: 'best', value: top.rating!, entry: top.id });
      }
    }
    // H8: the same change was made for this coffee and did not help: switch the lever.
    const switched = (x: Cand, reason: string, rule: string): Cand | null => x.lever === 'grind' ? { lever: 'temp', delta: -2 * sign(x.delta), reason, rule }
      : x.lever === 'temp' ? { lever: 'grind', delta: -sign(x.delta) * notch, reason, rule } : null;
    if (!best && (c.lever === 'grind' || c.lever === 'temp')) {
      const source = entry.suggestion ? earlier.find(e => e.id === entry.suggestion!.from) : earlier[0];
      const shown = !source ? null : entry.suggestion ?? nextChange(source, [], recipe);
      if (source && shown && shown.kind === c.lever && sign(shown.delta) === sign(c.delta)) {
        const outcome = suggestionOutcome(entry, source, shown);
        const sw = switched(c, 'switchLever', 'H8')!;
        if (outcome.applied === 'applied' && outcome.result !== 'improved' && outcome.result !== 'unknown' && !check(sw.lever, sw.delta)) {
          c = sw; history$.push({ kind: 'history', code: 'switchLever', entry: source.id });
        }
      }
    }
    // L1: never a target that rated lower (tried) or the same with the opposite defect (oscillation) in a comparable brew.
    const blocker = (x: Cand) => {
      if (entry.rating == null) return null;
      for (const e of earlier) {
        if (e.rating == null || !sameValue(entry, e, x)) continue;
        // Complete comparable controls except exactly the target lever and its verified descendants.
        const ctx = controls(e, entry, x.lever);
        if (ctx.different.length || ctx.unknown.length) continue;
        if (e.rating < entry.rating) return { e, code: 'tried' };
        const a = modelOf(entry).extraction, b = modelOf(e).extraction;
        if (e.rating === entry.rating && ((a === 'under' && b === 'over') || (a === 'over' && b === 'under'))) return { e, code: 'oscillation' };
      }
      return null;
    };
    const blocked = best ? null : blocker(c);
    if (blocked) {
      reject(c.lever, 'tried');
      history$.push({ kind: 'history', code: blocked.code, value: blocked.e.rating!, entry: blocked.e.id });
      const sw = switched(c, blocked.code, 'L1');
      const code = sw && check(sw.lever, sw.delta);
      if (sw && code) reject(sw.lever, code);
      else if (sw && blocker(sw)) reject(sw.lever, 'tried');
      if (sw && !code && !blocker(sw)) c = sw;
      else {
        // L2: back to the best-rated earlier brew of this coffee that rated higher; L3: nothing simple left.
        const top = earlier.filter(e => e.rating != null && e.rating > (entry.rating ?? 0)).sort((a, b) => b.rating! - a.rating! || b.brewedAt - a.brewedAt)[0];
        if (top) {
          history$.push({ kind: 'history', code: 'revert', value: top.rating!, entry: top.id });
          rating = top.rating!;
          result = { kind: 'revert', reason: 'revert', rule: 'L2', revertTo: top.id, rating: top.rating! };
        } else result = { kind: 'none', reason: 'explored', rule: 'L3', ask: 'repeat' };
      }
    }
    if ('lever' in result) result = c;
  }

  const kind: Kind = 'lever' in result ? result.lever : result.kind;
  const delta = 'lever' in result ? result.delta : 0;
  const reason = result.reason;
  // previous / proposed in the lever's own unit.
  let previous: Recommendation['previous'] = null, proposed: Recommendation['proposed'] = null;
  if (kind === 'grind') {
    const text = entry.grind?.trim() ? entry.grind : null;
    if (text != null || at != null) previous = { step: at, text };
    if (at != null) proposed = { step: at + delta, text: grindLabel(at + delta, grinders.find(g => g.id === entry.grinderId)!) };
  } else if (kind === 'temp' && entry.tempC != null) { previous = entry.tempC; proposed = entry.tempC + delta; }
  else if (kind === 'ratio') { previous = entry.ratio; proposed = entry.ratio + delta; }
  else if (kind === 'steep' && entry.timeSec != null) { previous = entry.timeSec; proposed = entry.timeSec + delta; }
  else if ((kind === 'bypass' || kind === 'ice') && snap) { previous = snap[kind] ?? 0; proposed = (snap[kind] ?? 0) + delta; }

  const obs = [...observations(entry, bean), ...history$];
  if (kind === 'grind' && at == null) obs.push({ kind: 'equipment', code: entry.grind?.trim() ? 'grindText' : 'noGrind' });

  let confidence: Recommendation['confidence'] = null, basis: Recommendation['basis'] = null;
  if (kind !== 'none') {
    const LEVELS = ['low', 'medium', 'high'] as const;
    let level = reason === 'best' || reason === 'revert' ? 2 : PERSONAL.has(reason) || (kind === 'keep' && reason !== 'astringentBean') || EVIDENCE.has(reason) ? 1 : 0;
    if ((bean?.roast === 'light' && SOURISH.has(reason)) || (bean?.roast === 'dark' && BITTERISH.has(reason)) || age?.code || (kind === 'grind' && at == null)) level = Math.max(0, level - 1);
    confidence = LEVELS[level];
    basis = PERSONAL.has(reason) ? 'personal' : EVIDENCE.has(reason) ? 'evidence' : 'heuristic';
  }
  const rule = result.rule;
  const ask: Ask | null = 'ask' in result && result.ask ? result.ask
    : s.time.decides && time.code === 'unknown' && (rule === 'R4' || rule === 'R5') ? 'time'
    : kind !== 'none' && kind !== 'keep' && entry.rating == null ? 'rating' : null;
  const list = (v: readonly string[] | null | undefined) => (v?.length ? [...v] : null);
  return {
    version: 1, id: 'rec-' + entry.id, from: entry.id, engine: DIAL_IN, rule, kind, delta, reason, previous, proposed,
    revertTo: 'revertTo' in result ? result.revertTo : null, rating, ask, confidence, basis, observations: obs, constraints,
    equipment: { method: entry.method, strategy: st, grinderId: entry.grinderId ?? null, grinderInstanceId: entry.grinderInstanceId ?? null, calibrationRev: entry.calibrationRev ?? null },
    inputs: { rating: entry.rating ?? null, taste: list(entry.taste), tasteDetail: list(entry.tasteDetail), actualSec: entry.actualSec ?? null },
    events: []
  };
}
/** H9: a learning predecessor whose grind may be reused: hardware per sameGrinder, every other control known and equal. */
function h9Comparable(e: JournalEntry, entry: JournalEntry): boolean {
  if (!sameGrinder(e, entry)) return false;
  const ctx = controls(e, entry, 'grind');
  // Model-only on both sides is the labelled legacy scope: its missing instance and revision are expected.
  const legacy = !e.grinderInstanceId && !entry.grinderInstanceId;
  return !ctx.different.length && ctx.unknown.every(c => legacy && (c === 'grinderInstance' || c === 'calibrationRev'));
}
/** Does e hold the value entry would reach with this change (the L1 guard)? */
function sameValue(entry: JournalEntry, e: JournalEntry, c: { lever: Lever; delta: number }): boolean {
  switch (c.lever) {
    case 'grind': { const a = step(entry, entry.grinderId), b = step(e, entry.grinderId); return a != null && b != null && b === a + c.delta; }
    case 'temp': return entry.tempC != null && e.tempC != null && Math.abs(e.tempC - entry.tempC - c.delta) < EPS;
    case 'ratio': return Math.abs(e.ratio - entry.ratio - c.delta) < EPS; // exact, never the displayed 0.1
    case 'steep': return entry.timeSec != null && e.timeSec === entry.timeSec + c.delta;
    default: {
      const a = entry.brewSnapshot?.recipe, b = e.brewSnapshot?.recipe;
      return !!a && !!b && Math.abs((b[c.lever] ?? 0) - (a[c.lever] ?? 0) - c.delta) < EPS;
    }
  }
}

/** The 1.12.2 shape of recommend(): kind, delta, reason (and the rating of best / revert). */
export function nextChange(entry: JournalEntry, history: JournalEntry[] = [], recipe: Recipe | null = null): Change {
  const r = recommend(entry, history, recipe, null);
  return { kind: r.kind, delta: r.delta, reason: r.reason, ...(r.rating != null ? { rating: r.rating } : {}) };
}

/** Was the shown change made between source and entry, and did the rating move? (FIX-002; steep, bypass, ice in 1.17.0) */
export function suggestionOutcome(entry: JournalEntry, source: JournalEntry, shown: Pick<Change, 'kind' | 'delta'>): Outcome {
  const result: Outcome['result'] = entry.rating == null || source.rating == null ? 'unknown'
    : entry.rating > source.rating ? 'improved' : entry.rating < source.rating ? 'worsened' : 'unchanged';
  const lever = LEVER_SET.has(shown.kind) ? shown.kind as Lever : null;
  // 1. Any known unrelated change is mixed, ahead of ignored, partial and missing context.
  const ctx = controls(source, entry, lever);
  if (ctx.different.length) return { applied: 'mixed', result };
  // 2. Missing essential context or an unmeasurable / unsupported lever is unknown.
  const reach = lever && Number.isFinite(shown.delta) && shown.delta !== 0 ? leverReach(source, entry, lever, shown.delta) : null;
  if (!reach || ctx.unknown.length) return { applied: 'unknown', result };
  // 3. Zero or opposite movement is ignored; the same direction is partial unless it reaches the target at the stored precision.
  const moved = reach.reached - reach.from;
  if (moved === 0 || Math.sign(moved) !== Math.sign(reach.target - reach.from)) return { applied: 'ignored', result };
  return { applied: reach.reached === reach.target ? 'applied' : 'partial', result };
}
const LEVER_SET = new Set<string>(ORDER);
/** The lever's value before, at the target and as reached, quantized at the registry precision (ratio exact, 1e-9); null when unmeasurable. */
function leverReach(source: JournalEntry, entry: JournalEntry, lever: Lever, delta: number): { from: number; target: number; reached: number } | null {
  const of = (a: number | null | undefined, b: number | null | undefined, q: (v: number) => number) =>
    a == null || b == null ? null : { from: q(a), target: q(a + delta), reached: q(b) };
  switch (lever) {
    case 'grind': {
      // Native steps of the recorded model (both sides on it, or controls() already reported the grinder).
      const a = settingStep(source.grind, source.grinderId), b = settingStep(entry.grind, entry.grinderId);
      return a == null || b == null ? null : { from: a, target: a + delta, reached: b };
    }
    case 'temp': return of(source.tempC ?? source.brewSnapshot?.recipe.tempC, entry.tempC ?? entry.brewSnapshot?.recipe.tempC, v => quantize(v, 1));
    case 'ratio': {
      const a = source.brewSnapshot?.ratio ?? source.ratio, b = entry.brewSnapshot?.ratio ?? entry.ratio;
      return { from: a, target: a + delta, reached: Math.abs(b - (a + delta)) <= EPS ? a + delta : Math.abs(b - a) <= EPS ? a : b };
    }
    case 'steep': return of(source.timeSec ?? source.brewSnapshot?.recipe.timeSec, entry.timeSec ?? entry.brewSnapshot?.recipe.timeSec, v => v);
    default: {
      const a = source.brewSnapshot?.recipe, b = entry.brewSnapshot?.recipe;
      return a && b ? of(a[lever] ?? 0, b[lever] ?? 0, v => quantize(v, 1)) : null;
    }
  }
}

// Tags are sets: order and repeats never change the inputs (same as Android).
const sameList = (a: readonly string[] | null | undefined, b: readonly string[] | null | undefined) => JSON.stringify([...new Set(a ?? [])].sort()) === JSON.stringify([...new Set(b ?? [])].sort());
/** The source's editable observations still are the ones the record was computed from. */
export const sameInputs = (e: JournalEntry, i: Recommendation['inputs']) =>
  (e.rating ?? null) === (i.rating ?? null) && (e.actualSec ?? null) === (i.actualSec ?? null) && sameList(e.taste, i.taste) && sameList(e.tasteDetail, i.tasteDetail);
/** Accept or dismiss: append to the stored record while its inputs still hold, else start from the fresh one. */
export function withEvent(entry: JournalEntry, fresh: Recommendation, event: RecEvent): Recommendation {
  const stored = entry.recommendation;
  const base = stored && stored.id === fresh.id && sameInputs(entry, stored.inputs) ? stored : fresh;
  return { ...base, events: [...base.events, event] };
}
/** The record the card shows: the stored one while its inputs hold, else the fresh one. */
export const currentRecommendation = (entry: JournalEntry, fresh: Recommendation) =>
  entry.recommendation && entry.recommendation.id === fresh.id && sameInputs(entry, entry.recommendation.inputs) ? entry.recommendation : fresh;
/** The record the journal card shows and "Brew with this" applies: one place for both, so the action never recomputes. */
export const cardRecommendation = (entry: JournalEntry, history: JournalEntry[], recipe: Recipe | null, context: DialInContext) =>
  currentRecommendation(entry, recommend(entry, history, recipe, context));
/** A revert's target brew while it exists and can be repeated (own snapshot, or the recipe still exists); else null. */
export function revertTarget(r: Recommendation, entries: JournalEntry[], recipeExists: boolean): JournalEntry | null {
  const t = r.kind === 'revert' ? entries.find(e => e.id === r.revertTo) : undefined;
  return t && (t.brewSnapshot || recipeExists) ? t : null;
}
/** ENGINE-001 status, derived from the record's events and the journal; never stored. */
export function recommendationStatus(record: Recommendation, entries: JournalEntry[]): { status: RecStatus; outcome: (Outcome & { entry: string }) | null } {
  const src = entries.find(e => e.id === record.from);
  if (!src || !sameInputs(src, record.inputs)) return { status: 'superseded', outcome: null };
  if (record.events.at(-1)?.status === 'dismissed') return { status: 'dismissed', outcome: null };
  const earliest = (list: JournalEntry[]) => [...list].sort((a, b) => a.brewedAt - b.brewedAt || (a.id < b.id ? -1 : 1))[0];
  const follow = earliest(entries.filter(e => e.suggestion?.from === src.id))
    ?? (src.beanId ? earliest(entries.filter(e => e.brewedAt > src.brewedAt && e.recipeId === src.recipeId && e.beanId === src.beanId)) : undefined);
  if (!follow) return { status: record.events.some(e => e.status === 'accepted') ? 'accepted' : 'proposed', outcome: null };
  if (record.kind === 'none' || record.kind === 'keep' || record.kind === 'revert') return { status: 'superseded', outcome: null };
  const o = suggestionOutcome(follow, src, record);
  const outcome = { ...o, entry: follow.id };
  const status: RecStatus = o.applied === 'applied' ? (o.result === 'unknown' ? 'applied' : o.result)
    : o.applied === 'ignored' ? 'ignored' : 'inconclusive'; // partial, mixed, unknown: a later brew exists, its evidence is not isolated (D-29)
  return { status, outcome };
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
    if (field === 'tempC') return e.tempC ?? e.brewSnapshot?.recipe.tempC ?? null;
    const v = e[field];
    if (v == null || v === '') return null;
    // Stored precision (half-up 0.1 g / 1 g); the ratio stays exact, its 1-decimal text never decides equality.
    if (field === 'dose') return quantize(v as number, 0.1) / 10;
    if (field === 'water') return quantize(v as number, 1);
    return v;
  };
  const rows: { field: DiffField | WaterField; a: unknown; b: unknown }[] = DIFF_FIELDS.flatMap(field => {
    const av = value(a, field), bv = value(b, field);
    return JSON.stringify(av) === JSON.stringify(bv) ? [] : [{ field, a: av, b: bv }];
  });
  return [...rows, ...waterDiff(a.waterSnapshot, b.waterSnapshot), ...comparisonDetails(a, b)];
}
/** The fields a comparison looks at: the water rows only when either entry recorded a water. */
export const comparedFields = (a: JournalEntry, b: JournalEntry) => (a.waterSnapshot || b.waterSnapshot ? DIFF_FIELDS.length + WATER_FIELDS.length : DIFF_FIELDS.length);
