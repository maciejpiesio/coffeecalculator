<script lang="ts">
  import type { Snippet } from 'svelte';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  // A drawn chart with its text alternative: the table is always in the document (screen readers read it), shown on "Show values".
  let { title, caption = '', head, rows, children }: { title: string; caption?: string; head: string[]; rows: string[][]; children: Snippet } = $props();
  const L = $derived(settings.lang);
  let open = $state(false);
</script>

<figure>
  <figcaption><span class="t-row">{title}</span>{#if caption}<span class="t-caption muted">{caption}</span>{/if}</figcaption>
  {@render children()}
  <button class="toggle" aria-expanded={open} onclick={() => (open = !open)}>{tr(L, open ? 'stHideValues' : 'stShowValues')}</button>
  <div class="values" class:sr-only={!open}>
  <table>
    <thead><tr>{#each head as h}<th scope="col">{h}</th>{/each}</tr></thead>
    <tbody>{#each rows as r}<tr>{#each r as c, i}<td class:num={i > 0}>{c}</td>{/each}</tr>{/each}</tbody>
  </table>
  </div>
</figure>

<style>
  figure { margin: 0; padding: 16px 0; border-bottom: 1px solid var(--hair); }
  figcaption { display: grid; gap: 4px; margin-bottom: 8px; }
  .toggle { margin-top: 8px; }
  .values:not(.sr-only) { overflow-x: auto; }
  table { width: 100%; border-collapse: collapse; margin-top: 8px; font-variant-numeric: tabular-nums; }
  th { text-align: left; font-size: 0.75rem; text-transform: uppercase; letter-spacing: 0.06em; padding: 4px 0; border-bottom: 2px solid var(--line); }
  td { padding: 6px 0; border-bottom: 1px solid var(--hair); }
  th:not(:first-child), .num { text-align: right; }
  .muted { color: var(--muted); }
</style>
