// Audit regressions A01–A05 (shared/test-vectors/audit-regressions.json, roadmap PR 01).
// A case marked "known" still reproduces: it runs as it.fails, so CI stays green while the bug is proven.
// The fix PR deletes "known" (or the it.fails below) and the same assertions must then pass.
import { afterEach, describe, expect, it, vi } from 'vitest';
import V from '../../../shared/test-vectors/audit-regressions.json';
import { brewCup, parseDecimal, ratioOf, scaleTo, validBrew, type Mode } from './brew';
import { methodById, recipes, type Recipe } from './data';
import { importRecipes, validRecipe } from './recipes';
import { fmt } from './units';
import { activeMs, tick } from './session';
import { suggestUrl } from './community';
import { parseForm, toRecipe } from '../../../scripts/community/issue-to-recipe.mjs';

const byId = (id: string) => recipes.find((r) => r.id === id)!;
const absorption = (r: Recipe) => methodById(r.method)?.absorption ?? 2;
const cup = (r: Recipe, ratio = ratioOf(r)) => brewCup(r, 'dose', r.dose, ratio, absorption(r)).beverage;
// AUDIT_SHOW=1 runs known cases as plain tests, to check each one fails at the intended assertion.
const known = (flag: unknown) => (flag && !process.env.AUDIT_SHOW ? it.fails : it);

describe('A01/A02 one result for preview, save and reopen', () => {
  for (const c of V.saveReopen) {
    known((c as { known?: boolean }).known)(`${c.id}: ${c.reason}`, () => {
      const base = byId(c.recipe), abs = absorption(base);
      const ratio = c.ratio ?? ratioOf(base);
      const preview = brewCup(base, c.mode as Mode, c.value, ratio, abs);
      const accepted = validBrew(c.value, ratio, abs) && preview.dose > 0 && preview.water > 0;
      expect(accepted, 'accepted').toBe(c.accepted);
      if (!accepted) return;
      const e = c.expect as Partial<Record<'water' | 'beverage' | 'targetYield' | 'bypass', number>>, tol = c.tolerance ?? 0;
      const near = (actual: number | undefined, want: number | undefined, what: string) => {
        if (want === undefined) return;
        expect(actual, what).toBeDefined();
        expect(Math.abs(actual! - want), `${what}: ${actual} vs ${want}`).toBeLessThanOrEqual(tol);
      };
      near(preview.water, e.water, 'preview water');
      near(preview.beverage, e.beverage, 'preview cup');
      const copy = { ...scaleTo(base, preview), id: 'mine-audit' };
      near(copy.targetYield, e.targetYield, 'saved targetYield');
      near(copy.bypass, e.bypass, 'saved bypass');
      // Saved, reopened and repeated: the same water, pours and cup; a copy that was accepted is never refused on read.
      expect(validRecipe(copy), 'saved copy valid').toBe(true);
      expect(copy.water).toBe(preview.water);
      expect(copy.steps.flatMap((s) => (s.to === undefined ? [] : [s.to])).at(-1), 'last pour = water').toBe(preview.water);
      expect(cup(copy), 'reopened cup').toBe(preview.beverage);
      // Export/import of the saved copy keeps the same result.
      const [back] = importRecipes(JSON.stringify({ version: 1, recipes: [copy] }), []);
      expect(cup(back), 'imported cup').toBe(preview.beverage);
    });
  }
});

describe('A03 ratio survives Recent', () => {
  for (const c of V.ratioRestore) {
    known(c.known)(`${c.id}: ${c.reason}`, () => {
      const base = byId(c.recipe);
      const shown = Math.round(ratioOf(base) * 10) / 10;
      // As the screen does today: a typed value equal to the shown one is treated as the default.
      const typed = c.typed === null ? shown : parseDecimal(c.typed)!;
      const exact = (r: number) => (r === shown ? ratioOf(base) : r);
      const saved = typed === shown ? null : typed; // Last.ratio
      const water = (r: number) => brewCup(base, 'dose', c.dose, exact(r), absorption(base)).water;
      expect(water(typed), 'first open').toBe(c.expectWater);
      const reopened = parseDecimal(fmt(saved ?? shown, 1).replace(/\s/g, ''))!;
      expect(water(reopened), 'after Recent').toBe(c.expectWater);
    });
  }
});

describe('A04 recipes survive the community suggest link', () => {
  const labels: Record<string, string> = { method: 'Method', name_pl: 'Name (Polish)', name_en: 'Name (English)', dose: 'Coffee (g)', water: 'Water (g)', ice: 'Ice (g)', temp: 'Water temperature (°C)', grind: 'Grind range (µm)', time: 'Total time (m:ss)', steps: 'Steps', author: 'Recipe author', source: 'Source link' };
  // Offline: builds the issue body the form would render; nothing is sent.
  const viaIssue = (r: Recipe) => {
    const q = new URL(suggestUrl(r)).searchParams;
    const body = Object.entries(labels).map(([k, label]) => `### ${label}\n\n${q.get(k) || '_No response_'}`).join('\n\n');
    return toRecipe(parseForm(body), 5, 'submitter');
  };
  // Only id and trust may differ: the issue gives the id, and a submission never verifies itself.
  // Key order is not data: sort keys so only values are compared.
  const sorted = (v: any): any => Array.isArray(v) ? v.map(sorted) : v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map((k) => [k, sorted(v[k])])) : v;
  const norm = (r: Recipe) => { const { id, verified, verification, ...rest } = sorted(JSON.parse(JSON.stringify(r))); void id; void verified; void verification; return rest; };
  const lossy = () => recipes.filter((r) => JSON.stringify(norm(viaIssue(r).recipe)) !== JSON.stringify(norm(r)));

  it('control: plain JSON export/import keeps every catalog recipe', () => {
    const back = importRecipes(JSON.stringify({ version: 1, recipes }), []);
    expect(back).toHaveLength(recipes.length);
    back.forEach((r, i) => expect(norm(r), recipes[i].id).toEqual(norm(recipes[i])));
  });
  it('control: published cup masses', () => {
    for (const [id, mass] of Object.entries(V.community.cupMass)) expect(cup(byId(id)), id).toBe(mass);
  });
  it('every catalog recipe still parses without errors', () => {
    for (const r of recipes) expect(viaIssue(r).errors, r.id).toEqual([]);
  });
  known(V.community.known)(`every field survives: ${V.community.reason}`, () => {
    expect(lossy().map((r) => r.id)).toEqual([]);
  });
  known(V.community.known)('cup mass survives the round trip', () => {
    for (const [id, mass] of Object.entries(V.community.cupMass)) expect(cup(viaIssue(byId(id)).recipe as Recipe), id).toBe(mass);
  });
  known(V.community.known)('Switch keeps step temperature and valve; V60 keeps pour duration', () => {
    const switchR = recipes.find((r) => r.steps.some((s) => s.valve) && r.steps.some((s) => s.tempC != null))!;
    const timed = recipes.find((r) => r.method === 'v60' && r.steps.some((s) => s.durationSec))!;
    for (const r of [switchR, timed]) expect(norm(viaIssue(r).recipe).steps, r.id).toEqual(norm(r).steps);
  });
  it('documents the current loss (count only, not a limit)', () => {
    // Printed so the fix PR can show before/after; the assertions above are the gate.
    const fields = new Map<string, number>();
    let params = 0;
    for (const r of recipes) {
      const a = norm(r), b = norm(viaIssue(r).recipe);
      const diff = [...new Set([...Object.keys(a), ...Object.keys(b)])].filter((k) => JSON.stringify(a[k]) !== JSON.stringify(b[k]));
      const sourceParts = diff.includes('source') ? Object.keys(a.source).filter((k) => a.source[k] !== b.source?.[k]).map((k) => 'source.' + k) : [];
      const all = [...diff.filter((k) => k !== 'source'), ...sourceParts];
      if (all.some((k) => k !== 'source.title')) params++;
      for (const k of all) fields.set(k, (fields.get(k) ?? 0) + 1);
    }
    console.info(`A04: ${lossy().length}/${recipes.length} recipes differ; ${params} lose more than source.title. Fields: ${[...fields].map(([k, n]) => k + ' ' + n).join(', ')}`);
  });
});

// ---- A05: two tabs of one origin. Each tab is a fresh module instance over the same storage. ----
// IndexedDB comes from fake-indexeddb (a new database per test); BroadcastChannel is Node's, shared by the "tabs" of a test.
// Without navigator.locks every tab may tick; the session transaction lets one win, which is what these tests check.
import { IDBDatabase, IDBFactory, IDBObjectStore } from 'fake-indexeddb';
describe('A05 two tabs', () => {
  const mem = new Map<string, string>();
  let signals = 0;
  const tabs: Array<{ closeTab: () => void }> = [];
  const doc = Object.assign(new EventTarget(), { visibilityState: 'visible' });
  const settle = async (n = 30) => { for (let i = 0; i < n; i++) await new Promise((r) => setImmediate(r)); };
  type Settings = typeof import('./settings.svelte');
  type Swiss = typeof import('./swiss.svelte');
  // A page load: own module registry, then storage opened and migrated.
  const tab = async (): Promise<Swiss & { mine: Settings['mine']; addMine: Settings['addMine']; removeMine: Settings['removeMine']; storage: Settings['storageStatus'] }> => {
    vi.resetModules();
    const sw = (await import('./swiss.svelte.ts')) as Swiss;
    const st = (await import('./settings.svelte.ts')) as Settings;
    await sw.initStorage();
    await settle();
    tabs.push(sw);
    return Object.assign({}, sw, { mine: st.mine, addMine: st.addMine, removeMine: st.removeMine, storage: st.storageStatus });
  };
  const run = async (ms: number) => { for (let t = 0; t < ms; t += 250) { vi.advanceTimersByTime(250); await settle(8); } };
  const setup = (idb: unknown = new IDBFactory()) => {
    mem.clear(); signals = 0;
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'] });
    vi.setSystemTime(1_000_000);
    vi.stubGlobal('indexedDB', idb);
    vi.stubGlobal('localStorage', { getItem: (k: string) => mem.get(k) ?? null, setItem: (k: string, v: string) => void mem.set(k, v), removeItem: (k: string) => void mem.delete(k) });
    vi.stubGlobal('document', doc);
    vi.stubGlobal('window', new EventTarget());
    vi.stubGlobal('navigator', { language: 'en', vibrate: () => { signals++; return true; } });
  };
  afterEach(() => { tabs.splice(0).forEach((t) => t.closeTab()); vi.useRealTimers(); vi.unstubAllGlobals(); vi.resetModules(); });
  const recipe = byId('v60-hoffmann-ultimate'); // first boundary at 45 s
  const last = { recipeId: recipe.id, mode: 'dose' as const, value: recipe.dose, ratio: null, kasuya: null };
  const ids = (t: { mine: { list: Recipe[] } }) => t.mine.list.map((r) => r.id).sort();

  it('saving in two tabs keeps both recipes', async () => {
    setup();
    const a = await tab();
    const b = await tab(); // opened before A saved: holds the old list
    expect(await a.addMine({ ...recipe, id: 'mine-a' })).toBe(true);
    expect(await b.addMine({ ...recipe, id: 'mine-b' })).toBe(true);
    const reload = await tab();
    expect(ids(reload)).toEqual(['mine-a', 'mine-b']);
    await settle();
    expect(ids(a), 'A hears about B').toEqual(['mine-a', 'mine-b']);
  });

  it('one running session open in two tabs signals each boundary once', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    await tab(); // restores the running session
    signals = 0; // the start beep
    await run(46_000);
    expect(signals).toBe(1);
  });

  it('pause in A, resume in B: A follows B and a later tap in A cannot rewind B', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    await run(40_000);
    await a.pauseBrew(); // 5 s before the boundary
    const b = await tab();
    expect(b.brew.s?.status).toBe('paused');
    await run(60_000); // waiting in B: paused, no signal
    signals = 0;
    await b.resumeBrew();
    await run(10_000); // crosses 45 s once
    expect(signals, 'one boundary signal').toBe(1);
    expect(a.brew.s?.status, 'A shows the running session').toBe('running');
    await a.resumeBrew(); // already running: nothing to do, nothing rewound
    expect(activeMs(a.brew.s!, Date.now()), 'brewed time kept').toBeGreaterThanOrEqual(50_000);
  });

  it('two tabs starting at once get one session', async () => {
    setup();
    const a = await tab(), b = await tab();
    const started = await Promise.all([a.startBrew(structuredClone(recipe), last), b.startBrew(structuredClone(recipe), last)]);
    expect(started.filter(Boolean)).toHaveLength(1);
    await settle();
    expect(a.brew.s?.id).toBe(b.brew.s?.id);
  });

  it('End in one tab is not undone by a late tick or command from the other', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    const b = await tab();
    a.endBrew();
    await settle();
    await b.pauseBrew(); // B's command was for the ended session
    await run(1000);
    expect([a.brew.s, b.brew.s]).toEqual([null, null]);
  });

  it('the same id from two tabs keeps both versions', async () => {
    setup();
    const a = await tab(), b = await tab();
    await a.addMine({ ...recipe, id: 'mine-x', dose: 20 });
    await b.addMine({ ...recipe, id: 'mine-x', dose: 25 });
    const reload = await tab();
    expect(reload.mine.list.map((r) => r.dose).sort()).toEqual([20, 25]);
  });

  it('a deletion is not undone by an older client saving its stale list', async () => {
    setup();
    const a = await tab();
    await a.addMine({ ...recipe, id: 'mine-a' });
    await a.removeMine('mine-a');
    // An older client (localStorage only) in another tab still holds mine-a and saves its list.
    window.dispatchEvent(Object.assign(new Event('storage'), { key: 'cc.mine', newValue: JSON.stringify({ list: [{ ...recipe, id: 'mine-a' }, { ...recipe, id: 'mine-old' }] }) }));
    await settle();
    expect(ids(a)).toEqual(['mine-old']);
  });

  it('a failed transaction (quota) keeps the previous data and says so', async () => {
    setup();
    const a = await tab();
    await a.addMine({ ...recipe, id: 'mine-a' });
    const real = IDBDatabase.prototype.transaction;
    vi.spyOn(IDBDatabase.prototype, 'transaction').mockImplementation(function (this: IDBDatabase, ...args: Parameters<typeof real>) {
      if (args[1] === 'readwrite') throw new DOMException('full', 'QuotaExceededError');
      return real.apply(this, args);
    });
    expect(await a.addMine({ ...recipe, id: 'mine-b' })).toBe(false);
    expect(a.storage.failed).toBe(true);
    expect(ids(a)).toEqual(['mine-a']);
    vi.restoreAllMocks();
  });

  it('without IndexedDB the tab runs in temporary mode and never reports a save', async () => {
    setup(null);
    const a = await tab();
    expect(a.storage.temporary).toBe(true);
    expect(await a.addMine({ ...recipe, id: 'mine-a' })).toBe(false);
    expect(ids(a)).toEqual(['mine-a']); // kept in this tab, offered for export
  });

  it('migrates cc.mine and the session once, verified, and keeps the legacy keys', async () => {
    setup();
    const legacy = JSON.stringify({ list: [{ ...recipe, id: 'mine-1' }, { ...recipe, id: 'mine-2' }] });
    mem.set('cc.mine', legacy);
    const session = { v: 1, id: 's1', recipe, status: 'paused', active: 1000, skip: 0, anchor: null, signaled: 1 };
    mem.set('cc.swiss.v1.session', JSON.stringify(session));
    const a = await tab();
    expect(ids(a)).toEqual(['mine-1', 'mine-2']);
    expect(a.brew.s?.id).toBe('s1');
    expect(mem.get('cc.mine')).toBe(legacy);
    await a.removeMine('mine-1');
    const again = await tab(); // second start: the marker stops a second copy, the deletion stays
    expect(ids(again)).toEqual(['mine-2']);
  });

  it('an interrupted migration writes nothing and runs again on the next start', async () => {
    setup();
    mem.set('cc.mine', JSON.stringify({ list: [{ ...recipe, id: 'mine-1' }] }));
    const real = IDBObjectStore.prototype.put;
    let fail = true;
    vi.spyOn(IDBObjectStore.prototype, 'put').mockImplementation(function (this: IDBObjectStore, ...args: Parameters<typeof real>) {
      if (fail && args[1] === 'migrated') throw new DOMException('crash', 'AbortError');
      return real.apply(this, args);
    });
    const a = await tab();
    expect(a.storage.temporary, 'not switched to IndexedDB').toBe(true);
    expect(ids(a)).toEqual(['mine-1']); // still shown from the legacy copy
    fail = false;
    const b = await tab();
    expect(b.storage.temporary).toBe(false);
    expect(ids(b)).toEqual(['mine-1']);
    vi.restoreAllMocks();
  });
});
