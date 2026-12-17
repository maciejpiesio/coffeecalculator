import type { Lang, Recipe } from './data';
import type { Units } from './units';

type Settings = { lang: Lang; units: Units; grinder: string; hardness: 'ppm' | 'dh' | 'gpg' };
const KEY = 'cc.settings';
const MINE = 'cc.mine';

function load<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    return raw ? { ...fallback, ...JSON.parse(raw) } : fallback;
  } catch {
    return fallback;
  }
}

const defaults: Settings = {
  lang: navigator.language.startsWith('pl') ? 'pl' : 'en',
  units: 'metric',
  grinder: 'c40',
  hardness: 'ppm'
};

export const settings: Settings = $state(load(KEY, defaults));
export const mine: { list: Recipe[] } = $state(load(MINE, { list: [] as Recipe[] }));

$effect.root(() => {
  $effect(() => localStorage.setItem(KEY, JSON.stringify(settings)));
  $effect(() => localStorage.setItem(MINE, JSON.stringify({ list: mine.list })));
});
