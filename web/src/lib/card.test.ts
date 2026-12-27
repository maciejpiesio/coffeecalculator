// Card layout (spec 7.2) with a fixed-width measure: title steps, ellipsis, wrap, fit and escaping. Pixels are checked by QA shots.
import { describe, expect, it } from 'vitest';
import cardV from '../../../shared/test-vectors/share-card.json';
import { cardSvg, esc, layoutCard, type Measure } from './card';
import { shareRows, type CardFormat } from './share';

const measure: Measure = (t, _w, size) => [...t].length * size * 0.56;
const C: any = cardV;
const colors = { bg: '#fff', fg: '#000', muted: '#666', hair: '#ddd', accent: '#e10600' };

describe('card layout', () => {
  it('every vector case lays out within its format exactly when it fits', () => {
    for (const c of C.cases) {
      const m = shareRows(c.doc, c.fields, c.lang, c.units);
      for (const f of Object.keys(c.fits) as CardFormat[]) expect(layoutCard(m, f, measure).overflow, `${c.name} ${f}`).toBe(!c.fits[f]);
    }
  });
  it('a long title steps down and ends with an ellipsis after 3 lines', () => {
    const m = { title: 'Zażółć gęślą jaźń '.repeat(20), subtitle: '', rows: [], brand: false };
    const titles = layoutCard(m, 'portrait', measure).texts.filter(t => t.weight === 800);
    expect(titles).toHaveLength(3);
    expect(titles[0].size).toBe(72);
    expect(titles[2].text.endsWith('…')).toBe(true);
  });
  it('a long value wraps to two lines and takes two rows', () => {
    const m = { title: 'X', subtitle: '', rows: [{ key: 'grinder', label: 'Młynek', value: 'Comandante C40 · ' + 'bardzo długie ustawienie '.repeat(3) }], brand: false };
    const values = layoutCard(m, 'story', measure).texts.filter(t => t.weight === 700);
    expect(values).toHaveLength(2);
    const pitch = Math.round((values[0].size * 64) / 56);
    expect(values[1].y - values[0].y).toBeCloseTo(pitch, 6);
    const label = layoutCard(m, 'story', measure).texts.find(t => t.text === 'Młynek')!;
    expect(label.y).toBeCloseTo(values[0].y, 6);
  });
  it('text is escaped and red appears only in the mark', () => {
    const m = { title: '<script>&"', subtitle: '', rows: [], brand: true };
    const svg = cardSvg(layoutCard(m, 'square', measure), colors, '');
    expect(svg).toContain(esc('<script>&"'));
    expect(svg).not.toContain('<script>');
    expect(svg.split(colors.accent).length - 1).toBe(1);
  });
});
