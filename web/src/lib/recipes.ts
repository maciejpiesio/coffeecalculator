import { methods, recipes as catalog, VERIFICATIONS, type Recipe } from './data';
import { brewCup, retention, scaleTo, validBrew, scalingContext, type ScalingContext, type BrewResult, type Mode } from './brew';
import { sortJournal, type JournalEntry } from './journal';
import type { Bean, FileImages } from './beans';
import type { WaterProfile } from './waterProfiles';
import type { GrinderInstance } from './grinder';
import recipeSchema from '../../../shared/schema/recipe.schema.json';
const text = (x: any) => x && typeof x.pl === 'string' && typeof x.en === 'string';
const finite = (x: any) => typeof x === 'number' && Number.isFinite(x);
export function validRecipe(r: any): r is Recipe {
  return validRecipeShape(r) && methods.some(m => m.id === r.method);
}
/** Every recipe rule except catalog membership: a brew snapshot replays a recipe whose method may be gone today. */
export function validRecipeShape(r: any): r is Recipe {
  return !!r && typeof r.id === 'string' && r.id.length > 0 && typeof r.method === 'string' && r.method.length > 0 &&
    typeof r.verified === 'boolean' && (r.inverted == null || typeof r.inverted === 'boolean') && text(r.name) && finite(r.dose) && r.dose > 0 && finite(r.water) && r.water > 0 &&
    [r.bypass, r.targetYield, r.minDose, r.maxDose, r.maxWater].every(v => v == null || finite(v) && v >= 0) &&
    (r.verification == null || VERIFICATIONS.some(v => v === r.verification)) &&
    (r.scalingPolicy == null || recipeSchema.properties.scalingPolicy.enum.includes(r.scalingPolicy)) &&
    (r.submittedBy == null || typeof r.submittedBy === 'string') &&
    (r.targetYield == null || r.targetYield > 0 && r.targetYield <= r.water) &&
    (r.ice == null || finite(r.ice) && r.ice >= 0) && finite(r.tempC) &&
    Array.isArray(r.grindUm) && r.grindUm.length === 2 && r.grindUm.every((n: any) => Number.isInteger(n) && n > 0) && r.grindUm[0] <= r.grindUm[1] &&
    Number.isInteger(r.timeSec) && r.timeSec > 0 && Array.isArray(r.steps) && r.steps.length > 0 &&
    r.steps.every((s: any, i: number) => s && Number.isInteger(s.at) && s.at >= 0 && s.at <= r.timeSec && text(s.text) &&
      (s.tempC == null || finite(s.tempC)) && (s.valve == null || ['open','closed'].includes(s.valve)) &&
      (s.durationSec == null || Number.isInteger(s.durationSec) && s.durationSec > 0) &&
      (i === 0 || s.at >= r.steps[i - 1].at) && (s.to == null || finite(s.to) && s.to >= 0)) &&
    r.steps.filter((s: any) => s.to != null).every((s: any, i: number, a: any[]) => i === 0 || s.to >= a[i - 1].to) &&
    r.steps.filter((s: any) => s.to != null).at(-1)?.to === r.water &&
    r.source && ['author', 'title', 'url'].every(k => typeof r.source[k] === 'string') &&
    // Source links become clickable; only https (or none) is allowed, never javascript:/data:/intent: etc.
    (r.source.url === '' || /^https:\/\/[^\s]+$/.test(r.source.url));
}
/** The recipe-file version this client reads and writes (shared/schema/recipe-file.schema.json). */
export const FILE_VERSION = 1;
/** A refused file. newer: written by a newer Dial (version says which), so update the app; invalid: damaged or not a recipe file. */
export class FileError extends Error {
  constructor(readonly reason: 'invalid' | 'newer', readonly version?: number) {
    super(reason === 'newer' ? `Recipe file version ${version} is newer than ${FILE_VERSION}` : 'Invalid recipe file');
  }
}
// Field names come from shared/schema/recipe.schema.json, the one definition both clients follow.
const RECIPE_KEYS = Object.keys(recipeSchema.properties);
const STEP_KEYS = Object.keys(recipeSchema.$defs.step.properties);
const SOURCE_KEYS = Object.keys(recipeSchema.$defs.source.properties);
const pick = (o: any, keys: string[]) => (o && typeof o === 'object' && !Array.isArray(o) ? Object.fromEntries(keys.filter(k => o[k] != null).map(k => [k, o[k]])) : o);
const textOf = (t: any) => pick(t, ['pl', 'en']);
/**
 * A recipe read from outside (a file, the community list) in the schema's shape: unknown fields are dropped and null means
 * absent, as the Android export (encodeDefaults) writes it. Without this a step with "to": null scaled to 0 g.
 */
export function normalizeRecipe(r: any): unknown {
  const o = pick(r, RECIPE_KEYS);
  if (!o || typeof o !== 'object' || Array.isArray(o)) return o;
  if (typeof o.verification === 'string' && !VERIFICATIONS.some(v => v === o.verification)) o.verification = 'unverified';
  if ('name' in o) o.name = textOf(o.name);
  if ('source' in o) o.source = pick(o.source, SOURCE_KEYS);
  if (Array.isArray(o.steps)) o.steps = o.steps.map((s: any) => { const x = pick(s, STEP_KEYS); if (x && 'text' in x) x.text = textOf(x.text); return x; });
  return o;
}
/** Reads a recipe file: version 1 only; a newer version is refused by name. Never changes `existing`. */
export function importRecipes(raw: string, existing: Recipe[]): Recipe[] {
  const file = readRecipeFile(raw);
  const list = file.recipes.map(normalizeRecipe);
  if (!list.every(validRecipe)) throw new FileError('invalid');
  const result = [...existing];
  const content = (r: Recipe) => JSON.stringify([r.method, r.verified, r.inverted ?? null, r.submittedBy ?? null, r.name.pl, r.name.en, r.dose, r.water, r.ice ?? null, r.bypass, r.targetYield, r.maxWater, r.minDose, r.maxDose, r.verification, r.scalingPolicy ?? null, r.tempC, r.grindUm, r.timeSec, r.steps.map(s => [s.at, s.to ?? null, s.text.pl, s.text.en, s.tempC, s.valve, s.durationSec]), r.source.author, r.source.title, r.source.url]);
  for (const recipe of list as Recipe[]) {
    if (result.some(r => content(r) === content(recipe))) continue;
    // A catalog id would be shadowed by the built-in recipe on open, so it counts as a conflict too.
    result.push(result.some(r => r.id === recipe.id) || catalog.some(r => r.id === recipe.id) ? { ...recipe, id: 'mine-' + crypto.randomUUID() } : recipe);
  }
  return result;
}

/**
 * One result for preview, save, start and Recent: the cup shown, whether it may be used, and the recipe to save or brew.
 * Valid only when the extract left after retention, rounded and before bypass and ice, is above 0 g, and the scaled copy passes the same
 * check it meets when read back, so an accepted configuration is never refused later.
 */
export function planBrew(base: Recipe, mode: Mode, value: number, ratio: number, absorption: number): { res: BrewResult; ok: boolean; recipe: Recipe; scalingContext?: ScalingContext | null } {
  const res = brewCup(base, mode, value, ratio, absorption);
  const ret = retention(base, absorption);
  // The extract, rounded as the saved copy stores it, before bypass and ice: 0 g is no brew (V60 15 g at 1:2.01).
  const extract = Math.round(res.water - res.dose * ret);
  if (!validBrew(value, ratio, ret) || !(res.dose > 0 && res.water > 0 && extract > 0)) return { res, ok: false, recipe: base };
  const recipe = scaleTo(base, res);
  return { res, ok: validRecipe(recipe), recipe, scalingContext: scalingContext(base, res.dose, res.water) };
}

/** Validate file sections before any store is changed. Invalid journal entries and beans are skipped individually. */
export function readRecipeFile(raw: string): { version: number; recipes: unknown[]; journal?: unknown[] | null; beans?: unknown[] | null; images?: FileImages; water?: unknown[] | null; grinders?: unknown[] | null } {
  let file: any;
  try { file = JSON.parse(raw); } catch { throw new FileError('invalid'); }
  const v = file?.version;
  if (Number.isInteger(v) && v > FILE_VERSION) throw new FileError('newer', v);
  if (v !== FILE_VERSION || !Array.isArray(file.recipes) || (file.journal != null && !Array.isArray(file.journal)) || (file.beans != null && !Array.isArray(file.beans)) || (file.water != null && !Array.isArray(file.water)) || (file.grinders != null && !Array.isArray(file.grinders)) ||
    (file.images != null && (typeof file.images !== 'object' || typeof file.images.included !== 'boolean' || (file.images.items != null && !Array.isArray(file.images.items))))) throw new FileError('invalid');
  if (!file.recipes.map(normalizeRecipe).every(validRecipe)) throw new FileError('invalid');
  return file;
}
/**
 * images: written whenever an exported bean has an image; {included: false} unless the user chose to include them
 * (then items carry the bytes in base64).
 */
export function exportRecipes(recipes: Recipe[], journal: JournalEntry[], beans: Bean[] = [], images: FileImages = null, water: WaterProfile[] = [], grinders: GrinderInstance[] = []): string {
  const withImage = beans.some(b => b.image);
  // water: every user profile, archived included; absent when there are none. Built-ins are never exported.
  return JSON.stringify({ version: FILE_VERSION, recipes, journal: sortJournal(journal), beans, ...(withImage ? { images: images ?? { included: false } } : {}),
    ...(water.length ? { water } : {}), ...(grinders.length ? { grinders } : {}) }, null, 2); // grinders: my instances, archived included; models never
}
