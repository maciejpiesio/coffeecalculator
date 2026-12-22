<script lang="ts">
  import { resolve } from '$app/paths';
  import type { Recipe } from './data';
  import { methodById, description } from './data';
  import { ratioOf } from './brew';
  import { settings } from './settings.svelte';
  import { tr } from './i18n';
  import { fmt, fmtTime } from './units';
  import { isFavorite, toggleFavorite } from './swiss.svelte';
  import Icon from './Icon.svelte';
  let { r, showMethod = false, outside = false, summary = false }: { r: Recipe; showMethod?: boolean; outside?: boolean; summary?: boolean } = $props();
  const desc = $derived(summary ? description(r.id, settings.lang) : null);
  const L = $derived(settings.lang);
  const fav = $derived(isFavorite(r.id));
</script>

<div class="row">
  <a class="main" href={resolve('/recipe') + '?id=' + encodeURIComponent(r.id)}>
    <span class="t-row">{showMethod ? methodById(r.method)?.name[L] + ' · ' : ''}{r.name[L]}</span>
    <span class="t-caption muted">{r.source.author ? r.source.author + ' · ' : ''}1:{fmt(ratioOf(r), 1)} · {fmtTime(r.timeSec)}</span>
    {#if desc}<span class="t-caption muted sum">{desc}</span>{/if}
    {#if r.id.startsWith('community-') || !r.verified || outside}<span class="badges">
      {#if r.id.startsWith('community-')}<span class="badge">{tr(L, 'communityBadge')}</span>{:else if !r.verified}<span class="badge">{tr(L, 'unverified')}</span>{/if}
      {#if outside}<span class="badge">{tr(L, 'outsideGear')}</span>{/if}
    </span>{/if}
  </a>
  <button class="icon-btn star" class:on={fav} aria-pressed={fav} aria-label={tr(L, fav ? 'removeFavorite' : 'addFavorite') + ': ' + r.name[L]} onclick={() => toggleFavorite(r.id)}>
    <Icon name="star" filled={fav} />
  </button>
</div>

<style>
  .main { flex: 1; display: grid; gap: 2px; padding: 12px 0; min-width: 0; }
  .badges { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 4px; }
  .star { flex: none; margin-right: -12px; }
  .sum { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; line-clamp: 2; overflow: hidden; }
  .star.on { color: var(--accent); }
</style>
