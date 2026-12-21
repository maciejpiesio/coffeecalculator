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
import { activeMs, tick } from './session';
import { copyText, LINK_BUDGET, suggestLink, suggestUrl } from './community';
import CL from '../../../shared/test-vectors/community-links.json';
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

  known('saved ids: expected mine-b to be mine-a,mine-b')('saving in two tabs keeps both recipes', async () => {
    setup();
    const a = await tab<Settings>('./settings.svelte.ts');
    const b = await tab<Settings>('./settings.svelte.ts'); // opened before A saved: holds the old list
    expect(a.saveRecipes([...a.mine.list, { ...recipe, id: 'mine-a' }])).toBe(true);
    expect(b.saveRecipes([...b.mine.list, { ...recipe, id: 'mine-b' }])).toBe(true);
    const reload = await tab<Settings>('./settings.svelte.ts');
    same(reload.mine.list.map((r) => r.id).sort().join(), 'mine-a,mine-b', 'saved ids');
  });

  // Node compiles .svelte.ts for the server, where $effect (the 250 ms ticker, visibility listener) never runs.
  // So the ticker is modelled with the same pure tick() each tab runs on its own copy of the stored session;
  // the real two-tab browser check belongs to PR 06 (Playwright).
  known('signals at the 45 s boundary: expected 2 to be 1')('one running session open in two tabs signals each boundary once', async () => {
    setup();
    const a = await tab<Swiss>('./swiss.svelte.ts');
    a.startBrew(structuredClone(recipe), last);
    const b = await tab<Swiss>('./swiss.svelte.ts'); // restores the running session
    let count = 0;
    const tabs = [a.brew.s!, b.brew.s!];
    const t0 = Date.now();
    for (let t = t0; t <= t0 + 46_000; t += 250)
      tabs.forEach((s, i) => { const r = tick(s, t); tabs[i] = r.s; if (r.signal) count++; });
    same(count, 1, 'signals at the 45 s boundary');
  });

  known('brewed seconds: expected 40 to be 50')('pause in A, resume in B: a later tap in stale A cannot rewind B', async () => {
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
    same(Math.min(activeMs(stored, Date.now()), 50_000) / 1000, 50, 'brewed seconds');
  });
});
