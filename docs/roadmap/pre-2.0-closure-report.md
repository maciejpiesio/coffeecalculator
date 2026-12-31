# Pre-2.0 closure report

Date: 2026-12-30. Program: the owner's pre-2.0 engineering closure brief of 2026-12-28 (workstreams A–K, sections 17–20). This is the final report that section 20 asks for. It records evidence and does not authorize a merge, release, deploy or store action.

Evidence sources, cited inline:

- T-ids: the Director ticket board (`.director/tickets.json`). This program used T-105…T-158.
- D-ids: lead decisions D-9…D-34 (`.director/runs/c-report/decisions.json`).
- Short SHAs: commits in `git log --oneline 3f27f3d..822990e`.
- `c-*`: run folders `.director/runs/c-*/` (`findings.md`, `report.json`). F-ids come from the independent final review `c-final/findings.md` (T-152).
- "Rerun here" marks a check rerun while writing this report: web at `027d7f9` (no web change since), Android at `822990e`.

Every ticket id and commit cited here was checked to exist (see [Checks](#checks-behind-this-report)).

## 1. Baseline and final state

| | Baseline | Final |
|---|---|---|
| Commit | `3f27f3d` on `main` (tag v1.20.0 plus docs commits) | `822990e` on `pre2/closure` (`027d7f9` plus the T-157 test fix) |
| Version | 1.20.0, versionCode 37, watch 1000037 | 1.21.0, versionCode 38, watch 1000038 (`14fc2a8`, D-34) |
| Commits | — | 110 in `3f27f3d..822990e` |
| `origin/main` | `3f27f3d` | still `3f27f3d` (checked with `git rev-parse origin/main`) |

Nothing was merged to `main`. Nothing was tagged, released, deployed or published. No Play Console action was taken.

All work was integrated on the branch `pre2/closure` (D-9), because every merge to `main` publishes GitHub Pages. No pull requests were opened: each ticket was a local `director/c-*` branch, reviewed by the lead and rebased onto `pre2/closure`. The PR fields that section 17 asks for (problem, root cause, scope, tests, limits) live in each run's `report.json` and in the commit messages. `pre2/closure` is on `origin` and GitHub Actions ran on it (section 10).

## 2. States, kept separate

| State | Status at `822990e` |
|---|---|
| Engineering complete | Mostly. A, C, D, E, F, G, H, I (code) and J/K docs are done. Open: ARCH-002/003/004 (deferred, D-33). |
| Automated verification complete | Yes for the unit, vector and e2e layers. Web 3972 tests pass at `027d7f9` (no web change since) and Android 630 unit tests pass at `822990e`. CI run 52693175680 at `822990e` passed `web`, `e2e`, `android` (unit tests and lint) and `android-ui` (instrumentation). |
| Physical device verification | **Not done in this program.** Phone, watch, TalkBack and phone browser checks are all open (section 11). |
| Store submission ready | **No.** Docs are prepared. Screenshots, feature graphic, FGS video, 1.21.0 release notes, a 1.21.0 bundle audit and the closed test are missing (section 15). |
| Published | **No.** Nothing released, deployed or submitted. |

## 3. Work items and commits

Program tickets T-105…T-158 (54 tickets). Every implementation commit is in `3f27f3d..822990e`.

| Workstream | Tickets | Main commits |
|---|---|---|
| A correctness (BUG-001…008) | T-105 investigation (c-insight), T-120 contract, T-127 web, T-128 Android, T-133 review, T-135 review fixes 1–10, T-141 round 2, T-147 R3-01, T-149 R4, T-151 duplicate Water row, T-119 BUG-008, T-142 rating click, T-154 Statistics identity (F1/F11/F13) | `bd4405f`, `500ee31`, `e590f6e`, `47f6600`, `7950566`, `c119aeb`, `578c9af`…`27c9eae`, `21e37ca`, `5a09dc8`, `c735941`, `2091f99`, `922ca21`, `1e197b8`, `466a69b`, `bb536a6`, `feff4b6`, `1939648`, `3c0781f`, `027d7f9` |
| A BUG-007 revalidation | T-108 (c-regr) | investigation only; device paths in section 11 |
| B architecture | ARCH-001 T-120; ARCH-005 T-122; ARCH-006 T-143; ARCH-007 T-144 | `bd4405f`, `7333943`, `d93a0ad`, `9dc6415`, `f3c871c`, `f4ffc12`, `f4f8ff5`, `ca56418`, `7d3612e` |
| C data durability | T-106 audit (c-data), fixes (c-datafix), T-156 Android legacy fixtures | `5e1facc`, `c8fb162`, `2075dab`, `176e3d1`, `b252a26`, `7796786`, `a4f1459`, `dc81223`, `02a17d1` |
| D recipes | T-109…T-112 audits (c-rec1…4), T-118 apply (c-recdata), T-123 Kasuya, T-136 verification states and scaling | `b7cfc9f`, `45a91f9`, `5c7bf01`, `58b7b5f` |
| E water and grinders | T-107 review (c-sci), T-121 water fixes, T-122 grinder fixes | `c12296b`, `7333943`, `d93a0ad`, `922ca21` |
| F QA | T-113 e2e, T-117 instrumentation, T-132/T-134 e2e flake, T-137/T-139 time, T-138 lint and CI, T-140 acceptance, T-153 CI gates, T-157 StatsTimeTest flake | `5cb510f`, `066552d`, `66c06b5`, `6c952a9`, `2d282fb`, `4ad5d15`, `0a28d1d`, `192e8d5`, `a8fda64`, `d3ce0fb`, `2a8cc1a`, `230649d`, `aa2fbf2`, `1390eaa`, `822990e` |
| G performance | T-115 baselines (c-perf), T-129 web, T-130 both, T-131 Android | `abb945f`, `e7e5520`, `a94b74a`, `29e7f97` |
| H UX | T-116 web audit (c-uxweb), T-124 web fixes, T-125 Android 200 %, T-145 Android audit (c-uxand), T-150 Android fixes | `f9684b1`, `f293d24`, `4d21231`, `fb8d9e1`, `bc7f68c`, `6f59362`, `315c7d0`, `7d0635e`, `10f6797`, `844149b`, `232bcf0` |
| I Android/Wear | T-126 notification after process death, T-146 Wear review (c-wear), T-148 W1–W8 | `f293d24`, `2fa2c6b`, `a0a72ff`, `dce7b33`, `8a2f8bd`, `615844b`, `05f4d1b`, `7e4408e`, `1a1e4cf`, `fbc356b` |
| J Play preparation | T-114 docs (c-play), T-155 F4 corrections | `c3ee045`, `f2bd422` |
| K docs | T-143 docs split, T-155 status, register, version, changelog | `9dc6415`, `89e71a8`, `153cdc2`, `14fc2a8` |
| §17–20 | T-152 final review (c-final), T-158 this report | this commit |

## 4. Defects found and fixed, by workstream

Each row lists the investigation that found the defects and the commits that fixed them.

| Workstream | Found by | Defects | Fixed by | Status at HEAD |
|---|---|---|---|---|
| A comparison and learning | c-insight (T-105) | BUG-001…006 all present at v1.20.0 on web and Kotlin (45 paired repros). BUG-008 (T-119) | T-127, T-128, T-119 | Fixed. `comparison.json` 135 cases, 0 pending, run on both platforms (c-final). The program repro `temp-water` gives `{mixed, worsened}`. |
| A comparison reviews | c-rev1 rounds 1–5 (T-133) | Round 1: 10 (9 P2, 1 P3). R2-01 P1, R2-02 and R2-03 P2. R3-01 P2. R4-01 P2, R4-02 and R4-03 P3. Duplicate Water row P3 | T-135, T-141, T-147, T-149, T-151 | Fixed. c-rev1 signed off: 868-case differential, 0 web/Android differences. |
| A Statistics identity | c-final F1, F11, F13 | Grind-change insight and Changes chart used only the model; missing revision defaulted to 1; bean-name scope differed on Kotlin | T-154 (`3c0781f`, `027d7f9`, D-32) | Fixed. Shared `stats-identity.json` runs on both platforms. |
| C data | c-data | C-01 Android deleted brews returned on import (P1). C-02 web dedup lost inverted/submittedBy variants (P1). C-03 one bad grinder blocked the Android import (P1). C-04 IndexedDB damage hidden (P2). C-05 preferences outside portable restore (P2) | c-datafix (`5e1facc`, `c8fb162`, `2075dab`, `176e3d1`, `a4f1459`) | C-01…C-04 fixed. C-05 kept as documented scope (D-12, `7796786`). |
| E water | c-sci (T-107) | E-W1 1,300 feasible dilution targets rejected per platform (P1). E-W2 218 rounded blend mismatches (P2). E-W3 composition not kept in history (P1). E-W4 stock wording (P2). E-W5 TDS/potability wording (P2) | T-121 (`c12296b`, `922ca21`); E-W3 by T-127/T-128 (`1c38c21`, `c119aeb`) | Fixed. |
| E grinders | c-sci | E-G1 µm mislabelled as burr gap (P1). E-G2 Sculptor 078 mechanism (P2). E-G3 negative calibration (P1). E-G4 import revision conflict (P1). E-G5 settings leaked across devices (P1) | T-122 (`7333943`, `d93a0ad`, D-19, D-20, D-27); E-G5 by T-127/T-128 | Fixed. Sculptor 078 `maxStep` stays unknown: the maker page could not be read (c-grindfix). |
| F time | c-time (T-137) | TIME-01 web elapsed time rewinds (P1). TIME-02 stale day/zone (P2). TIME-03 unbounded timestamps (P2). TIME-04, TIME-05 (P3) | T-139 (`a8fda64`, `d3ce0fb`, `192e8d5`, `0a28d1d`, `4ad5d15`, D-30) | Fixed. |
| F QA found | c-atest, c-accept, c-flake, c-regr | T-125 Android 200 % clipping, T-126 notification lost after process death, T-142 rating click lost, T-132 e2e flake, 9 phone lint errors | T-125/T-126 (`f293d24`), T-142 (`1939648`), T-134 (`2d282fb`), T-138 (`2a8cc1a`) | Fixed. The later StatsTimeTest flake T-157 is fixed by `822990e`: the test drives the 30 s poll instead of waiting 35 s. |
| G performance | c-perf (T-115) | 4 P1: web journal renders every row; every tab focus re-reads the journal; bean ledger O(beans × entries); Android journal I/O on the main thread. 4 P2 and 1 P3 | T-129, T-130, T-131 | P1 and P2 fixed. P3 fixed on web; Android stats still compute in composition (91 ms at 10k on JVM, c-perf). |
| H web UX | c-uxweb (T-116) | F1–F18 (6 P1, 7 P2, 5 P3) | T-124 (`f9684b1`, D-25, D-26) | Fixed. |
| H Android UX | c-uxand (T-145) | A1–A15 (4 P1, 5 P2, 6 P3), A16 ANR note | T-150 (`4d21231`…`232bcf0`) | A1–A10 and A12–A15 fixed and checked on dial36 with before/after shots. A11 declined (P3, owner decision). A16 not investigated. |
| I Wear | c-wear (T-146) | W1–W3 (P1), W4–W8 (P2) | T-148 (`2fa2c6b`…`1a1e4cf`, D-31) | Fixed in code with unit tests. None tried on a real watch. |
| D recipes | c-rec1…4 | 125 recommended data changes and 51 text fixes (data corrections, not severity-rated defects) | T-118 (`b7cfc9f`), T-123, T-136 | 105 of 125 changes applied. The other 20 need an owner decision or a source (c-recdata). |
| J/K docs | c-final F4, F5, F6, F12 | False Play facts, stale status, stale register, version still 1.20.0 | T-155 (`f2bd422`, `89e71a8`, `58b7b5f`, `14fc2a8`) | Fixed. `scripts/audit-sync.mjs` returns ok (rerun here). |
| F CI | c-final F7 | Pages did not wait for e2e; count and landing checks were not in CI | T-153 (`1390eaa`) | Fixed. `ci.yml` `pages: needs: [web, e2e, android, android-ui]`. No doc-reference check exists yet. |
| C legacy | c-final F8 | No fixture from an old Android build | T-156 (`02a17d1`) | Android half fixed: v1.11.0…v1.17.0 exports and filesDir stores, plus Android→web→Android. Old IndexedDB store snapshots are still not fixtured. |

## 5. Architecture improvements

- ARCH-001: one recorded comparison contract ([comparison](../architecture/comparison.md)) shared by TS `comparison.ts` and Kotlin `Comparison.kt`. Shared vectors (`comparison.json`, 135 cases) cover all modes: strict reproducibility, learning, statistical grouping, human comparison and legacy. All 15 QA-004 scenarios are tagged.
- Captured-input replans use one derived-descendant rule for dose, water and beverage modes (T-149, `466a69b`), replacing per-case fixes.
- Optional schema extension (D-17): journal revision 10 records `grinderBurrs`; water snapshots record composition per litre (`c119aeb`, `1c38c21`).
- ARCH-005: the grinder model is separate from the physical device. µm means estimated grind size, with measure metadata (D-19). Calibration revisions are nonnegative, newest by time, and remapped on import (D-20, D-27).
- ARCH-006: CLAUDE.md is a 65-line operating index; the detail lives in focused docs mapped in [docs/index.md](../index.md) (T-143).
- Android journal I/O runs on a single-writer queue off the main thread, flushed on `onStop` (`a94b74a`, `29e7f97`).
- Android deletions live in `journal-deleted.json` beside a plain `journal.json` that 1.20.0 can still read (`a4f1459`, D-13).

## 6. Tech debt removed

- ARCH-007 (T-144): 6 dead web functions, narrowed internal exports, 8 unused web i18n keys, 21 unused Android strings (EN+PL) and the dead `WearUpdate.outdated` removed. Each removal has zero-hit proof in `c-dead/report.json` (`f3c871c`, `f4ffc12`, `f4f8ff5`, `ca56418`, `7d3612e`).
- Unused Android UI test helpers removed (`6c952a9`).
- 9 phone lint errors (`LocalContextGetResourceValueCall`) fixed. Lint now gates CI for app and wear in both flavors (T-138).
- Recipe register drift is now checked by `scripts/audit-sync.mjs` (T-155).

## 7. Remaining debt

| Item | Why open | Evidence |
|---|---|---|
| ARCH-002/003/004: decompose insight, stats and sharing | Deferred to 2.0 preparation (D-33). Behaviour is fixed and covered by vectors; a large refactor now risks regressions before release. | c-final F9. Sizes at review: `insight.ts` 549, `stats.ts` 564, `share.ts` 414, `Stats.kt` 709, `Share.kt` 522 lines |
| Old IndexedDB store snapshots | Only exports and Android stores are fixtured | c-legacyand `not_done`, c-final F8 |
| Android stats computed in composition | 91 ms at 10k entries on JVM. Acceptable for the 10k target (D-28); not moved off the main thread | c-perf P3 |
| No doc-reference check in CI | F7 remainder | `.github/workflows/ci.yml` |
| `audit-sync.mjs` not in CI | Script exists and passes locally | c-docs2 `not_done` |
| 20 recipe changes not applied | Need an owner decision or a readable source: AeroPress grind convention, SOUP/Zuppa maxDose, allongé 92 °C, sprover 60 s, OXO manual | c-recdata `not_done` |
| A11 (Android recipe summary on ~360 dp) | Declined as by design. Owner decides whether Ratio/Temperature/Time must stay above Start. | c-uxafix `not_done` |
| A16 ANR during locale + night-mode switching | Seen once on dial36; not investigated | c-uxand A16 |
| KINGrinder K0–K5 | Not added; data first (D-22) | D-22 |
| C-05 settings and favourites outside the portable export | By decision; scope documented in both apps | D-12, [backup scope](../data/backup-scope.md) |

## 8. Recipe verification

Counted with `node scripts/catalog-counts.mjs --check` (rerun here) and, for the baseline, from `git show 3f27f3d:shared/data/methods.json`.

| State | 1.20.0 (`3f27f3d`) | 1.21.0 (`822990e`) |
|---|---:|---:|
| primary (original verified) | 5 | 19 |
| verified-core | — (state did not exist) | 8 |
| secondary | 0 | 6 |
| adapted | 39 | 8 |
| generic | 13 | 13 |
| experimental | — (state did not exist) | 1 |
| unverified | 0 | 2 |
| **total** | 57 | 57 |

Method: four source audits (T-109…T-112) checked creator transcripts with timestamps, manufacturer pages and championship records, then merged them into the 57-entry register [recipe-audit.json](recipe-audit.json) (T-118). A recipe is verified only when dose, water, temperature and pour targets come from the source (D-24). An adapted Dial temperature keeps a recipe at verified-core or adapted. The final review spot-checked 9 recipes against the saved evidence strings; all 9 matched (c-final). `april-obata` stays in the catalogue as unverified (D-11), and Kasuya 4:6 follows its source: 1/2/3 last pours, remove at 3:30, ENGINE 2 (D-23, `45a91f9`). The owner has no espresso machine, so espresso recipes are source-checked only.

## 9. Water and grinder validation

- Water (WATER-001…003): c-sci compared 15,868 numeric cases per platform against an independent reference. Earlier work had covered 53,361 concentrate combinations. The review found 1,300 feasible dilution targets falsely rejected and 218 rounded blend mismatches per platform; both are fixed in T-121 with reference regression vectors. The stock convention is now "dissolve, then fill to the final mass" (D-21). The copy no longer claims potability or that GH/KH equal TDS. No physical water assay or scale calibration was done (c-waterfix `not_done`).
- Grinders (GRINDER-001…003): all 34 models audited. 24 convert µm, 10 are notation-only. µm is labelled "estimated grind size" (D-19). Fellow and Uniform curves are marked as interpolated from recommended ranges. C40 vs Red Clix keeps its 2× click relation (vector). Sculptor 078 is stepped with `maxStep` unknown. No fictional coefficient was added and no model was added (D-22).

## 10. Automated testing

| Suite | Baseline `3f27f3d` (c-regr) | Final (`027d7f9` web, `822990e` Android) |
|---|---|---|
| Web unit/vector (`vitest`) | 38 files, 3383 tests | 45 files, **3972 tests passed** (rerun here) |
| Android app unit (github + play) | 240 + 240 | **290 + 290, 0 failures, 0 skipped** (rerun here) |
| Wear unit (github + play) | 8 + 8 | **27 + 23** (rerun here) |
| Web e2e (Chromium) | none | 4 specs, 19 tests (`npx playwright test --list`). 19/19 passed at `feff4b6` (c-final); the CI `e2e` job passed at `822990e` |
| Android instrumentation (API 36 emulator) | none | 22 tests in 10 classes. CI `android-ui` job passed at `822990e`; c-atest and c-uxafix ran them on dial36 |
| Lint (app + wear, both flavors) | phone lint: 9 errors | clean (c-final at `feff4b6`; CI `android` job at `822990e`) |
| `catalog-counts.mjs --check`, `landing-check.mjs` | ok (118 PL/EN pairs) | ok (119 PL/EN pairs, rerun here) |
| Shared contract vectors | BUG-001…006 not covered | `comparison.json` 135 cases, 0 pending; `stats-identity.json`; legacy fixtures v1.11–v1.19 (web) and v1.11.0–v1.17.0 (Android) |

Hosted CI (`gh run list --branch pre2/closure -L 30`, read before the last three runs finished): 24 of the 28 completed runs succeeded. The four failures were earlier runs, fixed by later commits: three e2e failures from flake T-132 (fixed by `2d282fb`) and one Android setup failure (fixed by `230649d`). The last four runs all passed `web`, `e2e`, `android` and `android-ui`: 52664631816 at `232bcf0`, 52691395649 at `153cdc2`, 52691839444 at `027d7f9` and 52693175680 at `822990e`. `pages` was skipped because the branch is not `main`.

## 11. Physical device verification

**None was done in this program.** No agent touched the owner's phone or watch. The rule was never to reset the owner's data. The earlier [device pass](device-pass-2026-12-27.md) covers 1.19.1/1.19.3 builds only.

The owner must check these on a release build of 1.21.0:

**Phone (OnePlus 12, CPH2581)**
1. App Links: cold start, warm start, activity recreation. After Play signing, a Play-installed link. The share preview must not save or start a brew by itself (BUG-007).
2. Timer: foreground, background and lock-screen notification; Live Update promotion; notification permission denied; process kill while running (T-126); reboot recovery; pause/resume; countdown and overtime; explicit finish.
3. Sound and haptics: app switches under silent, vibrate, DND and system touch-sound settings. Dial audio must not depend on system settings (BUG-007). Listen for a double end sound (plan end plus "water passed").
4. Large text 200 %: navigation labels, recipe steps, brew screen keeps ring, clock and plan bar (A2, A3), Statistics `Kv` rows in PL (A1), landscape brew (A6).
5. Widget and notification navigation, rotation, system photo picker, brew-card share sheet, CSV and JSON export/import both ways, recovery without clearing data.
6. The Android comparison "Water amount" input row renders correctly (F14).

**Wear OS watch (real device, both flavors)**
1. Play flavor cold launch does not crash (W1); no sideload path exists in the Play build.
2. Session mirror, step haptics, END buzzes once at the planned end; silent at the 30-minute cap and after restore (W6).
3. Pause/resume from the watch, including stale commands after a phone restart (W2, W3, W4).
4. Disconnect: "last known" state, pending and failed commands (W5); notification permission prompt and denial (W7).
5. GitHub flavor update: installed, declined, failed, retried (W8).

**TalkBack (phone)**
1. The screen under the brew overlay is hidden from TalkBack (A4); only the uiautomator tree was checked.
2. Search field label (A8), favourite target size (A13), focus order on recipe and brew screens.

**Browser on a phone (installed PWA)**
1. Install, offline start, update prompt; normal requests stay separate from the optional community download.
2. Brew screen v2 at 320 px, 200 % text, light and dark, reduced motion.
3. Statistics after midnight and after a time-zone change (TIME-02).

## 12. Performance before and after

Environment: Apple M2 Pro, Node v26.10, desktop Chrome 159 (1× CPU unless stated), JVM 17. **No phone or ART measurement exists**; phone numbers were not measured.

| Path | Before (v1.20.0) | After | Source |
|---|---:|---:|---|
| Web `/journal` render, 1k entries | 420 ms | 152 ms | c-perfweb `before.json` / `after.json` |
| Web `/journal` render, 10k | 4,565 ms, 103,642 DOM nodes, 261 MB | 689 ms, 2,722 nodes, 44 MB | c-perfweb |
| Web tab-focus refresh on `/journal`, 10k (main thread blocked) | 8,521 ms | 0 ms | c-perfweb |
| Web Statistics render, 10k | 876 ms | 671 ms | c-perfweb |
| Web bean ledgers, 10k (Node) | 534.7 ms | 3.0 ms | c-perfboth |
| Web beans CSV, 10k (Node) | 818.4 ms | 4.6 ms | c-perfboth |
| Kotlin bean ledgers, 10k (JVM) | 404.0 ms | 2.4 ms | c-perfboth |
| Kotlin beans CSV, 10k (JVM) | 485.7 ms | 5.6 ms | c-perfboth |
| Android save, 10k: work on the main thread | 241 ms | 1.70 ms (disk work ~93 ms moved to IO) | c-perfand |
| Android journal load submission, 10k | 329 ms | 0.042 ms | c-perfand |
| Web stats domain at 10k (Node): trends / insights / overview | 59 / 20 / 34 ms | 80.7 / 50.6 / 21.1 ms | c-perf / c-final |

The last row comes from two different runs (c-perf seeded harness vs the c-final probe), so it is not a like-for-like comparison. Both are far below the 2 s guard. The 1.19.1 `previousIndex` remains linear (c-perf). Storage is unchanged: the numbers do not justify Room or SQLite (PERF-003). The target size is 10,000 entries with margin (D-28). At 50k the web journal took 87 s and the bean CSV 56 s at baseline. 50k was not remeasured after the fixes.

## 13. Accessibility and visual audit

- Web (c-uxweb, T-116): 60 rendered screens at 360×780 and 1440×900, PL/EN, light/dark, Swiss/Gruvbox/Nord, 200 % text, keyboard. 18 findings, all fixed in T-124. Contrast and focus rings passed. An e2e no-overflow check guards narrow layouts (`f9684b1`).
- Android (c-uxand, T-145): 56 screenshots on dial36 with uiautomator dumps; PL/EN, light/dark, Swiss and Gruvbox, font 1.0/1.3/2.0, landscape, full brew flow. A1–A15 fixed except A11 (T-150). `UiAuditTest` adds 5 Compose guards. Before/after shots are in `c-uxafix/shots/`.
- Not done: TalkBack on a device, installed-PWA audit on a phone, physical ergonomics while brewing.

## 14. Android, Web and Wear compatibility

- Android: phone minSdk/target 36, watch minSdk 33/target 36, `app.dial.coffee` and the signing identity are unchanged. Play and GitHub flavors both build and test. Only `wear/src/github/AndroidManifest.xml` holds the install permission (c-final).
- Data: `FILE_VERSION` 1 is unchanged. Brew `ENGINE` went to 2 for the Kasuya source fix (`45a91f9`), with property vectors regenerated. Old files from web 1.11–1.19 and Android 1.11.0–1.19.0 load on both platforms. `journal.json` stays a plain array that 1.20.0 reads (`a4f1459`). A downgrade to 1.20.0 with a real journal was not tried on a device (c-datafix).
- Cross-platform: Web→Android→Web and Android→Web→Android round trips run as tests (`b252a26`, `02a17d1`).
- Wear: schema revision 3 (`fbc356b`). Commands name their session and revision, and the phone ignores stale ones (W2).

## 15. Google Play readiness

Prepared (T-114, T-155): [checklist](../play/checklist.md) of 10 ordered owner steps, [listing](../play/listing.md) PL/EN within the character limits, [console answers](../play/console-answers.md) with sources, and a [screenshot and FGS video plan](../play/screenshots.md). The listing facts were corrected for 1.21.0 (F4).

Missing:
- 8 phone screenshots per language and 2 Wear screenshots: not captured.
- Feature graphic 1024×500: not made.
- FGS video: not recorded.
- 1.21.0 release notes: listing §6 still holds the 1.20.0 notes. The checklist still names 1.20.0 bundles and versionCode 37.
- Built-bundle audit: from the 1.20.0 build; it must be redone for 1.21.0. `bundletool` per-device sizes and 16 KB alignment were not checked.
- Closed test: 12 testers for 14 days (a personal account rule), then the production application.

## 16. Owner-only actions

1. Decide on this report (section 20) and whether to merge `pre2/closure` to `main`. Merging publishes GitHub Pages.
2. Run the device checks in section 11.
3. Decide A11 and the 20 open recipe changes (section 7).
4. Finish the Play Console account verification and Android developer verification for `app.dial.coffee` with the existing certificate.
5. Set up Play App Signing with the existing key (PEPK). Then check the Play SHA-256 against `web/static/.well-known/assetlinks.json`.
6. Build and sign the 1.21.0 bundles with `scripts/play-bundle.sh`; install the release build on the phone once.
7. Capture the screenshots, feature graphic and FGS video; write the 1.21.0 release notes.
8. Run the closed test (12 testers, 14 days) and apply for production.
9. Release and deploy through the owner's own workflow.

## 17. External blockers

- Google Play: developer account verification and Android developer verification. Their timing is outside the project's control.
- Google Play: a personal account must run a closed test with at least 12 testers for 14 continuous days before production. After that comes Google's review, which usually takes up to 7 days (checklist step 10).
- Source access: the Timemore Sculptor 078 click count (HTTP 429) and the OXO manual could not be read, so those values stay unknown or secondary.

No code defect is blocked by a third party.

## 18. Remaining risks

- **No device evidence for this build.** Earlier crashes, such as the 1.19.3 one, showed up only on a device. The Wear fixes W1–W8 change the Data Layer protocol and have never met a real watch.
- **The release (R8) build** of 1.21.0 has not been run on a phone.
- **Statistics identity (T-154)** landed last, so it has had the least review time. Its CI run is green.
- **Large modules stay large** (D-33). Future changes to insight, stats and sharing carry more regression risk.
- **Performance figures** come from a desktop. A mid-range phone will be several times slower (c-perf).
- **Old IndexedDB layouts** are not fixtured, so a reader regression on old browser storage would not be caught.

## 19. Recommendation for 2.0

1. Merge to `main` only after the section 11 device checks pass on a 1.21.0 release build, then release 1.21.0 through the owner's workflow.
2. Start 2.0 preparation with ARCH-002/003/004 (D-33). Use the existing vectors as characterization tests and keep behaviour changes out of those refactors.
3. Add `audit-sync.mjs` and a doc-reference check to CI; fixture old IndexedDB stores.
4. Measure performance once on the CPH2581 with a copy of synthetic data, not the owner's data.

## Area table

| Area | Baseline (v1.20.0) | Final (`822990e`) | Evidence | Remaining work |
|---|---|---|---|---|
| A Correctness | BUG-001…006 present on both platforms | Fixed under one comparison contract; BUG-008 and Statistics identity fixed | c-insight, c-rev1 sign-off, c-final, T-127, T-128, T-154 | BUG-007 device paths |
| B Architecture | Comparison logic spread over insight/stats; monolithic CLAUDE.md (27 sections) | ARCH-001, 005, 006, 007 done | `bd4405f`, T-143, T-144 | ARCH-002/003/004 (D-33) |
| C Data | Deleted brews returned on Android; variants lost on web; one bad grinder blocked import | Fixed; legacy fixtures from both platforms; round trips both ways | c-data, c-datafix, `02a17d1` | Old IndexedDB snapshots; device downgrade |
| D Recipes | 5 primary, 39 adapted | 19 primary, 8 verified-core, 6 secondary, 8 adapted, 13 generic, 1 experimental, 2 unverified | `recipe-audit.json`, catalog-counts | 20 open changes; espresso not hardware-checked |
| E Water/grinders | 1,300 false rejections; µm called burr gap; negative calibration | Fixed with reference vectors; honest µm semantics | c-sci, T-121, T-122 | Sculptor maxStep; no assay |
| F QA | 0 e2e, 0 instrumentation; web 3383, Android 496 unit tests | 19 e2e, 22 instrumentation, web 3972, Android 630; CI gates green at `822990e` | section 10 | Doc-reference check; IndexedDB fixtures |
| G Performance | Web journal 10k: 4.6 s render, 8.5 s focus block; ledgers O(n²) | 0.7 s render, 0 ms block; ledgers 177× faster | c-perf, c-perfweb, c-perfboth, c-perfand | Phone not measured |
| H UX/a11y | 18 web and 15 Android findings | All fixed but A11 | c-uxweb, c-uxand, T-124, T-150 | TalkBack, phone PWA |
| I Android/Wear | W1–W3 P1 open; notification lost after process death | Fixed in code with unit tests | c-wear, T-148, T-126 | Real phone and watch passes |
| J Play | No current listing or answers | Docs prepared and corrected for 1.21.0 | `docs/play/`, T-114, T-155 | Screenshots, graphic, video, notes, bundles, closed test |
| K Docs | Stale status and Play facts | Docs index, status, register and changelog current | T-143, T-155 | This report (now written) |

## Severity table

| Severity | Discovered | Fixed | Remaining | Externally blocked |
|---|---:|---:|---:|---:|
| P1 | 35 | 34 | 1 | 0 |
| P2 | 49 | 47 | 2 | 0 |
| P3 | 22 | 19 | 3 | 0 |
| Not rated | 7 | 6 | 1 | 0 |
| **Total** | **113** | **106** | **7** | **0** |

How this was counted:

- One row per numbered defect finding with an explicit severity in an investigation or review run.
  - P1: BUG-001…006 (the program files them as P0/P1 without a per-bug split; counted as P1), C-01…03, E-W1, E-W3, E-G1, E-G3, E-G4, E-G5, TIME-01, web F1–F6, Android A1–A4, W1–W3, four c-perf P1s, R2-01 and c-final F3.
  - P2: C-04, C-05, E-W2, E-W4, E-W5, E-G2, TIME-02, TIME-03, web F7–F13, Android A5–A9, W4–W8, four c-perf P2s, c-rev1 round-1 findings 1–9, R2-02, R2-03, R3-01, R4-01, and c-final F1 and F4–F9.
  - P3: TIME-04, TIME-05, web F14–F18, Android A10–A15, the c-perf P3, c-rev1 finding 10, R4-02, R4-03, the duplicate Water row, and c-final F11–F14.
- Not double counted: c-final F2 repeats A1–A15, and F10 repeats A10. The c-rev1 round-2 "remaining parts" of findings 1 and 5 are counted under round 1. The c-rev1 round-5 note "Android input row not rendered" is counted as F14.
- Not rated: BUG-008 (T-119), T-125, T-126, T-142, T-132, T-157 and A16. The 9 lint errors count as one item under T-138 and are listed in section 6, not here. BUG-007 is a revalidation, not a defect. The 125 recipe data changes and 51 text fixes are data corrections and are reported in section 8.
- Remaining:
  - P1: F3, because the closure DoD needs device passes and the owner's decision.
  - P2: C-05 (kept by D-12) and F9 (deferred by D-33).
  - P3: A11 (declined), the c-perf P3 Android half, and F14 (device rendering).
  - Not rated: A16.
- "Fixed" means fixed in code with automated tests at `822990e`. W1–W8 and the Android UI fixes still need the device checks in section 11. The F7 and F8 remainders (doc-reference check, IndexedDB snapshots) are listed as debt in section 7.

## Decision: CONDITIONALLY READY

**CONDITIONALLY READY.** The engineering and automated verification for 1.21.0 are complete enough to release, under these conditions:

1. The device checks in section 11 pass on a 1.21.0 release build: phone, real watch, TalkBack, phone browser.
2. CI on `pre2/closure` stays green at the commit that is merged.
3. The owner accepts the remaining debt in section 7, mainly ARCH-002/003/004 (D-33).

Why not READY: no physical device verification was done, the Wear protocol changes are unverified on hardware, and the Play materials are not finished.

Why not NOT READY:
- Every P0/P1 code defect found by the program is fixed and covered by shared vectors or tests.
- Both platforms agree on 868 comparison cases.
- The final review's P1 code finding (F2) and its P2 findings are fixed or decided.
- All local suites pass at HEAD.
- Hosted CI is green at `822990e`.

Store submission is a separate track: it needs the section 15 materials and the closed test, whatever is decided here.

## Owner summary (PL)

Program zamknięcia przed 2.0 jest technicznie skończony. Wszystko leży na gałęzi `pre2/closure` (`822990e`, wersja 1.21.0). Nic nie trafiło do `main`. Nic nie zostało wydane ani opublikowane.

Co jest zrobione:
- Naprawione błędy porównań i uczenia (BUG-001…008). Telefon i web liczą to samo w 868 przypadkach.
- Statystyki nie mylą już dwóch różnych młynków.
- Dane: stare pliki z web i z Androida wczytują się na obu platformach. Usunięte wpisy już nie wracają.
- Przepisy: 19 sprawdzonych ze źródłem (było 5), 8 sprawdzonych w rdzeniu.
- Woda i młynki: poprawione wzory i uczciwe opisy µm.
- Dziennik na web przy 10 000 wpisów: 0,7 s zamiast 4,6 s.
- Testy: web 3972, Android 630, do tego 19 testów e2e i 22 na emulatorze. CI na GitHubie jest zielone.

Czego nie zrobiono:
- Nic nie było sprawdzane na Twoim telefonie ani na zegarku. Lista jest w sekcji 11.
- Podział dużych modułów (ARCH-002/003/004) odłożony na 2.0.
- Brakuje materiałów do Google Play: zrzutów, grafiki, wideo FGS, notatek 1.21.0 i testu zamkniętego.

Decyzja: **warunkowo gotowe**. Warunek to przejście testów na telefonie i zegarku na buildzie release 1.21.0. Dopiero potem merge do `main` i wydanie. O obu decydujesz Ty.

## Checks behind this report

| Command | Result |
|---|---|
| `cd web && npm ci && npx vitest run` | 45 files, 3972 passed, exit 0 |
| `cd android && ./gradlew testGithubDebugUnitTest testPlayDebugUnitTest` (JDK 17), at `027d7f9` and again at `822990e` | exit 0 both; app 290 + 290, wear 27 + 23, 0 failures, 0 skipped |
| `node scripts/catalog-counts.mjs --check`; `node scripts/landing-check.mjs`; `node scripts/audit-sync.mjs` | ok; 119 PL/EN pairs; ok (57 recipes) |
| `gh run list --branch pre2/closure -L 30`; `gh run watch 52691839444 --exit-status`; `gh run watch 52693175680 --exit-status` | exit 0 both; `web`, `e2e`, `android`, `android-ui` success at `027d7f9` and `822990e` |
| `git rev-parse origin/main` | `3f27f3d` |
| Reference check: every T-id in `tickets.json`, every D-id in `decisions.json`, every short SHA via `git cat-file -e`, every relative link resolves | all found (script output in `.director/runs/c-report/report.json`) |
