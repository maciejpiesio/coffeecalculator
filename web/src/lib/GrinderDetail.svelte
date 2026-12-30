<script lang="ts">
  // One physical grinder (Grinder Lab, GRIND-003): name, burrs, notes, the model's notation and estimate, append-only calibration.
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { grinders } from '#lib/data.ts';
  import { tr, trf } from '#lib/i18n.ts';
  import { settings, toggleGrinder } from '#lib/settings.svelte.ts';
  import { myGrinders, saveGrinderEntry, removeGrinderEntry } from '#lib/swiss.svelte.ts';
  import { archive, current, edit, label, maxStep, mechanism, newInstance, notationOnly, parseSetting, readingUm, recalibrate, validGrinderInstance, type GrinderInstance, type Point } from '#lib/grinder.ts';
  import { estimateText, modelEstimate, showName, sourceText, unitAfter } from '#lib/grinder-copy.ts';
  import SettingControl from '#lib/SettingControl.svelte';
  let { id }: { id: string } = $props();
  const L = $derived(settings.lang);
  const x = $derived(myGrinders.list.find(i => i.id === id) ?? null);
  const model = $derived(grinders.find(g => g.id === (x?.model ?? newModel)) ?? null);
  const href = (q: string) => resolve('/settings') + '?s=grinders' + q;

  // New grinder: a model and a name; the first one of a model takes the model's older journal entries (legacy).
  let newModel = $state(settings.grinder && grinders.some(g => g.id === settings.grinder) ? settings.grinder : 'c40');
  let newName = $state('');
  async function create() {
    const g = grinders.find(m => m.id === newModel);
    if (!g) return;
    const legacy = !myGrinders.list.some(i => i.model === g.id && i.legacy);
    const made = newInstance(g.id, newName.trim() || g.name, Date.now(), undefined, legacy);
    if (await saveGrinderEntry(made, null)) { toggleGrinder(made.id, true); void goto(href('&g=' + made.id), { replaceState: true }); }
  }

  // Edits start from the copy shown; a stale copy (another tab saved first) is refused by the store.
  let name = $state(''), burrs = $state(''), notes = $state(''), loaded = $state('');
  $effect(() => { if (x && loaded !== x.id + ':' + x.revision) { name = x.name; burrs = x.burrs ?? ''; notes = x.notes ?? ''; loaded = x.id + ':' + x.revision; resetCal(x); } });
  let message = $state('');
  async function write(next: GrinderInstance, base: GrinderInstance) {
    message = '';
    if (next === base) return;
    if (!validGrinderInstance(next)) { message = tr(L, 'grinderInvalid'); return; }
    if (!(await saveGrinderEntry($state.snapshot(next) as GrinderInstance, $state.snapshot(base) as GrinderInstance))) message = tr(L, 'grinderStale');
  }
  const saveFields = () => x && write(edit(x, { name: name.trim() || x.name, burrs: burrs.trim() || null, notes: notes.trim() || null }, Date.now()), x);

  // A new calibration revision: zero offset and reference points typed in the grinder's notation.
  let zero = $state('0'), points = $state<{ reading: string; um: string }[]>([]), calNote = $state('');
  function resetCal(i: GrinderInstance) {
    const c = current(i);
    zero = String(c.zeroOffset ?? 0);
    points = (c.points ?? []).map(p => ({ reading: model ? label(model, p.step) : String(p.step), um: String(p.um) }));
    calNote = '';
  }
  const parsedPoints = $derived(points.map(p => ({ step: model ? parseSetting(model, p.reading) : null, um: Number(p.um.replace(',', '.')) })));
  const calValid = $derived(/^-?\d+$/.test(zero.trim()) && parsedPoints.every(p => p.step != null && Number.isFinite(p.um) && p.um > 0));
  function saveCal() {
    if (!x || !calValid) { message = tr(L, 'grinderInvalid'); return; }
    const pts: Point[] = parsedPoints.map(p => ({ step: p.step!, um: p.um })).sort((a, b) => a.step - b.step);
    void write(recalibrate(x, { zeroOffset: Number(zero), points: pts.length ? pts : null, note: calNote.trim() || null }, Date.now()), x);
  }

  // Check a reading on the current calibration: the setting is primary, µm a estimated grind size.
  let probe = $state('');
  const probeStep = $derived(model && probe ? parseSetting(model, probe) : null);
  const probeUm = $derived(x && model && probeStep != null ? readingUm(model, current(x), probeStep) : null);
  const max = $derived(model ? maxStep(model) : null);
  let confirmDelete = $state(false);
  async function remove() {
    if (!x) return;
    if (!confirmDelete) { confirmDelete = true; return; }
    const gone = x.id;
    if (await removeGrinderEntry(gone)) {
      settings.grinders = settings.grinders.filter(g => g !== gone);
      if (settings.grinder === gone) settings.grinder = 'c40';
      if (settings.grinderDefault === gone) settings.grinderDefault = null;
      void goto(href(''), { replaceState: true });
    }
  }
  const fmtDay = (t: number) => new Date(t).toLocaleDateString(L === 'pl' ? 'pl-PL' : 'en-GB');
  const MECH = { linear: 'mechanismLinear', dial: 'mechanismDial', rotation: 'mechanismRotation', stepless: 'mechanismStepless' } as const;
</script>

{#if id === 'new'}
<section class="rule">
  <h2>{tr(L, 'addGrinder')}</h2>
  <p class="muted hint">{tr(L, 'physicalHint')}</p>
  <div class="row hair"><label class="label" for="gm">{tr(L, 'grinderModel')}</label>
    <select id="gm" bind:value={newModel}>{#each grinders as g (g.id)}<option value={g.id}>{g.name}</option>{/each}</select></div>
  <div class="row hair"><label class="label" for="gn">{tr(L, 'name')}</label>
    <input id="gn" bind:value={newName} placeholder={grinders.find(g => g.id === newModel)?.name} /></div>
  {#if !myGrinders.list.some(i => i.model === newModel && i.legacy)}<p class="muted hint">{tr(L, 'grinderLegacy')}</p>{/if}
  <p><button class="primary" onclick={create}>{tr(L, 'addGrinder')}</button></p>
</section>
{:else if x}
<section class="rule">
  <h2>{showName(model?.name ?? x.model)}{#if x.archived} <span class="muted">· {tr(L, 'grinderArchived')}</span>{/if}</h2>
  {#if model}
    <dl class="facts">
      <dt>{tr(L, 'grinderRange')}</dt><dd>{max != null ? `${label(model, 0)}–${label(model, max)}` : `${label(model, 0)}+`} {max != null ? unitAfter(model, label(model, max), L) : model.unit[L]}{mechanism(model) === 'linear' ? '' : ' · ' + tr(L, MECH[mechanism(model)])}</dd>
      {#if notationOnly(model)}<dt>µm</dt><dd class="muted">{tr(L, 'notationOnlyHint')}</dd>
      {:else}<dt>µm</dt><dd>{modelEstimate(L, model)}
        <small class="muted block">{sourceText(L, model)}{#if model.source}{' · '}<a href={model.source} target="_blank" rel="noopener">{tr(L, 'grinderSourceOpen')}</a>{/if}</small></dd>{/if}
    </dl>
  {/if}
  <div class="row hair"><label class="label" for="g-name">{tr(L, 'name')}</label><input id="g-name" bind:value={name} /></div>
  <div class="row hair"><label class="label" for="g-burrs">{tr(L, 'burrs')}</label><input id="g-burrs" bind:value={burrs} /></div>
  <div class="row hair"><label class="label" for="g-notes">{tr(L, 'beanNotes')}</label><input id="g-notes" bind:value={notes} /></div>
  <p><button onclick={saveFields}>{tr(L, 'grinderSave')}</button></p>
</section>

<section class="rule">
  <h2>{tr(L, 'calibration')} · {current(x).rev}</h2>
  {#if model}
    <SettingControl grinder={model} bind:value={probe} id="g-probe" labelText={tr(L, 'readingCheck')} />
    {#if probeStep != null}<p class="t-caption" role="status">{label(model, probeStep)} {unitAfter(model, label(model, probeStep), L)}{#if probeUm}{' · ' + estimateText(L, [probeUm.um, probeUm.um], probeUm.confidence) + ' · ' + sourceText(L, model, probeUm.basis === 'personal')}{#if probeUm.extrapolated}{' · ' + tr(L, 'reasonExtrapolated')}{/if}{:else if !notationOnly(model) || (current(x).points?.length ?? 0) >= 2}{' · ' + tr(L, 'convertNoEstimate')}{/if}</p>{/if}
  {/if}
  <div class="row hair"><label class="label" for="g-zero">{tr(L, 'zeroOffset')}</label><input id="g-zero" inputmode="numeric" bind:value={zero} /></div>
  <p class="muted hint">{tr(L, 'zeroOffsetHint')}</p>
  <h3 class="t-label">{tr(L, 'refPoints')}</h3>
  <p class="muted hint">{tr(L, 'refPointsHint')}</p>
  {#each points as p, i (i)}
    <div class="pt hair">
      <label>{tr(L, 'reading')}<input bind:value={p.reading} /></label>
      <label>µm<input inputmode="decimal" bind:value={p.um} /></label>
      <button class="icon-btn" aria-label={tr(L, 'delete')} onclick={() => (points = points.filter((_, j) => j !== i))}>×</button>
    </div>
  {/each}
  <p class="tools"><button onclick={() => (points = [...points, { reading: '', um: '' }])}>{tr(L, 'addPoint')}</button></p>
  <div class="row hair"><label class="label" for="g-cnote">{tr(L, 'journalNote')}</label><input id="g-cnote" bind:value={calNote} /></div>
  <p class="muted hint">{tr(L, 'recalibrateHint')}</p>
  <p><button class="primary" disabled={!calValid} onclick={saveCal}>{tr(L, 'recalibrate')}</button></p>
  {#if message}<p role="status" class="t-caption">{message}</p>{/if}
  <h3 class="t-label">{tr(L, 'calibrationHistory')}</h3>
  <ol class="hist">
    {#each [...x.calibrations].reverse() as c (c.rev)}
      <li class="hair"><strong>{trf(L, 'calibrationN', { rev: c.rev })}</strong> · {fmtDay(c.at)} · {trf(L, 'zeroN', { n: c.zeroOffset ?? 0 })}{#if c.points?.length} · {trf(L, 'pointsN', { n: c.points.length })}{/if}{#if c.reason === 'burrs'} · {tr(L, 'reasonBurrsChange')}{/if}{#if c.note} · {c.note}{/if}</li>
    {/each}
  </ol>
</section>

<section class="rule">
  <p class="tools">
    <a class="btn" href={href('&v=convert&from=' + x.id)}>{tr(L, 'convertOpen')}</a>
    <button onclick={() => write(archive(x!, !x!.archived, Date.now()), x!)}>{tr(L, x.archived ? 'grinderUnarchive' : 'grinderArchive')}</button>
    <button onclick={remove}>{tr(L, confirmDelete ? 'deleteForGood' : 'delete')}</button>
  </p>
</section>
{:else}
<p class="muted">{tr(L, 'unknownGrinder')}</p>
{/if}

<style>
  section { padding-top: 12px; }
  .row { display: grid; grid-template-columns: 4fr 8fr; align-items: center; gap: 24px; padding: 16px 0; }
  .muted { color: var(--muted); }
  .block { display: block; }
  .hint { margin: 8px 0; }
  .tools { display: flex; flex-wrap: wrap; gap: 8px; margin: 16px 0; }
  .facts { display: grid; grid-template-columns: 4fr 8fr; gap: 8px 24px; margin: 8px 0 16px; font-variant-numeric: tabular-nums; }
  .facts dd { margin: 0; }
  .pt { display: grid; grid-template-columns: 1fr 1fr 48px; gap: 8px; align-items: end; padding: 8px 0; }
  .pt label { display: grid; gap: 4px; }
  .hist { list-style: none; padding: 0; margin: 8px 0; font-variant-numeric: tabular-nums; }
  .hist li { padding: 12px 0; }
  .btn { display: inline-flex; align-items: center; min-height: var(--hit); font-weight: 600; }
  @media (max-width: 640px) { .row, .facts { grid-template-columns: 1fr; gap: 8px; } }
</style>
