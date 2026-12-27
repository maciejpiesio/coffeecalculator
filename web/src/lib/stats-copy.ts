// Display helpers for the statistics screen: UI rounding (grams 0.1, money 2, ratings 1, shares %, seconds whole) and chart slots.
import type { Lang } from './data';
import { addDays, type Granularity } from './stats';

const locale = (l: Lang) => (l === 'pl' ? 'pl-PL' : 'en-GB');
export const fixed = (l: Lang, x: number, d: number) => x.toLocaleString(locale(l), { minimumFractionDigits: d, maximumFractionDigits: d, useGrouping: false });
export const rating1 = (l: Lang, x: number) => fixed(l, Math.round(x * 10) / 10, 1);
export const grams1 = (l: Lang, x: number) => `${(Math.round(x * 10) / 10).toLocaleString(locale(l), { maximumFractionDigits: 1 })} g`;
export const money2 = (l: Lang, x: number) => fixed(l, Math.round(x * 100) / 100, 2);
export const percent = (x: number) => `${Math.round(x * 100)} %`;
export const secs = (x: number) => `${Math.round(x)} s`;
/** A local YYYY-MM-DD shown as a short date (month buckets as month and year). */
export function dateLabel(l: Lang, d: string, g: Granularity = 'day'): string {
  const t = new Date(Date.UTC(+d.slice(0, 4), +d.slice(5, 7) - 1, +d.slice(8, 10)));
  return t.toLocaleDateString(locale(l), g === 'month' ? { month: 'short', year: 'numeric', timeZone: 'UTC' } : { day: 'numeric', month: 'short', timeZone: 'UTC' });
}
const nextStart = (d: string, g: Granularity) => {
  if (g === 'day') return addDays(d, 1);
  if (g === 'week') return addDays(d, 7);
  const y = +d.slice(0, 4), m = +d.slice(5, 7);
  return m === 12 ? `${y + 1}-01-01` : `${y}-${String(m + 1).padStart(2, '0')}-01`;
};
/** Every bucket start from the first to the last listed one; an empty bucket is null (a gap, never zero). */
export function slots<T extends { start: string }>(buckets: T[], g: Granularity, value: (b: T) => number): (number | null)[] {
  if (!buckets.length) return [];
  const by = new Map(buckets.map(b => [b.start, value(b)])), out: (number | null)[] = [];
  for (let d = buckets[0].start; d <= buckets.at(-1)!.start; d = nextStart(d, g)) out.push(by.get(d) ?? null);
  return out;
}
