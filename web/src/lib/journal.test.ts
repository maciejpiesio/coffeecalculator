import { describe, expect, it } from 'vitest';
import repeatVectors from '../../../shared/test-vectors/repeat-grind.json';
import grindVectors from '../../../shared/test-vectors/journal-grind.json';
import vectors from '../../../shared/test-vectors/journal.json';
import { grindSuggestions, journalSnapshot, mergeJournal, sortJournal, validEntry, type JournalEntry } from './journal';
import { grindLabel } from './brew';
import { grinders, recipes } from './data';

describe('shared journal vectors', () => {
  it.each(vectors.valid)('$name', v => expect(validEntry(v.entry)).toBe(v.valid));
  it('sorts without mutating the input', () => {
    const entries = vectors.sort.input as JournalEntry[], before = structuredClone(entries);
    expect(sortJournal(entries).map(e => e.id)).toEqual(vectors.sort.expected);
    expect(entries).toEqual(before);
  });
  it('merges, keeps existing notes and counts rejected entries', () => {
    const v = vectors.merge, existing = v.existing as JournalEntry[], before = structuredClone(existing);
    const result = mergeJournal(existing, v.imported);
    expect(result.entries.map(e => e.id)).toEqual(v.expected);
    expect(result.rejected).toBe(v.rejected);
    expect(result.added).toBe(1);
    for (const [id, note] of Object.entries(v.expectedNotes)) expect(result.entries.find(e => e.id === id)?.note).toBe(note);
    expect(existing).toEqual(before);
    expect(mergeJournal(result.entries, v.imported).added).toBe(0);
  });
  it('rejects non-finite numbers and drops unknown imported fields', () => {
    const e = vectors.valid[0].entry;
    for (const field of ['dose', 'water', 'ratio', 'cup', 'tempC', 'brewedAt']) for (const n of [NaN, Infinity, -Infinity]) expect(validEntry({ ...e, [field]: n })).toBe(false);
    expect(mergeJournal([], [{ ...e, extra: true, recipeName: { ...e.recipeName, extra: true } }]).entries).toEqual([e]);
  });
  it('captures independent recipe data with the exact ratio and cup', () => {
    const recipe = structuredClone(recipes[0]);
    const e = journalSnapshot(recipe, 16.666666666666668, 220, 'manual', 123);
    recipe.name.en = 'Changed'; recipe.grindUm[0] = 0;
    expect(validEntry(e)).toBe(true);
    expect(e.ratio).toBe(16.666666666666668);
    expect(e.recipeName.en).not.toBe('Changed');
    expect(e.grindUm?.[0]).not.toBe(0);
  });
});

describe('shared grind suggestion vectors', () => {
  it.each(grindVectors.cases)('suggests $expected for $grindUm', v => {
    const grinder = { ...grinders[0], umPerStep: v.umPerStep, unit: v.unit };
    const values = grindSuggestions(v.grindUm as [number, number], grinder);
    expect(values).toEqual(v.expected);
    for (const lang of ['pl', 'en'] as const) expect(values.map(n => `${grindLabel(n, grinder)} ${v.unit[lang]}`)).toEqual(v.text[lang]);
  });
  it('accepts optional grind text and preserves it on import', () => {
    const entry = { ...vectors.valid[0].entry, grind: '23 clicks' };
    expect(validEntry(entry)).toBe(true);
    expect(validEntry({ ...entry, grind: null })).toBe(true);
    expect(validEntry({ ...entry, grind: 23 })).toBe(false);
    expect(mergeJournal([], [entry]).entries).toEqual([entry]);
  });
});

it('repeats recorded settings and adjusts hand and dial grinders by one step', async () => {
  const { repeatGrind } = await import('./journal');
  const { grinders } = await import('./data');
  const { grindLabel } = await import('./brew');
  const entry = { ...journalSnapshot(recipes[0], 16, 220, 'manual', 1), grinderId: 'c40', grind: '20 clicks' };
  expect(repeatGrind(entry)).toBe('20 clicks');
  expect(repeatGrind(entry, -1)).toBe('19 clicks');
  expect(repeatGrind({ ...entry, grind: '20 klików' }, 1, 'pl')).toBe('21 klików');
  expect(repeatGrind({ ...entry, grind: '0' }, -1)).toBe('0 clicks');
  for (const grinder of grinders.filter(g => g.firstUm != null)) {
    expect(repeatGrind({ ...entry, grinderId: grinder.id, grind: grindLabel(5, grinder) }, -1)).toBe(`${grindLabel(4, grinder)} ${grinder.unit.en}`);
    expect(repeatGrind({ ...entry, grinderId: grinder.id, grind: grindLabel(0, grinder) }, -1)).toBe(`${grindLabel(0, grinder)} ${grinder.unit.en}`);
  }
  for (const grind of ['', 'medium', '19–21', '20.5 clicks']) expect(repeatGrind({ ...entry, grind }, -1)).toBe(grind);
  expect(repeatGrind({ ...entry, grinderId: 'missing' }, -1)).toBe(entry.grind);
});

describe('shared repeat grind vectors', () => {
  it.each(repeatVectors.cases)('$grinderId: $grind + $delta ($lang)', async v => {
    const { repeatGrind } = await import('./journal');
    const entry = { ...journalSnapshot(recipes[0], 16, 220, 'manual', 1), grinderId: v.grinderId, grind: v.grind };
    expect(repeatGrind(entry, v.delta, v.lang as 'pl' | 'en')).toBe(v.expect);
  });
});
