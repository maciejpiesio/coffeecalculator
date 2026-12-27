<script lang="ts">
  // STATS-006: one Swiss screen, recomputed when opened. No streaks, goals, confetti or share action.
  import { settings } from '#lib/settings.svelte.ts';
  import { methodById } from '#lib/data.ts';
  import { countN, tr, trf } from '#lib/i18n.ts';
  import type { YearSummary } from '#lib/stats.ts';
  import { dateLabel, grams1, money2, percent, rating1 } from '#lib/stats-copy.ts';
  import StatsFigure from '#lib/StatsFigure.svelte';
  import StatsPlot from '#lib/StatsPlot.svelte';
  let { summary }: { summary: Extract<YearSummary, { available: true }> } = $props();
  const L = $derived(settings.lang);
  const s = $derived(summary);
  const busiest = $derived(s.months.reduce((b, m, i) => (m.brews > s.months[b].brews ? i : b), 0));
  const monthName = (m: string) => dateLabel(L, m + '-01', 'month');
  const ratingsN = (n: number) => countN(L, n, ['ocena', 'oceny', 'ocen'], ['rating', 'ratings']);
</script>

<section class="section" aria-labelledby="year-title">
  <h2 id="year-title" class="t-action">{trf(L, 'stYearTitle', { year: s.year })}</h2>
  <div class="nums">
    <div><span class="big">{s.brews}</span><span class="label">{tr(L, 'stBrews')}</span></div>
    <div><span class="big">{s.days}</span><span class="label">{tr(L, 'stYearDays')}</span></div>
  </div>
  <div class="rule">
    <div class="kv"><span>{tr(L, 'stCoffee')}</span><span>{grams1(L, s.coffeeGrams)}</span></div>
    <div class="kv"><span>{tr(L, 'stYearBeans')}</span><span>{s.beans}</span></div>
    <div class="kv"><span>{tr(L, 'stYearRecipes')}</span><span>{s.recipes}</span></div>
    <div class="kv"><span>{tr(L, 'stYearTop')}</span><span>{s.topRecipe.name[L]} · {s.topRecipe.brews}</span></div>
    <div class="kv"><span>{tr(L, 'stMethods')}</span><span>{s.methods.map(m => `${methodById(m.method)?.name[L] ?? m.method} ${percent(m.share)}`).join(', ')}</span></div>
    {#if s.bestBean}<div class="kv"><span>{tr(L, 'stBestBean')}</span><span>{s.bestBean.name} · {rating1(L, s.bestBean.avgRating)} · {ratingsN(s.bestBean.rated)}</span></div>{/if}
    <div class="kv"><span>{tr(L, 'stRating')}</span><span>{s.avgRating != null ? `${rating1(L, s.avgRating)} · ${ratingsN(s.rated)}` : '—'}</span></div>
    {#each s.spend as x}<div class="kv"><span>{tr(L, 'stSpend')}</span><span>{trf(L, 'stSpendLine', { amount: money2(L, x.amount), cur: x.currency ?? tr(L, 'stNoCurrency'), n: x.brews, total: s.brews })}</span></div>{/each}
    <div class="kv"><span>{tr(L, 'stYearFirst')}</span><span>{dateLabel(L, s.first)}</span></div>
  </div>
  <StatsFigure title={tr(L, 'stYearMonths')} head={[tr(L, 'stMonth'), tr(L, 'stBrews')]} rows={s.months.map(m => [monthName(m.month), String(m.brews)])}>
    <StatsPlot columns slots={s.months.map(m => m.brews)} lo={0} hi={Math.max(1, ...s.months.map(m => m.brews))} highlight={busiest} first={monthName(s.months[0].month)} last={monthName(s.months[11].month)} />
  </StatsFigure>
</section>

<style>
  section { font-variant-numeric: tabular-nums; }
  .nums { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; margin: 16px 0; }
  .nums > div { display: grid; }
  .kv > :last-child { overflow-wrap: anywhere; }
</style>
