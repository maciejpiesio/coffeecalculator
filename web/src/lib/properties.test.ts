// Property vectors (roadmap PR 05): 1200 seeded configurations both clients read from shared/test-vectors/properties.json.
// Regenerate after an intended change of the brew math (and bump ENGINE): UPDATE_VECTORS=1 npx vitest run src/lib/properties.test.ts
import { describe, expect, it } from 'vitest';
import { readFileSync, writeFileSync } from 'node:fs';
import { ENGINE, calc, fieldValue, kasuya, parseDecimal, ratioOf, retention, showField, type BrewResult, type Mode } from './brew';
import { methods, recipes, type Recipe } from './data';
import { planBrew, validRecipe } from './recipes';

const FILE = new URL('../../../shared/test-vectors/properties.json', import.meta.url);
const SEED = 20261221;
const COUNT = 1200;
const TOLERANCE = 1e-9; // raw retention only; every displayed (quantised) value must be identical

type Case = { id: string; mode: Mode; value: number; ratio: number | null; ratioText?: string; kasuya?: [number, number, number] };
type Expect = { ok: boolean; res: BrewResult | null; steps: (number | null)[]; targetYield: number | null; bypass: number | null; ice: number | null; retention: number };

/** mulberry32: small, fixed and easy to port, so the set never changes unless the seed or the generator does. */
function rng(seed: number) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const absorptionOf = (r: Recipe) => methods.find(m => m.id === r.method)!.absorption;
const baseOf = (c: Case) => {
  const r = recipes.find(x => x.id === c.id)!;
  return c.kasuya ? kasuya(r, ...c.kasuya) : r;
};
const ratioOfCase = (c: Case, base: Recipe) => (c.ratioText != null ? parseDecimal(c.ratioText) ?? NaN : c.ratio ?? ratioOf(base));

function generate(): Case[] {
  const rand = rng(SEED);
  const int = (lo: number, hi: number) => lo + Math.floor(rand() * (hi - lo + 1));
  const pickOf = <T,>(xs: T[]) => xs[int(0, xs.length - 1)];
  const cases: Case[] = [];
  for (let i = 0; i < COUNT; i++) {
    const r = recipes[i % recipes.length]; // every recipe, cold brew and espresso included
    const mode = pickOf<Mode>(['dose', 'water', 'beverage']);
    const size = pickOf(['small', 'half', 'normal', 'large']);
    const grams = mode === 'dose'
      ? size === 'small' ? int(10, 50) / 10 : size === 'half' ? int(5, 40) + 0.5 : size === 'normal' ? int(80, 400) / 10 : int(100, 1000)
      : size === 'small' ? int(10, 60) : size === 'half' ? int(30, 600) + 0.5 : size === 'normal' ? int(100, 700) : int(1000, 5000);
    const ret = retention(r, absorptionOf(r));
    const kind = pickOf(['own', 'own', 'own', 'typed', 'typed', 'text', 'text', 'edge', 'bad']);
    const typed = int(Math.ceil(ret * 100) + 1, 2000) / 100;
    const c: Case = { id: r.id, mode, value: grams, ratio: null };
    if (kind === 'typed') c.ratio = typed;
    if (kind === 'edge') c.ratio = ret + pickOf([-0.01, 0, 0.001, 0.01, 0.05, 0.5]);
    if (kind === 'text') c.ratioText = (rand() < 0.5 ? String(typed).replace('.', ',') : String(typed)) + (rand() < 0.2 ? ' ' : '');
    if (kind === 'bad') c.ratioText = pickOf(['', 'abc', '1,2,3', '-', '.', '16..2']);
    if (r.id === 'v60-kasuya-46' && rand() < 0.7) c.kasuya = [pickOf([50, 60, 70]), pickOf([1, 2, 3]), pickOf([83, 88, 93])];
    cases.push(c);
  }
  return cases;
}

function evaluate(c: Case): Expect {
  const base = baseOf(c);
  const abs = absorptionOf(base);
  const p = planBrew(base, c.mode, c.value, ratioOfCase(c, base), abs);
  const finite = [p.res.dose, p.res.water, p.res.beverage].every(Number.isFinite);
  return {
    ok: p.ok, res: finite ? p.res : null,
    steps: p.ok ? p.recipe.steps.map(s => s.to ?? null) : [],
    targetYield: p.ok ? p.recipe.targetYield ?? null : null,
    bypass: p.ok ? p.recipe.bypass ?? null : null,
    ice: p.ok ? p.recipe.ice ?? null : null,
    retention: retention(base, abs)
  };
}

const r1 = (x: number) => Math.round(x * 10) / 10;
/**
 * Edge cases the property run found (2026-12-21): a ratio equal to the retention (cup mode divides by 0) gave Infinity on the web and
 * Long.MAX_VALUE grams on Android; malformed ratio text (NaN) gave NaN on the web and 0 g on Android (Math.round(NaN) = 0).
 */
const NON_FINITE = [
  { why: 'cup mode, ratio = absorption (Kalita 1:2)', mode: 'beverage', value: 2662, ratio: 2, absorption: 2 },
  { why: 'cup mode, ratio = absorption (cold brew 1:2.5)', mode: 'beverage', value: 149.5, ratio: 2.5, absorption: 2.5 },
  { why: 'water mode, ratio 0', mode: 'water', value: 250, ratio: 0, absorption: 2 },
  { why: 'malformed ratio text', mode: 'dose', value: 15, ratio: null, absorption: 2 },
  { why: 'malformed ratio text, cup mode', mode: 'beverage', value: 250, ratio: null, absorption: 2 }
];

if (process.env.UPDATE_VECTORS === '1') {
  const cases = generate().map(c => ({ ...c, expect: evaluate(c) }));
  const body = cases.map(c => '    ' + JSON.stringify(c)).join(',\n');
  const doc = `Seeded configurations (seed ${SEED}, mulberry32) for both clients. Quantised values must be identical; retention within tolerance. Regenerate with UPDATE_VECTORS=1 (web/src/lib/properties.test.ts) and bump ENGINE when the brew math changes on purpose. nonFinite: found edge cases, kept as fixed regressions (calc gives NaN for all three, never Infinity or 0).`;
  const head = { _doc: doc, engine: ENGINE, seed: SEED, tolerance: { retention: TOLERANCE }, nonFinite: NON_FINITE };
  const top = JSON.stringify(head, null, 2).slice(0, -2);
  writeFileSync(FILE, `${top},\n  "cases": [\n${body}\n  ]\n}\n`);
}
const file = JSON.parse(readFileSync(FILE, 'utf8')) as { engine: number; seed: number; tolerance: { retention: number }; cases: (Case & { expect: Expect })[]; nonFinite: { why: string; mode: Mode; value: number; ratio: number | null; absorption: number }[] };

describe('property vectors', () => {
  it('the set is the seeded one, big enough, for this engine', () => {
    expect(file.engine).toBe(ENGINE);
    expect(file.cases.length).toBeGreaterThanOrEqual(1000);
    expect(file.cases.map(({ expect: _, ...c }) => c)).toEqual(generate());
    // It covers what the roadmap names: small doses, halves, big batches, cold brew, typed text in both notations, kasuya, refusals.
    expect(file.cases.some(c => c.mode === 'dose' && c.value < 2)).toBe(true);
    expect(file.cases.some(c => c.value % 1 === 0.5)).toBe(true);
    expect(file.cases.some(c => c.value >= 1000)).toBe(true);
    expect(file.cases.some(c => c.id.startsWith('cold') && c.expect.ok)).toBe(true);
    expect(file.cases.some(c => c.ratioText?.includes(',')) && file.cases.some(c => c.ratioText?.includes('.'))).toBe(true);
    expect(file.cases.some(c => c.kasuya)).toBe(true);
    expect(file.cases.some(c => !c.expect.ok) && file.cases.filter(c => c.expect.ok).length > 900).toBe(true);
  });

  it.each(file.nonFinite)('no number: $why', (c) => {
    expect(calc(c.mode, c.value, c.ratio ?? NaN, c.absorption)).toEqual({ dose: NaN, water: NaN, beverage: NaN });
  });

  it.each(file.cases.map((c, i) => [i, c] as const))('case %i', (_, c) => {
    const got = evaluate(c);
    const { retention: raw, ...shown } = got;
    const { retention: want, ...wantShown } = c.expect;
    // Through JSON, like the vector file: it cannot hold -0 (Math.round(-0.026) is -0).
    expect(JSON.parse(JSON.stringify(shown))).toEqual(wantShown);
    expect(Math.abs(raw - want)).toBeLessThanOrEqual(file.tolerance.retention);

    const base = baseOf(c), abs = absorptionOf(base), ratio = ratioOfCase(c, base);
    const p = planBrew(base, c.mode, c.value, ratio, abs);
    if (p.res && Number.isFinite(p.res.dose)) {
      expect(p.res.dose).toBe(r1(p.res.dose));
      expect(Number.isInteger(p.res.water) && Number.isInteger(p.res.beverage)).toBe(true);
    }
    // Switching the shown field never re-plans: each field shows the plan's own value, the input its exact grams.
    for (const m of ['dose', 'water', 'beverage'] as Mode[]) {
      const e = showField({ mode: c.mode, value: c.value, shown: c.mode }, m);
      expect(planBrew(base, e.mode, e.value, ratio, abs)).toEqual(p);
      expect(fieldValue(e, p.res)).toBe(m === c.mode ? c.value : p.res[m]);
    }
    if (!p.ok) return;
    // Accepted means it can be saved and read back to the same cup, timeline and pours.
    const saved = JSON.parse(JSON.stringify(p.recipe));
    expect(validRecipe(saved)).toBe(true);
    const again = planBrew(saved, 'dose', saved.dose, ratioOf(saved), abs);
    expect(again.ok).toBe(true);
    expect(again.res).toEqual(p.res);
    expect(again.recipe.steps).toEqual(saved.steps);
    expect(saved.steps.map((s: any) => s.at)).toEqual(base.steps.map(s => s.at));
    expect(saved.steps.filter((s: any) => s.to != null).at(-1).to).toBe(p.res.water);
  });
});
