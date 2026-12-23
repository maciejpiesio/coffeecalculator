<script lang="ts">
  import { untrack } from 'svelte';
  import type { JournalEntry } from '#lib/journal.ts';
  import { saveJournalEntry } from '#lib/swiss.svelte.ts';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  let { entry, onclose, onsaved = () => {}, finish = false }: { entry: JournalEntry; onclose: () => void; onsaved?: () => void; finish?: boolean } = $props();
  const L = $derived(settings.lang);
  let bean = $state(untrack(() => entry.bean ?? ''));
  let note = $state(untrack(() => entry.note ?? ''));
  let rating = $state<number | null>(untrack(() => entry.rating ?? null));
  let busy = $state(false), message = $state('');
  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (busy) return;
    busy = true;
    const ok = await saveJournalEntry($state.snapshot(entry), { bean, rating, note });
    busy = false;
    if (ok) onsaved();
    else message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
</script>

<form onsubmit={save}>
  <fieldset disabled={busy}>
    <legend class="t-label">{tr(L, 'rating')}</legend>
    <div class="ratings">
      {#each [1, 2, 3, 4, 5] as n}
        <button type="button" aria-pressed={rating === n} aria-label={`${tr(L, 'rating')} ${n}/5`} class:chosen={rating === n} onclick={() => rating = rating === n ? null : n}>{n}</button>
      {/each}
    </div>
    <label>{tr(L, 'bean')}<input bind:value={bean} /></label>
    <label>{tr(L, 'journalNote')}<textarea rows="3" bind:value={note}></textarea></label>
    <div class="buttons">
      <button type="button" onclick={onclose}>{tr(L, finish ? 'skip' : 'close')}</button>
      <button type="submit" class="primary">{tr(L, finish ? 'saveAndFinish' : 'saveJournal')}</button>
    </div>
  </fieldset>
  {#if message}<p role="status">{message}</p>{/if}
</form>

<style>
  form { width: 100%; padding: 16px 0; font-variant-numeric: tabular-nums; }
  fieldset { border: 0; padding: 0; min-width: 0; }
  .ratings { display: flex; gap: 8px; margin: 8px 0 16px; flex-wrap: wrap; }
  .ratings button { width: 48px; height: 48px; min-height: 48px; padding: 0; border-radius: 0; border: 1px solid var(--hair); }
  .ratings .chosen { background: var(--button); color: var(--on-button); border-color: var(--button); }
  label { display: grid; gap: 8px; margin: 16px 0; font-weight: 600; }
  input, textarea { width: 100%; color: var(--fg); background: var(--bg); border: 1px solid var(--hair); border-radius: 0; padding: 12px; font: inherit; }
  .buttons { display: flex; justify-content: flex-end; gap: 8px; flex-wrap: wrap; }
</style>
