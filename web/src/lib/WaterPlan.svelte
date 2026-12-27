<script lang="ts">
  // One water plan (prepareWater): amounts, dilution in words, scale warnings with the concentrate alternative,
  // ions the salts add and the optional machine comparison. Used by the ad-hoc screen and by profiles.
  import { water, type Lang } from './data';
  import { tr, type Key } from './i18n';
  import { addedIons, addedPpm, advice, machineCheck, measure, prepareWater, saltFormula, DEFAULT_SALTS, type HardnessUnit, type MachineSpec, type PlanInput, type SaltId } from './water';
  import { dilutionText, gText, levelText, machineText, scaleText } from './water-copy';
  let { input, lang: L, unit, scale, spec, onconcentrate }: { input: PlanInput; lang: Lang; unit: HardnessUnit; scale: number; spec: MachineSpec | null; onconcentrate?: () => void } = $props();

  const salts = $derived(input.salts ?? DEFAULT_SALTS);
  const plan = $derived(prepareWater(input));
  const distilledBase = $derived(input.base.kind === 'distilled');
  const saltName = (s: SaltId, axis: 'hardness' | 'buffer') =>
    s === DEFAULT_SALTS[axis] ? water.concentrates[axis].name[L] : `${tr(L, axis === 'hardness' ? 'thenHardness' : 'thenBuffer').replace(/^./, c => c.toUpperCase())} (${saltFormula(s)})`;
  const adv = $derived(plan.status !== 'invalid' && input.method === 'direct' && input.liters ? advice({ base: input.base, target: input.target, liters: input.liters, scale, salts }) : null);
  const added = $derived(plan.status === 'invalid' ? null : addedPpm(plan, input.base, input.liters!));
  const ions = $derived(added ? addedIons(added.gh, added.kh, salts) : null);
  const rows = $derived(plan.status !== 'invalid' && ions ? machineCheck(plan.result, ions, spec) : []);
  const errKey: Record<string, Key> = { ppm: 'errPpm', batch: 'errBatch', concentrate: 'errConcentrate', concentrateFull: 'errConcentrateFull', distilledNotZero: 'errDistilled' };
  const level = (g: number) => measure(g, scale).level;
</script>

{#if plan.status === 'invalid'}
  <div class="kv"><span>{tr(L, 'invalidWater')}</span><span class="t-action">—</span></div>
  <ul class="errs" role="alert">{#each plan.errors as e}<li>{tr(L, errKey[e])}</li>{/each}</ul>
{:else}
  {#if plan.concentrateG}
    {#each (['hardness', 'buffer'] as const) as axis}
      {@const g = plan.concentrateG[axis]}
      <div class="kv"><span>{saltName(salts[axis], axis)}{#if input.concentrates && input.concentrates[axis] !== 1000} <small class="muted">{input.concentrates[axis]} ppm</small>{/if}</span>
        <span><span class="t-action">{gText(g, L, 1)}</span><small class="muted">≈ {gText(g, L, 1).replace(' g', ' ml')}{#if level(g) === 'coarse' || level(g) === 'unmeasurable'} · {levelText(level(g), L)}{/if}</small></span></div>
    {/each}
  {:else if plan.saltG}
    {#each (['hardness', 'buffer'] as const) as axis}
      {@const g = plan.saltG[axis]}
      <div class="kv"><span>{saltFormula(salts[axis])}</span><span><span class="t-action">{gText(g, L, 3)}</span>{#if g > 0}<small class="muted">{levelText(level(g), L)}</small>{/if}</span></div>
    {/each}
  {/if}
  {#if !distilledBase}
    <div class="kv"><span>{tr(L, 'baseWaterLine')}{#if input.base.name} <small class="muted">{input.base.name}</small>{/if}</span><span class="t-action">{gText(plan.baseG, L, 0)}</span></div>
  {/if}
  <div class="kv"><span>{tr(L, 'distilled')}</span><span class="t-action accent">{gText(distilledBase ? plan.baseG + plan.distilledG : plan.distilledG, L, 0)}</span></div>

  {#if plan.dilution}
    <p class="note" role="status">{dilutionText(plan.dilution, input.base, input.target, plan.baseG, plan.distilledG, plan.concentrateG ?? plan.saltG!, L, unit)}</p>
  {/if}

  {#if adv?.offerConcentrate && plan.saltG}
    <div class="warn" role="status">
      {#each (['hardness', 'buffer'] as const) as axis}
        {@const t = scaleText(saltFormula(salts[axis]), plan.saltG[axis], adv.direct[axis], scale, L)}
        {#if t}<p>{t}</p>{/if}
      {/each}
      {#if adv.concentrate}
        <p>{tr(L, 'scaleOffer')} {saltName(salts.hardness, 'hardness')}: {levelText(adv.concentrate.hardness, L)} · {saltName(salts.buffer, 'buffer')}: {levelText(adv.concentrate.buffer, L)}</p>
        {#if onconcentrate}<p><button onclick={onconcentrate}>{tr(L, 'scaleUseConcentrates')}</button></p>{/if}
      {/if}
    </div>
  {/if}

  {#if ions && Object.values(ions).some(v => v > 0)}
    {#if salts.hardness === 'CaCl2_2H2O'}
      <div class="ions"><h3 class="t-caption">{tr(L, 'addedBySalts')}</h3>
        <p>{Object.entries(ions).filter(([, v]) => v > 0).map(([k, v]) => `${k} ${gText(v, L, 1).replace(' g', '')}`).join(' · ')}</p>
        <p class="muted t-caption">{tr(L, 'addedNote')}</p></div>
    {:else}
      <details class="ions"><summary>{tr(L, 'addedBySalts')}</summary>
        <p>{Object.entries(ions).filter(([, v]) => v > 0).map(([k, v]) => `${k} ${gText(v, L, 1).replace(' g', '')}`).join(' · ')}</p>
        <p class="muted t-caption">{tr(L, 'addedNote')}</p></details>
    {/if}
  {/if}

  {#if rows.length}
    <div class="machine"><h3 class="t-caption">{tr(L, 'machineTitle')}</h3>
      {#each rows as r}<p>{machineText(r, L, unit)}</p>{/each}
      <p class="muted t-caption">{tr(L, 'machineCopy')}</p></div>
  {/if}
{/if}

<style>
  .kv small { display: block; font-size: 0.875rem; font-weight: 600; }
  .accent { color: var(--accent); }
  .muted { color: var(--muted); }
  .warn { color: var(--accent); margin-top: 12px; display: grid; gap: 8px; }
  .warn button { color: var(--fg); }
  .note, .ions, .machine { margin-top: 16px; }
  .errs { margin: 8px 0 0; padding-left: 20px; color: var(--accent); }
  h3 { margin: 0 0 4px; }
  summary { cursor: pointer; min-height: 48px; display: flex; align-items: center; }
</style>
