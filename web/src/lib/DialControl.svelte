<script lang="ts">
  import { angleFor, dialRange, pointerAngle, quantize, Drag } from './dial';
  import { parseDecimal } from './brew';
  import Icon from './Icon.svelte';
  import { fmt } from './units';
  /** value/base/step are in display units (g or oz). onvalue gets valid numbers only; oninvalid reports a bad typed value. */
  let { value, base, step, unit, label, minus, plus, edit, disabled = false, onvalue, oninvalid }: {
    value: number; base: number; step: number; unit: string; label: string; minus: string; plus: string; edit: string;
    disabled?: boolean; onvalue: (v: number) => void; oninvalid: (bad: boolean) => void;
  } = $props();

  let width = $state(320);
  let height = $state(800);
  // Diameter: min(content width, 320, 38 % of the usable height); below 224 the linear editor takes over.
  const D = $derived(Math.floor(Math.min(width, 320, height * 0.38)));
  const ring = $derived(D >= 224 && base > 0);
  const decimals = $derived(Math.max(0, Math.round(-Math.log10(step))));
  let frozen = $state<[number, number] | null>(null);
  const range = $derived(frozen ?? dialRange(base, value));
  const R = $derived(D / 2 - 2);
  const active = $derived(Math.round(((angleFor(value, range[0], range[1]) + 135) / 270) * 60));
  const ticks = Array.from({ length: 61 }, (_, i) => i);
  const pt = (deg: number, r: number) => { const t = (deg * Math.PI) / 180; return [D / 2 + r * Math.sin(t), D / 2 - r * Math.cos(t)]; };

  let drag: Drag | null = null;
  let lastBuzz = 0;
  function emit(v: number) {
    if (v === value) return; // no events without a change
    onvalue(v);
    const now = performance.now();
    if (now - lastBuzz > 80) { lastBuzz = now; try { navigator.vibrate?.(4); } catch { /* none */ } }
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

<svelte:window bind:innerHeight={height} />
<div class="dial" bind:clientWidth={width} class:linear={!ring}>
  {#if ring}
    <svg width={D} height={D} viewBox="0 0 {D} {D}" aria-hidden="true" class="ticks" class:disabled
      onpointerdown={down} onpointermove={move} onpointerup={up} onpointercancel={up} onlostpointercapture={up}>
      <circle class="hit" cx={D / 2} cy={D / 2} r={R - 9} />
      {#each ticks as i}
        {@const deg = -135 + 4.5 * i}
        {@const len = i === active ? 18 : i % 5 === 0 ? 12 : 6}
        {@const [x1, y1] = pt(deg, R)}
        {@const [x2, y2] = pt(deg, R - len)}
        <line {x1} {y1} {x2} {y2} stroke-width={i === active ? 4 : i % 5 === 0 ? 2 : 1} class:on={i === active} />
      {/each}
    </svg>
  {/if}
  <div class="centre">
    {#if editing}
      <label class="edit"><span class="sr-only">{label}</span>
        <input bind:this={input} class="t-dose" type="text" inputmode="decimal" value={text} oninput={(e) => typed(e.currentTarget.value)}
          onblur={closeEdit} onkeydown={(e) => { if (e.key === 'Enter' || e.key === 'Escape') { e.preventDefault(); closeEdit(); } }} />
        <span class="t-action">{unit}</span>
      </label>
    {:else}
      <button class="value" {disabled} onclick={openEdit} aria-label="{edit}: {label} {fmt(value, decimals)} {unit}">
        <span class="t-dose">{fmt(value, decimals)}</span><span class="unit">{unit}</span>
      </button>
    {/if}
    <span class="t-body muted">{label}</span>
    <div class="pm">
      <button class="icon-btn round" {disabled} aria-label="{minus} {label}" onclick={() => bump(-1)}><Icon name="minus" /></button>
      <button class="icon-btn round" {disabled} aria-label="{plus} {label}" onclick={() => bump(1)}><Icon name="plus" /></button>
    </div>
    <!-- Native slider semantics: value, min/max and unit for screen readers and arrow keys. -->
    <input class="sr-only" type="range" min={range[0]} max={range[1]} {step} {value} {disabled} aria-label={label}
      aria-valuetext="{fmt(value, decimals)} {unit}" oninput={(e) => emit(Number(e.currentTarget.value))} />
  </div>
</div>

<style>
  .dial { position: relative; display: grid; place-items: center; width: 100%; margin: 8px 0 16px; }
  .dial.linear { padding: 16px 0; border-bottom: 1px solid var(--hair); }
  .ticks { grid-area: 1 / 1; display: block; touch-action: pan-y; }
  .hit { fill: none; stroke: transparent; stroke-width: 48px; pointer-events: stroke; touch-action: none; cursor: grab; }
  line { stroke: var(--fg); stroke-linecap: butt; pointer-events: none; }
  line.on { stroke: var(--accent); }
  .ticks.disabled line { opacity: 0.45; }
  .centre { grid-area: 1 / 1; display: grid; justify-items: center; gap: 4px; position: relative; pointer-events: none; }
  .centre > * { pointer-events: auto; }
  .value { border: 0; padding: 0 8px; display: inline-flex; align-items: baseline; gap: 6px; min-height: var(--hit); }
  .unit { font-size: 2.25rem; font-weight: 800; letter-spacing: -0.035em; }
  .edit { display: inline-flex; align-items: baseline; gap: 6px; }
  .edit input { width: 4.5ch; text-align: right; border: 0; border-bottom: 2px solid var(--accent); border-radius: 0; padding: 0; font-feature-settings: 'tnum' 1; }
  .pm { display: flex; gap: 32px; margin-top: 8px; }
  .round { border: 2px solid var(--fg); }
  .round:disabled { opacity: 0.45; }
</style>
