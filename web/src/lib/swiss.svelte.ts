// Favourites, last started configuration and the brew session, kept above the routes.
// Own versioned keys: damage here never touches cc.mine or cc.settings; old clients ignore them.
import { methods, type Recipe } from './data';
import type { Mode } from './brew';
import { validRecipe } from './recipes';
import { app, legacyMine, mergeLegacyMine, mine, refreshMine, storageStatus, useRecipeDb } from './settings.svelte';
import { getSession, migrate, openDb, updateSession, type SessionRec } from './db';
import { begin, finish, next as nextStep, pause as pauseS, resume as resumeS, tick, validSession, type Session, type Signal } from './session';

const KEY = 'cc.swiss.v1';
const SESSION = 'cc.swiss.v1.session';
export type Kasuya = { balance: number; strength: number; roast: number };
/** value: canonical grams of the controlled field; ratio null = the recipe's own (exact) ratio. */
export type Last = { recipeId: string; mode: Mode; value: number; ratio: number | null; kasuya: Kasuya | null };

const pos = (n: unknown) => typeof n === 'number' && Number.isFinite(n) && n > 0;
export function validLast(v: any): v is Last {
  return !!v && typeof v.recipeId === 'string' && ['dose', 'water', 'beverage'].includes(v.mode) && pos(v.value) &&
    (v.ratio === null || pos(v.ratio)) &&
    (v.kasuya === null || !!v.kasuya && [50, 60, 70].includes(v.kasuya.balance) && [2, 3, 4].includes(v.kasuya.strength) && [83, 88, 93].includes(v.kasuya.roast));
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

export const swiss = $state(read(KEY, { favorites: [] as string[], last: null as Last | null }, v =>
  v && v.v === 1 && Array.isArray(v.favorites) && v.favorites.every((x: unknown) => typeof x === 'string') && (v.last === null || validLast(v.last))
    ? { favorites: [...new Set<string>(v.favorites)], last: v.last } : null));
const persist = () => write(KEY, { v: 1, favorites: swiss.favorites, last: swiss.last });
export const isFavorite = (id: string) => swiss.favorites.includes(id);
export function toggleFavorite(id: string) {
  swiss.favorites = isFavorite(id) ? swiss.favorites.filter(x => x !== id) : [...swiss.favorites, id];
  persist();
}

// ---- My gear order: only the ordered ids; null keeps the catalog order -----------------------
const GEAR = 'cc.swiss.gearOrder.v1';
export const gear = $state({ order: read<string[] | null>(GEAR, null, v =>
  Array.isArray(v) && v.every(x => typeof x === 'string') ? [...new Set<string>(v)].filter(id => methods.some(m => m.id === id)) : null) });
export function setGearOrder(order: string[] | null) { gear.order = order; write(GEAR, order); }

// ---- Session runtime -------------------------------------------------------------------------
// One session for all tabs, stored in IndexedDB with a revision. Commands read the stored session inside their
// transaction (never this tab's memory), so a stale tab cannot rewind or revive it; each carries the session id it
// was made for and does nothing to another session. Other tabs hear about changes on a BroadcastChannel and read again;
// without one they read again on focus, pageshow and visibility.
const legacySession = read<Session | null>(SESSION, null, v => (validSession(v, validRecipe) ? v : null));
export const brew = $state({
  s: null as Session | null,
  rev: 0,
  now: Date.now(),
  visible: false,
  recovered: false,
  announce: ''
});
let db: IDBDatabase | null = null;
let channel: BroadcastChannel | null = null;
let audio: AudioContext | null = null;
function sound(kind: Exclude<Signal, null>) {
  try { navigator.vibrate?.(kind === 'end' ? [200, 100, 200] : 200); } catch { /* no vibration */ }
  if (!audio) return;
  try {
    const o = audio.createOscillator();
    o.frequency.value = kind === 'end' ? 660 : 880;
    o.connect(audio.destination);
    o.start();
    o.stop(audio.currentTime + (kind === 'end' ? 0.4 : 0.15));
  } catch { /* audio unavailable */ }
}
function unlockAudio() { // only from a user gesture
  if (audio) return;
  try { audio = new AudioContext(); } catch { audio = null; }
}
const notify = (kind: 'session' | 'recipes') => { try { channel?.postMessage(kind); } catch { /* closed */ } };

function show(rec: SessionRec) {
  if (rec.rev < brew.rev) return; // an older read finished late
  brew.s = rec.s; brew.rev = rec.rev; brew.now = Date.now();
  syncTicker(); void syncLock();
}
async function refreshSession() {
  if (!db) return;
  try { show(await getSession(db)); } catch { storageStatus.failed = true; }
}
/** Runs a command on the stored session. Temporary mode applies it to this tab's memory only. */
async function apply(fn: (cur: Session | null) => Session | null | undefined): Promise<boolean> {
  if (!db) {
    const next = fn(brew.s);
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
/** A command for the session this tab shows: nothing for another session, nothing when it would not change it. */
const forShown = (op: (s: Session) => Session | null) => {
  const id = brew.s?.id;
  return (cur: Session | null) => { if (!cur || cur.id !== id) return undefined; const n = op(cur); return n === cur ? undefined : n; };
};

export async function startBrew(recipe: Recipe, last: Last) {
  unlockAudio();
  const started = await apply(cur => (cur && cur.status !== 'done' ? undefined : begin(recipe, Date.now(), crypto.randomUUID()))); // never two clocks
  brew.visible = true;
  if (!started) return false;
  swiss.last = last;
  persist();
  brew.announce = '';
  sound('step');
  return true;
}
export function pauseBrew() { return apply(forShown(s => pauseS(s, Date.now()))); }
export function resumeBrew() { unlockAudio(); return apply(forShown(s => resumeS(s, Date.now()))); }
/** Returns true when the plan is on its last segment and finishing needs confirmation. */
export function nextBrew(): boolean {
  if (!brew.s) return false;
  if (nextStep(brew.s, Date.now()).confirm) return true;
  void apply(forShown(s => nextStep(s, Date.now()).s)).then(changed => { if (changed) sound('step'); });
  return false;
}
export function finishBrew() { void apply(forShown(s => finish(s, Date.now()))).then(changed => { if (changed) sound('end'); }); }
export function endBrew() {
  void apply(forShown(() => null));
  brew.visible = false; brew.recovered = false; void audio?.close().catch(() => {}); audio = null;
}

// Signals: one tab owns the clock (a Web Lock, taken over by the tab the user looks at). The owner advances the stored
// session in a transaction that compares the stored signal index, so a boundary sounds once even when two tabs race
// (without Web Locks every tab tries and the transaction lets one win). A tab that was asleep or just took over moves
// the index silently: no backlog of missed signals.
let owner = false;
function claim(steal: boolean) {
  const locks = (globalThis.navigator as Navigator | undefined)?.locks;
  if (!locks) { owner = true; return; }
  void locks.request('dial.session.clock', { steal }, () => { owner = true; return new Promise<void>(() => {}); })
    .catch(() => { owner = false; claim(false); }); // stolen by a visible tab: queue again
}
let timer: ReturnType<typeof setInterval> | null = null;
let lastStep = 0;
let busy = false;
function syncTicker() {
  const run = brew.s?.status === 'running';
  if (run && !timer) { lastStep = Date.now(); timer = setInterval(step, 250); }
  if (!run && timer) { clearInterval(timer); timer = null; }
}
function step() {
  const now = Date.now();
  const awake = now - lastStep < 2500; // false after sleep or a throttled background tab
  lastStep = now;
  brew.now = now;
  const s = brew.s;
  if (!s || s.status !== 'running' || !owner || busy || tick(s, now).s === s) return;
  busy = true;
  let signal: Signal = null;
  void apply(cur => {
    if (!cur || cur.id !== s.id) return undefined;
    const r = tick(cur, Date.now());
    signal = r.signal;
    return r.s === cur ? undefined : r.s;
  }).then(changed => { if (changed && signal && awake) sound(signal); }).finally(() => { busy = false; });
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
    try { if (!(await migrate(db, { recipes: legacyMine, session: legacySession }, Date.now()))) db = null; }
    catch { db = null; }
  }
  if (!db) storageStatus.temporary = true;
  channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('dial');
  channel?.addEventListener('message', e => { if (e.data === 'session') void refreshSession(); if (e.data === 'recipes') void refreshMine(); });
  useRecipeDb(db, () => notify('recipes'));
  if (db) { await refreshMine(); await refreshSession(); }
  else {
    mine.list = [...legacyMine];
    show({ rev: 1, s: legacySession });
  }
  // A wall clock that moved backwards cannot be trusted: keep the brewed time, pause and say so.
  const now = Date.now();
  brew.recovered = await apply(cur => (cur?.status === 'running' && cur.anchor! > now ? { ...cur, status: 'paused', anchor: null } : undefined));
  claim(false);
  if (typeof window !== 'undefined') {
    const wake = () => {
      if (document.visibilityState === 'visible' && !owner) claim(true);
      void refreshSession(); void refreshMine(); step(); void syncLock();
    };
    document.addEventListener('visibilitychange', wake);
    window.addEventListener('pageshow', wake);
    window.addEventListener('focus', wake);
    // An older client (localStorage only) still open in another tab: merge recipes it saves, never drop them.
    window.addEventListener('storage', e => {
      if (e.key !== 'cc.mine' || !e.newValue) return;
      try { void mergeLegacyMine((JSON.parse(e.newValue).list ?? []).filter(validRecipe)); } catch { /* ignore */ }
    });
  }
  app.ready = true;
}
/** Tests: forget this tab's channel and timer, as closing a tab does. */
export function closeTab() { channel?.close(); channel = null; if (timer) clearInterval(timer); timer = null; db?.close(); }
