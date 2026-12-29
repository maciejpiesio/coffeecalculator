// RECIPE-003/007: the source audit register (docs/roadmap/recipe-audit.json, not bundled) and the catalog stay in step. Offline only.
import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { recipes, methods, verificationOf } from './data';
import { scalingContext } from './brew';
import { importRecipes, planBrew } from './recipes';
import scaling from '../../../shared/test-vectors/scaling-policy.json';

type Src = { author?: string; title?: string; url?: string; evidence?: string };
type Entry = {
  scalingPolicy: string; id: string; auditedAt: string; auditor: string; verification: string; verified: boolean;
  source: Src; primarySource: Src; additionalSources: Src[];
  changes: { status: string }[]; textIssues: { status: string }[];
};
const doc = JSON.parse(readFileSync(new URL('../../../docs/roadmap/recipe-audit.json', import.meta.url), 'utf8')) as { recipes: Entry[] };
const reg = new Map(doc.recipes.map(e => [e.id, e]));
const GENERIC = 'Dial · Ogólny / generic';
const SEARCH = 'https://www.youtube.com/results?search_query=';
const STATUS = /^(applied\b|not applied: \S|no change\b)/;

describe('recipe audit register', () => {
  it('has one entry per catalog recipe, in catalog order, and no orphans', () => {
    expect(doc.recipes.map(e => e.id)).toEqual(recipes.map(r => r.id));
    expect(reg.size).toBe(doc.recipes.length);
  });

  it.each(recipes.map(r => [r.id, r] as const))('%s: data and register agree', (id, r) => {
    const e = reg.get(id)!;
    expect(e.auditedAt).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    expect(e.auditor.length).toBeGreaterThan(0);
    expect(e.verification).toBe(r.verification);
    expect(e.verified).toBe(r.verified);
    expect(r.scalingPolicy).toBe(e.scalingPolicy);
    expect(e.source).toEqual(r.source);
    for (const c of [...e.changes, ...e.textIssues]) expect(c.status).toMatch(STATUS);
  });

  it.each(recipes.filter(r => r.verified).map(r => [r.id, r] as const))('%s: verified only with a primary source that was read', (id, r) => {
    const e = reg.get(id)!;
    expect(r.verification).toBe('primary');
    expect(e.primarySource.url).toBeTruthy();
    expect(e.primarySource.evidence?.trim()).toBeTruthy();
    expect(e.primarySource.evidence).not.toMatch(/NOT ACCESSED/i);
  });

  it.each(recipes.map(r => [r.id, r] as const))('%s: the source url is empty, a YouTube search or listed in the register', (id, r) => {
    const url = r.source.url ?? '';
    if (!url || url.startsWith(SEARCH)) return;
    const e = reg.get(id)!;
    expect([e.primarySource, ...e.additionalSources].map(s => s.url)).toContain(url);
  });

  it('generic recipes use the generic author', () => {
    for (const r of recipes.filter(r => r.verification === 'generic')) expect(r.source.author, r.id).toBe(GENERIC);
  });

  it('a skipped change must give its reason', () => {
    expect('not applied:').not.toMatch(STATUS);
    expect('not applied: no source').toMatch(STATUS);
  });
});

for (const c of scaling.cases) it(c.name, () => {
  const base = { ...recipes.find(r => r.id === c.id)!, ...c.patch } as typeof recipes[number];
  expect(scalingContext(base, c.dose, c.water)).toBe(c.expected);
  const method = methods.find(m => m.id === base.method)!;
  const plan = planBrew(base, 'dose', c.dose, c.water / c.dose, method.absorption);
  expect(plan.ok).toBe(true);
  expect(plan.scalingContext).toBe(c.expected);
  expect(plan.recipe.steps.map(s => s.at)).toEqual(base.steps.map(s => s.at));
});
it('unknown verification loads as unverified, with unknown fields dropped', () => {
  const base = recipes[0];
  const [got] = importRecipes(JSON.stringify({version: 1, recipes: [{...base, verification: 'future', extra: 1}]}), []);
  expect(got.verification).toBe('unverified');
  expect(got).not.toHaveProperty('extra');
  expect(verificationOf(got)).toBe('unverified');
  expect(verificationOf({...got, id: 'community-example'})).toBe('community');
});
it('applies the core and experimental decisions', () => {
  for (const id of ['iced-hedrick-flash', 'v60-rao-updated', 'clever-hoffmann', 'aeropress-hoffmann-espresso', 'switch-chronicler'])
    expect(recipes.find(r => r.id === id)?.verification, id).toBe('verified-core');
  expect(recipes.find(r => r.id === 'espresso-sprover')?.verification).toBe('experimental');
});
