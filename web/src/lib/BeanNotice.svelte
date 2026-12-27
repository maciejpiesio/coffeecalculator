<script lang="ts">
  import { beanNotice, beans, saveBeanEntry, undoDeduction } from '#lib/swiss.svelte.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { gramsText, tr, trf } from '#lib/i18n.ts';
  // After a saved brew: "−15 g from Kenya Kiambu · Undo". At 0 g or below it offers Mark finished; nothing is set automatically.
  const L = $derived(settings.lang);
  const n = $derived(beanNotice.n);
  const bean = $derived(n ? beans.list.find(b => b.id === n.beanId) : null);
  async function finish() {
    if (!bean) return;
    beanNotice.n = null;
    await saveBeanEntry({ ...$state.snapshot(bean), finished: true });
  }
</script>

{#if n}
  <div class="notice" role="status">
    <p><span class="t-row">{trf(L, 'beanNotice', { g: gramsText(L, n.dose), name: n.name })}</span>
      <span class="muted">· {n.remaining < 0 ? trf(L, 'beanShortfall', { g: gramsText(L, -n.remaining) }) : n.remaining === 0 ? tr(L, 'beanEmpty') : `${tr(L, 'beanRemaining')} ${gramsText(L, n.remaining)}`}</span></p>
    <div class="buttons">
      <button onclick={() => void undoDeduction()}>{tr(L, 'undo')}</button>
      {#if n.remaining <= 0 && bean && !bean.finished}<button onclick={finish}>{tr(L, 'finishBean')}</button>{/if}
      <button aria-label={tr(L, 'close')} onclick={() => beanNotice.n = null}>×</button>
    </div>
  </div>
{/if}

<style>
  .notice { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px 16px; border-top: 2px solid var(--line); border-bottom: 1px solid var(--hair); padding: 8px 0; margin-bottom: 16px; font-variant-numeric: tabular-nums; }
  .buttons { display: flex; gap: 8px; flex-wrap: wrap; }
</style>
