<script lang="ts">
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import { goto, replaceState } from '$app/navigation';
  import { groups, methods, methodById, recipes, type Method } from '#lib/data.ts';
  import { settings, mine } from '#lib/settings.svelte.ts';
  import { tr, recipesN } from '#lib/i18n.ts';
  import { communityRecipes } from '#lib/community.svelte.ts';
  import { swiss, gear, brew, journal, beans } from '#lib/swiss.svelte.ts';
  import { homeSections, recentStart, entryStart, favoritesFirst } from '#lib/home.ts';
  import { orderGear } from '#lib/gear.ts';
  import { search, normalize } from '#lib/search.ts';
  import MethodIcon from '#lib/MethodIcon.svelte';
  import RecipeRow from '#lib/RecipeRow.svelte';
  import Icon from '#lib/Icon.svelte';

  const L = $derived(settings.lang);
  const catalog = $derived([...recipes, ...communityRecipes()]);
  const findRecipe = (id: string) => recipes.find(r => r.id === id) ?? mine.list.find(r => r.id === id) ?? communityRecipes().find(r => r.id === id);
  // My gear: the user's order (if any), then the hidden filter, so a method shown again keeps its place.
  const visible = $derived(orderGear(methods, gear.order).filter((m) => !settings.hidden.includes(m.id)));
  const personal = $derived(settings.hidden.length > 0 || gear.order !== null);
  const listOf = (m: Method) => catalog.filter((r) => r.method === m.id);

  // View state lives in the URL, so Back restores the list, the query and the scroll position.
  // Typing updates the URL in place (no navigation, focus stays); Back from a result returns to the query.
  // Shallow replaceState does not update page.url, so a Back into this entry reads the query from location.
  let typed = $state<string | null>(new URLSearchParams(location.search).get('q'));
  const q = $derived(typed ?? page.url.searchParams.get('q'));
  const methodId = $derived(page.url.searchParams.get('m'));
  const all = $derived(page.url.searchParams.has('all'));
  const method = $derived(methodId ? methodById(methodId) : undefined);
  const last = $derived(swiss.last && findRecipe(swiss.last.recipeId));
  // Returning user (UX-002): active brew (the layout's resume row), last brew, best for the bean in use, favourites, gear.
  const sections = $derived(homeSections({
    active: !!brew.s, journal: settings.journal, recent: last ? last.id : null, recentStart: last && swiss.last ? recentStart(swiss.last, last) : null, personal,
    entries: journal.list.map(e => ({ id: e.id, recipeId: e.recipeId, brewedAt: e.brewedAt, beanId: e.beanId, rating: e.rating, exact: !!e.brewSnapshot, available: !!findRecipe(e.recipeId), start: entryStart(e.brewSnapshot) })),
    beans: beans.list, favorites: swiss.favorites.filter(id => findRecipe(id))
  }));
  const section = <K extends string>(kind: K) => sections.find(s => s.kind === kind) as Extract<(typeof sections)[number], { kind: K }> | undefined;
  const lastSec = $derived(section('last'));
  const bestSec = $derived(section('best'));
  const favSec = $derived(section('favorites'));
  // Collapsed on every page load; not persisted.
  let favOpen = $state(false);
  const entryOf = (id: string | null) => journal.list.find(e => e.id === id);
  const repeatHref = (recipeId: string, entryId: string) => resolve('/recipe') + '?id=' + encodeURIComponent(recipeId) + '&journal=' + encodeURIComponent(entryId);
  const results = $derived(q === null ? [] : search(q, [...catalog, ...mine.list], methods));

  let field = $state<HTMLInputElement>();
  $effect(() => { if (q !== null && field && document.activeElement !== field) field.focus(); });
  const setQuery = (v: string) => { typed = v; void replaceState(resolve('/') + '?q=' + encodeURIComponent(v), {}); };
  const closeSearch = () => { typed = null; void goto(resolve('/'), { replace: true }); };
  $effect(() => { if (!page.url.searchParams.has('q')) typed = null; });
  const open = (m: Method) => {
    const list = listOf(m);
    return list.length === 1 ? resolve('/recipe') + '?id=' + encodeURIComponent(list[0].id) : resolve('/') + '?m=' + m.id;
  };
  // A group with a single method of the same name (OXO) needs no separate heading.
  const heading = (gid: string, list: Method[]) => !(list.length === 1 && (list[0].id === gid || normalize(list[0].name[L]).startsWith(normalize(groups.find(g => g.id === gid)!.name[L]))));
</script>

{#snippet methodRow(m: Method)}
  {@const n = listOf(m).length}
  <!-- One target read as one phrase; the visible count is a tabular number on the right. -->
  <a class="row method" href={open(m)} aria-label="{m.name[L]}, {recipesN(L, n)}">
    <MethodIcon d={m.icon} size={26} />
    <span class="name t-method">{m.name[L]}</span>
    <span class="count t-counter muted" aria-hidden="true">{n}</span>
    <Icon name="chevron" size={20} />
  </a>
{/snippet}

{#snippet grouped(list: Method[])}
  {#each groups.filter((g) => list.some((m) => m.group === g.id)) as g}
    {@const inGroup = list.filter((m) => m.group === g.id)}
    <section class="group">
      {#if heading(g.id, inGroup)}<h2>{g.name[L]}</h2>{/if}
      {#each inGroup as m}{@render methodRow(m)}{/each}
    </section>
  {/each}
{/snippet}

<svelte:window onkeydown={(e) => { if (e.key === 'Escape' && q !== null) { e.preventDefault(); closeSearch(); } }} />

{#if q !== null}
  <div class="searchbar">
    <label class="sr-only" for="q">{tr(L, 'search')}</label>
    <Icon name="search" />
    <input id="q" bind:this={field} type="search" enterkeyhint="search" autocomplete="off" placeholder={tr(L, 'searchHint')} value={q} oninput={(e) => setQuery(e.currentTarget.value)} />
    <button class="icon-btn" aria-label={tr(L, 'closeSearch')} onclick={closeSearch}><Icon name="close" /></button>
  </div>
  <div class="rule" role="status" aria-live="polite">
    {#if q.trim() && !results.length}
      <p class="empty">{tr(L, 'noResults')}</p>
      <button onclick={() => setQuery('')}>{tr(L, 'clear')}</button>
    {:else if q.trim()}
      <p class="sr-only">{recipesN(L, results.length)}</p>
    {/if}
  </div>
  {#each results as r (r.id)}<RecipeRow {r} showMethod outside={settings.hidden.includes(r.method)} />{/each}
{:else if method}
  <a class="back" href={resolve('/')}><Icon name="back" /><span class="sr-only">{tr(L, 'back')}</span></a>
  <h1 class="title">{method.name[L]}</h1>
  <div class="rule"></div>
  {#each favoritesFirst(listOf(method), swiss.favorites) as r (r.id)}<RecipeRow {r} summary />{/each}
{:else if all}
  <a class="back" href={resolve('/')}><Icon name="back" /><span class="sr-only">{tr(L, 'back')}</span></a>
  <h1 class="title">{tr(L, 'allMethods')}</h1>
  <div class="rule"></div>
  {@render grouped(methods)}
{:else}
  <h1 class="title">{tr(L, 'brew')}</h1>
  <div class="rule"></div>
  {#if lastSec}
    {@const e = entryOf(lastSec.entry)}
    {@const r = findRecipe(lastSec.recipe)}
    <!-- One target, three lines never cut: device, recipe, author. A journal entry opens its exact Repeat (Start is the second tap). -->
    <a class="last" href={e ? repeatHref(e.recipeId, e.id) : resolve('/recipe') + '?id=' + encodeURIComponent(lastSec.recipe) + '&last=1'}>
      <span class="grow">
        <span class="t-section accent recent">{tr(L, 'recent')}</span>
        <span class="t-recent-method muted">{methodById(e?.method ?? r?.method ?? '')?.name[L]}</span>
        <span class="t-recent-title">{e ? e.recipeName[L] : r?.name[L]}</span>
        {#if (e?.brewSnapshot?.recipe.source.author ?? r?.source.author)}<span class="t-summary-key muted">{e?.brewSnapshot?.recipe.source.author ?? r?.source.author}</span>{/if}
      </span>
      <span class="go" aria-hidden="true"><Icon name="arrow" /></span>
    </a>
    <div class="rule"></div>
  {/if}
  {#if bestSec}
    {@const e = entryOf(bestSec.entry)!}
    {@const b = beans.list.find(x => x.id === bestSec.bean)}
    <a class="last" href={repeatHref(e.recipeId, e.id)}>
      <span class="grow">
        <span class="t-section recent">{tr(L, 'homeBest')}</span>
        <span class="t-recent-method muted">{methodById(e.method)?.name[L]}</span>
        <span class="t-recent-title">{e.recipeName[L]}</span>
        <span class="t-summary-key muted tnum">{`${b?.name ?? ''} ${e.rating}/5`}</span>
      </span>
      <span class="go quiet" aria-hidden="true"><Icon name="arrow" /></span>
    </a>
    <div class="rule"></div>
  {/if}
  {#if favSec}
    <h2 class="gear t-section">
      <button class="fav" aria-expanded={favOpen} aria-controls="home-favorites" onclick={() => (favOpen = !favOpen)}>
        <span class="grow">{tr(L, 'favorites')}</span>
        <span class="count t-counter muted tnum">{favSec.ids.length}</span>
        <span class="chev" class:open={favOpen} aria-hidden="true"><Icon name="chevron" size={20} /></span>
      </button>
    </h2>
    <div id="home-favorites">
      {#if favOpen}{#each favSec.ids as id (id)}{@const r = findRecipe(id)}{#if r}<RecipeRow {r} showMethod outside={settings.hidden.includes(r.method)} />{/if}{/each}{/if}
    </div>
  {/if}
  <h2 class="gear t-section">{tr(L, 'myGear')}</h2>
  {#if visible.length === 0}
    <a class="row" href={resolve('/settings') + '?s=methods'}><span class="grow t-row">{tr(L, 'chooseGear')}</span><Icon name="chevron" /></a>
  {:else if personal}
    {#each visible as m}{@render methodRow(m)}{/each}
  {:else}
    {@render grouped(visible)}
  {/if}
  {#if personal}
    <a class="all" href={resolve('/') + '?all=1'}>{tr(L, 'allMethods')} <Icon name="arrow" size={20} /></a>
  {/if}
{/if}

<style>
  .title { margin: 12px 0 16px; }
  .back { display: inline-grid; place-items: center; width: var(--hit); height: var(--hit); margin: 0 0 0 -12px; }
  .grow { flex: 1; display: grid; min-width: 0; }
  .method { color: inherit; gap: 0; padding: 8px 0; }
  .method :global(svg) { flex: none; }
  .method .name { flex: 1; min-width: 0; margin-left: 12px; overflow-wrap: anywhere; }
  .method .count { flex: none; margin: 0 12px; }
  .recent { margin-bottom: 6px; }
  .last { display: flex; align-items: center; gap: 12px; padding: 16px 0; }
  .go { flex: none; display: grid; place-items: center; width: 48px; height: 48px; border-radius: 50%; background: var(--button); color: var(--on-button); }
  .go.quiet { background: none; color: var(--fg); border: 1px solid var(--fg); }
  .tnum { font-feature-settings: 'tnum' 1; }
  .gear { margin: 24px 0 8px; }
  .fav { display: flex; align-items: center; gap: 12px; width: 100%; min-height: var(--hit); padding: 0; border: 0; border-radius: 0; font: inherit; letter-spacing: inherit; text-transform: inherit; text-align: left; }
  .fav .grow { display: block; }
  .chev { display: grid; transform: rotate(90deg); }
  .chev.open { transform: rotate(-90deg); }
  .group h2 { margin: 24px 0 8px; color: var(--muted); }
  .group:first-of-type h2 { margin-top: 8px; }
  .all { display: inline-flex; align-items: center; gap: 8px; min-height: var(--hit); margin-top: 16px; font-weight: 600; }
  .searchbar { display: flex; align-items: center; gap: 8px; margin: 12px 0 16px; }
  .searchbar input { border: 0; padding: 0 4px; font-size: 1.125rem; }
  .searchbar input:focus-visible { outline: none; }
  .searchbar:focus-within { outline: 2px solid var(--focus); outline-offset: 2px; border-radius: 4px; }
  .empty { margin: 16px 0 8px; }
</style>
