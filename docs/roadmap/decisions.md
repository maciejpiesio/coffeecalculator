# Decisions already made

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Current overrides: OXO Zuppa Lunga is source-checked at 220 g extraction water with a warn-only 160 g chamber fill line; never remove `maxWater` or scale it down to fit. Timemore C2/C3 are present as notation-only models, excluded from µm conversion. Water Lab supports four salts with separate stocks. Phone minSdk is 36 and watch minSdk is 33. These supersede conflicting historical decisions below; identity/signing constraints remain.

Constraints every task inherits. Source in brackets. Change one only with the owner's explicit decision, and record it here.

| ID | Decision | Source |
|---|---|---|
| D-01 | Logic exists twice (TS + Kotlin), data and vectors once in `shared/`. A formula change = vector first, both sides, both suites. | CLAUDE.md golden rule |
| D-02 | Rounding half-up: `Math.round` both sides; never Kotlin `round()`. Dose 0.1 g, water 1 g. | CLAUDE.md |
| D-03 | `maxWater` (OXO 160 ml) warns only, never blocks Start or Save, even if a spec asks to block. Flag the conflict instead. | owner 2026-12-18, memory `maxwater-warns-only` |
| D-04 | Zuppa Lunga deliberately pours past the OXO fill line (video `xrKsjy7nh8Y`): no `maxWater`, do not scale it to 160 g. FIX-005 may only change this with source evidence and owner approval. | CLAUDE.md data policy |
| D-05 | Beans are optional: with no beans the app looks as before; deleting a bean never changes entries. | spec `2026-12-26-beans-insight.md` |
| D-06 | No QR codes, accounts, analytics, ads, payments, Bluetooth scale, server or LLM recommendations before 2.0. | program §2, §17; CLAUDE.md |
| D-07 | `verified: true` only from a source actually read; never invent URLs (YouTube search URL or empty). Generic recipes: author "Dial · Ogólny / generic", verification `generic`. | CLAUDE.md data policy |
| D-08 | The user has no espresso machine: espresso recipes cannot be checked by the user. | CLAUDE.md, memory `user-coffee-gear` |
| D-09 | Salts in v1: NaHCO3 and MgSO4·7H2O only. Adding one = `water.json` + both sides + vectors. | CLAUDE.md |
| D-10 | Timemore C2/C3 left out (83 µm/click does not fit). Encore, Niche, DF64 need a table model first. | CLAUDE.md |
| D-11 | `minSdk = targetSdk = 36`, `applicationId app.dial.coffee` (debug `.debug`), same key for `:app` and `:wear`. Never change after release. | CLAUDE.md |
| D-12 | Play: personal developer account; existing key via PEPK; `play` flavor without watch installer and without `REQUEST_INSTALL_PACKAGES`, `:wear` as its own AAB; `github` flavor unchanged. Personal accounts need a 12-tester, 14-day closed test. | memory `play-store-decisions` (2026-12-23) |
| D-13 | Versions: document `FILE_VERSION` 1 (newer file refused by name), schema revision in `$comment`, `ENGINE` bumped on purpose with `properties.json` regenerated; never regenerate to make a test pass. | CLAUDE.md, `shared/schema/README.md` |
| D-14 | Merge and release only on the owner's explicit command per PR; `release.sh` / `deploy.sh` follow. Director runs never push. | memory `workflow-preferences`, brief |
| D-15 | Every release: bump `dialVersionCode`/`dialVersionName` and add the `changelog.json` entry (user wording, PL+EN); `ChangelogTest` fails without it. | CLAUDE.md |
| D-16 | `null` and absent mean the same; readers drop unknown fields; a model field change also changes its schema (`ContractsTest`). | CLAUDE.md |
| D-17 | Swiss design: one red accent `#E10600`, 2 px rules, no shadows/gradients/rounded cards/emoji; Android M3 Expressive shapes only on interactive elements. | CLAUDE.md design rules |
| D-18 | Dial sound never depends on Android's touch-sound setting; all signals go through `decide()`. | CLAUDE.md, `docs/feedback.md` |
| D-19 | Journal entries are snapshots: editing or deleting a recipe never changes them; only bean, grind, rating, note (and taste) change afterwards. | CLAUDE.md Journal |
| D-20 | Journal and Water are modules, on by default; off hides the tab, keeps data. | CLAUDE.md |
| D-21 | No `prompt()`, `alert()`, `confirm()` on web. | CLAUDE.md |
| D-22 | Community recipes are opt-in downloads, always `verified: false`, issue form field ids are an API. | CLAUDE.md |
| D-23 | Grind deltas are grinder steps; lower = finer for every grinder in `grinders.json`. | spec beans-insight |
| D-24 | This program supersedes `docs/Dial-Roadmap.md` PR 06–17 (owner paused them). | discovery |
