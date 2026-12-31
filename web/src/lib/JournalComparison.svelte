<script lang="ts">
  import type { JournalEntry } from '#lib/journal.ts';
  import { diffEntries, type DiffField } from '#lib/insight.ts';
  import type { WaterField } from '#lib/waterProfiles.ts';
  import { diffValue, fieldLabel } from '#lib/insight-copy.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr, type Key } from '#lib/i18n.ts';
  import { grinders } from '#lib/data.ts';
  import { comparePair } from '#lib/stats.ts';
  import { quantize } from '#lib/comparison.ts';
  let { a, b, manual = false }: { a: JournalEntry; b: JournalEntry; manual?: boolean } = $props();
  // STATS-004: parameters first (changed ones carry the accent rule), outcome rows last under "Outcome".
  const OUTCOME = ['actualSec', 'rating', 'taste'];
  const PARAM: Record<string, string> = { waterProfile: 'water', waterGh: 'water', waterKh: 'water', waterPlan: 'water', grindStart: 'grind' };
  const DETAIL: Record<string, Key> = { recipe: 'recipe', recipeDefinition: 'cmpRecipePlan', grinderInstance: 'cmpGrinderUnit', calibrationRev: 'cmpCalibration', grinderBurrs: 'cmpBurrs', grindStart: 'cmpStartGrind', timeSec: 'cmpPlannedTime', waterPlan: 'cmpWaterPlan', bypass: 'cmpBypass', ice: 'ice' };
  const UNKNOWN: Record<string, Key> = { recipeDefinition: 'cmpRecipePlan', bean: 'coffee', grinder: 'grinder', grinderInstance: 'cmpGrinderUnit', calibrationRev: 'cmpCalibration', water: 'water' };
  const pair = $derived(comparePair(grinders, a, b));
  // A water/beverage captured-input edit: its own control row, labelled by the newer entry's mode; the older side is its equivalent amount.
  const input = $derived.by(() => {
    if (!pair.changed.includes('input')) return null;
    const [o, n] = pair.older === a.id ? [a, b] : [b, a], s = o.brewSnapshot!, t = n.brewSnapshot!, water = t.input.mode === 'water';
    const from = water ? s.recipe.water : s.cup, to = t.input.value;
    // The derived Water row would repeat a water input's numbers (same 1 g rounding as diffEntries); it leaves the table.
    const ga = quantize(o === a ? from : to, 1), gb = quantize(o === a ? to : from, 1);
    return { label: tr(L, water ? 'cmpInputWater' : 'cmpInputCup'), from: diffValue('water', from, o, L, U), to: diffValue('water', to, n, L, U),
      repeats: (c: { field: string; a: unknown; b: unknown }) => water && c.field === 'water' && c.a === ga && c.b === gb };
  });
  const all = $derived(diffEntries(a, b).filter(c => !input?.repeats(c)));
  const changes = $derived(manual ? [...all.filter(c => !OUTCOME.includes(c.field)), ...all.filter(c => OUTCOME.includes(c.field))] : all);
  const firstOutcome = $derived(manual ? changes.findIndex(c => OUTCOME.includes(c.field)) : -1);
  const L = $derived(settings.lang), U = $derived(settings.units);
  const label = (field: string) => DETAIL[field] ? tr(L, DETAIL[field]) : fieldLabel(field as DiffField | WaterField, L);
  const value = (field: string, v: unknown, e: JournalEntry) => field === 'recipeDefinition' || field === 'waterPlan'
    ? tr(L, v === 'recorded' ? 'cmpRecorded' : 'cmpDifferent')
    : field === 'bypass' || field === 'ice' ? diffValue('water', v, e, L, U)
    : field === 'timeSec' ? diffValue('actualSec', v, e, L, U)
    : diffValue(field as DiffField | WaterField, v, e, L, U);
</script>
{#if manual}
  <div class="headings"><span>{a.recipeName[L]} · {new Date(a.brewedAt).toLocaleString(L)}</span><span>{b.recipeName[L]} · {new Date(b.brewedAt).toLocaleString(L)}</span></div>
{/if}
{#if pair.confounded}<p class="confounded" role="note">{tr(L, 'stConfounded')}</p>{/if}
{#if pair.unknownInputs.length}<p role="note">{tr(L, 'cmpUnknown')}: {pair.unknownInputs.map(k => tr(L, UNKNOWN[k])).join(', ')}</p>{/if}
<p class="t-caption">{tr(L, pair.grinderScope === 'legacyModel' ? 'cmpLegacyModel' : pair.grinderScope === 'instance' ? 'cmpInstanceScope' : 'cmpMixedScope')} · {tr(L, !a.beanId || !b.beanId ? 'cmpUnidentified' : a.beanId === b.beanId ? 'cmpBeanProfile' : 'cmpDifferentBeans')}</p>
{#if input}<p class="changed" role="note"><strong>{input.label}</strong> {input.from} → {input.to}</p>{/if}
{#each changes as change, i}
  {#if i === firstOutcome}<p class="t-label outcome">{tr(L, 'stOutcome')}</p>{/if}
  <p class:changed={pair.changed.includes(PARAM[change.field] ?? change.field)}><strong>{label(change.field)}</strong></p>
  {#if manual}<div class="values"><span>{value(change.field, change.a, a)}</span><span>{value(change.field, change.b, b)}</span></div>
  {:else}<p>{value(change.field, change.a, a)} → {value(change.field, change.b, b)}</p>{/if}
{:else}{#if !input}<p>{tr(L, 'noChanges')}</p>{/if}{/each}
<style>
  .confounded { border-top: 2px solid var(--accent); padding-top: 8px; font-weight: 700; }
  .changed { border-top: 2px solid var(--accent); padding-top: 4px; }
  .outcome { border-top: 2px solid var(--line); padding-top: 8px; margin-top: 16px; }
  .headings, .values { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 16px; overflow-wrap: anywhere; }
</style>
