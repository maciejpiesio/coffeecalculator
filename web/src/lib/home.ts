// What the Brew home shows, in order, empty sections left out (UX-002; Android domain/Home.kt, vectors home-sections.json).

/** A journal entry as the home needs it: exact = has a brew snapshot, available = its recipe still exists. */
export type HomeEntry = { id: string; recipeId: string; brewedAt: number; beanId?: string | null; rating?: number | null; exact: boolean; available: boolean };
export type HomeInput = {
  active: boolean; journal: boolean; entries: HomeEntry[];
  /** Recent: the last started configuration's recipe id, only when that recipe is available. */
  recent: string | null;
  beans: { id: string; finished?: boolean | null }[];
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

const newestFirst = (a: HomeEntry, b: HomeEntry) => b.brewedAt - a.brewedAt || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0);

export function homeSections(i: HomeInput): HomeSection[] {
  const out: HomeSection[] = [];
  if (i.active) out.push({ kind: 'active' });
  const entries = i.journal ? [...i.entries].sort(newestFirst) : [];
  // The newest entry repeats exactly when Recent is absent or names the same recipe; otherwise Recent is the newer brew.
  const newest = entries[0];
  const last: HomeSection | null = newest?.exact && (i.recent == null || i.recent === newest.recipeId)
    ? { kind: 'last', recipe: newest.recipeId, entry: newest.id }
    : i.recent != null ? { kind: 'last', recipe: i.recent, entry: null } : null;
  if (last) out.push(last);
  const open = new Set(i.beans.filter(b => !b.finished).map(b => b.id));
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
