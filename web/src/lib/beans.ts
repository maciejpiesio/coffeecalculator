// Beans (spec docs/superpowers/specs/2026-12-27-beans-inventory.md): profile, inventory ledger, statistics, file merge.
// The Kotlin copy is domain/Beans.kt; both pass shared/test-vectors/bean-*.json.
import schema from '../../../shared/schema/bean.schema.json';
import { sortJournal, type JournalEntry } from './journal';

export type BeanImage = { id: string; type: 'image/jpeg' | 'image/png' | 'image/webp'; bytes: number; width?: number | null; height?: number | null };
type At = { id: string; at: number };
export type AdjustEvent = At & { kind: 'adjust'; grams: number; note?: string | null };
export type WasteEvent = At & { kind: 'waste'; grams: number; note?: string | null };
export type BagEvent = At & { kind: 'bag'; grams: number; roastedOn?: string | null; purchasedOn?: string | null; openedOn?: string | null; price?: number | null; currency?: string | null };
export type SkipEvent = At & { kind: 'skip'; entryId: string };
export type UndoEvent = At & { kind: 'undo'; target: string };
export type StockEvent = AdjustEvent | WasteEvent | BagEvent | SkipEvent | UndoEvent;
export type Stock = { since: number; grams: number; events: StockEvent[] };
export type Bean = {
  id: string; name: string; roaster?: string | null; roast?: 'light' | 'medium' | 'dark' | null;
  roastedOn?: string | null; origin?: string | null; region?: string | null; producer?: string | null; variety?: string | null;
  process?: string | null; flavorNotes?: string[] | null; notes?: string | null; purchasedOn?: string | null; openedOn?: string | null;
  price?: number | null; currency?: string | null; image?: BeanImage | null; stock?: Stock | null;
  finished?: boolean | null; archived?: boolean | null;
};

const keys = Object.keys(schema.properties);
const IMAGE_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
/** The largest image an import accepts (lead decision): 1 MiB decoded. */
export const MAX_IMAGE_BYTES = 1048576;
const str = (v: any) => v == null || typeof v === 'string';
const num = (v: any) => typeof v === 'number' && Number.isFinite(v);
const int = (v: any, min: number) => Number.isInteger(v) && v >= min;
const id = (v: any) => typeof v === 'string' && v.length > 0;
const date = (v: any) => v == null || typeof v === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(v);
const price = (v: any) => v == null || num(v) && v >= 0;
const currency = (v: any) => v == null || typeof v === 'string' && /^[A-Z]{3}$/.test(v);
const only = (o: any, allowed: string[]) => !!o && typeof o === 'object' && !Array.isArray(o) && Object.keys(o).every(k => allowed.includes(k));
const EVENT_KEYS: Record<string, string[]> = {
  adjust: ['id', 'at', 'kind', 'grams', 'note'], waste: ['id', 'at', 'kind', 'grams', 'note'],
  bag: ['id', 'at', 'kind', 'grams', 'roastedOn', 'purchasedOn', 'openedOn', 'price', 'currency'],
  skip: ['id', 'at', 'kind', 'entryId'], undo: ['id', 'at', 'kind', 'target']
};
function validEvent(e: any): e is StockEvent {
  if (!e || !EVENT_KEYS[e.kind] || !only(e, EVENT_KEYS[e.kind]) || !id(e.id) || !int(e.at, 0)) return false;
  switch (e.kind) {
    case 'adjust': return num(e.grams) && e.grams !== 0 && str(e.note);
    case 'waste': return num(e.grams) && e.grams > 0 && str(e.note);
    case 'bag': return num(e.grams) && e.grams > 0 && date(e.roastedOn) && date(e.purchasedOn) && date(e.openedOn) && price(e.price) && currency(e.currency);
    case 'skip': return id(e.entryId);
    default: return id(e.target) && e.target !== e.id;
  }
}
const validImage = (i: any) => only(i, ['id', 'type', 'bytes', 'width', 'height']) && id(i.id) && IMAGE_TYPES.includes(i.type) && int(i.bytes, 1) &&
  (i.width == null || int(i.width, 1)) && (i.height == null || int(i.height, 1));
const validStock = (s: any) => only(s, ['since', 'grams', 'events']) && int(s.since, 0) && num(s.grams) && s.grams > 0 && Array.isArray(s.events) &&
  s.events.every(validEvent) && new Set(s.events.map((e: StockEvent) => e.id)).size === s.events.length;

/** The schema plus the rules it cannot state: unique event ids, adjust ≠ 0 g, an undo never targets itself. */
export function validBean(b: any): b is Bean {
  return only(b, keys) && id(b.id) && typeof b.name === 'string' && b.name.length > 0 &&
    [b.roaster, b.origin, b.region, b.producer, b.variety, b.process, b.notes].every(str) &&
    (b.roast == null || ['light', 'medium', 'dark'].includes(b.roast)) &&
    [b.roastedOn, b.purchasedOn, b.openedOn].every(date) && price(b.price) && currency(b.currency) &&
    (b.flavorNotes == null || Array.isArray(b.flavorNotes) && b.flavorNotes.every((t: any) => typeof t === 'string' && t.length > 0)) &&
    (b.image == null || validImage(b.image)) && (b.stock == null || validStock(b.stock)) &&
    (b.finished == null || typeof b.finished === 'boolean') && (b.archived == null || typeof b.archived === 'boolean');
}
/** Drops null and unknown top-level fields; nested objects stay as they are (an unknown field there refuses the bean). */
export function normalizeBean(value: unknown): unknown {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? Object.fromEntries(Object.entries(value).filter(([k, v]) => keys.includes(k) && v != null)) : value;
}

// ---- BEAN-002 ledger ----
const tenths = (g: number) => Math.round(g * 10);
const grams = (t: number) => (t === 0 ? 0 : t / 10);
const byAt = (a: At, b: At) => a.at - b.at || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0);
const firstById = (entries: JournalEntry[]) => { const seen = new Set<string>(); return entries.filter(e => !seen.has(e.id) && !!seen.add(e.id)); };
/** Ids of events cancelled by an undo; an undo of an undo or of an unknown id has no effect. */
function undoneIds(events: StockEvent[]): Set<string> {
  const kinds = new Map(events.map(e => [e.id, e.kind]));
  return new Set(events.filter((e): e is UndoEvent => e.kind === 'undo' && !!kinds.get(e.target) && kinds.get(e.target) !== 'undo').map(e => e.target));
}
/** The active (not undone, not undo) events, by at then id. */
export function activeEvents(bean: Bean): StockEvent[] {
  const events = bean.stock?.events ?? [], undone = undoneIds(events);
  return events.filter(e => e.kind !== 'undo' && !undone.has(e.id)).sort(byAt);
}
export type Ledger = { tracked: boolean; remaining: number | null; negative: boolean; used: number; counted: string[]; skipped: string[]; undone: string[] };
export function beanLedger(bean: Bean, entries: JournalEntry[]): Ledger {
  const stock = bean.stock;
  if (!stock) return { tracked: false, remaining: null, negative: false, used: 0, counted: [], skipped: [], undone: [] };
  const undone = undoneIds(stock.events), active = activeEvents(bean);
  const skips = new Set(active.filter((e): e is SkipEvent => e.kind === 'skip').map(e => e.entryId));
  const mine = sortJournal(firstById(entries).filter(e => e.beanId === bean.id && e.brewedAt >= stock.since));
  const counted = mine.filter(e => !skips.has(e.id)), skipped = mine.filter(e => skips.has(e.id));
  let total = tenths(stock.grams);
  for (const e of active) if (e.kind === 'bag' || e.kind === 'adjust') total += tenths(e.grams); else if (e.kind === 'waste') total -= tenths(e.grams);
  const used = counted.reduce((s, e) => s + tenths(e.dose), 0);
  const remaining = grams(total - used);
  return { tracked: true, remaining, negative: remaining < 0, used: grams(used), counted: counted.map(e => e.id), skipped: skipped.map(e => e.id), undone: [...undone].sort() };
}
/** Group after deduplication: the first occurrence of an entry id wins even across beans. */
export function beanLedgers(entries: JournalEntry[], beans: readonly Bean[]): Map<string, Ledger> {
  const groups = new Map<string, JournalEntry[]>();
  for (const e of firstById(entries)) {
    if (e.beanId == null) continue;
    const group = groups.get(e.beanId);
    if (group) group.push(e); else groups.set(e.beanId, [e]);
  }
  return new Map(beans.map(b => [b.id, beanLedger(b, groups.get(b.id) ?? [])]));
}
/** The ledger as it will be once draft is saved (the journal form's warning before Save). */
export function remainingAfter(bean: Bean, entries: JournalEntry[], draft: JournalEntry): Ledger {
  return beanLedger(bean, [draft, ...entries.filter(e => e.id !== draft.id)]);
}

// ---- BEAN-003 statistics ----
export type Bag = { grams: number | null; roastedOn?: string | null; openedOn?: string | null; purchasedOn?: string | null; price?: number | null; currency?: string | null; eventId: string | null };
/** The newest active bag event, else the first bag; a bag event never borrows the first bag's values. */
export function currentBag(bean: Bean): Bag {
  const bag = activeEvents(bean).filter((e): e is BagEvent => e.kind === 'bag').at(-1);
  return bag ? { grams: bag.grams, roastedOn: bag.roastedOn, openedOn: bag.openedOn, purchasedOn: bag.purchasedOn, price: bag.price, currency: bag.currency, eventId: bag.id }
    : { grams: bean.stock?.grams ?? null, roastedOn: bean.roastedOn, openedOn: bean.openedOn, purchasedOn: bean.purchasedOn, price: bean.price, currency: bean.currency, eventId: null };
}
/** Whole days from a YYYY-MM-DD date to today; null when absent or not a real calendar date. */
export function daysBetween(from: string | null | undefined, today: string): number | null {
  const day = (s: string | null | undefined) => {
    const m = s ? /^(\d{4})-(\d{2})-(\d{2})$/.exec(s) : null;
    if (!m) return null;
    const t = Date.UTC(+m[1], +m[2] - 1, +m[3]);
    return new Date(t).toISOString().slice(0, 10) === s ? t / 86400000 : null;
  };
  const a = day(from), b = day(today);
  return a == null || b == null ? null : b - a;
}
export type BeanStats = {
  remaining: number | null; negative: boolean; avgDose: number | null; brewsLeft: number | null;
  daysSinceRoast: number | null; daysSinceOpening: number | null; brews: number; rated: number; avgRating: number | null;
  best: { entryId: string; recipeId: string; rating: number } | null;
  bestGrind: { entryId: string; grinderId: string | null; grind: string; rating: number } | null;
  costPerGram: number | null; costPerBrew: number | null; currency: string | null;
};
export function beanStats(bean: Bean, entries: JournalEntry[], today: string): BeanStats {
  const ledger = beanLedger(bean, entries);
  const list = firstById(entries);
  const byId = new Map(list.map(e => [e.id, e]));
  const recent = ledger.counted.slice(0, 5).map(id => tenths(byId.get(id)!.dose));
  // A rounded average of 0 (imported doses below 0.05 g) gives no estimate instead of Infinity.
  const avgTenths = recent.length ? Math.round(recent.reduce((s, t) => s + t, 0) / recent.length) || null : null;
  const avgDose = avgTenths == null ? null : avgTenths / 10;
  const brewsLeft = ledger.remaining == null || avgTenths == null ? null : ledger.remaining <= 0 ? 0 : Math.floor(tenths(ledger.remaining) / avgTenths);
  const bag = currentBag(bean);
  const mine = sortJournal(list.filter(e => e.beanId === bean.id));
  const rated = mine.filter(e => e.rating != null);
  const top = (xs: JournalEntry[]) => xs.reduce<JournalEntry | null>((b, e) => (!b || e.rating! > b.rating! ? e : b), null);
  const best = top(rated), grind = top(rated.filter(e => !!e.grind?.trim()));
  const costPerGram = bag.price != null && bag.grams != null ? bag.price / bag.grams : null;
  return {
    remaining: ledger.remaining, negative: ledger.negative, avgDose, brewsLeft,
    daysSinceRoast: daysBetween(bag.roastedOn, today), daysSinceOpening: daysBetween(bag.openedOn, today),
    brews: mine.length, rated: rated.length, avgRating: rated.length ? rated.reduce((s, e) => s + e.rating!, 0) / rated.length : null,
    best: best && { entryId: best.id, recipeId: best.recipeId, rating: best.rating! },
    bestGrind: grind && { entryId: grind.id, grinderId: grind.grinderId ?? null, grind: grind.grind!, rating: grind.rating! },
    costPerGram, costPerBrew: costPerGram != null && avgDose != null ? costPerGram * avgDose : null,
    currency: bag.price != null ? bag.currency ?? null : null
  };
}

// ---- BEAN-005 export and import ----
export type ImageItem = { id: string; type: string; bytes: number; data: string };
export type FileImages = { included: boolean; items?: ImageItem[] } | null | undefined;
/** Characters an image adds to the file in base64. */
export const base64Length = (bytes: number) => 4 * Math.ceil(bytes / 3);
export function decodeBase64(data: string): Uint8Array | null {
  if (typeof data !== 'string' || !/^[A-Za-z0-9+/]*={0,2}$/.test(data) || data.length % 4) return null;
  try { return Uint8Array.from(atob(data), c => c.charCodeAt(0)); } catch { return null; }
}
export function encodeBase64(bytes: Uint8Array): string {
  let s = '';
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(s);
}
/** The file item for a bean image, when it matches the metadata, decodes to exactly its bytes and fits 1 MiB. */
export function matchingImage(image: BeanImage, images: FileImages): Uint8Array | null {
  if (!images?.included || !Array.isArray(images.items) || image.bytes > MAX_IMAGE_BYTES) return null;
  const item = images.items.find(i => i && i.id === image.id);
  if (!item || item.type !== image.type || item.bytes !== image.bytes) return null;
  const data = decodeBase64(item.data);
  return data && data.length === image.bytes ? data : null;
}
export type BeanMerge = { beans: Bean[]; added: number; rejected: number; eventsAdded: number; imagesMissing: number; imagesAdded: string[] };
/**
 * New ids are added (image kept when stored here or included and intact, else dropped and counted); an existing id keeps
 * its profile and image and only unions ledger events by id (the existing event wins). Nothing is deleted.
 */
export function mergeBeans(existing: Bean[], imported: unknown[], images: FileImages = null, localImages: string[] = []): BeanMerge {
  const beans = new Map(existing.map(b => [b.id, b]));
  let added = 0, rejected = 0, eventsAdded = 0, imagesMissing = 0;
  const imagesAdded: string[] = [];
  for (const raw of imported) {
    const bean = normalizeBean(raw);
    if (!validBean(bean)) { rejected++; continue; }
    const cur = beans.get(bean.id);
    if (!cur) {
      let next = bean;
      if (bean.image && !localImages.includes(bean.image.id)) {
        if (matchingImage(bean.image, images)) imagesAdded.push(bean.image.id);
        else { const { image: _, ...rest } = bean; next = rest; imagesMissing++; }
      }
      beans.set(bean.id, next); added++;
      continue;
    }
    if (!bean.stock) continue;
    if (!cur.stock) { beans.set(cur.id, { ...cur, stock: bean.stock }); eventsAdded += bean.stock.events.length; continue; }
    const have = new Set(cur.stock.events.map(e => e.id));
    const extra = bean.stock.events.filter(e => !have.has(e.id));
    if (extra.length) { beans.set(cur.id, { ...cur, stock: { ...cur.stock, events: [...cur.stock.events, ...extra] } }); eventsAdded += extra.length; }
  }
  return { beans: [...beans.values()], added, rejected, eventsAdded, imagesMissing, imagesAdded };
}

// ---- event helpers for the UI ----
export const eventId = () => 'ev-' + crypto.randomUUID();
/** "Set remaining to X" as an adjust event; null when X is already the remaining weight. */
export function setRemaining(bean: Bean, entries: JournalEntry[], to: number, at: number): AdjustEvent | null {
  const left = beanLedger(bean, entries).remaining;
  if (left == null) return null;
  const delta = grams(tenths(to) - tenths(left));
  return delta === 0 ? null : { id: eventId(), at, kind: 'adjust', grams: delta };
}
/** Drops null fields of a stock event; unlike normalizeBean it keeps the event's own keys. */
export function normalizeEvent<E extends StockEvent>(e: E): E {
  return Object.fromEntries(Object.entries(e).filter(([, v]) => v != null)) as E;
}
export type StockInput = { grams: number; note?: string | null; roastedOn?: string | null; purchasedOn?: string | null; openedOn?: string | null; price?: number | null; currency?: string | null };
/** The events (and, for Track, the stock patch) one stock action records; null when there is nothing to record. */
export function stockAction(mode: 'bag' | 'set' | 'waste' | 'track', bean: Bean, entries: JournalEntry[], v: StockInput, at: number): { events: StockEvent[]; patch: Partial<Bean> } | null {
  if (mode === 'track') return { events: [], patch: { stock: { since: at, grams: v.grams, events: [] } } };
  if (mode === 'waste') return { events: [normalizeEvent({ id: eventId(), at, kind: 'waste', grams: v.grams, note: v.note })], patch: {} };
  if (mode === 'bag') return { events: [normalizeEvent({ id: eventId(), at, kind: 'bag', grams: v.grams, roastedOn: v.roastedOn, purchasedOn: v.purchasedOn, openedOn: v.openedOn, price: v.price, currency: v.price == null ? null : v.currency })], patch: {} };
  const e = setRemaining(bean, entries, v.grams, at);
  return e ? { events: [e], patch: {} } : null;
}
/** A bag event is never edited in place: a changed bag is an undo plus a new bag event; none when nothing changed. */
export function bagCorrection(bag: BagEvent, v: StockInput, at: number): StockEvent[] {
  const was = { grams: bag.grams, roastedOn: bag.roastedOn ?? null, purchasedOn: bag.purchasedOn ?? null, openedOn: bag.openedOn ?? null, price: bag.price ?? null, currency: bag.price == null ? null : bag.currency ?? null };
  const now = { grams: v.grams, roastedOn: v.roastedOn ?? null, purchasedOn: v.purchasedOn ?? null, openedOn: v.openedOn ?? null, price: v.price ?? null, currency: v.price == null ? null : v.currency ?? null };
  if (JSON.stringify(was) === JSON.stringify(now)) return [];
  return [{ id: eventId(), at, kind: 'undo', target: bag.id }, normalizeEvent({ id: eventId(), at, kind: 'bag', ...now })];
}
/** Adds events to the ledger; a bag clears finished and archived. */
export function withEvents(bean: Bean, events: StockEvent[]): Bean {
  if (!bean.stock) return bean;
  const bag = events.some(e => e.kind === 'bag');
  const next: Bean = { ...bean, stock: { ...bean.stock, events: [...bean.stock.events, ...events] } };
  if (bag) { delete next.finished; delete next.archived; }
  return next;
}
/** The local calendar date YYYY-MM-DD. */
export const localDay = (d = new Date()) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
