import { afterEach, describe, expect, it, vi } from 'vitest';
import { IDBFactory, IDBObjectStore } from 'fake-indexeddb';
import vectors from '../../../shared/test-vectors/journal-compare.json';
import profile from '../../../shared/test-vectors/bean-profile.json';
import inventory from '../../../shared/test-vectors/bean-inventory.json';
import stats from '../../../shared/test-vectors/bean-stats.json';
import exported from '../../../shared/test-vectors/bean-export.json';
import { bestFor, journalSnapshot, normalizeEntry, mergeJournal, validEntry, type JournalEntry } from './journal';
import { base64Length, beanLedger, beanLedgers, beanStats, mergeBeans, normalizeBean, remainingAfter, validBean, type Bean, type FileImages } from './beans';
import { DB, openDb, listBeans, saveBean, deleteBean, importRecipeFile, listJournal, saveJournal, listRecipes, tx, addBeanEvents, getImage } from './db';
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

it.each(vectors.best.filter(c => !('pending' in c && c.pending === true)))('bestFor: $name', v => {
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
  expect(mergeBeans([bean], [{ ...bean, name: 'Changed' }, {}, { id: 'bean-new', name: 'New' }])).toMatchObject({ beans: [bean, { id: 'bean-new', name: 'New' }], added: 1, rejected: 1 });
});
describe('bean vectors', () => {
  it.each(profile.valid)('profile: $name', v => {
    const n = normalizeBean(v.bean);
    expect(validBean(n)).toBe(v.valid);
    if (v.valid) expect(n).toEqual(v.normalized);
  });
  it.each(inventory.ledger)('ledger: $name', v => {
    const before = structuredClone(v);
    expect(beanLedger(v.bean as Bean, v.entries as JournalEntry[])).toEqual(v.expected);
    expect(beanLedgers(v.entries as JournalEntry[], [v.bean as Bean]).get(v.bean.id)).toEqual(v.expected);
    expect(v).toEqual(before);
  });
  it.each(inventory.remainingAfter)('remainingAfter: $name', v => {
    expect(remainingAfter(v.bean as Bean, v.entries as JournalEntry[], v.draft as JournalEntry)).toEqual(v.expected);
  });
  it.each(stats.stats)('stats: $name', v => {
    const got = beanStats(v.bean as Bean, v.entries as JournalEntry[], v.today) as Record<string, unknown>;
    for (const [k, want] of Object.entries(v.expected)) {
      if (typeof want === 'number') expect(Math.abs((got[k] as number) - want), k).toBeLessThan(1e-9);
      else expect(got[k], k).toEqual(want);
    }
    expect(Object.keys(got).sort()).toEqual(Object.keys(v.expected).sort());
  });
  it.each(exported.merge)('merge: $name', v => {
    expect(mergeBeans(v.existing as Bean[], v.imported, v.images as FileImages, v.localImages)).toEqual(v.expected);
  });
  it.each(exported.sizes)('base64 size of $bytes bytes', v => expect(base64Length(v.bytes)).toBe(v.base64));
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
    expect(result).toEqual({ added: 0, rejected: 0, beansAdded: 1, beansRejected: 1, eventsAdded: 0, imagesMissing: 0 });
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
  it('upgrades v3 to v4 with an images store, keeping beans', async () => {
    const factory = new IDBFactory(); vi.stubGlobal('indexedDB', factory);
    const old = await new Promise<IDBDatabase>(ok => {
      const r = factory.open(DB, 3);
      r.onupgradeneeded = () => { for (const s of ['recipes', 'journal', 'beans']) r.result.createObjectStore(s, { keyPath: 'id' }); r.result.createObjectStore('kv'); };
      r.onsuccess = () => ok(r.result);
    });
    await new Promise(ok => { const t = old.transaction('beans', 'readwrite'); t.objectStore('beans').put({ id: bean.id, rev: 1, deleted: false, bean }); t.oncomplete = ok; });
    old.close();
    const db = await open();
    expect(db.objectStoreNames.contains('images')).toBe(true);
    expect(await listBeans(db)).toEqual([bean]);
  });
  it('keeps ledger events another tab stored and appends events to the stored bean', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const a = await open(), b = await open();
    const tracked: Bean = { id: 'bean-s', name: 'S', stock: { since: 1, grams: 250, events: [] } };
    await saveBean(a, tracked);
    expect(await addBeanEvents(b, tracked.id, [{ id: 'ev-1', at: 2, kind: 'waste', grams: 2 }])).toBe(true);
    await saveBean(a, { ...tracked, name: 'Renamed' }); // a stale form without ev-1
    await saveBean(a, { id: tracked.id, name: 'No stock in form' });
    expect(await listBeans(a)).toEqual([{ id: tracked.id, name: 'No stock in form', stock: { since: 1, grams: 250, events: [{ id: 'ev-1', at: 2, kind: 'waste', grams: 2 }] } }]);
    expect(await addBeanEvents(a, tracked.id, [{ id: 'ev-1', at: 3, kind: 'waste', grams: 1 }])).toBe(false); // duplicate id refused
    expect(await addBeanEvents(a, 'missing', [{ id: 'ev-9', at: 3, kind: 'waste', grams: 1 }])).toBe(false);
    await saveBean(a, { id: 'bean-u', name: 'U' });
    expect(await addBeanEvents(a, 'bean-u', [{ id: 'ev-9', at: 3, kind: 'waste', grams: 1 }])).toBe(false); // not tracked
  });
  it('imports included images once, drops missing ones, never revives deleted beans, removes images with the bean', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open();
    const pictured: Bean = { id: 'bean-i', name: 'I', image: { id: 'img-1', type: 'image/png', bytes: 3 }, stock: { since: 1, grams: 250, events: [{ id: 'ev-1', at: 2, kind: 'waste', grams: 2 }] } };
    const images = { included: true, items: [{ id: 'img-1', type: 'image/png', bytes: 3, data: 'AAEC' }] };
    const file = readRecipeFile(exportRecipes([], [], [pictured, { id: 'bean-j', name: 'J', image: { id: 'img-2', type: 'image/png', bytes: 3 } }], images));
    expect(await importRecipeFile(db, [], [], file.beans!, file.images)).toMatchObject({ beansAdded: 2, beansRejected: 0, imagesMissing: 1, eventsAdded: 0 });
    expect([...new Uint8Array(await (await getImage(db, 'img-1'))!.arrayBuffer())]).toEqual([0, 1, 2]);
    expect((await listBeans(db)).find(b => b.id === 'bean-j')).toEqual({ id: 'bean-j', name: 'J' });
    expect(await importRecipeFile(db, [], [], file.beans!, file.images)).toMatchObject({ beansAdded: 0, eventsAdded: 0, imagesMissing: 0 });
    const more = { ...pictured, stock: { ...pictured.stock!, events: [...pictured.stock!.events, { id: 'ev-2', at: 3, kind: 'adjust' as const, grams: 5 }] } };
    expect(await importRecipeFile(db, [], [], [more], null)).toMatchObject({ beansAdded: 0, eventsAdded: 1 });
    await deleteBean(db, pictured.id);
    expect(await getImage(db, 'img-1')).toBeNull();
    expect(await importRecipeFile(db, [], [], [pictured], images)).toMatchObject({ beansAdded: 0 });
    expect((await listBeans(db)).map(b => b.id)).toEqual(['bean-j']);
  });
  it('a profile-only save from a stale tab keeps the stored picture', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open();
    const img = (id: string) => ({ id, type: 'image/jpeg' as const, bytes: 1 });
    const bean: Bean = { id: 'bean-s', name: 'S', image: img('img-a') };
    expect(await saveBean(db, bean, new Blob([new Uint8Array([1])]))).toBe(true);
    // Tab 1 replaces the picture; tab 2 still holds img-a and saves only a new name.
    expect(await saveBean(db, { ...bean, image: img('img-b') }, new Blob([new Uint8Array([2])]))).toBe(true);
    expect(await saveBean(db, { ...bean, name: 'S2' })).toBe(true);
    const [stored] = await listBeans(db);
    expect(stored.name).toBe('S2');
    expect(stored.image?.id).toBe('img-b');
    expect(await getImage(db, 'img-b')).not.toBeNull();
  });
  it('replaces a picture together with the bean; a refused save keeps the old picture', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory());
    const db = await open();
    const bytes = async (id: string) => { const b = await getImage(db, id); return b && [...new Uint8Array(await b.arrayBuffer())]; };
    const img = (id: string) => ({ id, type: 'image/jpeg' as const, bytes: 1 });
    const tracked: Bean = { id: 'bean-p', name: 'P', image: img('img-3'), stock: { since: 1, grams: 250, events: [] } };
    expect(await saveBean(db, tracked, new Blob([new Uint8Array([1])]))).toBe(true);
    // A stale Track form (another `since`) with a new picture: refused, the stored bean and its picture stay.
    expect(await saveBean(db, { ...tracked, image: img('img-4'), stock: { since: 2, grams: 250, events: [] } }, new Blob([new Uint8Array([2])]))).toBe(false);
    expect(await bytes('img-3')).toEqual([1]);
    expect(await getImage(db, 'img-4')).toBeNull();
    expect((await listBeans(db))[0].image?.id).toBe('img-3');
    // A write that fails inside the transaction rolls the picture back too.
    const put = IDBObjectStore.prototype.put;
    vi.spyOn(IDBObjectStore.prototype, 'put').mockImplementation(function (this: IDBObjectStore, ...a: Parameters<typeof put>) {
      if (this.name === 'images') throw new Error('quota');
      return put.apply(this, a);
    });
    await expect(saveBean(db, { ...tracked, image: img('img-4') }, new Blob([new Uint8Array([2])]))).rejects.toThrow();
    vi.restoreAllMocks();
    expect(await bytes('img-3')).toEqual([1]);
    expect((await listBeans(db))[0].image?.id).toBe('img-3');
    expect(await saveBean(db, { ...tracked, image: img('img-4') }, new Blob([new Uint8Array([2])]))).toBe(true);
    expect(await getImage(db, 'img-3')).toBeNull();
    expect(await bytes('img-4')).toEqual([2]);
    const { image: _, ...plain } = tracked;
    expect(await saveBean(db, plain, 'remove')).toBe(true);
    expect(await getImage(db, 'img-4')).toBeNull();
  });
});

it('batch ledgers preserve global first-id wins and refresh after edits', () => {
  const a: Bean = { id: 'a', name: 'A', stock: { since: 0, grams: 100, events: [] } };
  const b: Bean = { ...a, id: 'b' }, untracked: Bean = { id: 'c', name: 'C' };
  const e = inventory.ledger[0].entries[0] as JournalEntry;
  const entries = [{ ...e, id: 'same', beanId: 'a', dose: 10 }, { ...e, id: 'same', beanId: 'b', dose: 50 }, { ...e, id: 'b-only', beanId: 'b', dose: 20 }];
  const beans = [a, b, untracked];
  const batch = beanLedgers(entries, beans);
  for (const bean of beans) expect(batch.get(bean.id)).toEqual(beanLedger(bean, entries));
  expect(batch.get('b')!.remaining).toBe(80);
  entries[0].dose = 30;
  expect(beanLedgers(entries, beans).get('a')!.remaining).toBe(70);
});
