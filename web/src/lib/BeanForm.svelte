<script lang="ts">
  import { untrack } from 'svelte';
  import { activeEvents, currentBag, eventId, normalizeBean, validBean, type BagEvent, type Bean, type BeanImage as Img, type StockEvent } from '#lib/beans.ts';
  import { addBeanEventEntry, saveBeanEntry } from '#lib/swiss.svelte.ts';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { downscale } from '#lib/image.ts';
  import { tr } from '#lib/i18n.ts';
  import BeanImage from '#lib/BeanImage.svelte';
  // BEAN-001 form: only Name at first; the profile under "More details"; inventory and price in their own optional block.
  let { bean, onclose, onsaved = () => {} }: { bean: Bean; onclose: () => void; onsaved?: (id: string) => void } = $props();
  const L = $derived(settings.lang);
  const CURRENCIES = ['PLN', 'EUR', 'USD', 'GBP', 'CHF', 'CZK', 'SEK', 'NOK', 'DKK', 'JPY'];
  const start = untrack(() => $state.snapshot(bean)) as Bean;
  const bagEvent = activeEvents(start).filter((e): e is BagEvent => e.kind === 'bag').at(-1) ?? null;
  const bag = currentBag(start);
  const lang = untrack(() => settings.lang);
  const text = (v: unknown) => (v == null ? '' : String(v));
  let f = $state({
    name: start.name, roaster: text(start.roaster), roast: start.roast ?? '', origin: text(start.origin), region: text(start.region),
    producer: text(start.producer), variety: text(start.variety), process: text(start.process), flavor: (start.flavorNotes ?? []).join(', '),
    notes: text(start.notes), roastedOn: text(bag.roastedOn), purchasedOn: text(bag.purchasedOn), openedOn: text(bag.openedOn),
    grams: text(bag.grams), price: bag.price == null ? '' : String(bag.price).replace('.', lang === 'pl' ? ',' : '.'), currency: bag.currency ?? (lang === 'pl' ? 'PLN' : 'EUR')
  });
  let image = $state<Img | null>(start.image ?? null), picked = $state<Blob | null>(null), removed = $state(false);
  let busy = $state(false), message = $state('');
  const parse = (v: string) => { const n = Number(v.trim().replace(',', '.')); return v.trim() && Number.isFinite(n) ? n : null; };
  const clean = (v: string) => v.trim() || null;
  const grams = $derived(parse(f.grams)), price = $derived(parse(f.price));
  const gramsBad = $derived(!!f.grams.trim() && !(grams != null && grams > 0)), priceBad = $derived(!!f.price.trim() && !(price != null && price >= 0));
  const moreOpen = !!(start.roaster || start.roast || start.origin || start.region || start.producer || start.variety || start.process || start.flavorNotes || start.notes || bag.roastedOn || bag.purchasedOn || bag.openedOn || start.image);

  async function pick(event: Event) {
    const input = event.target as HTMLInputElement, file = input.files?.[0];
    input.value = '';
    if (!file) return;
    busy = true; message = '';
    const result = await downscale(file).catch(() => null);
    busy = false;
    if (!result) { message = tr(L, 'beanImageFailed'); return; }
    picked = result.blob; image = result.image; removed = false;
  }
  function dropImage() { image = null; picked = null; removed = !!start.image; }

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (busy || gramsBad || priceBad || !f.name.trim()) return;
    const bagFields = { roastedOn: clean(f.roastedOn), purchasedOn: clean(f.purchasedOn), openedOn: clean(f.openedOn), price, currency: price == null ? null : f.currency };
    const next: Bean = {
      ...start, name: f.name.trim(), roaster: clean(f.roaster), roast: (f.roast || null) as Bean['roast'], origin: clean(f.origin), region: clean(f.region),
      producer: clean(f.producer), variety: clean(f.variety), process: clean(f.process), notes: clean(f.notes),
      flavorNotes: f.flavor.split(',').map(t => t.trim()).filter(Boolean), image
    };
    if (!next.flavorNotes!.length) next.flavorNotes = null;
    const events: StockEvent[] = [];
    if (!bagEvent) Object.assign(next, bagFields);
    if (!start.stock && grams != null) next.stock = { since: Date.now(), grams, events: [] };
    else if (start.stock && !bagEvent && grams != null) next.stock = { ...start.stock, grams };
    else if (bagEvent && grams != null) {
      // A bag event is never edited in place: a correction is an undo plus a new bag event.
      const was = { grams: bagEvent.grams, roastedOn: bagEvent.roastedOn ?? null, purchasedOn: bagEvent.purchasedOn ?? null, openedOn: bagEvent.openedOn ?? null, price: bagEvent.price ?? null, currency: bagEvent.price == null ? null : bagEvent.currency ?? null };
      const now = { grams, ...bagFields };
      if (JSON.stringify(was) !== JSON.stringify(now)) {
        const at = Date.now();
        events.push({ id: eventId(), at, kind: 'undo', target: bagEvent.id }, normalizeBean({ id: eventId(), at, kind: 'bag', ...now }) as BagEvent);
      }
    }
    const bean = normalizeBean(next) as Bean;
    if (!validBean(bean)) { message = tr(L, 'journalFailed'); return; }
    busy = true;
    let ok = await saveBeanEntry(bean, picked ?? (removed ? 'remove' : undefined));
    if (ok && events.length) ok = await addBeanEventEntry(bean.id, events);
    busy = false;
    if (ok) onsaved(bean.id);
    else message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
</script>

<form onsubmit={save} class="bean-form">
  <fieldset disabled={busy}>
    <legend class="t-action">{tr(L, start.name ? 'beanEdit' : 'addBean')}</legend>
    <label>{tr(L, 'beanName')}<input required bind:value={f.name} autocomplete="off" /></label>
    <details open={moreOpen}>
      <summary>{tr(L, 'beanMore')}</summary>
      <label>{tr(L, 'roaster')}<input bind:value={f.roaster} /></label>
      <label>{tr(L, 'roast')}<select bind:value={f.roast}>
        <option value="">{tr(L, 'noBean')}</option>
        <option value="light">{tr(L, 'roastLight')}</option>
        <option value="medium">{tr(L, 'roastMedium')}</option>
        <option value="dark">{tr(L, 'roastDark')}</option>
      </select></label>
      <div class="pair">
        <label>{tr(L, 'beanCountry')}<input bind:value={f.origin} /></label>
        <label>{tr(L, 'beanRegion')}<input bind:value={f.region} /></label>
      </div>
      <label>{tr(L, 'beanProducer')}<input bind:value={f.producer} /></label>
      <div class="pair">
        <label>{tr(L, 'beanVariety')}<input bind:value={f.variety} /></label>
        <label>{tr(L, 'process')}<input bind:value={f.process} /></label>
      </div>
      <label>{tr(L, 'beanFlavor')}<input bind:value={f.flavor} /></label>
      <label>{tr(L, 'beanNotes')}<textarea rows="3" bind:value={f.notes}></textarea></label>
      <div class="pair three">
        <label>{tr(L, 'roastedOn')}<input type="date" bind:value={f.roastedOn} /></label>
        <label>{tr(L, 'purchasedOn')}<input type="date" bind:value={f.purchasedOn} /></label>
        <label>{tr(L, 'openedOn')}<input type="date" bind:value={f.openedOn} /></label>
      </div>
      <div class="image">
        <span class="t-label">{tr(L, 'beanImage')}</span>
        <div class="image-row">
          {#if image}<BeanImage id={picked ? null : image.id} blob={picked} alt={tr(L, 'beanImage')} />{/if}
          <label class="file">{tr(L, 'beanImagePick')}<input type="file" accept="image/*" onchange={pick} /></label>
          {#if image}<button type="button" onclick={dropImage}>{tr(L, 'beanImageRemove')}</button>{/if}
        </div>
      </div>
    </details>
    <details open={!!start.stock || bag.price != null}>
      <summary>{tr(L, 'beanTrack')}</summary>
      {#if !start.stock}<p class="t-caption muted">{tr(L, 'beanTrackHint')}</p>{/if}
      <label>{tr(L, start.stock ? 'beanCurrentBag' : 'beanGrams')}{start.stock ? ' (g)' : ''}<input inputmode="decimal" bind:value={f.grams} aria-invalid={gramsBad} /></label>
      <div class="pair">
        <label>{tr(L, 'beanPrice')}<input inputmode="decimal" bind:value={f.price} aria-invalid={priceBad} /></label>
        <label>{tr(L, 'beanCurrency')}<select bind:value={f.currency}>{#each CURRENCIES as c}<option value={c}>{c}</option>{/each}</select></label>
      </div>
    </details>
    <div class="buttons">
      <button type="button" onclick={onclose}>{tr(L, 'cancel')}</button>
      <button type="submit" class="primary" disabled={!f.name.trim() || gramsBad || priceBad}>{tr(L, 'beanSave')}</button>
    </div>
  </fieldset>
  {#if message}<p role="status">{message}</p>{/if}
</form>

<style>
  .bean-form { padding: 16px 0; }
  fieldset { display: grid; gap: 16px; }
  legend { margin-bottom: 8px; padding: 0; }
  input { min-width: 0; }
  label { display: grid; gap: 8px; font-weight: 600; min-width: 0; }
  input, select, textarea { width: 100%; }
  textarea { font: inherit; color: var(--fg); background: var(--bg); border: 1px solid var(--hair); border-radius: 0; padding: 12px; }
  details { border-top: 2px solid var(--line); padding-top: 8px; display: grid; gap: 16px; }
  details[open] { padding-bottom: 8px; }
  details > :not(summary) { margin-top: 16px; }
  summary { min-height: var(--hit); display: flex; align-items: center; font-weight: 700; cursor: pointer; }
  .pair { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
  .pair.three { grid-template-columns: repeat(auto-fit, minmax(12rem, 1fr)); }
  .image { display: grid; gap: 8px; }
  .image-row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
  .file { position: relative; display: inline-flex; align-items: center; min-height: var(--hit); padding: 0 16px; border: 1px solid var(--hair); border-radius: var(--radius); font-weight: 700; cursor: pointer; }
  .file:focus-within { outline: 2px solid var(--focus); outline-offset: 2px; }
  .file input { position: absolute; inset: 0; opacity: 0; width: 1px; height: 1px; padding: 0; min-height: 0; }
  [aria-invalid='true'] { border-color: var(--accent); }
  .buttons { display: flex; justify-content: flex-end; gap: 8px; flex-wrap: wrap; }
  @media (max-width: 22em) { .pair { grid-template-columns: 1fr; } }
</style>
