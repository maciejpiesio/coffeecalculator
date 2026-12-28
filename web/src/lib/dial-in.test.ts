// 1.17.0 dial-in engine vectors (spec docs/superpowers/specs/2026-12-29-dial-in-engine.md). Android: DialInTest.kt.
import { describe, expect, it } from 'vitest';
import { existsSync, readFileSync } from 'node:fs';
import strategy from '../../../shared/test-vectors/dial-in-strategy.json';
import taste from '../../../shared/test-vectors/taste-model.json';
import context from '../../../shared/test-vectors/dial-in-context.json';
import decision from '../../../shared/test-vectors/dial-in-decision.json';
import status from '../../../shared/test-vectors/recommendation-status.json';
import copy from '../../../shared/test-vectors/dial-in-copy.json';
import comparisonV from '../../../shared/test-vectors/comparison.json';
import rules from '../../../shared/data/dial-in-rules.json';
import { beanAge, cardRecommendation, comparable, currentRecommendation, revertTarget, withEvent, grindNotch, nextChange, observations, recommend, recommendationStatus, strategyFor, tasteModel, timeSignal, type Recommendation } from './insight';
import { actionLabel, recommendationActions, recommendationText, revertGoneText } from './insight-copy';
import { validEntry, validRecommendation, type JournalEntry } from './journal';
import type { Recipe } from './data';
import type { Units } from './units';
// comparison.json input: its case overlaid on base (objects merge, arrays and null replace), as comparison.test.ts reads it.
const overlay = (a: any, b: any): any => b && typeof b === 'object' && !Array.isArray(b)
  ? Object.fromEntries(Object.keys({ ...a, ...b }).map(k => [k, k in b ? overlay(a?.[k], b[k]) : structuredClone(a[k])])) : structuredClone(b);
const comparisonInput = (id: string) => overlay(comparisonV.base, (comparisonV.cases as any[]).find(c => c.id === id)!.input);

// Numbers within 1e-9, everything else exactly.
const close = (a: unknown, b: unknown): boolean => typeof a === 'number' && typeof b === 'number' ? Math.abs(a - b) <= 1e-9
  : Array.isArray(a) && Array.isArray(b) ? a.length === b.length && a.every((x, i) => close(x, b[i]))
  : a && b && typeof a === 'object' && typeof b === 'object' ? Object.keys({ ...a, ...b }).every(k => close((a as any)[k], (b as any)[k])) : a === b;
const near = (actual: unknown, expected: unknown) => { if (!close(actual, expected)) expect(actual).toEqual(expected); };

describe('strategyFor', () => {
  for (const v of strategy.cases) it(v.name, () => expect(strategyFor(v.method, v.bypass, v.ice)).toEqual(v.expected));
});
describe('tasteModel', () => {
  for (const v of taste.cases) it(v.name, () => expect(tasteModel(v.taste, v.tasteDetail)).toEqual(v.expected));
});
describe('context', () => {
  for (const v of context.timeSignal) it(`timeSignal: ${v.name}`, () => expect(timeSignal(v, strategyFor(v.method, null, null))).toEqual(v.expected));
  for (const v of context.beanAge) it(`beanAge: ${v.name}`, () => expect(beanAge(v.brewedAt, v.roastedOn)).toEqual(v.expected));
  for (const v of context.comparable) it(`comparable: ${v.name}`, () => expect(comparable(v.a as JournalEntry, v.b as JournalEntry)).toEqual(v.expected));
  for (const v of context.grindNotch) it(`grindNotch: ${v.name}`, () => expect(grindNotch(v.entry as JournalEntry)).toBe(v.expected));
  for (const v of context.observations) it(`observations: ${v.name}`, () => expect(observations(v.entry as JournalEntry, v.bean)).toEqual(v.expected));
});
describe('recommend', () => {
  for (const v of decision.cases) it.skipIf('pending' in v && v.pending === true)(v.name, () => {
    const c = v as typeof v & { recipe?: Recipe; bean?: { id: string } };
    const rec = recommend(c.entry as JournalEntry, c.history as JournalEntry[], c.recipe ?? null, { bean: c.bean ?? null });
    near(rec, c.expected);
    expect(rec.rule).toBe(c.rule);
    // nextChange is the change of the record without a bean context.
    const plain = recommend(c.entry as JournalEntry, c.history as JournalEntry[], c.recipe ?? null, null);
    expect(nextChange(c.entry as JournalEntry, c.history as JournalEntry[], c.recipe ?? null)).toEqual({ kind: plain.kind, delta: plain.delta, reason: plain.reason, ...(plain.rating != null ? { rating: plain.rating } : {}) });
    // Every fixture is a valid entry, and the record with an event is a valid stored journal field.
    expect(validEntry(c.entry)).toBe(true);
    expect(validEntry({ ...c.entry, recommendation: { ...rec, events: [{ status: 'dismissed', at: 1 }] } })).toBe(true);
  });
  it('a malformed or foreign record rejects the entry', () => {
    const c = decision.cases[0], rec = c.expected as unknown as Recommendation;
    expect(validEntry({ ...c.entry, recommendation: { ...rec, kind: 'louder' } })).toBe(false);
    expect(validEntry({ ...c.entry, recommendation: { ...rec, from: 'journal-y', id: 'rec-journal-y' } })).toBe(false);
    expect(validEntry({ ...c.entry, recommendation: null, tasteDetail: ['sweet', 'clean'] })).toBe(true);
    expect(validEntry({ ...c.entry, tasteDetail: ['sour'] })).toBe(false);
  });
});
describe('card and action agree', () => {
  it('"Brew with this" uses the stored record the card shows, never a recomputed one', () => {
    const c = decision.cases[0], entry = c.entry as JournalEntry, history = c.history as JournalEntry[];
    const fresh = recommend(entry, history, null, null);
    // An accepted record whose inputs still hold, but whose context (bean, history) would now give another change.
    const stored = { ...withEvent(entry, fresh, { status: 'accepted', at: 5 }), kind: 'ratio', delta: 1 } as Recommendation;
    const shown = cardRecommendation({ ...entry, recommendation: stored }, history, null, null);
    expect(shown).toBe(stored);
    expect(shown.kind).not.toBe(fresh.kind);
  });
  it('a revert acts only while its target brew exists and can be repeated', () => {
    // The revert record of comparison.json l2-revert (its copy case in dial-in-copy.json).
    const v = comparisonInput('l2-revert'), history = v.history as JournalEntry[];
    const rec = recommend(v.entry, history, null, null);
    expect(rec.kind).toBe('revert');
    const target = history.find(e => e.id === rec.revertTo)!;
    expect(revertTarget(rec, history, true)).toBe(target);
    expect(revertTarget(rec, history.filter(e => e.id !== target.id), true)).toBeNull();
    const plain = history.map(e => e.id === target.id ? { ...e, brewSnapshot: undefined } : e);
    expect(revertTarget(rec, plain, false)).toBeNull();
    const fixed = decision.cases[0].expected as unknown as Recommendation;
    expect(revertTarget(fixed, history, true)).toBeNull();
  });
  it('button and disabled-reason text match the copy table', () => {
    for (const l of ['pl', 'en'] as const) {
      const t = copy.labels[l], rev = { kind: 'revert' } as Recommendation, grind = { kind: 'grind' } as Recommendation;
      expect(actionLabel('brewWith', grind, l)).toBe(t.brewWith);
      expect(actionLabel('brewWith', rev, l)).toBe(t.brewWithRevert);
      for (const a of ['repeat', 'edit', 'explain', 'dismiss'] as const) expect(actionLabel(a, grind, l)).toBe(t[a]);
      expect(revertGoneText(l)).toBe(t.revertGone);
    }
  });
});
describe('recommendationStatus', () => {
  for (const v of status.cases) it(v.name, () => expect(recommendationStatus(v.record as unknown as Recommendation, v.entries as JournalEntry[])).toEqual(v.expected));
});
describe('stored record', () => {
  const c = decision.cases[0], entry = c.entry as JournalEntry, fresh = c.expected as unknown as Recommendation;
  it('events append to the stored record while its inputs hold', () => {
    const stored = withEvent(entry, fresh, { status: 'accepted', at: 5 });
    const twice = withEvent({ ...entry, recommendation: stored }, fresh, { status: 'dismissed', at: 6 });
    expect(twice.events).toEqual([{ status: 'accepted', at: 5 }, { status: 'dismissed', at: 6 }]);
    expect(currentRecommendation({ ...entry, recommendation: twice }, fresh)).toBe(twice);
  });
  it('an edited taste starts a fresh record', () => {
    const stored = withEvent(entry, fresh, { status: 'dismissed', at: 5 });
    const edited = { ...entry, taste: ['bitter'] as JournalEntry['taste'], recommendation: stored };
    const next = recommend(edited, [], null, null);
    expect(currentRecommendation(edited, next)).toBe(next);
    expect(withEvent(edited, next, { status: 'accepted', at: 7 }).events).toEqual([{ status: 'accepted', at: 7 }]);
  });
});
describe('copy', () => {
  for (const v of copy.cases) it(v.name, () => {
    const rec = v.record as unknown as Recommendation;
    // A case names its decision case or comparison case, or (for paths neither reaches) carries a valid record of its own.
    if (v.decision) expect(rec).toEqual(decision.cases.find(d => d.name === v.decision)!.expected);
    else if (v.comparison) { const i = comparisonInput(v.comparison); expect(rec).toEqual(recommend(i.entry, i.history, i.recipe ?? null, null)); }
    else expect(validRecommendation(rec, rec.from)).toBe(true);
    expect(recommendationText(rec, 'pl', v.units as Units)).toEqual(v.pl);
    expect(recommendationText(rec, 'en', v.units as Units)).toEqual(v.en);
    expect(recommendationActions(rec, v.recipeExists)).toEqual(v.actions);
  });
  it('every reason and ask has its copy in both languages', async () => {
    const { REASON_COPY, ASK_COPY, TASTE_COPY } = await import('./insight-copy');
    expect(REASON_COPY).toEqual(copy.reasons);
    expect(ASK_COPY).toEqual(copy.asks);
    expect(TASTE_COPY).toEqual(copy.taste);
  });
});
describe('knowledge base', () => {
  const ids = new Set(rules.rules.map(r => r.id));
  it('every rule has its rationale in both languages', () => {
    for (const r of rules.rules) for (const l of ['pl', 'en'] as const) expect(r.rationale[l].length, r.id).toBeGreaterThan(0);
  });
  it('every decision cites a listed rule', () => {
    for (const v of decision.cases) expect(ids.has(v.rule), v.name).toBe(true);
  });
  it('every listed vector exists', () => {
    for (const r of rules.rules) for (const ref of r.vectors) {
      const [file, name] = ref.split('#');
      const url = new URL('../../../shared/test-vectors/' + file, import.meta.url);
      expect(existsSync(url), ref).toBe(true);
      if (!name) continue;
      const data = JSON.parse(readFileSync(url, 'utf8'));
      const found = Object.values(data).some(v => Array.isArray(v) && v.some(c => c?.name === name)) || Array.isArray(data[name]);
      expect(found, ref).toBe(true);
    }
  });
});
