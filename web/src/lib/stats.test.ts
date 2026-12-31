import { describe, expect, it, vi } from 'vitest';
import fixture from '../../../shared/test-vectors/stats-fixture.json';
import periodV from '../../../shared/test-vectors/stats-period.json';
import overviewV from '../../../shared/test-vectors/stats-overview.json';
import trendsV from '../../../shared/test-vectors/stats-trends.json';
import insightsV from '../../../shared/test-vectors/stats-insights.json';
import compareV from '../../../shared/test-vectors/stats-compare.json';
import exportV from '../../../shared/test-vectors/stats-export.json';
import yearV from '../../../shared/test-vectors/stats-year.json';
import { validEntry, sortJournal, type JournalEntry } from './journal';
import { validBean, type Bean } from './beans';
import type { Grinder } from './data';
import { methods } from './data';
import {
  beanName, entryCost, beansCsv, comparePair, csvName, csvNum, csvText, granularity, grinderCsv, groupCompare, historyCsv, inRange, insights, insightText, journalCsv,
  lastVsBest, localDate, overview, PARAM_NAMES, period, trends, yearSummary, type CompareMode, type Range
} from './stats';

const entries = fixture.entries as unknown as JournalEntry[], beans = fixture.beans as unknown as Bean[], grinders = fixture.grinders as unknown as Grinder[];
const { tz, now } = fixture;

/** Deep equality with numbers within 1e-9. */
function close(actual: unknown, expected: unknown, path = '$'): void {
  if (typeof expected === 'number' && typeof actual === 'number') {
    if (Math.abs(actual - expected) > 1e-9) throw new Error(`${path}: ${actual} != ${expected}`);
    return;
  }
  if (Array.isArray(expected)) {
    expect(Array.isArray(actual), path).toBe(true);
    expect((actual as unknown[]).length, path).toBe(expected.length);
    expected.forEach((x, i) => close((actual as unknown[])[i], x, `${path}[${i}]`));
    return;
  }
  if (expected && typeof expected === 'object') {
    expect(actual && typeof actual === 'object', path).toBeTruthy();
    expect(Object.keys(actual as object).sort(), path).toEqual(Object.keys(expected).sort());
    for (const k of Object.keys(expected)) close((actual as any)[k], (expected as any)[k], `${path}.${k}`);
    return;
  }
  expect(actual, path).toEqual(expected);
}

describe('stats fixture', () => {
  it('every entry and bean is valid', () => {
    for (const e of entries) expect(validEntry(e), e.id).toBe(true);
    for (const b of beans) expect(validBean(b), b.id).toBe(true);
  });
});

describe('stats-period', () => {
  const es = periodV.entries as unknown as JournalEntry[];
  it.each(periodV.cases)('$name', (c: any) => {
    const r = period(c.kind, c.now, c.tz, c.custom);
    if ('error' in c.expected) return expect(r).toEqual(c.expected);
    const range = r as Range, inside = sortJournal(es.filter(e => inRange(e, range, c.tz)));
    expect({ from: range.from, to: range.to, entries: inside.map(e => e.id), granularity: granularity(range, inside, c.now, c.tz) }).toEqual(c.expected);
  });
});

describe('stats-overview', () => {
  it.each(overviewV.cases)('$name', (c: any) => {
    const r = period(c.kind, now, tz, c.custom) as Range;
    expect(r).toEqual(c.range);
    close(overview(entries, beans, r, tz), c.expected);
  });
});

describe('stats-trends', () => {
  for (const c of trendsV.cases as any[]) it.skipIf(c.pending === true)(c.name, () => close(trends(entries, beans, c.range, tz, now, grinders), c.expected));
});

describe('stats-insights', () => {
  const name = (id: string) => (insightsV.methodNames as any)[id];
  it('param names match the vectors', () => expect(PARAM_NAMES).toEqual(insightsV.paramNames));
  it.each(insightsV.cases)('$name', (c: any) => {
    const list = insights(entries, beans, c.range, tz, grinders);
    close(list, c.expected);
    expect(list.map(i => ({ pl: insightText(i, 'pl', id => name(id).pl), en: insightText(i, 'en', id => name(id).en) }))).toEqual(c.text);
  });
  it.each((insightsV as any).textCases as any[])('text: $name', (c: any) => {
    for (const lang of ['pl', 'en'] as const) expect(insightText(c.insight, lang, id => name(id)[lang])).toBe(c.text[lang]);
  });
  it('no generated text uses a banned word', () => {
    const variants = insightsV.cases.flatMap(c => insights(entries, beans, c.range, tz, grinders))
      .flatMap(i => [i, { ...i, small: !i.small }, ...(i.kind === 'grindChange' ? [{ ...i, direction: 'lower' as const }] : []), ...(i.kind === 'waterBean' ? [{ ...i, hardness: 'harder' as const, confounders: [] }] : [])]);
    for (const i of variants) for (const lang of ['pl', 'en'] as const) {
      const text = insightText(i as any, lang, id => methods.find(m => m.id === id)?.name[lang] ?? id).toLowerCase();
      for (const w of (insightsV.bannedWords as any)[lang]) expect(text.includes(w), `${text} has "${w}"`).toBe(false);
    }
  });
});

describe('stats-compare', () => {
  const byId = (id: string) => entries.find(e => e.id === id)!;
  it.each(compareV.pairs.filter(c => !('pending' in c && c.pending === true)))('$name', (c: any) => close(comparePair(grinders, byId(c.a), byId(c.b)), c.expected));
  it.each(compareV.lastVsBest.filter(c => !('pending' in c && c.pending === true)))('$name', (c: any) => close(lastVsBest(grinders, entries, c.entryId), c.expected));
  it.each(compareV.groups.filter(c => !('pending' in c && c.pending === true)))('$name', (c: any) => close(groupCompare(grinders, entries, c.mode as CompareMode, c.arg), c.expected));
});

describe('stats-export', () => {
  it.each(exportV.num)('num($x, $d)', c => expect(csvNum(c.x, c.d)).toBe(c.expected));
  it.each(exportV.text)('text $s', c => expect(csvText(c.s)).toBe(c.expected));
  const pick = (ids: string[] | 'all') => (ids === 'all' ? entries : entries.filter(e => ids.includes(e.id)));
  const files = exportV.files as Record<string, { name: string; entries: string[] | 'all'; expected: string }>;
  const make: Record<string, (es: JournalEntry[]) => [string, string]> = {
    journal: es => [csvName('journal', now, tz), journalCsv(es, tz)],
    journalAll: es => [csvName('journal', now, tz), journalCsv(es, tz)],
    empty: es => [csvName('journal', now, tz), journalCsv(es, tz)],
    history: es => [csvName('history', now, tz), historyCsv(es, beans, grinders, tz)],
    beans: es => [csvName('beans', now, tz), beansCsv(beans, es)],
    grinder: es => [csvName('grinder-observations', now, tz), grinderCsv(es, beans, grinders, [], tz)]
  };
  it.each(Object.keys(files))('%s', k => {
    const [name, text] = make[k](pick(files[k].entries));
    expect(name).toBe(files[k].name);
    expect(text).toBe(files[k].expected);
    expect(new TextEncoder().encode(text)).toEqual(new TextEncoder().encode(files[k].expected));
  });
});

describe('stats-year', () => {
  it.each(yearV.cases)('$name', (c: any) => close(yearSummary(entries, beans, c.year, tz, c.now), c.expected));
});

it('indexed costs retain bag ordering, undos and missing prices in batch CSV', () => {
  const b: Bean = { id: 'bags', name: 'Bags', price: 10, currency: 'PLN', stock: { since: 0, grams: 100, events: [
    { kind: 'bag', id: 'z', at: 20, grams: 200 },
    { kind: 'bag', id: 'a', at: 20, grams: 100, price: 30, currency: 'EUR' },
    { kind: 'bag', id: 'cancelled', at: 30, grams: 100, price: 99 },
    { kind: 'undo', id: 'undo', at: 40, target: 'cancelled' }
  ] } };
  const es = [10, 20, 30].map((brewedAt, i) => ({ ...entries[0], id: `cost-${i}`, brewedAt, beanId: b.id, dose: 10 }));
  expect(es.map(e => entryCost(e, [b]))).toEqual([{ amount: 1, currency: 'PLN' }, null, null]);
  const rows = historyCsv(es, [b], grinders, tz).split('\r\n').slice(1, -1).map(row => row.split(',').slice(-2));
  expect(rows).toEqual([['1', 'PLN'], ['', ''], ['', '']]);
  expect(beanName([], 'missing', [{ ...es[0], beanId: 'missing', bean: 'old' }, { ...es[1], beanId: 'missing', bean: 'new' }])).toBe('new');
  expect(beanName([b], b.id, es)).toBe('Bags');
});

it('evicts the least recently used date parts without clearing hot entries at capacity', () => {
  const spy = vi.spyOn(Intl.DateTimeFormat.prototype, 'formatToParts');
  try {
    const start = Date.UTC(1800, 0, 1), tz = 'Pacific/Honolulu';
    const hot = localDate(start, tz);
    for (let i = 1; i < 50_000; i++) localDate(start + i * 1000, tz);
    expect(localDate(start, tz)).toBe(hot); // promote the oldest entry
    localDate(start + 50_000 * 1000, tz);
    spy.mockClear();
    expect(localDate(start, tz)).toBe(hot);
    expect(spy).not.toHaveBeenCalled();
    localDate(start + 1000, tz); // the second entry was evicted
    expect(spy).toHaveBeenCalledTimes(1);
  } finally { spy.mockRestore(); }
});


it('shared civil calendar boundaries, offsets and leap/rollover periods', async () => {
  const { default: v } = await import('../../../shared/test-vectors/time-calendar.json');
  const { localIso } = await import('./stats');
  for (const c of v.instants) {
    expect(localDate(c.at, c.tz)).toBe(c.date);
    expect(localIso(c.at, c.tz)).toBe(c.iso);
  }
  for (const c of v.days) expect(c.at.map(brewedAt => inRange({ brewedAt }, { from: c.date, to: c.date }, c.tz))).toEqual(c.inside);
  for (const c of v.periods) expect(period(c.kind as any, c.now, c.tz)).toEqual({ from: c.from, to: c.to });
});

describe('stats-identity.json (D-32, F1/F11/F13)', async () => {
  const idV = (await import('../../../shared/test-vectors/stats-identity.json')).default as any;
  const base = (await import('../../../shared/test-vectors/comparison.json')).default.base.source as any;
  const { grinders: catalog, methods: allMethods } = await import('./data');
  const { CHANGE_NAMES, LEGACY_REV_NAME, grinderKey } = await import('./stats');
  const merge = (a: any, p: any): any => (p && typeof p === 'object' && !Array.isArray(p) && a && typeof a === 'object' && !Array.isArray(a)
    ? Object.fromEntries([...new Set([...Object.keys(a), ...Object.keys(p)])].map(k => [k, k in p ? merge(a[k], p[k]) : a[k]])) : p);
  it.each(idV.cases as any[])('$name', (c: any) => {
    const es = c.entries.map((p: any) => merge(structuredClone(base), p)) as JournalEntry[];
    const ins = insights(es, [], c.range, idV.tz, catalog).filter(i => i.kind === 'grindChange') as any[];
    if (c.expect.grindChange == null) expect(ins).toEqual([]);
    else { expect(ins).toHaveLength(1); expect(ins[0]).toMatchObject(c.expect.grindChange); }
    const ch = trends(es, [], c.range, idV.tz, 0, catalog).charts.find(x => x.id === 'changes') as any;
    expect(ch.events.map((e: any) => ({ entryId: e.entryId, params: e.params }))).toEqual(c.expect.events);
    if (c.expect.grinderKeys) expect(es.map(grinderKey)).toEqual(c.expect.grinderKeys);
  });
  it('labels', () => {
    expect({ recipe: CHANGE_NAMES.recipe, grinder: CHANGE_NAMES.grinder, grinderUnknown: CHANGE_NAMES.grinderUnknown }).toEqual(idV.changeNames);
    expect(LEGACY_REV_NAME).toEqual(idV.legacyRevName);
    for (const t of idV.textCases) for (const lang of ['pl', 'en'] as const)
      expect(insightText(t.insight, lang, id => allMethods.find(m => m.id === id)!.name[lang])).toBe(t[lang]);
  });
});
