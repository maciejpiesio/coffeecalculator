<script lang="ts">
  import { asset } from '$app/paths';
  import { grinders, methods } from '#lib/data.ts';
  import MethodIcon from '#lib/MethodIcon.svelte';
  import { community, refreshCommunity } from '#lib/community.svelte.ts';
  const fmtDate = (t: number) => (t ? new Date(t).toLocaleString(settings.lang) : '—');
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  const L = $derived(settings.lang);
  const toggle = (id: string, shown: boolean) =>
    (settings.hidden = shown ? settings.hidden.filter((x) => x !== id) : [...settings.hidden, id]);
</script>

<h1 class="title">{tr(L, 'settings')}</h1>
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

<section class="rule methods">
  <h2>{tr(L, 'community')}</h2>
  <p class="muted">{tr(L, 'communityHint')}</p>
  <label class="m hair">
    <span></span><span>{tr(L, 'communityOn')}</span>
    <input type="checkbox" checked={settings.community} onchange={(e) => { settings.community = e.currentTarget.checked; void refreshCommunity(true); }} />
  </label>
  {#if settings.community}
    <p class="status">
      <button onclick={() => refreshCommunity(true)} disabled={community.loading}>{tr(L, 'refresh')}</button>
      <span class="muted">{community.loading ? '…' : tr(L, 'communityCount') + community.list.length + ' · ' + fmtDate(community.at)}</span>
      {#if community.error}<span role="alert">{tr(L, 'communityError')}</span>{/if}
    </p>
  {/if}
</section>

<section class="rule methods">
  <h2>{tr(L, 'methods')}</h2>
  <p class="muted">{tr(L, 'methodsHint')}</p>
  <button class="all" onclick={() => (settings.hidden = settings.hidden.length ? [] : methods.map((m) => m.id))}>{tr(L, settings.hidden.length ? 'showAll' : 'hideAll')}</button>
  {#each methods as m}
    <label class="m hair">
      <MethodIcon d={m.icon} />
      <span>{m.name[L]}</span>
      <input type="checkbox" checked={!settings.hidden.includes(m.id)} onchange={(e) => toggle(m.id, e.currentTarget.checked)} />
    </label>
  {/each}
</section>

<section class="rule methods">
  <h2>{tr(L, 'licenses')}</h2>
  <p><a class="lic" href={asset('licenses/inter-ofl.txt')} target="_blank" rel="noopener">{tr(L, 'fontLicense')} ↗</a></p>
</section>

<style>
  .title { margin: 12px 0 16px; }
  section { padding-top: 12px; }
  .lic { display: inline-flex; align-items: center; min-height: var(--hit); font-weight: 600; }
  .row { display: grid; grid-template-columns: 4fr 8fr; align-items: center; gap: 24px; padding: 16px 0; }
  .methods { margin-top: 24px; }
  .muted { color: var(--muted); }
  .all { margin-bottom: 16px; }
  .status { display: flex; gap: 16px; align-items: center; flex-wrap: wrap; margin-top: 16px; }
  .m { display: grid; grid-template-columns: 28px 1fr auto; align-items: center; gap: 12px; min-height: var(--row); cursor: pointer; font-size: 1.125rem; font-weight: 700; }
  .m input { width: 22px; height: 22px; min-height: 0; padding: 0; accent-color: var(--accent); }
  @media (max-width: 640px) { .row { grid-template-columns: 1fr; gap: 8px; } }
</style>
