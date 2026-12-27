// Captures the landing-page screenshots from the live web app in headless Chrome (CDP, no dependencies).
// Usage: node scripts/landing-shots.mjs [baseUrl]   → landing/assets/shots/<screen>-<lang>-<theme>.webp (needs cwebp)
import { spawn, execFileSync } from 'node:child_process';
import { mkdtempSync, writeFileSync, rmSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const base = (process.argv[2] ?? 'https://coffee.piesio.cloud').replace(/\/$/, '');
const out = join(dirname(fileURLToPath(import.meta.url)), '..', 'landing', 'assets', 'shots');
mkdirSync(out, { recursive: true });
const chrome = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const sleep = ms => new Promise(r => setTimeout(r, ms));

// Demo journal, written only into this throwaway Chrome profile's IndexedDB (records as web/src/lib/db.ts stores them).
function seedJournal(lang) {
  const pl = lang === 'pl';
  const bean = { id: 'bean-demo', name: 'Etiopia Guji', roaster: null, roast: 'light', roastedOn: '2026-12-12', origin: pl ? 'Etiopia' : 'Ethiopia', process: pl ? 'myta' : 'washed', finished: false };
  const clicks = n => `${n} ${pl ? 'klików' : 'clicks'}`; // C40 unit, as grindSuggestions buttons write it
  const day = (d, h) => Date.UTC(2026, 11, d, h - 1, 10);
  const v60 = { recipeId: 'v60-hoffmann-ultimate', recipeName: { pl: 'Ultimate V60', en: 'Ultimate V60' }, method: 'v60', dose: 15, water: 250, cup: 220, ratio: 50 / 3, grindUm: [500, 700], tempC: 100, timeSec: 210, grinderId: 'c40', grinderName: 'Comandante C40' };
  const entries = [
    { ...v60, id: 'journal-demo-3', brewedAt: day(26, 8), actualSec: 214, grind: clicks(20), rating: 5, taste: ['balanced'], note: pl ? 'Słodka, czysta, morela' : 'Sweet and clean, apricot' },
    { ...v60, id: 'journal-demo-2', brewedAt: day(24, 9), actualSec: 236, grind: clicks(19), rating: 3, taste: ['bitter'], note: pl ? 'Za długo, lekko gorzka' : 'Ran long, a little bitter' },
    { id: 'journal-demo-1', brewedAt: day(22, 7), recipeId: 'oxo-soup-hedrick', recipeName: { pl: 'SOUP shot', en: 'SOUP shot' }, method: 'oxo', dose: 22, water: 80, ratio: 80 / 22, grindUm: [400, 500], tempC: 99, timeSec: 40, actualSec: 42, grinderId: 'c40', grinderName: 'Comandante C40', grind: clicks(15), rating: 4, taste: ['strong'], note: pl ? 'Gęsta, czekolada' : 'Thick, chocolate' },
  ].map(e => ({ ...e, origin: 'session', bean: bean.name, beanId: bean.id }));
  return `new Promise((res, rej) => { const r = indexedDB.open('dial'); r.onerror = rej; r.onsuccess = () => {
    const t = r.result.transaction(['journal', 'beans'], 'readwrite');
    t.objectStore('beans').put({ id: ${JSON.stringify(bean.id)}, rev: 1, deleted: false, bean: ${JSON.stringify(bean)} });
    for (const entry of ${JSON.stringify(entries)}) t.objectStore('journal').put({ id: entry.id, rev: 1, deleted: false, entry });
    t.oncomplete = () => { r.result.close(); res(true); }; t.onerror = rej; } })`;
}

async function session(lang, theme) {
  const profile = mkdtempSync(join(tmpdir(), 'dial-shots-'));
  const port = 9300 + Math.floor(Math.random() * 500);
  const proc = spawn(chrome, ['--headless=new', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, `--lang=${lang === 'pl' ? 'pl-PL' : 'en-GB'}`, '--no-first-run', '--hide-scrollbars', 'about:blank'], { stdio: 'ignore' });
  let tab;
  for (let i = 0; i < 50 && !tab; i++) {
    await sleep(200);
    try { tab = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find(t => t.type === 'page'); } catch { /* not up yet */ }
  }
  if (!tab) throw new Error('Chrome did not start');
  const ws = new WebSocket(tab.webSocketDebuggerUrl);
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
  let id = 0; const wait = new Map();
  ws.onmessage = e => { const m = JSON.parse(e.data); if (m.id && wait.has(m.id)) { wait.get(m.id)(m); wait.delete(m.id); } };
  const send = (method, params = {}) => new Promise((res, rej) => {
    const n = ++id; wait.set(n, m => m.error ? rej(new Error(`${method}: ${m.error.message}`)) : res(m.result));
    ws.send(JSON.stringify({ id: n, method, params }));
  });
  const js = expression => send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true }).then(r => r.result.value);
  // fmt() formats numbers with the browser locale, so PL shots need a Polish one (1:16,7)
  await send('Emulation.setLocaleOverride', { locale: lang === 'pl' ? 'pl-PL' : 'en-GB' });
  await send('Emulation.setDeviceMetricsOverride', { width: 412, height: 915, deviceScaleFactor: 3, mobile: true });
  await send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: theme }, { name: 'prefers-reduced-motion', value: 'reduce' }] });
  const go = async path => { await send('Page.navigate', { url: base + path }); await sleep(2500); };
  const shot = async name => {
    const { data } = await send('Page.captureScreenshot', { format: 'png' });
    const png = join(profile, `${name}.png`);
    writeFileSync(png, Buffer.from(data, 'base64'));
    execFileSync('cwebp', ['-quiet', '-q', '82', '-resize', '824', '0', png, '-o', join(out, `${name}-${lang}-${theme}.webp`)]);
  };
  await send('Page.enable');
  await go('/');
  await js(`localStorage.setItem('cc.settings', JSON.stringify({ lang: '${lang}', theme: 'system' })); true`);
  await go('/'); await shot('home');
  await go('/recipe?id=oxo-soup-hedrick'); await shot('recipe');
  await js(`window.scrollTo(0, document.documentElement.scrollHeight); true`); await sleep(600); await shot('grind');
  await go('/water'); await shot('water');
  await js(seedJournal(lang)); await go('/journal'); await shot('journal');
  await go('/recipe?id=v60-hoffmann-ultimate');
  await js(`document.querySelector('button.primary')?.click(); true`);
  await sleep(6500); await shot('session');
  ws.close(); proc.kill(); await sleep(300);
  rmSync(profile, { recursive: true, force: true });
}

for (const lang of ['pl', 'en']) for (const theme of ['light', 'dark']) { await session(lang, theme); console.log(lang, theme); }
