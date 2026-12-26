import { grindStep, sortJournal, type JournalEntry } from './journal';

/** rating: only for reason 'best', the rating of the brew whose grind it goes back to. */
export type Change = { kind: 'none' | 'keep' | 'grind' | 'temp' | 'ratio'; delta: number; reason: string; rating?: number };
export function nextChange(entry: JournalEntry, history: JournalEntry[] = []): Change {
  const taste = entry.taste ?? [];
  const under = taste.includes('sour') || taste.includes('flat');
  const over = taste.includes('bitter') || taste.includes('astringent');
  const time = entry.actualSec == null || entry.timeSec == null ? 0 : entry.actualSec - entry.timeSec;
  let change: Change;
  if (!taste.length) change = { kind: 'none', delta: 0, reason: 'noTaste' };
  else if (taste.length === 1 && taste[0] === 'balanced') change = { kind: 'keep', delta: 0, reason: 'balanced' };
  else if (under && over) change = { kind: 'none', delta: 0, reason: 'mixed' };
  else if (under) change = time >= 15 && (entry.tempC ?? 0) + 2 <= 100
    ? { kind: 'temp', delta: 2, reason: 'sourSlow' }
    : { kind: 'grind', delta: -1, reason: time >= 15 ? 'sourSlowHot' : time <= -15 ? 'sourFast' : 'sour' };
  else if (over) change = time <= -15 ? { kind: 'temp', delta: -2, reason: 'bitterFast' }
    : { kind: 'grind', delta: 1, reason: time >= 15 ? 'bitterSlow' : 'bitter' };
  else if (taste.includes('weak') && !taste.includes('strong')) change = { kind: 'ratio', delta: -1, reason: 'weak' };
  else if (taste.includes('strong') && !taste.includes('weak')) change = { kind: 'ratio', delta: 1, reason: 'strong' };
  else change = { kind: 'none', delta: 0, reason: 'mixed' };
  const earlier = sortJournal(history.filter(e => e.brewedAt < entry.brewedAt && e.recipeId === entry.recipeId && (e.beanId ?? null) === (entry.beanId ?? null)));
  const step = change.kind === 'grind' ? grindStep(entry.grind, entry.grinderId) : null;
  if (step != null) {
    const best = earlier.filter(e => (e.rating ?? 0) > (entry.rating ?? 0) && (e.grinderId == null || e.grinderId === entry.grinderId) && grindStep(e.grind, entry.grinderId) != null)
      .sort((a, b) => b.rating! - a.rating! || b.brewedAt - a.brewedAt)[0];
    const delta = best ? grindStep(best.grind, entry.grinderId)! - step : 0;
    if (delta && Math.sign(delta) === Math.sign(change.delta)) return { kind: 'grind', delta, reason: 'best', rating: best.rating! };
  }
  const previous = earlier[0];
  if (previous && (change.kind === 'grind' || change.kind === 'temp') && !(entry.rating != null && entry.rating > (previous.rating ?? 0))) {
    const before = nextChange(previous);
    if (before.kind === change.kind && Math.sign(before.delta) === Math.sign(change.delta)) {
      change = { kind: change.kind === 'grind' ? 'temp' : 'grind', delta: change.kind === 'grind' ? -2 * Math.sign(change.delta) : -Math.sign(change.delta), reason: 'switchLever' };
    }
  }
  return change;
}
export function previousEntry(entries: JournalEntry[], entry: JournalEntry): JournalEntry | null {
  return sortJournal(entries.filter(e => e.brewedAt < entry.brewedAt && e.recipeId === entry.recipeId && (!entry.beanId || e.beanId === entry.beanId)))[0] ?? null;
}
export const DIFF_FIELDS = ['bean', 'grinder', 'grind', 'dose', 'water', 'ratio', 'tempC', 'actualSec', 'rating', 'taste'] as const;
export type DiffField = typeof DIFF_FIELDS[number];
export function diffEntries(a: JournalEntry, b: JournalEntry) {
  const value = (e: JournalEntry, field: DiffField): string | number | string[] | null => {
    if (field === 'bean') return e.beanId || e.bean || null;
    if (field === 'grinder') return e.grinderId || null;
    if (field === 'taste') return e.taste?.length ? [...e.taste].sort() : null;
    const v = e[field];
    if (v == null || v === '') return null;
    if (field === 'dose' || field === 'ratio') return Math.round((v as number) * 10) / 10;
    if (field === 'water') return Math.round(v as number);
    return v;
  };
  return DIFF_FIELDS.flatMap(field => {
    const av = value(a, field), bv = value(b, field);
    return JSON.stringify(av) === JSON.stringify(bv) ? [] : [{ field, a: av, b: bv }];
  });
}
