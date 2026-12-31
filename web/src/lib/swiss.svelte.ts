// Favourites, last started configuration and the brew session, kept above the routes.
// Own versioned keys: damage here never touches cc.mine or cc.settings; old clients ignore them.
import { beanLedger, eventId, mergeBeans, validBean, withEvents, type Bean, type FileImages, type StockEvent } from './beans';
import { listBeans, saveBean, deleteBean, addBeanEvents, getImage, listWater, saveWater, listGrinders, saveGrinder, deleteGrinder, type ImportResult } from './db';
import { journalGrinder, remapGrinderJournal, mergeGrinderInstances, validGrinderInstance, type GrinderInstance } from './grinder';
import { mergeWaterProfiles, validWaterProfile, validWaterSnapshot, type WaterProfile, type WaterSnapshot } from './waterProfiles';
import { grinders, methods, type Recipe } from './data';
import { brewCup, ratioOf, type Mode } from './brew';
import { withEvent, type RecEvent, type Recommendation, type Suggestion } from './insight';
import { journalSnapshot, mergeJournal, sortJournal, validEntry, type JournalEntry, type JournalNotes } from './journal';
import { getFavorites, migrateFavorites, setFavorite, type FavoritesRec, type JournalChange, journalRevision, listJournal, saveJournal, saveRecommendation, deleteJournal, importRecipeFile } from './db';
import { validRecipe } from './recipes';
import { copySnapshot, normalizeSnapshot, validSnapshot, type BrewSnapshot } from './snapshot';
import { app, addMine, legacyMine, mergeLegacyMine, mine, refreshMine, storageStatus, storageDamage, useRecipeDb } from './settings.svelte';
import { claimClock, getSession, migrate, openDb, releaseClock, updateSession, type SessionRec } from './db';
import { applyCommand, command, type Kind } from './commands';
import { activeMs, begin, next as nextStep, tick, validSession, type Session, type Signal } from './session';
import { feedback } from './sensory';

const KEY = 'cc.swiss.v1';
const LAST = 'cc.swiss.last.v1';
const SESSION = 'cc.swiss.v1.session';
export type Kasuya = { balance: number; strength: number; roast: number };
/** value: canonical grams of the controlled field; ratio null = the recipe's own (exact) ratio. */
export type Last = { recipeId: string; mode: Mode; value: number; ratio: number | null; kasuya: Kasuya | null };

const pos = (n: unknown) => typeof n === 'number' && Number.isFinite(n) && n > 0;
export function validLast(v: any): v is Last {
  return !!v && typeof v.recipeId === 'string' && ['dose', 'water', 'beverage'].includes(v.mode) && pos(v.value) &&
    (v.ratio === null || pos(v.ratio)) &&
    (v.kasuya === null || !!v.kasuya && [50, 60, 70].includes(v.kasuya.balance) && [1, 2, 3, 4].includes(v.kasuya.strength) && [83, 88, 93].includes(v.kasuya.roast));
}
function read<T>(key: string, fallback: T, valid: (v: any) => T | null): T {
  let raw: string | null = null;
  try { raw = localStorage.getItem(key); } catch { storageStatus.failed = true; return fallback; }
  if (raw === null) return fallback;
  try { const v = valid(JSON.parse(raw)); if (v !== null) return v; } catch { /* damaged below */ }
  storageStatus.failed = true;
  try { localStorage.setItem(key + '.damaged.' + Date.now(), raw); localStorage.removeItem(key); } catch { /* stays in memory */ }
  return fallback;
}
function write(key: string, value: unknown) {
  try { if (value === null) localStorage.removeItem(key); else localStorage.setItem(key, JSON.stringify(value)); }
  catch { storageStatus.failed = true; } // keep working in memory
}

const legacySwiss = read(KEY, { favorites: [] as string[], last: null as Last | null }, v =>
  v && v.v === 1 && Array.isArray(v.favorites) && v.favorites.every((x: unknown) => typeof x === 'string') && (v.last === null || validLast(v.last))
    ? { favorites: [...new Set<string>(v.favorites)], last: v.last } : null);
export const swiss = $state({ favorites: legacySwiss.favorites, last: read<Last | null>(LAST, legacySwiss.last, v => validLast(v) ? v : null) });
let favoritesRev = 0;
function showFavorites(rec: FavoritesRec) {
  if (rec.rev < favoritesRev) return;
  favoritesRev = rec.rev; swiss.favorites = rec.ids;
}
async function refreshFavorites() {
  if (!db) return;
  try { showFavorites(await getFavorites(db)); } catch { storageStatus.failed = true; }
}
export const isFavorite = (id: string) => swiss.favorites.includes(id);
/** Only from a tap on a star: on when added, off when removed. */
export async function toggleFavorite(id: string) {
  if (storageStatus.reload) return;
  const on = !isFavorite(id);
  swiss.favorites = on ? [...swiss.favorites, id] : swiss.favorites.filter(x => x !== id);
  feedback(on ? 'on' : 'off');
  if (!db) return; // temporary mode
  try { showFavorites(await setFavorite(db, id, on)); notify('favorites'); }
  catch { storageStatus.failed = true; await refreshFavorites(); }
}

// ---- My gear order: only the ordered ids; null keeps the catalog order -----------------------
const GEAR = 'cc.swiss.gearOrder.v1';
export const gear = $state({ order: read<string[] | null>(GEAR, null, v =>
  Array.isArray(v) && v.every(x => typeof x === 'string') ? [...new Set<string>(v)].filter(id => methods.some(m => m.id === id)) : null) });
export function setGearOrder(order: string[] | null) { gear.order = order; write(GEAR, order); }

// ---- Session runtime -------------------------------------------------------------------------
// One session for all tabs, stored in IndexedDB with a revision. Commands are applied to the stored session inside
// their transaction (never this tab's memory), so a stale tab cannot rewind or revive it; each carries the session id,
// revision and step the tab showed (commands.ts), so a repeated or late command does nothing. Other tabs hear about changes on a BroadcastChannel and read again;
// without one they read again on focus, pageshow and visibility.
const legacySession = read<Session | null>(SESSION, null, v => (validSession(v, validRecipe) && sessionSnapshotOk(v) ? v : null));
/** A stored session's start snapshot, when it has one, is read like an import: normalized, then valid as a unit. */
export function sessionSnapshotOk(v: Session): boolean {
  if (v.journal?.brewSnapshot == null) return true;
  v.journal.brewSnapshot = normalizeSnapshot(v.journal.brewSnapshot) as BrewSnapshot;
  return validSnapshot(v.journal.brewSnapshot);
}
export const brew = $state({
  s: null as Session | null,
  rev: 0,
  now: Date.now(),
  visible: false,
  recovered: false,
  announce: '',
  /** A start waiting for the brew screen's Start (and countdown): the arguments of startBrew. In memory only. */
  pending: null as Pending | null
});
type StartExtra = Parameters<typeof startBrew>[2];
export type Pending = { recipe: Recipe; last: Last; snapshot?: StartExtra };
let db: IDBDatabase | null = null;
let channel: BroadcastChannel | null = null;
const notify = (kind: 'session' | 'recipes' | 'journal' | 'beans' | 'favorites' | 'water' | 'grinders') => { try { channel?.postMessage(kind); } catch { /* closed */ } };

// A live tab measures deltas monotonically; only wall anchors cross storage/tab boundaries.
let live: { s: Session; wall: number; mono: number } | null = null;
const sameClock = (s: Session | null) => !!s && !!live && s.id === live.s.id && s.status === live.s.status && s.anchor === live.s.anchor && s.active === live.s.active;
function sessionNow(s: Session | null = brew.s): number {
  return s?.status === 'running' && sameClock(s) ? live!.wall + performance.now() - live!.mono : Date.now();
}
async function correctClock(): Promise<void> {
  const s = brew.s, now = sessionNow(s), wall = Date.now();
  if (s?.status !== 'running' || Math.abs(wall - now) <= 2000) return;
  await apply(cur => cur && sameClock(cur) ? { ...cur, active: activeMs(cur, sessionNow(cur)), anchor: Date.now() } : undefined);
  if (reconcileAt !== null) reconcileAt = sessionNow();
}

function show(rec: SessionRec) {
  if (rec.rev < brew.rev) return; // an older read finished late
  if (!sameClock(rec.s)) live = rec.s ? { s: rec.s, wall: Date.now(), mono: performance.now() } : null;
  brew.s = rec.s; brew.rev = rec.rev; brew.now = sessionNow();
  syncTicker(); void syncLock();
}
async function refreshSession() {
  if (!db) return;
  try { show(await getSession(db)); } catch { storageStatus.failed = true; }
}
/** Runs a command on the stored session. Temporary mode applies it to this tab's memory only. */
async function apply(fn: (cur: Session | null, rev: number) => Session | null | undefined): Promise<boolean> {
  if (!db) {
    const next = fn(brew.s, brew.rev);
    if (next === undefined) return false;
    show({ rev: brew.rev + 1, s: next });
    return true;
  }
  try {
    const { rec, changed } = await updateSession(db, fn);
    show(rec);
    if (changed) notify('session');
    return changed;
  } catch { storageStatus.failed = true; return false; }
}
/** A command for the session, revision and step this tab shows (commands.ts). */
async function send(kind: Kind): Promise<boolean> {
  if (!brew.s) return false;
  const c = command(kind, brew.s, brew.rev, sessionNow());
  await correctClock();
  return apply((cur, rev) => applyCommand({ rev, s: cur }, c, sessionNow(cur)));
}

/** A boundary's identity for the signal: session id + target index, or done. */
const boundary = (s: Session | null) => (s ? `${s.id}:${s.status === 'done' ? 'done' : s.signaled}` : '');

/**
 * brewSnapshot: the start configuration captured at this Start (snapshot.ts). It is persisted with the session's journal draft,
 * so reload, completion, journal save and session-completion Repeat all keep this one object; recipe, ratio and cup come from it.
 */
export async function startBrew(recipe: Recipe, last: Last, snapshot?: { ratio: number; cup: number; grinder?: string; instance?: string | null; bean?: Bean; grind?: string | null; suggestion?: Suggestion | null; brewSnapshot?: BrewSnapshot; water?: WaterSnapshot | null }) {
  const now = Date.now(), id = crypto.randomUUID();
  const start = snapshot?.brewSnapshot && validSnapshot(snapshot.brewSnapshot) ? copySnapshot(snapshot.brewSnapshot) : null;
  if (start) recipe = start.recipe;
  const ratio = start?.ratio ?? snapshot?.ratio ?? last.ratio ?? ratioOf(recipe);
  const cup = start?.cup ?? snapshot?.cup ?? brewCup(recipe, 'dose', recipe.dose, ratioOf(recipe), methods.find(m => m.id === recipe.method)?.absorption ?? 2).beverage;
  // The start grinder and bean, even when the grinder left the catalog or the bean is finished (never today's preferred one).
  // grinder may be a catalog id or one of my grinders (its model then names the catalog grinder).
  const inst = myGrinders.list.find(x => x.id === (snapshot?.instance ?? snapshot?.grinder)) ?? null;
  const g = start ? start.grinder : grinders.find(x => x.id === (inst?.model ?? snapshot?.grinder));
  const who = inst ? journalGrinder(null, inst) : { grinderId: g?.id ?? null, grinderName: g?.name ?? null };
  const bean = start ? start.bean : snapshot?.bean;
  const started = await apply(cur => (cur && cur.status !== 'done' ? undefined : {
    ...begin(recipe, now, id), grinder: g?.id ?? snapshot?.grinder, journal: { ...journalSnapshot(recipe, ratio, cup, 'session', now, 'journal-' + id), ...who,
      beanId: bean?.id ?? undefined, bean: bean?.name, grind: start ? start.grinder?.settingText ?? null : snapshot?.grind, suggestion: snapshot?.suggestion, ...(start ? { brewSnapshot: start } : {}),
      ...(snapshot?.water && validWaterSnapshot(snapshot.water) ? { waterSnapshot: JSON.parse(JSON.stringify(snapshot.water)) as WaterSnapshot } : {}) }
  })); // never two clocks
  brew.visible = true;
  if (!started) return false;
  swiss.last = last;
  write(LAST, last);
  brew.announce = '';
  feedback('start'); // one start; the first step needs no second signal
  return true;
}
/** Opens the brew screen for a start that runs on confirmBrew. False (and the running brew shown) while another session is active. */
export function prepareBrew(recipe: Recipe, last: Last, snapshot?: StartExtra): boolean {
  brew.visible = true;
  if (brew.s && brew.s.status !== 'done') return false; // never two clocks
  brew.pending = { recipe, last, snapshot };
  return true;
}
/** Starts the pending brew (after the countdown); false when there is none or another session started meanwhile. */
export async function confirmBrew(): Promise<boolean> {
  if (!brew.pending) return false;
  const p = $state.snapshot(brew.pending) as Pending; // plain copies: begin() structuredClones the recipe
  // Cleared only after startBrew set brew.s, so the view never sees neither for a frame.
  try { return await startBrew(p.recipe, p.last, p.snapshot); } finally { brew.pending = null; }
}
/** Drops the pending start; the view decides what to show. */
export function cancelPending() { brew.pending = null; }
// Manual commands confirm only in the tab that sent them, and only when the stored session changed.
export function pauseBrew() { return send('pause').then(changed => { if (changed) feedback('pause'); return changed; }); }
export function resumeBrew() { return send('resume').then(changed => { if (changed) feedback('resume'); return changed; }); }
/** Next step; on the last one it moves to the planned end (overtime). Always false: no confirmation any more (kept for callers). */
export function nextBrew(): boolean {
  if (!brew.s) return false;
  const signal = nextStep(brew.s, sessionNow()).signal;
  void send('next').then(changed => { if (changed) feedback(signal === 'end' ? 'finish' : 'step', 'user', true, boundary(brew.s)); });
  return false;
}
export function finishBrew() { void send('finish').then(changed => { if (changed) feedback('finish', 'user', true, boundary(brew.s)); }); }
/** Ends without a finish signal; the audio context stays for the next brew. */
export function endBrew() {
  void send('end');
  brew.visible = false; brew.recovered = false;
}

// Signals: one tab owns the clock, by a lease in IndexedDB (db.ts claimClock; no Web Locks needed). The owner renews it
// every second; when it closes or sleeps the lease runs out and another tab takes it, and the tab the user looks at
// takes it at once. The owner advances the stored session in a transaction that compares the stored signal index, so a
// boundary sounds once even while two tabs briefly both think they own it. A tab that was asleep or just took over moves
// the index silently: no backlog of missed signals.
const tabId = globalThis.crypto?.randomUUID?.() ?? String(Math.random());
let owner = false;
let claimedAt = 0;
async function claim(steal: boolean) {
  if (!db) { owner = true; return; } // temporary mode: this tab only
  claimedAt = performance.now();
  const was = owner;
  try { owner = await claimClock(db, tabId, Date.now(), steal); } catch { owner = false; }
  if (owner && !was) reconcileAt = sessionNow(); // became the owner (restore or takeover): what passed before is history
}
/** Tests and diagnostics: whether this tab runs the clock. */
export const ownsClock = () => owner;
let timer: ReturnType<typeof setInterval> | null = null;
let lastStep = 0;
let busy = false;
/**
 * Restored, resumed or taken over at this moment: before the clock signals, the owner moves the stored session to this
 * moment silently (state and signaled, possibly done). A boundary after it is a real one and still signals.
 */
let reconcileAt: number | null = null;
function syncTicker() {
  const run = brew.s?.status === 'running';
  if (run && !timer) { lastStep = performance.now(); reconcileAt ??= sessionNow(); timer = setInterval(step, 250); }
  if (!run && timer) { clearInterval(timer); timer = null; }
}
function step() {
  const now = sessionNow(), mono = performance.now();
  const awake = mono - lastStep < 2500; // false after sleep or a throttled background tab
  lastStep = mono;
  brew.now = now;
  if (mono - claimedAt >= 1000) void claim(false); // renew, or take an expired lease
  const s = brew.s;
  if (!s || s.status !== 'running' || !owner || busy) return;
  if (Math.abs(Date.now() - now) > 2000) {
    busy = true;
    void correctClock().then(() => { if (!awake) reconcileAt = sessionNow(); }).finally(() => { busy = false; });
    return;
  }
  if (reconcileAt !== null) {
    const at = Math.min(reconcileAt, now);
    if (tick(s, at).s === s) reconcileAt = null;
    else {
      busy = true;
      void apply(cur => {
        if (!cur || cur.id !== s.id || cur.status !== 'running') return undefined;
        const r = tick(cur, at);
        return r.s === cur ? undefined : r.s; // history: no signal
      }).then(() => { reconcileAt = null; }).finally(() => { busy = false; });
      return;
    }
  }
  if (tick(s, now).s === s) return;
  busy = true;
  let signal: Signal = null;
  let key = '';
  void apply(cur => {
    if (!cur || cur.id !== s.id) return undefined;
    const r = tick(cur, sessionNow(cur));
    signal = r.signal; key = boundary(r.s);
    return r.s === cur ? undefined : r.s;
  }).then(changed => { if (changed && signal && awake) feedback(signal === 'end' ? 'finish' : 'step', 'timer', true, key); }).finally(() => { busy = false; });
}

let lock: WakeLockSentinel | null = null;
let wanted = false;
async function syncLock() {
  if (typeof document === 'undefined') return;
  wanted = !!brew.s && brew.s.status === 'running' && brew.visible && document.visibilityState === 'visible';
  if (!wanted) { const l = lock; lock = null; await l?.release().catch(() => {}); return; }
  if (lock) return;
  const l = await navigator.wakeLock?.request('screen').catch(() => null);
  if (!wanted || lock) { void l?.release().catch(() => {}); return; }
  lock = l ?? null;
}

/**
 * Opens IndexedDB, migrates the localStorage data once (verified, legacy keys kept), loads recipes and the session,
 * and wires the cross-tab updates. Without IndexedDB the app runs in temporary mode: the layout says so and offers export.
 */
export async function initStorage() {
  db = await openDb(() => { storageStatus.reload = true; db = null; });
  if (db) {
    try {
      if (!(await migrate(db, { recipes: legacyMine, session: legacySession }, Date.now()))) db = null;
      if (db) await migrateFavorites(db, legacySwiss.favorites);
    }
    catch { db = null; }
  }
  if (!db && !storageStatus.reload) storageStatus.temporary = true;
  channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('dial');
  channel?.addEventListener('message', e => { if (e.data === 'water') void refreshWater(); if (e.data === 'grinders') void refreshGrinders(); if (e.data === 'beans') void refreshBeans(); if (e.data === 'favorites') void refreshFavorites(); if (e.data === 'session') void refreshSession(); if (e.data === 'recipes') void refreshMine(); if (e.data === 'journal') void refreshJournal(undefined, true); });
  useRecipeDb(db, () => notify('recipes'));
  if (db) { await refreshFavorites(); await refreshMine(); await refreshSession(); await refreshJournal(); await refreshBeans(); await refreshWater(); await refreshGrinders(); }
  else {
    mine.list = [...legacyMine];
    show({ rev: 1, s: legacySession });
  }
  // A wall clock that moved backwards cannot be trusted: keep the brewed time, pause and say so.
  const now = Date.now();
  brew.recovered = await apply(cur => (cur?.status === 'running' && cur.anchor! > now ? { ...cur, status: 'paused', anchor: null } : undefined));
  await claim(false);
  if (typeof window !== 'undefined') {
    const wake = () => {
      if (document.visibilityState === 'visible' && !owner) void claim(true);
      void refreshSession(); void refreshMine(); void refreshJournal(); void refreshBeans(); void refreshWater(); void refreshGrinders(); void refreshFavorites(); step(); void syncLock();
    };
    document.addEventListener('visibilitychange', wake);
    window.addEventListener('pageshow', wake);
    window.addEventListener('focus', wake);
    window.addEventListener('pagehide', () => { if (db && owner) void releaseClock(db, tabId); owner = false; });
    // An older client (localStorage only) still open in another tab: merge recipes it saves, never drop them.
    window.addEventListener('storage', e => {
      if (e.key !== 'cc.mine' || !e.newValue) return;
      try { void mergeLegacyMine((JSON.parse(e.newValue).list ?? []).filter(validRecipe)); } catch { /* ignore */ }
    });
  }
  app.ready = true;
}
/** Tests: forget this tab's channel and timer, as closing a tab does. */
export function closeTab() {
  channel?.close(); channel = null; if (timer) clearInterval(timer); timer = null;
  if (db && owner) void releaseClock(db, tabId); // a closing transaction still commits before close
  owner = false; db?.close();
}

// Journal shares the dial connection and notifications with recipes and the session.
let journalList = $state.raw<JournalEntry[]>([]);
export const journal = { get list() { return journalList; }, set list(entries: JournalEntry[]) { journalList = entries; } };
let journalRev = -1;
let journalRefresh = Promise.resolve();
function refreshJournal(change?: JournalChange, force = false): Promise<void> {
  // Serialize broadcasts and own commits so an older read cannot overwrite a newer update.
  journalRefresh = journalRefresh.then(async () => {
    if (!db) return;
    try {
      if (change && change.rev === journalRev + 1) {
        journal.list = sortJournal([...journal.list.filter(e => e.id !== change.id), ...(change.entry ? [change.entry] : [])]);
        journalRev = change.rev;
        return;
      }
      const rev = await journalRevision(db);
      // Older app versions broadcast writes without bumping the store revision.
      if (!force && rev === journalRev) return;
      journal.list = await listJournal(db, count => storageDamage('journal', count));
      // A write between these reads is detected by the next refresh, never skipped.
      journalRev = rev;
    } catch { storageStatus.failed = true; }
  });
  return journalRefresh;
}
export async function saveJournalEntry(entry: JournalEntry, notes: JournalNotes): Promise<boolean> {
  if (storageStatus.reload) return false;
  if (!db) {
    const current = journal.list.find(e => e.id === entry.id) ?? entry;
    const next = { ...current, ...notes };
    if (!validEntry(next)) return false;
    journal.list = sortJournal([...journal.list.filter(e => e.id !== next.id), next]);
    return false;
  }
  const before = journal.list;
  try {
    let change: JournalChange | undefined;
    const ok = await saveJournal(db, entry, notes, value => change = value);
    if (ok) { await refreshJournal(change); notify('journal'); feedback('save'); deduction(entry.id, before); }
    return ok;
  } catch { storageStatus.failed = true; return false; }
}
/** Brew with this (accepted) or Dismiss (dismissed) on the card of an entry; nothing else of the entry changes. */
export async function recommendationEvent(fresh: Recommendation, status: RecEvent['status']): Promise<boolean> {
  if (storageStatus.reload) return false;
  const event = { status, at: Date.now() };
  if (!db) {
    const cur = journal.list.find(e => e.id === fresh.from);
    if (cur) journal.list = journal.list.map(e => (e.id === cur.id ? { ...e, recommendation: withEvent(e, fresh, event) } : e));
    return false;
  }
  try {
    let change: JournalChange | undefined;
    const ok = await saveRecommendation(db, fresh, event, value => change = value);
    if (ok) { await refreshJournal(change); notify('journal'); }
    return ok;
  } catch { storageStatus.failed = true; return false; }
}
export async function removeJournalEntry(id: string): Promise<boolean> {
  if (storageStatus.reload) return false;
  if (!db) { journal.list = journal.list.filter(e => e.id !== id); return false; }
  try {
    let change: JournalChange | undefined;
    await deleteJournal(db, id, value => change = value);
    await refreshJournal(change); notify('journal'); return true;
  }
  catch { storageStatus.failed = true; return false; }
}
export async function importRecipeEntries(recipes: Recipe[], imported: unknown[], importedBeans: unknown[] = [], images: FileImages = null, importedWater: unknown[] = [], importedGrinders: unknown[] = []): Promise<ImportResult | null> {
  if (storageStatus.reload) return null;
  if (!db) {
    await addMine(...recipes);
    const grinders = mergeGrinderInstances(myGrinders.list, importedGrinders);
    const result = mergeJournal(journal.list, remapGrinderJournal(imported, grinders.remapped)); journal.list = result.entries;
    beans.list = mergeBeans(beans.list, importedBeans).beans;
    waters.list = mergeWaterProfiles(waters.list, importedWater).profiles;
    myGrinders.list = grinders.instances;
    return null;
  }
  try {
    const result = await importRecipeFile(db, recipes, imported, importedBeans, images, importedWater, importedGrinders);
    await refreshMine(); await refreshJournal(); await refreshBeans(); await refreshWater(); await refreshGrinders();
    notify('recipes'); notify('journal'); notify('beans'); notify('water'); notify('grinders');
    return result;
  } catch { storageStatus.failed = true; return null; }
}

// Water profiles (Water Lab): same connection, transactions and notifications as beans.
export const waters = $state({ list: [] as WaterProfile[] });
async function refreshWater() {
  if (!db) return;
  try { waters.list = await listWater(db, count => storageDamage('water', count)); } catch { storageStatus.failed = true; }
}
/** Saves a new profile (base null) or a change of the copy the form started from; a stale copy is refused. */
export async function saveWaterEntry(profile: WaterProfile, base: WaterProfile | null): Promise<boolean> {
  if (storageStatus.reload || !validWaterProfile(profile)) return false;
  if (!db) { waters.list = [...waters.list.filter(p => p.id !== profile.id), profile]; return true; }
  try {
    const ok = await saveWater(db, profile, base);
    await refreshWater();
    if (ok) { notify('water'); feedback('save'); }
    return ok;
  } catch { storageStatus.failed = true; return false; }
}

// My grinders (Grinder Lab): physical grinders with append-only calibration revisions; same connection and notifications.
export const myGrinders = $state({ list: [] as GrinderInstance[] });
async function refreshGrinders() {
  if (!db) return;
  try { myGrinders.list = await listGrinders(db, count => storageDamage('grinders', count)); } catch { storageStatus.failed = true; }
}
/** Saves a new grinder (base null) or a change of the copy the form started from; a stale copy is refused. */
export async function saveGrinderEntry(instance: GrinderInstance, base: GrinderInstance | null): Promise<boolean> {
  if (storageStatus.reload || !validGrinderInstance(instance)) return false;
  if (!db) { myGrinders.list = [...myGrinders.list.filter(x => x.id !== instance.id), instance]; return true; }
  try {
    const ok = await saveGrinder(db, instance, base);
    await refreshGrinders();
    if (ok) { notify('grinders'); feedback('save'); }
    return ok;
  } catch { storageStatus.failed = true; return false; }
}
export async function removeGrinderEntry(id: string): Promise<boolean> {
  if (storageStatus.reload) return false;
  if (!db) { myGrinders.list = myGrinders.list.filter(x => x.id !== id); return true; }
  try { await deleteGrinder(db, id); await refreshGrinders(); notify('grinders'); return true; }
  catch { storageStatus.failed = true; return false; }
}

export const beans = $state({ list: [] as Bean[] });
async function refreshBeans() {
  if (!db) return;
  try { beans.list = await listBeans(db, count => storageDamage('beans', count)); } catch { storageStatus.failed = true; }
}
/**
 * Saves a profile edit. image: a new picture (stored under bean.image.id, the old one removed) or 'remove'.
 * The stored ledger is kept (db saveBean).
 */
export async function saveBeanEntry(bean: Bean, image?: Blob | 'remove'): Promise<boolean> {
  if (storageStatus.reload || !validBean(bean)) return false;
  if (!db) { beans.list = [...beans.list.filter(b => b.id !== bean.id), bean]; return false; }
  try {
    const ok = await saveBean(db, bean, image);
    if (ok) { await refreshBeans(); notify('beans'); feedback('save'); }
    return ok;
  } catch { storageStatus.failed = true; return false; }
}
/** Records ledger events on the stored bean (patch: e.g. stock when tracking starts, finished). */
export async function addBeanEventEntry(id: string, events: StockEvent[], patch: Partial<Bean> = {}): Promise<boolean> {
  if (storageStatus.reload) return false;
  if (!db) {
    const cur = beans.list.find(b => b.id === id);
    if (!cur) return false;
    const next = withEvents({ ...cur, ...patch }, events);
    if (validBean(next)) beans.list = beans.list.map(b => (b.id === id ? next : b));
    return false;
  }
  try {
    const ok = await addBeanEvents(db, id, events, patch);
    if (ok) { await refreshBeans(); notify('beans'); feedback('save'); }
    return ok;
  } catch { storageStatus.failed = true; return false; }
}
export async function removeBeanEntry(id: string): Promise<boolean> {
  if (storageStatus.reload) return false;
  if (!db) { beans.list = beans.list.filter(b => b.id !== id); return false; }
  try { await deleteBean(db, id); await refreshBeans(); notify('beans'); return true; }
  catch { storageStatus.failed = true; return false; }
}
/** The stored package image, or null (temporary mode, missing). */
export async function beanImage(id: string): Promise<Blob | null> {
  if (!db) return null;
  try { return await getImage(db, id); } catch { return null; }
}

/** The deduction notice after a journal save: shown when the saved brew starts counting against a tracked bean. */
export const beanNotice = $state({ n: null as null | { beanId: string; entryId: string; dose: number; name: string; remaining: number } });
function deduction(entryId: string, before: JournalEntry[]) {
  const entry = journal.list.find(e => e.id === entryId);
  const bean = entry?.beanId ? beans.list.find(b => b.id === entry.beanId) : null;
  if (!entry || !bean?.stock) return;
  const now = beanLedger(bean, journal.list);
  if (!now.counted.includes(entryId) || beanLedger(bean, before).counted.includes(entryId)) return;
  beanNotice.n = { beanId: bean.id, entryId, dose: entry.dose, name: bean.name, remaining: now.remaining! };
}
/** Undo on the notice: a skip event, the brew stays in the journal. */
export async function undoDeduction(): Promise<boolean> {
  const n = beanNotice.n;
  if (!n) return false;
  beanNotice.n = null;
  return addBeanEventEntry(n.beanId, [{ id: eventId(), at: Date.now(), kind: 'skip', entryId: n.entryId }]);
}
