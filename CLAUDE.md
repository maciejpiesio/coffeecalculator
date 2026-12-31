# CLAUDE.md: Dial (coffee calculator)

Dial is an offline-first, privacy-first coffee calculator for native Android and a SvelteKit PWA. Shared JSON supplies both apps. Keep PL/EN, metric/imperial, optional modules, user data, Swiss identity, palettes, dial interaction and feedback.

## Essential rules

- Logic exists twice, data and vectors once: add/adjust shared vectors, change TypeScript and Kotlin together, then run both suites. Never fix just one side.
- Dose rounds to 0.1 g and water to 1 g, half-up (`Math.round` on both sides); never Kotlin `round()` (half-even).
- Model changes require matching schemas. `FILE_VERSION = 1`, schema revision and brew `ENGINE = 2` are separate. Refuse newer files without changing stored data; null and absent are equivalent; drop unknown fields.
- Intentional brew-output changes bump ENGINE on both sides and regenerate property vectors with `UPDATE_VECTORS=1 npx vitest run src/lib/properties.test.ts` in web. Never regenerate to hide a failure.
- Unedited Repeat replays its immutable snapshot; only edits replan. Legacy entries reconstruct with a notice. Never fill historical evidence from current libraries.
- Read sources before marking a recipe verified; never invent a URL or grinder coefficient. Not every recipe is verified and not every grinder converts µm.
- Phone min/target API 36; watch min API 33, target 36. Preserve `app.dial.coffee`, its debug suffix and the shared phone/watch signing identity. No sideloading in the play flavor.
- Do not merge to main, push, release, deploy, publish to Play or change credentials without explicit authorization. Release/deploy procedures are reference instructions, not authorization.
- No accounts, ads, telemetry, mandatory backend/cloud sync, QR codes, Bluetooth scales or stack rewrite. Preserve offline data and import/export compatibility.
- Keep web/Android palette tokens in sync; use shared sensory policy and assets, never emit feedback from rendering/loading or another tab. Preserve accessibility, large text and reduced motion.

## Commands

Run web commands inside `web/`:

```sh
npm ci
npm test
npm run check
npm run build
npm run e2e  # Chromium installed via npx playwright install chromium
```

Run Android commands inside `android/` with JDK 17 and a configured Android SDK:

```sh
./gradlew testGithubDebugUnitTest testPlayDebugUnitTest
./gradlew :app:lintPlayDebug :app:lintGithubDebug :wear:lintPlayDebug :wear:lintGithubDebug
./gradlew assembleGithubDebug
```

The root flavor test tasks include app and wear; `testDebugUnitTest` is an app-only alias. Instrumentation uses `scripts/android-ui-test.sh` (API 36 emulator), or `:app:connectedGithubDebugAndroidTest` with an explicitly selected emulator. Do not reset the owner’s device/data.

Repository-root documentation checks:

```sh
node scripts/catalog-counts.mjs --check
node scripts/landing-check.mjs
```

## Operating map

| Need | Read |
|---|---|
| Complete section index and scoped errata | [docs/index.md](docs/index.md) |
| Repository paths | [Repository layout](docs/architecture/repository.md) |
| Golden rule, TS/Kotlin twins, schemas and rounding | [Contracts](docs/architecture/contracts.md) |
| Brew, water and journal invariants | [Domain rules](docs/domain/brewing.md) |
| Source verification and owner equipment | [Data provenance](docs/data/provenance.md) |
| Web conventions, storage and cross-tab commands | [Web](docs/architecture/web.md) |
| Android, timer, Wear and flavor boundaries | [Android and Wear](docs/architecture/android-and-wear.md) |
| Swiss design, palettes, dial and countdown/overtime | [Design rules](docs/architecture/design.md) |
| Brand, release, signing, CI, landing and deployment | [Operations](docs/architecture/operations.md) |
| Recorded comparison and learning | [Comparison contract](docs/architecture/comparison.md), [journal engine](docs/domain/journal-and-learning.md) |
| Water / grinder semantics | [Water Lab](docs/domain/water.md), [Grinder Lab](docs/domain/grinders.md) |
| Coffees, inventory and export scope | [Storage](docs/data/storage.md), [portable export](docs/data/backup-scope.md) |
| Community, links, privacy and brew cards | [Sharing](docs/architecture/sharing.md) |
| Current workstreams and hardware gaps | [Closure status](docs/roadmap/pre-2.0-closure-status.md) |
| Dated implementation evidence | [Historical verification](docs/verification/history/2026-12-17-to-20.md) |
