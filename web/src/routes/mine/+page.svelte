<script lang="ts">
  import { resolve } from '$app/paths';
  import { methodById } from '#lib/data.ts';
  import { ratioOf } from '#lib/brew.ts';
  import { settings, mine, saveRecipes } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt, fmtMass } from '#lib/units.ts';
  import { importRecipes } from '#lib/recipes.ts';
  let message = $state('');
  async function loadFile(event: Event) {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (!file) return;
    try { if (saveRecipes(importRecipes(await file.text(), mine.list))) message = L === 'pl' ? 'Zaimportowano' : 'Imported'; }
    catch { message = L === 'pl' ? 'Niepoprawny plik' : 'Invalid file'; }
    (event.target as HTMLInputElement).value = '';
  }
  function download() {
    const url = URL.createObjectURL(new Blob([JSON.stringify({ version: 1, recipes: mine.list }, null, 2)], { type: 'application/json' }));
    const a = document.createElement('a'); a.href = url; a.download = 'coffee-recipes.json'; a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  const L = $derived(settings.lang);
</script>

<h1>{tr(L, 'mine')}</h1>
<button onclick={download}>{L === 'pl' ? 'Eksport JSON' : 'Export JSON'}</button>
<label>{L === 'pl' ? 'Import JSON' : 'Import JSON'}<input type="file" accept="application/json,.json" onchange={loadFile} /></label>
<p role="status">{message}</p>
<section class="rule">
  {#each mine.list as r, i (r.id)}
    <div class="row hair">
      <a href={resolve('/recipe') + '?id=' + r.id}><strong>{r.name[L]}</strong>
        <span class="meta">{methodById(r.method)?.name[L]} · {fmtMass(r.dose, settings.units)} · 1:{fmt(ratioOf(r), 1)}</span></a>
      <button onclick={() => saveRecipes(mine.list.filter((_, n) => n !== i))}>{tr(L, 'delete')}</button>
    </div>
  {:else}
    <p>{tr(L, 'noMine')}</p>
  {/each}
</section>

<style>
  h1 { margin: 48px 0 64px; }
  section { padding-top: 16px; }
  .row { display: flex; justify-content: space-between; align-items: center; padding: 12px 0; gap: 16px; }
  .row a { display: flex; gap: 16px; align-items: baseline; flex-wrap: wrap; font-size: 17px; }
  .meta { color: var(--muted); font-size: 14px; }
</style>
