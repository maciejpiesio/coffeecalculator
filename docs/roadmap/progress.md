# Progress

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Updated: 2026-12-27 (final pre-2.0 audit). The Phase 0 discovery state of 2026-12-26 is kept in git history and in [pre-2.0.md](pre-2.0.md).

## Current version

- Released: **v1.19.0** (`android/gradle.properties`: `dialVersionCode=31`, `dialVersionName=1.19.0`; tag `v1.19.0` = `790dc8b`, PR #41, GitHub release 2026-12-27).
- Every program release from 1.12.2 to 1.19.0 is merged and tagged (table below). There are no open PRs for the program.
- Next: no 2.0 work has started (program §18: "Do not start version 2.0 automatically"). Proposed next step: 1.19.1 hardening, then a device pass ([2.0-recommendations.md](2.0-recommendations.md)).

## Releases in the program

| Version | Date (GitHub release) | PR | Tag commit | versionCode | Tasks |
|---|---|---|---|---|---|
| 1.12.2 | 2026-12-26 | #30 | `2941039` | 23 | FIX-001..008, EXTRA-001 |
| 1.12.3 | 2026-12-26 | #31 | `e9709ad` | 24 | FIX-001 follow-up, Android snapshot import |
| 1.13.0 | 2026-12-26 | #32 (+ landing #33, #34) | `f5f2712` | 25 | DIST-001..003, UX-001..004 |
| 1.14.0 | 2026-12-27 | #35 | `8f98b28` | 26 | BEAN-001..005 |
| 1.15.0 | 2026-12-27 | #36 (+ landing #37) | `fb98107` | 27 | WATER-001..007 |
| 1.16.0 | 2026-12-27 | #38 | `b4e8358` | 28 | GRIND-001..006 |
| 1.17.0 | 2026-12-27 | #39 | `0b175d8` | 29 | ENGINE-001..008 |
| 1.18.0 | 2026-12-27 | #40 | `c46c46e` | 30 | SHARE-001..005 |
| 1.19.0 | 2026-12-27 | #41 | `790dc8b` | 31 | STATS-001..006 |

The versionCodes come from `android/gradle.properties` at each tag. 148 commits from `v1.12.1` to `v1.19.0`. `changelog.json` dates 1.15.0–1.19.0 later than these release dates (RI-05).

## Verification state (final audit, 2026-12-27, at `790dc8b`)

- Web: `npm test` 37 files, 3372 passed; `npm run check` 0 errors; `npm run build` OK (duplicate precache warning, RI-11).
- Android: `testDebugUnitTest` 237 × 2 flavors passed; `:wear` 8 × 2 passed (run separately); `assembleGithubDebug assembleGithubRelease bundlePlayRelease` OK (unsigned in the worktree).
- `node scripts/landing-check.mjs` OK.
- Devices: none in the program. Every PR from #30 to #41 lists device checks as not done. The list: UV-01..12 in [remaining-issues.md](remaining-issues.md).

## Open workstreams

| Track | State |
|---|---|
| Recipe quality (DATA-001..005) | not started; 5 / 57 recipes verified |
| Design (DESIGN-001..004) | web a11y matrix only; tokens still duplicated |
| Wear (WEAR-001) | blocked on a real watch |
| Quality (QA-001..005) | unit and vector tests strong; no e2e, no instrumentation, no real legacy fixtures, no device baselines |
| Google Play | `play` flavor builds; console answers and listing describe 1.12.3; no screenshots, FGS video or closed test |
| Proposed 1.19.1 | HARD-001..005, DEVICE-001 in [backlog.md](backlog.md) |

## Final audit outputs

- [pre-2.0-final-audit.md](pre-2.0-final-audit.md)
- [remaining-issues.md](remaining-issues.md)
- [2.0-recommendations.md](2.0-recommendations.md)
- [compatibility-matrix.md](compatibility-matrix.md)

## Earlier roadmap

`docs/Dial-Roadmap.md` + `docs/roadmap-progress.md`: PR 01–05 were delivered (v1.6.0–1.7.x). PR 06–17 were superseded by this program (D-24). PR 17 (Bluetooth scale) stays out of scope before 2.0.
