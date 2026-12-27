<script lang="ts">
  import type { JournalEntry } from '#lib/journal.ts';
  import { comparedFields, diffEntries } from '#lib/insight.ts';
  import { diffValue, fieldLabel } from '#lib/insight-copy.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  let { a, b, manual = false }: { a: JournalEntry; b: JournalEntry; manual?: boolean } = $props();
  const changes = $derived(diffEntries(a, b));
  const L = $derived(settings.lang), U = $derived(settings.units);
</script>
{#if manual}
  <div class="headings"><span>{a.recipeName[L]} · {new Date(a.brewedAt).toLocaleString(L)}</span><span>{b.recipeName[L]} · {new Date(b.brewedAt).toLocaleString(L)}</span></div>
{/if}
{#each changes as change}
  <p><strong>{fieldLabel(change.field, L)}</strong></p>
  {#if manual}<div class="values"><span>{diffValue(change.field, change.a, a, L, U)}</span><span>{diffValue(change.field, change.b, b, L, U)}</span></div>
  {:else}<p>{diffValue(change.field, change.a, a, L, U)} → {diffValue(change.field, change.b, b, L, U)}</p>{/if}
{:else}<p>{tr(L, 'noChanges')}</p>{/each}
{#if manual}<p>{comparedFields(a, b) - changes.length} {tr(L, 'unchanged')}</p>{/if}
<style>
  .headings, .values { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 16px; overflow-wrap: anywhere; }
</style>
