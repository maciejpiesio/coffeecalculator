<script lang="ts">
  import { page } from '$app/state';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import BeansList from '#lib/BeansList.svelte';
  import JournalList from '#lib/JournalList.svelte';
  import ModuleOff from '#lib/ModuleOff.svelte';
  import StatsView from '#lib/StatsView.svelte';
  let beanOpen = $state(false);
  // Statistics live in the Journal tab and follow the journal module (?v=stats).
  const stats = $derived(page.url.searchParams.get('v') === 'stats');
  const show = (v: boolean) => goto(resolve('/journal') + (v ? '?v=stats' : ''), { replace: true });
</script>

<h1 class="title">{tr(settings.lang, stats && settings.journal ? 'stats' : 'journal')}</h1>
{#if settings.journal}
  <div class="seg mode" role="group" aria-label={tr(settings.lang, 'journal')}>
    <button aria-pressed={!stats} onclick={() => show(false)}>{tr(settings.lang, 'journal')}</button>
    <button aria-pressed={stats} onclick={() => show(true)}>{tr(settings.lang, 'stats')}</button>
  </div>
  {#if stats}<StatsView />
  {:else}
    <BeansList onopen={open => beanOpen = open} />
    {#if !beanOpen}<JournalList />{/if}
  {/if}
{:else}
  <ModuleOff />
{/if}

<style>
  .mode { margin: 16px 0; min-height: var(--hit); }
</style>
