// My gear order. Mirrors android domain/Gear.kt; vectors in shared/test-vectors/gear-order.json.
/** Stored ids first (unknown and repeated ids dropped), then methods not in it, in catalog order. null = catalog order. */
export function orderGear<M extends { id: string }>(methods: M[], order: string[] | null): M[] {
  if (!order) return methods;
  const first = [...new Set(order)].map(id => methods.find(m => m.id === id)).filter((m): m is M => !!m);
  return [...first, ...methods.filter(m => !first.includes(m))];
}
/** Moves one id by ±1; the ends and unknown ids leave the list as it is. */
export function moveGear(ids: string[], id: string, by: -1 | 1): string[] {
  const i = ids.indexOf(id), j = i + by;
  if (i < 0 || j < 0 || j >= ids.length) return ids;
  const out = [...ids];
  [out[i], out[j]] = [out[j], out[i]];
  return out;
}
