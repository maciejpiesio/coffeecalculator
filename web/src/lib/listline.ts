// The numbers a recipe row shows in a list, chosen in Settings. Mirrors android domain/ListLine.kt;
// vectors in shared/test-vectors/list-fields.json. Values are the base recipe's, never a scaled brew.
import type { Grinder, Recipe } from './data';
import { brewCup, grindSetting, ratioOf } from './brew';
import { notationOnly } from './grinder';

export const LIST_FIELDS = ['dose', 'water', 'beverage', 'ratio', 'time', 'grind'] as const;
export type ListField = (typeof LIST_FIELDS)[number];
export const DEFAULT_LIST_FIELDS: ListField[] = ['dose', 'water', 'ratio', 'time'];
/** value: grams, ratio, seconds or the first grinder step; to: the last grinder step. labeled: masses get a name when more than one shows. */
export type ListPart = { field: ListField; value: number; to?: number; labeled: boolean };
const MASS: ListField[] = ['dose', 'water', 'beverage'];

/** In the canonical order; the cup is skipped for yield-based (espresso) recipes, where it equals the yield; grind needs a grinder with µm data. */
export function listParts(r: Recipe, fields: readonly ListField[], absorption: number, yieldBased: boolean, grinder: Grinder | null): ListPart[] {
  const on = LIST_FIELDS.filter(f => fields.includes(f) && !(f === 'beverage' && yieldBased) && !(f === 'grind' && (!grinder || notationOnly(grinder))));
  const labeled = on.filter(f => MASS.includes(f)).length > 1;
  return on.map(field => {
    const p = (value: number, to?: number): ListPart => ({ field, value, ...(to === undefined ? {} : { to }), labeled: labeled && MASS.includes(field) });
    switch (field) {
      case 'dose': return p(r.dose);
      case 'water': return p(r.water);
      case 'beverage': return p(brewCup(r, 'dose', r.dose, ratioOf(r), absorption).beverage);
      case 'ratio': return p(ratioOf(r));
      case 'time': return p(r.timeSec);
      case 'grind': return p(grindSetting(r.grindUm[0], grinder!)!, grindSetting(r.grindUm[1], grinder!)!);
    }
  });
}
