# Dial pre-2.0 backlog

One row per task from `.director/runs/roadmap/program.md`. State at discovery and evidence: [pre-2.0.md](pre-2.0.md).
Roles: A architecture/contracts, B coffee science/recipes, C Android, D Web, E Wear OS, F design/a11y, G recommendation engine, H grinder/water domain, I QA, J release/CI, K docs/landing/i18n, L independent review.
Statuses: DISCOVERY, READY, IN_PROGRESS, REVIEW, BLOCKED, VERIFIED, RELEASED. Nothing is VERIFIED until role L (not the implementer) checks it.
"Both" = the TS file and its Kotlin twin (CLAUDE.md golden-rule table). Every domain task ends with: vectors in `shared/test-vectors/`, `npm test` + `npm run check` in `web/`, `./gradlew testDebugUnitTest` in `android/`.

## 1.12.2 (P0)

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| FIX-001 | P0 | G,A | — | `insight.ts`/`Insight.kt`, `next-change.json`, spec beans-insight | No branch (incl. rule 8 switchLever, rule 9, Brew again) yields temp outside the method range; invalid → valid alternative or `none`; no silent clamp | Boundary vectors (100 °C sour + switch), both suites | IN_PROGRESS | ticket engine-spec (wave 1); branch `director/engine-spec` has no commits yet |
| FIX-002 | P0 | G,A | FIX-001 | same as FIX-001 | Rule 8 fires only when the previous change is visible in the entry (grind/temp differs as proposed); missing rating ≠ negative | Vectors: ignored, partial, multi-change, unrated | IN_PROGRESS | engine-spec |
| FIX-003 | P0 | G,B | FIX-001 | same + `methods.json` (policy per method, read) | Ratio/temp/grind steps per method family; espresso, moka, OXO, cold brew policies documented and validated by B | Vectors per family | IN_PROGRESS | engine-spec |
| FIX-004 | P0 | G | — | `insight.ts`/`Insight.kt` (`previousEntry`, history filter), `beans.ts`/`Beans.kt` (`bestFor`), `journal-compare.json` | Two entries without beanId are not the same coffee for nextChange; previousEntry, bestFor, nextChange use one matching rule | Vectors for null/null, id/null | IN_PROGRESS | engine-spec |
| FIX-005 | P0 | B | — | `shared/data/methods.json` (oxo-*), `recipe-descriptions.json`, new capacity vector | Every OXO recipe reviewed against source; Zuppa Lunga keeps 220 g unless source says otherwise (D-04); capacity concepts separated; maxWater still warns only (D-03) | data integrity test, capacity vectors | IN_PROGRESS | ticket oxo-audit; `director/oxo-audit` no commits yet |
| FIX-006 | P0 | A,G | — | audit doc first; then `journal.schema.json`, `journal.ts`/`Journal.kt` repeat path, `ContractsTest.kt` | Written list of values Brew again restores vs reads from current recipe; plan for immutable snapshot; UI states when current recipe values substitute history | Repeat vectors for each restorable field | IN_PROGRESS | ticket repeat-audit; `director/repeat-audit` no commits yet |
| FIX-007 | P0 | I | FIX-001..006 merged | tests only (`web/src/lib/*.test.ts`, `android/app/src/test/...`), checklist in `docs/roadmap/` | Every listed scenario has a test or a recorded manual result or is listed as unverified | Test run logs; device items only if really done | READY | — |
| FIX-008 | P1 | K | FIX-005 | `README.md`, `CLAUDE.md`, `landing/index.html`, new `scripts/catalog-counts.mjs` | Counts generated or checked by script; README lists Journal, Beans, Wear, 19 grinders | `node scripts/landing-check.mjs`, count script | READY | README stale (`README.md:24`) |
| EXTRA-001 | P0 | G | — | spec rule 9, `insight.ts`/`Insight.kt`, `next-change.json` | Rule 9 as in spec | both suites | REVIEW | `c8f1aba`, `10ad2e5`, `1c21a8c` |
| REL-1.12.2 | P0 | J,L | all above | `android/gradle.properties`, `shared/data/changelog.json` | Version 1.12.2 / code 23, changelog entry, release builds green, review done | `scripts/release.sh` only on owner command (D-14) | DISCOVERY | — |

## 1.13.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| DIST-001 | P1 | J,C,E | REL-1.12.2 | rebase of `feat/play-store`: `app/build.gradle.kts`, `wear/build.gradle.kts`, flavor dirs `src/play`, `src/github`, `WatchSection.kt`, `scripts/play-bundle.sh`, `release.sh`, `ci.yml` | Play flavor builds AAB for app and wear without Kadb/installer; github flavor unchanged; same signing key (D-12) | `./gradlew bundlePlayRelease assembleGithubRelease`, release on device | BLOCKED | branch 79 commits behind; needs owner OK to rebase and own it |
| DIST-002 | P2 | K | DIST-001 | `docs/play/listing.md`, screenshots | PL/EN copy, real screenshots, no claims beyond features | K review vs app | DISCOVERY | draft on `feat/play-store` |
| UX-001 | P1 | F,C,D | — | `ui/Onboarding.kt`, new web onboarding route, `i18n.ts`, strings | ≤ 3 optional screens, skip on page 1, one starter recipe per chosen method, no permission prompts | UI tests + screenshots PL/EN | DISCOVERY | Android 6 pages now |
| UX-002 | P1 | F,C,D | FIX-004 | `routes/+page.svelte`, `ui/Screens.kt` (Brew list) | Order active brew, last, best for active bean, favourites, gear; no empty sections; repeat in ≤ 2 taps | UI tests | DISCOVERY | — |
| UX-003 | P2 | F,C,D | — | `SessionView.svelte`, `ui/SessionScreen.kt`, `session.ts`/`Session.kt` (copy) | Pour shows step and cumulative grams; wait shows time; temp/valve changes stand out; stable layout | `session-copy.json` vectors, screenshots | DISCOVERY | — |
| UX-004 | P1 | F,I | UX-001..003 | test notes only | Matrix of section UX-004 filled with results or "unverified" | Records with dates | DISCOVERY | web QA 2026-12-18 |
| DIST-003 | P2 | K,F | DIST-001, DIST-002 | `landing/*`, `scripts/landing-*.mjs` | Messages and install paths of the program; Play link only after publication; OG + structured data | `landing-check.mjs`, Lighthouse | DISCOVERY | — |

## 1.14.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| BEAN-001 | P1 | A,C,D | FIX-004 | `bean.schema.json`, `beans.ts`/`Beans.kt`, `Model.kt`, `ContractsTest.kt`, bean forms | All fields optional, name-only bean valid, archived/finished; old beans load unchanged | schema + migration tests | DISCOVERY | — |
| BEAN-002 | P1 | A,G | BEAN-001, FIX-006 | new `inventory` module both sides, new vectors | Idempotent ledger keyed by entry id; no double deduction; no deduction for abandoned timer without confirm | Vectors: save twice, delete, edit dose, import twice | DISCOVERY | — |
| BEAN-003 | P2 | G | BEAN-002 | stats functions both sides | Values listed; estimates labelled | vectors | DISCOVERY | — |
| BEAN-004 | P2 | F,C,D | BEAN-003 | new bean detail screens | Compact layout, Start / Repeat best / Archive | UI tests | DISCOVERY | — |
| BEAN-005 | P1 | A | BEAN-001, BEAN-002 | `recipe-file.schema.json`, import/export both sides | Old files import; images handled explicitly | round-trip tests both directions | DISCOVERY | — |

## 1.15.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| WATER-001 | P1 | A,H | — | new `water-profile.schema.json`, storage both sides | CRUD, duplicate, archive, export; built-ins kept | schema + storage tests | DISCOVERY | — |
| WATER-002 | P1 | H,B | WATER-001 | `water.ts`/`Water.kt`, `water.json` vectors | Non-zero base; dilution explained; never negative salt | vectors incl. impossible targets | DISCOVERY | — |
| WATER-003 | P2 | H | WATER-002 | same | Two-source blend; says when no ratio meets both | vectors | DISCOVERY | — |
| WATER-004 | P2 | B,H | — | research doc, then `water.json` molar masses | Only independently verified compounds; hydrate states explicit | chemistry review (L) | DISCOVERY | D-09 |
| WATER-005 | P2 | H,F | WATER-002 | units, `WaterScreen.kt`, `routes/water` | Scale resolution setting, warnings, GH/KH/TDS distinct | vectors | DISCOVERY | — |
| WATER-006 | P1 | A,G | WATER-001, FIX-006 | `journal.schema.json` (water snapshot), recipe screen both sides, `diffEntries` | Immutable snapshot per entry; compare shows water | vectors + migration | DISCOVERY | — |
| WATER-007 | P3 | B,K | — | copy, docs | No machine-safety claims | review | DISCOVERY | — |

## 1.16.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| GRIND-002 | P1 | A,H | — | `grinders.schema.json`, `gear.ts`/`Gear.kt`, grind functions in `brew.ts`/`Brew.kt` | Table, multi-rotation, stepless models; source, verification, confidence | vectors per model | DISCOVERY | linear + dial exist |
| GRIND-001 | P2 | B | GRIND-002 | `grinders.json` | 35–40 only with sources; no invented coefficients | data test | DISCOVERY | 19 now |
| GRIND-003 | P1 | A,C,D | GRIND-002 | grinder instance store both sides, settings pages | Several instances per model, offset, revisions; history keeps settings | migration tests | DISCOVERY | — |
| GRIND-004 | P2 | G | GRIND-003, FIX-004 | insight both sides | Observed range with sample count | vectors | DISCOVERY | rule 9 partial |
| GRIND-005 | P3 | H | GRIND-002 | converter both sides | Ranges with confidence | vectors | DISCOVERY | — |
| GRIND-006 | P3 | F | GRIND-002 | grinder UI | Manual entry always available | UI tests | DISCOVERY | — |

## 1.17.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| ENGINE-001 | P1 | A,G | FIX-001..004 | new recommendation schema, journal link | Contract fields and statuses of the program, stored | schema + vectors | DISCOVERY | — |
| ENGINE-002 | P1 | G,B | ENGINE-001, FIX-003 | strategy modules both sides | No cross-family logic | vectors per family | DISCOVERY | — |
| ENGINE-003 | P2 | G,B | ENGINE-001 | taste tags (journal schema) | Old tags kept; defects vs positives | migration + vectors | DISCOVERY | 7 tags |
| ENGINE-004 | P2 | G | ENGINE-002, BEAN-001, WATER-006, GRIND-003 | insight both sides | Uses available context, no weak causal claims | vectors | DISCOVERY | — |
| ENGINE-005 | P1 | G | ENGINE-002 | same | ≤ 1 change, equipment-aware, "repeat" option | vectors | DISCOVERY | — |
| ENGINE-006 | P1 | G | ENGINE-001, FIX-002 | same | No oscillation, no multi-change learning, revert to best | vectors | DISCOVERY | — |
| ENGINE-007 | P2 | F,C,D | ENGINE-005 | insight UI both sides, i18n | Actions: brew with change, repeat, edit, explain, dismiss | UI tests PL/EN | DISCOVERY | — |
| ENGINE-008 | P1 | B,L | ENGINE-002 | `docs/` rule knowledge base | Each rule: scope, rationale, evidence, exceptions, vectors | L review | DISCOVERY | — |

## 1.18.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| SHARE-005 | P1 | A | — | import validation both sides | Malformed payloads rejected; never auto-start; no overwrite | fuzz/property tests | DISCOVERY | file import exists |
| SHARE-001 | P1 | A,C,D | SHARE-005 | link codec both sides, App Links, web route | Versioned fragment payload, preview, explicit import; no QR (D-06) | vectors (link round trip) | DISCOVERY | community link exists |
| SHARE-002 | P2 | F,C,D | DESIGN-002 | image renderers both sides | 3 formats, opt-in fields, notes excluded, PL diacritics | golden images | DISCOVERY | — |
| SHARE-003 | P2 | F | SHARE-001, SHARE-002, FIX-006 | passport text/image | Text + image + link, system share, clipboard | tests | DISCOVERY | — |
| SHARE-004 | P3 | A,K | SHARE-001 | spec doc + example | Spec and reference example | review | DISCOVERY | — |

## 1.19.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| STATS-001 | P2 | G,D,C | BEAN-003 | stats module both sides | Periods incl. custom range | vectors | DISCOVERY | — |
| STATS-002 | P2 | F | STATS-001 | charts | Only with enough data; text alternatives | a11y review | DISCOVERY | — |
| STATS-003 | P2 | G | STATS-001, GRIND-004, WATER-006 | insight sentences | Sample sizes, no causal wording | vectors | DISCOVERY | — |
| STATS-004 | P2 | G | WATER-006, GRIND-003 | `diffEntries` both sides | Confounders marked | `journal-compare.json` | DISCOVERY | compare exists |
| STATS-005 | P2 | A | BEAN-002 | CSV exporters | UTF-8, PL chars, numbers stable | round-trip tests | DISCOVERY | JSON only |
| STATS-006 | P3 | F | STATS-001 | annual summary | Local, optional | review | DISCOVERY | — |

## Cross-release

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| DATA-001 | P1 | B | — | audit notes `docs/roadmap/recipe-audit.md`; edits to `methods.json` per batch | Each of 57 recipes checked against primary sources or marked | data integrity test | DISCOVERY | 49/57 unverified |
| DATA-002 | P2 | A,B | DATA-001 | `recipe.schema.json`, `Model.kt`, `data.ts` | Extra provenance fields, readable to users | ContractsTest | DISCOVERY | — |
| DATA-003 | P1 | B | — | `methods.json` per listed recipe | Each listed discrepancy rechecked against current data | data test | DISCOVERY | partly fixed in 1.12.x |
| DATA-004 | P2 | A,B | DATA-002 | recipe schema + `brew.ts`/`Brew.kt` | Scaling policy per recipe; UI tells limits | vectors | DISCOVERY | — |
| DATA-005 | P3 | B | DATA-001 | `methods.json` | 75–90 sourced, differentiated recipes | data test | DISCOVERY | 57 now |
| DESIGN-001 | P2 | F | — | `docs/` inventory, screenshots | Screen inventory, platform differences documented | review | DISCOVERY | — |
| DESIGN-002 | P2 | F,A | DESIGN-001 | `app.css`, `Theme.kt`, maybe `shared/design-tokens.json` | Tokens single source or checked by test | token parity test | DISCOVERY | R-11 |
| DESIGN-003 | P2 | F | DESIGN-001 | nav in `MainActivity.kt`, `+layout.svelte` | Compact nav, modules kept | UI review | DISCOVERY | — |
| DESIGN-004 | P3 | F | — | feedback, dial | No excess feedback, reduced motion | tests | DISCOVERY | — |
| WEAR-001 | P2 | E | DIST-001 | `android/wear/**`, `wear/WearSync`, `PhoneWearService` | Real-watch verification of Data Layer; tile/complication evaluated | device record | BLOCKED | needs a real watch |
| QA-001 | P1 | I | — | tests | Coverage list of the program | CI | DISCOVERY | — |
| QA-002 | P1 | I | — | tests, legacy fixtures | Scenario matrix filled | records | DISCOVERY | — |
| QA-003 | P3 | I | — | perf scripts | Baselines 100/1k/10k entries | records | DISCOVERY | — |
| QA-004 | P1 | I,A | — | migration fixtures `shared/test-vectors/legacy/` | Idempotent, interrupted-write tests, Android↔Web round trips | tests | DISCOVERY | — |
| QA-005 | P0 | L | per task | review notes | Every critical change reviewed by L | review record | DISCOVERY | — |

## Dependency graph

```mermaid
graph LR
  FIX001[FIX-001] --> FIX002[FIX-002]
  FIX001 --> FIX003[FIX-003]
  FIX005[FIX-005] --> FIX008[FIX-008]
  FIX001 & FIX002 & FIX003 & FIX004[FIX-004] & FIX005 & FIX006[FIX-006] --> FIX007[FIX-007]
  FIX007 & FIX008 & EXTRA001[EXTRA-001] --> REL[REL-1.12.2]
  REL --> DIST001[DIST-001] --> DIST002[DIST-002] --> DIST003[DIST-003]
  FIX004 --> UX002[UX-002]
  UX001[UX-001] & UX002 & UX003[UX-003] --> UX004[UX-004]
  FIX004 --> BEAN001[BEAN-001] --> BEAN002[BEAN-002] --> BEAN003[BEAN-003] --> BEAN004[BEAN-004]
  FIX006 --> BEAN002
  BEAN001 & BEAN002 --> BEAN005[BEAN-005]
  WATER001[WATER-001] --> WATER002[WATER-002] --> WATER003[WATER-003]
  WATER002 --> WATER005[WATER-005]
  WATER001 & FIX006 --> WATER006[WATER-006]
  GRIND002[GRIND-002] --> GRIND001[GRIND-001]
  GRIND002 --> GRIND003[GRIND-003] --> GRIND004[GRIND-004]
  GRIND002 --> GRIND005[GRIND-005]
  GRIND002 --> GRIND006[GRIND-006]
  FIX004 --> GRIND004
  FIX001 & FIX002 & FIX003 & FIX004 --> ENGINE001[ENGINE-001] --> ENGINE002[ENGINE-002] --> ENGINE005[ENGINE-005] --> ENGINE007[ENGINE-007]
  ENGINE001 --> ENGINE003[ENGINE-003]
  ENGINE001 --> ENGINE006[ENGINE-006]
  ENGINE002 --> ENGINE008[ENGINE-008]
  ENGINE002 & BEAN001 & WATER006 & GRIND003 --> ENGINE004[ENGINE-004]
  SHARE005[SHARE-005] --> SHARE001[SHARE-001] --> SHARE003[SHARE-003]
  SHARE001 --> SHARE004[SHARE-004]
  DESIGN002[DESIGN-002] --> SHARE002[SHARE-002] --> SHARE003
  FIX006 --> SHARE003
  BEAN003 --> STATS001[STATS-001] --> STATS002[STATS-002]
  STATS001 & GRIND004 & WATER006 --> STATS003[STATS-003]
  WATER006 & GRIND003 --> STATS004[STATS-004]
  BEAN002 --> STATS005[STATS-005]
  STATS001 --> STATS006[STATS-006]
  DATA001[DATA-001] --> DATA002[DATA-002] --> DATA004[DATA-004]
  DATA001 --> DATA005[DATA-005]
  DESIGN001[DESIGN-001] --> DESIGN002
  DESIGN001 --> DESIGN003[DESIGN-003]
  DIST001 --> WEAR001[WEAR-001]
```

## Parallel waves (disjoint file ownership)

Rule: two tickets in one wave never own the same file. Shared hot spots that force serial work: `insight.ts`/`Insight.kt`, `journal.schema.json` + `ContractsTest.kt`, `methods.json`, `i18n.ts` + `strings.xml`, `RecipeScreen.kt` / `routes/recipe/+page.svelte`. Give each wave one owner per hot spot.

**1.12.2**
- Wave 1 (in flight): engine-spec FIX-001..004 (owns `insight.ts`, `Insight.kt`, `next-change.json`, `journal-compare.json`, spec, `beans.ts`/`Beans.kt` `bestFor`) ‖ oxo-audit FIX-005 (owns `methods.json` oxo entries, `recipe-descriptions.json`) ‖ repeat-audit FIX-006 (audit doc; if code: repeat path in `journal.ts`/`Journal.kt`, recipe screen restore; must not touch `insight.ts`).
- Wave 2: FIX-007 (tests only) ‖ FIX-008 (README, CLAUDE.md, landing, count script).
- Wave 3: REL-1.12.2 (version, changelog), L review.

**1.13.0**
- Wave 1: DIST-001 (Android build files, flavors) ‖ UX-001 (onboarding) ‖ UX-003 (session screens) ‖ DESIGN-001 (docs only).
- Wave 2: UX-002 (home screens) ‖ DIST-002 (listing docs).
- Wave 3: UX-004 (records) ‖ DIST-003 (landing).

**1.14.0**: wave 1 BEAN-001 ‖ DATA-001 batch; wave 2 BEAN-002; wave 3 BEAN-003 ‖ BEAN-005; wave 4 BEAN-004.
**1.15.0**: wave 1 WATER-001 ‖ WATER-004 (research) ‖ WATER-007 (copy); wave 2 WATER-002; wave 3 WATER-003 ‖ WATER-005 (different functions; split `water.ts` ownership by function or serialise); wave 4 WATER-006 (journal schema owner).
**1.16.0**: wave 1 GRIND-002; wave 2 GRIND-001 (data) ‖ GRIND-003 (stores) ‖ GRIND-005; wave 3 GRIND-004 ‖ GRIND-006.
**1.17.0**: wave 1 ENGINE-001; wave 2 ENGINE-002 ‖ ENGINE-003 (schema) ; wave 3 ENGINE-004/005/006 serial on `insight` (one owner) ‖ ENGINE-008 (docs); wave 4 ENGINE-007.
**1.18.0**: wave 1 SHARE-005 ‖ DESIGN-002; wave 2 SHARE-001 ‖ SHARE-002; wave 3 SHARE-003 ‖ SHARE-004.
**1.19.0**: wave 1 STATS-001 ‖ STATS-004 ‖ STATS-005; wave 2 STATS-002 ‖ STATS-003; wave 3 STATS-006.
Cross-release: DATA-* run in data-only waves (owns `methods.json`, never parallel with another `methods.json` owner); QA-001/002/004 add tests only; QA-005 (L) closes each wave.
