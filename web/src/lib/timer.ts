import type { Step } from './data';
export function signalSteps(steps: Step[], elapsed: number, fired: Set<number>, signal: () => void) {
  steps.forEach((s, i) => {
    if (s.at > 0 && s.at <= elapsed && !fired.has(i)) { fired.add(i); signal(); }
  });
}
