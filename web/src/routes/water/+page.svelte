<script lang="ts">
  import ModuleOff from '#lib/ModuleOff.svelte';
  import PpmField from '#lib/PpmField.svelte';
  import WaterPlan from '#lib/WaterPlan.svelte';
  import WaterProfileForm from '#lib/WaterProfileForm.svelte';
  import { waterRecipes, water } from '#lib/data.ts';
  import { blendFor, concentrateSalt, measure, minConcentrateL, saltFormula, DEFAULT_CONCENTRATES, DEFAULT_SALTS, type Hardness } from '#lib/water.ts';
  import { archiveProfile, duplicateProfile, newWaterId, pickable, planProfile, profileFromBuiltin, waterList, type WaterProfile } from '#lib/waterProfiles.ts';
  import { waters, saveWaterEntry } from '#lib/swiss.svelte.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr, type Key } from '#lib/i18n.ts';
  import { blendText, gText, hardText, levelText } from '#lib/water-copy.ts';

  const L = $derived(settings.lang);
  const U = $derived(settings.hardness);
  const list = $derived(waterList(waters.list));
  // The remembered pick: a built-in or an active profile; unknown or archived ids fall back to the first built-in (Holy Water).
  const initial = pickable(settings.waterProfile, waters.list) ?? waterRecipes[0].id;
  let pick = $state(initial);
  const builtin = $derived(waterRecipes.find(w => w.id === pick));
  const profile = $derived(waters.list.find(p => p.id === pick && !p.archived) ?? null);
  // A profile that went away (archived in another tab) falls back to the first built-in.
  $effect(() => { if (pick !== 'custom' && !pickable(pick, waters.list)) choose(waterRecipes[0].id); });

  const first = waterRecipes.find(w => w.id === initial) ?? waterRecipes[0];
  let gh: number | null = $state(first.gh);
  let kh: number | null = $state(first.kh);
  let liters: number | null = $state(1);
  let mode: 'concentrate' | 'direct' = $state('concentrate');

  function choose(id: string) {
    pick = id;
    settings.waterProfile = id === 'custom' || id === waterRecipes[0].id ? null : id;
    const r = waterRecipes.find(w => w.id === id);
    if (r) { gh = r.gh; kh = r.kh; }
  }
  const n = (v: unknown) => (v === null || v === undefined || v === '' ? NaN : Number(v));
  const adhoc = $derived({ base: { kind: 'distilled' as const, gh: 0, kh: 0 }, target: { gh: n(gh), kh: n(kh) }, method: mode, liters: n(liters) });

  // Editor: a draft and the stored copy it started from (null: a new profile).
  let editing: { draft: WaterProfile; base: WaterProfile | null } | null = $state(null);
  const now = () => Date.now();
  function saveAs() {
    const id = newWaterId();
    const draft = builtin ? profileFromBuiltin(builtin.id, id, now(), L)!
      : { id, name: '', revision: 1, createdAt: now(), updatedAt: now(), base: { kind: 'distilled' as const, gh: 0, kh: 0 }, target: { gh: n(gh), kh: n(kh) },
        method: mode, salts: { ...DEFAULT_SALTS }, concentrates: { ...DEFAULT_CONCENTRATES }, liters: n(liters) || 1 };
    editing = { draft, base: null };
  }
  const duplicate = (p: WaterProfile) => (editing = { draft: duplicateProfile($state.snapshot(p) as WaterProfile, newWaterId(), now(), L), base: null });
  const edit = (p: WaterProfile) => (editing = { draft: $state.snapshot(p) as WaterProfile, base: $state.snapshot(p) as WaterProfile });
  async function archive(p: WaterProfile, flag: boolean) {
    const base = $state.snapshot(p) as WaterProfile;
    if (await saveWaterEntry(archiveProfile(base, flag, now()), base)) { if (flag && pick === p.id) choose(waterRecipes[0].id); }
  }
  function saved(id: string) { editing = null; choose(id); }

  const planned = $derived(profile ? planProfile(profile) : null);
  const KIND: Record<string, Key> = { distilled: 'kindDistilled', ro: 'kindRo', filtered: 'kindFiltered', bottled: 'kindBottled', custom: 'kindCustom' };
  const BASIS: Record<string, Key> = { measured: 'basisMeasured', label: 'basisLabelValue', estimate: 'basisEstimate' };
  const pair = (h: Hardness) => `GH ${hardText(h.gh, U, L)} · KH ${hardText(h.kh, U, L)}`;

  // Bottles: salt per bottle, graded on the user's scale.
  const salts = $derived(profile?.salts ?? DEFAULT_SALTS);
  const strength = $derived(profile?.concentrates ?? DEFAULT_CONCENTRATES);

  // Ad-hoc blend calculator: A and B, the target is the screen's current GH/KH.
  let a: Hardness = $state({ gh: 150, kh: 120 }), b: Hardness = $state({ gh: 0, kh: 0 });
  const blendTarget = $derived(profile ? profile.target : { gh: n(gh), kh: n(kh) });
  const blendLiters = $derived(profile?.liters ?? n(liters));
  const blendOk = $derived([a.gh, a.kh, b.gh, b.kh, blendTarget.gh, blendTarget.kh].every(x => Number.isFinite(x) && x >= 0) && blendLiters >= 0.05 && blendLiters <= 100);
  const solved = $derived(blendOk ? blendFor(a, b, blendTarget, blendLiters) : null);
</script>

<h1 class="title">{tr(L, 'water')}</h1>
{#if settings.water}<p class="muted t-caption">{tr(L, 'waterPotability')}</p>{/if}

{#if !settings.water}
  <ModuleOff />
{:else if editing}
  <WaterProfileForm profile={editing.draft} base={editing.base} lang={L} unit={U} onsaved={saved} oncancel={() => (editing = null)} />
{:else}
<section class="rule">
  <h2>{tr(L, 'recipe')}</h2>
  <div class="recipes">
    {#each list.builtins as w}
      <button aria-pressed={pick === w.id} onclick={() => choose(w.id)}>
        <strong>{w.name}</strong>
        <span>{pair(w)}</span>
        {#if !w.verified}<span class="badge">{tr(L, 'unverified')}</span>{/if}
      </button>
    {/each}
    {#each list.active as p (p.id)}
      <button aria-pressed={pick === p.id} onclick={() => choose(p.id)}>
        <strong>{p.name}</strong>
        <span>{pair(p.target)}</span>
        <span class="t-caption">{tr(L, KIND[p.base.kind])}</span>
      </button>
    {/each}
    <button aria-pressed={pick === 'custom'} onclick={() => choose('custom')}><strong>{tr(L, 'custom')}</strong></button>
  </div>
  {#if builtin}<p class="muted">{builtin.note[L]}{#if builtin.source.author} · {/if}{#if builtin.source.url}<a href={builtin.source.url} target="_blank" rel="noopener">{builtin.source.author} ↗</a>{:else}{builtin.source.author}{/if}</p>{/if}
  <div class="actions">
    {#if profile}
      <button onclick={() => edit(profile)}>{tr(L, 'waterEdit')}</button>
      <button onclick={() => duplicate(profile)}>{tr(L, 'waterDuplicate')}</button>
      <button onclick={() => archive(profile, true)}>{tr(L, 'waterArchive')}</button>
    {:else}
      <button onclick={saveAs}>{tr(L, builtin ? 'waterDuplicate' : 'waterSaveAs')}</button>
    {/if}
  </div>
  {#if builtin}<p class="muted t-caption">{tr(L, 'waterEditBuiltin')}</p>{/if}
</section>

{#if profile && planned}
  <section class="rule inputs">
    <div class="kv"><span>{tr(L, 'waterBase')}</span><span>{tr(L, KIND[profile.base.kind])}{#if profile.base.name} · {profile.base.name}{/if}</span></div>
    {#if profile.base.kind !== 'distilled'}
      <div class="kv"><span>{pair(profile.base)}</span><span class="t-caption">{profile.base.basis ? tr(L, BASIS[profile.base.basis]) : tr(L, 'basisNone')}</span></div>
      {#if profile.base.tds != null}<div class="kv"><span>{tr(L, 'tdsLabel')}</span><span>{profile.base.tds}</span></div>{/if}
    {/if}
    <div class="kv"><span>{tr(L, 'waterTarget')}</span><span>{pair(profile.target)}</span></div>
    <div class="kv"><span>{tr(L, 'waterBatch')}</span><span>{profile.liters} l</span></div>
    {#if profile.notes}<p class="muted">{profile.notes}</p>{/if}
  </section>
  <section class="rule out">
    {#if planned.kind === 'salts'}
      <WaterPlan input={{ base: profile.base, target: profile.target, method: profile.method === 'direct' ? 'direct' : 'concentrate', liters: profile.liters, concentrates: profile.concentrates, salts: profile.salts }}
        lang={L} unit={U} scale={settings.waterScale} spec={settings.machineSpec} />
    {:else}
      {@const r = planned.blend}
      <div class="kv"><span>A · {tr(L, 'waterBase')}</span><span class="t-action">{gText(r.aG, L, profile.liters < 1 ? 1 : 0)}</span></div>
      <div class="kv"><span>B · {tr(L, KIND[profile.blend!.with.kind])}</span><span class="t-action">{gText(r.bG, L, profile.liters < 1 ? 1 : 0)}</span></div>
      <p class="muted t-caption">{tr(L, 'blendWeighing')}</p>
      <div class="kv"><span>{tr(L, 'blendResult')}</span><span>{pair(r)}</span></div>
      {#if 'status' in r}{@const t = blendText(r, profile.target, L, U)}{#if t}<p class="warn" role="status">{t}</p>{/if}{/if}
    {/if}
  </section>
{:else}
  <section class="rule inputs">
    <PpmField label={tr(L, 'ghName')} bind:value={gh} unit={U} onedit={() => (pick = 'custom')} />
    <PpmField label={tr(L, 'khName')} bind:value={kh} unit={U} onedit={() => (pick = 'custom')} />
    <label class="kv"><span>{tr(L, 'volume')} <small class="muted">l</small></span><input type="number" inputmode="decimal" min="0.05" step="0.1" bind:value={liters} /></label>
    <div class="seg" role="group">
      <button aria-pressed={mode === 'concentrate'} onclick={() => (mode = 'concentrate')}>{tr(L, 'concentrates')}</button>
      <button aria-pressed={mode === 'direct'} onclick={() => (mode = 'direct')}>{tr(L, 'directSalts')}</button>
    </div>
  </section>
  <section class="rule out">
    <WaterPlan input={adhoc} lang={L} unit={U} scale={settings.waterScale} spec={settings.machineSpec} onconcentrate={() => (mode = 'concentrate')} />
  </section>
{/if}

{#if !profile || profile.method !== 'blend'}
<section class="rule prep">
  <h2>{tr(L, 'prepare')}</h2>
  {#each (['hardness', 'buffer'] as const) as axis}
    {@const g = concentrateSalt(salts[axis], strength[axis], 1)}
    {@const m = measure(g, settings.waterScale)}
    <p><strong>{water.concentrates[axis].name[L].split(' (')[0]}:</strong> {gText(g, L, 2)} {saltFormula(salts[axis])} {tr(L, 'perLitre')}{#if strength[axis] !== 1000} · {strength[axis]} ppm{/if}
      {#if m.level !== 'ok'}<span class="warn"> · {levelText(m.level, L)} · {tr(L, 'scaleMinBottle').replace('{l}', String(minConcentrateL(salts[axis], strength[axis], settings.waterScale)).replace('.', L === 'pl' ? ',' : '.'))}</span>{/if}</p>
  {/each}
  <p>{tr(L, 'bottlePerSalt')}</p>
  <p class="muted">{tr(L, 'waterMassModel')}</p>
  <p>{tr(L, 'neverPremix')}</p>
  <p class="muted">{tr(L, 'thenBuffer').replace(/^./, c => c.toUpperCase())}: {tr(L, 'bufferBottle')}</p>
  {#if salts.hardness === 'CaCl2_2H2O'}<p class="muted">{tr(L, 'cacl2Note')}</p>{/if}
  <p class="muted">{tr(L, 'ppmNote')}</p>
</section>
{/if}

<details class="rule more">
  <summary><h2>{tr(L, 'waterBlend')}</h2></summary>
  <div class="inputs">
    <PpmField label={'A · ' + tr(L, 'ghName')} bind:value={a.gh} unit={U} />
    <PpmField label={'A · ' + tr(L, 'khName')} bind:value={a.kh} unit={U} />
    <PpmField label={'B · ' + tr(L, 'ghName')} bind:value={b.gh} unit={U} />
    <PpmField label={'B · ' + tr(L, 'khName')} bind:value={b.kh} unit={U} />
    <div class="kv"><span>{tr(L, 'waterTarget')}</span><span>{blendOk ? pair(blendTarget) : '—'}</span></div>
  </div>
  {#if solved}
    <div class="kv"><span>A</span><span class="t-action">{gText(solved.aG, L, blendLiters < 1 ? 1 : 0)}</span></div>
    <div class="kv"><span>B</span><span class="t-action">{gText(solved.bG, L, blendLiters < 1 ? 1 : 0)}</span></div>
    <p class="muted t-caption">{tr(L, 'blendWeighing')}</p>
    <div class="kv"><span>{tr(L, 'blendResult')}</span><span>{pair(solved)}</span></div>
    {@const t = blendText(solved, blendTarget, L, U)}
    {#if t}<p class="warn" role="status">{t}</p>{/if}
  {:else}<p>—</p>{/if}
</details>

{#if list.archived.length}
<details class="rule more">
  <summary><h2>{tr(L, 'waterArchived')}</h2></summary>
  {#each list.archived as p (p.id)}
    <div class="kv"><span>{p.name} <small class="muted">{pair(p.target)}</small></span><span><button onclick={() => archive(p, false)}>{tr(L, 'waterRestore')}</button></span></div>
  {/each}
</details>
{/if}

<p class="muted machine-copy">{tr(L, 'machineCopy')}</p>
{/if}

<style>
  .title { margin: 12px 0 16px; }
  section, details.more { padding-top: 12px; margin-top: 24px; }
  h2 { margin-bottom: 12px; }
  .recipes { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 8px; }
  .recipes button { display: grid; gap: 4px; text-align: left; justify-items: start; font-weight: 400; padding: 12px 16px; }
  .recipes button[aria-pressed='true'] { background: var(--fg); color: var(--bg); }
  .recipes span:not(.badge) { font-size: 0.875rem; }
  .actions { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 16px; }
  .inputs { display: grid; grid-template-columns: minmax(0, 1fr); }
  .inputs .seg { margin-top: 16px; }
  .inputs input { width: 7em; min-width: 0; flex: 0 1 7em; max-width: 50%; text-align: right; } /* large text: the field shrinks, the page never scrolls sideways */
  .kv small { display: block; font-size: 0.875rem; font-weight: 600; }
  .out { display: grid; grid-template-columns: minmax(0, 1fr); }
  .muted { color: var(--muted); }
  .warn { color: var(--accent); margin-top: 12px; }
  summary { cursor: pointer; list-style: none; min-height: 48px; display: flex; align-items: center; }
  summary h2 { margin: 0; }
  summary::-webkit-details-marker { display: none; }
  .more[open] summary { margin-bottom: 12px; }
  .machine-copy { margin-top: 32px; }
  .prep { display: grid; gap: 8px; }
  .prep p { margin: 0; }
</style>
