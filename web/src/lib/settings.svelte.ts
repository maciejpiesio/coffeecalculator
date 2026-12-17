import { grinders, type Lang, type Recipe } from './data';
import type { Units } from './units';
import { validRecipe } from './recipes';
type Settings = { lang: Lang; units: Units; grinder: string; hardness: 'ppm' | 'dh' | 'gpg' };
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
    storageStatus.failed = true;
    if (raw !== null) {
      try { localStorage.setItem(key + '.damaged.' + Date.now(), raw); }
      catch { blocked.add(key); }
    }
    return fallback;
  }
}
const defaults: Settings = { lang: navigator.language.startsWith('pl') ? 'pl' : 'en', units: 'metric', grinder: 'c40', hardness: 'ppm' };
export const settings: Settings = $state(load(KEY, defaults, v => {
  if (!v || !['pl','en'].includes(v.lang) || !['metric','imperial'].includes(v.units) || !grinders.some(g => g.id === v.grinder) || !['ppm','dh','gpg'].includes(v.hardness)) throw Error();
  return v;
}));
export const mine: { list: Recipe[] } = $state(load(MINE, { list: [] as Recipe[] }, (v, raw) => {
  if (!v || !Array.isArray(v.list)) throw Error();
  const list = v.list.filter(validRecipe);
  if (list.length !== v.list.length || new Set(list.map((r: Recipe) => r.id)).size !== list.length) {
    storageStatus.failed = true;
    try { localStorage.setItem(MINE + '.damaged.' + Date.now(), raw); } catch { blocked.add(MINE); }
  }
  return { list: list.filter((r: Recipe, i: number) => list.findIndex((x: Recipe) => x.id === r.id) === i) };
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
