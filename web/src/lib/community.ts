import { recipes as catalog, type Recipe } from './data';
import { validRecipe } from './recipes';

export const REPO = 'https://github.com/maciejpiesio/coffeecalculator';
/** The reviewed community list on main. Fetched only when the user turns community recipes on. */
export const COMMUNITY_URL = 'https://raw.githubusercontent.com/maciejpiesio/coffeecalculator/main/shared/community/recipes.json';

/** Validates a downloaded community file. Invalid, duplicate or catalog-shadowing entries are dropped; none count as verified. */
export function parseCommunity(file: unknown): Recipe[] {
  const f = file as { version?: number; recipes?: unknown[] };
  if (!f || f.version !== 1 || !Array.isArray(f.recipes)) throw Error('Invalid community file');
  const seen = new Set(catalog.map((r) => r.id));
  return f.recipes.filter((r): r is Recipe => {
    if (!validRecipe(r) || !r.id.startsWith('community-') || seen.has(r.id)) return false;
    seen.add(r.id);
    return true;
  }).map((r) => ({ ...r, verified: false }));
}

// Exact clock for the form ("m:ss", or "h:mm:ss" past an hour); fmtTime rounds hours for display.
const clock = (sec: number) => {
  const h = Math.floor(sec / 3600), m = Math.floor((sec % 3600) / 60), s = String(sec % 60).padStart(2, '0');
  return h ? `${h}:${String(m).padStart(2, '0')}:${s}` : `${m}:${s}`;
};

/** Longest prefilled link we hand out; past it the recipe data is copied for pasting instead of cut. */
export const LINK_BUDGET = 8000;
/** "Recipe data (JSON)": the whole recipe except id and trust (the issue sets the id; a submission never verifies itself). */
export function recipePayload(r: Recipe): string {
  const { id, verified, verification, submittedBy, ...rest } = r;
  void id; void verified; void verification; void submittedBy;
  return JSON.stringify({ v: 1, recipe: rest });
}
/**
 * The suggest link, with the full recipe data when it fits LINK_BUDGET. complete = false: the link has only the readable
 * fields, and payload must be pasted into "Recipe data (JSON)" (the UI copies it); nothing is cut.
 */
export function suggestLink(r: Recipe): { url: string; payload: string; complete: boolean } {
  const payload = recipePayload(r);
  const full = formUrl(r, payload);
  return full.length <= LINK_BUDGET ? { url: full, payload, complete: true } : { url: formUrl(r, null), payload, complete: false };
}
export const suggestUrl = (r: Recipe) => suggestLink(r).url;

function formUrl(r: Recipe, payload: string | null): string {
  const q = new URLSearchParams({
    template: 'recipe.yml',
    title: `Recipe: ${r.name.en}`,
    method: r.method,
    name_pl: r.name.pl,
    name_en: r.name.en,
    dose: String(r.dose),
    water: String(r.water),
    temp: String(r.tempC),
    grind: `${r.grindUm[0]}-${r.grindUm[1]}`,
    time: clock(r.timeSec),
    steps: r.steps.map((s) => `${clock(s.at)} | ${s.to ?? ''} | ${s.text.pl} // ${s.text.en}`).join('\n'),
    author: r.source.author,
    source: r.source.url || 'own',
  });
  if (r.ice != null) q.set('ice', String(r.ice));
  if (payload) q.set('recipe_json', payload);
  return `${REPO}/issues/new?${q}`;
}

/** Link to the "Report a community recipe" issue form for one recipe. */
export const reportUrl = (r: Recipe) =>
  `${REPO}/issues/new?${new URLSearchParams({ template: 'report.yml', title: `Report: ${r.id}`, recipe_id: r.id })}`;
