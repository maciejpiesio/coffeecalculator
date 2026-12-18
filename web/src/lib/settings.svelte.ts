import { grinders, methods, type Lang, type Recipe } from './data';
import type { Units } from './units';
import { validRecipe } from './recipes';
export type Theme = 'system' | 'light' | 'dark';
export const palettes = ['swiss', 'gruvbox', 'solarized', 'catppuccin', 'rosepine', 'nord'] as const;
export type Palette = (typeof palettes)[number];
type Settings = { lang: Lang; units: Units; grinder: string; hardness: 'ppm' | 'dh' | 'gpg'; hidden: string[]; community: boolean; theme: Theme; palette: Palette };
const KEY = 'cc.settings';
const MINE = 'cc.mine';
export const storageStatus = $state({ failed: false });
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
const defaults: Settings = { lang: navigator.language.startsWith('pl') ? 'pl' : 'en', units: 'metric', grinder: 'c40', hardness: 'ppm', hidden: [], community: false, theme: 'system', palette: 'swiss' };
const allowed: { [K in keyof Settings]: (v: unknown) => boolean } = {
  lang: v => v === 'pl' || v === 'en',
  units: v => v === 'metric' || v === 'imperial',
  grinder: v => grinders.some(g => g.id === v),
  hardness: v => v === 'ppm' || v === 'dh' || v === 'gpg',
  hidden: v => Array.isArray(v) && v.every(x => typeof x === 'string'),
  community: v => typeof v === 'boolean',
  theme: v => v === 'system' || v === 'light' || v === 'dark',
  palette: v => (palettes as readonly unknown[]).includes(v)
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
export const mine: { list: Recipe[] } = $state(load(MINE, { list: [] as Recipe[] }, (v, raw) => {
  if (!v || !Array.isArray(v.list)) throw Error();
  const list = v.list.filter((r: unknown, i: number, a: any[]) => validRecipe(r) && a.findIndex(x => x?.id === r.id) === i);
  if (list.length !== v.list.length) {
    backup(MINE, raw);
    // Write the cleaned list back, or the same damage is backed up again on every load.
    if (!blocked.has(MINE)) try { localStorage.setItem(MINE, JSON.stringify({ list })); } catch { storageStatus.failed = true; }
  }
  return { list };
}));
export function saveRecipes(list: Recipe[]): boolean {
  try {
    if (blocked.has(MINE)) throw Error();
    localStorage.setItem(MINE, JSON.stringify({ list }));
    mine.list = list;
    return true;
  } catch { storageStatus.failed = true; return false; }
}
$effect.root(() => {
  $effect(() => {
    const raw = JSON.stringify(settings);
    try { if (!blocked.has(KEY)) localStorage.setItem(KEY, raw); } catch { storageStatus.failed = true; }
  });
});
