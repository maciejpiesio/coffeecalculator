// Water Lab (1.15.0): shared/test-vectors/water-base.json, water-blend.json, water-units.json, water-profile.json, water-brew.json.
import { describe, expect, it, vi } from 'vitest';
import { IDBFactory } from 'fake-indexeddb';
import { importRecipeFile, listJournal, saveJournal, listWater, openDb, saveWater } from './db';
import { exportRecipes, readRecipeFile } from './recipes';
import base from '../../../shared/test-vectors/water-base.json';
import blend from '../../../shared/test-vectors/water-blend.json';
import units from '../../../shared/test-vectors/water-units.json';
import profileV from '../../../shared/test-vectors/water-profile.json';
import brew from '../../../shared/test-vectors/water-brew.json';
import { water, waterRecipes } from './data';
import { addedIons, advice, labelIons, blendFor, blendWater, concentrate, concentrateSalt, direct, fromPpm, ionsToPpm, machineCheck, measure, minConcentrateL, prepareWater, toPpm, type Plan } from './water';
import { archiveProfile, duplicateProfile, normalizeWaterSnapshot, editProfile, mergeWaterProfiles, profileFromBuiltin, profileResult, repeatWater, sameBeanOtherWater, waterDiff, waterProfileErrors, waterSnapshot, type WaterProfile } from './waterProfiles';
import { waterEvidence } from './comparison';
import { diffEntries } from './insight';
import { mergeJournal, normalizeEntry, validEntry, type JournalEntry } from './journal';

/** Deep equality where every number compares within 5e-4 (the vectors' tolerance) and everything else exactly. */
function close(actual: unknown, expected: unknown, path = '$') {
  if (typeof expected === 'number') { expect(typeof actual, path).toBe('number'); expect(Math.abs((actual as number) - expected), path).toBeLessThanOrEqual(5e-4); return; }
  if (expected === null || typeof expected !== 'object') { expect(actual, path).toEqual(expected); return; }
  if (Array.isArray(expected)) { expect(Array.isArray(actual), path).toBe(true); expect((actual as unknown[]).length, path).toBe(expected.length); expected.forEach((e, i) => close((actual as unknown[])[i], e, `${path}[${i}]`)); return; }
  expect(actual && typeof actual === 'object', path).toBeTruthy();
  for (const [k, v] of Object.entries(expected)) close((actual as any)[k], v, `${path}.${k}`);
}
const plan = (c: any) => prepareWater({ base: c.base, target: c.target, method: c.method, liters: c.liters, concentrates: c.concentrates, salts: c.salts });
const nonNegative = (p: Plan) => {
  if (p.status === 'invalid') return;
  for (const x of [...Object.values(p.concentrateG ?? {}), ...Object.values(p.saltG ?? {}), p.baseG, p.distilledG]) expect(x).toBeGreaterThanOrEqual(0);
};

describe('water-base: prepareWater', () => {
  for (const c of base.cases) it(c.name, () => {
    const p = plan(c); close(p, c.expected); nonNegative(p);
    if (p.status !== 'invalid' && p.concentrateG) close(p.baseG + p.distilledG + p.concentrateG.hardness + p.concentrateG.buffer, c.liters! * 1000);
  });
  for (const c of base.builtin) it(`built-in ${c.recipe} ${c.method}`, () => {
    const r = waterRecipes.find(w => w.id === c.recipe)!;
    const p = prepareWater({ base: { kind: 'distilled', gh: 0, kh: 0 }, target: { gh: r.gh, kh: r.kh }, method: c.method as 'direct', liters: c.liters });
    close(p, c.expected);
    // and the 1.14 functions give the same numbers
    if (p.status === 'invalid') throw Error('invalid');
    if (c.method === 'concentrate') { const o = concentrate(r.gh, r.kh, c.liters); close(o, { hardnessG: p.concentrateG!.hardness, bufferG: p.concentrateG!.buffer, distilledG: p.baseG + p.distilledG }); }
    else { const o = direct(r.gh, r.kh, c.liters); close(o, { mgso4G: p.saltG!.hardness, nahco3G: p.saltG!.buffer }); }
  });
  for (const [i, c] of base.grid.entries()) it(`grid ${i}: ${c.base.kind} ${c.base.gh}/${c.base.kh} → ${c.target.gh}/${c.target.kh} ${c.method}`, () => {
    const p = plan(c); close(p, c.expected); nonNegative(p);
    if (p.status !== 'invalid') close(p.result, c.target);
  });
});

describe('water-blend', () => {
  for (const c of blend.blend) it(c.name, () => close(blendWater(c.a, c.b, c.fractionA, c.liters), c.expected));
  for (const c of blend.solve) it(c.name, () => {
    close(blendFor(c.a, c.b, c.target, c.liters), c.expected);
    const p = { ...profileV.validation[0].profile, method: 'blend', base: { kind: 'custom', ...c.a }, target: c.target, liters: c.liters,
      blend: { with: { kind: 'custom', ...c.b } } } as WaterProfile;
    close(profileResult(p), { gh: c.expected.gh, kh: c.expected.kh });
    close(profileResult({ ...p, blend: { ...p.blend!, fractionBase: blendFor(c.a, c.b, c.target, c.liters).fractionA } }), { gh: c.expected.gh, kh: c.expected.kh });
  });
});

describe('water-units', () => {
  it('molar masses in water.json equal the vector constants', () => {
    for (const [k, v] of Object.entries(units.constants.molarMass)) expect((water.molarMass as Record<string, number>)[k], k).toBe(v);
  });
  for (const c of units.display) it(`display ${c.ppm}`, () => close({ dh: fromPpm(c.ppm, 'dh'), gpg: fromPpm(c.ppm, 'gpg'), mgLCaCO3: fromPpm(c.ppm, 'mgl') }, c.expected));
  for (const c of units.input) it(`input ${c.value} ${c.unit}`, () => close({ ppm: toPpm(c.value, c.unit) }, c.expected));
  for (const c of units.ions) it(`ions ${JSON.stringify(c.label)}`, () => close(ionsToPpm(c.label as any), c.expected));
  for (const c of units.addedIons) it(`added ions ${c.gh}/${c.kh} ${c.salts.hardness}+${c.salts.buffer}`, () => {
    const out = addedIons(c.gh, c.kh, c.salts as any);
    expect(Object.keys(out)).toEqual(Object.keys(c.expected).sort());
    close(out, c.expected);
  });
  it('a blank label field is a missing ion (0), not an invalid label', () => {
    expect(labelIons({ Ca: '40', Mg: ' ', HCO3: '', CO3: '' })).toEqual({ Ca: 40 });
    expect(labelIons({ Ca: '4,5', Mg: '2', HCO3: '61', CO3: '1' })).toEqual({ Ca: 4.5, Mg: 2, HCO3: 61, CO3: 1 });
    close(ionsToPpm(labelIons({ Ca: '40', Mg: '', HCO3: '', CO3: '' })), ionsToPpm({ Ca: 40, Mg: 0, HCO3: 0 }));
    expect(ionsToPpm(labelIons({ Ca: '40', Mg: '', HCO3: '', CO3: '' })).status).toBe('ok');
    expect(ionsToPpm(labelIons({ Ca: 'x', Mg: '', HCO3: '', CO3: '' })).status).toBe('invalid');
  });
  for (const c of units.measure) it(`measure ${c.grams} g on ${c.scale} g`, () => close(measure(c.grams, c.scale), c.expected));
  for (const c of units.concentrateSalt) it(`bottle ${c.salt} ${c.ppm} ppm ${c.liters} L`, () => close(concentrateSalt(c.salt as any, c.ppm, c.liters), c.expected.grams));
  for (const c of units.minConcentrateL) it(`min bottle ${c.salt} ${c.ppm} ppm on ${c.scale} g`, () => close(minConcentrateL(c.salt as any, c.ppm, c.scale), c.expected.liters));
  for (const c of units.advice) it(c.name, () => {
    const a = advice({ base: c.base as any, target: c.target, liters: c.liters, scale: c.scale });
    expect(a).toEqual(c.expected);
  });
  for (const c of units.machine) it(c.name, () =>
    close(machineCheck(c.water, addedIons(c.addedPpm.gh, c.addedPpm.kh, c.salts as any), c.spec), c.expected));
});

describe('water-profile', () => {
  for (const c of profileV.validation) it(`validation: ${c.name}`, () => {
    const r = waterProfileErrors(c.profile);
    if (c.valid) expect(r).toEqual({ layer: null, errors: [] });
    else if (c.layer === 'schema') expect(r.layer).toBe('schema');
    else expect(r).toEqual({ layer: 'semantic', errors: c.errors });
  });
  for (const c of profileV.lifecycle as any[]) it(`lifecycle: ${c.name}`, () => {
    if (c.op === 'edit') expect(editProfile(c.profile, c.patch, c.now)).toEqual(c.expected);
    if (c.op === 'duplicate') expect(duplicateProfile(c.profile, c.newId, c.now, c.lang)).toEqual(c.expected);
    if (c.op === 'archive') expect(archiveProfile(c.profile, c.archived, c.now)).toEqual(c.expected);
    if (c.op === 'fromBuiltin') {
      // The built-in's own numbers come from water.json (Holy Water became 62/23 in 1.15.0 after this vector was written).
      const r = waterRecipes.find(w => w.id === c.builtin)!;
      expect(profileFromBuiltin(c.builtin, c.newId, c.now, c.lang)).toEqual({ ...c.expected, target: { gh: r.gh, kh: r.kh } });
    }
  });
  it('edit returns the very same object when nothing changes', () => {
    const p = profileV.lifecycle[0].profile as WaterProfile;
    expect(editProfile(p, { notes: p.notes, target: { kh: 23, gh: 60 } }, 9)).toBe(p);
  });
  for (const c of profileV.merge) it(`merge: ${c.name}`, () => expect(mergeWaterProfiles(c.existing as WaterProfile[], c.imported)).toEqual(c.expected));
});

describe('water-brew', () => {
  for (const c of brew.snapshot as any[]) it(`snapshot: ${c.name}`, () => {
    const s = waterSnapshot(c.builtin ? waterRecipes.find(w => w.id === c.builtin)! : c.profile);
    close(s, c.expected);
    if (c.equivalentProfile) expect(waterEvidence(s, waterSnapshot(c.equivalentProfile))).toBe('equal');
    expect(Object.keys(s!).sort()).toEqual(Object.keys(c.expected).sort());
  });
  const entries = brew.entries as unknown as JournalEntry[];
  for (const c of brew.snapshotValidation) it(`read composition: ${c.name}`, () => {
    const e = { ...entries[0], id: 'journal-composition', waterSnapshot: c.snapshot };
    expect(validEntry(e)).toBe(c.valid);
    expect(validEntry(normalizeEntry(e))).toBe(c.valid);
    const r = mergeJournal([entries[0]], [e]);
    expect({ added: r.added, rejected: r.rejected }).toEqual({ added: c.valid ? 1 : 0, rejected: c.valid ? 0 : 1 });
    expect(r.entries).toContainEqual(entries[0]);
  });
  it('every vector entry is a valid journal entry', () => { for (const e of entries) expect(validEntry(e), e.id).toBe(true); });
  it('a malformed snapshot invalidates the entry', () => {
    expect(validEntry({ ...entries[0], waterSnapshot: { ...entries[0].waterSnapshot, version: 2 } })).toBe(false);
    expect(validEntry({ ...entries[0], waterSnapshot: null })).toBe(true);
  });
  it('unknown fields inside a water snapshot are dropped on read, at every level', () => {
    const e = entries.find(x => x.waterSnapshot?.blend) ?? entries[0];
    const ws = e.waterSnapshot!;
    const extra = { ...ws, future: 1, base: { ...ws.base, future: 1 }, target: { ...ws.target, future: 1 }, result: { ...ws.result, future: 1 },
      ...(ws.blend ? { blend: { ...ws.blend, future: 1, with: { ...ws.blend.with, future: 1 } } } : {}) };
    expect(validEntry({ ...e, waterSnapshot: extra })).toBe(false);
    expect(normalizeWaterSnapshot(extra)).toEqual(ws);
    const imported = { ...e, waterSnapshot: extra };
    expect(validEntry(normalizeEntry(imported))).toBe(true);
    expect(mergeJournal([], [imported])).toMatchObject({ added: 1, rejected: 0 });
    expect(mergeJournal([], [imported]).entries[0].waterSnapshot).toEqual(ws);
  });
  for (const c of brew.diff as any[]) it(`diff: ${c.name}`, () => {
    close(waterDiff(c.a, c.b), c.expected);
    const e = (s: unknown) => ({ ...entries[4], waterSnapshot: s }) as JournalEntry;
    close(diffEntries(e(c.a), e(c.b)), c.expected);
  });
  for (const c of brew.repeat as any[]) it(`repeat: ${c.name}`, () => expect(repeatWater(c.water, c.profiles)).toEqual(c.expected));
  for (const c of brew.otherWater) it(`other water: ${c.name}`, () =>
    expect(sameBeanOtherWater(entries, entries.find(e => e.id === c.entry)!).map(e => e.id)).toEqual(c.expected));
});

describe('water profiles in IndexedDB and the export file', () => {
  const p = profileV.validation[0].profile as WaterProfile;
  it('save, stale save refused, archive keeps the revision, import merges, export round trip', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = (await openDb(() => {}))!;
    try {
      expect(await saveWater(db, p, null)).toBe(true);
      expect(await saveWater(db, p, null)).toBe(false); // the id exists: a second "new" save is stale
      const edited = editProfile(p, { target: { gh: 65, kh: 25 } }, 2000);
      expect(await saveWater(db, edited, p)).toBe(true);
      expect(await saveWater(db, editProfile(p, { name: 'Other' }, 3000), p)).toBe(false); // another tab saved first
      const archived = archiveProfile(edited, true, 4000);
      expect(await saveWater(db, archived, edited)).toBe(true);
      expect(await listWater(db)).toEqual([archived]);
      expect(await saveWater(db, { ...p, id: 'water-bad', liters: 0.01 }, null)).toBe(false);
      const r = await importRecipeFile(db, [], [], [], null, [p, { ...p, id: 'water-new' }, { ...p, id: 'x' }]);
      expect([r.waterAdded, r.waterReplaced, r.waterRejected]).toEqual([1, 0, 1]);
      const file = readRecipeFile(exportRecipes([], [], [], null, await listWater(db)));
      expect(file.water).toHaveLength(2);
      expect(JSON.parse(exportRecipes([], [])).water).toBeUndefined();
    } finally { db.close(); vi.unstubAllGlobals(); }
  });
});

for (const liters of [0.5, 1, 3]) it(`saves and reloads a captured direct-water brew at ${liters} L`, async () => {
  const c = brew.snapshot.find(c => c.name === 'R2-01 direct-water dilute-solution capture')!;
  const p = { ...c.profile, liters } as WaterProfile;
  expect(waterProfileErrors(p).layer).toBeNull();
  const water = waterSnapshot(p)!;
  close(water, c.expected);
  vi.stubGlobal('indexedDB', new IDBFactory());
  const db = (await openDb(() => {}))!;
  try {
    const e = { ...brew.entries[0], waterSnapshot: water } as JournalEntry;
    expect(await saveJournal(db, e, {})).toBe(true);
    expect((await listJournal(db)).map(e => e.waterSnapshot)).toEqual([water]);
  } finally { db.close(); vi.unstubAllGlobals(); }
});
