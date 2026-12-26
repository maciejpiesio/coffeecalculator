// 1.7.1 fix 1: two pages of one origin share cc.settings. A change in one page must never undo another page's change.
import { afterEach, describe, expect, it, vi } from 'vitest';

type St = typeof import('./settings.svelte');
const KEY = 'cc.settings';

function origin(initial?: Record<string, unknown>) {
  const mem = new Map<string, string>();
  if (initial) mem.set(KEY, JSON.stringify(initial));
  const windows: EventTarget[] = [];
  let writes = 0;
  // localStorage of one origin: a write fires `storage` in every other page, never in the writer (as browsers do).
  const storage = (self: EventTarget) => ({
    getItem: (k: string) => mem.get(k) ?? null,
    setItem: (k: string, v: string) => {
      const old = mem.get(k) ?? null;
      mem.set(k, v); writes++;
      if (old !== v) for (const w of windows) if (w !== self) w.dispatchEvent(Object.assign(new Event('storage'), { key: k, newValue: v, oldValue: old }));
    },
    removeItem: (k: string) => void mem.delete(k)
  });
  // A page: own module registry and window; the effect that persists settings is run by hand (no $effect in Vitest).
  const page = async () => {
    const win = new EventTarget();
    windows.push(win);
    vi.resetModules();
    vi.stubGlobal('window', win);
    vi.stubGlobal('localStorage', storage(win));
    vi.stubGlobal('navigator', { language: 'en' });
    const st = (await import('./settings.svelte.ts')) as St;
    const ls = storage(win);
    // Before the fix there is no saveSettings: emulate the old effect, which wrote the whole object.
    const save = () => { vi.stubGlobal('localStorage', ls); (st as any).saveSettings ? (st as any).saveSettings() : ls.setItem(KEY, JSON.stringify(st.settings)); };
    save(); // the effect also runs once at start
    return { st, save, set: (k: string, v: unknown) => { (st.settings as any)[k] = v; save(); } };
  };
  return { page, stored: () => JSON.parse(mem.get(KEY)!), writes: () => writes, mem };
}

afterEach(() => { vi.unstubAllGlobals(); vi.resetModules(); });

describe('settings across two pages', () => {
  it('A changes the language, B the sound; A the grinder, B the vibration: every change survives a reload', async () => {
    const o = origin({ lang: 'en', units: 'metric' });
    const a = await o.page(), b = await o.page();
    a.set('lang', 'pl');
    b.set('uiSounds', true);
    a.set('grinder', 'jultra');
    b.set('brewVibration', false);
    expect(o.stored()).toMatchObject({ lang: 'pl', uiSounds: true, grinder: 'jultra', brewVibration: false, units: 'metric' });
    for (const p of [a, b]) expect(p.st.settings).toMatchObject({ lang: 'pl', uiSounds: true, grinder: 'jultra', brewVibration: false });
    const ra = await o.page(), rb = await o.page();
    for (const p of [ra, rb]) expect(p.st.settings).toMatchObject({ lang: 'pl', uiSounds: true, grinder: 'jultra', brewVibration: false });
  });

  it('two different sound options changed at once in two pages both stay', async () => {
    const o = origin();
    const a = await o.page(), b = await o.page();
    (a.st.settings as any).dialClicks = true; (b.st.settings as any).brewSounds = false; // both edited before either saved
    a.save(); b.save();
    expect(o.stored()).toMatchObject({ dialClicks: true, brewSounds: false });
    expect(a.st.settings).toMatchObject({ dialClicks: true, brewSounds: false });
    expect(b.st.settings).toMatchObject({ dialClicks: true, brewSounds: false });
  });

  it('units, theme, palette and hidden methods sync too; the same option changed twice: the later write wins', async () => {
    const o = origin();
    const a = await o.page(), b = await o.page();
    a.set('units', 'imperial'); b.set('theme', 'dark'); a.set('palette', 'nord'); b.set('hidden', ['siphon']);
    a.set('theme', 'light'); // later than B's dark
    for (const p of [a, b]) expect(p.st.settings).toMatchObject({ units: 'imperial', theme: 'light', palette: 'nord', hidden: ['siphon'] });
  });

  it('a remote change is applied without writing back (no storage echo loop)', async () => {
    const o = origin();
    const a = await o.page(), b = await o.page();
    const before = o.writes();
    a.set('lang', 'pl');
    b.save(); // B's effect runs after it took A's change
    expect(o.writes() - before).toBe(1);
    expect(b.st.settings.lang).toBe('pl');
  });

  it('an old profile keeps its values; missing keys get defaults; an invalid remote value is ignored', async () => {
    const o = origin({ lang: 'pl', units: 'imperial', grinder: 'c40', hardness: 'dh', hidden: [], community: true });
    const a = await o.page(), b = await o.page();
    expect(a.st.settings).toMatchObject({ lang: 'pl', units: 'imperial', hardness: 'dh', community: true, touchHaptics: true, brewSounds: true });
    o.mem.set(KEY, JSON.stringify({ ...o.stored(), units: 'parsecs' }));
    b.set('lang', 'en');
    expect(o.stored().units, 'B writes only what it changed').toBe('parsecs');
    expect(a.st.settings.units).toBe('imperial');
  });
});


describe('optional modules', () => {
  it('new and old profiles default both modules on', async () => {
    for (const profile of [undefined, { lang: 'pl', units: 'imperial' }]) {
      const o = origin(profile);
      const p = await o.page();
      expect(p.st.settings).toMatchObject({ journal: true, water: true });
      expect(o.stored()).toMatchObject({ journal: true, water: true });
    }
  });

  it('keeps explicit false values and merges module changes across pages', async () => {
    const o = origin({ journal: false, water: false, lang: 'pl' });
    const a = await o.page(), b = await o.page();
    expect(a.st.settings).toMatchObject({ journal: false, water: false, lang: 'pl' });
    a.set('journal', true);
    b.set('water', true);
    a.set('journal', false);
    const reloaded = await o.page();
    for (const p of [a, b, reloaded]) expect(p.st.settings).toMatchObject({ journal: false, water: true, lang: 'pl' });
  });

  it('defaults invalid module values independently and preserves valid options', async () => {
    const o = origin({ journal: 'false', water: false, units: 'imperial' });
    const p = await o.page();
    expect(p.st.settings).toMatchObject({ journal: true, water: false, units: 'imperial' });
    expect([...o.mem.keys()].some(k => k.startsWith(KEY + '.damaged.'))).toBe(true);
  });
});

describe('owned grinders settings', () => {
  it('migrates the existing grinder without marking missing keys as damage', async () => {
    const o = origin({ grinder: 'k6' });
    const p = await o.page();
    expect(p.st.settings).toMatchObject({ grinder: 'k6', grinders: ['k6'], grinderDefault: null });
    expect([...o.mem.keys()].some(k => k.startsWith(KEY + '.damaged.'))).toBe(false);
  });

  it('normalizes owned ids and backs up invalid options independently', async () => {
    const o = origin({ grinder: 'k6', grinders: ['k6', 'nope', 'c40', 'k6'], grinderDefault: 'nope' });
    const p = await o.page();
    expect(p.st.settings).toMatchObject({ grinder: 'k6', grinders: ['c40', 'k6'], grinderDefault: null });
    expect([...o.mem.keys()].some(k => k.startsWith(KEY + '.damaged.'))).toBe(true);
    expect(o.stored().grinders).toEqual(['c40', 'k6']);
  });

  it('falls back safely from malformed ownership and keeps valid fields', async () => {
    const o = origin({ grinders: [7], grinder: 'k6', units: 'imperial' });
    const p = await o.page();
    expect(p.st.settings).toMatchObject({ grinders: ['c40'], grinder: 'k6', units: 'imperial' });
    expect([...o.mem.keys()].some(k => k.startsWith(KEY + '.damaged.'))).toBe(true);
  });

  it('syncs ownership, default and last choice between pages without echo', async () => {
    const o = origin();
    const a = await o.page(), b = await o.page();
    a.set('grinders', ['c40', 'k6']);
    b.set('grinderDefault', 'c40');
    a.set('grinder', 'k6');
    const before = o.writes();
    b.save();
    expect(o.writes()).toBe(before);
    const reloaded = await o.page();
    for (const p of [a, b, reloaded]) expect(p.st.settings).toMatchObject({ grinders: ['c40', 'k6'], grinderDefault: 'c40', grinder: 'k6' });
  });
});

describe('first-run setup flag', () => {
  it('a new profile starts setup; a profile from before setup existed is treated as done; a stored false stays', async () => {
    expect((await origin().page()).st.settings.onboarded).toBe(false);
    const old = origin({ lang: 'pl', units: 'metric' });
    expect((await old.page()).st.settings.onboarded).toBe(true);
    expect(old.stored().onboarded).toBe(true);
    expect((await origin({ lang: 'pl', onboarded: false }).page()).st.settings.onboarded).toBe(false);
  });
});
