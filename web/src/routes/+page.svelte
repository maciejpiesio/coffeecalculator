<script lang="ts">
  import { resolve } from '$app/paths';
  import { groups, methods, recipes } from '#lib/data.ts';
  import { ratioOf } from '#lib/brew.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt } from '#lib/units.ts';
</script>

<h1>{tr(settings.lang, 'brew')}</h1>

{#each groups as g}
  <section class="rule">
    <h2>{g.name[settings.lang]}</h2>
    {#each methods.filter((m) => m.group === g.id) as m}
      <div class="method hair">
        <div class="mname">{m.name[settings.lang]}</div>
        <ul>
          {#each recipes.filter((r) => r.method === m.id) as r}
            <li>
              <a href={resolve('/recipe') + '?id=' + r.id}>
                <span>{r.name[settings.lang]}</span>
                <span class="meta">1:{fmt(ratioOf(r), 1)} · {r.source.author}</span>
                {#if !r.verified}<span class="badge">{tr(settings.lang, 'unverified')}</span>{/if}
              </a>
            </li>
          {/each}
        </ul>
      </div>
    {/each}
  </section>
{/each}

<style>
  h1 { margin: 48px 0 64px; }
  section { padding-top: 16px; margin-bottom: 64px; }
  h2 { margin-bottom: 24px; }
  .method { display: grid; grid-template-columns: 4fr 8fr; gap: 24px; padding: 16px 0; }
  .mname { font-size: 20px; font-weight: 600; }
  ul { list-style: none; margin: 0; padding: 0; display: grid; gap: 8px; }
  li a { display: flex; gap: 16px; align-items: baseline; flex-wrap: wrap; font-size: 17px; }
  .meta { color: var(--muted); font-size: 14px; }
  @media (max-width: 640px) { .method { grid-template-columns: 1fr; gap: 8px; } }
</style>
