import { describe, expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import JournalForm from './JournalForm.svelte';
import { settings } from './settings.svelte';
import { recipes } from './data';
import { journalSnapshot } from './journal';

vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en' }, storageStatus: {} }));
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
