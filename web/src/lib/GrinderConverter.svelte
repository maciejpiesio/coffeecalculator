<script lang="ts">
  // Grind converter (GRIND-005): an approximate range on another grinder with its confidence and why it is not exact.
  import { untrack } from 'svelte';
  import { grinders } from '#lib/data.ts';
  import { tr } from '#lib/i18n.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { myGrinders } from '#lib/swiss.svelte.ts';
  import { convertGrind, current, parseSetting } from '#lib/grinder.ts';
  import { confText, estimateText, reasonText, resolveGrinder, showName, sourceText } from '#lib/grinder-copy.ts';
  import SettingControl from '#lib/SettingControl.svelte';
  let { from: from0 = null, setting: setting0 = '' }: { from?: string | null; setting?: string } = $props();
  const L = $derived(settings.lang);
  const live = $derived(myGrinders.list.filter(x => !x.archived));
  const known = (id: string | null | undefined) => !!id && (grinders.some(g => g.id === id) || myGrinders.list.some(x => x.id === id));
  // The page passes where the converter was opened from; later edits are the user's.
  let from = $state(untrack(() => (known(from0) ? from0! : settings.grinder)));
  let to = $state(untrack(() => grinders.find(g => g.id !== resolveGrinder(from, myGrinders.list).model?.id)?.id ?? 'c40'));
  let setting = $state(untrack(() => setting0));
  const a = $derived(resolveGrinder(from, myGrinders.list)), b = $derived(resolveGrinder(to, myGrinders.list));
  const step = $derived(a.model ? parseSetting(a.model, setting) : null);
  const out = $derived(a.model && b.model && step != null
    ? convertGrind(grinders, { grinderId: a.model.id, step, calibration: a.instance ? current(a.instance) : null }, { grinderId: b.model.id, calibration: b.instance ? current(b.instance) : null })
    : null);
</script>

{#snippet picker(id: string, labelText: string, value: string, set: (v: string) => void)}
  <div class="row hair"><label class="label" for={id}>{labelText}</label>
    <select {id} {value} onchange={e => set(e.currentTarget.value)}>
      {#if live.length}<optgroup label={tr(L, 'physicalGrinders')}>{#each live as x (x.id)}<option value={x.id}>{showName(x.name)}</option>{/each}</optgroup>{/if}
      <optgroup label={tr(L, 'allModels')}>{#each grinders as g (g.id)}<option value={g.id}>{showName(g.name)}</option>{/each}</optgroup>
    </select></div>
{/snippet}

<section class="rule">
  <p class="muted hint">{tr(L, 'convertHint')}</p>
  {@render picker('cv-from', tr(L, 'convertFrom'), from, v => (from = v))}
  <div class="hair cv"><SettingControl grinder={a.model} bind:value={setting} id="cv-setting" labelText={tr(L, 'grind') + (a.model ? ' · ' + a.model.unit[L] : '')} /></div>
  {@render picker('cv-to', tr(L, 'convertTo'), to, v => (to = v))}
</section>

{#if out}
<section class="rule result" aria-live="polite">
  {#if out.result && b.model}
    <p class="t-method big">≈ {out.result.labels[0] === out.result.labels[1] ? out.result.labels[0] : `${out.result.labels[0]}–${out.result.labels[1]}`} {b.model.unit[L]}</p>
    <p class="t-caption">{confText(L, out.result.confidence) + ' · ' + sourceText(L, b.model, !!(b.instance && current(b.instance).points?.length))}</p>
    <p class="t-caption muted">{estimateText(L, out.result.um, null)}</p>
    <details>
      <summary>{tr(L, 'whyNotExact')}</summary>
      <ul>{#each out.reasons as r (r)}<li>{reasonText(L, r)}</li>{/each}</ul>
    </details>
  {:else}
    <p role="status">{tr(L, 'convertNoEstimate')}</p>
  {/if}
</section>
{/if}

<style>
  section { padding-top: 12px; }
  .row { display: grid; grid-template-columns: 4fr 8fr; align-items: center; gap: 24px; padding: 16px 0; }
  .muted { color: var(--muted); }
  .hint { margin: 8px 0; }
  .cv { padding: 16px 0; }
  .big { font-size: 2rem; font-weight: 800; font-variant-numeric: tabular-nums; margin: 8px 0; }
  details { margin-top: 16px; }
  summary { min-height: var(--hit); display: flex; align-items: center; cursor: pointer; font-weight: 600; }
  ul { padding-left: 20px; }
  li { margin: 8px 0; }
  @media (max-width: 640px) { .row { grid-template-columns: 1fr; gap: 8px; } }
</style>
