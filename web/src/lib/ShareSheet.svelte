<script lang="ts">
  // The share sheet and Brew Passport (SHARE-002/003): field picker, live card preview, format, Light / Dark, the link switch and the
  // actions. Nothing leaves the device except through the system share sheet, the clipboard or a download the user picks.
  import { onMount, untrack } from 'svelte';
  import type { Recipe } from '#lib/data.ts';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr, trf, type Key } from '#lib/i18n.ts';
  import { feedback } from '#lib/sensory.ts';
  import { copyText } from '#lib/community.ts';
  import { FILE_VERSION } from '#lib/recipes.ts';
  import Icon from '#lib/Icon.svelte';
  import { CARD_FORMATS, SHARE_FIELDS, cardFileName, cardFits, fresh, passportText, pickParts, shareLink, shareOutputs, shareRows, stampKey, type CardFormat, type ShareDoc, type ShareField, type Stamped } from '#lib/share.ts';
  import { cardColors, cardFonts, cardSvg, domMeasure, layoutCard, renderPng, type Measure } from '#lib/card.ts';

  let { doc, linkable = true, recipe = null, onclose }: {
    /** Every part the source has; the picker decides what the card, the text and the link show. */
    doc: ShareDoc; linkable?: boolean; recipe?: Recipe | null; onclose: () => void;
  } = $props();
  const L = $derived(settings.lang);
  const FORMATS: CardFormat[] = ['portrait', 'story', 'square'];
  const FIELD_KEY: Record<ShareField, Key> = { coffee: 'sfCoffee', roaster: 'sfRoaster', method: 'sfMethod', recipe: 'sfRecipe', dose: 'sfDose', water: 'sfWater',
    ratio: 'sfRatio', temp: 'sfTemp', grinder: 'sfGrinder', setting: 'sfSetting', time: 'sfTime', waterProfile: 'sfWaterProfile', taste: 'sfTaste',
    rating: 'sfRating', note: 'sfNote', branding: 'sfBranding' };
  // Note is always off when the sheet opens, whatever was kept.
  let fields = $state<ShareField[]>(untrack(() => settings.shareFields.filter(f => f !== 'note')));
  // Only fields that change what this document shows; the recipe fields and branding always.
  const available = $derived(SHARE_FIELDS.filter(f => ['method', 'recipe', 'dose', 'water', 'ratio', 'temp', 'time', 'branding'].includes(f)
    || JSON.stringify(shareRows(doc, [f], L, settings.units)) !== JSON.stringify(shareRows(doc, [], L, settings.units))));
  function toggle(f: ShareField, on: boolean) {
    fields = SHARE_FIELDS.filter(x => (x === f ? on : fields.includes(x)));
    settings.shareFields = fields;
    feedback(on ? 'on' : 'off');
  }
  const linkDoc = $derived(pickParts(doc, fields));
  const model = $derived(shareRows(linkDoc, fields, L, settings.units));

  let format = $state<CardFormat | null>('portrait');
  const systemDark = typeof matchMedia !== 'undefined' && matchMedia('(prefers-color-scheme: dark)').matches;
  let mode = $state<'light' | 'dark'>(untrack(() => (settings.theme === 'system' ? (systemDark ? 'dark' : 'light') : settings.theme)));
  let linkOn = $state(true);
  // The link is stamped with the document it was made from: a changed pick invalidates it at once, before the new one is ready.
  const linkKey = $derived(stampKey(linkDoc));
  let made = $state<Stamped<{ url: string; fits: boolean }> | null>(null);
  $effect(() => {
    const d = $state.snapshot(linkDoc) as ShareDoc, key = linkKey; let live = true;
    void shareLink(d).then(r => { if (live) made = { key, value: r }; });
    return () => { live = false; };
  });
  const out = $derived(shareOutputs(linkable, linkOn, fresh(made, linkKey)));
  const fits = $derived(out.fits), link = $derived(out.link);
  const text = $derived(passportText(model, L, link));

  // Card: fonts first (never a fallback font), then layout, SVG, PNG.
  let measure = $state<Measure | null>(null), fontCss = '', failed = $state(false);
  onMount(() => {
    dialog?.showModal();
    cardFonts().then(css => { fontCss = css; measure = domMeasure(); }).catch(() => (failed = true));
  });
  const fitOf = $derived(Object.fromEntries(FORMATS.map(f => [f, cardFits(model, f) && (!measure || !layoutCard(model, f, measure).overflow)])) as Record<CardFormat, boolean>);
  // The card is stamped like the link: only the image of the current rows, format and theme is shown, shared or saved.
  const cardKey = $derived(stampKey(format, model, mode, !!measure));
  let rendered = $state<Stamped<Blob> | null>(null), preview = $state<string | null>(null);
  const png = $derived(fresh(rendered, cardKey));
  $effect(() => {
    const f = format, m = model, me = measure, c = mode, key = cardKey;
    if (!f || !me || !fitOf[f]) return;
    let live = true;
    const l = layoutCard(m, f, me);
    renderPng(cardSvg(l, cardColors(c), fontCss), l)
      .then(b => { if (!live) return; rendered = { key, value: b }; if (preview) URL.revokeObjectURL(preview); preview = URL.createObjectURL(b); })
      .catch(() => { if (live) failed = true; });
    return () => { live = false; };
  });
  // Share waits for both: the link of this document and, with a format picked, its card.
  const cardPending = $derived(!!format && fitOf[format] && !failed && !png);
  const fileName = $derived(format ? cardFileName(model.title, format) : '');

  let status = $state<string | null>(null), manual = $state(false);
  const done = (k: Key) => { status = tr(L, k); feedback('save'); };
  async function share() {
    const data: ShareData = { text };
    if (png && format) {
      const file = new File([png], fileName, { type: 'image/png' });
      if (navigator.canShare?.({ files: [file] })) data.files = [file];
    }
    try { await navigator.share(data); feedback('save'); } catch { /* cancelled */ }
  }
  async function copy(value: string) {
    if (await copyText(value)) { manual = false; done('copied'); } else { manual = true; status = tr(L, 'copyFailed'); }
  }
  function download(blob: Blob, name: string) {
    const u = URL.createObjectURL(blob);
    const a = document.createElement('a'); a.href = u; a.download = name; a.click();
    setTimeout(() => URL.revokeObjectURL(u), 1000);
    feedback('save');
  }
  // Over budget, a recipe goes as a recipe file: the recipe only, never journal, beans, water, grinders or images.
  const recipeFile = () => recipe && download(new Blob([JSON.stringify({ version: FILE_VERSION, recipes: [$state.snapshot(recipe)] }, null, 2)], { type: 'application/json' }), 'dial-recipe.json');

  let dialog = $state<HTMLDialogElement>();
  const close = () => { dialog?.close(); };
  $effect(() => () => { if (preview) URL.revokeObjectURL(preview); });
</script>

<dialog bind:this={dialog} class="sheet" aria-labelledby="share-title" onclose={onclose}>
  <header>
    <h2 id="share-title" class="t-row">{tr(L, 'shareBrew')}</h2>
    <button class="icon-btn" aria-label={tr(L, 'close')} onclick={close}><Icon name="close" /></button>
  </header>

  <div class="card" aria-live="polite">
    {#if failed}<p role="alert" class="err">{tr(L, 'cardFailed')}</p>
    {:else if format && preview && png}<img src={preview} alt={text} width={CARD_FORMATS[format].width} height={CARD_FORMATS[format].height} />
    {:else if format && fitOf[format]}<div class="wait" style:aspect-ratio="{CARD_FORMATS[format].width} / {CARD_FORMATS[format].height}"></div>{/if}
  </div>

  <p class="label">{tr(L, 'shareFormat')}</p>
  <div class="seg">
    {#each FORMATS as f (f)}<button aria-pressed={format === f} disabled={!fitOf[f] || failed} onclick={() => { format = f; feedback('select'); }}>{tr(L, f === 'portrait' ? 'cardPortrait' : f === 'story' ? 'cardStory' : 'cardSquare')}</button>{/each}
    <button aria-pressed={format === null} onclick={() => { format = null; feedback('select'); }}>{tr(L, 'cardNone')}</button>
  </div>
  {#each FORMATS.filter(f => !fitOf[f]) as f (f)}<p class="t-caption muted">{tr(L, f === 'portrait' ? 'cardPortrait' : f === 'story' ? 'cardStory' : 'cardSquare')}: {trf(L, 'cardTooMany', { n: model.rows.length, m: CARD_FORMATS[f].maxRows })}</p>{/each}
  <p class="label">{tr(L, 'shareTheme')}</p>
  <div class="seg">
    <button aria-pressed={mode === 'light'} onclick={() => { mode = 'light'; feedback('select'); }}>{tr(L, 'themeLight')}</button>
    <button aria-pressed={mode === 'dark'} onclick={() => { mode = 'dark'; feedback('select'); }}>{tr(L, 'themeDark')}</button>
  </div>

  <fieldset class="fields">
    <legend class="label">{tr(L, 'shareFields')}</legend>
    {#each available as f (f)}
      <label class="check"><input type="checkbox" checked={fields.includes(f)} onchange={(e) => toggle(f, e.currentTarget.checked)} />{tr(L, FIELD_KEY[f])}</label>
    {/each}
    <p class="t-caption muted">{tr(L, 'shareWhole')}</p>
  </fieldset>

  <label class="check link"><input type="checkbox" bind:checked={linkOn} disabled={!linkable || !fits} />{tr(L, 'shareLinkOn')}</label>
  {#if !linkable}<p class="t-caption muted">{tr(L, 'shareNoRecord')}</p>
  {:else if !fits}<p class="t-caption muted" role="status">{tr(L, 'shareTooLong')}</p>{/if}

  <div class="actions">
    {#if typeof navigator !== 'undefined' && 'share' in navigator}<button class="primary" disabled={out.pending || cardPending} onclick={share}>{tr(L, 'share')}</button>{/if}
    <button disabled={out.pending} onclick={() => copy(text)}>{tr(L, 'copyText')}</button>
    {#if link}<button onclick={() => copy(link!)}>{tr(L, 'copyLink')}</button>{/if}
    {#if png && format}<button onclick={() => download(png!, fileName)}>{tr(L, 'saveImage')}</button>{/if}
    {#if linkable && !fits && recipe}<button onclick={recipeFile}>{tr(L, 'shareFile')}</button>{/if}
  </div>
  {#if status}<p class="t-caption" role="status">{status}</p>{/if}
  {#if manual}<textarea readonly rows="8" value={text} onfocus={(e) => e.currentTarget.select()} use:select></textarea>{/if}
</dialog>

<script module lang="ts">
  /** The text for manual copy is shown selected. */
  export function select(el: HTMLTextAreaElement) { el.focus(); el.select(); }
</script>

<style>
  .sheet { width: 100%; max-width: calc(var(--max) + 2 * var(--edge)); max-height: 100dvh; height: 100dvh; margin: 0 auto; padding: env(safe-area-inset-top) var(--edge) calc(24px + env(safe-area-inset-bottom));
    border: 0; background: var(--bg); color: var(--fg); overflow-y: auto; }
  .sheet::backdrop { background: var(--bg); }
  header { display: flex; align-items: center; justify-content: space-between; min-height: var(--bar); margin-right: -12px; border-bottom: 2px solid var(--line); }
  h2 { text-transform: none; letter-spacing: 0; }
  .card { margin: 16px 0; }
  .card img { display: block; width: 100%; height: auto; max-height: 60dvh; object-fit: contain; outline: 1px solid var(--hair); }
  .wait { width: 100%; max-height: 60dvh; outline: 1px solid var(--hair); }
  .label { display: block; margin: 16px 0 8px; color: var(--muted); }
  .seg button { min-height: var(--hit); }
  .fields { display: grid; grid-template-columns: repeat(auto-fill, minmax(160px, 1fr)); gap: 0 16px; margin-top: 8px; border-top: 1px solid var(--hair); }
  .fields legend { padding: 0; }
  .fields p { grid-column: 1 / -1; margin: 4px 0 0; }
  .check { display: flex; align-items: center; gap: 12px; min-height: var(--hit); font-weight: 600; }
  .check input { width: 24px; height: 24px; min-height: 0; accent-color: var(--button); flex: none; }
  .link { margin-top: 16px; border-top: 1px solid var(--hair); }
  .actions { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 16px; }
  .actions button { min-height: var(--hit); }
  .actions .primary { flex: 1 1 100%; min-height: var(--primary-h); font-size: 1.25rem; }
  .err { color: var(--accent); font-weight: 700; }
  textarea { width: 100%; margin-top: 8px; font: 0.875rem/1.4 inherit; border: 1px solid var(--hair); border-radius: var(--radius); padding: 8px; background: transparent; color: inherit; }
</style>
