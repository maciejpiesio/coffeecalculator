import { expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import JournalComparison from './JournalComparison.svelte';
import { settings } from './settings.svelte';
import { journalSnapshot } from './journal';
import { recipes } from './data';
vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en', units: 'metric' } }));
const a = { ...journalSnapshot(recipes[0], 16, 220, 'manual', 1), grind: '22 clicks' };
for (const lang of ['en', 'pl'] as const) it(`renders changed fields, oldest left and unchanged count in ${lang}`, () => {
  settings.lang = lang;
  const b = { ...a, brewedAt: 2, grind: '21 clicks', taste: ['balanced'] as const };
  const body = render(JournalComparison, { props: { a, b: { ...b, taste: ['balanced'] }, manual: true } }).body;
  expect(body.indexOf('22 clicks')).toBeLessThan(body.indexOf('21 clicks'));
  expect(body).toContain(lang === 'en' ? '8 unchanged' : '8 bez zmian');
  expect(body).toContain(lang === 'en' ? 'Balanced' : 'Zrównoważone');
  expect(body).not.toContain(lang === 'en' ? '<strong>Coffee' : '<strong>Kawa');
  expect(render(JournalComparison, { props: { a, b: a } }).body).toContain(lang === 'en' ? 'No changes' : 'Bez zmian');
});

for (const lang of ['en', 'pl'] as const) it(`uses short comparison labels in ${lang}`, () => {
  settings.lang = lang;
  const b = { ...a, bean: 'New bean', grinderId: 'c40', grind: '19 clicks', actualSec: 30, rating: 4, taste: ['sour'] as ['sour'], ratio: 80 / 22 };
  for (const manual of [true, false]) {
    const body = render(JournalComparison, { props: { a: { ...a, grinderId: null }, b, manual } }).body;
    for (const label of lang === 'en' ? ['Coffee', 'Grinder', 'Grind', 'Time', 'Rating', 'Taste'] : ['Kawa', 'Młynek', 'Mielenie', 'Czas', 'Ocena', 'Smak']) expect(body).toContain(`<strong>${label}</strong>`);
    expect(body).toContain('1:3.6');
  }
});
