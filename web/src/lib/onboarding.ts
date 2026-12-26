// Starter recipe after first-run setup. Mirrors android ui/Onboarding.kt; vectors in shared/test-vectors/starter-recipes.json.
/** Per method id in the given order: its first verified recipe in catalog order, else its first recipe; methods without recipes are skipped. */
export function starterRecipes<R extends { method: string; verified: boolean }>(methodIds: readonly string[], recipes: readonly R[]): R[] {
  return methodIds.flatMap(id => {
    const own = recipes.filter(r => r.method === id);
    const pick = own.find(r => r.verified) ?? own[0];
    return pick ? [pick] : [];
  });
}
