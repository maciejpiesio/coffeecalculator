import { grinders, type Grinder, type Recipe, type Text } from './data';
import { grindSetting, grindLabel } from './brew';
import { maxStep, parseSetting } from './grinder';
import { unitAfter } from './grinder-copy';
import schema from '../../../shared/schema/journal.schema.json';
import { normalizeSnapshot, summaryMatches, validSnapshot, type BrewSnapshot } from './snapshot';
import { normalizeWaterSnapshot, validWaterSnapshot, type WaterSnapshot } from './waterProfiles';
import recSchema from '../../../shared/schema/recommendation.schema.json';
import commonSchema from '../../../shared/schema/common.schema.json';
import { makeValidator } from './jsonschema';
import type { Recommendation } from './insight';

export type JournalEntry = {
  id: string; brewedAt: number; origin: 'session' | 'manual'; recipeId: string; recipeName: Text;
  method: string; dose: number; water: number; ratio: number;
  cup?: number | null; grindUm?: [number, number] | null; tempC?: number | null; timeSec?: number | null;
  grinderId?: string | null; grinderName?: string | null; actualSec?: number | null;
  beanId?: string | null; taste?: Taste[] | null;
  bean?: string | null; grind?: string | null; rating?: number | null; note?: string | null;
  /** Revision 5: the next-brew suggestion this brew was started with ("Brew again with this change"). */
  suggestion?: { kind: 'grind' | 'temp' | 'ratio'; delta: number; reason: string; from: string } | null;
  /** Revision 6: the immutable start configuration (snapshot.ts). null or absent: a legacy entry. */
  brewSnapshot?: BrewSnapshot | null;
  /** Revision 7: the water the brew was planned with (waterProfiles.ts). null or absent: no water picked. Not `water` (grams). */
  waterSnapshot?: WaterSnapshot | null;
  /** Revision 8 (Grinder Lab): my physical grinder and its calibration revision at capture; never rewritten. */
  grinderInstanceId?: string | null; calibrationRev?: number | null;
  grinderBurrs?: string | null;
  /** Revision 9 (dial-in engine): the 1.17.0 taste tags, kept apart from taste so a revision 8 reader keeps the entry. */
  tasteDetail?: TasteDetail[] | null;
  /** Revision 9: the recommendation for this entry, stored once the user acted on it (events append only). */
  recommendation?: Recommendation | null;
};
export const TASTES = ['sour', 'bitter', 'weak', 'strong', 'astringent', 'flat', 'balanced'] as const;
export type Taste = typeof TASTES[number];
export const TASTE_DETAILS = ['hollow', 'heavy', 'sweet', 'clean', 'acidity'] as const;
export type TasteDetail = typeof TASTE_DETAILS[number];
export type JournalNotes = Pick<JournalEntry, 'bean' | 'beanId' | 'taste' | 'tasteDetail' | 'grind' | 'rating' | 'note'>;
const validateRec = makeValidator({ 'recommendation.schema.json': recSchema, 'common.schema.json': commonSchema });
/** A supplied recommendation is valid against its schema and belongs to the entry; a bad one rejects the entry. */
export const validRecommendation = (r: unknown, entryId: string) =>
  validateRec(recSchema, r, 'recommendation.schema.json').length === 0 && (r as Recommendation).from === entryId && (r as Recommendation).id === 'rec-' + entryId;
const keys = Object.keys(schema.properties);
const finite = (n: unknown): n is number => typeof n === 'number' && Number.isFinite(n);
const id = (v: unknown) => typeof v === 'string' && v.length > 0;
export function validEntry(e: any): e is JournalEntry {
  return !!e && typeof e === 'object' && !Array.isArray(e) && Object.keys(e).every(k => keys.includes(k)) &&
    id(e.id) && Number.isInteger(e.brewedAt) && e.brewedAt >= 0 && e.brewedAt <= 253402300799999 && ['session', 'manual'].includes(e.origin) &&
    id(e.recipeId) && id(e.method) && !!e.recipeName && typeof e.recipeName === 'object' && !Array.isArray(e.recipeName) &&
    Object.keys(e.recipeName).every(k => k === 'pl' || k === 'en') && ['pl', 'en'].every(k => typeof e.recipeName[k] === 'string') &&
    [e.dose, e.water, e.ratio].every(n => finite(n) && n > 0) &&
    (e.cup == null || finite(e.cup) && e.cup >= 0) && (e.tempC == null || finite(e.tempC)) &&
    (e.timeSec == null || Number.isInteger(e.timeSec) && e.timeSec >= 0) &&
    (e.grinderId == null || id(e.grinderId)) && (e.grinderName == null || typeof e.grinderName === 'string') &&
    (e.beanId == null || id(e.beanId)) &&
    (e.taste == null || Array.isArray(e.taste) && e.taste.every((t: unknown) => TASTES.includes(t as Taste)) && new Set(e.taste).size === e.taste.length) &&
    (e.actualSec == null || Number.isInteger(e.actualSec) && e.actualSec >= 0) &&
    (e.tasteDetail == null || Array.isArray(e.tasteDetail) && e.tasteDetail.every((t: unknown) => TASTE_DETAILS.includes(t as TasteDetail)) && new Set(e.tasteDetail).size === e.tasteDetail.length) &&
    (e.recommendation == null || validRecommendation(e.recommendation, e.id)) &&
    (e.grindUm == null || Array.isArray(e.grindUm) && e.grindUm.length === 2 && e.grindUm.every((n: unknown) => finite(n) && n >= 0)) &&
    (e.taste == null || Array.isArray(e.taste) && e.taste.every((t: unknown) => TASTES.includes(t as Taste)) && new Set(e.taste).size === e.taste.length) &&
    (e.beanId == null || id(e.beanId)) &&
    (e.grinderInstanceId == null || typeof e.grinderInstanceId === 'string' && e.grinderInstanceId.startsWith('grinder-') && e.grinderInstanceId.length > 8) &&
    (e.calibrationRev == null || Number.isInteger(e.calibrationRev) && e.calibrationRev >= 1) &&
    (e.rating == null || [1, 2, 3, 4, 5].includes(e.rating)) &&
    (e.suggestion == null || typeof e.suggestion === 'object' && !Array.isArray(e.suggestion) &&
      Object.keys(e.suggestion).every(k => ['kind', 'delta', 'reason', 'from'].includes(k)) && ['grind', 'temp', 'ratio'].includes(e.suggestion.kind) &&
      finite(e.suggestion.delta) && id(e.suggestion.reason) && id(e.suggestion.from)) &&
    [e.bean, e.grind, e.note].every(v => v == null || typeof v === 'string') &&
    // A supplied snapshot is valid as a unit and agrees with the summary; a bad one rejects the entry, never makes it legacy.
    (e.brewSnapshot == null || validSnapshot(e.brewSnapshot) && summaryMatches(e, e.brewSnapshot)) &&
    (e.waterSnapshot == null || validWaterSnapshot(e.waterSnapshot));
}
/** Readers drop unknown fields, like recipe imports; writers keep the contract's shape. */
export function normalizeEntry(value: unknown): unknown {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return value;
  const e = Object.fromEntries(Object.entries(value).filter(([k, v]) => keys.includes(k) && v != null));
  if (e.recipeName && typeof e.recipeName === 'object' && !Array.isArray(e.recipeName)) {
    e.recipeName = Object.fromEntries(Object.entries(e.recipeName).filter(([k]) => k === 'pl' || k === 'en'));
  }
  if ('brewSnapshot' in e) e.brewSnapshot = normalizeSnapshot(e.brewSnapshot);
  if ('waterSnapshot' in e) e.waterSnapshot = normalizeWaterSnapshot(e.waterSnapshot);
  return e;
}
export const sortJournal = (entries: JournalEntry[]): JournalEntry[] => [...entries].sort((a, b) => b.brewedAt - a.brewedAt || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0));
export function mergeJournal(existing: JournalEntry[], imported: unknown[]): { entries: JournalEntry[]; added: number; rejected: number } {
  const entries = new Map(existing.map(e => [e.id, e]));
  let added = 0, rejected = 0;
  for (const raw of imported) {
    const e = normalizeEntry(raw);
    if (!validEntry(e)) { rejected++; continue; }
    if (!entries.has(e.id)) { entries.set(e.id, e); added++; }
  }
  return { entries: sortJournal([...entries.values()]), added, rejected };
}
export function journalSnapshot(recipe: Recipe, ratio: number, cup: number, origin: JournalEntry['origin'], brewedAt: number, id = 'journal-' + crypto.randomUUID(), grinder?: Grinder): JournalEntry {
  return { id, brewedAt, origin, recipeId: recipe.id, recipeName: { ...recipe.name }, method: recipe.method,
    dose: recipe.dose, water: recipe.water, cup, ratio, grindUm: [recipe.grindUm[0], recipe.grindUm[1]], tempC: recipe.tempC, timeSec: recipe.timeSec,
    grinderId: grinder?.id ?? null, grinderName: grinder?.name ?? null, actualSec: null };
}

export function grindSuggestions(grindUm: [number, number], grinder: Grinder): number[] {
  const lo = grindSetting(grindUm[0], grinder), hi = grindSetting(grindUm[1], grinder);
  if (lo == null || hi == null) return []; // notation-only: the recipe's µm name no setting
  const count = Math.min(5, hi - lo + 1);
  return [...new Set(Array.from({ length: count }, (_, i) => lo + Math.round(i * (hi - lo) / Math.max(1, count - 1))))];
}

/** Use the recipe screen’s Last shape without changing the saved configuration contract. */
export function journalRestore(entry: JournalEntry) {
  return { recipeId: entry.recipeId, mode: 'dose' as const, value: entry.dose, ratio: entry.ratio, kasuya: null,
    grinderId: grinders.find(g => g.id === entry.grinderId)?.id ?? null };
}

export function bestFor(entries: JournalEntry[], recipeId: string, beanId: string | null): JournalEntry | null {
  if (!beanId) return null; // entries without a bean are not one coffee (FIX-004)
  return entries.filter(e => e.recipeId === recipeId && e.beanId === beanId && e.rating != null)
    .sort((a, b) => b.rating! - a.rating! || b.brewedAt - a.brewedAt || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))[0] ?? null;
}

/** The grinder step a free-text grind names for that grinder ("20 klików" on a C40, "4.2" on an Ode), else null. */
export function grindStep(grind: string | null | undefined, grinderId: string | null | undefined): number | null {
  const grinder = grinders.find(g => g.id === grinderId);
  return grinder ? parseSetting(grinder, grind) : null;
}

/** Free-text settings are adjusted only when they identify a step of the recorded grinder. */
export function repeatGrind(entry: JournalEntry, delta = 0, lang: keyof Text = 'en'): string | null {
  if (!delta) return entry.grind ?? null;
  const step = grindStep(entry.grind, entry.grinderId);
  if (step == null || !Number.isInteger(step) || step < 0) return entry.grind ?? null;
  const grinder = grinders.find(g => g.id === entry.grinderId)!;
  const max = maxStep(grinder) ?? Infinity;
  const target = Math.max(0, Math.min(step + delta, max));
  return `${grindLabel(target, grinder)} ${unitAfter(grinder, grindLabel(target, grinder), lang)}`;
}
