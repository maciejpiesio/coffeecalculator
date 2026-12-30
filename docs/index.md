# Documentation index

Start with [CLAUDE.md](../CLAUDE.md) for operating rules and commands. Current closure status is in [the workstream table](roadmap/pre-2.0-closure-status.md). The final [closure report](roadmap/pre-2.0-closure-report.md) holds the readiness decision. Versioned specs and dated audits record their original scope; they do not establish current completion.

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
