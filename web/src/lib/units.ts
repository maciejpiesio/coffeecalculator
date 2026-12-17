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

export function fmtTime(sec: number) {
  if (sec >= 3600) return `${Math.round(sec / 3600)} h`;
  const m = Math.floor(sec / 60);
  return `${m}:${String(Math.floor(sec % 60)).padStart(2, '0')}`;
}
