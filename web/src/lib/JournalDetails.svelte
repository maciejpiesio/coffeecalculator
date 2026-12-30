<script lang="ts">
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { methodById, grinders, grindDescriptors } from '#lib/data.ts';
  import { estimateText, grindSpan, settingRange, showName } from '#lib/grinder-copy.ts';
  import { calibrationOf, notationOnly } from '#lib/grinder.ts';
  import { tr, trf } from '#lib/i18n.ts';
  import { fmt, fmtMass, fmtTemp, fmtTime } from '#lib/units.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { beans, journal, myGrinders, recommendationEvent } from '#lib/swiss.svelte.ts';
  import { cardRecommendation, previousEntry, recommendationStatus, revertTarget } from '#lib/insight.ts';
  import { actionLabel, recommendationActions, recommendationText, revertGoneText, type RecommendationAction } from '#lib/insight-copy.ts';
  import JournalComparison from '#lib/JournalComparison.svelte';
  import type { JournalEntry } from '#lib/journal.ts';
  import { repeatMode } from '#lib/snapshot.ts';
  import { sameBeanOtherWater } from '#lib/waterProfiles.ts';
  import { hardText } from '#lib/water-copy.ts';
  import type { Recipe } from '#lib/data.ts';
  import ShareSheet from '#lib/ShareSheet.svelte';
  import { journalShare } from '#lib/share.ts';
  // recipe: the current recipe for the suggestion's limits (null: gone, or not given).
  let { entry, available, recipe = null }: { entry: JournalEntry; available: boolean; recipe?: Recipe | null } = $props();
  const L = $derived(settings.lang), U = $derived(settings.units);
  // With a start snapshot Repeat opens that brew and needs no recipe; without one it is a disclosed rebuild (FIX-006).
  const mode = $derived(repeatMode(entry, available));
  // ENGINE-001/007: the stored record while its inputs hold (events), else the one computed now; nothing applies without a tap.
  const rec = $derived(cardRecommendation(entry, journal.list, entry.brewSnapshot?.recipe ?? recipe, { bean: beans.list.find(b => b.id === entry.beanId) ?? null }));
  // A revert acts only while its target brew exists and can be repeated; never a silent fallback to this entry.
  const back = $derived(revertTarget(rec, journal.list, available));
  const revertGone = $derived(rec.kind === 'revert' && !back);
  const dismissed = $derived(recommendationStatus(rec, journal.list).status === 'dismissed');
  const text = $derived(recommendationText(rec, L, U));
  const actions = $derived(recommendationActions(rec, mode !== 'unavailable'));
  // One Repeat: the plain button only when the card does not offer "Repeat unchanged" (no taste, dismissed, recipe gone).
  const cardRepeats = $derived(!dismissed && actions.includes('repeat'));
  let explain = $state(false);
  const open = (journalId: string, recipeId: string, change = false) =>
    goto(resolve('/recipe') + '?id=' + encodeURIComponent(recipeId) + '&journal=' + encodeURIComponent(journalId) + (change ? '&change=1' : ''));
  async function act(a: RecommendationAction) {
    if (a === 'explain') { explain = !explain; return; }
    if (a === 'dismiss') { await recommendationEvent(rec, 'dismissed'); return; }
    if (a === 'brewWith') {
      if (revertGone) return;
      await recommendationEvent(rec, 'accepted');
      return back ? open(back.id, back.recipeId) : open(entry.id, entry.recipeId, true);
    }
    return open(entry.id, entry.recipeId); // repeat, edit: the restored brew unchanged
  }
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
  // Brew Passport: the entry's snapshot and parts; a legacy entry shares text and image only.
  let passport = $state<ReturnType<typeof journalShare> | null>(null);
  const sharePassport = () => (passport = journalShare($state.snapshot(entry) as JournalEntry, beans.list.find(b => b.id === entry.beanId)?.roaster ?? null));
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
  <dt>{tr(L, 'grind')}</dt><dd>{#if entry.grind}<span>{entry.grind}</span>{:else if !entry.grindUm}—{/if}{#if setRange}<small class="muted">{entry.grind ? ' · ' : ''}{showName(grinder?.name)}: {grinder ? grindSpan(grinder, setRange.labels[0], setRange.labels[1], L) : ''}</small>{/if}
    {#if entry.grindUm && (!grinder || !notationOnly(grinder))}<small class="muted"> · {estimateText(L, entry.grindUm, null)}</small>{:else if entry.grindUm && descriptor}<small class="muted"> · {descriptor}</small>{/if}</dd>
  <dt>{tr(L, 'grinder')}</dt><dd>{showName(entry.grinderName ?? grinder?.name) ?? tr(L, 'unknownGrinder')}{#if calNote}<small class="muted"> · {calNote}</small>{/if}</dd>
  <dt>{tr(L, 'temp')}</dt><dd>{entry.tempC == null ? '—' : fmtTemp(entry.tempC, U)}</dd>
  <dt>{tr(L, entry.actualSec == null ? 'plannedTime' : 'time')}</dt><dd>{#if entry.actualSec != null}{fmtTime(entry.actualSec)}{#if entry.timeSec != null}{' · '}{tr(L, 'plannedTime').toLowerCase()} {fmtTime(entry.timeSec)}{/if}{:else}{entry.timeSec == null ? '—' : fmtTime(entry.timeSec)}{/if}</dd>
  {#if ws}<dt>{tr(L, 'waterPick')}</dt><dd>{ws.name}{#if !ws.builtin} · r{ws.revision}{/if}<small class="muted"> · GH {hardText(ws.result.gh, settings.hardness, L)} · KH {hardText(ws.result.kh, settings.hardness, L)}</small></dd>{/if}
</dl>
<h4>{tr(L, 'nextTime')}</h4>
{#if dismissed}<p class="t-caption muted">{tr(L, 'recDismissed')}</p>
{:else}
<section class="rec" aria-label={tr(L, 'nextTime')}>
  <p class="t-row rec-title">{text.title}</p>
  {#if text.previous}<p class="t-caption muted">{text.previous}</p>{/if}
  {#if text.reason}<p class="t-body">{text.reason}</p>{/if}
  {#if text.positives}<p class="t-caption">{text.positives}</p>{/if}
  {#if text.keep}<p class="t-caption muted">{text.keep}</p>{/if}
  {#if text.ask}<p class="t-caption">{text.ask}</p>{/if}
  <div class="rec-actions">
    {#each actions as a}<button aria-expanded={a === 'explain' ? explain : undefined} aria-controls={a === 'explain' ? 'rec-explain' : undefined}
      aria-describedby={a === 'brewWith' && revertGone ? 'revert-gone' : (a === 'repeat' || a === 'edit' || a === 'brewWith') && mode === 'reconstruct' ? 'legacy-repeat' : undefined}
      disabled={a === 'brewWith' && revertGone} onclick={() => act(a)}>{actionLabel(a, rec, L)}</button>{/each}
  </div>
  {#if revertGone && actions.includes('brewWith')}<p id="revert-gone" class="t-caption muted">{revertGoneText(L)}</p>{/if}
  {#if explain}
    <div id="rec-explain" class="explain">
      {#if text.confidence}<p class="t-caption">{text.confidence} · {text.basis}</p>{/if}
      <ul>{#each text.observations as o}<li class="t-caption">{o}</li>{/each}</ul>
      {#if text.rationale}<p class="t-caption">{text.rationale}</p>{/if}
    </div>
  {/if}
</section>
{/if}
{#if previous}<h4>{tr(L, 'changesSince')}</h4><JournalComparison a={previous} b={entry} />{/if}
{#if otherWater}<h4>{tr(L, 'otherWater')}</h4><JournalComparison a={otherWater.brewedAt < entry.brewedAt ? otherWater : entry} b={otherWater.brewedAt < entry.brewedAt ? entry : otherWater} manual />{/if}
<div class="repeat-actions">
<button onclick={sharePassport}>{tr(L, 'shareBrew')}</button>
{#if passport}<ShareSheet doc={passport.doc} linkable={passport.linkable} onclose={() => (passport = null)} />{/if}
{#if mode === 'reconstruct'}<p id="legacy-repeat" class="muted">{tr(L, 'legacyRepeat')}</p>{/if}
{#if mode !== 'unavailable' && !cardRepeats}
  <button aria-describedby={mode === 'reconstruct' ? 'legacy-repeat' : undefined} onclick={() => open(entry.id, entry.recipeId)}>{tr(L, mode === 'exact' ? 'brewAgain' : 'rebuildRecipe')}</button>
{:else if mode === 'unavailable'}
  <button disabled aria-describedby="recipe-gone">{tr(L, 'brewAgain')}</button>
  <p id="recipe-gone" class="muted">{tr(L, 'legacyGone')}</p>
{/if}
</div>
<style>
  .repeat-actions { margin-top: 16px; display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
  .repeat-actions p { flex-basis: 100%; }
  .rec { border-top: 1px solid var(--hair); padding-top: 8px; }
  .rec p { margin: 0 0 8px; }
  .rec-title { font-weight: 700; }
  .rec-actions { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 8px; }
  .explain { margin-top: 16px; border-top: 1px solid var(--hair); padding-top: 8px; }
  .explain ul { list-style: none; margin: 0; padding: 0; }
  .explain li { padding: 8px 0; border-bottom: 1px solid var(--hair); }
  h4 { margin-top: 16px; }
  dl { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin: 16px 0; }
  dt { color: var(--muted); } dd { margin: 0; text-align: right; overflow-wrap: anywhere; }
</style>
