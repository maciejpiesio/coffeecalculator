<script lang="ts">
  import '@fontsource-variable/inter';
  import '../app.css';
  import { page } from '$app/state';
  import { resolve } from '$app/paths';
  import { pushState } from '$app/navigation';
  import { app, settings, storageStatus } from '#lib/settings.svelte.ts';
  import { tr, type Key } from '#lib/i18n.ts';
  import { refreshCommunity } from '#lib/community.svelte.ts';
  import { brew, cancelPending, initStorage } from '#lib/swiss.svelte.ts';
  // Opens IndexedDB and migrates once; routes render after, so a saved recipe opened by link is found.
  void initStorage();
  import { planMs } from '#lib/session.ts';
  import { fmtClock } from '#lib/units.ts';
  import Icon, { type IconName } from '#lib/Icon.svelte';
  import SessionView from '#lib/SessionView.svelte';
  import Onboarding from '#lib/Onboarding.svelte';
  import BeanNotice from '#lib/BeanNotice.svelte';
  import { pwaInfo } from 'virtual:pwa-info';
  // Offline: manifest link and service worker registration (precache of every page, font and licence).
  const manifest = pwaInfo ? pwaInfo.webManifest.linkTag : '';
  $effect(() => { if (pwaInfo) void import('virtual:pwa-register').then(({ registerSW }) => registerSW({ immediate: true })); });
  // Opt-in only: does nothing unless community recipes are turned on in Settings.
  $effect(() => { void refreshCommunity(); });

  let { children } = $props();
  const nav: [string, Key, IconName][] = [['/', 'brew', 'brew'], ['/water', 'water', 'water'], ['/journal', 'journal', 'journal'], ['/mine', 'mine', 'mine'], ['/settings', 'settings', 'settings']];
  $effect(() => { document.documentElement.lang = settings.lang; });
  // Appearance: data-theme pins color-scheme (light-dark() tokens in app.css), data-palette picks a base16 palette.
  $effect(() => {
    const root = document.documentElement;
    if (settings.theme === 'system') delete root.dataset.theme; else root.dataset.theme = settings.theme;
    if (settings.palette === 'swiss') delete root.dataset.palette; else root.dataset.palette = settings.palette;
    const meta = document.querySelector('meta[name="theme-color"]');
    const sync = () => meta?.setAttribute('content', getComputedStyle(root).backgroundColor);
    sync();
    const mq = matchMedia('(prefers-color-scheme: dark)');
    mq.addEventListener('change', sync);
    return () => mq.removeEventListener('change', sync);
  });
  const L = $derived(settings.lang);
  const recipe = $derived(page.url.pathname === resolve('/recipe'));
  // A received share link opens its preview straight away: no tab bar, no first-run setup over it.
  const shared = $derived(page.url.pathname.replace(/\/$/, '') === resolve('/s'));
  const current = (href: string) => page.url.pathname === resolve(href as '/');

  // The brew view is a shallow history entry: Back (or Escape) returns to the app, the session keeps running.
  let navH = $state(72);
  let pushed = false;
  $effect(() => {
    if (brew.visible && (brew.s || brew.pending) && !page.state.brew && !pushed) { pushed = true; pushState('', { brew: true }); }
    else if (!brew.visible && pushed && page.state.brew) { pushed = false; history.back(); }
  });
  // Back on a prepared start cancels it (nothing was started).
  $effect(() => { if (pushed && !page.state.brew) { pushed = false; brew.visible = false; if (brew.pending) cancelPending(); } });
</script>

<svelte:head>{@html manifest}</svelte:head>

<!-- First-run setup covers the app, except a recipe or a share link opened by link (it shows again on the next screen). -->
{#if !settings.onboarded && !recipe && !shared}<Onboarding />{:else}
<div class="app" style:--nav-height="{navH}px" class:covered={brew.visible && (brew.s || brew.pending)} inert={brew.visible && !!(brew.s || brew.pending) ? true : undefined}>
  {#if !recipe && !shared}
    <header class="bar wrap">
      <a class="logo" href={resolve('/')}><svg class="mark" aria-hidden="true" xmlns="http://www.w3.org/2000/svg" viewBox="26 26 56 56"><path d="M74.785,66.0 A24,24 0 1,1 54.0,30.0" fill="none" stroke="currentColor" stroke-width="8"/><path d="M54.0,30.0 A24,24 0 0,1 74.785,66.0" fill="none" stroke="var(--accent)" stroke-width="8"/><path d="M50,54 a4,4 0 1,0 8,0 a4,4 0 1,0 -8,0z" fill="currentColor"/></svg><span>Dial</span></a>
      <nav class="tabs" aria-label="Dial" bind:offsetHeight={navH}>
        {#each nav.filter(([href]) => (href !== '/water' || settings.water) && (href !== '/journal' || settings.journal)) as [href, key, icon]}
          <a href={resolve(href as '/')} aria-current={current(href) ? 'page' : undefined}><Icon name={icon} filled={current(href) && icon === 'brew'} /><span>{tr(L, key)}</span></a>
        {/each}
      </nav>
      <a class="icon-btn search" href={resolve('/') + '?q='} aria-label={tr(L, 'search')}><Icon name="search" /></a>
    </header>
  {/if}
  <main class="wrap" class:recipe={recipe || shared}>
    {#if storageStatus.failed}<p role="alert" class="alert">{L === 'pl' ? 'Problem z zapisem lub odczytem danych. Uszkodzone wpisy pominięto; sprawdź zapis przed zamknięciem.' : 'Data could not be read or saved. Invalid entries were skipped; check your saved data before closing.'}</p>{/if}
    {#if brew.s && !recipe}
      <button class="resume row" onclick={() => (brew.visible = true)}>
        <span class="dot" aria-hidden="true"></span>
        <span class="grow"><span class="t-label accent">{tr(L, brew.s.status === 'done' ? 'brewDone' : brew.s.status === 'paused' ? 'paused' : 'resumeBrew')}</span><span class="t-row">{brew.s.recipe.name[L]}</span></span>
        <span class="t-row time">{fmtClock(planMs(brew.s, brew.now))}</span>
        <Icon name="chevron" />
      </button>
    {/if}
    {#if !brew.visible}<BeanNotice />{/if}
    {#if storageStatus.temporary}<p role="alert" class="alert">{L === 'pl' ? 'Tryb tymczasowy: ta przeglądarka nie pozwala zapisać danych. Zmiany znikną po zamknięciu karty. ' : 'Temporary mode: this browser does not let the app store data. Changes are lost when the tab closes. '}<a href={resolve('/mine')}>{L === 'pl' ? 'Eksportuj przepisy' : 'Export recipes'}</a></p>{/if}
    {#if storageStatus.reload}<p role="alert" class="alert">{L === 'pl' ? 'Nowsza wersja Dial działa w innej karcie. Odśwież tę kartę, zanim coś zmienisz.' : 'A newer version of Dial is open in another tab. Reload this tab before changing anything.'} <button onclick={() => location.reload()}>{L === 'pl' ? 'Odśwież' : 'Reload'}</button></p>{/if}
    {#if app.ready}{@render children()}{/if}
  </main>
</div>
{/if}
{#if brew.visible && (brew.s || brew.pending)}<SessionView />{/if}

<style>
  .app { min-height: 100vh; min-height: 100dvh; }
  .bar { display: flex; align-items: center; gap: 8px; height: var(--bar); padding-top: env(safe-area-inset-top); box-sizing: border-box; }
  .logo { display: inline-flex; align-items: center; gap: 8px; font-size: 1.625rem; font-weight: 800; letter-spacing: -0.035em; margin-right: auto; min-height: var(--hit); }
  .logo :global(.mark) { width: 28px; height: 28px; }
  .search { margin-right: -12px; }
  main { padding-bottom: calc(var(--nav-height) + 24px); }
  main.recipe { padding-bottom: 24px; }
  .alert { margin: 8px 0; color: var(--accent); font-weight: 600; }
  /* Phone: fixed bottom tabs, at least 72 px plus the bottom inset. */
  .tabs { position: fixed; left: 0; right: 0; bottom: 0; z-index: 5; display: grid; grid-auto-flow: column; grid-auto-columns: minmax(0, 1fr);
    min-height: calc(var(--nav) + env(safe-area-inset-bottom)); padding-bottom: env(safe-area-inset-bottom); background: var(--bg); border-top: 2px solid var(--line); }
  .tabs a { display: grid; grid-template-columns: minmax(0, 1fr); justify-items: center; align-content: center; gap: 4px; min-height: var(--hit); font-size: 0.75rem; line-height: 1rem; font-weight: 700; }
  /* Full labels wrap as text grows; the measured bar reserves their height. */
  .tabs a span { max-width: 100%; padding: 0 2px; text-align: center; overflow-wrap: anywhere; hyphens: auto; }
  .tabs a[aria-current='page'] { color: var(--accent); }
  .tabs a[aria-current='page'] :global(svg) { stroke-width: 2.2; }
  /* The fixed bar never covers the on-screen keyboard. */
  :global(body:has(input:focus, select:focus)) .tabs { display: none; }
  @media (max-width: 16em) {
    .tabs { grid-auto-flow: row; grid-template-columns: repeat(3, minmax(0, 1fr)); }
    .tabs a { padding: 8px 0; }
  }
  @media (min-width: 52.5em) {
    .tabs { position: static; display: flex; gap: 8px; min-height: 0; padding: 0; border: 0; background: none; margin-right: 0; }
    .tabs a { grid-template-columns: none; grid-auto-flow: column; align-items: center; gap: 8px; font-size: 0.9375rem; }
    .tabs a span { max-width: none; overflow: visible; padding: 0; }
    main { padding-bottom: 64px; }
  }
  .resume { width: 100%; text-align: left; border: 0; border-bottom: 2px solid var(--line); border-radius: 0; padding: 8px 0; margin-top: 8px; }
  .resume .grow { flex: 1; display: grid; }
  .resume .time { font-feature-settings: 'tnum' 1; }
  .dot { width: 12px; height: 12px; border-radius: 50%; background: var(--accent); flex: none; }
  .app.covered { visibility: hidden; }
</style>
