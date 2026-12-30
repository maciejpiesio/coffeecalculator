# shared/schema: data contracts

JSON Schema 2020-12 descriptions of every file Dial ships, reads or writes. Both clients follow them:

- `web/src/lib/schema.test.ts` validates every shipped file and every file the apps write.
- `web/src/lib/recipes.ts` reads its import field names from `recipe.schema.json`.
- `android/.../ContractsTest.kt` requires each Kotlin model's fields to equal the schema's properties.

| Schema | Describes |
|---|---|
| `common.schema.json` | Shared definitions: `text` {pl, en}, grams, seconds, °C |
| `recipe.schema.json` | One recipe (catalog, own, exported, community) |
| `methods.schema.json` | `shared/data/methods.json` (groups, methods, recipes) |
| `grinders.schema.json` | `shared/data/grinders.json`: models with a mechanism (notation) and a calibration (`umPerStep` or `points`) |
| `grinder-instance.schema.json` | One of the user's physical grinders: model, name, burrs, append-only calibration revisions (stored, and `grinders` in the export file) |
| `water.schema.json` | `shared/data/water.json` |
| `recipe-file.schema.json` | Export / import file and `shared/community/recipes.json` |
| `config.schema.json` | Favourites and the last configuration (`cc.swiss.v1`, Android `swiss.v1`) |
| `journal.schema.json` | One brew journal entry (stored, and `journal` in the export file) |
| `bean.schema.json` | One bean: optional profile, optional inventory ledger (`stock`), optional package image metadata (stored, and `beans` in the export file) |
| `brew-snapshot.schema.json` | Optional immutable journal start configuration; resolved Recipe plus exact input and calculation context |
| `recommendation.schema.json` | One dial-in recommendation record (1.17.0), stored as `JournalEntry.recommendation` of its source entry once the user acts on it |
| `water-profile.schema.json` | One user water profile (stored, and `water` in the export file); `$defs/snapshot` is the journal's `waterSnapshot` |
| `wear.schema.json` | Wear OS Data Layer items (`/dial/session`, `/dial/watch`) |
| `share.schema.json` | The document inside a share link fragment (1.18.0): kind recipe, brew (a brew snapshot plus the parts the user picked) or roaster. Envelope, limits and read order: `docs/superpowers/specs/2026-12-29-sharing.md` |
| `roaster-recipe.schema.json` | A roaster's published recipe (`format` `dial-roaster`, version 1): a standalone file or the roaster part of a share link. Example: `docs/sharing/roaster-example.json` |

Structures that come with later features (full backup) get their final schema in the same change as the feature, not before.

## Supported subset

The validator in `schema.test.ts` implements only these keywords and fails on any other, so no schema relies on a rule nothing checks:

`$schema`, `$id`, `$comment`, `$defs`, `$ref`, `title`, `description`, `type` (one or a list), `properties`, `required`, `additionalProperties` (only `false`), `items`, `enum`, `const`, `anyOf`, `minimum`, `maximum`, `exclusiveMinimum`, `minItems`, `maxItems`, `minLength`, `pattern`.

`$ref` is a file name in this folder, a JSON pointer (such as `#/$defs/...` or `#/properties/...`), or both. `integer` is a number with no fraction. Rules no schema can state stay in the validators, which check them on import, save and start:

- `at` values never decrease;
- `to` values never decrease and the last one equals `water`;
- `targetYield` ≤ `water`;
- `grindUm[0]` ≤ `grindUm[1]`;
- the `source.url` scheme.

The validators are `validRecipe` (`recipes.ts`) and `Recipe.valid` (`Recipes.kt`).

## Semantics

- **Units.** Mass in grams, where 1 g of water = 1 ml. Temperature in °C. Time in whole seconds from the brew start. Water hardness in ppm as CaCO3. Imperial units exist only on screen.
- **Steps.**
  - `to` is the cumulative scale reading after the step, not the size of the pour. The last `to` equals `water`.
  - Steps are ordered by `at`. Steps that share an `at` form one segment and show together, and a segment runs until the next `at`.
  - A step at `timeSec` is the end marker: it starts no segment and shows when the timer ends. Every catalog recipe ends with one.
- **Cup.** `water` is the extraction input. `ice` and `bypass` enter only the cup. `targetYield` fixes the retention per gram as `(water − targetYield) / dose`; without it the method's `absorption` applies. Espresso (`yieldBased`) treats `water` as the yield.
- **Missing values.** An optional field may be absent or `null`, and both mean "no value". The web leaves such fields out; the Android export writes `null` (`encodeDefaults`). Readers treat the two alike. Before this was settled, a web import turned a step `"to": null` into 0 g, and the recipe could not be brewed.
- **Journal suggestion (revision 5).** `suggestion` records the next-brew suggestion a brew was started with (kind, delta, reason, source entry id). It is a compatible optional field: the document version stays 1, older clients drop it on read. The engine counts a suggestion as made only after comparing the parameters (`suggestionOutcome`, `shared/test-vectors/suggestion-outcome.json`).
- **Journal brew snapshot (revision 6).** Optional `brewSnapshot` version 1 freezes the resolved Recipe, exact ratio, input mode/value, cup, effective retention, method semantics, Kasuya options and start bean/grinder text at manual draft creation or session start. Unchanged Repeat uses these stored results directly, including after recipe deletion; it never calculates water from rounded dose. Session-completion Repeat uses the same snapshot as journal Repeat, even without saving a journal entry. Editable actual bean/grind observations remain outside it. Existing entries get no fabricated snapshot; legacy Repeat explicitly labels values reconstructed from today's recipe. See [the contract](../../docs/superpowers/specs/2026-12-26-brew-snapshot.md) and `shared/test-vectors/brew-snapshot.json` for lifecycle, semantic validation and acceptance cases. This contract precedes client implementation; current schema tests check the shape/subset, not the new behavioral vectors.
- **Beans (bean revision 2, recipe file revision 4).** Every new bean field is optional and a bean is valid with only `id` and `name`. Revision 1 beans load unchanged (`origin` stays the country field). `stock {since, grams, events}` turns inventory on; the remaining weight is never stored but computed by `beanLedger` from `grams`, the append-only events (`adjust`, `waste`, `bag`, `skip`, `undo`) and the journal entries with that `beanId` brewed at or after `since`, keyed by entry id, so a brew saved, restored or imported twice is deducted once. Sums are made in integer tenths; a negative result is flagged, never clamped. `image` is metadata only; the bytes live on the device and enter the file only in `images.items` when the user includes them (`images.included` false by default). See [the contract](../../docs/superpowers/specs/2026-12-27-beans-inventory.md) and the vectors `bean-profile.json`, `bean-inventory.json`, `bean-stats.json`, `bean-export.json`. This contract precedes client implementation: `ContractsTest` (Android `Bean`) fails until the model has the revision 2 fields.
- **Water Lab (water-profile revision 1, journal revision 7, recipe file revision 5, water revision 2).** User water profiles are optional; the built-in `water.json` recipes are never stored or exported as profiles. Every hardness value is ppm as CaCO3; `tds` is stored and shown only, never derived from or turned into GH/KH. `JournalEntry.waterSnapshot` (not `water`, which stays the brew water in grams) is written once when the brew is planned and never changes; absent or null means no water was picked, and legacy entries get none. `water.json molarMass` may carry the optional salts KHCO3 and CaCl2_2H2O and the ions (proposed values in `water-units.json` constants). Profile salts: hardness MgSO4_7H2O or CaCl2_2H2O (dihydrate only), buffer NaHCO3 or KHCO3. See [the contract](../../docs/superpowers/specs/2026-12-28-water-lab.md) and the vectors `water-base.json`, `water-blend.json`, `water-units.json`, `water-profile.json`, `water-brew.json`. This contract precedes client implementation: `ContractsTest` (Android `JournalEntry`, `RecipeFile`) fails until the models have the new fields.
- **Grinder Lab (grinders revision 3, grinder-instance revision 1, journal revision 8, recipe file revision 6).** A grinder model separates notation (`mechanism`: linear, dial, rotation, stepless; absent = dial when `numbers` is present, else linear, so revision 2 entries are unchanged) from calibration (`points` or `umPerStep`, at most one; neither = a notation-only entry with labels and parsing but no µm). Every µm value is labelled as estimated grind size with `basis`, `confidence` and source `measure` metadata. User grinders are optional instances of a model; their `calibrations` are append-only, an import merges them as a union by `rev`, and a journal entry records `grinderInstanceId` and `calibrationRev` next to the unchanged `grinderId`, `grinderName` and `grind` text. See [the contract](../../docs/superpowers/specs/2026-12-28-grinder-lab.md) and the vectors `grinder-model.json`, `grinder-calibration.json`, `grinder-observed.json`, `grinder-convert.json`. This contract precedes client implementation: `ContractsTest` (Android `Grinder`, `JournalEntry`, `RecipeFile`) fails until the models have the new fields.
- **Grinder semantics (grinders revision 4).** No shape change. Displayed µm are catalog grind-size estimates, never burr gap or travel. `measure` describes the source quantity; the four electric dial curves are interpolated from recommended ranges. C40 and Red Clix retain separate models and their documented 2x click relation.
- **Personal calibration (grinder-instance revision 2).** No shape change. Nonpositive estimates are unavailable, one-point estimates away from the reference are extrapolated, and exact carry requires a zero-only change without an intervening burr/drivetrain change. Conflicting imported revisions are appended and imported journal/preferred references remapped; existing journal references retain their original meaning. Repeated imports reuse identical calibrations. Vectors: `grinder-calibration.json`, `grinder-import.json`, `grinder-semantics.json`. The current calibration is the one with the newest `at` (ties: higher rev); a new revision gets the next number.
- **Dial-in engine (recommendation revision 1, journal revision 9).** `JournalEntry.tasteDetail` holds the 1.17.0 taste tags (`hollow`, `heavy`, `sweet`, `clean`, `acidity`) apart from `taste`, whose enum and meaning stay, because a revision 8 reader refuses an unknown `taste` value but drops an unknown field. `JournalEntry.recommendation` is the record `recommend()` computed for that entry, written only when the user accepts or dismisses it (append-only `events`); statuses other than accepted and dismissed are derived by `recommendationStatus` and never stored, and the localized explanation is generated, not stored. The follow-up brew still writes `suggestion` only for grind, temp and ratio. See [the contract](../../docs/superpowers/specs/2026-12-29-dial-in-engine.md) and the vectors `dial-in-strategy.json`, `taste-model.json`, `dial-in-context.json`, `dial-in-decision.json`, `recommendation-status.json`, `dial-in-copy.json`, `dial-in-rules.json`; `next-change.json` and `change-policy.json` mark their deliberate 1.17.0 changes with `since`, `was` and `why`. This contract precedes client implementation: `ContractsTest` (Android `JournalEntry`) fails until the model has the new fields.
- **Recorded comparison (journal revision 10, water-profile revision 2).** [The comparison contract](../../docs/architecture/comparison.md) defines controlled/derived/outcome/metadata fields, stored precision, identity, modes, learning, H9 and the post-brew grind baseline for Brew again. Optional `JournalEntry.grinderBurrs` captures the selected instance’s burr description alongside its instance/revision. Optional `waterSnapshot.composition` captures `base`, `baseGramsPerLitre`, salt ids, concentrate strengths and addition `gramsPerLitre` (dry salt in direct mode, bottle solution in concentrate mode); blend uses the outer recorded resolved fraction/source. Values are per litre of finished water, before display rounding. Missing fields mean unknown historical burrs/composition, never today’s library values. This is recorded preparation evidence, not a complete inferred ion analysis. `FILE_VERSION`, snapshot version 1 and `ENGINE` stay unchanged. These schema/type additions precede capture, normalization, semantic validation and behavior implementation; the new/changed shared cases carry individual `pending: true` and a document `pendingImplementation: true` inventory marker. Runners skip only individual pending cases; comparison input/schema checks still run. The complete pending case list is in the contract. Old readers drop the new fields on re-export; no historical backfill or lossless downgrade is promised.
- **Grinder unit counts (grinders revision 5).** Optional `unitCount` holds the plural forms of a counted unit (`pl` one/few/many, `en` one/other). After a whole-number setting or range the last number picks the form ("1 klik", "22–24 kliki", "25 klików"); other labels and models without `unitCount` show `unit` unchanged. Display only: stored `grind` text is never rewritten and `parseSetting` reads only the first token. Vectors: `grinder-unit.json`. `FILE_VERSION` and `ENGINE` stay unchanged.
- **Recipe revision 3 (RECIPE-004/005).** Optional `verification` adds `verified-core` (source-checked core plus documented Dial adjustments) and `experimental`, alongside primary, secondary, adapted, generic and unverified. Unknown verification strings read as `unverified`; absent/null retains the legacy `verified` flag. Community keeps its own marker. Optional `scalingPolicy` declares fully-scalable, range, equipment-limited, fixed-dose, yield-based, concentrate-dilution, cold-brew or experimental. The catalog always declares one; old recipes may omit it. Masses scale as before and times stay fixed. `scalingContext` is advisory for dose limits, fixed doses and equipment; OXO distinguishes chamber water from total dilution water, and moka boiler capacity takes priority over ratio. `maxWater` remains warn-only. Shared vectors: `scaling-policy.json`. `FILE_VERSION` and `ENGINE` stay unchanged. Submissions omit `scalingPolicy` just like verification: policy remains maintainer-owned; existing community links are unchanged.
- **Unknown fields.** Writers produce only the fields in the schema (`additionalProperties: false`). Readers drop fields they do not know, in the recipe, its steps, `name` and `source`. They do not refuse the file over them and do not keep them, so a newer client's extra data is lost when an older client re-exports the file.
- **No number.** A malformed ratio, a zero denominator (cup mode at a ratio equal to the retention, water mode at ratio 0), or any non-finite input gives `NaN` for dose, water and cup on both clients, never Infinity or 0 g. A ratio below the retention gives finite numbers that `planBrew` refuses. In both cases the screen shows "—" and Start and Save stay disabled.

## Versions

Three separate numbers:

| Version | Where | Changes when |
|---|---|---|
| Document version | `version` in a recipe file (`FILE_VERSION` = 1), `v` in config | The file shape changes so that an older client must refuse it |
| Schema revision | `$comment` "Schema revision N." in each schema | The description changes but the document version stays (docs, a compatible optional field) |
| Engine version | `ENGINE` in `brew.ts` / `Brew.kt` = 1, `engine` in `shared/test-vectors/properties.json` | The same input gives a different shown result. Regenerate the property vectors |

Readers accept document version 1. A newer version is refused by name ("This file is from a newer Dial (format 2). Update the app. Nothing was changed."), and existing data stays untouched. A damaged file is refused as invalid. An import never rewrites stored data after an error.

Adding `brewSnapshot` is optional and additive: **FILE_VERSION stays 1**. Snapshot `version` (currently 1) describes its nested shape, not the export file. Snapshot `engine` records provenance; unchanged Repeat does not rerun that engine or require it to match today's ENGINE. An older client drops `brewSnapshot` as unknown and **strips it on re-export**; importing that re-export yields a legacy entry. Revision 6 does not promise lossless downgrade through an older client. Snapshot-aware readers reject a journal entry with a malformed/unsupported supplied snapshot (count it as rejected on import), rather than quietly treating it as absent. Optional absent/null snapshots remain valid legacy entries.

Bean revision 2, the recipe-file `images` object (revision 4), the recipe-file `water` array (revision 5), the journal `waterSnapshot` (revision 7), the recipe-file `grinders` array (revision 6) the journal `grinderInstanceId`/`calibrationRev` (revision 8) and the journal `tasteDetail`/`recommendation` (revision 9) are optional and additive as well: **FILE_VERSION stays 1**. An older client drops the new bean fields (web `normalizeBean` keeps only the revision 1 keys, Android `ignoreUnknownKeys`) and `images`, `water`, `waterSnapshot`, `grinders`, `grinderInstanceId`, `calibrationRev`, `tasteDetail` and `recommendation`, and **strips them on re-export**: the ledger, the extended profile, the image metadata, water profiles, water snapshots, user grinders and calibration links are lost through an older client, the bean and the entry themselves survive. Readers of revision 2 refuse a bean whose supplied `stock`, event or `image` is malformed (counted as rejected on import). Readers of journal revision 7 refuse an entry whose supplied `waterSnapshot` is malformed; an invalid water profile is rejected on import and never stored.

Share links (1.18.0) have their own numbers: envelope `1` in the fragment (`#1z.` / `#1j.`), share document `v` 1 and roaster `version` 1. A reader refuses a newer one by name and changes nothing. Readers drop unknown fields before the schema check, so a new optional field or a new kind does not bump them. `FILE_VERSION`, `ENGINE` and every other schema are unchanged. Decode cases in `shared/test-vectors/share-link.json` are frozen: links already sent must keep opening.

Kasuya config and brew-snapshot revision 2 accept strengths 1–3 and legacy 4. Controls and a new plan map 4 to 3; unchanged snapshot replay keeps the recorded recipe and options. `FILE_VERSION` and snapshot version stay 1. The source timing/strength correction bumps `ENGINE` to 2 on both clients.

## Property vectors

`shared/test-vectors/properties.json` holds 1200 configurations drawn with mulberry32 from seed 20261221. They cycle through every catalog recipe and cover:

- small doses, halves and large batches;
- all three modes;
- the recipe's own ratio, typed ratios, ratio text with a comma or a dot, malformed text, and ratios at the retention edge;
- 4:6 variants.

Both clients read the set and check the following:

- Shown values are identical: dose, water, cup, pours, `targetYield`, bypass and ice.
- Raw retention may differ by at most 1e-9.
- The dose is quantised to 0.1 g, and water and the cup to 1 g.
- Showing another field never re-plans.
- Every accepted configuration survives a JSON round trip and reopens to the same cup, the same step times and a last pour equal to the water.

`nonFinite` keeps the edge cases the run found as fixed regressions. Regenerate the set with `UPDATE_VECTORS=1 npx vitest run src/lib/properties.test.ts` in `web/`, and only after an intended change of the brew math together with an `ENGINE` bump.

Journal revision 11 bounds `brewedAt` to integer epoch milliseconds `0..253402300799999` (UTC years 1970–9999). Custom statistics dates use years 1970–9999 as well. Readers reject and count an unsupported entry while preserving valid records in the same file/store; Android retains its damaged-file backup. History still uses the current device time zone. `FILE_VERSION` and `ENGINE` stay unchanged.
- **Wear companion (wear revision 3).** `seq` becomes a revision counter persisted on the phone (seeded once from the wall clock, then +1 per put; wall-clock ms up to 1.20); the watch keeps the newest frame per phone node. Optional `quiet` marks a boundary reached without a live signal (restore catch-up, the silent 30-minute cap). Pause/Resume carry `v1\n<session>\n<seq>` and apply only to that session at that revision; `/dial/state` asks the phone to republish; `/dial/update` reports a declined or failed GitHub install. Older peers stay compatible: an empty command payload applies to the current session, a missing `seq` or `quiet` is legacy. See [Android and Wear](../../docs/architecture/android-and-wear.md).
