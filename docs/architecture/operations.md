# Operations

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

## Product page (landing/)

- https://dial.piesio.cloud/ is a static page: `landing/index.html`, `style.css`, `main.js`, `404.html`. No build step and no dependencies. Design: `docs/superpowers/specs/2026-12-22-landing-design.md`.
- Both languages are in the markup, side by side: `<span lang="pl">…</span><span lang="en">…</span>`. CSS hides the one that does not match `<html lang>`, which the head script sets before paint (stored choice in `dial.site.lang`, else the first of `navigator.languages` that is pl or en; EN without JS). Strings in attributes (alt, aria-label, title, meta description) are switched in `main.js`.
- Theme: System / Light / Dark (`dial.site.theme`, `data-theme` on `<html>`). The colour tokens are copied from `web/src/app.css` (Swiss palette only); keep them in sync by hand.
- Screenshots: `node scripts/landing-shots.mjs` captures them from the live web app into `landing/assets/shots/<screen>-<lang>-<theme>.webp` (needs Chrome and `cwebp`). `main.js` loads only the variant shown. Recapture after a visible UI change.
- `node scripts/landing-check.mjs` checks the pl/en pairs, ids, anchors, assets and alt texts; `deploy.sh` runs it.
- Catalogue numbers are written by hand and checked by `node scripts/catalog-counts.mjs --check`, including verification states and conversion coverage. Update the copy when the catalogue changes.
- Served by the same `coffee` container: `deploy/Caddyfile` has a host-matched `http://dial.piesio.cloud` block (own 404, no SPA fallback) next to the app's `:80`. DNS: A `dial` → 179.67.213.209 in the `piesio.cloud` zone.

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
- Only when the owner authorizes a release (the closure task itself authorizes no push, release, upload or deploy):
  1. Bump `dialVersionCode` and `dialVersionName` in `android/gradle.properties` (shared by `:app` and `:wear`), and add the version's entry at the top of `shared/data/changelog.json` (`items` as `{en, pl}`, user-facing wording, not commit subjects). `ChangelogTest` fails without it.
  2. Commit and push.
  3. Run `scripts/release.sh`. It tests, builds the `github` flavor, verifies the signature of the phone APK and of the bundled watch APK, and runs `gh release create v<version>` with `dial-<version>.apk`.
  4. Google Play: `scripts/play-bundle.sh` builds the signed `play` bundles (`dist/play/dial-<v>.aab`, `dial-wear-<v>.aab`) and prints their versionCodes; upload both in Play Console. Play needs a distinct versionCode per bundle: phone `dialVersionCode`, watch `dialVersionCode + 1000000` (play flavor only; github keeps `dialVersionCode` for both, the watch auto-update compares them). Play App Signing uses the same `dial-release.jks` key (uploaded with PEPK), so GitHub and Play installs update each other. Listing copy: `docs/play/listing.md`; policy answers: `docs/play/console-answers.md`; privacy policy: `landing/privacy/` (https://dial.piesio.cloud/privacy/).
- R8: `app/proguard-rules.pro` keeps `RoomDatabase` subclasses. Without that rule, WorkManager (pulled in by Glance) crashes the release build at startup.
  - Test every release build on a device. Unit tests do not catch R8 problems.

## CI/CD

- `.github/workflows/ci.yml` runs on push, pull requests and manual dispatch at this HEAD (the old main-only push restriction no longer applies):
  - **web:** tests (including schema/catalog/parity/migration fixtures), svelte-check, build with `BASE_PATH=/<repo>`, plus a separate Chromium Playwright e2e job.
  - **android:** app/wear lint in both flavors, unit tests, debug and release (R8, unsigned without local keys) builds, Play bundles, and a separate API 36 emulator job running `:app:connectedGithubDebugAndroidTest`.
  - Landing/count checks remain explicit local/deploy checks, not a standalone CI step.
- On `main`, the `pages` job deploys `web/build` to GitHub Pages at https://maciejpiesio.github.io/coffeecalculator/. Its dependencies are `web`, `android` and `android-ui`; the separate `e2e` job is not currently a dependency of `pages`. The repo is public and Pages uses the "GitHub Actions" source.
- Android releases are still made locally with `scripts/release.sh`. CI has no signing key. Moving releases into CI would mean storing the keystore as repo secrets.

## Deploy (web → Hostinger VPS, secondary)

Recorded deployment configuration (not a fresh DNS or availability check): the app URL is https://coffee.piesio.cloud/ (A record `coffee` → 179.67.213.209 in the Hostinger DNS zone of `piesio.cloud`; the apex points at Hostinger web hosting, not the VPS). The older https://coffee.179-67-213-209.sslip.io/ still works. Let's Encrypt issues both certificates automatically.

Only for an authorized deploy, run `scripts/deploy.sh`. It builds, tests, uploads the app and the product page (`landing/`), wires the proxy for both domains and checks both.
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
