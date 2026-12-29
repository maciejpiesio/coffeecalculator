import { expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import JournalList from './JournalList.svelte';
import { journal } from './swiss.svelte';
import { settings } from './settings.svelte';
import { recipes } from './data';
import { journalSnapshot } from './journal';
import { fmt } from './units';

vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en', units: 'metric', grinders: ['c40'], grinderDefault: null, grinder: 'c40' }, mine: { list: [] }, storageStatus: {} }));
vi.mock('#lib/community.svelte.ts', () => ({ community: { list: [] } }));
vi.mock('#lib/swiss.svelte.ts', () => ({ beans: { list: [] }, journal: { list: [] }, removeJournalEntry: vi.fn(), saveJournalEntry: vi.fn(), recommendationEvent: vi.fn() }));

it('renders two columns, localised grind, detail precision and an accessible row label', () => {
  const entry = { ...journalSnapshot(recipes[0], 80 / 22, 70, 'manual', 123), dose: 22, water: 80, rating: 4, grind: '23 clicks', bean: 'Ethiopia', note: 'First line\nHidden line' };
  journal.list = [entry];
  for (const lang of ['en', 'pl'] as const) {
    settings.lang = lang;
    const body = render(JournalList).body;
    const label = lang === 'en' ? 'Grind' : 'Mielenie';
    expect(body).toMatch(/class="entry-copy[^>]*>.*Ethiopia.*First line.*class="entry-values/s);
    expect(body).toMatch(/class="t-row accent[^>]*>4\/5/);
    expect(body).toContain('22 g → 80 g');
    expect(body).toContain(`1:${fmt(entry.ratio, 1)}`);
    expect(body).toContain(`${label} 23 clicks`);
    expect(body).toMatch(new RegExp(`aria-label="[^"]*${entry.recipeName[lang]}[^"]*4/5, ${label} 23 clicks"`));
    expect(body).not.toContain('Hidden line');
  }
  journal.list = [{ ...entry, rating: null, grind: null, bean: null, note: null }];
  const body = render(JournalList).body;
  expect(body).not.toContain('4/5');
  expect(body).not.toContain('23 clicks');
  expect(body).not.toContain('Ethiopia');
});

for (const lang of ['en', 'pl'] as const) it(`offers comparison for two entries in ${lang}`, () => {
  settings.lang = lang;
  journal.list = [journalSnapshot(recipes[0], 16, 220, 'manual', 1), journalSnapshot(recipes[0], 16, 220, 'manual', 2)];
  expect(render(JournalList).body).toContain(lang === 'en' ? 'Compare' : 'Porównaj');
});

it('bounds the initial journal DOM at 10,000 entries and offers the remaining entries', () => {
  settings.lang = 'en';
  journal.list = Array.from({ length: 10_000 }, (_, i) => journalSnapshot(recipes[0], 16, 220, 'manual', i, `journal-${i}`));
  const body = render(JournalList).body;
  expect(body.match(/class="entry(?:\s|")/g)).toHaveLength(50);
  expect(body).toContain('Show more');
});
