<script lang="ts">
  import { resolve } from '$app/paths';
  import { methodById } from '#lib/data.ts';
  import { ratioOf } from '#lib/brew.ts';
  import { settings, mine } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt, fmtMass } from '#lib/units.ts';
  const L = $derived(settings.lang);
</script>

<h1>{tr(L, 'mine')}</h1>
<section class="rule">
  {#each mine.list as r, i (r.id)}
    <div class="row hair">
      <a href={resolve('/recipe') + '?id=' + r.id}><strong>{r.name[L]}</strong>
        <span class="meta">{methodById(r.method)?.name[L]} · {fmtMass(r.dose, settings.units)} · 1:{fmt(ratioOf(r), 1)}</span></a>
      <button onclick={() => mine.list.splice(i, 1)}>{tr(L, 'delete')}</button>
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
