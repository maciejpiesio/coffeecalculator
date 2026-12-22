// PWA adapters for feedback.ts: Web Audio samples from shared/feedback/audio (audio.ts) and navigator.vibrate.
// One lazy AudioContext, unlocked synchronously inside a trusted gesture; samples are decoded off the hot path, a
// failed one is retried with a bounded backoff, and a sound whose buffer is not ready yet is skipped, never queued.
// Nothing here can stop a brew or a save.
import { createFeedback, webVibration, type FeedbackEvent } from './feedback';
import { createAudio } from './audio';
import { settings } from './settings.svelte';
import tick from '../../../shared/feedback/audio/dial_tick.wav?url';
import mark from '../../../shared/feedback/audio/dial_mark.wav?url';
import select from '../../../shared/feedback/audio/dial_select.wav?url';
import on from '../../../shared/feedback/audio/dial_on.wav?url';
import off from '../../../shared/feedback/audio/dial_off.wav?url';
import save from '../../../shared/feedback/audio/dial_save.wav?url';
import reject from '../../../shared/feedback/audio/dial_reject.wav?url';
import start from '../../../shared/feedback/audio/dial_start.wav?url';
import pause from '../../../shared/feedback/audio/dial_pause.wav?url';
import resume from '../../../shared/feedback/audio/dial_resume.wav?url';
import step from '../../../shared/feedback/audio/dial_step.wav?url';
import finish from '../../../shared/feedback/audio/dial_finish.wav?url';

const URLS: Record<FeedbackEvent, string> = { tick, mark, select, on, off, save, reject, start, pause, resume, step, finish };
const hasAudio = () => typeof AudioContext !== 'undefined';
/** The browser offers vibration (most desktop browsers and iOS do not). It cannot say whether the phone is silenced. */
export const canVibrate = () => typeof navigator !== 'undefined' && typeof navigator.vibrate === 'function';
const UI: FeedbackEvent[] = ['select', 'on', 'off', 'save', 'reject', 'start', 'pause', 'resume'];
/** Only the switched-on categories load: brew (step, finish), interface, dial clicks. */
const wanted = (): FeedbackEvent[] => [
  ...(settings.brewSounds ? (['step', 'finish'] as const) : []),
  ...(settings.uiSounds ? UI : []),
  ...(settings.uiSounds && settings.dialClicks ? (['tick', 'mark'] as const) : [])
];
const audio = createAudio({ fetch: u => fetch(u), newContext: () => new AudioContext(), now: () => performance.now(), urls: URLS });

/** Call synchronously in a user gesture, before any await. */
export function unlock() { if (hasAudio()) audio.unlock(wanted()); }
function play(e: FeedbackEvent) { audio.play(e); }
function vibrate(e: FeedbackEvent) {
  const p = webVibration(e);
  if (p.length && canVibrate()) navigator.vibrate(p); // an empty pattern means no call, never a cancel
}

/** feedback(event, origin, ok, boundary key): the one entry point for the PWA. */
export const feedback = createFeedback({
  prefs: () => settings,
  caps: () => ({ audio: hasAudio(), haptics: canVibrate(), vibration: canVibrate() }),
  now: () => performance.now(),
  play,
  haptic: vibrate
});

/** Settings → Preview: one sample of a category, regardless of its switch; never starts a timer or changes history. */
export async function preview(e: FeedbackEvent, kind: 'sound' | 'vibration') {
  if (kind === 'vibration') { try { vibrate(e); } catch { /* none */ } return; }
  if (hasAudio()) await audio.preview(e).catch(() => false);
}

if (typeof document !== 'undefined') {
  // Every trusted gesture may unlock audio; capture runs before the button's own handler. A touch pointerdown is not
  // user activation in Chrome, so pointerup and click resume a context created there.
  for (const t of ['pointerdown', 'pointerup', 'click', 'keydown'] as const) document.addEventListener(t, () => unlock(), { capture: true });
}
// The network is back: retry samples that failed, in a context that exists (never a new one without a gesture).
if (typeof window !== 'undefined') window.addEventListener('online', () => { if (hasAudio()) audio.online(wanted()); });
