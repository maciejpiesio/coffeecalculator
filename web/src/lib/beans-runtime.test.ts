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
it('every stock action and the form bag correction save through the runtime and show in the ledger', async () => {
  const { stockAction, bagCorrection, activeEvents, currentBag } = await import('./beans');
  const rt = await boot();
  const bean = { id: 'bean-actions', name: 'Kenya' };
  expect(await rt.saveBeanEntry(bean)).toBe(true);
  const cur = () => rt.beans.list.find(b => b.id === bean.id)!;
  let at = 1000;
  const act = async (mode: 'track' | 'waste' | 'bag' | 'set', v: Parameters<typeof stockAction>[3]) => {
    const a = stockAction(mode, cur(), rt.journal.list, v, at += 1000)!;
    return rt.addBeanEventEntry(bean.id, a.events, a.patch);
  };
  expect(await act('track', { grams: 250 })).toBe(true);
  expect(beanLedger(cur(), rt.journal.list).remaining).toBe(250);
  expect(await act('waste', { grams: 12.5, note: null })).toBe(true);
  expect(beanLedger(cur(), rt.journal.list).remaining).toBe(237.5);
  expect(await act('waste', { grams: 2, note: 'spilled' })).toBe(true);
  expect(await act('bag', { grams: 1000, roastedOn: '2026-12-01', purchasedOn: null, openedOn: null, price: 89, currency: 'PLN' })).toBe(true);
  expect(beanLedger(cur(), rt.journal.list).remaining).toBe(1235.5);
  expect(await act('set', { grams: 200 })).toBe(true);
  expect(beanLedger(cur(), rt.journal.list).remaining).toBe(200);
  expect(stockAction('set', cur(), rt.journal.list, { grams: 200 }, Date.now())).toBeNull();
  expect(activeEvents(cur()).map(e => e.kind)).toEqual(['waste', 'waste', 'bag', 'adjust']);
  // BeanForm: a changed bag is saved as an undo plus a new bag event, after the profile save.
  const bag = activeEvents(cur()).find(e => e.kind === 'bag')!;
  const fix = bagCorrection(bag as any, { grams: 900, roastedOn: '2026-12-01', purchasedOn: null, openedOn: '2026-12-20', price: 89, currency: 'PLN' }, at += 1000);
  expect(fix.map(e => e.kind)).toEqual(['undo', 'bag']);
  expect(await rt.saveBeanEntry({ ...cur(), roaster: 'Roaster' })).toBe(true);
  expect(await rt.addBeanEventEntry(bean.id, fix)).toBe(true);
  expect(currentBag(cur())).toMatchObject({ grams: 900, openedOn: '2026-12-20', price: 89, currency: 'PLN' });
  expect(beanLedger(cur(), rt.journal.list).remaining).toBe(100);
  expect(bagCorrection(fix[1] as any, { grams: 900, roastedOn: '2026-12-01', purchasedOn: null, openedOn: '2026-12-20', price: 89, currency: 'PLN' }, Date.now())).toEqual([]);
});
it('a stale Track from a second tab leaves the first tab stock and events intact', async () => {
  const { stockAction } = await import('./beans');
  const rt = await boot();
  const bean = { id: 'bean-stale', name: 'Kenya' };
  expect(await rt.saveBeanEntry(bean)).toBe(true);
  const stale = rt.beans.list[0]; // the second tab opened Track while the bean was untracked
  remote = await openDb(() => {});
  const first = stockAction('track', stale, [], { grams: 250 }, 1000)!;
  const { addBeanEvents, listBeans } = await import('./db');
  expect(await addBeanEvents(remote!, bean.id, first.events, first.patch)).toBe(true);
  const waste = stockAction('waste', (await listBeans(remote!))[0], [], { grams: 10 }, 2000)!;
  expect(await addBeanEvents(remote!, bean.id, waste.events)).toBe(true);
  const before = (await listBeans(remote!))[0].stock;
  const second = stockAction('track', stale, rt.journal.list, { grams: 500 }, Date.now())!;
  expect(await rt.addBeanEventEntry(bean.id, second.events, second.patch)).toBe(false);
  // The BeanForm Track path (profile save with a fresh stock) is refused the same way.
  expect(await rt.saveBeanEntry({ ...stale, stock: { since: Date.now(), grams: 500, events: [] } })).toBe(false);
  expect((await listBeans(remote!))[0].stock).toEqual(before);
  expect(before).toMatchObject({ since: 1000, grams: 250, events: [{ kind: 'waste', grams: 10 }] });
});
