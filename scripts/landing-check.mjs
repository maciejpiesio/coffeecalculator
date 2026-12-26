// Self-check for landing/: every Polish text has an English twin, assets exist, anchors resolve, ids are unique.
// Usage: node scripts/landing-check.mjs
// Also runs scripts/catalog-counts.mjs --check: the numbers on the page and in README.md must match shared/data.
import { readFileSync, existsSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';

const dir = join(dirname(fileURLToPath(import.meta.url)), '..', 'landing');
const html = readFileSync(join(dir, 'index.html'), 'utf8');
const body = html.slice(html.indexOf('<body'));

// Same number of pl and en elements, and they alternate pl → en (each pair is written side by side).
const langs = [...body.matchAll(/\slang="(pl|en)"/g)].map(m => m[1]);
assert.equal(langs.filter(l => l === 'pl').length, langs.filter(l => l === 'en').length, 'pl/en element count differs');
for (let i = 0; i < langs.length; i += 2) assert.deepEqual([langs[i], langs[i + 1]], ['pl', 'en'], `pl/en pair ${i / 2} out of order`);

// Unique ids, and every in-page link points to one.
const ids = [...html.matchAll(/\sid="([^"]+)"/g)].map(m => m[1]);
assert.equal(new Set(ids).size, ids.length, 'duplicate id');
for (const [, a] of html.matchAll(/href="#([^"]+)"/g)) assert.ok(ids.includes(a), `missing anchor #${a}`);

// Local assets, and every screenshot variant main.js may ask for.
for (const [, f] of html.matchAll(/(?:src|href|srcset)="((?:assets\/)[^"]+|style\.css|main\.js)"/g)) assert.ok(existsSync(join(dir, f)), `missing ${f}`);
for (const [, shot] of html.matchAll(/data-shot="(\w+)"/g))
  for (const l of ['pl', 'en']) for (const t of ['light', 'dark']) assert.ok(existsSync(join(dir, 'assets/shots', `${shot}-${l}-${t}.webp`)), `missing shot ${shot}-${l}-${t}`);

// Every screenshot has an English alt and a Polish one.
for (const [img] of html.matchAll(/<img class="shot"[^>]+>/g)) assert.match(img, /alt="[^"]+".*data-alt-pl="[^"]+"/s, `alt missing: ${img.slice(0, 60)}`);

// The title and description main.js switches to must start from the same English text as the markup.
const js = readFileSync(join(dir, 'main.js'), 'utf8');
const enTitle = js.match(/en: \{\s*title: '([^']+)',\s*description: '([^']+)'/);
assert.ok(enTitle, 'main.js: en title/description not found');
assert.ok(html.includes(`<title>${enTitle[1]}</title>`), 'main.js en title differs from <title>');
assert.ok(html.includes(`name="description" content="${enTitle[2]}"`), 'main.js en description differs from meta description');

// Open Graph and JSON-LD: present, absolute https URLs, and the structured data parses as one SoftwareApplication.
for (const p of ['og:title', 'og:description', 'og:url', 'og:image', 'og:image:alt', 'og:type', 'og:site_name'])
  assert.match(html, new RegExp(`property="${p}" content="[^"]+"`), `missing ${p}`);
for (const [, u] of html.matchAll(/property="og:(?:url|image)" content="([^"]+)"/g)) assert.match(u, /^https:\/\//, `og url not absolute: ${u}`);
const ld = [...html.matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)];
assert.equal(ld.length, 1, 'expected one JSON-LD block');
const app = JSON.parse(ld[0][1]);
assert.equal(app['@type'], 'SoftwareApplication');
for (const k of ['name', 'description', 'url', 'applicationCategory', 'operatingSystem', 'offers']) assert.ok(app[k], `JSON-LD missing ${k}`);
assert.ok(existsSync(join(dir, new URL(app.image).pathname)), `JSON-LD image missing: ${app.image}`);

// Dial is not on Google Play yet: no store link anywhere on the page.
assert.ok(!/play\.google\.com/.test(html), 'Google Play link on the page');

try { execFileSync(process.execPath, [join(dirname(fileURLToPath(import.meta.url)), 'catalog-counts.mjs'), '--check'], { stdio: 'inherit' }); } catch { process.exit(1); }

console.log(`landing ok: ${langs.length / 2} pl/en pairs, ${ids.length} ids`);
