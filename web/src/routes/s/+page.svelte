<script lang="ts">
  // Share link preview (SHARE-005, spec sections 4-6). Reads only the fragment (or a roaster file opened in My recipes), on the client, and again on hashchange.
  // Nothing is stored until Save; opening never starts a brew, a timer, a sound or writes Last / Recent.
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { methodById, recipes, waterRecipes, type Recipe } from '#lib/data.ts';
  import { brewCup, exceedsCapacity, capacityLimit } from '#lib/brew.ts';
  import { settings, mine, addMine, storageStatus } from '#lib/settings.svelte.ts';
  import { saveBeanEntry } from '#lib/swiss.svelte.ts';
  import { keepRepeat } from '#lib/snapshot.ts';
  import { feedback } from '#lib/sensory.ts';
  import { tr, trf, type Key } from '#lib/i18n.ts';
  import { fmt, fmtMass, fmtTemp, fmtTime } from '#lib/units.ts';
  import { readShare, takeShareFile, resolveShare, roasterBean, savedRecipe, shareRecipeOf, numText, type ShareDoc, type ShareRead, type GrinderRef, type WaterRef } from '#lib/share.ts';
  import MethodIcon from '#lib/MethodIcon.svelte';
  import Icon from '#lib/Icon.svelte';

  const L = $derived(settings.lang), U = $derived(settings.units);
  let read = $state<ShareRead | null>(null);
  async function load() {
    const r = takeShareFile() ?? await readShare(location.href);
    if (r.outcome !== 'ok') console.info('Dial share link refused:', r.outcome, r.reason ?? ''); // never the payload
    read = r; saved = null; beanFailed = false; addBean = false;
  }
  onMount(() => {
    void load();
    addEventListener('hashchange', load);
    return () => removeEventListener('hashchange', load);
  });
  const MESSAGE: Record<string, Key> = { empty: 'linkEmpty', 'too-large': 'linkTooLarge', invalid: 'linkInvalid', newer: 'linkNewer', unsupported: 'linkUnsupported' };
  const doc = $derived<ShareDoc | null>(read?.outcome === 'ok' ? read.doc! : null);
  const r = $derived(doc ? ({ ...shareRecipeOf(doc), id: 'shared', verified: false } as Recipe) : null);
  const match = $derived(doc ? resolveShare(doc, mine.list) : null);
  const method = $derived(r ? methodById(r.method) : undefined);
  const yieldBased = $derived(doc?.snapshot ? doc.snapshot.method.yieldBased : !!method?.yieldBased);
  const cup = $derived(doc?.snapshot ? doc.snapshot.cup : r && method ? brewCup(r, 'dose', r.dose, r.water / r.dose, method.absorption).beverage : 0);
  const ratio = $derived(doc?.snapshot ? doc.snapshot.ratio : r ? r.water / r.dose : 0);
  const own = $derived(match?.match === 'duplicate' ? mine.list.find(x => x.id === match.id) : undefined);
  const basedOn = $derived(match?.basedOn ? recipes.find(x => x.id === match.basedOn) : undefined);
  const android = typeof navigator !== 'undefined' && /Android/i.test(navigator.userAgent);
  const kindKey: Record<string, Key> = { recipe: 'kindRecipe', brew: 'kindBrew', roaster: 'kindRoaster' };

  let saved = $state<'ok' | 'failed' | null>(null), beanFailed = $state(false), addBean = $state(false);
  async function save() {
    if (!doc) return;
    const ok = await addMine(savedRecipe(doc));
    saved = ok ? 'ok' : storageStatus.temporary ? null : 'failed';
    if (!ok) { if (!storageStatus.temporary) feedback('reject'); return; }
    feedback('save');
    // The coffee goes after the recipe; a failure keeps the recipe and says so.
    if (doc.kind === 'roaster' && addBean && settings.journal) beanFailed = !(await saveBeanEntry(roasterBean(doc, 'bean-' + crypto.randomUUID())));
  }
  function openBrew() {
    if (!doc?.snapshot) return;
    // The Repeat preview of the snapshot as stored (no calc, scaleTo or planBrew); its recipe id is only a hint, so it opens as "shared".
    keepRepeat({ ...$state.snapshot(doc.snapshot), recipe: { ...$state.snapshot(doc.snapshot.recipe), id: 'shared', verified: false } });
    void goto(resolve('/recipe') + '?id=shared&repeat&shared');
  }
  const open = (id: string) => goto(resolve('/recipe') + '?id=' + encodeURIComponent(id));
  function showWater(id: string) {
    settings.waterProfile = id === waterRecipes[0].id ? null : id;
    void goto(resolve('/water'));
  }
  const close = () => goto(resolve('/'));
  const instruction = (s: Recipe['steps'][number]) =>
    [s.valve ? (L === 'pl' ? (s.valve === 'open' ? 'Otwarty' : 'Zamknięty') : s.valve) : null, s.tempC == null ? null : fmtTemp(s.tempC, U), s.text[L], s.durationSec ? s.durationSec + ' s' : null].filter(Boolean).join(' · ');
  const waterText = (w: WaterRef) => trf(L, 'sharedWaterValues', { name: w.name, gh: numText(w.gh, 1, L), kh: numText(w.kh, 1, L) });
  const builtin = (w: WaterRef | null | undefined) => (w?.builtin && waterRecipes.some(x => x.id === w.builtin) ? w.builtin : null);
  const owned = (g: GrinderRef) => !!g.model && settings.grinders.includes(g.model);
</script>

{#snippet sum(k: string, v: string)}<div class="sum"><span class="t-summary-key">{k}</span><span class="t-summary-value">{v}</span></div>{/snippet}
{#snippet grinderLine(g: GrinderRef)}
  <p class="t-body">{owned(g) ? trf(L, 'yourGrinder', { name: g.name ?? g.model! }) : g.name ?? ''}{g.setting ? `${g.name || owned(g) ? ' · ' : ''}${g.setting}` : ''}</p>
{/snippet}
{#snippet water(w: WaterRef)}
  <p class="t-body">{waterText(w)}{#if w.note}<span class="muted"> · {w.note}</span>{/if}</p>
  {#if builtin(w) && settings.water}<button class="link" onclick={() => showWater(builtin(w)!)}>{tr(L, 'showInWater')}</button>{/if}
{/snippet}

<header class="top">
  <button class="icon-btn" aria-label={tr(L, 'close')} onclick={close}><Icon name="back" /></button>
  <span class="t-row">{doc ? tr(L, kindKey[doc.kind]) : 'Dial'}</span>
</header>

{#if read && !doc}
  <p class="t-body msg" role="alert">{trf(L, MESSAGE[read.outcome], { n: read.version ?? '' })}</p>
  <button class="primary wide" onclick={close}>{tr(L, 'close')}</button>
{:else if doc && r}
  {#if match?.match !== 'catalog'}<p class="badgeline"><span class="badge">{tr(L, 'sharedBadge')}</span></p>{/if}
  <p class="method">{#if method}<MethodIcon d={method.icon} size={26} />{/if}<span class="t-row">{method?.name[L] ?? r.method}</span></p>
  <h1 class="t-recipe">{r.name[L]}</h1>
  {#if basedOn}<p class="t-caption muted">{trf(L, 'basedOn', { name: basedOn.name[L] })}</p>{/if}
  {#if own}<p class="t-caption" role="status">{trf(L, 'haveRecipe', { name: own.name[L] })}</p>{/if}

  {#if r.inverted}<p role="status" class="warn">{tr(L, 'invertedWarning')}</p>{/if}
  {#if exceedsCapacity(r, r.water)}<p role="status" class="warn cap">{tr(L, 'capacity').replace('{max}', fmtMass(capacityLimit(r)!, U))}</p>{/if}
  {#if r.dose < (r.minDose ?? 0) || r.dose > (r.maxDose ?? Infinity)}<p role="status" class="warn">{tr(L, 'outOfRange')}</p>{/if}

  <section class="summary">
    {@render sum(tr(L, 'coffee'), fmtMass(r.dose, U))}
    {@render sum(tr(L, yieldBased ? 'yield' : 'waterIn'), fmtMass(r.water, U))}
    {#if !yieldBased}{@render sum(tr(L, 'beverage'), '≈ ' + fmtMass(cup, U))}{/if}
    {#if r.ice != null}{@render sum(tr(L, 'ice'), fmtMass(r.ice, U))}{/if}
    {#if r.targetYield != null}{@render sum(tr(L, 'concentrate'), fmtMass(r.targetYield, U))}{/if}
    {#if r.bypass != null}{@render sum('Bypass', fmtMass(r.bypass, U))}{/if}
    {@render sum(tr(L, 'ratio'), '1:' + fmt(ratio, 1))}
    {@render sum(tr(L, 'temp'), fmtTemp(r.tempC, U))}
    {@render sum(tr(L, 'grind'), `${r.grindUm[0]}–${r.grindUm[1]} µm`)}
    {@render sum(tr(L, 'time'), fmtTime(r.timeSec))}
  </section>

  {#if doc.kind === 'brew' && (doc.coffee || doc.grinder || doc.water || doc.result)}
    <section class="section">
      {#if doc.coffee?.name}{@render sum(tr(L, 'sfCoffee'), doc.coffee.name)}{/if}
      {#if doc.coffee?.roaster}{@render sum(tr(L, 'roaster'), doc.coffee.roaster)}{/if}
      {#if doc.grinder}<div class="block"><p class="label">{tr(L, 'grinder')}</p>{@render grinderLine(doc.grinder)}</div>{/if}
      {#if doc.water}<div class="block"><p class="label">{tr(L, 'waterSuggestion')}</p>{@render water(doc.water)}</div>{/if}
      {#if doc.result?.rating != null}{@render sum(tr(L, 'rating'), `${doc.result.rating}/5`)}{/if}
      {#if doc.result?.taste?.length}{@render sum(tr(L, 'taste'), doc.result.taste.map(t => tr(L, t as Key) ?? t).join(', '))}{/if}
      {#if doc.result?.note}<div class="block"><p class="label">{tr(L, 'journalNote')}</p><p class="t-body note">{doc.result.note}</p></div>{/if}
    </section>
  {/if}

  {#if doc.roaster}
    {@const ro = doc.roaster}
    <section class="section">
      <div class="sum"><span class="t-summary-key">{tr(L, 'roaster')}</span><span class="t-summary-value">{#if ro.roaster.url}<a href={ro.roaster.url} target="_blank" rel="noopener noreferrer">{ro.roaster.name} ↗</a>{:else}{ro.roaster.name}{/if}</span></div>
      {@render sum(tr(L, 'sfCoffee'), ro.coffee.name)}
      {#if ro.coffee.origin}{@render sum(tr(L, 'beanOrigin'), ro.coffee.origin)}{/if}
      {#if ro.coffee.process}{@render sum(tr(L, 'process'), ro.coffee.process)}{/if}
      {#if ro.coffee.flavorNotes?.length}{@render sum(tr(L, 'flavorNotes'), ro.coffee.flavorNotes.join(', '))}{/if}
      {@render sum(trf(L, 'revisionN', { n: ro.revision }), ro.updatedOn ?? '')}
      {#if ro.grinders?.length}<div class="block"><p class="label">{tr(L, 'grinderSuggestions')}</p>{#each ro.grinders as g}{@render grinderLine(g)}{/each}</div>{/if}
      {#if ro.water}<div class="block"><p class="label">{tr(L, 'waterSuggestion')}</p>{@render water(ro.water)}</div>{/if}
      {#if ro.sourceUrl}<p><a class="link" href={ro.sourceUrl} target="_blank" rel="noopener noreferrer">{ro.sourceUrl} ↗</a></p>{/if}
    </section>
  {/if}

  <section class="section">
    <h2>{tr(L, 'steps')}</h2>
    <ol class="steps">
      {#each r.steps as s}<li class="hair"><span class="t">{fmtTime(s.at)}</span><span class="w">{s.to != null ? fmtMass(s.to, U) : ''}</span><span>{instruction(s)}</span></li>{/each}
    </ol>
  </section>
  <section class="section rule">
    <h2>{tr(L, 'source')}</h2>
    <p class="t-body">{r.source.author}{r.source.author ? ' — ' : ''}{#if r.source.url}<a href={r.source.url} target="_blank" rel="noopener noreferrer">{r.source.title || r.source.url} ↗</a>{:else}{r.source.title}{/if}</p>
  </section>

  <div class="actions">
    {#if match?.match === 'catalog'}
      <button class="primary" onclick={() => open(match.id!)}>{tr(L, 'openRecipe')}</button>
    {:else}
      {#if doc.kind === 'brew'}<button class="primary" onclick={openBrew}>{tr(L, 'openBrew')}</button>
      {:else if own}<button class="primary" onclick={() => open(own.id)}>{tr(L, 'openOwn')}</button>{/if}
      {#if doc.kind === 'roaster' && settings.journal}<label class="check"><input type="checkbox" bind:checked={addBean} />{tr(L, 'addCoffee')}</label>{/if}
      <button class:primary={doc.kind !== 'brew' && !own} onclick={save}>{tr(L, own ? 'saveCopy' : 'saveShared')}</button>
    {/if}
  </div>
  {#if saved === 'ok'}<p role="status" class="accent"><a href={resolve('/mine')}>{tr(L, 'sharedSaved')} →</a></p>{/if}
  {#if saved === 'failed'}<p role="alert" class="err">{tr(L, 'journalFailed')}</p>{/if}
  {#if beanFailed}<p role="alert" class="err">{tr(L, 'coffeeNotAdded')}</p>{/if}
{/if}
{#if android}<p class="t-caption muted hint">{tr(L, 'androidLinks')}</p>{/if}

<style>
  .top { display: flex; align-items: center; gap: 8px; height: var(--bar); padding-top: env(safe-area-inset-top); box-sizing: content-box; margin: 0 -12px; }
  .msg { margin: 24px 0; }
  .wide { width: 100%; min-height: var(--primary-h); font-size: 1.25rem; }
  .badgeline { margin-top: 8px; }
  .method { display: flex; align-items: center; gap: 12px; margin-top: 16px; }
  h1 { margin-top: 8px; overflow-wrap: anywhere; }
  .warn { color: var(--muted); margin: 16px 0 0; }
  .warn.cap { color: var(--fg); font-weight: 600; }
  .summary { border-top: 2px solid var(--line); margin-top: 16px; }
  .sum { display: flex; justify-content: space-between; align-items: center; gap: 16px; min-height: var(--summary); padding: 8px 0; border-bottom: 1px solid var(--hair); }
  .sum > :last-child { text-align: right; overflow-wrap: anywhere; }
  .block { padding: 8px 0; border-bottom: 1px solid var(--hair); }
  .label { color: var(--muted); margin-bottom: 4px; }
  .note { white-space: pre-wrap; overflow-wrap: anywhere; }
  .section h2 { padding: 12px 0; }
  .steps { list-style: none; padding: 0; margin: 0; }
  .steps li { display: grid; grid-template-columns: 56px 72px minmax(0, 1fr); gap: 12px; padding: 12px 0; }
  .steps .t, .steps .w { font-weight: 700; }
  .link { min-height: var(--hit); padding: 0; border: 0; background: none; color: inherit; text-decoration: underline; font: inherit; }
  .actions { display: grid; gap: 8px; margin-top: 24px; }
  .actions button { min-height: var(--hit); }
  .actions .primary { min-height: var(--primary-h); font-size: 1.25rem; }
  .check { display: flex; align-items: center; gap: 12px; min-height: var(--hit); font-weight: 600; }
  .check input { width: 24px; height: 24px; min-height: 0; accent-color: var(--button); }
  .err { color: var(--accent); font-weight: 700; margin-top: 8px; }
  .accent { margin-top: 8px; }
  .hint { margin-top: 24px; }
</style>
