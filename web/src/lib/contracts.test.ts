// Data contracts (roadmap PR 05): shared/schema, file versions, missing values and unknown fields.
import { describe, expect, it } from 'vitest';
import { methods, recipes, type Recipe } from './data';
import { importRecipes, planBrew } from './recipes';
import { ratioOf } from './brew';
import equality from '../../../shared/test-vectors/recipe-equality.json';

const methodOf = (r: Recipe) => methods.find(m => m.id === r.method)!;
const OPTIONAL = ['ice', 'verification', 'submittedBy', 'bypass', 'targetYield', 'minDose', 'maxDose', 'maxWater'];
const STEP_OPTIONAL = ['to', 'tempC', 'valve', 'durationSec'];
/** What the Android export writes (encodeDefaults): every missing optional value as null. */
const androidStyle = (r: Recipe) => ({
  ...Object.fromEntries(OPTIONAL.map(k => [k, null])), ...r,
  steps: r.steps.map(s => ({ ...Object.fromEntries(STEP_OPTIONAL.map(k => [k, null])), ...s }))
});

describe('missing values: null and absent mean the same', () => {
  it('an Android export (nulls) imports as the same recipes and brews the same cup', () => {
    const file = JSON.stringify({ version: 1, recipes: recipes.map(r => ({ ...androidStyle(r), id: 'mine-' + r.id })) });
    const got = importRecipes(file, []);
    for (const [i, r] of recipes.entries()) {
      const a = planBrew(got[i], 'dose', r.dose, ratioOf(r), methodOf(r).absorption);
      const b = planBrew(r, 'dose', r.dose, ratioOf(r), methodOf(r).absorption);
      expect(a.ok, r.id).toBe(true);
      expect(a.res, r.id).toEqual(b.res);
      expect(a.recipe.steps, r.id).toEqual(b.recipe.steps);
      expect(got[i], r.id).toEqual({ ...r, id: 'mine-' + r.id });
    }
  });
});

describe('unknown fields', () => {
  it('are dropped on import, in the recipe, its steps and its source', () => {
    const r = recipes[0];
    const extra = { ...r, id: 'mine-x', futureField: 1, source: { ...r.source, extra: 2 }, steps: r.steps.map(s => ({ ...s, cue: 'beep' })) };
    const [got] = importRecipes(JSON.stringify({ version: 1, recipes: [extra] }), []);
    expect(got).toEqual({ ...r, id: 'mine-x' });
  });
});

describe('file versions', () => {
  it('a newer file version is refused by name and changes nothing', () => {
    const existing = [{ ...recipes[0], id: 'mine-a' }];
    const before = structuredClone(existing);
    const raw = JSON.stringify({ version: 2, recipes: [{ ...recipes[1], id: 'mine-b' }] });
    expect(() => importRecipes(raw, existing)).toThrow(expect.objectContaining({ reason: 'newer', version: 2 }));
    expect(existing).toEqual(before);
  });
  it('a damaged file is refused as invalid, not as newer', () => {
    expect(() => importRecipes('{"version":1,"recipes":[{"id":1}]}', [])).toThrow(expect.objectContaining({ reason: 'invalid' }));
    expect(() => importRecipes('not json', [])).toThrow(expect.objectContaining({ reason: 'invalid' }));
    expect(() => importRecipes('{"version":0,"recipes":[]}', [])).toThrow(expect.objectContaining({ reason: 'invalid' }));
  });
});

for (const c of equality.cases) it(c.name, () => {
  const base = equality.base as Recipe;
  const raw = JSON.stringify({ version: 1, recipes: [{ ...base, id: 'mine-other', ...c.patch }] });
  const existing = structuredClone([base]);
  expect(importRecipes(raw, existing)).toHaveLength(c.expectedCount);
  expect(existing).toEqual([base]);
});
