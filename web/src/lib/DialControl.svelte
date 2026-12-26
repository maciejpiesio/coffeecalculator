<script lang="ts">
  import { angleFor, dialRange, pointerAngle, quantize, Drag, SWEEP } from './dial';
  import { parseDecimal } from './brew';
  import Icon from './Icon.svelte';
  import { fmt } from './units';
  import { dialEvent, dialIndex } from './feedback';
  import { feedback } from './sensory';
  /** value/base/step are in display units (g or oz). onvalue gets valid numbers only; oninvalid reports a bad typed value.
   *  budget: height the page can give the ring so the summary stays above the start button. */
  let { value, base, step, unit, label, minus, plus, edit, prefix = '', disabled = false, budget = 300, onvalue, oninvalid }: {
    value: number; base: number; step: number; unit: string; label: string; minus: string; plus: string; edit: string;
    prefix?: string; disabled?: boolean; budget?: number; onvalue: (v: number) => void; oninvalid: (bad: boolean) => void;
  } = $props();

  let width = $state(320);
  // Diameter: min(content width, 300, height budget), never below 224 because of height: a short screen scrolls the
  // summary instead of losing the dial. Only a narrow width (or very large text) gives the linear editor.
  const D = $derived(Math.floor(Math.min(width, 300, Math.max(224, budget))));
  // Very large text (over 130 %) would overflow the ring: use the linear editor, as on Android.
  const textScale = parseFloat(getComputedStyle(document.documentElement).fontSize) / 16 || 1;
  const ring = $derived(D >= 224 && base > 0 && textScale <= 1.3);
  const decimals = $derived(Math.max(0, Math.round(-Math.log10(step))));
  let frozen = $state<[number, number] | null>(null);
  const range = $derived(frozen ?? dialRange(base, value));
  const R = $derived(D / 2 - 2);
  // Closed face: 60 ticks every 6° from 12 o'clock; the bottom 90° outside the 270° gesture range is dimmed.
  const ticks = Array.from({ length: 60 }, (_, i) => i);
  const dim = (deg: number) => deg > SWEEP / 2 && deg < 360 - SWEEP / 2;
  // The marker sits at the exact angle, not snapped to a tick.
  const marker = $derived(angleFor(value, range[0], range[1]));
  const pt = (deg: number, r: number) => { const t = (deg * Math.PI) / 180; return [D / 2 + r * Math.sin(t), D / 2 - r * Math.cos(t)]; };
  const tip = $derived(pt(marker, R));
  const tail = $derived(pt(marker, R - 18));

  let drag: Drag | null = null;
  // Drag, +/- and the accessible slider share this path; typing stays quiet (half-typed numbers are not positions).
  function emit(v: number) {
    if (v === value) return; // no events without a change
    const e = dialEvent(dialIndex(value, step), dialIndex(v, step), dialIndex(base, step));
    onvalue(v);
    if (e) feedback(e);
  }
  const local = (e: PointerEvent, el: Element) => { const b = el.getBoundingClientRect(); return [e.clientX - b.left - b.width / 2, e.clientY - b.top - b.height / 2]; };
  function down(e: PointerEvent) {
    if (disabled || !ring) return;
    const el = e.currentTarget as Element;
    const [dx, dy] = local(e, el);
    // Only a gesture that starts on the ring (48 px hit band) is taken; the centre and the page keep scrolling.
    if (Math.abs(Math.hypot(dx, dy) - (R - 9)) > 24) return;
    frozen = dialRange(base, value);
    drag = new Drag(value, frozen[0], frozen[1], step, pointerAngle(dx, dy));
    el.setPointerCapture(e.pointerId);
    e.preventDefault();
  }
  function move(e: PointerEvent) { if (drag) { const [dx, dy] = local(e, e.currentTarget as Element); emit(drag.move(pointerAngle(dx, dy))); } }
  function up(e: PointerEvent) {
    if (!drag) return;
    drag = null; frozen = null;
    try { (e.currentTarget as Element).releasePointerCapture(e.pointerId); } catch { /* already released */ }
  }
  const bump = (dir: number) => emit(Math.max(step, quantize(value, dir * step, step)));

  let editing = $state(false);
  let text = $state('');
  let input = $state<HTMLInputElement>();
  function openEdit() { text = fmt(value, decimals).replace(/\s/g, ''); editing = true; queueMicrotask(() => input?.select()); }
  function typed(t: string) {
    text = t;
    const v = parseDecimal(t);
    const ok = v !== null && Number.isFinite(v) && v > 0;
    oninvalid(!ok);
    if (ok) onvalue(Number(v.toFixed(decimals)));
  }
  function closeEdit() { editing = false; oninvalid(false); }
</script>

<div class="dial" bind:clientWidth={width} class:linear={!ring}>
  {#if ring}
    <svg width={D} height={D} viewBox="0 0 {D} {D}" aria-hidden="true" class="ticks" class:disabled
      onpointerdown={down} onpointermove={move} onpointerup={up} onpointercancel={up} onlostpointercapture={up}>
      <circle class="hit" cx={D / 2} cy={D / 2} r={R - 9} />
      {#each ticks as i}
        {@const deg = 6 * i}
        {@const len = i % 5 === 0 ? 12 : 6}
        {@const [x1, y1] = pt(deg, R)}
        {@const [x2, y2] = pt(deg, R - len)}
        <line {x1} {y1} {x2} {y2} stroke-width={i % 5 === 0 ? 2 : 1} class:dim={dim(deg)} />
      {/each}
      <line class="on" x1={tip[0]} y1={tip[1]} x2={tail[0]} y2={tail[1]} stroke-width="4" />
    </svg>
  {/if}
  <div class="centre">
    {#if editing}
      <label class="edit"><span class="sr-only">{label}</span>
        <input bind:this={input} class="t-dial" type="text" inputmode="decimal" value={text} oninput={(e) => typed(e.currentTarget.value)}
          onblur={closeEdit} onkeydown={(e) => { if (e.key === 'Enter' || e.key === 'Escape') { e.preventDefault(); closeEdit(); } }} />
        <span class="unit">{unit}</span>
      </label>
    {:else}
      <button class="value" {disabled} onclick={openEdit} aria-label="{edit}: {label} {prefix} {fmt(value, decimals)} {unit}">
        <span class="t-dial">{prefix}{fmt(value, decimals)}</span><span class="unit">{unit}</span>
      </button>
    {/if}
    <span class="t-body muted">{label}</span>
    <div class="pm">
      <button class="icon-btn round" {disabled} aria-label="{minus} {label}" onclick={() => bump(-1)}><Icon name="minus" /></button>
      <button class="icon-btn round" {disabled} aria-label="{plus} {label}" onclick={() => bump(1)}><Icon name="plus" /></button>
    </div>
    <!-- Native slider semantics: value, min/max and unit for screen readers and arrow keys. -->
    <input class="sr-only" type="range" min={range[0]} max={range[1]} {step} {value} {disabled} aria-label={label}
      aria-valuetext="{prefix} {fmt(value, decimals)} {unit}" oninput={(e) => emit(Number(e.currentTarget.value))} />
  </div>
</div>

<style>
  .dial { position: relative; display: grid; place-items: center; width: 100%; margin: 8px 0 16px; }
  .dial.linear { padding: 16px 0; border-bottom: 1px solid var(--hair); }
  .ticks { grid-area: 1 / 1; display: block; touch-action: pan-y; }
  .hit { fill: none; stroke: transparent; stroke-width: 48px; pointer-events: stroke; touch-action: none; cursor: grab; }
  line { stroke: var(--fg); stroke-linecap: butt; pointer-events: none; }
  line.on { stroke: var(--accent); }
  line.dim { opacity: 0.35; }
  .ticks.disabled line { opacity: 0.45; }
  .ticks.disabled line.dim { opacity: 0.2; }
  .centre { grid-area: 1 / 1; display: grid; justify-items: center; gap: 4px; position: relative; pointer-events: none; }
  .centre > * { pointer-events: auto; }
  .value { border: 0; padding: 0 8px; display: inline-flex; align-items: baseline; gap: 6px; min-height: var(--hit); }
  .t-dial { font-size: 4rem; line-height: 4.375rem; font-weight: 800; letter-spacing: -0.035em; }
  .unit { font-size: 2rem; line-height: 2.5rem; font-weight: 800; letter-spacing: -0.02em; }
  .edit { display: inline-flex; align-items: baseline; gap: 6px; }
  .edit input { width: 4.5ch; text-align: right; border: 0; border-bottom: 2px solid var(--accent); border-radius: 0; padding: 0; font-feature-settings: 'tnum' 1; }
  .pm { display: flex; gap: 32px; margin-top: 8px; }
  .round { border: 2px solid var(--fg); }
  .round:disabled { opacity: 0.45; }
</style>
