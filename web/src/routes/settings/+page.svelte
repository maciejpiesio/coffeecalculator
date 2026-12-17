<script lang="ts">
  import { grinders } from '#lib/data.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  const L = $derived(settings.lang);
</script>

<h1>{tr(L, 'settings')}</h1>
<section class="rule">
  <div class="row hair"><span class="label">{tr(L, 'language')}</span>
    <div class="seg"><button aria-pressed={settings.lang === 'pl'} onclick={() => (settings.lang = 'pl')}>Polski</button><button aria-pressed={settings.lang === 'en'} onclick={() => (settings.lang = 'en')}>English</button></div></div>
  <div class="row hair"><span class="label">{tr(L, 'units')}</span>
    <div class="seg"><button aria-pressed={settings.units === 'metric'} onclick={() => (settings.units = 'metric')}>{tr(L, 'metric')}</button><button aria-pressed={settings.units === 'imperial'} onclick={() => (settings.units = 'imperial')}>{tr(L, 'imperial')}</button></div></div>
  <div class="row hair"><span class="label">{tr(L, 'hardnessUnit')}</span>
    <div class="seg">{#each ['ppm', 'dh', 'gpg'] as const as h}<button aria-pressed={settings.hardness === h} onclick={() => (settings.hardness = h)}>{h === 'dh' ? '°dH' : h}</button>{/each}</div></div>
  <div class="row hair"><span class="label">{tr(L, 'grinder')}</span>
    <select bind:value={settings.grinder}>{#each grinders as g}<option value={g.id}>{g.name}</option>{/each}</select></div>
</section>

<style>
  h1 { margin: 48px 0 64px; }
  section { padding-top: 16px; }
  .row { display: grid; grid-template-columns: 4fr 8fr; align-items: center; gap: 24px; padding: 16px 0; }
  @media (max-width: 640px) { .row { grid-template-columns: 1fr; gap: 8px; } }
</style>
