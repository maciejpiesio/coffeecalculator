// Audit regressions A01–A05 (shared/test-vectors/audit-regressions.json, roadmap PR 01).
// A case marked "known" still reproduces: it runs as it.fails, so CI stays green while the bug is proven.
// The fix PR deletes "known" (or the it.fails below) and the same assertions must then pass.
import { afterEach, describe, expect, it, vi } from 'vitest';
import V from '../../../shared/test-vectors/audit-regressions.json';
import { brewCup, ratioShown, ratioInUse, ratioOf, ratioToKeep, type Mode } from './brew';
import { methodById, recipes, type Recipe } from './data';
import { importRecipes, planBrew, validRecipe } from './recipes';
import { activeMs, tick } from './session';
import { suggestLink, suggestUrl } from './community';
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
      const plan = planBrew(base, c.mode as Mode, c.value, ratio, abs);
      const preview = plan.res, accepted = plan.ok;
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
      const copy = { ...plan.recipe, id: 'mine-audit' };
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
    known((c as { known?: boolean }).known)(`${c.id}: ${c.reason}`, () => {
      const base = byId(c.recipe);
      const water = (r: number) => brewCup(base, 'dose', c.dose, r, absorption(base)).water;
      // First open: the field shows ratioShown; typing replaces it and marks it touched.
      const touched = c.typed !== null, text = c.typed ?? String(ratioShown(base, null));
      expect(water(ratioInUse(base, text, touched, null)), 'first open').toBe(c.expectWater);
      const kept = ratioToKeep(text, touched, null); // Last.ratio
      // Recent: the kept number is used as is, the field untouched.
      const reopened = ratioInUse(base, String(ratioShown(base, kept)), false, kept);
      expect(water(reopened), 'after Recent').toBe(c.expectWater);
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
  const norm = (r: Recipe) => { const { id, verified, verification, submittedBy, ...rest } = sorted(JSON.parse(JSON.stringify(r))); void id; void verified; void verification; void submittedBy; return rest; };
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
  known((V.community as { known?: boolean }).known)(`every field survives: ${V.community.reason}`, () => {
    expect(lossy().map((r) => r.id)).toEqual([]);
  });
  known((V.community as { known?: boolean }).known)('cup mass survives the round trip', () => {
    for (const [id, mass] of Object.entries(V.community.cupMass)) expect(cup(viaIssue(byId(id)).recipe as Recipe), id).toBe(mass);
  });
  known((V.community as { known?: boolean }).known)('Switch keeps step temperature and valve; V60 keeps pour duration', () => {
    const switchR = recipes.find((r) => r.steps.some((s) => s.valve) && r.steps.some((s) => s.tempC != null))!;
    const timed = recipes.find((r) => r.method === 'v60' && r.steps.some((s) => s.durationSec))!;
    for (const r of [switchR, timed]) expect(norm(viaIssue(r).recipe).steps, r.id).toEqual(norm(r).steps);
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
  it('a recipe too long for a link is not cut: the data is offered for pasting', () => {
    const r = byId('v60-hoffmann-ultimate');
    const long = { ...r, steps: r.steps.map((s) => ({ ...s, text: { pl: 'ł'.repeat(450), en: 'x'.repeat(450) } })) };
    const link = suggestLink(long);
    expect(link.complete).toBe(false);
    expect(new URL(link.url).searchParams.has('recipe_json')).toBe(false);
    const { recipe, errors } = toRecipe(parseForm(body({ ...fieldsOf(r), ...Object.fromEntries(new URL(link.url).searchParams), recipe_json: link.payload })), 7, 'x');
    expect(errors.filter((e) => !/disagree/.test(e))).toEqual([]);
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
describe('A05 two tabs', () => {
  const mem = new Map<string, string>();
  const doc = Object.assign(new EventTarget(), { visibilityState: 'visible' });
  // Each tab gets its own module registry, like a page load.
  const tab = async <T>(path: string): Promise<T> => {
    vi.resetModules();
    const m = (await import(/* @vite-ignore */ path)) as T;
    return m;
  };
  const setup = () => {
    mem.clear();
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval', 'setTimeout', 'clearTimeout'] });
    vi.setSystemTime(1_000_000);
    vi.stubGlobal('localStorage', { getItem: (k: string) => mem.get(k) ?? null, setItem: (k: string, v: string) => void mem.set(k, v), removeItem: (k: string) => void mem.delete(k) });
    vi.stubGlobal('document', doc);
    vi.stubGlobal('window', new EventTarget());
    vi.stubGlobal('navigator', { language: 'en', vibrate: () => true });
  };
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); vi.resetModules(); });
  type Settings = typeof import('./settings.svelte');
  type Swiss = typeof import('./swiss.svelte');
  const recipe = byId('v60-hoffmann-ultimate'); // first boundary at 45 s
  const last = { recipeId: recipe.id, mode: 'dose' as const, value: recipe.dose, ratio: null, kasuya: null };

  known(true)('saving in two tabs keeps both recipes', async () => {
    setup();
    const a = await tab<Settings>('./settings.svelte.ts');
    const b = await tab<Settings>('./settings.svelte.ts'); // opened before A saved: holds the old list
    expect(a.saveRecipes([...a.mine.list, { ...recipe, id: 'mine-a' }])).toBe(true);
    expect(b.saveRecipes([...b.mine.list, { ...recipe, id: 'mine-b' }])).toBe(true);
    const reload = await tab<Settings>('./settings.svelte.ts');
    expect(reload.mine.list.map((r) => r.id).sort()).toEqual(['mine-a', 'mine-b']);
  });

  // Node compiles .svelte.ts for the server, where $effect (the 250 ms ticker, visibility listener) never runs.
  // So the ticker is modelled with the same pure tick() each tab runs on its own copy of the stored session;
  // the real two-tab browser check belongs to PR 06 (Playwright).
  known(true)('one running session open in two tabs signals each boundary once', async () => {
    setup();
    const a = await tab<Swiss>('./swiss.svelte.ts');
    a.startBrew(structuredClone(recipe), last);
    const b = await tab<Swiss>('./swiss.svelte.ts'); // restores the running session
    let count = 0;
    const tabs = [a.brew.s!, b.brew.s!];
    const t0 = Date.now();
    for (let t = t0; t <= t0 + 46_000; t += 250)
      tabs.forEach((s, i) => { const r = tick(s, t); tabs[i] = r.s; if (r.signal) count++; });
    expect(count).toBe(1);
  });

  known(true)('pause in A, resume in B: a later tap in stale A cannot rewind B', async () => {
    setup();
    const a = await tab<Swiss>('./swiss.svelte.ts');
    a.startBrew(structuredClone(recipe), last);
    vi.advanceTimersByTime(40_000);
    a.pauseBrew(); // 5 s before the boundary
    const b = await tab<Swiss>('./swiss.svelte.ts');
    expect(b.brew.s?.status).toBe('paused');
    vi.advanceTimersByTime(60_000); // waiting in B: paused
    b.resumeBrew();
    vi.advanceTimersByTime(10_000); // B brews past 45 s
    a.resumeBrew(); // A never saw B's resume; this tap must not rewind the 10 s brewed in B
    const stored = JSON.parse(mem.get('cc.swiss.v1.session')!);
    expect(activeMs(stored, Date.now()), 'brewed time kept').toBeGreaterThanOrEqual(50_000);
  });
});
