# Progress

Updated: 2026-12-26 (Phase 0 discovery).

## Current version

- Released: **v1.12.1** (`android/gradle.properties`: `dialVersionCode=22`, `dialVersionName=1.12.1`; tag `v1.12.1` = `origin/main` = `343328b`, PR #29). Web deployed to coffee.piesio.cloud and dial.piesio.cloud.
- Next: **1.12.2** (P0 correctness). Version not bumped; top `changelog.json` entry is still 1.12.1.
- Local `main` is stale (`b6d8d17`, v1.11.0); use `origin/main`.

## Changes after v1.12.1 (on `feat/best-grind`, not merged, not pushed as a PR)

`git log --oneline v1.12.1..1c21a8c`:
- `c8f1aba` spec: best-grind suggestion rule and vectors (1.12.2)
- `10ad2e5` feat(web): best-grind suggestion (rule 9) and no ≈ beside the repeat grind
- `1c21a8c` feat(android): best-grind suggestion (rule 9) and no ≈ on a repeat grind

## Branches

| Branch | State |
|---|---|
| `feat/best-grind` | 1c21a8c, base of the director worktrees; holds EXTRA-001 |
| `director/discovery` | this phase (docs/roadmap only) |
| `director/engine-spec` | FIX-001..004, at base, no commits yet |
| `director/oxo-audit` | FIX-005, at base, no commits yet |
| `director/repeat-audit` | FIX-006, at base, no commits yet |
| `director/best-web` | ancestor of base, nothing unique (superseded) |
| `director/best-android` | one commit `5b20b1a`, same subject as `1c21a8c`; superseded by base, safe to drop after a check |
| `feat/play-store` | `17dc2a0` (2026-12-23): Play/GitHub flavors, play bundle script, privacy page, listing and console answers. Unmerged, forked at PR #13 (~1.7.1), 79 commits behind base. Input for DIST-001/002 |
| `origin/feat/fix-1.12.1` | merged in PR #29 (remote leftover) |
| others on remote | `feat/next`, `feat/fellow`, `feat/journal-list`, `feat/journal` merged leftovers (memory note) |

Open PRs: none (`gh pr list --state open` → `[]`).

## In flight (wave 1 of 1.12.2)

- engine-spec: FIX-001, FIX-002, FIX-003, FIX-004.
- oxo-audit: FIX-005.
- repeat-audit: FIX-006.
- FIX-008 (`director/docs-fix`): README and landing describe 1.12.x (journal, beans, Fellow dial grinders, Wear OS); `scripts/catalog-counts.mjs --check` (run by `landing-check.mjs`) checks the catalogue numbers.
- GRIND-001 (`director/grind-data`): `grinders.json` revision 3 fields on all entries; K6 verified (kingrinder.com); K4, 1Zpresso JE, JE-Plus and Wilfa Uniform (dial) added, 23 grinders.
- Next waves: FIX-007 + FIX-008, then REL-1.12.2. See [backlog.md](backlog.md).

## Earlier roadmap

`docs/Dial-Roadmap.md` + `docs/roadmap-progress.md`: PR 01–05 delivered (v1.6.0–1.7.x). PR 06–17 were paused by the owner; their topics are now covered by this program (PR 06 CI/e2e → QA-001, PR 07 Wear → WEAR-001, PR 08 recipes/grinders → DATA-*/GRIND-*, PR 09 backup → QA-004/BEAN-005, PR 14 share → SHARE-*, PR 15 Water Lab → WATER-*, PR 16 beans → BEAN-*). PR 17 Bluetooth scale is out of scope before 2.0.

## Test baseline (counted, not run in this phase)

- Android: 21 test classes in `android/app/src/test/java/app/coffeecalc/`, 141 `@Test` (`grep -rc '@Test' android/app/src/test android/wear/src/test`).
- Web: 24 test files in `web/src/lib/`, ~188 `it(`/`test(` calls (grep count; parametrised cases add more).
- CI (`.github/workflows/ci.yml`): web `npm test`, `npm run check`, `npm run build`; Android `testDebugUnitTest assembleDebug assembleRelease`; Pages deploy on main.
