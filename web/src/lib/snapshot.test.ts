// shared/test-vectors/brew-snapshot.json (FIX-006): validation, capture parity, unchanged repeat, changes, Kasuya, round trips.
import { describe, expect, it } from 'vitest';
import vectors from '../../../shared/test-vectors/brew-snapshot.json';
import { kasuya } from './brew';
import { journalSnapshot, mergeJournal, normalizeEntry, validEntry, type JournalEntry } from './journal';
import { exportRecipes, planBrew, readRecipeFile } from './recipes';
import { methodById, recipes } from './data';
import { ENGINE, retention } from './brew';
import { applyChange, captureSnapshot, directPlan, replanSnapshot, repeatMode, snapshotSummary, validSnapshot, type BrewSnapshot } from './snapshot';

const V: any = vectors;
const clone = <T>(v: T): T => structuredClone(v);
const unescape = (p: string) => p.slice(1).split('/').map(x => x.replace(/~1/g, '/').replace(/~0/g, '~'));
function patch(value: any, set: Record<string, unknown> = {}, remove: string[] = []) {
  const v = clone(value);
  const walk = (path: string, fn: (parent: any, key: string) => void) => {
    const parts = unescape(path); let o = v;
    for (const k of parts.slice(0, -1)) o = o[k];
    fn(o, parts.at(-1)!);
  };
  for (const [p, x] of Object.entries(set)) walk(p, (o, k) => { o[k] = clone(x); });
  for (const p of remove) walk(p, (o, k) => { if (Array.isArray(o)) o.splice(Number(k), 1); else delete o[k]; });
  return v;
}
const snap = (name: string): BrewSnapshot => clone(V.snapshots[name]);
/** Absent and null are the same value. */
const strip = (v: any): any => Array.isArray(v) ? v.map(strip) : v && typeof v === 'object'
  ? Object.fromEntries(Object.entries(v).filter(([, x]) => x != null).map(([k, x]) => [k, strip(x)])) : v;
const entryWith = (s: BrewSnapshot | null, extra: object = {}): JournalEntry => ({ ...clone(V.journalBase), ...(s ? snapshotSummary(s) : {}), brewSnapshot: s, ...extra });

describe('brew snapshot validation', () => {
  for (const c of V.validation) it(c.name, () => {
    // The schema layer is checked in schema.test.ts; here the client validator, which adds the semantic rules.
    expect(validSnapshot(patch(V.snapshots[c.snapshot], c.set, c.remove))).toBe(c.valid);
  });
  for (const p of V.nonFinitePaths) for (const x of [NaN, Infinity, -Infinity]) it(`${p} = ${x}`, () => {
    expect(validSnapshot(patch(V.snapshots.hybrid, { [p]: x }))).toBe(false);
  });
});

describe('journal entries with a snapshot', () => {
  for (const c of V.journalValidation) it(c.name, () => {
    const base: any = clone(V.journalBase);
    if ('snapshot' in c) base.brewSnapshot = c.snapshot == null ? null : patch(V.snapshots[c.snapshot], c.snapshotSet);
    const e = patch(base, c.set, c.remove);
    expect(validEntry(normalizeEntry(e))).toBe(c.valid);
    if (c.expectedRejected) {
      const kept = entryWith(snap('roundedWater'));
      const r = mergeJournal([kept], [e]);
      expect(r.rejected).toBe(c.expectedRejected);
      expect(r.entries).toEqual([kept]); // the existing id stays, never replaced or turned legacy
    }
  });
});

describe('capture: manual and session give one snapshot', () => {
  for (const c of V.capture) it(c.name, () => {
    const s = snap(c.snapshot);
    const capture = () => captureSnapshot({ recipe: s.recipe, ratio: s.ratio, input: s.input, method: s.method, cup: s.cup, retention: s.retention,
      kasuya: s.kasuya, grinder: s.grinder, bean: s.bean });
    const [manual, session] = c.origins.map(() => capture());
    expect(manual).toEqual({ ...V.snapshots[c.expectedSnapshot], engine: ENGINE });
    expect(session).toEqual(manual);
    manual.recipe.steps[0].text.en = 'mutated';
    expect(session.recipe.steps[0].text.en).not.toBe('mutated'); // no shared objects
    expect(s.recipe.steps[0].text.en).not.toBe('mutated');
    const sum = snapshotSummary(session);
    expect(sum).toEqual(c.expectedSummary);
    const entry = { ...journalSnapshot(session.recipe, session.ratio, session.cup, 'session', 1, 'journal-x'), brewSnapshot: session };
    expect(validEntry(entry)).toBe(true);
  });
});

describe('unchanged repeat opens the snapshot', () => {
  for (const c of V.repeat) it(c.name, () => {
    const s = snap(c.snapshot);
    const entry = entryWith(s, c.observations ?? {});
    for (const source of c.sources) {
      const shown = source === 'journal' ? entry.brewSnapshot! : s;
      const { snapshot } = applyChange(shown, null);
      expect(snapshot).toEqual(V.snapshots[c.expectedSnapshot]);
      const plan = directPlan(snapshot);
      expect(plan.res).toEqual({ dose: snapshot.recipe.dose, water: snapshot.recipe.water, beverage: snapshot.cup });
      expect(plan.recipe).toEqual(V.snapshots[c.expectedSnapshot].recipe);
    }
  });
  it('251 g stays 251 g (journal Repeat before FIX-006 gave 252 g)', () => {
    const { res } = directPlan(snap('roundedWater'));
    expect(res).toEqual({ dose: 15.1, water: 251, beverage: 221 });
  });
});

describe('deliberate changes touch only their fields', () => {
  for (const c of V.changes) it(c.name, () => {
    const source = patch(V.snapshots[c.snapshot], c.set);
    const before = clone(source);
    const { snapshot, applied } = applyChange(source, c.change, c.lang ?? 'en');
    expect(applied).toBe(c.applied);
    expect(strip(snapshot)).toEqual(strip(patch(before, c.expectedSet)));
    expect(source).toEqual(before);
  });
  it('a mass edit re-plans from the captured retention and keeps the timeline', () => {
    const s = snap('concentrate');
    const p = replanSnapshot(s, 'dose', 15, s.ratio);
    expect(p.ok).toBe(true);
    expect(p.recipe.steps.map(x => x.at)).toEqual(s.recipe.steps.map(x => x.at));
    expect(p.recipe.targetYield).toBe(Math.round(60 - 15 * s.retention));
    expect(p.res.beverage).toBe(p.recipe.targetYield! + p.recipe.bypass! + p.recipe.ice!);
    expect(replanSnapshot(s, 'dose', 15, s.retention).ok).toBe(false);
  });
});

describe('observation edits keep the start', () => {
  for (const c of V.observationEdits) it(c.name, () => {
    const e = patch(entryWith(snap(c.snapshot)), c.set);
    expect(validEntry(e)).toBe(true);
    expect(e.brewSnapshot).toEqual(V.snapshots[c.expectedSnapshot]);
  });
});

describe('Kasuya: captured options and pours replay without defaults', () => {
  it('reads strength 1 and legacy 4 without rewriting a saved timeline', () => {
    for (const strength of [1, 4]) {
      const s = snap('kasuya');
      s.kasuya = { balance: 60, strength, roast: 93 };
      const loaded = JSON.parse(JSON.stringify(s));
      expect(validSnapshot(loaded)).toBe(true);
      expect(applyChange(loaded, null).snapshot).toEqual(s);
    }
  });

  for (const c of V.kasuya) it(JSON.stringify(c.options), () => {
    const { balance, strength, roast } = c.options;
    const base = kasuya(snap('kasuya').recipe, balance, strength, roast);
    const plan = planBrew(base, 'dose', 20, 15, 2);
    expect(plan.ok).toBe(true);
    const s = captureSnapshot({ recipe: plan.recipe, ratio: 15, input: { mode: 'dose', value: 20 }, method: { id: 'v60', absorption: 2, yieldBased: false },
      cup: plan.res.beverage, retention: 2, kasuya: c.options });
    expect(validSnapshot(s)).toBe(true);
    const replay = applyChange(s, null).snapshot;
    const x = c.expected;
    expect([replay.recipe.dose, replay.recipe.water, replay.cup, replay.recipe.tempC, replay.recipe.timeSec]).toEqual([x.dose, x.water, x.cup, x.tempC, x.timeSec]);
    expect(replay.recipe.steps.filter(st => st.to != null).map(st => st.to)).toEqual(x.targets);
    expect(replay.recipe.steps.map(st => st.at)).toEqual(x.at);
    expect(replay.kasuya).toEqual(c.options);
  });
});

describe('legacy entries', () => {
  for (const c of V.legacy) it(c.name, () => {
    expect(validEntry(c.entry)).toBe(true);
    expect(c.entry.brewSnapshot ?? null).toBe(c.expectedOldSnapshot);
    expect(repeatMode(c.entry, c.currentRecipe != null)).toBe(c.canReconstruct ? 'reconstruct' : 'unavailable');
  });
});

describe('round trips', () => {
  const file = (entries: JournalEntry[]) => readRecipeFile(exportRecipes([], entries)).journal!;
  for (const c of V.roundTrip) it(c.name, () => {
    const s = patch(V.snapshots[c.snapshot], c.set);
    const e = entryWith(s);
    if (c.expectedLegacy) {
      // An older client drops the unknown field and re-exports without it: a legacy entry, not an exact repeat.
      const { brewSnapshot: _, ...old } = JSON.parse(JSON.stringify(e));
      const back = mergeJournal([], file([old])).entries[0];
      expect(back.brewSnapshot ?? null).toBe(c.expectedSnapshot);
      expect(repeatMode(back, true)).toBe('reconstruct');
      return;
    }
    // Android writes nulls (encodeDefaults); the web reader treats them as absent.
    const twice = mergeJournal([], file(mergeJournal([], file([JSON.parse(JSON.stringify(e))])).entries)).entries[0];
    expect(strip(twice.brewSnapshot)).toEqual(strip(s));
    expect(twice.brewSnapshot!.ratio).toBe(s.ratio);
    expect(twice.brewSnapshot!.retention).toBe(s.retention);
  });
});

it('every catalog recipe captures a valid snapshot (no field outside the schema, all invariants hold)', () => {
  for (const r of recipes) {
    const m = methodById(r.method)!;
    for (const [mode, value] of [['dose', r.dose * 1.3], ['water', r.water], ['beverage', 200]] as const) {
      const plan = planBrew(r, mode, value, r.water / r.dose, m.absorption);
      if (!plan.ok) continue;
      const s = captureSnapshot({ recipe: plan.recipe, ratio: r.water / r.dose, input: { mode, value }, method: { id: m.id, absorption: m.absorption, yieldBased: !!m.yieldBased },
        cup: plan.res.beverage, retention: retention(r, m.absorption), kasuya: null, grinder: { id: 'c40', name: 'Comandante C40', settingText: null }, bean: null });
      expect(validSnapshot(s), `${r.id} ${mode}`).toBe(true);
      expect(validEntry({ ...journalSnapshot(s.recipe, s.ratio, s.cup, 'manual', 1, 'j'), brewSnapshot: s }), r.id).toBe(true);
    }
  }
});
