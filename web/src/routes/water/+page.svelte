<script lang="ts">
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

<h1>{tr(L, 'water')}</h1>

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
  <label><span class="label">GH (ppm CaCO3)</span><input type="number" min="0" bind:value={gh} oninput={() => (pick = 'custom')} /></label>
  <label><span class="label">KH (ppm CaCO3)</span><input type="number" min="0" bind:value={kh} oninput={() => (pick = 'custom')} /></label>
  <label><span class="label">{tr(L, 'volume')} (l)</span><input type="number" min="0.1" step="0.1" bind:value={liters} /></label>
  <div class="seg" role="group">
    <button aria-pressed={mode === 'conc'} onclick={() => (mode = 'conc')}>{tr(L, 'concentrates')}</button>
    <button aria-pressed={mode === 'direct'} onclick={() => (mode = 'direct')}>{tr(L, 'directSalts')}</button>
  </div>
</section>

<section class="rule out">
  {#if !valid}<p role="alert">{L === 'pl' ? 'Podaj poprawne wartości: GH/KH ≥ 0, litry > 0; suma koncentratów ≤ 1000 ppm.' : 'Enter valid values: GH/KH ≥ 0, litres > 0; concentrate sum ≤ 1000 ppm.'}</p>
  {:else if mode === 'conc'}
    <div><p class="label">{water.concentrates.hardness.name[L]}</p><div class="big">{g(c.hardnessG)}</div><p class="muted">≈ {fmt(c.hardnessG, 1)} ml</p></div>
    <div><p class="label">{water.concentrates.buffer.name[L]}</p><div class="big">{g(c.bufferG)}</div><p class="muted">≈ {fmt(c.bufferG, 1)} ml</p></div>
    <div><p class="label">{tr(L, 'distilled')}</p><div class="big accent">{g(c.distilledG, 0)}</div></div>
  {:else}
    <div><p class="label">MgSO4·7H2O</p><div class="big">{g(d.mgso4G, 3)}</div></div>
    <div><p class="label">NaHCO3</p><div class="big">{g(d.nahco3G, 3)}</div></div>
    <div><p class="label">{tr(L, 'distilled')}</p><div class="big accent">{g(Number(liters) * 1000, 0)}</div></div>
    {#if d.mgso4G < 0.1 || d.nahco3G < 0.1}<p class="warn">{tr(L, 'smallDose')}</p>{/if}
  {/if}
</section>

<section class="rule prep">
  <h2>{tr(L, 'prepare')}</h2>
  <p><strong>{water.concentrates.hardness.name[L]}:</strong> {fmt(saltPerLitre.mgso4, 2)} g MgSO4·7H2O {tr(L, 'perLitre')}</p>
  <p><strong>{water.concentrates.buffer.name[L]}:</strong> {fmt(saltPerLitre.nahco3, 2)} g NaHCO3 {tr(L, 'perLitre')}</p>
  <p class="muted">{tr(L, 'ppmNote')}</p>
</section>

<style>
  h1 { margin: 48px 0 64px; }
  section { padding-top: 16px; margin-top: 48px; }
  h2 { margin-bottom: 24px; }
  .recipes { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 8px; }
  .recipes button { display: grid; gap: 4px; text-align: left; justify-items: start; font-weight: 400; }
  .recipes button[aria-pressed='true'] { background: var(--fg); color: var(--bg); }
  .recipes span:not(.badge) { font-size: 14px; }
  .inputs { display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; align-items: end; }
  .inputs .seg { grid-column: 1 / -1; }
  label { display: grid; gap: 4px; }
  .out { display: grid; grid-template-columns: repeat(3, 1fr); gap: 32px; }
  .accent { color: var(--accent); }
  .muted { color: var(--muted); }
  .warn { grid-column: 1 / -1; color: var(--accent); }
  @media (max-width: 760px) { .inputs, .out { grid-template-columns: 1fr; } }
</style>
