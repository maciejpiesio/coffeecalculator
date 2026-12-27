<p align="center"><img src="docs/brand/hero.png" alt="Dial — Coffee, measured." width="100%"></p>

**Dial** is a coffee calculator for Android and the web. It gives you brew ratios from well-known recipes, DIY brewing water from distilled water and two salts, and grind settings in clicks for your grinder. It has no account, no ads and no tracking, and it works offline.

## Get it

Product page with install steps: <https://dial.piesio.cloud/>

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/maciejpiesio/coffeecalculator"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54"></a>

- **Android (Obtainium):** add this repository in [Obtainium](https://github.com/ImranR98/Obtainium). It installs the APK from GitHub Releases and keeps it updated.
- **Android (manual):** download `dial-<version>.apk` from [Releases](https://github.com/maciejpiesio/coffeecalculator/releases/latest).
- **Web:** <https://maciejpiesio.github.io/coffeecalculator/> works as an installable PWA.

The app needs Android 16 (API 36) or newer; the watch app needs Wear OS 4 (API 33) or newer. Dial is not on Google Play. Release builds are signed with a single key, `CN=Dial`, whose SHA-256 certificate digest starts with `01b4931766b03147`.

## What it does

- **Brew:** 57 recipes for 18 brew methods: pour-over, immersion, OXO Rapid Brewer (soup), AeroPress, espresso, moka and cold brew.
  - It calculates from your coffee dose, your water or your target cup.
  - It scales every pour step to the new amounts.
  - The step timer shows an Android 16 Live Update notification.
- **Water:** 5 water recipes (SCA, Barista Hustle #4, Melbourne, Rao/Perger, Holy Water) or your own GH/KH, as concentrates or salts added directly, using baking soda and Epsom salt. Results in ppm, °dH or gpg.
- **Grind:** each recipe's µm range is converted to a setting for 34 grinders: clicks on hand grinders (Comandante, 1Zpresso, KINGrinder, Timemore) and the Fellow Ode Gen 1, Gen 2, Opus and Wilfa Uniform on their numbered dials. Timemore C2/C3, Sculptor, Turin DF64/DF54 and Baratza Encore/Virtuoso show the setting notation only, without µm. Pick the grinders you own; a recipe lets you switch between them.
- **Journal (optional):** save a brew at the end of the timer or from the recipe screen, with a rating, taste tags, the grind and a note.
  - Beans are optional: add the coffees you own, and the recipe screen offers the best-rated settings for that bean.
  - From taste and brew time it suggests one change for the next brew (grind, temperature or ratio), and "Brew again with this change" opens the recipe with it applied.
  - "Changes since last time" and Compare show what differs between two brews.
- **Wear OS companion (Android):** the watch mirrors the brew, buzzes at every step and pauses or resumes from your wrist. The phone app carries the watch app and installs it over wireless debugging.
- **Sources:** recipes name their author and link a source where available; generic Dial starting points and experiments may have no source link. Values that have not been checked against a primary source are marked *unverified*.
- **Your recipes:** save tweaked copies and move them, with the journal and beans, between devices as a JSON file.
- **Languages and units:** Polish and English, metric and imperial.

## Repository

| Path | Contents |
|---|---|
| `android/` | Kotlin, Jetpack Compose, Material 3 Expressive |
| `web/` | SvelteKit PWA |
| `landing/` | product page at dial.piesio.cloud (static HTML/CSS/JS) |
| `shared/` | recipe, grinder and water data, plus test vectors that both apps must pass |
| `docs/brand/` | logo, wordmark and graphics |

Build and contribution notes are in [CLAUDE.md](CLAUDE.md).

## License

[GPL-3.0](LICENSE). Recipe values are facts credited to their authors. The names of people and brands belong to their owners and do not imply endorsement.
