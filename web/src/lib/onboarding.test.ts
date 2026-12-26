import { expect, it } from 'vitest';
import V from '../../../shared/test-vectors/starter-recipes.json';
import { starterRecipes } from './onboarding';
import { methods, recipes } from './data';

it('starter recipes follow the shared vectors', () => {
  for (const c of V.cases) expect(starterRecipes(c.methods, c.recipes).map(r => r.id), c.id).toEqual(c.expect);
});

it('every catalog method with recipes gets one starter of its own', () => {
  const out = starterRecipes(methods.map(m => m.id), recipes);
  expect(out.length).toBe(methods.filter(m => recipes.some(r => r.method === m.id)).length);
  for (const r of out) expect(r.verified || !recipes.some(x => x.method === r.method && x.verified)).toBe(true);
});
