// Insights and statistics (spec docs/superpowers/specs/2026-12-30-insights.md, 1.19.0): pure functions over stored data.
// Nothing here is stored. The Kotlin copy is domain/Stats.kt; both pass shared/test-vectors/stats-*.json.
import type { Grinder, Lang, Text } from './data';
import { calibrationOf, label, parseSetting, readingUm, umAt, type GrinderInstance } from './grinder';
import { bestFor, sortJournal, TASTES, TASTE_DETAILS, type JournalEntry } from './journal';
import { activeEvents, beanLedgers, currentBag, type BagEvent, type Bean } from './beans';
import type { Param } from './insight';
import { comparisonDetails, controls, grinderScope, inputLever, sameGrinder } from './comparison';

export type Range = { from: string | null; to: string | null };
export type PeriodKind = '7d' | '30d' | '90d' | 'year' | 'all' | 'custom';
export const PERIODS: PeriodKind[] = ['7d', '30d', '90d', 'year', 'all', 'custom'];
export type Granularity = 'day' | 'week' | 'month';
const PARAMS: Param[] = ['recipe', 'bean', 'grinder', 'grind', 'tempC', 'ratio', 'dose', 'water'];
/** Changes-chart parameters: PARAMS plus the unknown-equipment event (D-32). */
export type ChangeParam = Param | 'grinderUnknown';
const CHANGE_PARAMS: ChangeParam[] = ['recipe', 'bean', 'grinder', 'grinderUnknown', 'grind', 'tempC', 'ratio', 'dose', 'water'];
const EPS = 1e-9;

// ---- local calendar days (IANA rules through Intl, never a fixed offset) ----
const formats = new Map<string, Intl.DateTimeFormat>();
type Parts = { y: string; m: string; d: string; h: string; min: string; s: string };
// formatToParts is the slow step; one statistics screen asks for each brew's parts several times
const partsSeen = new Map<string, Parts>();
function parts(at: number, tz: string): Parts {
  const key = `${tz}|${at}`, seen = partsSeen.get(key);
  if (seen) {
    partsSeen.delete(key);
    partsSeen.set(key, seen);
    return seen;
  }
  if (partsSeen.size >= 50_000) partsSeen.delete(partsSeen.keys().next().value!);
  const p = formatParts(at, tz);
  partsSeen.set(key, p);
  return p;
}
function formatParts(at: number, tz: string): Parts {
  let f = formats.get(tz);
  if (!f) formats.set(tz, f = new Intl.DateTimeFormat('en-US', { timeZone: tz, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit' }));
  const p = Object.fromEntries(f.formatToParts(at).map(x => [x.type, x.value]));
  return { y: p.year, m: p.month, d: p.day, h: p.hour, min: p.minute, s: p.second };
}
export const localDate = (at: number, tz: string) => { const p = parts(at, tz); return `${p.y}-${p.m}-${p.d}`; };
/** 2026-03-29T01:30:00+01:00: local time with the offset of that instant. */
export function localIso(at: number, tz: string): string {
  const p = parts(at, tz);
  const off = Math.round((Date.UTC(+p.y, +p.m - 1, +p.d, +p.h, +p.min, +p.s) - Math.floor(at / 1000) * 1000) / 60000);
  const a = Math.abs(off), pad = (n: number) => String(n).padStart(2, '0');
  return `${p.y}-${p.m}-${p.d}T${p.h}:${p.min}:${p.s}${off < 0 ? '-' : '+'}${pad(Math.floor(a / 60))}:${pad(a % 60)}`;
}
const localTime = (at: number, tz: string) => { const p = parts(at, tz); return `${p.h}:${p.min}`; };
const dayNum = (d: string) => Date.UTC(+d.slice(0, 4), +d.slice(5, 7) - 1, +d.slice(8, 10)) / 86_400_000;
const fromDayNum = (n: number) => new Date(n * 86_400_000).toISOString().slice(0, 10);
export const addDays = (d: string, n: number) => fromDayNum(dayNum(d) + n);
/** A real calendar date in YYYY-MM-DD. */
const realDate = (d: unknown): d is string => typeof d === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(d) && +d.slice(0, 4) >= 1970 && fromDayNum(dayNum(d)) === d;
/** 1 = Monday … 7 = Sunday. */
const weekday = (d: string) => ((new Date(dayNum(d) * 86_400_000).getUTCDay() + 6) % 7) + 1;

export function period(kind: PeriodKind, now: number, tz: string, custom?: { from: string; to: string } | null): Range | { error: 'date' | 'order' } {
  const today = localDate(now, tz);
  switch (kind) {
    case '7d': case '30d': case '90d': return { from: addDays(today, -(parseInt(kind) - 1)), to: today };
    case 'year': return { from: today.slice(0, 4) + '-01-01', to: today };
    case 'all': return { from: null, to: null };
    case 'custom':
      if (!custom || !realDate(custom.from) || !realDate(custom.to)) return { error: 'date' };
      return custom.from > custom.to ? { error: 'order' } : { from: custom.from, to: custom.to };
  }
}
export const inRange = (e: Pick<JournalEntry, 'brewedAt'>, r: Range, tz: string) => {
  const d = localDate(e.brewedAt, tz);
  return (r.from == null || d >= r.from) && (r.to == null || d <= r.to);
};
export function granularity(r: Range, entries: Pick<JournalEntry, 'brewedAt'>[], now: number, tz: string): Granularity | null {
  if (!entries.length) return null;
  const dates = entries.map(e => localDate(e.brewedAt, tz)).sort(), today = localDate(now, tz);
  const from = r.from ?? dates[0], to = r.to ?? (dates.at(-1)! > today ? dates.at(-1)! : today);
  const span = dayNum(to) - dayNum(from) + 1;
  return span <= 31 ? 'day' : span <= 183 ? 'week' : 'month';
}
const bucketStart = (d: string, g: Granularity) => g === 'day' ? d : g === 'month' ? d.slice(0, 8) + '01' : addDays(d, 1 - weekday(d));

// ---- keys and equality ----
const r1 = (x: number) => Math.round(x * 10) / 10;
const tenths = (g: number) => Math.round(g * 10);
const byTime = (a: JournalEntry, b: JournalEntry) => a.brewedAt - b.brewedAt || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0);
const chrono = (es: JournalEntry[]) => [...es].sort(byTime);
/** Hardware key: instance + calibration revision; an instance without a revision is its own labelled legacy group, never revision 1. */
export const grinderKey = (e: JournalEntry) => e.grinderInstanceId ? `${e.grinderInstanceId}#${e.calibrationRev ?? 'legacy'}` : e.grinderId || null;
export const legacyRevKey = (key: string | null | undefined) => !!key?.endsWith('#legacy');
export const LEGACY_REV_NAME: Text = { pl: 'bez rewizji kalibracji', en: 'no calibration revision' };
const waterKey = (e: JournalEntry) => e.waterSnapshot ? `${r1(e.waterSnapshot.result.gh)}/${r1(e.waterSnapshot.result.kh)}` : null;
const model = (grinders: readonly Grinder[], id: string | null | undefined) => grinders.find(g => g.id === id) ?? null;
/** parseSetting with the entry's grinder; text that does not parse is null. */
function stepOf(grinders: readonly Grinder[], e: JournalEntry, grinderId = e.grinderId): number | null {
  const g = model(grinders, grinderId);
  return g ? parseSetting(g, e.grind) : null;
}
/**
 * D-32 equipment of consecutive entries (comparison sameGrinder and grinder controls): 'same', 'other' for a known different model,
 * instance, calibration revision or burrs, else 'unknown' (e.g. model-only next to an instance: it may be the same device).
 */
function equipmentOf(a: JournalEntry, b: JournalEntry): 'same' | 'other' | 'unknown' {
  if (!a.grinderId && !b.grinderId && !a.grinderInstanceId && !b.grinderInstanceId || sameGrinder(a, b)) return 'same';
  const d = controls(a, b).different;
  if (d.includes('grinder') || d.includes('grinderInstance') || d.includes('calibrationRev') || d.includes('grinderBurrs')) return 'other';
  // One instance without a revision on both sides is the same labelled legacy group (F11).
  const k = grinderKey(a);
  return legacyRevKey(k) && k === grinderKey(b) && a.grinderId === b.grinderId ? 'same' : 'unknown';
}
/** D-32: another recorded recipe definition beyond the shown levers (comparison details); a legacy entry without a snapshot is unknown, not other. */
const otherDefinition = (a: JournalEntry, b: JournalEntry) =>
  a.recipeId !== b.recipeId || (!!a.brewSnapshot && !!b.brewSnapshot && comparisonDetails(a, b).some(r => r.field === 'recipe' || r.field === 'recipeDefinition'));
/** Consecutive entries are compared only on the same physical grinder and the same recipe definition. */
const sameSetup = (a: JournalEntry, b: JournalEntry) => equipmentOf(a, b) === 'same' && !otherDefinition(a, b);
const tags = (e: JournalEntry) => [...(e.taste ?? []), ...(e.tasteDetail ?? [])].sort();
/** Dial-in comparable() with water compared by chemistry (rounded GH/KH), in PARAMS order. */
export function differences(grinders: readonly Grinder[], a: JournalEntry, b: JournalEntry): Param[] {
  const out: Param[] = [];
  if (a.recipeId !== b.recipeId) out.push('recipe');
  if ((a.beanId ?? null) !== (b.beanId ?? null)) out.push('bean');
  const otherGrinder = (a.grinderId ?? null) !== (b.grinderId ?? null);
  if (otherGrinder) out.push('grinder');
  const sa = stepOf(grinders, a), sb = stepOf(grinders, b, a.grinderId);
  if (otherGrinder || (sa != null && sb != null ? sa !== sb : (a.grind?.trim() ?? '') !== (b.grind?.trim() ?? ''))) out.push('grind');
  if ((a.tempC ?? null) !== (b.tempC ?? null)) out.push('tempC');
  if (r1(a.ratio) !== r1(b.ratio)) out.push('ratio');
  if (r1(a.dose) !== r1(b.dose)) out.push('dose');
  if (waterKey(a) !== waterKey(b)) out.push('water');
  return out;
}
/** The value a parameter takes, for "more than one value among the compared entries". */
function paramValue(grinders: readonly Grinder[], e: JournalEntry, p: Param): string {
  switch (p) {
    case 'recipe': return e.recipeId;
    case 'bean': return e.beanId ?? '';
    case 'grinder': return e.grinderId ?? '';
    case 'grind': { const s = stepOf(grinders, e); return `${e.grinderId ?? ''}:${s ?? 't:' + (e.grind?.trim() ?? '')}`; }
    case 'tempC': return String(e.tempC ?? '');
    case 'ratio': return String(r1(e.ratio));
    case 'dose': return String(r1(e.dose));
    case 'water': return waterKey(e) ?? '';
  }
}
function confounders(grinders: readonly Grinder[], es: JournalEntry[], skip: Param[]): Param[] {
  return PARAMS.filter(p => !skip.includes(p) && new Set(es.map(e => paramValue(grinders, e, p))).size > 1);
}

// ---- groups and ranking ----
type Group<K> = { key: K; entries: JournalEntry[]; newest: JournalEntry };
function groupBy<K>(es: JournalEntry[], key: (e: JournalEntry) => K | undefined): Group<K>[] {
  const m = new Map<K, JournalEntry[]>();
  for (const e of es) { const k = key(e); if (k === undefined) continue; const l = m.get(k); if (l) l.push(e); else m.set(k, [e]); }
  return [...m].map(([k, list]) => ({ key: k, entries: list, newest: sortJournal(list)[0] }));
}
const keyCmp = (a: string | null, b: string | null) => a === b ? 0 : a == null ? 1 : b == null ? -1 : a < b ? -1 : 1;
const ratedOf = (es: JournalEntry[]) => es.filter(e => e.rating != null);
const meanOf = (xs: number[]) => xs.length ? xs.reduce((s, x) => s + x, 0) / xs.length : null;
const avg = (es: JournalEntry[]) => meanOf(ratedOf(es).map(e => e.rating!));
/** Most brews: count desc, newest desc, key asc (null last). */
function byCount<K extends string | null>(gs: Group<K>[]) {
  return [...gs].sort((a, b) => b.entries.length - a.entries.length || b.newest.brewedAt - a.newest.brewedAt || keyCmp(a.key, b.key));
}
/** Best: groups with ≥ 3 rated, mean desc, rated desc, newest desc, key asc. */
function byBest<K extends string | null>(gs: Group<K>[]) {
  return gs.filter(g => ratedOf(g.entries).length >= 3).sort((a, b) => (avg(b.entries)! - avg(a.entries)!) || ratedOf(b.entries).length - ratedOf(a.entries).length
    || b.newest.brewedAt - a.newest.brewedAt || keyCmp(a.key, b.key));
}
function beanNames(beans: readonly Bean[], es: JournalEntry[]): Map<string, string> {
  const latest = new Map<string, JournalEntry>();
  for (const e of es) {
    if (e.beanId == null || !e.bean) continue;
    const prev = latest.get(e.beanId);
    if (!prev || e.brewedAt > prev.brewedAt || e.brewedAt === prev.brewedAt && e.id < prev.id) latest.set(e.beanId, e);
  }
  const names = new Map([...latest].map(([id, e]) => [id, e.bean!]));
  for (const b of [...beans].reverse()) names.set(b.id, b.name);
  return names;
}

export function beanName(beans: readonly Bean[], beanId: string, es: JournalEntry[]): string | null {
  return beanNames(beans, es).get(beanId) ?? null;
}

// ---- cost (an estimate) ----
function entryCosts(beans: readonly Bean[]) {
  const byId = new Map<string, Bean>();
  for (const b of beans) if (!byId.has(b.id)) byId.set(b.id, b);
  const bags = new Map<string, BagEvent[]>();
  return (e: JournalEntry): { amount: number; currency: string | null } | null => {
    const bean = e.beanId ? byId.get(e.beanId) : null;
    if (!bean) return null;
    let list = bags.get(bean.id);
    if (!list) { list = activeEvents(bean).filter((x): x is BagEvent => x.kind === 'bag'); bags.set(bean.id, list); }
    let lo = 0, hi = list.length;
    while (lo < hi) { const mid = (lo + hi) >>> 1; if (list[mid].at <= e.brewedAt) lo = mid + 1; else hi = mid; }
    const bag = list[lo - 1];
    const price = bag ? bag.price : bean.price, currency = bag ? bag.currency : bean.currency, grams = bag ? bag.grams : bean.stock?.grams;
    if (price == null || !grams) return null;
    return { amount: e.dose * price / grams, currency: currency ?? null };
  };
}
export function entryCost(e: JournalEntry, beans: readonly Bean[]): { amount: number; currency: string | null } | null {
  return entryCosts(beans)(e);
}
export type Spend = { currency: string | null; amount: number; brews: number; perBrew: number };
function spendOf(es: JournalEntry[], beans: readonly Bean[]): { spend: Spend[]; unpriced: number } {
  const m = new Map<string | null, { amount: number; brews: number }>();
  const costOf = entryCosts(beans);
  let unpriced = 0;
  for (const e of chrono(es)) {
    const c = costOf(e);
    if (!c) { unpriced++; continue; }
    const s = m.get(c.currency) ?? { amount: 0, brews: 0 };
    m.set(c.currency, { amount: s.amount + c.amount, brews: s.brews + 1 });
  }
  const spend = [...m].map(([currency, s]) => ({ currency, amount: s.amount, brews: s.brews, perBrew: s.amount / s.brews })).sort((a, b) => keyCmp(a.currency, b.currency));
  return { spend, unpriced };
}

// ---- STATS-001 overview ----
export type MethodShare = { method: string; brews: number; share: number };
const methodShares = (es: JournalEntry[]): MethodShare[] => byCount(groupBy(es, e => e.method)).map(g => ({ method: g.key, brews: g.entries.length, share: g.entries.length / es.length }));
const bestBeanOf = (es: JournalEntry[], names: Map<string, string>) => {
  const g = byBest(groupBy(es, e => e.beanId || undefined))[0];
  return g ? { beanId: g.key, name: names.get(g.key) ?? null, avgRating: avg(g.entries)!, rated: ratedOf(g.entries).length, brews: g.entries.length } : null;
};
export function overview(entries: JournalEntry[], beans: readonly Bean[], range: Range, tz: string) {
  const es = entries.filter(e => inRange(e, range, tz)), rated = ratedOf(es);
  const names = beanNames(beans, es);
  const grinder = byCount(groupBy(es, e => grinderKey(e) ?? undefined))[0];
  const bean = byCount(groupBy(es, e => e.beanId || undefined))[0];
  return {
    brews: es.length, rated: rated.length, avgRating: avg(es),
    coffeeGrams: es.reduce((s, e) => s + tenths(e.dose), 0) / 10,
    ...spendOf(es, beans),
    methods: methodShares(es).slice(0, 3),
    grinder: grinder ? { key: grinder.key, grinderId: grinder.newest.grinderId ?? null, instanceId: grinder.newest.grinderInstanceId ?? null, name: grinder.newest.grinderName ?? null, brews: grinder.entries.length } : null,
    bean: bean ? { beanId: bean.key, name: names.get(bean.key) ?? null, brews: bean.entries.length } : null,
    bestBean: bestBeanOf(es, names),
    recipes: byBest(groupBy(es, e => e.recipeId)).slice(0, 3).map(g => ({ recipeId: g.key, name: g.newest.recipeName, avgRating: avg(g.entries)!, rated: ratedOf(g.entries).length, brews: g.entries.length }))
  };
}
type Overview = ReturnType<typeof overview>;

// ---- STATS-002 trends ----
type Bucket = { start: string; n: number; mean: number; min: number; max: number };
export type Series = { key: string; n: number; buckets: Bucket[]; shown: boolean; reason: 'few' | 'flat' | null; value?: number };
function series(key: string, points: { date: string; v: number }[], gran: Granularity): Series {
  const m = new Map<string, number[]>();
  for (const p of points) { const s = bucketStart(p.date, gran); const l = m.get(s); if (l) l.push(p.v); else m.set(s, [p.v]); }
  const buckets = [...m].sort(([a], [b]) => (a < b ? -1 : 1)).map(([start, vs]) => ({ start, n: vs.length, mean: meanOf(vs)!, min: Math.min(...vs), max: Math.max(...vs) }));
  const n = points.length;
  if (n < 5 || buckets.length < 3) return { key, n, buckets, shown: false, reason: 'few' };
  if (points.every(p => p.v === points[0].v)) return { key, n, buckets, shown: false, reason: 'flat', value: points[0].v };
  return { key, n, buckets, shown: true, reason: null };
}
function seriesBy(es: JournalEntry[], tz: string, gran: Granularity, key: (e: JournalEntry) => string | null, value: (e: JournalEntry) => number | null | undefined): Series[] {
  const m = new Map<string, { date: string; v: number }[]>();
  for (const e of es) {
    const k = key(e), v = value(e);
    if (k == null || v == null) continue;
    const p = { date: localDate(e.brewedAt, tz), v }, l = m.get(k);
    if (l) l.push(p); else m.set(k, [p]);
  }
  return [...m].map(([k, pts]) => series(k, pts, gran)).sort((a, b) => b.n - a.n || keyCmp(a.key, b.key));
}
export type WaterGroup = { key: string; name: string; gh: number; kh: number; n: number; rated: number; avgRating: number | null; enough: boolean };
function waterGroups(es: JournalEntry[]): { groups: WaterGroup[]; raw: Group<string>[] } {
  const raw = groupBy(es, e => waterKey(e) ?? undefined).map(g => ({ g, s: g.newest.waterSnapshot! }))
    .sort((a, b) => r1(a.s.result.gh) - r1(b.s.result.gh) || r1(a.s.result.kh) - r1(b.s.result.kh));
  return {
    raw: raw.map(x => x.g),
    groups: raw.map(({ g, s }) => ({ key: g.key, name: s.name, gh: r1(s.result.gh), kh: r1(s.result.kh), n: g.entries.length, rated: ratedOf(g.entries).length, avgRating: avg(g.entries), enough: ratedOf(g.entries).length >= 3 }))
  };
}
/** previousEntry (insight.ts) for many entries: each recipe + bean list in sortJournal order once, then a binary search per lookup. */
function previousIndex(entries: JournalEntry[]) {
  const key = (e: JournalEntry) => `${e.recipeId}\u0000${e.beanId || ''}`;
  const m = new Map<string, JournalEntry[]>();
  for (const e of sortJournal(entries)) { const k = key(e), l = m.get(k); if (l) l.push(e); else m.set(k, [e]); }
  return (entry: JournalEntry): JournalEntry | null => {
    const l = m.get(key(entry)) ?? [];
    let lo = 0, hi = l.length; // first index with brewedAt < entry.brewedAt (brewedAt descending)
    while (lo < hi) { const mid = (lo + hi) >> 1; if (l[mid].brewedAt < entry.brewedAt) hi = mid; else lo = mid + 1; }
    return l[lo] ?? null;
  };
}
export function trends(entries: JournalEntry[], beans: readonly Bean[], range: Range, tz: string, now: number, grinders: readonly Grinder[]) {
  const es = chrono(entries.filter(e => inRange(e, range, tz)));
  const names = beanNames(beans, es);
  const gran = granularity(range, es, now, tz) ?? 'day', previousOf = previousIndex(entries);
  const events = es.flatMap(e => {
    const prev = previousOf(e);
    // D-32: other equipment or another recipe definition is its own labelled event, never a grind (or other parameter) change.
    const eq = prev ? equipmentOf(prev, e) : 'same';
    const own: ChangeParam[] = prev ? [...(otherDefinition(prev, e) ? ['recipe' as const] : []), ...(eq === 'other' ? ['grinder' as const] : eq === 'unknown' ? ['grinderUnknown' as const] : [])] : [];
    const params: ChangeParam[] = !prev ? [] : own.length ? own : differences(grinders, prev, e).filter(p => p !== 'recipe' && p !== 'bean');
    // Chronology without a bean id stays descriptive and is labelled; it is never a learning trial.
    return prev && params.length ? [{ entryId: e.id, previousId: prev.id, params, ...(e.beanId ? {} : { beanScope: 'unidentified' as const }) }] : [];
  });
  const beanBuckets = new Map<string, { t: number; n: number }>();
  for (const e of es) { const s = bucketStart(localDate(e.brewedAt, tz), gran), b = beanBuckets.get(s) ?? { t: 0, n: 0 }; beanBuckets.set(s, { t: b.t + tenths(e.dose), n: b.n + 1 }); }
  const beanRows = groupBy(es, e => e.beanId || null).map(g => ({ beanId: g.key, name: g.key ? names.get(g.key) ?? null : null, grams: g.entries.reduce((s, e) => s + tenths(e.dose), 0) / 10, n: g.entries.length }))
    .sort((a, b) => b.grams - a.grams || keyCmp(a.beanId, b.beanId));
  const methods = methodShares(es);
  const tagged = es.filter(e => tags(e).length);
  const tasteBars = [...TASTES, ...TASTE_DETAILS].map(tag => ({ tag, n: tagged.filter(e => tags(e).includes(tag as never)).length })).filter(b => b.n);
  const water = waterGroups(es.filter(e => e.waterSnapshot));
  const enough = water.raw.filter(g => ratedOf(g.entries).length >= 3);
  return {
    granularity: gran,
    charts: [
      { id: 'rating' as const, series: seriesBy(es, tz, gran, () => 'all', e => e.rating) },
      { id: 'grind' as const, series: seriesBy(es, tz, gran, e => grinderKey(e) && `${e.method}|${grinderKey(e)}`, e => stepOf(grinders, e)) },
      { id: 'time' as const, series: seriesBy(es, tz, gran, e => e.method, e => e.actualSec) },
      { id: 'temp' as const, series: seriesBy(es, tz, gran, e => e.method, e => e.tempC) },
      { id: 'changes' as const, n: events.length, shown: events.length >= 3, events,
        bars: CHANGE_PARAMS.map(param => ({ param, n: events.filter(x => x.params.includes(param)).length })).filter(b => b.n) },
      { id: 'beans' as const, n: es.length, shown: es.length >= 5 && beanBuckets.size >= 2,
        buckets: [...beanBuckets].sort(([a], [b]) => (a < b ? -1 : 1)).map(([start, b]) => ({ start, grams: b.t / 10, n: b.n })), beans: beanRows },
      { id: 'methods' as const, n: es.length, shown: es.length >= 5 && methods.length >= 2, bars: methods },
      { id: 'taste' as const, n: tagged.length, shown: tagged.length >= 5, bars: tasteBars },
      { id: 'water' as const, n: es.filter(e => e.waterSnapshot).length, shown: enough.length >= 2, groups: water.groups,
        confounders: enough.length >= 2 ? confounders(grinders, enough.flatMap(g => g.entries), ['water']) : [], basis: WATER_BASIS }
    ]
  };
}
type Trends = ReturnType<typeof trends>;
type Chart = Trends['charts'][number];

// ---- STATS-003 personal insights ----
type RunStat = { avgRating: number; rated: number; entries: string[] };
export type Insight =
  | { kind: 'grindChange'; recipeId: string; recipeName: Text; beanId: string; beanName: string | null; grinderId: string | null; from: string; to: string; direction: 'higher' | 'lower'; before: RunStat; after: RunStat; n: number; small: boolean }
  | { kind: 'waterBean'; beanId: string; beanName: string | null; better: WaterSide; other: WaterSide; hardness: 'softer' | 'harder' | null; confounders: Param[]; n: number; small: boolean }
  | { kind: 'grindRange'; method: string; grinderKey: string; grinderId: string | null; grinderName: string | null; from: string; to: string; n: number; rated: number; small: boolean }
  | { kind: 'mostRepeated'; recipeId: string; recipeName: Text; brews: number; total: number; n: number; small: boolean };
type WaterSide = { name: string; gh: number; kh: number; avgRating: number; rated: number };
const KINDS = ['grindChange', 'waterBean', 'grindRange', 'mostRepeated'] as const;
const insightKey = (i: Insight) => i.kind === 'grindChange' ? `${i.recipeId}|${i.beanId}` : i.kind === 'waterBean' ? i.beanId : i.kind === 'grindRange' ? `${i.method}|${i.grinderKey}` : i.recipeId;
/** Type 7 quantile (linear between order statistics). */
function quantile(sorted: number[], q: number) {
  const h = (sorted.length - 1) * q, lo = Math.floor(h);
  return sorted[lo] + (h - lo) * ((sorted[Math.min(lo + 1, sorted.length - 1)]) - sorted[lo]);
}
const settingText = (grinders: readonly Grinder[], e: JournalEntry) => {
  const g = model(grinders, e.grinderId), s = stepOf(grinders, e);
  return g && s != null ? label(g, s) : e.grind?.trim() ?? '';
};
export function insights(entries: JournalEntry[], beans: readonly Bean[], range: Range, tz: string, grinders: readonly Grinder[]): Insight[] {
  const es = chrono(entries.filter(e => inRange(e, range, tz))), out: Insight[] = [];
  const names = beanNames(beans, es);
  const same = (a: JournalEntry, b: JournalEntry) => differences(grinders, a, b).length === 0 && sameSetup(a, b);
  const run = (list: JournalEntry[]): RunStat => ({ avgRating: avg(list) ?? 0, rated: ratedOf(list).length, entries: list.map(e => e.id) });
  for (const g of groupBy(es, e => (e.beanId ? `${e.recipeId}\u0000${e.beanId}` : undefined))) {
    const c = g.entries;
    let k = -1;
    for (let i = c.length - 1; i >= 1; i--) { const d = differences(grinders, c[i - 1], c[i]); if (d.length === 1 && d[0] === 'grind' && sameSetup(c[i - 1], c[i])) { k = i; break; } }
    if (k < 0 || !c.slice(k).every(e => same(c[k], e))) continue;
    let j = k - 1;
    while (j > 0 && same(c[j - 1], c[k - 1])) j--;
    const before = run(c.slice(j, k)), after = run(c.slice(k));
    if (before.rated < 2 || after.rated < 3) continue;
    const diff = after.avgRating - before.avgRating;
    if (Math.abs(diff) < 0.5 - EPS) continue;
    const n = before.rated + after.rated, last = c.at(-1)!;
    out.push({ kind: 'grindChange', recipeId: last.recipeId, recipeName: last.recipeName, beanId: last.beanId!, beanName: names.get(last.beanId!) ?? null,
      grinderId: c[k].grinderId ?? null, from: settingText(grinders, c[k - 1]), to: settingText(grinders, c[k]), direction: diff > 0 ? 'higher' : 'lower', before, after, n, small: n < 10 });
  }
  for (const g of groupBy(es, e => (e.beanId && e.waterSnapshot ? e.beanId : undefined))) {
    const w = waterGroups(g.entries), idx = w.groups.map((x, i) => i).filter(i => w.groups[i].enough);
    if (idx.length < 2) continue;
    const best = idx.reduce((a, b) => (w.groups[b].avgRating! > w.groups[a].avgRating! + EPS ? b : a));
    const worst = idx.reduce((a, b) => (w.groups[b].avgRating! < w.groups[a].avgRating! - EPS ? b : a));
    const hi = w.groups[best], lo = w.groups[worst];
    if (hi.avgRating! - lo.avgRating! < 0.5 - EPS) continue;
    const side = (x: WaterGroup): WaterSide => ({ name: x.name, gh: x.gh, kh: x.kh, avgRating: x.avgRating!, rated: x.rated });
    const n = hi.rated + lo.rated;
    out.push({ kind: 'waterBean', beanId: g.key, beanName: names.get(g.key) ?? null, better: side(hi), other: side(lo), hardness: hi.gh < lo.gh ? 'softer' : hi.gh > lo.gh ? 'harder' : null,
      confounders: confounders(grinders, idx.flatMap(i => w.raw[i].entries), ['water']), n, small: n < 10 });
  }
  for (const g of groupBy(es, e => (grinderKey(e) && stepOf(grinders, e) != null ? `${e.method}|${grinderKey(e)}` : undefined))) {
    const rated = ratedOf(g.entries), top = rated.filter(e => e.rating! >= 4).map(e => stepOf(grinders, e)!).sort((a, b) => a - b);
    if (top.length < 5) continue;
    const m = model(grinders, g.newest.grinderId)!, n = top.length;
    out.push({ kind: 'grindRange', method: g.newest.method, grinderKey: grinderKey(g.newest)!, grinderId: g.newest.grinderId ?? null, grinderName: g.newest.grinderName ?? null,
      from: label(m, Math.round(quantile(top, 0.25))), to: label(m, Math.round(quantile(top, 0.75))), n, rated: rated.length, small: n < 10 });
  }
  const [first, second] = byCount(groupBy(es, e => e.recipeId));
  if (first && first.entries.length >= 5 && (!second || first.entries.length > second.entries.length)) {
    const n = first.entries.length;
    out.push({ kind: 'mostRepeated', recipeId: first.key, recipeName: first.newest.recipeName, brews: n, total: es.length, n, small: n < 10 });
  }
  return out.sort((a, b) => KINDS.indexOf(a.kind) - KINDS.indexOf(b.kind) || b.n - a.n || keyCmp(insightKey(a), insightKey(b)));
}

export const PARAM_NAMES: Record<Param, Text> = {
  recipe: { pl: 'przepis', en: 'recipe' }, bean: { pl: 'kawa', en: 'coffee' }, grinder: { pl: 'młynek', en: 'grinder' }, grind: { pl: 'mielenie', en: 'grind' },
  tempC: { pl: 'temperatura', en: 'temperature' }, ratio: { pl: 'proporcja', en: 'ratio' }, dose: { pl: 'dawka', en: 'dose' }, water: { pl: 'woda', en: 'water' }
};
/** Changes-chart labels: equipment and recipe-definition events are their own events (D-32). */
export const CHANGE_NAMES: Record<ChangeParam, Text> = { ...PARAM_NAMES, recipe: { pl: 'inna definicja przepisu', en: 'other recipe definition' }, grinder: { pl: 'inny młynek', en: 'other grinder' },
  grinderUnknown: { pl: 'nie da się porównać młynka', en: 'grinder not comparable' } };
const dec1 = (lang: Lang, x: number) => { const s = (Math.round(x * 10) / 10).toFixed(1); return lang === 'pl' ? s.replace('.', ',') : s; };
const ppm = (lang: Lang, x: number) => Number.isInteger(x) ? String(x) : dec1(lang, x);
function brewsN(lang: Lang, n: number) {
  if (lang === 'en') return `${n} ${n === 1 ? 'brew' : 'brews'}`;
  const few = n % 10 >= 2 && n % 10 <= 4 && (n % 100 < 12 || n % 100 > 14);
  return `${n} ${n === 1 ? 'parzenie' : few ? 'parzenia' : 'parzeń'}`;
}
const ratingsN = (lang: Lang, n: number) => lang === 'en' ? `over ${n} ${n === 1 ? 'rating' : 'ratings'}` : `przy ${n} ${n === 1 ? 'ocenie' : 'ocenach'}`;
/** The insight sentence: what the records show together, never a cause; it always names its sample. */
export function insightText(i: Insight, lang: Lang, methodName: (id: string) => string): string {
  const pl = lang === 'pl';
  let s: string;
  switch (i.kind) {
    case 'grindChange': {
      const up = i.direction === 'higher', who = `${i.recipeName[lang]}, ${i.beanName ?? ''}`;
      s = pl ? `${who}: od zmiany mielenia z ${i.from} na ${i.to} oceny są ${up ? 'wyższe' : 'niższe'}: ${dec1(lang, i.after.avgRating)} (${brewsN(lang, i.after.rated)}) wobec ${dec1(lang, i.before.avgRating)} (${brewsN(lang, i.before.rated)}).`
        : `${who}: since the grind changed from ${i.from} to ${i.to}, ratings are ${up ? 'higher' : 'lower'}: ${dec1(lang, i.after.avgRating)} (${brewsN(lang, i.after.rated)}) vs ${dec1(lang, i.before.avgRating)} (${brewsN(lang, i.before.rated)}).`;
      break;
    }
    case 'waterBean': {
      const w = (x: WaterSide) => `${x.name} (${ppm(lang, x.gh)}/${ppm(lang, x.kh)})`;
      const water = pl ? (i.hardness === 'softer' ? 'z bardziej miękką wodą' : i.hardness === 'harder' ? 'z twardszą wodą' : 'z wodą')
        : (i.hardness === 'softer' ? 'with the softer water' : i.hardness === 'harder' ? 'with the harder water' : 'with water');
      s = pl ? `${i.beanName ?? ''}: wyższe oceny ${water} ${w(i.better)} niż z ${w(i.other)}: ${dec1(lang, i.better.avgRating)} ${ratingsN(lang, i.better.rated)} wobec ${dec1(lang, i.other.avgRating)} ${ratingsN(lang, i.other.rated)}.`
        : `${i.beanName ?? ''}: higher ratings ${water} ${w(i.better)} than with ${w(i.other)}: ${dec1(lang, i.better.avgRating)} ${ratingsN(lang, i.better.rated)} vs ${dec1(lang, i.other.avgRating)} ${ratingsN(lang, i.other.rated)}.`;
      if (i.confounders.length) s += (pl ? ' Inne parametry też się różniły: ' : ' Other settings differed too: ') + i.confounders.map(p => PARAM_NAMES[p][lang]).join(', ') + '.';
      break;
    }
    case 'grindRange': {
      const r = i.from === i.to ? i.from : `${i.from}–${i.to}`, m = methodName(i.method);
      const name = (i.grinderName ?? '') + (legacyRevKey(i.grinderKey) ? `, ${LEGACY_REV_NAME[lang]}` : '');
      s = pl ? `Twoje parzenia ${m} ocenione na 4–5 miały ustawienie ${r} (${name}). ${brewsN(lang, i.n)}.`
        : `Your ${m} brews rated 4–5 used setting ${r} (${name}). ${brewsN(lang, i.n)}.`;
      break;
    }
    case 'mostRepeated':
      s = pl ? `Najczęściej powtarzany przepis: ${i.recipeName[lang]} (${i.brews} z ${i.total} parzeń).` : `Most repeated recipe: ${i.recipeName[lang]} (${i.brews} of ${i.total} ${i.total === 1 ? 'brew' : 'brews'}).`;
  }
  return i.small ? s + (pl ? ' Mała próba.' : ' Small sample.') : s;
}

// ---- STATS-004 comparisons ----
export type Outcome = { field: 'actualSec' | 'rating' | 'taste'; a: unknown; b: unknown };
function outcomes(a: JournalEntry, b: JournalEntry): Outcome[] {
  const rows: Outcome[] = [
    { field: 'actualSec', a: a.actualSec ?? null, b: b.actualSec ?? null },
    { field: 'rating', a: a.rating ?? null, b: b.rating ?? null },
    { field: 'taste', a: tags(a), b: tags(b) }
  ];
  return rows.filter(r => JSON.stringify(r.a) !== JSON.stringify(r.b));
}
/** Water groups are approximate recorded GH/KH bins, never exact composition or learning equality. */
const WATER_BASIS = 'similarRecordedGhKh' as const;
type UnknownInput = 'recipeDefinition' | 'bean' | 'grinder' | 'grinderInstance' | 'calibrationRev' | 'water';
/** The controls a pair cannot show as equal or different (a short diff never implies a controlled trial); hardware scope apart. */
function disclosure(a: JournalEntry, b: JournalEntry) {
  const c = controls(a, b), u = c.unknown, map: [UnknownInput, string][] = [['recipeDefinition', 'recipeDefinition'], ['bean', 'bean'], ['grinder', 'grinder'], ['water', 'waterPlan']];
  if (grinderScope(a, b) !== 'legacyModel') map.splice(3, 0, ['grinderInstance', 'grinderInstance'], ['calibrationRev', 'calibrationRev']);
  return { unknownInputs: map.filter(([, field]) => u.includes(field as never) && !(field === 'calibrationRev' && c.different.includes('grinderInstance'))).map(([k]) => k), grinderScope: grinderScope(a, b) };
}
/** Pair comparisons use recorded controls; approximate statistics bins never decide this diff. */
function pairDifferences(grinders: readonly Grinder[], a: JournalEntry, b: JournalEntry): string[] {
  const c = controls(a, b), changed = new Set<string>(differences(grinders, a, b).filter(p => !['tempC', 'ratio', 'dose', 'water'].includes(p)));
  for (const p of ['grind', 'tempC', 'ratio', 'dose'] as const) if (c.different.includes(p)) changed.add(p);
  // Derived masses never count; a captured input edit counts once: 'dose' in dose mode, else 'input' (water/beverage amount).
  const lever = inputLever(a, b);
  if (lever != null) changed.delete('dose');
  if (lever) changed.add(b.brewSnapshot!.input.mode === 'dose' ? 'dose' : 'input');
  if (c.different.includes('waterPlan')) changed.add('water');
  return [...PARAMS.filter(p => changed.has(p)), ...(changed.has('input') ? ['input'] : []), ...comparisonDetails(a, b).map(r => r.field).filter(p => !['recipe', 'waterPlan', 'grindStart'].includes(p) && !(p === 'timeSec' && changed.has('recipe')))];
}
export function comparePair(grinders: readonly Grinder[], a: JournalEntry, b: JournalEntry) {
  const [older, newer] = byTime(a, b) <= 0 ? [a, b] : [b, a], changed = pairDifferences(grinders, older, newer);
  return { older: older.id, newer: newer.id, changed, confounded: changed.length >= 2, outcomes: outcomes(older, newer), ...disclosure(older, newer) };
}
export type LastVsBest = { last: string; best: string | null; reason: 'noBean' | 'noRated' | 'same' | null; changed?: string[]; confounded?: boolean; outcomes?: Outcome[];
  unknownInputs?: UnknownInput[]; grinderScope?: ReturnType<typeof grinderScope> };
export function lastVsBest(grinders: readonly Grinder[], entries: JournalEntry[], entryId?: string | null): LastVsBest | null {
  const last = entryId ? entries.find(e => e.id === entryId) : sortJournal(entries)[0];
  if (!last) return null;
  if (!last.beanId) return { last: last.id, best: null, reason: 'noBean' };
  const best = bestFor(entries, last.recipeId, last.beanId);
  if (!best) return { last: last.id, best: null, reason: 'noRated' };
  if (best.id === last.id) return { last: last.id, best: best.id, reason: 'same' };
  const changed = pairDifferences(grinders, best, last);
  return { last: last.id, best: best.id, reason: null, changed, confounded: changed.length >= 2, outcomes: outcomes(best, last), ...disclosure(best, last) };
}
export type CompareMode = 'beanAcrossRecipes' | 'recipeAcrossWater' | 'methodAcrossGrind';
type CompareGroup = { key: string; n: number; rated: number; avgRating: number | null; enough: boolean; newest: string; name?: Text | string };
export function groupCompare(grinders: readonly Grinder[], entries: JournalEntry[], mode: CompareMode, arg: string | [string, string]) {
  let pool: JournalEntry[], gs: Group<string>[], skip: Param[], name: ((g: Group<string>) => Text | string) | null = null;
  if (mode === 'beanAcrossRecipes') {
    pool = entries.filter(e => e.beanId === arg);
    gs = groupBy(pool, e => e.recipeId); skip = ['recipe', 'bean', 'tempC', 'ratio', 'dose']; name = g => g.newest.recipeName;
  } else if (mode === 'recipeAcrossWater') {
    pool = entries.filter(e => e.recipeId === arg && e.waterSnapshot);
    gs = groupBy(pool, e => waterKey(e)!); skip = ['recipe', 'water']; name = g => g.newest.waterSnapshot!.name;
  } else {
    const [method, key] = arg as [string, string];
    pool = entries.filter(e => e.method === method && grinderKey(e) === key && stepOf(grinders, e) != null);
    gs = groupBy(pool, e => String(stepOf(grinders, e))); skip = ['grinder', 'grind'];
  }
  const enough = (g: Group<string>) => ratedOf(g.entries).length >= 3;
  if (mode === 'beanAcrossRecipes') gs.sort((a, b) => Number(enough(b)) - Number(enough(a)) || (enough(a) ? avg(b.entries)! - avg(a.entries)! : 0) || b.entries.length - a.entries.length || keyCmp(a.key, b.key));
  else if (mode === 'recipeAcrossWater') { const s = (g: Group<string>) => g.newest.waterSnapshot!.result; gs.sort((a, b) => r1(s(a).gh) - r1(s(b).gh) || r1(s(a).kh) - r1(s(b).kh)); }
  else gs.sort((a, b) => Number(a.key) - Number(b.key));
  const groups: CompareGroup[] = gs.map(g => ({ key: g.key, n: g.entries.length, rated: ratedOf(g.entries).length, avgRating: avg(g.entries), enough: enough(g), newest: g.newest.id, ...(name ? { name: name(g) } : {}) }));
  const shown = groups.length >= 2;
  return { shown, groups, confounders: shown ? confounders(grinders, pool, skip) : [], ...(mode === 'recipeAcrossWater' ? { basis: WATER_BASIS } : {}) };
}

// ---- STATS-005 CSV ----
/** Math.round(x × 10^d) as plain digits with a dot; trailing zeros and a bare dot removed; -0 as 0. */
export function csvNum(x: number, d: number): string {
  const r = Math.round(x * 10 ** d);
  if (r === 0) return '0';
  const digits = String(Math.abs(r)).padStart(d + 1, '0');
  const s = d ? `${digits.slice(0, -d)}.${digits.slice(-d)}`.replace(/0+$/, '').replace(/\.$/, '') : digits;
  return (r < 0 ? '-' : '') + s;
}
/** A text cell: formula guard first, then RFC 4180 quoting; ';' and tab are quoted too, so a ';'-separated reader cannot split a cell into a formula. */
export function csvText(s: string): string {
  const t = /^[=+\-@\t\r]/.test(s) ? "'" + s : s;
  return /[",;\t\r\n]/.test(t) ? `"${t.replace(/"/g, '""')}"` : t;
}
type Cell = string | number | boolean | null | undefined | [number, number];
const cell = (v: Cell) => v == null ? '' : typeof v === 'boolean' ? String(v) : typeof v === 'string' ? csvText(v) : typeof v === 'number' ? csvNum(v, 0) : csvNum(v[0], v[1]);
const n = (x: number | null | undefined, d: number): Cell => (x == null ? null : [x, d]);
const csv = (header: string[], rows: Cell[][]) => '\uFEFF' + [header, ...rows.map(r => r.map(cell))].map(r => r.join(',') + '\r\n').join('');

const JOURNAL_COLUMNS = ['id', 'brewed_at', 'date', 'origin', 'recipe_id', 'recipe_name_pl', 'recipe_name_en', 'method', 'dose_g', 'water_g', 'cup_g', 'ratio', 'temp_c', 'plan_sec', 'actual_sec', 'grinder_id', 'grinder_name', 'grinder_instance_id', 'calibration_rev', 'grind', 'bean_id', 'bean', 'rating', 'taste', 'taste_detail', 'water_profile', 'water_gh', 'water_kh', 'note'];
export function journalCsv(entries: JournalEntry[], tz: string): string {
  return csv(JOURNAL_COLUMNS, chrono(entries).map(e => [e.id, localIso(e.brewedAt, tz), localDate(e.brewedAt, tz), e.origin, e.recipeId, e.recipeName.pl, e.recipeName.en, e.method,
    n(e.dose, 1), n(e.water, 0), n(e.cup, 0), n(e.ratio, 2), n(e.tempC, 1), n(e.timeSec, 0), n(e.actualSec, 0), e.grinderId, e.grinderName, e.grinderInstanceId, n(e.calibrationRev, 0),
    e.grind, e.beanId, e.bean, n(e.rating, 0), e.taste?.length ? e.taste.join(';') : null, e.tasteDetail?.length ? e.tasteDetail.join(';') : null,
    e.waterSnapshot?.name, n(e.waterSnapshot?.result.gh, 1), n(e.waterSnapshot?.result.kh, 1), e.note]));
}
const HISTORY_COLUMNS = ['id', 'date', 'time', 'weekday', 'method', 'recipe_id', 'bean_id', 'dose_g', 'water_g', 'ratio', 'temp_c', 'plan_sec', 'actual_sec', 'delta_sec', 'grinder_id', 'grind_step', 'water_gh', 'water_kh', 'rating', 'cost_estimate', 'currency'];
export function historyCsv(entries: JournalEntry[], beans: readonly Bean[], grinders: readonly Grinder[], tz: string): string {
  const costOf = entryCosts(beans);
  return csv(HISTORY_COLUMNS, chrono(entries).map(e => {
    const d = localDate(e.brewedAt, tz), cost = costOf(e);
    return [e.id, d, localTime(e.brewedAt, tz), weekday(d), e.method, e.recipeId, e.beanId, n(e.dose, 1), n(e.water, 0), n(e.ratio, 2), n(e.tempC, 1), n(e.timeSec, 0), n(e.actualSec, 0),
      n(e.actualSec != null && e.timeSec != null ? e.actualSec - e.timeSec : null, 0), e.grinderId, n(stepOf(grinders, e), 0),
      n(e.waterSnapshot?.result.gh, 1), n(e.waterSnapshot?.result.kh, 1), n(e.rating, 0), n(cost?.amount, 2), cost?.currency];
  }));
}
const BEAN_COLUMNS = ['id', 'name', 'roaster', 'roast', 'origin', 'region', 'producer', 'variety', 'process', 'flavor_notes', 'roasted_on', 'opened_on', 'purchased_on', 'price', 'currency', 'tracked', 'initial_g', 'remaining_g', 'negative', 'brews', 'finished', 'archived'];
export function beansCsv(beans: readonly Bean[], entries: JournalEntry[]): string {
  const ledgers = beanLedgers(entries, beans), counts = new Map<string, number>();
  for (const e of entries) if (e.beanId != null) counts.set(e.beanId, (counts.get(e.beanId) ?? 0) + 1);
  return csv(BEAN_COLUMNS, [...beans].sort((a, b) => keyCmp(a.id, b.id)).map(b => {
    const bag = currentBag(b), ledger = ledgers.get(b.id)!;
    return [b.id, b.name, b.roaster, b.roast, b.origin, b.region, b.producer, b.variety, b.process, b.flavorNotes?.length ? b.flavorNotes.join('; ') : null,
      bag.roastedOn, bag.openedOn, bag.purchasedOn, n(bag.price, 2), bag.currency, ledger.tracked, n(b.stock?.grams, 1), n(ledger.remaining, 1), ledger.tracked ? ledger.negative : null,
      counts.get(b.id) ?? 0, !!b.finished, !!b.archived];
  }));
}
const GRINDER_COLUMNS = ['entry_id', 'date', 'method', 'recipe_id', 'bean_id', 'roast', 'grinder_id', 'grinder_name', 'grinder_instance_id', 'calibration_rev', 'grind', 'step', 'um_estimate', 'dose_g', 'rating', 'actual_sec'];
export function grinderCsv(entries: JournalEntry[], beans: readonly Bean[], grinders: readonly Grinder[], instances: readonly GrinderInstance[], tz: string): string {
  const byId = new Map([...beans].reverse().map(b => [b.id, b]));
  return csv(GRINDER_COLUMNS, chrono(entries.filter(e => (e.grinderId || e.grinderInstanceId) && e.grind?.trim())).map(e => {
    const g = model(grinders, e.grinderId), step = stepOf(grinders, e);
    const inst = e.grinderInstanceId ? instances.find(x => x.id === e.grinderInstanceId) : null, cal = inst ? calibrationOf(inst, e.calibrationRev ?? 1) : null;
    const um = g && step != null ? (cal ? readingUm(g, cal, step)?.um ?? null : umAt(g, step)) : null;
    return [e.id, localDate(e.brewedAt, tz), e.method, e.recipeId, e.beanId, byId.get(e.beanId ?? '')?.roast, e.grinderId, e.grinderName, e.grinderInstanceId, n(e.calibrationRev, 0),
      e.grind, n(step, 0), n(um, 0), n(e.dose, 1), n(e.rating, 0), n(e.actualSec, 0)];
  }));
}
export const csvName = (kind: 'journal' | 'history' | 'beans' | 'grinder-observations', now: number, tz: string) => `dial-${kind}-${localDate(now, tz)}.csv`;

// ---- STATS-006 yearly summary ----
export function yearSummary(entries: JournalEntry[], beans: readonly Bean[], year: number, tz: string, now: number) {
  const today = localDate(now, tz), current = +today.slice(0, 4);
  if (year > current || (year === current && today < `${year}-12-01`)) return { available: false as const, reason: 'early' as const };
  const es = entries.filter(e => localDate(e.brewedAt, tz).startsWith(`${year}-`));
  const months = Array.from({ length: 12 }, (_, i) => `${year}-${String(i + 1).padStart(2, '0')}`).map(month => ({ month, brews: es.filter(e => localDate(e.brewedAt, tz).startsWith(month)).length }));
  const busy = months.filter(m => m.brews).length;
  if (es.length < 30 || busy < 3) return { available: false as const, reason: 'few' as const, brews: es.length, needed: 30, months: busy, monthsNeeded: 3 };
  const o = overview(es, beans, { from: null, to: null }, tz), top = byCount(groupBy(es, e => e.recipeId))[0];
  const days = [...new Set(es.map(e => localDate(e.brewedAt, tz)))].sort();
  return {
    available: true as const, year, brews: es.length, days: days.length, coffeeGrams: o.coffeeGrams,
    beans: new Set(es.filter(e => e.beanId).map(e => e.beanId)).size, recipes: new Set(es.map(e => e.recipeId)).size, methods: o.methods,
    topRecipe: { recipeId: top.key, name: top.newest.recipeName, brews: top.entries.length }, bestBean: o.bestBean, rated: o.rated, avgRating: o.avgRating,
    spend: o.spend, unpriced: o.unpriced, months, first: days[0]
  };
}
export type YearSummary = ReturnType<typeof yearSummary>;
