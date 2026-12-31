# Dial pre-2.0 final audit

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Erratum (2026-12-30): the original audit’s isolated-learning claims did not account for all recorded water and physical grinder/calibration evidence. T-105 reproduced those gaps; T-120/T-127/T-128/T-135 implemented the [comparison contract](../architecture/comparison.md), with T-141 follow-up review still open. PR #43 resolved the old DB, README/test-command, precache and quadratic-statistics findings; retain original measurements below as dated evidence.

Audit of Dial at **v1.19.0** (tag `v1.19.0` = `790dc8b`, PR #41), written 2026-12-27 for program section 18 (`.director/runs/roadmap/program.md`).
Author: final-audit run (independent of the release implementers). Scope: read only, except `docs/roadmap/`. No push, no deploy, no device.

Companion files:
- [remaining-issues.md](remaining-issues.md): every open defect and gap, with priority and evidence.
- [2.0-recommendations.md](2.0-recommendations.md): what to do before and in 2.0.
- [compatibility-matrix.md](compatibility-matrix.md): feature parity Web / Android / Wear, data formats, platform versions.
- [backlog.md](backlog.md) and [progress.md](progress.md): task statuses brought up to date.

**Device rule.** No check in this audit was done on a phone, a watch, a tablet, an installed PWA or a real screen reader. Every PR from #30 to #41 lists its device checks as not done (quoted in section 3). Nothing below claims otherwise.

## 1. Verdict

Dial 1.19.0 delivers every release of the pre-2.0 program (1.12.2 to 1.19.0) in code, with shared vectors and both test suites green. Web and Android are at feature parity for the domain; the Wear companion is unchanged since 1.11 and its Data Layer has never run on a real watch.

The program's own definition of done (section 16) is **not met** for the whole product. The gaps:
1. **Hardware verification:** no Android UI from 1.13.0 onwards has been seen on a device. The Wear Data Layer has never run. TalkBack, App Links verification, the photo picker and the system share sheet were never exercised.
2. **Recipe quality track (DATA-001 to DATA-005):** not started. 5 of 57 recipes are `verified: true`, and no per-recipe audit file exists.
3. **Design track:** DESIGN-002 has no token parity check. Colours are still duplicated by hand in `app.css`, `Theme.kt` and `landing/style.css`.
4. **One measured performance defect:** the Statistics trends take 4.4 s for 10,000 journal entries on the web (section 6.10).
5. ~~**Google Play documents are stale** at 1.12.3.~~ Done after 1.19.1 (RI-02): `docs/play/console-answers.md` and `listing.md` describe 1.19.1; the owner decided the IARC answer is that users can share content.

Recommendation: do not start 2.0 features yet. First run a short **1.19.x hardening release** with the P0/P1 items in [remaining-issues.md](remaining-issues.md), then the device pass. Sections 2 and 4 of [2.0-recommendations.md](2.0-recommendations.md) give the order.

## 2. Evidence collected in this audit

All runs were in the worktree at `790dc8b` on this Mac (Apple Silicon, macOS 27.3, Node 26.10, JDK 17), on 2026-12-27.

| Check | Command | Result |
|---|---|---|
| Web unit tests | `npm test` (in `web/`) | 37 files, **3372 tests passed**, 0 failed; vitest duration 4.13 s, wall 6.2 s |
| Web types | `npm run check` | 557 files, 0 errors, 0 warnings; wall 7.6 s |
| Web build | `npm run build` | OK, wall 5.7 s; `Duplicate precache manifest entries found!` (warning still present, first recorded 2026-12-17) |
| Android unit tests | `./gradlew --no-daemon testDebugUnitTest` | `:app` 237 tests × 2 flavors (github, play) = 474, 0 skipped, 0 failed; wall 34 s (warm Gradle cache) |
| Wear unit tests | `./gradlew :wear:testGithubDebugUnitTest :wear:testPlayDebugUnitTest` | `BuzzTest` 8 × 2 = 16, 0 failed. **Not run by `testDebugUnitTest`** (the alias exists only in `:app`); CI runs them through `testGithubDebugUnitTest` at the root. |
| Android builds | `./gradlew --no-daemon assembleGithubDebug assembleGithubRelease bundlePlayRelease` | BUILD SUCCESSFUL in 2 m 35 s (warm cache, not a cold build). Release unsigned: no `keystore.properties` in the worktree. |
| Landing | `node scripts/landing-check.mjs` | `catalogue counts ok: {"recipes":57,"methods":18,"grinders":34,"water":5}`, `landing ok: 118 pl/en pairs, 24 ids` |
| Stats performance | scratch vitest outside the repo, synthetic journal (stats fixture replicated, 1 entry per hour) | see section 6.10 |

Sizes (bytes):

| Artifact | Size |
|---|---|
| `app-github-release-unsigned.apk` (embeds the watch release APK) | 8,598,133 (8.2 MiB) |
| `app-play-release.aab` | 8,380,169 (8.0 MiB) |
| `wear-github-release-unsigned.apk` | 2,026,287 (1.9 MiB) |
| `wear-play-release.aab` | 2,722,689 (2.6 MiB) |
| `app-github-debug.apk` (embeds the 31.8 MB watch debug APK) | 65,445,413 (62 MiB) |
| Web `build/` | 1.4 MiB on disk, 78 files; JS 773,899 B raw / 262,771 B gzip (sum of per-file gzip); CSS 53,188 B; largest chunk 287,336 B |
| PWA precache | 126 entries, 2040.51 KiB (includes the 12 feedback WAV and the Inter fonts) |

Test growth over the program (from PR bodies): web 2176 (2026-12-26 checklist) → 2351 (1.12.2) → 2396 (1.13.0) → 2489 (1.14.0) → 2705 (1.15.0) → 2942 (1.16.0) → 3189 (1.17.0) → 3274 (1.18.0) → 3372 (1.19.0). Android `:app` 141 `@Test` at discovery → 237 now.

Not measured (no device or tool here): cold and warm start, dial responsiveness, memory, battery, Wear sync latency, session timing accuracy on hardware, Lighthouse scores.

## 3. What shipped (1.12.2 to 1.19.0)

| Version | PR | Tag commit | Program tasks | Not verified (quoted from the PR) |
|---|---|---|---|---|
| 1.12.2 | #30 | `2941039` | FIX-001 to FIX-008, EXTRA-001 | "repeat preview UI, legacy disclosure, release build on the phone" |
| 1.12.3 | #31 | `e9709ad` | FIX-001 follow-up (step temperatures both ways), Android snapshot import | none listed |
| 1.13.0 | #32 | `f5f2712` | DIST-001, DIST-002, DIST-003, UX-001 to UX-004 | "Android UI of onboarding, home and brew screen; real screen reader" |
| 1.14.0 | #35 | `8f98b28` | BEAN-001 to BEAN-005 | "photo picker and downscale, coffee screen layout on Android, cross-platform file exchange" |
| 1.15.0 | #36 | `fb98107` | WATER-001 to WATER-007 | "physical phone, screen reader, real bottled-water labels" |
| 1.16.0 | #38 | `b4e8358` | GRIND-001 to GRIND-006 | "physical phone, screen reader" |
| 1.17.0 | #39 | `0b175d8` | ENGINE-001 to ENGINE-008 | "Not verified on a device." |
| 1.18.0 | #40 | `c46c46e` | SHARE-001 to SHARE-005 | "App Link verification, Android card rendering, system share sheet" |
| 1.19.0 | #41 | `790dc8b` | STATS-001 to STATS-006 | "screen readers, CSV opened in Excel/LibreOffice, time-zone change on a device" |

Landing PRs #33, #34 and #37 updated the product page and its screenshots. All tags are GitHub releases (`gh release list`); the web app is deployed per the release notes (not rechecked here).

## 4. Catalogue at v1.19.0 (counted from `shared/data`)

- 5 groups, 18 methods, **57 recipes**: verification `primary` 5, `adapted` 39, `generic` 13; `verified: true` **5** (Hoffmann Ultimate V60, Hoffmann 1-cup V60, Kasuya 4:6, Hoffmann AeroPress, Hoffmann French press). At discovery there were 8 `verified: true` (3 `secondary`); 1.12.2 (`f96d3bd`) moved the OXO entries to `adapted`. That downgrade is the honest outcome of FIX-005.
- **34 grinders**: mechanism linear 26, dial 4, stepless 4; `verified: true` 16; basis manufacturer 16, community 4, estimate 4, none (notation-only) 10.
- 5 water recipes (Holy Water 62/23, SCA 68/40, BH #4 80/40 verified; Melbourne and Rao/Perger unverified), 4 salts in the Water Lab.
- 0 community recipes in `shared/community/recipes.json`.
- 58 shared vector files, 17 JSON Schemas.

## 5. Competitive position

Read on 2026-12-27. Each line names only what the page says. "Not stated" means the page I read does not mention it, not that the product lacks it. No claim below says Dial is better than a product; it says where Dial is the same or different.

| Product | Source read | Platforms | What the page states | Differences from Dial |
|---|---|---|---|---|
| Baristat | https://baristat.com/en/, https://baristat.com/en/recipes/ (read) | Android, iOS | 42 recipes, 9 methods, guided timer, "Brew Engine" with one adjustment at a time, offline; coffees with stock; no sign-up, "no cloud sync"; Pro from US$ 3.49/month; "Bari" chat assistant (needs internet); Umami analytics without cookies; 6 languages | Pro paywall (history limited to 5 brews free) vs Dial free; chat assistant (Dial has none by program §17). No water or grinder tools stated. Closest to Dial's one-change engine. |
| Pourist | https://pourist.app/en, https://pourist.app/en/recipes (read; recipes page truncated at ~40k chars) | iOS only, Android announced | Step timer, brew log that "sharpens" the next recipe, bean registration from one photo, recipes tuned to owned gear, "Champion Recipes 46 recipes", 6 languages | Photo bean recognition (out of scope for Dial before 2.0). No water tool stated. Dial cites Pourist pages as secondary sources for 5 recipes. |
| Timer.Coffee | https://www.timer.coffee/ and https://timer.coffee/ **failed (HTTP 429)**. Summary of App Store / Google Play listings from a web search only (apps.apple.com/app/id6449322787, play.google.com/store/apps/details?id=com.coffee.timer), pages not opened | iOS, Android | Free, open source; 40+ methods; Live Activity; calculator, custom recipes, sharing with a community; diary; bean inventory with AI label recognition; 21–22 languages | Unverified by direct reading. Community feed ("Pulse") and AI label recognition are outside Dial's pre-2.0 scope. |
| Filtru | https://filtru.app/ and https://www.filtru.app/ **failed (timeout)**. Web-search summary of the App Store listing (apps.apple.com/app/id1150921819), page not opened | iOS (stated) | Guided timers, Bluetooth scales (Acaia), brew graphs; Coffee Logs and espresso dial-in in Pro; US$ 3.49/month, 32.99/year, 79.99 lifetime | Unverified by direct reading. Scale integration is out of scope for Dial before 2.0. |
| Beanconqueror | https://beanconqueror.com/ (read) | Android, iOS | Open source, free, "100% offline"; 30+ brew parameters; bean inventory, roast management; water section; statistics incl. spending; many Bluetooth scales, pressure and temperature devices, refractometer; no login or sync planned | Broadest logging and device support. Dial differs by guided recipes with sources, the dial-in engine, the water mixing math and grinder conversion. |
| Shelf.coffee | https://shelf.coffee/en/, https://shelf.coffee/en/oxo-rapid-brewer/ (read) | Web app (installable) | 13 methods, 49 recipes; guided timer; ratio tool; journal with repeat; catalogue subtracting doses from stock; grind guide; accounts with cross-device sync; Google Analytics (optional cookie); free plan + Pro; PT/EN | Accounts and sync (Dial has none by design). Dial cites shelf.coffee for 2 OXO recipes. |
| BeanBook | https://beanbook.app/ (read; linked tools pages not read) | iOS; Android beta sign-up | Brew calculator, brew log with photo and score, remaining coffee per bag, grinder dial per brewer, Water Map, year in review, rest reminders | Similar journal/stock/year-review set. Dial adds water mixing math and guided timer (BeanBook's page states no timer). |
| Aeromatic | https://aeromatic.app/ (read) | iOS, Android | AeroPress only; "60+ curated recipes"; step-by-step, stopwatch, videos; notes, own recipes, bean tracking | Single-method app with a larger AeroPress library than Dial's 10 AeroPress recipes. |
| jayarr.coffee water | https://jayarr.coffee/blog/coffee-water-recipes-compared/ (read; the Builder tool at /deep-brew/water/ not read) | Web | Two salts (Epsom, baking soda), 1000 ppm bottles, tap GH/KH input, GH ≈ 2.5·Ca + 4.1·Mg, KH ≈ 0.82·HCO3; espresso machines: follow the maker's spec | Dial's Water Lab uses the same conversions (2.4973 / 4.1179 / 0.82016) and adds KHCO3, CaCl2·2H2O, dilution and blends. |
| Barista Hustle water | https://www.baristahustle.com/diy-water-recipes-the-world-in-two-bottles/ **failed (HTTP 402)** | — | not read | Dial's `bh4` record links this page while its numbers came from jayarr.coffee (issue RI-10). |
| Honest Coffee Guide | https://honestcoffeeguide.com/coffee-grind-size-chart/ (read; per-grinder pages not read) | Web | Chart for "over 200 coffee grinders", µm ranges per method; warns ranges "are not definite" and units "not universally acknowledged"; no grinder conversion | Dial covers 34 grinders, 24 with µm, and offers conversion with a confidence label. HCG is the source of Dial's notation-only entries. |
| 1Zpresso grind setting | https://1zpresso.coffee/grind-setting/ (read) | Web | Numbers, rotations, clicks; mm per click table (e.g. K-Ultra 0.02, J-Ultra 0.008) | Primary source for Dial's 15 1Zpresso entries. |
| Generic water calculators | https://www.watercalculator.coffee/, https://coffeewatercalculator.com/ **failed (DNS)** | — | not read | — |

BrewPrint (https://brewprint.app/) is left out of the table: it is a caffeine tracker, not a brewing app (owner confirmed, 2026-12-27).

Where Dial stands, from the reading above:
- **Same as most:** guided timer, ratio calculator, journal, bean stock, statistics.
- **Different:** no account, no paywall, no analytics, web + Android + Wear from one data set; sourced recipes with a verification badge; DIY water mixing with four salts; grinder µm conversion with stated confidence; a rule-based dial-in engine with stated rules (`dial-in-rules.json`).
- **Missing compared with some:** Bluetooth scales (Beanconqueror, Filtru), iOS (all except Shelf, which is web), photo bean recognition (Pourist, Timer.Coffee), community feed (Timer.Coffee), video walkthroughs (Aeromatic), a larger single-method library (Aeromatic AeroPress). Each is out of scope before 2.0 (program §17), except iOS reach through the PWA.

## 6. Evaluation by area

### 6.1 Feature completeness
Every task row from FIX-001 to STATS-006 has shipped code, a spec in `docs/superpowers/specs/` and vectors. Gaps against the program: DATA-001 to DATA-005 (none started), DESIGN-001 to DESIGN-004 (partly: web a11y matrix only), WEAR-001 (blocked), QA-002 and QA-003 (partly), QA-004 (no `shared/test-vectors/legacy/` real-fixture set; legacy cases live inside individual vector files). Statuses: [backlog.md](backlog.md).

### 6.2 Android / Web / Wear consistency
Domain parity is enforced by 58 shared vector files run on both sides. The schemas are checked against the Kotlin models (`ContractsTest`) and against every written file (`schema.test.ts`). The UI parity of the 1.13 to 1.19 Android screens is unverified on a device. Wear: the watch has no domain logic (by design) and got no feature in 1.12.2 to 1.19.0 apart from the Play versionCode (`1fac383`, `b21afec`). It does not show dial-in, water or bean context, which matches program §13 ("avoid duplicating complex journal forms"). Details: [compatibility-matrix.md](compatibility-matrix.md).

### 6.3 Recipe correctness
- The data integrity test holds (ids, monotonic steps, last `to` = water, PL+EN names, source URL on non-generic recipes).
- 1.12.2 fixed the OXO case properly. Zuppa Lunga keeps the sourced 220 g, is marked `adapted`, and the warning names the 160 ml fill line, which only warns (D-03).
- 13 recipes are aggregator-sourced (pourist.app 5, baristat.com 2, aeroprecipe.com 2, shelf.coffee 2, coffeechronicler 2) and correctly `verified: false`.
- No recipe has a per-field audit (program DATA-001 lists 22 fields per recipe). The 8 Lance Hedrick recipes still wait for transcripts (CLAUDE.md status).
- Espresso (7 recipes) cannot be checked by the owner (D-08).

### 6.4 Water chemistry
The 1.15.0 chemistry review is recorded in the water-lab spec. The label conversions match an independent public page (jayarr.coffee, read today): GH ≈ 2.5·Ca + 4.1·Mg and KH ≈ 0.82·HCO3 vs Dial's 2.4973 / 4.1179 / 0.82016. The salts are limited to the dihydrate CaCl2. Premixing calcium with bicarbonate is refused, salt grams are never negative, dilution is explained, and no machine targets ship. Open points: real bottled-water labels were never tried (PR #36), and the `bh4` provenance URL points to a page that was not read (RI-10).

### 6.5 Grinder accuracy
Coefficients come only from read sources; 10 models are notation-only with no invented µm. µm is labelled burr travel (`measure: gap`). The 4 dial grinders are `estimate` / `verified: false`. KINGrinder K4 (HCG), Comandante and Timemore S3 are `verified: false`. 1Zpresso values match the manufacturer table read today. Accuracy against a measured particle size is unknown by design. Conversion between grinders shows a confidence; no physical calibration has been done by the owner (no record).

### 6.6 Recommendation quality
The engine is rule-based (R1–R13 with PL/EN rationale), proposes at most one change, never raises the temperature above 100 °C, and records accept/dismiss. Its learning guards prevent repeats of failed changes, oscillation and multi-change learning. Vectors: `dial-in-*.json`, `next-change.json`, `change-policy.json`, `suggestion-outcome.json`. No field data exists on whether suggestions improve ratings. The engine cannot be validated without the owner's real brews, and the stats insights avoid causal wording (banned list in the spec). Not verified: usefulness in practice.

### 6.7 Historical reproducibility
`brewSnapshot` (1.12.2) makes Repeat exact for new entries, and legacy entries say their values come from the current recipe. `waterSnapshot` (1.15), `grinderInstanceId` / `calibrationRev` (1.16) and `recommendation` (1.17) extend it. `ENGINE` is still 1, and `properties.json` was not regenerated during the program. Gap: the share link (1.18) and the CSV (1.19) are new formats frozen by vectors, so they must never change silently (spec rule).

### 6.8 User data durability
- Web: IndexedDB `dial` at `DB_VERSION = 6` (`web/src/lib/db.ts:13`); CLAUDE.md still says "DB version 3" (RI-08).
- Android: JSON files with temp + rename.
- Journal schema revision 9, recipe-file revision 6, `FILE_VERSION` 1 (a newer file is refused by name).
- Export carries recipes, journal, beans, water, grinders, and images only on request.
- Missing: a real legacy-fixture suite (files written by 1.11/1.12 builds) and an interrupted-write test on the web. Real file exchange through the system pickers was never done (PR #35).

### 6.9 Accessibility
Web: the UX-004 matrix (10 configurations × 10 screens, headless Chrome) passed after fixes F1–F10. Follow-ups N1, N2, N3 and N5 are open design calls. No real screen reader was used, nor Windows High Contrast. The Android column is "unverified (no device)" except the touch-target size, which is provable from code. Stats charts have value tables (1.19 spec).

### 6.10 Performance
Bundle and test numbers: section 2. Journal operations on a synthetic web dataset, on this Mac:

| Entries | sort | overview | **trends** | insights | CSV | merge |
|---|---|---|---|---|---|---|
| 100 | 0.1 ms | 1.4 ms | 4.8 ms | 1.1 ms | 1.7 ms | 2.9 ms |
| 1,000 | 0.3 ms | 7.8 ms | 64.2 ms | 5.7 ms | 10.3 ms | 7.8 ms |
| 10,000 | 3.4 ms | 119 ms | **4,449 ms** | 92 ms | 92 ms | 64 ms |

`trends()` grows quadratically: it calls `previousEntry(entries, e)` for each entry in range (`web/src/lib/stats.ts:215-219`). The Kotlin twin does the same (`domain/Stats.kt:283-284`), so Android is expected to show the same shape; that is not measured. On a phone, 10k entries (about 9 years of 3 brews a day) would block the Statistics screen for several seconds. RI-01.

### 6.11 Visual consistency
Swiss tokens and 6 palettes are duplicated by hand in 3 files with no parity test (R-11 open since discovery). The landing screenshots were recaptured in PRs #33, #34 and #37. No Android screenshots from 1.13 onwards exist in the repo.

### 6.12 Google Play readiness
- Ready: the `play` flavor builds signed-ready AABs (8.0 MiB phone, 2.6 MiB watch) without Kadb or `REQUEST_INSTALL_PACKAGES` (that permission is only in `wear/src/github`). The watch versionCode offset is in place, and the privacy policy is live at `landing/privacy/`.
- Not ready:
  - ~~`docs/play/console-answers.md` and `listing.md` describe 1.12.3.~~ Done (RI-02, 2026-12-27): both describe 1.19.1; IARC now answers that users can share content (links, brew cards, Passport), owner decision.
  - The FGS demo video `docs/play/media/fgs-demo.mp4` does not exist.
  - There are no phone or Wear screenshots for the listing.
  - The 12-tester / 14-day closed test has not started (D-12).

### 6.13 Privacy
- Dial has no analytics, ads, account or crash SDK.
- `INTERNET` exists only for the opt-in community download. Sharing builds links whose payload stays in the URL fragment, so no server receives it. Images stay local.
- `assetlinks.json` contains only a certificate hash.
- The privacy policy (`landing/privacy/index.html`, read in this audit) is still true: it says Dial collects nothing. It is incomplete, though. It lists "recipes, journal and beans" for export and names no bean photos (1.14), share links, App Links, brew cards or the share sheet (1.18), and no CSV export (1.19) (RI-07).

### 6.14 Documentation
CLAUDE.md is rich and mostly current. Stale points:
- "DB version 3" (now 6).
- "the unit tests pass (21)" (now 237 per flavor).
- The Android test command misses `:wear`.
- README line 3 and line 23 say "two salts" (4 since 1.15). The README does not mention Statistics, sharing, the Water Lab profiles or the physical grinders.
- `changelog.json` dates 1.15.0 to 1.19.0 as 2026-12-28 … 2026-12-30, while all were released on 2026-12-27 (`gh release list`). Users see these future dates in What's new (RI-05).

### 6.15 Technical debt
- Duplicated logic: TS/Kotlin is by design, but every feature costs two implementations; vectors keep it honest.
- Duplicated tokens with no parity test.
- No browser e2e and no Android instrumentation tests; `$effect` code is uncovered (R-19 open).
- The PWA warns about duplicate precache entries since 1.0.
- `feat/play-store` was re-applied; check the remote leftover branches.
- The quadratic `trends()`.
- The debug APK is 62 MiB because it embeds the debug watch APK (slow wireless installs).

## 7. Release gate for 2.0 (proposed)

2.0 should not start until:
1. RI-01 to RI-07 are closed.
2. One recorded device pass on CPH2581 covers the 1.13–1.19 Android UI. It uses the FIX-007 checklist plus the PR "not verified" items in section 3.
3. One real-watch session is recorded, or the Wear Data Layer is stated as unsupported in the README.
4. DATA-001 has started, with at least the 12 pour-over and OXO recipes the owner can brew.

See [2.0-recommendations.md](2.0-recommendations.md).
