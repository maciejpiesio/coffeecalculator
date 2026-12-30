# Google Play listing: Dial

Catalogue counts (2026-12-30; generated from `shared/data`, checked by `node scripts/catalog-counts.mjs --check`): 58 recipes, 18 brew methods, 34 grinders, 24 converting models, 10 notation-only models, 5 water recipes. Verification states: 20 primary recipes, 8 verified-core recipes, 6 secondary recipes, 8 adapted recipes, 13 generic recipes, 1 experimental recipe, 2 unverified recipes.

Paste into Play Console → Grow → Store presence → Main store listing. English (en-US) is the default language; add Polish (pl-PL) as a translation.

Rules this copy follows:
- Every claim is something the `play` flavor has at 1.21.0 (versionCode 38, the version at the closure HEAD; not yet released or uploaded). Checked against the code, the play manifests and `shared/data/changelog.json` on 2026-12-30; the 1.20.0 pass was 2026-12-28. Nothing from the roadmap.
- The play build has no watch sideloading: the watch app comes from Google Play on the watch (`src/play/.../WatchInstall.kt`, string `watch_play`). Do not mention GitHub, Obtainium, wireless debugging or APK installs in Play text.
- No claim that Dial "is on Google Play" or about Play availability: the text must stay true on the day it is pasted, before review.
- Not every recipe is verified: at 1.21.0 the catalogue has 20 primary recipes, 8 verified-core recipes, 6 secondary recipes, 8 adapted recipes, 13 generic recipes, 1 experimental recipe and 2 unverified recipes (`methods.json` `verification`). Not every grinder converts microns: 24 of 34 do, 10 are notation-only. The copy says both.
- Wear OS: Google's packaging guide lists "no mention of Wear OS in the listing" as a rejection reason, so the full description keeps a Wear OS section. Never write "Android Wear" (Wear OS app quality, WO-G2). The watch app has no tile or complication, so none is named.
- No comparisons with other apps, no "best", "#1", "free download" or emoji (Play metadata policy).
- Counts (58 recipes, 18 methods, 34 grinders of which 24 with µm, 5 water recipes) are written by hand, like on the landing page. Recheck them with `node scripts/catalog-counts.mjs --check` when the catalogue changes (2026-12-30: 58 / 18 / 34 / 5).
- Limits (Play Console Help, read 2026-12-28, see `checklist.md` sources): title 30, short description 80, full description 4000. Release notes: 500 characters per language is the Console field limit; none of the help pages read states it, so the Console's counter decides. Counts at 1.21.0 are in the table below; recount after any edit with the one-liner under it.

Character counts at 1.21.0 (2026-12-30, Unicode code points, as Play counts them):

| Field | Limit | en-US | pl-PL |
|---|---|---|---|
| App name | 30 | 26 | 27 |
| Short description | 80 | 80 | 78 |
| Full description | 4000 | 3950 | 3990 |
| Release notes 1.20.0 | 500 | 398 | 376 |

Recount from the repo root:

```
node -e 's=require("fs").readFileSync("docs/play/listing.md","utf8");g=(a,b)=>{i=s.indexOf(a)+a.length;return s.slice(i,s.indexOf(b,i)).trim()};L=t=>[...t].length;console.log({title:[L("Dial: Coffee Brewing Timer"),L("Dial: parzenie kawy i timer")],short:[...s.matchAll(/^\*\*(?:en-US|pl-PL)\*\* \(\d+\): (.*)$/gm)].map(m=>L(m[1])),full:[L(g("### en-US\n","### pl-PL")),L(g("### pl-PL\n","## 4."))],notes:[L(g("**en-US**:\n","**pl-PL**:")),L(g("**pl-PL**:\n","## 7."))]})'
```

## 1. App name (30)

**Chosen (owner, 2026-12-27): A** — en-US "Dial: Coffee Brewing Timer", pl-PL "Dial: parzenie kawy i timer". B and C are kept below for reference.

| # | en-US | pl-PL | Why |
|---|---|---|---|
| A (recommended) | Dial: Coffee Brewing Timer (26) | Dial: parzenie kawy i timer (27) | "coffee", "brewing" and "timer" are the plainest words for what people search; the timer is the daily feature. |
| B | Dial: Coffee Ratio & Journal (28) | Dial: proporcje kawy, dziennik (30) | Leads with the calculator and the journal, the two features with no hardware needed. |
| C | Dial: coffee, measured (22) | Dial: kawa, odmierzona (22) | The brand line. Reads well but carries one search word ("coffee"). |

## 2. Short description (80)

**en-US** (80): Pour-over and AeroPress recipes scaled to your dose, a step timer and a journal.

**pl-PL** (78): Przepisy na drip i AeroPress na Twoją dawkę, timer kroków i dziennik parzenia.

## 3. Full description (4000)

### en-US

Dial guides you through a brew, remembers what worked and suggests one change for the next cup. It works with the grinder you own and tells you how to make brewing water.

Precise guidance
• 58 recipes for 18 brew methods: V60, Chemex, Kalita, AeroPress, OXO Rapid Brewer, French press, moka pot, siphon, phin, cold brew, espresso and more
• Set the coffee, the water or the cup on the dial; the rest follows the recipe's ratio, and every pour scales with it
• Brew screen: every step in one list with its time and water, the current step kept in view, and a progress bar with the time left
• Start runs a 3-second countdown, so the phone is down before the first pour; you can turn it off
• After the last step the clock keeps counting until you tap Drawdown done, so the journal gets the real brew time
• A sound and a vibration at each step, each with its own switch
• The brew keeps running when you leave the app, with a Live Update notification on the lock screen too

Remember what worked
• When a brew ends, the journal form is already open: rating, taste, grind and a note
• The entry keeps the exact settings the brew started with: dose, ratio, grinder, grind, water, temperature, steps and time
• Your coffees: roaster, origin, process, roast date, price and a package photo, all optional
• Optional stock: each saved brew takes its dose from the bag; see what is left
• "Brew again" repeats a brew with its starting settings, two taps from home; older entries without a brew record are rebuilt from today's recipe, with a notice

Improve your next cup
• From the taste you pick and the measured time, Dial suggests one change: strength first, then extraction, with your method's levers (grind, ratio, steep time, ice or bypass)
• A change the journal shows did not help (only it changed, both brews rated) is not suggested again; Dial can take you back to your best brew, and Explain shows the rule
• Compare the last brew with your best, or any two brews

Statistics
• Brews, coffee used, estimated spending and trends for rating, grind, time and temperature over 7, 30 or 90 days, a year or all time; every insight shows how many brews it is based on

Your own grinder
• 34 grinders in their own notation: clicks, numbered dials, rotations or stepless: Comandante, 1Zpresso, KINGrinder, Timemore, Fellow and more
• For 24 of them, a grind size in microns becomes a setting, with its confidence; the rest show settings only
• Your own grinders with names, burrs and calibration, and your best range from at least three rated brews

Design your brewing water
• The "two bottles" method with Epsom salt and baking soda, plus calcium chloride and potassium bicarbonate, one bottle per salt
• 5 water recipes (Holy Water, SCA, Barista Hustle #4, Melbourne, Rao/Perger) or your own GH and KH, saved as profiles
• Start from distilled, RO, filtered or bottled water, blend two waters, and see when a target needs dilution

Share
• Send a recipe or a brew as a link: everything is in the link itself, no account and no server
• The other person sees a preview first and saves only if they choose
• Brew cards: an image of your brew; private notes stay off unless you turn them on

Honest sources
• Recipes by known authors name the author and link the source
• Each recipe shows how its numbers were checked; not every recipe is verified

Wear OS
• The current step and a buzz on your wrist, and pause from the watch
• Needs Dial on the phone; the watch app is installed from Google Play on the watch

Private by design
• Recipes, journal, coffees, photos and settings stay on your device
• No account, no ads, no analytics; works offline
• Export to a file and import on another device or in the web version; CSV exports
• Optional community recipes: a public file downloaded at most once a day, only if you turn it on

Polish and English, metric and imperial units, light and dark theme with optional palettes. Free and open source (GPL-3.0).

### pl-PL

Dial prowadzi przez parzenie, zapamiętuje, co zadziałało, i podpowiada jedną zmianę na następną filiżankę. Działa z młynkiem, który masz, i mówi, jak zrobić wodę do kawy.

Dokładne prowadzenie
• 58 przepisów dla 18 metod: V60, Chemex, Kalita, AeroPress, OXO Rapid Brewer, french press, kawiarka, syfon, phin, cold brew, espresso i inne
• Ustaw na pokrętle kawę, wodę albo napój; reszta wynika z proporcji przepisu, a każde nalewanie skaluje się razem z nią
• Ekran parzenia: wszystkie kroki na jednej liście z czasem i wodą, bieżący krok zawsze widoczny i pasek postępu z pozostałym czasem
• Start odlicza 3 sekundy, żeby odłożyć telefon przed pierwszym nalewaniem; odliczanie można wyłączyć
• Po ostatnim kroku czas leci dalej, aż dotkniesz „Woda przeszła”, więc dziennik dostaje prawdziwy czas parzenia
• Dźwięk i wibracja na każdym kroku, każde z osobnym przełącznikiem
• Parzenie trwa po wyjściu z aplikacji, z powiadomieniem Live Update także na ekranie blokady

Zapamiętaj, co zadziałało
• Po parzeniu formularz dziennika jest już otwarty: ocena, smak, mielenie i notatka
• Wpis zachowuje ustawienia, z którymi zaczęło się parzenie: dawkę, proporcję, młynek, mielenie, wodę, temperaturę, kroki i czas
• Twoje kawy: palarnia, pochodzenie, obróbka, data palenia, cena i zdjęcie opakowania, wszystko opcjonalne
• Opcjonalny zapas: zapisane parzenie odejmuje dawkę z paczki; widzisz, ile zostało
• „Powtórz” zaczyna parzenie z tymi samymi ustawieniami, dwa dotknięcia od ekranu głównego; starsze wpisy bez zapisu parzenia są odtwarzane z bieżącego przepisu, z informacją

Popraw następną filiżankę
• Ze smaku i zmierzonego czasu Dial proponuje jedną zmianę: najpierw moc, potem ekstrakcja, parametrami Twojej metody (mielenie, proporcja, czas, lód, bypass)
• Zmiany, która według dziennika nie pomogła (zmieniła się tylko ona, oba parzenia mają ocenę), Dial nie powtarza; potrafi wrócić do najlepszego parzenia, a „Wyjaśnij” pokazuje regułę
• Porównaj ostatnie parzenie z najlepszym albo dowolne dwa

Statystyki
• Parzenia, zużyta kawa, szacowane wydatki i trendy oceny, mielenia, czasu i temperatury za 7, 30 lub 90 dni, rok albo cały czas; każdy wniosek podaje, na ilu parzeniach się opiera

Twój młynek
• 34 młynki w ich własnym zapisie (kliknięcia, tarcze, obroty, regulacja bezstopniowa): Comandante, 1Zpresso, KINGrinder, Timemore, Fellow i inne
• Dla 24 z nich grubość w mikronach zamienia się na ustawienie, z podaną pewnością; pozostałe pokazują same ustawienia
• Własne młynki z nazwą, żarnami i kalibracją; najlepszy zakres z co najmniej trzech ocenionych parzeń

Zaprojektuj wodę do kawy
• Metoda „dwóch butelek” z solą Epsom i sodą oczyszczoną, a także chlorkiem wapnia i wodorowęglanem potasu, jedna butelka na sól
• 5 receptur wody (Holy Water, SCA, Barista Hustle #4, Melbourne, Rao/Perger) albo własne GH i KH zapisane jako profile
• Zacznij od wody destylowanej, RO, filtrowanej albo butelkowanej, zmieszaj dwie wody i zobacz, kiedy cel wymaga rozcieńczenia

Udostępnianie
• Wyślij przepis lub parzenie jako link: wszystko jest w linku, bez konta i serwera
• Odbiorca najpierw widzi podgląd i zapisuje tylko, jeśli chce
• Karty parzenia: obraz parzenia; prywatne notatki tylko, gdy je włączysz

Uczciwe źródła
• Przepisy znanych autorów podają autora i link do źródła
• Każdy przepis pokazuje, jak sprawdzono jego liczby; nie każdy jest zweryfikowany

Wear OS
• Bieżący krok i wibracja na nadgarstku, pauza z zegarka
• Wymaga Dial na telefonie; aplikację na zegarek zainstalujesz z Google Play na zegarku

Prywatność od początku
• Przepisy, dziennik, kawy, zdjęcia i ustawienia zostają na Twoim urządzeniu
• Bez konta, reklam i analityki; działa offline
• Eksport do pliku i import na innym urządzeniu albo w przeglądarce; eksport CSV
• Opcjonalne przepisy społeczności: publiczny plik pobierany najwyżej raz dziennie, tylko gdy je włączysz

Polski i angielski, jednostki metryczne i imperialne, jasny i ciemny motyw z opcjonalnymi paletami. Darmowy i otwarty (GPL-3.0).

## 4. Screenshot captions

What to capture, with which data, and how: `screenshots.md`. Captions are optional taglines (Google: only if necessary, at most 20 % of the image, no calls to action); they go above the screen in the feature graphic style (Inter 800, ink on white, one red word), never inside the app UI. Do not add numbers the screen does not show.

| # | Screen to capture | en-US caption | pl-PL caption |
|---|---|---|---|
| 1 | Recipe: SOUP shot or Ultimate V60, dose dial | Any recipe, your dose | Każdy przepis na Twoją dawkę |
| 2 | Brew tab: My gear and methods | 58 recipes, 18 brew methods | 58 przepisów, 18 metod |
| 3 | Brew screen (1.20.0): ring, progress bar and the step list, Bloom done, pour 2 current | Every step in view | Każdy krok na oku |
| 4 | Journal form after a brew: rating and taste | Remember what worked | Zapamiętaj, co zadziałało |
| 5 | Journal entry with "Next time" suggestion | One change for the next cup | Jedna zmiana na następną filiżankę |
| 6 | Recipe details: grind range in clicks for the chosen grinder | Microns into clicks | Mikrony na kliknięcia |
| 7 | Water: Holy Water, grams of each concentrate | Brewing water, on purpose | Woda do kawy, jaką chcesz |
| 8 | Settings → General (no account, modules) | No account. No ads. No tracking. | Bez konta, reklam i śledzenia |

Wear OS: 1:1, at least 384×384, interface only (no frame, mask, caption or background). No captions.

## 5. Feature graphic (1024×500)

Concept: the same system as `landing/assets/og.png`, recomposed for 1024×500.
- Background ink `#0A0A0A`; a 2 px white rule 48 px from the top.
- Left: the Dial ring (white track, red `#E10600` arc at one third, centre knob), about 260 px.
- Right of the ring: "Dial" in Inter 800 and the line "Coffee, measured." / "Kawa, odmierzona." in grey.
- Bottom label row, uppercase, letter-spaced: GUIDED BREWING · JOURNAL · GRIND · WATER (pl: PARZENIE · DZIENNIK · MIELENIE · WODA), red dots between.
- No device frame, no screenshot, no badge or price text; keep the ring and the words inside the centre 80 % (Play may crop the edges).
- Source to start from: `docs/brand/hero.png` and `docs/brand/mark.svg`.

Made (2026-12-30): `docs/play/media/feature-graphic-en.png` and `feature-graphic-pl.png`, 1024×500, 24-bit RGB PNG without alpha. Re-render with `node scripts/play-feature-graphic.mjs` (Playwright Chromium from `web/node_modules`, the landing Inter woff2); the script fails if anything but the background leaves the centre 80 % or if the PNG has alpha.

## 6. Release notes (500)

From the version's entry in `shared/data/changelog.json`, shortened to fit. They describe the app, not the store, so they stay true on the first Play upload and on GitHub. Use the notes of the version you upload; a later version gets its own notes, written the same way. Counts are characters including line breaks.

### 1.21.0 (en-US 450, pl-PL 480)

**en-US**:
Every recipe now shows how its numbers were checked. Rao's V60, the Turbo shot and the 4:6 method now follow their sources.
• New V60 recipe: Lance Hedrick's One and Done.
• Favourite recipes come first in each method's list.
• On Android, Dial's sounds also play in vibrate mode, at media volume.
• Next-brew suggestions and comparisons use what each brew recorded.
• Fixes: large text, TalkBack, Wear OS, water, grinders, imports and long journals.

**pl-PL**:
Każdy przepis pokazuje teraz, jak sprawdzono jego liczby. V60 Rao, Turbo shot i metoda 4:6 trzymają się teraz swoich źródeł.
• Nowy przepis na V60: One and Done Lance'a Hedricka.
• Ulubione przepisy są na górze listy każdej metody.
• Na Androidzie dźwięki Dial grają też w trybie wibracji, z głośnością multimediów.
• Podpowiedzi i porównania parzeń opierają się na tym, co zapisało każde parzenie.
• Poprawki: duży tekst, TalkBack, Wear OS, woda, młynki, import i długi dziennik.

### 1.20.0 (en-US 398, pl-PL 376)

**en-US**:
New brew screen: every step in one list with its time and water, the current step kept in view, and a progress bar with the time left.
• Start runs a 3-second countdown so you can put the phone down. Turn it off in Settings, General.
• After the last step the clock keeps counting until you tap Drawdown done, so the journal gets the real brew time. A forgotten brew ends 30 minutes after the plan.

**pl-PL**:
Nowy ekran parzenia: wszystkie kroki na jednej liście z czasem i wodą, bieżący krok zawsze widoczny i pasek postępu z pozostałym czasem.
• Start odlicza 3 sekundy, żeby odłożyć telefon. Wyłączysz to w Ustawieniach, Ogólne.
• Po ostatnim kroku czas leci dalej, aż dotkniesz Woda przeszła, więc dziennik dostaje prawdziwy czas. Zapomniane parzenie kończy się 30 minut po planie.

## 7. Privacy explanation

For the listing's last paragraph, the Data safety form ("No data collected or shared", see `console-answers.md`) and questions from testers.

**en-US**: Dial has no account, no ads and no analytics. Your recipes, journal, coffees, package photos, water profiles, grinders and settings are stored only on your device; Dial never uploads them, and statistics are computed there. Its only internet request is the community recipes download, when you turn it on: a public file, and nothing about you is sent. Share links carry the recipe after the # in the address, which no server receives, and links and brew cards leave your device only when you share them yourself. The Wear OS app receives the current brew step from your phone through Google Play services. Export and CSV files are written only where you choose. Full policy: https://dial.piesio.cloud/privacy/

**pl-PL**: Dial nie ma konta, reklam ani analityki. Twoje przepisy, dziennik, kawy, zdjęcia opakowań, profile wody, młynki i ustawienia są zapisane tylko na Twoim urządzeniu; Dial nigdy ich nie wysyła, a statystyki liczy na miejscu. Jedyne połączenie z internetem to pobranie przepisów społeczności, gdy je włączysz: publiczny plik, bez żadnych danych o Tobie. Linki do udostępniania niosą przepis po znaku # w adresie, którego nie dostaje żaden serwer, a linki i karty parzenia opuszczają urządzenie tylko wtedy, gdy je udostępnisz. Aplikacja na Wear OS dostaje bieżący krok parzenia z telefonu przez usługi Google Play. Pliki eksportu i CSV zapisują się tylko tam, gdzie wskażesz. Pełna polityka: https://dial.piesio.cloud/privacy/

## 8. Keywords

Play has no keyword field: it indexes the title, the short description and the full description. The words below are placed there once or twice each, in normal sentences; repeating them more reads as keyword stuffing (Play metadata policy). No search-volume data was measured: the list comes from how the methods, gear and problems are named in the app, on the recipe sources it cites and in the method names people type. Recheck with Play Console → Store listing experiments or the acquisition report's search terms after launch.

| en-US | pl-PL | Where | Reasoning |
|---|---|---|---|
| coffee | kawa, kawy | title, short, full | The category word; every query in this space has it. |
| brewing, brew timer | parzenie, timer | title (A), short, full | The daily use: a timer people open while brewing. |
| coffee ratio, ratio calculator | proporcje kawy | title (B), full | What the dial calculates; people search for the ratio, not for "dose". |
| pour-over, V60, Chemex, AeroPress | drip, przelew, V60, Chemex, AeroPress | short, full | Method names are concrete searches; Polish users mostly say "drip" and use the brand names. |
| French press, moka pot, cold brew, espresso, OXO | french press, kawiarka, cold brew, espresso, OXO | full | The other methods the catalogue covers; "kawiarka" is the Polish word for moka pot. |
| coffee journal, brew log | dziennik parzenia | title (B), short, full | The journal is the feature that brings people back. |
| grind size, grinder settings, Comandante, 1Zpresso, Timemore, KINGrinder, Fellow Ode | mielenie, ustawienia młynka, kliknięcia | full | People search their grinder model plus "settings" or "clicks"; only grinders in `grinders.json` are named. |
| coffee water, water recipe, GH KH, Barista Hustle | woda do kawy, twardość wody | full | The water calculator answers a specific search; named sources are the ones Dial cites. |
| Wear OS | Wear OS | full | Watch users filter for apps with a watch companion. |
| coffee statistics, share recipe | statystyki, udostępnianie | full | The 1.18–1.19 features; section headings in the description, not repeated elsewhere. |
| no ads, offline, open source | bez reklam, offline, open source | full | Not search terms as much as reasons to install; kept in the text, never in the title. |

Left out on purpose: "best", "free", "#1", other apps' names, "scale" (Dial has no Bluetooth scale support), "espresso machine" (Dial does not control machines).

## 9. Other fields

- Category: Food & Drink. Tags: Coffee, Recipes, Cooking timer (pick the closest Play offers).
- Contact email: required, shown publicly. Your choice.
- Website: https://dial.piesio.cloud/
- Privacy policy: https://dial.piesio.cloud/privacy/
