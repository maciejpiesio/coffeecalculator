import { describe, it, expect } from 'vitest';
import V from '../../../shared/test-vectors/home-sections.json';
import { homeSections, recentStart, entryStart, favoritesFirst, type HomeInput } from './home';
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

describe('favourites first', () => {
  const list = ['a', 'b', 'c', 'd', 'e'].map(id => ({ id }));
  const ids = (l: { id: string }[]) => l.map(r => r.id);
  it('puts favourites first in the list order, then the rest in the list order', () => {
    expect(ids(favoritesFirst(list, ['d', 'x', 'b']))).toEqual(['b', 'd', 'a', 'c', 'e']);
  });
  it('keeps the list as is without favourites or when all are favourites', () => {
    expect(ids(favoritesFirst(list, []))).toEqual(['a', 'b', 'c', 'd', 'e']);
    expect(ids(favoritesFirst(list, ['e', 'd', 'c', 'b', 'a']))).toEqual(['a', 'b', 'c', 'd', 'e']);
  });
});
