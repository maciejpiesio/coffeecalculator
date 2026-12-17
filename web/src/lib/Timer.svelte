<script lang="ts">
  import { signalSteps } from './timer';
  import { onDestroy } from 'svelte';
  import type { Step, Lang } from './data';
  import { fmtTime, fmtMass, type Units } from './units';

  let { steps, total, lang, units, running = $bindable(false) }: { steps: Step[]; total: number; lang: Lang; units: Units; running?: boolean } = $props();

  let startedAt = $state<number | null>(null);
  let now = $state(Date.now());
  let lock: WakeLockSentinel | null = null;
  let fired = new Set<number>();
  let audio: AudioContext | null = null;

  let saved = $state(0);
  let completed = $state(false);
  let generation = 0;
  const elapsed = $derived(startedAt === null ? saved : Math.min(total, (now - startedAt) / 1000));
  const current = $derived(steps.findLastIndex((s) => s.at <= elapsed));

  function beep() {
    navigator.vibrate?.(200);
    if (!audio) return;
    const o = audio.createOscillator();
    o.frequency.value = 880;
    o.connect(audio.destination);
    o.start();
    o.stop(audio.currentTime + 0.15);
  }

  $effect(() => {
    if (startedAt === null) return;
    const id = setInterval(() => {
      now = Date.now();
      const seconds = Math.min(total, (now - startedAt!) / 1000);
      signalSteps(steps, seconds, fired, beep);
      if (seconds >= total) { completed = true; stop(); }
    }, 100);
    return () => clearInterval(id);
  });

  async function start() {
    completed = false;
    saved = 0;
    running = true;
    try { audio = new AudioContext(); } catch { audio = null; }
    fired = new Set();
    startedAt = Date.now();
    now = startedAt;
    beep();
    await acquire();
  }
  function stop() {
    saved = completed ? total : elapsed;
    running = false;
    generation++;
    startedAt = null;
    lock?.release();
    lock = null;
    void audio?.close().catch(() => {});
    audio = null;
  }
  async function acquire() {
    const token = generation;
    const next = await navigator.wakeLock?.request('screen').catch(() => null);
    if (!running || token !== generation) { void next?.release(); return; }
    lock = next ?? null;
  }
  $effect(() => {
    const visible = () => { if (running && document.visibilityState === 'visible') void acquire(); };
    document.addEventListener('visibilitychange', visible);
    return () => document.removeEventListener('visibilitychange', visible);
  });
  onDestroy(stop);
</script>

<div class="timer">
  <div class="big">{fmtTime(elapsed)}</div>
  {#if completed}<p role="status">{lang === 'pl' ? 'Parzenie zakończone' : 'Brew completed'}</p>{/if}
  <div class="ctrl">
    {#if startedAt === null}
      <button class="primary" onclick={start}>Start</button>
    {:else}
      <button onclick={stop}>Stop</button>
    {/if}
  </div>
</div>
<ol>
  {#each steps as s, i}
    <li class:active={i === current} class:done={startedAt !== null && i < current}>
      <span class="t">{fmtTime(s.at)}</span>
      <span class="w">{s.to !== undefined ? fmtMass(s.to, units) : ''}</span>
      <span>{s.text[lang]}</span>
    </li>
  {/each}
</ol>

<style>
  .timer { display: flex; align-items: flex-end; justify-content: space-between; gap: 24px; margin-bottom: 24px; }
  ol { list-style: none; padding: 0; margin: 0; }
  li { display: grid; grid-template-columns: 64px 96px 1fr; gap: 16px; padding: 12px 0; border-top: 1px solid var(--hair); font-size: 17px; }
  li.active { color: var(--accent); font-weight: 600; }
  li.done { color: var(--muted); }
  .t, .w { font-weight: 600; }
</style>
