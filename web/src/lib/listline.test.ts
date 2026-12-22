import { describe, expect, it } from 'vitest';
import V from '../../../shared/test-vectors/list-fields.json';
import { listParts, DEFAULT_LIST_FIELDS, type ListField } from './listline';
import { grinders, methodById, recipes } from './data';

describe('list fields', () => {
  it.each(V.cases as any[])('$id $fields', c => {
    const r = recipes.find(x => x.id === c.id)!, m = methodById(r.method)!;
    const got = listParts(r, c.fields as ListField[], m.absorption, !!m.yieldBased, grinders.find(g => g.id === c.grinder)?.umPerStep ?? null);
    expect(got.map(p => [p.field, p.to ?? null, p.labeled])).toEqual(c.expect.map((p: any) => [p.field, p.to ?? null, p.labeled]));
    got.forEach((p, i) => expect(p.value).toBeCloseTo(c.expect[i].value, 6));
  });
  it('defaults: coffee, water, ratio, time; grind off', () => expect(DEFAULT_LIST_FIELDS).toEqual(['dose', 'water', 'ratio', 'time']));
  it('every catalog recipe gives finite numbers for every field', () => {
    for (const r of recipes) {
      const m = methodById(r.method)!;
      for (const p of listParts(r, ['dose', 'water', 'beverage', 'ratio', 'time', 'grind'], m.absorption, !!m.yieldBased, 30))
        expect(Number.isFinite(p.value) && p.value > 0, `${r.id} ${p.field}`).toBe(true);
    }
  });
});
