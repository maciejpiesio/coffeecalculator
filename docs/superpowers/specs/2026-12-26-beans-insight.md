# Beans, taste, next-brew suggestion, entry comparison (1.12.0)

User decisions (2026-12-26): suggestion uses taste tags + measured time + earlier entries of the same bean; comparison both automatic (with the previous entry) and manual (any two entries); an optional list of beans with the best settings from the journal. The app must stay fully usable and comfortable without ever entering a bean.

## Beans (optional)
- A bean: `shared/schema/bean.schema.json` (id `bean-<uuid>`, name, roaster, roast light|medium|dark, roastedOn YYYY-MM-DD, origin, process, finished). Stored like journal entries: web IndexedDB store `beans` (revision + tombstone, DB_VERSION 3), Android `filesDir/beans.json` (temp file + rename). Export/import: optional `beans[]` in the recipe file (revision 3); document version stays 1.
- Nothing about beans shows until the user adds one, except one quiet entry point: the journal tab has a "Kawy / Beans" section (empty state: one line and an Add button). The journal form's bean field stays free text; when beans exist it also offers them as quick choices (picking one sets `beanId` and `bean` = its name).
- Recipe screen: when at least one unfinished bean exists, a row "Kawa / Bean" with a picker (default: none). Choosing a bean applies `bestFor` (dose, ratio, grinder from that entry) and shows the grind text used then, e.g. "Najlepsze: 22 klików · 4/5 · 23.12". No rated entry: nothing changes, the row says so. The chosen bean is stored in the session and in the entry.
- Deleting a bean never changes entries: they keep the `bean` text.

## Taste tags
- Journal entry revision 4: `taste` (array of `sour | bitter | weak | strong | astringent | flat | balanced`, unique) and `beanId`. The form shows them as toggle chips under the rating; all optional.

## Same coffee (1.12.2, FIX-004)
Two entries are the same coffee only when **both** have a `beanId` and the ids are equal. An entry without a `beanId` is never the same coffee as any other entry, including another entry without one. The free-text `bean` is never used to match (two "Kenya" entries may be different bags; one bag may be typed two ways).
- Recommendations (`nextChange` history, rules 8 and 9) and `bestFor` use only same-coffee entries of the same `recipeId`.
- `previousEntry` and the comparison are descriptive, not recommendations: see Comparison.
- Legacy: entries before revision 4 and entries saved without a picked bean have no history for recommendations. They still get rules 1–7 and the limits (rule 10); rules 8 and 9 never apply to them. Nothing is migrated and no `beanId` is ever inferred.

## Next-brew suggestion
`nextChange(entry, history, recipe)` (vectors `shared/test-vectors/next-change.json`).
- `history`: any journal entries; the engine itself keeps those brewed before the entry with the same `recipeId` and the same coffee (above), newest first (`sortJournal`).
- `recipe`: the current recipe with `entry.recipeId` (catalog, own or community), or null when it no longer exists. It supplies the step temperatures, `maxWater`, `bypass` and `ice` for the limits. Null: those checks are skipped (the suggestion is text only, "Brew again" cannot open a missing recipe). In the vectors `recipe` is a full recipe object, absent = null. Android keeps its `grinders` parameter.
- Result `{kind: none | keep | grind | temp | ratio, delta, reason, rating?}`. `delta` is a number: grind steps (negative = finer), °C, or ratio units (water per gram of coffee; Kotlin `Double`, it was `Int`). `rating` only for reason `best`.

Rules in order:
1. No taste tags: `none`/`noTaste` (the UI asks for taste).
2. `balanced` with no other tag: `keep`/`balanced`.
3. Under (sour or flat) and over (bitter or astringent) together: `none`/`mixed`.
4. Under: slow (actual − planned ≥ 15 s) → temp +2 (`sourSlow`) when that temp change is valid (rule 10), else grind −1 (`sourSlowHot`); not slow → grind −1 (finer; `sourFast` when actual − planned ≤ −15 s, else `sour`).
5. Over: fast (≤ −15 s) → temp −2 (`bitterFast`) when valid, else grind +1 (`bitterFastCool`, new); not fast → grind +1 (coarser; `bitterSlow` when ≥ 15 s, else `bitter`).
6. Weak without strong → ratio −step (`weak`); strong without weak → ratio +step (`strong`); step from the ratio policy (FIX-003); balanced may be present; weak and strong together → `none`/`mixed`. Weak or strong next to under/over tags is ignored by rules 4–5.
7. Time unknown (no actualSec or no timeSec): treated as neither fast nor slow.
10. Limits (applied to the result of rules 4–6, before rules 9 and 8; numbered 10 so the old numbers stay):
    - grind invalid → the paired temp change (finer ↔ +2, coarser ↔ −2) with reason `grindLimit` when that is valid, else `none`/`atLimit`;
    - the rule 4/5 grind alternatives (`sourSlowHot`, `bitterFastCool`) invalid as well → `none`/`atLimit`;
    - ratio lever not adjustable for the recipe → `none`/`notAdjustable`; ratio change invalid → `none`/`atLimit`.
9. Best grind (1.12.2): only when the result so far is `grind`; runs before rule 8 and replaces it. Needs the entry's grinder (`grinders.json`) and its grind recognised for that grinder, parsed as in `repeat-grind.json`. Candidates: same-coffee history entries with a rating higher than the entry's (an entry without a rating counts as 0), `grinderId` equal to the entry's or absent (older entries), and a grind recognised for the entry's grinder. Best = highest rating, newest on a tie. When best step − entry step is non-zero and has the sign of the delta so far, the result is `{kind: grind, delta: best − entry, reason: best, rating}`. A best step was a real setting, so it is always within the grinder's range. Copy: "Wróć do {target} z najlepszego parzenia ({rating}/5)" / "Go back to {target} from your best brew ({rating}/5)", target = `repeatGrind(entry, delta)`. "Powtórz z tą zmianą" then prefills that target.
8. Same coffee, applied, no progress (1.12.2, FIX-002): switch the lever only when all hold:
    - the result so far is grind or temp (ratio, keep and none never switch);
    - the suggestion behind this entry has the same kind and sign (below);
    - `suggestionOutcome(entry, source, shown)` is `applied` with result `unchanged` or `worsened`;
    - the switched change (grind → temp: finer ↔ +2, coarser ↔ −2; temp → grind: +2 ↔ −1, −2 ↔ +1) is valid by rule 10.
    Then the result is the switched change with reason `switchLever`. Otherwise the result stays as it is (at 100 °C a failed "finer" stays "finer": never 102 °C).

    The suggestion behind this entry:
    - entry has `suggestion` (written by "Powtórz z tą zmianą"): `shown` = its kind and delta, `source` = the same-coffee history entry with id `suggestion.from`. Not found (deleted, other bean, other recipe): no switch.
    - no `suggestion` (older entries, plain "Powtórz", a brew set by hand): `source` = the newest same-coffee history entry, `shown` = `nextChange(source, [], recipe)` (rules 1–7 and 10, no history). This is the conservative parameter comparison: it counts only when the parameters show the change was made.

### Limits (rule 10, FIX-001)
A change is valid only if every value the apply path ("Powtórz z tą zmianą") would produce is within limits; nothing is clamped after the fact, so the shown delta is always the applied delta.
- **Temp** (`delta` ±2): needs `entry.tempC` (null → temp invalid) and a hot brew (`entry.tempC` ≥ 50 °C; cold brew and cold OXO at 20 °C have no temp lever). Applied `t = entry.tempC + delta` must be within 70–100 °C. The suggestion shifts the recipe temp and every explicit step `tempC` by the same amount, as the apply path does: `offset = t − recipe.tempC`, and every `step.tempC + offset` must be within 0–100 °C, the range `repeatTemps` keeps (lead decision 2026-12-26; lower bound 1.12.3). Recipe null: steps not checked. Boundaries: 98 + 2 = 100 valid; 99 + 2 and 100 + 2 invalid; 72 − 2 = 70 valid; 70 − 2 invalid; a step at 99 makes +2 invalid even at a 96 °C main temp; a step at 1 makes −2 invalid (bitter fast → `bitterFastCool`).
- **Grind** (`delta` in steps): only checked when the entry's grind is recognised for its grinder (`grindStep`); `step + delta` must be ≥ 0 and, for dial grinders, ≤ `(numbers − 1) × subLabels.length` (Ode Gen 2: "1" … "11"). Unrecognised or free-text grind: the delta is a hint the user turns by hand, always valid.
- **Ratio** (`delta` = ±step): the policy below must allow the ratio lever; `entry.ratio + delta` must be within the policy range, or closer to it than `entry.ratio` (a recipe already outside the range may move towards it, never further away); and with a recipe that has `maxWater`, the planned water must be ≤ `maxWater` (a suggestion never plans an overflow; the user can still type any ratio, `maxWater` itself only warns). The planned water is the water the apply path produces: with a `brewSnapshot`, re-plan the snapshot with its input mode and value and `ratio + delta` (`replanSnapshot`, the same re-plan Repeat uses, captured retention) and take `recipe.water`; a re-plan that is not valid makes the change invalid. Without a snapshot: `round(entry.dose × (entry.ratio + delta))`. Example: OXO hot concentrate captured in beverage mode at 130 g cup (20 g / 160 g, 1:8), weak −0.5 → 21.7 g / 163 g > 160: `atLimit`; the same brew captured in water mode, strong +0.5 → 160 g stays valid.

`repeatTemps(entry, recipe, change)` (vectors `shared/test-vectors/repeat-temp.json`) is the apply path for temperatures on both sides: `t = (entry.tempC ?? recipe.tempC) + (change.kind == temp ? change.delta : 0)`, `offset = t − recipe.tempC`, steps `tempC + offset` (null stays null). If the result has a value above 100 °C or below 0 °C (only possible for a stored or imported entry, or a recipe edited since), it drops the change and tries again; if that is still out of range it returns the recipe's own temperatures. It returns `{tempC, steps: [tempC | null]}` in step order. "Brew again" (with or without the change) uses it, so no invalid temperature can be applied.

### Ratio policy (FIX-003, heuristic)
`ratioPolicy(method, ratio, recipe)` (vectors `shared/test-vectors/change-policy.json`) → `{step, min, max}` or null when the ratio lever is not adjustable. These are product heuristics for 1.12.2, not measured values; they keep one change "one noticeable notch" for each kind of brew.

| Policy | Methods | step | range | Rationale |
|---|---|---|---|---|
| pour-over | v60, kalita, chemex, origami, orea, april, melitta | 1 (0.5 below 1:10) | 1:12 – 1:20 | ±1 at 1:15–1:17 is about 6 % strength, the usual dial-in notch |
| immersion | aeropress, frenchpress, clever, switch, siphon, phin | 1 (0.5 below 1:10) | 1:3 – 1:20 | full-contact brews take the same notch; concentrate-style AeroPress and phin (1:4–1:6) get half a notch |
| OXO | oxo | 1 (0.5 below 1:10) | 1:3 – 1:12 | soup shots and concentrates are 1:3.6–1:10; `maxWater` 160 ml checked by rule 10 |
| espresso | espresso (`yieldBased`) | 0.2 | 1:1 – 1:5 | ±0.2 of yield ratio (≈ 4 g on 18 g) is a common espresso notch; 0.2 keeps the 1-decimal ratio text exact |
| cold | coldbrew | 1 (0.5 below 1:10) | 1:4 – 1:20 | steep strength only; dilution is a separate lever (not in 1.12.2) |
| not adjustable | moka, iced; any recipe with `bypass` > 0 or `ice` > 0 | — | — | moka basket and boiler fill fix the ratio; with bypass or ice the cup strength is mostly dilution, which the ratio lever does not model |

- "below 1:10" uses `entry.ratio` (the current ratio). Unknown method id: null (not adjustable).
- `recipe` null: bypass and ice are unknown, so only the method decides (iced stays not adjustable).
- Temperature step is ±2 °C and grind ±1 step for every method; the temp lever exists only for hot brews (≥ 50 °C).

Open questions (coffee science, not decided for 1.12.2):
- Is a relative notch (e.g. 5 % of the ratio) better than the 1 / 0.5 bands for concentrates?
- Should weak/strong on bypass, ice and cold brew concentrate recipes propose a dilution change (bypass or ice grams) instead of `notAdjustable`?
- Is 70 °C the right lower bound for hot brews, and should espresso and moka have narrower temperature ranges (they depend on the machine or stove more than the kettle)?
- Should a moka "weak/strong" suggest a dose change (basket fill) instead?

### Tracking the suggestion (FIX-002)
- Journal entry revision 5: optional `suggestion` `{kind: grind | temp | ratio, delta, reason, from}`: the suggestion this brew was started with through "Powtórz z tą zmianą"; `from` = the id of the entry it was computed for. Written once by the snapshot (session and manual save) only while the change is still applied on the recipe screen: picking a bean (which applies `bestFor`) or another grinder drops it. Never edited afterwards; `keep` and `none` are never stored. It is the minimal 1.12.2 subset of the recommendation contract (ENGINE-001: source brew id, parameter, delta, reason); recommendation id, confidence and the other statuses come later.
- `suggestionOutcome(entry, source, shown)` (vectors `shared/test-vectors/suggestion-outcome.json`) → `{applied, result}`:
  - lever difference `d = entry − source`: grind: both grinds recognised for `entry.grinderId` and `source.grinderId` equal to it (absent counts as unknown), in steps; temp: both `tempC` known; ratio: `entry.ratio − source.ratio`. Otherwise unknown.
  - `applied`: `unknown` (d unknown); `ignored` (d = 0, or the opposite sign); `mixed` (d has the sign of `shown.delta` and another parameter changed too: grind (step, else text), grinder, tempC, ratio (0.1), dose (0.1), ignoring the lever itself); `applied` (d equals `shown.delta`; temp and ratio within 0.05); `partial` (same sign, other size).
  - `result`: both rated → `improved` (entry higher), `unchanged`, `worsened`; either unrated → `unknown`. A missing rating is never a failure.
  - Rule 8 switches only on `applied` + `unchanged | worsened`. `partial`, `mixed`, `ignored`, `unknown` and an `unknown` result never switch.

Recipe screen grind row: the value ends with " ≈" only when the note below is the descriptor and grinder range; when the note is the repeat grind (target, or "Cel … · było …"), the value is "min–max µm" without "≈".

Grind deltas are grinder steps (lower = finer for every grinder in grinders.json). The UI phrases it with the entry's grinder unit and quotes the grind text used; "Brew again with this change" applies temp and ratio deltas to the restored brew (temps through `repeatTemps`) and shows the grind hint.

New reasons and copy (both apps):
- `bitterFastCool`: "Gorzka i za szybko, temperatury nie da się obniżyć: zmiel grubiej" / "Bitter and fast, the temperature cannot go lower: grind coarser".
- `grindLimit`: "Młynek jest na skraju zakresu: zmień temperaturę o {delta}" / "The grinder is at the end of its range: change the temperature by {delta}".
- `atLimit`: "Ta zmiana wyszłaby poza bezpieczny zakres; zostaw ustawienia albo zmień je ręcznie" / "This change would leave the safe range; keep the settings or change them by hand".
- `notAdjustable`: "W tej metodzie moc zmienia się dawką lub rozcieńczeniem, nie proporcją" / "In this method strength comes from the dose or dilution, not the ratio".
- `sourSlowHot` keeps its copy; it now also covers a missing temperature and cold brews.

## Comparison
- `previousEntry(entries, entry)`: the newest entry brewed before it with the same recipeId and the same bean state: when the entry has a beanId, the same beanId; when it has none, an entry that has none either (1.12.2: before, an entry without a bean matched entries of any bean). It is descriptive ("Changes since last time" of this recipe): the diff shows the bean text when it changed, and recommendations never use `previousEntry`.
- `diffEntries(a, b)`: changed fields in this order: bean (beanId, else bean text), grinder (grinderId), grind (text), dose (0.1 g), water (1 g), ratio (0.1), tempC, actualSec, rating, taste (as a set). null and absent are equal. Vectors `shared/test-vectors/journal-compare.json`.
- Detail view: "Zmiany względem poprzedniego / Changes since last time" lists only changed fields as "old → new", or "Bez zmian" when none; hidden when there is no previous entry.
- Manual: the journal list has "Porównaj / Compare"; it enters a select mode, the user picks two entries, the comparison shows the changed fields side by side (older left) and "N bez zmian". Any two entries, no identity rule.

## bestFor
`bestFor(entries, recipeId, beanId)`: entries with that recipeId and that beanId and a rating; highest rating, ties to the newest brewedAt; null if none. `beanId` null → null (1.12.2: entries without a bean are not one coffee).

## Changed vectors (1.12.2)
next-change.json: rule 8/9 cases now carry `beanId` "bean-k" on the entry and its history (without it the history is empty). Rule 8 cases carry grinds or temps that show whether the previous change was made. Expectations changed: "switch: null rating" and "switch: both unrated" now keep the base change (an unrated entry is an unknown result). journal-compare.json: "no bean: newest earlier of the recipe" now expects null (only entries without a bean match); bestFor "no bean = entries without bean" now expects null.
