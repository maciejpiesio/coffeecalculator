// What the Brew home shows, in order, empty sections left out (UX-002; Android domain/Home.kt, vectors home-sections.json).
import type { Recipe } from './data';
import { ratioInUse } from './brew';

/** How a brew was started: the input field, its exact grams and the exact ratio in force. */
export type HomeKasuya = { balance: number; strength: number; roast: number };
export type HomeStart = { mode: 'dose' | 'water' | 'beverage'; value: number; ratio: number; kasuya?: HomeKasuya | null };
/** A journal entry as the home needs it: exact = has a brew snapshot, available = its recipe still exists, start = the snapshot's input and ratio. */
type HomeEntry = { id: string; recipeId: string; brewedAt: number; beanId?: string | null; rating?: number | null; exact: boolean; available: boolean; start?: HomeStart | null };
export type HomeInput = {
  active: boolean; journal: boolean; entries: HomeEntry[];
  /** Recent: the last started configuration's recipe id, only when that recipe is available. */
  recent: string | null;
  /** Recent's input mode, exact value and exact ratio in force (the recipe's ratio when untouched). */
  recentStart?: HomeStart | null;
  beans: { id: string; finished?: boolean | null; archived?: boolean | null }[];
  /** Favourite recipe ids that are available, in the stored order. */
  favorites: string[];
  personal: boolean;
};
export type HomeSection =
  | { kind: 'active' }
  | { kind: 'last'; recipe: string; entry: string | null }
  | { kind: 'best'; entry: string; recipe: string; bean: string }
  | { kind: 'favorites'; ids: string[] }
  | { kind: 'gear' }
  | { kind: 'catalog' };

/** Recent's start: the stored input and value, and the stored ratio or, untouched (null), the recipe's exact one. */
export const recentStart = (last: { mode: HomeStart['mode']; value: number; ratio: number | null; kasuya?: HomeKasuya | null }, recipe: Recipe): HomeStart =>
  ({ mode: last.mode, value: last.value, ratio: ratioInUse(recipe, '', false, last.ratio), kasuya: last.kasuya ?? null });
/** An entry's start: its brew snapshot's input and exact ratio; none without a snapshot. */
export const entryStart = (s: { input: { mode: HomeStart['mode']; value: number }; ratio: number; kasuya?: HomeKasuya | null } | null | undefined): HomeStart | null =>
  s ? { mode: s.input.mode, value: s.input.value, ratio: s.ratio, kasuya: s.kasuya ?? null } : null;

const near = (a: number, b: number) => Math.abs(a - b) <= 1e-9;
const sameStart = (a: HomeStart | null | undefined, b: HomeStart | null | undefined) =>
  !!a && !!b && a.mode === b.mode && near(a.value, b.value) && near(a.ratio, b.ratio) && sameKasuya(a.kasuya, b.kasuya);
// Kasuya 4:6 options change the pours and temperature: a different choice is a different start.
function sameKasuya(a: HomeKasuya | null | undefined, b: HomeKasuya | null | undefined) {
  return !a || !b ? !a && !b : a.balance === b.balance && a.strength === b.strength && a.roast === b.roast;
}

const newestFirst = (a: HomeEntry, b: HomeEntry) => b.brewedAt - a.brewedAt || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0);

export function homeSections(i: HomeInput): HomeSection[] {
  const out: HomeSection[] = [];
  if (i.active) out.push({ kind: 'active' });
  const entries = i.journal ? [...i.entries].sort(newestFirst) : [];
  // The newest entry repeats exactly when Recent is absent or is that same start (recipe, input, ratio); otherwise Recent is the newer brew.
  const newest = entries[0];
  const last: HomeSection | null = newest?.exact && (i.recent == null || i.recent === newest.recipeId && sameStart(i.recentStart, newest.start))
    ? { kind: 'last', recipe: newest.recipeId, entry: newest.id }
    : i.recent != null ? { kind: 'last', recipe: i.recent, entry: null } : null;
  if (last) out.push(last);
  const open = new Set(i.beans.filter(b => !b.finished && !b.archived).map(b => b.id));
  const bean = entries.find(e => e.beanId != null && open.has(e.beanId))?.beanId;
  const best = bean == null ? undefined : entries
    .filter(e => e.beanId === bean && e.rating != null && (e.exact || e.available))
    .sort((a, b) => b.rating! - a.rating! || newestFirst(a, b))[0];
  if (best && bean != null && !(last?.kind === 'last' && last.entry === best.id)) out.push({ kind: 'best', entry: best.id, recipe: best.recipeId, bean });
  if (i.favorites.length) out.push({ kind: 'favorites', ids: i.favorites });
  out.push({ kind: 'gear' });
  if (i.personal) out.push({ kind: 'catalog' });
  return out;
}

/** A method's recipe list: the favourites first, then the rest, each part in the list's own order (Android favoritesFirst). */
export function favoritesFirst<T extends { id: string }>(list: T[], favorites: readonly string[]): T[] {
  const fav = new Set(favorites);
  return [...list.filter(r => fav.has(r.id)), ...list.filter(r => !fav.has(r.id))];
}
