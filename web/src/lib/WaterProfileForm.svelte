<script lang="ts">
  // Water profile editor (WATER-001/002/003): Name, Base water and Target first; method, salts, concentrates, batch and notes after.
  import type { Lang } from './data';
  import { tr, type Key } from './i18n';
  import { BUFFER_SALTS, HARDNESS_SALTS, ionsToPpm, labelIons, type BaseKind, type HardnessUnit, type SaltId, type Source } from './water';
  import { editProfile, waterProfileErrors, type WaterProfile } from './waterProfiles';
  import { saveWaterEntry } from './swiss.svelte';
  import PpmField from './PpmField.svelte';
  import WaterPlan from './WaterPlan.svelte';
  import { settings } from './settings.svelte';
  let { profile, base, lang: L, unit, onsaved, oncancel }: { profile: WaterProfile; base: WaterProfile | null; lang: Lang; unit: HardnessUnit; onsaved: (id: string) => void; oncancel: () => void } = $props();

  // The form edits a plain copy; the stored profile changes only through saveWaterEntry.
  const start = (): WaterProfile => JSON.parse(JSON.stringify(profile));
  let d = $state(start());
  let fraction = $state(d.blend?.fractionBase == null ? '' : String(Math.round(d.blend.fractionBase * 1000) / 10));
  let stale = $state(false);
  const KINDS: [BaseKind, Key][] = [['distilled', 'kindDistilled'], ['ro', 'kindRo'], ['filtered', 'kindFiltered'], ['bottled', 'kindBottled'], ['custom', 'kindCustom']];
  const SALT_KEY: Record<SaltId, Key> = { MgSO4_7H2O: 'saltEpsom', CaCl2_2H2O: 'saltCaCl2', NaHCO3: 'saltSoda', KHCO3: 'saltKhco3' };
  const ERR: Record<string, Key> = { name: 'errName', ppm: 'errPpm', distilledNotZero: 'errDistilled', batch: 'errBatch', concentrate: 'errConcentrate',
    concentrateFull: 'errConcentrateFull', blendMissing: 'errBlend', blendUnexpected: 'errBlend', fraction: 'errFraction' };

  function setKind(src: Source, kind: BaseKind) {
    src.kind = kind;
    if (kind === 'distilled') { src.gh = 0; src.kh = 0; delete src.basis; delete src.name; }
  }
  /** The profile as stored: empty optional fields left out, blend only with method blend. */
  function cleaned(): WaterProfile {
    const p: WaterProfile = JSON.parse(JSON.stringify(d));
    const tidy = (s: Source) => { if (!s.name?.trim()) delete s.name; else s.name = s.name.trim(); if (s.tds == null) delete s.tds; if (!s.basis) delete s.basis; };
    tidy(p.base);
    if (!p.notes?.trim()) delete p.notes;
    p.name = p.name.trim() || p.name;
    if (p.method === 'blend') {
      const f = fraction.trim() === '' ? null : Number(fraction.replace(',', '.')) / 100;
      p.blend = { with: p.blend?.with ?? { kind: 'distilled', gh: 0, kh: 0 }, fractionBase: f };
      tidy(p.blend.with);
    } else delete p.blend;
    return p;
  }
  const check = $derived(waterProfileErrors(cleaned()));
  async function save() {
    const next = cleaned();
    if (check.layer) return;
    const now = Date.now();
    const out = base ? editProfile(base, next, now) : { ...next, createdAt: now, updatedAt: now };
    if (base && out === base) { onsaved(base.id); return; }
    stale = !(await saveWaterEntry(out, base));
    if (!stale) onsaved(out.id);
  }

  // Label input (bottled water): ions in mg/l → GH/KH, stored as ppm with basis label.
  let ca = $state(''), mg = $state(''), hco3 = $state(''), co3 = $state('');
  const ions = $derived(labelIons({ Ca: ca, Mg: mg, HCO3: hco3, CO3: co3 }));
  // An empty form is no label: nothing to apply.
  const fromLabel = $derived(Object.keys(ions).length ? ionsToPpm(ions) : { status: 'invalid' as const });
  function applyLabel() {
    if (fromLabel.status !== 'ok') return;
    d.base.gh = Math.round(fromLabel.gh * 100) / 100; d.base.kh = Math.round(fromLabel.kh * 100) / 100; d.base.basis = 'label';
  }
  function ensureBlend() { if (!d.blend) d.blend = { with: { kind: 'distilled', gh: 0, kh: 0 }, fractionBase: null }; }
</script>

<section class="rule form">
  <h2>{base ? tr(L, 'waterEdit') : tr(L, 'waterNew')}</h2>
  <label class="kv"><span>{tr(L, 'waterName')}</span><input type="text" bind:value={d.name} /></label>

  <h3>{tr(L, 'waterBase')}</h3>
  <label class="kv"><span>{tr(L, 'waterBase')}</span>
    <select value={d.base.kind} onchange={e => setKind(d.base, e.currentTarget.value as BaseKind)}>
      {#each KINDS as [k, key]}<option value={k}>{tr(L, key)}</option>{/each}
    </select></label>
  {#if d.base.kind !== 'distilled'}
    {#if d.base.kind === 'ro'}<p class="muted note">{tr(L, 'roNote')}</p>{/if}
    <label class="kv"><span>{tr(L, 'baseBrand')}</span><input type="text" value={d.base.name ?? ''} oninput={e => (d.base.name = e.currentTarget.value)} /></label>
    <PpmField label={tr(L, 'ghName')} bind:value={d.base.gh} {unit} />
    <PpmField label={tr(L, 'khName')} bind:value={d.base.kh} {unit} />
    <label class="kv"><span>{tr(L, 'basisLabel')}</span>
      <select value={d.base.basis ?? ''} onchange={e => (d.base.basis = (e.currentTarget.value || null) as Source['basis'])}>
        <option value="">{tr(L, 'basisNone')}</option><option value="measured">{tr(L, 'basisMeasured')}</option>
        <option value="label">{tr(L, 'basisLabelValue')}</option><option value="estimate">{tr(L, 'basisEstimate')}</option>
      </select></label>
    {#if d.base.basis === 'label' || d.base.basis === 'estimate'}<p class="muted note">{tr(L, 'basisNote')}</p>{/if}
    <label class="kv"><span>{tr(L, 'tdsLabel')}</span><input type="text" inputmode="decimal" value={d.base.tds ?? ''}
      oninput={e => { const v = e.currentTarget.value.trim(); d.base.tds = v === '' ? null : Number(v.replace(',', '.')); }} /></label>
    <p class="muted note">{tr(L, 'tdsNote')}</p>
    <details open={d.base.kind === 'bottled'}><summary>{tr(L, 'ionsTitle')}</summary>
      <div class="ions">
        <label class="kv"><span>Ca²⁺ <small class="muted">mg/l</small></span><input type="text" inputmode="decimal" bind:value={ca} /></label>
        <label class="kv"><span>Mg²⁺ <small class="muted">mg/l</small></span><input type="text" inputmode="decimal" bind:value={mg} /></label>
        <label class="kv"><span>HCO₃⁻ <small class="muted">mg/l</small></span><input type="text" inputmode="decimal" bind:value={hco3} /></label>
        <label class="kv"><span>CO₃²⁻ <small class="muted">mg/l</small></span><input type="text" inputmode="decimal" bind:value={co3} /></label>
        {#if fromLabel.status === 'ok'}<p>GH {Math.round(fromLabel.gh * 10) / 10} · KH {Math.round(fromLabel.kh * 10) / 10} ppm CaCO3</p>
          <p><button onclick={applyLabel}>{tr(L, 'ionsApply')}</button></p>
        {:else}<p class="warn">{tr(L, 'ionsInvalid')}</p>{/if}
      </div>
    </details>
  {/if}

  <h3>{tr(L, 'waterTarget')}</h3>
  <PpmField label={tr(L, 'ghName')} bind:value={d.target.gh} {unit} />
  <PpmField label={tr(L, 'khName')} bind:value={d.target.kh} {unit} />

  <h3>{tr(L, 'waterMethod')}</h3>
  <div class="seg" role="group" aria-label={tr(L, 'waterMethod')}>
    <button aria-pressed={d.method === 'concentrate'} onclick={() => (d.method = 'concentrate')}>{tr(L, 'concentrates')}</button>
    <button aria-pressed={d.method === 'direct'} onclick={() => (d.method = 'direct')}>{tr(L, 'directSalts')}</button>
    <button aria-pressed={d.method === 'blend'} onclick={() => { d.method = 'blend'; ensureBlend(); }}>{tr(L, 'waterBlend')}</button>
  </div>
  {#if d.method === 'blend' && d.blend}
    <label class="kv"><span>{tr(L, 'blendWith')}</span>
      <select value={d.blend.with.kind} onchange={e => setKind(d.blend!.with, e.currentTarget.value as BaseKind)}>
        {#each KINDS as [k, key]}<option value={k}>{tr(L, key)}</option>{/each}
      </select></label>
    {#if d.blend.with.kind !== 'distilled'}
      <PpmField label={'B · ' + tr(L, 'ghName')} bind:value={d.blend.with.gh} {unit} />
      <PpmField label={'B · ' + tr(L, 'khName')} bind:value={d.blend.with.kh} {unit} />
    {/if}
    <label class="kv"><span>{tr(L, 'blendShare')} <small class="muted">{tr(L, 'blendSolve')}: —</small></span><input type="text" inputmode="decimal" bind:value={fraction} /></label>
  {:else}
    <h3>{tr(L, 'waterSalts')}</h3>
    <label class="kv"><span>{tr(L, 'ghName')}</span><select bind:value={d.salts.hardness}>{#each HARDNESS_SALTS as s}<option value={s}>{tr(L, SALT_KEY[s])}</option>{/each}</select></label>
    <p class="muted note">{tr(L, d.salts.hardness === 'CaCl2_2H2O' ? 'cacl2Note' : 'epsomNote')}</p>
    <label class="kv"><span>{tr(L, 'khName')}</span><select bind:value={d.salts.buffer}>{#each BUFFER_SALTS as s}<option value={s}>{tr(L, SALT_KEY[s])}</option>{/each}</select></label>
    {#if d.method === 'concentrate'}
      <details><summary>{tr(L, 'waterStrength')}</summary>
        <label class="kv"><span>{tr(L, 'ghName')}</span><input type="number" inputmode="decimal" min="100" max="10000" bind:value={d.concentrates.hardness} /></label>
        <label class="kv"><span>{tr(L, 'khName')}</span><input type="number" inputmode="decimal" min="100" max="10000" bind:value={d.concentrates.buffer} /></label>
      </details>
    {/if}
  {/if}
  <label class="kv"><span>{tr(L, 'waterBatch')} <small class="muted">l</small></span><input type="number" inputmode="decimal" min="0.05" max="100" step="0.05" bind:value={d.liters} /></label>
  <label class="kv notes"><span>{tr(L, 'waterNotes')}</span><textarea rows="2" value={d.notes ?? ''} oninput={e => (d.notes = e.currentTarget.value)}></textarea></label>

  {#if check.layer === 'semantic'}<ul class="errs" role="alert">{#each [...new Set(check.errors.map(e => ERR[e]))] as k}<li>{tr(L, k)}</li>{/each}</ul>
  {:else if check.layer === 'schema'}<p class="errs" role="alert">{tr(L, 'invalidWater')}</p>
  {:else if d.method !== 'blend'}
    <div class="preview"><WaterPlan input={{ base: d.base, target: d.target, method: d.method, liters: d.liters, concentrates: d.concentrates, salts: d.salts }} lang={L} {unit} scale={settings.waterScale} spec={settings.machineSpec} /></div>
  {/if}
  {#if stale}<p class="errs" role="alert">{tr(L, 'waterStale')}</p>{/if}
  <div class="actions">
    <button class="primary" disabled={!!check.layer || stale} onclick={save}>{tr(L, 'waterSave')}</button>
    <button onclick={oncancel}>{tr(L, 'waterCancel')}</button>
  </div>
</section>

<style>
  .form { display: grid; grid-template-columns: minmax(0, 1fr); padding-top: 12px; margin-top: 24px; }
  h3 { margin: 24px 0 8px; }
  .form input, .form select { max-width: 60%; min-width: 0; }
  .form select { width: 60%; text-overflow: ellipsis; }
  .form :global(.kv) { min-width: 0; }
  .form input[type='number'], .form input[inputmode='decimal'] { width: 7em; text-align: right; }
  .notes textarea { width: 60%; font: inherit; }
  .kv small { display: block; font-size: 0.875rem; font-weight: 600; }
  .muted { color: var(--muted); }
  .note { margin: 4px 0 8px; }
  .warn, .errs { color: var(--accent); }
  .errs { margin: 16px 0 0; padding-left: 20px; }
  .seg { margin: 8px 0 16px; flex-wrap: wrap; }
  .ions { display: grid; }
  summary { cursor: pointer; min-height: 48px; display: flex; align-items: center; }
  .preview { margin-top: 16px; display: grid; }
  .actions { display: flex; gap: 8px; margin-top: 24px; flex-wrap: wrap; }
</style>
