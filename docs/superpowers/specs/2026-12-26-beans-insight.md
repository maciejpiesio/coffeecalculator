# Beans, taste, next-brew suggestion, entry comparison (1.12.0)

User decisions (2026-12-26): suggestion uses taste tags + measured time + earlier entries of the same bean; comparison both automatic (with the previous entry) and manual (any two entries); an optional list of beans with the best settings from the journal. The app must stay fully usable and comfortable without ever entering a bean.

## Beans (optional)
- A bean: `shared/schema/bean.schema.json` (id `bean-<uuid>`, name, roaster, roast light|medium|dark, roastedOn YYYY-MM-DD, origin, process, finished). Stored like journal entries: web IndexedDB store `beans` (revision + tombstone, DB_VERSION 3), Android `filesDir/beans.json` (temp file + rename). Export/import: optional `beans[]` in the recipe file (revision 3); document version stays 1.
- Nothing about beans shows until the user adds one, except one quiet entry point: the journal tab has a "Kawy / Beans" section (empty state: one line and an Add button). The journal form's bean field stays free text; when beans exist it also offers them as quick choices (picking one sets `beanId` and `bean` = its name).
- Recipe screen: when at least one unfinished bean exists, a row "Kawa / Bean" with a picker (default: none). Choosing a bean applies `bestFor` (dose, ratio, grinder from that entry) and shows the grind text used then, e.g. "Najlepsze: 22 klików · 4/5 · 23.12". No rated entry: nothing changes, the row says so. The chosen bean is stored in the session and in the entry.
- Deleting a bean never changes entries: they keep the `bean` text.

## Taste tags
- Journal entry revision 4: `taste` (array of `sour | bitter | weak | strong | astringent | flat | balanced`, unique) and `beanId`. The form shows them as toggle chips under the rating; all optional.

## Next-brew suggestion
`nextChange(entry, history)` (vectors `shared/test-vectors/next-change.json`), history = earlier entries for the same recipe and the same bean (`beanId`; when the entry has no bean: entries without a bean), newest first. Rules in order:
1. No taste tags: `none`/`noTaste` (the UI asks for taste).
2. `balanced` with no other tag: `keep`/`balanced`.
3. Under (sour or flat) and over (bitter or astringent) together: `none`/`mixed`.
4. Under: slow (actual − planned ≥ 15 s) → temp +2 (`sourSlow`), but when tempC + 2 > 100 → grind −1 (`sourSlowHot`); otherwise grind −1 (finer; `sourFast` when actual − planned ≤ −15 s, else `sour`).
5. Over: fast (≤ −15 s) → temp −2 (`bitterFast`); otherwise grind +1 (coarser; `bitterSlow` when ≥ 15 s, else `bitter`).
6. Weak without strong → ratio −1 (`weak`); strong without weak → ratio +1 (`strong`); balanced may be present; weak and strong together → `none`/`mixed`. Weak or strong next to under/over tags is ignored by rules 4–5.
7. Time unknown (no actualSec or no timeSec): treated as neither fast nor slow.
8. Same bean, no progress: if the newest history entry's own suggestion (rules 1–7, without history) had the same kind and sign, and the entry's rating is not higher than that entry's rating (an entry without a rating is never higher; a previous entry without a rating counts as 0), switch the lever: grind → temp (finer ↔ +2, coarser ↔ −2) and temp → grind (+2 ↔ −1, −2 ↔ +1); reason `switchLever`. Ratio and keep never switch.
9. Best grind (1.12.2): only when rules 1–7 give `grind`; runs before rule 8 and replaces it. Needs the entry's grinder (`grinders.json`) and its grind recognised for that grinder, parsed as in `repeat-grind.json`. Candidates: history entries with a rating higher than the entry's (an entry without a rating counts as 0), `grinderId` equal to the entry's or absent (older entries), and a grind recognised for the entry's grinder. Best = highest rating, newest on a tie. When best step − entry step is non-zero and has the sign of the rule 1–7 delta, the result is `{kind: grind, delta: best − entry, reason: best, rating}` (`rating` only for `best`). Copy: "Wróć do {target} z najlepszego parzenia ({rating}/5)" / "Go back to {target} from your best brew ({rating}/5)", target = `repeatGrind(entry, delta)`. "Powtórz z tą zmianą" then prefills that target.

Recipe screen grind row: the value ends with " ≈" only when the note below is the descriptor and grinder range; when the note is the repeat grind (target, or "Cel … · było …"), the value is "min–max µm" without "≈".

Grind deltas are grinder steps (lower = finer for every grinder in grinders.json). The UI phrases it with the entry's grinder unit and quotes the grind text used; "Brew again with this change" applies temp and ratio deltas to the restored brew and shows the grind hint.

## Comparison
- `previousEntry(entries, entry)`: the newest entry brewed before it with the same recipeId and, when the entry has a beanId, the same beanId.
- `diffEntries(a, b)`: changed fields in this order: bean (beanId, else bean text), grinder (grinderId), grind (text), dose (0.1 g), water (1 g), ratio (0.1), tempC, actualSec, rating, taste (as a set). null and absent are equal. Vectors `shared/test-vectors/journal-compare.json`.
- Detail view: "Zmiany względem poprzedniego / Changes since last time" lists only changed fields as "old → new", or "Bez zmian" when none; hidden when there is no previous entry.
- Manual: the journal list has "Porównaj / Compare"; it enters a select mode, the user picks two entries, the comparison shows the changed fields side by side (older left) and "N bez zmian".

## bestFor
`bestFor(entries, recipeId, beanId)`: entries with that recipeId and beanId and a rating; highest rating, ties to the newest brewedAt; null if none.
