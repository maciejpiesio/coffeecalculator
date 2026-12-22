<script lang="ts">
  import { asset } from '$app/paths';
  import { grinders, methods } from '#lib/data.ts';
  import MethodIcon from '#lib/MethodIcon.svelte';
  import { community, refreshCommunity } from '#lib/community.svelte.ts';
  import { REPO } from '#lib/community.ts';
  const fmtDate = (t: number) => (t ? new Date(t).toLocaleString(settings.lang) : '—');
  import { settings, palettes } from '#lib/settings.svelte.ts';
  import { canVibrate, feedback, preview, unlock } from '#lib/sensory.ts';
  import type { FeedbackPrefs } from '#lib/feedback.ts';
  import { LIST_FIELDS } from '#lib/listline.ts';
  const vibrate = canVibrate();
  const feedbackRows: { key: keyof FeedbackPrefs; label: { pl: string; en: string }; needs?: 'vibrate' | 'ui' }[] = [
    { key: 'touchHaptics', label: { pl: 'Haptyka interfejsu', en: 'Touch feedback' }, needs: 'vibrate' },
    { key: 'uiSounds', label: { pl: 'Dźwięki interfejsu', en: 'Interface sounds' } },
    { key: 'dialClicks', label: { pl: 'Dźwięk pokrętła', en: 'Dial clicks' }, needs: 'ui' },
    { key: 'brewSounds', label: { pl: 'Dźwięki parzenia', en: 'Brew sounds' } },
    { key: 'brewVibration', label: { pl: 'Wibracje parzenia', en: 'Brew vibration' }, needs: 'vibrate' }
  ];
  /** The new value counts at once: switching a category off is silent, switching on confirms with the new setting. */
  function toggleFeedback(k: keyof FeedbackPrefs, v: boolean) {
    settings[k] = v;
    if (v) unlock(); // still inside the gesture
    feedback(v ? 'on' : 'off');
  }
  const paletteName: Record<string, string> = { gruvbox: 'Gruvbox', solarized: 'Solarized', catppuccin: 'Catppuccin', rosepine: 'Rosé Pine', nord: 'Nord' };
  import { tr } from '#lib/i18n.ts';
  import { gear, setGearOrder } from '#lib/swiss.svelte.ts';
  import { orderGear, moveGear } from '#lib/gear.ts';
  import Icon from '#lib/Icon.svelte';
  const L = $derived(settings.lang);
  const list = $derived(orderGear(methods, gear.order));
  let reorder = $state(false);
  const move = (id: string, by: -1 | 1) => setGearOrder(moveGear(list.map((m) => m.id), id, by));
  // Drag on the handle: every half row moves the method one place. Arrow keys on the handle do the same.
  let drag: { id: string; y: number; row: number } | null = null;
  function down(e: PointerEvent, id: string) {
    const el = e.currentTarget as HTMLElement;
    drag = { id, y: e.clientY, row: el.closest('.m')!.getBoundingClientRect().height };
    el.setPointerCapture(e.pointerId);
    e.preventDefault();
  }
  function moveDrag(e: PointerEvent) {
    if (!drag) return;
    const dy = e.clientY - drag.y;
    if (Math.abs(dy) < drag.row / 2) return;
    const by = dy > 0 ? 1 : -1;
    move(drag.id, by);
    drag.y += by * drag.row;
  }
  function key(e: KeyboardEvent, id: string) {
    if (e.key === 'ArrowUp' || e.key === 'ArrowDown') { e.preventDefault(); move(id, e.key === 'ArrowUp' ? -1 : 1); }
  }
  const toggle = (id: string, shown: boolean) =>
    (settings.hidden = shown ? settings.hidden.filter((x) => x !== id) : [...settings.hidden, id]);
</script>

<h1 class="title">{tr(L, 'settings')}</h1>
<section class="rule">
  <div class="row hair"><span class="label">{tr(L, 'language')}</span>
    <div class="seg"><button aria-pressed={settings.lang === 'pl'} onclick={() => (settings.lang = 'pl')}>Polski</button><button aria-pressed={settings.lang === 'en'} onclick={() => (settings.lang = 'en')}>English</button></div></div>
  <div class="row hair"><span class="label">{tr(L, 'theme')}</span>
    <div class="seg">{#each [['system', 'themeSystem'], ['light', 'themeLight'], ['dark', 'themeDark']] as const as [t, k]}<button aria-pressed={settings.theme === t} onclick={() => (settings.theme = t)}>{tr(L, k)}</button>{/each}</div></div>
  <div class="row hair"><label class="label" for="palette">{tr(L, 'palette')}</label>
    <select id="palette" bind:value={settings.palette}>{#each palettes as p}<option value={p}>{paletteName[p] ?? tr(L, 'paletteSwiss')}</option>{/each}</select></div>
  <div class="row hair"><span class="label">{tr(L, 'units')}</span>
    <div class="seg"><button aria-pressed={settings.units === 'metric'} onclick={() => (settings.units = 'metric')}>{tr(L, 'metric')}</button><button aria-pressed={settings.units === 'imperial'} onclick={() => (settings.units = 'imperial')}>{tr(L, 'imperial')}</button></div></div>
  <div class="row hair"><span class="label">{tr(L, 'hardnessUnit')}</span>
    <div class="seg">{#each ['ppm', 'dh', 'gpg'] as const as h}<button aria-pressed={settings.hardness === h} onclick={() => (settings.hardness = h)}>{h === 'dh' ? '°dH' : h}</button>{/each}</div></div>
  <div class="row hair"><span class="label">{tr(L, 'grinder')}</span>
    <select bind:value={settings.grinder}>{#each grinders as g}<option value={g.id}>{g.name}</option>{/each}</select></div>
</section>

<section class="rule methods" aria-labelledby="fb-title">
  <h2 id="fb-title">{L === 'pl' ? 'Dźwięk i wibracje' : 'Sound & vibration'}</h2>
  {#each feedbackRows as r (r.key)}
    {@const off = r.needs === 'vibrate' ? !vibrate : r.needs === 'ui' ? !settings.uiSounds : false}
    <label class="m hair" class:dim={off}>
      <span></span><span>{r.label[L]}{#if r.needs === 'vibrate' && !vibrate}<small class="muted block">{L === 'pl' ? 'Ta przeglądarka nie udostępnia wibracji.' : 'This browser offers no vibration.'}</small>{/if}</span>
      <input type="checkbox" checked={settings[r.key] && !(r.needs === 'vibrate' && !vibrate)} disabled={off}
        onchange={(e) => toggleFeedback(r.key, e.currentTarget.checked)} />
    </label>
  {/each}
  <p class="muted hint">{L === 'pl' ? 'Przeglądarka nie zdradza trybu cichego telefonu; w tle sygnały są możliwie najlepsze.' : 'The browser cannot see the phone’s silent mode; in the background signals are best effort.'}</p>
  <p class="tools" role="group" aria-label={L === 'pl' ? 'Odsłuch (test)' : 'Preview (test)'}>
    <span class="label">{L === 'pl' ? 'Odsłuch (test)' : 'Preview (test)'}</span>
    <button onclick={() => preview('save', 'sound')}>{L === 'pl' ? 'Interfejs' : 'Interface'}</button>
    <button onclick={() => preview('mark', 'sound')}>{L === 'pl' ? 'Pokrętło' : 'Dial'}</button>
    <button onclick={() => preview('step', 'sound')}>{L === 'pl' ? 'Parzenie' : 'Brew'}</button>
    {#if vibrate}<button onclick={() => preview('finish', 'vibration')}>{L === 'pl' ? 'Wibracje' : 'Vibration'}</button>{/if}
  </p>
</section>

<section class="rule methods" aria-labelledby="list-title">
  <h2 id="list-title">{tr(L, 'recipeList')}</h2>
  <p class="muted hint">{tr(L, 'recipeListHint')}</p>
  {#each LIST_FIELDS as f (f)}
    <label class="m hair">
      <span></span><span>{tr(L, f === 'dose' ? 'coffee' : f)}</span>
      <input type="checkbox" checked={settings.listFields.includes(f)}
        onchange={(e) => (settings.listFields = LIST_FIELDS.filter(x => x === f ? e.currentTarget.checked : settings.listFields.includes(x)))} />
    </label>
  {/each}
</section>

<section class="rule methods">
  <h2>{tr(L, 'community')}</h2>
  <p class="muted">{tr(L, 'communityHint')}</p>
  <label class="m hair">
    <span></span><span>{tr(L, 'communityOn')}</span>
    <input type="checkbox" checked={settings.community} onchange={(e) => { settings.community = e.currentTarget.checked; void refreshCommunity(true); }} />
  </label>
  {#if settings.community}
    <p class="status">
      <button onclick={() => refreshCommunity(true)} disabled={community.loading}>{tr(L, 'refresh')}</button>
      <span class="muted">{community.loading ? '…' : tr(L, 'communityCount') + community.list.length + ' · ' + fmtDate(community.at)}</span>
      {#if community.error}<span role="alert">{tr(L, 'communityError')}</span>{/if}
    </p>
  {/if}
</section>

<section class="rule methods">
  <h2>{tr(L, 'methods')}</h2>
  <p class="muted">{tr(L, 'methodsHint')}</p>
  <div class="tools">
    {#if !reorder}<button onclick={() => (settings.hidden = settings.hidden.length ? [] : methods.map((m) => m.id))}>{tr(L, settings.hidden.length ? 'showAll' : 'hideAll')}</button>{/if}
    <button aria-pressed={reorder} onclick={() => (reorder = !reorder)}>{tr(L, reorder ? 'reorderDone' : 'reorder')}</button>
    {#if reorder && gear.order}<button onclick={() => setGearOrder(null)}>{tr(L, 'resetOrder')}</button>{/if}
  </div>
  {#if reorder}<p class="muted hint">{tr(L, 'dragHint')}</p>{/if}
  {#each list as m, i (m.id)}
    {#if reorder}
      <div class="m order hair">
        <button class="icon-btn handle" aria-label="{tr(L, 'reorder')}: {m.name[L]}" onpointerdown={(e) => down(e, m.id)} onpointermove={moveDrag}
          onpointerup={() => (drag = null)} onpointercancel={() => (drag = null)} onkeydown={(e) => key(e, m.id)}><Icon name="grip" /></button>
        <MethodIcon d={m.icon} />
        <span class:muted={settings.hidden.includes(m.id)}>{m.name[L]}</span>
        <button class="icon-btn" disabled={i === 0} aria-label="{tr(L, 'moveUp')}: {m.name[L]}" onclick={() => move(m.id, -1)}><Icon name="up" /></button>
        <button class="icon-btn" disabled={i === list.length - 1} aria-label="{tr(L, 'moveDown')}: {m.name[L]}" onclick={() => move(m.id, 1)}><Icon name="down" /></button>
      </div>
    {:else}
      <label class="m hair">
        <MethodIcon d={m.icon} />
        <span>{m.name[L]}</span>
        <input type="checkbox" checked={!settings.hidden.includes(m.id)} onchange={(e) => toggle(m.id, e.currentTarget.checked)} />
      </label>
    {/if}
  {/each}
</section>

<section class="rule methods">
  <h2>{tr(L, 'android')}</h2>
  <p class="hint">{tr(L, 'androidHint')}</p>
  <p><a class="lic" href={`${REPO}/releases/latest`} target="_blank" rel="noopener">{tr(L, 'androidApk')} ↗</a></p>
  <p><a class="lic" href={`https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/${REPO}`} target="_blank" rel="noopener">{tr(L, 'androidObtainium')} ↗</a></p>
</section>

<section class="rule methods">
  <h2>{tr(L, 'about')}</h2>
  <p class="hint">{tr(L, 'aboutAuthor')}</p>
  <p><a class="lic" href={REPO} target="_blank" rel="noopener">{tr(L, 'aboutGithub')} ↗</a></p>
</section>

<section class="rule methods">
  <h2>{tr(L, 'licenses')}</h2>
  <p><a class="lic" href={asset('licenses/inter-ofl.txt')} target="_blank" rel="noopener">{tr(L, 'fontLicense')} ↗</a></p>
</section>

<style>
  .title { margin: 12px 0 16px; }
  section { padding-top: 12px; }
  .lic { display: inline-flex; align-items: center; min-height: var(--hit); font-weight: 600; }
  .row { display: grid; grid-template-columns: 4fr 8fr; align-items: center; gap: 24px; padding: 16px 0; }
  .methods { margin-top: 24px; }
  .muted { color: var(--muted); }
  .block { display: block; font-size: 0.875rem; font-weight: 400; }
  .dim { opacity: 0.55; }
  .tools { display: flex; flex-wrap: wrap; gap: 8px; margin: 16px 0; }
  .hint { margin-bottom: 8px; }
  .m.order { grid-template-columns: 48px 28px 1fr 48px 48px; gap: 4px 8px; cursor: default; }
  .handle { touch-action: none; cursor: grab; margin-left: -12px; }
  .status { display: flex; gap: 16px; align-items: center; flex-wrap: wrap; margin-top: 16px; }
  .m { display: grid; grid-template-columns: 28px 1fr auto; align-items: center; gap: 12px; min-height: var(--row); cursor: pointer; font-size: 1.125rem; font-weight: 700; }
  .m input { width: 22px; height: 22px; min-height: 0; padding: 0; accent-color: var(--accent); }
  @media (max-width: 640px) { .row { grid-template-columns: 1fr; gap: 8px; } }
</style>
