// IndexedDB for data that several tabs change: own recipes (one record per id) and the brew session.
// Every write is a transaction that reads the stored record first, so a tab never writes from its stale memory.
// Small preferences (settings, favourites, gear order) stay in localStorage.
import type { Recipe } from './data';
import type { Session } from './session';

export const DB = 'dial';
export const DB_VERSION = 1;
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
      if (!db.objectStoreNames.contains('kv')) db.createObjectStore('kv');
    };
    r.onsuccess = () => {
      // A newer client in another tab upgrades the schema: close, and ask this (older) tab to reload, never write over it.
      r.result.onversionchange = () => { r.result.close(); onNewerVersion(); };
      ok(r.result);
    };
    r.onerror = () => ok(null);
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

/**
 * Copies the legacy localStorage data in one transaction, writes the marker in the same one and checks the count after.
 * An interrupted run writes nothing (the transaction aborts) and runs again on the next start; ids already there are kept.
 * The legacy keys are not removed in this release.
 */
export async function migrate(db: IDBDatabase, legacy: { recipes: Recipe[]; session: Session | null }, now: number): Promise<boolean> {
  const done = await tx(db, ['kv'], 'readonly', (t) => req(t.objectStore('kv').get('migrated')));
  if (done) return true;
  await tx(db, ['recipes', 'kv'], 'readwrite', async (t) => {
    const recipes = t.objectStore('recipes'), kv = t.objectStore('kv');
    for (const r of legacy.recipes) if (!(await req(recipes.get(r.id)))) await req(recipes.put({ id: r.id, rev: 1, deleted: false, recipe: r } satisfies RecipeRec));
    if (legacy.session && !(await req(kv.get('session')))) await req(kv.put({ rev: 1, s: legacy.session } satisfies SessionRec, 'session'));
    await req(kv.put({ v: 1, recipes: legacy.recipes.length, session: !!legacy.session, at: now } satisfies Migration, 'migrated'));
  });
  const stored = await listRecipes(db);
  return legacy.recipes.every((r) => stored.some((x) => x.id === r.id));
}

export async function listRecipes(db: IDBDatabase): Promise<Recipe[]> {
  const all = await tx(db, ['recipes'], 'readonly', (t) => req(t.objectStore('recipes').getAll() as IDBRequest<RecipeRec[]>));
  return all.filter((x) => !x.deleted && x.recipe).map((x) => x.recipe!);
}

export type Write = 'added' | 'same' | 'deleted' | 'conflict';
/**
 * Adds one recipe under its id. The same content again is a no-op (idempotent import); a tombstone is never revived;
 * different content under an existing id is a conflict and changes nothing (the caller keeps both under a new id).
 */
export function addRecipe(db: IDBDatabase, r: Recipe): Promise<Write> {
  return tx(db, ['recipes'], 'readwrite', async (t) => {
    const store = t.objectStore('recipes');
    const cur = (await req(store.get(r.id))) as RecipeRec | undefined;
    if (cur?.deleted) return 'deleted';
    if (cur) return JSON.stringify(cur.recipe) === JSON.stringify(r) ? 'same' : 'conflict';
    await req(store.put({ id: r.id, rev: 1, deleted: false, recipe: r } satisfies RecipeRec));
    return 'added';
  });
}

export function deleteRecipe(db: IDBDatabase, id: string): Promise<void> {
  return tx(db, ['recipes'], 'readwrite', async (t) => {
    const store = t.objectStore('recipes');
    const cur = (await req(store.get(id))) as RecipeRec | undefined;
    await req(store.put({ id, rev: (cur?.rev ?? 0) + 1, deleted: true, recipe: null } satisfies RecipeRec));
  });
}

export async function getSession(db: IDBDatabase): Promise<SessionRec> {
  return ((await tx(db, ['kv'], 'readonly', (t) => req(t.objectStore('kv').get('session')))) as SessionRec | undefined) ?? { rev: 0, s: null };
}

/**
 * Applies fn to the stored session inside one transaction and bumps the revision. fn returns undefined to change
 * nothing (an idempotent command, or a command for another session id). Resolves with the stored record and whether it changed.
 */
export function updateSession(db: IDBDatabase, fn: (cur: Session | null) => Session | null | undefined): Promise<{ rec: SessionRec; changed: boolean }> {
  return tx(db, ['kv'], 'readwrite', async (t) => {
    const kv = t.objectStore('kv');
    const cur = ((await req(kv.get('session'))) as SessionRec | undefined) ?? { rev: 0, s: null };
    const next = fn(cur.s);
    if (next === undefined) return { rec: cur, changed: false };
    const rec = { rev: cur.rev + 1, s: next };
    await req(kv.put(rec, 'session'));
    return { rec, changed: true };
  });
}
