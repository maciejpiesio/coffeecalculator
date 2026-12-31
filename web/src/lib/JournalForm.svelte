<script lang="ts">
  import { untrack } from 'svelte';
  import SettingControl from '#lib/SettingControl.svelte';
  import { grinders } from '#lib/data.ts';
  import { grindSpan, settingRange, unitAfter } from '#lib/grinder-copy.ts';
  import { calibrationOf } from '#lib/grinder.ts';
  import { grindLabel } from '#lib/brew.ts';
  import { TASTE_DETAILS, type Taste, type TasteDetail, grindSuggestions } from '#lib/journal.ts';
  import type { JournalEntry } from '#lib/journal.ts';
  import { beans, journal, myGrinders, saveJournalEntry } from '#lib/swiss.svelte.ts';
  import { remainingAfter } from '#lib/beans.ts';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { gramsText, tr, trf } from '#lib/i18n.ts';
  let { entry, onclose, onsaved = () => {}, finish = false, formId, externalActions = false, busy = $bindable(false) }: { entry: JournalEntry; onclose: () => void; onsaved?: () => void; finish?: boolean; formId?: string; externalActions?: boolean; busy?: boolean } = $props();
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
  let grind = $state(untrack(() => {
    if (entry.grind != null) return entry.grind;
    if (!finish || !entry.grindUm || !grinder) return '';
    const instance = myGrinders.list.find(g => g.id === entry.grinderInstanceId);
    const range = settingRange(grinder, instance && entry.calibrationRev != null ? calibrationOf(instance, entry.calibrationRev) : null, entry.grindUm);
    return range ? `${range.labels[0]}–${range.labels[1]} ${unitAfter(grinder, range.labels[1], L)}` : '';
  }));
  const suggestions = $derived(entry.grindUm && grinder ? grindSuggestions(entry.grindUm, grinder).map(n => grindSpan(grinder, grindLabel(n, grinder), grindLabel(n, grinder), L)) : []);
  let note = $state(untrack(() => entry.note ?? ''));
  let rating = $state<number | null>(untrack(() => entry.rating ?? null));
  let taste = $state<Taste[]>(untrack(() => [...(entry.taste ?? [])]));
  let detail = $state<TasteDetail[]>(untrack(() => [...(entry.tasteDetail ?? [])]));
  // ENGINE-003: defects first, then positives; a 1.17.0 tag is stored in tasteDetail so older readers keep the entry.
  const DEFECT_TAGS = ['sour', 'flat', 'bitter', 'astringent', 'weak', 'strong', 'hollow', 'heavy'] as const;
  const POSITIVE_TAGS = ['balanced', 'sweet', 'clean', 'acidity'] as const;
  type Tag = Taste | TasteDetail;
  const isDetail = (t: Tag): t is TasteDetail => (TASTE_DETAILS as readonly string[]).includes(t);
  const picked = (t: Tag) => (isDetail(t) ? detail.includes(t) : taste.includes(t));
  function toggle(t: Tag) {
    const on = !picked(t);
    if (isDetail(t)) detail = on ? [...detail, t] : detail.filter(x => x !== t); else taste = on ? [...taste, t] : taste.filter(x => x !== t);
    // Too acidic and pleasant acidity exclude each other.
    if (on && t === 'sour') detail = detail.filter(x => x !== 'acidity');
    if (on && t === 'acidity') taste = taste.filter(x => x !== 'sour');
  }
  let message = $state('');
  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (busy) return;
    busy = true;
    const ok = await saveJournalEntry($state.snapshot(entry), { bean, beanId, taste: $state.snapshot(taste), tasteDetail: detail.length ? $state.snapshot(detail) : null, grind: grind || null, rating, note });
    busy = false;
    if (ok) onsaved();
    else message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
</script>

<form id={formId} onsubmit={save}>
  <fieldset disabled={busy}>
    <legend class="t-label">{tr(L, 'rating')}</legend>
    <div class="ratings">
      {#each [1, 2, 3, 4, 5] as n}
        <button type="button" aria-pressed={rating === n} aria-label={`${tr(L, 'rating')} ${n}/5`} class:chosen={rating === n} onclick={() => rating = rating === n ? null : n}>{n}</button>
      {/each}
    </div>
    {#each [['tasteDefects', DEFECT_TAGS], ['tastePositives', POSITIVE_TAGS]] as const as [label, tags]}
      <p class="t-caption muted taste-head">{tr(L, label)}</p>
      <div class="taste-chips" role="group" aria-label={`${tr(L, 'taste')}: ${tr(L, label)}`}>
        {#each tags as tag}<button type="button" aria-pressed={picked(tag)} onclick={() => toggle(tag)}>{tr(L, tag)}</button>{/each}
      </div>
    {/each}
    <label>{tr(L, 'bean')}<input bind:value={bean} oninput={() => beanId = null} /></label>
    {#if availableBeans.length}
      <div class="suggestions bean-choices">
        {#each availableBeans as b (b.id)}<button type="button" aria-pressed={beanId === b.id} onclick={() => { beanId = b.id; bean = b.name; }}>{b.name}</button>{/each}
      </div>
    {/if}
    {#if after}<p class="t-caption" class:accent={after.negative} role="status">{after.negative ? trf(L, 'beanShortfall', { g: gramsText(L, -after.remaining!) }) : trf(L, 'beanLeftAfter', { g: gramsText(L, after.remaining!) })}</p>{/if}
    <div class="grind-field"><SettingControl grinder={grinder ?? null} bind:value={grind} id="journal-grind" labelText={tr(L, 'grind')} /></div>
    {#if suggestions.length}
      <div class="suggestions">
        {#each suggestions as text}<button type="button" onclick={() => grind = text}>{text}</button>{/each}
      </div>
    {/if}
    <label>{tr(L, 'journalNote')}<textarea rows="3" bind:value={note}></textarea></label>
    {#if !externalActions}<div class="buttons">
      <button type="button" onclick={onclose}>{tr(L, finish ? 'skip' : 'close')}</button>
      <button type="submit" class="primary">{tr(L, finish ? 'saveAndFinish' : 'saveJournal')}</button>
    </div>{/if}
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
  .taste-head { margin: 16px 0 8px; }
  .taste-chips, .suggestions { display: flex; flex-wrap: wrap; gap: 8px; }
  .taste-chips button, .suggestions button { min-height: 48px; padding: 8px 12px; color: var(--fg); border: 1px solid var(--fg); border-radius: 0; }
  .taste-chips button[aria-pressed="true"] { background: var(--button); color: var(--on-button); }
  .bean-choices button[aria-pressed='true'] { background: var(--button); color: var(--on-button); border-color: var(--button); }
  .grind-field { margin-top: 16px; }
  .buttons { display: flex; justify-content: flex-end; gap: 8px; flex-wrap: wrap; }
</style>
