import { expect, it, vi } from 'vitest';
import { signalSteps } from './timer';
it('signals crossed steps once, including delayed ticks, and resets for restart', () => {
  const steps = [0, 10, 20].map(at => ({at, text: {pl: '', en: ''}}));
  const beep = vi.fn();
  const fired = new Set<number>();
  signalSteps(steps, 0, fired, beep);
  expect(beep).toHaveBeenCalledTimes(0);
  signalSteps(steps, 25, fired, beep);
  signalSteps(steps, 30, fired, beep);
  expect(beep).toHaveBeenCalledTimes(2);
  signalSteps(steps, 10, new Set(), beep);
  expect(beep).toHaveBeenCalledTimes(3);
});
