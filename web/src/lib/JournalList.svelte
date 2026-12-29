<script lang="ts">
  import { journal, removeJournalEntry } from '#lib/swiss.svelte.ts';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { methodById, recipes } from '#lib/data.ts';
  import { mine } from '#lib/settings.svelte.ts';
  import { community } from '#lib/community.svelte.ts';
  import JournalComparison from '#lib/JournalComparison.svelte';
  import { sortJournal } from '#lib/journal.ts';
  import JournalDetails from '#lib/JournalDetails.svelte';
  import { tr } from '#lib/i18n.ts';
  import { fmt, fmtMass } from '#lib/units.ts';
  import JournalForm from '#lib/JournalForm.svelte';
  import GroupCompare from '#lib/GroupCompare.svelte';
  import { grinders } from '#lib/data.ts';
  import { groupCompare, lastVsBest } from '#lib/stats.ts';
  const L = $derived(settings.lang), U = $derived(settings.units);
  let detail = $state<HTMLElement>();
  $effect(() => { if (entry && detail) detail.scrollIntoView({ block: 'start', behavior: 'instant' }); });
  let selected = $state<string | null>(null), deleting = $state(false), message = $state('');
  let comparing = $state(false), picked = $state<string[]>([]);
  const pair = $derived(sortJournal(journal.list.filter(e => picked.includes(e.id))).reverse());
  const entry = $derived(journal.list.find(e => e.id === selected));
  const dates = { pl: new Intl.DateTimeFormat('pl-PL', { dateStyle: 'short', timeStyle: 'short' }), en: new Intl.DateTimeFormat('en-GB', { dateStyle: 'short', timeStyle: 'short' }) };
  const date = (at: number) => dates[L].format(at);
  let shown = $state(50);
  let view = $state<'best' | 'water' | null>(null);
  const best = $derived(entry && view === 'best' ? lastVsBest(grinders, journal.list, entry.id) : null);
  const bestEntry = $derived(best?.best ? journal.list.find(e => e.id === best.best) ?? null : null);
  const waterGroups = $derived(entry && settings.water ? groupCompare(grinders, journal.list, 'recipeAcrossWater', entry.recipeId).shown : false);
  function close() { selected = null; deleting = false; message = ''; view = null; }
  async function remove() {
    if (!entry) return;
    if (await removeJournalEntry(entry.id) || storageStatus.temporary) close();
    else message = tr(L, 'journalFailed');
  }
</script>

{#if comparing && pair.length === 2}
  <button onclick={() => { comparing = false; picked = []; }}>{tr(L, 'back')}</button>
  <JournalComparison a={pair[0]} b={pair[1]} manual />
{:else if entry}
  {@const recipe = [...recipes, ...mine.list, ...community.list].find(r => r.id === entry.recipeId) ?? null}
  <div class="detail" bind:this={detail}>
    <h3 class="t-action">{entry.recipeName[L]}</h3>
    <JournalDetails {entry} available={!!recipe} {recipe} />
    <div class="buttons">
      <button aria-expanded={view === 'best'} onclick={() => (view = view === 'best' ? null : 'best')}>{tr(L, 'stCompareBest')}</button>
      {#if waterGroups}<button aria-expanded={view === 'water'} onclick={() => (view = view === 'water' ? null : 'water')}>{tr(L, 'stAcrossWater')}</button>{/if}
    </div>
    {#if view === 'best' && best}
      {#if best.reason === 'noBean'}<p class="empty">{tr(L, 'stPickBean')}</p>
      {:else if best.reason === 'noRated'}<p class="empty">{tr(L, 'stNoRated')}</p>
      {:else if best.reason === 'same'}<p>{tr(L, 'stSameBest')}</p>
      {:else if bestEntry}
        <div class="pair t-caption muted"><span>{tr(L, 'stBestBrew')}</span><span>{tr(L, 'stThisBrew')}</span></div>
        <JournalComparison a={bestEntry} b={entry} manual />
      {/if}
    {:else if view === 'water'}<GroupCompare mode="recipeAcrossWater" arg={entry.recipeId} title={`${tr(L, 'stAcrossWater')} · ${entry.recipeName[L]}`} />{/if}
    {#key entry.id}<JournalForm {entry} onclose={close} onsaved={close} />{/key}
    {#if deleting}
      <p>{tr(L, 'deleteJournalQ')}</p>
      <div class="buttons"><button onclick={() => deleting = false}>{tr(L, 'close')}</button><button onclick={remove}>{tr(L, 'delete')}</button></div>
    {:else}<button onclick={() => deleting = true}>{tr(L, 'delete')}</button>{/if}
    {#if message}<p role="status">{message}</p>{/if}
  </div>
{:else}
  {#if journal.list.length > 1}
    <button onclick={() => { comparing = !comparing; picked = []; }}>{tr(L, comparing ? 'cancel' : 'compare')}</button>
    {#if comparing}<p role="status">{tr(L, 'chooseTwo')} ({picked.length}/2)</p>{/if}
  {/if}
  {#each journal.list.slice(0, shown) as e (e.id)}
    <button class="entry" aria-label={[date(e.brewedAt), e.recipeName[L], e.rating != null ? `${e.rating}/5` : null, e.grind ? `${tr(L, 'grind')} ${e.grind}` : null].filter(Boolean).join(', ')} aria-pressed={comparing ? picked.includes(e.id) : undefined} onclick={() => { if (comparing) picked = picked.includes(e.id) ? picked.filter(id => id !== e.id) : [...picked, e.id]; else { selected = e.id; deleting = false; } }}>
      <span class="entry-copy">
        <span class="t-caption muted">{date(e.brewedAt)}</span>
        <span class="t-row">{e.recipeName[L]}</span>
        {#if e.bean}<span>{e.bean}</span>{/if}
        {#if e.note}<span class="note muted">{e.note.split(/\r?\n/)[0]}</span>{/if}
      </span>
      <span class="entry-values">
        {#if e.rating != null}<span class="t-row accent">{e.rating}/5</span>{/if}
        <span>{fmtMass(e.dose, U)} → {methodById(e.method)?.yieldBased ? tr(L, 'yield') + ' ' + fmtMass(e.water, U) : fmtMass(e.water, U)}</span>
        <span>1:{fmt(e.ratio, 1)}</span>
        {#if e.grind}<span class="t-caption muted">{tr(L, 'grind')} {e.grind}</span>{/if}
      </span>
    </button>
  {:else}<p class="empty">{tr(L, 'noJournal')}</p>{/each}
  {#if shown < journal.list.length}<button onclick={() => shown += 50}>{L === 'pl' ? 'Pokaż więcej' : 'Show more'}</button>{/if}
{/if}

<style>
  .entry { display: grid; grid-template-columns: 1fr auto; align-items: start; width: 100%; column-gap: 16px; padding: 16px 0; text-align: left; border: 0; border-bottom: 1px solid var(--hair); border-radius: 0; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
  .entry-copy, .entry-values { display: grid; gap: 8px; min-width: 0; }
  .entry-values { text-align: right; white-space: nowrap; max-width: 50vw; }
  .entry-values > span { overflow: hidden; text-overflow: ellipsis; }
  @media (max-width: 16em) { .entry-values { white-space: normal; } } /* large text: wrap the masses, never cut them */
  .note { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .detail { padding: 16px 0; font-variant-numeric: tabular-nums; }
  .buttons { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 8px; }
  .pair { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; margin-top: 16px; }
  .empty { color: var(--muted); margin: 8px 0; }
</style>
