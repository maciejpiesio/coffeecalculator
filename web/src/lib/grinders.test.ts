import { describe, expect, it } from 'vitest';
import vectors from '../../../shared/test-vectors/grinders-owned.json';
import { ownedGrinders, pickGrinder } from './gear';

describe('owned grinders shared vectors', () => {
  for (const v of vectors.owned) it(`normalizes ${JSON.stringify(v.input)}`, () => {
    expect(ownedGrinders(v.input)).toEqual(v.expected);
  });
  for (const [i, v] of vectors.pick.entries()) it(`picks grinder ${i}`, () => {
    expect(pickGrinder(v.owned, v.default, v.last)).toBe(v.expected);
  });
});
