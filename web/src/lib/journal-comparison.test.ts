import { expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import JournalComparison from './JournalComparison.svelte';
import GroupCompare from './GroupCompare.svelte';
import { settings } from './settings.svelte';
import { journalSnapshot } from './journal';
import { recipes } from './data';
vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en', units: 'metric' } }));
vi.mock('#lib/swiss.svelte.ts', () => ({ journal: { list: [] } }));
const a = { ...journalSnapshot(recipes[0], 16, 220, 'manual', 1), grind: '22 clicks' };
for (const lang of ['en', 'pl'] as const) it(`renders changed fields, oldest left and unknown context in ${lang}`, () => {
  settings.lang = lang;
  const b = { ...a, brewedAt: 2, grind: '21 clicks', taste: ['balanced'] as const };
  const body = render(JournalComparison, { props: { a, b: { ...b, taste: ['balanced'] }, manual: true } }).body;
  expect(body.indexOf('22 clicks')).toBeLessThan(body.indexOf('21 clicks'));
  expect(body).toContain(lang === 'en' ? 'Unknown inputs' : 'Nieznane dane');
  expect(body).toContain(lang === 'en' ? 'Unidentified coffee' : 'Niezidentyfikowana kawa');
  expect(body).toContain(lang === 'en' ? 'Grinder model only (legacy)' : 'Tylko model młynka (starszy zapis)');
  expect(body).not.toContain(lang === 'en' ? '8 unchanged' : '8 bez zmian');
  expect(body).toContain(lang === 'en' ? 'balanced' : 'zrównoważony');
  expect(body).not.toContain(lang === 'en' ? '<strong>Coffee' : '<strong>Kawa');
  expect(render(JournalComparison, { props: { a, b: a } }).body).toContain(lang === 'en' ? 'No changes' : 'Bez zmian');
});

for (const lang of ['en', 'pl'] as const) it(`labels approximate water groups in ${lang}`, () => {
  settings.lang = lang;
  const body = render(GroupCompare, { props: { mode: 'recipeAcrossWater', arg: 'v60', title: 'Water' } }).body;
  expect(body).toContain(lang === 'en' ? 'Similar recorded GH/KH' : 'Zbliżone zapisane GH/KH');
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

import vectors from '../../../shared/test-vectors/comparison.json';
const overlay = (a: any, b: any): any => b && typeof b === 'object' && !Array.isArray(b)
  ? Object.fromEntries(Object.keys({ ...a, ...b }).map(k => [k, k in b ? overlay(a?.[k], b[k]) : structuredClone(a[k])])) : structuredClone(b);
for (const lang of ['en', 'pl'] as const) for (const c of vectors.cases.filter(c => c.expected.pair?.confounded)) {
  it(`discloses ${c.id} in ${lang}`, () => {
    settings.lang = lang;
    const v = overlay(vectors.base, c.input);
    const body = render(JournalComparison, { props: { a: v.source, b: v.entry, manual: true } }).body;
    expect(body).toContain(lang === 'en' ? 'Several things changed at once' : 'Zmieniło się kilka rzeczy naraz');
    const field = c.expected.diff?.at(-1)?.field;
    const labels: Record<string, string[]> = { grindStart: ['Start grind', 'Mielenie na starcie'], grinderInstance: ['Grinder unit', 'Egzemplarz młynka'], calibrationRev: ['Calibration', 'Kalibracja'], waterPlan: ['Water preparation', 'Przygotowanie wody'], recipeDefinition: ['Recipe plan', 'Plan przepisu'], bypass: ['Bypass water', 'Woda do rozcieńczenia'], ice: ['Ice', 'Lód'] };
    if (field) expect(body).toContain(labels[field][lang === 'en' ? 0 : 1]);
    expect(body).not.toMatch(/\d+ (unchanged|bez zmian)/);
  });
}

for (const lang of ['en', 'pl'] as const) for (const c of vectors.cases.filter(c => /^r2-(bypass|ice|grind-plus-bypass|unknown|temp-unknown)/.test(c.id))) {
  it(`shows dilution controls and missing hardware in ${c.id} (${lang})`, () => {
    settings.lang = lang;
    const v = overlay(vectors.base, c.input);
    const body = render(JournalComparison, { props: { a: v.source, b: v.entry, manual: true } }).body;
    for (const field of c.expected.pair!.changed.filter(f => ['bypass', 'ice'].includes(f))) {
      expect(body).toContain(`<strong>${field === 'ice' ? (lang === 'en' ? 'Ice' : 'Lód') : (lang === 'en' ? 'Bypass water' : 'Woda do rozcieńczenia')}</strong>`);
      expect(body).toContain(' g');
    }
    for (const field of c.expected.pair!.unknownInputs) {
      const label = field === 'calibrationRev' ? (lang === 'en' ? 'Calibration' : 'Kalibracja') : (lang === 'en' ? 'Grinder unit' : 'Egzemplarz młynka');
      expect(body).toMatch(new RegExp(`(?:Unknown inputs|Nieznane dane): ${label}`));
    }
    expect(body.includes(lang === 'en' ? 'Several things changed at once' : 'Zmieniło się kilka rzeczy naraz')).toBe(c.expected.pair!.confounded);
    if (c.expected.pair!.changed.length) expect(body).not.toContain(lang === 'en' ? 'No changes' : 'Bez zmian');
  });
}

for (const lang of ['en', 'pl'] as const) for (const [id, label, from, to] of [['r4-water-input-only', ['Water amount', 'Ilość wody'], '240', '260'], ['r4-beverage-input-only', ['Cup', 'Napój'], '210', '230']] as const) {
  it(`labels the captured-input control of ${id} by its mode (${lang})`, () => {
    settings.lang = lang;
    const c = vectors.cases.find(c => c.id === id)!, v = overlay(vectors.base, c.input);
    const body = render(JournalComparison, { props: { a: v.source, b: v.entry, manual: true } }).body;
    expect(body).toMatch(new RegExp(`<strong>${label[lang === 'en' ? 0 : 1]}</strong> ${from}[^<]*→ ${to}`));
    // The derived Water row would repeat a water input's numbers; a cup input's Water row and the other derived rows stay.
    expect(body.includes(`<strong>${lang === 'en' ? 'Water' : 'Woda'}</strong>`)).toBe(id === 'r4-beverage-input-only');
    expect(body).toContain(`<strong>${lang === 'en' ? 'Coffee' : 'Kawa'}</strong>`);
    expect(body).not.toContain(lang === 'en' ? 'No changes' : 'Bez zmian');
    expect(body.includes(lang === 'en' ? 'Several things changed at once' : 'Zmieniło się kilka rzeczy naraz')).toBe(false);
  });
}
