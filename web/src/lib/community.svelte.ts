import type { Recipe } from './data';
import { COMMUNITY_URL, parseCommunity } from './community';
import { settings } from './settings.svelte';

const KEY = 'cc.community';
const DAY = 24 * 60 * 60 * 1000;

function cached(): { at: number; list: Recipe[] } {
  try {
    const v = JSON.parse(localStorage.getItem(KEY) ?? 'null');
    return v ? { at: Number(v.at) || 0, list: parseCommunity({ version: 1, recipes: v.list }) } : { at: 0, list: [] };
  } catch { return { at: 0, list: [] }; }
}

/** Community recipes, only while the opt-in setting is on. One fetch per day at most. */
export const community = $state({ ...cached(), loading: false, error: false });

export async function refreshCommunity(force = false) {
  if (!settings.community || community.loading) return;
  if (!force && Date.now() - community.at < DAY) return;
  community.loading = true;
  community.error = false;
  try {
    const res = await fetch(COMMUNITY_URL, { cache: 'no-store' });
    if (!res.ok) throw Error(String(res.status));
    community.list = parseCommunity(await res.json());
    community.at = Date.now();
    localStorage.setItem(KEY, JSON.stringify({ at: community.at, list: community.list }));
  } catch {
    community.error = true; // keep the last good copy
  } finally {
    community.loading = false;
  }
}

/** Recipes visible right now: the cached list, or nothing when the option is off. */
export const communityRecipes = (): Recipe[] => (settings.community ? community.list : []);
