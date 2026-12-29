<script lang="ts">
  import { beans } from '#lib/swiss.svelte.ts';
  import { beanLedgers, type Bean } from '#lib/beans.ts';
  import { journal } from '#lib/swiss.svelte.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { gramsText, tr } from '#lib/i18n.ts';
  import BeanForm from '#lib/BeanForm.svelte';
  import BeanDetail from '#lib/BeanDetail.svelte';
  import BeanImage from '#lib/BeanImage.svelte';
  // Beans in the Journal tab: active coffees first, archived ones under their own heading; a row opens the bean's detail.
  let { onopen = () => {} }: { onopen?: (open: boolean) => void } = $props();
  const L = $derived(settings.lang);
  let draft = $state<Bean | null>(null);
  let selected = $state<string | null>(null);
  let showArchived = $state(false);
  const ledgers = $derived(beanLedgers(journal.list, beans.list));
  const active = $derived(beans.list.filter(b => !b.archived));
  const archived = $derived(beans.list.filter(b => b.archived));
  const open = $derived(beans.list.find(b => b.id === selected) ?? null);
  $effect(() => onopen(!!open || !!draft));
  function add() { draft = { id: 'bean-' + crypto.randomUUID(), name: '' }; selected = null; }
</script>

{#snippet row(b: Bean)}
  {@const ledger = ledgers.get(b.id)!}
  <li>
    <button class="bean-row" onclick={() => { selected = b.id; draft = null; }} aria-label={[b.name, b.roaster, ledger.tracked ? `${tr(L, 'beanRemaining')} ${gramsText(L, ledger.remaining!)}` : null, ledger.negative ? tr(L, 'beanCheckStock') : null, b.finished ? tr(L, 'beanFinished') : null].filter(Boolean).join(', ')}>
      {#if b.image}<BeanImage id={b.image.id} alt="" size={48} />{/if}
      <span class="copy">
        <span class="t-row">{b.name}</span>
        {#if b.roaster || b.origin}<span class="t-caption muted">{[b.roaster, b.origin].filter(Boolean).join(' · ')}</span>{/if}
      </span>
      <span class="values">
        {#if ledger.tracked}<span class="t-row" class:accent={ledger.negative}>{gramsText(L, ledger.remaining!)}</span>{/if}
        {#if ledger.negative}<span class="t-caption accent">{tr(L, 'beanCheckStock')}</span>
        {:else if b.finished}<span class="t-caption muted">{tr(L, 'beanFinished')}</span>{/if}
      </span>
    </button>
  </li>
{/snippet}

<section aria-labelledby="beans-title">
  {#if draft}
    {#key draft.id}<BeanForm bean={draft} onclose={() => draft = null} onsaved={id => { draft = null; selected = id; }} />{/key}
  {:else if open}
    {#key open.id}<BeanDetail bean={open} onedit={() => draft = $state.snapshot(open) as Bean} onclose={() => selected = null} />{/key}
  {:else}
    <div class="head">
      <h2 id="beans-title">{tr(L, 'beans')}</h2>
      <button onclick={add}>{tr(L, 'addBean')}</button>
    </div>
    {#if !beans.list.length}<p class="muted">{tr(L, 'noBeans')}</p>{/if}
    <ul>{#each active as b (b.id)}{@render row(b)}{/each}</ul>
    {#if archived.length}
      <button class="archived" aria-expanded={showArchived} onclick={() => showArchived = !showArchived}>{tr(L, 'beanArchived')} ({archived.length})</button>
      {#if showArchived}<ul>{#each archived as b (b.id)}{@render row(b)}{/each}</ul>{/if}
    {/if}
  {/if}
</section>

<style>
  section { margin: 24px 0; }
  .head { display: flex; justify-content: space-between; align-items: center; gap: 16px; border-top: 2px solid var(--line); padding-top: 8px; }
  ul { list-style: none; margin: 0; padding: 0; }
  .bean-row { display: flex; align-items: center; gap: 12px; width: 100%; min-height: var(--row); padding: 8px 0; text-align: left; border: 0; border-bottom: 1px solid var(--hair); border-radius: 0; font-variant-numeric: tabular-nums; }
  .copy { flex: 1; display: grid; gap: 2px; min-width: 0; overflow-wrap: anywhere; }
  .values { display: grid; gap: 2px; text-align: right; white-space: nowrap; }
  .archived { margin-top: 16px; }
</style>
