import dialVectors from '../../../shared/test-vectors/grinder-dial.json';
import { describe, expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import JournalForm from './JournalForm.svelte';
import { settings } from './settings.svelte';
import { grinders, recipes } from './data';
import { journalSnapshot } from './journal';

vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en', grinders: ['c40'], grinderDefault: null, grinder: 'c40' }, storageStatus: {} }));
vi.mock('#lib/swiss.svelte.ts', () => ({ saveJournalEntry: vi.fn() }));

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
  const body = render(JournalForm, { props: { entry: { ...entry, grindUm: [600, 750], grind: 'custom grind' }, grinder: { ...grinders[0], umPerStep: 30, unit: { en: 'clicks', pl: 'klików' } }, onclose() {} } }).body;
  expect(body).toContain('custom grind');
  expect(body).toContain(settings.lang === 'en' ? '23 clicks' : '23 klików');
  expect(body.indexOf('custom grind')).toBeGreaterThan(body.indexOf('<input'));
});

for (const v of dialVectors.suggestions) for (const lang of ['pl', 'en'] as const)
  it(`renders ${v.grinder} journal suggestions in ${lang} for ${v.grindUm}`, () => {
    settings.lang = lang;
    const body = render(JournalForm, { props: {
      entry: { ...entry, grindUm: v.grindUm as [number, number] },
      grinder: grinders.find(g => g.id === v.grinder)!, onclose() {}
    } }).body;
    for (const text of v.text[lang]) expect(body).toContain(text);
  });
