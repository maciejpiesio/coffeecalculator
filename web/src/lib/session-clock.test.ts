import { afterEach, expect, it, vi } from 'vitest';
import { IDBFactory } from 'fake-indexeddb';
import { recipes } from './data';
import { activeMs, begin } from './session';
import { claimClock, getSession, openDb } from './db';
import { feedback } from './sensory';
vi.mock('./sensory', () => ({ feedback: vi.fn() }));

let wall = 1_000_000, mono = 0;
let tab: typeof import('./swiss.svelte.ts') | undefined;
let remote: IDBDatabase | null = null;
const callbacks = new Map<number, () => void>();
const drain = async () => { for (let i = 0; i < 40; i++) await new Promise(resolve => setImmediate(resolve)); };
const recipe = { ...recipes[0], timeSec: 120, steps: [0, 30, 60, 90, 120].map(at => ({ at, ...(at === 0 ? { to: recipes[0].water } : {}), text: { pl: '', en: '' } })) };
const last = { recipeId: recipe.id, mode: 'dose' as const, value: recipe.dose, ratio: null, kasuya: null };
const elapsed = () => activeMs(tab!.brew.s!, tab!.brew.now);
async function advance(ms: number, wallMs = ms) {
  mono += ms; wall += wallMs;
  callbacks.forEach(fn => fn());
  await drain();
}
async function boot(saved?: ReturnType<typeof begin>) {
  wall = 1_000_000; mono = 0;
  vi.stubGlobal('indexedDB', new IDBFactory());
  const memory = new Map<string, string>();
  if (saved) memory.set('cc.swiss.v1.session', JSON.stringify(saved));
  vi.stubGlobal('localStorage', { getItem: (k: string) => memory.get(k) ?? null, setItem: (k: string, v: string) => memory.set(k, v), removeItem: (k: string) => memory.delete(k) });
  vi.stubGlobal('navigator', { language: 'en' });
  vi.stubGlobal('window', new EventTarget());
  vi.stubGlobal('document', Object.assign(new EventTarget(), { visibilityState: 'hidden' }));
  vi.stubGlobal('BroadcastChannel', undefined);
  vi.spyOn(Date, 'now').mockImplementation(() => wall);
  vi.spyOn(performance, 'now').mockImplementation(() => mono);
  let id = 0;
  vi.spyOn(globalThis, 'setInterval').mockImplementation(((fn: () => void) => { callbacks.set(++id, fn); return id; }) as any);
  vi.spyOn(globalThis, 'clearInterval').mockImplementation(((id: number) => { callbacks.delete(id); }) as any);
  tab = await import('./swiss.svelte.ts');
  await tab.initStorage();
  remote = await openDb(() => {});
  return tab;
}
afterEach(() => {
  tab?.closeTab(); remote?.close(); callbacks.clear();
  vi.restoreAllMocks(); vi.unstubAllGlobals(); vi.resetModules(); vi.mocked(feedback).mockClear();
});

it.each([3_600_000, -60_000])('keeps elapsed time and persists a new anchor after a wall correction of %i ms', async jump => {
  const t = await boot(); await t.startBrew(recipe, last);
  await advance(10_000);
  expect(elapsed()).toBe(10_000);
  await advance(250, jump + 250);
  expect(t.brew.s?.status).toBe('running');
  expect(elapsed()).toBe(10_250);
  const saved = (await getSession(remote!)).s!;
  expect(saved).toMatchObject({ active: 10_250, anchor: wall, status: 'running' });
  expect(saved.journal?.brewedAt).toBe(1_000_000);
  await advance(250);
  expect(elapsed()).toBe(10_500);
  await t.pauseBrew();
  expect(t.brew.s?.active).toBe(10_500);
  await advance(60_000, -120_000);
  await t.resumeBrew();
  await advance(1000);
  expect(elapsed()).toBe(11_500);
});

it('a command before the next timer callback uses monotonic elapsed and reload keeps the corrected anchor', async () => {
  const t = await boot(); await t.startBrew(recipe, last);
  mono += 10_000; wall += 3_610_000;
  await t.pauseBrew();
  expect(t.brew.s).toMatchObject({ status: 'paused', active: 10_000 });
  wall -= 60_000;
  await t.resumeBrew();
  await advance(1000, -59_000);
  expect(elapsed()).toBe(11_000);
  t.closeTab(); vi.resetModules();
  tab = await import('./swiss.svelte.ts'); await tab.initStorage();
  expect(tab.brew.s?.status).toBe('running');
  expect(elapsed()).toBe(11_000);
});

it('sleep catches up silently and the next live boundary signals once', async () => {
  const t = await boot(); await t.startBrew(recipe, last); await advance(250);
  vi.mocked(feedback).mockClear();
  await advance(65_000);
  expect(elapsed()).toBe(65_250);
  expect(t.brew.s?.signaled).toBe(3);
  expect(feedback).not.toHaveBeenCalled();
  await advance(24_500);
  await advance(250);
  expect(t.brew.s?.signaled).toBe(4);
  expect(feedback).toHaveBeenCalledTimes(1);
  await advance(250);
  expect(feedback).toHaveBeenCalledTimes(1);
});

it('restoring an impossible backward anchor pauses at the persisted accumulator', async () => {
  const saved = { ...begin(recipe, 1_100_000, 'rollback'), active: 1234 };
  const t = await boot(saved);
  expect(t.brew.recovered).toBe(true);
  expect(t.brew.s).toMatchObject({ status: 'paused', active: 1234, anchor: null });
});

it('a backward wall jump does not leave a lease blocked for its former wall deadline', async () => {
  await boot();
  expect(await claimClock(remote!, 'old', wall, true)).toBe(true);
  expect(await claimClock(remote!, 'new', wall + 1000, false)).toBe(false);
  expect(await claimClock(remote!, 'new', wall - 60_000, false)).toBe(true);
  expect(await claimClock(remote!, 'old', wall - 59_000, false)).toBe(false);
  expect(await claimClock(remote!, 'old', wall - 57_000, false)).toBe(true);
});


it('renews ownership using monotonic scheduling after rollback', async () => {
  const t = await boot(); await t.startBrew(recipe, last);
  await advance(1000);
  await advance(250, -59_750);
  await advance(1000);
  expect(t.ownsClock()).toBe(true);
  expect(await claimClock(remote!, 'other', wall, false)).toBe(false);
  expect(elapsed()).toBe(2250);
});

it('a long gap combined with a clock correction never emits a historical signal on the following callback', async () => {
  const t = await boot(); await t.startBrew(recipe, last); await advance(250);
  vi.mocked(feedback).mockClear();
  await advance(65_000, 3_665_000);
  await advance(250);
  expect(t.brew.s?.signaled).toBe(3);
  expect(feedback).not.toHaveBeenCalled();
  await advance(24_250);
  await advance(250);
  expect(feedback).toHaveBeenCalledTimes(1);
});

it('the first timer callback can arrive late without replaying a historical step', async () => {
  const t = await boot(); await t.startBrew(recipe, last);
  vi.mocked(feedback).mockClear();
  await advance(65_000);
  expect(t.brew.s?.signaled).toBe(3);
  expect(feedback).not.toHaveBeenCalled();
});
