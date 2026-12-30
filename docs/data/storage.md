# Storage

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

## Coffees and stock (1.14.0)

- Spec `docs/superpowers/specs/2026-12-27-beans-inventory.md`; bean schema revision 2; vectors `bean-profile.json`, `bean-inventory.json`, `bean-stats.json`, `bean-export.json` (web `beans.ts`, Android `domain/Beans.kt`). Every new field is optional; a name-only bean is valid.
- Stock is an append-only event list (bag, adjust, waste, skip, undo); consumption is derived from journal entries by entry id, so a save, restore or import twice deducts once, a dose edit adjusts and a delete reverses. Remaining is computed in integer tenths; negative is flagged, never clamped. An abandoned timer never deducts.
- Package images live locally (web IndexedDB store `images`, Android `filesDir/bean-images`); export leaves them out unless the user includes them (size shown first); import keeps a bean whose image is missing. Beans stay in the Journal tab.
