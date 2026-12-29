# CLAUDE.md: Dial (coffee calculator)

This is a monorepo with two apps that share one data set:
- **web/**: a SvelteKit PWA, hosted on the Hostinger VPS (optional GitHub Pages workflow).
- **android/**: a native Kotlin + Jetpack Compose app that uses Material 3 Expressive.

Both apps contain two calculators:
1. A brew-ratio calculator with presets from well-known recipes.
2. A DIY water calculator (Barista Hustle "two bottles" method).

## Repository layout

```
shared/
  data/methods.json      # groups → methods → recipes (steps, temp, grind µm, source, verified)
  data/grinders.json     # grinders (linear µm/step model) + grind-size descriptors
  data/water.json        # molar masses, 1000 ppm concentrates, water recipes (GH/KH)
  test-vectors/*.json    # input → expected output; BOTH implementations must pass them
  schema/*.schema.json   # JSON Schema 2020-12 contracts for every shipped/read/written file (README: subset, semantics, versions)
  feedback/              # Dial-Feedback: 12 original WAV (audio/), feedback.json (events, waveforms), render.py (not built)
web/                     # SvelteKit 3 + Svelte 5 (runes), adapter-static, @vite-pwa/sveltekit
android/                 # :app (phone) + :wear (watch companion), AGP 9.5.3 (built-in Kotlin 2.5), Gradle 9.7.1, Compose BOM 2026.12 + material3 1.5
.github/workflows/ci.yml # web test/check/build + android tests, debug and release builds; on main, deploys GitHub Pages
```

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
| Next-brew suggestion (`nextChange` rules 1–10, `ratioPolicy`, `suggestionOutcome`, `repeatTemps`) | `web/src/lib/insight.ts` | `.../domain/Insight.kt` |
| Brew snapshot (capture, validate, exact Repeat) | `web/src/lib/snapshot.ts` | `.../domain/Snapshot.kt` |

To change a formula:
1. Add or adjust a case in `shared/test-vectors/`.
2. Change **both** implementations.
3. Run both test suites.

Never change only one side.

Data contracts (`shared/schema/README.md`):
- A model field change also changes its schema; `ContractsTest` fails when a Kotlin model and its schema differ, and `schema.test.ts` validates every shipped file and every file the apps write.
- `null` and absent mean the same; readers drop unknown fields (web `normalizeRecipe`, Kotlin `ignoreUnknownKeys`).
- Three versions: document (`FILE_VERSION` = 1; a newer file is refused by name with `FileError('newer')`, nothing changes), schema revision (`$comment`), engine (`ENGINE` in `brew.ts`/`Brew.kt`).
- When a brew output changes on purpose: bump `ENGINE` on both sides and regenerate `shared/test-vectors/properties.json` (`UPDATE_VECTORS=1 npx vitest run src/lib/properties.test.ts` in `web/`). Otherwise never regenerate it to make a test pass.
- No number (malformed ratio, zero denominator) is `NaN` in dose, water and cup on both sides, never Infinity or 0 g.

Rounding must match. Dose rounds to 0.1 g and water to 1 g, half-up: JS `Math.round` and Kotlin `Math.round`. Never use Kotlin `round()`, because it rounds half-even.

## Domain rules

### Brew
- Modes: `dose` (coffee → water), `water` (water → coffee), `beverage` (cup → coffee).
- Beverage formula: `beverage = water − dose × absorption`.
  - `absorption` is set per method in `methods.json`. Default is 2.0 g/g, OXO is 1.5 and cold brew is 2.5.
  - Espresso methods have `yieldBased: true` and absorption 0. For them, "water" means the **yield in the cup**.
- Scaling: `scale(recipe, dose)` multiplies `water`, `ice` and each step's cumulative `to` grams by `dose / recipe.dose`. Step times (`at`) never scale.
- Ratio edits keep the step proportions. `scaleTo` first scales by dose, then stretches the pours so the last `to` equals the new water.
- Iced recipes keep `water` (hot) and `ice` separate.
- `brewCup` (both sides) computes the cup. Water is the extraction input; `ice` and `bypass` only enter the cup. `retention()` is `(water - targetYield) / dose` for a concentrate recipe, else the method absorption. The cup is the sum of the rounded parts a saved copy stores: `round(water − dose × retention) + round(bypass) + round(ice)`, from the rounded dose and water.
- `planBrew` (`recipes.ts` / `Recipes.kt`) is the one result the recipe screen uses for preview, Start, Save and Recent: valid only when the ratio is above the recipe's retention, the extract `round(water − dose × retention)` (before bypass and ice) is above 0 g, and the scaled copy passes `validRecipe`.
- Catalog description (`shared/data/recipe-descriptions.json`, `description()` in `data.ts`, `Descriptions` on Android): on the recipe screen it is collapsed to 3 lines with the end of the third line fading out (CSS mask / `BlendMode.DstIn`, no ellipsis) and More / Less below, shown only when the text does not fit; a method's list shows 2 lines. It never counts against the dial budget.
- Field state (`Entry` in `brew.ts` / `Brew.kt`): the field the user last set and its exact grams plan the brew; the Coffee / Water / Cup segment only changes the field the dial shows (`showField`), so switching never changes the recipe. A dial edit makes the shown field the input (`setField`). A ratio edit keeps the input field fixed. `Last` stores the input field and its exact value. `scaleTo` sets the last pour to exactly the water and recomputes `targetYield` with the base retention (WAC 2019 30 g at 1:4 → 80 g concentrate + 120 g bypass = 200 g).
- Ratio field: untouched, it stands for the restored Recent ratio or the recipe's exact ratio (`ratioInUse`); once edited, the typed number counts, even when it equals the rounded default. `Last.ratio` stores that number (`ratioToKeep`), never the 1-decimal text.
- Optional `scalingPolicy` (catalog always declares one): `fully-scalable | range | equipment-limited | fixed-dose | yield-based | concentrate-dilution | cold-brew | experimental`. `scalingContext` (`brew.ts` / `Brew.kt`, vectors `scaling-policy.json`) adds advisory context outside dose limits or for fixed-dose/equipment-limited recipes. OXO distinguishes chamber water from total dilution water; moka boiler capacity takes priority. Times stay fixed and warnings never block Start or Save.
- Optional recipe fields: `verification` (`primary | verified-core | secondary | adapted | generic | experimental | unverified`, shown as a badge), `bypass`, `targetYield`, and `minDose`/`maxDose`/`maxWater`. The last three only warn, never block. Above `maxWater` (`exceedsCapacity`) the warning says the chamber is filled past its line and may overflow (OXO: `capacityLimit`, 160 g fill line, not a server capacity); start and save stay enabled. Steps may carry `tempC`, `valve` (`open | closed`) and `durationSec`.
- `kasuya()` makes 4:6 interactive. The first 40% is split by taste (sweet, balanced or bright first pour). The last 60% is split into 1, 2 or 3 pours by strength (default 3; legacy 4 loads as 3). Pours start at 0:00, 0:45, 1:30, 2:15 and 2:45 as needed; dripper removal stays at 3:30 for every strength. Temperature follows the roast: 93, 88 or 83 °C.
- Grind: recipes store `grindUm: [min, max]`. Grinder setting is `round(µm / umPerStep)`.
  - Hand grinders use the linear model. Electric grinders with a numbered dial use the dial model (`firstUm`, `numbers`, `subLabels`): step = round((µm − firstUm) / umPerStep) clamped to the dial, label = number + sub-label (Ode Gen 2 "4.2", Opus "6.5"). `grindSetting` gives the step and `grindLabel` the text on both sides; vectors `shared/test-vectors/grinder-dial.json`. Grinders with uneven or undocumented steps (Encore, Niche, DF64) need a table model before they get µm; Encore and DF64 ship notation-only.
  - The default grinder is the Comandante C40 at an estimated 30 µm/click. Red Clix remains a separate model at 15 µm/click, preserving the documented 2x click relation.
  - Several grinders: the user picks the ones they own (web `settings.grinders`, Android pref `grinders`; Settings → Grinders and the Android onboarding grinder page) and a grinder for recipes (`settings.grinderDefault` / pref `grinder.default`, null or empty = last used). `grinder` keeps the last grinder chosen; the recipe screen has a dropdown of the owned grinders when there is more than one. `ownedGrinders` and `pickGrinder` (`gear.ts` / `Gear.kt`, vectors `shared/test-vectors/grinders-owned.json`) pick the grinder that recipes, lists and the journal show.
  - `grinders.json` (schema revision 4) holds 34 grinders: 20 hand grinders with µm, 4 dial grinders (Fellow Ode Gen 1, Gen 2, Opus, Wilfa Uniform; `verified: false`, basis `estimate`: coefficients interpolated from Honest Coffee Guide recommended grind ranges; Opus models the outer dial only) and 10 notation-only models. Each entry with µm carries `manufacturer`, `model`, `mechanism`, `basis`, `confidence` and source `measure` (`gap` for adjustment increments, `particle` for size/resolution estimates); a `source` URL records the source. Displayed µm are catalog estimated grind size, never measured burr gap or travel.
    - The 1Zpresso values (15 models, including JE 25 µm and JE-Plus 12.5 µm) come from the manufacturer's table (https://1zpresso.coffee/grind-setting/) and are `verified: true`. Names stay as they are; the table lists J-Max, JX-Pro and X-Pro as "S" models and does not name Q2/Q Air, so those 5 have confidence `medium`, the rest `high`.
    - KINGrinder K6 (16 µm, 60 clicks/turn) comes from kingrinder.com/exterior-adjustment and is `verified: true`.
    - Comandante C40, Red Clix (maxicoffee.com), KINGrinder K4 (16 µm per HCG) and Timemore S3 come from retailers or reviews and are `verified: false`.
    - Notation-only (no `umPerStep`, no points, no `confidence`/`basis`/`measure`; notation and range read on Honest Coffee Guide except Sculptor 078, whose stepped mechanism comes from the TIMEMORE FAQ; HCG µm ranges are not stored): Timemore Chestnut C2, C3, C3S (clicks from zero, no upper bound: the chart axis and table disagree), Timemore Sculptor 064S (stepless 0–16, increment 0.1) and 078 (stepped per TIMEMORE, stored as clicks from 0, maxStep unknown: the maker's click count was not read; not the stepless 078S), Turin DF64 Gen 2 and DF54 (stepless 0–90, increment 1), Baratza Encore, Virtuoso, Virtuoso+ (0–40). Never add a µm figure to them without a manufacturer table or a measurement.
    - Not added yet: Comandante C60 (only a search snippet was seen); Niche Zero/Duo, Eureka Mignon, Baratza Vario/Sette and Encore ESP, Wilfa Svart Aroma (their notation has no model yet: rotation + number, macro × letter, two zones, reversed labels). Research: `.director/runs/grind-research/findings.md`.
  - Timemore C2/C3 have no µm: sources give 83 µm/click, which does not fit typical pour-over click counts. Their source warns against below 6 clicks; the model has no minimum-setting field.

### Water (all values in ppm as CaCO3)
- Each concentrate is 1000 ppm, so **1 g of concentrate per 1 L of finished water adds 1 ppm**.
- Salt topped up with distilled water to **1000 g of finished concentrate** (about 1 L) is computed from the molar masses in `water.json`; never add it to 1000 g of water:
  - NaHCO3: `1000 / 100.087 × 2 × 84.007 / 1000` ≈ 1.6787 g. HCO3⁻ counts as ½ CaCO3 equivalent.
  - MgSO4·7H2O: `1000 / 100.087 × 246.47 / 1000` ≈ 2.4626 g. Barista Hustle rounds these to 1.68 g and 2.45 g.
- Concentrate mode with a zero-mineral base: `hardnessG = GH × L`, `bufferG = KH × L`, `distilled = 1000·L − both`. Finished water is `1000·L` g; ml and L assume 1 g/ml and are approximate.
- Direct mode: `salt g = ppm × L × saltPerLitre / 1000` (dilute-solution approximation). Below 0.1 g, the UI warns that a scale with 0.01 g resolution is needed; resolution does not establish accuracy.
- Unit conversions: °dH = ppm / 17.848, gpg = ppm / 17.118.
- Salts in v1 were NaHCO3 and MgSO4·7H2O only; 1.15.0 adds KHCO3 and CaCl2·2H2O (see Water Lab). Adding KHCO3 or CaCl2 means:
  1. Add the molar mass and concentrate to `water.json`.
  2. Add the math on both sides.
  3. Add vectors.

### Journal
- Journal and Water are optional modules, both on by default: web `settings.journal` / `settings.water`, Android prefs `module.journal` / `module.water` (Settings → General, Android onboarding page Features). Off hides the tab (web `/water` and `/journal` show a one-line notice) and, for the journal, the save actions; stored entries stay and export/import still carries them.
- A journal entry (`shared/schema/journal.schema.json`, vectors `shared/test-vectors/journal.json`) is a snapshot of one brew: recipe id and name, method, dose, water, cup, exact ratio, grind range, temperature, time. Only `bean`, `grind` (free text; suggestion buttons from `grindSuggestions`, vectors `shared/test-vectors/journal-grind.json`, for the recipe's grinder), `rating` (1–5 or none) and `note` change afterwards; editing or deleting the recipe never changes an entry.
- At the end of a brew session (journal module on) the form is already open: Save and finish writes the entry and ends the session, Skip ends it without an entry.
- It is saved from the end of a brew session (origin `session`, id `journal-<session id>`, so saving twice updates one entry; brewedAt = session start) or from the recipe screen (origin `manual`, the current valid `planBrew`). The list is its own Journal tab (web `/journal`), newest first.
- Storage: web IndexedDB `dial` store `journal` (`DB_VERSION` 6 in `db.ts`, records with revision and tombstone); Android `filesDir/journal.json` (temp file + rename). The export file carries optional `journal` and `beans` arrays (recipe-file schema revision 3, document version 1); import keeps the existing entry on an id clash and skips invalid entries.
- Entry revision 3/4 fields: `grinderId`/`grinderName` (the grinder chosen for that brew; the detail never derives a setting from the current grinder, unknown shows "Młynek nieznany"), `actualSec` (session running time, pauses excluded; `timeSec` is only the plan), `beanId`, `taste` (sour, bitter, weak, strong, astringent, flat, balanced). Espresso (`yieldBased`) entries show one yield. "Powtórz / Brew again" restores dose, ratio and grinder from the entry.
- Insight (spec `docs/superpowers/specs/2026-12-26-beans-insight.md`, web `insight.ts`, Android domain): `nextChange` proposes one change (grind ±1 step, temp ±2 °C, ratio ±1) from taste + measured vs planned time (±15 s) and switches the lever when the same change for the same bean did not raise the rating (vectors `next-change.json`); `previousEntry` and `diffEntries` drive "Changes since last time" and the manual Compare mode (vectors `journal-compare.json`).
- Beans are optional (`bean.schema.json`; web IndexedDB store `beans`, Android `filesDir/beans.json`): a Beans section in the Journal tab, quick choices in the journal form, and a Bean row on the recipe screen only when an unfinished bean exists, which applies `bestFor` (highest-rated entry for that recipe and bean, ties to the newest). With no beans the app looks as before.
- Favourites (web) live in IndexedDB `kv` key `favorites` (transaction per tap, BroadcastChannel refresh; migrated once from `cc.swiss.v1`); the last started configuration is `cc.swiss.last.v1`.

## Data content policy (important)

- Every recipe carries `source {author, title, url}` and `verified: boolean`.
- Set `verified: true` **only** if the numbers come from a source that was actually read: a fetched page, a transcript, or user confirmation. Otherwise use `false`. The UI uses `verification` for a neutral badge; only `unverified` uses the accent. Community keeps its marker. An absent/null state uses the legacy flag; an unknown state reads as `unverified`.
- Never invent a precise URL. If the exact video or article is unknown, use a YouTube search URL (`https://www.youtube.com/results?search_query=...`) or leave `url` empty.
- The per-recipe source audit lives in `docs/roadmap/recipe-audit.json` (not bundled; fields and method in `docs/roadmap/recipe-audit.md`). `web/src/lib/catalog-audit.test.ts` keeps it and the catalog in step: one entry per recipe, equal verification and scalingPolicy, `verified: true` only with `primary` and evidence that was read, every `source.url` listed there. Change a recipe’s source, verification or scalingPolicy in both files.
- `verified: true` needs dose, water, temperature and pour targets from the source read; grind µm and timer positions for visual cues may be Dial estimates (listed under `unconfirmed`). `verified-core` records a source-checked core with documented Dial adjustments (temperature or a single editorial value); substantive reinterpretations stay `adapted`. `experimental` identifies Sprover. Neither state promotes the legacy `verified` boolean. The source block explains the Dial adjustments.
- Generic starting-point recipes use author `"Dial · Ogólny / generic"`, verification `generic` (badge "Punkt startowy Dial"). Every sourced recipe (neither generic nor experimental) needs a `source.url` (data-integrity test). Dial variants of a sourced recipe keep their numbers, carry " · wariant Dial / Dial variant" in the name and say what differs in the description.
- The Barista Hustle articles are paywalled (HTTP 402). Values in `water.json` come from public secondary sources:
  - SCA 68/40 and BH #4 80/40 come from jayarr.coffee.
  - Melbourne 23.7/11.5 comes from a BH redux snippet. It is unverified because the redux concentrates may differ from 1000 ppm.
  - Rao/Perger 85/40 is unverified.
  - Holy Water 62/23 (jayarr.coffee; 60/23 before 1.15.0, changed by the owner) is the app creator's preferred water. Its author is unknown: sources credit Michael Cameron or strivefortone, or say the original cannot be traced. So `source.author` is empty and the UI leaves the author out. It is first in `water.json`, and both apps select the first recipe by default.
  - Hendon, Pretty Hard/Light, and copies of Third Wave Water, Lotus, Aquacode and Peak are **not added yet**. They need verified numbers first. The commercial waters also contain calcium, so a two-salt recipe can only match their GH/KH.
- OXO "SOUP" data came from these sources:
  - Lance Hedrick's soup shot (22 g / 80 g / 99 °C, description of video `Odo0f9P2SgQ`) and Zuppa Lunga (22 g / 220 g / 95 °C, video `xrKsjy7nh8Y` 4:40-7:49), both `primary` / `verified: true`. In Zuppa Lunga the author deliberately fills past the ~160 ml chamber line, almost to the rim (4:48); the step text says so. It keeps `maxWater: 160` (owner decision 2026-12-28): the ~160 ml mark is the water chamber's fill line (not a server capacity), and the warning only tells the user they are filling past it. Do not scale it down to fit. `capacityLimit` (`brew.ts` / `Brew.kt`, vectors `shared/test-vectors/capacity.json`) gives OXO `min(maxWater ?? 160, 160)` (a recipe may lower it, never raise it) and other methods their `maxWater`; it compares planned extraction water only (no bypass, ice or cup) and only warns.
  - Soupacano is a Dial variant (" · wariant Dial"): the source only says SOUP can be diluted like an Americano (13:41); the bypass amount is Dial's.
  - Hoffmann (20 g / 93 g / 85 °C, paper sandwich) from video `-TBz5sokkoI`, a demonstration, so `secondary`.
  - The OXO manual (hot concentrate 20 g / 160 ml / 94 °C / 2 min; cold concentrate 40 g / 160 ml / 5 min) via shelf.coffee and Hoffmann's reading of it (`secondary`; the manual itself was not read).
  - The EAF guide (espressoaf.com/guides/orb_soup.html) for the ~450 µm grind and the paper/puck-screen notes.
- The user brews mostly pour-over and OXO. They own a C40, V60, AeroPress, Chemex, moka pot, OXO, siphon and phin, and have **no espresso machine**. They can check filter and OXO recipes, but not espresso ones.
- The data integrity test (`web/src/lib/domain.test.ts` → "data integrity") enforces these rules:
  - ids are unique and every method exists;
  - step `at` and `to` values are non-decreasing;
  - **the last `to` equals `water`**;
  - every name has both PL and EN.

  Keep it green when editing JSON.

## Web (web/)

Commands, run inside `web/`:
```
npm ci
npm test          # vitest: shared vectors + data integrity
npm run check     # svelte-check (types)
npm run build     # static site in web/build (SPA fallback 404.html + service worker)
npm run preview   # serve the build
npm run dev
```

SvelteKit 3 differs from v2, and these points have caused build failures before:
- **There is no `svelte.config.js`.** Kit options (`adapter`, `paths`) are passed to `withPwa(kitOptions, pwaOptions)` in `vite.config.ts`. `withPwa` replaces the old `SvelteKitPWA()` plugin and runs `sveltekit()` internally.
- **`$lib` is gone; use `#lib/...`.** It is a Node subpath import declared in `package.json` `"imports"`. Imports need the real extension, for example `'#lib/data.ts'` or `'#lib/settings.svelte.ts'`. `allowImportingTsExtensions` is on.
- `tsconfig.json` extends `"$app/tsconfig"`.
- The PWA uses `generateSW` (the old `workbox` key is deprecated). `magicast` is a required devDependency for the service-worker build.
- `+layout.ts`: `ssr = false`, `prerender = true`. Pages are prerendered shells for precaching; content renders on the client.
  - The recipe page reads `?id=` from the URL. Do not touch `page.url.searchParams` at module scope in a prerendered route other than `recipe`.
- `BASE_PATH` env sets `paths.base`. CI sets it to `/<repo-name>` for GitHub Pages. Use `resolve()` from `$app/paths` for internal links.

Other conventions:
- State: `web/src/lib/settings.svelte.ts` holds `settings` (localStorage `cc.settings`) and `mine` (custom recipes) as `$state`.
- Own recipes and the brew session live in IndexedDB `dial` (`web/src/lib/db.ts`): one record per recipe id with a revision and a delete tombstone, and the session with a revision. Every write is a transaction that reads the stored record, so a stale tab never writes from memory. `initStorage()` (swiss.svelte.ts, called by the layout, which renders routes only after it) migrates `cc.mine` and `cc.swiss.v1.session`: one transaction copies (existing ids and session kept), a read checks every legacy id has a record (a tombstone counts) and a legacy session is stored, and only then a separate transaction writes the `migrated` marker. A damaged marker, or one whose records are missing, counts as none, so the copy runs again; the legacy keys are kept. Changes are broadcast on BroadcastChannel `dial`; tabs also re-read on focus, pageshow and visibility. A `storage` event from an older client on `cc.mine` is merged (never reviving a deleted id). No IndexedDB → temporary mode banner with an export link; a newer schema in another tab → reload banner.
- Brew signals across tabs: a lease in IndexedDB (`kv` key `clock`, `claimClock`, 3 s, renewed every second, taken at once by the tab that becomes visible, released on close/pagehide) picks the tab that ticks; no Web Locks. The tick advances `signaled` inside the session transaction, so a boundary sounds once even while two tabs briefly both own the clock; a tab that slept or just took over catches up silently.
- Commands (`web/src/lib/commands.ts`, web only) carry the session id, `expectedRevision` and `expectedStep` the tab showed and are applied inside the session transaction: another session is never touched; Next and Finish act only on the shown step (two Next taps for one step move one step); a command made on an older revision acts only on the shown step; Pause/Resume/Finish only change a state they apply to; End always ends the shown session.
- i18n: UI strings live in `web/src/lib/i18n.ts` (`tr(lang, key)`). Recipe strings come from JSON `{pl, en}`.
- Brew session: `web/src/lib/swiss.svelte.ts` keeps favourites, the last started configuration (`cc.swiss.v1`) and the session snapshot (`cc.swiss.v1.session`) above the routes; `SessionView.svelte` is the full-screen view (a shallow history entry, so Back returns to the app). Wake lock only while running and visible.
- Sound and haptics (`docs/feedback.md`): every signal goes through `feedback(event, origin, ok, key)` (`sensory.ts`), which asks the pure `decide()` (`feedback.ts`, vectors `shared/test-vectors/feedback.json`). Automatic `step`/`finish` only from the clock tab's `tick()`, keyed `sessionId:signaled|done`; manual commands confirm only in the tab that sent them and only when the stored session changed. Samples are `?url` imports from `shared/feedback/audio` (precached; `wav` is in `globPatterns`). Five switches in `settings` (`touchHaptics`, `uiSounds`, `dialClicks`, `brewSounds`, `brewVibration`); other tabs take switch changes from the `storage` event, never effects. Never close the AudioContext, never emit from rendering, loading or another tab.
- PWA: the layout injects the manifest link and registers the service worker (`virtual:pwa-info`, `virtual:pwa-register`). The navigation fallback is the precached home shell; `404.html` is not precached and made the worker fail to install before.
- Do not use `prompt()`, `alert()` or `confirm()` anywhere. They block browser automation, and the inline inputs fit the design better.

## Product page (landing/)

- https://dial.piesio.cloud/ is a static page: `landing/index.html`, `style.css`, `main.js`, `404.html`. No build step and no dependencies. Design: `docs/superpowers/specs/2026-12-22-landing-design.md`.
- Both languages are in the markup, side by side: `<span lang="pl">…</span><span lang="en">…</span>`. CSS hides the one that does not match `<html lang>`, which the head script sets before paint (stored choice in `dial.site.lang`, else the first of `navigator.languages` that is pl or en; EN without JS). Strings in attributes (alt, aria-label, title, meta description) are switched in `main.js`.
- Theme: System / Light / Dark (`dial.site.theme`, `data-theme` on `<html>`). The colour tokens are copied from `web/src/app.css` (Swiss palette only); keep them in sync by hand.
- Screenshots: `node scripts/landing-shots.mjs` captures them from the live web app into `landing/assets/shots/<screen>-<lang>-<theme>.webp` (needs Chrome and `cwebp`). `main.js` loads only the variant shown. Recapture after a visible UI change.
- `node scripts/landing-check.mjs` checks the pl/en pairs, ids, anchors, assets and alt texts; `deploy.sh` runs it.
- The numbers on the page (57 recipes, 18 methods, 34 grinders, 5 water recipes) are written by hand. Update them when the catalogue changes.
- Served by the same `coffee` container: `deploy/Caddyfile` has a host-matched `http://dial.piesio.cloud` block (own 404, no SPA fallback) next to the app's `:80`. DNS: A `dial` → 179.67.213.209 in the `piesio.cloud` zone.

## Android (android/)

- `minSdk = targetSdk = 36` (Android 16). This was the user's choice, so no compatibility code is needed.
- `compileSdk { version = release(37) { minorApiLevel = 1 } }`. Compose 1.13 and material3 1.5 require compileSdk 37.1 and AGP ≥ 9.1.
  - material3 1.4 is not an option: its Expressive APIs (`MaterialExpressiveTheme`, `ToggleButton`, `ButtonGroupDefaults`, `LargeFlexibleTopAppBar`, `LinearWavyProgressIndicator`, `MotionScheme`) are `internal` there.
- AGP 9 has **built-in Kotlin**. Do not apply `org.jetbrains.kotlin.android`. Only the `plugin.compose` and `plugin.serialization` plugins are applied, both at 2.5.0.
- Kotlin 2.5 pitfalls:
  - A constructor parameter named `context` that is used inside member functions must be a `val`. Otherwise it resolves to the stdlib `context()` function.
  - Property `var x` with `private set` clashes with a hand-written `fun setX()`. Name such functions `updateX()`.
- Shared data is served as assets straight from `../../shared/data` (`sourceSets["main"].assets.srcDir`). Do not copy the JSON files into `android/`.
- Unit tests read `../../shared` relative to the module dir. Gradle runs tests with working dir `android/app`.
- Local build on this Mac. The toolchain was installed with Homebrew: `openjdk@17`, `android-commandlinetools`, SDK platforms 36 / 37.0 / 37.1, build-tools 36.0.0 / 37.0.0, platform-tools.
  ```
  cd android
  export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
  ./gradlew testGithubDebugUnitTest testPlayDebugUnitTest assembleGithubDebug   # APK: app/build/outputs/apk/github/debug/app-github-debug.apk
  ```
  `local.properties` (gitignored) sets `sdk.dir=/opt/homebrew/share/android-commandlinetools`.
  Run the tests at the root with `testGithubDebugUnitTest testPlayDebugUnitTest` (what CI runs): the root name matches both `:app` and `:wear`. `testDebugUnitTest` is an alias in `app/build.gradle.kts` for both `:app` flavors only and skips the `:wear` tests (`BuzzTest`). Never use `test`: it also compiles the release variants (R8), which is slow.
- Store flavors (dimension `store`, both `:app` and `:wear`): `github` (GitHub Releases / Obtainium: bundled watch APK, Kadb, `REQUEST_INSTALL_PACKAGES` on the watch) and `play` (Google Play: none of these; Play installs and updates the watch app). Flavor code lives in `src/github`, `src/play` (`WatchInstall`, wear `Installer`); `BuildConfig.SIDELOAD` gates the watch auto-update. Never add sideloading to `play`.
- `Notification.Builder.setRequestPromotedOngoing` does not exist in SDK 36/37.1 stubs. The timer sets the extra `android.requestPromotedOngoing` instead, which is what `NotificationCompat` does.
- The app compiles and the unit tests pass (at 1.19.0: `:app` 237 per flavor, `:wear` 8 per flavor; web 3372). It runs on the user's CPH2581 (Android 16) over wireless ADB; see the verification notes below.

Structure (`app/src/main/java/app/coffeecalc/`):
- `MainActivity.kt` holds `Dest` (sealed navigation keys: tabs, Search, AllMethods, Method, Recipe) and a saveable back stack (survives rotation). This follows the Navigation 3 model without the dependency. `ShortNavigationBar` has up to 5 tabs: Brew, Water, Journal, Mine, Settings (Water and Journal only while their module is on); it hides on Recipe and while the session covers the app. A back stack that holds a turned-off module falls back to Brew. `Launch` handles the widget (`recipe_id`) and notification (`open_session`) intents.
- `AppState.kt` is a singleton (`AppState.get(ctx)`):
  - It holds the catalog, settings and custom recipes, in SharedPreferences `cc`, exposed as Compose state.
  - `lastRecipeId` feeds the widget.
- `ui/Theme.kt` sets up `MaterialExpressiveTheme` with the expressive motion scheme.
  - The default is a fixed Swiss palette (white/ink + red `#E10600`). Dynamic color is opt-in in settings.
  - Inter TTF (400/600/700/800) lives in `res/font` (from `@expo-google-fonts/inter` 0.4.3, Inter 4.001); the OFL and MIT texts are in `res/raw` and shown in Settings → Licences. Letter spacing is stored in sp because M3 lerps label styles and cannot mix em and sp.
- `ui/Common.kt` has `Section` (2 dp rule + label), `Label`, `Badge`, `Choice` (connected `ToggleButton` group) and `NumberField`.
- `ui/RecipeScreen.kt`, `ui/WaterScreen.kt` and `ui/Screens.kt` (Brew list, Mine, Settings) are the screens.
- Language switching goes through the platform `LocaleManager.applicationLocales`. `generateLocaleConfig = true` and `res/resources.properties` set the default locale to `en`. UI strings live in `res/values` (EN) and `res/values-pl`.
- Timer:
  - `timer/TimerState.kt` holds the one `Session` (domain, explicit RUNNING/PAUSED/DONE, `SystemClock.elapsedRealtime`). Compose, the notification and the brew signals all read it; `tick()` gives at most one signal per boundary, through `feedback/Sensory.kt` (keyed `sessionId:signaled|done`). `start()` gives no signal (the screen emits `START`); `pause()`/`resume()` return whether they changed the session, and only the screen confirms (the watch and the notification action stay quiet). Every state change is persisted (`swiss.v1.session` with the boot count): after process death the session continues; after a reboot or a clock jump it comes back paused with a resume/discard dialog.
  - `timer/TimerService.kt` is a foreground service of type `specialUse`, running only while the session runs. It posts an Android 16 **Live Update**: `Notification.ProgressStyle` with one segment per step, `setRequestPromotedOngoing(true)` and `setShortCriticalText`, plus a Pause action. Pausing stops the service and leaves a quiet notification (channel `timer_paused`); `onDestroy` never changes the session. Channels (1.7.3, `timer/TimerChannels.kt`): `timer_live` (LOW) while Dial is on screen and `timer_bg` (DEFAULT, silent) otherwise, picked per post by `timer/AppVisibility.kt`; the old HIGH `timer` channel is migrated (blocked stays blocked, lock-screen visibility kept) and deleted. Never post the running brew on a HIGH channel.
  - `ui/SessionScreen.kt` is the full-screen brew view on black (`CoffeeTheme(brew = true)`); keep-screen-on only while it is visible and running.
  - The Play Store needs a written justification for `specialUse`. The manifest property already contains one.
- `ui/Onboarding.kt` (web `lib/Onboarding.svelte`, logic `lib/onboarding.ts`) is the first-run setup (1.13.0, UX-001): 3 optional screens with Skip (methods, grinders, modules + language/units/hardness), then "To start with": one starter recipe per chosen method (`starterRecipes`: first verified recipe of the method in catalog order, else its first; vectors `shared/test-vectors/starter-recipes.json`). No account, no permission prompt.
  - It shows while the pref `onboarded` is false. The Settings button "Show introduction" opens it again.
  - `Root` in `MainActivity` keeps the flag in `rememberSaveable`, because a language change recreates the activity.
  - Its controls come from `ui/Prefs.kt`, which Settings uses too. Change a preference control there once.
- Hidden brew methods are stored in the pref `hidden` (Android, string set) and in `settings.hidden` (web). The Brew list skips them, and groups with no visible method.
- What's new (`ui/Changelog.kt`, `domain/Changelog.kt`): after an update the app pops up the running version's `changelog.json` entry once (pref `whatsnew.seen`). "Don't show again" and the switch in Settings → What's new set pref `whatsnew` false; the same section lists every version. A first install marks the version seen when onboarding finishes. `release.sh` uses the entry as the GitHub release notes.
- `widget/BrewWidget.kt` is a Glance widget that shows the last opened recipe. `RecipeScreen` updates it on open.

## Design rules (both platforms)

Swiss style:
- strict 8 pt grid;
- one grotesk typeface (Inter on web);
- tabular figures;
- huge result numbers;
- asymmetric 12-column layout on web;
- black/white plus **one** accent (red);
- 2 px rules above sections, 1 px hairlines between rows;
- no shadows, gradients, rounded cards or emoji.

On Android, use M3 Expressive components and motion, but keep the same palette and typographic hierarchy.

Swiss Precision (design package `Dial-Swiss-Precision.zip`, decisions in `docs/swiss-precision.md`):
- Tokens (colours for light, dark and the black brew role; type scale; 8 grid; edges 16/20/24) live in `web/src/app.css` and `ui/Theme.kt` (`Swiss`, `LocalSwiss`). Keep the two in sync by hand.
- Filled buttons stay dark red `#E10600` with white text in every mode; the lighter reds are for text and graphics. Text and outlined buttons use ink (`inkText()`, `inkOutlined()`), because red text on black falls below 4.5:1.
- Icons: method glyphs are `icon` paths in `methods.json` (stroke 1.6, round caps, M/L/H/V/Z only); UI icons are `res/drawable/ic_sp_*.xml` (Android) and `web/src/lib/Icon.svelte` (web), from the package's `assets/paths.json`. Filled star/brew are `ic_star_filled`, `ic_brew_filled`.
- The dose dial and the timer dial are drawn (SVG / Canvas), never images. The dose dial takes only gestures that start on the ring, freezes its range while dragging, quantises from the gesture base and clamps at the ends; with a content width below 224 dp/px or very large text it becomes a linear editor (never because of screen height).

Settings structure (both platforms): an index of pages, one 64 dp row each with the current values and a chevron; the controls are the same as before, grouped. Pages: General (language, units, hardness unit, modules), Grinders (my grinders, grinder for recipes), Appearance (theme, palette, dynamic colour), Recipe list (`listFields` / pref `list.fields`: coffee, water, cup, ratio, time, grind; default coffee, water, ratio, time), Sound & vibration, Brew methods, Community recipes, Watch (Android), About (version, links, what's new, licences; web: Dial for Android). Web: `/settings?s=<id>` (unknown id: the index); Android: `Dest.SettingsPage(id)` in the saveable back stack. Add a new option to a page, not to the index.

Appearance (Settings → Appearance, both platforms):
- Theme: System / Light / Dark. Web stores `settings.theme` and sets `data-theme` on `<html>`, which pins `color-scheme`; every colour token in `app.css` is a `light-dark()` pair. Android stores pref `theme` (`ThemeMode`) and calls `UiModeManager.setApplicationNightMode`, so the splash, system bars and `isSystemInDarkTheme()` follow; the activity is recreated.
- Palette: `swiss` (default) plus base16 pairs from tinted-theming (Gruvbox, Solarized, Catppuccin, Rosé Pine, Nord). Web `settings.palette` → `data-palette` blocks in `app.css`; Android pref `palette` → `Palettes` in `ui/Theme.kt`. The values were adjusted from the schemes to 7:1 ink, 4.5:1 secondary/accent/segment text and button text, and 1.35:1 hairlines; keep both files identical when changing one. Only Swiss keeps the pure black brew screen; the others use their dark side there.
- Android grinder and palette pickers are a `Dropdown` (exposed menu, `ui/Common.kt`); the web uses `<select>`.

Precision Polish (package `Dial-Precision-Polish.zip`, after PR #3):
- Extra type roles and the neutral segment colours live next to the other tokens (`t-recent-title`, `t-method`, `t-summary-*`, `t-active-target`, `t-next-target`… in `app.css`; `Swiss.recentTitle`, `Swiss.method`, `Swiss.summaryKey`… and `segTrack/segSelection/segActive/segInactive` in `Theme.kt`). `t-action`/`Swiss.action` stay as they were: dialogs and the result screen use them.
- Home: Recent shows device, recipe and author on three lines (never cut, no `·`), one target with a 48 dp arrow. My gear and the full catalogue share one 64 dp row: icon 26, name 20/26, tabular count on the right, chevron 20; screen readers hear "name, N przepisów" once.
- Calculator: Kawa / Woda / Napój is a neutral segment (`Segmented` on Android, `.seg.mode` on web); red stays for the dial index, the main action and warnings. The dose dial face has 60 ticks every 6° (bottom 90° dimmed) and a separate marker at the exact `angleFor` angle. Its diameter is `min(content width, 300, max(224, budget))`, where the budget is the measured viewport minus the head (without the catalog description), the summary through Time and the bottom action, so Water…Time stay above Start where the screen allows. Height never turns the ring into the linear editor (1.7.1 descriptions and short screens lost it): below 224 of budget the ring stays 224 and the summary scrolls. Only a content width under 224 or text over 130 % gives the linear editor.
- Brew screen (1.20.0, contract `.director/runs/brew-v2/contract.md`): the ring is 0.55 × window width, capped at 260 dp and the content width; its floor is 160 × text scale, so large text scrolls the middle instead of shrinking the clock. Under it a plan progress bar (planned elapsed / plan, one mark per step boundary, "NN %" and time left), then a list of every step (start m:ss, cumulative target and increment, step text, temperature/valve lines); done rows are dimmed with a check, the current row has a red left rule and bold text and scrolls to the top on every step change (smooth unless animations / `prefers-reduced-motion` are off), the user may scroll freely in between. Ring and bar stay fixed while at least 160 dp of list is left, else the whole middle scrolls; Android landscape ≥ 640 dp puts the list on the right. Espresso (`yieldBased`) shows the yield on the first row. `stepCopy`/`nextNote` (both sides, vectors `shared/test-vectors/session-copy.json`) rewrite only recognised step texts: a bare "Nalewanie N / Pour N" under a target, and the exact "Bloom, zawiruj / Bloom, swirl" pair with a duration under a Bloom title. Never cut unknown sentences.
- Pending start and countdown (1.20.0): the recipe screen's Start only prepares the brew (Android `TimerState.prepare` / `PendingStart`, web `prepareBrew` / `brew.pending`, in memory only) and the brew screen slides in (Android slide-up + fade, web View Transitions with a CSS fallback). Its own Start runs a fixed 3 s countdown (3-2-1 over the ring, one SELECT tick per second, cancellable) and then `confirmStart` / `confirmBrew` creates the session and emits START. The countdown is one global switch, Settings → General, default on (Android pref `brew.countdown`, web `settings.countdown`). Cancel or Back closes the brew screen. Recent (`recordStart` / `startBrew`'s last) is written only when the brew really starts.
- Overtime (1.20.0, vectors `shared/test-vectors/session.json`): the session no longer finishes at the planned end. `tick` signals END once there (`signaled` = segments + 1) and stays RUNNING; the clock counts up "+m:ss ponad plan / over plan", the bar is full and the primary button "Woda przeszła / Drawdown done" finishes with the real active time (journal `actualSec`). `next` on the last step jumps to the end. `OVERTIME_LIMIT_MS` (30 min of active overtime) finishes a forgotten session by itself with `active = end - skip` (the planned time), without a signal. `overMs` is the time past the end. The Live Update stays on in overtime (full progress, short text "+m:ss", "Odciek / Drawdown"); the watch frame carries `over` (wear schema revision 2) and counts up.
- My gear order: Settings → Brew methods → Reorder (drag handle, 48 dp up/down, restore catalogue order). Only the ordered ids are stored (`swiss.gearOrder.v1` in prefs `cc`, `cc.swiss.gearOrder.v1` on web); no key = catalog order and grouping. `orderGear` drops unknown and repeated ids and appends new methods; the hidden filter runs after sorting. Vectors: `shared/test-vectors/gear-order.json`.

Android Expressive rule: shapes and shape morphing belong to interactive elements (buttons, toggles, indicators). Layout stays flat, with 2 dp rules and one red accent. What is in use (material3 1.5):
- Tab screens use `TabScaffold` (`ui/Common.kt`): a 56 dp bar with the vector mark and search, then a 40/44 title that scrolls away. The activity Scaffold only pads the bottom.
- Every button passes `shapes = ButtonDefaults.shapes()` and every icon button `IconButtonDefaults.shapes()`, so they morph on press. Keep this on new buttons.
- Recipe screen: `DialControl`, summary rows (`Kv`), `SplitButtonLayout` save, share, `PredictiveBackHandler`, a bottom "Start brewing" button (moves into the document while the keyboard is open). Sound and haptics only through `rememberFeedback()` / `Sensory.emit` after an action succeeded (`docs/feedback.md`); never call `performHapticFeedback` or a vibrator directly. Interface sounds never depend on Android's touch sounds setting (`feedback/AudioPolicy.kt`: silent, vibrate, DND, volume 0 only). Feedback prefs are `fb.*` in prefs `cc` (`AppState.feedback`); the WAV reach `res/raw` through the `copyFeedbackAudio` Gradle task, never a copy in `src/`.
- My recipes: `ContainedLoadingIndicator` while import/export runs on `Dispatchers.IO`. The web must work in light and dark mode (`prefers-color-scheme`).

## Wear OS companion (android/wear)

Design: `docs/superpowers/specs/2026-12-20-wear-companion-design.md`.
- `:wear` has the same `applicationId` (`app.dial.coffee`, debug `.debug`) and the same signing key as `:app`, or the Data Layer will not connect them. Watch `minSdk 33`.
- The phone APK carries the watch APK: `EmbedWearApk` in `app/build.gradle.kts` copies `:wear`'s APK of the same build type to generated assets `wear/dial-wear.apk`. Debug builds carry the unminified ~30 MB watch APK; release carries ~2 MB.
- First install: Settings → Watch → "Install over wireless debugging" (`ui/WatchSection.kt`, `wear/AdbInstall.kt`). Kadb (`com.flyfishxu:kadb`, Apache-2.0) pairs with the 6-digit code (SPAKE2, its key in `filesDir/adb/adbkey`), connects over TLS and runs `cmd package install`. `NsdManager` fills in `_adb-tls-pairing._tcp` / `_adb-tls-connect._tcp`. Kadb's `spake2-java` comes from JitPack, scoped to group `com.github.Flyfish233` in `settings.gradle.kts`.
- Updates: `WearUpdate.autoSync` on app start reads the watch's `/dial/watch` DataItem and, when it is older, streams the APK over `ChannelClient` `/dial/apk/<code>/<size>/<sha256>` once per version. The watch (`Installer.kt`) checks size and hash and commits a `PackageInstaller` session; the user confirms on the watch (a notification if the activity cannot start).
- Watch signals: haptic only, waveforms from `shared/feedback/feedback.json` `timerPatterns.wear` (copied in `Watch.kt`, `FeedbackTest` checks them), its own switch (prefs `watch`/`vibrate`, idle screen). No WAV on the watch.
- Live session: `TimerState.set` calls `WearSync.push`, which puts `/dial/session` (rendered text + wall-clock step end; `wearFrame` in `wear/WearFrame.kt`, tested in `WearFrameTest`). The watch has no domain logic. Its `WatchService` buzzes once per new step and at the end, and keeps an ongoing notification; Pause/Resume are messages `/dial/pause`, `/dial/resume` handled by `PhoneWearService`. Path strings exist in both modules (`Paths`); change them together.
- Verified on emulators (2026-12-20): pair + install from the phone app (debug and release, R8) to a Wear OS 5 emulator, with the pairing and connect ports forwarded through the host (`adb -s <watch> forward tcp:37000 tcp:<port>`, phone uses `10.0.2.2`); reinstall without a code; watch UI running/paused. The `android-wear-signed` images do not authorize the host adb; use `android-35-ext15;android-wear`. Not verified: the Data Layer (session mirror, pause/resume, updates), because the emulators cannot be paired without the Play Store companion app. Needs a real watch.

## Brand and release

- The product name is **Dial** ("Coffee, measured."). The repo and the Kotlin package keep the old names (`coffeecalculator`, `app.coffeecalc`).
- `applicationId` is `app.dial.coffee`. Never change it after a release, or installs cannot update.
  - Debug builds use the suffix `.debug`, so they install next to the release build.
- Logo: a ring with a red arc (a dial set to one third) and a centre knob. Sources are in `docs/brand/`: `icon.svg`, `mark.svg`, `mark-light.svg`, plus rendered `hero.png`, `wordmark.png` and `icon-512.png`.
  - Android has an adaptive icon (`drawable/ic_launcher*.xml`) with a monochrome layer for themed icons.
  - The web uses `web/static/icon.svg`, and the header shows the mark inline.
- Splash: `drawable/splash_icon.xml` is an animated vector. The dial turns from -40° to 0° while the red arc sweeps in, over 1000 ms.
  - `MainActivity.holdSplash()` holds the splash for that time with a pre-draw listener, then runs a 500 ms exit: the icon zooms to 4× while the whole splash fades out.
  - Keep the total at or under 1.5 s.
- Distribution is GitHub Releases, which Obtainium tracks. The README has the Obtainium badge. Google Play comes later.
- Release signing:
  - The keystore is `~/.config/dial/dial-release.jks`. Its passwords are in `android/keystore.properties` (gitignored).
  - **Back both up.** A lost key means users must uninstall to update.
  - Without the properties file, release builds are unsigned.
- To release:
  1. Bump `dialVersionCode` and `dialVersionName` in `android/gradle.properties` (shared by `:app` and `:wear`), and add the version's entry at the top of `shared/data/changelog.json` (`items` as `{en, pl}`, user-facing wording, not commit subjects). `ChangelogTest` fails without it.
  2. Commit and push.
  3. Run `scripts/release.sh`. It tests, builds the `github` flavor, verifies the signature of the phone APK and of the bundled watch APK, and runs `gh release create v<version>` with `dial-<version>.apk`.
  4. Google Play: `scripts/play-bundle.sh` builds the signed `play` bundles (`dist/play/dial-<v>.aab`, `dial-wear-<v>.aab`) and prints their versionCodes; upload both in Play Console. Play needs a distinct versionCode per bundle: phone `dialVersionCode`, watch `dialVersionCode + 1000000` (play flavor only; github keeps `dialVersionCode` for both, the watch auto-update compares them). Play App Signing uses the same `dial-release.jks` key (uploaded with PEPK), so GitHub and Play installs update each other. Listing copy: `docs/play/listing.md`; policy answers: `docs/play/console-answers.md`; privacy policy: `landing/privacy/` (https://dial.piesio.cloud/privacy/).
- R8: `app/proguard-rules.pro` keeps `RoomDatabase` subclasses. Without that rule, WorkManager (pulled in by Glance) crashes the release build at startup.
  - Test every release build on a device. Unit tests do not catch R8 problems.

## Statistics (1.19.0)

- Spec `docs/superpowers/specs/2026-12-30-insights.md`; vectors `stats-*.json` (web `lib/stats.ts`, Android `domain/Stats.kt`). Everything is computed locally; the screen lives in the Journal tab and follows the journal module.
- Periods use local calendar days in the device time zone (DST-safe). Spending comes only from bean prices, per currency, labelled an estimate. Charts are drawn by the app (SVG / Canvas, no chart library), only above per-chart minimums, each with a table of values.
- Insights show their sample size and never use causal words (banned list in the spec). Comparisons flag confounders. CSV: UTF-8 with BOM, CRLF, RFC 4180, dot decimals, ISO dates; cells starting with a formula character are guarded and cells with `;` or tab are quoted.

## Sharing and Brew Passport (1.18.0)

- Spec `docs/superpowers/specs/2026-12-29-sharing.md`; vectors `share-link.json`, `share-import.json`, `share-card.json`, `share-passport.json` (web `lib/share.ts`, `lib/card.ts`; Android `domain/Share.kt`). Links are `https://coffee.piesio.cloud/s#1z.<base64url>` (deflate-raw) or `#1j.` (plain JSON): the payload lives only in the fragment, no server stores it. No QR codes.
- Import: read in a fixed order with size limits, normalise then validate, text only. A recipe equal to an own recipe is a duplicate (also with a ref). Save always writes `mine-<uuid>`, verified false; nothing is overwritten or auto-started; a brew link opens the Repeat preview.
- Android App Links: intent filter for `/s` (autoVerify); `web/static/.well-known/assetlinks.json` carries the release certificate SHA-256 (from `apksigner verify --print-certs` on a signed APK, no keystore password needed); Caddy serves `/.well-known/*` outside the SPA fallback.
- Brew cards: web SVG with embedded Inter rendered to PNG (retries until text has ink); Android Bitmap renderer. Private notes are off by default.

## Dial-in engine (1.17.0)

- Spec `docs/superpowers/specs/2026-12-29-dial-in-engine.md` (extends the 1.12.2 engine); science review findings summarised there; rules R1-R13 with rationale in `shared/data/dial-in-rules.json` (PL/EN, bundled, shown by Explain); vectors `dial-in-*.json`; schema `recommendation.schema.json`, journal `tasteDetail` and `recommendation`.
- Strength first, then extraction; per-family levers (grind, ratio, steep time, ice/bypass; temperature only as a fallback; espresso temperature not adjustable). Grind notch is a µm target via `umPerStep` (1 step for notation-only grinders). Positive taste tags never trigger a change.
- Learning guards: no repeated failed change, no oscillation, only comparable pairs, revert to best. All copy lives in `dial-in-copy.json`, so web and Android render the same text.
- Grinder names are shown with U+2011 (display only; Inter's tnum widens U+002D); data and stored names keep U+002D.

## Grinder Lab (1.16.0)

- Spec `docs/superpowers/specs/2026-12-28-grinder-lab.md`; grinders schema revision 4 (mechanism linear | dial | rotation | stepless, calibration `umPerStep` or `points`, or none = notation-only), `grinder-instance.schema.json` revision 2 (physical grinders, append-only calibration revisions, lossless merge), journal `grinderInstanceId` / `calibrationRev`; vectors `grinder-model.json`, `grinder-calibration.json`, `grinder-observed.json`, `grinder-convert.json` (web `lib/grinder.ts`, Android `domain/GrinderLab.kt`).
- Displayed µm are always estimated grind size (catalog particle-size estimates), never burr gap or travel. Source `measure` records the underlying quantity: manufacturer adjustment increments or particle-size/resolution estimates. Four electric dial coefficients are explicitly interpolated from recommended grind ranges. Notation-only grinders show settings and no µm. Never invent a coefficient: a grinder without read data is notation-only.
- Observed personal range needs at least 3 rated brews and shows the count; a calibration or burrs/drivetrain change starts a new revision, old entries keep theirs. Grind text and grinderId of an entry are never rewritten. Personal calibration gives no nonpositive size; one-point readings away from their reference are extrapolated with low confidence. Exact carry requires a zero-only change without an intervening physical configuration change.
- Import keeps local calibration numbers, appends conflicting imported revisions under new numbers and remaps only incoming journal references and the imported winner’s preferred settings. Repeated imports reuse the same calibrations; existing journal entries retain their meaning. Shared vectors `grinder-semantics.json` and `grinder-import.json` cover catalog semantics and import identity. The current calibration is the one with the newest `at` (ties: higher rev), so an older imported revision never becomes current; a new revision is numbered n + 1.

## Water Lab (1.15.0)

- Spec `docs/superpowers/specs/2026-12-28-water-lab.md`, chemistry review `docs/superpowers/specs` findings summarised there; schema `water-profile.schema.json`, journal `waterSnapshot`, export `water[]`; vectors `water-base.json`, `water-blend.json`, `water-brew.json`, `water-profile.json`, `water-units.json` (web `lib/water*.ts`, Android `domain/WaterLab.kt`).
- Salts go through one table: MgSO4·7H2O and CaCl2·2H2O (hardness), NaHCO3 and KHCO3 (alkalinity). Dihydrate CaCl2 only (anhydrous is a different salt, ~32 % more calcium). One concentrate bottle per salt; never premix calcium with bicarbonate. A new salt needs a chemistry review first.
- Base water: `prepareWater` maximizes source mass subject to nonnegative stocks and distilled top-up (finished mass `1000·L` g); dilute before refusing a target. Weak stocks, saturated bases and already-matching sources remain feasible whenever mass balance permits; impossible targets still return `concentrateFull`. Labels: GH = 2.4973·Ca + 4.1179·Mg, KH = 0.82016·HCO3 (mg/L).
- Blends: finished batch and A round half-up to 0.1 g below 1 L, whole grams otherwise; B is the remaining weighable mass. GH/KH and status use these shown masses, with ±1 ppm target tolerance per axis; the least-squares fraction and per-axis ratios remain theoretical.
- Stock instructions dissolve salt and top up to the finished mass (1000 g for a nominal 1 L bottle). Scale levels describe resolution (10 divisions), never guaranteed accuracy. A conductivity meter estimates TDS; dried residue at 180 °C is a laboratory TDS method. Neither determines GH/KH.
- Input water must be drinking-quality: Dial does not judge potability or make industrial demineralised water safe with minerals. Zero-mineral top-up says distilled; RO may retain minerals and must be entered as a measured source.
- No machine targets ship; the optional machine spec check is arithmetic only and points to the manufacturer's documentation.

## Coffees and stock (1.14.0)

- Spec `docs/superpowers/specs/2026-12-27-beans-inventory.md`; bean schema revision 2; vectors `bean-profile.json`, `bean-inventory.json`, `bean-stats.json`, `bean-export.json` (web `beans.ts`, Android `domain/Beans.kt`). Every new field is optional; a name-only bean is valid.
- Stock is an append-only event list (bag, adjust, waste, skip, undo); consumption is derived from journal entries by entry id, so a save, restore or import twice deducts once, a dose edit adjusts and a delete reverses. Remaining is computed in integer tenths; negative is flagged, never clamped. An abandoned timer never deducts.
- Package images live locally (web IndexedDB store `images`, Android `filesDir/bean-images`); export leaves them out unless the user includes them (size shown first); import keeps a bean whose image is missing. Beans stay in the Journal tab.

## Home and brew screen (1.13.0)

- Brew home (`homeSections`, `web/src/lib/home.ts` / `domain/Home.kt`, vectors `shared/test-vectors/home-sections.json`): active brew, last brew (newest journal entry with a `brewSnapshot` opens its exact Repeat; otherwise Recent), best with the bean in use (`bestFor`), favourites, my gear, catalogue; empty sections are hidden. Repeat of the last brew is two taps from home.
- Brew screen (UX-003): during a pour the cumulative target is primary and the step increment is its own line; a segment without a pour target counts down; temperature and valve changes are accent lines; ice and bypass are shown as water outside the scale target. Copy helpers and vectors stay in `session.ts` / `Session.kt` / `session-copy.json`.

## Journal engine and brew snapshot (1.12.2)

- Suggestion rules: `docs/superpowers/specs/2026-12-26-beans-insight.md` (vectors `next-change.json`, `change-policy.json`, `suggestion-outcome.json`, `repeat-temp.json`). Same coffee = both entries have an equal `beanId`; entries without one never feed recommendations. Every proposed temperature, grind and ratio is checked against the value the apply path produces (≤ 100 °C, grinder range, method ratio policy); nothing is clamped after the fact.
- `JournalEntry.suggestion` records the change a brew was started with; rule 8 switches the lever only when it was really applied and the rating did not improve. A missing rating is never a failure.
- `JournalEntry.brewSnapshot` (`shared/schema/brew-snapshot.schema.json`, spec `docs/superpowers/specs/2026-12-26-brew-snapshot.md`, vectors `brew-snapshot.json`) is the immutable start configuration, captured at manual draft or session start. Repeat shows it as stored (no calc/scaleTo/planBrew until a mass or the ratio is edited). Legacy entries get no fabricated snapshot and Repeat says the values come from the current recipe. FILE_VERSION stays 1: an older client drops the snapshot on re-export.

## Community recipes

- Submissions go through the GitHub issue form `.github/ISSUE_TEMPLATE/recipe.yml` (label `recipe`).
  - Its field ids are an API: the app's "Suggest to the catalogue" link prefills them (`suggestUrl` in `web/src/lib/community.ts` and `domain/Community.kt`).
  - The link also fills `recipe_json` ("Recipe data (JSON)"): `{ v: 1, recipe }`, the whole recipe without id, `verified`, `verification`, `scalingPolicy` and `submittedBy` (`recipePayload`). The bot reads it when present, checks every field with a path in the error ("steps[1].valve …"), requires the visible fields to agree with it, and falls back to the visible fields for old or hand-written issues. Past `LINK_BUDGET` (8000 chars) the link has no payload, and the longest optional fields (`steps`, `source`, `author`, names) are left out until it fits (`omitted`); a field left empty is read from the pasted data. The app copies the payload (`copyText`); when the clipboard is refused it still shows the data to select by hand and offers Download / Save JSON. Both clients encode spaces as `%20` and collapse whitespace in step text, so they build the same link (vectors `shared/test-vectors/community-links.json`). The bot compares each visible step text with `pl // en` from the data in full, without splitting at `//`. The recipe's own `source.author`/`title` stay; the issue author goes to `submittedBy`; `verified` is always false.
  - The method dropdown is generated from `methods.json`. Regenerate it when methods change.
- `.github/workflows/community-recipe.yml` runs `scripts/community/issue-to-recipe.mjs` on the issue body, which it passes through env vars only. On bad input it comments what to fix. Otherwise it runs the web tests and opens or updates the PR `community/issue-<n>`, which closes the issue on merge.
  - The repo setting "Allow GitHub Actions to create pull requests" must stay on.
  - PRs created with `GITHUB_TOKEN` do not trigger CI. The workflow runs the data tests itself before it opens the PR.
- Problems with community recipes are reported through `.github/ISSUE_TEMPLATE/report.yml` (label `recipe-report`, no bot). Community recipes show a "Report a problem" button that prefills `recipe_id`. A maintainer fixes or removes the entry in `shared/community/recipes.json`.
- Reviewed recipes live in `shared/community/recipes.json`, outside `shared/data`, so they are **not** bundled.
  - Ids are `community-<slug>-<issue>`. They are always treated as `verified: false`.
  - A maintainer may move a checked recipe into `methods.json`.
- The apps download that file only when the user turns on "Community recipes" in Settings (default off). They fetch it from raw.githubusercontent.com at most once a day and cache the last good copy (localStorage `cc.community`, Android `filesDir/community.json`).
  - `parseCommunity` drops invalid, duplicate or catalog-shadowing entries.
  - Android declares `INTERNET` only for this download.
- Tests cover the shipped file, the filtering, and a round trip from the suggest link through the issue parser for every catalog recipe.

## CI/CD

- `.github/workflows/ci.yml` runs on every push and PR:
  - **web:** tests, svelte-check, and a build with `BASE_PATH=/<repo>`.
  - **android:** unit tests plus debug and release (R8, unsigned) builds.
- On `main`, the `pages` job deploys `web/build` to GitHub Pages at https://maciejpiesio.github.io/coffeecalculator/. It runs only after both jobs pass. The repo is public and Pages uses the "GitHub Actions" source.
- Android releases are still made locally with `scripts/release.sh`. CI has no signing key. Moving releases into CI would mean storing the keystore as repo secrets.

## Deploy (web → Hostinger VPS, secondary)

The live site is https://coffee.piesio.cloud/ (A record `coffee` → 179.67.213.209 in the Hostinger DNS zone of `piesio.cloud`; the apex points at Hostinger web hosting, not the VPS). The older https://coffee.179-67-213-209.sslip.io/ still works. Let's Encrypt issues both certificates automatically.

To deploy, run `scripts/deploy.sh`. It builds, tests, uploads the app and the product page (`landing/`), wires the proxy for both domains and checks both.
- It uses the SSH alias `hostinger` (a Docker host).
- `HOST=…` and `DOMAIN=…` override the defaults.

How the server is set up:
- Ports 80 and 443 belong to the **nod** stack's Caddy: container `nod-edba2bb04f34bacb-https-1`, files in `~/nod/nod-server-linux-amd64`. **Do not edit nod's `compose.yaml`.**
- Our app runs as its own stack in `~/coffee`:
  - `deploy/compose.yaml` defines service `web`, image `caddy:2-alpine`.
  - `deploy/Caddyfile` serves `./site` on `:80` with plain HTTP, SPA `try_files` and cache headers.
  - The container joins nod's network `nod-edba2bb04f34bacb_outbound` under the alias `coffee`.
- nod's `Caddyfile` has one extra block appended: `<DOMAIN> { reverse_proxy coffee:80 }`.
  - The deploy script re-adds the block if a nod update removes it.
  - If something replaced the Caddyfile (new inode, as when `hermes.piesio.cloud` was added), the container keeps reading the old file; the script compares them, validates the host file and restarts the nod Caddy container (a few seconds of downtime).
  - It appends in place, because the file is bind-mounted and its inode must not change. Never use `sed -i`.
  - It validates the config, then runs `caddy reload` with no restart. If either step fails, it restores `Caddyfile.bak-coffee`.
- Content updates are a plain `rsync --delete --delay-updates` into `~/coffee/site` and `~/coffee/landing`. The container mounts them read-only, so no restart is needed.
- Our Caddy runs with `admin off`, so a changed `deploy/Caddyfile` or `compose.yaml` is uploaded to `~/coffee/next/`, validated in a throwaway `caddy:2-alpine` container, copied into place and applied with `docker compose up -d --force-recreate` (a short interruption of both sites). Unchanged config: no restart.
- nod's Caddyfile gets one `reverse_proxy coffee:80` block per domain (`coffee.piesio.cloud`, `dial.piesio.cloud`); missing ones are appended together, with one backup, validate and reload.

## Status / not done yet

Things that are not built or not verified yet:
- The web UI was checked in headless Chrome over CDP, including 320×568 to 1440×900, light/dark, 200 % text and offline under `/coffeecalculator/` (Swiss Precision QA, 2026-12-18). Installed standalone mode and a real phone browser are still unchecked.
- Lance Hedrick YouTube transcripts were not pulled. Use the `youtube-transcriber` skill to confirm the soup timings.
- The Android session is restored after process death (same boot) and offered for recovery after a reboot. TalkBack and the system document picker were not exercised on hardware.
- No Bluetooth scale (out of scope for v1).
- Google Play: personal developer account exists (2026-12-23); closed test with 12 testers for 14 days is needed before production.
- Local Git object format is SHA-1 (GitHub Actions checkout fails on SHA-256 repos).
- `shared/design-tokens.json` from the plan was not created. Colours are duplicated in `web/src/app.css` and `ui/Theme.kt`; keep them in sync by hand.
- JSON Schema files from the plan were replaced by the data-integrity vitest.

## Implementation verification (2026-12-17)

Timer state is retained only in process on Android. Web timers stop when the recipe screen is destroyed.
Import/export uses version 1 JSON containing custom recipes only. Existing saved verification flags are retained.

Validation results for this change:
- Web: 42 tests passed; `npm run check` passed with no diagnostics; production build passed.
- Android: `testDebugUnitTest assembleDebug` passed, 8 tests, no failures.
- Final debug APK installed successfully over wireless ADB on CPH2581.
- Device UI checks are blocked by the phone lock screen. Timer/background notifications, permission denial, larger fonts and the system document picker remain unverified on hardware.
- Browser automation host is unavailable. Small viewport, light/dark, keyboard, PL/EN and offline browser checks remain unverified.
- The PWA build reports duplicate precache entries; build succeeds, offline behavior still needs browser verification.
- Storage recovery and write-failure paths have not received injected-storage integration tests. Cross-platform JSON uses the same fields and has domain round-trip tests; actual file exchange through both system pickers remains unverified.
- The provenance commit already existed before the rest of this implementation. It was retained, so the six local commits do not follow the original proposed order. No push or VPS deployment was performed.

Review fixes (2026-12-17, tested live in headless Chrome and on the phone):
- Damaged stored data is backed up once and then replaced by the cleaned value. Before, the same damage was backed up again on every start (web and Android).
- Web settings merge per key: a missing key takes its default; only a present, invalid value counts as damage.
- Import treats a catalog recipe id as a conflict and assigns `mine-<uuid>`, because `recipe(id)` looks in the catalog first.
- While the ratio field is untouched, the calculation uses the exact ratio (Ultimate V60: 30 g gives 500 g, not 501 g); a typed 16.7 gives 501 g (roadmap PR 02).
- Global `fieldset` reset in `app.css`; the Mine import control is styled as a button.

Device follow-up (2026-12-17):
- Phone unlocked; Polish method list and V60 recipe opened successfully.
- Scrolling reproduced a crash: group `oxo` and method `oxo` shared a LazyColumn key. Group, method, recipe and divider keys now have distinct prefixes.
- Rebuilt APK and 8 unit tests passed; installed fix. Scrolling past OXO to espresso/cold methods then succeeded without that crash.
- Further UI testing paused to avoid racing with manual use of the phone. Timer, notifications and file-picker acceptance checks are still pending.
