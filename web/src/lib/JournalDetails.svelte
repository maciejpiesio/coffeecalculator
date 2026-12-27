<script lang="ts">
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { methodById, grinders, grindDescriptors } from '#lib/data.ts';
  import { estimateText, settingRange, showName } from '#lib/grinder-copy.ts';
  import { calibrationOf, notationOnly } from '#lib/grinder.ts';
  import { tr, trf } from '#lib/i18n.ts';
  import { fmt, fmtMass, fmtTemp, fmtTime } from '#lib/units.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { journal, myGrinders } from '#lib/swiss.svelte.ts';
  import { nextChange, previousEntry } from '#lib/insight.ts';
  import { suggestionText } from '#lib/insight-copy.ts';
  import JournalComparison from '#lib/JournalComparison.svelte';
  import type { JournalEntry } from '#lib/journal.ts';
  import { repeatMode } from '#lib/snapshot.ts';
  import { sameBeanOtherWater } from '#lib/waterProfiles.ts';
  import { hardText } from '#lib/water-copy.ts';
  import type { Recipe } from '#lib/data.ts';
  // recipe: the current recipe for the suggestion's limits (null: gone, or not given).
  let { entry, available, recipe = null }: { entry: JournalEntry; available: boolean; recipe?: Recipe | null } = $props();
  const L = $derived(settings.lang), U = $derived(settings.units);
  // With a start snapshot Repeat opens that brew and needs no recipe; without one it is a disclosed rebuild (FIX-006).
  const mode = $derived(repeatMode(entry, available));
  const change = $derived(nextChange(entry, journal.list, entry.brewSnapshot?.recipe ?? recipe));
  const previous = $derived(previousEntry(journal.list, entry));
  // Same coffee, other water: the newest such brew, compared oldest left.
  const otherWater = $derived(sameBeanOtherWater(journal.list, entry)[0] ?? null);
  const ws = $derived(entry.waterSnapshot);
  const grinder = $derived(grinders.find(g => g.id === entry.grinderId));
  // The recipe's µm as settings on the model (never from the current calibration); a notation-only model shows the descriptor.
  const setRange = $derived(entry.grindUm && grinder ? settingRange(grinder, null, entry.grindUm) : null);
  const descriptor = $derived(entry.grindUm ? grindDescriptors.find(d => (entry.grindUm![0] + entry.grindUm![1]) / 2 <= d.maxUm)?.text[L] : null);
  // A grinder deleted, archived elsewhere or unknown on this device keeps its name; its revision is then unknown.
  const instance = $derived(entry.grinderInstanceId ? myGrinders.list.find(x => x.id === entry.grinderInstanceId) ?? null : null);
  const calNote = $derived(!entry.grinderInstanceId ? null : instance && entry.calibrationRev != null && calibrationOf(instance, entry.calibrationRev)
    ? trf(L, 'calibrationN', { rev: entry.calibrationRev }) : tr(L, 'calibrationUnknown'));
  const yieldBased = $derived(!!methodById(entry.method)?.yieldBased);
  const date = (at: number) => new Date(at).toLocaleString(L === 'pl' ? 'pl-PL' : 'en-GB', { dateStyle: 'short', timeStyle: 'short' });
</script>
<dl>
  <dt>{tr(L, 'brewedAt')}</dt><dd>{date(entry.brewedAt)}</dd>
  <dt>{tr(L, 'journalOrigin')}</dt><dd>{tr(L, entry.origin === 'session' ? 'journalSession' : 'journalManual')}</dd>
  <dt>{tr(L, 'method')}</dt><dd>{methodById(entry.method)?.name[L] ?? entry.method}</dd>
  <dt>{tr(L, 'coffee')}</dt><dd>{fmtMass(entry.dose, U)}</dd>
  <dt>{tr(L, yieldBased ? 'yield' : 'waterIn')}</dt><dd>{fmtMass(entry.water, U)}</dd>
  {#if !yieldBased}<dt>{tr(L, 'beverage')}</dt><dd>{entry.cup == null ? '—' : fmtMass(entry.cup, U)}</dd>{/if}
  <dt>{tr(L, 'ratio')}</dt><dd>1:{fmt(entry.ratio, 1)}</dd>
  <dt>{tr(L, 'grind')}</dt><dd>{#if entry.grind}<span>{entry.grind}</span>{:else if !entry.grindUm}—{/if}{#if setRange}<small class="muted">{entry.grind ? ' · ' : ''}{showName(grinder?.name)}: {setRange.labels[0]}–{setRange.labels[1]} {grinder?.unit[L]}</small>{/if}
    {#if entry.grindUm && (!grinder || !notationOnly(grinder))}<small class="muted"> · {estimateText(L, entry.grindUm, null)}</small>{:else if entry.grindUm && descriptor}<small class="muted"> · {descriptor}</small>{/if}</dd>
  <dt>{tr(L, 'grinder')}</dt><dd>{showName(entry.grinderName ?? grinder?.name) ?? tr(L, 'unknownGrinder')}{#if calNote}<small class="muted"> · {calNote}</small>{/if}</dd>
  <dt>{tr(L, 'temp')}</dt><dd>{entry.tempC == null ? '—' : fmtTemp(entry.tempC, U)}</dd>
  <dt>{tr(L, entry.actualSec == null ? 'plannedTime' : 'time')}</dt><dd>{#if entry.actualSec != null}{fmtTime(entry.actualSec)}{#if entry.timeSec != null} · {tr(L, 'plannedTime').toLowerCase()} {fmtTime(entry.timeSec)}{/if}{:else}{entry.timeSec == null ? '—' : fmtTime(entry.timeSec)}{/if}</dd>
  {#if ws}<dt>{tr(L, 'waterPick')}</dt><dd>{ws.name}{#if !ws.builtin} · r{ws.revision}{/if}<small class="muted"> · GH {hardText(ws.result.gh, settings.hardness, L)} · KH {hardText(ws.result.kh, settings.hardness, L)}</small></dd>{/if}
</dl>
<h4>{tr(L, 'nextTime')}</h4>
<p>{suggestionText(entry, change, L, U)}</p>
{#if previous}<h4>{tr(L, 'changesSince')}</h4><JournalComparison a={previous} b={entry} />{/if}
{#if otherWater}<h4>{tr(L, 'otherWater')}</h4><JournalComparison a={otherWater.brewedAt < entry.brewedAt ? otherWater : entry} b={otherWater.brewedAt < entry.brewedAt ? entry : otherWater} manual />{/if}
<div class="repeat-actions">
{#if mode === 'reconstruct'}<p id="legacy-repeat" class="muted">{tr(L, 'legacyRepeat')}</p>{/if}
{#if mode !== 'unavailable'}
  <button aria-describedby={mode === 'reconstruct' ? 'legacy-repeat' : undefined} onclick={() => goto(resolve('/recipe') + '?id=' + encodeURIComponent(entry.recipeId) + '&journal=' + encodeURIComponent(entry.id))}>{tr(L, mode === 'exact' ? 'brewAgain' : 'rebuildRecipe')}</button>
  {#if change.kind !== 'none' && change.kind !== 'keep'}<button aria-describedby={mode === 'reconstruct' ? 'legacy-repeat' : undefined} onclick={() => goto(resolve('/recipe') + '?id=' + encodeURIComponent(entry.recipeId) + '&journal=' + encodeURIComponent(entry.id) + '&change=1')}>{tr(L, 'brewWithChange')}</button>{/if}
{:else}
  <button disabled aria-describedby="recipe-gone">{tr(L, 'brewAgain')}</button>
  <p id="recipe-gone" class="muted">{tr(L, 'legacyGone')}</p>
{/if}
</div>
<style>
  .repeat-actions { margin-top: 16px; }
  h4 { margin-top: 16px; }
  dl { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin: 16px 0; }
  dt { color: var(--muted); } dd { margin: 0; text-align: right; overflow-wrap: anywhere; }
</style>
