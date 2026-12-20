# Postęp realizacji planu (docs/Dial-Roadmap.md)

Baza: `e358f1a25293e63f3ae591c2482356c38e06a997` (main po PR #8, 20.12.2026).
Środowisko: Node v26.10.0, OpenJDK 17.0.20.1, Gradle 9.7.1 (wrapper), Android SDK 36 / 37.1, build-tools 37.0.0.
Merge i release wyłącznie po decyzji właściciela.

| Etap | Status | Gałąź | PR | SHA |
|---|---|---|---|---|
| PR 01 Testy odtwarzające błędy | gotowy do przeglądu | test/audit-regressions | (link po utworzeniu) | (po commicie) |
| PR 02 Jeden wynik obliczeń | nie rozpoczęty | fix/brew-consistency | | |
| PR 03 Dane i timer w wielu kartach | nie rozpoczęty | fix/pwa-storage-session | | |
| PR 04 Community bez utraty parametrów | nie rozpoczęty | fix/community-roundtrip | | |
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
