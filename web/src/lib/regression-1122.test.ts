// FIX-007 regression sweeps for 1.12.2: catalog-wide cases the focused tests do not run.
// Mirror: android/app/src/test/java/app/coffeecalc/Regression1122Test.kt. Checklist: docs/roadmap/fix-007-checklist.md.
import { describe, expect, it } from 'vitest';
import { grinders, recipes } from './data';
import { begin, boundaries, finish, isLast, next, planMs, tick, type Session } from './session';
import { journalRestore, journalSnapshot, mergeJournal, repeatGrind, validEntry } from './journal';
import { repeatTemps } from './insight';
import { grindLabel, parseDecimal, ratioOf } from './brew';
import { fmtMass, fmtTemp, fromGrams, toGrams } from './units';

const dropNulls = (o: object) => Object.fromEntries(Object.entries(o).filter(([, v]) => v != null));

describe('skipping every step still completes the session', () => {
  it.each(recipes.map(r => [r.id, r] as const))('%s', (_, r) => {
    let s: Session = { ...begin(r, 0, 'skip'), journal: journalSnapshot(r, ratioOf(r), r.water, 'session', 0, 'journal-skip') };
    let steps = 0;
    while (!isLast(s, 500)) {
      const n = next(s, 500);
      expect(n.signal).toBe('step');
      s = n.s; steps++;
    }
    expect(steps).toBe(boundaries(r).length - 1);
    expect(next(s, 500).signal).toBe('end'); // the last Next moves to the planned end (overtime)
    const done = finish(s, 1500);
    expect(done.status).toBe('done');
    expect(planMs(done, 1500)).toBe(r.timeSec * 1000);
    expect(done.journal!.actualSec).toBe(2); // 1.5 s running, skipped plan time excluded
    expect(validEntry(done.journal)).toBe(true);
    expect(tick(done, 10_000_000).signal).toBeNull();
    expect(next(done, 10_000_000)).toEqual({ s: done, signal: null });
  });
});

describe('manual entries and brew again, every catalog recipe', () => {
  it.each(recipes.map(r => [r.id, r] as const))('%s', (_, r) => {
    const g = grinders[0];
    const entry = { ...journalSnapshot(r, ratioOf(r), r.water, 'manual', 1000, 'journal-m', g), grind: `${grindLabel(20, g)} ${g.unit.en}` };
    expect(validEntry(entry)).toBe(true);
    // Export/import: the entry survives JSON and a merge into an empty journal.
    const merged = mergeJournal([], [JSON.parse(JSON.stringify(entry))]);
    expect(merged).toMatchObject({ added: 1, rejected: 0 });
    expect(merged.entries[0]).toEqual(dropNulls(entry)); // null and absent mean the same
    // Without a change: exact dose, exact ratio, grinder, recorded temps and grind text.
    expect(journalRestore(entry)).toEqual({ recipeId: r.id, mode: 'dose', value: r.dose, ratio: ratioOf(r), kasuya: null, grinderId: g.id });
    expect(repeatTemps(entry, r, null)).toEqual({ tempC: r.tempC, steps: r.steps.map(s => s.tempC ?? null) });
    expect(repeatGrind(entry, 0)).toBe(entry.grind);
    // With a change: only the requested lever moves, by one step or 2 °C, never past 100 °C.
    const warmer = repeatTemps(entry, r, { kind: 'temp', delta: 2 });
    expect(warmer.tempC).toBe(r.tempC + 2 <= 100 && r.steps.every(s => s.tempC == null || s.tempC + 2 <= 100) ? r.tempC + 2 : r.tempC);
    expect(repeatTemps(entry, r, { kind: 'grind', delta: 1 })).toEqual(repeatTemps(entry, r, null));
    expect(repeatGrind(entry, 1)).toBe(`${grindLabel(21, g)} ${g.unit.en}`);
    expect(repeatGrind(entry, -1)).toBe(`${grindLabel(19, g)} ${g.unit.en}`);
  });
});

describe('decimal separators and unit systems', () => {
  it('a comma and a dot parse the same; malformed text is null, never 0', () => {
    for (const [c, d] of [['16,7', '16.7'], ['0,5', '0.5'], [' 15 ', '15'], [',5', '.5']]) expect(parseDecimal(c)).toBe(parseDecimal(d));
    for (const bad of ['', '1,2,3', '1.2.3', 'abc', '1e3', '1 000']) expect(parseDecimal(bad)).toBeNull();
  });
  it('every catalog dose, water and temperature survives the imperial round trip and keeps its unit', () => {
    for (const r of recipes) for (const g of [r.dose, r.water]) {
      expect(toGrams(fromGrams(g, 'imperial'), 'imperial')).toBeCloseTo(g, 9);
      expect(toGrams(fromGrams(g, 'metric'), 'metric')).toBe(g);
      expect(fmtMass(g, 'imperial')).toMatch(/ oz$/);
      expect(fmtMass(g, 'metric')).toMatch(/ g$/);
      expect(fmtTemp(r.tempC, 'imperial')).toMatch(/ °F$/);
    }
    expect(fmtTemp(93, 'imperial')).toBe('199 °F');
    expect(toGrams(parseDecimal('1,5')!, 'imperial')).toBeCloseTo(42.52425, 5);
  });
});
