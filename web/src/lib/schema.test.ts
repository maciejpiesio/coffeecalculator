// shared/schema (roadmap PR 05): every shipped file and every file the apps write matches its JSON Schema.
// The validator below implements exactly the subset documented in shared/schema/README.md and refuses any other keyword,
// so a schema cannot rely on a rule nothing checks.
import { describe, expect, it } from 'vitest';
import { readdirSync, readFileSync } from 'node:fs';
import { kasuya } from './brew';
import { grinders, recipes, waterRecipes, VERIFICATIONS } from './data';
import { archiveProfile, duplicateProfile, profileFromBuiltin, waterSnapshot } from './waterProfiles';
import { journalSnapshot, validEntry } from './journal';
import { archive, edit, journalGrinder, newInstance, recalibrate } from './grinder';
import { exportRecipes, importRecipes } from './recipes';
import { suggestUrl } from './community';
import { KEYWORDS, makeValidator } from './jsonschema';
import { fromBase64Url, normalizeShare, readShare, savedRecipe } from './share';
import { parseForm, toRecipe } from '../../../scripts/community/issue-to-recipe.mjs';

const DIR = new URL('../../../shared/', import.meta.url);
const read = (path: string) => JSON.parse(readFileSync(new URL(path, DIR), 'utf8'));
const schemas: Record<string, any> = Object.fromEntries(
  readdirSync(new URL('schema/', DIR)).filter(f => f.endsWith('.json')).map(f => [f, read('schema/' + f)]));

export const validate = makeValidator(schemas);
const resolve = validate.resolve;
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
  it('verification and scaling enums accept every declared state and refuse unknown writer values', () => {
    const props = schemas['recipe.schema.json'].properties;
    expect(props.verification.enum.filter((v: unknown) => v != null)).toEqual([...VERIFICATIONS]);
    for (const v of props.verification.enum) expect(check('recipe.schema.json', {...recipes[0], verification: v})).toEqual([]);
    for (const v of props.scalingPolicy.enum) expect(check('recipe.schema.json', {...recipes[0], scalingPolicy: v})).toEqual([]);
    expect(check('recipe.schema.json', {...recipes[0], scalingPolicy: 'future'}).length).toBeGreaterThan(0);
    expect(check('recipe.schema.json', {...recipes[0], verification: 'future'}).length).toBeGreaterThan(0);
  });
  it('enforces inclusive numeric maximum, including zero and journal timestamp bounds', () => {
    for (const maximum of [0, 253402300799999]) {
      const schema = { type: 'number', maximum };
      expect(validate(schema, maximum, 'bound')).toEqual([]);
      expect(validate(schema, maximum - 1, 'bound')).toEqual([]);
      expect(validate(schema, maximum + 1, 'bound')).toEqual([`$: above ${maximum}`]);
    }
    const entry = journalSnapshot(recipes[0], 16, 200, 'manual', 253402300799999);
    expect(check('journal.schema.json', entry)).toEqual([]);
    expect(check('journal.schema.json', { ...entry, brewedAt: entry.brewedAt + 1 })).toEqual(['$.brewedAt: above 253402300799999']);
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
  it('comparison schema additions are optional, nullable and shape-checked', () => {
    const e = read('test-vectors/comparison.json').base.source;
    expect(check('journal.schema.json', e)).toEqual([]);
    const { grinderBurrs, ...legacy } = e;
    const { composition, ...water } = e.waterSnapshot;
    expect(check('journal.schema.json', { ...legacy, waterSnapshot: water })).toEqual([]);
    expect(check('journal.schema.json', { ...e, grinderBurrs: null, waterSnapshot: { ...water, composition: null } })).toEqual([]);
    expect(check('journal.schema.json', { ...e, grinderBurrs: 1 }).length).toBeGreaterThan(0);
    for (const invalid of [{}, { ...composition, baseGramsPerLitre: -1 }, { ...composition, gramsPerLitre: { hardness: -1, buffer: 20 } }, { ...composition, extra: true }]) {
      expect(check('journal.schema.json', { ...e, waterSnapshot: { ...water, composition: invalid } }).length).toBeGreaterThan(0);
    }
  });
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
  it('water profiles, the export with water and entries with waterSnapshot (Water Lab)', () => {
    const v = read('test-vectors/water-profile.json'), b = read('test-vectors/water-brew.json');
    // Validation vectors at the schema layer: semantic rejections pass the schema.
    for (const c of v.validation) expect(check('water-profile.schema.json', c.profile).length === 0, c.name).toBe(c.valid || c.layer === 'semantic');
    const written = [...v.validation.filter((c: any) => c.valid).map((c: any) => c.profile),
      ...waterRecipes.map((w, i) => profileFromBuiltin(w.id, 'water-b' + i, 5, 'pl')!),
      duplicateProfile(v.validation[0].profile, 'water-d', 6, 'en'), archiveProfile(v.validation[0].profile, true, 7)];
    for (const p of written) expect(check('water-profile.schema.json', p), p.id).toEqual([]);
    expect(check('recipe-file.schema.json', JSON.parse(exportRecipes([], b.entries, [], null, written)))).toEqual([]);
    const snaps = [...waterRecipes.map(w => waterSnapshot(w)), ...written.map(p => waterSnapshot(p))];
    const entry = journalSnapshot(recipes[0], recipes[0].water / recipes[0].dose, 220, 'manual', 123);
    for (const s of snaps) {
      expect(check('water-profile.schema.json', s, 'snapshot')).toEqual([]);
      expect(check('journal.schema.json', { ...entry, waterSnapshot: s })).toEqual([]);
    }
    for (const e of b.entries) expect(check('journal.schema.json', e), e.id).toEqual([]);
  });
  it('Grinder Lab: model fixtures, instances, lifecycle and merge results, journal fields and the export with grinders', () => {
    const m = read('test-vectors/grinder-model.json'), c = read('test-vectors/grinder-calibration.json'), o = read('test-vectors/grinder-observed.json');
    const grinder = (g: unknown) => check('grinders.schema.json', g, 'grinder');
    for (const g of [...m.grinders, ...c.grinders, ...read('test-vectors/grinder-convert.json').grinders]) expect(grinder(g), g.id).toEqual([]);
    for (const v of m.validation) expect(grinder(v.grinder).length === 0, v.name).toBe(v.valid || v.layer === 'semantic');
    const instance = (x: unknown) => check('grinder-instance.schema.json', x);
    for (const x of [...c.instances, ...o.instances]) expect(instance(x), x.id).toEqual([]);
    for (const v of c.validation) expect(instance(v.instance).length === 0, v.name).toBe(v.valid || v.layer === 'semantic');
    for (const v of c.lifecycle) expect(instance(v.expect), v.op).toEqual([]);
    for (const v of c.merge) for (const x of v.expect.instances) expect(instance(x), x.id).toEqual([]);
    const made = newInstance('c40', 'C40 dom', 5, 'grinder-made', true);
    const calibrated = recalibrate(made, { zeroOffset: 2, points: [{ step: 10, um: 300 }], note: 'n' }, 6);
    const burrs = edit(calibrated, { burrs: 'SSP' }, 7);
    for (const x of [made, calibrated, burrs, archive(burrs, true, 8)]) expect(instance(x), x.id).toEqual([]);
    const base = journalSnapshot(recipes[0], recipes[0].water / recipes[0].dose, 220, 'manual', 123);
    const entries = [{ ...base, ...journalGrinder(null, burrs), grind: '22 klików' }, { ...base, id: 'journal-model', ...journalGrinder(grinders[0], null) }];
    for (const e of entries) { expect(check('journal.schema.json', e)).toEqual([]); expect(validEntry(e)).toBe(true); }
    expect(validEntry({ ...base, grinderInstanceId: 'c40' })).toBe(false);
    const file = JSON.parse(exportRecipes([], entries, [], null, [], [made, burrs]));
    expect(file.grinders).toHaveLength(2);
    expect(check('recipe-file.schema.json', file)).toEqual([]);
    expect(JSON.parse(exportRecipes([], entries)).grinders).toBeUndefined();
  });
  it('favourites and last configuration', () => {
    expect(check('config.schema.json', { v: 1, favorites: ['a'], last: { recipeId: 'v60-hoffmann-ultimate', mode: 'dose', value: 15, ratio: null, kasuya: null } })).toEqual([]);
    for (const strength of [1, 2, 3, 4]) expect(check('config.schema.json', { v: 1, favorites: [], last: { recipeId: 'v60-kasuya-46', mode: 'beverage', value: 250, ratio: 16.25, kasuya: { balance: 60, strength, roast: 88 } } })).toEqual([]);
    expect(check('config.schema.json', { v: 1, favorites: [], last: { recipeId: 'x', mode: 'cup', value: 1 } })).toEqual(['$.last: matches no anyOf branch']);
  });
  it('Wear messages', () => {
    expect(check('wear.schema.json', { status: 'running', title: 'V60', step: '2/5', target: '100 g', stepEnd: 1, stepLeft: 0, stepLen: 30000, seq: 2 }, 'session')).toEqual([]);
    expect(check('wear.schema.json', { versionCode: 12, versionName: '1.6.0', canInstall: true }, 'watch')).toEqual([]);
  });
});

describe('share links (1.18.0)', () => {
  // The document a fragment carries, after normalisation, without the later semantic checks.
  async function fragmentDoc(url: string) {
    const [, codec, data] = /#1([zj])\.(.+)$/.exec(url)!;
    let bytes = fromBase64Url(data)!;
    if (codec === 'z') bytes = new Uint8Array(await new Response(new Blob([bytes as BlobPart]).stream().pipeThrough(new DecompressionStream('deflate-raw'))).arrayBuffer());
    return normalizeShare(JSON.parse(new TextDecoder().decode(bytes)));
  }
  const LATER = ['limits', 'url', 'recipe', 'snapshot', 'method'];
  it('the roaster example, every ok document, every saved recipe; schema cases fail, later-stage cases pass the schema', async () => {
    expect(check('roaster-recipe.schema.json', JSON.parse(readFileSync(new URL('../docs/sharing/roaster-example.json', DIR), 'utf8')))).toEqual([]);
    const link = read('test-vectors/share-link.json');
    for (const c of link.decode) {
      if (c.outcome === 'ok') {
        const r = await readShare(c.url);
        expect(check('share.schema.json', r.doc), c.name).toEqual([]);
      } else if (c.reason === 'schema') expect(check('share.schema.json', await fragmentDoc(c.url)).length, c.name).toBeGreaterThan(0);
      else if (LATER.includes(c.reason)) expect(check('share.schema.json', await fragmentDoc(c.url)), c.name).toEqual([]);
    }
    for (const c of read('test-vectors/share-import.json').cases) if (c.saved) expect(check('recipe.schema.json', savedRecipe(c.doc)), c.name).toEqual([]);
  });
});
