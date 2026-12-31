// Grinder Lab copy: every µm carries "≈" and "estimated grind size", a catalog particle-size estimate; the setting is the primary value.
import { grinders, type Grinder, type Lang } from './data';
import { tr, trf, countN, type Key } from './i18n';
import { confidence, curveConfidence, label, notationOnly, readingFor, stepFor, type Calibration, type Confidence, type ConvertReason, type GrinderInstance, type ObservedRange, type RangeLevel } from './grinder';

/** The unit after a setting: "1 klik", "22 kliki", "25 klików" by the last whole number (grinders revision 5); other labels keep unit. */
export function unitAfter(g: Grinder, last: string, L: Lang): string {
  const forms = g.unitCount?.[L];
  if (!forms || !/^\d+$/.test(last)) return g.unit[L];
  return countN(L, Number(last), forms as [string, string, string], forms as [string, string]).replace(/^\d+ /, '');
}
/** "22–24 kliki", or "21 klików" for one setting. */
export const grindSpan = (g: Grinder, lo: string, hi: string, L: Lang) => `${lo === hi ? lo : `${lo}–${hi}`} ${unitAfter(g, hi, L)}`;
export const confText = (L: Lang, c: Confidence) => tr(L, c === 'high' ? 'confHigh' : c === 'medium' ? 'confMedium' : 'confLow');
const BASIS: Record<string, Key> = { manufacturer: 'gBasisManufacturer', measured: 'gBasisMeasured', community: 'gBasisCommunity', estimate: 'gBasisEstimate' };
export const basisText = (L: Lang, g: Grinder) => tr(L, BASIS[g.basis ?? ''] ?? 'gBasisUnknown');
/** "źródło: tabela producenta", or "źródło nie podane" when the basis is unknown. */
export const sourceText = (L: Lang, g: Grinder, personal = false) =>
  personal ? trf(L, 'sourceIs', { basis: tr(L, 'gBasisPersonal') }) : g.basis && BASIS[g.basis] ? trf(L, 'sourceIs', { basis: basisText(L, g) }) : tr(L, 'gBasisUnknown');
/** "≈ 600–690 µm · szacowana wielkość mielenia (niska pewność)". */
export function estimateText(L: Lang, um: readonly number[], c: Confidence | null, perStep = false): string {
  const [a, b] = um.map(u => Math.round(u));
  return `≈ ${a === b ? a : `${a}–${b}`} µm${perStep ? ' ' + tr(L, 'perStep') : ''} · ${tr(L, 'grinderEstimate')}${c ? ` (${confText(L, c)})` : ''}`;
}
/** The model's own figure: µm per step, or the table's span; null on a notation-only model. */
export function modelEstimate(L: Lang, g: Grinder): string | null {
  const c = confidence(g);
  if (g.umPerStep != null) return estimateText(L, [g.umPerStep, g.umPerStep], c, true);
  return g.points?.length ? estimateText(L, [g.points[0].um, g.points.at(-1)!.um], c) : null;
}
const LEVEL: Record<RangeLevel, Key> = { bean: 'levelBean', 'recipe-roast': 'levelRecipeRoast', recipe: 'levelRecipe', 'method-roast': 'levelMethodRoast', method: 'levelMethod' };
/** "Twoje: 22–25 · 6 parzeń · metoda" or "2 z 3 ocenionych parzeń"; never a range below 3 observations. */
export function rangeText(L: Lang, r: ObservedRange): string {
  if (r.level === null) return trf(L, 'rangeNeeded', { n: r.n });
  const span = r.labels[0] === r.labels[1] ? r.labels[0] : `${r.labels[0]}–${r.labels[1]}`;
  return `${tr(L, 'rangeYours')}: ${span} · ${countN(L, r.n, ['parzenie', 'parzenia', 'parzeń'], ['brew', 'brews'])} · ${tr(L, LEVEL[r.level])} · ${confText(L, r.confidence)}`;
}
const REASON: Record<ConvertReason, Key> = { 'burr-geometry': 'reasonBurrGeometry', 'measure-unknown': 'reasonMeasureUnknown', 'measure-differs': 'reasonMeasureDiffers',
  unverified: 'reasonUnverified', extrapolated: 'reasonExtrapolated', clamped: 'reasonClamped', 'no-estimate': 'convertNoEstimate' };
export const reasonText = (L: Lang, r: ConvertReason) => tr(L, REASON[r]);

/** A grinder id from the owned list: a catalog model, or one of my grinders and its model. */
export function resolveGrinder(id: string | null | undefined, instances: readonly GrinderInstance[]): { model: Grinder | null; instance: GrinderInstance | null } {
  const instance = instances.find(x => x.id === id) ?? null;
  return { model: grinders.find(g => g.id === (instance?.model ?? id)) ?? null, instance };
}
/** Display only: Inter's tnum maps U+002D to a wide figure hyphen ("J - Ultra"); U+2011 is not remapped. Stored names keep U+002D. */
export const showName = <T extends string | null | undefined>(s: T): T => (s?.replaceAll('-', '\u2011') ?? s) as T;
export const grinderName = (id: string, instances: readonly GrinderInstance[]) => {
  const { model, instance } = resolveGrinder(id, instances);
  return showName(instance?.name ?? model?.name ?? id);
};
/** The recipe's µm range as settings on this grinder (its current calibration when it is mine); null without a curve. */
export function settingRange(g: Grinder, cal: Calibration | null, um: readonly number[]): { steps: [number, number]; labels: [string, string]; confidence: Confidence | null } | null {
  const at = (u: number) => (cal ? readingFor(g, cal, u)?.step ?? null : stepFor(g, u).step);
  const a = at(um[0]), b = at(um[1]);
  if (a == null || b == null) return null;
  return { steps: [a, b], labels: [label(g, a), label(g, b)], confidence: cal ? curveConfidence(g, cal) : confidence(g) };
}
/** No µm line at all: a notation-only model without a personal curve of 2+ points. */
export const showsUm = (g: Grinder, cal: Calibration | null) => !notationOnly(g) || (cal?.points?.length ?? 0) >= 2;
