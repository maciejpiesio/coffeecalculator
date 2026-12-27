# Bean management: profile, inventory, statistics, portability (1.14.0)

Status: this is the contract for web and Android. This change adds only the spec, the schemas (`bean.schema.json` revision 2, `recipe-file.schema.json` revision 4) and the shared vectors. The client code is the next task. BEAN-004 (the bean detail screen) is UI and only uses what is defined here.

Program: `.director/runs/roadmap/program.md` section 5 (BEAN-001…005). Builds on `2026-12-26-beans-insight.md` (beans, `bestFor`, same coffee = equal `beanId`) and `2026-12-26-brew-snapshot.md` (the snapshot's `bean` is the start value and never changes with inventory).

## Lead decisions

- Beans stay optional. With no bean the app looks and works as it does in 1.13. A bean is valid with only a name. Every new field is optional. Every revision 1 bean is a valid revision 2 bean and loads unchanged.
- Inventory is optional per bean. A bean with no initial weight is not tracked. The remaining weight is computed from a ledger and is never stored as the only truth. A negative remaining weight is allowed as a computed value. It is flagged for the user to resolve and is never clamped in silence. An abandoned timer session never deducts anything. Only a saved journal entry does.
- Statistics are pure functions with vectors. Estimates are labelled as estimates. Days since roast and since opening are plain numbers, and no freshness rule is presented as fact.
- The package image is optional and stored locally. An export never embeds images by default, and both the file and the UI say so. An explicit "include images" export embeds them in base64 and shows their size first. An import keeps beans whose image is missing.
- Price and currency are plain numbers with no conversion. Cost per gram and per brew exist only when the price and the weight of the same bag are known.
- **FILE_VERSION stays 1.** Every addition is an optional field. An older reader drops what it does not know (web `normalizeBean` keeps only schema keys; Android `ignoreUnknownKeys`), so nothing is refused. The cost: an older client that re-exports the file loses the new bean fields, the ledger and the `images` object, as with `brewSnapshot`. Revision 2 promises no lossless downgrade.

## BEAN-001: profile (`bean.schema.json` revision 2)

| Program field | Field | Notes |
|---|---|---|
| Coffee name | `name` | required, the only field the form requires |
| Roaster | `roaster` | revision 1 |
| Country | `origin` | revision 1 name kept, so old beans keep their value |
| Region | `region` | new |
| Producer or farm | `producer` | new, free text |
| Variety | `variety` | new, free text ("SL28, SL34") |
| Processing method | `process` | revision 1, free text |
| Roast level | `roast` | revision 1 enum `light | medium | dark`; not widened, because an older client would refuse other values |
| Roast date | `roastedOn` | revision 1; the first bag |
| Purchase date | `purchasedOn` | new; the first bag |
| Opening date | `openedOn` | new; the first bag |
| Initial bag weight | `stock.grams` | new; turns tracking on |
| Remaining weight | none (computed) | `beanLedger`; typing a value records an `adjust` event |
| Purchase price | `price` | new; the first bag, a number ≥ 0 |
| Currency | `currency` | new; ISO 4217 code (`^[A-Z]{3}$`) picked in the form, so cost text never parses a symbol |
| Flavour notes | `flavorNotes` | new; array of non-empty tags |
| User notes | `notes` | new |
| Package image | `image` | new; metadata only `{id, type, bytes, width?, height?}` |
| Archived / finished | `archived`, `finished` | `finished` is revision 1 |

- **Dates** are `YYYY-MM-DD` local calendar dates, as before. Calendar validity is not a validation rule, so an old bean with `2026-02-30` stays valid. Statistics treat such a date as no date.
- **First bag and later bags.** The top-level `roastedOn`, `purchasedOn`, `openedOn`, `price` and `currency` describe the bag the bean was created with. Each later bag is a `bag` event carrying its own grams, dates, price and currency (BEAN-002). The bean form edits the current bag: the top level while there is no active bag event, otherwise the newest bag event. A bag event is never edited in place, so a correction is an undo plus a new bag event.
- **States.**
  - `finished`: the current bag is used up. The bean is hidden from the journal-form quick choices and from the recipe-screen Bean row (as in 1.12).
  - `archived`: the coffee is hidden from those pickers and from the Beans list, which shows it under "Archived".
  - Both keep the bean for the journal, statistics and Repeat. Adding a bag clears both.
  - Deleting a bean still never changes journal entries (they keep the `bean` text). Its ledger goes with it.
- **Validation** (`validBean` after `normalizeBean`, vectors `shared/test-vectors/bean-profile.json`): the schema, plus these rules no schema can state:
  - event ids are unique within the bean;
  - `adjust.grams` ≠ 0;
  - an undo never targets its own id.
  A refused bean is counted in `rejected` on import and never saved. Nested objects (`image`, `stock`, events) are validated as they are: an unknown field inside them refuses the bean. That is the same rule as for a recipe's steps. It is written only by newer clients, which also bump the schema revision.
- **Form** (BEAN-004 owns the layout): only Name is shown at first. Everything else is under "More details". Inventory has its own optional block, "Track how much is left", with initial weight, and price with currency.

## BEAN-002: inventory ledger

`stock: {since, grams, events[]}`. If it is absent or null, the bean is not tracked.

- `since` (Unix ms) is the moment tracking was turned on. Journal entries brewed before it are never deducted, so turning tracking on for a bean with history does not subtract old brews.
- `grams` is the initial weight of the first bag (> 0). When a user adds inventory to a bean mid-bag, they type what is in the bag now. That value becomes `grams`, and `since` is set to now.
- `events` is append-only and stored in any order; readers sort them by `at`, then by `id`. Event ids are `ev-<uuid>`.

| kind | Fields | Effect |
|---|---|---|
| `adjust` | `grams` (signed, ≠ 0), `note?` | Manual correction. "Set remaining to X" records `X − remaining` |
| `waste` | `grams` > 0, `note?` | Grinder purge, spill, a sink shot: deducted |
| `bag` | `grams` > 0, `roastedOn?`, `purchasedOn?`, `openedOn?`, `price?`, `currency?` | A new bag of the same coffee: added. The newest active bag is the current bag |
| `skip` | `entryId` | Do not deduct that journal entry: the Undo on the deduction notice, a sample, a brew from another bag |
| `undo` | `target` | Cancels an `adjust`, `waste`, `bag` or `skip` event. An undo of an undo or of an unknown id has no effect: to redo, record the event again |

### Consumption comes from the journal and is never stored

Consumption is derived. `beanLedger(bean, entries)` deducts every stored, valid, non-deleted journal entry where all of these hold:
- `beanId == bean.id`;
- `brewedAt ≥ stock.since`;
- no active `skip` event names the entry's id.

The amount is the entry's current `dose`. The entry id is the key, so every BEAN-002 accounting case follows with no extra code:

- **Saved twice, session restored, saved again:** the entry id is `journal-<session id>`, so it is still one entry and one deduction.
- **Duplicate import:** the journal merge keeps the existing entry on an id clash (`journal.json` merge), so the dose is deducted once.
- **Dose edited:** the new dose counts. The journal form recomputes the warning with `remainingAfter`.
- **Entry deleted:** it is no longer listed, so it is no longer deducted. The deletion is the reversal.
- **Bean changed in the entry:** the deduction moves to the other bean.
- **Abandoned timer, Skip at the end of a session, journal module off:** no entry exists, so nothing is deducted. With the journal module off, inventory changes only through manual events.
- **Undo after Save:** the notice "−15 g from Kenya Kiambu · Undo" records a `skip`. The brew stays in the journal.

Storing a consumption copy was rejected: it would go stale on every dose edit, delete or import, and it would need its own deduplication.

### Arithmetic (both sides identical)

`remaining = grams + Σ active bag + Σ active adjust − Σ active waste − Σ deducted doses`. Every term is first converted to integer tenths with `Math.round(g × 10)` (half-up, JS `Math.round` / Kotlin `Math.round`, never Kotlin `round()`). The integers are summed and the sum is divided by 10. `-0` is written as `0`.

The result is `{tracked, remaining (null when not tracked), negative, used, counted, skipped, undone}`:
- `counted` and `skipped` hold entry ids in `sortJournal` order;
- `undone` holds event ids in ascending order.

`remainingAfter(bean, entries, draft)` upserts `draft` by id and then runs `beanLedger`. The journal form uses it before Save, so the user sees "Zostanie ≈ 204,8 g / 204.8 g left". Vectors: `shared/test-vectors/bean-inventory.json`.

### Negative remaining: explicit resolution, never blocking

- Saving a brew is never blocked, because the brew already happened. When `remainingAfter(...).negative` is true, the form shows the shortfall, for example "Brakuje 10,2 g w zapasie / 10.2 g more than the stock" (the value is `−remaining`).
- After the save, the bean shows a "Check stock" flag in the list and in the detail. It stays until the remaining weight is ≥ 0. The flag offers three choices, and each one is an ordinary event or edit:
  1. **Weigh the bag:** "Set remaining to…" records an `adjust`. It is prefilled with 0 g and never applied automatically.
  2. **New bag:** records a `bag` event.
  3. **Review brews:** opens the counted entries, where the user can edit a dose or record a `skip`.
- Nothing is clamped. Statistics show the negative number with the flag.

### Merge of the same bean from two devices

See BEAN-005. Events are unioned by id, so neither side's history is lost or doubled.

## BEAN-003: statistics

`beanStats(bean, entries, today)` (vectors `shared/test-vectors/bean-stats.json`; `today` is the local `YYYY-MM-DD`):

| Output | Rule | Shown as |
|---|---|---|
| `remaining`, `negative` | `beanLedger` | "182,4 g", plus the flag when negative |
| `avgDose` | mean dose of the newest 5 deducted entries, in tenths, half-up | basis of the estimates |
| `brewsLeft` | **estimate**: `floor(remaining / avgDose)` in tenths; 0 when remaining ≤ 0; null when not tracked or no deducted brew | "≈ 12 parzeń (szacunek) / ≈ 12 brews (estimate)" |
| `daysSinceRoast`, `daysSinceOpening` | whole days from the current bag's `roastedOn` / `openedOn` to today; negative for a future date; null when there is no date or it is not a real calendar date | "18 dni od palenia / 18 days since roast"; never fresh, stale or peak |
| `brews` | every entry with this `beanId`, before or after `since` | "14 parzeń / 14 brews" |
| `rated`, `avgRating` | rated entries and their mean (null with none) | "4,2 / 5 (9 ocen)" |
| `best` | highest rating, ties to the newest: `{entryId, recipeId, rating}` | "Najlepszy przepis / Best recipe"; it is `bestFor` across recipes |
| `bestGrind` | the same over rated entries with non-blank grind text: `{entryId, grinderId, grind, rating}` | the grind text verbatim with its grinder name, never converted to another grinder |
| `costPerGram` | current bag `price / grams`; null unless both are known | "0,26 PLN/g" |
| `costPerBrew` | **estimate**: `costPerGram × avgDose`; null unless both are known | "≈ 3,95 PLN / parzenie (szacunek)" |
| `currency` | current bag currency when it has a price, else null | the number without a symbol when null |

- **Current bag:** the newest active `bag` event (by `at`, then `id`). With none, it is the first bag (top-level dates, price and currency, and `stock.grams`). A bag event never borrows the first bag's values: a new bag without a roast date has no roast date.
- **Precision:** the numbers are raw and the vectors compare them within 1e-9. The UI rounds them: currency to 2 decimals, rating to 1 decimal, grams to 0.1.
- **Estimates:** they are the only derived predictions. Each one carries the word "szacunek / estimate", and the copy explains that the basis is "średnia z ostatnich 5 parzeń / average of your last 5 brews".
- **No freshness claims:** the copy never says "fresh", "rested", "past peak" or gives a recommended window. The days are facts about dates the user typed.

## BEAN-005: export and import

- **Beans in the file:** `beans[]` in the recipe file now carries revision 2 beans, including `stock`. Journal entries travel as today, so consumption travels with them and is never duplicated.
- **Images in the file:** there is a top-level `images` object (`recipe-file.schema.json` revision 4). It is written whenever an exported bean has an image.
  - Default export: `{"included": false}`. The beans keep their image metadata, so the importer knows an image existed. The export dialog says "Zdjęcia opakowań nie są dołączone / Package images are not included", next to a switch "Dołącz zdjęcia (+1,2 MB) / Include images (+1.2 MB)".
  - The size on the switch is `Σ base64Length(image.bytes)`, with `base64Length(n) = 4 × ceil(n / 3)`. It is computed from the metadata before anything is read or written (vectors `sizes`).
  - With the switch on: `{"included": true, "items": [{id, type, bytes, data}]}`. `data` is standard padded base64 with no line breaks.
- **Image storage:** web uses the IndexedDB store `images` (a key per image id, a Blob value; one more store, so the next DB version). Android uses `filesDir/bean-images/<id>` (temp file plus rename).
  - The client downscales a picked photo to at most 1280 px on the long edge and re-encodes it as JPEG or WebP, aiming at 300 KB or less.
  - The image is removed when it is replaced or when the bean is deleted.
  - A new picture gets a new id.
- **Import** (`mergeBeans(existing, imported, images, localImages)`, vectors `shared/test-vectors/bean-export.json`):
  - An invalid bean is rejected and counted. The rest of the file is still imported.
  - A new id is added. Its image is kept in two cases: an image with that id is already stored on this device, or `images.included` is true and an item matches the bean's `image.id`, `type` and `bytes`, decodes to exactly `bytes`, and is at most 1 MiB. Otherwise the bean is kept **without** `image` and counted in `imagesMissing`. The summary says "2 kawy bez zdjęcia (nie było go w pliku) / 2 beans without their image (not in the file)", so image loss is never silent.
  - An existing id keeps its stored profile and image, as in 1.12. Only the ledger merges:
    - existing without `stock` takes the imported stock;
    - existing with `stock` keeps its `since` and `grams` and appends imported events whose id it lacks;
    - an existing event wins an id clash.
    Importing the same file twice therefore adds nothing the second time.
  - An import never deletes a bean or an event. As before, a newer `version` is refused by name and nothing changes.
- **Old files:** revision 3 files (no `images` field, revision 1 beans) import unchanged. A bean with image metadata in a file without `images` (hand-made or truncated) is kept without its image and counted.

## Acceptance (for the implementation PRs)

1. Both clients pass `bean-profile.json`, `bean-inventory.json`, `bean-stats.json` and `bean-export.json` (new `beans.test.ts` cases and a `BeansTest.kt`).
2. `ContractsTest` "Bean" matches revision 2. It **fails until** the Android `Bean` model gains the new fields, and so do the nested `stock`, event and image models, if the test is extended to them.
3. `schema.test.ts` validates a written revision 2 bean (with stock, events and image) and an export with `images` in both forms.
4. A user who never adds a bean sees no new UI except what exists today. A bean created with only a name shows no inventory, cost or image UI beyond the optional blocks of its form.
5. Device check: save a session brew, restore the app, save again, and the stock drops once. Edit the dose and the stock follows. Delete the entry and the stock returns. Export without images and import on the other platform, and the summary names the missing images.

## Not decided (questions for the lead)

- Should `finished` be set automatically when the remaining weight reaches 0? (Proposed: no; offer it in the deduction notice.)
- Should the Beans section also be reachable while the journal module is off? Today it lives in the Journal tab.
- Should a full backup include images by default once a backup feature exists? (Out of scope; the recipe-file export stays as specified.)
