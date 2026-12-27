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

describe('grinder names on screen', () => {
  it('shows U+2011 instead of U+002D, data keeps U+002D', async () => {
    const { showName, grinderName } = await import('./grinder-copy');
    const { grinders } = await import('./data');
    expect(showName('1Zpresso J-Ultra')).toBe('1Zpresso J\u2011Ultra');
    expect(showName(null)).toBeNull();
    expect(grinderName('jultra', [])).toBe('1Zpresso J\u2011Ultra');
    expect(grinders.find(g => g.id === 'jultra')!.name).toBe('1Zpresso J-Ultra');
    expect(grinders.some(g => g.name.includes('\u2011'))).toBe(false);
  });
});
