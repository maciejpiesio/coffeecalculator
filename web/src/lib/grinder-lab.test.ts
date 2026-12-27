// Grinder Lab shared vectors (1.16.0): grinder-model.json, grinder-calibration.json, grinder-observed.json, grinder-convert.json.
import { describe, expect, it } from 'vitest';
import model from '../../../shared/test-vectors/grinder-model.json';
import cal from '../../../shared/test-vectors/grinder-calibration.json';
import observed from '../../../shared/test-vectors/grinder-observed.json';
import convert from '../../../shared/test-vectors/grinder-convert.json';
import type { Grinder } from './data';
import {
  archive, canon, carry, confidence, convertGrind, edit, grinderErrors, instanceErrors, journalGrinder, label, maxStep, mechanism, mergeGrinderInstances,
  observedRange, ownedIds, parseSetting, readingFor, readingUm, recalibrate, stepFor, umAt, type GrinderInstance
} from './grinder';

const near = (a: number | null | undefined, b: number | null | undefined) => {
  if (b == null) return expect(a ?? null).toBeNull();
  expect(Math.abs(a! - b)).toBeLessThanOrEqual(5e-4);
};
const by = <T extends { id: string }>(list: T[]) => (id: string) => list.find(x => x.id === id)!;

describe('grinder-model.json', () => {
  const g = by(model.grinders as Grinder[]);
  it.each(model.label)('label $grinder $step → $label', v => expect(label(g(v.grinder), v.step)).toBe(v.label));
  it.each(model.parse)('parse $grinder "$text" → $step', v => expect(parseSetting(g(v.grinder), v.text)).toBe(v.step));
  it.each(model.um)('um $grinder $step', v => near(umAt(g(v.grinder), v.step), v.um));
  it.each(model.step)('step $grinder $um µm', v => expect(stepFor(g(v.grinder), v.um)).toEqual({ step: v.step, clamped: v.clamped }));
  it.each(model.range)('range $grinder', v => {
    expect(mechanism(g(v.grinder))).toBe(v.mechanism);
    expect(maxStep(g(v.grinder))).toBe(v.maxStep);
    expect(confidence(g(v.grinder))).toBe(v.confidence);
  });
  it.each(model.validation)('validation: $name', (v: any) => {
    const r = grinderErrors(v.grinder);
    expect(r.layer === null).toBe(v.valid);
    if (!v.valid) expect(r.layer).toBe(v.layer);
    if (v.layer === 'semantic') expect(r.errors).toEqual(v.errors);
  });
});

describe('grinder-calibration.json', () => {
  const g = by(cal.grinders as Grinder[]), x = by(cal.instances as GrinderInstance[]);
  const revOf = (id: string, rev: number) => x(id).calibrations.find(c => c.rev === rev)!;
  it.each(cal.um)('um $instance rev $rev reading $step', (v: any) => {
    const got = readingUm(g(x(v.instance).model), revOf(v.instance, v.rev), v.step);
    if (!v.expect) return expect(got).toBeNull();
    near(got!.um, v.expect.um);
    expect({ ...got, um: 0 }).toEqual({ ...v.expect, um: 0 });
  });
  it.each(cal.step)('step $instance rev $rev $um µm', (v: any) =>
    expect(readingFor(g(x(v.instance).model), revOf(v.instance, v.rev), v.um)).toEqual(v.expect));
  it.each(cal.carry)('carry $instance from $fromRev at $step', (v: any) =>
    expect(carry(g(x(v.instance).model), x(v.instance), v.fromRev, v.step)).toEqual(v.expect));
  it.each(cal.lifecycle)('lifecycle $op $instance', (v: any) => {
    const before = structuredClone(x(v.instance));
    const got = v.op === 'recalibrate' ? recalibrate(before, v.calibration, v.now) : v.op === 'edit' ? edit(before, v.patch, v.now) : archive(before, v.archived, v.now);
    expect(got).toEqual(v.expect);
    expect(before).toEqual(x(v.instance)); // never edited in place
  });
  it.each(cal.journal)('journal capture $instance', (v: any) => {
    const got = journalGrinder(v.instance ? null : g(v.grinder), v.instance ? x(v.instance) : null);
    expect(canon({ ...got, grind: v.grind })).toBe(canon(v.expect));
  });
  it.each(cal.owned)('owned $ids', (v: any) => {
    const instances = (cal.instances as GrinderInstance[]).map(i => (v.archived ?? []).includes(i.id) ? { ...i, archived: true } : i);
    expect(ownedIds(cal.grinders, v.ids, instances)).toEqual(v.expect);
  });
  it.each(cal.validation)('validation: $name', (v: any) => {
    const r = instanceErrors(v.instance);
    expect(r.layer === null).toBe(v.valid);
    if (!v.valid) expect(r.layer).toBe(v.layer);
    if (v.layer === 'semantic') expect(r.errors).toEqual(v.errors);
  });
  it.each(cal.merge.map((m: any, i) => ({ ...m, name: m.name ?? `merge ${i}` })))('merge: $name', (v: any) => {
    const existing = v.existing.map((id: string) => structuredClone(x(id)));
    expect(mergeGrinderInstances(existing, v.imported)).toEqual(v.expect);
  });
});

describe('grinder-observed.json', () => {
  it.each(observed.cases)('$name', (v: any) => {
    const got: any = observedRange(observed.grinders as Grinder[], observed.instances as GrinderInstance[], observed.beans, observed.entries, v.query);
    for (const k of ['median', 'q1', 'q3'] as const) if (k in v.expect) { near(got[k], v.expect[k]); got[k] = v.expect[k]; }
    expect(got).toEqual(v.expect);
  });
});

describe('grinder-convert.json', () => {
  it.each(convert.cases)('$name', (v: any) => expect(convertGrind(convert.grinders as Grinder[], v.from, v.to)).toEqual(v.expect));
});
