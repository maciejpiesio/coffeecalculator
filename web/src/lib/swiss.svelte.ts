// Favourites, last started configuration and the brew session, kept above the routes.
// Own versioned keys: damage here never touches cc.mine or cc.settings; old clients ignore them.
import { methods, type Recipe } from './data';
import type { Mode } from './brew';
import { validRecipe } from './recipes';
import { storageStatus } from './settings.svelte';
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
const restored = read<Session | null>(SESSION, null, v => (validSession(v, validRecipe) ? v : null));
// A wall clock that moved backwards cannot be trusted: keep the brewed time, pause and say so.
const clockBack = restored?.status === 'running' && restored.anchor! > Date.now();
export const brew = $state({
  s: clockBack ? { ...restored!, status: 'paused' as const, anchor: null } : restored,
  now: Date.now(),
  visible: false,
  recovered: clockBack,
  announce: ''
});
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
function set(s: Session | null) { brew.s = s; brew.now = Date.now(); write(SESSION, s); }

export function startBrew(recipe: Recipe, last: Last) {
  if (brew.s && brew.s.status !== 'done') return false; // never two clocks
  unlockAudio();
  set(begin(recipe, Date.now(), crypto.randomUUID()));
  swiss.last = last;
  persist();
  brew.visible = true;
  brew.announce = '';
  sound('step');
  return true;
}
export function pauseBrew() { if (brew.s) set(pauseS(brew.s, Date.now())); }
export function resumeBrew() { if (brew.s) { unlockAudio(); set(resumeS(brew.s, Date.now())); } }
/** Returns true when the plan is on its last segment and finishing needs confirmation. */
export function nextBrew(): boolean {
  if (!brew.s) return false;
  const r = nextStep(brew.s, Date.now());
  if (r.confirm) return true;
  set(r.s);
  if (r.signal) sound(r.signal);
  return false;
}
export function finishBrew() { if (brew.s) { set(finish(brew.s, Date.now())); sound('end'); } }
export function endBrew() { set(null); brew.visible = false; brew.recovered = false; void audio?.close().catch(() => {}); audio = null; }

let lock: WakeLockSentinel | null = null;
let wanted = false;
async function syncLock() {
  wanted = !!brew.s && brew.s.status === 'running' && brew.visible && document.visibilityState === 'visible';
  if (!wanted) { const l = lock; lock = null; await l?.release().catch(() => {}); return; }
  if (lock) return;
  const l = await navigator.wakeLock?.request('screen').catch(() => null);
  if (!wanted || lock) { void l?.release().catch(() => {}); return; }
  lock = l ?? null;
}

function step() {
  if (!brew.s) return;
  brew.now = Date.now();
  const r = tick(brew.s, brew.now);
  if (r.s !== brew.s) set(r.s);
  if (r.signal) sound(r.signal);
}
$effect.root(() => {
  $effect(() => {
    if (brew.s?.status !== 'running') return;
    // Text needs 4 updates a second; the arc is redrawn only while the session view is visible.
    const id = setInterval(step, 250);
    return () => clearInterval(id);
  });
  $effect(() => { void brew.s?.status; void brew.visible; void syncLock(); });
  $effect(() => {
    const wake = () => { step(); void syncLock(); };
    document.addEventListener('visibilitychange', wake);
    window.addEventListener('pageshow', wake);
    return () => { document.removeEventListener('visibilitychange', wake); window.removeEventListener('pageshow', wake); };
  });
});
