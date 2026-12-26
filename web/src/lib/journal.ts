import { grinders, type Grinder, type Recipe, type Text } from './data';
import { grindSetting, grindLabel } from './brew';
import schema from '../../../shared/schema/journal.schema.json';

export type JournalEntry = {
  id: string; brewedAt: number; origin: 'session' | 'manual'; recipeId: string; recipeName: Text;
  method: string; dose: number; water: number; ratio: number;
  cup?: number | null; grindUm?: [number, number] | null; tempC?: number | null; timeSec?: number | null;
  grinderId?: string | null; grinderName?: string | null; actualSec?: number | null;
  beanId?: string | null; taste?: Taste[] | null;
  bean?: string | null; grind?: string | null; rating?: number | null; note?: string | null;
};
export const TASTES = ['sour', 'bitter', 'weak', 'strong', 'astringent', 'flat', 'balanced'] as const;
export type Taste = typeof TASTES[number];
export type JournalNotes = Pick<JournalEntry, 'bean' | 'beanId' | 'taste' | 'grind' | 'rating' | 'note'>;
const keys = Object.keys(schema.properties);
const finite = (n: unknown): n is number => typeof n === 'number' && Number.isFinite(n);
const id = (v: unknown) => typeof v === 'string' && v.length > 0;
export function validEntry(e: any): e is JournalEntry {
  return !!e && typeof e === 'object' && !Array.isArray(e) && Object.keys(e).every(k => keys.includes(k)) &&
    id(e.id) && Number.isInteger(e.brewedAt) && e.brewedAt >= 0 && ['session', 'manual'].includes(e.origin) &&
    id(e.recipeId) && id(e.method) && !!e.recipeName && typeof e.recipeName === 'object' && !Array.isArray(e.recipeName) &&
    Object.keys(e.recipeName).every(k => k === 'pl' || k === 'en') && ['pl', 'en'].every(k => typeof e.recipeName[k] === 'string') &&
    [e.dose, e.water, e.ratio].every(n => finite(n) && n > 0) &&
    (e.cup == null || finite(e.cup) && e.cup >= 0) && (e.tempC == null || finite(e.tempC)) &&
    (e.timeSec == null || Number.isInteger(e.timeSec) && e.timeSec >= 0) &&
    (e.grinderId == null || id(e.grinderId)) && (e.grinderName == null || typeof e.grinderName === 'string') &&
    (e.beanId == null || id(e.beanId)) &&
    (e.taste == null || Array.isArray(e.taste) && e.taste.every((t: unknown) => TASTES.includes(t as Taste)) && new Set(e.taste).size === e.taste.length) &&
    (e.actualSec == null || Number.isInteger(e.actualSec) && e.actualSec >= 0) &&
    (e.grindUm == null || Array.isArray(e.grindUm) && e.grindUm.length === 2 && e.grindUm.every((n: unknown) => finite(n) && n >= 0)) &&
    (e.taste == null || Array.isArray(e.taste) && e.taste.every((t: unknown) => TASTES.includes(t as Taste)) && new Set(e.taste).size === e.taste.length) &&
    (e.beanId == null || id(e.beanId)) &&
    (e.rating == null || [1, 2, 3, 4, 5].includes(e.rating)) &&
    [e.bean, e.grind, e.note].every(v => v == null || typeof v === 'string');
}
/** Readers drop unknown fields, like recipe imports; writers keep the contract's shape. */
export function normalizeEntry(value: unknown): unknown {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return value;
  const e = Object.fromEntries(Object.entries(value).filter(([k, v]) => keys.includes(k) && v != null));
  if (e.recipeName && typeof e.recipeName === 'object' && !Array.isArray(e.recipeName)) {
    e.recipeName = Object.fromEntries(Object.entries(e.recipeName).filter(([k]) => k === 'pl' || k === 'en'));
  }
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
  const count = Math.min(5, hi - lo + 1);
  return [...new Set(Array.from({ length: count }, (_, i) => lo + Math.round(i * (hi - lo) / Math.max(1, count - 1))))];
}

/** Use the recipe screen’s Last shape without changing the saved configuration contract. */
export function journalRestore(entry: JournalEntry) {
  return { recipeId: entry.recipeId, mode: 'dose' as const, value: entry.dose, ratio: entry.ratio, kasuya: null,
    grinderId: grinders.find(g => g.id === entry.grinderId)?.id ?? null };
}

export function bestFor(entries: JournalEntry[], recipeId: string, beanId: string | null): JournalEntry | null {
  return entries.filter(e => e.recipeId === recipeId && (e.beanId ?? null) === beanId && e.rating != null)
    .sort((a, b) => b.rating! - a.rating! || b.brewedAt - a.brewedAt)[0] ?? null;
}

/** Free-text settings are adjusted only when they identify a step of the recorded grinder. */
export function repeatGrind(entry: JournalEntry, delta = 0, lang: keyof Text = 'en'): string | null {
  if (!delta) return entry.grind ?? null;
  const grinder = grinders.find(g => g.id === entry.grinderId);
  if (!grinder || !entry.grind) return entry.grind ?? null;
  const label = entry.grind.trim().split(/\s+/)[0];
  let step: number | null;
  if (grinder.firstUm == null) step = /^\d+$/.test(label) ? Number(label) : null;
  else {
    const max = (grinder.numbers! - 1) * grinder.subLabels!.length;
    const found = Array.from({ length: max + 1 }, (_, n) => n).find(n => grindLabel(n, grinder) === label);
    step = found ?? null;
  }
  if (step == null || !Number.isInteger(step) || step < 0) return entry.grind;
  const max = grinder.firstUm == null ? Infinity : (grinder.numbers! - 1) * grinder.subLabels!.length;
  const target = Math.max(0, Math.min(step + delta, max));
  return `${grindLabel(target, grinder)} ${grinder.unit[lang]}`;
}
