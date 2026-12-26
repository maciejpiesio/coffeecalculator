<p align="center"><img src="docs/brand/hero.png" alt="Dial — Coffee, measured." width="100%"></p>

**Dial** is a coffee calculator for Android and the web. It gives you brew ratios from well-known recipes, DIY brewing water from distilled water and two salts, and grind settings in clicks for your grinder. It has no account, no ads and no tracking, and it works offline.

## Get it

Product page with install steps: <https://dial.piesio.cloud/>

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/maciejpiesio/coffeecalculator"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54"></a>

- **Android (Obtainium):** add this repository in [Obtainium](https://github.com/ImranR98/Obtainium). It installs the APK from GitHub Releases and keeps it updated.
- **Android (manual):** download `dial-<version>.apk` from [Releases](https://github.com/maciejpiesio/coffeecalculator/releases/latest).
- **Web:** <https://maciejpiesio.github.io/coffeecalculator/> works as an installable PWA.

The app needs Android 16 (API 36) or newer. Release builds are signed with a single key, `CN=Dial`, whose SHA-256 certificate digest starts with `01b4931766b03147`.

## What it does

- **Brew:** recipes for pour-over, immersion, OXO Rapid Brewer (soup), espresso, moka and cold brew.
  - It calculates from your coffee dose, your water or your target cup.
  - It scales every pour step to the new amounts.
  - The step timer shows an Android 16 Live Update notification.
- **Water:** concentrate or direct-salt recipes, using baking soda and Epsom salt. Targets include SCA, Barista Hustle #4, Melbourne, Rao/Perger, Holy Water or your own GH/KH, shown in ppm, °dH or gpg.
- **Grind:** each recipe's µm range is converted to clicks for 17 hand grinders (Comandante, 1Zpresso, KINGrinder, Timemore).
- **Sources:** recipes name their author and link a source where available; generic Dial starting points and experiments may have no source link. Values that have not been checked against a primary source are marked *unverified*.
- **Your recipes:** save tweaked copies and move them between devices as a JSON file.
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
