// shared/schema (roadmap PR 05): every shipped file and every file the apps write matches its JSON Schema.
// The validator below implements exactly the subset documented in shared/schema/README.md and refuses any other keyword,
// so a schema cannot rely on a rule nothing checks.
import { describe, expect, it } from 'vitest';
import { readdirSync, readFileSync } from 'node:fs';
import { kasuya } from './brew';
import { recipes } from './data';
import { journalSnapshot } from './journal';
import { exportRecipes, importRecipes } from './recipes';
import { suggestUrl } from './community';
import { parseForm, toRecipe } from '../../../scripts/community/issue-to-recipe.mjs';

const DIR = new URL('../../../shared/', import.meta.url);
const read = (path: string) => JSON.parse(readFileSync(new URL(path, DIR), 'utf8'));
const schemas: Record<string, any> = Object.fromEntries(
  readdirSync(new URL('schema/', DIR)).filter(f => f.endsWith('.json')).map(f => [f, read('schema/' + f)]));

const KEYWORDS = new Set(['$schema', '$id', '$comment', '$defs', '$ref', 'title', 'description', 'type', 'properties', 'required',
  'additionalProperties', 'items', 'enum', 'const', 'anyOf', 'minimum', 'exclusiveMinimum', 'minItems', 'maxItems', 'minLength', 'pattern']);

function typeOf(v: unknown) {
  if (v === null) return 'null';
  if (Array.isArray(v)) return 'array';
  if (typeof v === 'number') return Number.isInteger(v) ? 'integer' : 'number';
  return typeof v;
}
function resolve(ref: string, file: string): [any, string] {
  const [path, pointer] = ref.split('#');
  const target = path || file;
  let node = schemas[target];
  if (!node) throw Error('unknown schema ' + target);
  for (const part of (pointer ?? '').split('/').filter(Boolean)) node = node[part];
  if (!node) throw Error('bad $ref ' + ref + ' in ' + file);
  return [node, target];
}
/** Errors as "path: message"; empty when the value matches. */
export function validate(schema: any, value: unknown, file: string, path = '$'): string[] {
  for (const k of Object.keys(schema)) if (!KEYWORDS.has(k)) return [`${file}: unsupported keyword ${k}`];
  if (schema.$ref) { const [s, f] = resolve(schema.$ref, file); const e = validate(s, value, f, path); if (e.length) return e; }
  const errs: string[] = [];
  const t = typeOf(value);
  if (schema.type) {
    const types = [schema.type].flat();
    if (!types.includes(t) && !(t === 'integer' && types.includes('number'))) return [`${path}: expected ${types.join('|')}, got ${t}`];
  }
  if ('const' in schema && value !== schema.const) errs.push(`${path}: expected ${JSON.stringify(schema.const)}`);
  if (schema.enum && !schema.enum.includes(value)) errs.push(`${path}: not one of ${JSON.stringify(schema.enum)}`);
  if (schema.anyOf && !schema.anyOf.some((s: any) => validate(s, value, file, path).length === 0)) errs.push(`${path}: matches no anyOf branch`);
  if (typeof value === 'number') {
    if (schema.minimum != null && !(value >= schema.minimum)) errs.push(`${path}: below ${schema.minimum}`);
    if (schema.exclusiveMinimum != null && !(value > schema.exclusiveMinimum)) errs.push(`${path}: not above ${schema.exclusiveMinimum}`);
  }
  if (typeof value === 'string') {
    if (schema.minLength != null && value.length < schema.minLength) errs.push(`${path}: shorter than ${schema.minLength}`);
    if (schema.pattern && !new RegExp(schema.pattern, 'u').test(value)) errs.push(`${path}: does not match ${schema.pattern}`);
  }
  if (Array.isArray(value)) {
    if (schema.minItems != null && value.length < schema.minItems) errs.push(`${path}: fewer than ${schema.minItems} items`);
    if (schema.maxItems != null && value.length > schema.maxItems) errs.push(`${path}: more than ${schema.maxItems} items`);
    if (schema.items) value.forEach((v, i) => errs.push(...validate(schema.items, v, file, `${path}[${i}]`)));
  }
  if (t === 'object') {
    const o = value as Record<string, unknown>;
    for (const k of schema.required ?? []) if (!(k in o)) errs.push(`${path}.${k}: required`);
    for (const [k, v] of Object.entries(o)) {
      if (schema.properties?.[k]) errs.push(...validate(schema.properties[k], v, file, `${path}.${k}`));
      else if (schema.additionalProperties === false) errs.push(`${path}.${k}: unknown field`);
    }
  }
  return errs;
}
const check = (file: string, value: unknown, def?: string) =>
  validate(def ? schemas[file].$defs[def] : schemas[file], value, file);

describe('schema subset', () => {
  it('every schema uses only the documented keywords and resolves every $ref', () => {
    const walk = (node: any, file: string): void => {
      if (Array.isArray(node)) return node.forEach(n => walk(n, file));
      if (!node || typeof node !== 'object') return;
      for (const [k, v] of Object.entries(node)) {
        if (k === 'properties' || k === '$defs') { Object.values(v as object).forEach(n => walk(n, file)); continue; }
        if (k === 'enum' || k === 'const' || k === 'required') continue;
        expect(KEYWORDS.has(k), `${file}: ${k}`).toBe(true);
        if (k === '$ref') expect(() => resolve(v as string, file)).not.toThrow();
        walk(v, file);
      }
    };
    for (const [file, s] of Object.entries(schemas)) {
      expect(s.$schema, file).toBe('https://json-schema.org/draft/2020-12/schema');
      expect(s.$id, file).toBe('https://raw.githubusercontent.com/maciejpiesio/coffeecalculator/main/shared/schema/' + file);
      walk(s, file);
    }
  });
  it('the validator catches what the schemas promise', () => {
    const r = recipes[0];
    expect(check('recipe.schema.json', { ...r, extra: 1 })).toEqual(['$.extra: unknown field']);
    expect(check('recipe.schema.json', { ...r, dose: 0 })).toEqual(['$.dose: not above 0']);
    expect(check('recipe.schema.json', { ...r, steps: [{ at: 1.5, text: r.name }] })).toEqual(['$.steps[0].at: expected integer, got number']);
    expect(check('recipe.schema.json', { ...r, steps: [{ ...r.steps[0], valve: 'half' }] })[0]).toMatch(/valve: not one of/);
    expect(check('recipe.schema.json', { ...r, name: { pl: 'x' } })).toEqual(['$.name.en: required']);
    expect(check('recipe.schema.json', { ...r, ice: null, bypass: null })).toEqual([]);
    expect(check('recipe-file.schema.json', { version: 2, recipes: [] })).toEqual(['$.version: expected 1']);
  });
});

describe('shipped data matches its schema', () => {
  it.each([
    ['data/methods.json', 'methods.schema.json'],
    ['data/grinders.json', 'grinders.schema.json'],
    ['data/water.json', 'water.schema.json'],
    ['community/recipes.json', 'recipe-file.schema.json']
  ])('%s', (data, schema) => {
    expect(check(schema, read(data))).toEqual([]);
  });
});

describe('files the apps write match their schema', () => {
  it('export (web and Android style), 4:6 variants and an imported file', () => {
    const own = recipes.map(r => ({ ...r, id: 'mine-' + r.id }));
    expect(check('recipe-file.schema.json', { version: 1, recipes: own })).toEqual([]);
    const android = own.map(r => ({ ice: null, verification: null, submittedBy: null, bypass: null, targetYield: null, minDose: null, maxDose: null, maxWater: null, ...r,
      steps: r.steps.map(s => ({ to: null, tempC: null, valve: null, durationSec: null, ...s })) }));
    expect(check('recipe-file.schema.json', { version: 1, recipes: android })).toEqual([]);
    expect(check('recipe-file.schema.json', { version: 1, recipes: importRecipes(JSON.stringify({ version: 1, recipes: android }), []) })).toEqual([]);
    const k = recipes.find(r => r.id === 'v60-kasuya-46')!;
    for (const b of [50, 60, 70]) for (const s of [1, 2, 3]) expect(check('recipe.schema.json', kasuya(k, b, s, 88))).toEqual([]);
  });
  it('the community bot: every catalog recipe sent through the suggest link', () => {
    const labels: Record<string, string> = { method: 'Method', name_pl: 'Name (Polish)', name_en: 'Name (English)', dose: 'Coffee (g)', water: 'Water (g)', ice: 'Ice (g)', temp: 'Water temperature (°C)', grind: 'Grind range (µm)', time: 'Total time (m:ss)', steps: 'Steps', author: 'Recipe author', source: 'Source link', recipe_json: 'Recipe data (JSON)' };
    const sent = recipes.map(r => {
      const q = new URL(suggestUrl(r)).searchParams;
      const { recipe, errors } = toRecipe(parseForm(Object.entries(labels).map(([k, l]) => `### ${l}\n\n${q.get(k) || '_No response_'}`).join('\n\n')), 5, 'submitter');
      expect(errors, r.id).toEqual([]);
      return recipe;
    });
    expect(check('recipe-file.schema.json', { version: 1, recipes: sent })).toEqual([]);
  });
  it('journal snapshots and the export containing them', () => {
    const journal = recipes.map(r => ({ ...journalSnapshot(r, r.water / r.dose, 220, 'manual', 123), grind: '23 clicks' }));
    for (const entry of journal) expect(check('journal.schema.json', entry)).toEqual([]);
    expect(check('recipe-file.schema.json', JSON.parse(exportRecipes([], journal)))).toEqual([]);
    const beans = [{ id: 'bean-schema', name: 'Kenya', roast: 'light' as const, roastedOn: '2026-12-01', finished: false }];
    expect(check('bean.schema.json', beans[0])).toEqual([]);
    const withBean = { ...journal[0], beanId: beans[0].id, bean: beans[0].name, taste: ['balanced'] as const };
    expect(check('journal.schema.json', withBean)).toEqual([]);
    expect(check('recipe-file.schema.json', JSON.parse(exportRecipes([], [{ ...withBean, taste: ['balanced'] }], beans)))).toEqual([]);
    expect(check('journal.schema.json', { ...journal[0], bean: null, grind: null, note: null, rating: null })).toEqual([]);
  });
  it('revision 2 beans as written (stock, every event kind, image) and an export with images in both forms', () => {
    const bean = {
      id: 'bean-r2', name: 'Kenya Kiambu', region: 'Kiambu', producer: 'Kamundu', variety: 'SL28', flavorNotes: ['porzeczka'], notes: 'n',
      purchasedOn: '2026-12-14', openedOn: '2026-12-15', price: 64.9, currency: 'PLN', archived: false,
      image: { id: 'img-1', type: 'image/png' as const, bytes: 3, width: 1, height: 1 },
      stock: { since: 1, grams: 250, events: [
        { id: 'ev-1', at: 2, kind: 'adjust' as const, grams: -1.5 }, { id: 'ev-2', at: 3, kind: 'waste' as const, grams: 2, note: 'purge' },
        { id: 'ev-3', at: 4, kind: 'bag' as const, grams: 1000, roastedOn: '2026-12-20', price: 180, currency: 'EUR' },
        { id: 'ev-4', at: 5, kind: 'skip' as const, entryId: 'journal-1' }, { id: 'ev-5', at: 6, kind: 'undo' as const, target: 'ev-2' }] }
    };
    expect(check('bean.schema.json', bean)).toEqual([]);
    const without = JSON.parse(exportRecipes([], [], [bean]));
    expect(without.images).toEqual({ included: false });
    expect(check('recipe-file.schema.json', without)).toEqual([]);
    const withImages = JSON.parse(exportRecipes([], [], [bean], { included: true, items: [{ id: 'img-1', type: 'image/png', bytes: 3, data: 'AAEC' }] }));
    expect(check('recipe-file.schema.json', withImages)).toEqual([]);
    expect(JSON.parse(exportRecipes([], [], [{ id: 'b', name: 'x' }])).images).toBeUndefined();
  });
  it('brew snapshots: every vector at the schema layer (semantic rejections pass the schema), and written entries', () => {
    const v = read('test-vectors/brew-snapshot.json');
    const patch = (value: any, set: Record<string, unknown> = {}, remove: string[] = []) => {
      const o = structuredClone(value);
      const at = (p: string, fn: (parent: any, key: string) => void) => { const parts = p.slice(1).split('/'); let x = o; for (const k of parts.slice(0, -1)) x = x[k]; fn(x, parts.at(-1)!); };
      for (const [p, x] of Object.entries(set)) at(p, (parent, k) => { parent[k] = structuredClone(x); });
      for (const p of remove) at(p, (parent, k) => { delete parent[k]; });
      return o;
    };
    for (const c of v.validation) {
      const errs = check('brew-snapshot.schema.json', patch(v.snapshots[c.snapshot], c.set, c.remove));
      expect(errs.length === 0, c.name).toBe(c.valid || c.layer === 'semantic');
    }
    for (const name of Object.keys(v.snapshots)) {
      const s = v.snapshots[name];
      const entry = { ...v.journalBase, recipeId: s.recipe.id, recipeName: s.recipe.name, method: s.recipe.method, dose: s.recipe.dose, water: s.recipe.water,
        ratio: s.ratio, cup: s.cup, tempC: s.recipe.tempC, grindUm: s.recipe.grindUm, timeSec: s.recipe.timeSec, brewSnapshot: s };
      expect(check('journal.schema.json', entry), name).toEqual([]);
      expect(check('recipe-file.schema.json', JSON.parse(exportRecipes([], [entry]))), name).toEqual([]);
    }
  });
  it('favourites and last configuration', () => {
    expect(check('config.schema.json', { v: 1, favorites: ['a'], last: { recipeId: 'v60-hoffmann-ultimate', mode: 'dose', value: 15, ratio: null, kasuya: null } })).toEqual([]);
    expect(check('config.schema.json', { v: 1, favorites: [], last: { recipeId: 'v60-kasuya-46', mode: 'beverage', value: 250, ratio: 16.25, kasuya: { balance: 60, strength: 3, roast: 88 } } })).toEqual([]);
    expect(check('config.schema.json', { v: 1, favorites: [], last: { recipeId: 'x', mode: 'cup', value: 1 } })).toEqual(['$.last: matches no anyOf branch']);
  });
  it('Wear messages', () => {
    expect(check('wear.schema.json', { status: 'running', title: 'V60', step: '2/5', target: '100 g', stepEnd: 1, stepLeft: 0, stepLen: 30000, seq: 2 }, 'session')).toEqual([]);
    expect(check('wear.schema.json', { versionCode: 12, versionName: '1.6.0', canInstall: true }, 'watch')).toEqual([]);
  });
});
