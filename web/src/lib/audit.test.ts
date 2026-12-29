// Audit regressions A01–A05 (shared/test-vectors/audit-regressions.json, roadmap PR 01).
// A case marked "known" still reproduces. "known" holds the exact failure the bug gives ("label: expected X to be Y",
// the same text AuditTest.kt prints): that failure keeps CI green, a pass or any other failure turns it red.
// The fix PR deletes "known" and the same assertions must then pass.
import { afterEach, describe, expect, it, vi } from 'vitest';
import V from '../../../shared/test-vectors/audit-regressions.json';
import { brewCup, ratioShown, ratioInUse, ratioOf, ratioToKeep, type Mode } from './brew';
import { methodById, recipes, type Recipe } from './data';
import { importRecipes, planBrew, validRecipe } from './recipes';
import { fieldValue, retention, setField, showField, type Entry } from './brew';
import { activeMs, begin, frame, planMs, tick, type Session } from './session';
import { getSession, openDb, tx } from './db';
import { applyCommand, command, stepOf } from './commands';
import { copyText, LINK_BUDGET, suggestLink, suggestUrl } from './community';
import CL from '../../../shared/test-vectors/community-links.json';
import SV from '../../../shared/test-vectors/brew-snapshot.json';
import { validEntry } from './journal';
import type { BrewSnapshot } from './snapshot';
import { parseForm, toRecipe } from '../../../scripts/community/issue-to-recipe.mjs';

const byId = (id: string) => recipes.find((r) => r.id === id)!;
const absorption = (r: Recipe) => methodById(r.method)?.absorption ?? 2;
const cup = (r: Recipe, ratio = ratioOf(r)) => brewCup(r, 'dose', r.dose, ratio, absorption(r)).beverage;
const show = (x: unknown) => (x === undefined ? 'undefined' : String(x));
const same = (actual: unknown, want: unknown, label: string) => {
  if (actual !== want) throw new Error(`${label}: expected ${show(actual)} to be ${show(want)}`);
};
const near = (actual: number | undefined, want: number, label: string, tol = 0) => {
  if (actual === undefined || Math.abs(actual - want) > tol + 1e-9) throw new Error(`${label}: expected ${show(actual)} to be ${show(want)}`);
};
// AUDIT_SHOW=1 runs known cases as plain tests, so their own failure shows.
export async function expectKnown(sig: string | undefined, name: string, fn: () => unknown) {
  if (!sig || process.env.AUDIT_SHOW) return void (await fn());
  let err: unknown = null;
  try { await fn(); } catch (e) { err = e ?? new Error('thrown nothing'); }
  if (err === null) throw new Error(`${name} was fixed: remove "known" from the vector`);
  const msg = err instanceof Error ? err.message : String(err);
  if (!msg.includes(sig)) throw new Error(`${name} failed differently than the known bug\nwant: ${sig}\ngot: ${msg}`, { cause: err });
}
const known = (sig: unknown) => (name: string, fn: () => unknown) => it(name, () => expectKnown(sig as string | undefined, name, fn));

describe('known-bug harness', () => {
  const sig = 'x: expected 1 to be 2';
  it('accepts only the recorded failure', async () => {
    vi.stubEnv('AUDIT_SHOW', '');
    await expectKnown(sig, 'same', () => same(1, 2, 'x'));
    await expect(expectKnown(sig, 'other', () => (undefined as any).x)).rejects.toThrow(/failed differently/);
    await expect(expectKnown(sig, 'value', () => same(3, 2, 'x'))).rejects.toThrow(/failed differently/);
    await expect(expectKnown(sig, 'fixed', () => {})).rejects.toThrow(/was fixed/);
    vi.unstubAllEnvs();
  });
  it('AUDIT_SHOW=1 lets the real failure through', async () => {
    vi.stubEnv('AUDIT_SHOW', '1');
    try { await expect(expectKnown(sig, 'show', () => same(1, 2, 'x'))).rejects.toThrow(sig); } finally { vi.unstubAllEnvs(); }
  });
});

describe('A01/A02 one result for preview, save and reopen', () => {
  for (const c of V.saveReopen) {
    known((c as { known?: string }).known)(`${c.id}: ${c.reason}`, () => {
      const base = byId(c.recipe), abs = absorption(base);
      const ratio = c.ratio ?? ratioOf(base);
      const plan = planBrew(base, c.mode as Mode, c.value, ratio, abs);
      const preview = plan.res, accepted = plan.ok;
      same(accepted, c.accepted, 'accepted');
      if (!accepted) return;
      const e = c.expect as Partial<Record<'water' | 'beverage' | 'targetYield' | 'bypass', number>>, tol = c.tolerance ?? 0;
      const want = (actual: number | undefined, w: number | undefined, label: string) => { if (w !== undefined) near(actual, w, label, tol); };
      want(preview.water, e.water, 'preview water');
      want(preview.beverage, e.beverage, 'preview cup');
      const copy = { ...plan.recipe, id: 'mine-audit' };
      want(copy.targetYield, e.targetYield, 'saved targetYield');
      want(copy.bypass, e.bypass, 'saved bypass');
      // Saved, reopened and repeated: the same water, pours and cup; a copy that was accepted is never refused on read.
      same(validRecipe(copy), true, 'saved copy valid');
      near(copy.water, preview.water, 'saved water');
      near(copy.steps.flatMap((s) => (s.to === undefined ? [] : [s.to])).at(-1), preview.water, 'last pour = water');
      near(cup(copy), preview.beverage, 'reopened cup');
      // Export/import of the saved copy keeps the same result.
      const [back] = importRecipes(JSON.stringify({ version: 1, recipes: [copy] }), []);
      near(cup(back), preview.beverage, 'imported cup');
    });
  }
});

describe('switching Coffee / Water / Cup without an edit keeps the recipe', () => {
  for (const c of V.modeSwitch) it(`${c.id}: ${c.reason}`, () => {
    const base = byId(c.recipe), abs = absorption(base), ratio = ratioOf(base);
    let entry: Entry = { mode: 'dose', value: c.dose, shown: 'dose' };
    const plan = (e: Entry) => planBrew(base, e.mode, e.value, ratio, abs);
    const first = plan(entry);
    same(first.ok, true, 'accepted');
    for (const m of c.path as Mode[]) {
      entry = showField(entry, m);
      const p = plan(entry);
      same(JSON.stringify(p.recipe), JSON.stringify(first.recipe), `recipe after showing ${m}`);
      same(fieldValue(entry, p.res), m === 'dose' ? c.dose : first.res[m], `${m} field`);
    }
    // An edit is the only thing that moves the input: setting the shown field to what it shows re-plans from there.
    entry = setField(showField(entry, 'water'), first.res.water);
    same(entry.mode, 'water', 'edited field');
  });
});

describe('an accepted plan has a positive extract, rounded, before bypass and ice', () => {
  for (const base of recipes) it(base.id, () => {
    const abs = absorption(base), ret = retention(base, abs);
    for (const f of [0.5, 1, 2]) for (const d of [0.005, 0.01, 0.03, 0.05, 0.1]) {
      const dose = Math.round(base.dose * f * 10) / 10, plan = planBrew(base, 'dose', dose, ret + d, abs);
      if (plan.ok) same(Math.round(plan.res.water - plan.res.dose * ret) > 0, true, `${base.id} ${dose} g 1:${ret + d} extract > 0`);
    }
  });
});

describe('every catalog recipe: an accepted plan saves, reopens and re-plans to the same cup', () => {
  // Covers the acceptance list (iced, espresso, 4:6, concentrate/bypass) and own recipes: a saved copy planned again.
  for (const base of recipes) it(base.id, () => {
    const abs = absorption(base);
    for (const f of [0.5, 1, 2]) for (const k of [0.9, 1, 1.1]) {
      const plan = planBrew(base, 'dose', Math.round(base.dose * f * 10) / 10, ratioOf(base) * k, abs);
      if (!plan.ok) continue;
      const copy = plan.recipe, at = `${base.id} ×${f} ratio×${k}`;
      expect(validRecipe(copy), at).toBe(true);
      expect(copy.steps.flatMap((s) => (s.to === undefined ? [] : [s.to])).at(-1), at).toBe(copy.water);
      expect(cup(copy), at).toBe(plan.res.beverage);
      const again = planBrew(copy, 'dose', copy.dose, ratioOf(copy), abs); // own recipe opened as is
      expect([again.ok, again.res.beverage, again.recipe.water], at).toEqual([true, plan.res.beverage, copy.water]);
    }
  });
});

describe('A03 ratio survives Recent', () => {
  for (const c of V.ratioRestore) {
    known((c as { known?: string }).known)(`${c.id}: ${c.reason}`, () => {
      const base = byId(c.recipe);
      const water = (r: number) => brewCup(base, 'dose', c.dose, r, absorption(base)).water;
      // First open: the field shows ratioShown; typing replaces it and marks it touched.
      const touched = c.typed !== null, text = c.typed ?? String(ratioShown(base, null));
      near(water(ratioInUse(base, text, touched, null)), c.expectWater, 'first open');
      const kept = ratioToKeep(text, touched, null); // Last.ratio
      // Recent: the kept number is used as is, the field untouched.
      const reopened = ratioInUse(base, String(ratioShown(base, kept)), false, kept);
      near(water(reopened), c.expectWater, 'after Recent');
    });
  }
});

describe('A04 recipes survive the community suggest link', () => {
  const labels: Record<string, string> = { method: 'Method', name_pl: 'Name (Polish)', name_en: 'Name (English)', dose: 'Coffee (g)', water: 'Water (g)', ice: 'Ice (g)', temp: 'Water temperature (°C)', grind: 'Grind range (µm)', time: 'Total time (m:ss)', steps: 'Steps', author: 'Recipe author', source: 'Source link', recipe_json: 'Recipe data (JSON)' };
  // Offline: builds the issue body the form would render; nothing is sent.
  const viaIssue = (r: Recipe) => {
    const q = new URL(suggestUrl(r)).searchParams;
    const body = Object.entries(labels).map(([k, label]) => `### ${label}\n\n${q.get(k) || '_No response_'}`).join('\n\n');
    return toRecipe(parseForm(body), 5, 'submitter');
  };
  // Only id and trust may differ: the issue gives the id, a submission never verifies itself, and submittedBy is added.
  // Key order is not data: sort keys so only values are compared.
  const sorted = (v: any): any => Array.isArray(v) ? v.map(sorted) : v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map((k) => [k, sorted(v[k])])) : v;
  const norm = (r: Recipe) => { const { id, verified, verification, scalingPolicy, submittedBy, ...rest } = sorted(JSON.parse(JSON.stringify(r))); void id; void verified; void verification; void scalingPolicy; void submittedBy; return rest; };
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
  const knownA04 = (key: string) => (V.community as { known?: Record<string, string> }).known?.[key];
  known(knownA04('web-fields'))(`every field survives: ${V.community.reason}`, () => {
    same(lossy().length, 0, 'recipes that lose a field');
  });
  known(knownA04('web-cup'))('cup mass survives the round trip', () => {
    for (const [id, mass] of Object.entries(V.community.cupMass)) near(cup(viaIssue(byId(id)).recipe as Recipe), mass, `${id} cup`);
  });
  known(knownA04('web-steps'))('Switch keeps step temperature and valve; V60 keeps pour duration', () => {
    const switchR = recipes.find((r) => r.steps.some((s) => s.valve) && r.steps.some((s) => s.tempC != null))!;
    const timed = recipes.find((r) => r.method === 'v60' && r.steps.some((s) => s.durationSec))!;
    for (const r of [switchR, timed]) {
      const a = norm(r).steps as Record<string, unknown>[], b = (norm(viaIssue(r).recipe).steps ?? []) as Record<string, unknown>[];
      const lost = [...new Set(a.flatMap((s, i) => Object.keys(s).filter((k) => JSON.stringify(s[k]) !== JSON.stringify(b[i]?.[k]))))].sort();
      same(lost.join(','), '', `${r.id} step fields lost`);
    }
  });
  const body = (fields: Record<string, string>) => Object.entries(labels).map(([k, label]) => `### ${label}\n\n${fields[k] || '_No response_'}`).join('\n\n');
  const fieldsOf = (r: Recipe) => Object.fromEntries(new URL(suggestUrl(r)).searchParams);
  it('keeps the recipe author apart from the submitter and never trusts verified', () => {
    const r = byId('aeropress-wac-2019');
    const f = fieldsOf({ ...r, verified: true, verification: 'primary' });
    const { recipe, errors } = toRecipe(parseForm(body(f)), 7, 'someone');
    expect(errors).toEqual([]);
    expect([recipe.verified, recipe.verification, recipe.submittedBy, recipe.source.author, recipe.id]).toEqual([false, undefined, '@someone', r.source.author, 'community-wac-2019-7']);
  });
  it('reports bad recipe data by field, and fields that disagree with it', () => {
    const r = byId('aeropress-wac-2019'), f = fieldsOf(r);
    const bad = JSON.parse(f.recipe_json);
    bad.recipe.steps[1].valve = 'half';
    bad.recipe.extra = 1;
    expect(toRecipe(parseForm(body({ ...f, recipe_json: JSON.stringify(bad) })), 7, 'x').errors).toEqual(expect.arrayContaining([
      'Recipe data: unknown field "extra".', 'Recipe data: steps[1].valve must be "open" or "closed".']));
    expect(toRecipe(parseForm(body({ ...f, recipe_json: '{' })), 7, 'x').errors[0]).toMatch(/not valid JSON/);
    expect(toRecipe(parseForm(body({ ...f, dose: '31' })), 7, 'x').errors[0]).toMatch(/disagree on: dose/);
  });
  it('rebuilds steps from allowed keys and refuses oversized data instead of cutting it', () => {
    const r = byId('aeropress-wac-2019'), f = fieldsOf(r);
    const doc = JSON.parse(f.recipe_json);
    doc.recipe.steps[0].text = { pl: '  Nalej   ', en: 'Pour', html: '<b>x</b>' };
    expect(toRecipe(parseForm(body({ ...f, recipe_json: JSON.stringify(doc) })), 7, 'x').errors.join()).toMatch(/steps\[0\]\.text needs pl and en \(only\)/);
    doc.recipe.steps[0].text = { pl: 'y'.repeat(501), en: 'y' };
    expect(toRecipe(parseForm(body({ ...f, recipe_json: JSON.stringify(doc) })), 7, 'x').errors.join()).toMatch(/at most 500 characters/);
    doc.recipe.steps = Array.from({ length: 51 }, (_, i) => ({ at: i, text: { pl: 'a', en: 'a' } }));
    expect(toRecipe(parseForm(body({ ...f, recipe_json: JSON.stringify(doc) })), 7, 'x').errors.join()).toMatch(/at most 50 steps/);
    const ok = JSON.parse(f.recipe_json);
    ok.recipe.steps[0].text = { pl: '  Nalej \n  wodę ', en: 'Pour' };
    const res = toRecipe(parseForm(body({ ...f, steps: f.steps.replace(/^([^|]*\|[^|]*\|).*$/m, '$1 Nalej wodę // Pour'), recipe_json: JSON.stringify(ok) })), 7, 'x');
    expect(res.recipe.steps[0].text).toEqual({ pl: 'Nalej wodę', en: 'Pour' });
    expect(Object.keys(res.recipe.steps[0]).sort()).toEqual(['at', 'text', 'to']);
  });
  it('visible step text and recipe data are compared in full, not cut', () => {
    const r = byId('aeropress-wac-2019'), f = fieldsOf(r);
    const doc = JSON.parse(f.recipe_json);
    const long = 'a'.repeat(250);
    doc.recipe.steps[0].text = { pl: long + 'X', en: long + 'X' };
    const shown = f.steps.replace(/^([^|]*\|[^|]*\|).*$/m, `$1 ${long}Y // ${long}Y`);
    expect(toRecipe(parseForm(body({ ...f, steps: shown, recipe_json: JSON.stringify(doc) })), 7, 'x').errors.join()).toMatch(/disagree on: steps/);
  });
  it('broken visible fields are an error even with valid recipe data', () => {
    const r = byId('aeropress-wac-2019'), f = fieldsOf(r);
    expect(toRecipe(parseForm(body({ ...f, time: 'soon' })), 7, 'x').errors.join()).toMatch(/Fields above: Total time/);
  });
  it('an old form without recipe data still reads its fields', () => {
    const r = byId('v60-hoffmann-ultimate'), { recipe_json, ...old } = fieldsOf(r);
    void recipe_json;
    const { recipe, errors } = toRecipe(parseForm(body(old)), 7, 'x');
    expect(errors).toEqual([]);
    expect([recipe.dose, recipe.water, recipe.steps.length]).toEqual([r.dose, r.water, r.steps.length]);
  });
  // Step text in the link has whitespace collapsed (a line break would split the step); the bot stores the same text.
  const squashed = (r: Recipe): Recipe => ({ ...r, steps: r.steps.map((s) => ({ ...s, text: { pl: s.text.pl.replace(/\s+/g, ' ').trim(), en: s.text.en.replace(/\s+/g, ' ').trim() } })) });
  const trusted = (r: any) => { const { submittedBy, ...rest } = norm(r); void submittedBy; return rest; };
  for (const c of CL.cases as { id: string; recipe: Recipe; expect?: { complete: boolean; omitted: string[]; params: Record<string, string> }; rejected?: string }[]) {
    it(`link ${c.id}: within ${LINK_BUDGET} characters, same as Android, and back through the bot unchanged`, () => {
      const link = suggestLink(c.recipe);
      same(link.url.length <= LINK_BUDGET, true, `${c.id}: link of ${link.url.length} characters within budget`);
      const { recipe_json, ...params } = Object.fromEntries(new URL(link.url).searchParams);
      if (c.expect) {
        same(link.complete, c.expect.complete, 'complete');
        same(link.omitted.join(), c.expect.omitted.join(), 'omitted');
        expect(params, 'decoded params (Android must give the same)').toEqual(c.expect.params);
      }
      same(recipe_json === undefined, !link.complete, 'recipe_json only in a complete link');
      // The user pastes the data when the link could not carry it.
      const { recipe, errors } = toRecipe(parseForm(body({ ...params, recipe_json: recipe_json ?? link.payload })), 7, 'x');
      if (c.rejected) { expect(errors.join('\n')).toMatch(new RegExp(c.rejected)); return; }
      expect(errors).toEqual([]);
      expect(trusted(recipe)).toEqual(trusted(squashed(c.recipe)));
    });
  }
  it('every catalog recipe: the visible step text agrees with the data, separators included', () => {
    for (const r of recipes) expect(viaIssue(r).errors, r.id).toEqual([]);
  });
  it('a refused clipboard is reported, so the data is offered for manual copy or download', async () => {
    same(await copyText('x', { writeText: () => Promise.reject(new DOMException('denied', 'NotAllowedError')) }), false, 'denied');
    same(await copyText('x', undefined), false, 'no clipboard');
    same(await copyText('x', { writeText: async () => {} }), true, 'copied');
  });
  it('a recipe too long for a link is not cut: the data is offered for pasting', () => {
    const r = byId('v60-hoffmann-ultimate');
    const long = { ...r, steps: r.steps.map((s) => ({ ...s, text: { pl: 'ł'.repeat(450), en: 'x'.repeat(450) } })) };
    const link = suggestLink(long);
    expect(link.complete).toBe(false);
    expect(new URL(link.url).searchParams.has('recipe_json')).toBe(false);
    const { recipe, errors } = toRecipe(parseForm(body({ ...Object.fromEntries(new URL(link.url).searchParams), recipe_json: link.payload })), 7, 'x');
    expect(errors).toEqual([]);
    expect(norm(recipe).steps).toEqual(norm(long).steps);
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
  let patterns: unknown[] = [];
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
    mem.clear(); signals = 0; patterns = [];
    vi.useFakeTimers({ toFake: ['Date', 'performance', 'setInterval', 'clearInterval'] });
    vi.setSystemTime(1_000_000);
    vi.stubGlobal('indexedDB', idb);
    vi.stubGlobal('localStorage', { getItem: (k: string) => mem.get(k) ?? null, setItem: (k: string, v: string) => void mem.set(k, v), removeItem: (k: string) => void mem.delete(k) });
    vi.stubGlobal('document', doc);
    vi.stubGlobal('window', new EventTarget());
    vi.stubGlobal('navigator', { language: 'en', vibrate: (p: unknown) => { signals++; patterns.push(p); return true; } });
  };
  afterEach(() => { tabs.splice(0).forEach((t) => t.closeTab()); vi.useRealTimers(); vi.unstubAllGlobals(); vi.resetModules(); });
  const recipe = byId('v60-hoffmann-ultimate'); // first boundary at 45 s
  const last = { recipeId: recipe.id, mode: 'dose' as const, value: recipe.dose, ratio: null, kasuya: null };

  it('restores Last with strength 1 and accepts legacy strength 4', async () => {
    setup();
    for (const strength of [1, 4]) {
      const saved = { ...last, recipeId: 'v60-kasuya-46', kasuya: { balance: 60, strength, roast: 93 } };
      mem.set('cc.swiss.last.v1', JSON.stringify(saved));
      const a = await tab();
      expect(a.swiss.last).toEqual(saved);
      a.closeTab();
    }
  });
  const ids = (t: { mine: { list: Recipe[] } }) => t.mine.list.map((r) => r.id).sort();

  it('keeps both tabs favourites through concurrent stars, starts and reloads', async () => {
    setup();
    const a = await tab(), b = await tab();
    const oxo = 'oxo-soup';
    await Promise.all([a.toggleFavorite(recipe.id), b.toggleFavorite(oxo), a.startBrew(structuredClone(recipe), last)]);
    await settle();
    for (const t of [a, b, await tab()]) expect([...t.swiss.favorites].sort()).toEqual([recipe.id, oxo].sort());
    await b.toggleFavorite(recipe.id);
    await settle();
    for (const t of [a, b, await tab()]) expect(t.swiss.favorites).toEqual([oxo]);
    expect((await tab()).swiss.last).toEqual(last);
  });

  it('migrates legacy favourites once without reviving an unstarred entry', async () => {
    setup();
    mem.set('cc.swiss.v1', JSON.stringify({ v: 1, favorites: [recipe.id, 'oxo-soup', recipe.id], last }));
    const a = await tab(), b = await tab();
    expect(a.swiss.favorites).toEqual([recipe.id, 'oxo-soup']);
    expect(a.swiss.last).toEqual(last);
    await b.toggleFavorite(recipe.id);
    await settle();
    expect((await tab()).swiss.favorites).toEqual(['oxo-soup']);
    expect(mem.has('cc.swiss.v1')).toBe(true);
  });

  it('journal snapshot survives pauses and reloads, and saving from two tabs updates one entry', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last, { ratio: 16.666666666666668, cup: 221, grinder: 'c40', grind: '19 clicks' });
    const snapshot = structuredClone(a.brew.s!.journal!);
    expect(snapshot.brewedAt).toBe(1_000_000);
    expect(snapshot.ratio).toBe(16.666666666666668);
    expect(snapshot.cup).toBe(221);
    expect(snapshot.grind).toBe('19 clicks');
    await run(5000); await a.pauseBrew(); await run(5000); await a.resumeBrew();
    a.finishBrew(); await settle();
    const b = await tab();
    expect(b.brew.s!.journal).toEqual({ ...snapshot, actualSec: 5 });
    expect(snapshot.grinderId).toBe('c40');
    Object.assign(snapshot, b.brew.s!.journal);
    expect(await a.saveJournalEntry(snapshot, { grind: snapshot.grind, rating: 4, note: 'first' })).toBe(true);
    expect(await b.saveJournalEntry(snapshot, { grind: snapshot.grind, rating: 5, note: 'updated' })).toBe(true);
    await settle();
    expect(a.journal.list).toEqual([{ ...snapshot, rating: 5, note: 'updated' }]);
    const reloaded = await tab();
    expect(reloaded.journal.list).toEqual(a.journal.list);
    expect(await b.removeJournalEntry(snapshot.id)).toBe(true);
    await settle();
    expect(a.journal.list).toEqual([]);
    expect(await a.saveJournalEntry(snapshot, { note: 'late' })).toBe(false);
  });
  it('a start snapshot (FIX-006) is persisted with the session and kept through reload, finish, saves and observation edits', async () => {
    setup();
    const a = await tab();
    const start = structuredClone(SV.snapshots.kasuya) as unknown as BrewSnapshot;
    // The recipe argument is ignored when a valid snapshot is given: the session brews the snapshot's recipe.
    expect(await a.startBrew(structuredClone(recipe), last, { ratio: 1, cup: 1, brewSnapshot: start })).toBe(true);
    expect(a.brew.s!.journal!.brewSnapshot).toEqual(SV.snapshots.kasuya);
    expect(a.brew.s!.recipe).toEqual(SV.snapshots.kasuya.recipe);
    expect(validEntry(a.brew.s!.journal)).toBe(true);
    start.recipe.steps[0].to = 1; // the caller's copy is not the stored one
    expect(a.brew.s!.journal!.brewSnapshot!.recipe.steps[0].to).toBe(70);
    await run(3000); a.finishBrew(); await settle();
    const b = await tab(); // reload
    const draft = b.brew.s!.journal!;
    expect(draft.brewSnapshot).toEqual(SV.snapshots.kasuya);
    expect(draft.ratio).toBe(15);
    expect(await b.saveJournalEntry(draft, { rating: 4 })).toBe(true);
    // A stale caller with another snapshot only changes the observations.
    const other = structuredClone(SV.snapshots.hybrid) as unknown as BrewSnapshot;
    expect(await a.saveJournalEntry({ ...draft, brewSnapshot: other }, { bean: 'Corrected', grind: '24 clicks', rating: 5, note: 'Edited later' })).toBe(true);
    await settle();
    expect(a.journal.list[0].brewSnapshot).toEqual(SV.snapshots.kasuya);
    expect(a.journal.list[0].grind).toBe('24 clicks');
    expect((await tab()).journal.list[0].brewSnapshot).toEqual(SV.snapshots.kasuya);
  });
  it('temporary journal saves stay in memory and make no success signal', async () => {
    setup(undefined);
    vi.stubGlobal('indexedDB', undefined);
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    signals = 0;
    expect(await a.saveJournalEntry(a.brew.s!.journal!, { rating: 4 })).toBe(false);
    expect(a.journal.list).toHaveLength(1);
    expect(signals).toBe(0);
  });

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

  it('start gives one start signal, never a start and a step', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    await run(1_000);
    expect(patterns).toEqual([[24]]);
    expect(await a.startBrew(structuredClone(recipe), last), 'a second start is refused').toBe(false);
    expect(patterns, 'opening the running timer again is quiet').toEqual([[24]]);
  });

  it('pause confirms only in the tab that paused; the boundary sounds only in the clock tab', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    const b = await tab();
    patterns = [];
    await b.pauseBrew();
    await settle();
    expect(patterns, 'one pause, from B').toEqual([[12]]);
    expect(await a.pauseBrew(), 'A shows paused already: nothing to change').toBe(false);
    expect(patterns).toEqual([[12]]);
  });

  it('without BroadcastChannel each boundary still signals once', async () => {
    setup();
    vi.stubGlobal('BroadcastChannel', undefined);
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    await tab();
    patterns = [];
    await run(46_000);
    expect(patterns).toEqual([[42]]);
  });

  it('a natural end gives finish once; ending early gives none', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone({ ...recipe, timeSec: 2, steps: [{ ...recipe.steps[0], at: 0 }] }), last);
    patterns = [];
    await run(4_000);
    expect(patterns).toEqual([[48, 95, 72]]);
    a.endBrew();
    await a.startBrew(structuredClone(recipe), last);
    patterns = [];
    a.endBrew();
    await run(2_000);
    expect(patterns, 'an interrupted session never plays finish').toEqual([]);
  });

  it('with every option off a whole brew makes zero vibration calls', async () => {
    setup();
    mem.set('cc.settings', JSON.stringify({ touchHaptics: false, uiSounds: false, dialClicks: false, brewSounds: false, brewVibration: false }));
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    await a.pauseBrew(); await a.resumeBrew();
    a.nextBrew(); await settle();
    a.toggleFavorite(recipe.id);
    await run(300_000);
    expect(signals).toBe(0);
  });

  it('an old profile keeps its settings and takes the sound defaults; a bad value is backed up once', async () => {
    setup();
    mem.set('cc.settings', JSON.stringify({ lang: 'pl', units: 'imperial', uiSounds: 'yes' }));
    vi.resetModules();
    const st = (await import('./settings.svelte.ts')) as Settings;
    expect(st.settings.lang).toBe('pl');
    expect(st.settings.units).toBe('imperial');
    expect([st.settings.touchHaptics, st.settings.uiSounds, st.settings.dialClicks, st.settings.brewSounds, st.settings.brewVibration])
      .toEqual([true, false, false, true, true]);
    expect([...mem.keys()].filter(k => k.startsWith('cc.settings.damaged.')).length).toBe(1);
  });

  it('a sound switch changed in another tab applies here without any effect', async () => {
    setup();
    const a = await tab();
    const st = (await import('./settings.svelte.ts')) as Settings;
    patterns = [];
    const raw = JSON.stringify({ ...st.settings, brewVibration: false, uiSounds: true });
    (globalThis.window as EventTarget).dispatchEvent(Object.assign(new Event('storage'), { key: 'cc.settings', newValue: raw }));
    expect(st.settings.brewVibration).toBe(false);
    expect(st.settings.uiSounds).toBe(true);
    expect(patterns).toEqual([]);
    await a.startBrew(structuredClone(recipe), last);
    patterns = [];
    await run(46_000);
    expect(patterns, 'the running session follows the new switch').toEqual([]);
  });

  // 1.7.1 fix 3: a restored or taken-over clock reconciles silently, then signals only real future boundaries.
  const short = () => structuredClone({ ...recipe, timeSec: 120, water: 300,
    steps: [0, 10, 20, 30, 60].map((at, i) => ({ ...recipe.steps[0], at, to: [60, 120, 180, 240, 300][i] })) });
  it('a pending start runs nothing until confirmBrew; cancel drops it', async () => {
    setup();
    const a = await tab();
    expect(a.prepareBrew(short(), last)).toBe(true);
    expect(a.brew.s).toBeNull();
    a.cancelPending();
    expect(a.brew.pending).toBeNull();
    expect(await a.confirmBrew()).toBe(false);
    a.prepareBrew(short(), last);
    expect(await a.confirmBrew()).toBe(true);
    expect(a.brew.s?.status).toBe('running');
    expect(a.brew.pending).toBeNull();
    expect(a.prepareBrew(short(), last), 'never two clocks').toBe(false);
    expect(a.brew.pending).toBeNull();
  });

  it('a 120 s session restored after 1000 s runs in overtime, with zero sounds and vibrations', async () => {
    setup();
    const a = await tab();
    await a.startBrew(short(), last);
    a.closeTab();
    vi.setSystemTime(Date.now() + 1_000_000);
    patterns = [];
    const b = await tab();
    await run(3_000);
    expect(b.brew.s?.status).toBe('running');
    expect(patterns).toEqual([]);
  });

  it('a 120 s session restored past the 30 min overtime is done with the planned time, silently', async () => {
    setup();
    const a = await tab();
    await a.startBrew(short(), last);
    a.closeTab();
    vi.setSystemTime(Date.now() + 2_000_000);
    patterns = [];
    const b = await tab();
    await run(3_000);
    expect(b.brew.s?.status).toBe('done');
    expect(b.brew.s?.journal?.actualSec).toBe(120);
    expect(patterns).toEqual([]);
  });

  it('missed steps are skipped silently; the next real boundary still signals once', async () => {
    setup();
    const a = await tab();
    await a.startBrew(short(), last);
    a.closeTab();
    vi.setSystemTime(Date.now() + 35_000); // past 10, 20, 30
    patterns = [];
    const b = await tab();
    await run(2_000);
    expect(patterns, 'no backlog').toEqual([]);
    await run(25_000); // crosses 60
    expect(patterns).toEqual([[42]]);
    await run(70_000); // the end at 120
    expect(patterns, 'finish exactly once').toEqual([[42], [48, 95, 72]]);
    expect(b.brew.s?.status, 'the planned end starts overtime').toBe('running');
  });

  it('restored just before a boundary: that boundary is not muted', async () => {
    setup();
    const a = await tab();
    await a.startBrew(short(), last);
    a.closeTab();
    vi.setSystemTime(Date.now() + 59_900);
    patterns = [];
    await tab();
    await run(1_000);
    expect(patterns).toEqual([[42]]);
  });

  it('a tab that takes over a sleeping owner catches up silently and signals later boundaries once', async () => {
    setup();
    const a = await tab();
    await a.startBrew(short(), last);
    const b = await tab();
    a.closeTab(); // the owner goes away without ticking past 10 s
    vi.setSystemTime(Date.now() + 22_000);
    patterns = [];
    await run(5_000); // B's lease claim succeeds once A's is gone; 22 → 27 s, no boundary
    expect(b.ownsClock()).toBe(true);
    expect(patterns, 'the missed 10 s and 20 s boundaries stay silent').toEqual([]);
    await run(5_000); // 30 s, a real boundary seen live
    expect(patterns).toEqual([[42]]);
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
    await b.resumeBrew();
    signals = 0; // B confirms its own resume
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

  // ---- Review of PR 03: concurrent commands, the clock owner without Web Locks, no BroadcastChannel, the migration marker.
  const stored = async () => { const db = (await openDb(() => {}))!; const rec = await getSession(db); db.close(); return rec; };
  const segment = (s: Session) => { const f = frame(s.recipe, planMs(s, Date.now())); return f.done ? -1 : f.index; };

  it('two Next taps for the same step, one in each tab at the same moment, move one step', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    const b = await tab();
    same(segment(a.brew.s!), 1, 'A shows the first step');
    same(segment(b.brew.s!), 1, 'B shows the first step');
    a.nextBrew(); b.nextBrew(); // both issued before either transaction commits
    await settle();
    same(segment((await stored()).s!), 2, 'stored step after two Next taps for step 1');
    // A tab that did not hear about the move (stale view of step 1) cannot move it again.
    const c = await tab();
    a.brew.s = c.brew.s && { ...c.brew.s, skip: 0, signaled: 1 }; a.brew.rev = 1;
    a.nextBrew(); await settle();
    same(segment((await stored()).s!), 2, 'stored step after a stale Next');
  });

  it('pause, resume, finish and end from two tabs at once each apply once', async () => {
    setup();
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    const b = await tab();
    const rev0 = (await stored()).rev;
    await Promise.all([a.pauseBrew(), b.pauseBrew()]);
    same((await stored()).rev, rev0 + 1, 'revisions after two pauses');
    await settle();
    await Promise.all([a.resumeBrew(), b.resumeBrew()]);
    same((await stored()).rev, rev0 + 2, 'revisions after two resumes');
    await settle();
    signals = 0;
    // Finish on the last step: both tabs confirm at once; one end signal.
    a.brew.s = b.brew.s = (await stored()).s;
    a.finishBrew(); b.finishBrew(); await settle();
    same((await stored()).s?.status, 'done', 'status after two Finish taps');
    same(signals, 1, 'end signals');
    a.endBrew(); b.endBrew(); await settle();
    const end = await stored();
    same(end.s, null, 'session after two End taps');
    same(end.rev, rev0 + 4, 'revisions after two End taps');
  });

  it('without Web Locks one tab owns the clock, and another takes over when it closes', async () => {
    setup(); // navigator has no locks
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    const b = await tab();
    await run(1_000);
    same([a.ownsClock(), b.ownsClock()].join(), 'true,false', 'owners A,B');
    a.closeTab();
    await run(5_000);
    same(b.ownsClock(), true, 'B owns the clock after A closed');
    signals = 0;
    await run(40_000); // B alone crosses 45 s
    same(signals, 1, 'boundary signals from B');
  });

  it('without BroadcastChannel a tab reads the change when it is shown again', async () => {
    setup();
    vi.stubGlobal('BroadcastChannel', undefined);
    const a = await tab();
    await a.startBrew(structuredClone(recipe), last);
    const b = await tab();
    await a.pauseBrew();
    await a.addMine({ ...recipe, id: 'mine-a' });
    await settle();
    same(b.brew.s?.status, 'running', 'B before it is shown again');
    window.dispatchEvent(new Event('focus'));
    await settle();
    same(b.brew.s?.status, 'paused', 'B after focus');
    same(ids(b).join(), 'mine-a', 'B recipes after focus');
  });

  it('a marker without its records (inconsistent) copies the missing ones again', async () => {
    setup();
    mem.set('cc.mine', JSON.stringify({ list: [{ ...recipe, id: 'mine-1' }, { ...recipe, id: 'mine-2' }] }));
    const db = (await openDb(() => {}))!;
    await tx(db, ['kv'], 'readwrite', async (t) => void t.objectStore('kv').put({ v: 1, recipes: 2, session: false, at: 1 }, 'migrated'));
    db.close();
    const a = await tab();
    same(ids(a).join(), 'mine-1,mine-2', 'recipes after start');
    same(a.storage.temporary, false, 'temporary mode');
  });

  it('the marker is written only after the copied records and session are read back', async () => {
    setup();
    mem.set('cc.mine', JSON.stringify({ list: [{ ...recipe, id: 'mine-1' }] }));
    mem.set('cc.swiss.v1.session', JSON.stringify({ v: 1, id: 's1', recipe, status: 'paused', active: 1000, skip: 0, anchor: null, signaled: 1 }));
    const real = IDBObjectStore.prototype.put;
    const order: string[] = [];
    vi.spyOn(IDBObjectStore.prototype, 'put').mockImplementation(function (this: IDBObjectStore, ...args: Parameters<typeof real>) {
      order.push(String(args[1] ?? (args[0] as { id?: string }).id));
      return real.apply(this, args);
    });
    const realGet = IDBObjectStore.prototype.getAll;
    vi.spyOn(IDBObjectStore.prototype, 'getAll').mockImplementation(function (this: IDBObjectStore, ...args: Parameters<typeof realGet>) {
      order.push('verify'); return realGet.apply(this, args);
    });
    const a = await tab();
    vi.restoreAllMocks();
    same(order.indexOf('migrated') > order.indexOf('verify') && order.indexOf('verify') > order.indexOf('session'), true, `order ${order.join(' ')}`);
    same(a.brew.s?.id, 's1', 'session after migration');
  });

  it('a migration stopped after the copy, before the marker, finishes on the next start', async () => {
    setup();
    mem.set('cc.mine', JSON.stringify({ list: [{ ...recipe, id: 'mine-1' }] }));
    const db = (await openDb(() => {}))!;
    await tx(db, ['recipes'], 'readwrite', async (t) => void t.objectStore('recipes').put({ id: 'mine-1', rev: 1, deleted: false, recipe: { ...recipe, id: 'mine-1' } }));
    await tx(db, ['kv'], 'readwrite', async (t) => void t.objectStore('kv').put({ v: 9 }, 'migrated')); // damaged marker
    db.close();
    const a = await tab();
    same(a.storage.temporary, false, 'temporary mode');
    same(ids(a).join(), 'mine-1', 'recipes');
    const check = (await openDb(() => {}))!;
    const marker = await tx(check, ['kv'], 'readonly', (t) => new Promise((ok) => { const r = t.objectStore('kv').get('migrated'); r.onsuccess = () => ok(r.result); }));
    check.close();
    same((marker as { v?: number }).v, 1, 'marker version');
  });
});

describe('applyCommand: what a command from a tab does to the stored session', () => {
  const r = byId('v60-hoffmann-ultimate'), t0 = 1_000_000;
  const s0 = begin(r, t0, 's1');
  it('Next acts once per step, whoever sends it', () => {
    const c = command('next', s0, 5, t0);
    const once = applyCommand({ rev: 5, s: s0 }, c, t0)!;
    same(stepOf(once, t0), 2, 'step after one Next');
    same(applyCommand({ rev: 6, s: once }, c, t0), undefined, 'the same Next again');
    same(applyCommand({ rev: 5, s: s0 }, c, t0 + 46_000), undefined, 'Next for a step the clock already crossed');
  });
  it('another session is never touched; End ends the shown one', () => {
    same(applyCommand({ rev: 1, s: { ...s0, id: 's2' } }, command('end', s0, 1, t0), t0), undefined, 'End for another session');
    same(applyCommand({ rev: 9, s: s0 }, command('end', s0, 1, t0), t0), null, 'End on a newer revision');
  });
  it('a command made on an older revision acts only on the step it was made for', () => {
    const later = applyCommand({ rev: 1, s: s0 }, command('next', s0, 1, t0), t0)!; // another tab moved on
    same(applyCommand({ rev: 2, s: later }, command('pause', s0, 1, t0), t0), undefined, 'stale Pause on another step');
    same(applyCommand({ rev: 2, s: later }, command('pause', later, 2, t0), t0)?.status, 'paused', 'Pause on the shown step');
  });
});
