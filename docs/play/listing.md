# Google Play listing: Dial

Paste into Play Console → Grow → Store presence → Main store listing. English (en-US) is the default language; add Polish (pl-PL) as a translation.

Rules this copy follows:
- Every claim is something the `play` flavor ships at 1.19.1 (checked against the code and `shared/data/changelog.json`, 2026-12-27). Nothing from the roadmap.
- No comparisons with other apps, no "best", "#1", "free download" or emoji (Play metadata policy).
- Counts (57 recipes, 18 methods, 34 grinders of which 24 with µm, 5 water recipes) are written by hand, like on the landing page. Recheck them with `node scripts/catalog-counts.mjs --check` when the catalogue changes (2026-12-27: 57 / 18 / 34 / 5).
- Limits: title 30, short description 80, full description 4000, release notes 500 characters per language. At 1.19.1 the full description is 3929 (en-US) and 3976 (pl-PL) characters.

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

Dial guides you through a brew, remembers what worked and suggests one change for the next cup. It works with the grinder you own and tells you how to make brewing water. No account, no ads, no tracking.

Precise guidance
• 57 recipes for 18 brew methods: V60, Chemex, Kalita, AeroPress, OXO Rapid Brewer, French press, moka pot, siphon, phin, cold brew, espresso and more
• Set the coffee, the water or the cup on the dial; the rest follows the recipe's ratio, and every pour scales with it
• Full-screen brew timer: the scale target, the amount of this pour and what comes next
• A sound and a vibration at each step, each with its own switch
• Live Update notification with step progress on Android 16, on the lock screen too
• The brew keeps running when you leave the app

Remember what worked
• When a brew ends, the journal form is already open: rating, taste, grind and a note
• Each entry keeps the exact settings the brew started with: dose, ratio, grinder, grind, water, temperature, steps and time
• Your coffees: roaster, origin, process, roast date, price and a package photo, all optional
• Optional stock: each saved brew takes its dose from the bag once; see what is left and how many brews it makes
• "Brew again" opens a brew exactly as you started it, two taps from the home screen

Improve your next cup
• From the taste you pick and the measured time, Dial suggests one change: strength first, then extraction, with your method's levers (grind, ratio, steep time, ice or bypass)
• Grind changes are sized in microns for your grinder
• It does not repeat a change that did not help, does not swing between two settings, and can take you back to your best brew; Explain shows the rule behind it
• Compare the last brew with your best, or any two brews

Statistics
• Brews, coffee used, estimated spending and favourite methods for 7, 30 or 90 days, this year or all time
• Trends for rating, grind, time and temperature; every insight shows how many brews it is based on

Your own grinder
• 34 grinders in their own notation: clicks, numbered dials, rotations or stepless: Comandante, 1Zpresso, KINGrinder, Timemore, Fellow and more
• For 24 of them, a grind size in microns becomes a setting, with its confidence; the rest show settings only
• Your own grinders with names, burrs and calibration, and your best range from at least three rated brews

Design your brewing water
• The "two bottles" method with Epsom salt and baking soda, plus calcium chloride and potassium bicarbonate, one bottle per salt
• 5 water recipes (Holy Water, SCA, Barista Hustle #4, Melbourne, Rao/Perger) or your own GH and KH, saved as profiles
• Start from distilled, RO, filtered or bottled water, blend two waters, and see when a target needs dilution
• A warning when your scale cannot weigh an amount; ppm, mg/L, °dH or gpg

Share
• Send a recipe or a brew as a link: everything is in the link itself, no account and no server
• The other person sees a preview first and saves only if they choose
• Brew cards: an image of your brew; private notes stay off unless you turn them on

Honest sources
• Recipes by known authors name the author and link the source
• Values not checked against the source carry an "unverified" badge; generic starting points say so

Wear OS
• The current step and a buzz on your wrist, and pause from the watch
• Needs Dial on the phone; install the watch app from Google Play on the watch

Private by design
• Recipes, journal, coffees, photos and settings stay on your device
• No account, no ads, no analytics; works offline
• Export to a file and import on another device or in the web version; CSV exports of the journal, coffees, brew history and grinder observations
• Optional community recipes: a public file downloaded at most once a day, only if you turn it on

Polish and English, metric and imperial units, light and dark theme with optional palettes. Free and open source (GPL-3.0).

### pl-PL

Dial prowadzi przez parzenie, zapamiętuje, co zadziałało, i podpowiada jedną zmianę na następną filiżankę. Działa z młynkiem, który masz, i mówi, jak zrobić wodę do kawy. Bez konta, reklam i śledzenia.

Dokładne prowadzenie
• 57 przepisów dla 18 metod: V60, Chemex, Kalita, AeroPress, OXO Rapid Brewer, french press, kawiarka, syfon, phin, cold brew, espresso i inne
• Ustaw na pokrętle kawę, wodę albo napój; reszta wynika z proporcji przepisu, a każde nalewanie skaluje się razem z nią
• Pełnoekranowy timer: cel na wadze, ilość tego nalewania i co dalej
• Dźwięk i wibracja na każdym kroku, każde z osobnym przełącznikiem
• Powiadomienie Live Update z postępem kroków na Androidzie 16, także na ekranie blokady
• Parzenie trwa dalej po wyjściu z aplikacji

Zapamiętaj, co zadziałało
• Po parzeniu formularz dziennika jest już otwarty: ocena, smak, mielenie i notatka
• Każdy wpis zachowuje dokładne ustawienia, z którymi zaczęło się parzenie: dawkę, proporcję, młynek, mielenie, wodę, temperaturę, kroki i czas
• Twoje kawy: palarnia, pochodzenie, obróbka, data palenia, cena i zdjęcie opakowania, wszystko opcjonalne
• Opcjonalny zapas: zapisane parzenie raz odejmuje dawkę z paczki; widzisz, ile zostało
• „Powtórz” otwiera parzenie dokładnie tak, jak je zacząłeś, dwa dotknięcia od ekranu głównego

Popraw następną filiżankę
• Ze smaku i zmierzonego czasu Dial proponuje jedną zmianę: najpierw moc, potem ekstrakcja, parametrami Twojej metody (mielenie, proporcja, czas parzenia, lód albo bypass)
• Zmiana mielenia jest liczona w mikronach dla Twojego młynka
• Nie powtarza zmiany, która nie pomogła, nie skacze między dwoma ustawieniami i potrafi wrócić do Twojego najlepszego parzenia; „Wyjaśnij” pokazuje regułę
• Porównaj ostatnie parzenie z najlepszym albo dowolne dwa

Statystyki
• Parzenia, zużyta kawa, szacowane wydatki i ulubione metody za 7, 30 lub 90 dni, ten rok albo cały czas
• Trendy oceny, mielenia, czasu i temperatury; każdy wniosek podaje, na ilu parzeniach się opiera

Twój młynek
• 34 młynki w ich własnym zapisie: kliknięcia, numerowane tarcze, obroty albo regulacja bezstopniowa: Comandante, 1Zpresso, KINGrinder, Timemore, Fellow i inne
• Dla 24 z nich grubość w mikronach zamienia się na ustawienie, z podaną pewnością; pozostałe pokazują same ustawienia
• Własne młynki z nazwą, żarnami i kalibracją; najlepszy zakres z co najmniej trzech ocenionych parzeń

Zaprojektuj wodę do kawy
• Metoda „dwóch butelek” z solą Epsom i sodą oczyszczoną, a także chlorkiem wapnia i wodorowęglanem potasu, jedna butelka na sól
• 5 receptur wody (Holy Water, SCA, Barista Hustle #4, Melbourne, Rao/Perger) albo własne GH i KH zapisane jako profile
• Zacznij od wody destylowanej, RO, filtrowanej albo butelkowanej, zmieszaj dwie wody i zobacz, kiedy cel wymaga rozcieńczenia
• Ostrzeżenie, gdy Twoja waga nie odważy danej ilości; ppm, mg/L, °dH albo gpg

Udostępnianie
• Wyślij przepis lub parzenie jako link: wszystko jest w samym linku, bez konta i serwera
• Odbiorca najpierw widzi podgląd i zapisuje tylko, jeśli chce
• Karty parzenia: obraz Twojego parzenia; prywatne notatki są pomijane, chyba że je włączysz

Uczciwe źródła
• Przepisy znanych autorów podają autora i link do źródła
• Wartości niesprawdzone u źródła mają znacznik „do sprawdzenia”, a ogólne punkty startowe są tak opisane

Wear OS
• Bieżący krok i wibracja na nadgarstku, pauza z zegarka
• Wymaga Dial na telefonie; aplikację na zegarek zainstalujesz z Google Play na zegarku

Prywatność od początku
• Przepisy, dziennik, kawy, zdjęcia i ustawienia zostają na Twoim urządzeniu
• Bez konta, reklam i analityki; działa offline
• Eksport do pliku i import na innym urządzeniu albo w przeglądarce; CSV dziennika, kaw, historii parzeń i obserwacji młynków
• Opcjonalne przepisy społeczności: publiczny plik pobierany najwyżej raz dziennie, tylko gdy je włączysz

Polski i angielski, jednostki metryczne i imperialne, jasny i ciemny motyw z opcjonalnymi paletami. Darmowy i otwarty (GPL-3.0).

## 4. Screenshot captions

Phone screenshots are 9:16 (the app's 412×915 dp frame scaled to 1080×2400 or 1080×1920 is fine). Capture them from the real app after the UX work, Swiss palette, one set per language; light theme for 1–4 and 6–7, the black brew screen for 3. Captions go in the feature graphic style above the screen (Inter 800, ink on white, one red word), not inside the app UI. Do not add numbers the screen does not show.

| # | Screen to capture | en-US caption | pl-PL caption |
|---|---|---|---|
| 1 | Recipe: SOUP shot or Ultimate V60, dose dial | Any recipe, your dose | Każdy przepis na Twoją dawkę |
| 2 | Brew tab: My gear and methods | 57 recipes, 18 brew methods | 57 przepisów, 18 metod |
| 3 | Brew screen: Bloom step with ring and next pour | One step at a time | Jeden krok naraz |
| 4 | Journal form after a brew: rating and taste | Remember what worked | Zapamiętaj, co zadziałało |
| 5 | Journal entry with "Next time" suggestion | One change for the next cup | Jedna zmiana na następną filiżankę |
| 6 | Recipe details: grind range in clicks for the chosen grinder | Microns into clicks | Mikrony na kliknięcia |
| 7 | Water: Holy Water, grams of each concentrate | Brewing water, on purpose | Woda do kawy, jaką chcesz |
| 8 | Settings → General (no account, modules) | No account. No ads. No tracking. | Bez konta, reklam i śledzenia |

Wear OS (square, at least 384×384, no device frame): the running step with time left, and the paused state. Captions are not shown on Wear screenshots; leave them out.

## 5. Feature graphic (1024×500)

Concept: the same system as `landing/assets/og.png`, recomposed for 1024×500.
- Background ink `#0A0A0A`; a 2 px white rule 48 px from the top.
- Left: the Dial ring (white track, red `#E10600` arc at one third, centre knob), about 260 px.
- Right of the ring: "Dial" in Inter 800 and the line "Coffee, measured." / "Kawa, odmierzona." in grey.
- Bottom label row, uppercase, letter-spaced: GUIDED BREWING · JOURNAL · GRIND · WATER (pl: PARZENIE · DZIENNIK · MIELENIE · WODA), red dots between.
- No device frame, no screenshot, no badge or price text; keep the ring and the words inside the centre 80 % (Play may crop the edges).
- Source to start from: `docs/brand/hero.png` and `docs/brand/mark.svg`.

## 6. Release notes: first Google Play release (500)

The first version uploaded to Play (1.19.1 or the next hardening release). Play shows these under "What's new"; GitHub gets the `changelog.json` entry. A first install has nothing to compare with, so the notes name the store change only; the features are in the full description.

**en-US**:
Dial is now on Google Play.
• Same app as on GitHub, signed with the same key: GitHub and Play installs update each other.
• The Wear OS app installs and updates from Google Play on the watch.

**pl-PL**:
Dial jest teraz w Google Play.
• Ta sama aplikacja co na GitHubie, podpisana tym samym kluczem: instalacje z GitHuba i z Play aktualizują się nawzajem.
• Aplikację na Wear OS instalujesz i aktualizujesz z Google Play na zegarku.

## 7. Privacy explanation

For the listing's last paragraph, the Data safety form ("No data collected or shared", see `console-answers.md`) and questions from testers.

**en-US**: Dial has no account, no ads and no analytics. Your recipes, journal, coffees, package photos, water profiles, grinders and settings are stored only on your device; Dial never uploads them, and statistics are computed there. It goes online only if you turn on community recipes, to download a public file; nothing about you is sent. Share links carry the recipe after the # in the address, which no server receives, and links and brew cards leave your device only when you share them yourself. The Wear OS app receives the current brew step from your phone through Google Play services. Export and CSV files are written only where you choose. Full policy: https://dial.piesio.cloud/privacy/

**pl-PL**: Dial nie ma konta, reklam ani analityki. Twoje przepisy, dziennik, kawy, zdjęcia opakowań, profile wody, młynki i ustawienia są zapisane tylko na Twoim urządzeniu; Dial nigdy ich nie wysyła, a statystyki liczy na miejscu. Łączy się z siecią tylko wtedy, gdy włączysz przepisy społeczności, by pobrać publiczny plik; nie wysyła nic o Tobie. Linki do udostępniania niosą przepis po znaku # w adresie, którego nie dostaje żaden serwer, a linki i karty parzenia opuszczają urządzenie tylko wtedy, gdy sam je udostępnisz. Aplikacja na Wear OS dostaje bieżący krok parzenia z telefonu przez usługi Google Play. Pliki eksportu i CSV zapisują się tylko tam, gdzie wskażesz. Pełna polityka: https://dial.piesio.cloud/privacy/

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
