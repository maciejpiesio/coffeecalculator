<script lang="ts">
  import { journal, removeJournalEntry } from '#lib/swiss.svelte.ts';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { methodById, grinders } from '#lib/data.ts';
  import { pickGrinder } from '#lib/gear.ts';
  import { grindSetting, grindLabel } from '#lib/brew.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt, fmtMass, fmtTemp, fmtTime } from '#lib/units.ts';
  import JournalForm from '#lib/JournalForm.svelte';
  const L = $derived(settings.lang), U = $derived(settings.units);
  let selected = $state<string | null>(null), deleting = $state(false), message = $state('');
  const grinder = $derived(grinders.find(g => g.id === pickGrinder(settings.grinders, settings.grinderDefault, settings.grinder))!);
  const entry = $derived(journal.list.find(e => e.id === selected));
  const date = (at: number) => new Date(at).toLocaleString(L === 'pl' ? 'pl-PL' : 'en-GB', { dateStyle: 'short', timeStyle: 'short' });
  function close() { selected = null; deleting = false; message = ''; }
  async function remove() {
    if (!entry) return;
    if (await removeJournalEntry(entry.id) || storageStatus.temporary) close();
    else message = tr(L, 'journalFailed');
  }
</script>

{#if entry}
  <div class="detail">
    <h3 class="t-action">{entry.recipeName[L]}</h3>
    <dl>
      <dt>{tr(L, 'brewedAt')}</dt><dd>{date(entry.brewedAt)}</dd>
      <dt>{tr(L, 'journalOrigin')}</dt><dd>{tr(L, entry.origin === 'session' ? 'journalSession' : 'journalManual')}</dd>
      <dt>{tr(L, 'method')}</dt><dd>{methodById(entry.method)?.name[L] ?? entry.method}</dd>
      <dt>{tr(L, 'coffee')}</dt><dd>{fmtMass(entry.dose, U)}</dd>
      <dt>{tr(L, 'waterIn')}</dt><dd>{fmtMass(entry.water, U)}</dd>
      <dt>{tr(L, 'beverage')}</dt><dd>{entry.cup == null ? '—' : fmtMass(entry.cup, U)}</dd>
      <dt>{tr(L, 'ratio')}</dt><dd>1:{fmt(entry.ratio, 3)}</dd>
      <dt>{tr(L, 'grind')}</dt><dd>{#if entry.grind}<span>{entry.grind} · </span>{/if}{entry.grindUm ? `${entry.grindUm[0]}–${entry.grindUm[1]} µm` : '—'}{#if entry.grindUm}<small class="muted"> · {grinder.name}: {grindLabel(grindSetting(entry.grindUm[0], grinder), grinder)}–{grindLabel(grindSetting(entry.grindUm[1], grinder), grinder)} {grinder.unit[L]}</small>{/if}</dd>
      <dt>{tr(L, 'temp')}</dt><dd>{entry.tempC == null ? '—' : fmtTemp(entry.tempC, U)}</dd>
      <dt>{tr(L, 'time')}</dt><dd>{entry.timeSec == null ? '—' : fmtTime(entry.timeSec)}</dd>
    </dl>
    {#key entry.id}<JournalForm {entry} onclose={close} onsaved={close} />{/key}
    {#if deleting}
      <p>{tr(L, 'deleteJournalQ')}</p>
      <div class="buttons"><button onclick={() => deleting = false}>{tr(L, 'close')}</button><button onclick={remove}>{tr(L, 'delete')}</button></div>
    {:else}<button onclick={() => deleting = true}>{tr(L, 'delete')}</button>{/if}
    {#if message}<p role="status">{message}</p>{/if}
  </div>
{:else}
  {#each journal.list as e (e.id)}
    <button class="entry" aria-label={[date(e.brewedAt), e.recipeName[L], e.rating != null ? `${e.rating}/5` : null, e.grind ? `${tr(L, 'grind')} ${e.grind}` : null].filter(Boolean).join(', ')} onclick={() => { selected = e.id; deleting = false; }}>
      <span class="entry-copy">
        <span class="t-caption muted">{date(e.brewedAt)}</span>
        <span class="t-row">{e.recipeName[L]}</span>
        {#if e.bean}<span>{e.bean}</span>{/if}
        {#if e.note}<span class="note muted">{e.note.split(/\r?\n/)[0]}</span>{/if}
      </span>
      <span class="entry-values">
        {#if e.rating != null}<span class="t-row accent">{e.rating}/5</span>{/if}
        <span>{fmtMass(e.dose, U)} → {fmtMass(e.water, U)}</span>
        <span>1:{fmt(e.ratio, 3)}</span>
        {#if e.grind}<span class="t-caption muted">{tr(L, 'grind')} {e.grind}</span>{/if}
      </span>
    </button>
  {:else}<p class="empty">{tr(L, 'noJournal')}</p>{/each}
{/if}

<style>
  .entry { display: grid; grid-template-columns: 1fr auto; align-items: start; width: 100%; column-gap: 16px; padding: 16px 0; text-align: left; border: 0; border-bottom: 1px solid var(--hair); border-radius: 0; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
  .entry-copy, .entry-values { display: grid; gap: 8px; min-width: 0; }
  .entry-values { text-align: right; white-space: nowrap; max-width: 50vw; }
  .entry-values > span { overflow: hidden; text-overflow: ellipsis; }
  .note { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .detail { padding: 16px 0; font-variant-numeric: tabular-nums; }
  dl { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin: 16px 0; }
  dt { color: var(--muted); } dd { margin: 0; text-align: right; overflow-wrap: anywhere; }
  .buttons { display: flex; gap: 8px; margin-top: 8px; }
  .empty { color: var(--muted); margin: 8px 0; }
</style>
