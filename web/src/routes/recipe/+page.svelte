<script lang="ts">
  import { page } from '$app/state';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { recipes, methodById, grinders, grindDescriptors, type Recipe, type Step } from '#lib/data.ts';
  import { brewCup, kasuya, scaleTo, validBrew, ratioOf, grindSetting, exceedsCapacity, parseDecimal, type Mode } from '#lib/brew.ts';
  import { settings, mine, saveRecipes } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt, fmtMass, fmtTemp, fmtTime, toGrams, fromGrams } from '#lib/units.ts';
  import { community } from '#lib/community.svelte.ts';
  import { suggestUrl, reportUrl } from '#lib/community.ts';
  import { swiss, brew, startBrew, isFavorite, toggleFavorite, type Last } from '#lib/swiss.svelte.ts';
  import DialControl from '#lib/DialControl.svelte';
  import Icon from '#lib/Icon.svelte';

  const id = page.url.searchParams.get('id');
  const original: Recipe | undefined = recipes.find((r) => r.id === id) ?? mine.list.find((r) => r.id === id) ?? community.list.find((r) => r.id === id);
  // "Recent" restores the last started configuration; a plain open starts from the recipe.
  const restore = page.url.searchParams.has('last') && swiss.last?.recipeId === id ? $state.snapshot(swiss.last) : null;
  let balance = $state(restore?.kasuya?.balance ?? 60), strength = $state(restore?.kasuya?.strength ?? 3), roast = $state(restore?.kasuya?.roast ?? 93);
  const base = $derived(original && kasuya(original, balance, strength, roast));
  const method = original && methodById(original.method);
  const absorption = method?.absorption ?? 2;
  const yieldBased = !!method?.yieldBased;
  const L = $derived(settings.lang);
  const U = $derived(settings.units);

  let mode: Mode = $state(restore?.mode ?? 'dose');
  const shownRatio = original ? Math.round(ratioOf(original) * 10) / 10 : 16;
  let ratioText = $state(fmt(restore?.ratio ?? shownRatio, 1).replace(/\s/g, ''));
  const ratioNum = $derived(parseDecimal(ratioText) ?? NaN);
  // The field shows 1 decimal; while it still holds the recipe's value, compute with the exact ratio (30 g → 500 g, not 501 g).
  const r = $derived(base && ratioNum === shownRatio ? ratioOf(base) : ratioNum);
  // Canonical grams of the controlled field; units only change the presentation.
  let valueG = $state(restore?.value ?? original?.dose ?? 15);
  let badText = $state(false);

  const res = $derived(base ? brewCup(base, mode, valueG, r, absorption) : { dose: 0, water: 0, beverage: 0 });
  const valid = $derived(!badText && res.dose > 0 && res.water > 0 && validBrew(valueG, r, absorption));
  const overCapacity = $derived(valid && !!base && exceedsCapacity(base, res.water));
  const outOfRange = $derived(valid && base && (res.dose < (base.minDose ?? 0) || res.dose > (base.maxDose ?? Infinity)));
  // Capacity and dose range only warn; only invalid input blocks start and save.
  const canStart = $derived(valid);
  const scaled = $derived(base && valid ? scaleTo(base, res) : base);

  const step = $derived(U === 'imperial' ? 0.01 : mode === 'dose' ? 0.1 : 1);
  const display = (g: number) => Number(fromGrams(g, U).toFixed(U === 'imperial' ? 2 : mode === 'dose' ? 1 : 0));
  const defaultG = $derived(base ? (mode === 'dose' ? base.dose : mode === 'water' ? base.water : brewCup(base, 'dose', base.dose, ratioOf(base), absorption).beverage) : 1);
  const fieldLabel = (m: Mode) => tr(L, m === 'dose' ? 'coffee' : m === 'water' ? (yieldBased ? 'yield' : 'waterIn') : 'beverage');

  const VERIFICATION: Record<string, { pl: string; en: string }> = {
    primary: { pl: 'źródło pierwotne', en: 'primary source' }, secondary: { pl: 'źródło wtórne', en: 'secondary source' },
    adapted: { pl: 'adaptacja', en: 'adaptation' }, generic: { pl: 'punkt startowy', en: 'starting point' },
    unverified: { pl: 'niesprawdzone', en: 'unverified' }
  };
  const grinder = $derived(grinders.find((g) => g.id === settings.grinder));
  const descriptor = $derived(base && grindDescriptors.find((d) => (base.grindUm[0] + base.grindUm[1]) / 2 <= d.maxUm));

  function instruction(s: Step, lang: 'pl' | 'en') {
    const valve = lang === 'pl' && s.valve ? (s.valve === 'open' ? 'Otwarty' : 'Zamknięty') : s.valve;
    return [valve, s.tempC == null ? null : fmtTemp(s.tempC, U), s.text[lang], s.durationSec ? s.durationSec + ' s' : null].filter(Boolean).join(' · ');
  }
  function switchMode(m: Mode) {
    if (valid) valueG = m === 'dose' ? res.dose : m === 'water' ? res.water : res.beverage; // keep the result
    mode = m;
  }
  const last = (): Last => ({ recipeId: id!, mode, value: valueG, ratio: ratioNum === shownRatio ? null : ratioNum,
    kasuya: original?.id === 'v60-kasuya-46' ? { balance, strength, roast } : null });
  const active = $derived(brew.s && brew.s.status !== 'done');
  function start() {
    if (active) { brew.visible = true; return; }
    if (!scaled || !canStart) return;
    startBrew($state.snapshot(scaled) as Recipe, last());
  }

  let saveName = $state('');
  let saved = $state(false);
  function saveMine() {
    if (!scaled || !canStart) return;
    const name = saveName.trim() || scaled.name[L];
    const copy: Recipe = { ...$state.snapshot(scaled), id: 'mine-' + Date.now(), name: { pl: name, en: name } };
    if (saveRecipes([...mine.list, copy])) saved = true;
  }
  function share() {
    if (!scaled) return;
    const text = [`${scaled.name[L]} · ${method?.name[L]}`, `${fmtMass(res.dose, U)} → ${fmtMass(res.water, U)} · ${fmtTemp(scaled.tempC, U)}`,
      ...scaled.steps.map(s => `${fmtTime(s.at)}  ${s.to != null ? fmtMass(s.to, U) + '  ' : ''}${instruction(s, L)}`), scaled.source.url].filter(Boolean).join('\n');
    void navigator.share?.({ title: scaled.name[L], text }).catch(() => {});
  }
  const back = () => (history.length > 1 ? history.back() : goto(resolve('/')));
  const fav = $derived(id ? isFavorite(id) : false);
</script>

{#if !base || !scaled || !id}
  <p class="missing">404 · <a href={resolve('/')}>{tr(L, 'brew')}</a></p>
{:else}
  <header class="top">
    <button class="icon-btn" aria-label={tr(L, 'back')} onclick={back}><Icon name="back" /></button>
    <span class="t-row mname">{method?.name[L]}</span>
    <button class="icon-btn" class:on={fav} aria-pressed={fav} aria-label={tr(L, fav ? 'removeFavorite' : 'addFavorite')} onclick={() => toggleFavorite(id)}><Icon name="star" filled={fav} /></button>
  </header>

  <h1 class="t-recipe">{base.name[L]}</h1>
  {#if base.source.author}<p class="t-body muted author">{base.source.author}</p>{/if}
  {#if !base.verified}<p class="t-caption muted note"><span class="badge">{tr(L, 'unverified')}</span> {tr(L, 'unverifiedLong')}</p>{/if}

  <fieldset disabled={!!active} class="controls">
    {#if base.id === 'v60-kasuya-46'}
      <p class="label">{L === 'pl' ? 'Smak (pierwsze 40%)' : 'Taste (first 40%)'}</p>
      <div class="seg"><button aria-pressed={balance === 70} onclick={() => balance = 70}>{L === 'pl' ? 'Kwaskowa' : 'Bright'}</button><button aria-pressed={balance === 60} onclick={() => balance = 60}>{L === 'pl' ? 'Balans' : 'Balanced'}</button><button aria-pressed={balance === 50} onclick={() => balance = 50}>{L === 'pl' ? 'Słodka' : 'Sweet'}</button></div>
      <p class="label">{L === 'pl' ? 'Moc (ostatnie 60%)' : 'Strength (last 60%)'}</p>
      <div class="seg"><button aria-pressed={strength === 2} onclick={() => strength = 2}>{L === 'pl' ? 'Lekka' : 'Light'}</button><button aria-pressed={strength === 3} onclick={() => strength = 3}>{L === 'pl' ? 'Średnia' : 'Medium'}</button><button aria-pressed={strength === 4} onclick={() => strength = 4}>{L === 'pl' ? 'Mocna' : 'Strong'}</button></div>
      <p class="label">{L === 'pl' ? 'Palenie' : 'Roast'}</p>
      <div class="seg"><button aria-pressed={roast === 93} onclick={() => roast = 93}>{L === 'pl' ? 'Jasne' : 'Light roast'}</button><button aria-pressed={roast === 88} onclick={() => roast = 88}>{L === 'pl' ? 'Średnie' : 'Medium roast'}</button><button aria-pressed={roast === 83} onclick={() => roast = 83}>{L === 'pl' ? 'Ciemne' : 'Dark roast'}</button></div>
    {/if}
    <div class="seg" role="group" aria-label={tr(L, 'from')}>
      <button aria-pressed={mode === 'dose'} onclick={() => switchMode('dose')}>{tr(L, 'coffee')}</button>
      <button aria-pressed={mode === 'water'} onclick={() => switchMode('water')}>{fieldLabel('water')}</button>
      {#if !yieldBased}<button aria-pressed={mode === 'beverage'} onclick={() => switchMode('beverage')}>{tr(L, 'beverage')}</button>{/if}
    </div>
  </fieldset>

  {#key mode + U}
    <DialControl value={display(valueG)} base={display(defaultG)} {step} unit={U === 'metric' ? 'g' : 'oz'} label={fieldLabel(mode)}
      minus={tr(L, 'decrease')} plus={tr(L, 'increase')} edit={tr(L, 'edit')} disabled={!!active}
      onvalue={(v) => (valueG = toGrams(v, U))} oninvalid={(b) => (badText = b)} />
  {/key}

  {#if !valid}<p role="alert" class="err">{tr(L, 'invalid')}</p>
  {:else}
    {#if overCapacity}<p role="status" class="warn cap">{tr(L, 'capacity').replace('{max}', fmtMass(base.maxWater!, U))}</p>{/if}
    {#if outOfRange}<p role="status" class="warn">{tr(L, 'outOfRange')}</p>{/if}
  {/if}

  <section class="summary">
    {#if mode !== 'dose'}<div class="kv"><span>{tr(L, 'coffee')}</span><span>{valid ? fmtMass(res.dose, U) : '—'}</span></div>{/if}
    {#if mode !== 'water'}<div class="kv"><span>{fieldLabel('water')}</span><span>{valid ? fmtMass(res.water, U) : '—'}</span></div>{/if}
    {#if !yieldBased && mode !== 'beverage'}<div class="kv"><span>{tr(L, 'beverage')} ≈</span><span>{valid ? fmtMass(res.beverage, U) : '—'}</span></div>{/if}
    {#if scaled.ice != null}<div class="kv"><span>{tr(L, 'ice')}</span><span>{fmtMass(scaled.ice, U)}</span></div>{/if}
    {#if scaled.targetYield != null}<div class="kv"><span>{tr(L, 'concentrate')}</span><span>{fmtMass(scaled.targetYield, U)}</span></div>{/if}
    {#if scaled.bypass != null}<div class="kv"><span>Bypass</span><span>{fmtMass(scaled.bypass, U)}</span></div>{/if}
    <label class="kv"><span>{tr(L, 'ratio')}</span><span class="ratio">1:<input type="text" inputmode="decimal" disabled={!!active} bind:value={ratioText} aria-label="{tr(L, 'ratio')} 1:" /></span></label>
    <div class="kv"><span>{tr(L, 'temp')}</span><span>{fmtTemp(base.tempC, U)}</span></div>
    <div class="kv"><span>{tr(L, 'time')}</span><span>{fmtTime(base.timeSec)}</span></div>
    <div class="kv grind"><span>{tr(L, 'grind')}</span><span>{base.grindUm[0]}–{base.grindUm[1]} µm ≈
      <small class="muted">{descriptor?.text[L]}{#if grinder} · {grinder.name}: {grindSetting(base.grindUm[0], grinder.umPerStep)}–{grindSetting(base.grindUm[1], grinder.umPerStep)} {grinder.unit[L]}{/if}</small></span></div>
  </section>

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
    <p>{#if base.verification}<span class="badge">{VERIFICATION[base.verification]?.[L] ?? base.verification}</span> {/if}{base.source.author}{base.source.author ? ' — ' : ''}{#if base.source.url}<a href={base.source.url} target="_blank" rel="noopener">{base.source.title} ↗</a>{:else}{base.source.title}{/if}</p>
    <div class="save"><input class="name" placeholder={tr(L, 'name')} aria-label={tr(L, 'name')} bind:value={saveName} oninput={() => (saved = false)} /><button disabled={!canStart} onclick={saveMine}>{tr(L, 'saveMine')}</button></div>
    {#if saved}<p role="status" class="accent"><a href={resolve('/mine')}>{L === 'pl' ? 'Zapisano w Moje' : 'Saved to Mine'} →</a></p>{/if}
    {#if 'share' in navigator}<button onclick={share}>{L === 'pl' ? 'Udostępnij' : 'Share'}</button>{/if}
    {#if base.id.startsWith('community-')}
      <p class="suggest"><a class="button" href={reportUrl(base)} target="_blank" rel="noopener">{tr(L, 'report')} ↗</a> <span class="muted">{tr(L, 'suggestHint')}</span></p>
    {/if}
    {#if base.id.startsWith('mine-')}
      <p class="suggest"><a class="button" href={suggestUrl(base)} target="_blank" rel="noopener">{tr(L, 'suggest')} ↗</a> <span class="muted">{tr(L, 'suggestHint')}</span></p>
    {/if}
  </section>

  <div class="cta">
    <button class="primary" disabled={!active && !canStart} onclick={start}>
      <Icon name={active ? 'arrow' : 'play'} /><span>{tr(L, active ? 'resumeBrew' : 'startBrew')}</span>
    </button>
  </div>
{/if}

<style>
  .missing { padding: 48px 0; }
  .top { display: flex; align-items: center; gap: 8px; height: var(--bar); padding-top: env(safe-area-inset-top); box-sizing: content-box; margin: 0 -12px; }
  .mname { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .top .on { color: var(--accent); }
  h1 { margin-top: 8px; }
  .author { margin-top: 4px; }
  .note { margin-top: 8px; display: flex; gap: 8px; align-items: baseline; }
  .note .badge { white-space: nowrap; }
  .controls { display: grid; gap: 8px; margin-top: 24px; }
  .controls .label { margin-top: 8px; color: var(--muted); }
  .err { color: var(--accent); font-weight: 700; margin: 0 0 16px; }
  .warn { color: var(--muted); margin: 0 0 16px; }
  .warn.cap { color: var(--fg); font-weight: 600; }
  .summary { border-top: 2px solid var(--line); }
  .ratio { display: inline-flex; align-items: baseline; }
  .ratio input { width: 3.2em; min-height: 40px; padding: 0 2px; border: 0; border-bottom: 1px solid var(--hair); border-radius: 0; text-align: left; font-size: 1.125rem; font-weight: 700; }
  .grind span:last-child { display: grid; justify-items: end; }
  .grind small { font-size: 0.875rem; font-weight: 600; }
  .section { margin-top: 24px; }
  .section h2 { padding: 12px 0; }
  .steps { list-style: none; padding: 0; margin: 0; }
  .steps li { display: grid; grid-template-columns: 56px 72px 1fr; gap: 12px; padding: 12px 0; }
  .steps .t, .steps .w { font-weight: 700; }
  .foot { display: grid; gap: 12px; justify-items: start; }
  .save { display: flex; gap: 8px; width: 100%; }
  .name { font-size: 1rem; font-weight: 400; }
  .suggest { display: flex; gap: 16px; align-items: center; flex-wrap: wrap; }
  .suggest .button { border: 1px solid var(--hair); border-radius: var(--radius); padding: 12px 16px; font-weight: 700; }
  .suggest .muted { font-size: 0.875rem; }
  /* Bottom action, 16 px above the safe edge; moves into the document while a keyboard is open. */
  .cta { position: sticky; bottom: 0; padding: 16px 0 calc(16px + env(safe-area-inset-bottom)); background: var(--bg); margin-top: 24px; }
  .cta button { width: 100%; min-height: var(--primary-h); display: flex; align-items: center; justify-content: center; gap: 12px; font-size: 1.25rem; }
  :global(body:has(input:focus)) .cta { position: static; }
</style>
