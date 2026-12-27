import { describe, expect, it } from 'vitest';
import fixture from '../../../shared/test-vectors/stats-fixture.json';
import type { JournalEntry } from './journal';
import type { Bean } from './beans';
import type { Grinder } from './data';
import { previousEntry } from './insight';
import { differences, trends } from './stats';

const base = fixture.entries as unknown as JournalEntry[], beans = fixture.beans as unknown as Bean[], grinders = fixture.grinders as unknown as Grinder[];
const { tz, now } = fixture;
/** n entries: fixture copies shifted back one hour per copy, ids unique. */
const journal = (n: number) => Array.from({ length: n }, (_, i) => {
  const e = base[i % base.length], k = Math.floor(i / base.length);
  return { ...e, id: `${e.id}-${k}`, brewedAt: e.brewedAt - k * 3_600_000 };
});

describe('trends scales (RI-01)', () => {
  it('changes chart pairs each entry with previousEntry', () => {
    // brewedAt ties and an empty beanId exercise the index order and key
    const es = [...journal(300), { ...base[0], id: 'journal-a-tie', beanId: '' }, { ...base[0], id: 'journal-0-tie' }];
    const expected = es.flatMap(e => {
      const p = previousEntry(es, e), params = p ? differences(grinders, p, e).filter(x => x !== 'recipe' && x !== 'bean') : [];
      return p && params.length ? [`${e.id}<${p.id}`] : [];
    });
    const changes = trends(es, beans, { from: null, to: null }, tz, now, grinders).charts.find(c => c.id === 'changes') as { events: { entryId: string; previousId: string }[] };
    expect(changes.events.map(x => `${x.entryId}<${x.previousId}`).sort()).toEqual(expected.sort());
    expect(expected.length).toBeGreaterThan(0);
  });
  it.each([100, 1000, 10000])('%i entries', n => {
    const es = journal(n), t0 = performance.now();
    trends(es, beans, { from: null, to: null }, tz, now, grinders);
    const ms = performance.now() - t0;
    console.log(`trends ${n}: ${ms.toFixed(1)} ms`);
    // The old quadratic code took ~3.9 s at 10000; 2 s still catches it without failing on a loaded CI runner.
    expect(ms).toBeLessThan(2000);
  });
});
