# Postęp realizacji planu (docs/Dial-Roadmap.md)

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](roadmap/pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Baza: `e358f1a25293e63f3ae591c2482356c38e06a997` (main po PR #8, 20.12.2026).
Środowisko: Node v26.10.0, OpenJDK 17.0.20.1, Gradle 9.7.1 (wrapper), Android SDK 36 / 37.1, build-tools 37.0.0.
Merge i release wyłącznie po decyzji właściciela.

| Etap | Status | Gałąź | PR | Baza PR |
|---|---|---|---|---|
| PR 01 Testy odtwarzające błędy | zmergowane (v1.6.0) | test/audit-regressions | [#9](https://github.com/maciejpiesio/coffeecalculator/pull/9) | main |
| PR 02 Jeden wynik obliczeń | zmergowane (v1.6.0) | fix/brew-consistency | [#10](https://github.com/maciejpiesio/coffeecalculator/pull/10) | #9 |
| PR 03 Dane i timer w wielu kartach | zmergowane (v1.6.0) | fix/pwa-storage-session | [#11](https://github.com/maciejpiesio/coffeecalculator/pull/11) | #9 |
| PR 04 Community bez utraty parametrów | zmergowane (v1.6.0) | fix/community-roundtrip | [#12](https://github.com/maciejpiesio/coffeecalculator/pull/12) | #10 |
| PR 05 Kontrakty, migracje, porównanie klientów | w review | feat/data-contracts | [#13](https://github.com/maciejpiesio/coffeecalculator/pull/13) | main |
| PR 06–17 | do zrobienia, w kolejności zależności | | | |

Kolejność integracji: #9, #10, #12, #11 (sprawdzona lokalnie, sekcja „Integracja” niżej). P0 zmergowane do main 21.12.2026 (e9a91e3), wydane jako v1.6.0 (bb5f30f). Roadmapa wznowiona przez właściciela 21.12.2026 od PR 05.

## PR 01 • Testy odtwarzające błędy

**Zakres.** `shared/test-vectors/audit-regressions.json` (wejście, oczekiwanie, tolerancja, powód), `web/src/lib/audit.test.ts`, `android/app/src/test/java/app/coffeecalc/AuditTest.kt`. Bez zmian w kodzie aplikacji.

**Różnica wobec planu (udokumentowana).** Plan każe przenieść czerwony test do pierwszego commitu poprawki, jeśli blokuje merge. Zamiast tego przypadek ma flagę `known` z dokładnym komunikatem błędu, który ma dać (do review: `it.fails` / `assertThrows`; zob. „Poprawki po review”). CI zostaje zielone, a błąd jest udowodniony; gdy ktoś naprawi błąd bez zdjęcia flagi, test sam zrobi się czerwony. PR z poprawką usuwa `known` i te same asercje muszą przejść. `AUDIT_SHOW=1` uruchamia przypadki wprost i wypisuje rzeczywisty błąd (sprawdzone: każdy znany przypadek pada na zamierzonej asercji, w obu klientach identycznie).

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

## PR 03 • Ochrona danych i jeden timer w wielu kartach (web)

**Zakres.** Nowy `web/src/lib/db.ts` (IndexedDB `dial`: `recipes` z rewizją i nagrobkiem, `kv` z sesją z rewizją i znacznikiem migracji). `settings.svelte.ts`: `addMine`, `removeMine`, `mergeLegacyMine`, `refreshMine` zamiast zapisu całej listy. `swiss.svelte.ts`: polecenia sesji jako transakcje na zapisanym stanie z id sesji, `initStorage()`, BroadcastChannel, Web Locks, CAS na `signaled`, ciche nadrabianie po uśpieniu. `+layout.svelte`: render tras po `initStorage`, baner trybu tymczasowego z eksportem, baner „odśwież” przy nowszej wersji. Dev dependency `fake-indexeddb` (Apache-2.0) tylko do testów.

**Różnice wobec planu.** Bez Web Locks wyłączność zapewnia transakcja porównująca `signaled` i rewizję (zamiast osobnej dzierżawy z generacją); efekt ten sam: jedna karta wygrywa, sygnał raz. Konflikt tego samego id rozwiązany przez zachowanie obu wersji (druga pod nowym id); ręcznego wyboru nie ma, bo nie ma jeszcze edycji przepisów (PR 13). Preferencje (`cc.settings`, ulubione, kolejność, ostatnia konfiguracja) zostają w localStorage zgodnie z planem.

**Wynik.** A05: dwa zapisy z dwóch kart → oba zostają, druga karta dostaje zmianę; jedna sesja w dwóch kartach → 1 sygnał; pauza w A, wznowienie w B → A pokazuje działającą sesję, jej tap nie cofa czasu. Dodatkowo: równoczesny start → jedna sesja; Koniec w A nie jest cofany przez B; to samo id z dwóch kart → obie wersje; nagrobek nie wraca po zapisie starego klienta; błąd transakcji (QuotaExceeded) → dane bez zmian i komunikat; brak IndexedDB → tryb tymczasowy, `addMine` nie zgłasza zapisu; migracja raz, zweryfikowana, klucze legacy zostają; przerwana migracja nic nie zapisuje i rusza ponownie.
Vitest: 151 passed + 9 expected fail (A01–A03 do PR 02, A04 do PR 04), svelte-check 0, build OK.
Headless Chrome, dwie prawdziwe karty (build pod /coffeecalculator/): dwa równoczesne zapisy → oba na liście; start w A → B pokazuje sesję; pauza w A → B „Paused 0:30”; wznowienie w B → A działa; granica 45 s → sygnały A=1, B=0.

**Ograniczenia.** Odświeżenie offline i instalacja N → N+1 nie są testowane tutaj (PR 06, Playwright). Brak testu na fizycznym telefonie. GitHub Pages i własna domena mają osobne magazyny (osobne origin).

**Migracja i rollback.** Pierwszy start nowej wersji kopiuje `cc.mine` i sesję do IndexedDB; klucze localStorage zostają nietknięte. Powrót do starszego klienta: zobaczy dane z chwili migracji (`cc.mine` sprzed zmian w nowej wersji); przepisy dodane później w nowej wersji będą tylko w IndexedDB. Ponowne wdrożenie nowej wersji odczyta IndexedDB i dołączy przepisy zapisane w międzyczasie przez starego klienta (zdarzenie `storage` działa tylko przy równoczesnych kartach; przepisy starego klienta z okresu rollbacku trzeba wtedy zaimportować z eksportu).

## PR 04 • Community bez utraty parametrów

**Zakres.** Formularz `.github/ISSUE_TEMPLATE/recipe.yml`: nowe pole `recipe_json` („Recipe data (JSON)”), stare pola bez zmian. `community.ts` / `Community.kt`: `recipePayload` (`{ v: 1, recipe }` bez id i zaufania), `suggestLink` z budżetem 8000 znaków i kopiowaniem danych do wklejenia, gdy link byłby za długi. `scripts/community/issue-to-recipe.mjs`: odczyt JSON z walidacją każdego pola (błąd wskazuje ścieżkę), wymóg zgodności widocznych pól z JSON, stare zgłoszenia czytane jak dotąd. `Recipe.submittedBy` (oba modele) oddziela zgłaszającego od autora przepisu; `verified` zawsze false, `verification` pomijane.

**Wynik.** A04: 0/57 przepisów traci pola po linku (przed: 32/57, maxWater 31, bypass 5, kroki 4, maxDose 3, minDose 2, targetYield 2, source.title 57). Masy po linku: cold brew 1100, Different 140, WAC 2019 180, Soupacano 172, WAC 2017 270. Switch z temperaturą i zaworem oraz V60 z czasem nalewania bez zmian. Linki z Androida (57/57) przechodzą bezstratnie przez parser JS (sprawdzenie jednorazowe; w CI każdy klient sprawdza swój ładunek). Najdłuższy link w katalogu: 2675 znaków.
Nowe testy: autor ≠ zgłaszający, `verified: true` w zgłoszeniu ignorowane; błędny JSON, nieznane pole, zły zawór → czytelny błąd; pola niezgodne z JSON → błąd; stary formularz bez JSON działa; przepis za długi na link nie jest obcinany.
Vitest 210 passed + 3 expected fail (A05 → PR 03), svelte-check 0, build OK. Android 33 testy, assembleDebug/Release, lintDebug OK. Żadnych prawdziwych zgłoszeń nie wysłano.

**Ograniczenia.** Workflow bota nie był uruchomiony na GitHubie (zmiana tylko w skrypcie, który testy uruchamiają lokalnie). Brak testu na urządzeniu.

**Migracja i rollback.** Brak. Istniejące wpisy community bez `submittedBy` są poprawne. Stary bot zignorowałby pole `recipe_json` i czytał widoczne pola jak przed zmianą.

## Poprawki po niezależnym review (21.12.2026)

Review właściciela wstrzymało kolejne etapy. Poprawki weszły do istniejących gałęzi i PR-ów (bez nowych PR). Każdy problem najpierw dostał test, który go odtwarzał; wynik „przed” to ten test na kodzie sprzed poprawki.

### PR 01 (#9): mechanizm znanych błędów

| Problem | Przed | Po |
|---|---|---|
| `AUDIT_SHOW=1` w Kotlinie | błąd połykany (`runCatching`), a Gradle brał wynik z cache: 0 porażek | błąd przechodzi wprost; `AUDIT_SHOW` jest wejściem zadania testowego; 4 porażki z tymi samymi komunikatami co web |
| Oczekiwana porażka | `it.fails` przyjmował dowolny błąd (sprawdzone: `TypeError` przechodził jako „expected fail”) | `known` to dokładny komunikat („saved targetYield: expected 60 to be 80”), identyczny w obu klientach; inny błąd lub zaliczenie kończy test na czerwono; autotesty mechanizmu w obu klientach |

### PR 02 (#10): obliczenia

| Problem | Przed | Po |
|---|---|---|
| Przełączanie Kawa/Woda/Napój bez edycji | OXO Soupacano 15,6 g → 15,7 g (napój 122 zamiast 123); iced Hedrick 15,2 g → 15,3 g / 184 g; WAC 2017 17,4 g → 17,5 g | stan ekranu `Entry`: pole ostatnio edytowane i jego dokładne gramy; segment zmienia tylko pole pokazywane; 6 przełączeń daje identyczny przepis (web, Kotlin, Chrome) |
| V60 Ultimate 15 g, 1:2,01 | 30 g wody, 0 g napoju, `ok: true` | odrzucone: `planBrew` wymaga `round(woda − dawka × retencja) > 0` przed bypassem i lodem; test na całym katalogu (57 przepisów × 3 dawki × 5 proporcji tuż nad retencją); przed poprawką nowe testy PR 02 dały 52 porażki |
| Zgodność | | te same wektory (`modeSwitch`, `zero-cup`) i funkcje (`showField`, `setField`, `fieldValue`) w TS i Kotlinie |

Zmiana zachowania: edycja proporcji trzyma pole ostatnio edytowane (nie pole tylko pokazane). `Last` zapisuje to pole i jego dokładną wartość.

### PR 03 (#11): wiele kart (web)

| Problem | Przed | Po |
|---|---|---|
| Dwa Next dla tego samego kroku (dwie karty naraz) | krok 3 (dwa przesunięcia) | krok 2; komendy niosą `sessionId`, `expectedRevision`, `expectedStep` i są stosowane w transakcji (`commands.ts`) |
| Pauza/wznowienie/koniec/End z dwóch kart naraz | już idempotentne (status) | potwierdzone testem: po jednej rewizji, jeden sygnał końca |
| Znacznik migracji | zapisywany w tej samej transakcji co kopia, przed weryfikacją; znacznik bez rekordów (niespójny) gubił przepisy; uszkodzony znacznik `{v:9}` uznany za ukończony | kopia → odczyt rekordów i sesji → znacznik w osobnej transakcji; niespójny lub uszkodzony znacznik uruchamia kopię ponownie |
| Właściciel zegara bez Web Locks | każda karta była właścicielem (`ownsClock` brak) | dzierżawa w IndexedDB (3 s, odnawiana co 1 s, przejmowana od razu przez kartę widoczną, zwalniana przy zamknięciu); po zamknięciu A karta B przejmuje zegar i daje 1 sygnał na granicy |
| Brak BroadcastChannel | | test: karta B czyta pauzę i przepisy po `focus` |
| Prawdziwa współbieżność | | vitest: dwie instancje modułów na wspólnym IndexedDB, komendy wysłane przed zatwierdzeniem którejkolwiek; Chrome headless, dwie prawdziwe karty: Next w A i B naraz → rewizja 2, sygnał 2 (jeden krok); pauza z obu → jedna rewizja; bez BroadcastChannel B pokazuje pauzę po focusie; po zamknięciu A dzierżawę ma B |

### PR 04 (#12): community

| Problem | Przed | Po |
|---|---|---|
| Link awaryjny ponad `LINK_BUDGET` | 16196 znaków (450 × „ł” i 450 × „x” w każdym kroku); 25760 przy długiej nazwie | bez danych JSON link pomija najdłuższe pola opcjonalne, aż się zmieści: 309 i 1558 znaków; puste pole bot czyta z wklejonych danych; pole Steps w formularzu jest opcjonalne |
| Odmowa schowka | błąd połykany, użytkownik bez danych | `copyText` zwraca false; web: komunikat, pole z JSON do zaznaczenia, „Pobierz JSON”; Android: komunikat, zaznaczalny tekst, „Zapisz JSON” (SAF) |
| Teksty kroków z `//`, `|`, nową linią, NBSP, polskimi znakami | bot dzielił po `//`, więc dane i pola widoczne „nie zgadzały się” | link zwija białe znaki; bot porównuje każdy krok z `pl // en` w całości; wektor `community-links.json` (separatory, polskie znaki, emoji, `### `, `_No response_`) przechodzi przez bota bez błędów |
| Zgodność Android/Web | Kotlin kodował spację jako `%20`, web jako `+` (różne długości); Kotlin `\s` pomijał NBSP | oba `%20` i białe znaki JavaScriptu; Kotlin porównuje swój link z tymi samymi oczekiwanymi parametrami co web (także długość linku bez danych) |

### Integracja (lokalnie, gałąź `integration/p0-review`, niewypchnięta)

Kolejność: #9 → #10 → #12 → #11. #9, #10 i #12 scaliły się bez konfliktów (po wcześniejszym scaleniu poprawek w gałęziach). #11 dał konflikty w `web/src/routes/recipe/+page.svelte` (importy: `Entry` z #10, `addMine` z #11), `web/src/lib/audit.test.ts` (importy) i w tym pliku; rozwiązane. Ten plik ma tę samą treść na wszystkich czterech gałęziach, więc przy scalaniu nie da konfliktu.

| Sprawdzenie | Wynik |
|---|---|
| Web `npm test` | 302 passed (3 pliki) |
| Web `AUDIT_SHOW=1` audyt | 171 passed: nie został żaden znany błąd |
| `npm run check` | 0 błędów, 0 ostrzeżeń |
| Build `BASE_PATH=/coffeecalculator` | OK |
| Android `testDebugUnitTest` | 37 testów, 0 porażek; z `AUDIT_SHOW=1` też zielone |
| Android `assembleDebug assembleRelease lintDebug` | OK |
| Chrome headless, build zintegrowany | Soupacano 15,6 g: 6 przełączeń, kawa 15,6 g, woda 57 g, napój 123 g; długi przepis: link 216 znaków, odmowa schowka → komunikat, 3017 znaków JSON w polu, przycisk pobrania |

**Nie sprawdzone:** fizyczny telefon (Android i przeglądarka mobilna), bot na GitHubie (żadne zgłoszenie nie zostało wysłane), prefill formularza GitHub z `%20` i długimi polami, offline/N+1 (PR 06). Zapis pliku przez SAF na Androidzie zbudowany, nieuruchomiony na urządzeniu.

## PR 05 • Kontrakty, migracje i porównanie klientów

Baza: `bb5f30f` (main, v1.6.0). Gałąź `feat/data-contracts`.

**Zakres.**
- `shared/schema/`: JSON Schema 2020-12 dla przepisu, katalogu, młynków, wody, pliku przepisów (eksport/import, community), konfiguracji (ulubione i ostatnia konfiguracja) oraz komunikatów Wear. `README.md` opisuje obsługiwany podzbiór, semantykę i wersje.
- Kopia zapasowa ma dziś postać pliku przepisów v1, więc obejmuje ją `recipe-file.schema.json`. Pełna kopia (PR 09) i wpisy dziennika (PR 11) dostaną schemat razem z funkcją, zgodnie z planem.
- Definicje pól są wspólne:
  - web bierze nazwy pól importu z `recipe.schema.json`;
  - Kotlin ma test, że pola każdego modelu (`Recipe`, `Step`, `Source`, `Method`, `Group`, `Grinder`, `Descriptor`, `WaterRecipe`, `WaterSource`, `Concentrate`, `RecipeFile`, `SwissPrefs`, `Last`, `Kasuya`, `WearFrame`) są równe właściwościom schematu.
- Wersje:
  - dokumentu: `FILE_VERSION` = 1;
  - schematu: „Schema revision 1.” w `$comment`;
  - silnika obliczeń: `ENGINE` = 1 w `brew.ts` i `Brew.kt`, `engine` w wektorach właściwości.
- Nowszy plik dostaje czytelną odmowę: `FileError('newer', v)` w obu klientach i komunikat „Plik z nowszej wersji Dial (format N). Zaktualizuj aplikację. Nic nie zmieniono.”. Uszkodzony plik to `invalid`. Istniejące dane zostają nietknięte.
- Wektory właściwości `shared/test-vectors/properties.json`: 1200 przypadków (mulberry32, ziarno 20261221). Czytają je `web/src/lib/properties.test.ts` i `PropertiesTest.kt`. Tolerancja dla surowej retencji to 1e-9; wartości po kwantyzacji muszą być identyczne. Sekcja `nonFinite` trzyma znalezione przypadki brzegowe jako stałe regresje.

**Błędy znalezione i naprawione (najpierw test odtwarzający).**

| Błąd | Przed | Po |
|---|---|---|
| Web: import eksportu z Androida (`encodeDefaults` zapisuje `null`) | `"to": null` skalowane do 0 g. V60 Ultimate po imporcie `ok: false`, nie da się zaparzyć. Test „Android export” czerwony | `normalizeRecipe`: `null` = brak, nieznane pola usuwane; 57/57 przepisów daje ten sam napój i kroki |
| Oba klienty: nowsza wersja pliku | Ogólne „Niepoprawny plik” / „Błąd importu” | `FileError` `newer` z numerem wersji i komunikatem; testy web i Kotlin |
| Kotlin: mianownik 0 (napój przy proporcji = retencji, woda przy 1:0) | `Math.round(Infinity)` = `Long.MAX_VALUE`: dawka 9,2·10¹⁷ g (web: Infinity) | NaN dla dawki, wody i napoju w obu klientach |
| Kotlin: błędny tekst proporcji („abc”, „1,2,3”) | `Math.round(NaN)` = 0: wynik 0 g (web: NaN) | NaN w obu klientach |
| Razem w wektorach właściwości | Kotlin: 127 z 1200 przypadków niezgodnych z webem | 0 |

UI na tym nie traci: przy niepoprawnym wyniku obie platformy pokazują „—”, tarcza pokazuje wartość domyślną, a Start i Zapis są wyłączone. NaN nie trafia do tarczy.

**Testy.**
- Web: `npm test` 1522 testy w 6 plikach (audit, contracts, domain, properties, schema, session), `npm run check` 0 błędów, `npm run build` OK.
- Android: `testDebugUnitTest` 45 testów (nowe: `ContractsTest` 5, `PropertiesTest` 3), `assembleDebug assembleRelease lintDebug` OK.

**Ograniczenia.**
- Walidator schematów jest w teście webowym (podzbiór, bez zależności). Kotlin sprawdza zgodność pól modeli ze schematem, nie waliduje plików drugi raz.
- Nieznane pola są odrzucane przy odczycie, nie przechowywane. Ponowny eksport ze starszego klienta traci dane nowszego.
- Rekordy IndexedDB i sesja mają własne wersje (`v: 1`, rewizje z PR 03). Ich schemat przyjdzie z pełną kopią (PR 09).
- Brak testu na urządzeniu: komunikat odmowy na Androidzie zbudowany, nieuruchomiony na telefonie.

**Następny krok.** PR 06 (CI, Playwright, regresja wydania) po decyzji o PR 05.
