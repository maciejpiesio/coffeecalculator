// 1.7.1 fix 2: PWA samples recover after a failed fetch or decode; nothing waits on, or plays, a late sample.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { backoff, createAudio } from './audio';
import { EVENTS, type FeedbackEvent } from './feedback';

const nameOf = (url: string) => (url.match(/dial_([a-z]+)/)?.[1] ?? 'tick') as FeedbackEvent;
/** Fake Web Audio + network. fail: per sample, how many more requests fail and how (404, network, decode). */
function rig() {
  const plays: string[] = [], requests: string[] = [];
  const fail = new Map<string, { n: number; how: '404' | 'net' | 'decode' }>();
  const hold = new Map<string, () => void>(); // a sample whose response waits for release()
  let made = 0;
  class Ctx {
    state: string = 'running';
    destination = {};
    constructor() { made++; }
    createGain() { return { gain: { value: 1 }, connect() {} }; }
    decodeAudioData(b: ArrayBuffer & { tag?: string }) {
      const f = fail.get(b.tag!);
      if (f?.how === 'decode' && f.n > 0) { f.n--; return Promise.reject(Error('EncodingError')); }
      return Promise.resolve({ tag: b.tag } as unknown as AudioBuffer);
    }
    createBufferSource() { return { buffer: null as any, connect() {}, start() { plays.push(this.buffer.tag); } }; }
    resume() { this.state = 'running'; return Promise.resolve(); }
  }
  const fetch = async (url: string) => {
    const e = nameOf(url);
    requests.push(e);
    const f = fail.get(e);
    if (hold.has(e)) await new Promise<void>(r => { const prev = hold.get(e)!; hold.set(e, () => { prev(); r(); }); });
    if (f && f.how !== 'decode' && f.n > 0) { f.n--; if (f.how === 'net') throw TypeError('Failed to fetch'); return { ok: false, status: 404, arrayBuffer: async () => new ArrayBuffer(0) } as Response; }
    return { ok: true, status: 200, arrayBuffer: async () => Object.assign(new ArrayBuffer(8), { tag: e }) } as unknown as Response;
  };
  let t = 0;
  const urls = Object.fromEntries(EVENTS.map(e => [e, `/a/dial_${e}.H4SH.wav`])) as Record<FeedbackEvent, string>;
  const a = createAudio({ fetch, newContext: () => new Ctx() as unknown as AudioContext, now: () => t, urls });
  const settle = async () => { for (let i = 0; i < 10; i++) await Promise.resolve(); };
  return { a, plays, requests, fail, hold, made: () => made, at: (ms: number) => (t = ms), settle,
    holdOn: (e: string) => hold.set(e, () => {}), release: (e: string) => { const r = hold.get(e)!; hold.delete(e); r(); } };
}

describe('PWA audio recovery', () => {
  it('the first step download fails, the next gesture retries it and the next boundary plays', async () => {
    const r = rig();
    r.fail.set('step', { n: 1, how: 'net' });
    r.a.unlock(['step', 'finish']); await r.settle();
    expect(r.a.state('step')).toBe('failed');
    expect(r.a.play('step'), 'nothing to play yet').toBe(false);
    r.at(500); r.a.unlock(['step', 'finish']); await r.settle();
    expect(r.requests.filter(x => x === 'step'), 'inside the 1 s backoff: no new request').toHaveLength(1);
    r.at(1500); r.a.unlock(['step', 'finish']); await r.settle();
    expect(r.a.state('step')).toBe('ready');
    expect(r.a.play('step')).toBe(true);
    expect(r.plays).toEqual(['step']);
  });

  it('a 404 and a decode error each count as failed and recover', async () => {
    const r = rig();
    r.fail.set('step', { n: 1, how: '404' }); r.fail.set('finish', { n: 1, how: 'decode' });
    r.a.unlock(['step', 'finish']); await r.settle();
    expect([r.a.state('step'), r.a.state('finish')]).toEqual(['failed', 'failed']);
    r.at(2000); r.a.online(['step', 'finish']); await r.settle();
    expect([r.a.state('step'), r.a.state('finish')]).toEqual(['ready', 'ready']);
  });

  it('the backoff is bounded and grows only while failing; good buffers are kept', async () => {
    expect([1, 2, 3, 4, 10].map(backoff)).toEqual([1000, 2000, 4000, 8000, 30_000]);
    const r = rig();
    r.fail.set('save', { n: 99, how: 'net' });
    r.a.unlock(['save', 'start']); await r.settle();
    for (let i = 1; i <= 8; i++) { r.at(i * 31_000); r.a.unlock(['save', 'start']); await r.settle(); }
    expect(r.requests.filter(x => x === 'start')).toHaveLength(1);
    expect(r.a.state('start')).toBe('ready');
  });

  it('many requests at once share one download', async () => {
    const r = rig();
    r.holdOn('step');
    for (let i = 0; i < 5; i++) r.a.unlock(['step']);
    r.release('step'); await r.settle();
    expect(r.requests).toEqual(['step']);
  });

  it('step and finish load first; only the wanted categories load', async () => {
    const r = rig();
    r.a.unlock(['save', 'start', 'step', 'finish']); await r.settle();
    expect(r.requests.slice(0, 2)).toEqual(['step', 'finish']);
    expect(r.requests).not.toContain('tick');
  });

  it('no network: nothing plays, nothing loops; online() retries only when a context exists', async () => {
    const r = rig();
    r.a.online(['step']);
    expect(r.made(), 'getting the network back never creates a context').toBe(0);
    r.fail.set('step', { n: 1, how: 'net' });
    r.a.unlock(['step']); await r.settle();
    await new Promise(res => setTimeout(res, 20));
    expect(r.requests).toEqual(['step']);
  });

  it('a sample that arrives after its event is never played late', async () => {
    const r = rig();
    r.holdOn('finish');
    r.a.unlock(['finish']);
    expect(r.a.play('finish')).toBe(false); // the boundary passes while loading
    r.release('finish'); await r.settle();
    expect(r.plays).toEqual([]);
  });

  it('a suspended or interrupted context is resumed in the gesture; a closed one is replaced with fresh buffers', async () => {
    const r = rig();
    r.a.unlock(['step']); await r.settle();
    (r.a.context as any).state = 'suspended';
    expect(r.a.play('step')).toBe(false);
    r.a.unlock(['step']); await r.settle();
    expect(r.a.play('step')).toBe(true);
    (r.a.context as any).state = 'interrupted';
    r.a.unlock(['step']); await r.settle();
    expect((r.a.context as any).state).toBe('running');
    (r.a.context as any).state = 'closed';
    r.a.unlock(['step']); await r.settle();
    expect(r.made()).toBe(2);
    expect(r.requests.filter(x => x === 'step'), 'the new context decodes its own buffer').toHaveLength(2);
  });

  it('a stale load from a closed context does not land in the new one', async () => {
    const r = rig();
    r.holdOn('step');
    r.a.unlock(['step']);
    (r.a.context as any).state = 'closed';
    r.a.unlock(['finish']);
    r.release('step'); await r.settle();
    expect(r.a.state('step')).toBe('none');
  });

  it('preview waits only for its own sample, retries it at once, and ignores another sample failing', async () => {
    const r = rig();
    r.fail.set('mark', { n: 1, how: 'net' }); r.fail.set('save', { n: 99, how: 'decode' });
    r.a.unlock(['mark', 'save']); await r.settle();
    expect(r.a.state('mark')).toBe('failed');
    expect(await r.a.preview('mark'), 'retried inside the backoff because it is explicit').toBe(true);
    expect(r.plays).toEqual(['mark']);
  });

  it('all sounds off: an unrelated tap creates no context and downloads nothing', async () => {
    const r = rig();
    r.a.unlock([]);
    expect(r.made()).toBe(0);
    expect(r.requests).toEqual([]);
  });
});

describe('PWA sensory with failing audio (fix 2 regression)', () => {
  afterEach(() => { vi.unstubAllGlobals(); vi.resetModules(); });
  it('a failed step download is retried on the next gesture; brewing never waits for it', async () => {
    const r = rig();
    let failNext = true;
    const plays: string[] = [];
    class Ctx {
      state = 'running'; destination = {};
      createGain() { return { gain: { value: 1 }, connect() {} }; }
      decodeAudioData(b: any) { return Promise.resolve({ tag: b.tag }); }
      createBufferSource() { return { buffer: null as any, connect() {}, start() { plays.push(this.buffer.tag); } }; }
      resume() { return Promise.resolve(); }
    }
    const listeners: Record<string, () => void> = {};
    vi.stubGlobal('AudioContext', Ctx);
    vi.stubGlobal('localStorage', { getItem: () => JSON.stringify({ brewSounds: true, brewVibration: false }), setItem() {}, removeItem() {} });
    vi.stubGlobal('navigator', { language: 'en' });
    vi.stubGlobal('document', { addEventListener: (t: string, f: () => void) => (listeners[t] = f) });
    vi.stubGlobal('window', Object.assign(new EventTarget(), { addEventListener() {} }));
    vi.stubGlobal('fetch', async (url: string) => {
      const e = nameOf(url);
      if (e === 'step' && failNext) { failNext = false; throw TypeError('Failed to fetch'); }
      return { ok: true, status: 200, arrayBuffer: async () => Object.assign(new ArrayBuffer(8), { tag: e }) };
    });
    vi.resetModules();
    const s = await import('./sensory');
    listeners.pointerdown(); await r.settle();
    s.feedback('step', 'timer', true, 'a:1');
    expect(plays, 'the first boundary passes silently').toEqual([]);
    await new Promise(res => setTimeout(res, 1100)); // past the first backoff
    listeners.pointerdown(); await r.settle();
    s.feedback('step', 'timer', true, 'a:2');
    expect(plays).toEqual(['step']);
  });
});
