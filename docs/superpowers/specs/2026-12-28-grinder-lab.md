# Grinder Lab: mechanisms, personal calibration, observed ranges, converter (1.16.0)

Status: this is the contract for web and Android. This change adds only this spec, the schemas (`grinders.schema.json` revision 3, new `grinder-instance.schema.json` revision 1, `journal.schema.json` revision 8, `recipe-file.schema.json` revision 6) and the shared vectors `grinder-model.json`, `grinder-calibration.json`, `grinder-observed.json`, `grinder-convert.json`. Client code is the next task. `shared/data/grinders.json` does not change here: the catalog research (GRIND-001) is separate. All 19 entries of today's file stay valid unchanged and keep their behaviour.

Program: `.director/runs/roadmap/program.md` section 7. In scope: GRIND-002, 003, 004, 005. GRIND-001 (catalog) and GRIND-006 (UI) follow.

## Lead decisions

- A mechanical setting is never presented as a measured particle size. Every µm number is labelled as an approximate burr-gap or grind-size estimate, with its source and confidence: "≈ 600 µm · szacunek (niska pewność)" / "≈ 600 µm · estimate (low confidence)".
- Journal entries keep their `grind` text and `grinderId` unchanged. Nothing is migrated, re-parsed into a stored step, or rewritten.
- A calibration change creates a new revision. Old entries keep the revision they were brewed with.
- A personal range needs at least 3 rated observations and always shows the count.
- **FILE_VERSION stays 1.** Every addition is optional. An older reader drops `grinders` (file), `grinderInstanceId` and `calibrationRev` (entry), and strips them on re-export, as with `waterSnapshot`.

## Notation

- A **step** is an integer index, 0 = the model's zero reference (finest). Every mechanism maps steps to labels. Every calibration maps steps to µm. The two are independent, so a numbered dial can also carry a lookup table.
- A **reading** is the step a physical grinder shows, in the model's notation. With a personal calibration, model step = reading − `zeroOffset`.
- Rounding is half-up (`Math.round` on both sides, never Kotlin `round()`). µm values in the vectors compare with absolute tolerance 5e-4. Integers, labels, enums and error codes compare exactly.
- Confidence is `high | medium | low`. `min` of confidences means the lowest.

## GRIND-002: grinder models (`grinders.schema.json` revision 3, vectors `grinder-model.json`)

### Stored per model (all new fields optional)

| Field | Meaning |
|---|---|
| `manufacturer`, `model`, `variant` | Display only. A variant with different numbers (Red Clix, Gen 2, another burr set) is its own entry with its own id. |
| `mechanism` | `linear` (numbered clicks), `dial` (numbers with sub-steps), `rotation` (full turns + position in the turn), `stepless` (a printed scale). Absent: `dial` when `numbers` is present, else `linear`. That covers all 19 existing entries. |
| `adjustment` | `external` or `internal`. Display only. |
| `maxStep` | Coarsest valid step. Absent: derived for dial, the last calibration point for a table, else no upper bound. |
| `zero` | What step 0 is: `burrs-touch`, `dial-start`, `scale-start`. This is the calibration reference. |
| `unit` | As before: the word after the label ("klików / clicks", "na tarczy / on the dial"). |
| `umPerStep`, `firstUm` | Linear calibration: µm = (`firstUm` ?? 0) + step × `umPerStep`. |
| `points` | Lookup table / piecewise calibration `[{step, um, note?}]`, at least 2. It replaces `umPerStep`. |
| `verified`, `source` | As before. `source` is the URL of the calibration. |
| `basis` | `manufacturer`, `measured`, `community`, `estimate`. Absent: unknown. |
| `confidence` | Absent: `medium` when verified, else `low`. `high` needs `verified` and basis `manufacturer` or `measured`. |
| `measure` | `gap` (burr movement per step, as a maker's table gives it) or `particle` (an estimated typical particle size, as grind guides give it). Absent: unknown. |

Mechanism fields: dial `firstUm`, `numbers`, `subLabels` (as revision 2); rotation `stepsPerRotation`, `marks` (steps between printed numbers, divides a turn), `firstRotation` (0 or 1, default 0); stepless `increment` (the smallest division Dial stores; one step = one increment), `scaleMin` (default 0).

Historically, `firstUm` presence meant "dial". From revision 3 on, `firstUm` is a plain calibration offset. A new non-dial entry that has `firstUm` must state its `mechanism`. Clients detect the dial by `mechanism(g)` and never by `firstUm`.

### Labels and parsing

- linear: `String(step)`.
- dial: `(1 + floor(step / len(subLabels))) + subLabels[step % len]` (unchanged, `grinder-dial.json`).
- rotation: `r = firstRotation + floor(step / S)`, `w = step % S`. With `marks` the label is `r.floor(w / marks).(w % marks)` (e.g. "1.5.2"), without it `r.w` (e.g. "2.5"). This is the familiar rotations-and-sub-steps notation.
- stepless: the scale value `scaleMin + step × increment`, rounded to the increment's decimals, with trailing zeros removed ("2.5", "20").
- `parseSetting(grinder, text)` (generalises `grindStep`): it reads the first whitespace token of the trimmed text.
  - linear: a non-negative integer.
  - dial: a canonical label.
  - rotation: a canonical label, or a bare integer for the total steps from zero ("47" = "1.5.2").
  - stepless: a number with `.` or `,`, rounded half-up to the nearest increment.
  - Anything else, or a step outside 0..maxStep, gives null. Null means "free text, not a setting": the entry keeps it and nothing adjusts it.
- `repeatGrind` and `grindSuggestions` keep their contracts (`repeat-grind.json`, `journal-grind.json`) and work on steps of every mechanism. ±1 is one click, one sub-step or one increment.

### µm ↔ step

- `umAt(grinder, step)` takes a fractional step. It gives null outside 0..maxStep. With `points` it interpolates linearly and gives null outside the first..last point: Dial does not extrapolate a maker's table. Otherwise it uses the linear formula.
- `stepFor(grinder, µm)` rounds half-up and returns `{step, clamped: low | high | null}`. With `points` it inverts the interpolation and clamps to the table's ends. Otherwise it clamps to 0..maxStep. For the linear and dial models, `step` equals today's `grindSetting`.

### Validation (`validGrinder`, after the schema)

The schema rejects an unknown mechanism, a single calibration point, and an entry with neither `umPerStep` nor `points`. The semantic error codes are:
- `calibrationBoth`: both `umPerStep` and `points`.
- `pointsOrder`: points not strictly increasing in step and µm.
- `pointsRange`: a point beyond `maxStep`.
- `dialFields`: a dial without `firstUm`, `numbers` and `subLabels`.
- `maxStep`: a dial whose `maxStep` differs from the derived one.
- `rotationFields`: a rotation without `stepsPerRotation`.
- `marks`: `marks` does not divide a turn.
- `steplessFields`: a stepless entry without `increment`.
- `mechanismFields`: the fields of another mechanism.
- `confidence`: `high` without support.

The data-integrity test runs `validGrinder` on every catalog entry.

### Copy

- The setting is the primary value. µm are secondary and always carry "≈" and the word "estimate".
- With `measure: gap` the copy says "burr gap estimate" ("szacowana szczelina żaren"). With `particle` or unknown it says "grind size estimate" ("szacowana grubość mielenia").
- The source and the confidence are one tap away. Low confidence is never shown in the accent colour.
- An unknown `basis` says "source not stated".

## GRIND-003: my grinders (`grinder-instance.schema.json`, vectors `grinder-calibration.json`)

- An instance is one physical grinder: `id` (`grinder-<uuid>`), `model` (a catalog id), `name`, `burrs`, `notes`, `legacy`, `revision`, `createdAt`, `updatedAt`, `archived`, `calibrations` (append-only, the last is current) and `preferred` (per-method pinned settings, each tied to a revision).
- Storage: web IndexedDB `dial` store `grinders` (revision + tombstone like the other stores; DB version +1). Android `filesDir/grinders.json` (temp file + rename). Export: optional `grinders[]` (recipe-file revision 6).
- Several instances may share a model ("C40 dom", "C40 praca").
- Owned grinders: `settings.grinders` (web) and the pref `grinders` (Android) may hold instance ids next to catalog ids. `ownedGrinders(ids, instances)` keeps known catalog ids in catalog order, then known non-archived instance ids in instance order. If none are left it gives `["c40"]`. `pickGrinder` is unchanged and works on these ids. The default grinder for recipes may be an instance id.
- Nothing is migrated automatically. A catalog id in the owned list keeps working as today.
- "Add as my grinder" creates an instance with `legacy: true` (when the model has no legacy instance yet). Its older entries for that model then count as its calibration revision 1.

### Calibration revision

`{rev, at, zeroOffset?, points?, reason?, note?}`.
- `zeroOffset` (integer, in steps, default 0) is the reading of this grinder at the model's step 0. Example: a C40 that reads 2 where the model's zero is has offset 2. Then reading 22 = model step 20 = 600 µm.
- `points` are the user's reference points `{step: reading, um}`. Examples: a feeler gauge, or "this reading matched my café's grind".
  - Two or more points replace the model curve: piecewise inside them (confidence medium, basis personal), extrapolated linearly from the end segments outside them (confidence low, `extrapolated`). An estimate ≤ 0 µm gives null.
  - One point shifts the model curve so that it passes through the point. Confidence is min(model, medium).
  - Personal points are never shown as high confidence.
- No points: the model curve at reading − `zeroOffset`. A reading below the model's zero gives null.
- `recalibrate(instance, {zeroOffset, points, note}, now)` appends `rev = last + 1`. It sets `revision + 1` and `updatedAt = now`. Earlier revisions are never edited.
- A change of `burrs` also appends a revision with the last `zeroOffset`, no points and `reason: "burrs"`. Other burrs make the old reference points and the personal ranges meaningless.
- `edit` changes `revision`/`updatedAt` only when a field changes. `archive` never changes `revision` or `calibrations`.
- `carry(instance, fromRev, step)` gives the reading on the current revision that matches an older one.
  - With offsets only it is exact: `step − old.zeroOffset + new.zeroOffset`.
  - With points it goes through µm (`exact: false`, shown with "≈").
  - Repeat of an entry from an older revision prefills the entry's own grind text, as today. It adds the hint "Kalibracja zmieniona: dziś ≈ 22 / Calibration changed: today ≈ 22". It never rewrites the entry.

### Journal (revision 8)

- At brew start (session) or draft creation (manual) with an instance: `grinderId` = its model, `grinderName` = the instance name, `grinderInstanceId` = its id, `calibrationRev` = its current revision. An older client still sees a valid model id and a readable name.
- Without an instance, nothing changes: `grinderInstanceId` and `calibrationRev` are absent.
- `grind` stays free text as typed, and editable as before. `calibrationRev` does not change when `grind` is edited later.
- An entry whose instance is deleted or archived keeps its name. Its revision is unknown on another device: it shows "kalibracja nieznana / calibration unknown" and feeds no personal range.

### Validation and import

- `validGrinderInstance` error codes:
  - `name`: blank name.
  - `calibrationRev`: revisions not 1, 2, 3… in order, or `at` decreasing.
  - `pointsOrder`: points not strictly increasing.
  - `preferredRev`: a pinned setting names a missing revision.
- An unknown `model` is valid and kept (shown by name, no µm, no conversion). A newer Dial may know the model.
- `mergeGrinderInstances(existing, imported)` uses the water-profile rule: higher `revision` wins, then a newer `updatedAt`. Invalid imports count as rejected, and new ids are appended in file order. A second `legacy` instance of one model loses `legacy` (listed in `legacyCleared`).
- Merge replaces whole records. Two devices that both recalibrated may diverge. The entries of the losing side then name a revision the instance may not have, and show "calibration unknown". This is accepted for 1.16 and named in the import summary.

## GRIND-004: observed personal range (vectors `grinder-observed.json`)

`observedRange(grinders, instances, beans, entries, query)`. The query is `{grinderId, instanceId?, calibrationRev?, method, recipeId, beanId?}`.

- **Observation:** an entry rated 4 or 5 whose `grind` parses for that grinder, with the same `grinderId` and `method`. Unrated entries are neither successes nor failures. Unparsable text ("fine") is skipped.
- **Identity:**
  - With an instance: only its entries, plus entries with no instance id when the instance is `legacy` (they count as revision 1).
  - Only one calibration revision is used (default: current). Revisions never mix, and neither do two instances of the same model.
  - Without an instance: only entries with no instance id.
- **Levels:** the first level with at least 3 observations wins.
  1. `bean`: same recipe and same `beanId` (FIX-004: only an equal `beanId` is the same coffee).
  2. `recipe-roast`: same recipe, same roast of the entry's bean.
  3. `recipe`.
  4. `method-roast`.
  5. `method`.
  - Levels without the needed query field (no bean, no roast) are skipped.
- **Statistics:** median and quartiles over the steps, with linear interpolation (h = (n − 1)·p, numpy default / R type 7).
  - The range is `round(q1)..round(q3)` in steps, shown in the grinder's notation.
  - The interquartile range ignores one-off outliers.
  - Ratings do not weight the observations.
- **Confidence:** n < 5 is low and 5–9 is medium. High needs n ≥ 10, a recipe-level match (bean, recipe-roast, recipe) and a range of at most 2 steps. A method-level range is never high.
- **Dose** is reported as the observed `[min, max]` but not filtered. A dose filter would starve the count, and the dose shifts the grind less than the bean and the recipe do. **Roast** enters through the levels.
- **Fewer than 3:** `{level: null, n, needed: 3}`. The screen says "2 z 3 ocenionych parzeń / 2 of 3 rated brews". It never shows a range.
- The grind panel shows, in this order:
  - the recipe recommendation (`grindUm`, as a setting on this grinder);
  - the estimated range (with confidence and source, GRIND-002/003);
  - the personal range: "Twoje: 22–25 · 6 parzeń · metoda" / "Yours: 22–25 · 6 brews · method level";
  - the manufacturer guidance, when the catalog has it.
  - Each line names its basis. The personal range is not a recommendation engine: `nextChange` (1.12) stays the only suggestion.

## GRIND-005: converter (vectors `grinder-convert.json`)

`convertGrind(grinders, from {grinderId, step, calibration?}, to {grinderId, calibration?})` is an optional utility (Settings → Grinders → Convert, and the recipe screen's grinder menu). It gives an approximate range, never one number.

1. The source µm interval covers half a step on each side: `a = umAt(step − 0.5)`, `b = umAt(step + 0.5)`, kept inside 0..maxStep. A null gives `no-estimate`.
2. Confidence is the lowest of the source and the target curve. It is low when the two `measure` values differ or one is unknown. Comparing a burr gap with a particle estimate is not a conversion.
3. The interval widens by the remaining uncertainty: ±5 % (high), ±10 % (medium), ±20 % (low).
4. Both ends map to the target with `stepFor` (clamped flagged). The labels use the target's notation (rotations and sub-steps, dial numbers, scale values).
5. Reasons (codes, localised on screen):
   - `burr-geometry`, always: "Różne żarna, ich geometria, wyosiowanie i obroty dają inny rozkład cząstek przy tej samej szczelinie: dokładny odpowiednik może nie istnieć." / "Different burrs, alignment and speed give a different particle distribution at the same gap, so an exact equivalent may not exist."
   - `measure-unknown` and `measure-differs`.
   - `unverified`: either model is not verified.
   - `extrapolated`: a personal curve outside its points.
   - `clamped`: the target's range ends.
6. The result reads "≈ 28–31 klików · niska pewność · źródło: …" / "≈ 28–31 clicks · low confidence · source: …". It is a starting point to taste from. Nothing is applied automatically.

Today's catalog has no `measure`, so every conversion between catalog grinders is low confidence until GRIND-001 fills it in. This is intended.

## Acceptance

- Both clients pass the four new vector files. `grinder-dial.json`, `repeat-grind.json`, `journal-grind.json` and `grinders-owned.json` stay green unchanged.
- `schema.test.ts`:
  - validates the fixtures of `grinder-model.json` against `grinders.schema.json#/$defs/grinder`;
  - validates the instances, lifecycle results and imports of `grinder-calibration.json` against `grinder-instance.schema.json`;
  - validates written entries with the new fields against `journal.schema.json`;
  - validates an export with `grinders` against `recipe-file.schema.json`.
  - In each validation list, cases of layer `schema` fail the schema and cases of layer `semantic` pass it.
- `ContractsTest` (Android) fails until `Grinder`, `JournalEntry` and `RecipeFile` have the new fields and the new `GrinderInstance` model exists. That is expected for this contract.
- Copy rules: no µm without "≈" and "estimate", no range from fewer than 3 observations, a count on every personal range, and no confidence above what the rules give.
- Not in 1.16: weighting by rating or recency, dose-normalised grind, and merging calibration revisions across devices.
