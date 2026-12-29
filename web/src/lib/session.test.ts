import { describe, expect, it } from 'vitest';
import V from '../../../shared/test-vectors/session.json';
import SD from '../../../shared/test-vectors/search-dial.json';
import { begin, finish, frame, next, pause, planMs, activeMs, overMs, resume, tick, stepTitle, stepTarget, targetText, type Session, type Signal } from './session';
import { normalize, search } from './search';
import { angleFor, pointerAngle, turn, Drag } from './dial';
import { methods, recipes, type Recipe } from './data';

const tos = (xs: { to?: number | null }[]) => xs.map(s => s.to ?? null);
function check(f: ReturnType<typeof frame<any>>, e: Record<string, any>) {
  for (const [k, v] of Object.entries(e)) {
    const got = k === 'currentTo' ? tos((f as any).current) : k === 'nextTo' ? tos((f as any).next) : k === 'terminalTo' ? tos((f as any).terminal)
      : k === 'currentCount' ? (f as any).current.length : k === 'terminalCount' ? (f as any).terminal.length : (f as any)[k];
    expect(got, k).toEqual(v);
  }
}
const asRecipe = (r: any) => ({ ...recipes[0], ...r, steps: r.steps.map((s: any) => ({ text: { pl: '', en: '' }, ...s })) }) as Recipe;

describe('timeline (tools/timer.test.mjs cases)', () => {
  for (const g of V.frames) it.each(g.cases as any[])(`${g.id} at $ms ms`, c => check(frame(g.recipe as any, c.ms), c.expect));
  it('every catalog step starts its own segment or is terminal', () => {
    for (const r of recipes) {
      for (const s of r.steps) {
        const f = frame(r, s.at * 1000);
        if (f.done) expect(f.terminal, r.id).toContain(s);
        else { expect(f.current, r.id).toContain(s); expect(f.duration).toBeGreaterThan(0); expect(f.progress).toBe(0); }
      }
      expect(frame(r, r.timeSec * 1000).done, r.id).toBe(true);
    }
  });
});

describe('session machine with a fake clock', () => {
  it.each(V.sessions)('$id', ({ recipe, events }) => {
    let s: Session | null = null;
    for (const [op, now, e] of events as [string, number, Record<string, any>?][]) {
      let signal: Signal = null;
      if (op === 'start') s = { ...begin(asRecipe(recipe), now, 'x'), journal: {} as any }; // done() fills actualSec
      else if (op === 'pause') s = pause(s!, now);
      else if (op === 'resume') s = resume(s!, now);
      else if (op === 'finish') s = finish(s!, now);
      else if (op === 'next') ({ s, signal } = next(s!, now));
      else ({ s, signal } = tick(s!, now));
      if (!e) continue;
      const f = frame(s!.recipe, planMs(s!, now));
      for (const [k, v] of Object.entries(e)) {
        const got = k === 'plan' ? planMs(s!, now) : k === 'active' ? activeMs(s!, now) : k === 'over' ? overMs(s!, now) : k === 'status' ? s!.status
          : k === 'signal' ? signal : k === 'signaled' ? s!.signaled : k === 'actualSec' ? s!.journal?.actualSec : (f as any)[k];
        expect(got, `${op}@${now} ${k}`).toEqual(v);
      }
    }
  });
  it('start takes a deep snapshot: later catalog edits do not change the plan', () => {
    const r = structuredClone(recipes[0]);
    const s = begin(r, 0, 'x');
    r.steps[0].to = 999;
    expect(s.recipe.steps[0].to).not.toBe(999);
  });
});

describe('step presentation', () => {
  it.each(V.titles)('titles and targets', ({ steps, expect: rows }) => {
    for (const row of rows) {
      const f = frame({ timeSec: (steps as any).at(-1).at, steps: steps as any }, (steps as any)[row.index - 1].at * 1000);
      if (f.done) throw Error('unexpected end');
      expect(stepTitle(steps as any, f.current as any, f.index)).toEqual(row.title);
      const t = stepTarget(steps as any, f.current as any);
      expect(t && { pl: targetText(t, 'pl', 'metric'), en: targetText(t, 'en', 'metric') }).toEqual(row.target);
      expect(t?.delta ?? null).toBe(row.delta);
    }
  });
});

describe('search and dial vectors', () => {
  it.each(SD.normalize)('normalize %s', (a, b) => expect(normalize(a)).toBe(b));
  it.each(SD.search)('search "$query"', (c: any) => {
    const ids = search(c.query, recipes, methods).map(r => r.id);
    if (c.first) expect(ids[0]).toBe(c.first);
    for (const id of c.includes ?? []) expect(ids).toContain(id);
    for (const id of c.excludes ?? []) expect(ids).not.toContain(id);
    if (c.count !== undefined) expect(ids).toHaveLength(c.count);
  });
  it.each(SD.dial.angle)('angle $value in $min..$max', c => expect(angleFor(c.value, c.min, c.max)).toBeCloseTo(c.angle, 6));
  it.each(SD.dial.pointer)('pointer $dx,$dy', c => expect(pointerAngle(c.dx, c.dy)).toBeCloseTo(c.angle, 6));
  it.each(SD.dial.delta)('turn $from → $to', c => expect(turn(c.from, c.to)).toBeCloseTo(c.delta, 6));
  it.each(SD.dial.drag)('$id', c => {
    const d = new Drag(c.base, c.min, c.max, c.step, c.angles[0]);
    let v = c.base;
    for (const a of c.angles.slice(1)) v = d.move(a);
    expect(v).toBeCloseTo(c.expect, 6);
  });
});

import QA from '../../../shared/test-vectors/qa.json';
import { brewCup, kasuya, scaleTo, ratioOf, exceedsCapacity, parseDecimal, validBrew } from './brew';
import { fromGrams, toGrams } from './units';
describe('acceptance B01-B10 (QA.md)', () => {
  it.each(QA.cases as any[])('$id', (c) => {
    const original = recipes.find(r => r.id === c.recipe)!;
    const base = c.kasuya ? kasuya(original, c.kasuya[0], c.kasuya[1], c.kasuya[2]) : original;
    const m = methods.find(x => x.id === base.method)!;
    const res = brewCup(base, c.mode, c.value, ratioOf(base), m.absorption);
    const s = scaleTo(base, res);
    const got: Record<string, unknown> = { water: res.water, dose: res.dose, beverage: res.beverage, tempC: s.tempC, timeSec: s.timeSec,
      ice: s.ice, bypass: s.bypass, targetYield: s.targetYield, capacityWarning: exceedsCapacity(base, res.water),
      targets: s.steps.filter(x => x.to != null).map(x => x.to), ats: s.steps.map(x => x.at) };
    for (const [k, v] of Object.entries(c.expect)) expect(got[k], k).toEqual(v);
  });
  it.each(QA.parse as [string, number | null][])('parse "%s"', (t, v) => expect(parseDecimal(t)).toBe(v));
  it('B09 zero, negative and non-finite values never validate', () => {
    for (const v of QA.invalid) expect(validBrew(Number(v), 16, 2)).toBe(false);
  });
  it('B10 ten g/oz toggles keep the canonical mass', () => {
    let g = 20;
    for (let i = 0; i < 10; i++) g = toGrams(fromGrams(g, 'imperial'), 'imperial');
    expect(g).toBeCloseTo(20, 9);
  });
});

import CAP from '../../../shared/test-vectors/capacity.json';
import { capacityLimit } from './brew';
describe('capacity warning (OXO chamber line)', () => {
  it.each(CAP.cases as any[])('$id', c => {
    const r = { ...recipes[0], maxWater: undefined, bypass: undefined, ice: undefined, ...c.recipeFields } as Recipe;
    expect(capacityLimit(r)).toBe(c.limit);
    expect(exceedsCapacity(r, c.water)).toBe(c.warning);
  });
  it.each(CAP.catalog)('$id', c => expect(exceedsCapacity(recipes.find(r => r.id === c.recipe)!, c.water)).toBe(c.warning));
  it('the limit does not scale with dose', () => {
    const z = recipes.find(r => r.id === 'oxo-zuppa-lunga')!;
    const s = scaleTo(z, brewCup(z, 'dose', 44, ratioOf(z), 1.5));
    expect(capacityLimit(s)).toBe(160);
  });
});

import C from '../../../shared/test-vectors/session-copy.json';
import { stepCopy, nextNote, stepChanges, changeText, incrementText, segmentClock, extraText, type Change } from './session';
import { fmtClock } from './units';
describe('brew screen copy (PL/EN formatter)', () => {
  it.each(C.copy)('$id', c => {
    const step = { text: { pl: c.step.pl, en: c.step.en }, durationSec: (c.step as any).durationSec };
    for (const l of ['pl', 'en'] as const) expect(stepCopy(step, l, c.title, c.hasTarget), l).toEqual(c.expect[l]);
  });
  it.each(C.next)('next: $id', c => {
    const steps = c.steps.map(s => ({ text: s }));
    for (const l of ['pl', 'en'] as const) expect(nextNote(steps, l, c.hasTarget), l).toBe(c.expect[l]);
  });
  it.each(C.screens)('$id at $ms ms', c => {
    const r = recipes.find(x => x.id === c.id)!;
    const f = frame(r, c.ms);
    if (f.done) throw Error('done');
    const title = stepTitle(r.steps, f.current, f.index).pl;
    const t = stepTarget(r.steps, f.current);
    const nt = stepTarget(r.steps, f.next);
    expect({
      step: `${f.index} / ${f.count}`, title, clock: fmtClock(f.elapsed), of: fmtClock(f.duration), target: t && targetText(t, 'pl', 'metric'),
      text: stepCopy(f.current[0], 'pl', title, !!t).text, next: nt ? targetText(nt, 'pl', 'metric') : f.next.map(x => x.text.pl).join(' '), nextNote: nt ? nextNote(f.next, 'pl', true) : ''
    }).toEqual(c.pl);
  });
  it.each(C.changes)('changes: $id', c => {
    const r = recipes.find(x => x.id === c.recipe)!;
    const f = frame(r, c.ms);
    if (f.done) throw Error('done');
    for (const l of ['pl', 'en'] as const) expect({
      current: stepChanges(r.steps, r.tempC, f.current).map(x => changeText(x, l, 'metric')),
      next: stepChanges(r.steps, r.tempC, f.next).map(x => changeText(x, l, 'metric'))
    }, l).toEqual(c.expect[l]);
  });
  it.each(C.changeImperial)('change: $id', c => {
    for (const l of ['pl', 'en'] as const) expect(changeText(c.change as Change, l, 'imperial'), l).toBe(c.expect[l]);
  });
  it.each(C.increment)('increment: $id', c => {
    for (const l of ['pl', 'en'] as const) expect(incrementText(c.delta, l, 'metric'), l).toBe(c.expect[l]);
  });
  it.each(C.clock)('clock: $id', c => expect(segmentClock(c, c.pour)).toEqual(c.expect));
  it.each(C.extra)('extra: $id', c => {
    for (const l of ['pl', 'en'] as const) expect(extraText(c.recipe, l, 'metric'), l).toBe(c.expect[l]);
  });
});

import G from '../../../shared/test-vectors/gear-order.json';
import { orderGear, moveGear } from './gear';
describe('gear order', () => {
  it.each(G.order)('$id', c => {
    const hidden = c.hidden as string[];
    const out = orderGear(methods, c.order as string[] | null).filter(m => !hidden.includes(m.id)).map(m => m.id);
    expect(out.slice(0, c.expectStart.length)).toEqual(c.expectStart);
    expect(out.length).toBe(methods.length - hidden.length);
    expect(new Set(out).size).toBe(out.length);
  });
  it.each(G.move)('move $id', c => expect(moveGear(c.ids, c.move, c.by as -1 | 1)).toEqual(c.expect));
});


it.each(V.clocks)('formats $ms milliseconds without wrapping at 24 hours', c => expect(fmtClock(c.ms)).toBe(c.text));
