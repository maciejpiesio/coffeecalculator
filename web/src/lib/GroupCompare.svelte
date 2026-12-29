<script lang="ts">
  // STATS-004 group comparison: descriptive only; a group below 3 ratings shows its count, never a mean comparison.
  import { grinders } from '#lib/data.ts';
  import { journal } from '#lib/swiss.svelte.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { countN, tr, trf } from '#lib/i18n.ts';
  import { groupCompare, PARAM_NAMES, type CompareMode } from '#lib/stats.ts';
  import { rating1 } from '#lib/stats-copy.ts';
  let { mode, arg, title }: { mode: CompareMode; arg: string | [string, string]; title: string } = $props();
  const L = $derived(settings.lang);
  const result = $derived(groupCompare(grinders, journal.list, mode, arg));
  const brewsN = (n: number) => countN(L, n, ['parzenie', 'parzenia', 'parzeń'], ['brew', 'brews']);
  const label = (g: (typeof result.groups)[number]) => (typeof g.name === 'object' ? g.name[L] : g.name ? `${g.name} (${g.key})` : g.key);
</script>

<section class="section rule" aria-label={title}>
  <h2>{title}</h2>
  {#if result.basis === 'similarRecordedGhKh'}<p class="t-caption muted">{tr(L, 'cmpWaterBasis')}</p>{/if}
  {#if mode === 'methodAcrossGrind'}<p class="t-caption muted">{tr(L, arg[1].includes('#') ? 'cmpInstanceScope' : 'cmpLegacyModel')}</p>{/if}
  {#each result.groups as g (g.key)}
    <div class="kv"><span>{label(g)}</span><span>{g.enough && g.avgRating != null ? `${rating1(L, g.avgRating)} · ${brewsN(g.n)}` : `${brewsN(g.n)} · ${tr(L, 'stGroupFew')}`}</span></div>
  {/each}
  {#if result.confounders.length}<p class="muted">{trf(L, 'stOtherDiffered', { list: result.confounders.map(p => PARAM_NAMES[p][L]).join(', ') })}</p>{/if}
  <p class="t-caption muted">{tr(L, 'stFootnote')}</p>
</section>

<style>
  section { padding-top: 16px; font-variant-numeric: tabular-nums; }
  h2 { margin: 0 0 8px; }
  .muted { color: var(--muted); }
</style>
