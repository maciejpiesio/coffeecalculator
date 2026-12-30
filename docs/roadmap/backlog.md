# Dial pre-2.0 backlog

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

One row per task from `.director/runs/roadmap/program.md`. Statuses updated by the final audit on 2026-12-27 at v1.19.0 ([pre-2.0-final-audit.md](pre-2.0-final-audit.md)); discovery state: [pre-2.0.md](pre-2.0.md).
RELEASED = merged and tagged with tests green; it does not mean seen on a device. Open hardware checks (UV-*) and defects (RI-*): [remaining-issues.md](remaining-issues.md).
Roles: A architecture/contracts, B coffee science/recipes, C Android, D Web, E Wear OS, F design/a11y, G recommendation engine, H grinder/water domain, I QA, J release/CI, K docs/landing/i18n, L independent review.
Statuses: DISCOVERY, READY, IN_PROGRESS, REVIEW, BLOCKED, VERIFIED, RELEASED. Nothing is VERIFIED until role L (not the implementer) checks it.
"Both" = the TS file and its Kotlin twin (CLAUDE.md golden-rule table). Every domain task ends with: vectors in `shared/test-vectors/`, `npm test` + `npm run check` in `web/`, `./gradlew testDebugUnitTest` in `android/`.

## 1.12.2 (P0)

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| FIX-001 | P0 | G,A | — | `insight.ts`/`Insight.kt`, `next-change.json`, spec beans-insight | No branch (incl. rule 8 switchLever, rule 9, Brew again) yields temp outside the method range; invalid → valid alternative or `none`; no silent clamp | Boundary vectors (100 °C sour + switch), both suites | RELEASED | v1.12.2 `2941039`, PR #30; step temperatures both ways in v1.12.3 `e9709ad`, PR #31 |
| FIX-002 | P0 | G,A | FIX-001 | same as FIX-001 | Rule 8 fires only when the previous change is visible in the entry (grind/temp differs as proposed); missing rating ≠ negative | Vectors: ignored, partial, multi-change, unrated | RELEASED | v1.12.2 `2941039`, PR #30; `JournalEntry.suggestion` |
| FIX-003 | P0 | G,B | FIX-001 | same + `methods.json` (policy per method, read) | Ratio/temp/grind steps per method family; espresso, moka, OXO, cold brew policies documented and validated by B | Vectors per family | RELEASED | v1.12.2 `2941039`, PR #30; vectors `change-policy.json` |
| FIX-004 | P0 | G | — | `insight.ts`/`Insight.kt` (`previousEntry`, history filter), `beans.ts`/`Beans.kt` (`bestFor`), `journal-compare.json` | Two entries without beanId are not the same coffee for nextChange; previousEntry, bestFor, nextChange use one matching rule | Vectors for null/null, id/null | RELEASED | v1.12.2 `2941039`, PR #30; same coffee = equal `beanId` |
| FIX-005 | P0 | B | — | `shared/data/methods.json` (oxo-*), `recipe-descriptions.json`, new capacity vector | Every OXO recipe reviewed against source; Zuppa Lunga keeps 220 g unless source says otherwise (D-04); capacity concepts separated; maxWater still warns only (D-03) | data integrity test, capacity vectors | RELEASED | v1.12.2 `2941039`, PR #30; `f96d3bd`, `capacity.json` |
| FIX-006 | P0 | A,G | — | audit doc first; then `journal.schema.json`, `journal.ts`/`Journal.kt` repeat path, `ContractsTest.kt` | Written list of values Brew again restores vs reads from current recipe; plan for immutable snapshot; UI states when current recipe values substitute history | Repeat vectors for each restorable field | RELEASED | v1.12.2 `2941039`, PR #30; `brewSnapshot`; UI unverified (UV-01) |
| FIX-007 | P0 | I | FIX-001..006 merged | tests only (`web/src/lib/*.test.ts`, `android/app/src/test/...`), checklist in `docs/roadmap/` | Every listed scenario has a test or a recorded manual result or is listed as unverified | Test run logs; device items only if really done | RELEASED | v1.12.2 `2941039`, PR #30; [fix-007-checklist.md](fix-007-checklist.md); device column not done (UV-09) |
| FIX-008 | P1 | K | FIX-005 | `README.md`, `CLAUDE.md`, `landing/index.html`, new `scripts/catalog-counts.mjs` | Counts generated or checked by script; README lists Journal, Beans, Wear, 19 grinders | `node scripts/landing-check.mjs`, count script | RELEASED | v1.12.2 `2941039`, PR #30; `scripts/catalog-counts.mjs`; README behind 1.15+ (RI-06) |
| EXTRA-001 | P0 | G | — | spec rule 9, `insight.ts`/`Insight.kt`, `next-change.json` | Rule 9 as in spec | both suites | RELEASED | v1.12.2 `2941039`, PR #30; rule 9 |
| REL-1.12.2 | P0 | J,L | all above | `android/gradle.properties`, `shared/data/changelog.json` | Version 1.12.2 / code 23, changelog entry, release builds green, review done | `scripts/release.sh` only on owner command (D-14) | RELEASED | v1.12.2 `2941039`, PR #30; GitHub release 2026-12-26; 1.12.3 followed |

## 1.13.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| DIST-001 | P1 | J,C,E | REL-1.12.2 | rebase of `feat/play-store`: `app/build.gradle.kts`, `wear/build.gradle.kts`, flavor dirs `src/play`, `src/github`, `WatchSection.kt`, `scripts/play-bundle.sh`, `release.sh`, `ci.yml` | Play flavor builds AAB for app and wear without Kadb/installer; github flavor unchanged; same signing key (D-12) | `./gradlew bundlePlayRelease assembleGithubRelease`, release on device | RELEASED | v1.13.0 `f5f2712`, PR #32; `play` flavor, `bundlePlayRelease` OK in the audit; not published (RI-04) |
| DIST-002 | P2 | K | DIST-001 | `docs/play/listing.md`, screenshots | PL/EN copy, real screenshots, no claims beyond features | K review vs app | RELEASED | v1.13.0 `f5f2712`, PR #32; listing describes 1.12.3 (RI-02) |
| UX-001 | P1 | F,C,D | — | `ui/Onboarding.kt`, new web onboarding route, `i18n.ts`, strings | ≤ 3 optional screens, skip on page 1, one starter recipe per chosen method, no permission prompts | UI tests + screenshots PL/EN | RELEASED | v1.13.0 `f5f2712`, PR #32; Android UI unverified (UV-02) |
| UX-002 | P1 | F,C,D | FIX-004 | `routes/+page.svelte`, `ui/Screens.kt` (Brew list) | Order active brew, last, best for active bean, favourites, gear; no empty sections; repeat in ≤ 2 taps | UI tests | RELEASED | v1.13.0 `f5f2712`, PR #32; `home-sections.json` |
| UX-003 | P2 | F,C,D | — | `SessionView.svelte`, `ui/SessionScreen.kt`, `session.ts`/`Session.kt` (copy) | Pour shows step and cumulative grams; wait shows time; temp/valve changes stand out; stable layout | `session-copy.json` vectors, screenshots | RELEASED | v1.13.0 `f5f2712`, PR #32; `session-copy.json` |
| UX-004 | P1 | F,I | UX-001..003 | test notes only | Matrix of section UX-004 filled with results or "unverified" | Records with dates | RELEASED | v1.13.0 `f5f2712`, PR #32; web matrix done; Android column unverified (UV-12); follow-ups RI-25 |
| DIST-003 | P2 | K,F | DIST-001, DIST-002 | `landing/*`, `scripts/landing-*.mjs` | Messages and install paths of the program; Play link only after publication; OG + structured data | `landing-check.mjs`, Lighthouse | RELEASED | v1.13.0 `f5f2712`, PR #32; OG + JSON-LD; landing PRs #33, #34, #37 |

## 1.14.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| BEAN-001 | P1 | A,C,D | FIX-004 | `bean.schema.json`, `beans.ts`/`Beans.kt`, `Model.kt`, `ContractsTest.kt`, bean forms | All fields optional, name-only bean valid, archived/finished; old beans load unchanged | schema + migration tests | RELEASED | v1.14.0 `8f98b28`, PR #35 |
| BEAN-002 | P1 | A,G | BEAN-001, FIX-006 | new `inventory` module both sides, new vectors | Idempotent ledger keyed by entry id; no double deduction; no deduction for abandoned timer without confirm | Vectors: save twice, delete, edit dose, import twice | RELEASED | v1.14.0 `8f98b28`, PR #35; `bean-inventory.json` |
| BEAN-003 | P2 | G | BEAN-002 | stats functions both sides | Values listed; estimates labelled | vectors | RELEASED | v1.14.0 `8f98b28`, PR #35; `bean-stats.json` |
| BEAN-004 | P2 | F,C,D | BEAN-003 | new bean detail screens | Compact layout, Start / Repeat best / Archive | UI tests | RELEASED | v1.14.0 `8f98b28`, PR #35; Android layout unverified (UV-03) |
| BEAN-005 | P1 | A | BEAN-001, BEAN-002 | `recipe-file.schema.json`, import/export both sides | Old files import; images handled explicitly | round-trip tests both directions | RELEASED | v1.14.0 `8f98b28`, PR #35; recipe-file revision 4; picker exchange unverified |

## 1.15.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| WATER-001 | P1 | A,H | — | new `water-profile.schema.json`, storage both sides | CRUD, duplicate, archive, export; built-ins kept | schema + storage tests | RELEASED | v1.15.0 `fb98107`, PR #36 |
| WATER-002 | P1 | H,B | WATER-001 | `water.ts`/`Water.kt`, `water.json` vectors | Non-zero base; dilution explained; never negative salt | vectors incl. impossible targets | RELEASED | v1.15.0 `fb98107`, PR #36; `water-base.json` |
| WATER-003 | P2 | H | WATER-002 | same | Two-source blend; says when no ratio meets both | vectors | RELEASED | v1.15.0 `fb98107`, PR #36; `water-blend.json` |
| WATER-004 | P2 | B,H | — | research doc, then `water.json` molar masses | Only independently verified compounds; hydrate states explicit | chemistry review (L) | RELEASED | v1.15.0 `fb98107`, PR #36; chemistry review in the water-lab spec; KHCO3, CaCl2·2H2O |
| WATER-005 | P2 | H,F | WATER-002 | units, `WaterScreen.kt`, `routes/water` | Scale resolution setting, warnings, GH/KH/TDS distinct | vectors | RELEASED | v1.15.0 `fb98107`, PR #36; `SCALES` 1/0.1/0.01/0.001 |
| WATER-006 | P1 | A,G | WATER-001, FIX-006 | `journal.schema.json` (water snapshot), recipe screen both sides, `diffEntries` | Immutable snapshot per entry; compare shows water | vectors + migration | RELEASED | v1.15.0 `fb98107`, PR #36; `waterSnapshot` |
| WATER-007 | P3 | B,K | — | copy, docs | No machine-safety claims | review | RELEASED | v1.15.0 `fb98107`, PR #36; no machine targets |

## 1.16.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| GRIND-002 | P1 | A,H | — | `grinders.schema.json`, `gear.ts`/`Gear.kt`, grind functions in `brew.ts`/`Brew.kt` | Table, multi-rotation, stepless models; source, verification, confidence | vectors per model | RELEASED | v1.16.0 `b4e8358`, PR #38; grinders schema revision 3 |
| GRIND-001 | P2 | B | GRIND-002 | `grinders.json` | 35–40 only with sources; no invented coefficients | data test | RELEASED | v1.16.0 `b4e8358`, PR #38; 34 grinders, 16 verified, 10 notation-only |
| GRIND-003 | P1 | A,C,D | GRIND-002 | grinder instance store both sides, settings pages | Several instances per model, offset, revisions; history keeps settings | migration tests | RELEASED | v1.16.0 `b4e8358`, PR #38; `grinder-instance.schema.json` |
| GRIND-004 | P2 | G | GRIND-003, FIX-004 | insight both sides | Observed range with sample count | vectors | RELEASED | v1.16.0 `b4e8358`, PR #38; `grinder-observed.json` |
| GRIND-005 | P3 | H | GRIND-002 | converter both sides | Ranges with confidence | vectors | RELEASED | v1.16.0 `b4e8358`, PR #38; `grinder-convert.json` |
| GRIND-006 | P3 | F | GRIND-002 | grinder UI | Manual entry always available | UI tests | RELEASED | v1.16.0 `b4e8358`, PR #38; UI unverified on Android (UV-05) |

## 1.17.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| ENGINE-001 | P1 | A,G | FIX-001..004 | new recommendation schema, journal link | Contract fields and statuses of the program, stored | schema + vectors | RELEASED | v1.17.0 `0b175d8`, PR #39; `recommendation.schema.json` |
| ENGINE-002 | P1 | G,B | ENGINE-001, FIX-003 | strategy modules both sides | No cross-family logic | vectors per family | RELEASED | v1.17.0 `0b175d8`, PR #39; `dial-in-strategy.json` |
| ENGINE-003 | P2 | G,B | ENGINE-001 | taste tags (journal schema) | Old tags kept; defects vs positives | migration + vectors | RELEASED | v1.17.0 `0b175d8`, PR #39; `taste-model.json`, journal revision 9 |
| ENGINE-004 | P2 | G | ENGINE-002, BEAN-001, WATER-006, GRIND-003 | insight both sides | Uses available context, no weak causal claims | vectors | RELEASED | v1.17.0 `0b175d8`, PR #39; `dial-in-context.json` |
| ENGINE-005 | P1 | G | ENGINE-002 | same | ≤ 1 change, equipment-aware, "repeat" option | vectors | RELEASED | v1.17.0 `0b175d8`, PR #39; `dial-in-decision.json` |
| ENGINE-006 | P1 | G | ENGINE-001, FIX-002 | same | No oscillation, no multi-change learning, revert to best | vectors | RELEASED | v1.17.0 `0b175d8`, PR #39; learning guards |
| ENGINE-007 | P2 | F,C,D | ENGINE-005 | insight UI both sides, i18n | Actions: brew with change, repeat, edit, explain, dismiss | UI tests PL/EN | RELEASED | v1.17.0 `0b175d8`, PR #39; UI unverified on Android (UV-06) |
| ENGINE-008 | P1 | B,L | ENGINE-002 | `docs/` rule knowledge base | Each rule: scope, rationale, evidence, exceptions, vectors | L review | RELEASED | v1.17.0 `0b175d8`, PR #39; `shared/data/dial-in-rules.json` |

## 1.18.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| SHARE-005 | P1 | A | — | import validation both sides | Malformed payloads rejected; never auto-start; no overwrite | fuzz/property tests | RELEASED | v1.18.0 `c46c46e`, PR #40; `share-import.json` |
| SHARE-001 | P1 | A,C,D | SHARE-005 | link codec both sides, App Links, web route | Versioned fragment payload, preview, explicit import; no QR (D-06) | vectors (link round trip) | RELEASED | v1.18.0 `c46c46e`, PR #40; App Links unverified (UV-07) |
| SHARE-002 | P2 | F,C,D | DESIGN-002 | image renderers both sides | 3 formats, opt-in fields, notes excluded, PL diacritics | golden images | RELEASED | v1.18.0 `c46c46e`, PR #40; cards use palette tokens without DESIGN-002; Android rendering unverified |
| SHARE-003 | P2 | F | SHARE-001, SHARE-002, FIX-006 | passport text/image | Text + image + link, system share, clipboard | tests | RELEASED | v1.18.0 `c46c46e`, PR #40; `share-passport.json` |
| SHARE-004 | P3 | A,K | SHARE-001 | spec doc + example | Spec and reference example | review | RELEASED | v1.18.0 `c46c46e`, PR #40; `docs/sharing/roaster-example.json` |

## 1.19.0

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| STATS-001 | P2 | G,D,C | BEAN-003 | stats module both sides | Periods incl. custom range | vectors | RELEASED | v1.19.0 `790dc8b`, PR #41; `stats-period.json` |
| STATS-002 | P2 | F | STATS-001 | charts | Only with enough data; text alternatives | a11y review | RELEASED | v1.19.0 `790dc8b`, PR #41; value tables; screen readers unverified (UV-08) |
| STATS-003 | P2 | G | STATS-001, GRIND-004, WATER-006 | insight sentences | Sample sizes, no causal wording | vectors | RELEASED | v1.19.0 `790dc8b`, PR #41; `stats-insights.json` |
| STATS-004 | P2 | G | WATER-006, GRIND-003 | `diffEntries` both sides | Confounders marked | `journal-compare.json` | RELEASED | v1.19.0 `790dc8b`, PR #41; `stats-compare.json` |
| STATS-005 | P2 | A | BEAN-002 | CSV exporters | UTF-8, PL chars, numbers stable | round-trip tests | RELEASED | v1.19.0 `790dc8b`, PR #41; `stats-export.json`; Excel/LibreOffice unverified |
| STATS-006 | P3 | F | STATS-001 | annual summary | Local, optional | review | RELEASED | v1.19.0 `790dc8b`, PR #41; `stats-year.json` |

## Cross-release

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| DATA-001 | P1 | B | — | audit notes `docs/roadmap/recipe-audit.md`; edits to `methods.json` per batch | Each of 57 recipes checked against primary sources or marked | data integrity test | READY | not started: 5/57 verified, no audit file (RI-20) |
| DATA-002 | P2 | A,B | DATA-001 | `recipe.schema.json`, `Model.kt`, `data.ts` | Extra provenance fields, readable to users | ContractsTest | DISCOVERY | waits for DATA-001 (RI-21) |
| DATA-003 | P1 | B | — | `methods.json` per listed recipe | Each listed discrepancy rechecked against current data | data test | READY | only OXO rechecked (`f96d3bd`, 1.12.2) |
| DATA-004 | P2 | A,B | DATA-002 | recipe schema + `brew.ts`/`Brew.kt` | Scaling policy per recipe; UI tells limits | vectors | DISCOVERY | waits for DATA-002 (RI-21) |
| DATA-005 | P3 | B | DATA-001 | `methods.json` | 75–90 sourced, differentiated recipes | data test | DISCOVERY | 57 recipes (RI-21) |
| DESIGN-001 | P2 | F | — | `docs/` inventory, screenshots | Screen inventory, platform differences documented | review | READY | web screens covered by the UX-004 matrix only; no Android screenshots (RI-24) |
| DESIGN-002 | P2 | F,A | DESIGN-001 | `app.css`, `Theme.kt`, maybe `shared/design-tokens.json` | Tokens single source or checked by test | token parity test | READY | no parity test (RI-23) |
| DESIGN-003 | P2 | F | DESIGN-001 | nav in `MainActivity.kt`, `+layout.svelte` | Compact nav, modules kept | UI review | DISCOVERY | not started (RI-24) |
| DESIGN-004 | P3 | F | — | feedback, dial | No excess feedback, reduced motion | tests | READY | web reduced motion passes (UX-004); Android unverified |
| WEAR-001 | P2 | E | DIST-001 | `android/wear/**`, `wear/WearSync`, `PhoneWearService` | Real-watch verification of Data Layer; tile/complication evaluated | device record | BLOCKED | needs a real watch (UV-10); no Wear feature in 1.12.2–1.19.0 except Play versionCode `1fac383` |
| QA-001 | P1 | I | — | tests | Coverage list of the program | CI | IN_PROGRESS | unit/vector tests: web 3372, Android 237 per flavor, wear 8 (audit 2026-12-27); no e2e or instrumentation (RI-26) |
| QA-002 | P1 | I | — | tests, legacy fixtures | Scenario matrix filled | records | IN_PROGRESS | FIX-007 sweeps; device rows open (UV-09) |
| QA-003 | P3 | I | — | perf scripts | Baselines 100/1k/10k entries | records | IN_PROGRESS | web stats baseline 100/1k/10k in the final audit §6.10; device metrics none (RI-27); defect RI-01 |
| QA-004 | P1 | I,A | — | migration fixtures `shared/test-vectors/legacy/` | Idempotent, interrupted-write tests, Android↔Web round trips | tests | READY | no real legacy fixtures (RI-28) |
| QA-005 | P0 | L | per task | review notes | Every critical change reviewed by L | review record | IN_PROGRESS | Codex review (PR #30), chemistry review (#36), science review (#39), final audit (2026-12-27) |

## 1.19.1 (proposed by the final audit)

| ID | Pri | Role | Deps | Owned files | Acceptance | Verification | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| HARD-001 | P1 | G,D,C | — | `stats.ts`/`Stats.kt` `trends` | Linear in journal size; `stats-trends.json` unchanged; 10k entries < 500 ms on CI | both suites + timing guard | READY | RI-01 (4,449 ms at 10k on web) |
| HARD-002 | P1 | K | — | `shared/data/changelog.json` | Dates equal tag dates | `ChangelogTest` | READY | RI-05 |
| HARD-003 | P1 | K | — | `README.md`, `landing/privacy/index.html`, `CLAUDE.md` | Describe 1.19; privacy covers photos, links, cards, CSV | `landing-check.mjs` | READY | RI-06, RI-07, RI-08 |
| HARD-004 | P0 | J,K | HARD-003 | `docs/play/*` | Answers and listing match the 1.19 `play` flavor; owner decides IARC sharing answer | owner review | DONE | RI-02; PR #44, owner answered "users can share content" |
| HARD-005 | P2 | D,B | — | `vite.config.ts`, `shared/data/water.json` | No duplicate precache warning; water provenance URLs point at read pages | build log, data test | READY | RI-10, RI-11, RI-13 |
| DEVICE-001 | P0 | I | HARD-001..003 | `docs/roadmap/device-pass-<date>.md` | Every UV row recorded pass/fail with date on CPH2581 | record | BLOCKED | needs the owner's phone (UV-01..09, UV-12) |
| AUDIT-001 | P1 | L | — | `docs/roadmap/` | Section 18 outputs | owner review | REVIEW | this audit, branch `director/final-audit` |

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
