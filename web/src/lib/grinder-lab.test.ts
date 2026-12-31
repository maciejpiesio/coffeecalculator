// Grinder Lab shared vectors (1.16.0): grinder-model.json, grinder-calibration.json, grinder-observed.json, grinder-convert.json.
import { describe, expect, it } from 'vitest';
import imports from '../../../shared/test-vectors/grinder-import.json';
import semantics from '../../../shared/test-vectors/grinder-semantics.json';
import { grinders as catalog } from './data';
import { estimateText, basisText, grindSpan, unitAfter } from './grinder-copy';
import units from '../../../shared/test-vectors/grinder-unit.json';
import model from '../../../shared/test-vectors/grinder-model.json';
import cal from '../../../shared/test-vectors/grinder-calibration.json';
import observed from '../../../shared/test-vectors/grinder-observed.json';
import convert from '../../../shared/test-vectors/grinder-convert.json';
import type { Grinder } from './data';
import {
  archive, canon, carry, confidence, current, convertGrind, edit, grinderErrors, instanceErrors, journalGrinder, label, maxStep, mechanism, mergeGrinderInstances,
  observedRange, ownedIds, remapGrinderJournal, parseSetting, readingFor, readingUm, recalibrate, snapshotGrinderId, stepFor, umAt, type GrinderInstance
} from './grinder';

const near = (a: number | null | undefined, b: number | null | undefined) => {
  if (b == null) return expect(a ?? null).toBeNull();
  expect(Math.abs(a! - b)).toBeLessThanOrEqual(5e-4);
};
const by = <T extends { id: string }>(list: T[]) => (id: string) => list.find(x => x.id === id)!;

describe('grinder-model.json', () => {
  const g = by(model.grinders as Grinder[]);
  it.each(model.label)('label $grinder $step → $label', v => expect(label(g(v.grinder), v.step)).toBe(v.label));
  it.each(model.parse)('parse $grinder "$text" → $step', v => expect(parseSetting(g(v.grinder), v.text)).toBe(v.step));
  it.each(model.um)('um $grinder $step', v => near(umAt(g(v.grinder), v.step), v.um));
  it.each(model.step)('step $grinder $um µm', v => expect(stepFor(g(v.grinder), v.um)).toEqual({ step: v.step, clamped: v.clamped }));
  it.each(model.range)('range $grinder', v => {
    expect(mechanism(g(v.grinder))).toBe(v.mechanism);
    expect(maxStep(g(v.grinder))).toBe(v.maxStep);
    expect(confidence(g(v.grinder))).toBe(v.confidence);
  });
  it.each(model.validation)('validation: $name', (v: any) => {
    const r = grinderErrors(v.grinder);
    expect(r.layer === null).toBe(v.valid);
    if (!v.valid) expect(r.layer).toBe(v.layer);
    if (v.layer === 'semantic') expect(r.errors).toEqual(v.errors);
  });
});

describe('grinder-calibration.json', () => {
  const g = by(cal.grinders as Grinder[]), x = by(cal.instances as GrinderInstance[]);
  const revOf = (id: string, rev: number) => x(id).calibrations.find(c => c.rev === rev)!;
  it.each(cal.um)('um $instance rev $rev reading $step', (v: any) => {
    const got = readingUm(g(x(v.instance).model), revOf(v.instance, v.rev), v.step);
    if (!v.expect) return expect(got).toBeNull();
    near(got!.um, v.expect.um);
    expect({ ...got, um: 0 }).toEqual({ ...v.expect, um: 0 });
  });
  it.each(cal.step)('step $instance rev $rev $um µm', (v: any) =>
    expect(readingFor(g(x(v.instance).model), revOf(v.instance, v.rev), v.um)).toEqual(v.expect));
  it.each(cal.carry)('carry $instance from $fromRev at $step', (v: any) =>
    expect(carry(g(x(v.instance).model), x(v.instance), v.fromRev, v.step)).toEqual(v.expect));
  it('a snapshot Repeat runs on the entry\'s physical grinder while it is mine, active and of the snapshot model', () => {
    const list = cal.instances as GrinderInstance[];
    expect(snapshotGrinderId('c40', 'grinder-home', list)).toBe('grinder-home');
    expect(snapshotGrinderId('c40', 'grinder-home', list.map(i => ({ ...i, archived: true })))).toBe('c40');
    expect(snapshotGrinderId('c40', 'grinder-gone', list)).toBe('c40');
    expect(snapshotGrinderId('fellow-ode2', 'grinder-home', list)).toBe('fellow-ode2');
    expect(snapshotGrinderId('c40', null, list)).toBe('c40');
    expect(snapshotGrinderId(null, null, list)).toBeNull();
  });
  it.each(cal.lifecycle)('lifecycle $op $instance', (v: any) => {
    const before = structuredClone(x(v.instance));
    const got = v.op === 'recalibrate' ? recalibrate(before, v.calibration, v.now) : v.op === 'edit' ? edit(before, v.patch, v.now) : archive(before, v.archived, v.now);
    expect(got).toEqual(v.expect);
    expect(before).toEqual(x(v.instance)); // never edited in place
  });
  it.each(cal.journal)('journal capture $instance', (v: any) => {
    const got = journalGrinder(v.instance ? null : g(v.grinder), v.instance ? x(v.instance) : null);
    expect(canon({ ...got, grind: v.grind })).toBe(canon(v.expect));
  });
  it.each(cal.owned)('owned $ids', (v: any) => {
    const instances = (cal.instances as GrinderInstance[]).map(i => (v.archived ?? []).includes(i.id) ? { ...i, archived: true } : i);
    expect(ownedIds(cal.grinders, v.ids, instances)).toEqual(v.expect);
  });
  it.each(cal.validation)('validation: $name', (v: any) => {
    const r = instanceErrors(v.instance);
    expect(r.layer === null).toBe(v.valid);
    if (!v.valid) expect(r.layer).toBe(v.layer);
    if (v.layer === 'semantic') expect(r.errors).toEqual(v.errors);
  });
  it.each(cal.merge.map((m: any, i) => ({ ...m, name: m.name ?? `merge ${i}` })))('merge: $name', (v: any) => {
    const existing = v.existing.map((id: string) => structuredClone(x(id)));
    expect(mergeGrinderInstances(existing, v.imported)).toEqual(v.expect);
  });
});

describe('grinder-observed.json', () => {
  it.each(observed.cases)('$name', (v: any) => {
    const got: any = observedRange(observed.grinders as Grinder[], observed.instances as GrinderInstance[], observed.beans, observed.entries, v.query);
    for (const k of ['median', 'q1', 'q3'] as const) if (k in v.expect) { near(got[k], v.expect[k]); got[k] = v.expect[k]; }
    expect(got).toEqual(v.expect);
  });
});

describe('grinder-convert.json', () => {
  it.each(convert.cases)('$name', (v: any) => expect(convertGrind(convert.grinders as Grinder[], v.from, v.to)).toEqual(v.expect));
});

describe('my grinders in IndexedDB and the export file', () => {
  it('save, stale save refused, recalibration kept, import union-merges and never revives a deleted grinder', async () => {
    const { IDBFactory } = await import('fake-indexeddb');
    const { vi } = await import('vitest');
    const { deleteGrinder, importRecipeFile, listGrinders, openDb, saveGrinder } = await import('./db');
    const { exportRecipes, readRecipeFile } = await import('./recipes');
    const { newInstance } = await import('./grinder');
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = (await openDb(() => {}))!;
    try {
      const home = newInstance('c40', 'C40 dom', 1000, 'grinder-home', true);
      expect(await saveGrinder(db, home, null)).toBe(true);
      expect(await saveGrinder(db, home, null)).toBe(false); // the id exists: a second "new" save is stale
      const rev2 = recalibrate(home, { zeroOffset: 2 }, 2000);
      expect(await saveGrinder(db, rev2, home)).toBe(true);
      expect(await saveGrinder(db, edit(home, { name: 'Other tab' }, 3000), home)).toBe(false); // another tab saved first
      expect(await listGrinders(db)).toEqual([rev2]);
      // Another device made calibration 2 differently and a calibration 3: union, conflict on 2, this device's 2 kept.
      const laptop = { ...recalibrate(recalibrate(home, { zeroOffset: 1 }, 2500), { zeroOffset: 3 }, 2600), name: 'C40 (laptop)' };
      const raw = exportRecipes([], [], [], null, [], [laptop, { ...home, id: 'grinder-new', legacy: true }, { ...home, id: 'c40' }]);
      const file = readRecipeFile(raw);
      const r = await importRecipeFile(db, [], [], [], null, [], file.grinders!);
      expect([r.grindersAdded, r.grindersRejected]).toEqual([1, 1]);
      expect(r.grinderConflicts).toEqual([{ id: 'grinder-home', rev: 2, name: 'C40 (laptop)' }]);
      const [merged, added] = await listGrinders(db);
      expect(merged.calibrations.map(c => c.zeroOffset)).toEqual([0, 2, 1, 3]);
      expect(added.legacy).toBe(false); // a second legacy instance of one model loses it
      const again = await importRecipeFile(db, [], [], [], null, [], file.grinders!);
      expect(again.grindersAdded).toBe(0);
      expect(await listGrinders(db)).toEqual([merged, added]); // importing twice changes nothing
      await deleteGrinder(db, 'grinder-new');
      await importRecipeFile(db, [], [], [], null, [], file.grinders!);
      expect((await listGrinders(db)).map(x => x.id)).toEqual(['grinder-home']);
    } finally { db.close(); vi.unstubAllGlobals(); }
  });
});


describe('grinder-semantics.json', () => {
  it.each(semantics.notation)('$id notation and limits', v => {
    const g = catalog.find(g => g.id === v.id)!;
    expect([mechanism(g), maxStep(g)]).toEqual([v.mechanism, v.maxStep]);
    for (const c of v.parse) expect(parseSetting(g, c.text)).toBe(c.step);
  });
  it.each(semantics.measure)('$id source measure', v => expect(catalog.find(g => g.id === v.id)?.measure).toBe(v.measure));
  it.each(semantics.dialEstimates)('%s is interpolated from recommended ranges', id => {
    const g = catalog.find(g => g.id === id)!;
    expect([g.basis, g.verified]).toEqual(['estimate', false]);
    expect(basisText('en', g)).toContain('interpolated from recommended grind ranges');
  });
  it('keeps the documented 2x C40 / Red Clix click relation as separate models', () => {
    const r = semantics.relation, g = (id: string) => catalog.find(g => g.id === id)!;
    expect(stepFor(g(r.to), umAt(g(r.from), r.step)!).step).toBe(r.targetStep);
  });
  it.each(['pl', 'en'] as const)('labels µm as grind size estimates in %s', L => {
    expect(estimateText(L, [600, 700], 'low')).toContain(semantics.copy[L]);
  });
});


describe('grinder-import.json', () => {
  it('keeps both calibration histories, remaps imported references and preferred settings, and is idempotent', () => {
    const merged = mergeGrinderInstances(imports.existing as GrinderInstance[], imports.imported);
    expect(merged.instances).toEqual(imports.expect.instances);
    expect(merged.remapped).toEqual(imports.expect.remapped);
    const existingIds = new Set(imports.existingJournal.map(e => e.id));
    const incoming = imports.journal.filter(e => !existingIds.has(e.id));
    expect([...remapGrinderJournal(incoming, merged.remapped), ...imports.existingJournal].sort((a: any, b: any) => a.id.localeCompare(b.id)))
      .toEqual([...imports.expect.journal].sort((a, b) => a.id.localeCompare(b.id)));
    const again = mergeGrinderInstances(merged.instances, imports.imported);
    expect(again.instances).toEqual(merged.instances);
    expect(again.remapped).toEqual(merged.remapped);
  });
  it('local wins: the older imported calibration is kept but never becomes current', () => {
    const v = imports.localWins;
    const merged = mergeGrinderInstances(v.existing as GrinderInstance[], v.imported);
    expect(merged.instances).toEqual(v.expect.instances);
    expect(merged.remapped).toEqual(v.expect.remapped);
    const x = merged.instances[0];
    expect(current(x).rev).toBe(v.expect.currentRev);
    expect(current(recalibrate(x, { zeroOffset: 1 }, 9)).rev).toBe(v.expect.nextRev);
    expect(carry(catalog.find(g => g.id === x.model)!, x, v.expect.carry.fromRev, v.expect.carry.step)).toEqual(v.expect.carry.expect);
  });
  it('the atomic file import remaps only incoming journal references', async () => {
    const { IDBFactory } = await import('fake-indexeddb');
    const { vi } = await import('vitest');
    const { importRecipeFile, listGrinders, listJournal, openDb } = await import('./db');
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = (await openDb(() => {}))!;
    try {
      await importRecipeFile(db, [], imports.existingJournal, [], null, [], imports.existing);
      await importRecipeFile(db, [], imports.journal, [], null, [], imports.imported);
      expect(await listGrinders(db)).toEqual(imports.expect.instances);
      expect((await listJournal(db)).map(e => [e.id, e.calibrationRev ?? null]).sort()).toEqual(imports.expect.journal.map(e => [e.id, e.calibrationRev ?? null]).sort());
      await importRecipeFile(db, [], imports.journal, [], null, [], imports.imported);
      expect(await listGrinders(db)).toEqual(imports.expect.instances);
    } finally { db.close(); vi.unstubAllGlobals(); }
  });
});

describe('grinder-unit.json', () => {
  const g = (id: string) => catalog.find(x => x.id === id)!;
  it.each(units.cases)('$grinder $lang $label → $unit', v => expect(unitAfter(g(v.grinder), v.label, v.lang as 'pl' | 'en')).toBe(v.unit));
  it.each(units.ranges)('$grinder $lang $lo–$hi → $text', v => expect(grindSpan(g(v.grinder), v.lo, v.hi, v.lang as 'pl' | 'en')).toBe(v.text));
  it('every counted unit has its plural forms', () => {
    for (const x of catalog.filter(x => /klik/.test(x.unit.pl))) expect(x.unitCount?.pl).toHaveLength(3);
  });
});
