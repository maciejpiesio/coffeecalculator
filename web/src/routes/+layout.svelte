<script lang="ts">
  import '@fontsource-variable/inter';
  import '../app.css';
  import { page } from '$app/state';
  import { resolve } from '$app/paths';
  import { settings, storageStatus } from '#lib/settings.svelte.ts';
  import { tr, type Key } from '#lib/i18n.ts';

  let { children } = $props();
  const nav: [string, Key][] = [['/', 'brew'], ['/water', 'water'], ['/mine', 'mine'], ['/settings', 'settings']];
  $effect(() => { document.documentElement.lang = settings.lang; });
</script>

<header class="wrap top">
  <a class="logo" href={resolve('/')}>Coffee<br />Calculator</a>
  <nav>
    {#each nav as [href, key]}
      <a href={resolve(href as '/')} aria-current={page.url.pathname === resolve(href as '/') ? 'page' : undefined}>{tr(settings.lang, key)}</a>
    {/each}
  </nav>
</header>
<main class="wrap">{#if storageStatus.failed}<p role="alert">{settings.lang === 'pl' ? 'Problem z zapisem lub odczytem danych. Uszkodzone wpisy pominięto; sprawdź zapis przed zamknięciem.' : 'Data could not be read or saved. Invalid entries were skipped; check your saved data before closing.'}</p>{/if}{@render children()}</main>

<style>
  .top { display: flex; justify-content: space-between; align-items: flex-start; padding-bottom: 0; }
  .logo { font-weight: 700; font-size: 15px; line-height: 1.1; letter-spacing: -0.01em; }
  nav { display: flex; gap: 24px; font-size: 15px; font-weight: 500; flex-wrap: wrap; justify-content: flex-end; }
  nav a[aria-current='page'] { color: var(--accent); }
</style>
