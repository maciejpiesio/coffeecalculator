import type { Grinder, Recipe } from './data';
import { label, stepFor } from './grinder';

/**
 * Version of the brew math (calc, brewCup, scaleTo, planBrew). Bump it, here and in Brew.kt, when the same input gives another
 * shown result, and regenerate shared/test-vectors/properties.json. Separate from file versions (recipe-file version) and
 * schema revisions (shared/schema).
 */
export const ENGINE = 2;

export type Mode = 'dose' | 'water' | 'beverage';
export type BrewResult = { dose: number; water: number; beverage: number };

/**
 * The recipe screen's field state. mode/value: the field the user last set and its exact grams, which plan the brew.
 * shown: the field on the dial. Showing another field never rewrites the input, so the recipe stays as it was
 * (OXO Soupacano 15.6 g stays 15.6 g, not 15.7 g re-planned from a rounded 57 g). Mirrors Entry in Brew.kt.
 */
export type Entry = { mode: Mode; value: number; shown: Mode };
export const showField = (e: Entry, m: Mode): Entry => ({ ...e, shown: m });
/** An edit on the dial: the shown field becomes the input. */
export const setField = (e: Entry, value: number): Entry => ({ mode: e.shown, value, shown: e.shown });
/** What the dial shows: the exact input in its own field, else the plan's rounded result. */
export const fieldValue = (e: Entry, res: BrewResult) => (e.shown === e.mode ? e.value : res[e.shown]);

const r1 = (x: number) => Math.round(x * 10) / 10;
const r0 = (x: number) => Math.round(x);

/** Beverage = water - dose × absorption (grounds retain water). For espresso absorption = 0 and "water" is the yield. */
export function calc(mode: Mode, value: number, ratio: number, absorption: number): BrewResult {
  const dose =
    mode === 'dose' ? value : mode === 'water' ? value / ratio : value / (ratio - absorption);
  // No number (malformed ratio, a zero denominator): all three are NaN, never Infinity or 0 g. Same in Brew.kt.
  if (!Number.isFinite(dose) || !Number.isFinite(dose * ratio)) return { dose: NaN, water: NaN, beverage: NaN };
  // The cup comes from the rounded dose and water that are shown, saved and brewed, so a saved copy reopens to the same cup.
  const d = r1(dose), w = r0(dose * ratio);
  return { dose: d, water: w, beverage: r0(w - d * absorption) };
}

/** Scales water, ice and every cumulative pour target linearly; step times stay fixed. */
export function scale(recipe: Recipe, dose: number): Recipe {
  const f = dose / recipe.dose;
  return {
    ...recipe,
    dose: r1(dose),
    water: r0(recipe.water * f),
    ice: recipe.ice === undefined ? undefined : r0(recipe.ice * f),
    bypass: recipe.bypass == null ? undefined : r0(recipe.bypass * f),
    targetYield: recipe.targetYield == null ? undefined : r0(recipe.targetYield * f),
    steps: recipe.steps.map((s) => (s.to === undefined ? s : { ...s, to: r0(s.to * f) }))
  };
}

export const ratioOf = (r: Recipe) => r.water / r.dose;

/** The grinder step for µm (grinder.ts stepFor); null on a notation-only model. */
export const grindSetting = (um: number, grinder: Grinder): number | null => stepFor(grinder, um).step;
export const grindLabel = (step: number, grinder: Grinder): string => label(grinder, step);

/** OXO's ~160 ml chamber fill line is a nominal 160 g warning a recipe may lower but never raise; other methods use maxWater. Not a server capacity or a safety bound. */
export const OXO_LIMIT = 160;
export const capacityLimit = (r: Recipe): number | null =>
  r.method === 'oxo' ? Math.min(r.maxWater ?? OXO_LIMIT, OXO_LIMIT) : r.maxWater ?? null;

/** Planned extraction water (not bypass, ice or cup) above capacityLimit only warns. Never blocks Start or Save. */
export const exceedsCapacity = (r: Recipe, water: number) => { const l = capacityLimit(r); return l != null && water > l; };

/** Context never changes amounts, times or whether a brew is valid. Mirrors Brew.kt. */
export type ScalingContext = 'scalingRange' | 'scalingFixed' | 'scalingEquipment' | 'scalingOxo' | 'scalingMoka' | 'scalingTimes';
export function scalingContext(r: Recipe, dose: number, water: number): ScalingContext | null {
  if (![dose, water].every(Number.isFinite) || dose <= 0 || water <= 0) return null;
  if (r.method === 'oxo') return 'scalingOxo';
  if (r.method === 'moka') return 'scalingMoka';
  if (dose < (r.minDose ?? 0) || dose > (r.maxDose ?? Infinity)) return 'scalingRange';
  if (r.scalingPolicy === 'fixed-dose') return 'scalingFixed';
  if (r.scalingPolicy === 'equipment-limited') return 'scalingEquipment';
  if (r.scalingPolicy === 'experimental' && (dose !== r.dose || water !== r.water)) return 'scalingTimes';
  return null;
}

/** A typed decimal with a comma or a dot; empty or malformed text is null (never 0). */
export function parseDecimal(text: string): number | null {
  const s = text.trim().replace(',', '.');
  return /^-?(\d+\.?\d*|\.\d+)$/.test(s) ? Number(s) : null;
}

export const validBrew = (value: number, ratio: number, absorption: number) =>
  [value, ratio, absorption].every(Number.isFinite) && value > 0 && absorption >= 0 && ratio > absorption;

/** Grams of water each gram of coffee keeps: a concentrate target fixes it per recipe, otherwise the method's absorption. */
export const retention = (r: Recipe, absorption: number) => (r.targetYield == null ? absorption : (r.water - r.targetYield) / r.dose);

/**
 * Scale by dose, then stretch the pours so the last one is exactly the new water. A concentrate target follows
 * the water with the base recipe's retention, so the saved copy keeps the cup it showed (WAC 30/120: 80 g, not 60).
 */
export function scaleTo(recipe: Recipe, res: BrewResult): Recipe {
  const s = scale(recipe, res.dose);
  const k = s.water > 0 ? res.water / s.water : 0;
  const last = s.steps.findLastIndex((x) => x.to !== undefined);
  const steps = s.steps.map((x, i) => (x.to === undefined ? x : { ...x, to: i === last ? res.water : r0(x.to * k) }));
  const targetYield = recipe.targetYield == null ? undefined : r0(res.water - res.dose * retention(recipe, 0));
  return { ...s, water: res.water, targetYield, steps };
}

// Water is extraction input. Ice and bypass only enter the finished cup.
// The cup is the sum of the rounded parts a saved copy stores: extract (or concentrate) + bypass + ice.
export function brewCup(recipe: Recipe, mode: Mode, value: number, ratio: number, absorption: number): BrewResult {
  const ret = retention(recipe, absorption);
  const added = ((recipe.bypass ?? 0) + (recipe.ice ?? 0)) / recipe.dose;
  const { dose, water } = calc(mode, value, ratio, ret - added); // the cup-mode inverse uses the exact shares
  if (!Number.isFinite(dose)) return { dose, water, beverage: NaN };
  const f = dose / recipe.dose;
  return { dose, water, beverage: r0(water - dose * ret) + r0((recipe.bypass ?? 0) * f) + r0((recipe.ice ?? 0) * f) };
}

/**
 * The ratio in force. Untouched, the field means the restored Recent ratio or the recipe's exact one (30/500 stays 500 g
 * although the field shows 16.7). Once the user edits it, the typed number counts, even when it equals the rounded default.
 */
export const ratioInUse = (base: Recipe, text: string, touched: boolean, restored: number | null) =>
  touched ? (parseDecimal(text) ?? NaN) : (restored ?? ratioOf(base));
/** Last.ratio: the number in force, or null while it is still the recipe's own. Never re-read from the 1-decimal field. */
export const ratioToKeep = (text: string, touched: boolean, restored: number | null) =>
  touched ? (parseDecimal(text) ?? null) : restored;
/** The number the untouched field shows: a restored ratio in full (16.25 stays 16.25), else the recipe's rounded to 1 decimal. */
export const ratioShown = (base: Recipe, restored: number | null) => restored ?? Math.round(ratioOf(base) * 10) / 10;

export function kasuya(base: Recipe, balance: number, strength: number, tempC: number): Recipe {
  if (base.id !== 'v60-kasuya-46') return base;
  if (strength === 4) strength = 3; // Legacy saved option; the source has at most three final pours.
  const count = 2 + strength;
  const steps = Array.from({ length: count }, (_, i) => ({
    at: i === 4 ? 165 : i * 45,
    to: r0(base.water * (i === 0 ? balance / 300 : 0.4 + (i - 1) * 0.6 / strength)),
    text: { pl: 'Nalewanie ' + (i + 1), en: 'Pour ' + (i + 1) }
  }));
  const timeSec = 210;
  return { ...base, tempC, timeSec, steps: [...steps, { at: timeSec, text: { pl: 'Zdejmij dripper', en: 'Remove dripper' } }] };
}
