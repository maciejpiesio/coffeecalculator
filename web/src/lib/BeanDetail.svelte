<script lang="ts">
  import { resolve } from '$app/paths';
  import { beanLedger, beanStats, eventId, localDay, type Bean, type StockEvent } from '#lib/beans.ts';
  import { sortJournal } from '#lib/journal.ts';
  import { recipes, grinders } from '#lib/data.ts';
  import { showName } from '#lib/grinder-copy.ts';
  import { mine, settings, storageStatus } from '#lib/settings.svelte.ts';
  import { communityRecipes } from '#lib/community.svelte.ts';
  import { addBeanEventEntry, journal, removeBeanEntry, saveBeanEntry } from '#lib/swiss.svelte.ts';
  import { countN, gramsText, num, tr, trf } from '#lib/i18n.ts';
  import BeanImage from '#lib/BeanImage.svelte';
  import StockPanel, { type StockMode } from '#lib/StockPanel.svelte';
  import JournalComparison from '#lib/JournalComparison.svelte';
  import GroupCompare from '#lib/GroupCompare.svelte';
  import { groupCompare } from '#lib/stats.ts';
  // BEAN-004: current bag, best and latest brew, statistics, history, and the bean's actions. Compact: rows, rules, one red accent.
  let { bean, onedit, onclose }: { bean: Bean; onedit: () => void; onclose: () => void } = $props();
  const L = $derived(settings.lang);
  const ledger = $derived(beanLedger(bean, journal.list));
  const stats = $derived(beanStats(bean, journal.list, localDay()));
  const brews = $derived(sortJournal(journal.list.filter(e => e.beanId === bean.id)));
  const latest = $derived(brews[0] ?? null);
  const bestEntry = $derived(stats.best ? brews.find(e => e.id === stats.best!.entryId) ?? null : null);
  const findRecipe = (id: string) => recipes.find(r => r.id === id) ?? mine.list.find(r => r.id === id) ?? communityRecipes().find(r => r.id === id);
  const repeatHref = (recipeId: string, entryId: string) => resolve('/recipe') + '?id=' + encodeURIComponent(recipeId) + '&journal=' + encodeURIComponent(entryId);
  const startHref = $derived(latest && findRecipe(latest.recipeId) ? resolve('/recipe') + '?id=' + encodeURIComponent(latest.recipeId) + '&bean=' + encodeURIComponent(bean.id) : resolve('/'));
  const acrossShown = $derived(groupCompare(grinders, journal.list, 'beanAcrossRecipes', bean.id).shown);
  let across = $state(false);
  let panel = $state<{ mode: StockMode; prefill: number | null } | null>(null);
  let comparing = $state(false), deleting = $state(false), busy = $state(false), message = $state('');
  const date = (at: number) => new Date(at).toLocaleDateString(L === 'pl' ? 'pl-PL' : 'en-GB', { dateStyle: 'medium' });
  const money = (x: number, digits = 2) => `${num(L, x, digits)}${stats.currency ? ' ' + stats.currency : ''}`;
  const days = (n: number) => countN(L, n, ['dzień', 'dni', 'dni'], ['day', 'days']);
  const brewsN = (n: number) => countN(L, n, ['parzenie', 'parzenia', 'parzeń'], ['brew', 'brews']);
  const grinderName = (id: string | null) => showName(grinders.find(g => g.id === id)?.name ?? '');

  type Item = { at: number; key: string; kind: 'event'; e: StockEvent; undone: boolean } | { at: number; key: string; kind: 'brew'; id: string; name: string; dose: number; state: 'counted' | 'skipped' | 'before' };
  const timeline = $derived.by(() => {
    const events = bean.stock?.events ?? [];
    const undone = new Set(ledger.undone);
    const items: Item[] = events.filter(e => e.kind !== 'undo').map(e => ({ at: e.at, key: e.id, kind: 'event' as const, e, undone: undone.has(e.id) }));
    for (const e of brews) items.push({ at: e.brewedAt, key: e.id, kind: 'brew', id: e.id, name: e.recipeName[L], dose: e.dose,
      state: ledger.counted.includes(e.id) ? 'counted' : ledger.skipped.includes(e.id) ? 'skipped' : 'before' });
    return items.sort((a, b) => b.at - a.at || (a.key < b.key ? 1 : -1));
  });
  const skipOf = (entryId: string) => (bean.stock?.events ?? []).find(e => e.kind === 'skip' && e.entryId === entryId && !ledger.undone.includes(e.id));
  async function record(events: StockEvent[]) {
    busy = true;
    const ok = await addBeanEventEntry(bean.id, events);
    busy = false;
    if (!ok) message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
  const undo = (target: string) => record([{ id: eventId(), at: Date.now(), kind: 'undo', target }]);
  const skip = (entryId: string) => record([{ id: eventId(), at: Date.now(), kind: 'skip', entryId }]);
  async function flag(patch: Partial<Bean>) {
    busy = true;
    const next = { ...$state.snapshot(bean), ...patch } as Bean;
    for (const k of Object.keys(patch) as (keyof Bean)[]) if (!patch[k]) delete next[k];
    const ok = await saveBeanEntry(next);
    busy = false;
    if (!ok) message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
  async function remove() {
    busy = true;
    const ok = await removeBeanEntry(bean.id);
    busy = false;
    if (ok || storageStatus.temporary) onclose(); else message = tr(L, 'journalFailed');
  }
  const eventText = (e: StockEvent) => e.kind === 'bag' ? `${tr(L, 'beanNewBag')} +${gramsText(L, e.grams)}`
    : e.kind === 'waste' ? `${tr(L, 'beanWaste')} −${gramsText(L, e.grams)}${e.note ? ' · ' + e.note : ''}`
    : e.kind === 'adjust' ? `${tr(L, 'beanAdjust')} ${e.grams > 0 ? '+' : '−'}${gramsText(L, Math.abs(e.grams))}${e.note ? ' · ' + e.note : ''}`
    : e.kind === 'skip' ? tr(L, 'beanSkip') : '';
</script>

<article class="bean-detail" aria-labelledby="bean-name">
  <button class="back" onclick={onclose}>{tr(L, 'back')}</button>
  <header>
    <div class="head-copy">
      <h3 id="bean-name" class="t-action">{bean.name}</h3>
      {#if bean.roaster || bean.origin}<p class="muted">{[bean.roaster, bean.origin, bean.region].filter(Boolean).join(' · ')}</p>{/if}
      {#if bean.flavorNotes?.length}<p class="t-caption">{bean.flavorNotes.join(' · ')}</p>{/if}
      <p class="badges">{#if bean.finished}<span class="badge">{tr(L, 'beanFinished')}</span>{/if}{#if bean.archived}<span class="badge">{tr(L, 'beanArchived')}</span>{/if}</p>
    </div>
    {#if bean.image}<BeanImage id={bean.image.id} alt={tr(L, 'beanImage')} size={88} />{/if}
  </header>

  {#if ledger.negative}
    <div class="flag" role="alert">
      <p class="t-row accent">{tr(L, 'beanCheckStock')}</p>
      <p>{trf(L, 'beanShortfall', { g: gramsText(L, -ledger.remaining!) })}</p>
      <div class="buttons">
        <button disabled={busy} onclick={() => panel = { mode: 'set', prefill: 0 }}>{tr(L, 'beanWeigh')}</button>
        <button disabled={busy} onclick={() => panel = { mode: 'bag', prefill: null }}>{tr(L, 'beanNewBag')}</button>
        <a class="button" href="#bean-history">{tr(L, 'beanReview')}</a>
      </div>
    </div>
  {/if}

  <section aria-labelledby="bean-bag">
    <h4 id="bean-bag" class="t-label">{tr(L, 'beanCurrentBag')}</h4>
    {#if ledger.tracked}
      <div class="kv"><span>{tr(L, 'beanRemaining')}</span><span class="mid" class:accent={ledger.negative}>{gramsText(L, ledger.remaining!)}</span></div>
      {#if stats.brewsLeft != null}<div class="kv"><span>{tr(L, 'beanBrewsLeft')}</span><span>≈ {brewsN(stats.brewsLeft)} <span class="muted t-caption">({tr(L, 'beanEstimate')})</span></span></div>{/if}
    {/if}
    {#if stats.daysSinceRoast != null}<div class="kv"><span>{tr(L, 'beanSinceRoast')}</span><span>{days(stats.daysSinceRoast)}</span></div>{/if}
    {#if stats.daysSinceOpening != null}<div class="kv"><span>{tr(L, 'beanSinceOpening')}</span><span>{days(stats.daysSinceOpening)}</span></div>{/if}
    {#if stats.costPerGram != null}<div class="kv"><span>{tr(L, 'beanCostGram')}</span><span>{money(stats.costPerGram)}/g</span></div>{/if}
    {#if stats.costPerBrew != null}<div class="kv"><span>{tr(L, 'beanCostBrew')}</span><span>≈ {money(stats.costPerBrew)} <span class="muted t-caption">({tr(L, 'beanEstimate')})</span></span></div>{/if}
    {#if stats.brewsLeft != null || stats.costPerBrew != null}<p class="t-caption muted">{tr(L, 'beanEstimateBasis')}</p>{/if}
    <div class="buttons">
      {#if ledger.tracked}
        <button disabled={busy} onclick={() => panel = { mode: 'bag', prefill: null }}>{tr(L, 'beanNewBag')}</button>
        <button disabled={busy} onclick={() => panel = { mode: 'set', prefill: ledger.negative ? 0 : ledger.remaining }}>{tr(L, 'beanSetRemaining')}</button>
        <button disabled={busy} onclick={() => panel = { mode: 'waste', prefill: null }}>{tr(L, 'beanWaste')}</button>
      {:else}
        <button disabled={busy} onclick={() => panel = { mode: 'track', prefill: null }}>{tr(L, 'beanTrack')}</button>
      {/if}
    </div>
    {#if panel}{#key panel}<StockPanel {bean} mode={panel.mode} prefill={panel.prefill} onclose={() => panel = null} />{/key}{/if}
  </section>

  <section aria-labelledby="bean-brew">
    <h4 id="bean-brew" class="t-label">{tr(L, 'beanStatsTitle')}</h4>
    {#if !brews.length}<p class="muted">{tr(L, 'beanNoBrews')}</p>{/if}
    {#if brews.length}<div class="kv"><span>{tr(L, 'beanBrews')}</span><span>{stats.brews}</span></div>{/if}
    {#if stats.avgRating != null}<div class="kv"><span>{tr(L, 'beanAvgRating')}</span><span>{num(L, stats.avgRating, 1)} / 5 <span class="muted t-caption">({stats.rated})</span></span></div>{/if}
    {#if bestEntry}
      <div class="kv"><span>{tr(L, 'beanBestRecipe')}</span><span>{bestEntry.recipeName[L]} · {bestEntry.rating}/5</span></div>
    {/if}
    {#if stats.bestGrind}<div class="kv"><span>{tr(L, 'beanBestGrind')}</span><span>{stats.bestGrind.grind}{grinderName(stats.bestGrind.grinderId) ? ' · ' + grinderName(stats.bestGrind.grinderId) : ''}</span></div>{/if}
    {#if latest}<div class="kv"><span>{tr(L, 'beanLatest')}</span><span>{latest.recipeName[L]} · {date(latest.brewedAt)}</span></div>{/if}
    <div class="buttons">
      <a class="button primary" href={startHref}>{tr(L, 'beanStart')}</a>
      {#if bestEntry}
        {#if findRecipe(bestEntry.recipeId) || bestEntry.brewSnapshot}<a class="button" href={repeatHref(bestEntry.recipeId, bestEntry.id)}>{tr(L, 'beanRepeatBest')}</a>
        {:else}<button disabled>{tr(L, 'beanRecipeGone')}</button>{/if}
      {/if}
      {#if latest && latest !== bestEntry && (findRecipe(latest.recipeId) || latest.brewSnapshot)}<a class="button" href={repeatHref(latest.recipeId, latest.id)}>{tr(L, 'brewAgain')}</a>{/if}
      {#if brews.length > 1}<button aria-pressed={comparing} onclick={() => comparing = !comparing}>{tr(L, 'beanCompareLast')}</button>{/if}
      {#if acrossShown}<button aria-expanded={across} onclick={() => across = !across}>{tr(L, 'stAcrossRecipes')}</button>{/if}
    </div>
    {#if comparing && brews.length > 1}<JournalComparison a={brews[1]} b={brews[0]} manual />{/if}
    {#if across && acrossShown}<GroupCompare mode="beanAcrossRecipes" arg={bean.id} title={tr(L, 'stAcrossRecipes')} />{/if}
  </section>

  {#if timeline.length}
    <section aria-labelledby="bean-history" id="bean-history">
      <h4 class="t-label" id="bean-history-title">{tr(L, 'beanTimeline')}</h4>
      <ul>
        {#each timeline as item (item.key)}
          <li class="line" class:undone={item.kind === 'event' && item.undone}>
            <span class="t-caption muted when">{date(item.at)}</span>
            {#if item.kind === 'event'}
              <span class="what">{eventText(item.e)}{#if item.undone} · {tr(L, 'beanUndone')}{/if}</span>
              {#if !item.undone}<button class="small" disabled={busy} onclick={() => undo(item.e.id)}>{tr(L, 'undo')}</button>{/if}
            {:else}
              <span class="what">{item.name} {#if item.state === 'counted'}<span class="t-row nowrap">−{gramsText(L, item.dose)}</span>{:else}<span class="muted">{gramsText(L, item.dose)}{item.state === 'skipped' ? ' · ' + tr(L, 'beanSkip') : ''}</span>{/if}</span>
              {#if item.state === 'counted'}<button class="small" disabled={busy} onclick={() => skip(item.id)}>{tr(L, 'beanSkipAction')}</button>
              {:else if item.state === 'skipped'}{@const s = skipOf(item.id)}{#if s}<button class="small" disabled={busy} onclick={() => undo(s.id)}>{tr(L, 'undo')}</button>{/if}{/if}
            {/if}
          </li>
        {/each}
      </ul>
    </section>
  {/if}

  <div class="buttons actions">
    <button disabled={busy} onclick={onedit}>{tr(L, 'beanEdit')}</button>
    <button disabled={busy} onclick={() => flag({ finished: !bean.finished })}>{tr(L, bean.finished ? 'beanUnfinish' : 'finishBean')}</button>
    <button disabled={busy} onclick={() => flag({ archived: !bean.archived })}>{tr(L, bean.archived ? 'beanUnarchive' : 'beanArchive')}</button>
    {#if deleting}
      <span>{tr(L, 'deleteBean')}</span>
      <button disabled={busy} onclick={remove}>{tr(L, 'delete')}</button>
      <button disabled={busy} onclick={() => deleting = false}>{tr(L, 'cancel')}</button>
    {:else}<button disabled={busy} onclick={() => deleting = true}>{tr(L, 'delete')}</button>{/if}
  </div>
  {#if message}<p role="status">{message}</p>{/if}
</article>

<style>
  .bean-detail { padding: 8px 0 24px; font-variant-numeric: tabular-nums; }
  .back { margin-bottom: 8px; }
  header { display: flex; justify-content: space-between; gap: 16px; align-items: flex-start; padding-bottom: 16px; }
  .head-copy { display: grid; gap: 4px; min-width: 0; overflow-wrap: anywhere; }
  .badges { display: flex; gap: 8px; }
  .badges:empty { display: none; }
  section { border-top: 2px solid var(--line); padding-top: 8px; margin-top: 16px; }
  .flag { border-top: 2px solid var(--accent); padding: 8px 0; display: grid; gap: 8px; }
  .buttons { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 16px; align-items: center; }
  .button { display: inline-flex; align-items: center; min-height: var(--hit); padding: 0 16px; border: 1px solid var(--hair); border-radius: var(--radius); font-weight: 700; text-decoration: none; color: var(--fg); }
  .button.primary { background: var(--button); border-color: var(--button); color: var(--on-button); }
  .kv > :last-child { overflow-wrap: anywhere; }
  ul { list-style: none; margin: 0; padding: 0; }
  .line { display: grid; grid-template-columns: 6.5rem 1fr auto; gap: 8px; align-items: center; min-height: var(--hit); padding: 4px 0; border-bottom: 1px solid var(--hair); }
  .what { min-width: 0; overflow-wrap: anywhere; }
  .nowrap { white-space: nowrap; }
  .undone .what { text-decoration: line-through; color: var(--muted); }
  .small { padding: 0 12px; }
  .actions { border-top: 2px solid var(--line); padding-top: 16px; margin-top: 24px; }
  @media (max-width: 22em) { .line { grid-template-columns: 1fr auto; } .when { grid-column: 1 / -1; } }
</style>
