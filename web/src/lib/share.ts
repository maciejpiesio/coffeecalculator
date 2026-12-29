// Share links, brew cards and the Brew Passport (1.18.0, SHARE-001..005). Spec docs/superpowers/specs/2026-12-29-sharing.md,
// schemas shared/schema/share.schema.json and roaster-recipe.schema.json, vectors shared/test-vectors/share-*.json.
// Android has the same functions with the same names (domain/Share.kt). Nothing here touches the network or storage.
import { grinders, methodById, methods, recipes as catalog, type Lang, type Recipe } from './data';
import type { JournalEntry } from './journal';
import { normalizeRecipe, validRecipeShape } from './recipes';
import { normalizeSnapshot, validSnapshot, type BrewSnapshot } from './snapshot';
import { fmtTime, type Units } from './units';
import { makeValidator } from './jsonschema';
import shareSchema from '../../../shared/schema/share.schema.json';
import roasterSchema from '../../../shared/schema/roaster-recipe.schema.json';
import snapshotSchema from '../../../shared/schema/brew-snapshot.schema.json';
import recipeSchema from '../../../shared/schema/recipe.schema.json';
import commonSchema from '../../../shared/schema/common.schema.json';
import journalSchema from '../../../shared/schema/journal.schema.json';
import configSchema from '../../../shared/schema/config.schema.json';

export const SHARE_BASE = 'https://coffee.piesio.cloud/s';
export const ENVELOPE = 1;
export const SHARE_VERSION = 1;
/** Longest whole URL a writer hands out; past it no link is made (never a cut one). */
export const SHARE_LINK_BUDGET = 4000;
/** Longest fragment a reader looks at; refused before decoding. */
export const MAX_FRAGMENT = 16384;
/** Most bytes a reader inflates (and the most a codec j payload may carry). */
export const MAX_JSON = 65536;
export const MAX_NAME = 200;
export const MAX_TEXT = 500;
export const MAX_STEPS = 64;
export const KINDS = ['recipe', 'brew', 'roaster'] as const;
export type ShareKind = (typeof KINDS)[number];

export type ShareRecipe = Omit<Recipe, 'id' | 'verified' | 'verification' | 'submittedBy'>;
export type GrinderRef = { model?: string | null; name?: string | null; setting?: string | null };
export type WaterRef = { builtin?: string | null; name: string; gh: number; kh: number; note?: string | null };
export type RoasterRecipe = {
  format: 'dial-roaster'; version: 1; id: string; revision: number; updatedOn?: string | null;
  roaster: { name: string; url?: string | null };
  coffee: { name: string; origin?: string | null; process?: string | null; flavorNotes?: string[] | null };
  recipe: ShareRecipe; grinders?: GrinderRef[] | null; water?: WaterRef | null; sourceUrl?: string | null;
};
export type ShareDoc = {
  v: 1; kind: ShareKind; ref?: { id: string; edited?: boolean | null } | null;
  recipe?: ShareRecipe; snapshot?: BrewSnapshot; roaster?: RoasterRecipe;
  coffee?: { name?: string | null; roaster?: string | null } | null; grinder?: GrinderRef | null; water?: WaterRef | null;
  result?: { rating?: number | null; taste?: string[] | null; note?: string | null } | null;
};
export type ShareOutcome = 'ok' | 'empty' | 'too-large' | 'invalid' | 'newer' | 'unsupported';
export type ShareRead = { outcome: ShareOutcome; reason?: string; version?: number; doc?: ShareDoc };

const validate = makeValidator({
  'share.schema.json': shareSchema, 'roaster-recipe.schema.json': roasterSchema, 'brew-snapshot.schema.json': snapshotSchema,
  'recipe.schema.json': recipeSchema, 'common.schema.json': commonSchema, 'journal.schema.json': journalSchema, 'config.schema.json': configSchema
});
const defs = shareSchema.$defs;
const keysOf = (s: { properties: object }) => Object.keys(s.properties);
const SHARE_RECIPE_KEYS = keysOf(defs.recipe);
const KIND_PARTS: Record<ShareKind, string[]> = { recipe: ['ref', 'recipe'], brew: ['ref', 'snapshot', 'coffee', 'grinder', 'water', 'result'], roaster: ['roaster'] };

const obj = (v: unknown): v is Record<string, any> => !!v && typeof v === 'object' && !Array.isArray(v);
/** Known keys only, null = absent; anything but an object is returned as it is (the schema refuses it). */
const pick = (o: unknown, keys: string[]) => (obj(o) ? Object.fromEntries(keys.filter(k => o[k] != null).map(k => [k, o[k]])) : o);
const shareRecipe = (r: unknown) => pick(normalizeRecipe(r), SHARE_RECIPE_KEYS);

// ---- Envelope: base64url and raw DEFLATE through the platform (CompressionStream), no dependency.
export function toBase64Url(bytes: Uint8Array): string {
  let s = '';
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
/** Strict: only A–Z a–z 0–9 - _, no padding, never a length of 4n+1. */
export function fromBase64Url(text: string): Uint8Array | null {
  if (!/^[A-Za-z0-9_-]*$/.test(text) || text.length % 4 === 1) return null;
  try {
    const bin = atob(text.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (text.length % 4)) % 4));
    return Uint8Array.from(bin, c => c.charCodeAt(0));
  } catch { return null; }
}
export const canDeflate = () => typeof CompressionStream !== 'undefined';
async function deflate(bytes: Uint8Array): Promise<Uint8Array> {
  const stream = new Blob([bytes as BlobPart]).stream().pipeThrough(new CompressionStream('deflate-raw'));
  return new Uint8Array(await new Response(stream).arrayBuffer());
}
/** Inflates at most MAX_JSON bytes: past it the stream is cancelled and the link refused, so a small link never grows to megabytes. */
async function inflate(bytes: Uint8Array): Promise<Uint8Array | 'deflate' | 'too-large'> {
  let ds: DecompressionStream;
  try { ds = new DecompressionStream('deflate-raw'); } catch { return 'deflate'; }
  const writer = ds.writable.getWriter();
  writer.write(bytes as BufferSource).catch(() => {});
  writer.close().catch(() => {});
  const reader = ds.readable.getReader();
  const chunks: Uint8Array[] = [];
  let n = 0;
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      n += value.length;
      if (n > MAX_JSON) { reader.cancel().catch(() => {}); return 'too-large'; }
      chunks.push(value);
    }
  } catch { return 'deflate'; }
  const out = new Uint8Array(n);
  let at = 0;
  for (const c of chunks) { out.set(c, at); at += c.length; }
  return out;
}

/** The share link of a document: codec z, or j where the platform has no deflate-raw. fits: within SHARE_LINK_BUDGET. */
export async function shareLink(doc: ShareDoc): Promise<{ url: string; fits: boolean }> {
  const json = new TextEncoder().encode(JSON.stringify(doc));
  const z = canDeflate();
  const url = `${SHARE_BASE}#${ENVELOPE}${z ? 'z' : 'j'}.${toBase64Url(z ? await deflate(json) : json)}`;
  return { url, fits: url.length <= SHARE_LINK_BUDGET };
}

/** A result made for one document; it counts only while that document is still the one on screen (privacy: a field deselected a moment ago never leaves in an older result). */
export type Stamped<T> = { key: string; value: T };
export const stampKey = (...parts: unknown[]) => JSON.stringify(parts);
export const fresh = <T>(s: Stamped<T> | null, key: string): T | null => (s && s.key === key ? s.value : null);
/** What the sheet may emit: the link only when made from the current document; while it is being made, nothing that carries a link. */
export function shareOutputs(linkable: boolean, linkOn: boolean, made: { url: string; fits: boolean } | null) {
  const wanted = linkable && linkOn;
  return { pending: wanted && !made, fits: made ? made.fits : true, link: wanted && made?.fits ? made.url : null };
}

/** Known fields only at every modelled level, and only the parts of the kind. Validate afterwards. */
export function normalizeShare(v: Record<string, any>): Record<string, any> {
  const kind = v.kind as ShareKind;
  const parts = KIND_PARTS[kind] ?? [];
  const d: Record<string, any> = pick(v, ['v', 'kind', ...parts.filter(p => p in v)]) as Record<string, any>;
  if ('ref' in d) d.ref = pick(d.ref, keysOf(defs.ref));
  if ('recipe' in d) d.recipe = shareRecipe(d.recipe);
  if ('snapshot' in d) d.snapshot = normalizeSnapshot(d.snapshot);
  if ('coffee' in d) d.coffee = pick(d.coffee, keysOf(defs.coffee));
  if ('grinder' in d) d.grinder = pick(d.grinder, keysOf(defs.grinder));
  if ('water' in d) d.water = pick(d.water, keysOf(defs.water));
  if ('result' in d) d.result = pick(d.result, keysOf(defs.result));
  if ('roaster' in d) d.roaster = normalizeRoaster(d.roaster);
  return d;
}
export function normalizeRoaster(v: unknown): unknown {
  const r = pick(v, keysOf(roasterSchema));
  if (!obj(r)) return r;
  const p = roasterSchema.properties;
  if ('roaster' in r) r.roaster = pick(r.roaster, keysOf(p.roaster));
  if ('coffee' in r) r.coffee = pick(r.coffee, keysOf(p.coffee));
  if ('recipe' in r) r.recipe = shareRecipe(r.recipe);
  if (Array.isArray(r.grinders)) r.grinders = r.grinders.map(g => pick(g, keysOf(defs.grinder)));
  if ('water' in r) r.water = pick(r.water, keysOf(defs.water));
  return r;
}

// Names (recipe names, coffee, roaster and grinder names) at most MAX_NAME UTF-16 units; every other string at most MAX_TEXT.
const NAME = /(\.name\.(pl|en)|\.coffee\.(name|roaster)|\.roaster\.name|\.grinders?(\[\d+\])?\.name)$/;
function withinLimits(v: unknown, path = '$'): boolean {
  if (typeof v === 'string') return v.length <= (NAME.test(path) ? MAX_NAME : MAX_TEXT);
  if (Array.isArray(v)) return v.every((x, i) => withinLimits(x, `${path}[${i}]`));
  if (obj(v)) return Object.entries(v).every(([k, x]) => (k === 'steps' && Array.isArray(x) && x.length > MAX_STEPS ? false : withinLimits(x, `${path}.${k}`)));
  return true;
}
const httpsOrEmpty = (u: unknown) => u == null || u === '' || typeof u === 'string' && /^https:\/\/[^\s]+$/.test(u);
/** The recipe part as a recipe: a placeholder id and verified false, the https source rule included. */
const recipeOk = (r: unknown) => obj(r) && validRecipeShape({ ...r, id: 'shared', verified: false });
const recipeParts = (d: ShareDoc): any[] => (d.kind === 'recipe' ? [d.recipe] : d.kind === 'brew' ? [d.snapshot?.recipe] : [d.roaster?.recipe]);

/** Reads a share link in the spec order (section 4); the first failing check decides. Stores and logs nothing. */
export async function readShare(url: string): Promise<ShareRead> {
  const hash = url.indexOf('#');
  const frag = hash < 0 ? '' : url.slice(hash + 1);
  if (!frag) return { outcome: 'empty' };
  if (frag.length > MAX_FRAGMENT) return { outcome: 'too-large' };
  const m = /^(\d+)([a-z])\.(.+)$/s.exec(frag);
  if (!m || Number(m[1]) === 0) return bad('envelope');
  if (Number(m[1]) > ENVELOPE) return { outcome: 'newer', version: Number(m[1]) };
  const codec = m[2];
  if (codec !== 'z' && codec !== 'j') return { outcome: 'unsupported', reason: 'codec' };
  const raw = fromBase64Url(m[3]);
  if (!raw) return bad('base64');
  let bytes: Uint8Array;
  if (codec === 'z') {
    const r = await inflate(raw);
    if (r === 'too-large') return { outcome: 'too-large' };
    if (r === 'deflate') return bad('deflate');
    bytes = r;
  } else {
    if (raw.length > MAX_JSON) return { outcome: 'too-large' };
    bytes = raw;
  }
  let text: string;
  try { text = new TextDecoder('utf-8', { fatal: true }).decode(bytes); } catch { return bad('utf8'); }
  let v: unknown;
  try { v = JSON.parse(text); } catch { return bad('json'); }
  return readDoc(v);
}
const bad = (reason: string): ShareRead => ({ outcome: 'invalid', reason });
/** Checks 10 on (section 4) of a parsed document: version, kind, normalise, schema, limits, recipe, method. */
function readDoc(v: unknown): ShareRead {
  if (!obj(v)) return bad('json');
  if (typeof v.v === 'number' && v.v > SHARE_VERSION) return { outcome: 'newer', version: v.v };
  if (v.v !== SHARE_VERSION) return bad('version');
  if (typeof v.kind === 'string' && v.kind && !(KINDS as readonly string[]).includes(v.kind)) return { outcome: 'unsupported', reason: 'kind' };
  const d = normalizeShare(v);
  if (d.kind === 'roaster' && obj(d.roaster) && typeof d.roaster.version === 'number' && d.roaster.version > 1) return { outcome: 'newer', version: d.roaster.version };
  if (validate(shareSchema, d, 'share.schema.json').length) return bad('schema');
  const doc = d as ShareDoc;
  if (!withinLimits(doc)) return bad('limits');
  if (doc.kind === 'roaster' && !(httpsOrEmpty(doc.roaster!.roaster.url) && httpsOrEmpty(doc.roaster!.sourceUrl))) return bad('url');
  if (!recipeParts(doc).every(recipeOk)) return bad('recipe');
  if (doc.kind === 'brew') {
    const s = doc.snapshot!;
    if (!validSnapshot({ ...s, recipe: { ...s.recipe, id: 'shared', verified: false } })) return bad('snapshot');
  }
  if (!recipeParts(doc).every(r => methods.some(x => x.id === r.method))) return { outcome: 'unsupported', reason: 'method' };
  return { outcome: 'ok', doc };
}

// ---- Matching and import (section 5).
const TRUST = ['id', 'verified', 'verification', 'scalingPolicy', 'submittedBy'];
/** Canonical content: no trust fields, null = absent, keys sorted, arrays in order. */
function canon(v: unknown): string {
  if (Array.isArray(v)) return `[${v.map(canon).join(',')}]`;
  if (obj(v)) return `{${Object.keys(v).filter(k => v[k] != null).sort().map(k => JSON.stringify(k) + ':' + canon(v[k])).join(',')}}`;
  return JSON.stringify(v);
}
const content = (r: unknown) => canon(obj(r) ? Object.fromEntries(Object.entries(r).filter(([k]) => !TRUST.includes(k))) : r);
/** The recipe a document would save. */
export const shareRecipeOf = (d: ShareDoc): ShareRecipe => (d.kind === 'recipe' ? d.recipe! : d.kind === 'brew' ? d.snapshot!.recipe : d.roaster!.recipe);

export type ShareMatch = { match: 'catalog' | 'duplicate' | 'new'; id?: string; basedOn: string | null };
/** catalog: kind recipe equal to its catalog recipe; duplicate: equal to an own recipe; new: anything else (basedOn: a catalog ref that differs). */
export function resolveShare(doc: ShareDoc, own: readonly Recipe[]): ShareMatch {
  const c = content(shareRecipeOf(doc));
  const ref = doc.kind === 'roaster' ? undefined : doc.ref?.id;
  const cat = ref ? catalog.find(r => r.id === ref) : undefined;
  if (doc.kind === 'recipe' && cat && content(cat) === c) return { match: 'catalog', id: cat.id, basedOn: null };
  const dup = own.find(r => content(r) === c);
  if (dup) return { match: 'duplicate', id: dup.id, basedOn: null };
  return { match: 'new', basedOn: cat ? cat.id : null };
}
/** What Save writes: a new own recipe, always a fresh id, never verified, no verification or submittedBy. */
export function savedRecipe(doc: ShareDoc, uuid: () => string = () => crypto.randomUUID()): Recipe {
  const r = JSON.parse(JSON.stringify(shareRecipeOf(doc)));
  for (const k of TRUST) delete r[k];
  return { ...r, id: 'mine-' + uuid(), verified: false };
}

// ---- Writers (section 3.2).
const payload = (r: Recipe | ShareRecipe): ShareRecipe => shareRecipe(JSON.parse(JSON.stringify(r))) as ShareRecipe;
/** A recipe as it is (dose, ratio and 4:6 untouched). Catalog: ref {id, edited: false}; own and community: no ref. */
export function recipeDoc(r: Recipe): ShareDoc {
  const fromCatalog = catalog.some(c => c.id === r.id);
  return { v: 1, kind: 'recipe', ...(fromCatalog ? { ref: { id: r.id, edited: false } } : {}), recipe: payload(r) };
}
export type BrewParts = { coffee?: string | null; roaster?: string | null; grinderModel?: string | null; grinderName?: string | null; setting?: string | null;
  water?: WaterRef | null; rating?: number | null; taste?: string[] | null; note?: string | null };
/** A brew: the snapshot (bean and grinder null, recipe id the catalog id or "shared", verified false) plus every part; pickParts filters them. */
export function brewDoc(s: BrewSnapshot, parts: BrewParts = {}): ShareDoc {
  const refId = catalog.some(c => c.id === s.recipe.id) ? s.recipe.id : null;
  const recipe = { ...JSON.parse(JSON.stringify(s.recipe)), id: refId ?? 'shared', verified: false };
  delete recipe.verification; delete recipe.submittedBy;
  const snapshot = { ...JSON.parse(JSON.stringify(s)), recipe, bean: null, grinder: null } as BrewSnapshot;
  const p = parts;
  const doc: ShareDoc = { v: 1, kind: 'brew', ...(refId ? { ref: { id: refId } } : {}), snapshot };
  if (p.coffee || p.roaster) doc.coffee = { name: p.coffee || null, roaster: p.roaster || null };
  if (p.grinderName || p.setting) doc.grinder = { model: p.grinderModel ?? null, name: p.grinderName || null, setting: p.setting || null };
  if (p.water) doc.water = p.water;
  if (p.rating != null || p.taste?.length || p.note) doc.result = { rating: p.rating ?? null, taste: p.taste?.length ? p.taste : null, note: p.note || null };
  return doc;
}
/**
 * Brew Passport of a journal entry: its snapshot plus every part the entry has. A legacy entry (no snapshot) gets a document
 * for the card and the text only (linkable false): nothing is fabricated, and absent values stay absent.
 */
export function journalShare(e: JournalEntry, roaster?: string | null): { doc: ShareDoc; linkable: boolean } {
  const w = e.waterSnapshot;
  const parts: BrewParts = { coffee: e.bean, roaster, grinderModel: grinders.some(g => g.id === e.grinderId) ? e.grinderId : null, grinderName: e.grinderName,
    setting: e.grind, water: w ? { builtin: w.builtin ? w.profileId : null, name: w.name, gh: w.result.gh, kh: w.result.kh } : null,
    rating: e.rating, taste: e.taste, note: e.note };
  if (e.brewSnapshot) return { doc: brewDoc(e.brewSnapshot, parts), linkable: true };
  const recipe = { method: e.method, name: e.recipeName, dose: e.dose, water: e.water, tempC: e.tempC ?? undefined, timeSec: e.timeSec ?? undefined } as unknown as Recipe;
  const snapshot = { recipe, ratio: e.ratio, method: { id: e.method, absorption: 0, yieldBased: !!methodById(e.method)?.yieldBased } } as unknown as BrewSnapshot;
  return { doc: { ...brewDoc({ ...snapshot, recipe: { ...recipe, id: 'shared' } } as BrewSnapshot, parts) }, linkable: false };
}
/** The document the link carries: privacy fields decide its parts; the recipe always travels whole. */
export function pickParts(doc: ShareDoc, fields: readonly string[]): ShareDoc {
  if (doc.kind !== 'brew') return doc;
  const has = (f: string) => fields.includes(f);
  const clean = <T extends object>(o: T) => { const x = Object.fromEntries(Object.entries(o).filter(([, v]) => v != null && !(Array.isArray(v) && !v.length))); return Object.keys(x).length ? x as T : undefined; };
  const out: ShareDoc = { v: 1, kind: 'brew', ...(doc.ref ? { ref: doc.ref } : {}), snapshot: doc.snapshot };
  const coffee = doc.coffee && clean({ name: has('coffee') ? doc.coffee.name : null, roaster: has('roaster') ? doc.coffee.roaster : null });
  const grinder = doc.grinder && clean({ ...(has('grinder') ? { model: doc.grinder.model, name: doc.grinder.name } : {}), setting: has('setting') ? doc.grinder.setting : null });
  const result = doc.result && clean({ rating: has('rating') ? doc.result.rating : null, taste: has('taste') ? doc.result.taste : null, note: has('note') ? doc.result.note : null });
  if (coffee) out.coffee = coffee;
  if (grinder && (grinder.name || grinder.setting)) out.grinder = grinder;
  if (doc.water && has('waterProfile')) out.water = doc.water;
  if (result) out.result = result;
  return out;
}

// ---- Card and passport content (section 7.1, 8).
export const SHARE_FIELDS = ['coffee', 'roaster', 'method', 'recipe', 'dose', 'water', 'ratio', 'temp', 'grinder', 'setting', 'time', 'waterProfile', 'taste', 'rating', 'note', 'branding'] as const;
export type ShareField = (typeof SHARE_FIELDS)[number];
export const DEFAULT_OFF: readonly ShareField[] = ['note'];
export const DEFAULT_FIELDS: ShareField[] = SHARE_FIELDS.filter(f => !DEFAULT_OFF.includes(f));
/** Kept fields, or the default for a missing or invalid value. */
export const validFields = (v: unknown): v is ShareField[] => Array.isArray(v) && v.every(x => (SHARE_FIELDS as readonly unknown[]).includes(x));
export const CARD_FORMATS = {
  portrait: { width: 1080, height: 1350, maxRows: 9 },
  story: { width: 1080, height: 1920, maxRows: 12, safeTop: 240, safeBottom: 240 },
  square: { width: 1080, height: 1080, maxRows: 6 }
} as const;
export type CardFormat = keyof typeof CARD_FORMATS;

export type ShareRow = { key: string; label: string; value: string };
export type ShareModel = { title: string; subtitle: string; rows: ShareRow[]; brand: boolean };
const LABELS: Record<string, Record<Lang, string>> = {
  dose: { pl: 'Kawa', en: 'Coffee' }, water: { pl: 'Woda', en: 'Water' }, yield: { pl: 'Uzysk', en: 'Yield' }, ice: { pl: 'Lód', en: 'Ice' },
  bypass: { pl: 'Bypass', en: 'Bypass' }, ratio: { pl: 'Proporcja', en: 'Ratio' }, temp: { pl: 'Temperatura', en: 'Temperature' },
  grinder: { pl: 'Młynek', en: 'Grinder' }, setting: { pl: 'Mielenie', en: 'Grind' }, time: { pl: 'Czas', en: 'Time' },
  waterProfile: { pl: 'Profil wody', en: 'Water profile' }, taste: { pl: 'Smak', en: 'Taste' }, rating: { pl: 'Ocena', en: 'Rating' },
  note: { pl: 'Notatka', en: 'Note' }
};
// The journal taste labels (i18n.ts), copied so the shared text never depends on UI strings changing.
const TASTE: Record<string, Record<Lang, string>> = {
  sour: { pl: 'zbyt kwaśny', en: 'too acidic' }, bitter: { pl: 'zbyt gorzki', en: 'too bitter' }, weak: { pl: 'zbyt słaby', en: 'too weak' },
  strong: { pl: 'zbyt mocny', en: 'too strong' }, astringent: { pl: 'cierpki', en: 'astringent' }, flat: { pl: 'płaski', en: 'flat' },
  balanced: { pl: 'zrównoważony', en: 'balanced' }
};
/** Fixed formatting, never toLocaleString: half-up, no grouping, decimal comma in pl. */
export function numText(x: number, digits: number, lang: Lang): string {
  const f = 10 ** digits;
  const s = String(Math.round(x * f) / f);
  return lang === 'pl' ? s.replace('.', ',') : s;
}
const mass = (g: number, u: Units, lang: Lang) => (u === 'imperial' ? `${numText(g / 28.3495, 2, lang)} oz` : `${numText(g, g < 100 ? 1 : 0, lang)} g`);
const temp = (c: number, u: Units, lang: Lang) => (u === 'imperial' ? `${numText((c * 9) / 5 + 32, 0, lang)} °F` : `${numText(c, 0, lang)} °C`);

/** The one content model behind the card image and the passport text. */
export function shareRows(doc: ShareDoc, fields: readonly string[], lang: Lang, units: Units): ShareModel {
  const has = (f: string) => fields.includes(f);
  const r = shareRecipeOf(doc);
  const ro = doc.roaster;
  const coffee = ro ? { name: ro.coffee.name, roaster: ro.roaster.name } : doc.coffee ?? null;
  const grinder = ro ? ro.grinders?.[0] ?? null : doc.grinder ?? null;
  const water = ro ? ro.water ?? null : doc.water ?? null;
  const result = doc.result ?? null;
  const method = methodById(r.method);
  const yieldBased = doc.snapshot ? doc.snapshot.method.yieldBased : !!method?.yieldBased;
  const name = r.name[lang];
  const title = has('coffee') && coffee?.name ? coffee.name : name;
  const subtitle = [has('roaster') ? coffee?.roaster : null, has('method') ? method?.name[lang] ?? r.method : null, has('recipe') && name !== title ? name : null]
    .filter(Boolean).join(' · ');
  const rows: ShareRow[] = [];
  const row = (key: string, value: string) => rows.push({ key, label: LABELS[key][lang], value });
  if (has('dose')) row('dose', mass(r.dose, units, lang));
  if (has('water')) {
    row(yieldBased ? 'yield' : 'water', mass(r.water, units, lang));
    if (r.ice != null) row('ice', mass(r.ice, units, lang));
    if (r.bypass != null) row('bypass', mass(r.bypass, units, lang));
  }
  if (has('ratio')) row('ratio', `1:${numText(doc.snapshot ? doc.snapshot.ratio : r.water / r.dose, 1, lang)}`);
  if (has('temp') && r.tempC != null) row('temp', temp(r.tempC, units, lang));
  const setting = has('setting') ? grinder?.setting : null;
  if (has('grinder') && grinder?.name) row('grinder', grinder.name + (setting ? ' · ' + setting : ''));
  else if (setting) row('setting', setting);
  if (has('time') && r.timeSec != null) row('time', fmtTime(r.timeSec));
  if (has('waterProfile') && water) row('waterProfile', `${water.name} · GH ${numText(water.gh, 1, lang)} · KH ${numText(water.kh, 1, lang)} ppm`);
  if (has('taste') && result?.taste?.length) row('taste', result.taste.map(t => TASTE[t]?.[lang] ?? t).join(', '));
  if (has('rating') && result?.rating != null) row('rating', `${result.rating}/5`);
  if (has('note') && result?.note?.trim()) row('note', result.note.replace(/\s+/g, ' ').trim());
  return { title, subtitle, rows, brand: has('branding') };
}
export const cardFits = (m: ShareModel, f: CardFormat) => m.rows.length <= CARD_FORMATS[f].maxRows;

/** The Brew Passport text: header, title and subtitle, one "Label: value" per row, the link; groups split by an empty line. */
export function passportText(m: ShareModel, lang: Lang, link: string | null): string {
  const groups = [
    m.brand ? [lang === 'pl' ? 'Dial · Paszport parzenia' : 'Dial · Brew Passport'] : [],
    [m.title, m.subtitle].filter(Boolean),
    m.rows.map(r => `${r.label}: ${r.value}`),
    link ? [link] : []
  ].filter(g => g.length);
  return groups.map(g => g.join('\n')).join('\n\n');
}

/** dial-<slug>-<format>.png: the title in lower case, diacritics folded, other characters as "-", at most 40. */
export function cardFileName(title: string, format: CardFormat): string {
  const slug = title.toLowerCase().replace(/ł/g, 'l').normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 40).replace(/-+$/, '');
  return `dial-${slug || 'brew'}-${format}.png`;
}

/** The coffee a roaster import may add (checkbox, off by default): a new id, no stock. */
export function roasterBean(doc: ShareDoc, id: string) {
  const ro = doc.roaster!;
  return { id, name: ro.coffee.name, roaster: ro.roaster.name, origin: ro.coffee.origin ?? null, process: ro.coffee.process ?? null,
    flavorNotes: ro.coffee.flavorNotes?.length ? [...ro.coffee.flavorNotes] : null };
}

/** A roaster file (My recipes → Import): the document checks of a link, as kind roaster, with the MAX_JSON limit and no fragment limit. */
export function readRoasterFile(raw: string): ShareRead | null {
  let v: unknown;
  try { v = JSON.parse(raw); } catch { return null; }
  if (!obj(v) || v.format !== 'dial-roaster') return null;
  if (new TextEncoder().encode(raw).length > MAX_JSON) return { outcome: 'too-large' };
  return readDoc({ v: SHARE_VERSION, kind: 'roaster', roaster: v });
}

// A file read in My recipes opens the /s preview in memory: a file may be past MAX_FRAGMENT, so it never goes through a link.
let opened: ShareRead | null = null;
export const openShareFile = (r: ShareRead) => { opened = r; };
/** The file waiting for the preview, once. */
export const takeShareFile = () => { const r = opened; opened = null; return r; };
