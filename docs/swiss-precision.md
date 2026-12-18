# Swiss Precision (redesign 1.0): decisions and acceptance

Base: `main` at `e09b3b4` (catalogue with 18 methods and 57 recipes, including `v60-hedrick-121`).
Design package: `Dial-Swiss-Precision.zip` (PLAN.md, QA.md, tokens, icons, Inter TTF). The package itself,
its reference PNG and its tools are not in the repository.

## What changed

| Area | Web | Android |
|---|---|---|
| Tokens, type, icons | `app.css`, `Icon.svelte`, `MethodIcon.svelte` | `ui/Theme.kt` (`Swiss`, `LocalSwiss`), `res/font`, `res/drawable/ic_sp_*` |
| Navigation | 56 px bar, bottom tabs below 840 px, top nav above | 56 dp bar, `ShortNavigationBar`, saveable stack |
| Home | resume row, Recent, My gear, All methods, method list, search | same (`ui/Screens.kt`) |
| State | `cc.swiss.v1`, `cc.swiss.v1.session` (`swiss.svelte.ts`) | prefs `swiss.v1`, `swiss.v1.session` (`AppState`) |
| Recipe | `DialControl.svelte` (SVG) | `ui/DialControl.kt` (Canvas) |
| Session | `session.ts`, `SessionView.svelte` | `domain/Session.kt`, `timer/TimerState.kt`, `ui/SessionScreen.kt`, `timer/TimerService.kt` |
| Tests | `session.test.ts` | `SessionTest.kt` |

Shared vectors: `shared/test-vectors/session.json` (the cases of the package's `tools/timer.test.mjs` plus the
session machine), `search-dial.json`, `qa.json` (QA.md B01–B10). Recipe data changed only in the `icon` field
of the 18 methods; every other field was compared with `main` and is identical.

## Decisions (reversible)

- **Capacity warns, never blocks** (owner decision, overrides QA B07). Above `maxWater` the recipe shows "the coffee
  may overflow the standard server"; Start and Save stay enabled, because a bigger vessel fits about 220 ml under the
  OXO and more can be topped up mid-brew. `minDose`/`maxDose` warn as before.
- **Titles.** The mock-up shortens names ("V60 · 1-2-1"); the apps keep the full method and recipe names.
- **Step titles.** There is no structured step title in the data. "Bloom" appears only when the first pour's
  English text contains "bloom"; other pours are "Pour/Nalewanie", other steps "Step n/Krok n". The full
  instruction is always shown. The target is cumulative (PL "Zalej do 60 g", then "Dolej do 340 g" with +280 g; EN "Pour to").
  Espresso shows the final yield from the first second.
- **Plan time vs brewing time.** "Next" moves only the plan position (`skip`); brewing time (`active`) never grows by the
  skipped part. Pause stops the app clock. A late tick jumps to the right segment with one signal, never a backlog.
- **Session on Android.** One `Session` in `TimerState`, clock `SystemClock.elapsedRealtime`. Persisted on every state
  change with the boot count. Same boot: restored as it was (also after process death). Other boot or clock jump:
  restored paused with a resume/discard dialog. The foreground service runs only while the session runs; pause stops
  it and posts a quiet notification on a new low-importance channel `timer_paused`.
- **Session on the web.** Snapshot with a wall-clock anchor; a clock that moved back pauses the session and says so.
  Audio starts only from a gesture (start/resume), so a reload or a second tab never plays sound on its own.
- **Android components removed:** the collapsing `LargeFlexibleTopAppBar` on tabs (spec: no big empty header), the
  floating toolbar and the wavy timer on the recipe screen, and the ratio slider. The ratio is now a typed field in the
  summary (comma or dot; exact recipe ratio while the field shows the rounded value). Share, save split button,
  predictive back and button morphing stay.
- **Contrast.** Filled buttons stay `#E10600` with white text in all modes. Text and outlined buttons use ink, because
  red text on black is below 4.5:1.
- **PWA offline (bug found during QA).** The app never registered its service worker, and the generated worker failed
  to install (`non-precached-url` for `404.html`). The layout now registers it and the navigation fallback is the
  precached home shell. `404.html` is still produced for GitHub Pages.

## Acceptance (executed 2026-12-18)

Environment: macOS, Node 26.10, Python 3, Chrome headless over CDP, Android emulator API 36 (arm64, 1080×2400 @420 dpi,
also 480 dpi and landscape). Package tools: `verify.py`, `timer.test.mjs` from the zip.

| Check | Result |
|---|---|
| `python3 tools/verify.py "$REPO"` | PASS |
| `node tools/timer.test.mjs "$REPO"` | PASS (57 recipes) |
| web `npm ci && npm run check && npm test && npm run build` | PASS: 0 type errors, 106 tests, build with `BASE_PATH=/coffeecalculator` |
| android `testDebugUnitTest assembleDebug lintDebug` | PASS: 19 tests, lint 0 errors / 39 warnings (mostly UseKtx and dependency versions) |
| android `assembleRelease` (R8) + start/brew/restore on the emulator | PASS |
| `connectedDebugAndroidTest` | BLOCKED: the project has no instrumented tests |
| `git diff --check` | PASS |
| B01–B10 | PASS in both clients (shared vectors); B07 changed to "161 ml warns, never blocks"; B02, B09 also through the PWA UI |
| T01–T07 | PASS in both clients (shared vectors, fake clock) |
| T08 rotation, notification tap, Back, second start | PASS on the emulator; Back/Escape and second start PASS on the PWA |
| T09 notifications denied | PASS on the emulator. Web without Wake Lock/vibration: guarded in code, not run |
| S01–S05 | PASS on the PWA (CDP script). Android: S02/S03 checked by hand, S05 by unit test only |
| S06 | Widget opens the recipe (B03 500 g) on the emulator; water math unchanged (vectors) |
| Offline under `/coffeecalculator/`, recipe link refresh | PASS (Chrome) |
| Visual: web 320×568, 390×844, 430×932, 844×390, 1440×900, light/dark, 200 % | PASS, no horizontal overflow |
| Visual: Android 360×800 dp, 412×915 dp, landscape, dark, 200 % font | PASS |

Not tested: a physical phone, TalkBack, installed standalone PWA on a phone, profiling while brewing, real reboot
recovery (logic is unit-tested), the system document picker.

Size: release APK 3.67 MB → 4.42 MB (Inter TTF ×4). Web build 564 KB → 624 KB.

Rollback: revert the PR. Old clients ignore the new keys (`cc.swiss.v1*`, `swiss.v1*`); `cc.mine`, `cc.settings`,
the `mine` pref and the export format are unchanged.
