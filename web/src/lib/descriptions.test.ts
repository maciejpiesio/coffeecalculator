// 1.7.1: catalog descriptions (shared/data/recipe-descriptions.json). Checked against the real catalog ids, not a count.
import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import D from '../../../shared/data/recipe-descriptions.json';
import M from '../../../shared/data/methods.json';
import { description, recipes } from './data';
import { recipePayload } from './community';

const FILE = new URL('../../../shared/data/recipe-descriptions.json', import.meta.url);
const map = D as Record<string, { pl: string; en: string }>;
const ids = recipes.map(r => r.id);

describe('recipe descriptions', () => {
  it('cover exactly the catalog ids: no missing, no orphans, no duplicate keys', () => {
    expect(Object.keys(map).sort()).toEqual([...ids].sort());
    const keys = [...readFileSync(FILE, 'utf8').matchAll(/^ {2}"([^"]+)": \{/gm)].map(m => m[1]);
    expect(new Set(keys).size).toBe(keys.length);
    expect(keys.length).toBe(ids.length);
  });
  it.each(Object.entries(map))('%s: PL and EN, plain text, at most 160 characters', (_, d) => {
    expect(Object.keys(d).sort()).toEqual(['en', 'pl']);
    for (const t of [d.pl, d.en]) {
      expect(t.trim()).toBe(t);
      expect(t.length).toBeGreaterThan(20);
      expect(t.length).toBeLessThanOrEqual(160);
      expect(t).not.toMatch(/[<>{}\n\r\t]|TODO|TBD|lorem|xxx|\?\?/i);
    }
    expect(d.pl).not.toBe(d.en);
  });
  it('control examples match the recipes', () => {
    expect(map['iced-hoffmann'].en).toMatch(/onto ice in the server/);
    expect(map['iced-hedrick-flash'].en).toMatch(/empty server.*add ice/);
    expect(map['oxo-soup-hedrick'].en).not.toMatch(/water/i);
    expect(map['oxo-soupacano'].en).toMatch(/Add water/);
    expect(map['v60-kasuya-46'].en).not.toMatch(/\b(five|four|three|two) pours\b/i); // pours change with strength
    expect(map['aeropress-wac-2017']).not.toEqual(map['aeropress-wac-2019']);
    expect(map['oxo-zuppa-lunga'].pl + map['oxo-zuppa-lunga'].en).not.toMatch(/ponad lini|over the line|fill line/i);
  });
  it('the app language, then English, then nothing; own and community recipes get none', () => {
    expect(description('v60-hoffmann-ultimate', 'pl')).toBe(map['v60-hoffmann-ultimate'].pl);
    expect(description('v60-hoffmann-ultimate', 'en')).toBe(map['v60-hoffmann-ultimate'].en);
    expect(description('mine-123', 'pl')).toBeNull();
    expect(description('community-v60-x-12', 'en')).toBeNull();
  });
  it('the public formats do not change: no description in Recipe, methods.json, exports or community payloads', () => {
    expect(JSON.stringify(M)).not.toMatch(/"description"/);
    for (const r of recipes) {
      expect(r).not.toHaveProperty('description');
      expect(JSON.stringify(recipePayload(r))).not.toMatch(/description/);
    }
  });
});
