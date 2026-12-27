<script lang="ts">
  // STATS-002 drawing: ink 2 px line (or ink columns), 1 px hairline axes, one red element, gaps for empty buckets, no fills or gradients.
  // The drawing is aria-hidden: the figure's table carries the exact values.
  let { slots, lo, hi, first, last, highlight = null, columns = false, yfmt = (v: number) => String(v) }:
    { slots: (number | null)[]; lo: number; hi: number; first: string; last: string; highlight?: number | null; columns?: boolean; yfmt?: (v: number) => string } = $props();
  const W = 328, H = 152, L = 40, R = 8, T = 8, B = 24;
  const step = $derived(slots.length > 1 ? (W - L - R) / (slots.length - (columns ? 0 : 1)) : 0);
  const x = (i: number) => (columns ? L + step * (i + 0.5) : slots.length > 1 ? L + i * step : (L + W - R) / 2);
  const y = (v: number) => T + (H - T - B) * (1 - (hi === lo ? 0.5 : (v - lo) / (hi - lo)));
  const path = $derived(slots.map((v, i) => (v == null ? '' : `${i && slots[i - 1] != null ? 'L' : 'M'}${x(i).toFixed(1)},${y(v).toFixed(1)}`)).join(''));
  const mark = $derived(highlight ?? slots.findLastIndex(v => v != null));
</script>

<svg viewBox="0 0 {W} {H}" width="100%" aria-hidden="true" focusable="false">
  <line class="axis" x1={L} y1={H - B} x2={W - R} y2={H - B} />
  <line class="axis" x1={L} y1={T} x2={L} y2={H - B} />
  <text x={L - 6} y={y(hi) + 4} text-anchor="end">{yfmt(hi)}</text>
  <text x={L - 6} y={y(lo) + 4} text-anchor="end">{yfmt(lo)}</text>
  <text x={L} y={H - 6}>{first}</text>
  <text x={W - R} y={H - 6} text-anchor="end">{last}</text>
  {#if columns}
    {#each slots as v, i}
      {#if v != null && v > 0}<rect class:accent={i === mark} x={x(i) - Math.max(1, step * 0.3)} width={Math.max(2, step * 0.6)} y={y(v)} height={H - B - y(v)} />{/if}
    {/each}
  {:else}
    <path d={path} />
    {#each slots as v, i}{#if v != null}<circle class:accent={i === mark} cx={x(i)} cy={y(v)} r={i === mark ? 4 : 2.5} />{/if}{/each}
  {/if}
</svg>

<style>
  svg { display: block; max-width: 100%; color: var(--fg); font-variant-numeric: tabular-nums; overflow: visible; }
  .axis { stroke: var(--hair); stroke-width: 1; }
  path { fill: none; stroke: currentColor; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
  circle, rect { fill: currentColor; }
  .accent { fill: var(--accent); }
  text { fill: var(--muted); font-size: 11px; font-weight: 600; }
</style>
