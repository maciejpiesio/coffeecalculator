import { describe, expect, it } from 'vitest';
import brewV from '../../../shared/test-vectors/brew.json';
import waterV from '../../../shared/test-vectors/water.json';
import { calc, scale } from './brew';
import { concentrate, direct, ppmToDh, ppmToGpg, saltPerLitre } from './water';
import { methods, recipes, grinders } from './data';

describe('brew vectors', () => {
  it.each(brewV.calc)('calc $mode $value', (c) => {
    expect(calc(c.mode as 'dose', c.value, c.ratio, c.absorption)).toEqual(c.expect);
  });
  it.each(brewV.scale)('scale $recipe', (c) => {
    const s = scale(recipes.find((r) => r.id === c.recipe)!, c.dose);
    expect(s.water).toBe(c.expect.water);
    if ('ice' in c.expect) expect(s.ice).toBe(c.expect.ice);
    expect(s.steps.map((x) => x.to ?? null)).toEqual(c.expect.stepsTo);
  });
});

describe('water vectors', () => {
  it.each(waterV.concentrate)('concentrate $gh/$kh $liters L', (c) => {
    const r = concentrate(c.gh, c.kh, c.liters);
    for (const [k, v] of Object.entries(c.expect)) expect(r[k as keyof typeof r]).toBeCloseTo(v, 4);
  });
  it.each(waterV.direct)('direct $gh/$kh $liters L', (c) => {
    const r = direct(c.gh, c.kh, c.liters);
    expect(r.mgso4G).toBeCloseTo(c.expect.mgso4G, 4);
    expect(r.nahco3G).toBeCloseTo(c.expect.nahco3G, 4);
  });
  it('salt per litre', () => {
    expect(saltPerLitre.nahco3).toBeCloseTo(waterV.concentrateSalt[0].expect.nahco3GPerL, 4);
    expect(saltPerLitre.mgso4).toBeCloseTo(waterV.concentrateSalt[0].expect.mgso4GPerL, 4);
  });
  it('units', () => {
    expect(ppmToDh(100)).toBeCloseTo(waterV.units[0].expect.dh, 3);
    expect(ppmToGpg(100)).toBeCloseTo(waterV.units[0].expect.gpg, 3);
  });
});

describe('data integrity', () => {
  it('ids unique, methods exist, steps ordered, last pour = water', () => {
    expect(new Set(recipes.map((r) => r.id)).size).toBe(recipes.length);
    for (const r of recipes) {
      expect(methods.some((m) => m.id === r.method), r.id).toBe(true);
      const ats = r.steps.map((s) => s.at);
      expect(ats, r.id).toEqual([...ats].sort((a, b) => a - b));
      const tos = r.steps.flatMap((s) => (s.to === undefined ? [] : [s.to]));
      expect(tos, r.id).toEqual([...tos].sort((a, b) => a - b));
      expect(tos.at(-1), r.id).toBe(r.water);
      expect(r.name.pl && r.name.en, r.id).toBeTruthy();
    }
    for (const m of methods) expect(m.icon, m.id).toMatch(/^M[\d\sMLHVCSQTAZmlhvcsqtaz.,-]+$/);
    expect(grinders.length).toBeGreaterThan(0);
  });
});


describe('saved recipe provenance', () => {
  it.each([true, false])('preserves verified=%s and source when scaling a copy', (verified) => {
    const original = { ...recipes[0], verified };
    const copy = { ...scale(original, original.dose * 2), id: 'mine-copy' };
    expect(copy.verified).toBe(verified);
    expect(copy.source).toEqual(original.source);
  });
});
