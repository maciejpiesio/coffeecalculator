# Immutable brew start configuration — FIX-006

Status: implementation contract for web and Android. This change supplies schemas, documentation and shared vectors only; client behavior described below is the next implementation task.

## Purpose and decisions

Repeat must open the brew that was captured, including its complete timeline, after the source recipe is edited or deleted. Today journal Repeat reconstructs from the current recipe and can turn a saved 251 g water plan into 252 g. Session-completion Repeat follows a separate Recent path and loses different fields. Both paths will use one immutable start configuration.

The lead settled these choices: capture at manual draft creation or session start; keep editable actual bean/grind observations separate; never fabricate snapshots for legacy entries; disclose current-recipe reconstruction; keep FILE_VERSION 1 and document old-client loss; shift overall and every explicit step temperature by the same delta; preserve stored water on unchanged Repeat. This document does not change recommendation policy, engine spec/vectors, catalog data, or formulas.

Approach: optional `JournalEntry.brewSnapshot`, described by `shared/schema/brew-snapshot.schema.json`, referencing the existing Recipe and Kasuya schemas. Keeping only scalars cannot reproduce steps/dilution. Keeping only a source recipe id depends on mutable/deleted data. Copying a second reduced recipe shape would duplicate the existing contract. A grinder model copy is unnecessary for literal setting replay and is excluded; explicit grind changes retain the existing parser's documented limits.

## Version 1 shape

| Field | Required | Meaning |
|---|---|---|
| `version` | yes | Literal 1, the nested snapshot format |
| `engine` | yes | Positive integer ENGINE at capture; provenance |
| `recipe` | yes | Full resolved, scaled Recipe, deep-copied after planning/options/temperature overrides |
| `ratio` | yes | Exact ratio in force before mass rounding, including an untouched recipe ratio |
| `input` | yes | `{mode: dose|water|beverage, value: exact grams}` of the controlling field |
| `method` | yes | `{id, absorption, yieldBased}` at capture; missing live yield flag becomes explicit false |
| `cup` | yes | Resolved planned beverage, whole grams |
| `retention` | yes | Effective extraction retention before rounding, excluding dilution |
| `kasuya` | no | Existing `{balance, strength, roast}` options, or null |
| `grinder` | no | `{id?, name?, settingText?}` at start; each optional member may be null |
| `bean` | no | `{id?, name}` at start; id may be null for free text |

Optional absent/null means no value throughout. Recipe includes historical id, method, bilingual name, source, verification, grind µm, dose/water, overall temperature, full ordered steps (`at`, cumulative `to`, `tempC`, `valve`, `durationSec`, bilingual text), time, ice, bypass, targetYield, inverted and dose/capacity warnings. No recipe lookup is needed to render or start it. Method display/icon may use current metadata when available; calculation never substitutes current absorption/yield semantics. An unknown historical method can use a generic icon and its stored id.

`retention` is the planner's value from the unrounded base: `(base.water - base.targetYield) / base.dose` for a concentrate, otherwise method absorption (yield-based methods use 0). Rounded `recipe.targetYield` need not recover that exact retention. `ratio` similarly need not equal rounded `recipe.water / recipe.dose`. Neither is reconstructed from the saved masses. Input retains the original mode/value even when another dial segment was displayed.

No session id, journal id, date, actual time, rating, taste, note, bean inventory/calibration record, parsed grind step or duplicate suggestion belongs inside this object. Journal `suggestion` already holds applied-change provenance and its source entry id. `actualSec` stays outside the planned recipe time.

## Capture, ownership and editing

1. Complete the existing valid plan, including Kasuya, dilution and temperature overrides. Deep-copy it and the exact planning context into the snapshot. Reject an invalid plan before making a manual draft or starting a session.
2. Manual: capture when the journal draft is created, before its form is edited. Session: capture when Start succeeds, persist with the session before relying on recovery. Both use the same capture rules and produce the same snapshot for the same configuration. Do not recapture when Finish or Save is pressed.
3. Keep the snapshot through pause/resume, web reload, Android process death/recovery, completion and journal save. Preserve existing journal id/date/origin behavior; snapshot contents do not depend on them. Saving the same completed session must not create a different start plan.
4. On new entries, keep the current scalar journal summary for lists and old clients. Required `recipeId`, `recipeName`, `method`, `dose`, `water`, `ratio` must equal the snapshot's recipe/id/name/method/masses and exact ratio. When present, `cup`, `tempC`, `grindUm`, `timeSec` must equal snapshot values. New writers populate all those optional summary values. Compare names/ranges structurally, not by object identity.
5. Top-level `grinderId`/`grinderName` initially reflect the start grinder. Top-level `bean`, `beanId`, `grind` initially reflect start values but remain editable actual observations, alongside rating, taste and note. They may subsequently differ from `brewSnapshot.bean`/`.grinder.settingText`. No validator requires editable observations to match the snapshot. Updating a journal observation must retain the original snapshot, even if a stale caller supplies a replacement snapshot in the update payload; patch only the existing allowed observation fields.
6. No mutable aliases: editing the source recipe, its step/name arrays, a draft, or a repeated plan must never mutate the original snapshot. A repeat creates a new draft and, on Start, a new session identity. Unchanged replay preserves the snapshot's values and original `engine` provenance. A deliberate replan records the ENGINE that produced its new result.

The snapshot records what was set at the start, not a claim about physical measurements. Correcting actual bean/grind afterwards does not silently rewrite what unchanged Repeat means. Users can deliberately choose a different bean, grinder or setting in the repeat preview; that choice belongs to the new capture.

## Repeat and deliberate changes

With a valid snapshot, journal Repeat and session-completion Repeat open a deep copy of that snapshot as a preview. Session-completion Repeat works even when no journal entry was saved; use the retained session snapshot, never whatever Last/Recent currently contains. Recipe lookup success, recipe edits, deletion, or another tab changing Recent cannot affect the result.

An unchanged preview shows/starts `recipe` and `cup` directly, with `ratio` and input controls from the snapshot. **Do not call calc, scaleTo, planBrew or kasuya merely to reopen or switch the displayed input field.** In particular, do not calculate `round(15.1 * 16.666666666666668)` to replace stored 251 g water with 252 g. Validation checks stored invariants, not reproduction through today's engine. A different supported ENGINE value does not force replanning or invalidate an otherwise valid snapshot.

Bean identity/name survives inventory finish/deletion. Show the recorded coffee and its unavailable status, without recreating inventory, decrementing missing stock or silently selecting today's bean. An explicit substitution creates a new start configuration. Grinder identity/name/text likewise survives catalog removal or changes to owned/preferred equipment. Unknown/non-numeric settings remain verbatim; unavailable equipment is shown as unavailable, with no silent fallback to the current preferred grinder. No historical calibration accuracy is promised: there is no model copy in version 1.

For "Brew again with this change", calculate the suggestion using the existing engine contract and apply its delta to a new preview based on the snapshot's start configuration. Retain the source snapshot unchanged. Display the proposed result before Start and record the applied `suggestion` only as specified by the engine (including its normal invalidation rules). Edited actual observations remain history; do not smuggle them into the immutable start plan. A deliberate substitution/edit is visible and makes a new configuration.

- Temperature: use the existing `repeatTemps` policy against snapshot temperatures, with no offset from today's recipe. Add the same delta to the overall temperature and every non-null step `tempC`. Null/absent step temperatures stay missing. Do not change steps/valves/targets/times/dilution or Kasuya roast options merely to apply a temperature delta. If any shifted explicit temperature is outside the engine's supported range, drop the entire temperature change; never partially shift or clamp it. The existing engine contract/vectors remain authoritative for boundaries and suggestion invalidation.
- Grind: change only `grinder.settingText` through existing repeatGrind/grindStep semantics using the recorded grinder id if available. Missing grinder, ambiguous/non-numeric text or no-op clamp leaves it unchanged and does not claim that a change was made. Do not invent a numeric setting from recipe µm. No model or parsed-step serialization is added.
- Ratio or a deliberate mass edit: now replan intentionally from the captured recipe and method, using stored effective retention and the controlling input mode/value (unless that field itself was edited). A ratio edit keeps that controlling field fixed. Preserve the captured timeline, text, temperature, grind range, valves and warning metadata; recompute only the masses/cumulative targets/cup affected by scaling and retention. Use both platforms' existing rounding and validation. Do not infer retention again from rounded targetYield or fetch the current recipe. Invalid results keep Start/Save disabled. An engine output change still follows normal ENGINE/version/property-vector policy.

Grind/temperature suggestions do not replan mass. For any explicit replan, capture the resulting resolved recipe/cup and new exact input/ratio/retention together at the next manual-draft/Start boundary. Changing a displayed unit is formatting only.

## Validation and compatibility

At file import and persisted-data reads, normalize known fields recursively using existing absent/null and unknown-field rules, then validate. Writers emit only schema fields. Validate a supplied snapshot as a unit: wrong types, missing required values, unsupported nested version, non-finite numbers or semantic inconsistencies invalidate the journal entry. File import skips/counts that entry as rejected under existing journal merge rules and leaves existing entries intact; storage recovery uses existing damaged-data backup/error behavior. Never strip a bad supplied snapshot to make the entry appear legacy. A newer `engine` number is not an unsupported snapshot format.

Schema validation alone is insufficient. Snapshot-aware validators also enforce:

- All nested numbers are finite, including recipe steps and optional metadata. Ratio/input positive, method absorption/retention nonnegative, engine a positive integer. No coercion of strings, booleans or null into numbers.
- Existing Recipe invariants: `at` within `timeSec`, ordered steps, nondecreasing non-null cumulative targets with last target exactly `water`, positive valid targetYield no greater than water, ordered positive integer grind range, valid source URL. Reuse shared validation rules without requiring the historical recipe or method id to exist in today's catalog. The current validRecipe catalog-membership check must not defeat historical replay.
- Resolved dose quantized to 0.1 g; water, ice, bypass and targetYield (when present) to 1 g. Binary floating comparison for dose quantization may use 1e-9 tolerance. Do not quantize input.value or ratio.
- `method.id == recipe.method`; yield-based implies absorption and retention 0 and no targetYield; without targetYield, retention equals method absorption (1e-9 tolerance). Ratio is greater than effective retention.
- `extract = floor(recipe.water - recipe.dose * retention + 0.5)` is positive; `cup == extract + (recipe.bypass ?? 0) + (recipe.ice ?? 0)`. With targetYield, it equals extract. This checks resolved consistency, without re-running planning from input/ratio. There is deliberately no assertion `water == round(dose * ratio)` or `input.value ==` a rounded result.
- When a snapshot is attached to a journal entry, enforce the scalar summary consistency rules above. Optional missing/null summary fields remain acceptable for readers. Editable observations and actualSec do not enter these checks.

No backfill: absent/null `brewSnapshot` remains legacy/incomplete, including recovered old sessions. Do not derive a historical start snapshot from mutable bean/grind observations. If the current recipe exists, legacy Repeat offers a clearly labeled reconstruction preview: identify the saved scalars/observations being reused and **which values come from the current recipe** (timeline/instructions, step temperatures/valves, ice/bypass/targetYield, warnings, source/name and any missing scalar defaults); Kasuya options and historical method semantics are unavailable. Disclose that masses/cup may be recalculated. Require a deliberate user action to continue with the reconstruction; its newly started brew can then receive a real snapshot of that new configuration. If the recipe is missing, explain why reconstruction is unavailable and disable that reconstruction action; do not synthesize steps.

FILE_VERSION remains **1**; journal schema revision becomes **6**. Both absent and explicit null snapshots are valid old entries. A snapshot-aware web→Android→web (and reverse) version-1 export round trip preserves the snapshot structurally, with null/absent equivalence and exact numeric precision. An older client drops the unknown field and **strips brewSnapshot on re-export**. This downgrade loss is accepted and documented; re-imported entries are legacy, not exact-repeat capable. There is no document migration/version bump, no bulk rewrite of old rows, and no lossless downgrade guarantee.

## Shared vectors and acceptance

`shared/test-vectors/brew-snapshot.json` is the normative next-implementation fixture set. It uses full synthetic Recipe snapshots to avoid dependence on mutable catalog data. `snapshots` maps names to full values; references in cases select a deep copy. `set` maps JSON Pointer paths to replacements (create/replace object members; array indices must exist), and `remove` lists paths to delete. Apply set then remove; they affect only that test's copy. Validation cases state whether rejection comes from schema shape or additional semantic checks. `nonFinitePaths` must each be tested with NaN, +Infinity and -Infinity in memory; these cannot be represented literally in JSON.

`capture` compares snapshot value and summary for manual/session capture. `repeat` expects the entire named snapshot unchanged despite the supplied live data/observation conditions, for both action sources. `changes` applies its change to the named snapshot: the complete result equals the original with only `expectedSet` replacements, modulo absent/null equivalence. Here `applied` means the preview actually changed, not the later engine suggestionOutcome classification; if false no suggestion is recorded. `observationEdits` patches journal observations and expects snapshot preservation. `kasuya` covers all 27 balance/strength/roast combinations at 20 g/300 g: run the existing Kasuya resolver on `snapshots.kasuya.recipe` as the synthetic base, capture the stated options and targets/times, then assert unchanged replay does not regenerate them from defaults. `legacy` specifies disclosure/reconstruction availability, without creating an old snapshot. `roundTrip` specifies persistence/transfer checks and the explicit old-client drop case.

Required implementation checks on both platforms:

1. Every valid fixture matches the schema and semantic validator; invalid fixtures are rejected at the intended layer, including malformed supplied snapshots on entries. The 251 g case remains 15.1 g / 251 g / exact ratio / 221 g cup, rather than 252 g, without replanning.
2. Manual/session capture equality; all Kasuya combinations; heterogeneous step temperatures/valves/durations; concentrate + bypass + ice; yield-based cup semantics; precision and metric/imperial display changes.
3. Recipe/method changes and recipe deletion do not affect repeat. Finished/deleted beans and missing grinders keep their identity/text, with explicit substitution only. No numeric parsing of unknown text. Each supported suggestion changes only its intended fields and never the source snapshot.
4. Note/bean/grind edits and source-recipe mutation cannot alter the snapshot. Session-completion and journal Repeat are equal even without saving the session and after Recent changes. Reload/process death preserves the captured object; an old recovered session stays legacy.
5. Snapshot-aware bidirectional file round trips preserve values. Malformed nested snapshots count as rejected journal entries without replacing existing ids. Legacy absence/null and downgrade loss show reconstruction disclosure; missing legacy recipe disables reconstruction.

Implementation reaches TS/Kotlin journal models, nested normalizers/validators and merge/export paths; manual draft capture; persisted session start/completion/recovery; journal observation stores; repeat navigation/recipe preview/planning; session-completion action; legacy/equipment disclosure and i18n; shared-vector runners; and Kotlin schema/model parity tests. Those callers, tests and fixtures are read-only in this contract task. No new dependency is required.

For this contract change run JSON parsing and `cd web && npm ci && npx vitest run src/lib/schema.test.ts`. Existing schema tests verify supported keywords/references and current writers, but do not execute the new behavioral vectors yet. Android `ContractsTest.modelsFollowTheSchema` is expected to fail until the optional JournalEntry field (and existing revision-5 suggestion parity where still missing) is implemented. No Android/device/browser behavior is claimed verified by this document.
