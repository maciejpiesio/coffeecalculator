# Compatibility matrix at v1.19.0

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Audit date 2026-12-27, base `790dc8b`. Sources are the code, CLAUDE.md, the specs and the PR records. The legend separates what the tests prove from what someone saw:

- **✓ tested**: in code, with shared vectors or unit tests run in this audit (web 3372, Android `:app` 237 per flavor, `:wear` 8 per flavor; all passed).
- **✓ seen**: also seen working in a browser or on a device, with a dated record.
- **code only**: in code; no shared vector, or the UI was never seen.
- **—**: not offered on that platform (by design unless noted).
- **unverified**: offered but never run end to end on real hardware.

## 1. Features

| Feature | Since | Web | Android | Wear | Note |
|---|---|---|---|---|---|
| Brew calculator (dose / water / cup, ratio, scaling, `planBrew`) | 1.0 | ✓ seen (QA 2026-12-18) | ✓ tested; UI seen on CPH2581 2026-12-17 | — | vectors `brew.json`, `properties.json` |
| Kasuya 4:6 interactive | 1.x | ✓ tested | ✓ tested | — | |
| Dose dial (ring / linear editor) | 1.6 | ✓ seen | ✓ tested, UI unverified | — | `search-dial.json` |
| Grind setting per grinder (linear, dial, notation-only) | 1.0 / 1.16 | ✓ tested | ✓ tested | — | `grinder-dial.json`, `grinder-model.json` |
| Brew session timer | 1.x | ✓ seen (QA 2026-12-18) | ✓ tested; Live Update unverified (UV-09) | mirror unverified (UV-10) | `session.json`, `session-copy.json` |
| Sound and haptics policy | 1.7 | ✓ tested | ✓ tested; device unverified | haptic only, unverified | `feedback.json` |
| Background session / process death | 1.7 | refresh restore ✓ tested | ✓ tested (JVM); device unverified | — | |
| Multi-tab clock lease and commands | 1.8 | ✓ tested (unit); browser two-tab check not recorded | — | — | web only by nature |
| Live Update notification, Pause action | 1.7.3 | — | unverified | — | Android 16 only |
| Home-screen widget (last recipe) | 1.x | — | code only | — | |
| PWA offline / install | 1.0 | offline ✓ seen in headless Chrome 2026-12-18; installed mode unverified | — | — | |
| Onboarding (3 steps, starter recipes) | 1.13 | ✓ tested | ✓ tested, UI unverified (UV-02) | — | `starter-recipes.json` |
| Brew home sections | 1.13 | ✓ tested + a11y matrix | ✓ tested, UI unverified | — | `home-sections.json` |
| Journal, Repeat with `brewSnapshot` | 1.12 / 1.12.2 | ✓ tested | ✓ tested, UI unverified (UV-01) | — | `journal.json`, `brew-snapshot.json` |
| Beans, stock ledger, photos | 1.12 / 1.14 | ✓ tested | ✓ tested; photo picker unverified (UV-03) | — | `bean-*.json` |
| Water calculator (2 salts) | 1.0 | ✓ seen | ✓ tested | — | `water.json` |
| Water Lab (profiles, base water, blend, 4 salts, snapshot) | 1.15 | ✓ tested | ✓ tested, UI unverified (UV-04) | — | `water-*.json` |
| Grinder Lab (instances, calibration, observed range, converter) | 1.16 | ✓ tested | ✓ tested, UI unverified (UV-05) | — | `grinder-*.json` |
| Dial-in engine (R1–R13, accept / dismiss / explain) | 1.17 | ✓ tested | ✓ tested, UI unverified (UV-06) | — | `dial-in-*.json` |
| Share links, Brew Passport, brew cards | 1.18 | ✓ tested; cards checked by eye (PR #40) | ✓ tested; App Links, cards, share sheet unverified (UV-07) | — | `share-*.json` |
| Roaster recipe file import | 1.18 | ✓ tested | ✓ tested | — | `roaster-recipe.schema.json` |
| Statistics, insights, CSV | 1.19 | ✓ tested; 10k-entry trends 4.4 s (RI-01) | ✓ tested; not measured; UI unverified (UV-08) | — | `stats-*.json` |
| Community recipes (opt-in download) | 1.x | ✓ tested | ✓ tested | — | 0 recipes shipped |
| Settings pages, palettes, theme | 1.7+ | ✓ seen (QA 2026-12-18) | ✓ tested, palettes unverified | — | tokens duplicated (RI-23) |
| Watch install over wireless debugging | 1.10 | — | github flavor only; emulator ✓ seen 2026-12-20 | github only | `play` flavor: Play installs the watch app |
| Watch APK auto-update | 1.10 | — | github flavor, unverified | github, unverified | |
| Languages PL / EN | 1.0 | ✓ | ✓ | ✓ | |
| Units metric / imperial | 1.x | ✓ tested | ✓ tested; no imperial format vectors (RI-29) | — | Water salts stay in grams (N4) |

## 2. Data formats

| Format | Current | Read older | Written by | Newer version handling |
|---|---|---|---|---|
| Recipe file (export / import) | document `FILE_VERSION` 1, schema revision 6 (`recipe-file.schema.json`) | yes; synthetic legacy cases in the vectors, no real legacy fixture set (RI-28) | both | refused by name, `FileError('newer')`, nothing changes |
| Journal entry | schema revision 9 (`journal.schema.json`) | yes (null = absent, unknown fields dropped) | both | unknown fields dropped; an older client drops `brewSnapshot` on re-export (spec) |
| Brew snapshot | revision 1 | — | both | |
| Bean | revision 2 | revision 1 beans load unchanged | both | |
| Water profile | revision 1 | — | both | |
| Grinder instance | revision 1, append-only calibration, union merge | — | both | |
| Recommendation | revision 1 | — | both | |
| Share link | `#1z.` (deflate-raw) / `#1j.` (JSON), share document version 1 | `share-link.json` decode cases are frozen | both | unsupported kind → `unsupported` |
| Wear frame (`/dial/session`) | `wear.schema.json` revision 1 | — | Android → watch | path strings in both modules |
| Brew engine | `ENGINE` 1 (`brew.ts`, `Brew.kt`) | — | — | `properties.json` regenerated only with a bump; not regenerated in 1.12–1.19 |
| Web storage | IndexedDB `dial`, `DB_VERSION` 6 (`web/src/lib/db.ts:13`) | migrations from localStorage and earlier DB versions in `initStorage()` | web | a newer schema in another tab → reload banner |
| Android storage | prefs `cc`, JSON files with temp + rename (`journal.json`, `beans.json`, …) | damaged data backed up once, then cleaned | Android | |

Cross-platform exchange: Android → Web → Android and Web → Android → Web are covered by schema validation and round-trip unit tests on each side. A real file exchange through the system pickers was never done (UV-03).

## 3. Platform versions

| Platform | Requirement | Source |
|---|---|---|
| Android phone | `minSdk = targetSdk = 36` (Android 16), compileSdk 37.1 | `android/app/build.gradle.kts:16-17` |
| Wear OS | `minSdk 33`, `targetSdk 36` | `android/wear/build.gradle.kts:15-16` |
| Web | Evergreen browsers. Share links need `CompressionStream('deflate-raw')` and fall back to `#1j.` plain JSON when it is missing (`canDeflate`, `web/src/lib/share.ts:79`). Colours use `light-dark()`. | code |
| Distribution | GitHub Releases (github flavor, Obtainium); Google Play (play flavor) not yet published; web at coffee.piesio.cloud and GitHub Pages | CLAUDE.md |
| App Links | only `coffee.piesio.cloud` (`assetlinks.json`); GitHub Pages links open in the browser | sharing spec §6 |

## 4. Store flavors

| | github | play |
|---|---|---|
| Phone APK / AAB | APK 8.2 MiB, embeds the watch APK | AAB 8.0 MiB |
| Watch | APK 1.9 MiB, installed by the phone (Kadb) | AAB 2.6 MiB, versionCode + 1,000,000 |
| `REQUEST_INSTALL_PACKAGES` | watch only (`wear/src/github/AndroidManifest.xml`) | none |
| Watch auto-update | yes (`BuildConfig.SIDELOAD`) | Play |
| Signing | `dial-release.jks` | same key via PEPK (D-12) |
