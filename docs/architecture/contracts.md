# Contracts

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

## The golden rule: logic exists twice, data and vectors once

The domain logic has a TypeScript copy and a Kotlin copy. They must stay identical.

| Concern | Web | Android |
|---|---|---|
| Brew math (`calc`, `scale`, grind) | `web/src/lib/brew.ts` | `android/app/src/main/java/app/coffeecalc/domain/Brew.kt` |
| Water math | `web/src/lib/water.ts` | `.../domain/Water.kt` |
| Units / formatting | `web/src/lib/units.ts` | `.../domain/Units.kt` |
| Data types | `web/src/lib/data.ts` | `.../domain/Model.kt` |
| Vector tests | `web/src/lib/domain.test.ts` | `android/app/src/test/java/app/coffeecalc/VectorsTest.kt` |
| Session timeline + state machine | `web/src/lib/session.ts` | `.../domain/Session.kt` |
| Search, dose dial geometry | `web/src/lib/search.ts`, `dial.ts` | `.../domain/Search.kt`, `Dial.kt` |
| Brew-screen copy (`stepCopy`, `nextNote`) | `web/src/lib/session.ts` | `.../domain/Session.kt` |
| Gear order | `web/src/lib/gear.ts` | `.../domain/Gear.kt` |
| Sound/haptics policy (`decide`, `dialEvent`) | `web/src/lib/feedback.ts` (adapters `sensory.ts`) | `.../domain/Feedback.kt` (adapters `feedback/Sensory.kt`) |
| Feedback vectors, manifest, samples | `web/src/lib/feedback.test.ts` | `FeedbackTest.kt` |
| Session, search, dial, QA vectors | `web/src/lib/session.test.ts` | `android/app/src/test/java/app/coffeecalc/SessionTest.kt` |
| Journal (`validEntry`, `sortJournal`, `mergeJournal`, snapshot) | `web/src/lib/journal.ts` | `.../domain/Journal.kt` |
| Journal vectors | `web/src/lib/journal.test.ts` | `JournalTest.kt` |
| Schemas, file versions, property vectors | `web/src/lib/schema.test.ts`, `contracts.test.ts`, `properties.test.ts` | `ContractsTest.kt`, `PropertiesTest.kt` |
| Next-brew suggestion (`nextChange` adapter, `recommend`, policies, `suggestionOutcome`) | `web/src/lib/insight.ts` | `.../domain/Insight.kt`, `DialIn.kt` |
| Recorded comparison / identity evidence | `web/src/lib/comparison.ts` | `.../domain/Comparison.kt` |
| Brew snapshot (capture, validate, exact Repeat, `repeatTemps`) | `web/src/lib/snapshot.ts` | `.../domain/Snapshot.kt` |

To change a formula:
1. Add or adjust a case in `shared/test-vectors/`.
2. Change **both** implementations.
3. Run both test suites.

Never change only one side.

Data contracts (`shared/schema/README.md`):
- A model field change also changes its schema; `ContractsTest` fails when a Kotlin model and its schema differ, and `schema.test.ts` validates every shipped file and every file the apps write.
- `null` and absent mean the same; readers drop unknown fields (web `normalizeRecipe`, Kotlin `ignoreUnknownKeys`).
- Three versions: document (`FILE_VERSION` = 1; a newer file is refused by name with `FileError('newer')`, nothing changes), schema revision (`$comment`), engine (`ENGINE = 2` in `brew.ts`/`Brew.kt`).
- When a brew output changes on purpose: bump `ENGINE` on both sides and regenerate `shared/test-vectors/properties.json` (`UPDATE_VECTORS=1 npx vitest run src/lib/properties.test.ts` in `web/`). Otherwise never regenerate it to make a test pass.
- No number (malformed ratio, zero denominator) is `NaN` in dose, water and cup on both sides, never Infinity or 0 g.

Rounding must match. Dose rounds to 0.1 g and water to 1 g, half-up: JS `Math.round` and Kotlin `Math.round`. Never use Kotlin `round()`, because it rounds half-even.
