<script lang="ts">
  import type { JournalEntry } from '#lib/journal.ts';
  import { comparedFields, diffEntries } from '#lib/insight.ts';
  import { diffValue, fieldLabel } from '#lib/insight-copy.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { grinders } from '#lib/data.ts';
  import { comparePair } from '#lib/stats.ts';
  let { a, b, manual = false }: { a: JournalEntry; b: JournalEntry; manual?: boolean } = $props();
  // STATS-004: parameters first (changed ones carry the accent rule), outcome rows last under "Outcome".
  const OUTCOME = ['actualSec', 'rating', 'taste'];
  const PARAM: Record<string, string> = { bean: 'bean', grinder: 'grinder', grind: 'grind', dose: 'dose', ratio: 'ratio', tempC: 'tempC', waterProfile: 'water', waterGh: 'water', waterKh: 'water' };
  const all = $derived(diffEntries(a, b));
  const changes = $derived(manual ? [...all.filter(c => !OUTCOME.includes(c.field)), ...all.filter(c => OUTCOME.includes(c.field))] : all);
  const pair = $derived(manual ? comparePair(grinders, a, b) : null);
  const firstOutcome = $derived(manual ? changes.findIndex(c => OUTCOME.includes(c.field)) : -1);
  const L = $derived(settings.lang), U = $derived(settings.units);
</script>
{#if manual}
  <div class="headings"><span>{a.recipeName[L]} · {new Date(a.brewedAt).toLocaleString(L)}</span><span>{b.recipeName[L]} · {new Date(b.brewedAt).toLocaleString(L)}</span></div>
{/if}
{#if pair?.confounded}<p class="confounded" role="note">{tr(L, 'stConfounded')}</p>{/if}
{#each changes as change, i}
  {#if i === firstOutcome}<p class="t-label outcome">{tr(L, 'stOutcome')}</p>{/if}
  <p class:changed={!!pair && pair.changed.includes(PARAM[change.field] as never)}><strong>{fieldLabel(change.field, L)}</strong></p>
  {#if manual}<div class="values"><span>{diffValue(change.field, change.a, a, L, U)}</span><span>{diffValue(change.field, change.b, b, L, U)}</span></div>
  {:else}<p>{diffValue(change.field, change.a, a, L, U)} → {diffValue(change.field, change.b, b, L, U)}</p>{/if}
{:else}<p>{tr(L, 'noChanges')}</p>{/each}
{#if manual}<p>{comparedFields(a, b) - changes.length} {tr(L, 'unchanged')}</p>{/if}
<style>
  .confounded { border-top: 2px solid var(--accent); padding-top: 8px; font-weight: 700; }
  .changed { border-top: 2px solid var(--accent); padding-top: 4px; }
  .outcome { border-top: 2px solid var(--line); padding-top: 8px; margin-top: 16px; }
  .headings, .values { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 16px; overflow-wrap: anywhere; }
</style>
