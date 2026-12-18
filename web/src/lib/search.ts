// Local recipe search. Mirrors android domain/Search.kt; vectors in shared/test-vectors/search-dial.json.
import type { Method, Recipe } from './data';

/** Lower case, no diacritics (ł too), no spaces, hyphens or punctuation: "1-2-1" → "121", "Gagné" → "gagne". */
export const normalize = (s: string) =>
  s.toLowerCase().replace(/ł/g, 'l').normalize('NFD').replace(/\p{M}/gu, '').replace(/[^\p{L}\p{N}]+/gu, '');

/** Every query word must match some field. Exact title first, then title prefix, then catalog order. */
export function search(query: string, recipes: Recipe[], methods: Method[]): Recipe[] {
  const words = query.split(/\s+/).map(normalize).filter(Boolean);
  if (!words.length) return [];
  const whole = normalize(query);
  const order = (r: Recipe) => methods.findIndex(m => m.id === r.method);
  return recipes
    .map((r, i) => {
      const m = methods.find(x => x.id === r.method);
      const fields = [r.name.pl, r.name.en, r.source.author, r.method, m?.name.pl ?? '', m?.name.en ?? ''].map(normalize);
      if (!words.every(w => fields.some(f => f.includes(w)))) return null;
      const title = [normalize(r.name.pl), normalize(r.name.en)];
      const rank = title.includes(whole) ? 0 : title.some(t => t.startsWith(whole)) ? 1 : 2;
      return { r, rank, order: order(r), i };
    })
    .filter(x => x !== null)
    .sort((a, b) => a.rank - b.rank || a.order - b.order || a.i - b.i)
    .map(x => x.r);
}
