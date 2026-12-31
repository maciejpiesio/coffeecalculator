<script lang="ts">
  // The grind setting in the grinder's own notation: Finer / Coarser step one click, sub-step or increment; the text field
  // stays for precise manual entry (free text that names no setting is kept as typed). Signals follow the dial policy.
  import type { Grinder } from './data';
  import { label, maxStep, parseSetting } from './grinder';
  import { unitAfter } from './grinder-copy';
  import { dialEvent } from './feedback';
  import { feedback } from './sensory';
  import { settings } from './settings.svelte';
  import { tr } from './i18n';
  let { grinder, value = $bindable(''), id, labelText }: { grinder: Grinder | null; value?: string; id?: string; labelText: string } = $props();
  const L = $derived(settings.lang);
  const step = $derived(grinder ? parseSetting(grinder, value) : null);
  const max = $derived(grinder ? maxStep(grinder) : null);
  let base: number | null = null;
  function by(d: -1 | 1) {
    if (!grinder) return;
    const from = step ?? (d > 0 ? -1 : (max ?? 0) + 1);
    const to = Math.max(0, Math.min(from + d, max ?? Infinity));
    if (to === step) return;
    base ??= step ?? to;
    value = `${label(grinder, to)} ${unitAfter(grinder, label(grinder, to), L)}`;
    const e = step == null ? 'tick' : dialEvent(step, to, base);
    if (e) feedback(e);
  }
</script>

<div class="setting">
  <label for={id}>{labelText}</label>
  <div class="ctl">
    {#if grinder}<button type="button" class="icon-btn" aria-label={tr(L, 'settingFiner')} disabled={step === 0} onclick={() => by(-1)}>−</button>{/if}
    <input {id} bind:value autocomplete="off" />
    {#if grinder}<button type="button" class="icon-btn" aria-label={tr(L, 'settingCoarser')} disabled={step != null && max != null && step >= max} onclick={() => by(1)}>+</button>{/if}
  </div>
  {#if grinder && value.trim() && step == null}<small class="t-caption muted">{tr(L, 'settingFree')}</small>{/if}
</div>

<style>
  .setting { display: grid; gap: 8px; }
  .ctl { display: grid; grid-template-columns: auto 1fr auto; gap: 8px; align-items: center; }
  .ctl input { font-variant-numeric: tabular-nums; text-align: center; min-width: 0; }
  .ctl button { min-width: 48px; min-height: 48px; font-size: 24px; font-weight: 700; }
</style>
