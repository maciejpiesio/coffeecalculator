// Brew commands from several tabs (web only: Android has one process). A tab sends what it saw with the command, and
// the command is applied to the stored session inside the IndexedDB transaction, so a repeated or late command does
// nothing instead of acting a second time.
import { finish, frame, next, pause, planMs, resume, type Session } from './session';

export type Kind = 'pause' | 'resume' | 'next' | 'finish' | 'end';
/** id: the session the tab showed. expectedRevision/expectedStep: the stored revision and the plan segment it showed. */
export type Command = { kind: Kind; id: string; expectedRevision: number; expectedStep: number };

/** The plan segment the session is in (1 = first); -1 once the plan is over. */
export const stepOf = (s: Session, now: number) => { const f = frame(s.recipe, planMs(s, now)); return f.done ? -1 : f.index; };

export const command = (kind: Kind, s: Session, rev: number, now: number): Command =>
  ({ kind, id: s.id, expectedRevision: rev, expectedStep: stepOf(s, now) });

/**
 * The stored session after the command, or undefined to change nothing.
 * - Another session (ended, or started again elsewhere) is never touched.
 * - Next and Finish act only on the step the tab showed: two Next taps for one step (two tabs, a double tap, or a step
 *   the clock already crossed) move one step.
 * - A command made on an older revision (another tab changed the session since) acts only on the step the tab showed.
 * - Pause, Resume and Finish change only a state they apply to, so repeating one changes nothing. End always ends.
 */
export function applyCommand(cur: { rev: number; s: Session | null }, c: Command, now: number): Session | null | undefined {
  const s = cur.s;
  if (!s || s.id !== c.id) return undefined;
  if (c.kind === 'end') return null;
  const sameStep = stepOf(s, now) === c.expectedStep;
  if ((c.kind === 'next' || c.kind === 'finish' || cur.rev !== c.expectedRevision) && !sameStep) return undefined;
  const n = c.kind === 'pause' ? pause(s, now) : c.kind === 'resume' ? resume(s, now) : c.kind === 'finish' ? finish(s, now) : next(s, now);
  const out = 'confirm' in n ? (n.confirm ? s : n.s) : n;
  return out === s ? undefined : out;
}
