# Provenance

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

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
