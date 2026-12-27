import dialVectors from '../../../shared/test-vectors/grinder-dial.json';
import { describe, expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import JournalForm from './JournalForm.svelte';
import { beans } from './swiss.svelte';
import { settings } from './settings.svelte';
import { recipes, grinders } from './data';
import { journalSnapshot, repeatGrind } from './journal';

vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en', grinders: ['c40'], grinderDefault: null, grinder: 'c40' }, storageStatus: {} }));
vi.mock('#lib/swiss.svelte.ts', () => ({ beans: { list: [] }, saveJournalEntry: vi.fn() }));

const entry = journalSnapshot(recipes[0], 16, 220, 'session', 123, 'journal-session');

describe('journal form actions', () => {
  for (const lang of ['en', 'pl'] as const) it(`keeps editing actions and offers session actions in ${lang}`, () => {
    settings.lang = lang;
    const normal = render(JournalForm, { props: { entry, onclose() {} } }).body;
    const finished = render(JournalForm, { props: { entry, finish: true, onclose() {} } }).body;
    const [save, close, saveFinish, skip] = lang === 'en'
      ? ['Save to journal', 'Close', 'Save and finish', 'Skip']
      : ['Zapisz w dzienniku', 'Zamknij', 'Zapisz i zakończ', 'Pomiń'];
    expect(normal).toContain(save);
    expect(normal).toContain(close);
    expect(normal).not.toContain(saveFinish);
    expect(finished).toContain(saveFinish);
    expect(finished).toContain(skip);
    expect(finished).not.toContain(save + '<');
    expect(finished).not.toContain(close);
    expect(finished).not.toContain('autofocus');
    expect(finished.indexOf('class="ratings"')).toBeLessThan(finished.indexOf('<input'));
  });
});

it('shows the selected grinder suggestions and existing grind after the bean', () => {
  const body = render(JournalForm, { props: { entry: { ...entry, grindUm: [600, 750], grind: 'custom grind', grinderId: 'c40' }, onclose() {} } }).body;
  expect(body).toContain('custom grind');
  expect(body).toContain(settings.lang === 'en' ? '23 clicks' : '23 klików');
  expect(body.indexOf('custom grind')).toBeGreaterThan(body.indexOf('<input'));
});

for (const v of dialVectors.suggestions) for (const lang of ['pl', 'en'] as const)
  it(`renders ${v.grinder} journal suggestions in ${lang} for ${v.grindUm}`, () => {
    settings.lang = lang;
    const body = render(JournalForm, { props: {
      entry: { ...entry, grindUm: v.grindUm as [number, number], grinderId: v.grinder }, onclose() {}
    } }).body;
    for (const text of v.text[lang]) expect(body).toContain(text);
  });

it('offers only unfinished bean choices, and hides choices without beans', () => {
  beans.list = [];
  expect(render(JournalForm, { props: { entry, onclose() {} } }).body).not.toContain('bean-choices');
  beans.list = [{ id: 'bean-active', name: 'Kenya' }, { id: 'bean-finished', name: 'Old bag', finished: true }];
  const body = render(JournalForm, { props: { entry, onclose() {} } }).body;
  expect(body).toContain('bean-choices');
  expect(body).toContain('Kenya');
  expect(body).not.toContain('Old bag');
  beans.list = [];
});

for (const lang of ['en', 'pl'] as const) it(`renders optional taste toggles under the rating in ${lang}`, () => {
  settings.lang = lang;
  const body = render(JournalForm, { props: { entry: { ...entry, taste: ['sour'] }, onclose() {} } }).body;
  // ENGINE-003 tags: the 1.12.2 seven plus hollow, heavy, sweet, clean and pleasant acidity.
  const labels = lang === 'en' ? ['too acidic', 'too bitter', 'too weak', 'too strong', 'astringent', 'flat', 'balanced', 'hollow', 'too heavy', 'sweet', 'clean', 'pleasant acidity']
    : ['zbyt kwaśny', 'zbyt gorzki', 'zbyt słaby', 'zbyt mocny', 'cierpki', 'płaski', 'zrównoważony', 'pusty', 'zbyt ciężki', 'słodki', 'czysty', 'z przyjemną kwasowością'];
  for (const label of labels) expect(body).toContain(`>${label}</button>`);
  expect(body).toMatch(/aria-pressed="true"[^>]*>too acidic|aria-pressed="true"[^>]*>zbyt kwaśny/);
  expect(body.indexOf('taste-chips')).toBeGreaterThan(body.indexOf('class="ratings"'));
});

for (const grinder of grinders.filter(g => g.id === 'c40' || g.firstUm != null)) it(`prefills repeated and adjusted grind for ${grinder.id}`, async () => {
  const { grindLabel } = await import('./brew');
  const saved = { ...entry, grinderId: grinder.id, grind: grinder.firstUm == null ? '20 clicks' : grindLabel(5, grinder) };
  for (const delta of [0, -1]) {
    const grind = repeatGrind(saved, delta, settings.lang);
    const body = render(JournalForm, { props: { entry: { ...saved, grind }, onclose() {} } }).body;
    expect(body).toContain(`value="${delta === 0 ? saved.grind : `${grinder.firstUm == null ? '19' : grindLabel(4, grinder)} ${grinder.unit[settings.lang]}`}"`);
  }
});
