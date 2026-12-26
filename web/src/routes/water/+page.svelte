<script lang="ts">
  import ModuleOff from '#lib/ModuleOff.svelte';
  import { waterRecipes, water } from '#lib/data.ts';
  import { concentrate, direct, validWater, ppmToDh, ppmToGpg, saltPerLitre } from '#lib/water.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt } from '#lib/units.ts';

  const L = $derived(settings.lang);
  // The first recipe in water.json is the default (Holy Water, the app creator's pick).
  let pick = $state(waterRecipes[0].id);
  let gh = $state(waterRecipes[0].gh);
  let kh = $state(waterRecipes[0].kh);
  let liters = $state(1);
  let mode: 'conc' | 'direct' = $state('conc');

  function choose(id: string) {
    pick = id;
    const r = waterRecipes.find((w) => w.id === id);
    if (r) { gh = r.gh; kh = r.kh; }
  }
  // An empty number field binds to null, which Number() would turn into 0.
  const n = (v: unknown) => (v === null || v === undefined || v === '' ? NaN : Number(v));
  const valid = $derived(validWater(n(gh), n(kh), n(liters), String(mode) === 'direct'));
  const cur = $derived(waterRecipes.find((w) => w.id === pick));
  const c = $derived(concentrate(Number(gh), Number(kh), Number(liters)));
  const d = $derived(direct(Number(gh), Number(kh), Number(liters)));
  const hard = (ppm: number) =>
    settings.hardness === 'ppm' ? `${fmt(ppm, 1)} ppm` : settings.hardness === 'dh' ? `${fmt(ppmToDh(ppm), 2)} °dH` : `${fmt(ppmToGpg(ppm), 2)} gpg`;
  const g = (x: number, digits = 1) => `${fmt(x, digits)} g`;
</script>

<h1 class="title">{tr(L, 'water')}</h1>

{#if !settings.water}
  <ModuleOff />
{:else}
<section class="rule">
  <h2>{tr(L, 'recipe')}</h2>
  <div class="recipes">
    {#each waterRecipes as w}
      <button aria-pressed={pick === w.id} onclick={() => choose(w.id)}>
        <strong>{w.name}</strong>
        <span>GH {hard(w.gh)} · KH {hard(w.kh)}</span>
        {#if !w.verified}<span class="badge">{tr(L, 'unverified')}</span>{/if}
      </button>
    {/each}
    <button aria-pressed={pick === 'custom'} onclick={() => (pick = 'custom')}><strong>{tr(L, 'custom')}</strong></button>
  </div>
  {#if cur}<p class="muted">{cur.note[L]}{#if cur.source.author} · {/if}{#if cur.source.url}<a href={cur.source.url} target="_blank" rel="noopener">{cur.source.author} ↗</a>{:else}{cur.source.author}{/if}</p>{/if}
</section>

<section class="rule inputs">
  <label class="kv"><span>GH <small class="muted">ppm CaCO3</small></span><input type="number" inputmode="decimal" min="0" bind:value={gh} oninput={() => (pick = 'custom')} /></label>
  <label class="kv"><span>KH <small class="muted">ppm CaCO3</small></span><input type="number" inputmode="decimal" min="0" bind:value={kh} oninput={() => (pick = 'custom')} /></label>
  <label class="kv"><span>{tr(L, 'volume')} <small class="muted">l</small></span><input type="number" inputmode="decimal" min="0.1" step="0.1" bind:value={liters} /></label>
  <div class="seg" role="group">
    <button aria-pressed={mode === 'conc'} onclick={() => (mode = 'conc')}>{tr(L, 'concentrates')}</button>
    <button aria-pressed={mode === 'direct'} onclick={() => (mode = 'direct')}>{tr(L, 'directSalts')}</button>
  </div>
</section>

<section class="rule out">
  {#if !valid}<p role="alert">{L === 'pl' ? 'Podaj poprawne wartości: GH/KH ≥ 0, litry > 0; suma koncentratów ≤ 1000 ppm.' : 'Enter valid values: GH/KH ≥ 0, litres > 0; concentrate sum ≤ 1000 ppm.'}</p>
  {:else if mode === 'conc'}
    <div class="kv"><span>{water.concentrates.hardness.name[L]}</span><span><span class="t-action">{g(c.hardnessG)}</span><small class="muted">≈ {fmt(c.hardnessG, 1)} ml</small></span></div>
    <div class="kv"><span>{water.concentrates.buffer.name[L]}</span><span><span class="t-action">{g(c.bufferG)}</span><small class="muted">≈ {fmt(c.bufferG, 1)} ml</small></span></div>
    <div class="kv"><span>{tr(L, 'distilled')}</span><span class="t-action accent">{g(c.distilledG, 0)}</span></div>
  {:else}
    <div class="kv"><span>MgSO4·7H2O</span><span class="t-action">{g(d.mgso4G, 3)}</span></div>
    <div class="kv"><span>NaHCO3</span><span class="t-action">{g(d.nahco3G, 3)}</span></div>
    <div class="kv"><span>{tr(L, 'distilled')}</span><span class="t-action accent">{g(Number(liters) * 1000, 0)}</span></div>
    {#if d.mgso4G < 0.1 || d.nahco3G < 0.1}<p role="status" class="warn">{tr(L, 'smallDose')}</p>{/if}
  {/if}
</section>

<section class="rule prep">
  <h2>{tr(L, 'prepare')}</h2>
  <p><strong>{water.concentrates.hardness.name[L]}:</strong> {fmt(saltPerLitre.mgso4, 2)} g MgSO4·7H2O {tr(L, 'perLitre')}</p>
  <p><strong>{water.concentrates.buffer.name[L]}:</strong> {fmt(saltPerLitre.nahco3, 2)} g NaHCO3 {tr(L, 'perLitre')}</p>
  <p class="muted">{tr(L, 'ppmNote')}</p>
</section>

{/if}

<style>
  .title { margin: 12px 0 16px; }
  section { padding-top: 12px; margin-top: 24px; }
  h2 { margin-bottom: 12px; }
  .recipes { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 8px; }
  .recipes button { display: grid; gap: 4px; text-align: left; justify-items: start; font-weight: 400; padding: 12px 16px; }
  .recipes button[aria-pressed='true'] { background: var(--fg); color: var(--bg); }
  .recipes span:not(.badge) { font-size: 0.875rem; }
  .inputs { display: grid; grid-template-columns: minmax(0, 1fr); }
  .inputs .seg { margin-top: 16px; }
  .inputs input { width: 7em; max-width: 50%; text-align: right; } /* large text: the field shrinks, the page never scrolls sideways */
  .kv small { display: block; font-size: 0.875rem; font-weight: 600; }
  .out { display: grid; }
  .accent { color: var(--accent); }
  .muted { color: var(--muted); }
  .warn { color: var(--accent); margin-top: 12px; }
</style>
