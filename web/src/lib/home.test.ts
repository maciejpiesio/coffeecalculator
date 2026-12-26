import { describe, it, expect } from 'vitest';
import V from '../../../shared/test-vectors/home-sections.json';
import { homeSections, recentStart, entryStart, type HomeInput } from './home';
import { recipes } from './data';

describe('home sections', () => {
  it.each(V.cases)('$id', c => expect(homeSections(c.input as HomeInput)).toEqual(c.expect));

  it('callers pass the exact starts', () => {
    const r = recipes.find(x => x.dose === 30 && x.water === 500)!;
    expect(recentStart({ mode: 'dose', value: 30, ratio: null }, r)).toEqual({ mode: 'dose', value: 30, ratio: 500 / 30, kasuya: null });
    expect(recentStart({ mode: 'water', value: 400, ratio: 16 }, r)).toEqual({ mode: 'water', value: 400, ratio: 16, kasuya: null });
    expect(entryStart({ input: { mode: 'beverage', value: 250 }, ratio: 15.5 })).toEqual({ mode: 'beverage', value: 250, ratio: 15.5, kasuya: null });
    expect(entryStart(null)).toBeNull();
  });
});
