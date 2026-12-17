<script lang="ts">
  import { resolve } from '$app/paths';
  import { groups, methods, recipes } from '#lib/data.ts';
  import { ratioOf } from '#lib/brew.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt } from '#lib/units.ts';
  import MethodIcon from '#lib/MethodIcon.svelte';
  import { communityRecipes } from '#lib/community.svelte.ts';
  const all = $derived([...recipes, ...communityRecipes()]);
  const visible = $derived(methods.filter((m) => !settings.hidden.includes(m.id)));
</script>

<h1>{tr(settings.lang, 'brew')}</h1>

{#if visible.length === 0}<p><a href={resolve('/settings')}>{tr(settings.lang, 'allHidden')}</a></p>{/if}
{#each groups.filter((g) => visible.some((m) => m.group === g.id)) as g}
  <section class="rule">
    <h2>{g.name[settings.lang]}</h2>
    {#each visible.filter((m) => m.group === g.id) as m}
      {@const list = all.filter((r) => r.method === m.id)}
      <details class="method hair">
        <summary>
          <MethodIcon d={m.icon} />
          <span class="mname">{m.name[settings.lang]}</span>
          <span class="count">{list.length}</span>
          <span class="chev" aria-hidden="true"></span>
        </summary>
        <ul>
          {#each list as r}
            <li>
              <a href={resolve('/recipe') + '?id=' + r.id}>
                <span>{r.name[settings.lang]}</span>
                <span class="meta">1:{fmt(ratioOf(r), 1)} · {r.source.author}</span>
                {#if r.id.startsWith('community-')}<span class="badge">{tr(settings.lang, 'communityBadge')}</span>{:else if !r.verified}<span class="badge">{tr(settings.lang, 'unverified')}</span>{/if}
              </a>
            </li>
          {/each}
        </ul>
      </details>
    {/each}
  </section>
{/each}

<style>
  h1 { margin: 48px 0 64px; }
  section { padding-top: 16px; margin-bottom: 64px; }
  h2 { margin-bottom: 24px; }
  .method { padding: 0; }
  summary { display: grid; grid-template-columns: 28px 1fr auto 16px; align-items: center; gap: 16px; padding: 16px 0; cursor: pointer; list-style: none; }
  summary::-webkit-details-marker { display: none; }
  summary:hover { color: var(--accent); }
  .mname { font-size: 20px; font-weight: 600; }
  .count { color: var(--muted); font-size: 14px; font-weight: 600; }
  .chev { width: 10px; height: 10px; border-right: 1.5px solid currentColor; border-bottom: 1.5px solid currentColor; transform: rotate(45deg); transition: transform 0.2s; justify-self: center; margin-top: -4px; }
  details[open] .chev { transform: rotate(225deg); margin-top: 4px; }
  ul { list-style: none; margin: 0; padding: 0 0 16px 44px; display: grid; gap: 8px; }
  li a { display: flex; gap: 16px; align-items: baseline; flex-wrap: wrap; font-size: 17px; }
  .meta { color: var(--muted); font-size: 14px; }
</style>
