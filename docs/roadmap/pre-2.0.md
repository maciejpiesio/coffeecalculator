# Dial pre-2.0 program, reconciled with the repository

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Source program: `.director/runs/roadmap/program.md` (sections 3–14). This file condenses it into releases and maps every task ID to the state of the code at discovery.
Discovery base: branch `feat/best-grind` at `1c21a8c` (v1.12.1 + best-grind rule 9), 2026-12-26.
State legend: **done** (in code and tested), **partial** (some of it exists; the gap is named), **missing** (nothing yet).
Backlog with owners, acceptance and status: [backlog.md](backlog.md). Live state: [progress.md](progress.md).

> **Historical record.** The numbers, "State" columns and evidence below describe the discovery base `1c21a8c` (v1.12.1) and are not updated. Every release in this file shipped (1.12.2 to 1.19.0). Current state: [pre-2.0-final-audit.md](pre-2.0-final-audit.md), [remaining-issues.md](remaining-issues.md), [backlog.md](backlog.md), [progress.md](progress.md).

## Status at v1.19.x (2026-12-27)

- Catalogue (`node scripts/catalog-counts.mjs --check`): 18 methods, 57 recipes (5 `verified: true`; verification primary 5, adapted 39, generic 13), 34 grinders (16 verified), 5 water recipes. README and landing match these counts.
- Water: four salts (MgSO4·7H2O, CaCl2·2H2O, NaHCO3, KHCO3), base water, blends and water profiles (1.15.0). Grinders: 20 hand grinders with µm, 4 dial grinders, 10 notation-only; physical grinders with calibration revisions (1.16.0). Dial-in engine rules R1-R13 (1.17.0), sharing and Brew Passport (1.18.0), statistics and CSV (1.19.0).
- Contracts: 16 JSON Schemas in `shared/schema/`; web IndexedDB `DB_VERSION` 6.
- Tests at 1.19.0: web 3372, Android `:app` 237 per flavor, `:wear` 8 per flavor.
- Open program work (DATA-001 recipe audit, DATA-002 to 005, Hedrick transcripts, design tracks, device checks): [remaining-issues.md](remaining-issues.md).

## Real catalogue numbers

Command (run from the repo root):

```
node -e "const f=p=>JSON.parse(require('fs').readFileSync('shared/data/'+p));const m=f('methods.json'),g=f('grinders.json').grinders,w=f('water.json').recipes;console.log({groups:m.groups.length,methods:m.methods.length,recipes:m.recipes.length,verifiedTrue:m.recipes.filter(r=>r.verified).length,grinders:g.length,grindersVerified:g.filter(x=>x.verified).length,dialGrinders:g.filter(x=>x.firstUm!=null).length,water:w.length})"
```

Result at `1c21a8c`: 5 groups, 18 methods, 57 recipes (8 `verified: true`; verification primary 5, secondary 3, adapted 36, generic 13), 19 grinders (17 linear, 2 dial; 13 verified), 5 water recipes (holy-water, sca, bh4, melbourne, rao-perger), 0 community recipes in `shared/community/recipes.json`.
Recipes per method: v60 12, aeropress 10, espresso 7, oxo 6, switch 3, iced 3, orea 2, april 2, clever 2, coldbrew 2, kalita 1, chemex 1, origami 1, melitta 1, frenchpress 1, siphon 1, phin 1, moka 1.
Landing (`landing/index.html:107`, `:204`) matches (57 recipes, 19 grinders). README is stale: "17 hand grinders" (`README.md:24`), no Journal, Beans or Wear OS.

## What already exists (do not rebuild)

- Brew math, scaling, `planBrew`, retention, Kasuya 4:6, field state: `web/src/lib/brew.ts`, `recipes.ts`; `domain/Brew.kt`, `Recipes.kt`; vectors `brew.json`, `properties.json`, `audit-regressions.json`.
- Water calculator, two salts, concentrate + direct mode, ppm/°dH/gpg: `web/src/lib/water.ts` (`concentrate`, `direct`, `validWater`), `domain/Water.kt`, vectors `water.json`.
- Grinders: linear and numbered-dial models, several owned grinders, grinder for recipes: `grinders.json`, `gear.ts`/`Gear.kt`, vectors `grinder-dial.json`, `grinders-owned.json`.
- Journal rev 4 (snapshot, rating, taste tags, bean, grinder, actualSec), beans (optional), `nextChange` rules 1–9, `previousEntry`, `diffEntries`, `bestFor`, Brew again: `journal.ts`, `insight.ts`, `beans.ts`; `Journal.kt`, `Insight.kt`, `Beans.kt`; spec `docs/superpowers/specs/2026-12-26-beans-insight.md`; vectors `journal*.json`, `next-change.json`, `repeat-grind.json`.
- Session timeline, Live Update notification, multi-tab clock lease, sound and haptics policy, Wear companion (mirror, pause/resume, haptics, APK install over wireless debugging).
- Contracts: 10 JSON Schemas in `shared/schema/` (+ README), `ContractsTest.kt`, `schema.test.ts`, `contracts.test.ts`, `properties.test.ts`; `FILE_VERSION` 1, `ENGINE`.
- Community recipes pipeline (issue form → bot → PR), opt-in download.
- Android onboarding: 6 pages (`ui/Onboarding.kt`). Web has no onboarding.
- Earlier roadmap (`docs/Dial-Roadmap.md`, `docs/roadmap-progress.md`): PR 01–05 done (v1.6.0–1.7.x); PR 06–17 paused by the owner. Its Water Lab, bean library, share and journal items overlap releases 1.14–1.18 below; this program supersedes it.

## Release 1.12.2 — correctness and stability (P0)

| ID | Task | State | Evidence |
|---|---|---|---|
| FIX-001 | Temperature bounds in every recommendation path | partial | Rule 4 checks `tempC + 2 <= 100` (`web/src/lib/insight.ts:14`), but rule 8 `switchLever` turns grind finer into temp +2 with no bound (`insight.ts:32-35`): 100 °C sour → 102 °C. No method limits; Brew again applies the delta unchecked. |
| FIX-002 | Was the previous recommendation applied | missing | Rule 8 compares only `nextChange(previous)` kind/sign and rating (`insight.ts:31-36`); no check that the grind/temp actually changed. Unrated entry counts as "not higher" (spec rule 8). |
| FIX-003 | Method-specific increments | missing | Ratio ±1 for every method (`insight.ts:19-20`), temp ±2, grind ±1; espresso, moka, OXO, cold brew treated the same. |
| FIX-004 | Bean identity in history | partial | `nextChange` matches `beanId ?? null` (`insight.ts:22`): two entries without a bean count as the same coffee. `previousEntry` with no beanId matches every entry (`insight.ts:40`), so the two disagree. `bestFor` requires a beanId. |
| FIX-005 | OXO capacity, Zuppa Lunga | partial | 5 of 6 OXO recipes have `maxWater` 160; `oxo-zuppa-lunga` 22 g / 220 g, no `maxWater`, step "pour slowly (past the fill line)". `exceedsCapacity` warns only (decision D-03). No capacity vectors. |
| FIX-006 | Repeat brewing fidelity | partial | Entry stores dose, water, ratio, grindUm, grinder, tempC, bean, grind text (`shared/schema/journal.schema.json`). Not stored: step temperatures, ice, bypass, targetYield, Kasuya options, custom recipe parameters; Brew again re-reads the current recipe for those. Repeat grind contract exists (`repeat-grind.json`). |
| FIX-007 | General regression audit | partial | Unit coverage for most listed areas (21 Android test classes, 141 `@Test`; ~188 web cases). Device items open (memory: ColorOS sounds, Live Update promotion, channel migration). No browser e2e (Playwright was planned in old PR 06). |
| FIX-008 | Documentation consistency | partial | Landing counts correct; README stale (17 grinders, no Journal/Beans/Wear); counts are hand-written, no check script. |
| EXTRA-001 | Best-grind rule 9 (already on base) | done, unreleased | `c8f1aba`, `10ad2e5`, `1c21a8c`; spec rule 9. Not in `changelog.json` yet (top entry 1.12.1). |

Gate: P0 fixed or documented as blocked, shared vectors, both suites, release builds, independent review.

## Release 1.13.0 — distribution and first experience

| ID | Task | State | Evidence |
|---|---|---|---|
| DIST-001 | Google Play readiness | partial | Unmerged `feat/play-store` (`17dc2a0`, 2026-12-23): `play`/`github` flavors, `scripts/play-bundle.sh`, `docs/play/console-answers.md`, privacy page `landing/privacy/`. Branch base is 79 commits behind `1c21a8c` (forked at PR #13, ~1.7.1); touches `WatchSection.kt`, `build.gradle.kts`, `release.sh`, CLAUDE.md: needs a rebase. Decisions in D-12. No AAB in CI. |
| DIST-002 | Store listing assets PL/EN | partial | `docs/play/listing.md` on `feat/play-store` only. Screenshots script exists for the landing (`scripts/landing-shots.mjs`). |
| UX-001 | First run ≤ 3 optional screens | partial | Android 6 pages (`ui/Onboarding.kt`); web none. Skip exists. No recommended starting recipe per method. |
| UX-002 | Returning user home | partial | Recent + favourites + My gear exist (`web/src/routes/+page.svelte:103`, Android `Screens.kt`). No "best for active bean", no active-brew card priority audit. |
| UX-003 | Brewing screen refinement | partial | Ring, step copy (`session-copy.json`), next note exist. Incremental vs cumulative pour, valve/temperature emphasis not audited. |
| UX-004 | Accessibility and devices | partial | Web QA 320–1440, 200 % text (2026-12-18). TalkBack, keyboard on Android, tablets, reduced motion not verified. |
| DIST-003 | Landing redesign | partial | `landing/` exists (spec `2026-12-22-landing-design.md`); no Journal/Beans messaging, no structured data, no Play link (correct until published). |

## Release 1.14.0 — bean management

| ID | Task | State | Evidence |
|---|---|---|---|
| BEAN-001 | Extended bean profiles | partial | `bean.schema.json`: id, name, roaster, roast, roastedOn, origin, process, finished. Missing: region, producer, variety, dates (purchase/open), weights, price, notes, image, archived. |
| BEAN-002 | Inventory accounting | missing | No weights or ledger. Session save id `journal-<session id>` is idempotent and can key a ledger. |
| BEAN-003 | Coffee statistics | missing | Only `bestFor`. |
| BEAN-004 | Bean detail screen | partial | Beans section in Journal tab (`BeansList.svelte`, `ui/Beans.kt`); no detail screen. |
| BEAN-005 | Data portability | partial | `beans[]` in export (recipe-file rev 3); no images. |

## Release 1.15.0 — Water Lab

| ID | Task | State | Evidence |
|---|---|---|---|
| WATER-001 | Named water profiles | missing | 5 built-in recipes in `water.json`; no user profiles, no storage. |
| WATER-002 | Non-zero base water | missing | `concentrate`/`direct` assume distilled (`water.ts:14-27`). |
| WATER-003 | Blending | missing | |
| WATER-004 | More salts | missing | Only NaHCO3, MgSO4·7H2O (decision D-09). |
| WATER-005 | Precision and units | partial | ppm, °dH, gpg; 0.1 g scale warning. No user scale resolution, no mg/L, no TDS distinction. |
| WATER-006 | Brew integration | missing | Journal has no water field. |
| WATER-007 | Equipment suitability | missing | Docs/copy task. |

## Release 1.16.0 — Grinder Lab

| ID | Task | State | Evidence |
|---|---|---|---|
| GRIND-001 | Catalog to ~35–40 | partial | 19 grinders. Encore, Niche, DF64 need a table model (CLAUDE.md). Timemore C2/C3 excluded on purpose (D-10). |
| GRIND-002 | Model architecture | partial | Linear + numbered dial (`firstUm`, `numbers`, `subLabels`). No table, multi-rotation, stepless, confidence field. |
| GRIND-003 | Personal calibration | missing | Owned grinders are catalogue ids; no instances, offsets, revisions. |
| GRIND-004 | Observed recommendations | partial | Rule 9 uses best rated grind for same recipe/bean/grinder; no ranges or counts. |
| GRIND-005 | Converter | missing | |
| GRIND-006 | Grinder UI | missing | |

## Release 1.17.0 — personalised dial-in engine

| ID | Task | State | Evidence |
|---|---|---|---|
| ENGINE-001 | Recommendation contract | missing | `Change = {kind, delta, reason, rating?}` (`insight.ts:4`), not stored. |
| ENGINE-002 | Method strategies | missing | Depends on FIX-003. |
| ENGINE-003 | Taste model | partial | 7 tags (sour, bitter, weak, strong, astringent, flat, balanced). |
| ENGINE-004 | Context-aware | partial | Uses taste + time + history only. |
| ENGINE-005 | One change | done in shape | One `Change` per call; equipment check missing. |
| ENGINE-006 | Learning from outcomes | partial | Rule 8 lever switch, rule 9 best grind; no outcome tracking, no oscillation guard. |
| ENGINE-007 | UI | partial | Insight copy (`insight-copy.ts`, `ui/Insight.kt`), "Brew again with this change". No dismiss/explain. |
| ENGINE-008 | Rule knowledge base | partial | Spec lists rules 1–9; no per-rule rationale/evidence. |

## Release 1.18.0 — sharing and Brew Passport

| ID | Task | State | Evidence |
|---|---|---|---|
| SHARE-001 | Recipe links | partial | Community suggest link (`community.ts`, `Community.kt`, `community-links.json`) goes to a GitHub issue, not an app import. Share button exists (`routes/recipe/+page.svelte`, `RecipeScreen.kt`). No App Links, no import preview. |
| SHARE-002 | Brew cards | missing | |
| SHARE-003 | Brew Passport | missing | |
| SHARE-004 | Roaster format | missing | `recipePayload {v:1, recipe}` can be a base. |
| SHARE-005 | Import robustness | partial | File import validates, keeps existing ids, refuses newer files (`FileError('newer')`), `ImportStore.kt`. Link import not built. |

## Release 1.19.0 — insights and analytics

| ID | Task | State | Evidence |
|---|---|---|---|
| STATS-001 | Overview | missing | |
| STATS-002 | Trends | missing | |
| STATS-003 | Personal insights | missing | |
| STATS-004 | Comparisons | partial | Previous-entry and manual two-entry compare (`journal-compare.json`). |
| STATS-005 | Export | partial | JSON backup only; no CSV. |
| STATS-006 | Annual summary | missing | |

## Cross-release tracks

| ID | Task | State | Evidence |
|---|---|---|---|
| DATA-001 | Audit every recipe | partial | Verification badge per recipe; 49 of 57 `verified: false`. |
| DATA-002 | Verification metadata | partial | `verification` enum + `verified` + `source {author,title,url}`; no locator, date, per-parameter flags. |
| DATA-003 | Known discrepancies | partial | Some fixed in 1.12.x (CLAUDE.md data policy); list to recheck. |
| DATA-004 | Scaling policies | partial | `minDose`/`maxDose`/`maxWater` warn; `yieldBased`; no per-recipe policy enum. |
| DATA-005 | Catalog to 75–90 | missing | Blocked by DATA-001. |
| DESIGN-001 | Design audit | partial | Swiss Precision QA 2026-12-18 (`docs/swiss-precision.md`); screenshots `docs/screenshots/`. |
| DESIGN-002 | Tokens | partial | Tokens duplicated by hand in `app.css` and `Theme.kt` (R-11). |
| DESIGN-003 | IA | partial | Android up to 5 tabs (Brew, Water, Journal, Mine, Settings); Beans under Journal already. |
| DESIGN-004 | Interaction | partial | `feedback.ts`/`Feedback.kt`, dial geometry vectors. |
| WEAR-001 | Wear reliability track | partial | Mirror, pause/resume, haptics built; Data Layer never verified on a real watch. No tile/complication. |
| QA-001..005 | Quality engineering | partial | Unit + vector + schema + property tests; CI web + Android; no browser e2e, no instrumentation, no perf baselines, no legacy fixtures across versions. |

Out of scope before 2.0 (section 17): Bluetooth scale, cloud sync, accounts, payments, social, server recommendations, generative AI, package recognition, iOS, roaster admin, QR, ads, tracking, stack rewrite.
