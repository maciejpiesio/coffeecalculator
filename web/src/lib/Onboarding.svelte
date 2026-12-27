<script lang="ts">
  // First-run setup: three optional steps (methods, grinder, modules and preferences), then one starter recipe per chosen method.
  // Shown while settings.onboarded is false; Settings → "Show introduction" sets it false again. Skip ends it at once.
  import { resolve } from '$app/paths';
  import { grinders, methods, recipes } from './data';
  import { settings, toggleGrinder } from './settings.svelte';
  import { gear } from './swiss.svelte';
  import { orderGear, ownedGrinders } from './gear';
  import { showName } from './grinder-copy';
  import { starterRecipes } from './onboarding';
  import { tr } from './i18n';
  import { UNIT_LABEL } from './water';
  import MethodIcon from './MethodIcon.svelte';

  const STEPS = 3;
  const L = $derived(settings.lang);
  let step = $state(0); // 0..2 setup, 3 starter recipes
  let heading: HTMLHeadingElement | undefined = $state();
  const list = $derived(orderGear(methods, gear.order));
  const owned = $derived(ownedGrinders(settings.grinders));
  const lastOne = (id: string) => owned.length === 1 && owned.includes(id);
  const starters = $derived(starterRecipes(list.filter(m => !settings.hidden.includes(m.id)).map(m => m.id), recipes));
  const methodName = (id: string) => methods.find(m => m.id === id)?.name[L] ?? '';
  const methodIcon = (id: string) => methods.find(m => m.id === id)?.icon ?? '';
  const done = () => (settings.onboarded = true);
  const toggle = (id: string, shown: boolean) =>
    (settings.hidden = shown ? settings.hidden.filter(x => x !== id) : [...settings.hidden, id]);
  // A new step moves focus to its title, so a screen reader starts there.
  $effect(() => { void step; heading?.focus(); });
</script>

<div class="ob wrap">
  <header class="top">
    {#if step < STEPS}
      <ol class="progress" aria-label="{tr(L, 'obStep')} {step + 1} / {STEPS}">
        {#each Array(STEPS) as _, i}<li class:on={i <= step} class:now={i === step}></li>{/each}
      </ol>
      <button class="text" onclick={done}>{tr(L, 'skip')}</button>
    {/if}
  </header>

  <div class="body">
    {#if step === 0}
      <h1 tabindex="-1" bind:this={heading}>{tr(L, 'obMethods')}</h1>
      <p class="muted hint">{tr(L, 'obMethodsHint')}</p>
      <section class="rule">
        {#each list as m (m.id)}
          <label class="m hair">
            <MethodIcon d={m.icon} />
            <span>{m.name[L]}</span>
            <input type="checkbox" checked={!settings.hidden.includes(m.id)} onchange={e => toggle(m.id, e.currentTarget.checked)} />
          </label>
        {/each}
      </section>
    {:else if step === 1}
      <h1 tabindex="-1" bind:this={heading}>{tr(L, 'obGrinder')}</h1>
      <p class="muted hint">{tr(L, 'obGrinderHint')}</p>
      <section class="rule">
        {#each grinders as g (g.id)}
          <label class="m hair">
            <span></span><span class="gn"><span>{showName(g.name)}</span>{#if lastOne(g.id)}<span class="t-caption muted" id={'ob-g-' + g.id}>{tr(L, 'grinderLastOne')}</span>{/if}</span>
            <input type="checkbox" checked={owned.includes(g.id)} aria-disabled={lastOne(g.id)} aria-describedby={lastOne(g.id) ? 'ob-g-' + g.id : undefined}
              onclick={e => { if (lastOne(g.id)) e.preventDefault(); }}
              onchange={e => toggleGrinder(g.id, e.currentTarget.checked)} />
          </label>
        {/each}
      </section>
    {:else if step === 2}
      <h1 tabindex="-1" bind:this={heading}>{tr(L, 'obPrefs')}</h1>
      <section class="rule">
        <h2>{tr(L, 'modules')}</h2>
        {#each ['journal', 'water'] as const as module}
          <label class="m hair">
            <span></span><span>{tr(L, module === 'journal' ? 'journalModule' : 'waterModule')}</span>
            <input type="checkbox" bind:checked={settings[module]} />
          </label>
        {/each}
      </section>
      <section class="prefs">
        <div class="row hair"><span class="label">{tr(L, 'language')}</span>
          <div class="seg"><button aria-pressed={settings.lang === 'pl'} onclick={() => (settings.lang = 'pl')}>Polski</button><button aria-pressed={settings.lang === 'en'} onclick={() => (settings.lang = 'en')}>English</button></div></div>
        <div class="row hair"><span class="label">{tr(L, 'units')}</span>
          <div class="seg"><button aria-pressed={settings.units === 'metric'} onclick={() => (settings.units = 'metric')}>{tr(L, 'metric')}</button><button aria-pressed={settings.units === 'imperial'} onclick={() => (settings.units = 'imperial')}>{tr(L, 'imperial')}</button></div></div>
        <div class="row hair"><span class="label">{tr(L, 'hardnessUnit')}</span>
          <div class="seg">{#each ['ppm', 'mgl', 'dh', 'gpg'] as const as h}<button aria-pressed={settings.hardness === h} onclick={() => (settings.hardness = h)}>{UNIT_LABEL[h]}</button>{/each}</div></div>
      </section>
    {:else}
      <h1 tabindex="-1" bind:this={heading}>{tr(L, 'obStarters')}</h1>
      <p class="muted hint">{tr(L, starters.length ? 'obStartersHint' : 'obNoStarters')}</p>
      {#if starters.length}
        <nav class="rule" aria-label={tr(L, 'obStarters')}>
          {#each starters as r (r.id)}
            <a class="s hair" href={resolve('/recipe') + '?id=' + encodeURIComponent(r.id)} onclick={done}>
              <MethodIcon d={methodIcon(r.method)} />
              <span class="grow"><span class="t-caption muted">{methodName(r.method)}</span><span class="t-row">{r.name[L]}</span>{#if r.source.author}<span class="t-caption muted">{r.source.author}</span>{/if}</span>
            </a>
          {/each}
        </nav>
      {/if}
    {/if}
  </div>

  <footer class="bottom">
    {#if step > 0}<button class="text" onclick={() => step--}>{tr(L, 'back')}</button>{/if}
    <span class="grow"></span>
    {#if step < STEPS}
      <button class="primary" onclick={() => step++}>{tr(L, step === STEPS - 1 ? 'obFinish' : 'next')}</button>
    {:else}
      <button class="primary" onclick={done}>{tr(L, 'obOpenApp')}</button>
    {/if}
  </footer>
</div>

<style>
  .ob { min-height: 100vh; min-height: 100dvh; display: flex; flex-direction: column; padding-top: env(safe-area-inset-top); }
  .top { display: flex; align-items: center; gap: 16px; min-height: var(--bar); }
  .progress { flex: 1; display: flex; gap: 6px; list-style: none; margin: 0; padding: 0; }
  .progress li { width: 16px; height: 4px; background: var(--hair); }
  .progress li.on { background: var(--accent); }
  .progress li.now { width: 40px; }
  .text { border: 0; background: none; margin-right: -16px; }
  .bottom .text { margin: 0 0 0 -16px; }
  .body { flex: 1; padding-bottom: 24px; }
  h1 { margin: 32px 0 16px; outline: none; }
  .hint { margin-bottom: 16px; }
  .muted { color: var(--muted); }
  section { padding-top: 12px; }
  .rule > .hair:first-child, section:not(.rule) > .hair:first-child { border-top: 0; }
  .prefs { margin-top: 16px; }
  .gn { display: flex; flex-direction: column; }
  .gn .t-caption { font-weight: 400; }
  .m { display: grid; grid-template-columns: 28px 1fr auto; align-items: center; gap: 12px; min-height: var(--row); cursor: pointer; font-size: 1.125rem; font-weight: 700; }
  .m input { width: 22px; height: 22px; min-height: 0; padding: 0; accent-color: var(--accent); }
  .row { display: grid; grid-template-columns: 4fr 8fr; align-items: center; gap: 24px; padding: 16px 0; }
  .s { display: flex; align-items: center; gap: 12px; min-height: var(--row); padding: 12px 0; }
  .s .grow { display: grid; gap: 2px; min-width: 0; }
  .bottom { position: sticky; bottom: 0; display: flex; align-items: center; gap: 16px; padding: 16px 0 calc(16px + env(safe-area-inset-bottom)); background: var(--bg); border-top: 2px solid var(--line); }
  .bottom .grow { flex: 1; }
  .bottom .primary { min-height: var(--primary-h); padding: 0 24px; }
  @media (max-width: 640px) { .row { grid-template-columns: 1fr; gap: 8px; } }
</style>
