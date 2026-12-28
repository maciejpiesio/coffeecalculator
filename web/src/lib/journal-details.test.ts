import { expect, it, vi } from 'vitest';
import RecipePage from '../routes/recipe/+page.svelte';
import { page } from '$app/state';
import { render } from 'svelte/server';
import JournalDetails from './JournalDetails.svelte';
import JournalList from './JournalList.svelte';
import JournalForm from './JournalForm.svelte';
import { settings } from './settings.svelte';
import { journal, swiss } from './swiss.svelte';
import { grinders, recipes, waterRecipes } from './data';
import { waterSnapshot } from './waterProfiles';
import { journalRestore, journalSnapshot, validEntry, type JournalEntry } from './journal';
import { begin, finish, next, pause, resume, tick } from './session';
import { planBrew } from './recipes';
import { tr } from './i18n';
import { snapshotSummary, keepRepeat, type BrewSnapshot } from './snapshot';
import vectors from '../../../shared/test-vectors/brew-snapshot.json';

vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en', units: 'metric', grinders: ['c40'], grinderDefault: null, grinder: 'c40' }, mine: { list: [] }, addMine: vi.fn(), storageStatus: {} }));
vi.mock('#lib/swiss.svelte.ts', () => ({ beans: { list: [] }, waters: { list: [] }, myGrinders: { list: [] }, swiss: { last: null }, brew: { s: null }, startBrew: vi.fn(), isFavorite: () => false, toggleFavorite: vi.fn(), journal: { list: [] }, removeJournalEntry: vi.fn(), saveJournalEntry: vi.fn(), recommendationEvent: vi.fn() }));
vi.mock('$app/state', () => ({ page: { url: new URL('http://localhost/recipe') } }));
vi.mock('#lib/community.svelte.ts', () => ({ community: { list: [] } }));
const recipe = recipes.find(r => r.method === 'espresso')!;
const entry = journalSnapshot(recipe, 2, 36, 'manual', 123, 'journal-test', grinders[0]);
const filterEntry = journalSnapshot(recipes.find(r => r.method === 'v60')!, 16, 220, 'manual', 123, 'journal-filter', grinders[0]);

for (const lang of ['en', 'pl'] as const) it(`shows a single espresso yield in the list and detail (${lang})`, () => {
  settings.lang = lang;
  journal.list = [entry];
  const label = lang === 'en' ? 'Yield' : 'Uzysk';
  const detail = render(JournalDetails, { props: { entry, available: true } }).body;
  expect(detail.match(new RegExp(label, 'g'))).toHaveLength(1);
  expect(detail).not.toContain(lang === 'en' ? 'Water in' : 'Woda');
  expect(detail).not.toContain(lang === 'en' ? 'Beverage' : 'Napój');
  expect(render(JournalList).body).toContain(`${label} 36 g`);
  const filter = journalSnapshot(recipes.find(r => r.method === 'v60')!, 16, 220, 'manual', 123);
  const body = render(JournalDetails, { props: { entry: filter, available: true } }).body;
  expect(body).toContain(lang === 'en' ? 'Beverage' : 'Napój');
});

it('keeps the snapshot grinder despite current settings, and never estimates settings for unknown grinders', () => {
  settings.lang = 'en';
  settings.grinder = grinders[1].id;
  const known = render(JournalDetails, { props: { entry, available: true } }).body;
  expect(known).toContain(grinders[0].name);
  for (const grinderId of [null, 'removed']) {
    const unknown = { ...entry, grinderId, grinderName: null };
    const body = render(JournalDetails, { props: { entry: unknown, available: true } }).body;
    expect(body).toContain('Unknown grinder');
    expect(body).toContain('µm');
    expect(body).not.toContain(grinders[1].name);
    expect(render(JournalForm, { props: { entry: unknown, onclose() {} } }).body).not.toContain('class="suggestions"');
    expect(render(JournalDetails, { props: { entry: { ...unknown, grinderName: 'Old grinder' }, available: true } }).body).toContain('Old grinder');
  }
  expect(validEntry({ ...entry, grinderId: 123 })).toBe(false);
  expect(validEntry({ ...entry, grinderName: 123 })).toBe(false);
});

it('records rounded running seconds, excluding pauses and skipped plan time, at both finish paths', () => {
  const r = recipes.find(r => r.method === 'v60')!;
  let s = { ...begin(r, 1000, 'test'), journal: journalSnapshot(r, 16, 220, 'session', 1000) };
  s = pause(s, 2600) as typeof s;
  s = resume(s, 12600) as typeof s;
  s = next(s, 13000).s as typeof s;
  const done = finish(s, 14600);
  expect(done.journal?.actualSec).toBe(4);
  expect(done.journal?.timeSec).toBe(r.timeSec);
  expect(finish(done, 99999).journal?.actualSec).toBe(4);
  expect(tick(s, 10_000_000).s.journal?.actualSec) // the 30 min overtime auto-stop records the planned time.toBe(Math.round((r.timeSec * 1000 - s.skip) / 1000));
  expect(entry.actualSec).toBeNull();
  settings.lang = 'pl';
  const body = render(JournalDetails, { props: { entry: { ...entry, actualSec: 192, timeSec: 210 }, available: true } }).body;
  expect(body).toContain('Czas');
  expect(body).toMatch(/3:12.*plan 3:30/);
  expect(render(JournalDetails, { props: { entry, available: true } }).body).toContain('Plan');
});

it('restores dose, exact ratio and grinder through the recipe restore shape, including an unowned grinder', () => {
  const original = recipes.find(r => r.method === 'v60')!;
  const saved = { ...journalSnapshot(original, 17.12345, 300, 'manual', 123, 'restore', grinders[1]), dose: 21.3 };
  const restore = journalRestore(saved);
  const plan = planBrew(original, restore.mode, restore.value, restore.ratio, 2);
  expect(plan.ok).toBe(true);
  expect(plan.res.dose).toBe(21.3);
  expect(restore.ratio).toBe(17.12345);
  expect(restore.grinderId).toBe(grinders[1].id);
  expect(journalRestore({ ...saved, grinderId: 'removed' }).grinderId).toBeNull();
  // A legacy entry (no start snapshot) rebuilds from the current recipe, disclosed; without the recipe it cannot (FIX-006).
  const body = render(JournalDetails, { props: { entry: saved, available: true } }).body;
  expect(body).toContain(tr(settings.lang, 'rebuildRecipe'));
  expect(body).toContain(tr(settings.lang, 'legacyRepeat'));
  const gone = render(JournalDetails, { props: { entry: saved, available: false } }).body;
  expect(gone).toContain('disabled');
  expect(gone).toContain(tr(settings.lang, 'legacyGone'));
  // With a snapshot Repeat needs no recipe at all.
  const s = vectors.snapshots.roundedWater as unknown as BrewSnapshot;
  const exact = render(JournalDetails, { props: { entry: { ...saved, ...snapshotSummary(s), brewSnapshot: s }, available: false } }).body;
  expect(exact).toContain(tr(settings.lang, 'brewAgain'));
  expect(exact).not.toContain('disabled');
  expect(exact).not.toContain(tr(settings.lang, 'legacyRepeat'));
});

it('opens the recipe with journal values instead of Last or current grinder preferences', () => {
  const original = recipes.find(r => r.method === 'v60')!;
  const saved = { ...journalSnapshot(original, 17.11265, 300, 'manual', 123, 'repeat', grinders[1]), dose: 21.3 };
  journal.list = [saved];
  swiss.last = { recipeId: original.id, mode: 'dose', value: 99, ratio: 12, kasuya: null };
  settings.lang = 'en';
  settings.grinder = 'c40';
  page.url = new URL(`http://localhost/recipe?id=${original.id}&journal=repeat`);
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try {
    const body = render(RecipePage).body;
    expect(body).toContain('Coffee 21.3 g');
    expect(body).toContain('364 g');
    expect(body).toContain(grinders[1].name);
    expect(body).not.toContain(grinders[0].name + ':');
    expect(body).toContain('value="17.1"');
  } finally { vi.unstubAllGlobals(); }
});

for (const lang of ['en', 'pl'] as const) it(`renders taste suggestions, prior changes and actionable repeat in ${lang}`, () => {
  settings.lang = lang;
  const older = { ...entry, id: 'older', brewedAt: 1, taste: ['weak'] as const, ratio: 16 };
  const current = { ...entry, brewedAt: 2, taste: ['sour'] as const, grind: '22 clicks' };
  journal.list = [older, current] as unknown as typeof journal.list;
  const body = render(JournalDetails, { props: { entry: { ...current, taste: ['sour'] }, available: true } }).body;
  expect(body).toContain(lang === 'en' ? 'Next time' : 'Na następny raz');
  expect(body).toContain('22 clicks');
  expect(body).toContain(lang === 'en' ? 'Changes since last time' : 'Zmiany względem poprzedniego');
  expect(body).toContain(lang === 'en' ? 'Brew again with this change' : 'Powtórz z tą zmianą');
  for (const taste of [[], ['balanced']] as const) {
    const html = render(JournalDetails, { props: { entry: { ...entry, taste: [...taste] }, available: true } }).body;
    expect(html).not.toContain(lang === 'en' ? 'Brew again with this change' : 'Powtórz z tą zmianą');
    expect(html).toContain(lang === 'en' ? taste.length ? 'Repeat unchanged' : 'Add taste' : taste.length ? 'Powtórz bez zmian' : 'Dodaj smak');
  }
});

it('applies temperature and ratio changes to the restored recipe and displays grind hints', () => {
  const original = recipes.find(r => r.method === 'v60')!;
  const saved = { ...journalSnapshot(original, 16, 220, 'manual', 123, 'change'), tempC: 96, timeSec: 180, actualSec: 210 };
  settings.lang = 'en';
  page.url = new URL(`http://localhost/recipe?id=${original.id}&journal=change&change=1`);
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try {
    // 1.17.0: temperature only at the grind limit (R12); sour and slow is uneven flow (R6).
    journal.list = [{ ...saved, actualSec: 180, grinderId: 'c40', grind: '0 clicks', taste: ['sour'] }];
    expect(render(RecipePage).body).toContain('98 °C');
    journal.list = [{ ...saved, taste: ['weak'] }];
    expect(render(RecipePage).body).toContain('value="15"');
    journal.list = [{ ...saved, actualSec: 180, taste: ['sour'], grind: '22 clicks' }];
    expect(render(RecipePage).body).toContain('Grind 1 step finer');
  } finally { vi.unstubAllGlobals(); }
});

it('rounds visible repeated ratios without rounding the brew plan', () => {
  const saved = { ...entry, id: 'precise', dose: 22, water: 80, ratio: 80 / 22 };
  journal.list = [saved];
  settings.lang = 'en';
  page.url = new URL(`http://localhost/recipe?id=${recipe.id}&journal=precise`);
  expect(render(JournalList).body).toContain('1:3.6');
  expect(render(JournalDetails, { props: { entry: saved, available: true } }).body).toContain('1:3.6');
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try {
    const body = render(RecipePage).body;
    expect(body).toContain('value="3.6"');
    expect(body).toContain('80 g');
  } finally { vi.unstubAllGlobals(); }
});

for (const lang of ['en', 'pl'] as const) it(`shows the repeated grind target in the summary (${lang})`, () => {
  settings.lang = lang;
  // A filter brew: espresso sour is a yield change in 1.17.0 (R8).
  const saved = { ...filterEntry, id: 'target', grinderId: 'c40', grind: lang === 'pl' ? '20 klików' : '20 clicks', taste: ['sour'] as ['sour'] };
  journal.list = [saved];
  page.url = new URL(`http://localhost/recipe?id=${filterEntry.recipeId}&journal=target&change=1`);
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try {
    const body = render(RecipePage).body;
    expect(body).toContain(lang === 'pl' ? 'Cel: 19 klików · było 20 klików' : 'Target: 19 clicks · was 20 clicks');
    expect(body).not.toContain('C40: 7–10');
  } finally { vi.unstubAllGlobals(); }
});

for (const grinder of grinders.filter(g => g.firstUm != null)) it(`shows a dial target for ${grinder.id}`, async () => {
  const { grindLabel } = await import('./brew');
  settings.lang = 'en';
  const { grindNotch } = await import('./insight');
  const saved = { ...filterEntry, id: 'dial-target', grinderId: grinder.id, grind: grindLabel(5, grinder), taste: ['sour'] as ['sour'] };
  journal.list = [saved];
  page.url = new URL(`http://localhost/recipe?id=${filterEntry.recipeId}&journal=dial-target&change=1`);
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try { expect(render(RecipePage).body).toContain(`Target: ${grindLabel(5 - grindNotch(saved), grinder)} ${grinder.unit.en} · was ${saved.grind}`); }
  finally { vi.unstubAllGlobals(); }
});

// FIX-006: an exact Repeat renders the stored brew, from the journal and from session completion, with no recipe in any list.
for (const from of ['journal', 'session'] as const) it(`repeats the 251 g snapshot exactly from the ${from} without the recipe`, () => {
  const w = structuredClone(vectors.snapshots.roundedWater) as unknown as BrewSnapshot;
  const saved = { ...structuredClone(vectors.journalBase), ...snapshotSummary(w), brewSnapshot: w, grind: '24 clicks', bean: 'Corrected' } as any;
  journal.list = [saved];
  swiss.last = { recipeId: 'other', mode: 'dose', value: 30, ratio: null, kasuya: null };
  settings.lang = 'en';
  if (from === 'session') keepRepeat(w);
  page.url = new URL(`http://localhost/recipe?id=mine-water&${from === 'journal' ? 'journal=journal-fixture' : 'repeat=1'}`);
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try {
    const body = render(RecipePage).body.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ');
    expect(body).toContain('251 g');
    expect(body).not.toContain('252 g');
    expect(body).toContain('Coffee 15.1 g');
    expect(body).toContain('Beverage ≈ 221 g');
    expect(body).toContain('Kenya at start (unavailable)');
    expect(body).toContain('20 clicks'); // the start setting, not the edited observation
    expect(body).not.toContain('24 clicks');
    expect(body).not.toContain('404');
  } finally { vi.unstubAllGlobals(); }
});
// Codex 1.15.0 #1: session-completion Repeat preselects the session's water, like journal Repeat, not the remembered preference.
for (const from of ['journal', 'session'] as const) it(`Repeat from the ${from} preselects the brew's water over the preference`, () => {
  const w = structuredClone(vectors.snapshots.roundedWater) as unknown as BrewSnapshot;
  const [a, b] = [waterRecipes[1], waterRecipes[0]];
  const ws = waterSnapshot(a)!;
  journal.list = [{ ...structuredClone(vectors.journalBase), ...snapshotSummary(w), brewSnapshot: w, waterSnapshot: ws } as any];
  Object.assign(settings, { lang: 'en', water: true, brewWater: b.id });
  if (from === 'session') keepRepeat(w, ws);
  page.url = new URL(`http://localhost/recipe?id=mine-water&${from === 'journal' ? 'journal=journal-fixture' : 'repeat=1'}`);
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try {
    const body = render(RecipePage).body;
    expect(body).toMatch(new RegExp(`<option value="${a.id}"[^>]*selected`));
    expect(body).not.toMatch(new RegExp(`<option value="${b.id}"[^>]*selected`));
  } finally { vi.unstubAllGlobals(); Object.assign(settings, { water: undefined, brewWater: undefined }); }
});
it('keeps a missing grinder and a finished bean of a snapshot, marked unavailable', () => {
  const h = structuredClone(vectors.snapshots.hybrid) as unknown as BrewSnapshot;
  journal.list = [{ ...structuredClone(vectors.journalBase), ...snapshotSummary(h), id: 'hyb', brewSnapshot: h } as any];
  settings.lang = 'en';
  page.url = new URL('http://localhost/recipe?id=mine-hybrid&journal=hyb');
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try {
    const body = render(RecipePage).body.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ');
    expect(body).toContain('Old grinder (unavailable)');
    expect(body).toContain('Finished coffee');
    expect(body).toContain('fine, one mark back');
    expect(body).toContain('280 g');
  } finally { vi.unstubAllGlobals(); }
});

// Codex 1.12.2 #3: with one owned grinder, a snapshot that recorded another grinder still offers the substitution.
for (const [name, shown] of [['hybrid', true], ['roundedWater', false]] as const) it(`offers the grinder picker in a ${name} snapshot preview: ${shown}`, () => {
  const s = structuredClone(vectors.snapshots[name]) as unknown as BrewSnapshot;
  journal.list = [{ ...structuredClone(vectors.journalBase), ...snapshotSummary(s), id: 'pick', brewSnapshot: s } as any];
  settings.lang = 'en';
  settings.grinders = ['c40'];
  page.url = new URL(`http://localhost/recipe?id=${s.recipe.id}&journal=pick`);
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  try {
    const body = render(RecipePage).body;
    expect(body.includes('grinder-picker')).toBe(shown);
    if (shown) expect(body).toMatch(/<option value="c40"[^>]*>Comandante C40<\/option>/);
  } finally { vi.unstubAllGlobals(); }
});

// 1.17.0: one Repeat. The plain Repeat button (here a legacy entry: Rebuild) shows only while the card does not offer "Repeat unchanged".
it('shows one repeat action: the card when it offers one, else the plain button', () => {
  settings.lang = 'en';
  const tasted = { ...filterEntry, taste: ['sour'] as JournalEntry['taste'] };
  journal.list = [tasted];
  const withCard = render(JournalDetails, { props: { entry: tasted, available: true } }).body;
  expect(withCard).toContain('Repeat unchanged');
  expect(withCard).not.toContain('Rebuild from current recipe');
  journal.list = [filterEntry];
  const noTaste = render(JournalDetails, { props: { entry: filterEntry, available: true } }).body;
  expect(noTaste).toContain('Add taste');
  expect(noTaste).not.toContain('Repeat unchanged');
  expect(noTaste).toMatch(/<button[^>]*>Rebuild from current recipe<\/button>/);
});
