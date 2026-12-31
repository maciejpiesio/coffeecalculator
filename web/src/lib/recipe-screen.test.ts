import { beforeEach, expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import RecipeScreen from '../routes/recipe/+page.svelte';
import { recipes } from './data';
import { settings } from './settings.svelte';
import { page } from '$app/state';
import { beans, swiss } from './swiss.svelte';
import { fmtMass, fmtTemp, fmtTime } from './units';
import { tr } from './i18n';

vi.mock('$app/state', () => ({ page: { url: new URL('https://dial.test/recipe') } }));
vi.mock('$app/navigation', () => ({ goto: vi.fn() }));
vi.mock('$app/paths', () => ({ resolve: (p: string) => p }));
vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en', units: 'metric', grinders: ['c40'], grinder: 'c40', journal: false }, mine: { list: [] }, storageStatus: {} }));
vi.mock('#lib/community.svelte.ts', () => ({ community: { list: [] } }));
vi.mock('#lib/swiss.svelte.ts', () => ({ beans: { list: [] }, waters: { list: [] }, myGrinders: { list: [] }, swiss: { last: null }, brew: { s: null }, isFavorite: () => false, toggleFavorite: vi.fn(), startBrew: vi.fn(), journal: { list: [] } }));
vi.mock('#lib/sensory.ts', () => ({ feedback: vi.fn() }));

beforeEach(() => {
  vi.stubGlobal('document', { documentElement: {} });
  vi.stubGlobal('getComputedStyle', () => ({ fontSize: '16px' }));
  vi.stubGlobal('navigator', {});
  settings.lang = 'en';
  settings.units = 'metric';
  swiss.last = null;
  beans.list = [];
});
const screen = (id: string, last = false) => {
  page.url = new URL(`https://dial.test/recipe?id=${id}${last ? '&last' : ''}`);
  return render(RecipeScreen).body;
};

it('warns for inverted recipes only, before an enabled Start', () => {
  for (const recipe of recipes) {
    const body = screen(recipe.id);
    expect(body.includes(tr('en', 'invertedWarning')), recipe.id).toBe(!!recipe.inverted);
    if (recipe.inverted) {
      expect(body.indexOf(tr('en', 'invertedWarning'))).toBeLessThan(body.indexOf('Start brewing'));
      expect(body).toMatch(/<button class="primary[^"]*"[^>]*>/);
      expect(body).not.toMatch(/<button class="primary[^"]*"[^>]*disabled/);
    }
  }
});

it('shows scaled water or yield, temperature and time above the dial in both unit systems and languages', () => {
  for (const lang of ['pl', 'en'] as const) for (const units of ['metric', 'imperial'] as const) {
    settings.lang = lang;
    settings.units = units;
    for (const id of ['oxo-soup-hedrick', 'espresso-classic']) {
      const recipe = recipes.find(r => r.id === id)!;
      swiss.last = { recipeId: id, mode: 'dose', value: recipe.dose * 2, ratio: null, kasuya: null };
      const body = screen(id, true);
      const line = `${fmtMass(recipe.water * 2, units)} ${tr(lang, id.startsWith('espresso') ? 'yieldAmount' : 'waterAmount')} · ${fmtTemp(recipe.tempC, units)} · ${fmtTime(recipe.timeSec)}`;
      expect(body).toContain(line);
      expect(body.indexOf(line)).toBeLessThan(body.indexOf('class="dial'));
    }
  }
});

it('marks the cup dial as approximate and labels generic recipes as Dial starting points', () => {
  swiss.last = { recipeId: 'oxo-soup-hedrick', mode: 'beverage', value: 47, ratio: null, kasuya: null };
  expect(screen('oxo-soup-hedrick', true)).toMatch(/class="t-dial[^"]*"[^>]*>≈47</);
  expect(screen('espresso-classic')).toContain('Dial starting point');
  settings.lang = 'pl';
  expect(screen('espresso-classic')).toContain('Punkt startowy Dial');
});

it('hides the bean row without unfinished beans, and defaults to none when available', () => {
  const id = recipes[0].id;
  expect(screen(id)).not.toContain('aria-label="Bean"');
  beans.list = [{ id: 'bean-old', name: 'Old bag', finished: true }];
  expect(screen(id)).not.toContain('aria-label="Bean"');
  beans.list.push({ id: 'bean-active', name: 'Kenya' });
  const body = screen(id);
  expect(body).toContain('aria-label="Bean"');
  expect(body).toContain('Kenya');
  expect(body).toContain('None');
  expect(body).not.toContain('Old bag');
  expect(body).not.toContain('No rated brew');
});

it('restores 4:6 strength 1 and maps legacy strength 4 to Strong (3 pours)', () => {
  for (const strength of [1, 4]) {
    swiss.last = { recipeId: 'v60-kasuya-46', mode: 'dose', value: 20, ratio: null, kasuya: { balance: 60, strength, roast: 93 } };
    const body = screen('v60-kasuya-46', true);
    expect(body).toMatch(new RegExp('aria-pressed="true"[^>]*>' + (strength === 1 ? 'Light' : 'Strong') + '</button>'));
    expect(body).toContain('3:30');
  }
});
