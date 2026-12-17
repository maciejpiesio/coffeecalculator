<script lang="ts">
  import { page } from '$app/state';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { recipes, methodById, grinders, grindDescriptors, type Recipe, type Step } from '#lib/data.ts';
  import { brewCup, kasuya, scaleTo, validBrew, ratioOf, grindSetting, type Mode } from '#lib/brew.ts';
  import { settings, mine, saveRecipes } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import { fmt, fmtMass, fmtTemp, fmtTime, toGrams, fromGrams } from '#lib/units.ts';
  import Timer from '#lib/Timer.svelte';
  import { community } from '#lib/community.svelte.ts';
  import { suggestUrl, reportUrl } from '#lib/community.ts';

  const id = page.url.searchParams.get('id');
  const original: Recipe | undefined = recipes.find((r) => r.id === id) ?? mine.list.find((r) => r.id === id) ?? community.list.find((r) => r.id === id);
  let balance = $state(60), strength = $state(3), roast = $state(93);
  const base = $derived(original && kasuya(original, balance, strength, roast));
  const method = original && methodById(original.method);
  const L = $derived(settings.lang);
  const U = $derived(settings.units);

  let running = $state(false);
  let mode: Mode = $state('dose');
  const shownRatio = original ? Math.round(ratioOf(original) * 10) / 10 : 16;
  let ratio = $state(shownRatio);
  // The field shows 1 decimal; while it still holds the recipe's value, compute with the exact ratio (30 g → 500 g, not 501 g).
  const r = $derived(base && Number(ratio) === shownRatio ? ratioOf(base) : Number(ratio));
  let input = $state(original ? fromGrams(original.dose, settings.units) : 15);

  const valueG = $derived(toGrams(Number(input), U));
  const res = $derived(base ? brewCup(base, mode, valueG, r, method?.absorption ?? 2) : {dose:0,water:0,beverage:0});
  const valid = $derived(res.dose > 0 && res.water > 0 && validBrew(valueG, r, method?.absorption ?? 2));
  const VERIFICATION: Record<string, { pl: string; en: string }> = {
    primary: { pl: 'źródło pierwotne', en: 'primary source' }, secondary: { pl: 'źródło wtórne', en: 'secondary source' },
    adapted: { pl: 'adaptacja', en: 'adaptation' }, generic: { pl: 'punkt startowy', en: 'starting point' },
    unverified: { pl: 'niesprawdzone', en: 'unverified' }
  };
  const scaled = $derived(base && valid ? scaleTo(base, res) : base);

  const grinder = $derived(grinders.find((g) => g.id === settings.grinder));
  const descriptor = $derived(base && grindDescriptors.find((d) => (base.grindUm[0] + base.grindUm[1]) / 2 <= d.maxUm));

  function instruction(step: Step, lang: 'pl' | 'en') {
    const valve = lang === 'pl' && step.valve ? (step.valve === 'open' ? 'Otwarty' : 'Zamknięty') : step.valve;
    return [valve, step.tempC == null ? null : fmtTemp(step.tempC, U), step.text[lang],
      step.durationSec ? step.durationSec + ' s' : null].filter(Boolean).join(' · ');
  }
  const timedSteps = $derived(scaled?.steps.map(s => ({
    ...s, text: { pl: instruction(s, 'pl'), en: instruction(s, 'en') }
  })) ?? []);

  function switchMode(m: Mode) {
    input = fromGrams(m === 'dose' ? res.dose : m === 'water' ? res.water : res.beverage, U);
    input = Math.round(input * 10) / 10;
    mode = m;
  }

  function saveMine() {
    if (!scaled || !valid) return;
    const name = saveName.trim() || scaled.name[L];
    const r: Recipe = { ...$state.snapshot(scaled), id: 'mine-' + Date.now(), name: { pl: name, en: name } };
    if (!saveRecipes([...mine.list, r])) return;
    goto(resolve('/mine'));
  }
  const yieldBased = method?.yieldBased;
  let saveName = $state('');
</script>

{#if !base || !scaled}
  <p>404</p>
{:else}
  <p class="label">{method?.name[L]}</p>
  <h1>{base.name[L]}</h1>
  {#if !base.verified}<p class="warn"><span class="badge">{tr(L, 'unverified')}</span> {tr(L, 'unverifiedLong')}</p>{/if}

  <section class="rule calc">
    <fieldset disabled={running} class="inputs">
      {#if base.id === 'v60-kasuya-46'}
        <p class="label">{L === 'pl' ? 'Smak (pierwsze 40%)' : 'Taste (first 40%)'}</p>
        <div class="seg"><button aria-pressed={balance === 70} onclick={() => balance = 70}>{L === 'pl' ? 'Kwaskowa' : 'Bright'}</button><button aria-pressed={balance === 60} onclick={() => balance = 60}>{L === 'pl' ? 'Balans' : 'Balanced'}</button><button aria-pressed={balance === 50} onclick={() => balance = 50}>{L === 'pl' ? 'Słodka' : 'Sweet'}</button></div>
        <p class="label">{L === 'pl' ? 'Moc (ostatnie 60%)' : 'Strength (last 60%)'}</p>
        <div class="seg"><button aria-pressed={strength === 2} onclick={() => strength = 2}>{L === 'pl' ? 'Lekka' : 'Light'}</button><button aria-pressed={strength === 3} onclick={() => strength = 3}>{L === 'pl' ? 'Średnia' : 'Medium'}</button><button aria-pressed={strength === 4} onclick={() => strength = 4}>{L === 'pl' ? 'Mocna' : 'Strong'}</button></div>
        <p class="label">{L === 'pl' ? 'Palenie' : 'Roast'}</p>
        <div class="seg"><button aria-pressed={roast === 93} onclick={() => roast = 93}>{L === 'pl' ? 'Jasne' : 'Light roast'}</button><button aria-pressed={roast === 88} onclick={() => roast = 88}>{L === 'pl' ? 'Średnie' : 'Medium roast'}</button><button aria-pressed={roast === 83} onclick={() => roast = 83}>{L === 'pl' ? 'Ciemne' : 'Dark roast'}</button></div>
      {/if}
      <p class="label">{tr(L, 'from')}</p>
      <div class="seg" role="group">
        <button aria-pressed={mode === 'dose'} onclick={() => switchMode('dose')}>{tr(L, 'coffee')}</button>
        <button aria-pressed={mode === 'water'} onclick={() => switchMode('water')}>{tr(L, yieldBased ? 'yield' : 'waterIn')}</button>
        {#if !yieldBased}<button aria-pressed={mode === 'beverage'} onclick={() => switchMode('beverage')}>{tr(L, 'beverage')}</button>{/if}
      </div>
      <label><span class="label">{U === 'metric' ? 'g' : 'oz'}</span><input type="number" inputmode="decimal" min="0" step="0.1" bind:value={input} /></label>
      <label><span class="label">{tr(L, 'ratio')} 1:</span><input type="number" inputmode="decimal" min="1" step="0.1" bind:value={ratio} /></label>
    </fieldset>
    {#if valid}<div class="out">
      <div><p class="label">{tr(L, 'coffee')}</p><div class="big">{fmtMass(res.dose, U)}</div></div>
      <div><p class="label">{tr(L, yieldBased ? 'yield' : 'waterIn')}</p><div class="big accent">{fmtMass(res.water, U)}</div></div>
      {#if scaled.bypass}<div><p class="label">Bypass</p><div class="mid">{fmtMass(scaled.bypass, U)}</div></div>{/if}
      {#if scaled.targetYield}<div><p class="label">{L === 'pl' ? 'Koncentrat' : 'Concentrate'}</p><div class="mid">{fmtMass(scaled.targetYield, U)}</div></div>{/if}
      {#if scaled.ice !== undefined}<div><p class="label">{tr(L, 'ice')}</p><div class="mid">{fmtMass(scaled.ice, U)}</div></div>{/if}
      {#if !yieldBased}<div><p class="label">{tr(L, 'beverage')} ≈</p><div class="mid">{fmtMass(res.beverage, U)}</div></div>{/if}
    </div>{:else}<p role="alert">{L === 'pl' ? 'Podaj poprawne dodatnie wartości; ratio musi przekraczać absorpcję.' : 'Enter valid positive values; ratio must exceed absorption.'}</p>{/if}
  </section>

  {#if res.water > (base.maxWater ?? Infinity) || res.dose < (base.minDose ?? 0) || res.dose > (base.maxDose ?? Infinity)}
    <p class="warn">{L === 'pl' ? 'Poza zakresem przepisu. Sprawdź pojemność sprzętu.' : 'Outside recipe range. Check brewer capacity.'}</p>
  {/if}
  <section class="rule facts">
    <div><p class="label">{tr(L, 'temp')}</p><div class="mid">{fmtTemp(base.tempC, U)}</div></div>
    <div><p class="label">{tr(L, 'grind')}</p><div class="mid">{base.grindUm[0]}–{base.grindUm[1]} µm ≈</div>
      <p>{descriptor?.text[L]}{#if grinder} · {grinder.name}: {grindSetting(base.grindUm[0], grinder.umPerStep)}–{grindSetting(base.grindUm[1], grinder.umPerStep)} {grinder.unit[L]}{/if}</p></div>
    <div><p class="label">{tr(L, 'time')}</p><div class="mid">{fmtTime(base.timeSec)}</div></div>
  </section>

  <section class="rule">
    <h2>{tr(L, 'steps')}</h2>
    {#if valid}<Timer bind:running steps={timedSteps} total={base.timeSec} lang={L} units={U} />{/if}
  </section>

  <section class="rule foot">
    <p class="label">{tr(L, 'source')}</p>
    <p>{#if base.verification}<span class="badge vbadge">{VERIFICATION[base.verification]?.[L] ?? base.verification}</span> {/if}{base.source.author} — {#if base.source.url}<a href={base.source.url} target="_blank" rel="noopener">{base.source.title} ↗</a>{:else}{base.source.title}{/if}</p>
    <div class="save"><input class="name" placeholder={tr(L, 'name')} bind:value={saveName} /><button disabled={!valid} onclick={saveMine}>{tr(L, 'saveMine')}</button></div>
    {#if base.id.startsWith('community-')}
      <p class="suggest"><a class="button" href={reportUrl(base)} target="_blank" rel="noopener">{tr(L, 'report')} ↗</a> <span class="muted">{tr(L, 'suggestHint')}</span></p>
    {/if}
    {#if base.id.startsWith('mine-')}
      <p class="suggest"><a class="button" href={suggestUrl(base)} target="_blank" rel="noopener">{tr(L, 'suggest')} ↗</a> <span class="muted">{tr(L, 'suggestHint')}</span></p>
    {/if}
  </section>
{/if}

<style>
  h1 { margin: 8px 0 32px; }
  section { padding-top: 16px; margin-top: 48px; }
  h2 { margin-bottom: 24px; }
  .warn { color: var(--muted); }
  .calc { display: grid; grid-template-columns: 5fr 7fr; gap: 48px; }
  .inputs { display: grid; gap: 16px; align-content: start; }
  label { display: grid; gap: 4px; }
  .out { display: grid; grid-template-columns: 1fr 1fr; gap: 32px; }
  .accent { color: var(--accent); }
  .facts { display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; }
  .facts p:not(.label) { color: var(--muted); margin: 4px 0 0; }
  .vbadge { margin-right: 8px; }
  .suggest { margin-top: 24px; display: flex; gap: 16px; align-items: center; flex-wrap: wrap; }
  .suggest .button { border: 1px solid var(--line); padding: 10px 16px; font-weight: 600; text-decoration: none; }
  .suggest .muted { color: var(--muted); font-size: 14px; }
  .save { display: flex; gap: 8px; width: 100%; max-width: 560px; margin-top: 16px; }
  .name { font-size: 17px; font-weight: 400; }
  .foot { display: grid; gap: 8px; justify-items: start; }
  @media (max-width: 760px) { .calc, .facts { grid-template-columns: 1fr; } }
</style>
