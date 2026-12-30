<script lang="ts">
  import { tick, untrack } from 'svelte';
  import { page } from '$app/state';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { verificationOf, recipes, methodById, description, grinders, grindDescriptors, type Recipe, type Step } from '#lib/data.ts';
  import { scalingContext, ENGINE, retention, brewCup, kasuya, ratioOf, grindSetting, grindLabel, exceedsCapacity, capacityLimit, ratioShown, ratioInUse, ratioToKeep, showField, setField, fieldValue, type Entry, type Mode } from '#lib/brew.ts';
  import { planBrew } from '#lib/recipes.ts';
  import { settings, mine, addMine, storageStatus } from '#lib/settings.svelte.ts';
  import { ownedGrinders, pickGrinder } from '#lib/gear.ts';
  import { feedback } from '#lib/sensory.ts';
  import { verificationText, verificationNote, tr, trf } from '#lib/i18n.ts';
  import { fmt, fmtMass, fmtTemp, fmtTime, toGrams, fromGrams } from '#lib/units.ts';
  import { community } from '#lib/community.svelte.ts';
  import { suggestLink, reportUrl, copyText } from '#lib/community.ts';
  import { swiss, brew, beans, journal, waters, myGrinders, prepareBrew, isFavorite, toggleFavorite, type Last } from '#lib/swiss.svelte.ts';
  import { carry, current, journalGrinder, observedRange, parseSetting, snapshotGrinderId } from '#lib/grinder.ts';
  import { sourceText, estimateText, grinderName, showName, rangeText, resolveGrinder, settingRange, showsUm } from '#lib/grinder-copy.ts';
  import { pickable, profileResult, repeatWater, snapshotFor, waterList, type WaterProfile } from '#lib/waterProfiles.ts';
  import { hardText } from '#lib/water-copy.ts';
  import DialControl from '#lib/DialControl.svelte';
  import Icon from '#lib/Icon.svelte';
  import JournalForm from '#lib/JournalForm.svelte';
  import ShareSheet from '#lib/ShareSheet.svelte';
  import { brewDoc, recipeDoc, type ShareDoc } from '#lib/share.ts';
  import { cardRecommendation, repeatTemps, type Suggestion } from '#lib/insight.ts';
  import { changeUnavailableText, recommendationText } from '#lib/insight-copy.ts';
  import { bestFor, repeatGrind, journalRestore, journalSnapshot, type JournalEntry } from '#lib/journal.ts';
  import { applyChange, applyEntryChange, shiftSteep, captureSnapshot, directPlan, replanSnapshot, takeRepeat, takeRepeatWater, validSnapshot } from '#lib/snapshot.ts';

  const id = page.url.searchParams.get('id');
  const original: Recipe | undefined = recipes.find((r) => r.id === id) ?? mine.list.find((r) => r.id === id) ?? community.list.find((r) => r.id === id);
  // "Recent" restores the last started configuration; a plain open starts from the recipe.
  const repeated = journal.list.find(e => e.id === page.url.searchParams.get('journal') && e.recipeId === id);
  // Exact Repeat (FIX-006): the journal entry's start snapshot, or the ended session's one (session-completion Repeat, saved
  // or not). It is shown and started as stored: no recipe lookup, no calc / scaleTo / planBrew until the user edits a mass or the ratio.
  const source = repeated?.brewSnapshot ?? (page.url.searchParams.has('repeat') ? takeRepeat() : null);
  const exact = source && source.recipe.id === id ? source : null;
  // Opened from a share link ("Open this brew"): imported content, never trusted.
  const sharedOpen = page.url.searchParams.has('shared');
  // "Brew again with this change": the same record the journal card shows (same journal, recipe and bean); revert opens its own entry.
  const rec = repeated && page.url.searchParams.has('change')
    ? cardRecommendation(repeated, journal.list, exact?.recipe ?? original ?? null, { bean: beans.list.find(b => b.id === repeated.beanId) ?? null }) : null;
  const change = rec && rec.kind !== 'none' && rec.kind !== 'keep' && rec.kind !== 'revert' ? { kind: rec.kind, delta: rec.delta, reason: rec.reason } : null;
  // Journal Repeat: a grind change starts from the entry's recorded actual grind (BUG-008); session-completion Repeat from its start setting.
  const applied = exact ? (repeated?.brewSnapshot ? applyEntryChange({ ...repeated, brewSnapshot: exact }, change, settings.lang) : applyChange(exact, change, settings.lang)) : null;
  const snap = applied?.snapshot ?? null; // the preview: a deep copy, the stored snapshot never changes
  // A legacy entry (no snapshot) rebuilds from today's recipe, disclosed below.
  const rebuilt = !!repeated && !snap;
  const restore = snap ? null : repeated ? journalRestore(repeated) : page.url.searchParams.has('last') && swiss.last?.recipeId === id ? $state.snapshot(swiss.last) : null;
  const k0 = snap ? snap.kasuya : restore?.kasuya;
  let balance = $state(k0?.balance ?? 60), strength = $state(Math.min(k0?.strength ?? 3, 3)), roast = $state(k0?.roast ?? 93);
  const base = $derived.by(() => {
    if (snap) return snap.recipe;
    if (!original) return undefined;
    let recipe = kasuya(original, balance, strength, roast);
    if (!repeated) return recipe;
    // Explicit step temperatures move by the same offset; never above 100 °C or below 0 °C.
    const temps = repeatTemps(repeated, recipe, change);
    // Steep: the plan and every step after the last pour move (snapshot entries change in applyChange).
    if (change?.kind === 'steep') recipe = shiftSteep(recipe, change.delta);
    return { ...recipe, tempC: temps.tempC, steps: recipe.steps.map((st, i) => temps.steps[i] == null ? st : { ...st, tempC: temps.steps[i]! }) };
  });
  const method = methodById(snap?.recipe.method ?? original?.method ?? '');
  // A snapshot keeps its historical method semantics; today's method only names it.
  const absorption = snap ? snap.method.absorption : method?.absorption ?? 2;
  const yieldBased = snap ? snap.method.yieldBased : !!method?.yieldBased;
  const L = $derived(settings.lang);
  const U = $derived(settings.units);

  // The field the user last set and its exact grams plan the brew; the segment only picks the field the dial shows,
  // so switching Coffee / Water / Cup without an edit never changes the recipe (see Entry in brew.ts).
  const input = snap?.input ?? restore;
  let entry: Entry = $state(input ? { mode: input.mode, value: input.value, shown: input.mode } : { mode: 'dose', value: original?.dose ?? 15, shown: 'dose' });
  // The catalog description of the base recipe (not of a scaled or adjusted brew); none for own or community ones.
  const desc = $derived(original ? description(original.id, L) : null);
  // Collapsed to 3 lines with the end of the last line fading out; More / Less only when it does not fit.
  let descOpen = $state(false), descLong = $state(false), descW = $state(0);
  let descEl = $state<HTMLElement>();
  $effect(() => {
    void desc; void descW; void L;
    if (!descEl || descOpen) return;
    descLong = descEl.scrollHeight > descEl.clientHeight + 1;
  });
  const mode = $derived(entry.shown);
  // Untouched, the field stands for the restored or the recipe's exact ratio (30 g → 500 g although it shows 16.7);
  // once edited, the typed number counts. The 1-decimal text is never parsed back into the calculation.
  const initialRatio = snap ? snap.ratio : restore?.ratio == null ? null : restore.ratio + (change?.kind === 'ratio' ? change.delta : 0);
  let restoredRatio = $state(initialRatio);
  const ratioBase = snap?.recipe ?? original;
  let ratioText = $state(fmt(ratioBase ? ratioShown(ratioBase, initialRatio) : 16, 1).replace(/\s/g, ''));
  let ratioTouched = $state(false);
  const r = $derived(base ? ratioInUse(base, ratioText, ratioTouched, restoredRatio) : NaN);
  let badText = $state(false);

  // One plan for the preview, Start, Save and Recent; invalid input (or a scaled copy that would not read back) blocks.
  // A snapshot is used as stored while its input and ratio are untouched; an edit re-plans it with its captured retention.
  const unchanged = $derived(!!snap && entry.mode === snap.input.mode && entry.value === snap.input.value && r === snap.ratio);
  const plan = $derived(snap ? (unchanged ? directPlan(snap) : replanSnapshot(snap, entry.mode, entry.value, r))
    : base ? planBrew(base, entry.mode, entry.value, r, absorption) : null);
  const res = $derived(plan?.res ?? { dose: 0, water: 0, beverage: 0 });
  const valid = $derived(!badText && !!plan?.ok);
  const overCapacity = $derived(valid && !!base && exceedsCapacity(base, res.water));
  const scalingNote = $derived(valid && base ? scalingContext(base, res.dose, res.water) : null);
  // Capacity and dose range only warn; only invalid input blocks start and save.
  const canStart = $derived(valid);
  const scaled = $derived(valid ? plan!.recipe : base);

  const step = $derived(U === 'imperial' ? 0.01 : mode === 'dose' ? 0.1 : 1);
  const display = (g: number) => Number(fromGrams(g, U).toFixed(U === 'imperial' ? 2 : mode === 'dose' ? 1 : 0));
  const defaultG = $derived(base ? (mode === 'dose' ? base.dose : mode === 'water' ? base.water : snap ? snap.cup : brewCup(base, 'dose', base.dose, ratioOf(base), absorption).beverage) : 1);
  const fieldLabel = (m: Mode) => tr(L, m === 'dose' ? 'coffee' : m === 'water' ? (yieldBased ? 'yield' : 'waterIn') : 'beverage');

  const owned = $derived(ownedGrinders(settings.grinders, myGrinders.list));
  // Brew again on the physical grinder the entry recorded, while it is still mine; else its model.
  const repeatedOn = repeated?.grinderInstanceId && myGrinders.list.some(x => x.id === repeated.grinderInstanceId && !x.archived) ? repeated.grinderInstanceId : null;
  let chosenGrinder = $state<string | null>(repeated && !snap ? repeatedOn ?? journalRestore(repeated).grinderId : null);
  let repeatGrindActive = $state(true), grinderPicked = $state(false);
  // A snapshot keeps its recorded grinder, even one gone from the catalog; only picking another one substitutes it.
  // Its physical grinder (calibration, personal range, the calibration hint, the saved instance) resolves separately.
  const keepGrinder = $derived(!!snap && !grinderPicked);
  const grinderId = $derived(keepGrinder ? snapshotGrinderId(snap!.grinder?.id ?? null, repeated?.grinderInstanceId, myGrinders.list) : chosenGrinder ?? pickGrinder(owned, settings.grinderDefault, settings.grinder));
  const picked = $derived(resolveGrinder(grinderId, myGrinders.list));
  const grinder = $derived(picked.model ?? undefined);
  const instance = $derived(picked.instance);
  const cal = $derived(instance ? current(instance) : null);
  // The input and ratio the "Brew again with this change" preview set; any later mass or ratio edit leaves them.
  const preview = untrack(() => ({ mode: entry.mode, value: entry.value, ratio: r }));
  // Stored with the brew only while the change is still applied (and really changed the preview): picking a bean or another grinder,
  // or editing a mass or the ratio (even back to the original), drops it.
  const suggestion = $derived<Suggestion | null>(repeated && change && repeatGrindActive && !grinderPicked && (!applied || applied.applied) && (change.kind === 'grind' || change.kind === 'temp' || change.kind === 'ratio')
    && entry.mode === preview.mode && entry.value === preview.value && r === preview.ratio
    ? { kind: change.kind, delta: change.delta, reason: change.reason, from: repeated.id } : null);
  const snapGrind = $derived(keepGrinder && repeatGrindActive ? snap!.grinder?.settingText ?? null : null);
  const repeatedGrind = $derived(snap ? snapGrind : repeatGrindActive && repeated && grinder?.id === repeated.grinderId ? repeatGrind(repeated, change?.kind === 'grind' ? change.delta : 0, L) : null);
  const wasGrind = exact ? exact.grinder?.settingText : repeated?.grind;
  const startGrinder = $derived(keepGrinder ? (snap!.grinder ? { ...snap!.grinder, settingText: repeatedGrind } : null)
    : grinder ? { id: grinder.id, name: instance?.name ?? grinder.name, settingText: repeatedGrind } : null);
  // Grind panel (GRIND-004): the recipe as a setting, the µm estimate (never on a notation-only grinder), the personal range.
  const setRange = $derived(base && grinder ? settingRange(grinder, cal, base.grindUm) : null);
  const umShown = $derived(!grinder || showsUm(grinder, cal));
  let umWhy = $state(false);
  // Repeat of an entry brewed on an older calibration of this grinder: today's matching reading, the entry stays as it is.
  const carried = $derived.by(() => {
    const e = repeated;
    if (!e?.grinderInstanceId || !instance || !grinder || instance.id !== e.grinderInstanceId || e.calibrationRev == null || e.calibrationRev === current(instance).rev) return null;
    const s = parseSetting(grinder, e.grind), c = s == null ? null : carry(grinder, instance, e.calibrationRev, s);
    return c ? trf(L, 'calibrationChanged', { label: (c.exact ? '' : '≈ ') + c.label }) : null;
  });
  const descriptor = $derived(base && grindDescriptors.find((d) => (base.grindUm[0] + base.grindUm[1]) / 2 <= d.maxUm));

  // Water (Water Lab): None, the built-ins and the active profiles; the brew records a snapshot of the pick when it is planned.
  // Journal Repeat: the entry's water; session-completion Repeat: the ended session's water (carried with its snapshot).
  const repeatSnapWater = repeated ? repeated.waterSnapshot ?? null : exact && page.url.searchParams.has('repeat') ? takeRepeatWater() : null;
  const repeatedWater = repeatSnapWater ? repeatWater(repeatSnapWater, waters.list) : null;
  let waterPick = $state(repeatedWater ? repeatedWater.pick ?? '' : pickable(settings.brewWater, waters.list) ?? '');
  const waterChoices = $derived(waterList(waters.list));
  const waterNote = $derived.by(() => {
    const s = repeatSnapWater, rw = repeatedWater;
    if (!s || !rw?.note || rw.note === 'same') return null;
    const was = `${hardText(s.result.gh, settings.hardness, L)} / ${hardText(s.result.kh, settings.hardness, L)}`;
    if (rw.note === 'changed') {
      const cur = waters.list.find(p => p.id === s.profileId), r = cur ? profileResult(cur) : null;
      return tr(L, 'waterRepeatChanged').replace('{was}', was).replace('{now}', r ? `${hardText(r.gh, settings.hardness, L)} / ${hardText(r.kh, settings.hardness, L)}` : '—');
    }
    return tr(L, 'waterRepeatGone').replace('{name}', s.name).replace('{was}', was);
  });
  function chooseWater(value: string) {
    waterPick = value;
    settings.brewWater = value || null;
    feedback('select');
  }
  /** The water snapshot of the current pick (none while the module is off or nothing is picked). */
  const waterNow = () => (settings.water ? snapshotFor(waterPick, $state.snapshot(waters.list) as WaterProfile[]) : null);

  const availableBeans = $derived(beans.list.filter(b => !b.finished && !b.archived));
  // A repeated entry keeps its bean without re-applying bestFor over the restored brew.
  // ?bean= comes from the bean detail's Start.
  const repeatBeanId = snap ? snap.bean?.id : repeated ? repeated.beanId : page.url.searchParams.get('bean');
  let beanId = $state(repeatBeanId && beans.list.some(b => b.id === repeatBeanId && !b.finished && !b.archived) ? repeatBeanId : '');
  let beanPicked = $state(false);
  const chosenBean = $derived(availableBeans.find(b => b.id === beanId));
  // A snapshot keeps its recorded coffee, finished or deleted; only an explicit choice substitutes it.
  const startBean = $derived(snap && !beanPicked ? snap.bean ?? null : chosenBean ? { id: chosenBean.id, name: chosenBean.name } : null);
  const beanGone = $derived(!!snap && !beanPicked && !!snap.bean && !availableBeans.some(b => b.id === snap.bean!.id));
  const best = $derived(chosenBean && id ? bestFor(journal.list, id, chosenBean.id) : null);
  const personal = $derived(base && grinder ? observedRange(grinders, myGrinders.list, beans.list, journal.list,
    { grinderId: grinder.id, instanceId: instance?.id ?? null, method: base.method, recipeId: base.id, beanId: chosenBean?.id ?? null }) : null);
  function chooseBean(value: string) {
    repeatGrindActive = false;
    beanPicked = true;
    beanId = value;
    const saved = value && id ? bestFor(journal.list, id, value) : null;
    if (!saved) return;
    entry = { mode: 'dose', shown: 'dose', value: saved.dose };
    restoredRatio = saved.ratio;
    ratioText = fmt(saved.ratio, 1).replace(/\s/g, '');
    ratioTouched = false;
    badText = false;
    const restored = journalRestore(saved).grinderId;
    // A snapshot's recorded grinder gives way only to another known grinder of the bean's best brew (as on Android).
    if (!snap) chosenGrinder = restored;
    else if (restored && restored !== snap.grinder?.id) { chosenGrinder = restored; grinderPicked = true; }
  }

  function instruction(s: Step, lang: 'pl' | 'en') {
    const valve = lang === 'pl' && s.valve ? (s.valve === 'open' ? 'Otwarty' : 'Zamknięty') : s.valve;
    return [valve, s.tempC == null ? null : fmtTemp(s.tempC, U), s.text[lang], s.durationSec ? s.durationSec + ' s' : null].filter(Boolean).join(' · ');
  }
  const switchMode = (m: Mode) => { if (m !== entry.shown) { entry = showField(entry, m); feedback('select'); } };
  /** A recipe option (4:6 taste, strength, roast): select only on a real change. */
  const pick = <T,>(cur: T, v: T, set: (v: T) => void) => { if (cur !== v) { set(v); feedback('select'); } };
  // Canonical grams: the exact input in its own field, else the plan's result (the field's default while invalid).
  const dialG = $derived(valid || entry.shown === entry.mode ? fieldValue(entry, res) : defaultG);
  let copied: boolean | null = $state(null);
  function downloadPayload(payload: string) {
    const url = URL.createObjectURL(new Blob([payload], { type: 'application/json' }));
    const a = document.createElement('a'); a.href = url; a.download = 'dial-recipe.json'; a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  const last = (): Last => ({ recipeId: id!, mode: entry.mode, value: entry.value, ratio: ratioToKeep(ratioText, ratioTouched, restoredRatio),
    kasuya: original?.id === 'v60-kasuya-46' ? { balance, strength, roast } : null });
  const active = $derived(brew.s && brew.s.status !== 'done');
  /** The start configuration of what is on screen (snapshot.ts); the same for a journal draft and for Start. */
  function capture() {
    if (!scaled || !base || !canStart) return undefined;
    const s = captureSnapshot({ recipe: $state.snapshot(scaled) as Recipe, ratio: r, input: { mode: entry.mode, value: entry.value },
      method: snap ? snap.method : { id: base.method, absorption, yieldBased }, cup: res.beverage, retention: snap ? snap.retention : retention(base, absorption),
      kasuya: snap ? snap.kasuya ?? null : original?.id === 'v60-kasuya-46' ? { balance, strength, roast } : null,
      grinder: $state.snapshot(startGrinder), bean: $state.snapshot(startBean), engine: snap && unchanged ? snap.engine : ENGINE });
    return validSnapshot(s) ? s : undefined;
  }
  function start() {
    if (active) { brew.visible = true; return; }
    if (!scaled || !canStart) return;
    const args = [$state.snapshot(scaled) as Recipe, last(), { ratio: r, cup: res.beverage, grinder: grinderId ?? undefined, instance: instance?.id ?? null, grind: repeatedGrind, bean: chosenBean ? $state.snapshot(chosenBean) : undefined, suggestion, brewSnapshot: capture(), water: waterNow() }] as const;
    // Opens the brew screen with the Start button; the clock starts there. Animated with View Transitions where available.
    const open = () => prepareBrew(...args);
    if (!document.startViewTransition || matchMedia('(prefers-reduced-motion: reduce)').matches) open();
    else document.startViewTransition(async () => { open(); await tick(); });
  }

  let journalDraft = $state<JournalEntry | null>(null);
  let journalSaved = $state(false);
  function addJournal() {
    if (!canStart || !scaled) return;
    const brewSnapshot = capture(), waterSnapshot = waterNow();
    journalDraft = { ...journalSnapshot($state.snapshot(scaled) as Recipe, r, res.beverage, 'manual', Date.now()), ...(instance ? journalGrinder(null, $state.snapshot(instance)) : { grinderId: startGrinder?.id ?? null, grinderName: startGrinder?.name ?? null }),
      beanId: startBean?.id ?? undefined, bean: startBean?.name, grind: repeatedGrind, suggestion: suggestion ?? undefined, ...(brewSnapshot ? { brewSnapshot } : {}), ...(waterSnapshot ? { waterSnapshot } : {}) };
    journalSaved = false;
  }
  let saveName = $state('');
  let saved = $state(false);
  function saveMine() {
    if (!scaled || !canStart) return;
    const name = saveName.trim() || scaled.name[L];
    const copy: Recipe = { ...$state.snapshot(scaled), id: 'mine-' + Date.now(), name: { pl: name, en: name } };
    // Confirmed by the store: save; a failed write: reject; temporary mode (nothing stored): quiet.
    void addMine(copy).then(ok => { saved = ok; if (ok) feedback('save'); else if (!storageStatus.temporary) feedback('reject'); });
  }
  // Share (1.18.0): the recipe as it is while dose, ratio, input and 4:6 are untouched; otherwise this brew as a snapshot
  // with the coffee, grinder and water on screen (the share sheet's fields decide what goes). Never starts or saves anything.
  const untouched = $derived(!snap && !!original && entry.mode === 'dose' && entry.value === original.dose && !ratioTouched && restoredRatio == null
    && (original.id !== 'v60-kasuya-46' || (balance === 60 && strength === 3 && roast === 93)));
  let shareDoc = $state<ShareDoc | null>(null);
  function openShare() {
    if (!canStart || !original && !snap) return;
    if (untouched) { shareDoc = recipeDoc($state.snapshot(original!) as Recipe); return; }
    const s = capture(), w = waterNow();
    if (!s) return;
    shareDoc = brewDoc(s, { coffee: startBean?.name, roaster: beans.list.find(b => b.id === startBean?.id)?.roaster, grinderModel: grinder?.id ?? null,
      grinderName: startGrinder?.name ?? null, setting: repeatedGrind, water: w ? { builtin: w.builtin ? w.profileId : null, name: w.name, gh: w.result.gh, kh: w.result.kh } : null });
  }
  const back = () => (history.length > 1 ? history.back() : goto(resolve('/')));
  // Ring budget: the viewport minus everything above the dial, the summary through Time and the bottom action,
  // so Water…Time stay visible above Start. Measured, not guessed; the layout viewport ignores the keyboard.
  // The catalog description does not count: it scrolls away and the dial keeps its size.
  let vh = $state(844), ctaH = $state(88), sumH = $state(0), headH = $state(0), top = $state(0), descH = $state(0);
  let dialBox = $state<HTMLElement>();
  $effect(() => { void headH; void vh; top = dialBox?.offsetTop ?? 0; });
  const budget = $derived(vh - ctaH - top - sumH - 24 + (desc ? descH + 8 : 0));
  const fav = $derived(id ? isFavorite(id) : false);
</script>

<svelte:window bind:innerHeight={vh} />
{#if !base || !scaled || !id}
  <p class="missing">404 · <a href={resolve('/')}>{tr(L, 'brew')}</a></p>
{:else}
  <div bind:offsetHeight={headH}>
  <header class="top">
    <button class="icon-btn" aria-label={tr(L, 'back')} onclick={back}><Icon name="back" /></button>
    <span class="t-row mname">{method?.name[L] ?? base.method}</span>
    <button class="icon-btn" class:on={fav} aria-pressed={fav} aria-label={tr(L, fav ? 'removeFavorite' : 'addFavorite')} onclick={() => toggleFavorite(id)}><Icon name="star" filled={fav} /></button>
  </header>

  <h1 class="t-recipe">{base.name[L]}</h1>
  {#if base.source.author}<p class="t-body muted author">{base.source.author}</p>{/if}
  {#if desc}<div class="desc" bind:offsetHeight={descH}>
    <p id="recipe-desc" class="t-body muted" class:clamped={!descOpen} class:fade={!descOpen && descLong} bind:this={descEl} bind:clientWidth={descW}>{desc}</p>
    {#if descLong}<button class="more" aria-expanded={descOpen} aria-controls="recipe-desc" onclick={() => (descOpen = !descOpen)}>{tr(L, descOpen ? 'less' : 'more')}</button>{/if}
  </div>{/if}
  {#if rebuilt}<p class="t-caption muted note" role="status">{tr(L, 'rebuiltNote')}</p>{/if}
  {#if sharedOpen}<p class="t-caption muted note"><span class="badge">{tr(L, 'sharedBadge')}</span></p>
  {:else}<p class="t-caption muted note"><span class="badge" class:neutral={verificationOf(base) !== 'unverified'}>{verificationText(base, L)}</span>{#if verificationOf(base) === 'unverified'} {tr(L, 'unverifiedLong')}{/if}</p>{/if}

  <fieldset disabled={!!active} class="controls">
    {#if base.id === 'v60-kasuya-46'}
      <p class="label">{L === 'pl' ? 'Smak (pierwsze 40%)' : 'Taste (first 40%)'}</p>
      <div class="seg"><button disabled={!!snap} aria-pressed={balance === 70} onclick={() => pick(balance, 70, x => (balance = x))}>{L === 'pl' ? 'Kwaskowa' : 'Bright'}</button><button disabled={!!snap} aria-pressed={balance === 60} onclick={() => pick(balance, 60, x => (balance = x))}>{L === 'pl' ? 'Balans' : 'Balanced'}</button><button disabled={!!snap} aria-pressed={balance === 50} onclick={() => pick(balance, 50, x => (balance = x))}>{L === 'pl' ? 'Słodka' : 'Sweet'}</button></div>
      <p class="label">{L === 'pl' ? 'Moc (ostatnie 60%)' : 'Strength (last 60%)'}</p>
      <div class="seg">{#each [1, 2, 3] as pours}<button disabled={!!snap} aria-pressed={strength === pours} onclick={() => pick(strength, pours, x => (strength = x))}>{tr(L, pours === 1 ? 'kasuyaLight' : pours === 2 ? 'kasuyaMedium' : 'kasuyaStrong')}</button>{/each}</div>
      <p class="label">{L === 'pl' ? 'Palenie' : 'Roast'}</p>
      <div class="seg"><button disabled={!!snap} aria-pressed={roast === 93} onclick={() => pick(roast, 93, x => (roast = x))}>{L === 'pl' ? 'Jasne' : 'Light roast'}</button><button disabled={!!snap} aria-pressed={roast === 88} onclick={() => pick(roast, 88, x => (roast = x))}>{L === 'pl' ? 'Średnie' : 'Medium roast'}</button><button disabled={!!snap} aria-pressed={roast === 83} onclick={() => pick(roast, 83, x => (roast = x))}>{L === 'pl' ? 'Ciemne' : 'Dark roast'}</button></div>
    {/if}
    <div class="seg mode" role="group" aria-label={tr(L, 'from')}>
      <button aria-pressed={mode === 'dose'} onclick={() => switchMode('dose')}>{tr(L, 'coffee')}</button>
      <button aria-pressed={mode === 'water'} onclick={() => switchMode('water')}>{fieldLabel('water')}</button>
      {#if !yieldBased}<button aria-pressed={mode === 'beverage'} onclick={() => switchMode('beverage')}>{tr(L, 'beverage')}</button>{/if}
    </div>
  </fieldset>
  {#if repeatGrindActive && repeated && change?.kind === 'grind' && (!applied || applied.applied)}<p role="status">{recommendationText(rec!, L, U).title}</p>
  {:else if repeated && change && applied && !applied.applied}<p role="status">{changeUnavailableText(applied, L)}</p>{/if}
  <p class="parameters t-caption">{valid ? fmtMass(res.water, U) : '—'} {tr(L, yieldBased ? 'yieldAmount' : 'waterAmount')} · {fmtTemp(base.tempC, U)} · {fmtTime(base.timeSec)}</p>
  </div>

  <div bind:this={dialBox}>
  {#key mode + U}
    <DialControl value={display(dialG)} base={display(defaultG)} {step} unit={U === 'metric' ? 'g' : 'oz'} label={fieldLabel(mode)} prefix={mode === 'beverage' ? '≈' : ''}
      minus={tr(L, 'decrease')} plus={tr(L, 'increase')} edit={tr(L, 'edit')} disabled={!!active} {budget}
      onvalue={(v) => (entry = setField(entry, toGrams(v, U)))} oninvalid={(b) => (badText = b)} />
  {/key}
  </div>

  <div class="cta" class:journal-open={journalDraft !== null} bind:offsetHeight={ctaH}>
    {#if base.inverted}<p role="status" class="warn">{tr(L, 'invertedWarning')}</p>{/if}
    {#if valid && overCapacity}<p role="status" class="warn cap">{tr(L, 'capacity').replace('{max}', fmtMass(capacityLimit(base)!, U))}</p>{/if}
    <button class="primary" disabled={!active && !canStart} onclick={start}>
      <Icon name={active ? 'arrow' : 'play'} /><span>{tr(L, active ? 'resumeBrew' : 'startBrew')}</span>
    </button>
  </div>

  {#snippet sum(k: string, v: string, pre = '')}
    <div class="sum"><span class="t-summary-key">{k}</span><span class="t-summary-value">{#if pre}<span class="pre">{pre}</span>{/if}{v}</span></div>
  {/snippet}
  <div bind:offsetHeight={sumH}>
  {#if !valid}<p role="alert" class="err">{tr(L, 'invalid')}</p>
  {:else}
    {#if scalingNote}<p role="status" class="t-caption muted">{tr(L, scalingNote)}</p>{/if}
  {/if}

  <section class="summary">
    {#if mode !== 'dose'}{@render sum(tr(L, 'coffee'), valid ? fmtMass(res.dose, U) : '—')}{/if}
    {#if mode !== 'water'}{@render sum(fieldLabel('water'), valid ? fmtMass(res.water, U) : '—')}{/if}
    {#if !yieldBased && mode !== 'beverage'}{@render sum(tr(L, 'beverage'), valid ? fmtMass(res.beverage, U) : '—', valid ? '≈ ' : '')}{/if}
    {#if scaled.ice != null}{@render sum(tr(L, 'ice'), fmtMass(scaled.ice, U))}{/if}
    {#if scaled.targetYield != null}{@render sum(tr(L, 'concentrate'), fmtMass(scaled.targetYield, U))}{/if}
    {#if scaled.bypass != null}{@render sum('Bypass', fmtMass(scaled.bypass, U))}{/if}
    <!-- "1:" is a visual prefix joined to the field; only the number goes to the parser. -->
    <label class="sum edit"><span class="t-summary-key">{tr(L, 'ratio')}</span><span class="t-summary-value ratio"><span class="pre" aria-hidden="true">1:</span><input type="text" inputmode="decimal" disabled={!!active} bind:value={ratioText} oninput={() => (ratioTouched = true)} style:width="{Math.max(2, ratioText.length) + 0.2}ch" aria-label="{tr(L, 'ratio')} 1:" /></span></label>
    {@render sum(tr(L, 'temp'), fmtTemp(base.tempC, U))}
    {@render sum(tr(L, 'time'), fmtTime(base.timeSec))}
  </section>
  </div>
  <div class="sum grind"><span class="t-summary-key">{tr(L, 'grind')}</span><span class="t-summary-value">{#if repeatedGrind}{repeatedGrind}{:else if setRange}{setRange.labels[0] === setRange.labels[1] ? setRange.labels[0] : `${setRange.labels[0]}–${setRange.labels[1]}`} {grinder?.unit[L]}{:else}{descriptor?.text[L]}{/if}
    <small class="muted">{descriptor?.text[L]}</small>
    <button type="button" class="link" aria-expanded={umWhy} aria-controls="grind-details" onclick={() => (umWhy = !umWhy)}>{tr(L, 'grinderWhat')}</button>
    <!-- In a snapshot preview one owned grinder other than the recorded one is already a substitution to offer. -->
    {#if owned.length > 1 || (snap && owned.some(g => g !== snap.grinder?.id))}
      <select class="grinder-picker" aria-label={tr(L, 'grinder')} value={grinderId ?? ''}
        onchange={(e) => { grinderPicked = true; chosenGrinder = e.currentTarget.value; settings.grinder = chosenGrinder; }}>
        {#if !grinder}<option value={grinderId ?? ''} disabled>{showName(snap?.grinder?.name) ?? tr(L, 'unknownGrinder')} ({tr(L, 'unavailable')})</option>{/if}
        {#each [...owned, ...(grinder && grinderId && !owned.includes(grinderId) ? [grinderId] : [])] as gid (gid)}<option value={gid}>{grinderName(gid, myGrinders.list)}</option>{/each}
      </select>
    {/if}
    </span></div>

  <div id="grind-details" class="t-caption muted why" hidden={!umWhy}>
    {#if repeatedGrind}<small>{#if repeatedGrind !== wasGrind}{L === 'pl' ? 'Cel' : 'Target'}: {repeatedGrind} · {L === 'pl' ? 'było' : 'was'} {wasGrind}{:else}{descriptor?.text[L]}{/if}{#if keepGrinder && !grinder} · {showName(snap?.grinder?.name) ?? tr(L, 'unknownGrinder')} ({tr(L, 'unavailable')}){/if}</small>
    {:else}<small class="muted">{[setRange ? descriptor?.text[L] : null, keepGrinder && !grinder && snap?.grinder?.name ? `${showName(snap.grinder.name)} (${tr(L, 'unavailable')})` : null, grinder ? showName(instance?.name ?? grinder.name) : null].filter(Boolean).join(' · ')}</small>{/if}
    {#if carried}<p role="status">{carried}</p>{/if}
    {#if umShown}<p>{estimateText(L, [base.grindUm[0], base.grindUm[1]], setRange?.confidence ?? null)}{#if grinder}{' · ' + sourceText(L, grinder, !!cal?.points?.length)}{/if}</p>
      <p>{tr(L, 'grinderWhatText')}{#if grinder?.source}{' '}<a href={grinder.source} target="_blank" rel="noopener">{tr(L, 'grinderSourceOpen')}</a>{/if}</p>{/if}
    {#if personal && (personal.level !== null || personal.n > 0)}<p>{rangeText(L, personal)}</p>{/if}
    {#if grinder && umShown}<a class="link conv" href={resolve('/settings') + '?s=grinders&v=convert&from=' + encodeURIComponent(grinderId ?? grinder.id) + (setRange ? '&set=' + encodeURIComponent(setRange.labels[0]) : '')}>{tr(L, 'convertOpen')}</a>{/if}
  </div>
  {#if beanGone}<div class="sum"><span class="t-summary-key">{tr(L, 'beanPicker')}</span><span class="t-summary-value">{snap?.bean?.name} <small class="muted">({tr(L, 'unavailable')})</small></span></div>{/if}
  {#if availableBeans.length}
    <label class="sum"><span class="t-summary-key">{tr(L, 'beanPicker')}</span>
      <select aria-label={tr(L, 'beanPicker')} disabled={!!active} value={chosenBean?.id ?? ''} onchange={e => chooseBean(e.currentTarget.value)}>
        <option value="">{tr(L, 'noBean')}</option>
        {#each availableBeans as b (b.id)}<option value={b.id}>{b.name}</option>{/each}
      </select>
    </label>
    {#if chosenBean}
      <p class="t-caption muted" role="status">{#if best}{tr(L, 'bestBean')}: {best.grind || '—'} · {best.rating}/5 · {new Date(best.brewedAt).toLocaleDateString(L === 'pl' ? 'pl-PL' : 'en-GB', { day: '2-digit', month: '2-digit' })}{:else}{tr(L, 'noBeanRating')}{/if}</p>
    {/if}
  {/if}
  {#if settings.water}
    <label class="sum"><span class="t-summary-key">{tr(L, 'waterPick')}</span>
      <select aria-label={tr(L, 'waterPick')} disabled={!!active} value={waterPick} onchange={e => chooseWater(e.currentTarget.value)}>
        <option value="">{tr(L, 'waterNone')}</option>
        {#each waterChoices.builtins as w (w.id)}<option value={w.id}>{w.name}</option>{/each}
        {#each waterChoices.active as p (p.id)}<option value={p.id}>{p.name}</option>{/each}
      </select>
    </label>
    {#if waterNote}<p class="t-caption muted" role="status">{waterNote}</p>{/if}
  {/if}

  <section class="section">
    <h2>{tr(L, 'steps')}</h2>
    <ol class="steps">
      {#each scaled.steps as s}
        <li class="hair"><span class="t">{fmtTime(s.at)}</span><span class="w">{s.to !== undefined ? fmtMass(s.to, U) : ''}</span><span>{instruction(s, L)}</span></li>
      {/each}
    </ol>
  </section>

  <section class="section foot rule">
    <h2>{tr(L, 'source')}</h2>
    {#if verificationOf(base) === 'verified-core'}<p class="t-caption muted">{verificationNote(base, L)}</p>{/if}
    <p><span class="badge" class:neutral={verificationOf(base) !== 'unverified'}>{verificationText(base, L)}</span> {base.source.author}{base.source.author ? ' — ' : ''}{#if base.source.url}<a href={base.source.url} target="_blank" rel="noopener">{base.source.title} ↗</a>{:else}{base.source.title}{/if}</p>
    {#if settings.journal}
    <button disabled={!canStart} onclick={addJournal}>{tr(L, 'addJournal')}</button>
    {#if journalDraft}
      {#key journalDraft.id}<JournalForm entry={journalDraft} onclose={() => journalDraft = null} onsaved={() => { journalDraft = null; journalSaved = true; }} />{/key}
    {/if}
    {#if journalSaved}<p role="status" class="accent">{tr(L, 'journalSaved')}</p>{/if}
    {/if}
    <div class="save"><input class="name" placeholder={tr(L, 'name')} aria-label={tr(L, 'name')} bind:value={saveName} oninput={() => (saved = false)} /><button disabled={!canStart} onclick={saveMine}>{tr(L, 'saveMine')}</button></div>
    {#if saved}<p role="status" class="accent"><a href={resolve('/mine')}>{L === 'pl' ? 'Zapisano w Moje' : 'Saved to Mine'} →</a></p>{/if}
    <button disabled={!canStart} onclick={openShare}>{tr(L, 'share')}</button>
    {#if shareDoc}<ShareSheet doc={shareDoc} recipe={shareDoc.kind === 'recipe' ? original ?? null : null} onclose={() => (shareDoc = null)} />{/if}
    {#if base.id.startsWith('community-')}
      <p class="suggest"><a class="button" href={reportUrl(base)} target="_blank" rel="noopener">{tr(L, 'report')} ↗</a> <span class="muted">{tr(L, 'suggestHint')}</span></p>
    {/if}
    {#if base.id.startsWith('mine-')}
      {@const link = suggestLink(base)}
      <!-- Too long for a link: the readable fields go in the link, the full recipe data is copied for pasting. -->
      <p class="suggest"><a class="button" href={link.url} target="_blank" rel="noopener" onclick={() => { if (!link.complete) void copyText(link.payload).then((ok) => (copied = ok)); }}>{tr(L, 'suggest')} ↗</a> <span class="muted">{tr(L, link.complete ? 'suggestHint' : 'suggestPaste')}</span></p>
      {#if !link.complete}
        <!-- The clipboard may be refused (permission, insecure page): the data is always here to copy by hand or download. -->
        {#if copied !== null}<p class="muted" role="status">{tr(L, copied ? 'suggestCopied' : 'suggestCopyFailed')}</p>{/if}
        <label class="payload"><span class="t-summary-key">{tr(L, 'recipeData')}</span>
          <textarea readonly rows="4" value={link.payload} onfocus={(e) => e.currentTarget.select()}></textarea></label>
        <p><button onclick={() => downloadPayload(link.payload)}>{tr(L, 'downloadJson')}</button></p>
      {/if}
    {/if}
  </section>

  <div aria-hidden="true" style:height="{ctaH}px"></div>
{/if}

<style>
  .missing { padding: 48px 0; }
  .top { display: flex; align-items: center; gap: 8px; height: var(--bar); padding-top: env(safe-area-inset-top); box-sizing: content-box; margin: 0 -12px; }
  .mname { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .top .on { color: var(--accent); }
  h1 { margin-top: 8px; }
  .author { margin-top: 4px; }
  .desc { margin-top: 8px; }
  .desc p { margin: 0; }
  .desc .clamped { max-height: 3lh; overflow: hidden; } /* no ellipsis: the fade marks the cut */
  /* The end of the third line fades: lines 1-2 stay solid, the last one goes transparent towards its end. */
  .desc .fade {
    -webkit-mask: linear-gradient(#000, #000) top / 100% calc(100% - 1lh) no-repeat, linear-gradient(to right, #000 55%, transparent) bottom / 100% 1lh no-repeat;
    mask: linear-gradient(#000, #000) top / 100% calc(100% - 1lh) no-repeat, linear-gradient(to right, #000 55%, transparent) bottom / 100% 1lh no-repeat;
  }
  .more { border: 0; padding: 0; min-height: var(--hit); color: var(--fg); margin-left: 0; }
  /* Inline flow: the text wraps under the badge at large text instead of running off the screen. */
  .note { margin-top: 8px; }
  .badge.neutral { color: var(--muted); border-color: currentColor; }
  .parameters { margin: 12px 0 0; font-variant-numeric: tabular-nums; }
  .controls { display: grid; gap: 8px; margin-top: 16px; }
  .controls .label { margin-top: 8px; color: var(--muted); }
  .err { color: var(--accent); font-weight: 700; margin: 0 0 16px; }
  .warn { color: var(--muted); margin: 0 0 16px; }
  .warn.cap { color: var(--fg); font-weight: 600; }
  .summary { border-top: 2px solid var(--line); }
  /* Summary row: at least 42 px (48 when it is a field), regular key, bold tabular value. */
  .sum { display: flex; justify-content: space-between; align-items: center; gap: 16px; min-height: var(--summary); padding: 8px 0; border-bottom: 1px solid var(--hair); }
  .sum > :last-child { text-align: right; min-width: 0; overflow-wrap: anywhere; }
  .sum select { min-width: 0; max-width: 60%; flex: 0 1 auto; }
  .sum.edit { min-height: var(--hit); padding: 0; cursor: text; }
  .pre { white-space: pre; }
  .ratio { display: inline-flex; align-items: baseline; }
  .ratio input { min-height: 44px; padding: 0; border: 0; border-bottom: 1px solid var(--hair); border-radius: 0; text-align: left; font: inherit; font-feature-settings: 'tnum' 1; }
  .grind { align-items: start; flex-wrap: wrap; }
  .grind > span:last-child { display: grid; justify-items: end; flex: 1 1 12rem; }
  .seg.mode { border: 0; background: var(--seg-track); padding: 4px; gap: 4px; }
  .seg.mode button { min-height: var(--hit); border: 0; border-radius: 8px; color: var(--seg-inactive); font-weight: 700; }
  .seg.mode button[aria-pressed='true'] { background: var(--seg-selection); color: var(--seg-active); }
  .seg.mode button:focus-visible { outline-offset: -2px; }
  .grinder-picker { max-width: 100%; min-height: var(--hit); font-size: 0.875rem; }
  .grind .link { font-size: 0.875rem; font-weight: 400; padding: 0; text-align: inherit; }
  .grind small { font-size: 0.875rem; font-weight: 600; }
  .grind small { text-align: end; }
  .grind small.muted { font-weight: 400; }
  @media (max-width: 16em) {
    .sum:has(select) { flex-wrap: wrap; }
    .sum select { max-width: 100%; }
    .grind > span:last-child { justify-items: start; text-align: left; }
    .grind small { text-align: left; }
  }
  .why { margin: 0 0 16px; }
  .conv { display: inline-flex; align-items: center; font-size: 0.875rem; }
  .link { min-height: var(--hit); padding: 0 0 0 8px; border: 0; background: none; color: inherit; text-decoration: underline; font: inherit; }
  .section { margin-top: 24px; }
  .section h2 { padding: 12px 0; }
  .steps { list-style: none; padding: 0; margin: 0; }
  .steps li { display: grid; grid-template-columns: 56px 72px minmax(0, 1fr); gap: 12px; padding: 12px 0; }
  /* Large text (a phone under 16 em wide, about 150 %+): time and mass on one line, the instruction below at full width. */
  @media (max-width: 16em) { .steps li { grid-template-columns: auto minmax(0, 1fr); row-gap: 4px; } .steps li > :last-child { grid-column: 1 / -1; } }
  .steps .t, .steps .w { font-weight: 700; }
  .foot .badge { margin-right: 8px; }
  .foot { display: grid; gap: 12px; justify-items: start; }
  .save { display: flex; flex-wrap: wrap; gap: 8px; width: 100%; }
  .name { min-width: 0; flex: 1 1 10rem; font-size: 1rem; font-weight: 400; }
  .suggest { display: flex; gap: 16px; align-items: center; flex-wrap: wrap; }
  .suggest .button { border: 1px solid var(--hair); border-radius: var(--radius); padding: 12px 16px; font-weight: 700; }
  .suggest .muted { font-size: 0.875rem; }
  .payload { display: grid; gap: 8px; margin-top: 8px; }
  .payload textarea { width: 100%; font: 0.8125rem/1.4 ui-monospace, monospace; border: 1px solid var(--hair); border-radius: var(--radius); padding: 8px; background: transparent; color: inherit; }
  /* Bottom action, 16 px above the safe edge; moves into the document while a keyboard is open. */
  .cta { position: fixed; z-index: 4; left: var(--edge); right: var(--edge); max-width: var(--max); margin-left: auto; margin-right: auto; bottom: 0; padding: 16px 0 calc(16px + env(safe-area-inset-bottom)); background: var(--bg); margin-top: 24px; }
  .cta button { width: 100%; min-height: var(--primary-h); display: flex; align-items: center; justify-content: center; gap: 12px; font-size: 1.25rem; }
  /* Keep the journal controls still when an input loses focus during a click. */
  .cta.journal-open, :global(body:has(input:focus)) .cta { position: static; }
</style>
