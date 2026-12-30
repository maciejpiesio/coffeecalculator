# Documentation index

Start with [CLAUDE.md](../CLAUDE.md) for operating rules and commands. Current closure status is in [the workstream table](roadmap/pre-2.0-closure-status.md). Versioned specs and dated audits record their original scope; they do not establish current completion.

## Former CLAUDE.md sections

Every former section is reachable below. All paragraphs were moved before corrections; historical observations remain explicitly dated. Code-span paths use the repository root.

| Section | Current document |
|---|---|
| Repository layout | [repository](architecture/repository.md) |
| The golden rule: logic exists twice, data and vectors once | [contracts](architecture/contracts.md) |
| Domain rules | [brewing](domain/brewing.md) |
| Data content policy (important) | [provenance](data/provenance.md) |
| Web (web/) | [web](architecture/web.md) |
| Product page (landing/) | [operations](architecture/operations.md) |
| Android (android/) | [android-and-wear](architecture/android-and-wear.md) |
| Design rules (both platforms) | [design](architecture/design.md) |
| Wear OS companion (android/wear) | [android-and-wear](architecture/android-and-wear.md) |
| Brand and release | [operations](architecture/operations.md) |
| Statistics (1.19.0) | [journal-and-learning](domain/journal-and-learning.md) |
| Sharing and Brew Passport (1.18.0) | [sharing](architecture/sharing.md) |
| Dial-in engine (1.17.0) | [journal-and-learning](domain/journal-and-learning.md) |
| Grinder Lab (1.16.0) | [grinders](domain/grinders.md) |
| Water Lab (1.15.0) | [water](domain/water.md) |
| Coffees and stock (1.14.0) | [storage](data/storage.md) |
| Home and brew screen (1.13.0) | [design](architecture/design.md) |
| Journal engine and brew snapshot (1.12.2) | [journal-and-learning](domain/journal-and-learning.md) |
| Community recipes | [sharing](architecture/sharing.md) |
| CI/CD | [operations](architecture/operations.md) |
| Deploy (web → Hostinger VPS, secondary) | [operations](architecture/operations.md) |
| Status / not done yet | [2026-12-17-to-20](verification/history/2026-12-17-to-20.md) |
| Implementation verification (2026-12-17) | [2026-12-17-to-20](verification/history/2026-12-17-to-20.md) |

## Current contracts

- [Recorded comparison and identity](architecture/comparison.md): implemented web/Android behavior, unknown evidence and conservative learning.
- [Portable export scope and recovery](data/backup-scope.md): includes/excludes, merge rules and local deletion history.
- [Source audit](roadmap/recipe-audit.md) and its [machine-readable register](roadmap/recipe-audit.json).
- [Shared schemas](../shared/schema/README.md) and [feedback policy](feedback.md).

## Corrections to references outside this task’s edit scope

The shared schema README still has preimplementation notes. Runtime validation lives in `web/src/lib/jsonschema.ts` (`makeValidator`, `KEYWORDS`); schema tests import it. Brew snapshots, beans, water profiles, grinder instances and recommendation/tasteDetail contracts are implemented, with vector and round-trip tests. Its old “not implemented”/“fails until” language is historical.

Play documents are prepared copy, not store availability. Their catalogue and character counts are refreshed here; other copy remains the dated 1.20.0 preparation audit. Before use, qualify unchanged Repeat as exact only for snapshots (legacy reconstructs with notice), failed-change learning as conditional on isolated recorded evidence and known ratings, community as the public HTTP fetch (Wear Data Layer also connects devices), and verification badges as the current distinct states rather than a universal unverified label. Recheck App Links on a Play install and the warm-start path; cold-start/card evidence in the older device pass does not certify both. Start first prepares the screen; the foreground service begins only after confirmed Start/countdown. These non-count Play corrections require a separately scoped edit.
