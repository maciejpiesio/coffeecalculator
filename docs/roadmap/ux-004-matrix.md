# UX-004: accessibility and device matrix

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Checked 2026-12-27 on branch `director/ux-a11y`.

## Method

The web app was checked in headless Chrome over CDP against `npm run preview` of this branch. No new dependencies were added.

- Script (not committed): `.director/runs/ux-a11y/audit.mjs`
- Screenshots: `.director/runs/ux-a11y/shots/<config>-<screen>.png`
- Raw results: `.director/runs/ux-a11y/results.json`

Each profile started fresh. The script seeded one journal entry from the recipe screen, then opened every screen and measured it in the page:

- page width against viewport width (horizontal scroll);
- every visible control smaller than 48 × 48 px (a label around an input counts as its hit area);
- controls with no accessible name, and images with no `alt`;
- leaf text cut by `overflow: hidden`;
- running transitions and animations;
- warning text: colour, weight and role.

Keyboard configurations also pressed Tab 40 times on each screen. At every stop the script recorded whether a focus ring showed and whether the element was on screen.

Screens and URLs:

| Screen | URL |
|---|---|
| home | `/` |
| recipe | `/recipe?id=v60-hoffmann-ultimate`; capacity warning: `/recipe?id=oxo-zuppa-lunga` |
| brew session | Start brewing on Ultimate V60 |
| onboarding | `/` with `onboarded: false` |
| journal | `/journal` (1 entry) |
| water | `/water`, concentrates and direct salts |
| settings | `/settings` and `/settings?s=general` |

Configurations:

| Config | Condition |
|---|---|
| `w360-pl-light` | 360 × 800, PL, light |
| `w412-pl-light` | 412 × 915, PL, light, keyboard |
| `w412-en-dark` | 412 × 915, EN, dark |
| `w1280-en-light` | 1280 × 800 desktop, EN, keyboard |
| `w412-pl-text200`, `w360-pl-text200` | default font size 32 px (200 %) via `Page.setFontSizes` |
| `w412-en-forced` | forced-colors active + prefers-contrast more, dark |
| `w412-pl-forcedlight` | forced-colors active, light |
| `w412-en-imperial` | imperial units |
| `w412-pl-motionon` | prefers-reduced-motion: no-preference (the other configs use reduce) |

Legend:

- **pass**: no problem found.
- **fixed**: failed before this branch. The fix is listed below.
- **fail**: still open. It is listed under follow-ups.
- **note**: passes, with a caveat.

## Web results

| Condition | Home | Recipe | Brew session | Onboarding | Journal | Water | Settings |
|---|---|---|---|---|---|---|---|
| 360 × 800 | pass | pass | pass | pass | pass | pass | pass |
| 412 × 915 | pass | pass | pass | pass | pass | pass | pass |
| 1280 × 800 | pass | pass | pass | pass | pass | pass | pass |
| 200 % text | fixed (F1, F6); note N1 | fixed (F2, F7, F8); note N2 | fixed (F3); note N2 | fixed (F8) | fixed (F1, F8, F9); note N3 | fixed (F4, F6, F7) | fixed (F1, F6) |
| Keyboard only | pass | pass | pass (focus stays in the dialog) | pass | pass | pass | pass |
| Reduced motion | pass | pass | pass | pass | pass | pass | pass |
| Forced colours / high contrast | fixed (F10) | fixed (F10) | pass | fixed (F10) | pass | fixed (F10) | fixed (F10) |
| Light / dark | pass | pass | pass (black brew role in both) | pass | pass | pass | pass |
| Long Polish strings | pass | pass; note N2 | pass; note N2 | pass | pass | pass | pass |
| Imperial units | pass | pass (oz, °F; capacity warning in oz) | pass | pass | pass | note N4 | pass |
| Colour-independent warnings | note N5 | pass | pass | pass | pass | fixed (F5) | pass |
| Touch targets ≥ 48 px | pass | note N6 | fixed (F3) | pass | pass | pass | pass |

Supporting results:

- **Keyboard:** every Tab stop on every screen showed a focus ring and was on screen. Order: logo, tabs, search, then content. The brew session is `role=dialog aria-modal`, and Tab cycles through Close, Pause and Next only. Only Tab reachability and focus visibility were checked. Enter, Space, Escape and the dial's own keys were not pressed.
- **Reduced motion:** with `reduce`, 0 elements had a running transition or animation on any screen. With `no-preference`, 2 to 17 had one. `app.css` sets the `--t-*` durations to 0 ms.
- **Forced colours:** headless Chrome renders forced colours. Before F10, the chosen segment (Coffee/Water/Cup, language, units, hardness) and the chosen water recipe looked like every other option. `prefers-contrast: more` has no rules of its own. In the forced dark/light renders nothing was low-contrast.
- **No unnamed controls and no `img` without `alt`** in any configuration.

## Fixes on this branch

Each fix is a separate commit.

| Id | Defect | Fix | Commit |
|---|---|---|---|
| F1 | 200 %: the bottom tab labels (`Ustawienia`) pushed the fixed bar and the page wider than the screen (doc 428–434 px at 412). | `grid-auto-columns: minmax(0, 1fr)`, one `minmax(0, 1fr)` track inside each tab, and labels cut with an ellipsis (`+layout.svelte`). | fd57a73, 47c09e2 |
| F2 | 200 %: the "unverified" note was a flex row (badge nowrap + text). The text ran off the screen (doc 471 px at 412). | Inline flow, so the text wraps under the badge (`recipe/+page.svelte`). At normal size the text now continues after the badge instead of hanging beside it. | c0a071d |
| F3 | 200 %: the long session title squeezed Close to 32–37 × 48 px. | `header .icon-btn { flex-shrink: 0 }` (`SessionView.svelte`). | c58c1b7 |
| F4 | Water recipe cards: the GH/KH line used `font-size: 14px`, so it ignored the user's text size. | `0.875rem` (`water/+page.svelte`). | 4aa910c |
| F5 | The water "below 0.1 g" warning appears dynamically but had no role, so screen readers did not announce it. The recipe warnings use `role=status`. | `role="status"` (`water/+page.svelte`). | 82e1f1e |
| F6 | 200 %: the GH/KH/volume inputs (7 em) and the concentrates / direct-salts segment widened the page (doc 428 px). | `.inputs` track `minmax(0, 1fr)`, input `max-width: 50%` (`water/+page.svelte`). | cc2e1c7 |
| F7 | 200 %: the recipe steps kept 56 px + 72 px columns, so the instruction broke one word per line and was cut at the right edge. | Below 16 em of width (only with large text on a phone): time and mass on one line, the instruction below at full width; text column `minmax(0, 1fr)` (`recipe/+page.svelte`). | 1dab477 |
| F8 | 200 % at 360: a heading word wider than the screen (`parzysz?`) scrolled the page sideways (doc 366 px). | `overflow-wrap: break-word` on `h1, h2, h3, p` (`app.css`). | 4528be0 |
| F9 | 200 %: journal row masses were cut (`30 g → 500…`). | Below 16 em the values wrap (`JournalList.svelte`). | b79e7ff |
| F10 | Forced colours: the chosen option (`aria-pressed`) and the current tab lost their only marker, a fill or a colour. | `@media (forced-colors: active)`: `Highlight` outline ring (not while the focus ring shows) and an underline (`app.css`). | 7e62286 |

After the fixes, the last full run (10 configs × 10 screens) found:

- no horizontal overflow;
- no non-inline control under 48 px;
- no unnamed control;
- no clipped text other than the intentional one-line ellipses in N1 and N2.

## Notes and follow-ups (not fixed here)

- **N1 (follow-up):** at 200 % the bottom tab labels are cut to `Par…`, `Dzi…`, `Ust…`. The accessible names are whole. Options are icon-only tabs at large text, or two-line labels. This is a design decision.
- **N2 (follow-up):** one-line ellipsis titles at 200 % and with long Polish names:
  - the recipe top bar method name (`OXO Rapid Br…`);
  - the session title (`Hario V60 · Ul…`). The recipe name is shown nowhere else on that screen.

  A two-line clamp for the session title would keep the recipe name.
- **N3 (follow-up):** at 200 % on 360 px, F8 breaks `Dziennik` as `Dzienni / k`. This is legible and no longer scrolls, but it is ugly. A smaller cap for `h1` at large text, or Polish hyphenation, needs a design call.
- **N4:** in imperial mode, water salt amounts and the "below 0.1 g" warning stay in grams. This looks intentional: the salts are weighed on a 0.01 g scale. The Water tab has no imperial litres either. Confirm with the owner.
- **N5 (follow-up):** outside forced colours, the current bottom tab differs only by red colour and a slightly heavier icon stroke; Brew also gets a filled icon. A non-colour marker for all tabs, such as a 2 px top bar, needs a design call.
  - The warnings themselves are colour-independent. The capacity warning is a sentence in weight 600 with `role=status`. The small-dose and invalid-input warnings are sentences. The unverified badge is a word.
- **N6:** the recipe source links are 20–43 px tall. They are inline links inside a sentence, which WCAG 2.5.8 exempts. The ratio input is 44 px tall, but its whole summary row is the label, so the hit area is the full-width row of 48 px or more.
- **Not checked on the web:**
  - a real screen reader (VoiceOver or NVDA: announcement order, live regions);
  - real Windows High Contrast themes (only Chrome's forced-colors emulation);
  - installed standalone mode and a real phone browser;
  - keyboard operation of the dial (arrows, Page Up/Down) and Escape in the session dialog;
  - tablets (768–1024 px, not in the brief's list).

## Android

There is no device or emulator run here, so everything below is **unverified (no device)** unless it is marked as provable from code.

| Condition | Result |
|---|---|
| Touch targets ≥ 48 dp | **Pass from code.** M3 `Button`/`IconButton`/`ToggleButton` enforce `minimumInteractiveComponentSize` (48 dp). The custom `clickable` rows use `heightIn(min = Swiss.hit)` (48 dp) or `Swiss.methodRow` (64 dp) (`Journal.kt:130`, `RecipeScreen.kt:403`, `Screens.kt:123/146/265/486`, `Onboarding.kt:176`). `Screens.kt:168` and `:206` rely on 12/16 dp vertical padding around text (≥ 48 dp at 1× text). `Changelog.kt:100` is the scrim; it is cleared from semantics on purpose. |
| 200 % text | **Partly from code.** The dose dial switches to the linear editor above 130 % (`DialControl.kt:119`). The brew clock floor scales with `fontScale` (`SessionScreen.kt:195`, `:314`). Layout at 200 % is unverified (no device). |
| 360 × 800, 412 × 915, tablets | unverified (no device) |
| TalkBack | unverified (no device). The code merges row semantics (`clearAndSetSemantics { contentDescription = … }` on gear rows), but the reading order was not heard. |
| Keyboard / D-pad | unverified (no device) |
| Reduced motion | unverified (no device). Compose animations follow the system animator scale; there is no app-level switch. |
| High contrast text | unverified (no device) |
| Light / dark, palettes | unverified (no device). The tokens mirror `app.css` (see CLAUDE.md). |
| Long Polish strings | unverified (no device) |
| Imperial units | unverified (no device). `Units.kt` mirrors `units.ts`, but no shared vector covers imperial formatting; only `brew-snapshot.json` mentions imperial. Follow-up: add unit-format vectors. |
| Colour-independent warnings | unverified (no device). The web copy and logic are shared (`capacityLimit`). |
