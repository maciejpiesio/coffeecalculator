# Journal And Learning

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

## Statistics (1.19.0)

- Spec `docs/superpowers/specs/2026-12-30-insights.md`; vectors `stats-*.json` (web `lib/stats.ts`, Android `domain/Stats.kt`). Everything is computed locally; the screen lives in the Journal tab and follows the journal module.
- Periods use local calendar days in the device time zone (DST-safe). Spending comes only from bean prices, per currency, labelled an estimate. Charts are drawn by the app (SVG / Canvas, no chart library), only above per-chart minimums, each with a table of values.
- Insights show their sample size and never use causal words (banned list in the spec). Comparisons flag confounders. CSV: UTF-8 with BOM, CRLF, RFC 4180, dot decimals, ISO dates; cells starting with a formula character are guarded and cells with `;` or tab are quoted.

## Dial-in engine (1.17.0)

- Spec `docs/superpowers/specs/2026-12-29-dial-in-engine.md` (extends the 1.12.2 engine); science review findings summarised there; rules R1-R13 with rationale in `shared/data/dial-in-rules.json` (PL/EN, bundled, shown by Explain); vectors `dial-in-*.json`; schema `recommendation.schema.json`, journal `tasteDetail` and `recommendation`.
- Strength first, then extraction; per-family levers (grind, ratio, steep time, ice/bypass; temperature only as a fallback; espresso temperature not adjustable). Grind notch is a µm target via `umPerStep` (1 step for notation-only grinders). Positive taste tags never trigger a change.
- Learning guards use [recorded comparison evidence](../architecture/comparison.md): isolated applied changes with known ratings can teach failed-change and oscillation guards; mixed, partial or unknown trials do not. H9 requires compatible recorded equipment and water, with its documented legacy model exception; revert remains a separate action. These are conservative recorded-context rules, not guarantees of physical causality. All copy lives in `dial-in-copy.json`, so web and Android render the same text.
- Grinder names are shown with U+2011 (display only; Inter's tnum widens U+002D); data and stored names keep U+002D.

## Journal engine and brew snapshot (1.12.2)

- Suggestion rules: `docs/superpowers/specs/2026-12-26-beans-insight.md` (vectors `next-change.json`, `change-policy.json`, `suggestion-outcome.json`, `repeat-temp.json`). Same coffee = both entries have an equal `beanId`; entries without one never feed recommendations. Every proposed temperature, grind and ratio is checked against the value the apply path produces (≤ 100 °C, grinder range, method ratio policy); nothing is clamped after the fact.
- `JournalEntry.suggestion` records the change a brew was started with; rule 8 switches the lever only when it was really applied and the rating did not improve. A missing rating is never a failure.
- `JournalEntry.brewSnapshot` (`shared/schema/brew-snapshot.schema.json`, spec `docs/superpowers/specs/2026-12-26-brew-snapshot.md`, vectors `brew-snapshot.json`) is the immutable start configuration, captured at manual draft or session start. Repeat shows it as stored (no calc/scaleTo/planBrew until a mass or the ratio is edited). Legacy entries get no fabricated snapshot and Repeat says the values come from the current recipe. FILE_VERSION stays 1: an older client drops the snapshot on re-export.
