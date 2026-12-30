# Remaining issues at v1.19.0

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

From the final audit ([pre-2.0-final-audit.md](pre-2.0-final-audit.md)), 2026-12-27, base `790dc8b`. Each item has evidence that can be rechecked. Priority: **P0** blocks a public (Play) release, **P1** fix before 2.0, **P2** fix when convenient, **P3** note.
"Unverified" items are not known defects; they are checks that were never done on hardware.

## Defects and documentation errors

| ID | Pri | Area | Issue | Evidence | Suggested fix |
|---|---|---|---|---|---|
| RI-01 | P1 | Performance | Statistics `trends()` is quadratic: 4.8 ms / 64 ms / **4,449 ms** for 100 / 1k / 10k entries (web, this Mac). Each entry in range calls `previousEntry(entries, e)` over the whole journal. | `web/src/lib/stats.ts:215-219`; Kotlin `domain/Stats.kt:283-284` (same shape, not measured); measurement in the audit §6.10 | Index entries once by recipe (+ bean) in time order, then take the predecessor in O(1); keep `stats-trends.json` vectors unchanged on both sides. |
| ~~RI-02~~ | Done | Play | **Done 2026-12-27:** both files describe 1.19.1 (`play` flavor), dated 2026-12-27; IARC answer is now "users can share content" (owner decision), Data safety stays "no data collected or shared" with the reason per feature. Was: `docs/play/console-answers.md` and `docs/play/listing.md` say they match 1.12.3. Since then: bean photos (1.14), share links / brew cards / share sheet / App Links (1.18), CSV (1.19). The IARC answer "users cannot communicate or share content in the app" needs a fresh decision. | `docs/play/console-answers.md:3,17`; `docs/play/listing.md:6` | Recheck every answer against 1.19 `play` flavor; update listing feature copy; record the date. |
| RI-03 | P0 (Play) | Play | The FGS video the console answers point to does not exist. | `docs/play/console-answers.md` ("Use `docs/play/media/fgs-demo.mp4`"); `ls docs/play/media` → no such directory | Record on the device (Start → Live Update → Pause). Needs hardware. |
| RI-04 | P0 (Play) | Play | No store screenshots (phone and Wear 384×384) and no closed test (12 testers, 14 days) started. | `docs/play/console-answers.md:43`; D-12; CLAUDE.md status | Capture on device after the device pass; start the closed test. |
| RI-05 | P1 | Release data | `changelog.json` dates are in the future relative to the release: 1.15.0 "2026-12-28", 1.16.0 "2026-12-28", 1.17.0 "2026-12-29", 1.18.0 "2026-12-29", 1.19.0 "2026-12-30". `gh release list` shows all of them on 2026-12-27. Users see these dates in What's new. | `shared/data/changelog.json`; `gh release list` | Set the dates to the tag dates (a data-only change, `ChangelogTest` unaffected). |
| RI-06 | P1 | Docs | README is behind 1.15–1.19: line 3 says "two salts", and line 23 says "using baking soda and Epsom salt" (4 salts since 1.15). It does not mention Statistics, sharing / Brew Passport, water profiles, physical grinders or the dial-in engine. | `README.md:3`, `:23` | Update the feature list; keep the counts checked by `catalog-counts.mjs`. |
| RI-07 | P1 | Privacy | The privacy policy is correct but incomplete. It names export of "recipes, journal and beans" only. It does not mention bean photos (local), share links (the payload stays in the URL fragment), App Links, brew card images, CSV export or the water and grinder data in the export. | `landing/privacy/index.html` (read 2026-12-27) | Add a paragraph per feature in PL and EN; `landing-check.mjs` checks the pairs. |
| RI-08 | P2 | Docs | CLAUDE.md is stale in three places: "The app compiles and the unit tests pass (21)" (now 237 per flavor); "DB version 3" (now `DB_VERSION = 6`); the Android test command `testDebugUnitTest` does not run `:wear` tests (BuzzTest, 8). | `CLAUDE.md` Android and Journal sections; `web/src/lib/db.ts:13`; `android/app/build.gradle.kts:94` | Fix the three lines; suggest `./gradlew testGithubDebugUnitTest testPlayDebugUnitTest` at the root (what CI runs). |
| RI-09 | P2 | Docs | `docs/roadmap/pre-2.0.md` and `risks.md` still describe the discovery state (19 grinders, 8 verified recipes, R-01..R-07 open). R-01 to R-07 were fixed in 1.12.2. | those files | Treat them as historical; this audit, backlog and progress are current. |
| RI-10 | P2 | Data | `water.json` `bh4` links the Barista Hustle article (HTTP 402, not read). Its numbers came from jayarr.coffee (CLAUDE.md), and `sca` links jayarr. The provenance URL does not point at the page that was read. | `shared/data/water.json` recipe `bh4` `source.url` | Point the URL at the page that was read, or add a note naming it. |
| RI-11 | P2 | Web build | The PWA build warns `Duplicate precache manifest entries found!`. It was first recorded 2026-12-17 and is still present (126 entries, 2040.51 KiB). | `npm run build` output | Dedupe `globPatterns` / `includeAssets` in `vite.config.ts`. |
| RI-12 | P3 | Android build | The debug phone APK is 62 MiB because it embeds the 31.8 MB debug watch APK. That slows the wireless-ADB installs on the owner's phone. | `app-github-debug.apk` 65,445,413 B | Optional: embed the release watch APK, or skip embedding in debug unless asked. |
| RI-13 | P3 | Data | `holy-water` is `verified: true` with an empty `source.url` and `source.author`. This is allowed (owner's confirmation, unknown author, CLAUDE.md), but the record does not say why it counts as verified. | `shared/data/water.json` | Add a note (e.g. "owner's choice; values from jayarr.coffee"). |
| ~~RI-14~~ | Done | Docs | **Done 2026-12-27** with RI-02: the date line names 1.19.1. Was: `docs/play/console-answers.md` says the answers were "rechecked 2026-12-26" at 1.12.3. Readers may think it covers later features. | same | Covered by RI-02. |

## Open program work (not defects)

| ID | Pri | Task | State | Evidence |
|---|---|---|---|---|
| RI-20 | P1 | DATA-001 recipe audit | Not started. 5 / 57 `verified: true`, 39 `adapted`, 13 `generic`, and no `docs/roadmap/recipe-audit.md`. Since v1.12.1, `methods.json` changed only in `f96d3bd` (OXO). | `git log v1.12.1..v1.19.0 -- shared/data/methods.json` |
| RI-21 | P2 | DATA-002 to DATA-005 | Not started (provenance fields, per-recipe scaling policy, 75–90 recipes). | backlog |
| RI-22 | P1 | Lance Hedrick transcripts | 8 Hedrick recipes, none verified; transcripts were never pulled. | CLAUDE.md status |
| RI-23 | P2 | DESIGN-002 token parity | Tokens duplicated in `app.css`, `Theme.kt` and `landing/style.css`, with no test (R-11). | no test references `Theme.kt` |
| RI-24 | P2 | DESIGN-001 / 003 / 004 | No screen inventory with Android screenshots, no nav review. On the web, reduced motion passes (UX-004); Android is unverified. | `docs/roadmap/ux-004-matrix.md` |
| RI-25 | P2 | UX-004 follow-ups N1, N2, N3, N5 | Design decisions pending: tab labels at 200 %, session title clamp, `h1` hyphenation, a non-colour current-tab marker. N4 (salts stay in grams in imperial) is awaiting owner confirmation. | `ux-004-matrix.md` notes |
| RI-26 | P1 | QA-001 e2e | No browser e2e and no Android instrumentation; `$effect` and multi-tab UI only checked by hand (R-19). | no `web/e2e`, no `android/app/src/androidTest` |
| RI-27 | P2 | QA-003 performance | No baselines on device: cold/warm start, memory, battery, Wear latency. The web stats numbers are in the audit §6.10. | — |
| RI-28 | P1 | QA-004 legacy fixtures | No files written by real 1.11 / 1.12 builds in `shared/test-vectors/legacy/`; legacy cases are synthetic, inside individual vector files. | `ls shared/test-vectors` |
| RI-29 | P3 | Imperial unit-format vectors | `Units.kt` mirrors `units.ts`, but no shared vector covers imperial formatting (UX-004 Android note). | `ux-004-matrix.md` Android table |

## Unverified on hardware (from the PR records)

Partly done on 2026-12-27: see [device-pass-2026-12-27.md](device-pass-2026-12-27.md). The rows below stay until each is fully checked. Each needs the owner's phone CPH2581 (Android 16, ColorOS), a real Wear OS watch, or a real browser on a phone.

| ID | What | Since | Source |
|---|---|---|---|
| UV-01 | Repeat preview UI, legacy disclosure, release (R8) build on the phone | 1.12.2 | PR #30 |
| UV-02 | Android onboarding, Brew home, brew screen; real screen reader | 1.13.0 | PR #32 |
| UV-03 | Photo picker and downscale; coffee screen layout; cross-platform file exchange through the system pickers | 1.14.0 | PR #35 |
| UV-04 | Water Lab on the phone; screen reader; real bottled-water labels | 1.15.0 | PR #36 |
| UV-05 | Grinder Lab on the phone; screen reader | 1.16.0 | PR #38 |
| UV-06 | Dial-in engine result card on the phone | 1.17.0 | PR #39 |
| UV-07 | App Link verification (`autoVerify`), Android card rendering, system share sheet | 1.18.0 | PR #40 |
| UV-08 | Screen readers on Statistics; CSV opened in Excel / LibreOffice; time-zone change on a device | 1.19.0 | PR #41 |
| UV-09 | FIX-007 device column: 21 rows (favourites after process kill, notifications, Live Update, ColorOS channel, touch-sound independence, etc.) | 1.12.2 | `docs/roadmap/fix-007-checklist.md` |
| UV-10 | Wear Data Layer: session mirror, pause/resume from the watch, haptics per step, APK update | 1.11 | CLAUDE.md Wear section; R-17 |
| UV-11 | Installed PWA standalone mode and a real phone browser; VoiceOver / NVDA; Windows High Contrast; dial keyboard operation; tablets | 1.13.0 | `ux-004-matrix.md` "Not checked on the web" |
| UV-12 | Android UX-004 matrix (200 % text, TalkBack, D-pad, palettes, long Polish strings, imperial) | 1.13.0 | `ux-004-matrix.md` Android table |
