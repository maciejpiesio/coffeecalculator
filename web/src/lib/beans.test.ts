import { afterEach, describe, expect, it, vi } from 'vitest';
import { IDBFactory, IDBObjectStore } from 'fake-indexeddb';
import vectors from '../../../shared/test-vectors/journal-compare.json';
import { bestFor, journalSnapshot, normalizeEntry, mergeJournal, validEntry, type JournalEntry } from './journal';
import { mergeBeans, normalizeBean, validBean, type Bean } from './beans';
import { DB, openDb, listBeans, saveBean, deleteBean, importRecipeFile, listJournal, saveJournal, listRecipes, tx } from './db';
import { recipes } from './data';
import { exportRecipes, FileError, readRecipeFile } from './recipes';

const bean: Bean = { id: 'bean-test', name: 'Kenya', roaster: 'Roaster', roast: 'light', roastedOn: '2026-12-01', origin: 'Kenya', process: 'washed', finished: false };
const connections: IDBDatabase[] = [];
afterEach(() => { connections.splice(0).forEach(db => db.close()); vi.unstubAllGlobals(); });
async function open() {
  const db = await openDb(() => {});
  expect(db).not.toBeNull(); connections.push(db!); return db!;
}
const entry = { ...journalSnapshot(recipes[0], 16.123456, 220, 'manual', 123, 'journal-bean'), beanId: bean.id, bean: bean.name, taste: ['sour', 'weak'] as const };

it.each(vectors.best)('bestFor: $name', v => {
  const entries = v.entries as JournalEntry[], before = structuredClone(entries);
  expect(bestFor(entries, v.recipeId, v.beanId)?.id ?? null).toBe(v.expected);
  expect(entries).toEqual(before);
});
it('does not use a rating from another recipe', () => {
  expect(bestFor([{ ...entry, taste: [], rating: 5 }], 'other', bean.id)).toBeNull();
});
it('validates beans and normalizes imported fields', () => {
  expect(validBean(bean)).toBe(true);
  for (const patch of [{ name: '' }, { id: '' }, { roast: 'burnt' }, { roastedOn: 'yesterday' }, { finished: 1 }, { roaster: false }, { origin: [] }, { process: {} }]) expect(validBean({ ...bean, ...patch })).toBe(false);
  expect(validBean(normalizeBean({ ...bean, unknown: true }))).toBe(true);
  expect(mergeBeans([bean], [{ ...bean, name: 'Changed' }, {}, { id: 'bean-new', name: 'New' }])).toEqual({ beans: [bean, { id: 'bean-new', name: 'New' }], added: 1, rejected: 1 });
});
it('validates beanId and unique known taste tags and keeps them on import', () => {
  expect(validEntry(entry)).toBe(true);
  for (const patch of [{ beanId: 1 }, { beanId: '' }, { taste: 'sour' }, { taste: ['sour', 'sour'] }, { taste: ['unknown'] }]) expect(validEntry({ ...entry, ...patch })).toBe(false);
  expect(mergeJournal([], [entry]).entries).toEqual([normalizeEntry(entry)]);
});

describe('bean storage and files', () => {
  it('upgrades v2 without changing journal entries', async () => {
    const factory = new IDBFactory(); vi.stubGlobal('indexedDB', factory);
    const old = await new Promise<IDBDatabase>(ok => {
      const r = factory.open(DB, 2);
      r.onupgradeneeded = () => { r.result.createObjectStore('recipes', { keyPath: 'id' }); r.result.createObjectStore('journal', { keyPath: 'id' }); r.result.createObjectStore('kv'); };
      r.onsuccess = () => ok(r.result);
    });
    await saveJournal(old, { ...entry, taste: ['sour', 'weak'] }, { bean: entry.bean });
    old.close();
    const db = await open();
    expect(await listJournal(db)).toEqual([entry]);
    expect(await listBeans(db)).toEqual([]);
    expect(await saveBean(db, bean)).toBe(true);
  });
  it('revises edits, drops damaged records and never revives tombstones across tabs', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const a = await open(), b = await open();
    await saveBean(a, bean);
    await saveBean(b, { ...bean, finished: true });
    expect(await listBeans(a)).toEqual([{ ...bean, finished: true }]);
    await tx(a, ['beans'], 'readwrite', async t => {
      const store = t.objectStore('beans');
      store.put({ id: 'damaged', rev: 1, deleted: false, bean: { id: 'damaged' } });
      const request = store.get(bean.id);
      request.onsuccess = () => expect(request.result.rev).toBe(2);
    });
    expect(await listBeans(a)).toHaveLength(1);
    await deleteBean(a, bean.id);
    expect(await saveBean(b, bean)).toBe(false);
    expect((await importRecipeFile(b, [], [], [bean])).beansAdded).toBe(0);
    expect(await listBeans(a)).toEqual([]);
    expect(await saveBean(a, { ...bean, name: '' })).toBe(false);
  });
  it('round trips beans and revision 4 journal fields, keeping existing ids on import', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open();
    const e = { ...entry, taste: ['sour', 'weak'] as ('sour' | 'weak')[] };
    await saveJournal(db, e, { bean: e.bean });
    await saveBean(db, bean);
    const file = readRecipeFile(exportRecipes([], await listJournal(db), await listBeans(db)));
    const result = await importRecipeFile(db, [], file.journal!, [{ ...bean, name: 'Changed' }, { id: 'new', name: 'New' }, {}]);
    expect(result).toEqual({ added: 0, rejected: 0, beansAdded: 1, beansRejected: 1 });
    expect((await listBeans(db)).find(b => b.id === bean.id)).toEqual(bean);
    vi.stubGlobal('indexedDB', new IDBFactory());
    const destination = await open();
    await importRecipeFile(destination, [], file.journal!, file.beans!);
    expect(await listBeans(destination)).toEqual([bean]);
    expect(await listJournal(destination)).toEqual([normalizeEntry(e)]);
    await deleteBean(destination, bean.id);
    expect(await listJournal(destination)).toEqual([normalizeEntry(e)]);
    await saveJournal(destination, e, { beanId: null, bean: 'Free text', taste: [] });
    expect((await listJournal(destination))[0]).toMatchObject({ beanId: null, bean: 'Free text', taste: [] });
    expect(() => readRecipeFile('{"version":1,"recipes":[],"beans":{}}')).toThrow(FileError);
    expect(readRecipeFile('{"version":1,"recipes":[]}').beans).toBeUndefined();
  });
  it('rolls back recipes and journal if a bean write fails', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open(), put = IDBObjectStore.prototype.put;
    const spy = vi.spyOn(IDBObjectStore.prototype, 'put').mockImplementation(function(this: IDBObjectStore, ...args: Parameters<IDBObjectStore['put']>) {
      if (this.name === 'beans') throw new DOMException('Quota exceeded', 'QuotaExceededError');
      return put.apply(this, args);
    });
    try { await expect(importRecipeFile(db, [recipes[0]], [{ ...entry, taste: ['sour'] }], [bean])).rejects.toThrow('Quota exceeded'); }
    finally { spy.mockRestore(); }
    expect(await listRecipes(db)).toEqual([]);
    expect(await listJournal(db)).toEqual([]);
    expect(await listBeans(db)).toEqual([]);
  });
});
