// ShareSheet before its link and card are made (1.18.0 review P1): nothing that would carry a link or an image is offered.
import { beforeEach, expect, it, vi } from 'vitest';
import { render } from 'svelte/server';
import ShareSheet from './ShareSheet.svelte';
import { recipes } from './data';
import { recipeDoc } from './share';

vi.mock('#lib/settings.svelte.ts', () => ({ settings: { lang: 'en', units: 'metric', theme: 'light', shareFields: ['method', 'recipe', 'dose', 'water', 'ratio', 'temp', 'time', 'branding'] } }));
vi.mock('#lib/sensory.ts', () => ({ feedback: vi.fn() }));

beforeEach(() => { vi.stubGlobal('navigator', { share: vi.fn() }); });

it('Share and Copy text wait for the link of the current document; no Copy link or Save image yet', () => {
  const body = render(ShareSheet, { props: { doc: recipeDoc(recipes[0]), onclose() {} } }).body;
  expect(body).toMatch(/<button class="primary[^"]*" disabled="">Share</);
  expect(body).toMatch(/<button disabled="" class="[^"]*">Copy text</);
  expect(body).not.toContain('Copy link');
  expect(body).not.toContain('Save image');
});
it('without a link, Copy text needs none; Share still waits for the card', () => {
  const body = render(ShareSheet, { props: { doc: recipeDoc(recipes[0]), linkable: false, onclose() {} } }).body;
  expect(body).toMatch(/<button class="[^"]*">Copy text</);
  expect(body).toMatch(/<button class="primary[^"]*" disabled="">Share</);
});
