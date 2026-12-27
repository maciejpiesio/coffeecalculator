// shared/test-vectors/share-link.json, share-import.json, share-card.json, share-passport.json (1.18.0, SHARE-001..005).
// Decode runs on Node's DecompressionStream (no jsdom). Encode compares the round trip and fits, never the bytes.
import { describe, expect, it } from 'vitest';
import linkV from '../../../shared/test-vectors/share-link.json';
import importV from '../../../shared/test-vectors/share-import.json';
import cardV from '../../../shared/test-vectors/share-card.json';
import passportV from '../../../shared/test-vectors/share-passport.json';
import roasterExample from '../../../docs/sharing/roaster-example.json';
import { recipes } from './data';
import { snapshotSummary } from './snapshot';
import {
  CARD_FORMATS, DEFAULT_OFF, MAX_FRAGMENT, MAX_JSON, MAX_NAME, MAX_STEPS, MAX_TEXT, SHARE_BASE, SHARE_FIELDS, SHARE_LINK_BUDGET,
  brewDoc, cardFileName, cardFits, fresh, openShareFile, passportText, pickParts, readRoasterFile, readShare, shareOutputs, stampKey, takeShareFile, recipeDoc, resolveShare, savedRecipe, shareLink, shareRows,
  toBase64Url, type CardFormat, type ShareDoc
} from './share';

const L: any = linkV, I: any = importV, C: any = cardV, P: any = passportV;
/** null = absent, recursively (the vectors' deep-equal rule). */
const strip = (v: any): any => Array.isArray(v) ? v.map(strip) : v && typeof v === 'object'
  ? Object.fromEntries(Object.entries(v).filter(([, x]) => x != null).map(([k, x]) => [k, strip(x)])) : v;

describe('share-link constants', () => {
  it('match the spec', () => {
    expect({ base: SHARE_BASE, budget: SHARE_LINK_BUDGET, maxFragment: MAX_FRAGMENT, maxJson: MAX_JSON, maxName: MAX_NAME, maxText: MAX_TEXT, maxSteps: MAX_STEPS })
      .toEqual({ base: L.constants.base, budget: L.constants.budget, maxFragment: L.constants.maxFragment, maxJson: L.constants.maxJson, maxName: L.constants.maxName, maxText: L.constants.maxText, maxSteps: L.constants.maxSteps });
  });
});

describe('share-link decode (frozen)', () => {
  it.each(L.decode as any[])('$name', async (c: any) => {
    const r = await readShare(c.url);
    expect(r.outcome).toBe(c.outcome);
    if (c.reason) expect(r.reason).toBe(c.reason);
    if (c.version != null) expect(r.version).toBe(c.version);
    if (c.outcome === 'ok') expect(strip(r.doc)).toEqual(strip(c.doc));
  });
  it('stops inflating at MAX_JSON: a 70 kB payload is refused without reading it all', async () => {
    const big = new TextEncoder().encode(JSON.stringify({ v: 1, kind: 'recipe', pad: 'x'.repeat(70000) }));
    const z = new Uint8Array(await new Response(new Blob([big]).stream().pipeThrough(new CompressionStream('deflate-raw'))).arrayBuffer());
    expect((await readShare(`${SHARE_BASE}#1z.${toBase64Url(z)}`)).outcome).toBe('too-large');
    expect((await readShare(`${SHARE_BASE}#1j.${toBase64Url(big)}`)).outcome).toBe('too-large');
  });
});

describe('share-link encode', () => {
  it.each(L.encode as any[])('$name', async (c: any) => {
    const { url, fits } = await shareLink(c.doc);
    expect(url.startsWith(SHARE_BASE + '#1z.')).toBe(true);
    expect(fits).toBe(c.fits);
    // No link is handed out past the budget; over-budget is also past MAX_FRAGMENT (zLengthHere 61740), so it cannot read back.
    if (!fits) return;
    const back = await readShare(url);
    expect(back.outcome).toBe('ok');
    expect(strip(back.doc)).toEqual(strip(c.doc));
  });
});

describe('share-import resolution', () => {
  it.each(I.cases as any[])('$name', async (c: any) => {
    const own = c.own ?? I.own;
    const r = resolveShare(c.doc, own);
    expect(r.match).toBe(c.match);
    expect(r.id ?? null).toBe(c.id ?? null);
    expect(r.basedOn).toBe(c.basedOn ?? null);
    if (c.saved) {
      const s = savedRecipe(c.doc);
      expect(s.id).toMatch(/^mine-[0-9a-f-]{36}$/);
      expect(s.verified).toBe(false);
      expect('verification' in s || 'submittedBy' in s).toBe(false);
      expect(strip({ ...s, id: 'mine-*' })).toEqual(strip(c.saved));
      expect(savedRecipe(c.doc).id).not.toBe(s.id); // a second Save makes a second recipe
    }
  });
});

describe('share-card rows', () => {
  it('fields, default and formats match the spec', () => {
    expect([...SHARE_FIELDS]).toEqual(C.fields);
    expect([...DEFAULT_OFF]).toEqual(C.defaultOff);
    for (const [k, f] of Object.entries(C.formats)) expect(CARD_FORMATS[k as CardFormat]).toEqual(f);
  });
  it.each(C.cases as any[])('$name', (c: any) => {
    const m = shareRows(c.doc, c.fields, c.lang, c.units);
    expect(m).toEqual(c.expect);
    for (const f of Object.keys(c.fits) as CardFormat[]) expect(cardFits(m, f), f).toBe(c.fits[f]);
  });
});

describe('share-passport text', () => {
  it.each(P.cases as any[])('$name', async (c: any) => {
    const card = C.cases.find((x: any) => x.name === c.case);
    const own = c.link ? (await shareLink(card.doc)).url : null;
    const text = passportText(shareRows(card.doc, card.fields, card.lang, card.units), card.lang, own);
    expect(text).toBe(c.link ? c.expect.replace(c.link, own!) : c.expect);
  });
});

describe('writers', () => {
  const ultimate = recipes.find(r => r.id === 'v60-hoffmann-ultimate')!;
  it('a catalog recipe opens as that catalog recipe', async () => {
    const doc = recipeDoc(ultimate);
    expect(doc.ref).toEqual({ id: ultimate.id, edited: false });
    const read = await readShare((await shareLink(doc)).url);
    expect(resolveShare(read.doc!, [])).toEqual({ match: 'catalog', id: ultimate.id, basedOn: null });
  });
  it('every catalog recipe fits a link and reads back', async () => {
    for (const r of recipes) {
      const { url, fits } = await shareLink(recipeDoc(r));
      expect(fits, r.id).toBe(true);
      expect((await readShare(url)).outcome, r.id).toBe('ok');
    }
  });
  it('a brew carries only the picked parts and never personal fields', async () => {
    const card = C.cases.find((x: any) => x.name === 'brew-with-note');
    const s = { ...structuredClone(card.doc.snapshot), recipe: { ...card.doc.snapshot.recipe, verification: 'primary' }, bean: { id: 'bean-1', name: 'x' }, grinder: { id: 'c40', name: 'C40', settingText: '22' } };
    const full = brewDoc(s, { coffee: 'Kenia', roaster: 'Palarnia', grinderModel: 'c40', grinderName: 'Comandante C40', setting: '22 kliki', rating: 4, taste: ['balanced'], note: 'prywatne' });
    expect(full.snapshot!.bean).toBeNull();
    expect(full.snapshot!.grinder).toBeNull();
    expect('verification' in full.snapshot!.recipe).toBe(false);
    const fields = SHARE_FIELDS.filter(f => !['note', 'roaster', 'grinder'].includes(f));
    const link = pickParts(full, fields);
    expect(link.coffee).toEqual({ name: 'Kenia' });
    expect(link.grinder).toEqual({ setting: '22 kliki' });
    expect(link.result).toEqual({ rating: 4, taste: ['balanced'] });
    const read = await readShare((await shareLink(link)).url);
    expect(read.outcome).toBe('ok');
    expect(JSON.stringify(read.doc)).not.toContain('prywatne');
    expect(snapshotSummary(read.doc!.snapshot!).dose).toBe(15);
  });
  it('file names fold diacritics', () => {
    expect(cardFileName('Zażółć gęślą jaźń ĄĘŁŃÓŚŹŻ', 'story')).toBe('dial-zazolc-gesla-jazn-aelnoszz-story.png');
    expect(cardFileName('x'.repeat(80), 'square')).toBe(`dial-${'x'.repeat(40)}-square.png`);
  });
  it('the roaster example reads as a file', async () => {
    const r = await readRoasterFile(JSON.stringify(roasterExample));
    expect(r?.outcome).toBe('ok');
    expect(r?.doc?.kind).toBe('roaster');
    expect(await readRoasterFile(JSON.stringify({ version: 1, recipes: [] }))).toBeNull();
    expect((await readRoasterFile(JSON.stringify({ ...roasterExample, version: 2 })))?.outcome).toBe('newer');
  });
  it('a roaster file past MAX_FRAGMENT but within MAX_JSON reads (no fragment limit); past MAX_JSON it is too large', async () => {
    const steps = Array.from({ length: 40 }, (_, i) => ({ at: i * 4, to: Math.round(250 * (i + 1) / 40), text: { pl: `${i} ` + 'ą'.repeat(400), en: `${i} ` + 'e'.repeat(400) } }));
    const big = { ...roasterExample, recipe: { ...roasterExample.recipe, steps } };
    const raw = JSON.stringify(big);
    expect(toBase64Url(new TextEncoder().encode(JSON.stringify({ v: 1, kind: 'roaster', roaster: big }))).length).toBeGreaterThan(MAX_FRAGMENT);
    const r = readRoasterFile(raw);
    expect(r?.outcome).toBe('ok');
    expect(r?.doc?.roaster?.recipe.steps).toHaveLength(40);
    expect(readRoasterFile(raw.slice(0, -1) + ' '.repeat(MAX_JSON) + '}')?.outcome).toBe('too-large');
    expect(readRoasterFile(JSON.stringify({ ...big, recipe: { ...big.recipe, steps: Array.from({ length: 70 }, (_, i) => ({ at: i, to: i === 69 ? 250 : i, text: { pl: 'x', en: 'x' } })) } }))?.reason).toBe('limits');
  });
  it('an opened roaster file reaches the preview once, in memory', () => {
    const r = readRoasterFile(JSON.stringify(roasterExample))!;
    openShareFile(r);
    expect(takeShareFile()).toBe(r);
    expect(takeShareFile()).toBeNull();
  });
  it('a link made before a field was deselected is never emitted (P1 privacy)', async () => {
    const card = C.cases.find((x: any) => x.name === 'brew-with-note');
    const e = brewDoc(structuredClone(card.doc.snapshot), { coffee: 'Kenia', rating: 4, note: 'prywatne' });
    expect(passportText(shareRows(e, SHARE_FIELDS, 'pl', 'metric'), 'pl', null)).toContain('prywatne');
    const withNote = pickParts(e, SHARE_FIELDS);
    const made = { key: stampKey(withNote), value: await shareLink(withNote) };
    expect(shareOutputs(true, true, fresh(made, stampKey(withNote))).link).toBe(made.value.url);
    // Note deselected: the document changes at once, the old link is not current, nothing link-bearing is ready.
    const fields = SHARE_FIELDS.filter(f => f !== 'note');
    const now = pickParts(e, fields);
    const out = shareOutputs(true, true, fresh(made, stampKey(now)));
    expect(out).toEqual({ pending: true, fits: true, link: null });
    const text = passportText(shareRows(now, fields, 'pl', 'metric'), 'pl', out.link);
    expect(text).not.toContain('prywatne');
    expect(text).not.toContain(SHARE_BASE);
    // Link off or no record: nothing pending; a link that does not fit is never offered.
    expect(shareOutputs(true, false, null)).toEqual({ pending: false, fits: true, link: null });
    expect(shareOutputs(false, true, null).pending).toBe(false);
    expect(shareOutputs(true, true, { url: 'x', fits: false })).toEqual({ pending: false, fits: false, link: null });
  });
  it('markup stays text in the content model', async () => {
    const doc = L.decode.find((c: any) => c.name === 'markup-is-text');
    const read = await readShare(doc.url);
    const m = shareRows(read.doc as ShareDoc, SHARE_FIELDS, 'en', 'metric');
    expect(m.title).toBe((read.doc as any).recipe.name.en);
  });
});
