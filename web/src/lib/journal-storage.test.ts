import { afterEach, describe, expect, it, vi } from 'vitest';
import { IDBFactory, IDBObjectStore } from 'fake-indexeddb';
import { tx, DB, DB_VERSION, addRecipe, deleteRecipe, deleteJournal, getSession, importRecipeFile, importJournal, journalRevision, listJournal, listRecipes, migrate, openDb, saveJournal } from './db';
import { grinders, recipes } from './data';
import { begin } from './session';
import { journalSnapshot, normalizeEntry } from './journal';
import { exportRecipes, FileError, importRecipes, readRecipeFile } from './recipes';
const connections: IDBDatabase[] = [];
afterEach(() => { connections.splice(0).forEach(db => db.close()); vi.unstubAllGlobals(); });
async function open() {
  const db = await openDb(() => {});
  expect(db).not.toBeNull(); connections.push(db!); return db!;
}
const entry = (id = 'journal-a') => journalSnapshot(recipes[0], 16.666666666666668, 220, 'session', 123, id);

describe('journal storage', () => {
  it('upgrades v1, keeping recipe, session and migration data', async () => {
    const factory = new IDBFactory(); vi.stubGlobal('indexedDB', factory);
    const old = await new Promise<IDBDatabase>((ok, fail) => {
      const r = factory.open(DB, 1);
      r.onupgradeneeded = () => { r.result.createObjectStore('recipes', { keyPath: 'id' }); r.result.createObjectStore('kv'); };
      r.onsuccess = () => ok(r.result); r.onerror = () => fail(r.error);
    });
    const legacy = { recipes: [recipes[0]], session: begin(recipes[0], 100, 'session-a') };
    await migrate(old, legacy, 100); old.close();
    const db = await open();
    expect(db.version).toBe(DB_VERSION);
    expect(await listRecipes(db)).toEqual(legacy.recipes);
    expect((await getSession(db)).s).toEqual(legacy.session);
    expect(await migrate(db, legacy, 200)).toBe(true);
    expect(await listJournal(db)).toEqual([]);
    expect(await saveJournal(db, entry(), { rating: 4 })).toBe(true);
  });
  it('serializes tabs, updates a session once, preserves snapshots and never revives a delete', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const a = await open(), b = await open(), e = entry();
    await Promise.all([saveJournal(a, e, { note: 'first' }), saveJournal(b, e, { note: 'second' })]);
    expect(await listJournal(a)).toEqual([{ ...e, note: 'second' }]);
    await saveJournal(b, { ...e, dose: 99, recipeName: { pl: 'Changed', en: 'Changed' } }, { rating: 5, grind: '23 clicks' });
    expect((await listJournal(a))[0]).toEqual({ ...e, rating: 5, grind: '23 clicks' });
    await deleteJournal(a, e.id);
    expect(await saveJournal(b, e, { note: 'stale' })).toBe(false);
    expect(await importJournal(b, [e])).toEqual({ added: 0, rejected: 0 });
    expect(await listJournal(a)).toEqual([]);
  });
  it('keeps a delete after closing the database and importing an old export', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open(), e = entry();
    await saveJournal(db, e, {});
    const old = exportRecipes([], await listJournal(db));
    await deleteJournal(db, e.id);
    db.close();
    const restarted = await open();
    const file = readRecipeFile(old);
    expect(await importRecipeFile(restarted, [], file.journal!)).toEqual({ added: 0, rejected: 0 });
    expect(await saveJournal(restarted, e, { note: 'stale' })).toBe(false);
    expect(await listJournal(restarted)).toEqual([]);
  });
  it('imports against stored ids, rejects invalid entries, and does not store malformed saves', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const a = await open(), b = await open(), e = entry();
    await saveJournal(a, e, { note: 'mine' });
    const imported = [e, entry('journal-b'), { ...entry('journal-bad'), rating: 6 }];
    const results = await Promise.all([importJournal(a, imported), importJournal(b, imported)]);
    expect(results.map(r => r.added).sort()).toEqual([0, 1]);
    expect(results.map(r => r.rejected)).toEqual([1, 1]);
    expect((await listJournal(b)).find(x => x.id === e.id)?.note).toBe('mine');
    expect(await saveJournal(a, entry('journal-invalid'), { rating: 0 })).toBe(false);
    expect((await listJournal(a)).length).toBe(2);
  });
  it('rolls back both sections when a journal write fails', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open();
    const put = IDBObjectStore.prototype.put;
    const spy = vi.spyOn(IDBObjectStore.prototype, 'put').mockImplementation(function (this: IDBObjectStore, ...args: Parameters<IDBObjectStore['put']>) {
      if (this.name === 'journal') throw new DOMException('Quota exceeded', 'QuotaExceededError');
      return put.apply(this, args);
    });
    try {
      await expect(importRecipeFile(db, [recipes[0]], [entry()])).rejects.toThrow('Quota exceeded');
    } finally { spy.mockRestore(); }
    expect(await listRecipes(db)).toEqual([]);
    expect(await listJournal(db)).toEqual([]);
  });
  it('commits both sections, counts invalid entries and preserves tombstones', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open();
    await deleteJournal(db, 'deleted');
    expect(await importRecipeFile(db, [recipes[0]], [entry(), entry('deleted'), {}])).toEqual({ added: 1, rejected: 1 });
    expect(await listRecipes(db)).toEqual([recipes[0]]);
    expect(await listJournal(db)).toEqual([normalizeEntry(entry())]);
    expect(await importRecipeFile(db, [recipes[0]], [entry()])).toEqual({ added: 0, rejected: 0 });
  });
  it('keeps recipe tombstones and copies conflicts under fresh ids', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open();
    const deleted = { ...recipes[0], id: 'mine-deleted' };
    await deleteRecipe(db, deleted.id);
    await addRecipe(db, recipes[0]);
    const conflict = { ...recipes[0], dose: recipes[0].dose + 1 };
    await importRecipeFile(db, [deleted, conflict], []);
    const stored = await listRecipes(db);
    expect(stored).toHaveLength(3);
    expect(stored).toContainEqual(recipes[0]);
    expect(stored.some(r => r.id === deleted.id)).toBe(false);
    expect(stored.filter(r => r.id !== recipes[0].id).every(r => r.id.startsWith('mine-'))).toBe(true);
    expect(stored.find(r => r.id !== recipes[0].id && r.dose === conflict.dose)).toBeDefined();
    expect(await addRecipe(db, deleted)).toBe('deleted');
  });
  it('asks a client that encounters a newer schema to reload', async () => {
    const factory = new IDBFactory(); vi.stubGlobal('indexedDB', factory);
    const newer = await new Promise<IDBDatabase>(ok => { const r = factory.open(DB, DB_VERSION + 1); r.onsuccess = () => ok(r.result); });
    newer.close();
    const reload = vi.fn();
    expect(await openDb(reload)).toBeNull(); expect(reload).toHaveBeenCalledOnce();
  });
});

describe('journal files', () => {
  it('preserves revision 3 fields through storage, export and import', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open();
    const e = { ...journalSnapshot(recipes[0], 16, 220, 'session', 123, 'revision-3', grinders[1]), actualSec: 192 };
    await saveJournal(db, e, {});
    const stored = await listJournal(db);
    expect(stored).toEqual([e]);
    const file = readRecipeFile(exportRecipes([], stored));
    expect(file.journal).toEqual([e]);
    vi.stubGlobal('indexedDB', new IDBFactory());
    const destination = await open();
    await importJournal(destination, file.journal!);
    expect(await listJournal(destination)).toEqual([e]);
  });
  it('exports sorted journal entries and imports files with or without a journal', () => {
    const entries = [entry(), { ...entry('journal-b'), brewedAt: 456 }];
    const raw = exportRecipes([recipes[0]], entries), file = readRecipeFile(raw);
    expect(file.journal?.map((e: any) => e.id)).toEqual(['journal-b', 'journal-a']);
    expect(importRecipes(raw, [])).toHaveLength(1);
    expect(readRecipeFile(JSON.stringify({ version: 1, recipes: [] })).journal).toBeUndefined();
  });
  it('refuses malformed or newer files before writes', () => {
    for (const file of [{ version: 2, recipes: [], journal: [] }, { version: 1, recipes: [], journal: {} }, { version: 1, recipes: [{}], journal: [entry()] }]) {
      expect(() => readRecipeFile(JSON.stringify(file))).toThrow(FileError);
      expect(() => importRecipes(JSON.stringify(file), [])).toThrow(FileError);
    }
  });
});

it('persists taste toggles and rejects unknown or duplicate tags', async () => {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const db = await open(), e = entry();
  expect(await saveJournal(db, e, { taste: ['sour', 'weak'] })).toBe(true);
  expect((await listJournal(db))[0].taste).toEqual(['sour', 'weak']);
  expect(await saveJournal(db, e, { taste: ['sour', 'sour'] })).toBe(false);
  expect(await saveJournal(db, e, { taste: ['invalid'] as never })).toBe(false);
  expect(await saveJournal(db, e, { taste: [] })).toBe(true);
  expect((await listJournal(db))[0].taste).toEqual([]);
});

it('journal data and its revision roll back together and report only committed changes', async () => {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const db = await open(), changed = vi.fn(), put = IDBObjectStore.prototype.put;
  const spy = vi.spyOn(IDBObjectStore.prototype, 'put').mockImplementation(function (this: IDBObjectStore, ...args: Parameters<IDBObjectStore['put']>) {
    if (this.name === 'kv' && args[1] === 'journalRevision') throw new DOMException('Quota exceeded', 'QuotaExceededError');
    return put.apply(this, args);
  });
  try { await expect(saveJournal(db, entry(), {}, changed)).rejects.toThrow('Quota exceeded'); }
  finally { spy.mockRestore(); }
  expect(changed).not.toHaveBeenCalled();
  expect(await listJournal(db)).toEqual([]);
  expect(await journalRevision(db)).toBe(0);
  await saveJournal(db, entry(), {}, changed);
  expect(changed).toHaveBeenCalledWith({ rev: 1, id: entry().id, entry: expect.objectContaining({ id: entry().id }) });
});


it('rejects unsupported timestamps on import and read without deleting stored records', async () => {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const db = await open(), good = entry(), bad = { ...good, id: 'journal-future', brewedAt: 253402300800000 };
  const merged = await importJournal(db, [good, bad]);
  expect(merged).toMatchObject({ added: 1, rejected: 1 });
  await tx(db, ['journal'], 'readwrite', async t => { t.objectStore('journal').put({ id: bad.id, rev: 1, deleted: false, entry: bad }); });
  const invalid = vi.fn();
  expect(await listJournal(db, invalid)).toEqual([normalizeEntry(good)]);
  expect(invalid).toHaveBeenLastCalledWith(1);
  expect(await tx(db, ['journal'], 'readonly', t => new Promise(resolve => {
    const request = t.objectStore('journal').count(); request.onsuccess = () => resolve(request.result);
  }))).toBe(2);
});
