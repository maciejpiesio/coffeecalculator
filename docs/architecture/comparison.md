# Recorded brew comparison contract

Status (2026-12-30, source `232bcf0`): adopted and implemented on web and Android in T-120, T-127 and T-128. Review fixes T-135, T-141 (round 2) and T-147 (R3-01) are done; T-149 (R4-01..03, `466a69b`, `bb536a6`) and T-151 (duplicate Water row, `feff4b6`) are integrated and in review. Shared comparison vectors run on both platforms with pending flags retired (`696ad0e`). Learning and pair comparison follow this contract. The Statistics grind-change insight and change events do not yet: they still compare only the grinder model and setting (final review F1); the fix, T-154, is delivered and in review but not yet integrated. Implementation does not mean final independent acceptance. Adopted from the c-insight investigation (v1.20.0 baseline `3f27f3d`) with lead decisions D-15–D-18; this contract supersedes the draft’s open decisions and numeric tolerance policy. See [closure status](../roadmap/pre-2.0-closure-status.md).

## Evidence and normalization

Normalize each entry once per request, using its recorded values. Never fill history from today's recipe, water profile, bean or grinder. Each comparison field has `equal`, `different`, `unknown` or `notApplicable` evidence, original values and a source path. Two missing values remain unknown; null and absent are equivalent. Semantic defaults such as zero ice/bypass apply only inside a valid present recipe. An absent whole snapshot never means an empty/default recipe.

Return controlled changes, unknown essential controls, derived changes, observed outcome changes and metadata separately, in registry order. A human table may show both original and formatted values; formatting never establishes equality. Bypass and ice have separate mass rows and count as independent controls, including when a swap preserves cup mass; verified dose-scaled dilution remains a descendant. A dose edit verified by replanning the retained recipe counts as one independent control: scaled water, cup, dilution and pour targets may be displayed, but only a residual material recipe edit adds a recipe-definition confounder. A name is metadata, including a bean, recipe, grinder, burr display label or water profile name. Free text is retained verbatim; whitespace normalization may assist display, never establish physical identity.

Compare dose at stored 0.1 g, water/cup/dilution at stored 1 g, temperature at stored 1 °C and numeric grind at the recorded model's native increment. Use half-up quantization (`floor(value / precision + 0.5)`) on each endpoint before taking the delta. Ratio is exact, with at most absolute 1e-9 arithmetic tolerance; **never** round it to the displayed 0.1. Seconds, revisions, enums, booleans and ids compare exactly. Water chemistry/preparation numbers preserve their recorded precision (1e-9 arithmetic tolerance), never the approximate hardness bins. No inferred hardware precision or particle size.

Quantization is an application-detection rule, not permission to repair an invalid snapshot. Existing snapshot validation still requires quantized stored mass. Imported legacy dose 15.01 g and 15.04 g both map to 15.0 g for this comparison; 15.05 g maps to 15.1 g. Unsupported, zero or non-finite suggested deltas cannot be applied. After quantization, a +2 °C suggestion from 94 to 95.6 °C reaches 96; 94 to 95.4 reaches 95 and is partial. A ratio +1 target 17 never accepts 16.97 as applied.

## Parameter registry

C = controlled input, D = derived plan value, O = observed outcome, M = metadata/provenance. Classifying a value D never makes a missing source known. All journal fields and the nested recipe/snapshot controls are covered here. The order below is canonical; a collapsed UI row may summarize several paths but cannot erase their differences or unknowns.

| Field / recorded source | Class | Stored precision and comparison rule |
|---|---|---|
| `id`, `brewedAt`, `origin` | M | exact id, integer Unix ms, enum; chronology only |
| `recipeId`, snapshot `recipe.id` | C identity | exact id; disagreements are inconsistent evidence |
| `recipeName`, snapshot recipe `name` | M | PL/EN text; rename does not change recipe material identity |
| recipe definition/revision | C | captured material structure, not id alone; no revision field is added here |
| `beanId`, snapshot `bean.id`; editable `bean` | C identity / M text | exact nonempty recorded id; expose observed/start disagreement |
| bag/lot/roast at brew | unknown context | no journal reference exists; same bean profile never promises the same bag |
| `method`, snapshot recipe `method`, snapshot `method.id` | C | exact ids must agree |
| snapshot `method.absorption`, `yieldBased`, `retention` | D model context | exact recorded semantics (1e-9 for numbers); unsupported transform context is unknown |
| `dose`, snapshot recipe `dose` | C, conditionally D | 0.1 g; D only when the captured water/beverage input and a valid ratio replan uniquely determine it |
| `ratio`, snapshot `ratio` | C | exact number, 1e-9 arithmetic tolerance; snapshot ratio is authoritative, not rounded water/dose |
| snapshot `input.mode`, `input.value` | M planning provenance / transform evidence | enum and exact grams; strict replay retains both; equal resolved brews need not share UI input mode |
| `water`, snapshot recipe `water` | C or D | 1 g extraction water; espresso means yield, not input water; D only for a verified dose/ratio replan |
| `cup`, snapshot `cup`, recipe `targetYield` | D | 1 g planned output, never a measured outcome; unexplained changes signal inconsistent context |
| `tempC`, snapshot recipe `tempC` | C | 1 °C |
| snapshot recipe `steps[].tempC` | C | 1 °C, ordered explicit schedule; a temperature intervention must shift every explicit step by the same overall delta |
| `grindUm`, snapshot recipe `grindUm` | D guidance | recorded µm range; recipe guidance, not actual grind or measured particles |
| `grinderId`, snapshot grinder `id` | C identity | exact model id, never a physical device id |
| `grinderName`, snapshot grinder `name` | M | captured display text |
| `grinderInstanceId`, `calibrationRev` | C identity | exact physical id and integer revision; missing never defaults to revision 1 for learning |
| `grinderBurrs` | C context | optional immutable captured description; known different burr configuration is a confounder; text equality alone cannot establish compatible equipment |
| `grind`; snapshot grinder `settingText` | C observation / C start plan | parse native steps with recorded notation and increment; unparseable text cannot prove a numeric intervention; actual and start text remain separate evidence |
| `waterSnapshot.profileId`, `builtin`, `revision` | C provenance identity | exact namespace + id + revision; validate payload consistency |
| `waterSnapshot.name` | M | never establishes chemistry |
| `waterSnapshot.method`, `base`, `target`, `result`, `blend` | C water plan | exact numbers, salt/base semantics; result GH/KH is planned achieved hardness, not measured complete ions |
| `waterSnapshot.composition` | C water plan | optional normalized preparation per litre, described below; absent means unknown composition |
| snapshot recipe `ice`, `bypass` | C, conditionally D | 1 g each; separate controls even when cup stays equal; may be scaled descendants only under the captured recipe's dose transform |
| `timeSec`, snapshot recipe `timeSec` | C | integer planned seconds; use retained recipe time when the optional summary is absent, including steep intervention detection; never an outcome |
| snapshot recipe `steps[].at`, `to`, `durationSec`, `valve` | C, `to` conditionally D | integer seconds, 1 g cumulative targets, enum; ordered positions; `to` is derived only under a verified scaling transform |
| snapshot recipe `inverted`, snapshot `kasuya` | C | boolean and exact option values; absent inverted in a valid recipe means false |
| filter, brewer instance, basket, agitation | unknown unless structured evidence exists | not added by this schema revision; never extract them from notes or instruction text |
| recipe step `text` | C instruction context | exact PL/EN instructions; a known instruction edit is a recipe change, not proof it was physically followed |
| recipe `source`, `verified`, `verification`, `submittedBy` | M | provenance only; changing a badge does not change an experiment |
| recipe `minDose`, `maxDose`, `maxWater` | D constraints | recorded numbers; validate every candidate/apply path, retain warn-only Start/Save capacity policy |
| `actualSec` | O | integer running seconds, pauses excluded |
| `rating` | O | integer 1–5 or unknown; missing is never a failed trial |
| `taste`, `tasteDetail` | O | sets of recorded tags; sour+bitter remains conflicting observation, not an extra input |
| `note` | M | no automatic interpretation as experimental controls |
| `suggestion`, `recommendation` | M intervention provenance | kind/delta/source and event history; accepted/dismissed is not evidence of physical application |
| snapshot `version`, `engine` | M calculation context | exact integers; retained resolved plans can replay across engine versions; unsupported transformation equivalence is unknown |

## Identity rules

### Bean

Learning requires equal known, nonempty `beanId`s and nonconflicting recorded evidence. Missing ids, equal free text or two blank names never establish the same coffee. Different known ids are different profiles even if their names match. Archive/deletion does not erase retained historical ids. Import preserving ids preserves record identity; a duplicate with a new id is distinct until reconciled. Multiple bags under one beanId remain the same recorded profile, with exact bag/lot unknown. Inventory continues to use exact ids, never fuzzy name matching.

### Grinder

Model, physical instance, calibration revision and burr configuration are distinct. A summary model that conflicts with the captured start model makes equipment evidence unknown; the entry stays readable but never certifies an isolated trial or H9 transfer. A known model/instance/revision/burr change is material, even if the native setting labels are equal. Missing instance/revision is unknown for isolated learning, not an implicit physical match. Pair unknown inputs disclose missing instance or calibration when either entry records a physical unit; pairs with no recorded unit on either side retain the explicit model-only legacy caption. Equal trusted recorded instance+revision can support the same calibration despite missing old burr descriptions; disclose unknown historical burr text. Do not recover it from the current instance. A known burr difference defeats a reused tuple. Empty or whitespace-only burr text is no description; nonblank descriptions retain their exact text for conflicts.

Archived/deleted equipment retains the recorded tuple for comparison. Missing equipment needed to parse a setting or verify a known calibration conflict leaves that operation unknown/unavailable; never substitute today's default grinder. Imported conflicting calibration content for an equal tuple is unknown compatibility until resolved. A label conversion across revisions/devices is a separate estimate with source/target revision, uncertainty and range validation, never H9 transfer or proof of an isolated intervention.

### Water

Keep profile identity `(builtin, profileId)`, revision, exact recorded preparation, approximate GH/KH grouping and brewing comparability separate.

The optional `waterSnapshot.composition` contains captured `base`, `baseGramsPerLitre`, optional `salts`, optional `concentrates` and optional `gramsPerLitre`. `salts` names the profile's hardness/buffer salts. `concentrates` retains the profile's bottle strengths in ppm as CaCO3. `gramsPerLitre` is dry salt g/L in direct mode and concentrate solution g/L in concentrate mode. For blend, the salt fields are absent and outer `blend.with` plus the **resolved** fraction supplies source B. The remaining makeup water is the recorded plan's distilled diluent. Readers reject supplied compositions with missing active preparation fields, invalid nested types/enums/ranges, nonfinite or negative masses, or method-specific per-litre mass violations (1e-9 arithmetic tolerance). Every supplied composition base must agree with the outer base’s kind/GH/KH/TDS/basis (numbers within 1e-9, null and absent equivalent); source names are metadata. Blend composition requires a resolved share consistent with base mass and no inactive salt fields. Rejected journal imports use the normal invalid count and preserve existing entries; absent composition remains readable legacy evidence. Require finite nonnegative quantities and a physically valid per-litre mass balance; do not encode fictional ions or hydration states. Concentrate preparations sum base plus concentrate solution mass to at most 1000 g/L; blend base mass must match its resolved fraction. Direct preparations follow the writer’s dilute-solution approximation: base water alone is at most 1000 g/L, and nonnegative dry salts total at most 50 g/L. Existing direct-water captures remain readable. Normalize only from the captured plan, before display rounding. Batch litres and profile names are excluded from material identity. Inactive profile salt/bottle settings are excluded for blend/direct as appropriate.

Material equality means equal recorded preparation: same base properties and share, same normalized dry salt additions (convert concentrate solution using its captured strength and salt), same blend source/fraction and achieved result. Compare the base's recorded kind/GH/KH/TDS/basis, excluding its name; an unknown base ion vector stays unknown. This is **same recorded water plan**, not a claim of fully known chemistry. Different methods may be equal only if their normalized additions/base shares actually match; never assume that direct and concentrate recipes do. Zero additions do not make an inactive salt choice material.

Learning water is equal when the same profile namespace+id+revision has consistent recorded preparation, or when sufficient equal composition/preparation evidence proves equality across ids/revisions. Equal trusted legacy profile+revision with no composition on either side supports the same recorded-plan scope, labelled unknown composition; this is the deliberate legacy exception, not complete chemistry. A one-sided missing composition or reused id/revision with conflicting recorded evidence cannot prove equality. Known different GH/KH/base/blend/salts/additions is different, including when ids or names match. Different ids/revisions with missing composition are unknown, even when GH/KH match. A rename-only revision is equal only when retained preparation proves it. Deleted current profiles with intact snapshots do not change the recorded plan.

Statistics may use `(halfUp(GH,0.1), halfUp(KH,0.1))` bins, labelled “similar recorded GH/KH” / “zbliżone zapisane GH/KH”. Such a grouping never feeds learning. Equal hardness with MgSO4/NaHCO3 versus CaCl2/KHCO3 is different preparation; no ions are invented from GH/KH. Absent waterSnapshot is unknown water, including on both sides, never distilled.

### Recipe

Require recipe identity and comparable captured material definition. Same id alone is insufficient. Names/source badges are metadata; method semantics, ordered instructions, temperatures, durations, valve, dilution, inverted/Kasuya and controlled numeric inputs matter. Mask only the shown intervention and descendants proven by the captured input mode, ratio, recipe and supported calculation semantics. A dose/ratio change may scale water, pours and cup; those derived differences are not extra confounders. An independent dose change alongside a dose-mode ratio change is a second lever. One rule covers every input mode: replan the older captured snapshot at the newer ratio, first with the older captured input, then with the newer captured input (mode and value), through the production replan. The first that reproduces the newer dose (0.1 g) and water (1 g) wins. Every value equal to that replan (dose, water, cup, dilution, pour targets) is a derived descendant and never an independent change. Only the ratio, a captured input that the older input cannot explain (counted once: `dose` in dose mode, else the `input` control labelled by the newer entry's mode, "Ilość wody / Water amount" or "Napój / Cup"; `water` stays the water plan) and any field that still differs from the replan count as controlled changes. So a fixed-water ratio change derives its dose, a water or beverage input edit alone is one control, an input-mode switch that lands on the older input's replan adds no lever, and ratio plus an input edit stays confounded. The pair uses the snapshots for this, so an entry with a stale summary dose classifies alike on both platforms. Unexplained changes or missing required snapshots are not equivalent. Never compare whole snapshot JSON to reject every legitimate intervention, and never reconstruct missing history from today's recipe.

## Modes

| Mode | Identity/controls required | Output/limit |
|---|---|---|
| Strict reproducibility | captured full resolved plan, exact input provenance and engine context, bean, equipment and water evidence | recorded differences and unknowns; replay stored plan; no promise about unrecorded bag/filter/physical controls |
| Recommendation learning | known same recorded bean and water plan; compatible physical grinder context; comparable captured recipe after one validated intervention | isolated recorded experiment only; no H8/L1 from mixed/unknown context |
| Statistics | explicit beanId or labelled unidentified bucket; hardware series by instance+rev or labelled model legacy; approximate water bins allowed | descriptive associations; known/unknown control coverage remains visible |
| Human comparison | any two entries | show controlled, derived, observed and metadata rows plus unknowns; a short diff never implies causal isolation |
| Legacy | preserve original recorded values and ids | no backfill; disclose unknown recipe/composition/burr/device evidence and reconstructed Repeat |

`previousEntry`/`previousIndex` are **descriptive chronology** within recipeId and bean state. Missing-id chronology may remain, labelled unidentified coffee; it is not a learning predecessor. A learning predecessor must additionally satisfy known bean/water/recipe/equipment controls. Use explicit mode/evidence at callers so a chronological id cannot accidentally teach H8/L1. Strictly earlier timestamps only; newest earlier time, then id lexicographically ascending. The same bean profile across bags is still only profile scope.

Human pair tables disclose physical grinder unit, calibration, known burr changes, residual recipe-plan edits and equal-hardness preparation changes alongside the scalar rows. A changed start grind is shown separately when the recorded actual grind is unchanged; native-setting evidence, not the display text, decides whether it counts as a grind change. Pair confounding uses these recorded controls, never approximate statistics bins. A recipe-plan row summarizes edits left after the displayed ratio, temperature, steep and dilution transforms; planned time remains explicit within the same recipe. Missing inputs have their own line; tables do not count missing or omitted controls as unchanged. Grinder model-only legacy scope, unidentified coffee/profile scope and approximate GH/KH groups have short localized captions.

## Intervention outcome and learning

Keep `suggestionOutcome` enums: application `applied | partial | ignored | mixed | unknown`; result `improved | unchanged | worsened | unknown`. Evaluate raw rating result independently: both rated gives their ordering, either missing gives unknown. Association is not attribution.

Application precedence:

1. Compare **all** recorded controls/identities. Any known unrelated change makes `mixed`, including wrong bean/recipe, water, device/revision/burrs, exact ratio, independent dose, step temperatures/valves/durations, planned time, method options, ice/bypass. This takes precedence over ignored, partial and missing context.
2. With no known confounder, essential missing context or an unmeasurable/unsupported lever makes `unknown`. Missing both sides does not prove a held control.
3. With sufficient compatible recorded context and a valid target: zero or opposite movement is `ignored`; same direction but a different target is `partial`; the exact target at the registry precision is `applied`.
4. Only deterministic descendants of the **validated** intervention are excluded as confounders. Measured running time, ratings and taste are outcomes, never extra controlled inputs.

H8 may switch lever only after isolated applied data with known unchanged/worsened ratings. L1 “tried” and oscillation prevention require known ratings and complete comparable controls excluding exactly the target lever and its verified descendants. Mixed, partial and unknown do not teach either rule. Conflicting taste tags stay observations and follow existing conservative strategy. Keep temperature/step limits, capacity checks and the valid method heuristic on fallback. A dismissal/acceptance event never proves application. Applied with missing rating remains applied/result unknown; unknown application is inconclusive, never failure.

## H9 best grind

Select only strictly earlier, higher-rated, parseable native grind settings in the valid heuristic direction and legal range, for the same known bean/water and comparable captured recipe/other controls. Require the same model, physical instance and calibration revision, with no known burr/calibration conflict. If both sides have no instance, allow the same known model as **labelled legacy model scope** only; do not mix instance and model-only evidence, and do not treat a missing model as a wildcard. This H9 legacy transfer exception does not certify an isolated H8/L1 trial. Missing essential recipe/water evidence still skips H9.

Order candidates by rating descending, brewedAt descending, id ascending. Revalidate the chosen target after replacing the normal notch. Incompatible, unknown or invalid targets fall back to the valid method heuristic (or none at its limit), never a speculative cross-device conversion. A whole-brew historical revert is a separate action with its equipment requirements disclosed.

## BUG-008: grind for Brew again

Plain unchanged Repeat uses the immutable start snapshot. Journal “Brew again with this grind change” uses the **recorded actual** `JournalEntry.grind`, parsed with that entry's compatible grinder, as the baseline for the requested native step delta. It must not depend on snapshot `grinder.settingText` being populated before the post-brew form was filled. A known actual value wins for this explicit intervention, even when different from the start text. Clone the start snapshot, apply that baseline/delta to the new clone, validate target/range/equipment, and carry the target into preview and the next start. Never mutate the source entry/snapshot. Do not change the recipe's µm guidance range to pretend a target was applied.

For K6 actual 40 clicks and delta -3, the next start must contain 37 clicks even when the source start setting is absent. If actual grind is missing/unparseable or the recorded equipment is incompatible/unavailable, report the change unavailable with the reason; never silently show the unchanged recipe range as a successfully applied suggestion. A snapshot-only completion action without a saved entry can use its captured start setting; it cannot invent a post-brew actual observation. `repeat-grind.json`'s existing text arithmetic remains valid; the action orchestration regression lives in `comparison.json`.

## Shared vectors and adoption

`shared/test-vectors/comparison.json` is the language-neutral executable acceptance contract. `base` is a complete pair. Each case recursively overlays `input` onto `base`: objects merge, arrays/scalars/null replace. No live library is consulted. `history` arrays contain complete entries. `expected` names the operation(s) to assert: `outcome`, `change`, `diff`, `previous`, `repeat`. `repeat` tests the journal action's resulting start setting and application flag, not just text arithmetic; the runners exercise the journal repeat action, including recorded post-brew actual grind (BUG-008). No domain fix is hidden in the test adapter.

Both runners validate fixture shape and execute the adopted behavior cases. Pending flags were retired only after web/Android parity; new regression cases must run rather than be hidden behind `test.todo`, weakened assertions or pending-green results. Composition capture, validation, recursive normalization, import/export preservation and comparison callers are implemented. Never backfill old entries from mutable libraries.

The original inventory below is retained as historical handoff evidence, not a current skip list. The executable vector files and runners are authoritative for current case names and totals.

## Performance

Preserve the 1.19.1 indexed `previousIndex`: O(n) group construction/storage after one sort, with binary search lookups (current overall O(n log n), not literally O(n)). No per-entry filter/sort over the whole history, nested all-history comparisons or repeated whole-snapshot JSON hashing. Normalize structural/water keys once per entry/request and retain full-history predecessor lookup outside the visible date range, tie handling and timezone semantics. Keep existing 100/1k/10k guards; 50k observational baselines belong to PERF-002, not a new unmeasured threshold or a storage/dependency rewrite.

## Original pending case inventory (historical)

At the contract handoff, the cases below carried `pending: true` and their files carried `pendingImplementation: true`. These flags have since been removed after both implementations passed; totals below record the original inventory, not the current suite.

- `comparison.json` `cases` (96): `only-temp`, `only-grind`, `temp-water`, `grind-water`, `water-missing-entry`, `water-missing-both`, `water-deleted-profile`, `instance-change`, `calibration-change`, `burrs-change`, `burr-revision-change`, `grinder-model-change`, `legacy-grinder-learning`, `missing-revision`, `legacy-burr-text`, `retained-instance`, `imported-identity`, `water-other-id-equal`, `water-rename-revision`, `water-same-name-different`, `water-equal-hardness-other-salts`, `water-different-additions`, `water-approximate-only`, `water-legacy-plan`, `water-legacy-rename`, `water-one-composition`, `water-exact-hardness`, `bean-missing-different-text`, `bean-missing-same-text`, `bean-missing-blank`, `bean-different-id`, `bean-known-missing`, `bean-retained-profile`, `bean-multiple-bags`, `step-temperature`, `step-valve`, `step-duration`, `step-timing`, `step-instruction`, `planned-time`, `recipe-inverted`, `recipe-identity`, `exact-ratio`, `recipe-snapshot-missing`, `dose-independent`, `ratio-derived-water`, `ratio-plus-dose`, `ratio-water-mode`, `ice-bypass`, `actual-time`, `rating-missing`, `rating-source-missing`, `target-ignored`, `target-partial`, `target-opposite`, `ignored-plus-water`, `unknown-grind-plus-water`, `conflicting-tastes`, `temp-stored-precision-applied`, `temp-stored-precision-partial`, `ratio-not-display-tolerance`, `dose-subprecision`, `dose-half-up`, `h9-compatible`, `h9-other-instance`, `h9-other-revision`, `h9-other-burrs`, `h9-missing-model`, `h9-recipe-revision`, `h9-water-change`, `h9-bean-change`, `h9-legacy-model`, `h9-one-legacy`, `h9-missing-recipe`, `h9-tie`, `h8-isolated-failure`, `h8-mixed-water`, `h8-unknown-water`, `l1-oscillation`, `l1-water-confounder`, `l1-equipment-confounder`, `l1-recipe-confounder`, `l1-unrated`, `chronology-unidentified`, `chronology-equal-time`, `chronology-tie`, `human-exact-ratio`, `repeat-postbrew-k6`, `repeat-actual-wins`, `repeat-unparseable`, `temp-other-instance`, `water-base-change`, `h9-recipe-id`, `temp-missing-rating`, `target-zero`, `target-grind-unrecorded`.
- `suggestion-outcome.json` `cases` (14): `grind applied, same rating`, `grind applied, better`, `grind applied, worse`, `grind applied, entry unrated`, `grind applied, source unrated`, `ignored: same grind`, `ignored: opposite direction`, `partial: best -3, turned -1`, `partial: more than suggested`, `unknown: other grinder`, `temp applied`, `temp partial`, `ratio applied`, `ratio applied within 0.05`.
- `next-change.json` `cases` (10): `switch lever: sour again, no better`, `best: back to the best grind`, `best: highest rating, newest of a tie`, `best: history entry without grinder counts`, `best: unrecognised history grind skipped`, `best: entry without rating`, `best before switch lever`, `switch lever at 98 gives 100`, `switch lever: worse rating switches`, `recorded suggestion applied switches`.
- `dial-in-decision.json` `cases` (7): `best grind of this coffee`, `applied grind change did not help: switch to temperature`, `failed intervention: 19 was worse, change the temperature instead`, `oscillation: 20 was sour at the same rating`, `tried and no other lever: go back to the best brew`, `tried, no other lever, no better brew: one more brew`, `tried ratio has no other lever: one more brew`.
- `stats-trends.json` `cases` (4): `all time: month buckets`, `last 30 days: day buckets`, `last 90 days: week buckets`, `last 7 days: too few for most charts`.
- `stats-compare.json` `pairs` (4): `one change: grind only`, `water and temperature: confounded`, `different recipe, bean, grinder and more`, `order of the arguments does not matter`.
- `stats-compare.json` `lastVsBest` (2): `Kenya V60: best is k03, grind and water differ`, `Colombia Chemex: best is c07, grind differs`.
- `stats-compare.json` `groups` (2): `V60 one cup across waters`, `no water picked: nothing`.
- `journal-compare.json` `diff` (1): `dose and water equal after rounding, ratio differs; "" and [] equal absent`.
