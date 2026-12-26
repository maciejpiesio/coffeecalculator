<script lang="ts">
  import { resolve } from '$app/paths';
  import { methodById, recipes } from '#lib/data.ts';
  import { ratioOf } from '#lib/brew.ts';
  import { settings, mine, removeMine, storageStatus } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt, fmtMass } from '#lib/units.ts';
  import { FileError, importRecipes, readRecipeFile, exportRecipes } from '#lib/recipes.ts';
  import { communityRecipes } from '#lib/community.svelte.ts';
  import { beans, journal, importRecipeEntries, swiss } from '#lib/swiss.svelte.ts';
  import RecipeRow from '#lib/RecipeRow.svelte';
  import { feedback } from '#lib/sensory.ts';
  import Icon from '#lib/Icon.svelte';
  let message = $state('');
  async function loadFile(event: Event) {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (!file) return;
    // save only once the store confirms a complete import; a refused file rejects; duplicates only and temporary mode stay quiet.
    try {
      const raw = await file.text();
      const fileData = readRecipeFile(raw);
      const added = importRecipes(raw, mine.list).slice(mine.list.length);
      const result = await importRecipeEntries(added, fileData.journal ?? [], fileData.beans ?? []);
      const ok = result !== null;
      if (ok && result) message = `${L === 'pl' ? 'Zaimportowano' : 'Imported'} · ${tr(L, 'journalAdded')}: ${result.added} · ${tr(L, 'journalRejected')}: ${result.rejected}` + (fileData.beans?.length ? ` · ${tr(L, 'beans')}: +${result.beansAdded ?? 0} / ${result.beansRejected ?? 0} ${tr(L, 'journalRejected')}` : '');
      else message = tr(L, storageStatus.temporary ? 'journalTemporary' : 'journalFailed');
      if (added.length || (result?.added ?? 0) + (result?.beansAdded ?? 0) > 0) feedback(ok && result ? 'save' : 'reject', 'user', !!(ok && result) || !storageStatus.temporary);
    }
    catch (e) {
      message = e instanceof FileError && e.reason === 'newer'
        ? (L === 'pl' ? `Plik z nowszej wersji Dial (format ${e.version}). Zaktualizuj aplikację. Nic nie zmieniono.` : `This file is from a newer Dial (format ${e.version}). Update the app. Nothing was changed.`)
        : (L === 'pl' ? 'Niepoprawny plik' : 'Invalid file');
      feedback('reject');
    }
    (event.target as HTMLInputElement).value = '';
  }
  function download() {
    const url = URL.createObjectURL(new Blob([exportRecipes($state.snapshot(mine.list), $state.snapshot(journal.list), $state.snapshot(beans.list))], { type: 'application/json' }));
    const a = document.createElement('a'); a.href = url; a.download = 'coffee-recipes.json'; a.click();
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
<div class="io">
  <button onclick={download} disabled={!mine.list.length && !journal.list.length && !beans.list.length}>{L === 'pl' ? 'Eksport JSON' : 'Export JSON'}</button>
  <label class="file">Import JSON<input type="file" accept="application/json,.json" onchange={loadFile} /></label>
  <p role="status" class="t-caption muted">{message}</p>
</div>
{#each mine.list as r, i (r.id)}
  <div class="row">
    <a class="grow" href={resolve('/recipe') + '?id=' + encodeURIComponent(r.id)}><span class="t-row">{r.name[L]}</span>
      <span class="t-caption muted">{methodById(r.method)?.name[L]} · {fmtMass(r.dose, settings.units)} · 1:{fmt(ratioOf(r), 1)}</span></a>
    <button onclick={() => removeMine(r.id)}>{tr(L, 'delete')}</button>
  </div>
{:else}
  <p class="empty">{tr(L, 'noMine')}</p>
{/each}


<style>
  .title { margin: 12px 0 16px; }
  .head { margin: 24px 0 8px; }
  .gap { margin-top: 24px; }
  .grow { flex: 1; display: grid; gap: 2px; padding: 12px 0; min-width: 0; }
  .empty { margin: 8px 0; color: var(--muted); }
  .link { display: inline-flex; align-items: center; gap: 8px; min-height: var(--hit); font-weight: 700; }
  .io { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; margin-bottom: 8px; }
  /* The file input stays focusable but invisible; the label looks like the other buttons. */
  .file { position: relative; display: inline-flex; align-items: center; min-height: var(--hit); padding: 0 16px; border: 1px solid var(--hair); border-radius: var(--radius); font-weight: 700; cursor: pointer; }
  .file:focus-within { outline: 2px solid var(--focus); outline-offset: 2px; }
  .file input { position: absolute; inset: 0; opacity: 0; width: 1px; height: 1px; padding: 0; min-height: 0; }
</style>
