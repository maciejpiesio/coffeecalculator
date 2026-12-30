// Catalogue counts from shared/data. With --check, fails when README, landing or Play copy state other numbers.
// Usage: node scripts/catalog-counts.mjs [--check]
import { readFileSync } from 'node:fs';
import assert from 'node:assert/strict';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const read = f => readFileSync(join(root, f), 'utf8');
const data = f => JSON.parse(read(join('shared/data', f)));

const methods = data('methods.json'), grinders = data('grinders.json'), water = data('water.json');
export const counts = {
  recipes: methods.recipes.length,
  methods: methods.methods.length,
  grinders: grinders.grinders.length,
  water: water.recipes.length,
  converting: grinders.grinders.filter(g => g.umPerStep != null || g.points?.length).length,
  notation: grinders.grinders.filter(g => g.umPerStep == null && !g.points?.length).length,
  ...Object.fromEntries(['primary', 'verified-core', 'secondary', 'adapted', 'generic', 'experimental', 'unverified'].map(state => [state, methods.recipes.filter(r => r.verification === state).length])),
};

// A number followed (within a short stretch of markup) by the word that names what it counts, in English or Polish.
const words = {
  recipes: /recipes|przepisów(?!\s+(?:primary|verified-core|secondary|adapted|generic|experimental|unverified))/,
  methods: /brew methods|metod parzenia|metod\b/,
  grinders: /grinders|młynków|młynki/,
  water: /water recipes|receptur wody|receptury wody/,
  converting: /converting models|model[ei] z przeliczeniem|of them|z nich|with µm|of \d+ do/,
  notation: /notation-only models|modeli tylko z notacją|are notation-only/,
  primary: /primary recipes|przepisów primary|sprawdzonych u źródła/,
  "verified-core": /verified-core recipes|przepisów verified-core|ze sprawdzonym rdzeniem/,
  secondary: /secondary recipes|przepisów secondary|ze źródeł wtórnych/,
  adapted: /adapted recipes|przepisów adapted|adaptacji/,
  generic: /generic recipes|przepisów generic|punktów startowych Dial/,
  experimental: /experimental recipes?\b|przepis(?:ów)? experimental|eksperyment/,
  unverified: /unverified recipes|przepisów unverified|do sprawdzenia/,
};
const gap = String.raw`(?:<[^>]+>|\s|hand\s)*`;

export function stated(text) {
  const found = [];
  for (const [key, word] of Object.entries(words))
    for (const m of text.matchAll(new RegExp(String.raw`\b(\d+)` + gap + `(?:${word.source})`, 'g')))
      found.push({ key, n: Number(m[1]), at: text.slice(0, m.index).split('\n').length });
  return found;
}

if (process.argv.includes('--check')) {
  const errors = [];
  assert.deepEqual(stated('57 <b>recipes</b>; 19 primary recipes; 8 verified-core recipes; 1 experimental recipe; 19 przepisów primary').map(({ key, n }) => [key, n]), [
    ['recipes', 57], ['primary', 19], ['primary', 19], ['verified-core', 8], ['experimental', 1],
  ]);
  assert.deepEqual(stated('For 24 of them; Dla 24 z nich; 24 modele z przeliczeniem; 10 are notation-only; 2 do sprawdzenia').map(({ key, n }) => [key, n]), [
    ['converting', 24], ['converting', 24], ['converting', 24], ['notation', 10], ['unverified', 2],
  ]);
  for (const file of ['README.md', 'landing/index.html', 'docs/play/listing.md', 'docs/play/console-answers.md']) {
    const found = stated(read(file));
    if (!found.length) errors.push(`${file}: no catalogue numbers found`);
    for (const key of Object.keys(counts)) if (!found.some(value => value.key === key)) errors.push(`${file}: missing ${key} count`);
    for (const { key, n, at } of found) if (n !== counts[key]) errors.push(`${file}:${at}: ${n} ${key}, data has ${counts[key]}`);
  }
  if (errors.length) { console.error(errors.join('\n')); process.exit(1); }
  console.log(`catalogue counts ok: ${JSON.stringify(counts)}`);
} else if (process.argv[1] === fileURLToPath(import.meta.url)) console.log(JSON.stringify(counts));
