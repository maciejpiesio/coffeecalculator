// IndexedDB for data that several tabs change: own recipes (one record per id) and the brew session.
// Every write is a transaction that reads the stored record first, so a tab never writes from its stale memory.
// Small preferences (settings, last started configuration, gear order) stay in localStorage.
import type { Recipe } from './data';
import type { Session } from './session';
import { withEvent, type RecEvent, type Recommendation } from './insight';
import { mergeJournal, sortJournal, validEntry, type JournalEntry, type JournalNotes } from './journal';
import { remapGrinderJournal, mergeGrinderInstances, validGrinderInstance, type GrinderInstance } from './grinder';
import { mergeWaterProfiles, validWaterProfile, type WaterProfile } from './waterProfiles';
import { matchingImage, mergeBeans, normalizeBean, validBean, withEvents, type Bean, type FileImages, type StockEvent } from './beans';

import { validRecipe } from './recipes';
import { makeValidator } from './jsonschema';
import storedSchema0 from '../../../shared/schema/recipe.schema.json';
import storedSchema1 from '../../../shared/schema/journal.schema.json';
import storedSchema2 from '../../../shared/schema/bean.schema.json';
import storedSchema3 from '../../../shared/schema/water-profile.schema.json';
import storedSchema4 from '../../../shared/schema/grinder-instance.schema.json';
import storedSchema5 from '../../../shared/schema/grinders.schema.json';
import storedSchema6 from '../../../shared/schema/common.schema.json';
import storedSchema7 from '../../../shared/schema/brew-snapshot.schema.json';
import storedSchema8 from '../../../shared/schema/recommendation.schema.json';
import storedSchema9 from '../../../shared/schema/config.schema.json';

export const DB = 'dial';
export const DB_VERSION = 6;
/** id + monotonic revision; a deleted recipe keeps a tombstone so a late write cannot bring it back. */
export type RecipeRec = { id: string; rev: number; deleted: boolean; recipe: Recipe | null };
export type SessionRec = { rev: number; s: Session | null };
export type Migration = { v: 1; recipes: number; session: boolean; at: number };

const req = <T>(r: IDBRequest<T>) => new Promise<T>((ok, fail) => { r.onsuccess = () => ok(r.result); r.onerror = () => fail(r.error); });

/** Opens the database; null when IndexedDB is unavailable (the app then runs in temporary mode). */
export function openDb(onNewerVersion: () => void): Promise<IDBDatabase | null> {
  return new Promise((ok) => {
    let r: IDBOpenDBRequest;
    try { r = indexedDB.open(DB, DB_VERSION); } catch { return ok(null); }
    r.onupgradeneeded = () => {
      const db = r.result;
      if (!db.objectStoreNames.contains('recipes')) db.createObjectStore('recipes', { keyPath: 'id' });
      if (!db.objectStoreNames.contains('journal')) db.createObjectStore('journal', { keyPath: 'id' });
      if (!db.objectStoreNames.contains('beans')) db.createObjectStore('beans', { keyPath: 'id' });
      if (!db.objectStoreNames.contains('kv')) db.createObjectStore('kv');
      // Bean package images (version 4): key = image id, value = Blob.
      if (!db.objectStoreNames.contains('images')) db.createObjectStore('images');
      // Water profiles (version 5): one record per profile id with a revision.
      if (!db.objectStoreNames.contains('water')) db.createObjectStore('water', { keyPath: 'id' });
      // My grinders (version 6, Grinder Lab): one record per instance id with a revision and a delete tombstone.
      if (!db.objectStoreNames.contains('grinders')) db.createObjectStore('grinders', { keyPath: 'id' });
    };
    r.onsuccess = () => {
      // A newer client in another tab upgrades the schema: close, and ask this (older) tab to reload, never write over it.
      r.result.onversionchange = () => { r.result.close(); onNewerVersion(); };
      ok(r.result);
    };
    r.onerror = () => { if (r.error?.name === 'VersionError') onNewerVersion(); ok(null); };
    r.onblocked = () => ok(null);
  });
}

/** Runs fn in one transaction and resolves with its value once the transaction has committed. */
export function tx<T>(db: IDBDatabase, stores: string[], mode: IDBTransactionMode, fn: (t: IDBTransaction) => Promise<T>): Promise<T> {
  return new Promise((ok, fail) => {
    let t: IDBTransaction;
    try { t = db.transaction(stores, mode); } catch (e) { return fail(e); }
    let value: T;
    fn(t).then((v) => { value = v; }, (e) => { try { t.abort(); } catch { /* already done */ } fail(e); });
    t.oncomplete = () => ok(value);
    t.onerror = () => fail(t.error);
    t.onabort = () => fail(t.error ?? Error('aborted'));
  });
}

const validMarker = (m: any): m is Migration => !!m && m.v === 1 && Number.isInteger(m.recipes) && typeof m.session === 'boolean';

/**
 * Copies the legacy localStorage data, reads it back, and only then writes the marker:
 * 1. one transaction copies the recipes and the session; ids and a session already there are kept (a rerun is a no-op);
 * 2. a read checks that every legacy recipe has a record (a tombstone counts: the user deleted it later) and that a
 *    legacy session has a stored record;
 * 3. the marker is written in its own transaction.
 * A run stopped anywhere leaves no marker and runs again on the next start. A marker whose records are missing
 * (storage partly cleared) or a damaged marker counts as no marker. The legacy keys are not removed in this release.
 */
export async function migrate(db: IDBDatabase, legacy: { recipes: Recipe[]; session: Session | null }, now: number): Promise<boolean> {
  const verified = async () => {
    const all = await tx(db, ['recipes'], 'readonly', (t) => req(t.objectStore('recipes').getAll() as IDBRequest<RecipeRec[]>));
    const session = await getSession(db);
    return legacy.recipes.every((r) => all.some((x) => x.id === r.id)) && (!legacy.session || session.rev > 0);
  };
  const marker = await tx(db, ['kv'], 'readonly', (t) => req(t.objectStore('kv').get('migrated')));
  if (validMarker(marker) && (await verified())) return true;
  await tx(db, ['recipes', 'kv'], 'readwrite', async (t) => {
    const recipes = t.objectStore('recipes'), kv = t.objectStore('kv');
    for (const r of legacy.recipes) if (!(await req(recipes.get(r.id)))) await req(recipes.put({ id: r.id, rev: 1, deleted: false, recipe: r } satisfies RecipeRec));
    if (legacy.session && !(await req(kv.get('session')))) await req(kv.put({ rev: 1, s: legacy.session } satisfies SessionRec, 'session'));
  });
  if (!(await verified())) return false;
  await tx(db, ['kv'], 'readwrite', (t) => req(t.objectStore('kv').put({ v: 1, recipes: legacy.recipes.length, session: !!legacy.session, at: now } satisfies Migration, 'migrated')));
  return true;
}


const storedSchemas: Record<string, any> = { 'recipe.schema.json': storedSchema0, 'journal.schema.json': storedSchema1, 'bean.schema.json': storedSchema2, 'water-profile.schema.json': storedSchema3, 'grinder-instance.schema.json': storedSchema4, 'grinders.schema.json': storedSchema5, 'common.schema.json': storedSchema6, 'brew-snapshot.schema.json': storedSchema7, 'recommendation.schema.json': storedSchema8, 'config.schema.json': storedSchema9 };
const storedValidator = makeValidator(storedSchemas);
/** Drop unknown fields recursively, without coercing types or repairing invalid recognized values. */
function normalizeStored(value: any, file: string, schema = storedSchemas[file]): any {
  if (schema.$ref) {
    const [target, source] = storedValidator.resolve(schema.$ref, file);
    return normalizeStored(value, source, target);
  }
  if (schema.anyOf) {
    for (const branch of schema.anyOf) {
      const candidate = normalizeStored(value, file, branch);
      if (!storedValidator(branch, candidate, file).length) return candidate;
    }
    return value;
  }
  if (Array.isArray(value) && schema.items) return value.map(v => normalizeStored(v, file, schema.items));
  if (value && typeof value === 'object' && !Array.isArray(value) && schema.properties) {
    return Object.fromEntries(Object.entries(value).filter(([k]) => Object.hasOwn(schema.properties, k))
      .map(([k, v]) => [k, normalizeStored(v, file, schema.properties[k])]));
  }
  return value;
}

/** Originals stay untouched in IndexedDB for recovery; only live, recognized content enters normal export. */
async function readRecords<T extends { id: string }>(db: IDBDatabase, store: string, field: string, schema: string,
  valid: (value: any) => value is T, onInvalid?: (count: number) => void): Promise<T[]> {
  const records = await tx(db, [store], 'readonly', t => req(t.objectStore(store).getAll()));
  const live: T[] = [];
  let invalid = 0;
  for (const r of records) {
    if (!r || typeof r.id !== 'string' || !r.id || !Number.isInteger(r.rev) || r.rev < 1 ||
      (store !== 'water' && typeof r.deleted !== 'boolean')) { invalid++; continue; }
    if (store !== 'water' && r.deleted) { if (r[field] !== null) invalid++; continue; }
    const value = normalizeStored(r[field], schema);
    if (valid(value) && value.id === r.id) live.push(value); else invalid++;
  }
  onInvalid?.(invalid);
  return live;
}

export function listRecipes(db: IDBDatabase, onInvalid?: (count: number) => void): Promise<Recipe[]> {
  return readRecords(db, 'recipes', 'recipe', 'recipe.schema.json', validRecipe, onInvalid);
}

export type Write = 'added' | 'same' | 'deleted' | 'conflict';
/**
 * Adds one recipe under its id. The same content again is a no-op (idempotent import); a tombstone is never revived;
 * different content under an existing id is a conflict and changes nothing (the caller keeps both under a new id).
 */
export function addRecipe(db: IDBDatabase, r: Recipe): Promise<Write> {
  return tx(db, ['recipes'], 'readwrite', t => addRecipeIn(t.objectStore('recipes'), r));
}
async function addRecipeIn(store: IDBObjectStore, r: Recipe): Promise<Write> {
  const cur = (await req(store.get(r.id))) as RecipeRec | undefined;
  if (cur?.deleted) return 'deleted';
  if (cur) return JSON.stringify(cur.recipe) === JSON.stringify(r) ? 'same' : 'conflict';
  await req(store.put({ id: r.id, rev: 1, deleted: false, recipe: r } satisfies RecipeRec));
  return 'added';
}

export function deleteRecipe(db: IDBDatabase, id: string): Promise<void> {
  return tx(db, ['recipes'], 'readwrite', async (t) => {
    const store = t.objectStore('recipes');
    const cur = (await req(store.get(id))) as RecipeRec | undefined;
    await req(store.put({ id, rev: (cur?.rev ?? 0) + 1, deleted: true, recipe: null } satisfies RecipeRec));
  });
}

export type FavoritesRec = { rev: number; ids: string[] };
export async function getFavorites(db: IDBDatabase): Promise<FavoritesRec> {
  return (await tx(db, ['kv'], 'readonly', t => req(t.objectStore('kv').get('favorites')))) ?? { rev: 0, ids: [] };
}
/** An existing record, including an empty list, means migration already completed. */
export function migrateFavorites(db: IDBDatabase, ids: string[]): Promise<void> {
  return tx(db, ['kv'], 'readwrite', async t => {
    const kv = t.objectStore('kv');
    if (!(await req(kv.get('favorites')))) await req(kv.put({ rev: 1, ids: [...new Set(ids)] } satisfies FavoritesRec, 'favorites'));
  });
}
/** Change only the tapped id, preserving stars saved by other tabs. */
export function setFavorite(db: IDBDatabase, id: string, on: boolean): Promise<FavoritesRec> {
  return tx(db, ['kv'], 'readwrite', async t => {
    const kv = t.objectStore('kv');
    const cur: FavoritesRec = (await req(kv.get('favorites'))) ?? { rev: 0, ids: [] };
    const rec = { rev: cur.rev + 1, ids: on ? [...new Set([...cur.ids, id])] : cur.ids.filter(x => x !== id) };
    await req(kv.put(rec, 'favorites'));
    return rec;
  });
}

export async function getSession(db: IDBDatabase): Promise<SessionRec> {
  return ((await tx(db, ['kv'], 'readonly', (t) => req(t.objectStore('kv').get('session')))) as SessionRec | undefined) ?? { rev: 0, s: null };
}

/**
 * Applies fn to the stored session inside one transaction and bumps the revision. fn returns undefined to change
 * nothing (an idempotent command, or a command for another session id). Resolves with the stored record and whether it changed.
 */
export function updateSession(db: IDBDatabase, fn: (cur: Session | null, rev: number) => Session | null | undefined): Promise<{ rec: SessionRec; changed: boolean }> {
  return tx(db, ['kv'], 'readwrite', async (t) => {
    const kv = t.objectStore('kv');
    const cur = ((await req(kv.get('session'))) as SessionRec | undefined) ?? { rev: 0, s: null };
    const next = fn(cur.s, cur.rev);
    if (next === undefined) return { rec: cur, changed: false };
    const rec = { rev: cur.rev + 1, s: next };
    await req(kv.put(rec, 'session'));
    return { rec, changed: true };
  });
}

/** The tab that runs the brew clock: a lease in IndexedDB, so no Web Locks are needed. */
export type Lease = { tab: string; until: number };
export const LEASE_MS = 3000;
/**
 * Takes or renews the clock lease in one transaction: when it is this tab's, free, or expired, or when steal is set
 * (the tab the user looks at). Resolves true when this tab holds it.
 */
export function claimClock(db: IDBDatabase, tab: string, now: number, steal: boolean): Promise<boolean> {
  return tx(db, ['kv'], 'readwrite', async (t) => {
    const kv = t.objectStore('kv');
    const cur = (await req(kv.get('clock'))) as Lease | undefined;
    if (!steal && cur && cur.tab !== tab && cur.until > now && cur.until - now <= LEASE_MS) return false;
    await req(kv.put({ tab, until: now + LEASE_MS } satisfies Lease, 'clock'));
    return true;
  });
}
/** Gives the lease up (tab closing), so another tab takes over at once. */
export function releaseClock(db: IDBDatabase, tab: string): Promise<void> {
  return tx(db, ['kv'], 'readwrite', async (t) => {
    const kv = t.objectStore('kv');
    const cur = (await req(kv.get('clock'))) as Lease | undefined;
    if (cur?.tab === tab) await req(kv.delete('clock'));
  });
}

export type JournalChange = { rev: number; id: string; entry: JournalEntry | null };
export async function journalRevision(db: IDBDatabase): Promise<number> {
  return (await tx(db, ['kv'], 'readonly', t => req(t.objectStore('kv').get('journalRevision')))) ?? 0;
}
async function bumpJournal(t: IDBTransaction): Promise<number> {
  const kv = t.objectStore('kv'), rev = ((await req(kv.get('journalRevision'))) ?? 0) + 1;
  await req(kv.put(rev, 'journalRevision'));
  return rev;
}
export type JournalRec = { id: string; rev: number; deleted: boolean; entry: JournalEntry | null };
export async function listJournal(db: IDBDatabase, onInvalid?: (count: number) => void): Promise<JournalEntry[]> {
  return sortJournal(await readRecords(db, 'journal', 'entry', 'journal.schema.json', validEntry, onInvalid));
}
/** Only annotations can change; a stale form never changes the snapshot or revives a deleted entry. */
export function saveJournal(db: IDBDatabase, entry: JournalEntry, notes: JournalNotes, onChange?: (change: JournalChange) => void): Promise<boolean> {
  return tx(db, ['journal', 'kv'], 'readwrite', async t => {
    const store = t.objectStore('journal');
    const cur = await req(store.get(entry.id)) as JournalRec | undefined;
    if (cur?.deleted) return false;
    const snapshot = cur?.entry ?? entry;
    const next = { ...snapshot, bean: notes.bean, grind: notes.grind, rating: notes.rating, note: notes.note, beanId: 'beanId' in notes ? notes.beanId : snapshot.beanId,
      taste: 'taste' in notes ? notes.taste : snapshot.taste, tasteDetail: 'tasteDetail' in notes ? notes.tasteDetail : snapshot.tasteDetail };
    if (!validEntry(next)) return false;
    await req(store.put({ id: entry.id, rev: (cur?.rev ?? 0) + 1, deleted: false, entry: next } satisfies JournalRec));
    return { rev: await bumpJournal(t), id: next.id, entry: next };
  }).then(change => { if (change) onChange?.(change); return !!change; });
}
/**
 * Accept or dismiss a recommendation (ENGINE-001): the event goes on the stored record while its inputs still hold,
 * else on the fresh one; the entry's brew values never change.
 */
export function saveRecommendation(db: IDBDatabase, fresh: Recommendation, event: RecEvent, onChange?: (change: JournalChange) => void): Promise<boolean> {
  return tx(db, ['journal', 'kv'], 'readwrite', async t => {
    const store = t.objectStore('journal');
    const cur = await req(store.get(fresh.from)) as JournalRec | undefined;
    if (!cur?.entry || cur.deleted) return false;
    const next = { ...cur.entry, recommendation: withEvent(cur.entry, fresh, event) };
    if (!validEntry(next)) return false;
    await req(store.put({ id: cur.id, rev: cur.rev + 1, deleted: false, entry: next } satisfies JournalRec));
    return { rev: await bumpJournal(t), id: next.id, entry: next };
  }).then(change => { if (change) onChange?.(change); return !!change; });
}
export function deleteJournal(db: IDBDatabase, id: string, onChange?: (change: JournalChange) => void): Promise<void> {
  return tx(db, ['journal', 'kv'], 'readwrite', async t => {
    const store = t.objectStore('journal');
    const cur = await req(store.get(id)) as JournalRec | undefined;
    await req(store.put({ id, rev: (cur?.rev ?? 0) + 1, deleted: true, entry: null } satisfies JournalRec));
    return { rev: await bumpJournal(t), id, entry: null };
  }).then(change => { onChange?.(change); });
}
export function importJournal(db: IDBDatabase, imported: unknown[]): Promise<{ added: number; rejected: number }> {
  return tx(db, ['journal', 'kv'], 'readwrite', t => importJournalIn(t.objectStore('journal'), imported));
}
async function importJournalIn(store: IDBObjectStore, imported: unknown[]): Promise<{ added: number; rejected: number }> {
  const ids = new Set(await req(store.getAllKeys()));
  const result = mergeJournal([], imported);
  let added = 0;
  for (const entry of result.entries) {
    if (ids.has(entry.id)) continue;
    await req(store.put({ id: entry.id, rev: 1, deleted: false, entry } satisfies JournalRec));
    added++;
  }
  if (added) await bumpJournal(store.transaction);
  return { added, rejected: result.rejected };
}
export type ImportResult = { added: number; rejected: number; beansAdded?: number; beansRejected?: number; eventsAdded?: number; imagesMissing?: number;
  waterAdded?: number; waterReplaced?: number; waterRejected?: number;
  grindersAdded?: number; grindersRejected?: number; grinderConflicts?: { id: string; name: string; rev: number }[] };
/** All file sections commit together; a failed write leaves every section unchanged. */
export function importRecipeFile(db: IDBDatabase, recipes: Recipe[], imported: unknown[], beans: unknown[] = [], images: FileImages = null, water: unknown[] = [], grinders: unknown[] = []): Promise<ImportResult> {
  return tx(db, ['recipes', 'journal', 'beans', 'images', 'water', 'grinders', 'kv'], 'readwrite', async t => {
    const store = t.objectStore('recipes');
    for (const r of recipes) {
      const w = await addRecipeIn(store, r);
      if (w === 'conflict' || w === 'deleted') await addRecipeIn(store, { ...r, id: 'mine-' + crypto.randomUUID() });
    }
    const g = grinders.length ? await importGrindersIn(t.objectStore('grinders'), grinders) : null;
    const journal = await importJournalIn(t.objectStore('journal'), remapGrinderJournal(imported, g?.remapped ?? []));
    const r = await importBeansIn(t.objectStore('beans'), t.objectStore('images'), beans, images);
    const w = water.length ? await importWaterIn(t.objectStore('water'), water) : null;
    const { remapped, ...grinderSummary } = g ?? {};
    return { ...grinderSummary, ...journal, ...(beans.length ? { beansAdded: r.added, beansRejected: r.rejected, eventsAdded: r.eventsAdded, imagesMissing: r.imagesMissing } : {}),
      ...(w ? { waterAdded: w.added, waterReplaced: w.replaced, waterRejected: w.rejected } : {}) };
  });
}

export type WaterRec = { id: string; rev: number; profile: WaterProfile };
export function listWater(db: IDBDatabase, onInvalid?: (count: number) => void): Promise<WaterProfile[]> {
  return readRecords(db, 'water', 'profile', 'water-profile.schema.json', validWaterProfile, onInvalid);
}
/**
 * Saves a new profile (base null) or a change of `base`, the copy the form started from. Refused when the stored profile
 * is no longer that copy (another tab saved first), so a stale form never overwrites a newer revision.
 */
export function saveWater(db: IDBDatabase, profile: WaterProfile, base: WaterProfile | null): Promise<boolean> {
  return tx(db, ['water'], 'readwrite', async t => {
    if (!validWaterProfile(profile)) return false;
    const store = t.objectStore('water');
    const cur = await req(store.get(profile.id)) as WaterRec | undefined;
    if (base ? !cur || cur.profile.revision !== base.revision || cur.profile.updatedAt !== base.updatedAt : cur) return false;
    await req(store.put({ id: profile.id, rev: (cur?.rev ?? 0) + 1, profile } satisfies WaterRec));
    return true;
  });
}
/** Import never deletes; mergeWaterProfiles decides per id (higher revision, then newer updatedAt). */
async function importWaterIn(store: IDBObjectStore, imported: unknown[]) {
  const records = await req(store.getAll()) as WaterRec[];
  const result = mergeWaterProfiles(records.map(r => r.profile).filter(validWaterProfile), imported);
  for (const profile of result.profiles) {
    const cur = records.find(r => r.id === profile.id);
    if (cur && JSON.stringify(cur.profile) === JSON.stringify(profile)) continue;
    await req(store.put({ id: profile.id, rev: (cur?.rev ?? 0) + 1, profile } satisfies WaterRec));
  }
  return result;
}

export type BeanRec = { id: string; rev: number; deleted: boolean; bean: Bean | null };
export function listBeans(db: IDBDatabase, onInvalid?: (count: number) => void): Promise<Bean[]> {
  return readRecords(db, 'beans', 'bean', 'bean.schema.json', validBean, onInvalid);
}
/**
 * Saves a profile edit. The ledger is append-only: events stored by another tab are kept (union by id), and a bean saved
 * without stock keeps the stored stock, so a stale form never drops inventory history; one that starts tracking
 * again (another `since`) is refused.
 * image: a new picture stored under bean.image.id, or 'remove'. It is written in the same transaction as the bean, and the
 * stored picture it replaces is deleted only there, so a refused or failed save keeps the old picture.
 */
export function saveBean(db: IDBDatabase, bean: Bean, image?: Blob | 'remove'): Promise<boolean> {
  return tx(db, ['beans', 'images'], 'readwrite', async t => {
    if (!validBean(bean)) return false;
    const store = t.objectStore('beans');
    const cur = await req(store.get(bean.id)) as BeanRec | undefined;
    if (cur?.deleted) return false;
    const stored = cur?.bean?.stock;
    let next = bean;
    if (stored && !bean.stock) next = { ...bean, stock: stored };
    else if (stored && bean.stock) {
      if (bean.stock.since !== stored.since) return false; // a stale Track form: tracking already started elsewhere
      const have = new Set(bean.stock.events.map(e => e.id));
      next = { ...bean, stock: { ...bean.stock, events: [...bean.stock.events, ...stored.events.filter(e => !have.has(e.id))] } };
    }
    // No picture operation: keep the stored picture, never this tab's possibly stale copy of it.
    if (!image && cur?.bean) { const { image: _drop, ...rest } = next; next = cur.bean.image ? { ...rest, image: cur.bean.image } : rest; }
    if (!validBean(next)) return false;
    await req(store.put({ id: bean.id, rev: (cur?.rev ?? 0) + 1, deleted: false, bean: next } satisfies BeanRec));
    const images = t.objectStore('images'), old = cur?.bean?.image?.id;
    if (image instanceof Blob && next.image) await req(images.put(image, next.image.id));
    if (image && old && old !== next.image?.id) await req(images.delete(old));
    return true;
  });
}
/**
 * Appends ledger events to the stored bean (never this tab's copy); false when the bean is gone or untracked.
 * A stock patch (Track) only starts tracking: when the stored bean already has stock, the request is stale and refused.
 */
export function addBeanEvents(db: IDBDatabase, id: string, events: StockEvent[], patch: Partial<Bean> = {}): Promise<boolean> {
  return tx(db, ['beans'], 'readwrite', async t => {
    const store = t.objectStore('beans');
    const cur = await req(store.get(id)) as BeanRec | undefined;
    const bean = cur?.bean && !cur.deleted ? normalizeBean(cur.bean) as Bean : null;
    if (!bean || (patch.stock ? bean.stock : !bean.stock)) return false;
    const next = withEvents({ ...bean, ...patch }, events);
    if (!validBean(next)) return false;
    await req(store.put({ id, rev: cur!.rev + 1, deleted: false, bean: next } satisfies BeanRec));
    return true;
  });
}
/** Deletes the bean and its image; journal entries keep their bean text. */
export function deleteBean(db: IDBDatabase, id: string): Promise<void> {
  return tx(db, ['beans', 'images'], 'readwrite', async t => {
    const store = t.objectStore('beans');
    const cur = await req(store.get(id)) as BeanRec | undefined;
    if (cur?.bean?.image) await req(t.objectStore('images').delete(cur.bean.image.id));
    await req(store.put({ id, rev: (cur?.rev ?? 0) + 1, deleted: true, bean: null } satisfies BeanRec));
  });
}
async function importBeansIn(store: IDBObjectStore, imageStore: IDBObjectStore, imported: unknown[], images: FileImages) {
  const records = await req(store.getAll()) as BeanRec[];
  const gone = new Set(records.filter(r => r.deleted).map(r => r.id));
  const live = records.filter(r => !r.deleted).map(r => normalizeBean(r.bean)).filter(validBean);
  const local = (await req(imageStore.getAllKeys())).map(String);
  // A deleted bean is never revived by an import.
  const result = mergeBeans(live, imported.filter(b => !gone.has((b as Bean)?.id)), images, local);
  for (const bean of result.beans) {
    const cur = records.find(r => r.id === bean.id);
    if (cur && JSON.stringify(normalizeBean(cur.bean)) === JSON.stringify(bean)) continue;
    await req(store.put({ id: bean.id, rev: (cur?.rev ?? 0) + 1, deleted: false, bean } satisfies BeanRec));
    if (!cur && bean.image && result.imagesAdded.includes(bean.image.id)) {
      const bytes = matchingImage(bean.image, images)!;
      await req(imageStore.put(new Blob([bytes as BlobPart], { type: bean.image.type }), bean.image.id));
    }
  }
  return result;
}

export async function getImage(db: IDBDatabase, id: string): Promise<Blob | null> {
  return (await tx(db, ['images'], 'readonly', t => req(t.objectStore('images').get(id)))) ?? null;
}

export type GrinderRec = { id: string; rev: number; deleted: boolean; instance: GrinderInstance | null };
export function listGrinders(db: IDBDatabase, onInvalid?: (count: number) => void): Promise<GrinderInstance[]> {
  return readRecords(db, 'grinders', 'instance', 'grinder-instance.schema.json', validGrinderInstance, onInvalid);
}
/**
 * Saves a new grinder (base null) or a change of `base`, the copy the form started from. Refused when the stored record is
 * no longer that copy (another tab saved first) or was deleted, so a stale form never drops a calibration revision.
 */
export function saveGrinder(db: IDBDatabase, instance: GrinderInstance, base: GrinderInstance | null): Promise<boolean> {
  return tx(db, ['grinders'], 'readwrite', async t => {
    if (!validGrinderInstance(instance)) return false;
    const store = t.objectStore('grinders');
    const cur = await req(store.get(instance.id)) as GrinderRec | undefined;
    if (cur?.deleted) return false;
    if (base ? !cur?.instance || cur.instance.revision !== base.revision || cur.instance.updatedAt !== base.updatedAt : cur) return false;
    await req(store.put({ id: instance.id, rev: (cur?.rev ?? 0) + 1, deleted: false, instance } satisfies GrinderRec));
    return true;
  });
}
/** Journal entries keep the grinder's name; a tombstone keeps an import from bringing it back. */
export function deleteGrinder(db: IDBDatabase, id: string): Promise<void> {
  return tx(db, ['grinders'], 'readwrite', async t => {
    const store = t.objectStore('grinders');
    const cur = await req(store.get(id)) as GrinderRec | undefined;
    await req(store.put({ id, rev: (cur?.rev ?? 0) + 1, deleted: true, instance: null } satisfies GrinderRec));
  });
}
/** Lossless merge: conflicting calibration revisions are remapped; a deleted grinder is never revived. */
async function importGrindersIn(store: IDBObjectStore, imported: unknown[]) {
  const records = await req(store.getAll()) as GrinderRec[];
  const gone = new Set(records.filter(r => r.deleted).map(r => r.id));
  const live = records.filter(r => !r.deleted).map(r => r.instance).filter(validGrinderInstance);
  const kept = imported.filter(x => !gone.has((x as GrinderInstance)?.id));
  const result = mergeGrinderInstances(live, kept);
  let added = 0;
  for (const x of result.instances) {
    const cur = records.find(r => r.id === x.id);
    if (cur && JSON.stringify(cur.instance) === JSON.stringify(x)) continue;
    if (!cur) added++;
    await req(store.put({ id: x.id, rev: (cur?.rev ?? 0) + 1, deleted: false, instance: x } satisfies GrinderRec));
  }
  return { remapped: result.remapped, grindersAdded: added, grindersRejected: result.rejected,
    grinderConflicts: result.conflicts.map(c => ({ ...c, name: result.instances.find(x => x.id === c.id)?.name ?? c.id })) };
}
