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
    steps: recipe.steps.map((s) => (s.to === undefined ? s : { ...s, to: r0(s.to * f) }))
  };
}

export const ratioOf = (r: Recipe) => r.water / r.dose;

export function grindSetting(um: number, umPerStep: number) {
  return Math.round(um / umPerStep);
}

export const validBrew = (value: number, ratio: number, absorption: number) =>
  [value, ratio, absorption].every(Number.isFinite) && value > 0 && absorption >= 0 && ratio > absorption;

export function scaleTo(recipe: Recipe, res: BrewResult): Recipe {
  const s = scale(recipe, res.dose);
  const k = s.water > 0 ? res.water / s.water : 0;
  return { ...s, water: res.water, steps: s.steps.map(x => x.to === undefined ? x : { ...x, to: r0(x.to * k) }) };
}
