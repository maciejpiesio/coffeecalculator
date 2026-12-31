# Risks, regressions and architectural constraints

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Found during Phase 0 (2026-12-26, base `1c21a8c`). Each item: what, where, impact, mitigation.

> **Historical record.** The tables below are the discovery state of 2026-12-26 and are not updated. Current state: [pre-2.0-final-audit.md](pre-2.0-final-audit.md), [remaining-issues.md](remaining-issues.md), [backlog.md](backlog.md) and [progress.md](progress.md).

## Status at v1.19.x (2026-12-27)

- **Fixed:** R-01 to R-06 (FIX-001 to FIX-006, released in v1.12.2, PR #30); R-07 (FIX-008, v1.12.2: `scripts/catalog-counts.mjs --check` guards the hand-written counts; README brought up to 1.19 in RI-06); R-16 (DIST-001, v1.13.0: `github` and `play` flavors on the current base).
- **R-14 (changed):** web IndexedDB is now `DB_VERSION` 6 (`web/src/lib/db.ts`); no real legacy fixtures yet (QA-004, RI-28).
- **Still open:** R-11 (no token parity test, DESIGN-002), R-17 (Wear Data Layer unverified, needs a real watch), R-18 (device column of FIX-007 not done, UV-09), R-19 (no e2e or instrumentation, QA-001).
- **Standing constraints:** R-10, R-12, R-13, R-15 still apply as written.

## Known defects (feed 1.12.2)

| ID | Defect | Evidence | Task |
|---|---|---|---|
| R-01 | Rule 8 `switchLever` turns "grind finer" into temp +2 with no upper bound: 100 °C + sour + unchanged rating → 102 °C. Rule 4 checks the bound, rule 8 does not. | `web/src/lib/insight.ts:14` vs `:32-35` ; Kotlin `Insight.kt:26` vs `:44` | FIX-001 |
| R-02 | Rule 8 counts the previous suggestion as failed without checking it was applied; an unrated entry is "not higher". | `insight.ts:31-36`, spec rule 8 | FIX-002 |
| R-03 | Ratio delta ±1 for every method, incl. espresso and concentrates. | `insight.ts:19-20` | FIX-003 |
| R-04 | Bean matching is inconsistent: `nextChange` treats two entries without beanId as the same coffee; `previousEntry` without beanId matches any bean; `bestFor` requires a beanId. | `insight.ts:22`, `:40`, spec bestFor | FIX-004 |
| R-05 | `oxo-zuppa-lunga` 220 g, no `maxWater`, step text "pour slowly (past the fill line)". Intended per D-04, but unchecked against the full video. | `shared/data/methods.json` | FIX-005 |
| R-06 | Brew again restores dose, ratio, grinder, temp delta, grind target; step temperatures, ice, bypass, targetYield, Kasuya options and custom parameters come from the current recipe. A changed custom recipe silently changes a "repeat". | `journal.schema.json` has no such fields | FIX-006 |
| R-07 | README stale: "17 hand grinders", no Journal/Beans/Wear. Catalogue counts on the landing are hand-written. | `README.md:24`, `landing/index.html:107,204` | FIX-008 |

## Architectural constraints

| ID | Constraint | Impact | Mitigation |
|---|---|---|---|
| R-10 | Domain logic duplicated TS/Kotlin (brew, water, units, session, journal, insight, gear, feedback, search, dial). | Every domain task costs two implementations; drift is the main regression source. | Vectors first; one owner for both sides of one module per wave; L reviews parity. |
| R-11 | Colour and type tokens duplicated by hand in `web/src/app.css`, `ui/Theme.kt` and `landing/style.css` (no `shared/design-tokens.json`). Palettes must stay identical. | Visual drift; new palettes triple the work. | DESIGN-002: one token source or a parity test. |
| R-12 | `ContractsTest.kt` couples Kotlin models to JSON Schemas; `schema.test.ts` validates every shipped and written file. | Any field (bean, water snapshot, recommendation, grinder instance) needs model + schema + both validators in one change. | Treat schema + models as one owned unit per wave (hot spot). |
| R-13 | Hot files with many owners: `insight.ts`/`Insight.kt`, `journal.schema.json`, `methods.json`, `i18n.ts`, `strings.xml`, `RecipeScreen.kt`, `routes/recipe/+page.svelte`. | Merge conflicts between parallel tickets. | Waves in backlog.md give one owner per hot file. |
| R-14 | Storage: web IndexedDB `dial` (DB version 3), Android JSON files with temp+rename. New stores (inventory, water profiles, grinder instances, recommendations) need a DB version bump and migration on web. | Data loss risk on upgrade; multi-tab clients with older schema. | Versioned idempotent migrations + legacy fixtures (QA-004); keep the "newer schema → reload banner" path. |
| R-15 | `properties.json` regeneration is allowed only with an `ENGINE` bump. Engine policy changes (FIX-003) may change brew outputs only if they touch brew math. | Accidental vector regeneration hides regressions. | Recommendation changes stay out of `brew.ts`; if not, bump `ENGINE`. |
| R-16 | `feat/play-store` forked at ~1.7.1 and is 79 commits behind; it moves `AdbInstall.kt`/`Installer.kt` into flavor dirs and edits `WatchSection.kt`, `release.sh`, `ci.yml`, CLAUDE.md, which changed since. | Painful rebase; risk of losing later Wear/feedback changes. | DIST-001: re-apply on top of current base rather than rebase blindly; L review. |
| R-17 | Wear Data Layer (session mirror, pause/resume, updates) never verified: emulators cannot pair without the Play companion app. | Wear regressions invisible until a real watch. | WEAR-001 blocked on hardware; say "unverified" in every report. |
| R-18 | Device checks open on CPH2581 (ColorOS): UI sounds with system touch sounds off, no banner while Dial visible, ColorOS DEFAULT channel, Live Update promotion, upgrade migration of the old `timer` channel. | Notification regressions on the main test device. | FIX-007 lists them as unverified until done on the device. |
| R-19 | No browser e2e (Playwright planned in old PR 06) and no Android instrumentation; `$effect` code is not exercised by vitest. | Multi-tab, session and UI regressions only caught manually. | QA-001. |
| R-20 | R8 release crashes are not caught by unit tests (WorkManager/Room rule precedent). | Release-only crashes. | Test each release build on a device (CLAUDE.md). |
| R-21 | Local `main` is stale (v1.11.0); `origin/main` is v1.12.1. | Wrong base for new branches. | Branch from `origin/main` or the current program base. |

## Review findings policy

Earlier rounds used Codex review before merge (memory `workflow-preferences`; landing spec "Changes after Codex's review"). No open Codex findings are recorded in the repo for 1.12.x; the 1.12.0 review fixes are in `854f8d0`. Each wave here closes with role L; record its findings in this file under a new heading per release.
