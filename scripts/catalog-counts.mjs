// Catalogue counts from shared/data. With --check, fails when README.md or landing/index.html state other numbers.
// Usage: node scripts/catalog-counts.mjs [--check]
import { readFileSync } from 'node:fs';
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
};

// A number followed (within a short stretch of markup) by the word that names what it counts, in English or Polish.
const words = {
  recipes: /recipes|przepisów/,
  methods: /brew methods|metod parzenia/,
  grinders: /grinders|młynków/,
  water: /water recipes|receptur wody|receptury wody/,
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
  for (const file of ['README.md', 'landing/index.html']) {
    const found = stated(read(file));
    if (!found.length) errors.push(`${file}: no catalogue numbers found`);
    for (const { key, n, at } of found) if (n !== counts[key]) errors.push(`${file}:${at}: ${n} ${key}, data has ${counts[key]}`);
  }
  if (errors.length) { console.error(errors.join('\n')); process.exit(1); }
  console.log(`catalogue counts ok: ${JSON.stringify(counts)}`);
} else if (process.argv[1] === fileURLToPath(import.meta.url)) console.log(JSON.stringify(counts));
