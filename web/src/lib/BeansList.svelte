<script lang="ts">
  import { beans, saveBeanEntry, removeBeanEntry } from '#lib/swiss.svelte.ts';
  import { validBean, type Bean } from '#lib/beans.ts';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  const L = $derived(settings.lang);
  let draft = $state<Bean | null>(null);
  let deleting = $state<string | null>(null);
  let busy = $state(false), message = $state('');
  function add() { draft = { id: 'bean-' + crypto.randomUUID(), name: '' }; message = ''; }
  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (!draft || busy) return;
    const bean = { ...$state.snapshot(draft), name: draft.name.trim(), roast: draft.roast || null, roastedOn: draft.roastedOn || null };
    if (!validBean(bean)) return;
    busy = true;
    const ok = await saveBeanEntry(bean);
    busy = false;
    if (ok) draft = null;
    else message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
  async function finish(bean: Bean) {
    busy = true;
    const ok = await saveBeanEntry({ ...$state.snapshot(bean), finished: true });
    busy = false;
    if (!ok) message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
  async function remove(id: string) {
    busy = true;
    const ok = await removeBeanEntry(id);
    busy = false;
    if (ok) deleting = null;
    else message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
  }
</script>

<section aria-labelledby="beans-title">
  <h2 id="beans-title">{tr(L, 'beans')}</h2>
  {#if !beans.list.length}<p class="muted">{tr(L, 'noBeans')}</p>{/if}
  <button disabled={busy} onclick={add}>{tr(L, 'addBean')}</button>
  {#each beans.list as b (b.id)}
    <div class="bean-row">
      <p><strong>{b.name}</strong>{#if b.roaster} · {b.roaster}{/if}{#if b.finished} · {tr(L, 'beanFinished')}{/if}</p>
      <div class="actions">
        <button disabled={busy} onclick={() => { draft = $state.snapshot(b); message = ''; }}>{tr(L, 'beanEdit')}</button>
        {#if !b.finished}<button disabled={busy} onclick={() => finish(b)}>{tr(L, 'finishBean')}</button>{/if}
        {#if deleting === b.id}
          <span>{tr(L, 'deleteBean')}</span>
          <button disabled={busy} onclick={() => remove(b.id)}>{tr(L, 'delete')}</button>
          <button disabled={busy} onclick={() => deleting = null}>{tr(L, 'cancel')}</button>
        {:else}<button disabled={busy} onclick={() => deleting = b.id}>{tr(L, 'delete')}</button>{/if}
      </div>
    </div>
  {/each}
  {#if draft}
    <form onsubmit={save}>
      <fieldset disabled={busy}>
        <legend>{tr(L, 'bean')}</legend>
        <label>{tr(L, 'beanName')}<input required bind:value={draft.name} /></label>
        <label>{tr(L, 'roaster')}<input bind:value={draft.roaster} /></label>
        <label>{tr(L, 'roast')}<select bind:value={draft.roast}>
          <option value={null}>{tr(L, 'noBean')}</option>
          <option value="light">{tr(L, 'roastLight')}</option>
          <option value="medium">{tr(L, 'roastMedium')}</option>
          <option value="dark">{tr(L, 'roastDark')}</option>
        </select></label>
        <label>{tr(L, 'roastedOn')}<input type="date" bind:value={draft.roastedOn} /></label>
        <label>{tr(L, 'beanOrigin')}<input bind:value={draft.origin} /></label>
        <label>{tr(L, 'process')}<input bind:value={draft.process} /></label>
        <div class="actions"><button type="submit" disabled={!draft.name.trim()}>{tr(L, 'beanSave')}</button><button type="button" onclick={() => draft = null}>{tr(L, 'cancel')}</button></div>
      </fieldset>
    </form>
  {/if}
  {#if message}<p role="status">{message}</p>{/if}
</section>

<style>
  section { margin: 24px 0; }
  h2 { margin-bottom: 8px; }
  .bean-row { padding: 12px 0; border-bottom: 1px solid var(--hair); }
  .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
  form { margin-top: 16px; }
  fieldset { display: grid; gap: 12px; }
  label { display: grid; gap: 4px; }
  input, select { width: 100%; }
</style>
