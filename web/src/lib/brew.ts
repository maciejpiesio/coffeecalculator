import type { Recipe } from './data';

export type Mode = 'dose' | 'water' | 'beverage';
export type BrewResult = { dose: number; water: number; beverage: number };

const r1 = (x: number) => Math.round(x * 10) / 10;
const r0 = (x: number) => Math.round(x);

/** Beverage = water - dose × absorption (grounds retain water). For espresso absorption = 0 and "water" is the yield. */
export function calc(mode: Mode, value: number, ratio: number, absorption: number): BrewResult {
  const dose =
    mode === 'dose' ? value : mode === 'water' ? value / ratio : value / (ratio - absorption);
  const water = dose * ratio;
  return { dose: r1(dose), water: r0(water), beverage: r0(water - dose * absorption) };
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

export function grindSetting(um: number, umPerStep: number) {
  return Math.round(um / umPerStep);
}

/** Water above maxWater (e.g. OXO 160 ml standard server) only warns: a bigger vessel or topping up mid-brew is fine. Never blocks. */
export const exceedsCapacity = (r: Recipe, water: number) => r.maxWater != null && water > r.maxWater;

/** A typed decimal with a comma or a dot; empty or malformed text is null (never 0). */
export function parseDecimal(text: string): number | null {
  const s = text.trim().replace(',', '.');
  return /^-?(\d+\.?\d*|\.\d+)$/.test(s) ? Number(s) : null;
}

export const validBrew = (value: number, ratio: number, absorption: number) =>
  [value, ratio, absorption].every(Number.isFinite) && value > 0 && absorption >= 0 && ratio > absorption;

export function scaleTo(recipe: Recipe, res: BrewResult): Recipe {
  const s = scale(recipe, res.dose);
  const k = s.water > 0 ? res.water / s.water : 0;
  return { ...s, water: res.water, steps: s.steps.map(x => x.to === undefined ? x : { ...x, to: r0(x.to * k) }) };
}

// Water is extraction input. Ice and bypass only enter the finished cup.
export function brewCup(recipe: Recipe, mode: Mode, value: number, ratio: number, absorption: number) {
  const retained = recipe.targetYield == null ? absorption : (recipe.water - recipe.targetYield) / recipe.dose;
  const added = ((recipe.bypass ?? 0) + (recipe.ice ?? 0)) / recipe.dose;
  return calc(mode, value, ratio, retained - added);
}

export function kasuya(base: Recipe, balance: number, strength: number, tempC: number): Recipe {
  if (base.id !== 'v60-kasuya-46') return base;
  const count = 2 + strength;
  const steps = Array.from({ length: count }, (_, i) => ({
    at: i * 45,
    to: r0(base.water * (i === 0 ? balance / 300 : 0.4 + (i - 1) * 0.6 / strength)),
    text: { pl: 'Nalewanie ' + (i + 1), en: 'Pour ' + (i + 1) }
  }));
  const timeSec = (count - 1) * 45 + 30;
  return { ...base, tempC, timeSec, steps: [...steps, { at: timeSec, text: { pl: 'Zdejmij dripper', en: 'Remove dripper' } }] };
}
