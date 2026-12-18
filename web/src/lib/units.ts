export type Units = 'metric' | 'imperial';

export const fmtMass = (g: number, u: Units) =>
  u === 'metric' ? `${fmt(g, g < 100 ? 1 : 0)} g` : `${fmt(g / 28.3495, 2)} oz`;
export const fmtVolume = (ml: number, u: Units) =>
  u === 'metric' ? `${fmt(ml, 0)} ml` : `${fmt(ml / 29.5735, 1)} fl oz`;
export const fmtTemp = (c: number, u: Units) =>
  u === 'metric' ? `${fmt(c, 0)} °C` : `${fmt((c * 9) / 5 + 32, 0)} °F`;
export const toGrams = (v: number, u: Units) => (u === 'metric' ? v : v * 28.3495);
export const fromGrams = (g: number, u: Units) => (u === 'metric' ? g : g / 28.3495);

export function fmt(x: number, digits: number) {
  return x.toLocaleString(undefined, { maximumFractionDigits: digits, minimumFractionDigits: 0 });
}

/** m:ss, from one hour h:mm:ss; never wraps after 24 h. */
export function fmtClock(ms: number) {
  const s = Math.floor(Math.max(0, ms) / 1000);
  const mm = String(Math.floor(s / 60) % 60).padStart(2, '0'), ss = String(s % 60).padStart(2, '0');
  return s >= 3600 ? `${Math.floor(s / 3600)}:${mm}:${ss}` : `${Math.floor(s / 60)}:${ss}`;
}

export function fmtTime(sec: number) {
  if (sec >= 3600) return `${Math.round(sec / 3600)} h`;
  const m = Math.floor(sec / 60);
  return `${m}:${String(Math.floor(sec % 60)).padStart(2, '0')}`;
}
