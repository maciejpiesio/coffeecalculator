import { recipes as catalog, type Recipe } from './data';
import { normalizeRecipe, validRecipe } from './recipes';

export const REPO = 'https://github.com/maciejpiesio/coffeecalculator';
/** The reviewed community list on main. Fetched only when the user turns community recipes on. */
export const COMMUNITY_URL = 'https://raw.githubusercontent.com/maciejpiesio/coffeecalculator/main/shared/community/recipes.json';

/** Validates a downloaded community file. Invalid, duplicate or catalog-shadowing entries are dropped; none count as verified. */
export function parseCommunity(file: unknown): Recipe[] {
  const f = file as { version?: number; recipes?: unknown[] };
  if (!f || f.version !== 1 || !Array.isArray(f.recipes)) throw Error('Invalid community file');
  const seen = new Set(catalog.map((r) => r.id));
  return f.recipes.map(normalizeRecipe).filter((r): r is Recipe => {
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
  const { id, verified, verification, scalingPolicy, submittedBy, ...rest } = r;
  void id; void verified; void verification; void scalingPolicy; void submittedBy;
  return JSON.stringify({ v: 1, recipe: rest });
}
/** Fields that may be left out of a link that is too long: the user pastes the data and the bot reads them from it. */
const OPTIONAL = ['steps', 'source', 'author', 'name_pl', 'name_en'];
/**
 * The suggest link, with the full recipe data when it fits LINK_BUDGET. complete = false: the link has no recipe data,
 * and payload must be pasted into "Recipe data (JSON)" (the UI copies it or offers it to copy or download). Then the
 * longest optional fields are left out (omitted) until the link fits; the bot reads an empty field from the data.
 */
export function suggestLink(r: Recipe): { url: string; payload: string; complete: boolean; omitted: string[] } {
  const payload = recipePayload(r);
  const fields = formFields(r);
  const full = formUrl([...fields, ['recipe_json', payload]]);
  if (full.length <= LINK_BUDGET) return { url: full, payload, complete: true, omitted: [] };
  const omitted: string[] = [];
  let kept = fields, url = formUrl(kept);
  while (url.length > LINK_BUDGET && kept.some(([k]) => OPTIONAL.includes(k))) {
    const longest = kept.filter(([k]) => OPTIONAL.includes(k)).reduce((a, b) => (enc(b[1]).length > enc(a[1]).length ? b : a));
    omitted.push(longest[0]);
    kept = kept.filter(([k]) => k !== longest[0]);
    url = formUrl(kept);
  }
  return { url, payload, complete: false, omitted };
}
export const suggestUrl = (r: Recipe) => suggestLink(r).url;

/** Copies text; false when the clipboard is missing or refused (permission, insecure page), so the UI offers it by hand. */
export async function copyText(text: string, clipboard: Pick<Clipboard, 'writeText'> | undefined = globalThis.navigator?.clipboard): Promise<boolean> {
  try { if (!clipboard) return false; await clipboard.writeText(text); return true; } catch { return false; }
}

// Spaces as %20 (not +), the same as Android, so both clients measure the same length.
const enc = (v: string) => encodeURIComponent(v).replace(/[!'()~]/g, (c) => '%' + c.charCodeAt(0).toString(16).toUpperCase());
const formUrl = (q: [string, string][]) => `${REPO}/issues/new?${q.map(([k, v]) => `${k}=${enc(v)}`).join('&')}`;
// A step is one line "m:ss | grams | pl // en"; whitespace in the text is collapsed so a line break cannot split it.
const squash = (s: string) => s.replace(/\s+/g, ' ').trim();
function formFields(r: Recipe): [string, string][] {
  const q: [string, string][] = [
    ['template', 'recipe.yml'],
    // The issue title only; capped so a long name never decides the length.
    ['title', `Recipe: ${[...r.name.en].slice(0, 100).join('')}`],
    ['method', r.method],
    ['name_pl', r.name.pl],
    ['name_en', r.name.en],
    ['dose', String(r.dose)],
    ['water', String(r.water)],
  ];
  if (r.ice != null) q.push(['ice', String(r.ice)]);
  q.push(
    ['temp', String(r.tempC)],
    ['grind', `${r.grindUm[0]}-${r.grindUm[1]}`],
    ['time', clock(r.timeSec)],
    ['steps', r.steps.map((s) => `${clock(s.at)} | ${s.to ?? ''} | ${squash(s.text.pl)} // ${squash(s.text.en)}`).join('\n')],
    ['author', r.source.author],
    ['source', r.source.url || 'own'],
  );
  return q;
}

/** Link to the "Report a community recipe" issue form for one recipe. */
export const reportUrl = (r: Recipe) =>
  `${REPO}/issues/new?${new URLSearchParams({ template: 'report.yml', title: `Report: ${r.id}`, recipe_id: r.id })}`;
