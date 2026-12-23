<script lang="ts">
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { methodById, type Step } from './data';
  import { settings } from './settings.svelte';
  import { tr } from './i18n';
  import { fmtClock, fmtMass, fmtTemp } from './units';
  import { brew, pauseBrew, resumeBrew, nextBrew, finishBrew, endBrew } from './swiss.svelte';
  import { frame, planMs, activeMs, stepTitle, stepTarget, targetText, stepCopy, nextNote } from './session';
  import Icon from './Icon.svelte';
  import JournalForm from '#lib/JournalForm.svelte';
  import { journal } from '#lib/swiss.svelte.ts';
  let journalOpen = $state(false), journalSaved = $state(false);

  const L = $derived(settings.lang);
  const U = $derived(settings.units);
  const s = $derived(brew.s!);
  const journalEntry = $derived(s.journal && (journal.list.find(e => e.id === s.journal!.id) ?? s.journal));
  const method = $derived(methodById(s.recipe.method));
  const yieldBased = $derived(!!method?.yieldBased);
  const plan = $derived(planMs(s, brew.now));
  const f = $derived(frame(s.recipe, plan));
  const paused = $derived(s.status === 'paused');
  const end = $derived(s.recipe.timeSec * 1000);

  const title = $derived(f.done ? null : stepTitle(s.recipe.steps, f.current, f.index)[L]);
  // Espresso: the final yield is the target from the first second.
  const target = $derived.by(() => {
    if (f.done) return null;
    if (yieldBased) return targetText({ to: s.recipe.water, first: true }, L, U, true);
    const t = stepTarget(s.recipe.steps, f.current);
    return t && targetText(t, L, U);
  });
  const stepT = $derived(f.done || yieldBased ? null : stepTarget(s.recipe.steps, f.current));
  const delta = $derived(stepT?.delta ?? null);
  const details = (x: Step, duration = true) => [x.valve && (L === 'pl' ? (x.valve === 'open' ? 'Zawór otwarty' : 'Zawór zamknięty') : x.valve === 'open' ? 'Valve open' : 'Valve closed'),
    x.tempC != null && fmtTemp(x.tempC, U), duration && x.durationSec && (L === 'pl' ? `nalewaj ${x.durationSec} s` : `pour for ${x.durationSec} s`)].filter(Boolean).join(' · ');
  // One instruction per current step (recognised templates only), then a quiet line with the increment and details.
  const lines = $derived(f.done ? [] : f.current.map(x => {
    const c = stepCopy(x, L, title ?? '', !!stepT);
    return { text: c.text, meta: details(x, c.duration) };
  }));
  const meta = $derived([delta !== null ? '+' + fmtMass(delta, U) : '', ...lines.map(l => l.meta)].filter(Boolean).join(' · '));
  const nextLine = $derived.by(() => {
    if (f.done) return null;
    const terminal = f.nextAt >= end;
    const t = stepTarget(s.recipe.steps, f.next);
    if (t && !yieldBased) return { label: tr(L, terminal ? 'finally' : 'then'), text: targetText(t, L, U), sub: nextNote(f.next, L, true) };
    if (f.next.length) return { label: tr(L, terminal ? 'finally' : 'then'), text: f.next.map(x => x.text[L]).join(' '), sub: '' };
    return null;
  });
  // Announce segment changes, pause and the end; never every second.
  const announce = $derived(f.done ? tr(L, 'brewDone') : `${tr(L, 'step')} ${f.index} / ${f.count}: ${title}${paused ? '. ' + tr(L, 'paused') : ''}`);

  let width = $state(390), height = $state(800);
  const wide = $derived(width >= 640 && width > height);
  // Portrait: 78 % of the window width, at most 336, the content width and the height left after the header,
  // the step head, the instruction blocks and the buttons (measured). Smaller windows shrink it; below 160 the middle scrolls.
  let barH = $state(56), headH = $state(80), infoH = $state(200), actionsH = $state(80), contentW = $state(350);
  const FIXED = 16 + 16 + 16 + 16; // bottom padding, actions margin, dial margins, body gaps
  // Floor: 160, grown with the text size so the clock never ends up smaller than the text around it (200 % scrolls instead).
  const textScale = parseFloat(getComputedStyle(document.documentElement).fontSize) / 16 || 1;
  const floor = $derived(Math.min(160 * textScale, wide ? width * 0.42 : Math.min(width * 0.78, contentW)));
  const D = $derived(Math.floor(Math.max(floor, wide ? Math.min(width * 0.42, 336, height - barH - headH - actionsH - FIXED)
    : Math.min(width * 0.78, 336, contentW, height - barH - headH - infoH - actionsH - FIXED))));
  const R = $derived(D / 2 - 4);
  // Clock fits the inner ring: tabular digits ≈ 0.62 em, colons ≈ 0.32 em at 76 px.
  const clockPx = (t: string) => { const em = [...t].reduce((a, ch) => a + (ch === ':' ? 0.32 : 0.62), 0); return Math.min(76, Math.floor(((D - 52) * 0.9) / em)); };
  const C = $derived(2 * Math.PI * (R - 3));
  const ticks = Array.from({ length: 60 }, (_, i) => i);
  const pt = (deg: number, r: number) => { const t = (deg * Math.PI) / 180; return [D / 2 + r * Math.sin(t), D / 2 - r * Math.cos(t)]; };

  let dialog = $state<HTMLDialogElement>();
  let root = $state<HTMLElement>();
  const opener = document.activeElement as HTMLElement | null;
  $effect(() => { root?.focus(); return () => opener?.focus?.(); });
  let intent: 'end' | 'finish' = 'end';
  function ask(i: 'end' | 'finish') { intent = i; dialog?.showModal(); }
  function next() { if (nextBrew()) ask('finish'); }
  function close() { brew.visible = false; }
  function confirmEnd() {
    dialog?.close();
    if (s.status === 'done') return;
    if (intent === 'finish') finishBrew(); // "next" on the last segment: keep the result screen
    else endBrew();
  }
  function repeat() { const id = s.recipe.id; endBrew(); goto(resolve('/recipe') + '?id=' + encodeURIComponent(id) + '&last=1', { replace: true }); }
  function done() { endBrew(); goto(resolve('/'), { replace: true }); }
</script>

<svelte:window bind:innerWidth={width} bind:innerHeight={height} onkeydown={(e) => { if (e.key === 'Escape' && !dialog?.open) close(); }} />

<div class="session brew" role="dialog" aria-modal="true" aria-labelledby="sess-title" tabindex="-1" bind:this={root}>
  <header bind:offsetHeight={barH}>
    <p id="sess-title" class="t-row">{method?.name[L]} · {s.recipe.name[L]}</p>
    <button class="icon-btn" aria-label={tr(L, 'close')} onclick={() => (s.status === 'done' ? done() : ask('end'))}><Icon name="close" /></button>
  </header>
  <p class="sr-only" aria-live="polite">{announce}</p>

  {#if f.done}
    <div class="body">
      <p class="t-label accent">{tr(L, 'brewDone')}</p>
      {#each f.terminal as x}
        {@const t = stepTarget(s.recipe.steps, [x])}
        <p class="t-action">{t ? targetText(t, L, U, yieldBased) : x.text[L]}</p>
        {#if t}<p class="t-body muted">{x.text[L]}</p>{/if}
        {#if details(x)}<p class="t-caption muted">{details(x)}</p>{/if}
      {/each}
      {#if s.recipe.bypass}<p class="t-action">Bypass · {fmtMass(s.recipe.bypass, U)}</p>{/if}
      <div class="hr"></div>
      <p class="t-label muted">{tr(L, 'totalTime')}</p>
      <p class="t-clock">{fmtClock(activeMs(s, brew.now))}</p>
      {#if settings.journal && journalEntry}
        <button onclick={() => journalOpen = true}>{tr(L, 'saveJournal')}</button>
        {#if journalOpen}
          {#key journalEntry.id}<JournalForm entry={journalEntry} onclose={() => journalOpen = false} onsaved={() => { journalOpen = false; journalSaved = true; }} />{/key}
        {/if}
        {#if journalSaved}<p role="status" class="accent">{tr(L, 'journalSaved')}</p>{/if}
      {/if}
    </div>
    <div class="actions">
      <button class="outline" onclick={repeat}>{tr(L, 'repeat')}</button>
      <button class="primary" onclick={done}><Icon name="check" />{tr(L, 'done')}</button>
    </div>
  {:else}
    <div class="body" class:wide bind:clientWidth={contentW}>
      <div class="head" bind:offsetHeight={headH}>
        <div class="steprow">
          <p class="t-label">{tr(L, 'step')} {f.index} / {f.count}{#if paused}<span class="accent">{' · ' + tr(L, 'paused')}</span>{/if}</p>
          <p class="t-meta muted">{tr(L, 'total')} {fmtClock(activeMs(s, brew.now))}</p>
        </div>
        <p class="t-title">{title}</p>
      </div>
      <div class="dial" style:width="{D}px" style:height="{D}px">
        <svg width={D} height={D} viewBox="0 0 {D} {D}" aria-hidden="true">
          {#each ticks as i}
            {@const len = i % 5 === 0 ? 12 : 6}
            {@const [x1, y1] = pt(i * 6, R - 10)}
            {@const [x2, y2] = pt(i * 6, R - 10 - len)}
            <line {x1} {y1} {x2} {y2} stroke-width={i % 5 === 0 ? 2 : 1} />
          {/each}
          <circle class="arc" cx={D / 2} cy={D / 2} r={R - 3} stroke-dasharray="{f.progress * C} {C}" transform="rotate(-90 {D / 2} {D / 2})" />
        </svg>
        <div class="centre" class:paused>
          <span class="t-clock" style:font-size="{clockPx(fmtClock(f.elapsed))}px" style:line-height="1.1">{fmtClock(f.elapsed)}</span>
          <!-- The segment length scales with the clock (24 at 76), so large text never leaves the ring. -->
          <span class="of" style:font-size="{Math.round((clockPx(fmtClock(f.elapsed)) * 24) / 76)}px">{tr(L, 'of')} {fmtClock(f.duration)}</span>
        </div>
      </div>
      <div class="info" bind:offsetHeight={infoH}>
        {#if target}<p class="t-active-target">{target}</p>{/if}
        {#each lines as l}{#if l.text}<p class="t-instruction instr">{l.text}</p>{/if}{/each}
        {#if !f.current.length}<p class="t-instruction instr">{tr(L, 'waiting')}</p>{/if}
        {#if meta}<p class="t-meta muted">{meta}</p>{/if}
        {#if nextLine}
          <div class="hr"></div>
          <p class="t-label next-label">{nextLine.label}</p>
          <p class="t-next-target next">{nextLine.text}</p>
          {#if nextLine.sub}<p class="t-meta muted">{nextLine.sub}</p>{/if}
        {/if}
      </div>
    </div>
    <div class="actions" class:wide bind:offsetHeight={actionsH}>
      {#if paused}
        <button class="outline" onclick={resumeBrew}><Icon name="play" />{tr(L, 'resume')}</button>
      {:else}
        <button class="outline" onclick={pauseBrew}><Icon name="pause" />{tr(L, 'pause')}</button>
      {/if}
      <button class="icon-btn round" aria-label={tr(L, 'nextStep')} onclick={next}><Icon name="next" /></button>
    </div>
  {/if}

  <dialog bind:this={dialog} class="confirm">
    <p class="t-action">{tr(L, 'endQ')}</p>
    <div class="row-btns">
      <button onclick={() => dialog?.close()}>{tr(L, 'continue')}</button>
      <button class="primary" onclick={confirmEnd}>{tr(L, 'end')}</button>
    </div>
  </dialog>
</div>

<style>
  .session { position: fixed; inset: 0; z-index: 10; overflow-y: auto; display: flex; flex-direction: column;
    padding: env(safe-area-inset-top) var(--edge) calc(16px + env(safe-area-inset-bottom)); outline: none; }
  header { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: var(--bar); margin-right: -12px; }
  header p { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .body { flex: 1; display: flex; flex-direction: column; gap: 8px; width: 100%; max-width: var(--max); margin: 0 auto; }
  .body.wide { display: grid; grid-template-columns: auto 1fr; grid-template-rows: auto 1fr; column-gap: 32px; max-width: 960px; align-items: start; }
  .body.wide .head { grid-column: 1 / -1; }
  .body.wide .info { grid-column: 2; grid-row: 2; }
  .dial { position: relative; align-self: center; margin: 8px 0; flex: none; }
  .dial line { stroke: var(--fg); }
  .arc { fill: none; stroke: var(--accent); stroke-width: 6px; }
  .centre { position: absolute; inset: 0; display: grid; place-content: center; justify-items: center; }
  .centre.paused .t-clock { color: var(--muted); }
  .steprow { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: baseline; column-gap: 16px; }
  .of { line-height: 1.25; font-weight: 600; color: var(--muted); }
  .instr { color: var(--fg); margin-top: 4px; }
  .info .hr { border-top: 2px solid var(--line); margin: 16px 0 12px; }
  .next-label { margin-bottom: 4px; }
  .next { color: var(--soft, var(--muted)); }
  .hr { border-top: 2px solid var(--line); margin: 12px 0 4px; }
  .actions { display: flex; gap: 16px; align-items: center; width: 100%; max-width: var(--max); margin: 16px auto 0; position: sticky; bottom: 0; background: var(--bg); padding-top: 8px; }
  .actions .outline, .actions .primary { flex: 1; min-height: var(--primary-h); display: flex; align-items: center; justify-content: center; gap: 12px; font-size: 1.25rem; }
  .outline { border: 2px solid var(--fg); border-radius: var(--radius); }
  .actions.wide { max-width: 960px; }
  .round { width: var(--primary-h); height: var(--primary-h); border: 2px solid var(--fg); border-radius: var(--radius); flex: none; }
  .confirm { background: var(--bg); color: var(--fg); border: 2px solid var(--line); border-radius: var(--radius); padding: 24px; max-width: 360px; }
  .confirm::backdrop { background: rgb(0 0 0 / 0.7); }
  .row-btns { display: flex; gap: 12px; margin-top: 24px; justify-content: flex-end; }
  @media (max-height: 640px) { .t-title { font-size: 2rem; line-height: 2.25rem; } .dial { margin: 0; } }
</style>
