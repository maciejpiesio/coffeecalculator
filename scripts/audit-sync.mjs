#!/usr/bin/env node
// Checks that the numbers the recipe audit register quotes as Dial values still match shared/data/methods.json.
// Covers top-level numeric fields only: `adaptations[].dial` and `unconfirmed` items that start with a field name and a number.
// Step-level values and free text are not checked. Run from the repository root: node scripts/audit-sync.mjs
import { readFileSync } from 'node:fs';

const FIELDS = ['dose', 'water', 'tempC', 'timeSec', 'bypass', 'ice', 'maxWater', 'maxDose', 'minDose'];
const audit = JSON.parse(readFileSync('docs/roadmap/recipe-audit.json', 'utf8')).recipes;
const data = Object.fromEntries(JSON.parse(readFileSync('shared/data/methods.json', 'utf8')).recipes.map(r => [r.id, r]));
const errors = [];
const expect = (id, where, field, quoted) => {
  if (data[id][field] !== quoted) errors.push(`${id}: ${where} says ${field} ${quoted}, methods.json has ${data[id][field]}`);
};

for (const entry of audit) {
  for (const a of entry.adaptations) {
    const fields = a.field.replace(/\(.*?\)/g, '').split('/').map(f => f.trim());
    if (!fields.every(f => FIELDS.includes(f))) continue;
    const numbers = String(a.dial).match(/\d+(?:\.\d+)?/g)?.map(Number) ?? [];
    fields.forEach((f, i) => expect(entry.id, 'adaptation', f, numbers[i]));
  }
  for (const u of entry.unconfirmed) {
    const m = u.match(/^(\w+) \(?(\d+(?:\.\d+)?)( h\b)?/);
    if (m && FIELDS.includes(m[1])) expect(entry.id, 'unconfirmed', m[1], Number(m[2]) * (m[3] ? 3600 : 1));
  }
}

if (errors.length) {
  console.error(errors.join('\n'));
  process.exit(1);
}
console.log(`audit-sync: ok (${audit.length} recipes)`);
