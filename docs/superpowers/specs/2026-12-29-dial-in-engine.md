# Dial-in engine: one explainable change per brew (1.17.0)

Status: this is the contract for web and Android. This change adds only this spec, the schemas (new `recommendation.schema.json` revision 1, `journal.schema.json` revision 9) and the shared vectors. Client code is the next task.

Program: `.director/runs/roadmap/program.md` section 8 (ENGINE-001 … ENGINE-008). It extends the 1.12.2 engine (`docs/superpowers/specs/2026-12-26-beans-insight.md`, `insight.ts` / `Insight.kt`); it does not replace it. Science review: `.director/runs/taste-review/findings.md` (sources S1–S9 in its section 2, rule table R1–R13 in section 7).

## Decisions

Lead:
- Deterministic local rules only: no AI, no cloud, no network. The same journal gives the same recommendation on both clients.
- Recommendations stay optional. The app works without them; nothing is applied without a tap.
- A recommendation with no supporting data says so (`ask`, `confidence` null, "Bez zmiany / No change yet").
- Units and grind notation come from the Grinder Lab model (`grindLabel`, `parseSetting`, `umPerStep` / `points`).
- The 1.12.2 limits stay: temperature 70–100 °C and steps 0–100 °C, the grinder range, the ratio policy ranges and `maxWater` (rule 10).

After the science review (lead note, 2026-12-29):
1. The rule table R1–R13 is adopted: strength first; own paths for astringent, flat and uneven flow; levers per method family. This deliberately changes existing `next-change.json` and `change-policy.json` expectations; every changed case is listed below and in the file (`since`, `was`, `why`).
2. Grind notch in µm: with a µm model the notch is a target change converted with `umPerStep`, at least 1 step; notation-only grinders keep 1 step.
3. New taste tags `hollow`, `heavy`, `acidity` (pleasant acidity), `sweet`, `clean`; positives never trigger a change; the existing tags keep their ids and meaning for old entries.
4. Espresso temperature is not a lever in 1.17.0 (no machine capability is modelled).
5. New levers: steep time (immersion, hybrid, cold brew), ice and bypass grams (brews with a snapshot dilution), each with bounds and vectors.
6. Temperature is the weakest lever: only as the grind-limit fallback (R12) and by rule 8.

## What changes for existing data

- `nextChange(entry, history, recipe)` keeps its signature and becomes `{kind, delta, reason, rating?}` of `recommend(entry, history, recipe, null)`. Its vectors stay in `next-change.json`: 69 of 95 cases keep their expectation; the 26 below change deliberately.
- `ratioPolicy` keeps its ranges; its step becomes relative (R3). 24 of 61 `change-policy.json` cases change: v60-kasuya-46 1→0.9, april-generic 1→0.9, aeropress-hoffmann 1→1.1, aeropress-wendelboe 1→0.9, switch-kasuya-hybrid 1→0.8, siphon-generic 1→0.9, phin-traditional 0.5→0.3, oxo-soup-hedrick 0.5→0.2, oxo-zuppa-lunga 1→0.6, oxo-soup-hoffmann 0.5→0.3, oxo-cold-concentrate 0.5→0.2, v60-hedrick-two 1→0.9, aeropress-hedrick-zuppa 1→0.6, aeropress-gagne 1→0.9, aeropress-wendelboe-strong 0.5→0.3, v60-mugen-kasuya 1→0.7, v60-osmotic 1→0.9, v60-winton 1→0.9, aeropress-adler 0.5→0.4, aeropress-hoffmann-espresso 0.5→0.3, orea-wide 1→1.2, april-obata 1→0.9, no recipe: band edge 10 1→0.6, no recipe: band below 10 0.5→0.6.
- `repeat-temp.json`, `suggestion-outcome.json`, `journal-compare.json` and `repeat-grind.json` do not change. `suggestionOutcome` gains the levers steep, bypass and ice (new cases in `recommendation-status.json`).
- Removed reasons: `sourSlow`, `sourSlowHot`, `bitterFast`, `bitterFastCool` are no longer produced (R6). Their copy stays, so a stored `suggestion.reason` still reads.

| next-change.json case | 1.12.2 | 1.17.0 |
|---|---|---|
| mixed | none 0 mixed | none 0 uneven |
| sour slow | temp 2 sourSlow | none 0 uneven |
| sour slow at 99 | grind -1 sourSlowHot | none 0 flat |
| bitter slow | grind 1 bitterSlow | grind 1 astringent |
| bitter fast | temp -2 bitterFast | none 0 uneven |
| fast boundary -15 | grind -1 sourFast | grind -1 sour |
| switch temp to grind | grind -1 switchLever | none 0 uneven |
| best: temp suggestion unchanged | temp 2 sourSlow | none 0 uneven |
| limit: sour slow at 98 gives 100 | temp 2 sourSlow | none 0 uneven |
| limit: sour slow at 100 | grind -1 sourSlowHot | none 0 uneven |
| limit: sour slow without temperature | grind -1 sourSlowHot | none 0 uneven |
| limit: sour slow cold brew has no temp lever | grind -1 sourSlowHot | grind -1 sour |
| limit: step tempC 99 blocks +2 | grind -1 sourSlowHot | none 0 uneven |
| limit: step tempC 1 blocks -2 (lower bound) | grind 1 bitterFastCool | none 0 uneven |
| limit: step tempC 98 allows +2 | temp 2 sourSlow | none 0 uneven |
| limit: step shift uses the applied temp minus the recipe temp | temp 2 sourSlow | none 0 uneven |
| limit: bitter fast at 72 gives 70 | temp -2 bitterFast | none 0 uneven |
| limit: bitter fast at 70 | grind 1 bitterFastCool | none 0 uneven |
| limit: bitter fast cold brew | grind 1 bitterFastCool | ratio 1 bitterRatio |
| limit: sour slow at 100 on the finest click | none 0 atLimit | none 0 uneven |
| limit: bitter fast at 70 on the coarsest Ode setting | none 0 atLimit | none 0 uneven |
| recorded temp suggestion partly applied: no switch | temp 2 sourSlow | none 0 uneven |
| recorded temp suggestion applied switches to grind | grind -1 switchLever | none 0 uneven |
| switch temp to grind blocked at the finest click | temp 2 sourSlow | none 0 uneven |
| ratio: phin half step | ratio -0.5 weak | ratio -0.3 weak |
| ratio: V60 below the range moves back | ratio 1 strong | ratio 0.6 strong |

Reasons: `uneven` R6 (percolation sour + slow, bitter + fast, sour + bitter: uneven flow, temperature does not fix it); `flat` R11 (flat is not under-extraction); `astringent` R7; "fast boundary −15" the threshold is now max(15 s, 10 % of the plan) = 18 s; cold brew R10 (no time signal; bitter goes to the ratio); the two ratio cases R3 (relative notch).

## ENGINE-001: the recommendation record

`shared/schema/recommendation.schema.json` (revision 1). One record per source entry, `id` = `rec-` + the source entry id.

| Field | Meaning |
|---|---|
| `version`, `id`, `from` | Shape version 1; record id; source entry id |
| `engine` | Dial-in rules version `DIAL_IN` = 2 (1.12.2 counts as 1). Provenance; a stored record is never recomputed because of it |
| `rule` | The knowledge-base rule that decided (`dial-in-rules.json`) |
| `kind`, `delta`, `reason` | Proposed parameter (`none keep grind temp ratio steep bypass ice revert`), its change, the reason code |
| `previous`, `proposed` | The source value and the value after the change: `{step, text}` for grind (step null for free text, proposed then null), °C, ratio, `timeSec`, grams |
| `revertTo`, `rating` | For `revert` (and `best`): the brew it relies on and its rating |
| `ask` | One more observation: `taste time rating repeat flow`, or null |
| `confidence`, `basis` | `high medium low` / `evidence heuristic personal`; both null for `none` |
| `observations` | Supporting facts (below); never a causal claim |
| `constraints` | Every lever considered and rejected, with `notAdjustable` (no such lever), `equipment` (temperature below 50 °C), `noValue`, `range`, `capacity`, `tried` |
| `equipment` | method, strategy, grinderId, grinderInstanceId, calibrationRev |
| `inputs` | The source's rating, taste, tasteDetail, actualSec the record was computed from |
| `events` | User actions, append-only: `accepted` (Brew with this), `dismissed` |

ENGINE-001's "localized explanation" is not stored: the copy is generated from `reason`, `observations` and `rule` (ENGINE-007), so it follows the app language. Status and outcome are derived, never stored (Status below).

Storage (journal revision 9): a record is computed on demand and stored only when the user acts on it, as `JournalEntry.recommendation` of the **source** entry. Accept and dismiss append an event and never change the entry's brew values. The follow-up brew keeps writing the 1.12.2 `suggestion` (kind, delta, reason, from) for grind, temp and ratio; steep, bypass, ice and revert are not written there, because a revision 8 reader refuses an unknown `suggestion.kind`; their outcome uses the later-entry path. `mergeJournal` keeps the existing entry on an id clash, so a dismissal made on another device is not merged (as with a rating edit).

## ENGINE-002: strategies

`strategyFor(method, bypass, ice)` (vectors `dial-in-strategy.json`). `bypass`, `ice`: grams in `entry.brewSnapshot.recipe`, null without a snapshot (the catalog recipe never supplies them).

| Strategy | Methods | Levers | Time signal |
|---|---|---|---|
| pourOver | v60, kalita, chemex, origami, orea, april, melitta, phin | grind, temp, ratio | drawdown, max(15 s, 10 %) |
| immersion | frenchpress, siphon | grind, temp, ratio, steep | none (the chosen steep) |
| hybrid | clever, switch | grind, temp, ratio, steep | drawdown, max(15 s, 10 %) |
| aeropress | aeropress | grind, temp, ratio, steep | none |
| oxo | oxo | grind, temp, ratio | total, max(15 s, 10 %) |
| espresso | espresso | grind, ratio (yield) | shot ±5 s, a note only |
| moka | moka | grind | none |
| coldBrew | coldbrew | grind, ratio, steep | none |
| iced | iced | grind, temp (ratio not adjustable) | drawdown, max(15 s, 10 %) |
| unknown | any other id | grind, temp | total, max(15 s, 10 %) |

- The strength lever is `bypass` when the snapshot has bypass > 0, else `ice` when it has ice > 0, else `ratio` when the method has a ratio policy. Espresso keeps the ratio and never takes a dilution lever.
- The temperature lever needs `tempC` ≥ 50 °C, as in 1.12.2 (below: constraint `equipment`). Espresso, moka and cold brew have none: constraint `notAdjustable`, the code for every lever a strategy lacks.
- Espresso logic (yield rules, 15 µm notch, shot note) applies only to `espresso`, and the other strategies' rules never apply to it (vectors "immersion never takes the espresso yield rule", "espresso never takes a dilution lever").
- phin joins pour-over for the rules (gravity percolation) and keeps the immersion ratio row.

## ENGINE-003: taste model

`tasteModel(taste, tasteDetail)` (vectors `taste-model.json`).
- `taste` keeps the 1.12.2 enum and meaning. The new tags live in `tasteDetail` (`hollow heavy sweet clean acidity`), so an entry with them still loads in a revision 8 reader (it drops the field; it would refuse an unknown `taste` value).
- Defects: sour, flat, bitter, astringent, weak, strong, hollow, heavy. Positives: balanced, sweet, clean, acidity. Unknown and repeated tags are ignored.
- `extraction` comes from sour and bitter only (under, over, mixed, none). Flat and astringent are not extraction directions (R7, R11): acidity does not always mean under-extraction, and bitterness does not always mean over-extraction (roast, strength, water).
- `strength`: strong (strong or heavy), weak, mixed, none. Strength is read before extraction (R3).
- The form offers `acidity` and `sour` as exclusive chips; both together (an import) give `none / mixedAcidity`.

| Tag | PL | EN |
|---|---|---|
| `sour` | zbyt kwaśny | too acidic |
| `flat` | płaski | flat |
| `bitter` | zbyt gorzki | too bitter |
| `astringent` | cierpki | astringent |
| `weak` | zbyt słaby | too weak |
| `strong` | zbyt mocny | too strong |
| `hollow` | pusty | hollow |
| `heavy` | zbyt ciężki | too heavy |
| `balanced` | zrównoważony | balanced |
| `sweet` | słodki | sweet |
| `clean` | czysty | clean |
| `acidity` | z przyjemną kwasowością | pleasant acidity |

## ENGINE-004: context

Vectors `dial-in-context.json`.
- **Time** (`timeSignal`): `actualSec − timeSec`; slow when ≥ max(minSec, fraction × timeSec), fast when ≤ the negative; unknown when either is missing (rule 7); none for strategies without a signal. Only strategies whose time decides use it (R6, R4 "sourFast", R5 "bitterSlow"); espresso shows the shot time as an observation only. Drawdown is not recorded separately: for percolation the difference of the total time is the drawdown difference.
- **Roast** (bean `roast`): light or dark is an observation and lowers confidence for a sour (light) or bitter (dark) reason; dark roast also sends bitter to the strength lever first (R5).
- **Bean age** (`beanAge`): whole UTC days from `roastedOn`; ≤ 3 days `fresh`, ≥ 42 days `old` (lowers confidence; old + flat gives `flatBean`).
- **Water** (`waterSnapshot.result.kh`): KH > 40 ppm is an observation; with flat it gives `flatWater`. A different water profile or revision makes two brews not comparable.
- **Filter type** is not recorded in 1.17.0; no rule uses it and nothing infers it.
- **Previous changes**: same coffee only (both entries carry the same `beanId`, same `recipeId`, brewed earlier), as in 1.12.2.
- **Comparable** (`comparable(a, b)`): the differing significant parameters in the order recipe, bean, grinder, grind, tempC, ratio (0.1), dose (0.1), water. Learning uses a pair only when at most one differs; time, rating and taste are outcomes.
- No weak correlation becomes a cause: an observation only lowers confidence or adds a hint, except the rules listed in the knowledge base.

## ENGINE-005: decision order

`recommend(entry, history, recipe, context)` → record (vectors `dial-in-decision.json`, 86 cases, full records). `context.bean` = the bean with `entry.beanId` (or null). One change at most; `revert` is the only multi-parameter result and restores a brew that was really made.

1. R1: no defect and no positive → `none / noTaste`, ask taste.
2. R2: positives only → `keep / balanced` (balanced present) or `keep / positive`. sour with acidity → `none / mixedAcidity`, ask repeat.
3. R3 strength first: weak with strong or heavy → `none / mixed`, ask repeat. strong or heavy → strength +notch (`strong`); weak with no sour, bitter or astringent → strength −notch (`weak`). Dilution levers use `weakBypass`, `strongBypass`, `weakIce`, `strongIce` (R9). No strength lever and an extraction tag present → go on with the extraction rules; otherwise `notAdjustable` or `atLimit`.
4. R7 astringent: percolation, espresso, moka and a hybrid with a slow drawdown → grind +notch (`astringent`), never a temperature. Elsewhere, without sour or bitter → `keep / astringentBean`; with them the next rules decide.
5. R6: where time decides, sour + slow, bitter + fast or sour + bitter → `none / uneven`, ask flow. Elsewhere sour + bitter → `none / mixed`, ask repeat.
6. Sour: percolation grind −notch (`sourFast` when fast, else `sour`); immersion, aeropress, hybrid steep +30 s (`sourSteep`), else grind −notch; cold brew steep +1 h while the plan is under 7 h (25 200 s), at or past it `none / atEquilibrium`, without steps grind −notch; espresso yield +0.2 (`sourYield`); moka `none / notModelled`.
7. Bitter: percolation with a dark roast strength +notch (`bitterDark`), else grind +notch (`bitterSlow` when slow, else `bitter`); oxo and hybrid strength +notch (`bitterRatio`), else grind +notch; immersion and aeropress steep −30 s (`bitterSteep`), else strength +notch, else grind +notch; cold brew strength +notch; espresso yield −0.2 (`bitterYield`); moka grind +notch.
8. R11: flat alone → `flatWater` (KH > 40), `flatBean` (≥ 42 days), else `flat`, ask repeat; hollow alone → `unclear`, ask repeat.
9. Limits (rule 10, L10): each candidate is checked; the first valid one wins and every rejected one is a constraint. A rejected grind notch (except astringent) tries the paired temperature (finer ↔ +2, coarser ↔ −2, `grindLimit`, R12). Nothing left: `atLimit` when a range or capacity rejected it, else `notAdjustable`.
10. Rule 9 best (H9) and rule 8 switchLever (H8) as in 1.12.2; the switched grind change is ±notch. Rule 8's "shown" for an entry without `suggestion` is `recommend(source, [], recipe)`.
11. L1–L3 learning (ENGINE-006).
12. Confidence, basis, observations, ask (below).

### Notch sizes and lever bounds

Grind notch targets (review: filter ~30–50 µm, espresso ~10–20 µm, heuristic): 40 µm for pourOver, hybrid, oxo, iced, unknown, immersion, aeropress, moka and coldBrew; 15 µm for espresso. Steps = max(1, round half-up(target / µm per step)), so the C40 (30 µm) keeps 1 click, the K6 (16 µm) takes 3 (2.5 rounds up), the JE-Plus (12.5 µm) 3, the Ode Gen 2 (29.5 µm) 1, and every grinder takes 1 for espresso except those with 10 µm per step or less (2 steps).

| Lever | Notch | Valid when (else a constraint) | Apply path ("Powtórz z tą zmianą") |
|---|---|---|---|
| grind | max(1, round half-up(40 µm / umPerStep)); 15 µm for espresso; points: mean slope of the table; 1 without a µm model, for free text or an unknown grinder | unrecognised grind: always (a hint); else 0 ≤ step + delta ≤ maxStep | prefill `repeatGrind(entry, delta)` (unchanged) |
| temp | ±2 °C | 1.12.2 rule 10 | `repeatTemps` (unchanged) |
| ratio | max(0.1, Math.round(ratio × 0.6) / 10); espresso 0.2 | 1.12.2 rule 10 (policy range, `maxWater` via `replanSnapshot`) | as 1.12.2 |
| steep | ±30 s; cold brew +3600 s | needs steps (snapshot recipe, else recipe) with a last pour; every step after the last pour shifted by delta stays after it; plan ≤ 1200 s (immersion, hybrid, aeropress) or ≤ 86 400 s (cold) | `timeSec` += delta, and every step with `at` > the last pour's `at` (the end marker included) moves by delta |
| bypass, ice | ±max(1, round half-up(10 % of the grams)) | grams + delta ≥ 0; (water + bypass + ice + delta) / dose ≤ the method's policy maximum (20, OXO 12) | snapshot recipe grams += delta; the cup is recomputed (`brewCup`); water and steps unchanged |
| revert | — | a higher-rated brew of this coffee exists | Repeat of that entry (its `brewSnapshot`, else legacy Repeat) |

`maxWater` stays a warning for typed values and only limits suggestions on extraction water (CLAUDE.md, memory "maxwater-warns-only"); bypass and ice are outside the brewer, so R9 does not use it.

## ENGINE-006: learning from outcomes

- **H8 / H9** stay as in 1.12.2 (`suggestionOutcome`; a missing rating is never a failure).
- **L1 guard.** For a result grind, temp, ratio, steep, bypass or ice (not `best`): the target value (current + delta) is blocked when a same-coffee earlier entry has it, is comparable with the entry except for this lever, both are rated, and it rated lower (`tried`) or equal with the opposite extraction defect (`oscillation`, e.g. 20 sour ↔ 19 bitter at 3/5). Then the switched lever (grind ↔ temp pairs of rule 8) if valid and not blocked itself, reason `tried` / `oscillation`; else L2.
- **L2 revert.** The highest-rated earlier same-coffee brew of the recipe with a rating above the entry's (newest on a tie) → `revert`, `revertTo`, `rating`. Its action is "Wróć do tego parzenia / Brew that again".
- **L3.** Nothing left → `none / explored`, ask repeat.
- Pairs with two or more differing parameters never count (`comparable`); unrated entries never block; entries without a bean have no history (1.12.2).

### Confidence and basis

- `none` → null. `best`, `revert` → high. `switchLever`, `tried`, `oscillation`, `keep` (except `astringentBean`) → medium. Evidence reasons (`weak strong sour sourFast sourSteep bitterSteep astringent`) → medium. Every other reason → low.
- One level lower (never below low) when any holds: light roast with `sour sourFast sourSteep sourYield`; dark roast with `bitter bitterSlow bitterRatio bitterSteep bitterYield`; bean age fresh or old; a grind change on free text or without a grind.
- `basis`: personal for `best switchLever tried oscillation revert`; evidence for the evidence reasons; heuristic otherwise; null for `none`.

### Observations and ask

- Order: taste defects, taste positives, time (strategies with a signal), rating, water (KH > 40 ppm), roast (light, dark), age (fresh, old), then history (`best`, `switchLever`, `tried`, `oscillation`, `revert` with the entry id and its rating), then equipment (`grindText`, `noGrind`) for a grind change without a recognised setting.
- `ask`: set by the rule (taste, repeat, flow); else `time` when the time decides, is unknown and R4 or R5 decided; else `rating` for a change when the entry has no rating; else null.

### Status (ENGINE-001)

`recommendationStatus(record, entries)` (vectors `recommendation-status.json`), in this order:
1. The source's rating, taste, tasteDetail or actualSec differ from `record.inputs` (empty list = null = absent) → `superseded` (a fresh record is computed).
2. Last event `dismissed` → `dismissed`.
3. Follow-up = the earliest entry whose `suggestion.from` is the source id, else (source with a beanId) the earliest later entry of the same recipe and bean. `none`, `keep`, `revert` with a follow-up → `superseded`. No follow-up → `accepted` with an accepted event, else `proposed`.
4. `suggestionOutcome(follow-up, source, {kind, delta})` (steep: `timeSec` difference; bypass, ice: snapshot grams, unknown without both snapshots): applied → `improved` / `unchanged` / `worsened`, or `applied` while unrated; partial or mixed → `inconclusive`; ignored → `ignored`; unknown → `superseded`. `outcome` = `{applied, result, entry}`.

## ENGINE-007: result format and copy

`recommendationText(record, lang, units)` and `recommendationActions(record, recipeExists)` (vectors `dial-in-copy.json`, PL and EN, which also hold the full tables).

- Card: **title** "Spróbuj 19 klików / Try 19 clicks" (temperature "Spróbuj 98 °C", ratio "Spróbuj 1:15.7", steep "Parz 30 s dłużej: 10:30 / Steep 30 s longer: 10:30", bypass "Spróbuj 108 g wody do rozcieńczenia / Try 108 g of bypass water", ice "Spróbuj 180 g lodu / Try 180 g of ice", keep "Powtórz bez zmian / Repeat unchanged", revert "Wróć do najlepszego parzenia (4/5) / Go back to your best brew (4/5)", none "Bez zmiany / No change yet", noTaste "Dodaj smak / Add taste"); **previous** "Wcześniej 20 klików / Previously 20 clicks"; **reason** (table); **keep** "Pozostałe parametry bez zmian. / Keep the remaining parameters unchanged." for a one-lever change, "Przywraca wszystkie ustawienia tamtego parzenia. / Restores every setting of that brew." for revert; **positives** "Zachowaj: słodycz / Keep: sweetness" when positive tags came with the defect; **ask** (table).
- Grind titles use the label of `proposed.step` and the grinder unit (dial "Spróbuj 4.1 na tarczy"); a hint without a setting says "Zmiel o 1 klik drobniej / Grind 1 click finer" ("krok / step" for grinders without the click unit).
- Explain: `confidence` ("Pewność: średnia / Confidence: medium"), `basis` ("Oparte na badaniach / Backed by research", "Reguła heurystyczna / Heuristic rule", "Z Twoich parzeń / From your brews") and one line per observation ("Smak: zbyt kwaśny", "Czas: 20 s krócej niż plan", "Ocena: 3/5" …), plus the rule's rationale from the knowledge base.
- Actions, in order: Brew with this ("Powtórz z tą zmianą / Brew again with this change"; revert: "Wróć do tego parzenia / Brew that again") for a change or revert while the recipe exists; Repeat unchanged ("Powtórz bez zmian / Repeat unchanged") while the recipe exists, not for noTaste; Edit manually ("Zmień ręcznie / Edit manually"); Explain ("Dlaczego? / Explain") when there are observations; Dismiss ("Odrzuć / Dismiss").
- Brew with this appends `accepted` and opens the restored brew with the change applied (apply paths above); Dismiss appends `dismissed` and hides the card until the inputs change; Edit manually opens the restored brew unchanged.
- Imperial units format temperatures with `fmtTemp` (the delta stays 2 °C internally); vectors are metric.

| Reason | PL | EN |
|---|---|---|
| `sour` | Ostatnie parzenie było zbyt kwaśne. | Your last brew tasted too acidic. |
| `sourFast` | Ostatnie parzenie skończyło się wcześnie i było zbyt kwaśne. | Your last brew finished early and tasted too acidic. |
| `sourSteep` | Ostatnie parzenie było zbyt kwaśne; dłuższe parzenie więcej ekstrahuje. | Your last brew tasted too acidic; a longer steep extracts more. |
| `sourYield` | Espresso było zbyt kwaśne; dłuższa wydajność zwykle pomaga bardziej niż drobniejsze mielenie. | The shot tasted too acidic; a longer yield usually helps more than a finer grind. |
| `bitter` | Ostatnie parzenie było zbyt gorzkie. | Your last brew tasted too bitter. |
| `bitterSlow` | Ostatnie parzenie trwało dłużej niż plan i było zbyt gorzkie. | Your last brew ran longer than planned and tasted too bitter. |
| `bitterDark` | Przy ciemnym paleniu goryczka częściej wynika z mocy niż z mielenia. | With a dark roast, bitterness is more often strength than grind. |
| `bitterRatio` | Ostatnie parzenie było zbyt gorzkie; więcej wody obniża moc. | Your last brew tasted too bitter; more water lowers the strength. |
| `bitterSteep` | Ostatnie parzenie było zbyt gorzkie; krótsze parzenie mniej ekstrahuje. | Your last brew tasted too bitter; a shorter steep extracts less. |
| `bitterYield` | Espresso było zbyt gorzkie; spróbuj krótszej wydajności. | The shot tasted too bitter; try a shorter yield. |
| `weak` | Ostatnie parzenie było zbyt słabe. | Your last brew tasted too weak. |
| `strong` | Ostatnie parzenie było zbyt mocne. | Your last brew tasted too strong. |
| `astringent` | Cierpkość to zwykle drobne frakcje lub kanały, nie za długie parzenie. | Astringency usually comes from fines or channeling, not from brewing too long. |
| `astringentBean` | Przy zaparzaniu cierpkość rzadko wynika z parzenia; sprawdź palenie lub ziarno. | In immersion, astringency rarely comes from brewing; look at the roast or the bean. |
| `uneven` | Ten smak przy tym czasie wskazuje raczej na nierówny przepływ niż na jedno ustawienie. | This taste with this time points to uneven flow rather than one setting. |
| `mixed` | Sygnały smaku są sprzeczne. | The taste signals contradict each other. |
| `mixedAcidity` | Zaznaczono naraz zbyt kwaśny smak i przyjemną kwasowość. | Both too acidic and pleasant acidity were tagged. |
| `flat` | Płaski smak ma kilka przyczyn: wodę, wiek kawy albo moc. | A flat cup has several causes: water, bean age or strength. |
| `flatWater` | Płaski smak przy wysokiej zasadowości wody: spróbuj wody o niższym KH. | A flat cup with high-alkalinity water: try water with a lower KH. |
| `flatBean` | Płaski smak przy kawie starszej niż 6 tygodni: mielenie tego nie naprawi. | A flat cup from coffee older than 6 weeks: the grind will not fix it. |
| `unclear` | Ten opis smaku nie wskazuje jednej zmiany. | This taste does not point to one change. |
| `balanced` | Ostatnie parzenie było zrównoważone. | Your last brew was balanced. |
| `positive` | Ostatnie parzenie smakowało dobrze. | Your last brew tasted good. |
| `grindLimit` | Młynek jest na skraju zakresu, więc zostaje temperatura. | The grinder is at the end of its range, so the temperature is left. |
| `atLimit` | Ta zmiana wyszłaby poza bezpieczny zakres; zostaw ustawienia albo zmień je ręcznie. | This change would leave the safe range; keep the settings or change them by hand. |
| `notAdjustable` | W tej metodzie moc zmienia się dawką lub rozcieńczeniem, nie proporcją. | In this method strength comes from the dose or dilution, not the ratio. |
| `notModelled` | W kawiarce kwaśność zależy od ognia i wody na starcie; Dial tego nie modeluje. | In a moka pot sourness depends on the heat and the starting water; Dial does not model them. |
| `atEquilibrium` | Po 7 godzinach dłuższe parzenie cold brew już nic nie zmienia. | After 7 hours, a longer cold brew steep changes nothing. |
| `best` | Wróć do ustawienia z najlepszego parzenia tej kawy. | Go back to the setting of your best brew of this coffee. |
| `switchLever` | Ta sama zmiana już nie pomogła, więc tym razem inny parametr. | The same change did not help before, so a different setting this time. |
| `tried` | To ustawienie było już gorsze, więc tym razem inny parametr. | That setting was worse before, so a different setting this time. |
| `oscillation` | Powrót do tamtego ustawienia dawał odwrotny problem, więc tym razem inny parametr. | Going back gave the opposite problem, so a different setting this time. |
| `revert` | Poprzednie zmiany tej kawy nie poprawiły wyniku. | Earlier changes to this coffee did not improve the result. |
| `explored` | Proste zmiany tej kawy są wyczerpane. | The simple changes for this coffee are used up. |
| `weakBypass` | Ostatnie parzenie było zbyt słabe. | Your last brew tasted too weak. |
| `strongBypass` | Ostatnie parzenie było zbyt mocne. | Your last brew tasted too strong. |
| `weakIce` | Ostatnie parzenie było zbyt słabe. | Your last brew tasted too weak. |
| `strongIce` | Ostatnie parzenie było zbyt mocne. | Your last brew tasted too strong. |

| Ask | PL | EN |
|---|---|---|
| `taste` | Zaznacz smak, żeby dostać podpowiedź. | Tag the taste to get a suggestion. |
| `time` | Następnym razem zmierz czas parzenia. | Next time, time the brew. |
| `rating` | Oceń to parzenie, żeby Dial wiedział, czy zmiana pomogła. | Rate this brew so Dial can tell whether the change helped. |
| `repeat` | Zaparz jeszcze raz bez zmian i zaznacz smak. | Brew once more unchanged and tag the taste. |
| `flow` | Następnym razem sprawdź, czy złoże jest płaskie i czy woda spływa równo. | Next time, check that the bed is flat and the water drains evenly. |

## ENGINE-008: knowledge base

`shared/test-vectors/dial-in-rules.json`: every rule a record may cite (R1–R12, H8, H9, L10, L1–L3, C1, C2, N1), each with scope, change, rationale, basis (evidence names the read sources S1–S9), exceptions, bounds, review state and the vectors that test it. Tests (client task): every `dial-in-decision.json` case's `rule` is listed; every listed vector exists. Conflicting feedback, unknown equipment, missing ratings, missing beans and unsupported adjustments each have decision cases (mixed, uneven, mixedAcidity; unknown method and grinder, no grind; missing rating; missing bean; espresso at the limit, moka strong, iced without a snapshot).

## Vectors

| File | Function |
|---|---|
| `dial-in-strategy.json` | `strategyFor` |
| `taste-model.json` | `tasteModel` |
| `dial-in-context.json` | `timeSignal`, `beanAge`, `comparable`, `grindNotch`, `observations` |
| `dial-in-decision.json` | `recommend` (and `nextChange` = its change) |
| `recommendation-status.json` | `recommendationStatus`, `suggestionOutcome` for steep, bypass, ice |
| `dial-in-copy.json` | `recommendationText`, `recommendationActions` |
| `dial-in-rules.json` | knowledge base |
| `next-change.json`, `change-policy.json` | 1.12.2 files, 1.17.0 changes marked `since` |

Numbers compare within 1e-9; strings, enums and lists exactly. Rounding is half-up (`Math.round`, never Kotlin `round()`).

## Compatibility

- **FILE_VERSION stays 1.** `tasteDetail` and `recommendation` are optional; a revision 8 reader drops them and strips them on re-export (the entry survives, the tags and the record are lost through an older client).
- Readers of revision 9 refuse an entry whose supplied `recommendation` is malformed (counted as rejected on import); absent or null is valid.
- `ContractsTest` (Android `JournalEntry`) fails until the model has `tasteDetail` and `recommendation`.

## Not in 1.17.0

- Espresso machine capability (temperature lever), moka heat, dose (basket) for moka, filter type, a measured drawdown separate from the total time.
- A personal coefficient from an instance calibration for the notch: the client passes the model's `umPerStep`; using `grinderInstanceId` / `calibrationRev` points is a later change.
- Rating-noise thresholds for rule 8 (review section 8 and 9: experiments for the owner).
