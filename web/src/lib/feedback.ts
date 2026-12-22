// Sound and haptics: one pure decision per event. Mirrors android domain/Feedback.kt; vectors in
// shared/test-vectors/feedback.json, assets and patterns in shared/feedback/. Brew logic never depends on this file.
import manifest from '../../../shared/feedback/feedback.json';

export const EVENTS = ['tick', 'mark', 'select', 'on', 'off', 'save', 'reject', 'start', 'pause', 'resume', 'step', 'finish'] as const;
export type FeedbackEvent = (typeof EVENTS)[number];
/** user: this client's own action; timer: a boundary this client committed; remote: the watch or another tab; restore: loading, attach, recovery. */
export type Origin = 'user' | 'timer' | 'remote' | 'restore';
export type FeedbackPrefs = { touchHaptics: boolean; uiSounds: boolean; dialClicks: boolean; brewSounds: boolean; brewVibration: boolean };
/** audio: a player exists; haptics: short UI effects; vibration: timer patterns. */
export type Caps = { audio: boolean; haptics: boolean; vibration: boolean };
export type Effect = { sound: FeedbackEvent | null; haptic: FeedbackEvent | null };
/** Mutable per-client state of the policy: last pulse, last dial click, end of the running timer signal, last boundary. */
export type Gate = { pulseAt: number; clickAt: number; timerUntil: number; boundary: string };

export const PULSE_MS = 80;
export const CLICK_MS = 100;
export const newGate = (): Gate => ({ pulseAt: -1e12, clickAt: -1e12, timerUntil: -1e12, boundary: '' });
const entry = (e: FeedbackEvent) => manifest.events.find(x => x.event === e)!;
export const durationMs = (e: FeedbackEvent) => entry(e).durationMs;
export const fileOf = (e: FeedbackEvent) => entry(e).file;
export const webVibration = (e: FeedbackEvent): number[] => entry(e).webVibrationMs;
const isTimer = (e: FeedbackEvent) => e === 'step' || e === 'finish';
const isDial = (e: FeedbackEvent) => e === 'tick' || e === 'mark';
const NONE: Effect = { sound: null, haptic: null };

/**
 * At most one sound and one haptic for an event that already happened. Nothing for a failed operation, the watch or
 * another tab, or a restore. A boundary key (session id + target index or done) sounds once. The dial is quiet while
 * a timer signal plays and is rate limited: one pulse per 80 ms, one click per 100 ms, later values replace skipped ones.
 */
export function decide(e: FeedbackEvent, origin: Origin, ok: boolean, now: number, prefs: FeedbackPrefs, caps: Caps, gate: Gate, key = ''): Effect {
  if (!ok || origin === 'remote' || origin === 'restore') return NONE;
  if (isTimer(e)) {
    if (key && key === gate.boundary) return NONE;
    if (key) gate.boundary = key;
    const r: Effect = { sound: prefs.brewSounds && caps.audio ? e : null, haptic: prefs.brewVibration && caps.vibration ? e : null };
    if (r.sound || r.haptic) gate.timerUntil = now + durationMs(e);
    if (r.haptic) gate.pulseAt = now;
    return r;
  }
  const dial = isDial(e);
  if (dial && now < gate.timerUntil) return NONE;
  const haptic = prefs.touchHaptics && caps.haptics && (!dial || now - gate.pulseAt >= PULSE_MS) ? e : null;
  const sound = prefs.uiSounds && caps.audio && (!dial || (prefs.dialClicks && now - gate.clickAt >= CLICK_MS)) ? e : null;
  if (haptic) gate.pulseAt = now;
  if (sound && dial) gate.clickAt = now;
  return { sound, haptic };
}

/** Dial position as an integer index of the quantised value (never pixels, angles or float modulo). */
export const dialIndex = (value: number, step: number) => Math.round(value / step);
/** tick for a real change, mark when it reaches the recipe value or passes a multiple of 10 positions; null without a change. */
export function dialEvent(prev: number, next: number, base: number): 'tick' | 'mark' | null {
  if (next === prev) return null;
  if (next === base) return 'mark';
  const crossed = next > prev ? Math.floor(next / 10) > Math.floor(prev / 10) : Math.ceil(next / 10) < Math.ceil(prev / 10);
  return crossed ? 'mark' : 'tick';
}

export type FeedbackIO = {
  prefs: () => FeedbackPrefs; caps: () => Caps; now: () => number;
  play: (e: FeedbackEvent) => void; haptic: (e: FeedbackEvent) => void;
};
/** The client's one entry point: decides, then calls the adapters; an adapter error never reaches the caller. */
export function createFeedback(io: FeedbackIO) {
  const gate = newGate();
  return (e: FeedbackEvent, origin: Origin = 'user', ok = true, key = ''): Effect => {
    let r = NONE;
    try { r = decide(e, origin, ok, io.now(), io.prefs(), io.caps(), gate, key); } catch { return NONE; }
    if (r.sound) try { io.play(r.sound); } catch { /* no audio */ }
    if (r.haptic) try { io.haptic(r.haptic); } catch { /* no vibration */ }
    return r;
  };
}
