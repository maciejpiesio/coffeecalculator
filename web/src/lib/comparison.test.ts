// Contract adoption only: pending behavioral cases still have their input schemas checked.
import { describe, expect, it } from 'vitest';
import { readdirSync, readFileSync } from 'node:fs';
import { makeValidator } from './jsonschema';
import { nextChange, suggestionOutcome, previousEntry, diffEntries, type Change } from './insight';
import { applyEntryChange, type SnapshotChange } from './snapshot';
import { comparePair } from './stats';
import { grinders } from './data';
import { validEntry, type JournalEntry } from './journal';

const shared = new URL('../../../shared/', import.meta.url);
const read = (path: string) => JSON.parse(readFileSync(new URL(path, shared), 'utf8'));
const vectors = read('test-vectors/comparison.json');
const schemas = Object.fromEntries(readdirSync(new URL('schema/', shared)).filter(f => f.endsWith('.json')).map(f => [f, read('schema/' + f)]));
const validate = makeValidator(schemas);
// JSON overlays: merge objects only; arrays and explicit null replace the whole value.
const merge = (a: any, b: any): any => b && typeof b === 'object' && !Array.isArray(b)
  ? Object.fromEntries(Object.keys({ ...a, ...b }).map(k => [k, k in b ? merge(a?.[k], b[k]) : structuredClone(a[k])])) : structuredClone(b);
const input = (c: any) => merge(vectors.base, c.input);

it('overlay semantics preserve null, replace arrays, merge objects and leave the base untouched', () => {
  const a = { nested: { a: 1, b: 2 }, values: [1, 2] };
  expect(merge(a, { nested: { a: null }, values: [3] })).toEqual({ nested: { a: null, b: 2 }, values: [3] });
  expect(a).toEqual({ nested: { a: 1, b: 2 }, values: [1, 2] });
});

it('all comparison inputs match the schemas, including pending cases', () => {
  const ids = new Set<string>();
  for (const c of vectors.cases) {
    expect(ids.has(c.id), c.id).toBe(false); ids.add(c.id);
    expect(Object.keys(c.expected).every(k => ['outcome', 'change', 'diff', 'previous', 'repeat', 'pair'].includes(k)), c.id).toBe(true);
    expect(Object.keys(c.expected).length, c.id).toBeGreaterThan(0);
    const v = input(c);
    for (const e of [v.source, v.entry, ...v.history]) expect(validate(schemas['journal.schema.json'], e, 'journal.schema.json'), c.id).toEqual([]);
    // invalidEntry: the entry is a deliberately inconsistent record that readers reject; the pair must still classify alike on both sides.
    expect([v.source, ...v.history].every(validEntry) && validEntry(v.entry) !== (c.invalidEntry === true), c.id).toBe(true);
  }
  expect(Boolean(vectors.pendingImplementation)).toBe(vectors.cases.some((c: any) => c.pending === true));
});

describe('recorded comparison contract', () => {
  for (const c of vectors.cases) it.skipIf(c.pending === true)(`${c.id}: ${c.name}`, () => {
    const v = input(c), expected = c.expected;
    const source = v.source as JournalEntry, entry = v.entry as JournalEntry, shown = v.shown as Change;
    if ('outcome' in expected) expect(suggestionOutcome(entry, source, shown)).toEqual(expected.outcome);
    if ('change' in expected) expect(nextChange(entry, v.history, v.recipe ?? null)).toEqual(expected.change);
    if ('pair' in expected) expect(comparePair(grinders, source, entry)).toEqual(expected.pair);
    if ('diff' in expected) expect(diffEntries(source, entry)).toEqual(expected.diff);
    if ('previous' in expected) expect(previousEntry(v.history, entry)?.id ?? null).toBe(expected.previous);
    if ('repeat' in expected) {
      const before = structuredClone(source);
      // The journal action (BUG-008): its baseline is the source entry's recorded actual grind.
      const r = applyEntryChange(source as JournalEntry & { brewSnapshot: NonNullable<JournalEntry['brewSnapshot']> }, shown as SnapshotChange, v.lang);
      expect({ applied: r.applied, settingText: r.snapshot.grinder?.settingText ?? null }).toEqual(expected.repeat);
      expect(source).toEqual(before);
    }
  });
});
