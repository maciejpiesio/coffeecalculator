// Water Lab profiles, snapshots and their journal use (WATER-001, WATER-006; spec docs/superpowers/specs/2026-12-28-water-lab.md,
// vectors water-profile.json and water-brew.json). Android mirrors this in its domain.
import { waterRecipes, type Lang, type WaterRecipe } from './data';
import profileSchema from '../../../shared/schema/water-profile.schema.json';
import commonSchema from '../../../shared/schema/common.schema.json';
import { makeValidator } from './jsonschema';
import { blendFor, blendWater, DEFAULT_CONCENTRATES, DEFAULT_SALTS, prepareWater, waterErrors, type Concentrates, type Hardness, type Plan, type Salts, type Source } from './water';
import type { JournalEntry } from './journal';

export type Blend = { with: Source; fractionBase?: number | null };
export type WaterProfile = {
  id: string; name: string; revision: number; createdAt: number; updatedAt: number;
  archived?: boolean | null; from?: string | null; notes?: string | null;
  base: Source; target: Hardness; method: 'concentrate' | 'direct' | 'blend'; salts: Salts; concentrates: Concentrates; liters: number;
  blend?: Blend | null;
};
export type WaterSnapshot = {
  version: 1; profileId: string; builtin: boolean; revision: number; name: string; method?: WaterProfile['method'] | null;
  base: Source; target: Hardness; result: Hardness; blend?: Blend | null;
  composition?: { base: Source; baseGramsPerLitre: number; salts?: Salts | null; concentrates?: Concentrates | null; gramsPerLitre?: Concentrates | null } | null;
};

const validate = makeValidator({ 'water-profile.schema.json': profileSchema, 'common.schema.json': commonSchema });
const schemaOk = (value: unknown, def?: 'snapshot') =>
  validate(def ? (profileSchema.$defs as any)[def] : profileSchema, value, 'water-profile.schema.json').length === 0;

export type ProfileError = 'name' | 'ppm' | 'distilledNotZero' | 'batch' | 'concentrate' | 'concentrateFull' | 'blendMissing' | 'blendUnexpected' | 'fraction';
/** The schema first (layer schema), then the rules no schema states (layer semantic, codes sorted). */
export function waterProfileErrors(p: unknown): { layer: 'schema' | 'semantic' | null; errors: ProfileError[] } {
  if (!schemaOk(p)) return { layer: 'schema', errors: [] };
  const w = p as WaterProfile;
  const errs = new Set<ProfileError>(waterErrors(w));
  if (!w.name.trim()) errs.add('name');
  if (w.method === 'blend' && !w.blend) errs.add('blendMissing');
  if (w.method !== 'blend' && w.blend != null) errs.add('blendUnexpected');
  if (w.blend) {
    if (w.blend.with.gh > 1000 || w.blend.with.kh > 1000) errs.add('ppm');
    if (w.blend.with.kind === 'distilled' && (w.blend.with.gh !== 0 || w.blend.with.kh !== 0)) errs.add('distilledNotZero');
    if (w.blend.fractionBase != null && w.blend.fractionBase > 1) errs.add('fraction');
  }
  const errors = [...errs].sort();
  return { layer: errors.length ? 'semantic' : null, errors };
}
export const validWaterProfile = (p: unknown): p is WaterProfile => waterProfileErrors(p).layer === null;
export function validWaterSnapshot(s: unknown): s is WaterSnapshot {
  if (!schemaOk(s, 'snapshot')) return false;
  const w = s as WaterSnapshot, c = w.composition;
  if (!c) return true;
  if (c.base.kind !== w.base.kind || (c.base.basis ?? null) !== (w.base.basis ?? null)
    || (['gh', 'kh', 'tds'] as const).some(k => {
      const a = c.base[k] ?? null, b = w.base[k] ?? null;
      return a == null || b == null ? a !== b : Math.abs(a - b) > 1e-9;
    })) return false;
  const g = c.gramsPerLitre;
  if (w.method === 'blend') {
    const f = w.blend?.fractionBase;
    return f != null && f <= 1 && c.salts == null && c.concentrates == null && g == null
      && Math.abs(c.baseGramsPerLitre - 1000 * f) <= 1e-9;
  }
  return c.salts != null && g != null && (w.method === 'direct' ? c.concentrates == null : c.concentrates != null)
    && (w.method === 'direct'
      ? c.baseGramsPerLitre <= 1000 + 1e-9 && g.hardness + g.buffer <= 50
      : c.baseGramsPerLitre + g.hardness + g.buffer <= 1000 + 1e-9);
}
const defs = profileSchema.$defs as any;
const keep = (o: unknown, keys: string[]): unknown => (o && typeof o === 'object' && !Array.isArray(o)
  ? Object.fromEntries(Object.entries(o).filter(([k, v]) => keys.includes(k) && v != null)) : o);
const props = (d: any) => Object.keys(d.properties);
/** Readers drop unknown fields at every level (Android readWaterSnapshot); the schema then judges the rest. */
export function normalizeWaterSnapshot(v: unknown): unknown {
  const s = keep(v, props(defs.snapshot)) as any;
  if (!s || typeof s !== 'object' || Array.isArray(s)) return s;
  for (const k of ['target', 'result']) if (k in s) s[k] = keep(s[k], props(defs.hardness));
  if ('base' in s) s.base = keep(s.base, props(defs.source));
  if ('composition' in s) {
    const c = s.composition = keep(s.composition, props(defs.composition)) as any;
    if (c && typeof c === 'object' && !Array.isArray(c)) {
      if ('base' in c) c.base = keep(c.base, props(defs.source));
      if ('gramsPerLitre' in c) c.gramsPerLitre = keep(c.gramsPerLitre, ['hardness', 'buffer']);
      if ('salts' in c) c.salts = keep(c.salts, ['hardness', 'buffer']);
      if ('concentrates' in c) c.concentrates = keep(c.concentrates, ['hardness', 'buffer']);
    }
  }
  if ('blend' in s) {
    s.blend = keep(s.blend, props(defs.snapshot.properties.blend.anyOf[0]));
    if (s.blend && typeof s.blend === 'object' && 'with' in s.blend) s.blend.with = keep(s.blend.with, props(defs.source));
  }
  return s;
}

export const newWaterId = () => 'water-' + crypto.randomUUID();
const copySuffix = (lang: Lang) => (lang === 'pl' ? ' (kopia)' : ' (copy)');
const META = new Set(['id', 'revision', 'createdAt', 'updatedAt', 'archived', 'from']);
/** Content fields as a canonical string: key order and absent vs null never count as a change. */
function content(p: WaterProfile) {
  const canon = (v: any): any => v && typeof v === 'object' && !Array.isArray(v)
    ? Object.fromEntries(Object.keys(v).filter(k => v[k] != null).sort().map(k => [k, canon(v[k])])) : v;
  return JSON.stringify(canon(Object.fromEntries(Object.entries(p).filter(([k]) => !META.has(k)))));
}
/** A save: revision + 1 and updatedAt only when a content field changes; otherwise the same profile. */
export function editProfile(p: WaterProfile, patch: Partial<WaterProfile>, now: number): WaterProfile {
  const next = { ...p, ...patch, id: p.id, revision: p.revision, createdAt: p.createdAt, updatedAt: p.updatedAt };
  return content(next) === content(p) ? p : { ...next, revision: p.revision + 1, updatedAt: now };
}
export function duplicateProfile(p: WaterProfile, newId: string, now: number, lang: Lang): WaterProfile {
  const { archived: _a, ...rest } = p;
  return { ...rest, id: newId, name: p.name + copySuffix(lang), revision: 1, createdAt: now, updatedAt: now, from: p.id };
}
/** Only archived and updatedAt; the revision stays, so a journal snapshot still names the same water. */
export function archiveProfile(p: WaterProfile, archived: boolean, now: number): WaterProfile {
  if (!!p.archived === archived) return p;
  const { archived: _a, ...rest } = p;
  return archived ? { ...rest, archived: true, updatedAt: now } : { ...rest, updatedAt: now };
}
/** A built-in read as a distilled base, concentrate, 1000/1000 ppm, 1 L. */
export function profileFromBuiltin(id: string, newId: string, now: number, lang: Lang): WaterProfile | null {
  const r = waterRecipes.find(w => w.id === id);
  if (!r) return null;
  return { id: newId, name: r.name + copySuffix(lang), revision: 1, createdAt: now, updatedAt: now,
    base: { kind: 'distilled', gh: 0, kh: 0 }, target: { gh: r.gh, kh: r.kh }, method: 'concentrate',
    salts: { ...DEFAULT_SALTS }, concentrates: { ...DEFAULT_CONCENTRATES }, liters: 1, from: r.id };
}

/** Built-ins come first (water.json order, never stored); then active profiles by createdAt, then id; archived apart. */
export function waterList(profiles: WaterProfile[]) {
  const sorted = [...profiles].sort((a, b) => a.createdAt - b.createdAt || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0));
  return { builtins: waterRecipes, active: sorted.filter(p => !p.archived), archived: sorted.filter(p => p.archived) };
}
/** A built-in or active profile id, else null (unknown and archived ids fall back). */
export const pickable = (id: string | null | undefined, profiles: WaterProfile[]) =>
  id && (waterRecipes.some(w => w.id === id) || profiles.some(p => p.id === id && !p.archived)) ? id : null;

/** Import: invalid → rejected; new id → appended in file order; same id → replaced only by a higher revision, or equal with a newer updatedAt. */
export function mergeWaterProfiles(existing: WaterProfile[], imported: unknown[]) {
  const profiles = [...existing];
  let added = 0, replaced = 0, kept = 0, rejected = 0;
  for (const raw of imported) {
    if (!validWaterProfile(raw)) { rejected++; continue; }
    const i = profiles.findIndex(p => p.id === raw.id);
    if (i < 0) { profiles.push(raw); added++; continue; }
    const cur = profiles[i];
    if (raw.revision > cur.revision || raw.revision === cur.revision && raw.updatedAt > cur.updatedAt) { profiles[i] = raw; replaced++; }
    else kept++;
  }
  return { profiles, added, replaced, kept, rejected };
}

/** The plan a profile describes. Blend: fixed share, or solved from the target when fractionBase is null. */
export function planProfile(p: WaterProfile): { kind: 'salts'; plan: Plan } | { kind: 'blend'; blend: ReturnType<typeof blendFor> | (ReturnType<typeof blendWater> & { fractionA: number }) } {
  if (p.method === 'blend' && p.blend) {
    const f = p.blend.fractionBase;
    return { kind: 'blend', blend: f == null ? blendFor(p.base, p.blend.with, p.target, p.liters) : { ...blendWater(p.base, p.blend.with, f, p.liters), fractionA: f } };
  }
  return { kind: 'salts', plan: prepareWater({ base: p.base, target: p.target, method: p.method === 'direct' ? 'direct' : 'concentrate', liters: p.liters, concentrates: p.concentrates, salts: p.salts }) };
}
export function profileResult(p: WaterProfile): Hardness | null {
  const r = planProfile(p);
  if (r.kind === 'blend') return { gh: r.blend.gh, kh: r.blend.kh };
  return r.plan.status === 'invalid' ? null : { ...r.plan.result };
}

/** Plain deep copy; works on Svelte $state proxies, which structuredClone refuses. */
const clone = <T,>(v: T): T => JSON.parse(JSON.stringify(v));
type Composition = NonNullable<WaterSnapshot['composition']>;
/** The recorded preparation per litre (comparison.md "Water"), from the resolved plan before display rounding; inactive salts left out. */
function compositionOf(p: WaterProfile): Composition | null {
  const r = planProfile(p), L = p.liters;
  if (r.kind === 'blend') return { base: clone(p.base), baseGramsPerLitre: r.blend.aG / L };
  const plan = r.plan;
  if (plan.status === 'invalid') return null;
  const per = (c: Concentrates) => ({ hardness: c.hardness / L, buffer: c.buffer / L });
  return plan.method === 'direct'
    ? { base: clone(p.base), baseGramsPerLitre: plan.baseG / L, salts: { ...p.salts }, gramsPerLitre: per(plan.saltG!) }
    : { base: clone(p.base), baseGramsPerLitre: plan.baseG / L, salts: { ...p.salts }, concentrates: { ...p.concentrates }, gramsPerLitre: per(plan.concentrateG!) };
}
/** The immutable copy a brew records. A built-in has revision 0, a distilled base and no method (made as 1000 ppm concentrates). */
export function waterSnapshot(src: WaterProfile | WaterRecipe): WaterSnapshot | null {
  if (!('revision' in src)) {
    return { version: 1, profileId: src.id, builtin: true, revision: 0, name: src.name, base: { kind: 'distilled', gh: 0, kh: 0 },
      target: { gh: src.gh, kh: src.kh }, result: { gh: src.gh, kh: src.kh },
      composition: { base: { kind: 'distilled', gh: 0, kh: 0 }, baseGramsPerLitre: 1000 - src.gh - src.kh, salts: { ...DEFAULT_SALTS },
        concentrates: { ...DEFAULT_CONCENTRATES }, gramsPerLitre: { hardness: src.gh, buffer: src.kh } } };
  }
  const result = profileResult(src), composition = compositionOf(src);
  if (!result) return null;
  const s: WaterSnapshot = { version: 1, profileId: src.id, builtin: false, revision: src.revision, name: src.name, method: src.method,
    base: clone(src.base), target: { ...src.target }, result };
  if (src.method === 'blend' && src.blend) s.blend = { ...clone(src.blend), fractionBase: composition!.baseGramsPerLitre / 1000 };
  if (composition) s.composition = composition;
  return s;
}
/** The snapshot for a picked id (built-in or profile), or null for None / an unknown id. */
export function snapshotFor(id: string | null | undefined, profiles: WaterProfile[]): WaterSnapshot | null {
  if (!id) return null;
  const src = waterRecipes.find(w => w.id === id) ?? profiles.find(p => p.id === id && !p.archived);
  return src ? waterSnapshot(src) : null;
}

export type RepeatNote = 'same' | 'changed' | 'archived' | 'missing';
export function repeatWater(s: WaterSnapshot | null | undefined, profiles: WaterProfile[]): { pick: string | null; note: RepeatNote | null } {
  if (!s) return { pick: null, note: null };
  if (s.builtin) return waterRecipes.some(w => w.id === s.profileId) ? { pick: s.profileId, note: 'same' } : { pick: null, note: 'missing' };
  const p = profiles.find(x => x.id === s.profileId);
  if (!p) return { pick: null, note: 'missing' };
  if (p.archived) return { pick: null, note: 'archived' };
  return { pick: p.id, note: p.revision === s.revision ? 'same' : 'changed' };
}

const r1 = (x: number) => Math.round(x * 10) / 10;
export const WATER_FIELDS = ['waterProfile', 'waterGh', 'waterKh'] as const;
export type WaterField = typeof WATER_FIELDS[number];
/** The rows diffEntries appends: profile when (id, revision) differ; GH/KH when the 0.1 ppm result differs. */
export function waterDiff(a: WaterSnapshot | null | undefined, b: WaterSnapshot | null | undefined) {
  const value = (s: WaterSnapshot | null | undefined, f: WaterField) =>
    !s ? null : f === 'waterProfile' ? { name: s.name, revision: s.revision } : r1(f === 'waterGh' ? s.result.gh : s.result.kh);
  const key = (s: WaterSnapshot | null | undefined, f: WaterField) => (f === 'waterProfile' ? JSON.stringify(s ? [s.profileId, s.revision] : null) : JSON.stringify(value(s, f)));
  return WATER_FIELDS.flatMap(field => (key(a, field) === key(b, field) ? [] : [{ field, a: value(a, field), b: value(b, field) }]));
}
const chemistry = (s: WaterSnapshot) => `${r1(s.result.gh)}/${r1(s.result.kh)}`;
/** Same non-null bean, a water whose rounded result differs, newest first. Water is compared by chemistry, not by name. */
export function sameBeanOtherWater(entries: JournalEntry[], entry: JournalEntry): JournalEntry[] {
  const s = entry.waterSnapshot;
  if (!entry.beanId || !s) return [];
  return entries.filter(e => e.id !== entry.id && e.beanId === entry.beanId && e.waterSnapshot && chemistry(e.waterSnapshot) !== chemistry(s))
    .sort((a, b) => b.brewedAt - a.brewedAt || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0));
}
