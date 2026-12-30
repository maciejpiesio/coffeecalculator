<script lang="ts">
  // Statistics (spec docs/superpowers/specs/2026-12-30-insights.md): computed on the device from the journal, beans and grinders; nothing is stored.
  import { onMount, untrack } from 'svelte';
  import { grinders, methodById } from '#lib/data.ts';
  import { beans, journal } from '#lib/swiss.svelte.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { countN, tr, trf, type Key } from '#lib/i18n.ts';
  import { showName } from '#lib/grinder-copy.ts';
  import { maxStep } from '#lib/grinder.ts';
  import { addDays, CHANGE_NAMES, grinderKey, insights, insightText, LEGACY_REV_NAME, legacyRevKey, localDate, overview, PARAM_NAMES, period, PERIODS, trends, yearSummary,
    type Granularity, type PeriodKind, type Range, type Series } from '#lib/stats.ts';
  import { dateLabel, fixed, grams1, money2, percent, rating1, secs, slots } from '#lib/stats-copy.ts';
  import StatsFigure from '#lib/StatsFigure.svelte';
  import StatsPlot from '#lib/StatsPlot.svelte';
  import YearSummary from '#lib/YearSummary.svelte';
  import GroupCompare from '#lib/GroupCompare.svelte';

  const L = $derived(settings.lang);
  let tz = $state(Intl.DateTimeFormat().resolvedOptions().timeZone);
  let now = $state(Date.now());
  const today = $derived(localDate(now, tz));
  onMount(() => {
    const refresh = () => {
      if (document.visibilityState !== 'visible') return;
      tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
      now = Date.now();
    };
    const timer = setInterval(() => {
      const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
      if (zone !== tz || localDate(Date.now(), zone) !== today) refresh();
    }, 30_000);
    document.addEventListener('visibilitychange', refresh);
    window.addEventListener('pageshow', refresh);
    window.addEventListener('focus', refresh);
    refresh();
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', refresh);
      window.removeEventListener('pageshow', refresh);
      window.removeEventListener('focus', refresh);
    };
  });
  const initialDates = untrack(() => ({ from: addDays(today, -29), to: today }));
  let draft = $state({ ...initialDates }), custom = $state({ ...initialDates });
  const draftCheck = $derived(period('custom', now, tz, draft));
  $effect(() => { if (!('error' in draftCheck) && (custom.from !== draft.from || custom.to !== draft.to)) custom = { from: draft.from, to: draft.to }; }); // the picker keeps its last valid range
  const range = $derived(period(settings.statsPeriod, now, tz, custom) as Range);
  const list = $derived(journal.list), beanList = $derived($state.snapshot(beans.list));
  const o = $derived(overview(list, beanList, range, tz));
  const t = $derived(trends(list, beanList, range, tz, now, grinders));
  const found = $derived(insights(list, beanList, range, tz, grinders));
  let more = $state(false), yearOpen = $state(false), across = $state<string | null>(null);
  const year = $derived.by(() => {
    for (const y of [+today.slice(0, 4), +today.slice(0, 4) - 1]) { const s = yearSummary(list, beanList, y, tz, now); if (s.available) return s; }
    return null;
  });

  const P: Record<PeriodKind, Key> = { '7d': 'stP7d', '30d': 'stP30d', '90d': 'stP90d', year: 'stPyear', all: 'stPall', custom: 'stPcustom' };
  const brewsN = (n: number) => countN(L, n, ['parzenie', 'parzenia', 'parzeń'], ['brew', 'brews']);
  const ratingsN = (n: number) => countN(L, n, ['ocena', 'oceny', 'ocen'], ['rating', 'ratings']);
  const method = (id: string) => methodById(id)?.name[L] ?? id;
  const grinderLabel = (key: string) => showName(list.find(e => grinderKey(e) === key)?.grinderName ?? key) + (legacyRevKey(key) ? ` · ${LEGACY_REV_NAME[L]}` : '');
  const chart = <I extends string>(id: I) => t.charts.find(c => c.id === id) as Extract<(typeof t.charts)[number], { id: I }>;

  type NumId = 'rating' | 'grind' | 'time' | 'temp';
  const TITLE: Record<NumId, Key> = { rating: 'stChartRating', grind: 'stChartGrind', time: 'stChartTime', temp: 'stChartTemp' };
  function seriesTitle(id: NumId, s: Series) {
    if (id === 'rating') return tr(L, 'stChartRating');
    if (id === 'grind') { const [m, k] = s.key.split('|'); return `${tr(L, 'stChartGrind')} · ${method(m)} · ${grinderLabel(k)}`; }
    return `${tr(L, TITLE[id])} · ${method(s.key)}`;
  }
  const valueText = (id: NumId, v: number, mean = false) =>
    id === 'rating' ? (mean ? rating1(L, v) : `${v}/5`) : id === 'time' ? secs(v) : id === 'temp' ? `${fixed(L, v, mean ? 1 : 0)} °C` : mean ? fixed(L, v, 1) : String(v);
  function bounds(id: NumId, s: Series): [number, number] {
    const lo = Math.min(...s.buckets.map(b => b.mean)), hi = Math.max(...s.buckets.map(b => b.mean));
    if (id === 'rating') return [1, 5];
    if (id === 'grind') {
      const g = grinders.find(x => x.id === list.find(e => grinderKey(e) === s.key.split('|')[1])?.grinderId);
      return [Math.max(0, Math.floor(lo) - 1), Math.min(g ? maxStep(g) ?? Infinity : Infinity, Math.ceil(hi) + 1)];
    }
    return [Math.floor(lo * 0.95), Math.ceil(hi * 1.05)];
  }
  const insufficient = $derived((['rating', 'grind', 'time', 'temp'] as const).filter(id => chart(id).series.some(s => !s.shown && s.reason !== 'flat')).map(id => tr(L, TITLE[id])));
  const gran = $derived(t.granularity as Granularity);
  const bucketRow = (id: NumId, b: Series['buckets'][number]) => [dateLabel(L, b.start, gran), String(b.n), valueText(id, b.mean, true), valueText(id, b.min), valueText(id, b.max)];
</script>

{#snippet bars(items: { label: string; value: number; text: string }[])}
  {@const max = Math.max(...items.map(i => i.value), 1)}
  <ul class="bars" aria-hidden="true">
    {#each items as it}<li><span class="bl">{it.label}</span><span class="bar"><i style:width="{(it.value / max) * 100}%"></i></span><span class="bv">{it.text}</span></li>{/each}
  </ul>
{/snippet}

{#snippet numeric(id: NumId)}
  {#each chart(id).series as s (s.key)}
    {#if s.shown}
      {@const [lo, hi] = bounds(id, s)}
      <StatsFigure title={seriesTitle(id, s)} caption={id === 'rating' ? ratingsN(s.n) : brewsN(s.n)}
        head={[tr(L, 'stColStart'), 'n', tr(L, 'stColMean'), 'min', 'max']} rows={s.buckets.map(b => bucketRow(id, b))}>
        <StatsPlot slots={slots(s.buckets, gran, b => b.mean)} {lo} {hi} first={dateLabel(L, s.buckets[0].start, gran)} last={dateLabel(L, s.buckets.at(-1)!.start, gran)} yfmt={v => (id === 'rating' ? String(v) : valueText(id, v))} />
      </StatsFigure>
      {#if id === 'grind'}
        {@const arg = s.key.split('|') as [string, string]}
        <p class="t-caption muted">{tr(L, arg[1].includes('#') ? 'cmpInstanceScope' : 'cmpLegacyModel')}</p>
        <button onclick={() => (across = across === s.key ? null : s.key)} aria-expanded={across === s.key}>{tr(L, 'stAcrossGrind')}</button>
        {#if across === s.key}<GroupCompare mode="methodAcrossGrind" {arg} title={`${tr(L, 'stAcrossGrind')} · ${method(arg[0])}`} />{/if}
      {/if}
    {:else if s.reason === 'flat'}
      <div class="kv few"><span>{seriesTitle(id, s)}</span><span>{trf(L, 'stFlat', { value: valueText(id, s.value!), count: id === 'rating' ? ratingsN(s.n) : brewsN(s.n) })}</span></div>
    {/if}
  {/each}
{/snippet}

<div class="stats">
  {#if year}
    <button class="year rule" aria-expanded={yearOpen} onclick={() => (yearOpen = !yearOpen)}><span class="t-row">{trf(L, 'stYearTitle', { year: year.year })}</span><span aria-hidden="true">{yearOpen ? '−' : '+'}</span></button>
    {#if yearOpen && year.available}<YearSummary summary={year} />{/if}
  {/if}

  <section class="section" aria-label={tr(L, 'stPeriod')}>
    <div class="periods" role="group" aria-label={tr(L, 'stPeriod')}>
      {#each PERIODS as k}<button aria-pressed={settings.statsPeriod === k} onclick={() => (settings.statsPeriod = k)}>{tr(L, P[k])}</button>{/each}
    </div>
    {#if settings.statsPeriod === 'custom'}
      <div class="dates">
        <label>{tr(L, 'stFrom')}<input type="date" bind:value={draft.from} /></label>
        <label>{tr(L, 'stTo')}<input type="date" bind:value={draft.to} /></label>
      </div>
      {#if 'error' in draftCheck}<p class="error" role="alert">{tr(L, draftCheck.error === 'order' ? 'stErrOrder' : 'stErrDate')}</p>{/if}
    {/if}
  </section>

  <section class="section rule" aria-label={tr(L, 'stOverview')}>
    <p class="hero"><span class="big">{o.brews}</span><span class="label">{tr(L, 'stBrews')}</span></p>
    {#if !o.brews}<p class="muted">{tr(L, 'stNoBrews')}</p>
    {:else}
      <div class="kv"><span>{tr(L, 'stRating')}</span><span>{o.avgRating != null ? `${rating1(L, o.avgRating)} · ${ratingsN(o.rated)}` : '—'}</span></div>
      <div class="kv"><span>{tr(L, 'stCoffee')}</span><span>{grams1(L, o.coffeeGrams)}</span></div>
      {#each o.spend as x}
        <div class="kv"><span>{tr(L, 'stSpend')}</span><span>{trf(L, 'stSpendAmount', { amount: money2(L, x.amount), cur: x.currency ?? tr(L, 'stNoCurrency') })}<br /><span class="t-caption muted">{trf(L, 'stPriceSample', { n: x.brews, total: o.brews })}</span><br /><span class="t-caption muted">{trf(L, 'stPerBrew', { amount: money2(L, x.perBrew), cur: x.currency ?? '' })}</span></span></div>
      {:else}<div class="kv"><span>{tr(L, 'stSpend')}</span><span class="muted">{trf(L, 'stNoPrice', { n: o.unpriced, total: o.brews })}</span></div>{/each}
      <div class="kv"><span>{tr(L, 'stMethods')}</span><span>{o.methods.map(m => `${method(m.method)} ${percent(m.share)}`).join(', ')}</span></div>
      <div class="kv"><span>{tr(L, 'stGrinder')}</span><span>{o.grinder ? `${showName(o.grinder.name ?? o.grinder.key)}${legacyRevKey(o.grinder.key) ? ` · ${LEGACY_REV_NAME[L]}` : ''} · ${brewsN(o.grinder.brews)}` : tr(L, 'stFew')}</span></div>
      <div class="kv"><span>{tr(L, 'stBean')}</span><span>{o.bean ? `${o.bean.name ?? ''} · ${brewsN(o.bean.brews)}` : tr(L, 'stFew')}</span></div>
      <div class="kv"><span>{tr(L, 'stBestBean')}</span><span>{o.bestBean ? `${o.bestBean.name ?? ''} · ${rating1(L, o.bestBean.avgRating)} · ${ratingsN(o.bestBean.rated)}` : tr(L, 'stFewBest')}</span></div>
      <div class="kv"><span>{tr(L, 'stBestRecipes')}</span><span>{#each o.recipes as r}{r.name[L]} · {rating1(L, r.avgRating)} · {ratingsN(r.rated)}<br />{:else}{tr(L, 'stFewBest')}{/each}</span></div>
    {/if}
  </section>

  {#if o.brews}
    <section class="section rule" aria-labelledby="st-insights">
      <h2 id="st-insights">{tr(L, 'stInsights')}</h2>
      {#each found.slice(0, more ? found.length : 3) as i}<p class="insight">{insightText(i, L, method)}</p>
      {:else}<p class="muted">{tr(L, 'stNoInsights')}</p>{/each}
      {#if found.length > 3}<button onclick={() => (more = !more)}>{tr(L, more ? 'stLess' : 'stMore')}</button>{/if}
      <p class="t-caption muted">{tr(L, 'stFootnote')}</p>
    </section>

    <section class="section rule" aria-labelledby="st-trends">
      <h2 id="st-trends">{tr(L, 'stTrends')}</h2>
      {#if insufficient.length}<p class="t-caption muted">{trf(L, 'stFewMetrics', { list: insufficient.join(', ') })}</p>{/if}
      {@render numeric('rating')}
      {@render numeric('grind')}
      {@render numeric('time')}
      {@render numeric('temp')}

      {#each [chart('changes')] as ch}
      {#if ch.events.some(e => e.beanScope === 'unidentified')}<p class="t-caption muted">{tr(L, 'cmpUnidentified')}</p>{/if}
      {#if ch.shown}
        <StatsFigure title={tr(L, 'stChartChanges')} caption={String(ch.n)} head={[tr(L, 'stColItem'), tr(L, 'stColCount')]} rows={ch.bars.map(b => [CHANGE_NAMES[b.param][L], String(b.n)])}>
          {@render bars(ch.bars.map(b => ({ label: CHANGE_NAMES[b.param][L], value: b.n, text: String(b.n) })))}
        </StatsFigure>
      {:else}<div class="kv few"><span>{tr(L, 'stChartChanges')}</span><span>{ch.n}</span></div>{/if}

      {/each}
      {#each [chart('beans')] as bn}
      {#if bn.shown}
        <StatsFigure title={tr(L, 'stChartBeans')} caption={grams1(L, bn.buckets.reduce((s, b) => s + b.grams, 0))}
          head={[tr(L, 'stColStart'), 'n', 'g']} rows={bn.buckets.map(b => [dateLabel(L, b.start, gran), String(b.n), grams1(L, b.grams)])}>
          <StatsPlot columns slots={slots(bn.buckets, gran, b => b.grams)} lo={0} hi={Math.max(...bn.buckets.map(b => b.grams))} first={dateLabel(L, bn.buckets[0].start, gran)} last={dateLabel(L, bn.buckets.at(-1)!.start, gran)} yfmt={v => String(Math.round(v))} />
        </StatsFigure>
      {/if}
      {#each bn.beans as b}<div class="kv"><span>{b.name ?? tr(L, 'stNoBean')}</span><span>{grams1(L, b.grams)} · {brewsN(b.n)}</span></div>{/each}

      {/each}
      {#each [chart('methods')] as md}
      {#if md.shown}
        <StatsFigure title={tr(L, 'stChartMethods')} head={[tr(L, 'stColItem'), tr(L, 'stColCount'), tr(L, 'stColShare')]} rows={md.bars.map(b => [method(b.method), String(b.brews), percent(b.share)])}>
          {@render bars(md.bars.map(b => ({ label: method(b.method), value: b.brews, text: `${b.brews} · ${percent(b.share)}` })))}
        </StatsFigure>
      {/if}

      {/each}
      {#each [chart('taste')] as ts}
      {#if ts.shown}
        <StatsFigure title={tr(L, 'stChartTaste')} caption={brewsN(ts.n)} head={[tr(L, 'stColItem'), tr(L, 'stColCount')]} rows={ts.bars.map(b => [tr(L, b.tag as Key), String(b.n)])}>
          {@render bars(ts.bars.map(b => ({ label: tr(L, b.tag as Key), value: b.n, text: String(b.n) })))}
        </StatsFigure>
      {:else if ts.n}<div class="kv few"><span>{tr(L, 'stChartTaste')}</span><span>{ts.bars.map(b => `${tr(L, b.tag as Key)} ${b.n}`).join(', ')}</span></div>{/if}

      {/each}
      {#each [chart('water')] as wt}
      {#if settings.water && wt.groups.length}
        {#if wt.shown}
          <StatsFigure title={tr(L, 'stChartWater')} caption={tr(L, 'cmpWaterBasis') + (wt.confounders.length ? ' · ' + trf(L, 'stWaterIndicative', { list: wt.confounders.map(p => PARAM_NAMES[p][L]).join(', ') }) : '')}
            head={[tr(L, 'stColItem'), 'n', tr(L, 'stColMean')]} rows={wt.groups.map(g => [`${g.name} (${g.key})`, String(g.rated), g.avgRating != null ? rating1(L, g.avgRating) : '—'])}>
            {@render bars(wt.groups.filter(g => g.enough).map(g => ({ label: `${g.name} (${g.key})`, value: g.avgRating!, text: `${rating1(L, g.avgRating!)} · ${ratingsN(g.rated)}` })))}
          </StatsFigure>
        {:else}{#each wt.groups as g}<div class="kv few"><span>{g.name} ({g.key})</span><span>{ratingsN(g.rated)}</span></div>{/each}{/if}
      {/if}
      {/each}
    </section>
  {/if}
</div>

<style>
  .stats { font-variant-numeric: tabular-nums; }
  .periods { display: flex; flex-wrap: wrap; gap: 8px; }
  .periods button { min-height: var(--hit); padding: 0 12px; }
  .periods button[aria-pressed='true'] { color: var(--accent); border-color: var(--accent); }
  .dates { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 12rem), 1fr)); gap: 16px; margin-top: 16px; }
  .dates label { display: grid; gap: 4px; font-weight: 700; }
  .error { color: var(--accent); }
  .hero { display: grid; margin: 16px 0 8px; }
  .muted { color: var(--muted); }
  .few > :last-child { font-weight: 400; font-size: 1rem; color: var(--muted); }
  .kv > :last-child { overflow-wrap: anywhere; }
  .insight { padding: 12px 0; margin: 0; border-bottom: 1px solid var(--hair); }
  .year { display: flex; justify-content: space-between; align-items: center; width: 100%; min-height: var(--row); border: 0; border-top: 2px solid var(--line); border-radius: 0; padding: 0; text-align: left; }
  .bars { list-style: none; margin: 0; padding: 0; display: grid; gap: 8px; }
  .bars li { display: grid; grid-template-columns: minmax(0, 9em) 1fr auto; gap: 8px; align-items: center; }
  .bl { overflow-wrap: anywhere; }
  .bar { height: 8px; background: transparent; border-bottom: 1px solid var(--hair); }
  .bar i { display: block; height: 8px; background: var(--fg); }
  .bv { font-weight: 700; white-space: nowrap; }
  h2 { margin: 0 0 8px; }
  button + :global(section) { margin-top: 8px; }
</style>
