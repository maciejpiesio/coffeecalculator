<script lang="ts">
  import { untrack } from 'svelte';
  import SettingControl from '#lib/SettingControl.svelte';
  import { grinders } from '#lib/data.ts';
  import { grindLabel } from '#lib/brew.ts';
  import { TASTES, type Taste, grindSuggestions } from '#lib/journal.ts';
  import type { JournalEntry } from '#lib/journal.ts';
  import { beans, journal, saveJournalEntry } from '#lib/swiss.svelte.ts';
  import { remainingAfter } from '#lib/beans.ts';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { gramsText, tr, trf } from '#lib/i18n.ts';
  let { entry, onclose, onsaved = () => {}, finish = false }: { entry: JournalEntry; onclose: () => void; onsaved?: () => void; finish?: boolean } = $props();
  const grinder = $derived(grinders.find(g => g.id === entry.grinderId));
  const L = $derived(settings.lang);
  let bean = $state(untrack(() => entry.bean ?? ''));
  let beanId = $state<string | null>(untrack(() => entry.beanId ?? null));
  const availableBeans = $derived(beans.list.filter(b => !b.finished && !b.archived));
  // BEAN-002: what the stock will be once this brew is saved; saving is never blocked.
  const after = $derived.by(() => {
    const b = beanId ? beans.list.find(x => x.id === beanId) : null;
    if (!b?.stock) return null;
    const ledger = remainingAfter(b, journal.list, { ...entry, beanId: b.id });
    return ledger.counted.includes(entry.id) ? ledger : null;
  });
  let grind = $state(untrack(() => entry.grind ?? ''));
  const suggestions = $derived(entry.grindUm && grinder ? grindSuggestions(entry.grindUm, grinder).map(n => `${grindLabel(n, grinder)} ${grinder.unit[L]}`) : []);
  let note = $state(untrack(() => entry.note ?? ''));
  let rating = $state<number | null>(untrack(() => entry.rating ?? null));
  let taste = $state<Taste[]>(untrack(() => [...(entry.taste ?? [])]));
  let busy = $state(false), message = $state('');
  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (busy) return;
    busy = true;
    const ok = await saveJournalEntry($state.snapshot(entry), { bean, beanId, taste: $state.snapshot(taste), grind: grind || null, rating, note });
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
    <div class="taste-chips" role="group" aria-label={tr(L, 'taste')}>
      {#each TASTES as tag}<button type="button" aria-pressed={taste.includes(tag)} onclick={() => taste = taste.includes(tag) ? taste.filter(t => t !== tag) : [...taste, tag]}>{tr(L, tag)}</button>{/each}
    </div>
    <label>{tr(L, 'bean')}<input bind:value={bean} oninput={() => beanId = null} /></label>
    {#if availableBeans.length}
      <div class="suggestions bean-choices">
        {#each availableBeans as b (b.id)}<button type="button" aria-pressed={beanId === b.id} onclick={() => { beanId = b.id; bean = b.name; }}>{b.name}</button>{/each}
      </div>
    {/if}
    {#if after}<p class="t-caption" class:accent={after.negative} role="status">{after.negative ? trf(L, 'beanShortfall', { g: gramsText(L, -after.remaining!) }) : trf(L, 'beanLeftAfter', { g: gramsText(L, after.remaining!) })}</p>{/if}
    <SettingControl grinder={grinder ?? null} bind:value={grind} id="journal-grind" labelText={tr(L, 'grind')} />
    {#if suggestions.length}
      <div class="suggestions">
        {#each suggestions as text}<button type="button" onclick={() => grind = text}>{text}</button>{/each}
      </div>
    {/if}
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
  .taste-chips, .suggestions { display: flex; flex-wrap: wrap; gap: 8px; }
  .taste-chips button, .suggestions button { min-height: 48px; padding: 8px 12px; color: var(--fg); border: 1px solid var(--fg); border-radius: 0; }
  .taste-chips button[aria-pressed="true"] { background: var(--button); color: var(--on-button); }
  .bean-choices button[aria-pressed='true'] { background: var(--button); color: var(--on-button); border-color: var(--button); }
  .buttons { display: flex; justify-content: flex-end; gap: 8px; flex-wrap: wrap; }
</style>
