import { expect, it } from 'vitest';
import vectors from '../../../shared/test-vectors/validation.json';
import { validBrew, scaleTo } from './brew';
import { validWater } from './water';
import { recipes } from './data';
it.each(vectors.brew)('validates brew $value $ratio', v => expect(validBrew(v.value, v.ratio, v.absorption)).toBe(v.valid));
it.each(vectors.water)('validates water $gh $kh', v => expect(validWater(v.gh, v.kh, v.liters, v.direct)).toBe(v.valid));
it('handles non-finite and rounded zero', () => {
  expect(validBrew(Infinity, 16, 2)).toBe(false);
  expect(validWater(NaN, 0, 1, true)).toBe(false);
  expect(scaleTo(recipes[0], {dose: .00001, water: 0, beverage: 0}).steps.every(s => s.to === undefined || Number.isFinite(s.to))).toBe(true);
});
