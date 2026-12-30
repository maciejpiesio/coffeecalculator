import { describe, expect, it } from 'vitest';
import { unitAfter } from './grinder-copy';
import vectors from '../../../shared/test-vectors/grinder-dial.json';
import { grinders, recipes, type Grinder } from './data';
import { grindLabel, grindSetting } from './brew';
import { grindSuggestions } from './journal';
import { listParts } from './listline';

const grinder = (id: string) => vectors.grinders.find(g => g.id === id)! as Grinder;

describe('shared grinder dial vectors', () => {
  it.each(vectors.cases)('$grinder: $um µm → $label', v => {
    const g = grinder(v.grinder);
    expect(grindSetting(v.um, g)).toBe(v.step);
    expect(grindLabel(v.step, g)).toBe(v.label);
  });
  it.each(vectors.suggestions)('$grinder suggestions for $grindUm', v => {
    const g = grinder(v.grinder);
    const steps = grindSuggestions(v.grindUm as [number, number], g);
    expect(steps).toEqual(v.steps);
    for (const lang of ['pl', 'en'] as const)
      expect(steps.map(n => `${grindLabel(n, g)} ${unitAfter(g, grindLabel(n, g), lang)}`)).toEqual(v.text[lang]);
    const [part] = listParts({ ...recipes[0], grindUm: v.grindUm as [number, number] }, ['grind'], 2, false, g);
    expect([part.value, part.to]).toEqual([v.steps[0], v.steps.at(-1)]);
  });
  it('catalog dial models match the vector contract', () => {
    for (const g of vectors.grinders) expect(grinders.find(c => c.id === g.id)).toMatchObject(g);
  });
});
