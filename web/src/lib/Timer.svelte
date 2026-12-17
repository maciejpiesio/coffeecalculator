<script lang="ts">
  import type { Step, Lang } from './data';
  import { fmtTime, fmtMass, type Units } from './units';

  let { steps, total, lang, units }: { steps: Step[]; total: number; lang: Lang; units: Units } = $props();

  let startedAt = $state<number | null>(null);
  let now = $state(Date.now());
  let lock: WakeLockSentinel | null = null;
  let fired = new Set<number>();
  let audio: AudioContext | null = null;

  const elapsed = $derived(startedAt === null ? 0 : (now - startedAt) / 1000);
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
      steps.forEach((s, i) => {
        if (s.at > 0 && s.at <= elapsed && !fired.has(i)) { fired.add(i); beep(); }
      });
      if (elapsed >= total) stop();
    }, 100);
    return () => clearInterval(id);
  });

  async function start() {
    audio ??= new AudioContext();
    fired = new Set();
    startedAt = Date.now();
    now = startedAt;
    beep();
    lock = await navigator.wakeLock?.request('screen').catch(() => null) ?? null;
  }
  function stop() {
    startedAt = null;
    lock?.release();
    lock = null;
  }
</script>

<div class="timer">
  <div class="big">{fmtTime(elapsed)}</div>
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
