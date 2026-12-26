<script lang="ts">
  import { resolve } from '$app/paths';
  import type { Recipe } from './data';
  import { methodById, description, grinders } from './data';
  import { pickGrinder } from './gear';
  import { grindLabel } from './brew';
  import { listParts, type ListPart } from './listline';
  import { fmtMass } from './units';
  import { settings } from './settings.svelte';
  import { tr } from './i18n';
  import { fmt, fmtTime } from './units';
  import { isFavorite, toggleFavorite } from './swiss.svelte';
  import Icon from './Icon.svelte';
  let { r, showMethod = false, outside = false, summary = false }: { r: Recipe; showMethod?: boolean; outside?: boolean; summary?: boolean } = $props();
  const desc = $derived(summary ? description(r.id, settings.lang) : null);
  const method = $derived(methodById(r.method));
  const grinder = $derived(grinders.find(g => g.id === pickGrinder(settings.grinders, settings.grinderDefault, settings.grinder)));
  const parts = $derived(listParts(r, settings.listFields, method?.absorption ?? 2, !!method?.yieldBased, grinder ?? null));
  const label = (p: ListPart) => tr(L, p.field === 'dose' ? 'coffee' : p.field === 'water' ? (method?.yieldBased ? 'yieldShort' : 'water') : 'beverage');
  function show(p: ListPart) {
    const U = settings.units;
    switch (p.field) {
      case 'dose': case 'water': return (p.labeled ? label(p) + ' ' : '') + fmtMass(p.value, U);
      case 'beverage': return (p.labeled ? label(p) + ' ' : '') + '≈ ' + fmtMass(p.value, U);
      case 'ratio': return '1:' + fmt(p.value, 1);
      case 'time': return fmtTime(p.value);
      case 'grind': return `${p.value === p.to ? grindLabel(p.value, grinder!) : `${grindLabel(p.value, grinder!)}–${grindLabel(p.to!, grinder!)}`} ${grinder?.unit[L] ?? ''}`.trim();
    }
  }
  const L = $derived(settings.lang);
  const fav = $derived(isFavorite(r.id));
</script>

<div class="row">
  <a class="main" href={resolve('/recipe') + '?id=' + encodeURIComponent(r.id)}>
    <span class="t-row">{showMethod ? methodById(r.method)?.name[L] + ' · ' : ''}{r.name[L]}</span>
    {#if r.source.author}<span class="t-caption muted">{r.source.author}</span>{/if}
    {#if parts.length}<span class="t-caption muted nums">{#each parts as p, i (p.field)}{#if i}{' · '}{/if}<span class="np">{show(p)}</span>{/each}</span>{/if}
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
  .nums { font-feature-settings: 'tnum' 1; }
  .np { white-space: nowrap; } /* a value never breaks inside; the line breaks between values */
  .sum { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; line-clamp: 2; overflow: hidden; }
  .star.on { color: var(--accent); }
</style>
