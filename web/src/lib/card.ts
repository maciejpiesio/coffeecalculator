// Brew cards (SHARE-002, spec section 7.2-7.4): an SVG string from shareRows, drawn locally into a canvas and exported as PNG.
// Inter is embedded as data: URLs (an SVG used as an image cannot load fonts); no network, no server, no library.
import latinUrl from '@fontsource-variable/inter/files/inter-latin-wght-normal.woff2?url';
import latinExtUrl from '@fontsource-variable/inter/files/inter-latin-ext-wght-normal.woff2?url';
import { CARD_FORMATS, cardFits, type CardFormat, type ShareModel } from './share';

export type CardColors = { bg: string; fg: string; muted: string; hair: string; accent: string };
/** Width in px of one line of text at the given weight and size (tabular figures for values). */
export type Measure = (text: string, weight: number, size: number, tnum?: boolean) => number;

const M = 72, GRID = 24, RULE = 6, HAIR = 3, ROW = 96;
const T = { title: [112, 120, 800, 72], subtitle: [40, 56, 600], label: [32, 40, 600], value: [56, 64, 700, 40], brand: [32, 40, 700] } as const;
const ELLIPSIS = '…';
export const esc = (s: string) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

/** Greedy word wrap; a word wider than the line is broken by characters. */
function wrap(text: string, weight: number, size: number, width: number, measure: Measure, tnum = false): string[] {
  const lines: string[] = [];
  let line = '';
  for (const word of text.split(/\s+/).filter(Boolean)) {
    const next = line ? line + ' ' + word : word;
    if (measure(next, weight, size, tnum) <= width) { line = next; continue; }
    if (line) lines.push(line);
    line = '';
    let part = '';
    for (const ch of word) {
      if (measure(part + ch, weight, size, tnum) > width && part) { lines.push(part); part = ''; }
      part += ch;
    }
    line = part;
  }
  if (line) lines.push(line);
  return lines.length ? lines : [''];
}
/** Keeps max lines; the last one ends with "…" when text was cut. */
function clamp(lines: string[], max: number, weight: number, size: number, width: number, measure: Measure, tnum = false): string[] {
  if (lines.length <= max) return lines;
  const out = lines.slice(0, max);
  let last = out[max - 1];
  while (last && measure(last + ELLIPSIS, weight, size, tnum) > width) last = [...last].slice(0, -1).join('').trimEnd();
  out[max - 1] = last + ELLIPSIS;
  return out;
}

type Text = { x: number; y: number; text: string; weight: number; size: number; fill: keyof CardColors; end?: boolean; tnum?: boolean };
type Rect = { x: number; y: number; w: number; h: number; fill: keyof CardColors };
export type CardLayout = { width: number; height: number; texts: Text[]; rects: Rect[]; mark: { x: number; y: number } | null; overflow: boolean };
// Baseline inside a line box: Inter's ascender and descender split the half-leading evenly.
const base = (top: number, line: number, size: number) => top + (line - size) / 2 + size * 0.82;

/** The largest title (112 down to 72) with which everything fits; the smallest one when nothing does (then overflow). */
export function layoutCard(m: ShareModel, format: CardFormat, measure: Measure): CardLayout {
  let l = build(m, format, measure, T.title[0]);
  for (let size = T.title[0] - 8; l.overflow && cardFits(m, format) && size >= T.title[3]; size -= 8) l = build(m, format, measure, size);
  return l;
}
function build(m: ShareModel, format: CardFormat, measure: Measure, start: number): CardLayout {
  const f = CARD_FORMATS[format];
  const W = f.width, H = f.height, inner = W - 2 * M;
  const top = 'safeTop' in f ? f.safeTop : M, bottom = H - ('safeBottom' in f ? f.safeBottom : M);
  const texts: Text[] = [], rects: Rect[] = [];
  let y = top;
  rects.push({ x: M, y, w: inner, h: RULE, fill: 'fg' });
  y += RULE + GRID;
  // Title: 112/120 up to 3 lines, then 8 px smaller down to 72, then the last line ends with "…".
  let size: number = start, lines: string[] = [];
  for (; size >= T.title[3]; size -= 8) { lines = wrap(m.title, 800, size, inner, measure); if (lines.length <= 3) break; }
  size = Math.max(size, T.title[3]);
  lines = clamp(lines, 3, 800, size, inner, measure);
  const tLine = Math.round((size * T.title[1]) / T.title[0]);
  for (const l of lines) { texts.push({ x: M, y: base(y, tLine, size), text: l, weight: 800, size, fill: 'fg' }); y += tLine; }
  if (m.subtitle) {
    for (const l of clamp(wrap(m.subtitle, 600, 40, inner, measure), 2, 600, 40, inner, measure)) {
      texts.push({ x: M, y: base(y, 56, 40), text: l, weight: 600, size: 40, fill: 'muted' }); y += 56;
    }
  }
  y += GRID;
  const footer = m.brand ? bottom - 48 : bottom;
  let overflow = !cardFits(m, format);
  for (const r of m.rows) {
    const label = measure(r.label, 600, 32);
    const room = inner - label - GRID;
    let vs: number = T.value[0], v = [r.value];
    while (vs > T.value[3] && measure(r.value, 700, vs, true) > room) vs -= 8;
    if (measure(r.value, 700, vs, true) > room) v = clamp(wrap(r.value, 700, vs, room, measure, true), 2, 700, vs, room, measure, true);
    const h = v.length > 1 ? 2 * ROW : ROW;
    rects.push({ x: M, y, w: inner, h: HAIR, fill: 'hair' });
    const box = (ROW - HAIR - 64) / 2;
    // Two lines keep the value's 56/64 leading, centred in the two rows; the label sits on the first line's baseline.
    const vLine = v.length > 1 ? Math.round((vs * 64) / 56) : 64;
    const vTop = v.length > 1 ? y + HAIR + (h - HAIR - 2 * vLine) / 2 : y + HAIR + box;
    texts.push({ x: M, y: v.length > 1 ? base(vTop, vLine, vs) : base(y + HAIR + box, 64, 32), text: r.label, weight: 600, size: 32, fill: 'muted' });
    v.forEach((line, i) => texts.push({ x: W - M, y: base(vTop + i * vLine, vLine, vs), text: line, weight: 700, size: vs, fill: 'fg', end: true, tnum: true }));
    y += h;
  }
  if (y > footer - (m.brand ? GRID : 0)) overflow = true;
  let mark = null;
  if (m.brand) {
    mark = { x: M, y: footer };
    texts.push({ x: M + 48 + 16, y: base(footer + 4, 40, 32), text: 'Dial', weight: 700, size: 32, fill: 'fg' });
    texts.push({ x: W - M, y: base(footer + 4, 40, 32), text: 'coffee.piesio.cloud', weight: 600, size: 32, fill: 'muted', end: true });
  }
  return { width: W, height: H, texts, rects, mark, overflow };
}

/** The card as SVG text. Every string is escaped; red appears only in the mark's arc. */
export function cardSvg(l: CardLayout, c: CardColors, fontCss: string): string {
  const t = l.texts.map(x => `<text x="${x.x}" y="${x.y.toFixed(1)}" font-weight="${x.weight}" font-size="${x.size}" fill="${c[x.fill]}"${x.end ? ' text-anchor="end"' : ''}${x.tnum ? ' class="v"' : ''}>${esc(x.text)}</text>`).join('');
  const r = l.rects.map(x => `<rect x="${x.x}" y="${x.y}" width="${x.w}" height="${x.h}" fill="${c[x.fill]}"/>`).join('');
  // docs/brand/mark.svg (viewBox 26 26 56 56) at 48 px.
  const mark = l.mark ? `<g transform="translate(${l.mark.x} ${l.mark.y}) scale(${48 / 56}) translate(-26 -26)"><path d="M74.785,66.0 A24,24 0 1,1 54.0,30.0" fill="none" stroke="${c.fg}" stroke-width="8"/><path d="M54.0,30.0 A24,24 0 0,1 74.785,66.0" fill="none" stroke="${c.accent}" stroke-width="8"/><path d="M50,54 a4,4 0 1,0 8,0 a4,4 0 1,0 -8,0z" fill="${c.fg}"/></g>` : '';
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${l.width}" height="${l.height}" viewBox="0 0 ${l.width} ${l.height}"><style>${fontCss}text{font-family:'Inter';font-kerning:normal}.v{font-feature-settings:'tnum' 1}</style><rect width="100%" height="100%" fill="${c.bg}"/>${r}${t}${mark}</svg>`;
}

// ---- Browser side: fonts, colours, measuring, PNG.
let fonts: Promise<string> | null = null;
const dataUrl = async (url: string) => {
  const bytes = new Uint8Array(await (await fetch(url)).arrayBuffer());
  let s = '';
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return 'data:font/woff2;base64,' + btoa(s);
};
/** The @font-face CSS with both subsets inline (latin-ext carries ą ę ł ń ó ś ź ż), after the document's Inter is ready for measuring. */
export function cardFonts(): Promise<string> {
  fonts ??= (async () => {
    const [latin, ext] = await Promise.all([dataUrl(latinUrl), dataUrl(latinExtUrl)]);
    await Promise.all([600, 700, 800].map(w => document.fonts.load(`${w} 40px "Inter Variable"`, 'Zażółć gęślą jaźń 0123')));
    if (!document.fonts.check('800 40px "Inter Variable"', 'ĄĘŁŃÓŚŹŻ')) throw Error('Inter not loaded');
    return `@font-face{font-family:'Inter';font-weight:100 900;src:url(${ext}) format('woff2');unicode-range:U+0100-02BA,U+02BD-02C5,U+02C7-02CC,U+02CE-02D7,U+02DD-02FF,U+0304,U+0308,U+0329,U+1D00-1DBF,U+1E00-1E9F,U+1EF2-1EFF,U+2020,U+20A0-20AB,U+20AD-20C4,U+2113,U+2C60-2C7F,U+A720-A7FF}`
      + `@font-face{font-family:'Inter';font-weight:100 900;src:url(${latin}) format('woff2');unicode-range:U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+0304,U+0308,U+0329,U+2000-206F,U+20AC,U+2122,U+2191,U+2193,U+2212,U+2215,U+FEFF,U+FFFD}`;
  })();
  fonts.catch(() => { fonts = null; });
  return fonts;
}
/** Measures with a hidden span in the document's Inter, so tabular figures count as they will be drawn. */
export function domMeasure(): Measure {
  const span = document.createElement('span');
  span.setAttribute('aria-hidden', 'true');
  span.style.cssText = "position:absolute;left:-99999px;top:0;white-space:pre;font-family:'Inter Variable';font-kerning:normal;visibility:hidden";
  document.body.append(span);
  const cache = new Map<string, number>();
  return (text, weight, size, tnum = false) => {
    const k = `${weight}|${size}|${tnum}|${text}`;
    let w = cache.get(k);
    if (w == null) {
      span.style.fontWeight = String(weight); span.style.fontSize = size + 'px'; span.style.fontFeatureSettings = tnum ? "'tnum' 1" : 'normal';
      span.textContent = text;
      w = span.getBoundingClientRect().width;
      cache.set(k, w);
    }
    return w;
  };
}
/** The active palette's resolved tokens for a light or dark card (never the brew screen's pure black). */
export function cardColors(mode: 'light' | 'dark'): CardColors {
  const el = document.createElement('div');
  el.style.colorScheme = mode;
  document.documentElement.append(el);
  const read = (t: string) => { el.style.color = `var(--${t})`; return getComputedStyle(el).color; };
  const c = { bg: read('bg'), fg: read('fg'), muted: read('muted'), hair: read('hair'), accent: read('accent') };
  el.remove();
  return c;
}
/**
 * Draws the SVG into a canvas of the format size and exports PNG. An SVG image may rasterise before its data: font is ready and
 * then shows no text at all, so the first line's box is checked for ink and the draw is retried; never handed out without its text.
 */
export async function renderPng(svg: string, l: CardLayout): Promise<Blob> {
  const { width, height } = l;
  const url = URL.createObjectURL(new Blob([svg], { type: 'image/svg+xml' }));
  const canvas = document.createElement('canvas');
  canvas.width = width; canvas.height = height;
  const ctx = canvas.getContext('2d', { willReadFrequently: true })!;
  const probe = l.texts[0];
  try {
    for (let i = 0; i < 12; i++) {
      const img = new Image(width, height);
      img.src = url;
      await img.decode();
      if (i) await new Promise(r => setTimeout(r, 50 * i));
      ctx.clearRect(0, 0, width, height);
      ctx.drawImage(img, 0, 0, width, height);
      if (!probe || inked(ctx, probe)) return await new Promise<Blob>((ok, no) => canvas.toBlob(b => (b ? ok(b) : no(Error('toBlob'))), 'image/png'));
    }
    throw Error('card text did not render');
  } finally { URL.revokeObjectURL(url); }
}
/** Whether the text's line box holds pixels of more than one colour (the background alone is one). */
function inked(ctx: CanvasRenderingContext2D, t: Text): boolean {
  const x = t.end ? Math.max(0, t.x - 400) : t.x, y = Math.max(0, Math.round(t.y - t.size)), w = 400, h = Math.round(t.size * 1.2);
  const d = ctx.getImageData(x, y, w, h).data;
  for (let i = 4; i < d.length; i += 4) if (Math.abs(d[i] - d[0]) + Math.abs(d[i + 1] - d[1]) + Math.abs(d[i + 2] - d[2]) > 60) return true;
  return false;
}
