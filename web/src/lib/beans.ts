import schema from '../../../shared/schema/bean.schema.json';

export type Bean = {
  id: string; name: string; roaster?: string | null; roast?: 'light' | 'medium' | 'dark' | null;
  roastedOn?: string | null; origin?: string | null; process?: string | null; finished?: boolean | null;
};
const keys = Object.keys(schema.properties);
export function validBean(b: any): b is Bean {
  return !!b && typeof b === 'object' && !Array.isArray(b) && Object.keys(b).every(k => keys.includes(k)) &&
    typeof b.id === 'string' && b.id.length > 0 && typeof b.name === 'string' && b.name.length > 0 &&
    [b.roaster, b.origin, b.process].every(v => v == null || typeof v === 'string') &&
    (b.roast == null || ['light', 'medium', 'dark'].includes(b.roast)) &&
    (b.roastedOn == null || typeof b.roastedOn === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(b.roastedOn)) &&
    (b.finished == null || typeof b.finished === 'boolean');
}
export function normalizeBean(value: unknown): unknown {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? Object.fromEntries(Object.entries(value).filter(([k, v]) => keys.includes(k) && v != null)) : value;
}
export function mergeBeans(existing: Bean[], imported: unknown[]) {
  const beans = new Map(existing.map(b => [b.id, b]));
  let added = 0, rejected = 0;
  for (const raw of imported) {
    const bean = normalizeBean(raw);
    if (!validBean(bean)) { rejected++; continue; }
    if (!beans.has(bean.id)) { beans.set(bean.id, bean); added++; }
  }
  return { beans: [...beans.values()], added, rejected };
}
