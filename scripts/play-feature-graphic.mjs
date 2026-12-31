// Renders the Google Play feature graphics (1024×500, 24-bit PNG without alpha) in Playwright Chromium.
// Usage: node scripts/play-feature-graphic.mjs   → docs/play/media/feature-graphic-<en|pl>.png
// Concept: docs/play/listing.md §5; style of landing/assets/og.png. Uses web/node_modules/playwright (npm ci in web/).
import { createRequire } from 'node:module';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const { chromium } = createRequire(join(root, 'web', 'package.json'))('playwright');
const out = join(root, 'docs', 'play', 'media');
mkdirSync(out, { recursive: true });

const font = f => `url(data:font/woff2;base64,${readFileSync(join(root, 'landing', 'assets', f)).toString('base64')}) format('woff2')`;
const copy = {
  en: { tag: 'Coffee, measured.', labels: ['Guided brewing', 'Journal', 'Grind', 'Water'] },
  pl: { tag: 'Kawa, odmierzona.', labels: ['Parzenie', 'Dziennik', 'Mielenie', 'Woda'] },
};

// Ring from docs/brand/mark.svg (r 24, stroke 8, knob r 4; red arc = one third, clockwise from the top).
const ring = `<svg width="248" height="248" viewBox="26 26 56 56"><path d="M74.785,66.0 A24,24 0 1,1 54.0,30.0" fill="none" stroke="#f5f5f5" stroke-width="8"/><path d="M54.0,30.0 A24,24 0 0,1 74.785,66.0" fill="none" stroke="#e10600" stroke-width="8"/><path d="M50,54 a4,4 0 1,0 8,0 a4,4 0 1,0 -8,0z" fill="#f5f5f5"/></svg>`;

// Safe area: the centre 80 % is x 102–922, y 50–450; everything but the background stays inside it.
const page = ({ tag, labels }) => `<!DOCTYPE html><html><head><meta charset="utf-8"><style>
@font-face { font-family: Inter; font-weight: 100 900; src: ${font('inter-latin-wght-normal.woff2')}; unicode-range: U+0000-00FF, U+2000-206F; }
@font-face { font-family: Inter; font-weight: 100 900; src: ${font('inter-latin-ext-wght-normal.woff2')}; unicode-range: U+0100-024F; }
* { margin: 0; box-sizing: border-box; }
html, body { width: 1024px; height: 500px; background: #0a0a0a; color: #f5f5f5; font-family: Inter; overflow: hidden; }
.rule { position: absolute; left: 104px; right: 104px; top: 56px; height: 2px; background: #f5f5f5; }
.ring { position: absolute; left: 104px; top: 112px; }
.text { position: absolute; left: 400px; top: 136px; }
h1 { font-weight: 800; font-size: 168px; line-height: 136px; letter-spacing: -0.035em; }
p { margin-top: 32px; font-weight: 500; font-size: 36px; line-height: 40px; color: #9a9a9a; letter-spacing: -0.01em; }
.labels { position: absolute; left: 104px; top: 400px; font-weight: 700; font-size: 16px; line-height: 24px; letter-spacing: 0.14em; text-transform: uppercase; color: #9a9a9a; }
.labels i { font-style: normal; color: #e10600; margin: 0 0.5em; }
</style></head><body><div class="rule"></div><div class="ring">${ring}</div>
<div class="text"><h1>Dial</h1><p>${tag}</p></div>
<div class="labels">${labels.join('<i>·</i>')}</div></body></html>`;

const browser = await chromium.launch();
try {
  const tab = await browser.newPage({ viewport: { width: 1024, height: 500 }, deviceScaleFactor: 1 });
  for (const [lang, c] of Object.entries(copy)) {
    await tab.setContent(page(c));
    await tab.evaluate(() => document.fonts.ready);
    // Keep the layout honest: fail if any element leaves the centre 80 %.
    const outside = await tab.evaluate(() => [...document.querySelectorAll('.rule,.ring,h1,p,.labels')].map(e => {
      const r = e.getBoundingClientRect(); const w = e.matches('.labels') ? e.scrollWidth : r.width;
      return r.left < 102 || r.left + w > 922 || r.top < 50 || r.bottom > 450 ? e.className || e.tagName : null; }).filter(Boolean));
    if (outside.length) throw new Error(`${lang}: outside the safe area: ${outside.join(', ')}`);
    // Play wants a 24-bit PNG without alpha: an opaque page with omitBackground false gives colour type 2 (RGB).
    const png = await tab.screenshot({ type: 'png', omitBackground: false });
    if (png.readUInt32BE(16) !== 1024 || png.readUInt32BE(20) !== 500) throw new Error(`${lang}: wrong size`);
    if (png[25] !== 2) throw new Error(`${lang}: PNG colour type ${png[25]}, expected 2 (RGB, no alpha)`);
    writeFileSync(join(out, `feature-graphic-${lang}.png`), png);
    console.log(`feature-graphic-${lang}.png`);
  }
} finally { await browser.close(); }
