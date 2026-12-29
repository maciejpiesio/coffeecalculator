import { afterEach, expect, it, vi } from 'vitest';
import { IDBFactory, IDBObjectStore } from 'fake-indexeddb';
import { recipes } from './data';
import { journalSnapshot } from './journal';
import { recommend } from './insight';
import { importJournal, journalRevision, openDb } from './db';

vi.mock('./sensory', () => ({ feedback: vi.fn() }));
const tabs: typeof import('./swiss.svelte.ts')[] = [];
let remote: IDBDatabase | null = null;
let broadcast = true;
afterEach(() => {
  tabs.splice(0).forEach(tab => tab.closeTab());
  remote?.close(); remote = null;
  vi.restoreAllMocks(); vi.unstubAllGlobals(); vi.resetModules();
});
async function boot() {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const memory = new Map<string, string>();
  vi.stubGlobal('localStorage', { getItem: (key: string) => memory.get(key) ?? null, setItem: (key: string, value: string) => memory.set(key, value), removeItem: (key: string) => memory.delete(key) });
  vi.stubGlobal('navigator', { language: 'en' });
  vi.stubGlobal('window', new EventTarget());
  vi.stubGlobal('document', Object.assign(new EventTarget(), { visibilityState: 'hidden' }));
  const channels: Channel[] = [];
  class Channel extends EventTarget {
    constructor() { super(); channels.push(this); }
    postMessage(data: string) {
      if (broadcast) for (const channel of channels) if (channel !== this) channel.dispatchEvent(Object.assign(new Event('message'), { data }));
    }
    close() { channels.splice(channels.indexOf(this), 1); }
  }
  broadcast = true;
  vi.stubGlobal('BroadcastChannel', Channel);
  vi.resetModules();
  const a = await import('./swiss.svelte.ts'); tabs.push(a); await a.initStorage();
  vi.resetModules();
  const b = await import('./swiss.svelte.ts'); tabs.push(b); await b.initStorage();
  remote = await openDb(() => {});
  return { a, b };
}
const entry = (id: string) => journalSnapshot(recipes[0], 16, 220, 'manual', 123, id);

it('keeps own writes incremental, skips unchanged wake reads, and synchronizes two tabs', async () => {
  const { a, b } = await boot();
  const first = entry('first'), second = entry('second');
  await a.saveJournalEntry(first, { note: 'saved' });
  await vi.waitFor(() => expect(b.journal.list[0]?.note).toBe('saved'));
  const retained = a.journal.list[0];
  const reads = vi.spyOn(IDBObjectStore.prototype, 'getAll');
  await a.saveJournalEntry(second, {});
  expect(a.journal.list.find(e => e.id === first.id)).toBe(retained);
  await vi.waitFor(() => expect(b.journal.list).toHaveLength(2));
  reads.mockClear();
  const listA = a.journal.list, listB = b.journal.list;
  window.dispatchEvent(new Event('focus'));
  window.dispatchEvent(new Event('pageshow'));
  document.dispatchEvent(new Event('visibilitychange'));
  await new Promise(resolve => setTimeout(resolve, 50));
  expect(reads.mock.contexts.filter(store => store instanceof IDBObjectStore && store.name === 'journal')).toHaveLength(0);
  expect(a.journal.list).toBe(listA); expect(b.journal.list).toBe(listB);
  const secondRef = a.journal.list.find(e => e.id === second.id);
  const rec = recommend(a.journal.list.find(e => e.id === first.id)!);
  expect(await a.recommendationEvent(rec, 'dismissed')).toBe(true);
  expect(a.journal.list.find(e => e.id === second.id)).toBe(secondRef);
  await vi.waitFor(() => expect(b.journal.list.find(e => e.id === first.id)?.recommendation?.events?.[0].status).toBe('dismissed'));
  await b.removeJournalEntry(first.id);
  await vi.waitFor(() => expect(a.journal.list.map(e => e.id)).toEqual([second.id]));
  expect(await a.saveJournalEntry(first, { note: 'stale' })).toBe(false);
});

for (const event of ['focus', 'pageshow', 'visibilitychange']) it(`recovers missed broadcasts on ${event}`, async () => {
  const { a, b } = await boot();
  broadcast = false;
  await a.saveJournalEntry(entry('remote'), { note: 'remote' });
  expect(b.journal.list).toEqual([]);
  (event === 'visibilitychange' ? document : window).dispatchEvent(new Event(event));
  await vi.waitFor(() => expect(b.journal.list[0]?.note).toBe('remote'));
});

it('a stale own write catches intervening remote entries and import revisions without losing stored snapshots', async () => {
  const { a, b } = await boot();
  broadcast = false;
  await a.saveJournalEntry(entry('first'), {});
  await b.saveJournalEntry(entry('second'), {});
  expect(b.journal.list.map(e => e.id).sort()).toEqual(['first', 'second']);
  await b.saveJournalEntry({ ...entry('first'), dose: 99 }, { rating: 5 });
  expect(b.journal.list.find(e => e.id === 'first')?.dose).toBe(recipes[0].dose);
  const rev = await journalRevision(remote!);
  expect(await importJournal(remote!, [entry('third')])).toEqual({ added: 1, rejected: 0 });
  expect(await journalRevision(remote!)).toBe(rev + 1);
  await importJournal(remote!, [entry('third')]);
  expect(await journalRevision(remote!)).toBe(rev + 1);
  window.dispatchEvent(new Event('focus'));
  await vi.waitFor(() => expect(a.journal.list).toHaveLength(3));
});

it('journal broadcasts refresh writes from an older tab that does not bump the store revision', async () => {
  const { a, b } = await boot();
  const saved = { ...entry('legacy'), note: 'Written by the previous app version' };
  const rev = await journalRevision(remote!);
  await new Promise<void>((resolve, reject) => {
    const tx = remote!.transaction('journal', 'readwrite');
    tx.objectStore('journal').put({ id: saved.id, rev: 1, deleted: false, entry: saved });
    tx.oncomplete = () => resolve();
    tx.onabort = () => reject(tx.error);
  });
  expect(await journalRevision(remote!)).toBe(rev);
  const legacy = new BroadcastChannel('dial');
  try {
    legacy.postMessage('journal');
    await vi.waitFor(() => {
      expect(a.journal.list).toEqual([saved]);
      expect(b.journal.list).toEqual([saved]);
    });
  } finally { legacy.close(); }
});
