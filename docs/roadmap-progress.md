# Postęp realizacji planu (docs/Dial-Roadmap.md)

Baza: `e358f1a25293e63f3ae591c2482356c38e06a997` (main po PR #8, 20.12.2026).
Środowisko: Node v26.10.0, OpenJDK 17.0.20.1, Gradle 9.7.1 (wrapper), Android SDK 36 / 37.1, build-tools 37.0.0.
Merge i release wyłącznie po decyzji właściciela.

| Etap | Status | Gałąź | PR | SHA |
|---|---|---|---|---|
| PR 01 Testy odtwarzające błędy | gotowy do przeglądu | test/audit-regressions | [#9](https://github.com/maciejpiesio/coffeecalculator/pull/9) | 85a0275 |
| PR 02 Jeden wynik obliczeń | gotowy do przeglądu (na PR 01) | fix/brew-consistency | (link po utworzeniu) | (po commicie) |
| PR 03 Dane i timer w wielu kartach | nie rozpoczęty | fix/pwa-storage-session | | |
| PR 04 Community bez utraty parametrów | gotowy do przeglądu (na PR 02) | fix/community-roundtrip | [#12](https://github.com/maciejpiesio/coffeecalculator/pull/12) | dfe9009 |
| PR 05–17 | nie rozpoczęte | | | |

## PR 01 • Testy odtwarzające błędy

**Zakres.** `shared/test-vectors/audit-regressions.json` (wejście, oczekiwanie, tolerancja, powód), `web/src/lib/audit.test.ts`, `android/app/src/test/java/app/coffeecalc/AuditTest.kt`. Bez zmian w kodzie aplikacji.

**Różnica wobec planu (udokumentowana).** Plan każe przenieść czerwony test do pierwszego commitu poprawki, jeśli blokuje merge. Zamiast tego przypadek ma flagę `known`: web uruchamia go jako `it.fails`, Kotlin przez `assertThrows(AssertionError)`. CI zostaje zielone, a błąd jest udowodniony; gdy ktoś naprawi błąd bez zdjęcia flagi, test sam zrobi się czerwony. PR z poprawką usuwa `known` i te same asercje muszą przejść. `AUDIT_SHOW=1` uruchamia przypadki wprost i wypisuje rzeczywisty błąd (sprawdzone: każdy znany przypadek pada na zamierzonej asercji, w obu klientach identycznie).

**Wynik na bazie (przed poprawkami).**

| Przypadek | Web | Android | Przyczyna |
|---|---|---|---|
| A01 WAC 2019 30 g 1:4 | odtworzony: kopia targetYield 60 zamiast 80, po otwarciu 180 zamiast 200 | odtworzony | `scaleTo` nie przelicza `targetYield` |
| A01-original 30/100 | PASS 180 | PASS | kontrola |
| A02 WAC 2017 35 g 1:2,1 | odtworzony: targetYield 90 przy 74 g wody, kopia nie przechodzi walidacji | odtworzony | jw. |
| A02-below 1:1,7 | PASS (odrzucone przed zapisem) | PASS | kontrola |
| A02-above 1:1,8 | odtworzony: odrzucone, choć zostaje ~3 g koncentratu | odtworzony | `validBrew` używa absorpcji metody (2 g/g) zamiast retencji przepisu |
| iced 20/240+60, espresso 20/40 | PASS | PASS | kontrola odbioru |
| A03 16.25 / 16,25 | odtworzony: po „Ostatnio” 326 g zamiast 325 | odtworzony | pole przywraca proporcję sformatowaną do 1 miejsca |
| A03-default Ultimate 30/500 | PASS 500 | PASS | kontrola |
| A03 wpisane 16,7 | odtworzony: 500 zamiast 501 | odtworzony | wpisana liczba równa zaokrągleniu traktowana jak domyślna |
| A04 link community | odtworzony: 32/57 przepisów traci parametry (maxWater 31, maxDose 3, minDose 2, bypass 5, targetYield 2, kroki 4), 5 zmienia masę napoju; source.title zawsze nadpisany (57) | odtworzony (link nie niesie pól) | formularz nie ma tych pól |
| A04 kontrola JSON eksport/import | PASS 57/57 | PASS 57/57 | kontrola |
| A04 masy 1100/140/180/172/270 | PASS na oryginałach, po linku cold brew 550 zamiast 1100 | PASS na oryginałach | utracony bypass |
| A05 dwa zapisy w dwóch kartach | odtworzony: zostaje tylko `mine-b` | n/d (jeden proces) | zapis całej listy ze stanu karty |
| A05 jedna sesja w dwóch kartach | odtworzony: 2 sygnały na granicę zamiast 1 | n/d | każda karta tyka własną kopię |
| A05 pauza A, wznowienie B, tap w A | odtworzony: aktywny czas cofnięty z ≥50 s do 40 s | n/d | karta A nie czyta zmian B |

**Ograniczenia.** Vitest kompiluje `.svelte.ts` w trybie serwerowym, gdzie `$effect` (tykanie co 250 ms, nasłuch widoczności) nie działa. A05 sprawdza więc zapis przez prawdziwe moduły (`saveRecipes`, `startBrew`, `pauseBrew`, `resumeBrew`) na wspólnym storage, a tykanie modeluje tą samą czystą funkcją `tick()`, którą uruchamia każda karta. Prawdziwy test dwóch kart w przeglądarce należy do PR 06 (Playwright). Brak testu na urządzeniu: zmiana dotyczy tylko testów.

**Testy.** Web: 140 passed + 12 expected fail (152), `npm run check` 0 błędów, build z `BASE_PATH=/coffeecalculator` OK. Android: 31 testów jednostkowych, 0 błędów; `assembleDebug assembleRelease lintDebug` OK. `git diff --check` czysty.

**Następny krok.** PR 02 (fix/brew-consistency): usunąć `known` z A01, A02, A02-above, A03*, wprowadzić regułę masy z planu w obu klientach.

## PR 02 • Jeden wynik obliczeń dla podglądu, zapisu i timera

**Zakres.** `brew.ts` / `Brew.kt`: `retention()`, `calc` liczy napój z zaokrąglonej dawki i wody, `brewCup` sumuje te same zaokrąglone części co zapisana kopia, `scaleTo` przelicza `targetYield` z retencji bazowej i ustawia ostatnie nalewanie dokładnie na wodę, `ratioInUse` / `ratioToKeep` / `ratioShown`. `recipes.ts` / `Recipes.kt`: `planBrew` (podgląd, Start, zapis, Ostatnio). Ekrany: `routes/recipe/+page.svelte`, `ui/RecipeScreen.kt` (flaga „pole edytowane”, `Last.ratio` bez ponownego parsowania tekstu).

**Reguła masy (z planu).** Retencja na gram = (woda bazowa − koncentrat bazowy) / dawka bazowa dla receptur z `targetYield`, w pozostałych absorpcja metody, espresso 0. Koncentrat z nowej wody i tej retencji; bypass i lód proporcjonalnie do dawki; napój = suma. Ważność: proporcja musi przekraczać retencję przepisu (zero koncentratu = odrzucone przed zapisem), a przeskalowana kopia musi przejść `validRecipe`.

**Wynik po zmianie.** Zdjęte `known`: A01, A02, A02-above, A03, A03-comma, A03-typed-equal-shown; te same asercje przechodzą w obu klientach. Nowy test: każdy z 57 przepisów przy dawce ×0,5/×1/×2 i proporcji ×0,9/×1/×1,1 → zaakceptowany plan zapisuje się, otwiera i ponownie planuje do tego samego napoju (iced, espresso, 4:6, bypass, własny przepis). Pozostają `known`: A04 (PR 04) i A05 (PR 03).

**Zachowanie zmienione celowo.** Wpisana ręcznie proporcja równa zaokrągleniu (16,7 przy 30/500) daje teraz 501 g; nietknięte pole nadal 500 g. Receptury z koncentratem przyjmują proporcję od retencji przepisu (WAC 2017 od ~1:1,72), a nie od absorpcji metody 2 g/g. Napój może różnić się o 1 g od poprzedniej wersji, bo liczony jest z zaokrąglonych części (zgodnie z zapisem).

**Testy.** Web: 203 passed + 6 expected fail, svelte-check 0, build z BASE_PATH OK. Android: 32 testy, `assembleDebug assembleRelease lintDebug` OK.
Emulator API 36 (debug): WAC 2019 30 g, 1:4 → 120 g / 200 g / koncentrat 80 g; zapis i otwarcie z Moich → te same wartości. Hedrick 1-2-1 20 g, 16.25 → 325 g; Start, Koniec, „Ostatnio” → 1:16.25, 325 g.
Web (headless Chrome, build pod /coffeecalculator/, pl-PL): WAC 1:4 → 200 g, zapisana kopia 200 g; 16,25 → 325 g, `Last.ratio` 16.25, Ostatnio → pole 16,25 i 325 g; Ultimate bez edycji 16,7 → 500 g.
Brak testu na fizycznym telefonie.

**Migracja i rollback.** Brak migracji danych. Kopie zapisane przed zmianą (np. WAC 120 g z targetYield 60) otwierają się po staremu jako własne przepisy (180 g), bo ich `targetYield` jest częścią zapisanych danych. Powrót do poprzedniej wersji klienta nie wymaga działań; nowe kopie są poprawnymi przepisami w tym samym formacie.

**Następny krok.** PR 03 (fix/pwa-storage-session) i PR 04 (fix/community-roundtrip).

## PR 04 • Community bez utraty parametrów

**Zakres.** Formularz `.github/ISSUE_TEMPLATE/recipe.yml`: nowe pole `recipe_json` („Recipe data (JSON)”), stare pola bez zmian. `community.ts` / `Community.kt`: `recipePayload` (`{ v: 1, recipe }` bez id i zaufania), `suggestLink` z budżetem 8000 znaków i kopiowaniem danych do wklejenia, gdy link byłby za długi. `scripts/community/issue-to-recipe.mjs`: odczyt JSON z walidacją każdego pola (błąd wskazuje ścieżkę), wymóg zgodności widocznych pól z JSON, stare zgłoszenia czytane jak dotąd. `Recipe.submittedBy` (oba modele) oddziela zgłaszającego od autora przepisu; `verified` zawsze false, `verification` pomijane.

**Wynik.** A04: 0/57 przepisów traci pola po linku (przed: 32/57, maxWater 31, bypass 5, kroki 4, maxDose 3, minDose 2, targetYield 2, source.title 57). Masy po linku: cold brew 1100, Different 140, WAC 2019 180, Soupacano 172, WAC 2017 270. Switch z temperaturą i zaworem oraz V60 z czasem nalewania bez zmian. Linki z Androida (57/57) przechodzą bezstratnie przez parser JS (sprawdzenie jednorazowe; w CI każdy klient sprawdza swój ładunek). Najdłuższy link w katalogu: 2675 znaków.
Nowe testy: autor ≠ zgłaszający, `verified: true` w zgłoszeniu ignorowane; błędny JSON, nieznane pole, zły zawór → czytelny błąd; pola niezgodne z JSON → błąd; stary formularz bez JSON działa; przepis za długi na link nie jest obcinany.
Vitest 210 passed + 3 expected fail (A05 → PR 03), svelte-check 0, build OK. Android 33 testy, assembleDebug/Release, lintDebug OK. Żadnych prawdziwych zgłoszeń nie wysłano.

**Ograniczenia.** Workflow bota nie był uruchomiony na GitHubie (zmiana tylko w skrypcie, który testy uruchamiają lokalnie). Brak testu na urządzeniu.

**Migracja i rollback.** Brak. Istniejące wpisy community bez `submittedBy` są poprawne. Stary bot zignorowałby pole `recipe_json` i czytał widoczne pola jak przed zmianą.
