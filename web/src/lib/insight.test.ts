import { expect, it } from 'vitest';
import next from '../../../shared/test-vectors/next-change.json';
import compare from '../../../shared/test-vectors/journal-compare.json';
import { nextChange, previousEntry, diffEntries } from './insight';
import type { JournalEntry } from './journal';
for (const v of next.cases) it(v.name, () => expect(nextChange(v.entry as JournalEntry, v.history as JournalEntry[])).toEqual(v.expected));
for (const v of compare.diff) it(v.name, () => expect(diffEntries(v.a as JournalEntry, v.b as JournalEntry)).toEqual(v.expected));
for (const v of compare.previous) it(v.name, () => expect(previousEntry(v.entries as JournalEntry[], v.entries.find(e => e.id === v.entry) as JournalEntry)?.id ?? null).toBe(v.expected));
it('best: copy and prefill name the best grind', async () => {
  const { suggestionText } = await import('./insight-copy');
  const { repeatGrind } = await import('./journal');
  const v = next.cases.find(c => c.name === 'best: back to the best grind')!;
  const entry = v.entry as JournalEntry, change = nextChange(entry, v.history as JournalEntry[]);
  expect(repeatGrind(entry, change.delta, 'pl')).toBe('17 klików');
  expect(suggestionText(entry, change, 'pl', 'metric')).toBe('Wróć do 17 klików z najlepszego parzenia (5/5)');
  expect(suggestionText(entry, change, 'en', 'metric')).toBe('Go back to 17 clicks from your best brew (5/5)');
});
