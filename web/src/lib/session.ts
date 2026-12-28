// Brew session model. Mirrors android domain/Session.kt; both pass shared/test-vectors/session.json.
import type { JournalEntry } from './journal';
import type { Lang, Recipe, Step, Text } from './data';
import { fmtMass, fmtTemp, type Units } from './units';

type Timed = { timeSec: number; steps: Pick<Step, 'at' | 'to'>[] };
export type Frame<S> =
  | { done: true; terminal: S[]; total: number }
  | { done: false; index: number; count: number; total: number; elapsed: number; duration: number; progress: number; current: S[]; next: S[]; nextAt: number };

/** Plan position → segment. Equal `at` values form one segment; segments are half-open [at, next at). Steps at timeSec are terminal. */
export function frame<S extends Pick<Step, 'at'>>(recipe: { timeSec: number; steps: S[] }, ms: number): Frame<S> {
  const end = recipe.timeSec * 1000;
  const t = Math.max(0, Math.min(ms, end));
  const groups = new Map<number, S[]>([[0, []]]);
  for (const step of recipe.steps) {
    const at = step.at * 1000;
    if (at >= end) continue;
    if (!groups.has(at)) groups.set(at, []);
    groups.get(at)!.push(step);
  }
  // Segment 0 always exists; when nothing starts at 0 it is a wait before the first event.
  const times = [...groups.keys()].sort((a, b) => a - b);
  const terminal = recipe.steps.filter(s => s.at * 1000 === end);
  if (t === end) return { done: true, terminal, total: t };
  const i = times.findLastIndex(at => at <= t);
  const next = times[i + 1] ?? end;
  return { done: false, index: i + 1, count: times.length, total: t, elapsed: t - times[i], duration: next - times[i],
    progress: (t - times[i]) / (next - times[i]), current: groups.get(times[i])!, next: groups.get(next) ?? terminal, nextAt: next };
}

/** Segment start times in ms, for notification segments and "next". */
export const boundaries = (r: Timed) => [...new Set([0, ...r.steps.map(s => s.at * 1000).filter(a => a < r.timeSec * 1000)])].sort((a, b) => a - b);

export type Status = 'running' | 'paused' | 'done';
/** active = real running time before `anchor`; skip = plan time jumped over by "next" (never counted as brewing time). */
export type Session = { journal?: JournalEntry; grinder?: string; v: 1; id: string; recipe: Recipe; status: Status; active: number; skip: number; anchor: number | null; signaled: number };
export type Signal = 'step' | 'end' | null;

export const activeMs = (s: Session, now: number) =>
  s.status === 'running' && s.anchor !== null ? s.active + Math.max(0, now - s.anchor) : s.active;
export const planMs = (s: Session, now: number) => Math.min(s.recipe.timeSec * 1000, activeMs(s, now) + s.skip);

export function begin(recipe: Recipe, now: number, id: string): Session {
  return { v: 1, id, recipe: structuredClone(recipe), status: 'running', active: 0, skip: 0, anchor: now, signaled: 1 };
}
export function pause(s: Session, now: number): Session {
  return s.status !== 'running' ? s : { ...s, status: 'paused', active: activeMs(s, now), anchor: null };
}
export function resume(s: Session, now: number): Session {
  return s.status !== 'paused' ? s : { ...s, status: 'running', anchor: now };
}
/** Overtime after which a forgotten session finishes by itself. */
export const OVERTIME_LIMIT_MS = 30 * 60 * 1000;
/** Time past the planned end (drawdown, overtime); 0 before it. */
export const overMs = (s: Session, now: number) => Math.max(0, activeMs(s, now) + s.skip - s.recipe.timeSec * 1000);
const done = (s: Session, active: number, skip = s.skip): Session =>
  ({ ...s, status: 'done', active, skip, anchor: null, journal: s.journal ? { ...s.journal, actualSec: Math.round(active / 1000) } : undefined });
/** Keeps the real brewing time; finishing before the end counts the rest of the plan as skipped. */
export function finish(s: Session, now: number): Session {
  if (s.status === 'done') return s;
  const active = activeMs(s, now);
  return done(s, active, Math.max(s.skip, s.recipe.timeSec * 1000 - active));
}
/** True while the plan is in its last segment. */
export const isLast = (s: Session, now: number) => { const f = frame(s.recipe, planMs(s, now)); return f.done || f.nextAt >= s.recipe.timeSec * 1000; };
/** signaled past the last segment: the planned end was announced and the session runs in overtime. */
const endSignal = (s: Session) => boundaries(s.recipe).length + 1;

/** Moves the plan to the next boundary; keeps pause. On the last segment it jumps to the end (END once, overtime follows). */
export function next(s: Session, now: number): { s: Session; signal: Signal } {
  if (s.status === 'done') return { s, signal: null };
  const p = planMs(s, now);
  const f = frame(s.recipe, p);
  if (f.done) return { s, signal: null };
  if (f.nextAt >= s.recipe.timeSec * 1000) return { s: { ...s, skip: s.skip + s.recipe.timeSec * 1000 - p, signaled: endSignal(s) }, signal: 'end' };
  return { s: { ...s, skip: s.skip + f.nextAt - p, signaled: f.index + 1 }, signal: 'step' };
}
/**
 * Advances signals from the clock: at most one per call, never a backlog. The planned end signals 'end' once and the
 * session keeps running (overtime) until finish; OVERTIME_LIMIT_MS past the end it finishes by itself with the planned time.
 */
export function tick(s: Session, now: number): { s: Session; signal: Signal } {
  if (s.status !== 'running') return { s, signal: null };
  if (overMs(s, now) >= OVERTIME_LIMIT_MS) return { s: done(s, s.recipe.timeSec * 1000 - s.skip), signal: null };
  const f = frame(s.recipe, planMs(s, now));
  if (f.done) return s.signaled < endSignal(s) ? { s: { ...s, signaled: endSignal(s) }, signal: 'end' } : { s, signal: null };
  if (f.index > s.signaled) return { s: { ...s, signaled: f.index }, signal: 'step' };
  return { s, signal: null };
}

/** Validates a stored session like an import; unknown or damaged data is dropped. */
export function validSession(v: any, validRecipe: (r: unknown) => boolean): v is Session {
  return !!v && v.v === 1 && typeof v.id === 'string' && validRecipe(v.recipe) && ['running', 'paused', 'done'].includes(v.status) &&
    [v.active, v.skip, v.signaled].every(n => typeof n === 'number' && Number.isFinite(n) && n >= 0) &&
    (v.anchor === null || typeof v.anchor === 'number' && Number.isFinite(v.anchor)) && (v.status !== 'running' || v.anchor !== null);
}

const L = (pl: string, en: string): Text => ({ pl, en });
/** Neutral, localised segment title. "Bloom" only when the first pour's instruction says so. */
export function stepTitle(steps: Step[], current: Step[], index: number): Text {
  const firstPour = steps.find(s => s.to != null);
  if (current.length && current[0] === firstPour && /\bbloom/i.test(firstPour.text.en)) return L('Bloom', 'Bloom');
  if (current.some(s => s.to != null)) return L('Nalewanie', 'Pour');
  return L('Krok ' + index, 'Step ' + index);
}
/** Target on the scale (cumulative). The first pour says "pour to", later ones "top up to" with the delta as a hint. */
export function stepTarget(steps: Step[], group: Step[]): { to: number; first: boolean; delta: number | null } | null {
  const pour = group.findLast(s => s.to != null);
  if (!pour || pour.to == null) return null;
  const before = steps.slice(0, steps.indexOf(pour)).findLast(s => s.to != null);
  return { to: pour.to, first: !before, delta: before?.to != null ? pour.to - before.to : null };
}
export function targetText(t: { to: number; first: boolean }, lang: Lang, u: Units, yieldBased = false) {
  const m = fmtMass(t.to, u);
  if (yieldBased) return lang === 'pl' ? `Uzysk ${m}` : `Yield ${m}`;
  return lang === 'pl' ? (t.first ? `Zalej do ${m}` : `Dolej do ${m}`) : `Pour to ${m}`;
}

const POUR_N = /^(Nalewanie|Pour) [0-9]+$/;
/**
 * The one instruction line under the current target. Only recognised templates are rewritten:
 * "Pour N" is dropped when a target already says it (its pour time stays), and the exact "Bloom, swirl" pair
 * under a Bloom title becomes one sentence. Anything else is kept whole. duration: durationSec still needs showing.
 */
export function stepCopy(x: Pick<Step, 'text' | 'durationSec'>, lang: Lang, title: string, hasTarget: boolean): { text: string | null; duration: boolean } {
  const d = x.durationSec;
  if (d && title === 'Bloom' && x.text.pl === 'Bloom, zawiruj' && x.text.en === 'Bloom, swirl')
    return { text: lang === 'pl' ? `Nalewaj przez ${d} s, następnie zawiruj.` : `Pour for ${d} s, then swirl.`, duration: false };
  if (hasTarget && POUR_N.test(x.text[lang]))
    return { text: d ? (lang === 'pl' ? `Nalewaj przez ${d} s.` : `Pour for ${d} s.`) : null, duration: false };
  return { text: x.text[lang], duration: !!d };
}
/** Note under the next target: the next steps' texts without a bare "Pour N" the target already covers. */
export const nextNote = (next: Pick<Step, 'text'>[], lang: Lang, hasTarget: boolean) =>
  next.map(x => x.text[lang]).filter(t => !(hasTarget && POUR_N.test(t))).join(' ');

export type Change = { kind: 'temp'; tempC: number } | { kind: 'valve'; open: boolean };
/**
 * What the current segment changes against everything before it: a step temperature other than the one in use
 * (the recipe's until a step sets one), and a valve state other than the last one (the first valve step always counts).
 */
export function stepChanges(steps: Pick<Step, 'tempC' | 'valve'>[], tempC: number, group: Pick<Step, 'tempC' | 'valve'>[]): Change[] {
  const start = group.length ? steps.indexOf(group[0]) : -1;
  const before = start < 0 ? [] : steps.slice(0, start);
  let t = before.findLast(s => s.tempC != null)?.tempC ?? tempC;
  let v = before.findLast(s => s.valve != null)?.valve;
  const out: Change[] = [];
  for (const s of group) {
    if (s.tempC != null && s.tempC !== t) out.push({ kind: 'temp', tempC: (t = s.tempC) });
    if (s.valve != null && s.valve !== v) out.push({ kind: 'valve', open: (v = s.valve) === 'open' });
  }
  return out;
}
export const changeText = (c: Change, lang: Lang, u: Units) =>
  c.kind === 'temp' ? (lang === 'pl' ? `Woda ${fmtTemp(c.tempC, u)}` : `Water ${fmtTemp(c.tempC, u)}`)
    : lang === 'pl' ? (c.open ? 'Otwórz zawór' : 'Zamknij zawór') : c.open ? 'Open the valve' : 'Close the valve';
/** The water this pour adds, shown next to the cumulative scale target; none for the first pour (both are the same). */
export const incrementText = (delta: number | null, lang: Lang, u: Units) =>
  delta == null ? null : lang === 'pl' ? `+${fmtMass(delta, u)} w tym nalewaniu` : `+${fmtMass(delta, u)} this pour`;
/** The dial's clock: a pour counts up, any other segment counts down the time left (whole seconds rounded up, so 0:00 is the end). */
export const segmentClock = (f: { elapsed: number; duration: number }, pour: boolean) =>
  pour ? { ms: f.elapsed, left: false } : { ms: Math.ceil((f.duration - f.elapsed) / 1000) * 1000, left: true };
/** Ice and bypass never count toward the scale target; one quiet line names them apart. */
export function extraText(r: { ice?: number; bypass?: number }, lang: Lang, u: Units) {
  const parts = [r.ice ? (lang === 'pl' ? 'lód ' : 'ice ') + fmtMass(r.ice, u) : '', r.bypass ? 'bypass ' + fmtMass(r.bypass, u) : ''].filter(Boolean);
  return parts.length ? (lang === 'pl' ? 'Poza celem wagi: ' : 'Not in the scale target: ') + parts.join(' · ') : null;
}
