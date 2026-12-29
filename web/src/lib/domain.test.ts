import { describe, expect, it } from 'vitest';
import brewV from '../../../shared/test-vectors/brew.json';
import waterV from '../../../shared/test-vectors/water.json';
import { brewCup, kasuya, calc, scale } from './brew';
import { concentrate, direct, ppmToDh, ppmToGpg, saltPerLitre } from './water';
import { methods, recipes, grinders, waterRecipes } from './data';
import { grinderErrors } from './grinder';

describe('brew vectors', () => {
  it.each(brewV.kasuya)('4:6 $balance/$strength/$roast', c => {
    const r = kasuya(recipes.find(r => r.id === 'v60-kasuya-46')!, c.balance, c.strength, c.roast);
    expect(r.steps.filter(s => s.to != null).map(s => s.to)).toEqual(c.expect.targets);
    expect(r.steps.map(s => s.at)).toEqual(c.expect.at);
    expect(r.timeSec).toBe(c.expect.timeSec);
    expect(r.tempC).toBe(c.roast);
  });
  it.each(brewV.calc)('calc $mode $value', (c) => {
    expect(calc(c.mode as 'dose', c.value, c.ratio, c.absorption)).toEqual(c.expect);
  });
  it.each(brewV.scale)('scale $recipe', (c) => {
    const s = scale(recipes.find((r) => r.id === c.recipe)!, c.dose);
    expect(s.water).toBe(c.expect.water);
    if ('ice' in c.expect) expect(s.ice).toBe(c.expect.ice);
    expect(s.steps.map((x) => x.to ?? null)).toEqual(c.expect.stepsTo);
  });
});

describe('water vectors', () => {
  it.each(waterV.concentrate)('concentrate $gh/$kh $liters L', (c) => {
    const r = concentrate(c.gh, c.kh, c.liters);
    for (const [k, v] of Object.entries(c.expect)) expect(r[k as keyof typeof r]).toBeCloseTo(v, 4);
  });
  it.each(waterV.direct)('direct $gh/$kh $liters L', (c) => {
    const r = direct(c.gh, c.kh, c.liters);
    expect(r.mgso4G).toBeCloseTo(c.expect.mgso4G, 4);
    expect(r.nahco3G).toBeCloseTo(c.expect.nahco3G, 4);
  });
  it('salt per litre', () => {
    expect(saltPerLitre.nahco3).toBeCloseTo(waterV.concentrateSalt[0].expect.nahco3GPerL, 4);
    expect(saltPerLitre.mgso4).toBeCloseTo(waterV.concentrateSalt[0].expect.mgso4GPerL, 4);
  });
  it('units', () => {
    expect(ppmToDh(100)).toBeCloseTo(waterV.units[0].expect.dh, 3);
    expect(ppmToGpg(100)).toBeCloseTo(waterV.units[0].expect.gpg, 3);
  });
});

describe('data integrity', () => {
  it('matches the default 4:6 light-roast temperature', () => {
    const base = recipes.find(r => r.id === 'v60-kasuya-46')!;
    expect(base.tempC).toBe(kasuya(base, 60, 3, 93).tempC);
  });
  it('gives every sourced recipe a source URL', () => {
    for (const recipe of recipes.filter(r => !['generic', 'experimental'].includes(r.verification ?? ''))) {
      expect(recipe.source.url.trim(), recipe.id).not.toBe('');
    }
  });
  it('ids unique, methods exist, steps ordered, last pour = water', () => {
    expect(new Set(recipes.map((r) => r.id)).size).toBe(recipes.length);
    for (const r of recipes) {
      expect(methods.some((m) => m.id === r.method), r.id).toBe(true);
      const ats = r.steps.map((s) => s.at);
      expect(ats, r.id).toEqual([...ats].sort((a, b) => a - b));
      const tos = r.steps.flatMap((s) => (s.to === undefined ? [] : [s.to]));
      expect(tos, r.id).toEqual([...tos].sort((a, b) => a - b));
      expect(tos.at(-1), r.id).toBe(r.water);
      expect(r.name.pl && r.name.en, r.id).toBeTruthy();
    }
    for (const m of methods) expect(m.icon, m.id).toMatch(/^M[\d\sMLHVCSQTAZmlhvcsqtaz.,-]+$/);
    expect(grinders.length).toBeGreaterThan(0);
    expect(new Set(grinders.map(g => g.id)).size).toBe(grinders.length);
    expect(grinders.every(g => g.unit.pl && g.unit.en)).toBe(true);
    for (const g of grinders) {
      expect(grinderErrors(g), g.id).toEqual({ layer: null, errors: [] }); // Grinder Lab validGrinder on every catalog entry
      if (g.subLabels) expect(g.subLabels[0], g.id).toBe('');
    }
    expect(grinders.filter(g => g.id.startsWith('fellow-')).map(g => g.id)).toEqual(['fellow-ode1', 'fellow-ode2', 'fellow-opus']);
    expect(grinders[0].id).toBe('c40'); // default grinder stays first
    expect(waterRecipes[0].id).toBe('holy-water'); // default water: the app creator's pick
  });
});


describe('saved recipe provenance', () => {
  it.each([true, false])('preserves verified=%s and source when scaling a copy', (verified) => {
    const original = { ...recipes[0], verified };
    const copy = { ...scale(original, original.dose * 2), id: 'mine-copy' };
    expect(copy.verified).toBe(verified);
    expect(copy.source).toEqual(original.source);
  });
});

import validation from '../../../shared/test-vectors/validation.json';
import { validBrew, scaleTo } from './brew';
import { validWater } from './water';
import { validRecipe, importRecipes } from './recipes';
describe('validation and portable recipes', () => {
  it.each(validation.brew)('brew $value $ratio', v => expect(validBrew(v.value, v.ratio, v.absorption)).toBe(v.valid));
  it.each(validation.water)('water $gh $kh', v => expect(validWater(v.gh, v.kh, v.liters, v.direct)).toBe(v.valid));
  it('rejects non-finite inputs', () => {
    expect(validBrew(NaN, 16, 2)).toBe(false);
    expect(validWater(68, 40, Infinity, true)).toBe(false);
  });
  it('keeps zero rounded water finite', () => {
    expect(scaleTo(recipes[0], { dose: 0.00001, water: 0, beverage: 0 }).steps.every(s => s.to === undefined || Number.isFinite(s.to))).toBe(true);
  });
  it('validates catalog and rejects malformed recipes', () => {
    expect(recipes.every(validRecipe)).toBe(true);
    expect(validRecipe({ ...recipes[0], method: 'unknown' })).toBe(false);
    expect(() => importRecipes('{', [])).toThrow();
    expect(() => importRecipes(JSON.stringify({version: 1, recipes: [{}]}), [])).toThrow();
  });
  it('renames imports that reuse a catalog id', () => {
    const r = { ...recipes[0], dose: recipes[0].dose + 1, name: { pl: 'x', en: 'x' } };
    const [imported] = importRecipes(JSON.stringify({ version: 1, recipes: [r] }), []);
    expect(imported.id).not.toBe(recipes[0].id);
    expect(imported.id.startsWith('mine-')).toBe(true);
  });
  it('round trips, deduplicates and resolves conflicts without changing provenance', () => {
    const r = {...recipes[0], verified: false};
    const raw = JSON.stringify({version: 1, recipes: [r]});
    const first = importRecipes(raw, []);
    expect(importRecipes(raw, first)).toEqual(first);
    const result = importRecipes(raw, [{...r, dose: r.dose + 1}]);
    expect(result).toHaveLength(2);
    expect(result[1].id).not.toBe(r.id);
    expect(result[1].verified).toBe(false);
    expect(result[1].source).toEqual(r.source);
  });
});


import communityFile from '../../../shared/community/recipes.json';
import { parseCommunity, suggestUrl, reportUrl } from './community';
import { parseForm, toRecipe } from '../../../scripts/community/issue-to-recipe.mjs';
describe('community recipes', () => {
  it('every entry in shared/community/recipes.json is valid, community-prefixed and unique', () => {
    expect(parseCommunity(communityFile)).toHaveLength(communityFile.recipes.length);
  });
  it('drops invalid, catalog-shadowing and duplicate entries, and never trusts verified', () => {
    const ok = { ...recipes[0], id: 'community-x-1', verified: true };
    const list = parseCommunity({ version: 1, recipes: [ok, ok, { ...recipes[0] }, { id: 'community-bad' }] });
    expect(list.map(r => r.id)).toEqual(['community-x-1']);
    expect(list[0].verified).toBe(false);
    expect(() => parseCommunity({ recipes: [] })).toThrow();
    const evil = { ...recipes[0], id: 'community-evil-2', source: { ...recipes[0].source, url: 'javascript:alert(1)' } };
    expect(parseCommunity({ version: 1, recipes: [evil] })).toEqual([]);
    expect(validRecipe({ ...recipes[0], source: { ...recipes[0].source, url: 'intent://x' } })).toBe(false);
  });
  it('the report link prefills the recipe id', () => {
    expect(new URL(reportUrl({ ...recipes[0], id: 'community-x-1' })).searchParams.get('recipe_id')).toBe('community-x-1');
  });
  it('the suggest link round-trips through the issue form parser', () => {
    for (const r of recipes) {
      const q = new URL(suggestUrl(r)).searchParams;
      const labels: Record<string, string> = { method: 'Method', name_pl: 'Name (Polish)', name_en: 'Name (English)', dose: 'Coffee (g)', water: 'Water (g)', ice: 'Ice (g)', temp: 'Water temperature (°C)', grind: 'Grind range (µm)', time: 'Total time (m:ss)', steps: 'Steps', author: 'Recipe author', source: 'Source link' };
      const body = Object.entries(labels).map(([k, label]) => `### ${label}\n\n${q.get(k) || '_No response_'}`).join('\n\n');
      const { recipe, errors } = toRecipe(parseForm(body), 5, 'me');
      expect(errors, r.id).toEqual([]);
      expect([recipe.method, recipe.dose, recipe.water, recipe.timeSec, recipe.steps.length]).toEqual([r.method, r.dose, r.water, r.timeSec, r.steps.length]);
      expect(validRecipe(recipe)).toBe(true);
    }
  });
});

describe('cup mass and guided pours', () => {
  it('uses the concentrate target plus bypass in both directions', () => {
    const wac = recipes.find(r => r.id === 'aeropress-wac-2019')!;
    expect(brewCup(wac, 'dose', 30, 100 / 30, 2).beverage).toBe(180);
    expect(brewCup(wac, 'beverage', 180, 100 / 30, 2).dose).toBe(30);
    expect(scale(wac, 15).bypass).toBe(60);
    expect(validRecipe({...wac, bypass: -1})).toBe(false);
  });
  it('includes ice once and splits the last 60% independently', () => {
    const flash = recipes.find(r => r.id === 'iced-hedrick-flash')!;
    expect(brewCup(flash, 'beverage', 260, 12, 2).dose).toBe(20);
    const base = recipes.find(r => r.id === 'v60-kasuya-46')!;
    expect(kasuya(base, 50, 2, 93).steps.map(x => x.to)).toEqual([50,120,210,300,undefined]);
  });
});
