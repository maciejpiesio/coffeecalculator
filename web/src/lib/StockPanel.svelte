<script lang="ts" module>
  export type StockMode = 'bag' | 'set' | 'waste' | 'track';
</script>

<script lang="ts">
  import { untrack } from 'svelte';
  import { beanLedger, eventId, normalizeBean, setRemaining, type BagEvent, type Bean, type StockEvent } from '#lib/beans.ts';
  import { addBeanEventEntry, journal } from '#lib/swiss.svelte.ts';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { gramsText, tr } from '#lib/i18n.ts';
  // BEAN-002 stock actions; each one is an ordinary ledger event, never applied without Save.
  let { bean, mode, prefill = null, onclose }: { bean: Bean; mode: StockMode; prefill?: number | null; onclose: () => void } = $props();
  const L = $derived(settings.lang);
  const CURRENCIES = ['PLN', 'EUR', 'USD', 'GBP', 'CHF', 'CZK', 'SEK', 'NOK', 'DKK', 'JPY'];
  const left = $derived(beanLedger(bean, journal.list).remaining);
  let grams = $state(untrack(() => (prefill != null ? String(prefill) : '')));
  let note = $state(''), roastedOn = $state(''), purchasedOn = $state(''), openedOn = $state(''), price = $state('');
  let currency = $state(untrack(() => bean.currency ?? (settings.lang === 'pl' ? 'PLN' : 'EUR')));
  let busy = $state(false), message = $state('');
  const parse = (v: string) => { const n = Number(v.trim().replace(',', '.')); return v.trim() && Number.isFinite(n) ? n : null; };
  const g = $derived(parse(grams)), p = $derived(parse(price));
  const ok = $derived(g != null && (mode === 'set' ? g >= 0 : g > 0) && (!price.trim() || (p != null && p >= 0)));
  const titles = { bag: 'beanNewBag', set: 'beanSetRemaining', waste: 'beanWaste', track: 'beanTrack' } as const;
  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (!ok || busy) return;
    const at = Date.now();
    let events: StockEvent[] = [], patch: Partial<Bean> = {};
    if (mode === 'track') patch = { stock: { since: at, grams: g!, events: [] } };
    else if (mode === 'waste') events = [normalizeBean({ id: eventId(), at, kind: 'waste', grams: g!, note: note.trim() || null }) as StockEvent];
    else if (mode === 'bag') events = [normalizeBean({ id: eventId(), at, kind: 'bag', grams: g!, roastedOn: roastedOn || null, purchasedOn: purchasedOn || null, openedOn: openedOn || null, price: p, currency: p == null ? null : currency }) as BagEvent];
    else { const e = setRemaining(bean, journal.list, g!, at); if (!e) { onclose(); return; } events = [e]; }
    busy = true;
    const done = await addBeanEventEntry(bean.id, events, patch);
    busy = false;
    if (done) onclose();
    else message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
</script>

<form class="stock" onsubmit={save} aria-labelledby="stock-title">
  <fieldset disabled={busy}>
    <h3 id="stock-title" class="t-row">{tr(L, titles[mode])}</h3>
    {#if mode === 'track'}<p class="t-caption muted">{tr(L, 'beanTrackHint')}</p>{/if}
    {#if mode === 'set' && left != null}<p class="t-caption muted">{tr(L, 'beanRemaining')}: {gramsText(L, left)}</p>{/if}
    <label>{mode === 'waste' ? tr(L, 'beanWaste') + ' (g)' : mode === 'set' ? tr(L, 'beanSetRemaining') + ' (g)' : tr(L, 'beanGrams')}<input inputmode="decimal" bind:value={grams} aria-invalid={!!grams.trim() && !ok} /></label>
    {#if mode === 'waste'}<label>{tr(L, 'beanEventNote')}<input bind:value={note} placeholder={tr(L, 'beanWasteHint')} /></label>{/if}
    {#if mode === 'bag'}
      <div class="pair">
        <label>{tr(L, 'roastedOn')}<input type="date" bind:value={roastedOn} /></label>
        <label>{tr(L, 'openedOn')}<input type="date" bind:value={openedOn} /></label>
      </div>
      <label>{tr(L, 'purchasedOn')}<input type="date" bind:value={purchasedOn} /></label>
      <div class="pair">
        <label>{tr(L, 'beanPrice')}<input inputmode="decimal" bind:value={price} /></label>
        <label>{tr(L, 'beanCurrency')}<select bind:value={currency}>{#each CURRENCIES as c}<option value={c}>{c}</option>{/each}</select></label>
      </div>
    {/if}
    <div class="buttons">
      <button type="button" onclick={onclose}>{tr(L, 'cancel')}</button>
      <button type="submit" class="primary" disabled={!ok}>{tr(L, 'beanRecord')}</button>
    </div>
  </fieldset>
  {#if message}<p role="status">{message}</p>{/if}
</form>

<style>
  .stock { border-top: 2px solid var(--line); padding: 16px 0; }
  fieldset { display: grid; gap: 16px; }
  input { min-width: 0; }
  label { display: grid; gap: 8px; font-weight: 600; min-width: 0; }
  .pair { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
  [aria-invalid='true'] { border-color: var(--accent); }
  .buttons { display: flex; justify-content: flex-end; gap: 8px; flex-wrap: wrap; }
  @media (max-width: 22em) { .pair { grid-template-columns: 1fr; } }
</style>
