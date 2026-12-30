<script lang="ts">
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { methodById, type Step } from './data';
  import { settings } from './settings.svelte';
  import { tr } from './i18n';
  import { fmtClock, fmtMass, fmtTemp } from './units';
  import { brew, pauseBrew, resumeBrew, nextBrew, finishBrew, endBrew, confirmBrew, cancelPending } from './swiss.svelte';
  import { frame, planMs, activeMs, overMs, boundaries, stepTitle, stepTarget, targetText, stepCopy, stepChanges, changeText, incrementText, segmentClock, extraText } from './session';
  import { feedback } from './sensory';
  import Icon from './Icon.svelte';
  import JournalForm from '#lib/JournalForm.svelte';
  import { journal } from '#lib/swiss.svelte.ts';
  import { keepRepeat } from '#lib/snapshot.ts';
  import ShareSheet from '#lib/ShareSheet.svelte';
  import { journalShare } from '#lib/share.ts';
  import { beans } from '#lib/swiss.svelte.ts';

  const L = $derived(settings.lang);
  const U = $derived(settings.units);
  // A prepared start (Start not pressed yet) wins over an older finished session still in storage.
  const pend = $derived(brew.pending);
  const s = $derived(pend ? null : brew.s);
  const recipe = $derived(pend ? (pend.snapshot?.brewSnapshot?.recipe ?? pend.recipe) : s!.recipe);
  const done = $derived(s?.status === 'done');
  const journalEntry = $derived(s?.journal && (journal.list.find(e => e.id === s.journal!.id) ?? s.journal));
  const method = $derived(methodById(recipe.method));
  const yieldBased = $derived(!!method?.yieldBased);
  const end = $derived(recipe.timeSec * 1000);
  const plan = $derived(s ? planMs(s, brew.now) : 0);
  const f = $derived(frame(recipe, plan));
  const live = $derived(f.done ? null : f); // the segment in progress, none at or past the end
  const paused = $derived(s?.status === 'paused');
  // Past the planned end the clock keeps running (drawdown) until "Drawdown done".
  const overtime = $derived(!!s && !done && f.done);
  const over = $derived(overtime ? overMs(s!, brew.now) : 0);

  const details = (x: Step, duration = true, shown: { kind: string }[] = []) => [
    x.valve && !shown.some(c => c.kind === 'valve') && (L === 'pl' ? (x.valve === 'open' ? 'Zawór otwarty' : 'Zawór zamknięty') : x.valve === 'open' ? 'Valve open' : 'Valve closed'),
    x.tempC != null && !shown.some(c => c.kind === 'temp') && fmtTemp(x.tempC, U), duration && x.durationSec && (L === 'pl' ? `nalewaj ${x.durationSec} s` : `pour for ${x.durationSec} s`)].filter(Boolean).join(' · ');

  // Every segment of the plan as one row (same grouping as frame), then the steps at the planned end.
  type Row = { i: number; at: number; title: string; target: string | null; inc: string | null; changes: string[]; lines: string[]; meta: string };
  function row(group: Step[], i: number, at: number): Row {
    const title = at === end ? tr(L, 'drawdown') : stepTitle(recipe.steps, group, i)[L];
    const t = yieldBased ? null : stepTarget(recipe.steps, group);
    const target = yieldBased ? (i === 1 ? targetText({ to: recipe.water, first: true }, L, U, true) : null) : t && targetText(t, L, U);
    const ch = stepChanges(recipe.steps, recipe.tempC, group);
    const copies = group.map(x => ({ c: stepCopy(x, L, title, !!t), x }));
    return { i, at, title, target, inc: incrementText(t?.delta ?? null, L, U), changes: ch.map(c => changeText(c, L, U)),
      lines: copies.map(({ c }) => c.text).filter((x): x is string => !!x), meta: copies.map(({ c, x }) => details(x, c.duration, ch)).filter(Boolean).join(' · ') };
  }
  const rows = $derived.by(() => {
    const starts = boundaries(recipe);
    const out = starts.map((at, k) => row(recipe.steps.filter(x => x.at * 1000 === at), k + 1, at));
    const terminal = recipe.steps.filter(x => x.at * 1000 === end);
    if (terminal.length) out.push(row(terminal, starts.length + 1, end));
    return out;
  });
  // Current row: the frame's segment; in overtime the steps at the end (drawdown), if the recipe has them.
  const currentRow = $derived(done ? -1 : !live ? (rows.at(-1)?.at === end ? rows.length : -1) : live.index);
  const stateOf = (r: Row) => (done || (currentRow > 0 ? r.i < currentRow : f.done) ? 'done' : r.i === currentRow && !pend ? 'current' : 'upcoming');

  const pct = $derived(end > 0 ? Math.min(100, Math.floor((plan / end) * 100)) : 100);
  const marks = $derived(end > 0 ? boundaries(recipe).slice(1).map(b => (b / end) * 100) : []);
  const stepT = $derived(!live || yieldBased ? null : stepTarget(recipe.steps, live.current));
  // A pour (or an espresso shot) counts up to its target; every other segment counts down the time left.
  const clock = $derived(live ? segmentClock(live, !!stepT || yieldBased) : null);
  const time = $derived(pend ? fmtClock(0) : overtime ? '+' + fmtClock(over) : clock ? fmtClock(clock.ms) : '');
  const caption = $derived(pend ? `${tr(L, 'total')} ${fmtClock(end)}` : overtime ? tr(L, 'overPlan') : !live ? '' : clock?.left ? tr(L, 'left') : `${tr(L, 'of')} ${fmtClock(live.duration)}`);
  const extra = $derived(extraText(recipe, L, U));

  // Countdown before the clock starts: 3, 2, 1, then Start. Nothing is stored until then.
  let count = $state<number | null>(null);
  let countTimer: ReturnType<typeof setInterval> | null = null;
  function stopCount() { if (countTimer) clearInterval(countTimer); countTimer = null; count = null; }
  $effect(() => () => stopCount());
  function go() {
    if (!settings.countdown) { void confirmBrew(); return; }
    count = 3; feedback('select');
    countTimer = setInterval(() => {
      if (count! > 1) { count = count! - 1; feedback('select'); return; }
      stopCount(); void confirmBrew(); // startBrew gives the one start signal
    }, 1000);
  }
  function cancel() { stopCount(); cancelPending(); brew.visible = false; }

  const announce = $derived(pend ? (count != null ? String(count) : `${recipe.name[L]}. ${tr(L, 'start')}`)
    : done || !live ? tr(L, overtime ? 'drawdown' : 'brewDone')
    : [`${tr(L, 'step')} ${live.index} / ${live.count}: ${rows[live.index - 1]?.title ?? ''}`, ...(rows[live.index - 1]?.changes ?? []), paused ? tr(L, 'paused') : ''].filter(Boolean).join('. '));

  let width = $state(390), height = $state(800), barH = $state(56), actionsH = $state(80), contentW = $state(350);
  const wide = $derived(width >= 640 && width > height);
  // About 0.55 × the window width (smaller than the 1.19 ring), so the bar and the step list fit under it.
  // Floor: 160, grown with the text size so the clock never ends up smaller than the text around it (200 % scrolls instead).
  const textScale = parseFloat(getComputedStyle(document.documentElement).fontSize) / 16 || 1;
  const floor = $derived(Math.min(160 * textScale, wide ? width * 0.36 : contentW));
  const D = $derived(Math.floor(Math.max(floor, wide ? Math.min(width * 0.32, 300, height - barH - actionsH - 120) : Math.min(width * 0.55, 260, contentW))));
  const R = $derived(D / 2 - 4);
  // Clock fits the inner ring: tabular digits ≈ 0.62 em, colons ≈ 0.32 em at 76 px.
  const clockRem = (t: string) => { const em = [...t].reduce((a, ch) => a + (ch === ':' ? 0.32 : ch === '+' ? 0.6 : 0.62), 0); return Math.min(4.75, Math.floor(((D - 52) * 0.9) / em) / (16 * textScale)); };
  const C = $derived(2 * Math.PI * (R - 3));
  const ticks = Array.from({ length: 60 }, (_, i) => i);
  const pt = (deg: number, r: number) => { const t = (deg * Math.PI) / 180; return [D / 2 + r * Math.sin(t), D / 2 - r * Math.cos(t)]; };
  const ring = $derived(pend ? 0 : f.done ? 1 : f.progress);

  // The current row scrolls into view on every step change (smooth unless reduced motion); the user may scroll freely between.
  let list = $state<HTMLElement>();
  $effect(() => {
    const i = currentRow;
    if (!list || i < 1) return;
    const el = list.querySelector<HTMLElement>(`[data-row="${i}"]`);
    if (!el) return;
    const behavior = matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth';
    list.scrollTo({ top: Math.max(0, el.offsetTop - 8), behavior });
  });
  // One red rule glides to the current row (CSS transition, off under reduced motion); re-measured when rows resize.
  let mark = $state<{ y: number; h: number } | null>(null);
  $effect(() => {
    void currentRow; void pend; void done;
    if (!list) return;
    const measure = () => { const el = list?.querySelector<HTMLElement>('[aria-current=step]'); mark = el ? { y: el.offsetTop, h: el.offsetHeight } : null; };
    measure();
    const ro = new ResizeObserver(measure);
    for (const li of list.querySelectorAll('.steprow-item')) ro.observe(li);
    return () => ro.disconnect();
  });

  let dialog = $state<HTMLDialogElement>();
  let root = $state<HTMLElement>();
  const opener = document.activeElement as HTMLElement | null;
  $effect(() => { root?.focus(); return () => opener?.focus?.(); });
  let intent: 'end' | 'finish' = 'end';
  function ask(i: 'end' | 'finish') { intent = i; dialog?.showModal(); }
  function next() { if (nextBrew()) ask('finish'); }
  function close() { if (pend) cancel(); else brew.visible = false; }
  function confirmEnd() {
    dialog?.close();
    if (s?.status === 'done') return;
    if (intent === 'finish') finishBrew(); // "next" on the last segment: keep the result screen
    else endBrew();
  }
  // The session's own start snapshot, saved or not, never Recent; an old session without one keeps the Recent path.
  function repeat() {
    const id = s!.recipe.id, start = s!.journal?.brewSnapshot;
    if (start) keepRepeat(start, s!.journal?.waterSnapshot);
    endBrew();
    goto(resolve('/recipe') + '?id=' + encodeURIComponent(id) + (start ? '&repeat=1' : '&last=1'), { replace: true });
  }
  function finished() { endBrew(); goto(resolve('/'), { replace: true }); }
  // After "Save and finish" the entry is stored; the end screen stays for Share brew until Done.
  let savedEntry = $state(false), savingEntry = $state(false);
  let passport = $state<ReturnType<typeof journalShare> | null>(null);
  function sharePassport() {
    const e = journal.list.find(x => x.id === s?.journal?.id);
    if (e) passport = journalShare($state.snapshot(e), beans.list.find(b => b.id === e.beanId)?.roaster ?? null);
  }
</script>

<svelte:window bind:innerWidth={width} bind:innerHeight={height} onkeydown={(e) => { if (e.key === 'Escape' && !dialog?.open) close(); }} />

<div class="session brew" role="dialog" aria-modal="true" aria-labelledby="sess-title" tabindex="-1" bind:this={root}>
  <header bind:offsetHeight={barH}>
    <p id="sess-title" class="t-row">{method?.name[L]} · {recipe.name[L]}</p>
    <button class="icon-btn" aria-label={tr(L, pend ? 'cancel' : 'close')} onclick={() => (pend ? cancel() : done ? finished() : ask('end'))}><Icon name="close" /></button>
  </header>
  <p class="sr-only" aria-live="polite">{announce}</p>

  {#if s && done}
    <div class="body">
      <p class="t-label accent">{tr(L, 'brewDone')}</p>
      <h1 class="t-action">{recipe.name[L]}</h1>
      {#each f.done ? f.terminal : [] as x}
        {@const t = stepTarget(s.recipe.steps, [x])}
        <p class="t-body">{t ? targetText(t, L, U, yieldBased) : x.text[L]}</p>
        {#if t}<p class="t-caption muted">{x.text[L]}</p>{/if}
        {#if details(x)}<p class="t-caption muted">{details(x)}</p>{/if}
      {/each}
      {#if s.recipe.bypass}<p class="t-action">Bypass · {fmtMass(s.recipe.bypass, U)}</p>{/if}
      <div class="hr"></div>
      <p class="t-label muted">{tr(L, 'totalTime')}</p>
      <p class="t-clock">{fmtClock(activeMs(s, brew.now))}</p>
      {#if settings.journal && journalEntry && !savedEntry}
        {#key journalEntry.id}<JournalForm entry={journalEntry} finish formId="session-journal" externalActions bind:busy={savingEntry} onclose={finished} onsaved={() => (savedEntry = true)} />{/key}
      {/if}
      {#if savedEntry}<p class="t-caption accent" role="status">{tr(L, 'journalSaved')}</p>{/if}
    </div>
    <div class="actions">
      {#if settings.journal && journalEntry && !savedEntry}
        <button class="primary" type="submit" form="session-journal" disabled={savingEntry}>{tr(L, 'saveAndFinish')}</button>
        <button class="outline" disabled={savingEntry} onclick={finished}>{tr(L, 'skip')}</button>
      {:else}
        <button class="outline" onclick={repeat}>{tr(L, 'repeat')}</button>
      {/if}
      {#if savedEntry}<button class="outline" onclick={sharePassport}>{tr(L, 'shareBrew')}</button>{/if}
      {#if !settings.journal || !journalEntry || savedEntry}
        <button class="primary" onclick={finished}><Icon name="check" />{tr(L, 'done')}</button>
      {/if}
    </div>
  {:else}
    <div class="body live" class:wide bind:clientWidth={contentW}>
      <div class="top">
        <div class="steprow">
          <p class="t-label">{#if pend}{tr(L, 'steps')} · {boundaries(recipe).length}{:else if !live}<span class="accent">{tr(L, 'drawdown')}</span>{:else}{tr(L, 'step')} {live.index} / {live.count}{/if}{#if paused}<span class="accent">{' · ' + tr(L, 'paused')}</span>{/if}</p>
          {#if s}<p class="t-meta muted">{tr(L, 'total')} {fmtClock(activeMs(s, brew.now))}</p>{/if}
        </div>
        <div class="dial" style:width="{D}px" style:height="{D}px">
          <svg width={D} height={D} viewBox="0 0 {D} {D}" aria-hidden="true">
            {#each ticks as i}
              {@const len = i % 5 === 0 ? 12 : 6}
              {@const [x1, y1] = pt(i * 6, R - 10)}
              {@const [x2, y2] = pt(i * 6, R - 10 - len)}
              <line {x1} {y1} {x2} {y2} stroke-width={i % 5 === 0 ? 2 : 1} />
            {/each}
            <circle class="arc" cx={D / 2} cy={D / 2} r={R - 3} stroke-dasharray="{ring * C} {C}" transform="rotate(-90 {D / 2} {D / 2})" />
          </svg>
          <div class="centre" class:paused>
            {#if count != null}
              {#key count}<span class="t-clock count" style:font-size="{Math.min(120, Math.floor((D - 52) * 0.7)) / 16}rem" style:line-height="1">{count}</span>{/key}
            {:else}
              <span class="t-clock" class:accent={overtime} style:font-size="{clockRem(time)}rem" style:line-height="1.1">{time}</span>
              <!-- The caption follows the clock; the ring grows with default text size. -->
              <span class="of" style:font-size="{clockRem(time) * 24 / 76}rem">{caption}</span>
            {/if}
          </div>
        </div>
        {#if !pend && stepT}<p class="t-active-target active-target">{targetText(stepT, L, U, yieldBased)}</p>{/if}
        <div class="progress">
          <div class="bar" role="progressbar" aria-label={tr(L, 'progress')} aria-valuemin="0" aria-valuemax="100" aria-valuenow={pct}>
            <div class="fill" style:width="{pct}%"></div>
            {#each marks as m}<span class="mark" style:left="{m}%"></span>{/each}
          </div>
          <p class="t-meta progress-label">
            <span>{pct} %</span>
            <span class="muted">{overtime ? `+${fmtClock(over)} ${tr(L, 'overPlan')}` : `${fmtClock(Math.max(0, end - plan))} ${tr(L, 'left')}`}</span>
          </p>
        </div>
      </div>
      <ol class="steps" bind:this={list} aria-label={tr(L, 'steps')}>
        {#each rows as r (r.i)}
          {@const st = stateOf(r)}
          <li class="steprow-item {st}" data-row={r.i} aria-current={st === 'current' ? 'step' : undefined}>
            <span class="at t-meta">{fmtClock(r.at)}</span>
            <div class="what">
              <p class="t-row name">{r.title}{#if st === 'done'}<span class="sr-only"> · {tr(L, 'stepDone')}</span>{/if}</p>
              {#if r.target}<p class="tgt" class:t-next-target={st === 'current'}>{r.target}{#if r.inc}{' '}<span class="muted inc">{r.inc}</span>{/if}</p>{/if}
              {#each r.changes as c}<p class="t-meta accent change">{c}</p>{/each}
              {#each r.lines as l}<p class="t-instruction instr">{l}</p>{/each}
              {#if r.meta}<p class="t-meta muted">{r.meta}</p>{/if}
            </div>
            {#if st === 'done'}<span class="tick" aria-hidden="true"><Icon name="check" /></span>{/if}
          </li>
        {/each}
        {#if extra}<li class="extra t-meta muted">{extra}</li>{/if}
        {#if mark}<li class="marker" aria-hidden="true" style:transform="translateY({mark.y}px)" style:height="{mark.h}px"></li>{/if}
      </ol>
    </div>
    <div class="actions" class:wide bind:offsetHeight={actionsH}>
      {#if pend}
        {#if count != null}
          <button class="outline" onclick={stopCount}>{tr(L, 'cancel')}</button>
        {:else}
          <button class="primary" onclick={go}><Icon name="play" />{tr(L, 'start')}</button>
        {/if}
      {:else}
        {#if paused}
          <button class={overtime ? 'icon-btn round' : 'outline'} aria-label={overtime ? tr(L, 'resume') : undefined} onclick={resumeBrew}><Icon name="play" />{#if !overtime}{tr(L, 'resume')}{/if}</button>
        {:else}
          <button class={overtime ? 'icon-btn round' : 'outline'} aria-label={overtime ? tr(L, 'pause') : undefined} onclick={pauseBrew}><Icon name="pause" />{#if !overtime}{tr(L, 'pause')}{/if}</button>
        {/if}
        {#if overtime}
          <button class="primary" onclick={finishBrew}><Icon name="check" />{tr(L, 'drawdownDone')}</button>
        {:else}
          <button class="icon-btn round" aria-label={tr(L, 'nextStep')} onclick={next}><Icon name="next" /></button>
        {/if}
      {/if}
    </div>
  {/if}

  {#if passport}<ShareSheet doc={passport.doc} linkable={passport.linkable} onclose={() => (passport = null)} />{/if}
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
    padding: env(safe-area-inset-top) var(--edge) calc(16px + env(safe-area-inset-bottom)); outline: none; view-transition-name: brew-session; }
  /* Into the brew screen: View Transitions where the browser has them (recipe Start), else a CSS slide-up + fade. */
  :global(::view-transition-new(brew-session)) { animation: sess-in 320ms cubic-bezier(0.2, 0, 0, 1) both; }
  @supports not (view-transition-name: none) {
    @media (prefers-reduced-motion: no-preference) { .session { animation: sess-in 320ms cubic-bezier(0.2, 0, 0, 1) both; } }
  }
  @media (prefers-reduced-motion: reduce) { :global(::view-transition-group(*), ::view-transition-old(*), ::view-transition-new(*)) { animation: none !important; } }
  @keyframes -global-sess-in { from { opacity: 0; transform: translateY(48px); } to { opacity: 1; transform: none; } }
  header { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: var(--bar); margin-right: -12px; }
  header p { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  header .icon-btn { flex-shrink: 0; } /* a long title never narrows Close below 48 px */
  .body { flex: 1; display: flex; flex-direction: column; gap: 8px; width: 100%; max-width: var(--max); margin: 0 auto; }
  /* The list scrolls inside the screen while ring, bar and list fit; when they do not (short window, large text) the screen scrolls. */
  .body.live { flex: 1 1 0; gap: 0; }
  .body.wide { display: grid; grid-template-columns: auto 1fr; column-gap: 32px; max-width: 960px; align-items: stretch; }
  .top { display: flex; flex-direction: column; gap: 8px; flex: none; }
  .dial { position: relative; align-self: center; margin: 0; flex: none; }
  .dial line { stroke: var(--fg); }
  .arc { fill: none; stroke: var(--accent); stroke-width: 6px; }
  .centre { position: absolute; inset: 0; display: grid; place-content: center; justify-items: center; text-align: center; }
  .centre.paused .t-clock { color: var(--muted); }
  .steprow { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: baseline; column-gap: 16px; }
  .of { line-height: 1.25; font-weight: 600; color: var(--muted); }
  @media (prefers-reduced-motion: no-preference) { .count { animation: count-in 900ms ease-out both; } }
  @keyframes count-in { from { opacity: 0; transform: scale(1.3); } 30% { opacity: 1; transform: none; } }
  .progress { padding: 8px 0 12px; }
  .bar { position: relative; height: 8px; background: var(--hair); }
  .fill { position: absolute; inset: 0 auto 0 0; background: var(--accent); }
  .mark { position: absolute; top: 0; bottom: 0; width: 2px; margin-left: -1px; background: var(--bg); }
  .progress-label { display: flex; justify-content: space-between; gap: 16px; margin-top: 8px; font-variant-numeric: tabular-nums; }
  .steps { list-style: none; margin: 0; padding: 0; border-top: 2px solid var(--line); flex: 1 1 0; min-height: 10rem; overflow-y: auto; position: relative; overscroll-behavior: contain; }
  @media (prefers-reduced-motion: no-preference) { .steps { scroll-behavior: smooth; } }
  .steprow-item { display: grid; grid-template-columns: 3.5em minmax(0, 1fr) auto; column-gap: 12px; padding: 12px 0 12px 12px; border-bottom: 1px solid var(--hair); border-left: 4px solid transparent; }
  .steprow-item .at { font-variant-numeric: tabular-nums; padding-top: 2px; }
  .steprow-item.done { opacity: 0.55; }
  .marker { position: absolute; top: 0; left: 0; width: 4px; background: var(--accent); pointer-events: none; }
  @media (prefers-reduced-motion: no-preference) { .marker { transition: transform 300ms cubic-bezier(0.2, 0, 0, 1), height 300ms cubic-bezier(0.2, 0, 0, 1); } }
  .steprow-item.current .name, .steprow-item.current .tgt { font-weight: 800; }
  .steprow-item.upcoming .name { font-weight: 600; }
  .tgt { font-weight: 600; font-variant-numeric: tabular-nums; }
  .active-target { text-align: center; }
  .inc { display: block; font-weight: 600; font-size: 0.875rem; }
  .instr { color: var(--fg); margin-top: 4px; }
  .change { font-weight: 700; margin-top: 2px; }
  .tick { color: var(--fg); padding-top: 2px; }
  .extra { padding: 12px 0; }
  @media (max-width: 16em) {
    .steprow-item { grid-template-columns: minmax(0, 1fr) auto; }
    .steprow-item .at { grid-column: 1 / -1; }
    .actions { flex-wrap: wrap; }
    .actions .primary { flex-basis: 100%; }
  }
  .body.wide .top { grid-column: 1; }
  .body.wide .steps { grid-column: 2; min-height: 0; max-height: calc(100dvh - var(--bar) - var(--primary-h) - 64px); }
  .hr { border-top: 2px solid var(--line); margin: 12px 0 4px; }
  .actions { display: flex; gap: 16px; align-items: center; width: 100%; max-width: var(--max); margin: 16px auto 0; position: sticky; bottom: 0; background: var(--bg); padding-top: 8px; }
  .actions::after { content: ''; position: absolute; top: 100%; left: 0; right: 0; height: calc(16px + env(safe-area-inset-bottom)); background: var(--bg); }
  .actions .outline, .actions .primary { flex: 1; min-height: var(--primary-h); display: flex; align-items: center; justify-content: center; gap: 12px; font-size: 1.25rem; }
  .outline { border: 2px solid var(--fg); border-radius: var(--radius); }
  .actions.wide { max-width: 960px; }
  .round { width: var(--primary-h); height: var(--primary-h); border: 2px solid var(--fg); border-radius: var(--radius); flex: none; }
  .confirm { background: var(--bg); color: var(--fg); border: 2px solid var(--line); border-radius: var(--radius); padding: 24px; max-width: 360px; }
  .confirm::backdrop { background: rgb(0 0 0 / 0.7); }
  .row-btns { display: flex; gap: 12px; margin-top: 24px; justify-content: flex-end; }
</style>
