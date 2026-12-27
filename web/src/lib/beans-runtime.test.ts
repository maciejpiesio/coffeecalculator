import { afterEach, expect, it, vi } from 'vitest';
import { IDBFactory } from 'fake-indexeddb';
import { getSession, listJournal, openDb, saveBean } from './db';
import { recipes } from './data';
import { journalSnapshot } from './journal';
import { beanLedger } from './beans';

vi.mock('./sensory', () => ({ feedback: vi.fn() }));
let runtime: typeof import('./swiss.svelte.ts') | undefined;
let remote: IDBDatabase | null = null;
afterEach(() => { runtime?.closeTab(); remote?.close(); vi.unstubAllGlobals(); vi.resetModules(); });

async function boot() {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const memory = new Map<string, string>();
  vi.stubGlobal('localStorage', { getItem: (key: string) => memory.get(key) ?? null, setItem: (key: string, value: string) => memory.set(key, value), removeItem: (key: string) => memory.delete(key) });
  vi.stubGlobal('navigator', { language: 'en' });
  vi.stubGlobal('window', new EventTarget());
  vi.stubGlobal('document', Object.assign(new EventTarget(), { visibilityState: 'hidden' }));
  vi.stubGlobal('BroadcastChannel', class extends EventTarget { postMessage = vi.fn(); close() {} });
  runtime = await import('./swiss.svelte.ts');
  await runtime.initStorage();
  return runtime;
}
it('a saved brew deducts once, shows the notice, and Undo records a skip that keeps the brew', async () => {
  const rt = await boot();
  const bean = { id: 'bean-stock', name: 'Kenya', stock: { since: 0, grams: 30, events: [] } };
  expect(await rt.saveBeanEntry(bean)).toBe(true);
  const entry = { ...journalSnapshot(recipes[0], 16, 220, 'manual', Date.now(), 'journal-stock'), beanId: bean.id, bean: bean.name };
  const notes = { bean: bean.name, beanId: bean.id, grind: null, rating: null, note: null };
  expect(await rt.saveJournalEntry(entry, notes)).toBe(true);
  expect(rt.beanNotice.n).toMatchObject({ beanId: bean.id, entryId: entry.id, dose: entry.dose });
  rt.beanNotice.n = null;
  expect(await rt.saveJournalEntry(entry, { ...notes, rating: 5 })).toBe(true); // saved again: still one deduction, no second notice
  expect(rt.beanNotice.n).toBeNull();
  expect(beanLedger(rt.beans.list[0], rt.journal.list).counted).toEqual([entry.id]);
  rt.beanNotice.n = { beanId: bean.id, entryId: entry.id, dose: entry.dose, name: bean.name, remaining: 0 };
  expect(await rt.undoDeduction()).toBe(true);
  expect(beanLedger(rt.beans.list[0], rt.journal.list)).toMatchObject({ remaining: 30, skipped: [entry.id] });
  expect(rt.journal.list).toHaveLength(1);
});
it('refreshes beans on broadcasts, carries the bean snapshot through session finish, and restores after reload', async () => {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const memory = new Map<string, string>();
  vi.stubGlobal('localStorage', { getItem: (key: string) => memory.get(key) ?? null, setItem: (key: string, value: string) => memory.set(key, value), removeItem: (key: string) => memory.delete(key) });
  vi.stubGlobal('navigator', { language: 'en' });
  vi.stubGlobal('window', new EventTarget());
  vi.stubGlobal('document', Object.assign(new EventTarget(), { visibilityState: 'hidden' }));
  const channels: EventTarget[] = [];
  class Channel extends EventTarget {
    constructor() { super(); channels.push(this); }
    postMessage = vi.fn();
    close() {}
  }
  vi.stubGlobal('BroadcastChannel', Channel);
  runtime = await import('./swiss.svelte.ts');
  await runtime.initStorage();
  remote = await openDb(() => {});
  const bean = { id: 'bean-runtime', name: 'Kenya' };
  await saveBean(remote!, bean);
  channels[0].dispatchEvent(Object.assign(new Event('message'), { data: 'beans' }));
  await vi.waitFor(() => expect(runtime!.beans.list).toEqual([bean]));
  expect(await runtime.startBrew(recipes[0], { recipeId: recipes[0].id, mode: 'dose', value: recipes[0].dose, ratio: 16, kasuya: null }, { ratio: 16, cup: 220, grinder: 'c40', bean })).toBe(true);
  expect((await getSession(remote!)).s?.journal).toMatchObject({ beanId: bean.id, bean: bean.name, grinderId: 'c40' });
  await runtime.saveBeanEntry({ ...bean, name: 'Renamed' });
  await runtime.removeBeanEntry(bean.id);
  expect(runtime.brew.s?.journal?.bean).toBe('Kenya');
  runtime.finishBrew();
  await vi.waitFor(() => expect(runtime!.brew.s?.status).toBe('done'));
  const entry = runtime.brew.s!.journal!;
  expect(await runtime.saveJournalEntry(entry, { beanId: entry.beanId, bean: entry.bean, rating: 4, taste: ['balanced'] })).toBe(true);
  expect((await listJournal(remote!))[0]).toMatchObject({ beanId: bean.id, bean: 'Kenya', rating: 4, taste: ['balanced'] });
  runtime.closeTab();
  vi.resetModules();
  runtime = await import('./swiss.svelte.ts');
  await runtime.initStorage();
  expect(runtime.beans.list).toEqual([]);
  expect(runtime.journal.list[0]).toMatchObject({ beanId: bean.id, bean: 'Kenya', taste: ['balanced'] });
  expect(runtime.brew.s?.journal).toMatchObject({ beanId: bean.id, bean: 'Kenya' });
});
