# Recipe source audit register

`recipe-audit.json` records, for each of the 58 catalog recipes, which source was read, what it confirms, and what Dial changed. It is not bundled with the apps. `web/src/lib/catalog-audit.test.ts` checks it against `shared/data/methods.json` offline (RECIPE-003, RECIPE-007).

## Method

1. Audit (2026-12-28, runs `c-rec1` to `c-rec4` in `.director/runs/`):
   - Videos: auto captions and descriptions were downloaded with `yt-dlp --skip-download` and read as text. Nobody watched the videos, so text shown only on screen was not seen. Every claim cites a caption timestamp (`m:ss`) or the video description.
   - Pages: fetched with curl or a fetch agent and saved as text.
   - Source priority: creator, manufacturer, championship record, scientific paper, credible secondary source, Dial adaptation. An aggregator alone never verifies a recipe.
2. Applying the audit (run `c-recdata`):
   - Each proposed change was applied only after its quoted line was found in a saved transcript or page.
   - Pages read through a fetch agent during the audit were fetched again into `.director/runs/c-recdata/evidence/`. That folder also holds `titles.txt` with the video titles.
   - Where the audit offered a choice, the more conservative option was taken.
   - Changes that were not applied give their reason in `status`.
3. Rule for `verified: true`:
   - Dose, water, temperature and pour targets come from the source that was read.
   - Grind µm and the timer positions of visual cues may be Dial estimates. They are listed under `unconfirmed`.
   - `verification: verified-core` identifies a source-checked core with documented Dial adjustments (for example temperature, a scaled default dose or dilution); `verified` stays false. Substantial reinterpretations stay `adapted`; Sprover is `experimental`. Grind and timer estimates are documented under `unconfirmed`.

## Fields (one object per recipe, in catalog order)

| field | meaning |
|---|---|
| `id` | catalog recipe id |
| `auditedAt`, `auditor` | date and role (agent run that audited and applied it) |
| `verification`, `verified`, `source`, `scalingPolicy` | copies of the catalog values. The test requires them to be equal |
| `primarySource` | `{author, title, url, type, accessed, evidence}`. `evidence` lists timestamps and short quotes, or starts with `NOT ACCESSED` |
| `additionalSources` | other sources read, in the same shape. Aggregators and distributors go here or in `primarySource` with a matching `type` |
| `evidenceFiles` | run folder that holds the transcripts and pages |
| `confirmed` | values the source states, field by field |
| `unconfirmed` | Dial values that no source read states |
| `adaptations` | `{field, dial, source, reason}` for each deliberate difference |
| `discrepancies` | differences found during the audit (some were fixed, see `changes`) |
| `equipmentLimits`, `scalingPolicy` | RECIPE-005 input: `fully-scalable`, `range`, `fixed-dose`, `equipment-limited`, `concentrate-dilution`, `yield-based`, `cold-brew`, `experimental` |
| `decision`, `proposedVerification` | the audit’s verdict and proposed state; the RECIPE-004 decisions are applied in `verification` |
| `changes` | `{path, to, evidence, status}`. `status` is `applied…`, `not applied: <reason>` or `no change…` |
| `textIssues` | `{lang, path, issue, status}` for PL/EN copy (RECIPE-006) |
| `recheck` | the c-recdata re-fetch that confirmed a page the audit read through a fetch agent |

Quotes are cut to about 20 words and every value to about 60 words. The register keeps URLs, timestamps and short quotes, never long copied prose.

## What the test enforces

- One entry per catalog recipe, in catalog order, and no orphans.
- `verification`, `verified`, `scalingPolicy` and `source` are equal to the data.
- `verified: true` only with `primary` and a `primarySource` that has a URL and evidence not marked `NOT ACCESSED`.
- Every catalog `source.url` is empty, a YouTube search URL, or listed in the entry's `primarySource` or `additionalSources`.
- Generic recipes use the author `Dial · Ogólny / generic`.
- Every change and text issue has a status, and `not applied` names its reason.

The test does not read `adaptations` or `unconfirmed`. `node scripts/audit-sync.mjs` checks the numbers they quote for top-level recipe fields (dose, water, tempC, timeSec, bypass, ice, maxWater, minDose, maxDose) against `methods.json`; step values and free text are reviewed by hand. On 2026-12-30 both lists were brought in line with the data after c-recdata and c-kasuya (final review F6).

When a recipe's source or verification changes, update both files in the same commit.

## Open owner decisions (not applied)

- Kasuya 4:6: resolved by c-kasuya (`45a91f9`). `kasuya()` offers 1, 2 or 3 last pours and removes the dripper at 3:30 on both sides; the 1- and 2-pour timings keep a 45 s grid that the source does not state.
- Different AeroPress grind: the source states 1200 micron particle size and about 800 µm burr travel, while Dial's convention is burr travel. The data keeps 1100–1300.
- `maxDose` for SOUP and AeroPress Zuppa, and `minDose` for 2 and Through: no source figure.
- RECIPE-004/005 applied: neutral verification badges (unconfirmed source keeps the accent), per-recipe scaling policies and advisory context on both clients. Unknown verification values read as `unverified`; community keeps its marker. Times never scale; capacity and range context never block Start or Save.
- The OXO manual, Rao's own allongé text, the Origami PDF and Melitta: not read.
