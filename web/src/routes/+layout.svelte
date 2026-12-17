<script lang="ts">
  import '@fontsource-variable/inter';
  import '../app.css';
  import { page } from '$app/state';
  import { resolve } from '$app/paths';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { tr, type Key } from '#lib/i18n.ts';
  import { refreshCommunity } from '#lib/community.svelte.ts';
  // Opt-in only: does nothing unless community recipes are turned on in Settings.
  $effect(() => { void refreshCommunity(); });

  let { children } = $props();
  const nav: [string, Key][] = [['/', 'brew'], ['/water', 'water'], ['/mine', 'mine'], ['/settings', 'settings']];
  $effect(() => { document.documentElement.lang = settings.lang; });
</script>

<header class="wrap top">
  <a class="logo" href={resolve('/')}><svg class="mark" aria-hidden="true" xmlns="http://www.w3.org/2000/svg" viewBox="26 26 56 56"><path d="M74.785,66.0 A24,24 0 1,1 54.0,30.0" fill="none" stroke="currentColor" stroke-width="8"/><path d="M54.0,30.0 A24,24 0 0,1 74.785,66.0" fill="none" stroke="#e10600" stroke-width="8"/><path d="M50,54 a4,4 0 1,0 8,0 a4,4 0 1,0 -8,0z" fill="currentColor"/></svg><span>Dial</span></a>
  <nav>
    {#each nav as [href, key]}
      <a href={resolve(href as '/')} aria-current={page.url.pathname === resolve(href as '/') ? 'page' : undefined}>{tr(settings.lang, key)}</a>
    {/each}
  </nav>
</header>
<main class="wrap">{#if storageStatus.failed}<p role="alert">{settings.lang === 'pl' ? 'Problem z zapisem lub odczytem danych. Uszkodzone wpisy pominięto; sprawdź zapis przed zamknięciem.' : 'Data could not be read or saved. Invalid entries were skipped; check your saved data before closing.'}</p>{/if}{@render children()}</main>

<style>
  .logo { display: inline-flex; align-items: center; gap: 10px; font-size: 22px; font-weight: 800; letter-spacing: -0.04em; }
  .logo :global(.mark) { width: 28px; height: 28px; }
  .top { display: flex; justify-content: space-between; align-items: flex-start; padding-bottom: 0; }
  nav { display: flex; gap: 24px; font-size: 15px; font-weight: 500; flex-wrap: wrap; justify-content: flex-end; }
  nav a[aria-current='page'] { color: var(--accent); }
</style>
