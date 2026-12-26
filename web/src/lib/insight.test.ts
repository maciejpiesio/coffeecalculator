import { expect, it } from 'vitest';
import next from '../../../shared/test-vectors/next-change.json';
import compare from '../../../shared/test-vectors/journal-compare.json';
import { nextChange, previousEntry, diffEntries } from './insight';
import type { JournalEntry } from './journal';
for (const v of next.cases) it(v.name, () => expect(nextChange(v.entry as JournalEntry, v.history as JournalEntry[])).toEqual(v.expected));
for (const v of compare.diff) it(v.name, () => expect(diffEntries(v.a as JournalEntry, v.b as JournalEntry)).toEqual(v.expected));
for (const v of compare.previous) it(v.name, () => expect(previousEntry(v.entries as JournalEntry[], v.entries.find(e => e.id === v.entry) as JournalEntry)?.id ?? null).toBe(v.expected));
