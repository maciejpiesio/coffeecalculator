import { grinders, methods, type Lang, type Recipe } from './data';
import type { PeriodKind } from './stats';
import { ownedGrinders } from './gear';
import type { Units } from './units';
import { validRecipe } from './recipes';
import { addRecipe, deleteRecipe, listRecipes } from './db';
import type { FeedbackPrefs } from './feedback';
import { DEFAULT_LIST_FIELDS, LIST_FIELDS, type ListField } from './listline';
import { SCALES, validMachineSpec, type MachineSpec } from './water';
import { DEFAULT_FIELDS, validFields, type ShareField } from './share';
export type Theme = 'system' | 'light' | 'dark';
export const palettes = ['swiss', 'gruvbox', 'solarized', 'catppuccin', 'rosepine', 'nord'] as const;
export type Palette = (typeof palettes)[number];
type Settings = { lang: Lang; units: Units; grinder: string; grinders: string[]; grinderDefault: string | null; hardness: 'ppm' | 'mgl' | 'dh' | 'gpg'; hidden: string[]; community: boolean; journal: boolean; water: boolean; theme: Theme; palette: Palette; listFields: ListField[]; onboarded: boolean;
  /** Water Lab: water screen pick, brew pick (built-in or profile id; null = first built-in / None), scale step in g, machine spec. */
  waterProfile: string | null; brewWater: string | null; waterScale: number; machineSpec: MachineSpec | null;
  /** Share sheet fields (1.18.0); note is always off when the sheet opens. */
  shareFields: ShareField[];
  /** Statistics period (1.19.0); not exported. */
  statsPeriod: PeriodKind;
  /** Brew screen: 3 s countdown before the timer starts (1.20.0). */
  countdown: boolean } & FeedbackPrefs;
/** Sound and vibration: independent switches; an old profile without them takes these defaults. */
export const FEEDBACK_KEYS = ['touchHaptics', 'uiSounds', 'dialClicks', 'brewSounds', 'brewVibration'] as const;
const KEY = 'cc.settings';
const MINE = 'cc.mine';
/** failed: a read or write went wrong; temporary: no IndexedDB, changes live only in this tab; reload: a newer version opened elsewhere. */
export const storageStatus = $state({ failed: false, temporary: false, reload: false, invalid: { recipes: 0, journal: 0, beans: 0, water: 0, grinders: 0 } });
/** Refresh replaces each count, so repeated reads do not count the same damaged record twice. */
export function storageDamage(store: keyof typeof storageStatus.invalid, count: number) {
  storageStatus.invalid[store] = count;
  if (count > 0) storageStatus.failed = true;
}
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
const defaults: Settings = { lang: navigator.language.startsWith('pl') ? 'pl' : 'en', units: 'metric', grinder: 'c40', grinders: ['c40'], grinderDefault: null, hardness: 'ppm', hidden: [], community: false, journal: true, water: true, theme: 'system', palette: 'swiss',
  touchHaptics: true, uiSounds: false, dialClicks: false, brewSounds: true, brewVibration: true, listFields: [...DEFAULT_LIST_FIELDS], onboarded: false,
  waterProfile: null, brewWater: null, waterScale: 0.1, machineSpec: null, shareFields: [...DEFAULT_FIELDS], statsPeriod: '30d', countdown: true };
const allowed: { [K in keyof Settings]: (v: unknown) => boolean } = {
  lang: v => v === 'pl' || v === 'en',
  units: v => v === 'metric' || v === 'imperial',
  grinder: v => grinders.some(g => g.id === v) || typeof v === 'string' && /^grinder-./.test(v), // a catalog model or one of my grinders
  grinders: v => Array.isArray(v) && v.every(x => typeof x === 'string'),
  grinderDefault: v => v === null || grinders.some(g => g.id === v) || typeof v === 'string' && /^grinder-./.test(v),
  hardness: v => v === 'ppm' || v === 'mgl' || v === 'dh' || v === 'gpg',
  hidden: v => Array.isArray(v) && v.every(x => typeof x === 'string'),
  community: v => typeof v === 'boolean',
  journal: v => typeof v === 'boolean',
  water: v => typeof v === 'boolean',
  theme: v => v === 'system' || v === 'light' || v === 'dark',
  palette: v => (palettes as readonly unknown[]).includes(v),
  touchHaptics: v => typeof v === 'boolean',
  uiSounds: v => typeof v === 'boolean',
  dialClicks: v => typeof v === 'boolean',
  brewSounds: v => typeof v === 'boolean',
  brewVibration: v => typeof v === 'boolean',
  listFields: v => Array.isArray(v) && v.every(x => (LIST_FIELDS as readonly unknown[]).includes(x)),
  onboarded: v => typeof v === 'boolean',
  waterProfile: v => v === null || typeof v === 'string' && v.length > 0,
  brewWater: v => v === null || typeof v === 'string' && v.length > 0,
  waterScale: v => (SCALES as readonly unknown[]).includes(v),
  machineSpec: v => v === null || validMachineSpec(v),
  shareFields: v => validFields(v),
  statsPeriod: v => ['7d', '30d', '90d', 'year', 'all', 'custom'].includes(v as string),
  countdown: v => typeof v === 'boolean'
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
  out.grinders = ownedGrinders('grinders' in v ? out.grinders : [out.grinder]);
  if (!('onboarded' in v)) out.onboarded = true; // a profile from before first-run setup existed has used the app already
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
/** Owned grinder switch (Settings → Grinders and first-run setup): the last one stays on; a new one becomes the current grinder. */
export function toggleGrinder(id: string, checked: boolean) {
  const owned = ownedGrinders(settings.grinders);
  if (!checked && owned.length === 1) return;
  settings.grinders = ownedGrinders(checked ? [...owned, id] : owned.filter(x => x !== id));
  if (checked) settings.grinder = id;
  if (settings.grinderDefault && !settings.grinders.includes(settings.grinderDefault)) settings.grinderDefault = null;
}

let db: IDBDatabase | null = null;
let changed: () => void = () => {};
/** Set by initStorage: the open database (null = temporary mode) and the cross-tab notifier. */
export function useRecipeDb(d: IDBDatabase | null, notify: () => void) { db = d; changed = notify; }
/** Reads the stored list again (another tab changed it). */
export async function refreshMine() {
  if (!db) return;
  try { mine.list = await listRecipes(db, count => storageDamage('recipes', count)); } catch { storageStatus.failed = true; }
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
// Persisted per field: each page writes only the options it changed, merged into the stored object, so a change in one
// page never undoes another page's change. A storage event from another page applies every valid option and marks it
// as stored, so it is not written back (no echo). The same option changed in two pages: the later write wins.
const enc = (v: unknown) => JSON.stringify(v);
const KEYS = Object.keys(allowed) as (keyof Settings)[];
/** What this page knows is in storage, per option (undefined: absent or invalid there, so the first save writes it). */
const stored: Partial<Record<keyof Settings, string>> = (() => {
  try {
    const v = JSON.parse(localStorage.getItem(KEY) ?? 'null');
    return Object.fromEntries(KEYS.filter(k => v && typeof v === 'object' && k in v && allowed[k](v[k]) && enc(v[k]) === enc(settings[k])).map(k => [k, enc(v[k])]));
  } catch { return {}; }
})();
/** The settings effect: writes the options that differ from what this page last stored or received. */
export function saveSettings() {
  const changed = KEYS.filter(k => enc(settings[k]) !== stored[k]);
  if (!changed.length || blocked.has(KEY)) return;
  try {
    let base: Record<string, unknown> = {};
    try { const v = JSON.parse(localStorage.getItem(KEY) ?? '{}'); if (v && typeof v === 'object' && !Array.isArray(v)) base = v; } catch { /* backed up at load */ }
    for (const k of changed) base[k] = $state.snapshot(settings[k]); // unknown keys of a newer version stay
    localStorage.setItem(KEY, enc(base));
    for (const k of changed) stored[k] = enc(settings[k]);
  } catch { storageStatus.failed = true; }
}
$effect.root(() => {
  $effect(() => { for (const k of KEYS) void enc(settings[k]); saveSettings(); });
});
// Another page changed options: take every valid one (never an effect; each page signals only its own actions).
if (typeof window !== 'undefined') window.addEventListener('storage', e => {
  if (e.key !== KEY || !e.newValue) return;
  let v: any;
  try { v = JSON.parse(e.newValue); } catch { return; } // the other page wrote damage; ours stays
  if (!v || typeof v !== 'object') return;
  for (const k of KEYS) {
    if (!(k in v) || !allowed[k](v[k])) continue;
    const val = k === 'grinders' ? ownedGrinders(v[k]) : k === 'hidden' ? (v[k] as string[]).filter(id => methods.some(m => m.id === id)) : v[k];
    if (enc(val) === stored[k]) continue; // the other page did not change it: keep a local edit not yet saved
    stored[k] = enc(val);
    if (enc(settings[k]) !== stored[k]) (settings as any)[k] = val; // it did: its write is the later one
  }
});
