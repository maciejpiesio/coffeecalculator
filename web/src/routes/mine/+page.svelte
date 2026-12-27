<script lang="ts">
  import { resolve } from '$app/paths';
  import { grinders, methodById, recipes } from '#lib/data.ts';
  import { ratioOf } from '#lib/brew.ts';
  import { settings, mine, removeMine, storageStatus } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt, fmtMass } from '#lib/units.ts';
  import { FileError, importRecipes, readRecipeFile, exportRecipes } from '#lib/recipes.ts';
  import { beansCsv, csvName, grinderCsv, historyCsv, journalCsv } from '#lib/stats.ts';
  import { communityRecipes } from '#lib/community.svelte.ts';
  import { beans, beanImage, journal, importRecipeEntries, swiss, waters, myGrinders } from '#lib/swiss.svelte.ts';
  import { base64Length, encodeBase64, type ImageItem } from '#lib/beans.ts';
  import { num, trf } from '#lib/i18n.ts';
  import RecipeRow from '#lib/RecipeRow.svelte';
  import { feedback } from '#lib/sensory.ts';
  import Icon from '#lib/Icon.svelte';
  import ShareSheet from '#lib/ShareSheet.svelte';
  import { goto } from '$app/navigation';
  import { openShareFile, readRoasterFile, recipeDoc, type ShareDoc } from '#lib/share.ts';
  import type { Recipe } from '#lib/data.ts';
  import type { Key } from '#lib/i18n.ts';
  let message = $state('');
  let sharing = $state<{ doc: ShareDoc; recipe: Recipe } | null>(null);
  const LINK_MESSAGE: Record<string, Key> = { empty: 'linkInvalid', 'too-large': 'linkTooLarge', invalid: 'linkInvalid', newer: 'linkNewer', unsupported: 'linkUnsupported' };
  async function loadFile(event: Event) {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (!file) return;
    // save only once the store confirms a complete import; a refused file rejects; duplicates only and temporary mode stay quiet.
    try {
      const raw = await file.text();
      // A roaster file (format dial-roaster) opens the share preview; nothing is stored until Save there.
      const roaster = readRoasterFile(raw);
      if (roaster) {
        (event.target as HTMLInputElement).value = '';
        if (roaster.outcome !== 'ok') { console.info('Dial roaster file refused:', roaster.outcome, roaster.reason ?? ''); message = trf(L, LINK_MESSAGE[roaster.outcome], { n: roaster.version ?? '' }); feedback('reject'); return; }
        openShareFile(roaster);
        await goto(resolve('/s'));
        return;
      }
      const fileData = readRecipeFile(raw);
      const added = importRecipes(raw, mine.list).slice(mine.list.length);
      const result = await importRecipeEntries(added, fileData.journal ?? [], fileData.beans ?? [], fileData.images, fileData.water ?? [], fileData.grinders ?? []);
      const ok = result !== null;
      if (ok && result) message = `${L === 'pl' ? 'Zaimportowano' : 'Imported'} · ${tr(L, 'journalAdded')}: ${result.added} · ${tr(L, 'journalRejected')}: ${result.rejected}` + (fileData.beans?.length ? ` · ${tr(L, 'beans')}: +${result.beansAdded ?? 0} / ${result.beansRejected ?? 0} ${tr(L, 'journalRejected')}` : '') +
        (result.eventsAdded ? ` · +${result.eventsAdded} ${tr(L, 'beanEvents')}` : '') + (result.imagesMissing ? ` · ${trf(L, 'beanImagesMissing', { n: result.imagesMissing })}` : '') +
        (fileData.water?.length ? ` · ${tr(L, 'waterProfiles')}: +${(result.waterAdded ?? 0) + (result.waterReplaced ?? 0)} / ${result.waterRejected ?? 0} ${tr(L, 'journalRejected')}` : '') +
        (fileData.grinders?.length ? ` · ${tr(L, 'myGrinders')}: +${result.grindersAdded ?? 0} / ${result.grindersRejected ?? 0} ${tr(L, 'journalRejected')}` : '') +
        (result.grinderConflicts ?? []).map(c => ' · ' + trf(L, 'grinderConflict', { name: c.name, rev: c.rev })).join('');
      else message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
      if (added.length || (result?.added ?? 0) + (result?.beansAdded ?? 0) + (result?.waterAdded ?? 0) + (result?.waterReplaced ?? 0) > 0) feedback(ok && result ? 'save' : 'reject', 'user', !!(ok && result) || !storageStatus.temporary);
    }
    catch (e) {
      message = e instanceof FileError && e.reason === 'newer'
        ? (L === 'pl' ? `Plik z nowszej wersji Dial (format ${e.version}). Zaktualizuj aplikację. Nic nie zmieniono.` : `This file is from a newer Dial (format ${e.version}). Update the app. Nothing was changed.`)
        : (L === 'pl' ? 'Niepoprawny plik' : 'Invalid file');
      feedback('reject');
    }
    (event.target as HTMLInputElement).value = '';
  }
  // BEAN-005: images stay out of the file unless the user includes them after seeing the size.
  let withImages = $state(false), exporting = $state(false);
  const pictured = $derived(beans.list.filter(b => b.image));
  const imageSize = $derived(pictured.reduce((s, b) => s + base64Length(b.image!.bytes), 0));
  const sizeText = (n: number) => (n >= 1e5 ? `${num(L, n / 1048576, 1)} MB` : `${num(L, Math.max(1, Math.round(n / 1024)), 0)} KB`);
  async function download() {
    if (exporting) return;
    exporting = true;
    let images = null;
    try {
      if (pictured.length) {
        const items: ImageItem[] = [];
        if (withImages) for (const b of pictured) {
          const blob = await beanImage(b.image!.id);
          if (blob) items.push({ id: b.image!.id, type: b.image!.type, bytes: blob.size, data: encodeBase64(new Uint8Array(await blob.arrayBuffer())) });
        }
        images = withImages ? { included: true, items } : { included: false };
      }
    } finally { exporting = false; }
    const url = URL.createObjectURL(new Blob([exportRecipes($state.snapshot(mine.list), $state.snapshot(journal.list), $state.snapshot(beans.list), images, $state.snapshot(waters.list), $state.snapshot(myGrinders.list))], { type: 'application/json' }));
    const a = document.createElement('a'); a.href = url; a.download = 'coffee-recipes.json'; a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  // STATS-005: read-only CSV sheets next to the unchanged JSON backup; each file on its own, a Blob download.
  function csvFile(kind: 'journal' | 'history' | 'beans' | 'grinder-observations') {
    const tz = Intl.DateTimeFormat().resolvedOptions().timeZone, es = $state.snapshot(journal.list), bs = $state.snapshot(beans.list);
    const text = kind === 'journal' ? journalCsv(es, tz) : kind === 'history' ? historyCsv(es, bs, grinders, tz) : kind === 'beans' ? beansCsv(bs, es)
      : grinderCsv(es, bs, grinders, $state.snapshot(myGrinders.list), tz);
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a'); a.href = url; a.download = csvName(kind, Date.now(), tz); a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  const L = $derived(settings.lang);
  // Favourites are ids; a deleted copy or a switched-off community recipe is simply skipped (no dead links).
  const favorites = $derived(swiss.favorites.map(id => recipes.find(r => r.id === id) ?? mine.list.find(r => r.id === id) ?? communityRecipes().find(r => r.id === id)).filter(r => r !== undefined));
</script>

<h1 class="title">{tr(L, 'mine')}</h1>
<div class="rule"></div>

<h2 class="head">{tr(L, 'favorites')}</h2>
{#each favorites as r (r.id)}<RecipeRow {r} showMethod />{:else}
  <p class="empty">{tr(L, 'noFavorites')}</p>
  <a class="link" href={resolve('/') + '?q='}><Icon name="search" size={20} />{tr(L, 'findRecipe')}</a>
{/each}

<div class="rule gap"></div>
<h2 class="head">{tr(L, 'ownRecipes')}</h2>
<p class="t-label sub">{tr(L, 'stBackup')}</p>
<div class="io">
  <button onclick={download} disabled={exporting || (!mine.list.length && !journal.list.length && !beans.list.length && !waters.list.length && !myGrinders.list.length)}>{L === 'pl' ? 'Eksport JSON' : 'Export JSON'}</button>
  <label class="file">Import JSON<input type="file" accept="application/json,.json" onchange={loadFile} /></label>
  <p role="status" class="t-caption muted">{message}</p>
</div>
{#if pictured.length}
  <div class="images">
    {#if !withImages}<p class="t-caption">{tr(L, 'beanImagesOut')}</p>{/if}
    <label class="switch"><input type="checkbox" bind:checked={withImages} />{trf(L, 'beanImagesIn', { size: sizeText(imageSize) })}</label>
  </div>
{/if}
{#if settings.journal && journal.list.length}
  <p class="t-label sub">{tr(L, 'stCsv')}</p>
  <p class="t-caption muted">{tr(L, 'stCsvNote')}</p>
  <div class="io">
    <button onclick={() => csvFile('journal')}>{tr(L, 'stCsvJournal')}</button>
    <button onclick={() => csvFile('history')}>{tr(L, 'stCsvHistory')}</button>
    {#if beans.list.length}<button onclick={() => csvFile('beans')}>{tr(L, 'stCsvBeans')}</button>{/if}
    <button onclick={() => csvFile('grinder-observations')}>{tr(L, 'stCsvGrinder')}</button>
  </div>
{/if}
{#each mine.list as r, i (r.id)}
  <div class="row">
    <a class="grow" href={resolve('/recipe') + '?id=' + encodeURIComponent(r.id)}><span class="t-row">{r.name[L]}</span>
      <span class="t-caption muted">{methodById(r.method)?.name[L]} · {fmtMass(r.dose, settings.units)} · 1:{fmt(ratioOf(r), 1)}</span></a>
    <button onclick={() => (sharing = { doc: recipeDoc($state.snapshot(r) as Recipe), recipe: $state.snapshot(r) as Recipe })}>{tr(L, 'share')}</button>
    <button onclick={() => removeMine(r.id)}>{tr(L, 'delete')}</button>
  </div>
{:else}
  <p class="empty">{tr(L, 'noMine')}</p>
{/each}
{#if sharing}<ShareSheet doc={sharing.doc} recipe={sharing.recipe} onclose={() => (sharing = null)} />{/if}


<style>
  .sub { margin: 16px 0 8px; }
  .title { margin: 12px 0 16px; }
  .head { margin: 24px 0 8px; }
  .gap { margin-top: 24px; }
  .grow { flex: 1; display: grid; gap: 2px; padding: 12px 0; min-width: 0; }
  .empty { margin: 8px 0; color: var(--muted); }
  .link { display: inline-flex; align-items: center; gap: 8px; min-height: var(--hit); font-weight: 700; }
  .io { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; margin-bottom: 8px; }
  /* The file input stays focusable but invisible; the label looks like the other buttons. */
  .images { display: grid; gap: 4px; margin-bottom: 8px; }
  .switch { display: flex; align-items: center; gap: 12px; min-height: var(--hit); font-weight: 600; }
  .switch input { width: 24px; height: 24px; min-height: 0; accent-color: var(--button); }
  .file { position: relative; display: inline-flex; align-items: center; min-height: var(--hit); padding: 0 16px; border: 1px solid var(--hair); border-radius: var(--radius); font-weight: 700; cursor: pointer; }
  .file:focus-within { outline: 2px solid var(--focus); outline-offset: 2px; }
  .file input { position: absolute; inset: 0; opacity: 0; width: 1px; height: 1px; padding: 0; min-height: 0; }
</style>
