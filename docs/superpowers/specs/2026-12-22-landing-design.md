# Dial: product page at dial.piesio.cloud

## Context
Dial has no product page: only the README on GitHub and the app itself at coffee.piesio.cloud. The user wants a page that explains what Dial is, gives clear download instructions, matches the app's design (Swiss Precision), looks spectacular on both phone and desktop, and has a dark-mode switch that follows the system by default. Hosting: the Hostinger VPS, domain `dial.piesio.cloud`. The user authorised the deploy and the DNS change without further questions, after a Codex review.

User decisions:
- Language: PL + EN with a switch (default taken from the browser).
- "Wow" through scroll animations: big type, sections that slide in, a red arc that "dials in" with progress. No interactive calculator.
- Three download paths: Obtainium, APK, web (PWA, coffee.piesio.cloud).
- Static HTML/CSS/JS, no build step (rejected: a separate SvelteKit project, or a route in web/ because of the PWA precache).

## Design

### Files (new)
```
landing/
  index.html        # both languages in the markup: <span lang="pl">/<span lang="en">, CSS hides the inactive one
  style.css         # tokens copied from web/src/app.css (Swiss palette only), type scale, 12-column grid
  main.js           # theme (system/light/dark), language, scroll reveals, fallback for scroll-driven animations
  assets/
    inter-latin(-ext)-wght-normal.woff2   # from web/node_modules/@fontsource-variable/inter/files
    mark.svg, icon.svg, og.png (= docs/brand/hero.png)
    shots/<screen>-<pl|en>-<light|dark>.webp
```
- An inline script in `<head>` sets `data-theme` and `data-lang` on `<html>` before paint (no flash). Stored in localStorage `dial.site.theme`, `dial.site.lang`. With no stored choice: theme = system (`color-scheme: light dark` + `light-dark()`), language = `navigator.languages` (pl* → pl, otherwise en).
- Theme switch: 3 states, System / Light / Dark (an icon button with `aria-label`; the same convention as Settings → Appearance in the app). Language switch: PL | EN segment.
- No JS: the page works fully, in the system theme, in EN (the default `data-lang="en"` in the markup). `<title>`/meta description change with the language through JS; SEO EN plus `og:` with hero.png.

### Sections (top to bottom)
1. **Bar** (sticky, 56 px): mark + "Dial", PL/EN, theme, "Pobierz / Get it" button (anchor `#get`).
2. **Hero**: the ring from the logo (SVG) on the right/top; on load the arc sweeps in to one third and the dial turns −40° → 0° in 1000 ms (like the splash). Headline "Kawa, odmierzona. / Coffee, measured." at 72–120 px (clamp), lead text, two CTAs: "Pobierz na Androida" (red, filled) and "Otwórz w przeglądarce" (outlined, ink). Below, a 2 px rule and the three labels BREW RATIOS · DIY WATER · GRIND CLICKS.
3. **Three chapters on scroll** (Brew, Water, Grind): on desktop a sticky phone with a screenshot on the left and text that scrolls on the right; the red arc around the phone grows with progress (1/3 → 2/3 → full), the screenshot swaps per chapter. On mobile: plain stacked sections, the screenshot slides in. Each chapter has one huge number (e.g. "22 g → 80 g", "60/23 ppm", "13–17 clicks") and 3 short facts.
4. **Brew timer**: the session screen (black), Live Update notification, the watch (Wear OS). One screenshot plus a list.
5. **Principles**: grid with 2 px rules: no account, no ads or tracking, offline, sources and an "unverified" badge, PL/EN + metric/imperial, open source GPL-3.0.
6. **Get it (`#get`)**: three numbered paths in columns (desktop) / one under another (mobile):
   - Obtainium (recommended, automatic updates): badge + 3 steps.
   - APK: link to `releases/latest`, "allow installing from unknown sources", requirement Android 16+, the signature digest `01b4931766b03147…` for checking.
   - Web: coffee.piesio.cloud, "Add to home screen" (iPhone/desktop too).
7. **Footer**: GitHub, Releases, licence, author, copy of the brand line.

### Animations
- CSS `animation-timeline: view()` / `scroll()` where supported (Chrome/Edge, Safari 26); fallback: `IntersectionObserver` adds `.in` (fade + translate 24 px, 200 ms, motion tokens from app.css).
- Arc progress: `stroke-dashoffset` driven by `scroll()` on the chapter container; fallback JS (rAF on scroll, passive).
- `prefers-reduced-motion: reduce` → no motion; everything visible right away.
- No shadows, gradients or rounded cards (Swiss rules); the phone frame is a 2 px ink outline with a radius only for the shape of the phone itself.

### Screenshots
Fresh from the live web app (coffee.piesio.cloud) in headless Chrome at 412×915 @3x (DPR), in 4 variants (pl/en × light/dark): home, recipe `oxo-soup-hedrick`, water, brew session. Converted to WebP (~1080 px wide), `loading="lazy"` beyond the hero, `width/height` set (no CLS). Variant choice: CSS by `data-lang` and theme (both `<img>` in the DOM, the inactive one `display:none`; lazy so it does not download). Script in `scripts/landing-shots.mjs` (Chrome DevTools Protocol via the installed Chrome; localStorage `cc.settings` for language/theme).

### Deploy
- One container `coffee` (caddy) serves both sites: `deploy/Caddyfile` gets the block `http://dial.piesio.cloud { root * /landing; file_server; … }` next to the existing `:80`; `compose.yaml` mounts `./landing:/landing:ro`.
- `scripts/deploy.sh`: rsync `landing/` → `~/coffee/landing/`; the nod-Caddyfile block for `dial.piesio.cloud { reverse_proxy coffee:80 }` is added the same way as for `DOMAIN` (in place, validation, rollback) — loop over the list of domains.
- DNS: A record `dial` → 179.67.213.209 in the `piesio.cloud` zone (Hostinger MCP after `authenticate`; if that fails, I ask the user to add it in hPanel).
- Let's Encrypt issued automatically by nod's Caddy after the DNS change.

### Docs
README: link "dial.piesio.cloud" in "Get it". CLAUDE.md: a short `landing/` section (static, both languages in the markup, tokens copied from app.css, deploy via deploy.sh).

## Changes after Codex's review (they override the sections above where they disagree)
- **Hero with a real screen**: a phone with the screenshot of the `SOUP shot` recipe next to the headline (desktop: 7/5 columns; mobile: headline → CTA → phone below). The ring from the logo encircles the phone and sweeps in on load. "Android 16+" under the CTA.
- **Order**: Hero → Brew → Timer → Water → Grind → Principles → Get it → Footer. Numbers with a label: "22 g kawy → 80 g wody / coffee → brewing water", "Comandante C40: 13–17 kliknięć / clicks".
- **Mobile**: headline `clamp(2.75rem, 11vw, 7.5rem)`, bar of flexible height, 48 px targets, `scroll-margin-top` for anchors; sticky chapters only `@media (min-width: 960px) and (min-height: 720px)`, otherwise stacked. Test PL at 200 % text.
- **Colours**: `--button` (#E10600, white text) separate from `--accent` (lighter in dark); `mark-light.svg` in dark, `mark.svg` in light (via the theme).
- **Screenshots without overdownloading**: one `<img>` per slot; JS sets `src` from `data-src-{lang}-{theme}` after the variant is chosen and when the system theme changes (`matchMedia(...).addEventListener('change')`); `<noscript>` with `<picture>` + `prefers-color-scheme` (EN). Timer: web brew-screen screenshot labelled "ekran parzenia"; Live Update and Wear OS only as text, unless the phone is reachable over ADB (then a real `adb exec-out screencap` of the notification; with no device I don't fake it).
- **Get it, beginner journey**:
  - Obtainium: 1) install Obtainium (link to its releases/F-Droid), 2) tap "Dodaj Dial w Obtainium" (the deep link from the README), 3) Install. "Sprawdza aktualizacje i powiadamia / checks for updates and notifies".
  - APK: 1) open the latest release, in Assets download `dial-<version>.apk`, 2) open the downloaded file, 3) when Android asks, allow "Zezwalaj z tego źródła / Allow from this source" for the browser, go back, 4) Install.
  - Web: open coffee.piesio.cloud → "Add to home screen" (Android/iPhone/desktop).
  - `<details>` "Szczegóły techniczne / Technical details": the full SHA-256 certificate digest (from `release.sh`/apksigner, read during implementation), signer `CN=Dial`, minSdk 36.
- **Language/theme**: `<html lang>` + `data-lang`; first supported language from `navigator.languages` in order; aria-label/alt/theme state translated; switches hidden without JS (`html:not(.js)`); localStorage in try/catch with value validation, language and theme set independently; System mode follows live OS changes; the theme switch shows its state as visible text (System/Jasny/Ciemny), not just an icon. Unique ids (one id per element, the language spans inside).
- **Animations**: content visible by default; enhancement under `@supports (animation-timeline: view())` with a named `view-timeline` per chapter and explicit `animation-range`; fallback: static arc + IntersectionObserver switching the chapter (no continuous JS progress). Reduced motion: no sweep, reveals, arc or smooth scroll.
- **Deploy (replaces the description above)**:
  - `deploy/Caddyfile`: block `http://dial.piesio.cloud { root * /landing; file_server; handle_errors 404 → its own 404 }`, so no SPA fallback for the landing; `:80` unchanged.
  - `scripts/deploy.sh`: rsync `landing/` → `~/coffee/landing/`. The coffee container is **recreated** (`docker compose up -d --force-recreate`) only when the hash of `Caddyfile`/`compose.yaml` changes; before that `caddy validate` of the candidate config in a temporary `caddy:2-alpine` container. Content: rsync with no restart (as now).
  - nod: `DOMAINS="${DOMAINS:-coffee.piesio.cloud dial.piesio.cloud}"` (the old `DOMAIN` still works as one domain); one backup, append all missing blocks in place, one validate, one reload, rollback in place. Inode recovery stays.
  - Checks after deploy: `dial.piesio.cloud` contains a landing marker (`<meta name="dial-site">`), `coffee.piesio.cloud/` and `/recipe?id=...` work, `/sw.js` 200, `dial.piesio.cloud/nope.png` → 404. Every domain checked before success.

## Order of work (about 3–4 h)
1. Branch `feat/landing`; this design → `docs/superpowers/specs/2026-12-22-landing-design.md`.
2. Screenshots (`scripts/landing-shots.mjs`) → `landing/assets/shots/`.
3. `landing/` (HTML, CSS, JS) + `scripts/landing-check.mjs`.
4. Local checks (Verification 1–3), fixes.
5. Codex review → fixes.
6. Caddyfile/compose/deploy.sh, DNS, deploy, production checks.
7. README + CLAUDE.md, commit, push, PR (no merge).

## Verification
1. `node scripts/landing-check.mjs` (small assert-based self-check): every `lang="pl"` element has an `en` sibling in the same parent, every image exists, links do not point to missing anchors.
2. Headless Chrome: 320×568, 412×915, 768×1024, 1440×900 × light/dark × PL/EN; screenshots reviewed by eye; console with no errors; reduced-motion; no JS; blocked localStorage; 200 % text (PL); keyboard (Tab through the bar and CTAs); network: only one screenshot variant per slot. Safari/Firefox: not available headless here, they remain the user's check.
3. APK install path: I check the links (release asset exists); the actual install on a phone is left to the user.
4. Codex review of the whole diff → fix everything → `deploy.sh` (no question to the user, as agreed).
5. DNS: A `dial` → 179.67.213.209 (Hostinger MCP); wait for `dig +short dial.piesio.cloud`.
6. After deploy: `curl -I https://dial.piesio.cloud` (200, valid cert), `curl -I https://coffee.piesio.cloud` (the app still works), page check in headless Chrome against the production URL.
