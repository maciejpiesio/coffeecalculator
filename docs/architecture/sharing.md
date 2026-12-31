# Sharing

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

## Sharing and Brew Passport (1.18.0)

- Spec `docs/superpowers/specs/2026-12-29-sharing.md`; vectors `share-link.json`, `share-import.json`, `share-card.json`, `share-passport.json` (web `lib/share.ts`, `lib/card.ts`; Android `domain/Share.kt`). Links are `https://coffee.piesio.cloud/s#1z.<base64url>` (deflate-raw) or `#1j.` (plain JSON): the payload lives only in the fragment, no server stores it. No QR codes.
- Import: read in a fixed order with size limits, normalise then validate, text only. A recipe equal to an own recipe is a duplicate (also with a ref). Save always writes `mine-<uuid>`, verified false; nothing is overwritten or auto-started; a brew link opens the Repeat preview.
- Android App Links: intent filter for `/s` (autoVerify); `web/static/.well-known/assetlinks.json` carries the release certificate SHA-256 (from `apksigner verify --print-certs` on a signed APK, no keystore password needed); Caddy serves `/.well-known/*` outside the SPA fallback.
- Brew cards: web SVG with embedded Inter rendered to PNG (retries until text has ink); Android Bitmap renderer. Private notes are off by default.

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
  - This is the public-catalog HTTP download. Android also uses the Wear OS Data Layer; the GitHub flavor additionally uses local-network ADB pairing/install and watch update transfers. None requires a Dial backend.
- Tests cover the shipped file, the filtering, and a round trip from the suggest link through the issue parser for every catalog recipe.
