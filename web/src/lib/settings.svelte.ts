import { grinders, methods, type Lang, type Recipe } from './data';
import type { Units } from './units';
import { validRecipe } from './recipes';
import { addRecipe, deleteRecipe, listRecipes } from './db';
import type { FeedbackPrefs } from './feedback';
export type Theme = 'system' | 'light' | 'dark';
export const palettes = ['swiss', 'gruvbox', 'solarized', 'catppuccin', 'rosepine', 'nord'] as const;
export type Palette = (typeof palettes)[number];
type Settings = { lang: Lang; units: Units; grinder: string; hardness: 'ppm' | 'dh' | 'gpg'; hidden: string[]; community: boolean; theme: Theme; palette: Palette } & FeedbackPrefs;
/** Sound and vibration: independent switches; an old profile without them takes these defaults. */
export const FEEDBACK_KEYS = ['touchHaptics', 'uiSounds', 'dialClicks', 'brewSounds', 'brewVibration'] as const;
const KEY = 'cc.settings';
const MINE = 'cc.mine';
/** failed: a read or write went wrong; temporary: no IndexedDB, changes live only in this tab; reload: a newer version opened elsewhere. */
export const storageStatus = $state({ failed: false, temporary: false, reload: false });
/** False until storage is opened and migrated (swiss.svelte.ts initStorage); the layout renders routes only after. */
export const app = $state({ ready: false });
const blocked = new Set<string>();
function load<T>(key: string, fallback: T, validate: (v: any, raw: string) => T): T {
  let raw: string | null = null;
  try {
    raw = localStorage.getItem(key);
    if (!raw) return fallback;
    return validate(JSON.parse(raw), raw);
  } catch {
    if (raw !== null) backup(key, raw); else storageStatus.failed = true;
    // Unparseable mine data stays in place (nothing overwrites it), so clear it once it is backed up.
    if (raw !== null && key === MINE && !blocked.has(MINE)) try { localStorage.removeItem(MINE); } catch { /* reported above */ }
    return fallback;
  }
}
function backup(key: string, raw: string) {
  storageStatus.failed = true;
  try { localStorage.setItem(key + '.damaged.' + Date.now(), raw); }
  catch { blocked.add(key); }
}
const defaults: Settings = { lang: navigator.language.startsWith('pl') ? 'pl' : 'en', units: 'metric', grinder: 'c40', hardness: 'ppm', hidden: [], community: false, theme: 'system', palette: 'swiss',
  touchHaptics: true, uiSounds: false, dialClicks: false, brewSounds: true, brewVibration: true };
const allowed: { [K in keyof Settings]: (v: unknown) => boolean } = {
  lang: v => v === 'pl' || v === 'en',
  units: v => v === 'metric' || v === 'imperial',
  grinder: v => grinders.some(g => g.id === v),
  hardness: v => v === 'ppm' || v === 'dh' || v === 'gpg',
  hidden: v => Array.isArray(v) && v.every(x => typeof x === 'string'),
  community: v => typeof v === 'boolean',
  theme: v => v === 'system' || v === 'light' || v === 'dark',
  palette: v => (palettes as readonly unknown[]).includes(v),
  touchHaptics: v => typeof v === 'boolean',
  uiSounds: v => typeof v === 'boolean',
  dialClicks: v => typeof v === 'boolean',
  brewSounds: v => typeof v === 'boolean',
  brewVibration: v => typeof v === 'boolean'
};
// Missing keys (older or newer formats) take defaults silently; only present-but-invalid values count as damage.
export const settings: Settings = $state(load(KEY, defaults, (v, raw) => {
  if (!v || typeof v !== 'object') throw Error();
  const out = { ...defaults };
  let damaged = false;
  for (const k of Object.keys(allowed) as (keyof Settings)[]) {
    if (!(k in v)) continue;
    if (allowed[k](v[k])) (out as any)[k] = v[k]; else damaged = true;
    // Drop ids of methods that no longer exist; that is not damage.
    if (k === 'hidden' && allowed[k](v[k])) out.hidden = v[k].filter((id: string) => methods.some(m => m.id === id));
  }
  if (damaged) backup(KEY, raw); // the settings effect then overwrites the bad value, so this happens once
  return out;
}));
// Legacy cc.mine (localStorage) is read once, with the damage backup, as the migration source. It is never removed in
// this release; IndexedDB holds the recipes from then on (see db.ts, swiss.svelte.ts initStorage).
export const legacyMine: Recipe[] = load(MINE, { list: [] as Recipe[] }, (v, raw) => {
  if (!v || !Array.isArray(v.list)) throw Error();
  const list = v.list.filter((r: unknown, i: number, a: any[]) => validRecipe(r) && a.findIndex(x => x?.id === r.id) === i);
  if (list.length !== v.list.length) {
    backup(MINE, raw);
    // Write the cleaned list back, or the same damage is backed up again on every load.
    if (!blocked.has(MINE)) try { localStorage.setItem(MINE, JSON.stringify({ list })); } catch { storageStatus.failed = true; }
  }
  return { list };
}).list;
export const mine: { list: Recipe[] } = $state({ list: [] });

let db: IDBDatabase | null = null;
let changed: () => void = () => {};
/** Set by initStorage: the open database (null = temporary mode) and the cross-tab notifier. */
export function useRecipeDb(d: IDBDatabase | null, notify: () => void) { db = d; changed = notify; }
/** Reads the stored list again (another tab changed it). */
export async function refreshMine() {
  if (!db) return;
  try { mine.list = await listRecipes(db); } catch { storageStatus.failed = true; }
}
/**
 * Adds recipes one id at a time, so two tabs saving at once both keep theirs. Same content again is a no-op; an id
 * that is taken (or was deleted) by different content is kept as a copy under a new id. Resolves true only once
 * stored; in temporary mode the change stays in this tab and resolves false.
 */
export async function addMine(...list: Recipe[]): Promise<boolean> {
  if (!db) { mine.list = [...mine.list, ...list.filter(r => !mine.list.some(x => x.id === r.id))]; return false; }
  try {
    for (const r of list) {
      const w = await addRecipe(db, r);
      if (w === 'conflict' || w === 'deleted') await addRecipe(db, { ...r, id: 'mine-' + crypto.randomUUID() });
    }
    await refreshMine();
    changed();
    return true;
  } catch { storageStatus.failed = true; return false; }
}
/** Recipes an older client (localStorage only) saved in another tab: added when new, never reviving a deleted id. */
export async function mergeLegacyMine(list: Recipe[]) {
  if (!db) return;
  try {
    for (const r of list) if ((await addRecipe(db, r)) === 'conflict') await addRecipe(db, { ...r, id: 'mine-' + crypto.randomUUID() });
    await refreshMine(); changed();
  } catch { storageStatus.failed = true; }
}
export async function removeMine(id: string): Promise<boolean> {
  if (!db) { mine.list = mine.list.filter(r => r.id !== id); return false; }
  try { await deleteRecipe(db, id); await refreshMine(); changed(); return true; }
  catch { storageStatus.failed = true; return false; }
}
$effect.root(() => {
  $effect(() => {
    const raw = JSON.stringify(settings);
    try { if (!blocked.has(KEY)) localStorage.setItem(KEY, raw); } catch { storageStatus.failed = true; }
  });
});
// Another tab changed sound or vibration: take the switches (never an effect; each tab signals only its own actions).
if (typeof window !== 'undefined') window.addEventListener('storage', e => {
  if (e.key !== KEY || !e.newValue) return;
  try {
    const v = JSON.parse(e.newValue);
    for (const k of FEEDBACK_KEYS) if (typeof v?.[k] === 'boolean' && settings[k] !== v[k]) settings[k] = v[k];
  } catch { /* the other tab wrote damage; ours stays */ }
});
