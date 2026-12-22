// Samples for the PWA, per sample and per AudioContext generation: ready, loading (one request, shared) or failed
// (retried with a bounded backoff on a later gesture, on getting the network back, or at once by an explicit preview).
// Never a background loop, never a sound played late because its sample arrived after the event.
import type { FeedbackEvent } from './feedback';

export type AudioDeps = {
  fetch: (url: string) => Promise<Response>;
  newContext: () => AudioContext;
  now: () => number;
  urls: Record<FeedbackEvent, string>;
};
type Entry = { state: 'ready'; buf: AudioBuffer } | { state: 'loading'; p: Promise<void> } | { state: 'failed'; at: number; tries: number };

export const BACKOFF_MS = 1000;
export const BACKOFF_MAX_MS = 30_000;
/** Wait after the n-th failure in a row: 1, 2, 4 … s, at most 30 s. */
export const backoff = (tries: number) => Math.min(BACKOFF_MAX_MS, BACKOFF_MS * 2 ** Math.max(0, tries - 1));
const FIRST: FeedbackEvent[] = ['step', 'finish']; // brew boundaries matter most

export function createAudio(d: AudioDeps) {
  let ctx: AudioContext | null = null;
  let gain: GainNode | null = null;
  let gen = 0;
  const entries = new Map<FeedbackEvent, Entry>();

  function context(): AudioContext | null {
    if (ctx && ctx.state !== 'closed') return ctx;
    try { ctx = d.newContext(); gain = ctx.createGain(); gain.gain.value = 1; gain.connect(ctx.destination); }
    catch { ctx = null; gain = null; return null; }
    gen++; entries.clear(); // buffers belong to the context that decoded them
    return ctx;
  }
  function load(e: FeedbackEvent, c: AudioContext, g: number, tries: number): Promise<void> {
    const p = (async () => {
      try {
        const r = await d.fetch(d.urls[e]);
        if (!r.ok) throw Error(`HTTP ${r.status}`);
        const buf = await c.decodeAudioData(await r.arrayBuffer());
        if (g === gen) entries.set(e, { state: 'ready', buf });
      } catch {
        if (g === gen) entries.set(e, { state: 'failed', at: d.now(), tries: tries + 1 });
      }
    })();
    entries.set(e, { state: 'loading', p });
    return p;
  }
  /** Starts loading what is missing, step and finish first; force: ignore the backoff (an explicit preview). */
  function request(events: FeedbackEvent[], force = false) {
    if (!ctx || ctx.state === 'closed') return;
    const order = [...FIRST.filter(e => events.includes(e)), ...events.filter(e => !FIRST.includes(e))];
    for (const e of order) {
      const x = entries.get(e);
      if (x?.state === 'ready' || x?.state === 'loading') continue;
      if (x?.state === 'failed' && !force && d.now() - x.at < backoff(x.tries)) continue;
      load(e, ctx, gen, x?.state === 'failed' ? x.tries : 0);
    }
  }
  return {
    /** In a trusted gesture, before any await: creates or resumes the context, then loads the wanted samples. */
    unlock(wanted: FeedbackEvent[], force = false) {
      if (!wanted.length && !force) return; // no audio wanted: no context for an unrelated tap
      const c = context();
      if (!c) return;
      if (c.state === 'suspended' || (c.state as string) === 'interrupted') void c.resume().catch(() => {});
      request(wanted);
    },
    /** The network is back: retry failed samples of a context that exists (never creates one). */
    online(wanted: FeedbackEvent[]) { request(wanted); },
    /** Plays only a sample already decoded in a running context; anything else is skipped, not queued. */
    play(e: FeedbackEvent): boolean {
      const x = entries.get(e);
      if (!ctx || !gain || x?.state !== 'ready' || ctx.state !== 'running') return false;
      try { const s = ctx.createBufferSource(); s.buffer = x.buf; s.connect(gain); s.start(); return true; } catch { return false; }
    },
    /** Explicit preview: waits for this one sample only (retrying a failed one at once), then plays it. */
    async preview(e: FeedbackEvent): Promise<boolean> {
      const c = context();
      if (!c) return false;
      if (c.state === 'suspended' || (c.state as string) === 'interrupted') await c.resume().catch(() => {});
      request([e], true);
      const x = entries.get(e);
      if (x?.state === 'loading') await x.p;
      return this.play(e);
    },
    state: (e: FeedbackEvent) => entries.get(e)?.state ?? 'none',
    get context() { return ctx; }
  };
}
