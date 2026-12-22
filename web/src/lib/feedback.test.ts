import { describe, expect, it } from 'vitest';
import { readFileSync, readdirSync } from 'node:fs';
import V from '../../../shared/test-vectors/feedback.json';
import manifest from '../../../shared/feedback/feedback.json';
import { createFeedback, decide, dialEvent, dialIndex, durationMs, EVENTS, newGate, webVibration, CLICK_MS, PULSE_MS,
  type Caps, type FeedbackEvent, type FeedbackPrefs, type Origin } from './feedback';

const AUDIO = new URL('../../../shared/feedback/audio/', import.meta.url);

describe('feedback policy vectors', () => {
  for (const c of V.policy as any[]) it(c.id, () => {
    const prefs = { ...V.prefs, ...c.prefs } as FeedbackPrefs, caps = { ...V.caps, ...c.caps } as Caps, gate = newGate();
    for (const k of c.calls) {
      const r = decide(k.e, (k.origin ?? 'user') as Origin, k.ok ?? true, k.t, prefs, caps, gate, k.key ?? '');
      expect(r, `${k.e} at ${k.t}`).toEqual({ sound: k.sound, haptic: k.haptic });
    }
  });
  it.each(V.dial as any[])('dial $prev → $next (base $base)', c => expect(dialEvent(c.prev, c.next, c.base)).toBe(c.expect));
  it.each(V.index as any[])('index of $value by $step', c => expect(dialIndex(c.value, c.step)).toBe(c.expect));
});

describe('feedback manifest and assets', () => {
  it('maps all twelve events, once each, to their own file', () => {
    expect(manifest.events.map(e => e.event)).toEqual([...EVENTS]);
    expect(manifest.events.map(e => e.file)).toEqual(EVENTS.map(e => `dial_${e}.wav`));
    expect(readdirSync(AUDIO).filter(f => f.endsWith('.wav')).sort()).toEqual(EVENTS.map(e => `dial_${e}.wav`).sort());
  });
  it.each([...EVENTS])('%s is PCM 16-bit mono 48 kHz and lasts durationMs', e => {
    const b = readFileSync(new URL(`dial_${e}.wav`, AUDIO));
    expect(b.toString('ascii', 0, 4)).toBe('RIFF');
    expect(b.toString('ascii', 8, 12)).toBe('WAVE');
    let o = 12, data = 0, fmt: Buffer | null = null;
    while (o < b.length) {
      const id = b.toString('ascii', o, o + 4), n = b.readUInt32LE(o + 4);
      if (id === 'fmt ') fmt = b.subarray(o + 8, o + 8 + n);
      if (id === 'data') data = n;
      o += 8 + n + (n % 2);
    }
    expect(fmt!.readUInt16LE(0)).toBe(1); // PCM
    expect(fmt!.readUInt16LE(2)).toBe(manifest.channels);
    expect(fmt!.readUInt32LE(4)).toBe(manifest.sampleRate);
    expect(fmt!.readUInt16LE(14)).toBe(16);
    expect(Math.round((data / 2 / manifest.sampleRate) * 1000)).toBe(durationMs(e));
  });
  it('web vibration starts with a pulse; the dense dial events never vibrate in the PWA', () => {
    for (const e of EVENTS) { const p = webVibration(e); if (p.length) expect(p.length % 2).toBe(1); }
    expect(webVibration('tick')).toEqual([]);
    expect(webVibration('mark')).toEqual([]);
  });
  it('android and wear timer patterns are wait/pulse pairs from a 0 wait', () => {
    for (const d of [manifest.timerPatterns.phone, manifest.timerPatterns.wear])
      for (const p of [d.step, d.finish]) { expect(p[0]).toBe(0); expect(p.length % 2).toBe(0); }
    expect(manifest.events.filter(e => e.group === 'timer').map(e => e.event)).toEqual(['step', 'finish']);
  });
});

function io(prefs: FeedbackPrefs) {
  let t = 0;
  const calls = { play: [] as [number, FeedbackEvent][], haptic: [] as [number, FeedbackEvent][] };
  const fire = createFeedback({ prefs: () => prefs, caps: () => V.caps, now: () => t,
    play: e => calls.play.push([t, e]), haptic: e => calls.haptic.push([t, e]) });
  return { calls, fire, at: (ms: number) => (t = ms) };
}
const gaps = (xs: [number, FeedbackEvent][]) => xs.slice(1).map((x, i) => x[0] - xs[i][0]);

describe('dial under a fast drag', () => {
  for (const hz of [60, 120]) it(`${hz} Hz: at most 1 pulse per 80 ms and 1 click per 100 ms, mark instead of tick`, () => {
    const f = io(V.prefs as FeedbackPrefs);
    let prev = dialIndex(15, 0.1);
    for (let i = 1; i <= hz; i++) { // one second, one position per frame
      f.at((i * 1000) / hz);
      const next = prev + 1, e = dialEvent(prev, next, dialIndex(20, 0.1));
      if (e) f.fire(e);
      prev = next;
    }
    expect(gaps(f.calls.haptic).every(g => g >= PULSE_MS)).toBe(true);
    expect(gaps(f.calls.play).every(g => g >= CLICK_MS)).toBe(true);
    expect(f.calls.haptic.length).toBeLessThanOrEqual(Math.floor(1000 / PULSE_MS) + 1);
    expect(f.calls.play.length).toBeLessThanOrEqual(Math.floor(1000 / CLICK_MS) + 1);
    // Never a tick and a mark together for one value.
    expect(new Set(f.calls.haptic.map(x => x[0])).size).toBe(f.calls.haptic.length);
  });
  it('no effect without a change', () => expect(dialEvent(42, 42, 42)).toBeNull());
  it('imperial positions count in hundredths of an ounce', () => {
    expect(dialEvent(dialIndex(0.99, 0.01), dialIndex(1.0, 0.01), dialIndex(0.53, 0.01))).toBe('mark');
    expect(dialEvent(dialIndex(1.0, 0.01), dialIndex(1.01, 0.01), dialIndex(0.53, 0.01))).toBe('tick');
  });
});

describe('feedback adapters', () => {
  it('all options off: zero adapter calls for every event and origin', () => {
    const f = io({ touchHaptics: false, uiSounds: false, dialClicks: false, brewSounds: false, brewVibration: false });
    let t = 0;
    for (const o of ['user', 'timer', 'remote', 'restore'] as Origin[]) for (const e of EVENTS) { f.at((t += 1000)); f.fire(e, o, true, `${o}:${e}`); }
    expect(f.calls).toEqual({ play: [], haptic: [] });
  });
  it('a failing player or vibrator never throws into the caller', () => {
    const fire = createFeedback({ prefs: () => V.prefs as FeedbackPrefs, caps: () => V.caps, now: () => 0,
      play: () => { throw Error('decode'); }, haptic: () => { throw Error('vibrate'); } });
    expect(() => fire('finish', 'timer', true, 'x:done')).not.toThrow();
  });
  it('reading the settings failing gives no effect and no error', () => {
    const fire = createFeedback({ prefs: () => { throw Error(); }, caps: () => V.caps, now: () => 0, play: () => {}, haptic: () => {} });
    expect(fire('save')).toEqual({ sound: null, haptic: null });
  });
});
