// Recorded brew comparison (docs/architecture/comparison.md, vectors shared/test-vectors/comparison.json).
// Evidence about the controls two journal entries recorded: equal, different or unknown, never filled from today's
// recipe, water profile, bean or grinder. Android mirrors this in domain/Comparison.kt.
import { grinders, type Recipe, type Step } from './data';
import { parseSetting } from './grinder';
import type { JournalEntry } from './journal';
import { replanSnapshot, shiftSteep, type BrewSnapshot } from './snapshot';
import { spl, type SaltId } from './water';
import { waterDiff, type WaterSnapshot } from './waterProfiles';

export type Evidence = 'equal' | 'different' | 'unknown';
/** A lever whose shown change is masked, with its verified descendants. */
export type CompareLever = 'grind' | 'temp' | 'ratio' | 'steep' | 'bypass' | 'ice';
/** Controlled inputs in registry order; a field is reported once, as different or unknown. */
type Control = 'recipe' | 'recipeDefinition' | 'bean' | 'method' | 'dose' | 'ratio' | 'water' | 'cup' | 'tempC' | 'timeSec'
  | 'grinder' | 'grinderInstance' | 'calibrationRev' | 'grinderBurrs' | 'grind' | 'waterPlan';
export type Controls = { different: Control[]; unknown: Control[] };

const EPS = 1e-9;
/** Half-up quantization at the stored precision, as the contract states it: floor(value / precision + 0.5). */
export const quantize = (v: number, precision: number) => Math.floor(v / precision + 0.5);
const near = (a: number, b: number) => Math.abs(a - b) <= EPS;
const known = (v: string | null | undefined) => (v ? v : null);

/** Exact nonempty ids: equal, different, or unknown when either is missing. */
function ids(a: string | null | undefined, b: string | null | undefined): Evidence {
  const x = known(a), y = known(b);
  return x == null || y == null ? 'unknown' : x === y ? 'equal' : 'different';
}
function nums(a: number | null | undefined, b: number | null | undefined, precision: number | null): Evidence {
  if (a == null || b == null) return 'unknown';
  return (precision == null ? near(a, b) : quantize(a, precision) === quantize(b, precision)) ? 'equal' : 'different';
}

/** The bean the entry recorded; a snapshot start bean that disagrees makes the coffee unknown. */
function beanOf(e: JournalEntry): string | null {
  const id = known(e.beanId), start = known(e.brewSnapshot?.bean?.id);
  return id && start && id !== start ? null : id;
}

/** The native grind step of a setting text on the recorded model, null when it does not parse. */
export function settingStep(text: string | null | undefined, model: string | null | undefined): number | null {
  const g = grinders.find(x => x.id === model);
  return g ? parseSetting(g, text) : null;
}
/** Two recorded settings on one model: numeric when both parse, else their exact text (missing = unknown). */
function settings(a: string | null | undefined, b: string | null | undefined, model: string | null | undefined): Evidence {
  const x = known(a?.trim()), y = known(b?.trim());
  if (x == null || y == null) return 'unknown';
  const sa = settingStep(x, model), sb = settingStep(y, model);
  if (sa != null && sb != null) return sa === sb ? 'equal' : 'different';
  return x === y ? 'equal' : 'different';
}

/** Conflicting recorded model ids cannot establish equipment compatibility. */
function grinderModel(e: JournalEntry): string | null {
  const id = known(e.grinderId), start = known(e.brewSnapshot?.grinder?.id);
  return id && start && id !== start ? null : id;
}

/** Grinder model, physical instance, calibration revision and burrs, as separate evidence. */
function grinder(a: JournalEntry, b: JournalEntry, out: Controls) {
  add(out, 'grinder', ids(grinderModel(a), grinderModel(b)));
  add(out, 'grinderInstance', ids(a.grinderInstanceId, b.grinderInstanceId));
  add(out, 'calibrationRev', nums(a.calibrationRev, b.calibrationRev, 1));
  // Missing old burr text is disclosed, not a mismatch: the instance + revision carry the calibration.
  if (known(a.grinderBurrs?.trim()) && known(b.grinderBurrs?.trim()) && a.grinderBurrs !== b.grinderBurrs) add(out, 'grinderBurrs', 'different');
}
function add(out: Controls, c: Control, ev: Evidence) {
  if (ev === 'different' && !out.different.includes(c)) out.different.push(c);
  else if (ev === 'unknown' && !out.unknown.includes(c)) out.unknown.push(c);
}

// ---- water ----
const sourceKey = (s: { kind: string; gh: number; kh: number; tds?: number | null; basis?: string | null }) =>
  [s.kind, s.gh, s.kh, s.tds ?? null, s.basis ?? null] as const;
const sameSource = (a: Parameters<typeof sourceKey>[0], b: Parameters<typeof sourceKey>[0]) => {
  const x = sourceKey(a), y = sourceKey(b);
  return x.every((v, i) => (typeof v === 'number' && typeof y[i] === 'number' ? near(v, y[i] as number) : v === y[i]));
};
const sameHardness = (a: { gh: number; kh: number }, b: { gh: number; kh: number }) => near(a.gh, b.gh) && near(a.kh, b.kh);
const sameBlend = (a: WaterSnapshot['blend'], b: WaterSnapshot['blend']) =>
  !a || !b ? !a && !b : sameSource(a.with, b.with) && optNum(a.fractionBase, b.fractionBase, null);
/** The recorded payload outside the composition: base (without its name), target, result and blend. */
const samePayload = (a: WaterSnapshot, b: WaterSnapshot) =>
  sameSource(a.base, b.base) && sameHardness(a.target, b.target) && sameHardness(a.result, b.result) && sameBlend(a.blend, b.blend);
/** Dry salt additions per litre by salt, in ppm as CaCO3 (a concentrate's solution grams use its captured strength). Zero is no salt. */
function additions(s: WaterSnapshot): Map<SaltId, number> | null {
  const c = s.composition!, m = new Map<SaltId, number>();
  if (!c.gramsPerLitre) return s.method === 'blend' ? m : null;
  if (!c.salts) return null;
  for (const axis of ['hardness', 'buffer'] as const) {
    const g = c.gramsPerLitre[axis], salt = c.salts[axis];
    const ppm = s.method === 'direct' ? g * 1000 / spl(salt) : c.concentrates ? g * c.concentrates[axis] / 1000 : NaN;
    if (!Number.isFinite(ppm)) return null;
    if (ppm > EPS) m.set(salt, (m.get(salt) ?? 0) + ppm);
  }
  return m;
}
function sameComposition(a: WaterSnapshot, b: WaterSnapshot): boolean | null {
  const ca = a.composition!, cb = b.composition!;
  if (!sameSource(ca.base, cb.base) || !near(ca.baseGramsPerLitre, cb.baseGramsPerLitre)) return false;
  const x = additions(a), y = additions(b);
  if (!x || !y) return null;
  return x.size === y.size && [...x].every(([salt, ppm]) => y.has(salt) && near(ppm, y.get(salt)!));
}
/** Same recorded water plan (contract "Water"): composition proves equality across ids; the same legacy tuple stands in without one. */
export function waterEvidence(a: WaterSnapshot | null | undefined, b: WaterSnapshot | null | undefined): Evidence {
  if (!a || !b) return 'unknown';
  if (!samePayload(a, b)) return 'different';
  if (a.composition && b.composition) {
    const same = sameComposition(a, b);
    return same == null ? 'unknown' : same ? 'equal' : 'different';
  }
  const tuple = a.builtin === b.builtin && a.profileId === b.profileId && a.revision === b.revision;
  return tuple && !a.composition && !b.composition ? 'equal' : 'unknown';
}

// ---- recipe definition ----
const sameText = (a: { pl: string; en: string }, b: { pl: string; en: string }) => a.pl === b.pl && a.en === b.en;
const optNum = (a: number | null | undefined, b: number | null | undefined, precision: number | null) =>
  a == null && b == null ? true : a != null && b != null && nums(a, b, precision) === 'equal';
function sameStep(a: Step, b: Step): boolean {
  return a.at === b.at && (a.durationSec ?? null) === (b.durationSec ?? null) && (a.valve ?? null) === (b.valve ?? null) && sameText(a.text, b.text)
    && optNum(a.tempC, b.tempC, 1) && optNum(a.to, b.to, 1);
}
function sameRecipe(a: Recipe, b: Recipe): boolean {
  return a.id === b.id && a.method === b.method && nums(a.dose, b.dose, 0.1) === 'equal' && nums(a.water, b.water, 1) === 'equal'
    && optNum(a.tempC, b.tempC, 1) && (a.timeSec ?? null) === (b.timeSec ?? null) && !!a.inverted === !!b.inverted
    && nums(a.ice ?? 0, b.ice ?? 0, 1) === 'equal' && nums(a.bypass ?? 0, b.bypass ?? 0, 1) === 'equal'
    && a.steps.length === b.steps.length && a.steps.every((s, i) => sameStep(s, b.steps[i]));
}
const sameKasuya = (a: BrewSnapshot['kasuya'], b: BrewSnapshot['kasuya']) =>
  !a || !b ? !a && !b : a.balance === b.balance && a.strength === b.strength && a.roast === b.roast;
/**
 * The source snapshot with the lever moved to the value the entry reached, through the supported transforms; null when unsupported.
 * A ratio change re-plans the captured recipe: its masses, pour targets and cup are the replan's exact descendants.
 */
function transformed(s: BrewSnapshot, e: BrewSnapshot, lever: CompareLever | 'dose' | null): BrewSnapshot | null {
  const r = s.recipe;
  switch (lever) {
    case 'temp': {
      const d = e.recipe.tempC - r.tempC;
      return { ...s, recipe: { ...r, tempC: e.recipe.tempC, steps: r.steps.map(st => (st.tempC == null ? st : { ...st, tempC: st.tempC + d })) } };
    }
    case 'ratio': {
      const plan = replanSnapshot(s, s.input.mode, s.input.value, e.ratio);
      return plan.ok ? { ...s, recipe: plan.recipe, ratio: e.ratio, cup: plan.res.beverage } : null;
    }
    case 'dose': {
      const plan = replanSnapshot(s, 'dose', e.recipe.dose, s.ratio);
      return plan.ok ? { ...s, recipe: plan.recipe, cup: plan.res.beverage, input: { mode: 'dose', value: e.recipe.dose } } : null;
    }
    case 'steep': return e.recipe.timeSec == null || r.timeSec == null ? null : { ...s, recipe: shiftSteep(r, e.recipe.timeSec - r.timeSec) };
    case 'bypass': case 'ice': {
      const grams = e.recipe[lever] ?? 0;
      return { ...s, recipe: { ...r, [lever]: grams }, cup: s.cup - Math.round(r[lever] ?? 0) + Math.round(grams) };
    }
    default: return s;
  }
}
/**
 * a's snapshot replanned at b's ratio with the captured input that reproduces b's masses (contract "Recipe"): a's own input first, so a
 * ratio alone or an equal resolved brew in another UI input mode adds no mass control; else b's input, one mass control. Null when unexplained.
 */
function inputPlan(s: BrewSnapshot, t: BrewSnapshot): { snap: BrewSnapshot; input: boolean } | null {
  for (const [mode, value, input] of [[s.input.mode, s.input.value, false], [t.input.mode, t.input.value, true]] as const) {
    const plan = replanSnapshot(s, mode, value, t.ratio);
    if (plan.ok && nums(plan.recipe.dose, t.recipe.dose, 0.1) === 'equal' && nums(plan.recipe.water, t.recipe.water, 1) === 'equal')
      return { snap: { ...s, recipe: plan.recipe, ratio: t.ratio, cup: plan.res.beverage, input: { mode, value } }, input };
  }
  return null;
}
const massesMoved = (s: BrewSnapshot, t: BrewSnapshot) =>
  !near(s.ratio, t.ratio) || nums(s.recipe.dose, t.recipe.dose, 0.1) === 'different' || nums(s.recipe.water, t.recipe.water, 1) === 'different';
/** Whether b's captured input is a mass control beyond the ratio: false when derived, true for one input lever, null when unexplained or legacy. */
export function inputLever(a: JournalEntry, b: JournalEntry): boolean | null {
  const s = a.brewSnapshot, t = b.brewSnapshot;
  return s && t ? inputPlan(s, t)?.input ?? null : null;
}
function definition(a: JournalEntry, b: JournalEntry, lever: CompareLever | null): Evidence {
  const sa = a.brewSnapshot, sb = b.brewSnapshot;
  if (!sa || !sb) return 'unknown';
  const t = transformed(sa, sb, lever);
  if (!t) return 'unknown';
  const m = t.method, n = sb.method;
  const same = sameRecipe(t.recipe, sb.recipe) && near(t.ratio, sb.ratio) && nums(t.cup, sb.cup, 1) === 'equal' && near(t.retention, sb.retention)
    && m.id === n.id && near(m.absorption, n.absorption) && m.yieldBased === n.yieldBased && sameKasuya(t.kasuya, sb.kasuya);
  return same ? 'equal' : 'different';
}

/**
 * Every recorded control of a and b except the lever and its verified descendants (contract "Intervention outcome").
 * Measured time, rating and taste are outcomes and never appear; names, notes and provenance are metadata.
 */
export function controls(a: JournalEntry, b: JournalEntry, lever: CompareLever | null = null): Controls {
  const out: Controls = { different: [], unknown: [] };
  add(out, 'recipe', a.recipeId === b.recipeId && (a.brewSnapshot?.recipe.id ?? a.recipeId) === (b.brewSnapshot?.recipe.id ?? b.recipeId) ? 'equal' : 'different');
  add(out, 'recipeDefinition', definition(a, b, lever));
  add(out, 'bean', ids(beanOf(a), beanOf(b)));
  add(out, 'method', a.method === b.method ? 'equal' : 'different');
  // The summary masses: with both snapshots the definition already compared them through the lever's transform.
  const snaps = !!a.brewSnapshot && !!b.brewSnapshot;
  if (lever === 'ratio') {
    // A ratio change derives the other mass; without the captured input mode only one mass may move.
    if (!snaps && nums(a.dose, b.dose, 0.1) === 'different' && nums(a.water, b.water, 1) === 'different') add(out, 'dose', 'different');
  } else {
    add(out, 'dose', nums(a.dose, b.dose, 0.1));
    add(out, 'ratio', nums(a.brewSnapshot?.ratio ?? a.ratio, b.brewSnapshot?.ratio ?? b.ratio, null));
    add(out, 'water', nums(a.water, b.water, 1));
    if (!snaps && a.cup != null && b.cup != null && lever !== 'bypass' && lever !== 'ice') add(out, 'cup', nums(a.cup, b.cup, 1));
  }
  if (lever !== 'temp') add(out, 'tempC', nums(a.tempC ?? a.brewSnapshot?.recipe.tempC, b.tempC ?? b.brewSnapshot?.recipe.tempC, 1));
  if (lever !== 'steep') add(out, 'timeSec', nums(a.timeSec ?? a.brewSnapshot?.recipe.timeSec, b.timeSec ?? b.brewSnapshot?.recipe.timeSec, 1));
  grinder(a, b, out);
  if (lever !== 'grind') {
    const model = known(a.grinderId) === known(b.grinderId) ? a.grinderId : null;
    add(out, 'grind', settings(a.grind, b.grind, model));
    // The start setting is separate evidence; only a known disagreement counts.
    if (settings(a.brewSnapshot?.grinder?.settingText, b.brewSnapshot?.grinder?.settingText, model) === 'different') add(out, 'grind', 'different');
  }
  add(out, 'waterPlan', waterEvidence(a.waterSnapshot, b.waterSnapshot));
  out.unknown = out.unknown.filter(c => !out.different.includes(c));
  return out;
}

/** Extra recorded controls the short human table cannot express through its scalar rows. */
type DetailField = 'recipe' | 'recipeDefinition' | 'grinderInstance' | 'calibrationRev' | 'grinderBurrs' | 'grindStart' | 'timeSec' | 'waterPlan' | 'bypass' | 'ice';
export type ComparisonDetail = { field: DetailField; a: unknown; b: unknown };
export function comparisonDetails(a: JournalEntry, b: JournalEntry): ComparisonDetail[] {
  const c = controls(a, b), rows: ComparisonDetail[] = [];
  if (c.different.includes('recipe')) rows.push({ field: 'recipe', a: a.recipeId, b: b.recipeId });
  // Explain displayed scalar changes through the same transforms as learning; any residual plan edit stays visible.
  let s = a.brewSnapshot, t = b.brewSnapshot;
  if (s && t && !c.different.includes('recipe')) {
    // Every value equal to the captured-input replan is a descendant; only a residual edit remains for the transforms below.
    const plan = massesMoved(s, t) ? inputPlan(s, t) : null;
    if (plan) s = plan.snap;
    for (const lever of ['ratio', 'dose', 'temp', 'steep', 'bypass', 'ice'] as const) {
      const changed = lever === 'ratio' ? !near(s.ratio, t.ratio) : lever === 'dose' ? nums(s.recipe.dose, t.recipe.dose, 0.1) === 'different' : lever === 'temp' ? s.recipe.tempC !== t.recipe.tempC
        : lever === 'steep' ? s.recipe.timeSec !== t.recipe.timeSec : (s.recipe[lever] ?? 0) !== (t.recipe[lever] ?? 0);
      if (changed) {
        if (lever === 'bypass' || lever === 'ice') rows.push({ field: lever, a: quantize(a.brewSnapshot!.recipe[lever] ?? 0, 1), b: quantize(t.recipe[lever] ?? 0, 1) });
        const next = transformed(s, t, lever); if (!next) break; s = next;
      }
    }
    if (definition({ ...a, brewSnapshot: s }, b, null) === 'different') rows.push({ field: 'recipeDefinition', a: 'recorded', b: 'different' });
  }
  for (const [field, key] of [['grinderInstance', 'grinderInstanceId'], ['calibrationRev', 'calibrationRev'], ['grinderBurrs', 'grinderBurrs']] as const)
    if (c.different.includes(field)) rows.push({ field, a: a[key] ?? null, b: b[key] ?? null });
  const x = a.brewSnapshot?.grinder?.settingText, y = b.brewSnapshot?.grinder?.settingText;
  if ((a.grind || null) === (b.grind || null) && x && y && x !== y) rows.push({ field: 'grindStart', a: x, b: y });
  if (c.different.includes('timeSec')) rows.push({ field: 'timeSec', a: a.timeSec ?? a.brewSnapshot?.recipe.timeSec, b: b.timeSec ?? b.brewSnapshot?.recipe.timeSec });
  if (c.different.includes('waterPlan') && !waterDiff(a.waterSnapshot, b.waterSnapshot).length)
    rows.push({ field: 'waterPlan', a: 'recorded', b: 'different' });
  return rows;
}

/** Hardware scope of a pair: the same physical tuple is "instance", model-only on both sides "legacyModel", else "mixed". */
export function grinderScope(a: JournalEntry, b: JournalEntry): 'instance' | 'legacyModel' | 'mixed' {
  const x = !!a.grinderInstanceId, y = !!b.grinderInstanceId;
  return x && y ? 'instance' : !x && !y ? 'legacyModel' : 'mixed';
}
/** H9: same model, and either the same instance + calibration revision with no known burr conflict, or model-only on both sides. */
export function sameGrinder(a: JournalEntry, b: JournalEntry): boolean {
  if (ids(grinderModel(a), grinderModel(b)) !== 'equal') return false;
  const scope = grinderScope(a, b);
  if (scope === 'legacyModel') return true;
  if (scope === 'mixed') return false;
  const c: Controls = { different: [], unknown: [] };
  grinder(a, b, c);
  return !c.different.length && !c.unknown.length;
}
