// PWA adapters for feedback.ts: Web Audio samples from shared/feedback/audio and navigator.vibrate.
// One lazy AudioContext, unlocked synchronously inside a trusted gesture; samples are decoded off the hot path and a
// sound whose buffer is not ready yet is skipped, never queued. Nothing here can stop a brew or a save.
import { createFeedback, EVENTS, webVibration, type FeedbackEvent } from './feedback';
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
const wantsAudio = () => settings.uiSounds || settings.brewSounds;

let ctx: AudioContext | null = null;
let gain: GainNode | null = null;
let loading: Promise<void> | null = null;
const buffers = new Map<FeedbackEvent, AudioBuffer>();

/** Call synchronously in a user gesture, before any await. force: an explicit preview with the sounds still off. */
export function unlock(force = false) {
  if (!hasAudio() || (!force && !wantsAudio())) return;
  if (!ctx || ctx.state === 'closed') {
    try { ctx = new AudioContext(); gain = ctx.createGain(); gain.gain.value = 1; gain.connect(ctx.destination); }
    catch { ctx = null; gain = null; return; }
    buffers.clear(); loading = null;
  }
  if (ctx.state === 'suspended') void ctx.resume().catch(() => {});
  loading ??= load(ctx);
}
async function load(c: AudioContext) {
  for (const e of EVENTS) {
    try {
      const data = await (await fetch(URLS[e])).arrayBuffer();
      const b = await c.decodeAudioData(data);
      if (c === ctx) buffers.set(e, b);
    } catch { /* this sample stays silent */ }
  }
}
function play(e: FeedbackEvent) {
  const b = buffers.get(e);
  if (!ctx || !gain || !b || ctx.state !== 'running') return; // not ready, autoplay refused or asleep: skip
  const s = ctx.createBufferSource();
  s.buffer = b;
  s.connect(gain);
  s.start();
}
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
  unlock(true);
  await loading?.catch(() => {});
  try { play(e); } catch { /* none */ }
}

if (typeof document !== 'undefined') {
  // Every trusted gesture may unlock audio; capture runs before the button's own handler. A touch pointerdown is not
  // user activation in Chrome, so pointerup and click resume a context created there.
  for (const t of ['pointerdown', 'pointerup', 'click', 'keydown'] as const) document.addEventListener(t, () => unlock(), { capture: true });
}
