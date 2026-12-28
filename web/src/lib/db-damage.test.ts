import { expect, it, vi } from 'vitest';
import { IDBFactory } from 'fake-indexeddb';
import vector from '../../../shared/test-vectors/import-tolerance.json';
import { listBeans, listGrinders, listJournal, listRecipes, listWater, openDb, tx } from './db';

const extra = (v: any): any => Array.isArray(v) ? v.map(extra) : v && typeof v === 'object'
  ? { ...Object.fromEntries(Object.entries(v).map(([k, x]) => [k, extra(x)])), futureField: 'ignored' } : v;

it('normalizes recognized stored content, counts invalid values and wrappers, and retains original records', async () => {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const db = (await openDb(() => {}))!;
  try {
    const readers = { recipes: listRecipes, journal: listJournal, beans: listBeans, water: listWater, grinders: listGrinders };
    const fields = { recipes: 'recipe', journal: 'entry', beans: 'bean', water: 'profile', grinders: 'instance' };
    for (const section of Object.keys(readers) as (keyof typeof readers)[]) {
      const field = fields[section], value = vector.file[section][0];
      const live = (id: string, payload: any) => ({ id, rev: 1, ...(section === 'water' ? {} : { deleted: false }), [field]: payload });
      const records = [live(value.id!, extra(value)), live('bad-value', {}), live('mismatched-id', value),
        { ...live('bad-revision', { ...value, id: 'bad-revision' }), rev: '1' },
        { id: 'missing-payload', rev: 1, deleted: false }];
      if (section !== 'water') records.push({ id: 'deleted', rev: 2, deleted: true, [field]: null } as any);
      await tx(db, [section], 'readwrite', async t => {
        records.forEach(r => t.objectStore(section).put(r));
      });
      const invalid = vi.fn();
      const result = await readers[section](db, invalid);
      expect(result, section).toHaveLength(1);
      expect(result[0], section).toEqual(value);
      expect(invalid, section).toHaveBeenLastCalledWith(4);
      const raw = await tx(db, [section], 'readonly', t => new Promise<any[]>((resolve, reject) => {
        const req = t.objectStore(section).getAll(); req.onsuccess = () => resolve(req.result); req.onerror = () => reject(req.error);
      }));
      expect(raw).toHaveLength(records.length);
      expect(raw.find(r => r.id === value.id)[field].futureField).toBe('ignored');
      await tx(db, [section], 'readwrite', async t => { t.objectStore(section).clear(); });
      expect(await readers[section](db, invalid)).toEqual([]);
      expect(invalid).toHaveBeenLastCalledWith(0);
    }
  } finally { db.close(); vi.unstubAllGlobals(); }
});

it('publishes per-store invalid counts and activates the existing damage banner', async () => {
  vi.resetModules();
  vi.stubGlobal('indexedDB', new IDBFactory());
  vi.stubGlobal('localStorage', { getItem: () => null, setItem: vi.fn(), removeItem: vi.fn() });
  vi.stubGlobal('navigator', { language: 'en' });
  vi.stubGlobal('window', new EventTarget());
  vi.stubGlobal('document', Object.assign(new EventTarget(), { visibilityState: 'hidden' }));
  vi.stubGlobal('BroadcastChannel', class extends EventTarget { postMessage = vi.fn(); close() {} });
  const db = (await openDb(() => {}))!;
  let runtime: typeof import('./swiss.svelte.ts') | undefined;
  try {
    const stores = ['recipes', 'journal', 'beans', 'water', 'grinders'];
    await tx(db, stores, 'readwrite', async t => {
      stores.forEach(s => t.objectStore(s).put({ id: 'broken', rev: 1, deleted: false }));
    });
    runtime = await import('./swiss.svelte.ts');
    await runtime.initStorage();
    const { storageStatus } = await import('./settings.svelte.ts');
    expect(storageStatus.invalid).toEqual({ recipes: 1, journal: 1, beans: 1, water: 1, grinders: 1 });
    expect(storageStatus.failed).toBe(true);
    expect(runtime.journal.list).toEqual([]);
  } finally { runtime?.closeTab(); db.close(); vi.unstubAllGlobals(); vi.resetModules(); }
});
