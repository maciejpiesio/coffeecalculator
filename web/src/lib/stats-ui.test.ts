import { expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import { createRawSnippet } from 'svelte';
import StatsFigure from './StatsFigure.svelte';
import StatsPlot from './StatsPlot.svelte';
import { slots } from './stats-copy';
vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'pl', units: 'metric' } }));

it('an empty bucket is a gap, never zero', () => {
  expect(slots([{ start: '2026-11-30', v: 1 }, { start: '2026-12-14', v: 3 }], 'week', b => b.v)).toEqual([1, null, 3]);
  expect(slots([{ start: '2026-11-01', v: 2 }, { start: '2027-01-01', v: 4 }], 'month', b => b.v)).toEqual([2, null, 4]);
});
it('the drawing is hidden from screen readers and the values table is in the figure', () => {
  const children = createRawSnippet(() => ({ render: () => '<span>plot</span>' }));
  const body = render(StatsFigure, { props: { title: 'Oceny', head: ['Początek', 'n'], rows: [['5 gru', '2']], children } }).body;
  expect(body).toMatch(/<figure[\s\S]*<figcaption[\s\S]*<table[\s\S]*5 gru/);
  expect(body).toContain('Pokaż wartości');
  const svg = render(StatsPlot, { props: { slots: [3, null, 4], lo: 1, hi: 5, first: 'a', last: 'b' } }).body;
  expect(svg).toContain('aria-hidden="true"');
  expect(svg.match(/class="[^"]*\baccent\b/g)).toHaveLength(1); // one red element: the latest bucket
  expect(svg).toMatch(/d="M[^"]*M/); // the gap breaks the line
});
