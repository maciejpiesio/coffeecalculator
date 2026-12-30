<p align="center"><img src="docs/brand/hero.png" alt="Dial — Coffee, measured." width="100%"></p>

**Dial** is a coffee calculator for Android and the web. It gives you brew ratios from well-known recipes, DIY brewing water from distilled or tap water and up to four salts, grind settings for your grinder, and a brew journal that suggests the next change. It has no account, no ads and no tracking, and it works offline.

## Get it

Product page with install steps: <https://dial.piesio.cloud/>

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/maciejpiesio/coffeecalculator"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54"></a>

- **Android (Obtainium):** add this repository in [Obtainium](https://github.com/ImranR98/Obtainium). It installs the APK from GitHub Releases and keeps it updated.
- **Android (manual):** download `dial-<version>.apk` from [Releases](https://github.com/maciejpiesio/coffeecalculator/releases/latest).
- **Web:** <https://maciejpiesio.github.io/coffeecalculator/> works as an installable PWA.

The app needs Android 16 (API 36) or newer; the watch app needs Wear OS 4 (API 33) or newer. Dial is not on Google Play. Release builds are signed with a single key, `CN=Dial`, whose SHA-256 certificate digest starts with `01b4931766b03147`.

## What it does

- **Brew:** 58 recipes for 18 brew methods: pour-over, immersion, OXO Rapid Brewer (soup), AeroPress, espresso, moka and cold brew.
  - It calculates from your coffee dose, your water or your target cup.
  - It scales every pour step to the new amounts.
  - The step timer shows an Android 16 Live Update notification.
- **Water:** 5 water recipes (SCA, Barista Hustle #4, Melbourne, Rao/Perger, Holy Water) or your own GH/KH, as concentrates or salts added directly. Results in ppm, °dH or gpg.
  - Four salts: Epsom salt (MgSO4·7H2O) and calcium chloride dihydrate (CaCl2·2H2O) for hardness, baking soda (NaHCO3) and potassium bicarbonate (KHCO3) for alkalinity, one concentrate bottle per salt.
  - Start from distilled water or from your tap or bottled water: enter the label in mg/L and Dial computes GH and KH, adds only what is missing and says when the target needs dilution.
  - Blend two waters, and save water profiles; the journal keeps the water each brew used.
- **Grind:** 34 grinders, of which 24 convert a recipe’s µm range to settings and 10 show notation only: clicks on hand grinders (Comandante, 1Zpresso, KINGrinder, Timemore) and the Fellow Ode Gen 1, Gen 2, Opus and Wilfa Uniform on their numbered dials. Timemore C2/C3, Sculptor, Turin DF64/DF54 and Baratza Encore/Virtuoso show the setting notation only, without µm. Pick the grinders you own; a recipe lets you switch between them.
  - Physical grinders: name the grinder on your counter, record its burrs and your own calibration; a change makes a new revision and older journal entries keep theirs.
  - After at least 3 rated brews it shows the range that worked for you, and a converter gives an approximate range on another grinder. Displayed µm are estimated grind sizes, not measured particle sizes or burr travel; source metadata distinguishes adjustment increments from size estimates.
- **Journal (optional):** save a brew at the end of the timer or from the recipe screen, with a rating, taste tags, the grind and a note.
  - Beans are optional: add the coffees you own, and the recipe screen offers the best-rated settings for that bean.
  - Dial-in: from taste, rating and brew time it suggests one change for the next brew (strength first, then extraction; grind, ratio, steep time, ice or bypass; temperature only as a fallback), with Explain showing the rule behind it. "Brew again with this change" opens the recipe with it applied. It learns from isolated recorded changes with known ratings and compatible bean, recipe, water and equipment evidence; mixed or unknown trials do not establish a failed change.
  - "Changes since last time" and Compare show what differs between two brews.
  - Coffees and stock: price, roast date and remaining grams, deducted from the brews you save; a package photo stays on the device.
  - Statistics: brews, ratings, coffee used and an estimated spend per period, charts with a table of values, and CSV exports. Everything is computed on the device.
- **Wear OS companion (Android):** the watch mirrors the brew, buzzes at every step and pauses or resumes from your wrist. The phone app carries the watch app and installs it over wireless debugging.
- **Sources:** recipes name their author and link a source where available; generic Dial starting points and experiments may have no source link. Verification badges distinguish source-checked, verified core with Dial adjustments, secondary, adapted, generic, experimental and unverified recipes. A source link alone does not establish verification.
- **Your recipes:** save tweaked copies and move them, with the journal, beans, water profiles and grinders, between devices as a JSON file.
- **Sharing:** share a recipe or a brew as a link, a text or a brew card image. The link carries the data in the URL fragment, so no server stores it; opening one never overwrites or starts anything and saves a copy only when you ask. Dial for Android opens these links directly.
- **Languages and units:** Polish and English, metric and imperial.

Catalogue audit (checked by `node scripts/catalog-counts.mjs --check`): 58 recipes, 18 brew methods, 34 grinders, 24 converting models, 10 notation-only models, 5 water recipes. Verification states: 20 primary recipes, 8 verified-core recipes, 6 secondary recipes, 8 adapted recipes, 13 generic recipes, 1 experimental recipe, 2 unverified recipes.

## Repository

| Path | Contents |
|---|---|
| `android/` | Kotlin, Jetpack Compose, Material 3 Expressive |
| `web/` | SvelteKit PWA |
| `landing/` | product page at dial.piesio.cloud (static HTML/CSS/JS) |
| `shared/` | recipe, grinder and water data, plus test vectors that both apps must pass |
| `docs/brand/` | logo, wordmark and graphics |

Build and contribution notes are in [CLAUDE.md](CLAUDE.md); focused guides and current status are in [docs/index.md](docs/index.md). Portable export limits are in [backup scope](docs/data/backup-scope.md).

## License

[GPL-3.0](LICENSE). Recipe values are facts credited to their authors. The names of people and brands belong to their owners and do not imply endorsement.
