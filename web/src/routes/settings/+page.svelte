<script lang="ts">
  import { asset } from '$app/paths';
  import { grinders, methods } from '#lib/data.ts';
  import MethodIcon from '#lib/MethodIcon.svelte';
  import { community, refreshCommunity } from '#lib/community.svelte.ts';
  import { REPO } from '#lib/community.ts';
  const fmtDate = (t: number) => (t ? new Date(t).toLocaleString(settings.lang) : '—');
  import { settings, palettes, toggleGrinder } from '#lib/settings.svelte.ts';
  import { canVibrate, feedback, preview, unlock } from '#lib/sensory.ts';
  import type { FeedbackPrefs } from '#lib/feedback.ts';
  import { LIST_FIELDS } from '#lib/listline.ts';
  import { SCALES, UNIT_LABEL, validMachineSpec, type MachineSpec } from '#lib/water.ts';
  /** One machine-spec field; an empty field drops it, no field at all clears the spec (never exported). */
  function setSpec(p: 'gh' | 'kh' | 'chloride', k: 'min' | 'max', raw: string) {
    const v = raw.trim() === '' ? null : Number(raw.replace(',', '.'));
    if (v != null && !(Number.isFinite(v) && v >= 0)) return;
    const spec: any = JSON.parse(JSON.stringify(settings.machineSpec ?? {}));
    spec[p] = { ...spec[p], [k]: v ?? undefined };
    for (const key of Object.keys(spec)) { spec[key] = JSON.parse(JSON.stringify(spec[key])); if (!Object.keys(spec[key]).length) delete spec[key]; }
    settings.machineSpec = Object.keys(spec).length && validMachineSpec(spec) ? spec as MachineSpec : null;
  }
  import { page } from '$app/state';
  import { resolve } from '$app/paths';
  import changelog from '../../../../shared/data/changelog.json';
  const version = changelog[0]?.version ?? '';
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
  import { num, tr, trf } from '#lib/i18n.ts';
  import { gear, setGearOrder, myGrinders } from '#lib/swiss.svelte.ts';
  import { current } from '#lib/grinder.ts';
  import { grinderName, showName } from '#lib/grinder-copy.ts';
  import GrinderDetail from '#lib/GrinderDetail.svelte';
  import GrinderConverter from '#lib/GrinderConverter.svelte';
  import { orderGear, moveGear, ownedGrinders, pickGrinder } from '#lib/gear.ts';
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
  // Settings index and sub-pages (?s=…): the same controls, grouped; Back returns to the index.
  const SECTIONS = ['general', 'grinders', 'appearance', 'list', 'sound', 'methods', 'community', 'about'];
  const sec = $derived(SECTIONS.find((x) => x === page.url.searchParams.get('s')) ?? null); // unknown: the index
  const owned = $derived(ownedGrinders(settings.grinders, myGrinders.list));
  // The last owned grinder cannot be switched off; it stays checked (not greyed) and says why.
  const lastOne = (id: string) => owned.length === 1 && owned.includes(id);
  const ownedNames = $derived(owned.map(id => grinderName(id, myGrinders.list)));
  const gname = $derived(ownedNames.length > 2 ? `${tr(L, 'grindersCount')} ${ownedNames.length}` : ownedNames.join(', '));
  // Grinders sub-views: one of my grinders (&g=id, &g=new) or the converter (&v=convert).
  const gView = $derived(sec === 'grinders' ? page.url.searchParams.get('g') : null);
  const convert = $derived(sec === 'grinders' && page.url.searchParams.get('v') === 'convert');
  const gTitle = $derived(gView === 'new' ? tr(L, 'addGrinder') : gView ? showName(myGrinders.list.find(x => x.id === gView)?.name) ?? tr(L, 'unknownGrinder') : convert ? tr(L, 'converter') : null);
  const fieldNames = $derived(LIST_FIELDS.filter((f) => settings.listFields.includes(f)).map((f) => tr(L, f === 'dose' ? 'coffee' : f)).join(', '));
  const pages = $derived([
    { id: 'general', title: tr(L, 'general'), summary: [settings.lang === 'pl' ? 'Polski' : 'English', tr(L, settings.units), UNIT_LABEL[settings.hardness], ...(['journal', 'water'] as const).filter(k => settings[k]).map(k => tr(L, k))].join(' · ') },
    { id: 'water', title: tr(L, 'settingsWater'), summary: tr(L, 'machineTitle') + ' · ' + tr(L, settings.machineSpec ? 'on' : 'off') },
    { id: 'grinders', title: tr(L, 'grinders'), summary: [gname, settings.grinderDefault && owned.includes(settings.grinderDefault) ? grinderName(settings.grinderDefault, myGrinders.list) : tr(L, 'lastUsed')].join(' · ') },
    { id: 'appearance', title: tr(L, 'appearance'), summary: [tr(L, settings.theme === 'system' ? 'themeSystem' : settings.theme === 'light' ? 'themeLight' : 'themeDark'), paletteName[settings.palette] ?? tr(L, 'paletteSwiss')].join(' · ') },
    { id: 'list', title: tr(L, 'recipeList'), summary: fieldNames || '—' },
    { id: 'sound', title: L === 'pl' ? 'Dźwięk i wibracje' : 'Sound & vibration', summary: feedbackRows.filter((r) => settings[r.key]).map((r) => r.label[L]).join(' · ') || tr(L, 'off') },
    { id: 'methods', title: tr(L, 'methods'), summary: tr(L, 'shownCount') + (methods.length - settings.hidden.length) },
    { id: 'community', title: tr(L, 'community'), summary: tr(L, settings.community ? 'on' : 'off') },
    { id: 'about', title: tr(L, 'about'), summary: version + ' · ' + tr(L, 'licenses') }
  ]);
  const currentPage = $derived(pages.find((p) => p.id === sec));
</script>

{#if !sec}
<h1 class="title">{tr(L, 'settings')}</h1>
<nav class="rule idx" aria-label={tr(L, 'settings')}>
  {#each pages as pg (pg.id)}
    <a class="ir hair" href={resolve('/settings') + '?s=' + pg.id}>
      <span class="grow"><span class="t-method">{pg.title}</span><span class="t-caption muted sub">{pg.summary}</span></span>
      <Icon name="chevron" size={20} />
    </a>
  {/each}
</nav>
<p><button class="intro" onclick={() => (settings.onboarded = false)}>{tr(L, 'showIntro')}</button></p>
{:else}
<header class="sub-head">
  <a class="icon-btn" href={resolve('/settings') + (gTitle ? '?s=grinders' : '')} aria-label={tr(L, 'back')}><Icon name="back" /></a>
</header>
<h1 class="title">{gTitle ?? currentPage?.title}</h1>
{#if sec === 'general'}
<section class="rule">
  <div class="row hair"><span class="label">{tr(L, 'language')}</span>
    <div class="seg"><button aria-pressed={settings.lang === 'pl'} onclick={() => (settings.lang = 'pl')}>Polski</button><button aria-pressed={settings.lang === 'en'} onclick={() => (settings.lang = 'en')}>English</button></div></div>
  <div class="row hair"><span class="label">{tr(L, 'units')}</span>
    <div class="seg"><button aria-pressed={settings.units === 'metric'} onclick={() => (settings.units = 'metric')}>{tr(L, 'metric')}</button><button aria-pressed={settings.units === 'imperial'} onclick={() => (settings.units = 'imperial')}>{tr(L, 'imperial')}</button></div></div>
  <div class="row hair"><span class="label">{tr(L, 'hardnessUnit')}</span>
    <div class="seg">{#each ['ppm', 'mgl', 'dh', 'gpg'] as const as h}<button aria-pressed={settings.hardness === h} onclick={() => (settings.hardness = h)}>{UNIT_LABEL[h]}</button>{/each}</div></div>
  <div class="row hair"><span class="label">{tr(L, 'scaleLabel')}</span>
    <div class="seg">{#each SCALES as sc}<button aria-pressed={settings.waterScale === sc} onclick={() => (settings.waterScale = sc)}>{num(L, sc, 3)} g</button>{/each}</div></div>
  <label class="m hair">
    <span></span><span>{tr(L, 'countdownSetting')}</span>
    <input type="checkbox" bind:checked={settings.countdown} />
  </label>
</section>
<section class="rule">
  <h2>{tr(L, 'modules')}</h2>
  {#each ['journal', 'water'] as const as module}
    <label class="m hair">
      <span></span><span>{tr(L, module === 'journal' ? 'journalModule' : 'waterModule')}</span>
      <input type="checkbox" bind:checked={settings[module]} />
    </label>
  {/each}
</section>
{:else if sec === 'water'}
<section class="rule">
  <h2>{tr(L, 'machineTitle')}</h2>
  <p class="muted hint">{tr(L, 'machineHint')}</p>
  {#each [['gh', 'min'], ['gh', 'max'], ['kh', 'min'], ['kh', 'max'], ['chloride', 'max']] as const as [p, k]}
    <label class="row hair"><span class="label">{p === 'chloride' ? tr(L, 'machineChloride') + ' · mg/l' : (p === 'gh' ? 'GH' : 'KH') + ' · ppm CaCO3'} · {tr(L, k === 'min' ? 'rangeMin' : 'rangeMax')}</span>
      <input type="number" inputmode="decimal" min="0" value={(settings.machineSpec as any)?.[p]?.[k] ?? ''} oninput={e => setSpec(p, k, e.currentTarget.value)} /></label>
  {/each}
  {#if settings.machineSpec}<p><button onclick={() => (settings.machineSpec = null)}>{tr(L, 'machineClear')}</button></p>{/if}
  <p class="muted hint">{tr(L, 'machineCopy')}</p>
</section>
{:else if sec === 'grinders' && gView}
<GrinderDetail id={gView} />
{:else if convert}
<GrinderConverter from={page.url.searchParams.get('from')} setting={page.url.searchParams.get('set') ?? ''} />
{:else if sec === 'grinders'}
<section class="rule">
  <h2>{tr(L, 'physicalGrinders')}</h2>
  {#each myGrinders.list as x (x.id)}
    <div class="m hair gi">
      <input type="checkbox" aria-label={x.name} checked={owned.includes(x.id)} disabled={x.archived}
        aria-disabled={lastOne(x.id)} aria-describedby={lastOne(x.id) ? 'gl-' + x.id : undefined}
        onclick={(e) => { if (lastOne(x.id)) e.preventDefault(); }}
        onchange={(e) => toggleGrinder(x.id, e.currentTarget.checked)} />
      <a class="ir" href={resolve('/settings') + '?s=grinders&g=' + x.id}>
        <span class="grow"><span>{showName(x.name)}</span><span class="t-caption muted sub">{showName(grinders.find(g => g.id === x.model)?.name ?? x.model)} · {trf(L, 'calibrationN', { rev: current(x).rev })}{x.burrs ? ' · ' + x.burrs : ''}{x.archived ? ' · ' + tr(L, 'grinderArchived') : ''}</span>{#if lastOne(x.id)}<span class="t-caption muted sub" id={'gl-' + x.id}>{tr(L, 'grinderLastOne')}</span>{/if}</span>
        <Icon name="chevron" size={20} />
      </a>
    </div>
  {:else}
    <p class="muted hint">{tr(L, 'physicalHint')}</p>
  {/each}
  <p class="tools"><a class="lic" href={resolve('/settings') + '?s=grinders&g=new'}>{tr(L, 'addGrinder')}</a>
    <a class="lic" href={resolve('/settings') + '?s=grinders&v=convert'}>{tr(L, 'converter')}</a></p>
</section>
<section class="rule">
  <h2>{tr(L, 'grinderModels')}</h2>
  {#each grinders as g (g.id)}
    <label class="m hair">
      <span></span><span class="gn"><span>{showName(g.name)}</span>{#if lastOne(g.id)}<span class="t-caption muted" id={'gm-' + g.id}>{tr(L, 'grinderLastOne')}</span>{/if}</span>
      <input type="checkbox" checked={owned.includes(g.id)} aria-disabled={lastOne(g.id)} aria-describedby={lastOne(g.id) ? 'gm-' + g.id : undefined}
        onclick={(e) => { if (lastOne(g.id)) e.preventDefault(); }}
        onchange={(e) => toggleGrinder(g.id, e.currentTarget.checked)} />
    </label>
  {/each}
  <div class="row hair"><label class="label" for="grinder-default">{tr(L, 'grinderForRecipes')}</label>
    <select id="grinder-default" value={settings.grinderDefault && owned.includes(settings.grinderDefault) ? settings.grinderDefault : ''}
      onchange={(e) => { settings.grinderDefault = e.currentTarget.value || null; settings.grinder = pickGrinder(owned, settings.grinderDefault, settings.grinder); }}>
      <option value="">{tr(L, 'lastUsed')}</option>
      {#each owned as id (id)}<option value={id}>{grinderName(id, myGrinders.list)}</option>{/each}
    </select></div>
</section>
{:else if sec === 'appearance'}
<section class="rule">
  <div class="row hair"><span class="label">{tr(L, 'theme')}</span>
    <div class="seg">{#each [['system', 'themeSystem'], ['light', 'themeLight'], ['dark', 'themeDark']] as const as [t, k]}<button aria-pressed={settings.theme === t} onclick={() => (settings.theme = t)}>{tr(L, k)}</button>{/each}</div></div>
  <div class="row hair"><label class="label" for="palette">{tr(L, 'palette')}</label>
    <select id="palette" bind:value={settings.palette}>{#each palettes as p}<option value={p}>{paletteName[p] ?? tr(L, 'paletteSwiss')}</option>{/each}</select></div>
</section>
{:else if sec === 'list'}
<section class="rule">
  <p class="muted hint">{tr(L, 'recipeListHint')}</p>
  {#each LIST_FIELDS as f (f)}
    <label class="m hair">
      <span></span><span>{tr(L, f === 'dose' ? 'coffee' : f)}</span>
      <input type="checkbox" checked={settings.listFields.includes(f)}
        onchange={(e) => (settings.listFields = LIST_FIELDS.filter(x => x === f ? e.currentTarget.checked : settings.listFields.includes(x)))} />
    </label>
  {/each}
</section>
{:else if sec === 'sound'}
<section class="rule">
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
{:else if sec === 'methods'}
<section class="rule">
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
{:else if sec === 'community'}
<section class="rule">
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
{:else if sec === 'about'}
<section class="rule">
  <p class="hint">{tr(L, 'aboutAuthor')}</p>
  <p><a class="lic" href={REPO} target="_blank" rel="noopener">{tr(L, 'aboutGithub')} ↗</a></p>
</section>
<section class="rule methods">
  <h2>{tr(L, 'android')}</h2>
  <p class="hint">{tr(L, 'androidHint')}</p>
  <p><a class="lic" href={`${REPO}/releases/latest`} target="_blank" rel="noopener">{tr(L, 'androidApk')} ↗</a></p>
  <p><a class="lic" href={`https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/${REPO}`} target="_blank" rel="noopener">{tr(L, 'androidObtainium')} ↗</a></p>
</section>
<section class="rule methods">
  <h2>{tr(L, 'licenses')}</h2>
  <p><a class="lic" href={asset('licenses/inter-ofl.txt')} target="_blank" rel="noopener">{tr(L, 'fontLicense')} ↗</a></p>
</section>
{/if}
{/if}

<style>
  .idx { margin-top: 0; }
  .intro { margin: 24px 0 48px; }
  .ir { display: flex; align-items: center; gap: 12px; min-height: 64px; padding: 8px 0; color: var(--fg); text-decoration: none; }
  .ir .grow { flex: 1; display: grid; gap: 2px; min-width: 0; }
  .sub-head { margin: 4px 0 0 -12px; }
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
  .gn { display: flex; flex-direction: column; }
  .gn .t-caption { font-weight: 400; }
  .m { display: grid; grid-template-columns: 28px 1fr auto; align-items: center; gap: 12px; min-height: var(--row); cursor: pointer; font-size: 1.125rem; font-weight: 700; }
  .gi { grid-template-columns: 28px 1fr; }
  .gi .ir { min-height: var(--row); padding: 0; }
  .m input { width: 22px; height: 22px; min-height: 0; padding: 0; accent-color: var(--accent); }
  @media (max-width: 640px) { .row { grid-template-columns: 1fr; gap: 8px; } }
</style>
