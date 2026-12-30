# Dial • Plan rozwoju dla agenta wykonawczego

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](roadmap/pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

**Cel pierwszego wydania.** Użytkownik może zmienić proporcję, zapisać przepis, wrócić do niego jutro i wysłać go innej osobie. Na każdym etapie dostaje te same wartości, kroki i instrukcje. Kolejne wydania pozwolą mu ocenić kawę, zmienić jeden parametr i znaleźć najlepsze ustawienie dla konkretnej paczki ziaren.

**Punkt odniesienia.** [maciejpiesio/coffeecalculator po PR #8](https://github.com/maciejpiesio/coffeecalculator/tree/e358f1a25293e63f3ae591c2482356c38e06a997), 20 grudnia 2026. Przy audycie katalog obejmował 18 metod i 57 receptur. Weryfikuj zachowanie na aktualnym HEAD. Liczby z audytu są przypadkami odniesienia, nie limitami ani stałymi aplikacji.

**Decyzje właściciela.** Bez QR, jego generatorów, skanera ani zależności instalowanych w tym celu. Telefon zachowuje Androida 16 i minSdk 36. Nie obniżaj wymagań i nie podnoś minimum zegarka do poziomu telefonu. Zachowaj osobny moduł Wear OS z minSdk 33. Udostępnianie obejmuje plik JSON, link i moderowany katalog GitHub.

**Granice projektu.** Zachowaj offline, PL/EN, jednostki metryczne i imperialne, Swiss Precision, wybór motywu oraz prywatność. Bez kont, obowiązkowego backendu, analityki, subskrypcji, chatbota i migracji frameworka. Nie planuj kolejnego redesignu ani hurtowego importu przepisów. Nie zmieniaj applicationId, kluczy podpisu, istniejących ścieżek PWA ani mechanizmu aktualizacji bez konkretnej potrzeby i osobnego uzasadnienia.

## Instrukcja startowa dla Claude Code lub Codexa

Pracuj w repozytorium maciejpiesio/coffeecalculator. Przeczytaj cały plan, AGENTS.md i CLAUDE.md, obejrzyj git status, najnowszy main, otwarte PR-y, instrukcje modułów i workflow CI. Zapisz SHA bazy. Zachowaj cudze i niezacommitowane zmiany. Jeśli zadanie jest już wdrożone, udowodnij to testem i pomiń duplikat. Zaczynaj od PR 01. Realizuj kolejne etapy zgodnie z zależnościami. Pracuj w odrębnych gałęziach i przygotowuj małe PR-y, które można niezależnie sprawdzić. Nie wykonuj merge ani release.

Dla każdego błędu najpierw dodaj test odtwarzający go na bieżącym kodzie. Następnie wprowadź minimalną poprawkę w obu klientach, dodaj testy zgodności i sprawdź regresje. Nie zmieniaj oczekiwań testu w celu ukrycia błędu. Decyzje projektowe niżej są proponowanymi domyślnymi rozwiązaniami. Gdy kod wymaga innego podejścia, zachowaj opisany efekt i udokumentuj różnicę. Jeśli sprzęt lub usługa są niedostępne, wykonaj pozostałe prace. Brak sprzętu odnotuj, nie deklaruj testu na urządzeniu.

Prowadź w gałęzi wykonawczej docs/roadmap-progress.md z numerem etapu, statusem, SHA, linkiem do PR, wykonanymi testami, ograniczeniami i następnym krokiem. Po przerwaniu sesji sprawdź faktyczny stan repo przed wznowieniem. Raportuj po polsku. Przy braku zapisu GitHub zachowaj commity i wyeksportuj git format-patch wyłącznie dla własnych zmian.

## Kolejność i zależności

**P0 • Stabilność przed kolejnym wydaniem.** PR 01 odtwarza błędy. PR 02 naprawia obliczenia i zapis, PR 03 chroni dane między kartami, PR 04 zachowuje cały przepis w community. PR 02 i 03 mogą powstawać niezależnie po 01. PR 04 korzysta z kontraktu 02. Nie czekaj z naprawą błędów na duży refaktor.

**P1 • Fundament i codzienne użycie.** PR 05 formalizuje dane, 06 wzmacnia CI, 07 naprawia Wear OS, 08 porządkuje źródła i młynki, 09 wprowadza kopie zapasowe, 10 usprawnia pracę podczas parzenia. PR 07 i 08 mogą startować po 02. PR 09 wymaga 05. PR 10 wymaga 02 i 03.

**P1 • Funkcje produktu.** PR 11 dziennik po 09 i 10, PR 12 sugestie po 08 i 11, PR 13 kreator po 04 i 05, PR 14 udostępnianie po 13. Zaplanuj od razu opcjonalne identyfikatory ziaren i wody, żeby historia nie wymagała przebudowy po etapie P2.

**P2 • Rozszerzenia.** PR 15 woda po 05 i 09, PR 16 ziarna po 11, PR 17 integracja wag po 07 i 11. Etap wag zacznij od rozpoznania dostępnego urządzenia i protokołu. Nie uzależniaj dostarczenia pozostałych funkcji od posiadania wagi.

## Mapa techniczna i decyzje wspólne

Źródła Kotlin telefonu znajdują się w android/app/src/main/java/app/coffeecalc/, zegarka w android/wear/src/main/java/app/coffeecalc/wear/, PWA w web/src/. Dane i wektory testowe pozostają w shared/. Zachowaj dwa natywne silniki z jednym zestawem przypadków. Logika obliczeń nie powinna zależeć od tekstu etykiet, wysokości ekranu ani bieżącego języka.

Oddziel przepis źródłowy, konfigurację użytkownika, wyliczony plan i niezmienny zapis parzenia. Przepis ma stabilne id i pochodzenie. Konfiguracja zawiera tryb wejścia, wartość kanoniczną oraz dokładną proporcję lub znacznik wartości domyślnej. Wyliczony plan przechowuje cele i odcinki dla bieżących parametrów. Historia przechowuje kopię tego, co faktycznie wyświetlono, z wersją obliczeń. Edycja katalogu nie zmienia historii.

## PR 01 • Testy odtwarzające błędy

Gałąź test/audit-regressions. Przejrzyj web/src/lib/domain.test.ts, session.test.ts, android/app/src/test oraz shared/test-vectors. Utwórz wspólne przypadki dla nowych regresji. Przechowuj wejście, oczekiwane wartości, tolerancję i powód testu. Gdy czerwony test blokuje niezależny merge, przenieś go do pierwszego commitu odpowiedniej poprawki. Nie wyłączaj CI.

**A01.** AeroPress WAC 2019, 30 g, zmiana na 1:4. W audycie wynik 200 g po zapisie i otwarciu zmieniał się w 180 g. Testuj kalkulator, zapis kopii, ponowne otwarcie, powtórzenie i odtworzenie sesji. Na każdym etapie wymagaj zgodności masy koncentratu, bypassu i wyniku.

**A02.** WAC 2017, 35 g, 1:2,1. W audycie 74 g wody współistniało z celem 90 g koncentratu. Sprawdź również wartości graniczne poniżej i powyżej wymaganej retencji. Żaden zaakceptowany wynik nie może być odrzucony po ponownym odczycie.

**A03.** V60 Hedrick 1-2-1, 20 g, ręcznie wpisane 16,25 lub 16.25. Po powrocie z „Ostatnio” oczekuj 325 g. Domyślne V60 Ultimate 30/500 musi dawać 500 g, nawet gdy widoczna proporcja jest zaokrąglona do 16,7.

**A04.** Przeprowadź cały bieżący katalog przez suggestUrl, parser formularza i toRecipe w izolowanym teście bez wysyłania zgłoszeń. W audycie 32 z 57 przepisów traciły parametry, 5 zmieniało końcową masę. Kontrolnie zwykły eksport/import JSON zachował 57 z 57. Test ma objąć obie drogi i oba klienty.

**A05.** Dwie karty jednego origin. A zapisuje przepis, B zapisuje inny ze starego stanu. Po przeładowaniu mają istnieć oba. Następnie pauza w A przed granicą kroku, oczekiwanie w B, wznowienie z B, zamknięcie A. Ani utraty danych, ani powtórzonego sygnału.

## PR 02 • Jeden wynik obliczeń dla podglądu, zapisu i timera

Gałąź fix/brew-consistency. Zmień lib/brew.ts, domain/Brew.kt, oba walidatory Recipes, routes/recipe/+page.svelte, ui/RecipeScreen.kt i model Last. Dzisiaj brewCup wylicza wynik z retencji, a scaleTo zmienia wodę bez odpowiedniej zmiany targetYield. Formatowanie ratioText przy odtwarzaniu obcina dokładność.

**Reguła masy.** Dla receptury z targetYield wyznacz retencję na gram jako (woda bazowa − bazowy koncentrat) / bazowa dawka. Dla pozostałych użyj absorption metody. Dla espresso stosuj yieldBased i nie odejmuj retencji drugi raz. Dla zadanej dawki i proporcji wylicz wodę wejściową, następnie koncentrat z nowej wody i retencji, a osobno lód i bypass proporcjonalnie do dawki. Wynik to suma uzysku, bypassu i lodu. Pokaż różnicę między szacunkiem a pomiarem. Jest to założenie modelu do zachowania spójności.

**Przykłady odbioru.** WAC 2019 przy 30/120 daje 80 g koncentratu i 120 g bypassu, razem 200 g. Oryginał 30/100 pozostaje 60 + 120 = 180. WAC 2017 ma bazowo 60 g retencji przy 35 g kawy. Po zaokrągleniu 73,5 g wody do 74 oczekuj około 14 g koncentratu i 180 g bypassu. Jeśli przepis ma jawny limit uniemożliwiający taką konfigurację, wyświetl powód zamiast zapisu niespójnego wyniku.

**Precyzja.** Nie parsuj na nowo liczby sformatowanej do wyświetlenia. Rozróżnij domyślną proporcję od ręcznej liczby równej jej zaokrąglonej prezentacji. Jednostki i przełączanie Kawa/Woda/Napój nie mogą zmieniać bazowych danych. Uzgodnij kolejność i tryb zaokrąglania w Kotlinie i TS. Ostatnie nalewanie ma dokładnie odpowiadać wodzie. Jawnie obsłuż brak liczby, NaN, nieskończoność, niepoprawny mianownik, zerowy koncentrat i niewykonalne porcje.

**Zapis.** Waliduj gotową kopię przed Start, zapisem, eksportem i odtworzeniem. Nie podmieniaj poprawnej poprzedniej sesji przy błędzie. Uszkodzone kopie zachowaj do odzyskania, bez cichego usunięcia. Poprzedniej intencji użytkownika nie zgaduj. Ostrzeżenia pojemności zachowaj zgodnie z bieżącą decyzją produktu. Nie zmieniaj ich arbitralnie w blokady. Test odbioru obejmuje A01–A03, iced 20/240 + 60 lodu, espresso 20/40, 4:6 oraz własne przepisy.

## PR 03 • Ochrona danych i jeden timer w wielu kartach

Gałąź fix/pwa-storage-session. Punkty wejścia w lib/settings.svelte.ts, lib/swiss.svelte.ts, lib/session.ts, routes/+layout.svelte i routes/mine. Obecny zapis całej listy ze starej pamięci karty zastąp operacjami na pojedynczym id. Użyj transakcji IndexedDB dla receptur, sesji i historii. Małe niezależne preferencje mogą pozostać lokalne.

**Migracja.** Zrób wersjonowany odczyt cc.mine, cc.settings i cc.swiss.v1*. Najpierw walidacja i kopia, potem zapis transakcyjny, weryfikacja liczby rekordów i znacznika migracji. Dopiero wtedy przełącz źródło odczytu. Nie usuwaj starej kopii w tym wydaniu. Testuj przerwany zapis, wznowienie i powtórne uruchomienie. Zablokuj ciche nadpisanie nowszych danych przez starą kartę, sygnalizuj konieczność odświeżenia starego klienta.

**Współbieżność.** Rekord ma id i monotoniczną rewizję. Różne id mogą być dodane równolegle. Konflikt tego samego id wymaga świadomego wyboru lub zachowania obu wersji. Kasowanie nie może zostać cofnięte przez spóźniony zapis. BroadcastChannel rozgłasza zmianę, po której klient czyta aktualny rekord. Bez tego API odświeżaj przy focus, pageshow i zmianie widoczności. Rozwiązanie działa w obrębie tego samego origin. GitHub Pages i własna domena nie współdzielą pamięci.

**Sesja.** Utrzymuj id sesji, rewizję, aktywny czas, przesunięcie planu i ostatnią obsłużoną granicę. Użyj Web Locks, gdy są dostępne, oraz transakcyjnej dzierżawy z numerem generacji jako fallbacku. Wyłącznie aktualny właściciel emituje dźwięk i wibrację. Pauza, Dalej i Koniec są idempotentne. Uśpiona karta po powrocie nie może nadpisać zakończonej sesji. Po awarii właściciela inna karta przejmuje stan bez odtwarzania zaległych sygnałów.

**Odbiór.** A05, równoczesny start, konflikt edycji, kasowanie, awaria transakcji, quota exceeded, brak API i odświeżenie offline. Przy niedostępnym trwałym zapisie wyświetl jawny tryb tymczasowy oraz opcję eksportu. Nie przedstawiaj działania w pamięci jako udanego zapisu.

## PR 04 • Community bez utraty parametrów

Gałąź fix/community-roundtrip. Zmień lib/community.ts, domain/Community.kt, .github/ISSUE_TEMPLATE/recipe.yml, scripts/community/issue-to-recipe.mjs, odpowiednie workflow i testy. Stary formularz pozostaje czytelny. Nowe zgłoszenie przekazuje wersjonowany obiekt JSON w wyznaczonym polu. Gdy odnośnik przekracza przyjęty budżet długości, udostępnij kopiowanie treści lub plik z instrukcją wklejenia. Nie obcinaj danych.

Przenieś parametry bypass, targetYield, minDose, maxDose, maxWater, ice, grindUm, czasy, języki, tytuł, źródło i każdy krok z at, to, tempC, valve i durationSec. Zachowaj oryginalnego autora oddzielnie od osoby zgłaszającej. Id community pochodzi ze zgłoszenia. Zgłoszenie nie może samo nadać sobie statusu weryfikacji. Parser odrzuca zły format z czytelnym wskazaniem pola. Zatwierdzanie publicznego przepisu pozostaje moderowane i niezależne od prywatnego zapisu.

**Odbiór.** Pełne porównanie pól po normalizacji wyłącznie jawnych różnic id i zaufania. Weryfikuj także wynik i oś czasu. Obecne wartości dla domyślnych przepisów wynoszą 1100 g dla Cold Brew Concentrate, 140 g dla Different AeroPress, 180 g dla WAC 2019, 172 g dla Soupacano oraz 270 g dla WAC 2017. Sprawdź Switch z temperaturą i zaworem oraz V60 z czasem nalewania. Nie publikuj testowych issues w prawdziwym repo.

## PR 05 • Kontrakty, migracje i porównanie klientów

Gałąź feat/data-contracts. Utwórz shared/schema/ z opisem przepisów, metod, profili młynków, wody, konfiguracji, kopii zapasowej, wpisów dziennika i komunikatów Wear. Współdziel definicje pól zamiast kopiować modele. Wybierz JSON Schema 2020-12 i udokumentuj obsługiwany podzbiór. Dla struktur wprowadzanych później dodawaj finalny schemat razem z funkcją. Unikaj pustych modeli bez konsumenta.

Zdefiniuj semantykę jednostek, kolejność i sumaryczne cele kroków, wiele zdarzeń w tej samej sekundzie, ostatni krok w timeSec, pola opcjonalne, brak wartości i zachowanie wobec nieznanych pól. Rozróżnij wersję dokumentu, wersję schematu oraz wersję silnika obliczeń. Obsłuż dotychczasowe version: 1. Nieznana nowsza wersja daje czytelną odmowę i zachowanie oryginału. Nie przepisuj automatycznie całej bazy po błędzie.

Wygeneruj deterministyczne testy właściwości z utrwalonym ziarnem losowym. Uruchom co najmniej 1000 wspólnych kombinacji na PR. Uwzględnij małe dawki, połówki, duże partie, zimne parzenie, różnice językowe, skalowanie kroków i zmianę trybu. Kotlin i TS mają czytać ten sam zbiór. Dla celów wyświetlanych po kwantyzacji wymagaj identyczności. Dla surowych obliczeń uzgodnij tolerancję i zapisz ją w wektorze. Każdy znaleziony przypadek brzegowy zostaw jako stały test regresji. Wymagaj, by każda konfiguracja dopuszczona do zapisu dawała się ponownie wczytać.

## PR 06 • CI, widoki i regresja wydania

Gałąź ci/product-regression. Rozszerz .github/workflows/ci.yml, zachowując istniejące testy, buildy debug/release, R8, publikację Pages i ścieżkę /coffeecalculator/. Rozdziel wyniki schematów, web, Androida, lint i testów interfejsu. W pierwszej kolejności zablokuj nowe błędy lint, opisz istniejące ostrzeżenia. Nie wyciszaj ich zbiorczo.

**Web.** Playwright uruchamia aplikację ze zbudowanych plików pod prawdziwym prefiksem. Testuj pierwszy start, wybór sprzętu, wyszukiwanie, ulubione, ustawienie proporcji, edycję, timer, własne przepisy, dwie karty, import, eksport, wodę i offline. W osobnym scenariuszu zainstaluj wersję N, zapisz dane, rozpocznij sesję, udostępnij N+1, odśwież i sprawdź zachowanie sesji oraz późniejszy start bez sieci. Zweryfikuj osobno tryb standalone na urządzeniu.

**Android.** Dodaj testy Compose UI na emulatorze API 36 dla kluczowych ścieżek, odmowy powiadomień, obrotu, powrotu z widżetu i odzyskania sesji. Użyj wstrzykiwanego zegara i kontrolowanych danych. Osobno testuj moduł wear. Szybki zestaw uruchamiaj na PR, długie testy odtwarzania i pełną macierz zrzutów okresowo. Nie oznaczaj testów instrumentacyjnych jako zaliczonych, gdy nie znaleziono żadnego testu.

**Regresja graficzna.** Utrwal zrzuty domu, konfiguracji V60, aktywnego timera, błędów, wody i dziennika. Przypnij rozmiar, font, język, czas i dane. Pokryj 320×568, 390×844, 412×915, widok poziomy, desktop, jasny/ciemny i tekst 200%. Maskuj jedynie elementy systemowe. Raportuj obraz porównawczy oraz różnicę rozmiaru APK telefonu, osadzonego APK Wear i zasobów web po kompresji. Aktualizacja wzorca wymaga wyjaśnienia. Nawigację klawiaturą i TalkBack sprawdź poza porównaniem obrazów.

## PR 07 • Wear OS i niezawodność sesji

Gałąź fix/wear-session. Kod telefonu obejmuje wear/WearFrame.kt, wear/WearSync.kt, timer/TimerState.kt, timer/TimerService.kt i ui/SessionScreen.kt. Na zegarku sprawdź Wear.kt, MainActivity.kt i Installer.kt w module wear. Telefon nadal oblicza recepturę. Zegarek prezentuje stan i wysyła intencje użytkownika.

**Prezentacja.** Przygotuj na telefonie wspólny model bieżącego kroku dla zegarka, Live Update i aplikacji. Priorytet mają docelowa masa, czynność, pozycja zaworu, temperatura, długość nalewania i pozostały czas. Przy espresso pokaż końcowy uzysk od pierwszej sekundy. Dla kroku bez masy wyświetl konkretną czynność. Nie zastępuj jej samym numerem. Zadbaj o PL/EN i jednostki wybrane na telefonie. Długie instrukcje udostępnij po rozwinięciu.

**Protokół.** Zachowaj zgodność z poprzednim klientem podczas aktualizacji. Wprowadź protocolVersion, sessionId, revision, identyfikator kroku i zdarzenia. Pause/Resume niech niosą commandId oraz oczekiwany id sesji. Telefon odpowiada stanem i potwierdzeniem. Powtórzenie nie wykonuje operacji drugi raz. Opóźniona komenda starej sesji nie zmienia nowej. Wiadomość kieruj do sparowanego źródła sesji. Gdy wiadomości przychodzą w innej kolejności, wygrywa nowsza rewizja tej samej sesji. Po reconnect pobierz aktualny stan, bez lawiny wibracji. Dla starszego protokołu bez id nie stosuj niejednoznacznych akcji do nowej sesji.

**Zegar.** Nie porównuj bezpośrednio zegarów monotonicznych różnych urządzeń. Wykorzystaj przesłany czas pozostały i punkt synchronizacji, uwzględnij opóźnienie i rozjazd zegarów. Przy utracie połączenia oznacz stan jako nieaktualny. Po wyczerpaniu znanego czasu nie wymyślaj następnego kroku. Wibracje deduplikuj po id sesji i granicy. Zapewnij powrót z pauzy po ubiciu procesu i po restarcie urządzenia.

**Odbiór sprzętowy.** Emulatory wystarczają do testu interfejsu i symulacji transportu. Na rzeczywistej parze sprawdź instalację, aktualizację, pauzę z obu stron, wyłączenie łączności, wznowienie, dwie sesje tego samego przepisu, powiadomienia i wygaszony ekran. Przy braku sprzętu przygotuj instrukcję ręczną i oznacz status BLOCKED. W README opisz wymagania telefonu oraz zegarka, instalację i ograniczenia.

## PR 08 • Wiarygodność receptur i kalibracja młynków

Gałąź feat/grinder-calibration. W audycie 8 z 57 przepisów miało verified=true, a 13 nie miało URL. Te wartości opisują metadane. Nie traktuj ich jako liczby poprawnych albo błędnych receptur. Rozdziel wiarygodność proporcji, harmonogramu, temperatury i ustawienia młynka. Wyróżnij źródło pierwotne, wtórne, adaptację, przepis ogólny i niezweryfikowane dane. Własną adaptację pokaż razem z autorem pierwowzoru i opisem odstępstw.

**Audyt źródeł.** Utwórz raport brakujących pól i martwych linków. Najpierw sprawdź materiały Hedricka o SOUP i Zuppa Lunga, V60, przepisy mistrzowskie oraz instrukcje producentów. Przy filmach przechowuj odnośnik, czas fragmentu i datę sprawdzenia. Rozróżnij przedział autora i domyślną wartość timera. Nie dopisuj cytowań ani oznaczenia verified na podstawie samego tytułu. Przepis ogólny może pozostać bez linku. Aktualizuj README, aby nie obiecywało źródła dla każdej pozycji. Kontrolę odnośników wykonuj osobno od deterministycznych buildów offline.

**Młynki.** Model z shared/data/grinders.json i grindSetting wykorzystuje liniowe µm na krok. Oznacz go jako szacunkowy fallback. Nie utożsamiaj skoku regulacji z pomiarem rozkładu cząstek. Dodaj profil sprzętu, wariant osi, sposób ustalenia zera, jednostkę, zakres mechaniczny, sposób zapisu obrotów, tabelę konkretnych wskazówek autora i empiryczne punkty pomiarowe ze źródłem. Dla C40 rozdziel standard i Red Clix. Dla ZP6 zapisuj nastawę zgodną z podziałką modelu.

Kolejność rekomendacji: ustawienie zapisane dla danego ziarna i urządzenia, bezpośrednia wskazówka do przepisu na tym modelu, wiarygodna tabela empiryczna, orientacyjny zakres liniowy. Interpoluj tylko wewnątrz udokumentowanego zakresu danej konfiguracji. Nie ekstrapoluj precyzyjnych klików. Wyświetl podstawę wyniku. Dodaj ręczną korektę ze znakiem, reset, podgląd wartości przed i po oraz możliwość korekty osobno dla metody. Nie stosuj korekty dwukrotnie do rzeczywistego ustawienia z dziennika.

**Odbiór.** Dla kontrolnej rekomendacji 20–25 klików C40 korekta +2 daje 22–27. Po zmianie na Red Clix korekta nie przechodzi automatycznie. Sprawdź wartości ujemne, granice urządzenia, brak pomiarów, nietypowe oznaczenia i ponowne otwarcie wpisu po aktualizacji tabeli. Dane kontrolne są przykładami testowymi, nie zaleceniami parzenia.

## PR 09 • Pełna kopia danych i bezpieczne usuwanie

Gałąź feat/portable-backup. Zachowaj dotychczasowy eksport samych receptur. Dodaj osobny pełny eksport obejmujący ustawienia, kolejność sprzętu, ukryte metody, ulubione, własne receptury, korekty młynków i ostatnią konfigurację. Rozszerz go w PR 11, 15 i 16 o nowe byty. Nie eksportuj aktywnego timera, kluczy parowania ADB, prywatnych danych urządzeń, uprawnień, lokalnych ścieżek, identyfikatorów powiadomień ani cache.

**Przywracanie.** Rozpoznaj rodzaj i wersję pliku. Zanim zmienisz dane, pokaż podsumowanie, konflikty i pominięte pola. Domyślne scalanie jest idempotentne. Pozwól zachować obie konfliktujące wersje z aktualizacją wszystkich referencji. Zastąpienie wymaga potwierdzenia i przygotowania kopii poprzedniego stanu. Przy błędzie zachowaj bazę sprzed operacji. Dane nieznanej nowszej wersji pozostaw bez zmian. Udostępnij odzyskanie kopii uszkodzonych danych zamiast ukrywania ich w storage.

Wprowadź „Cofnij” dla usuniętej receptury i późniejszych wpisów dziennika. Przywracaj ten sam id, kolejność i powiązania. Przetestuj serię usunięć i restart. Testy między platformami obejmują Android → web → Android, powtórny import, przerwany zapis, plik częściowo uszkodzony, wyłączone community i brak wolnego miejsca. Przed eksportem przypomnij, że pełny plik zawiera prywatne notatki.

## PR 10 • Udogodnienia na co dzień

Gałąź feat/brew-workflow. Zachowaj jeden dominujący skrót ostatniego parzenia. Dodaj rozwijane ostatnie pięć faktycznie rozpoczętych konfiguracji. Otwarcie ekranu nie zmienia historii. Powtórz odtwarza parametry bez auto-startu, również przy zmianie query string na tej samej trasie. Sprawdź nawigację A → B → Powtórz bez odświeżenia strony. Reset przywraca tryb, dawkę, oryginalną proporcję i ustawienia 4:6 bez kasowania kopii lub kalibracji sprzętu.

**Wyszukiwarka.** Dodaj aliasy AP, Aero Press, FP, French Press, V-60, SOUP, ORB, OXO i 4:6. Dopasuj krótkie aliasy jako pełne tokeny. Zachowaj wyszukiwanie autorów, diakrytyków oraz 121. Wyniki nie mogą ujawniać treści wyłączonego community.

**Start.** Opcjonalne 3–2–1 i komunikaty głosowe domyślnie wyłączone. Anulowanie odliczania nie tworzy wpisu ani nie uruchamia zegarka. Czas zero licz od końca odliczania. Użyj lokalnej syntezy mowy, gdy jest dostępna. Bez wysyłania treści do zewnętrznej usługi. Jeśli brakuje lokalnego głosu, zachowaj tekst i wibracje. Bez podwójnego sygnału po pauzie lub powrocie z tła.

**Rzeczywisty koniec.** Oddziel planowany czas, aktywny czas timera, czas ścienny od startu i ręcznie potwierdzony koniec spływu. W przelewach umożliwiaj wcześniejsze zakończenie oraz „Nadal spływa” po planowanym końcu. Zapamiętaj rzeczywisty moment. Nie zmieniaj automatycznie czasu źródłowej receptury. Gdy użytkownik nie potwierdził wyniku, pozostaw pomiar pusty. Sprawdź V60 3:45 zakończone po 3:28 oraz po 4:10. Pominięcie kroku nie zwiększa rzeczywistego czasu. Nie wymagaj potwierdzenia spływu przy espresso ani cold brew.

## PR 11 • Brew Journal

Gałąź feat/brew-journal. Dziennik ma skrócić drogę do kolejnej dobrej kawy. Po zakończeniu pokaż „Oceń”, „Zapisz”, „Pomiń”. Ocena i notatka są opcjonalne. Zapisu dokonuj raz na sessionId. Pomiń nie tworzy wpisu ani nie zmienia stanu ziaren. Zachowaj możliwość późniejszego ręcznego dodania próby.

**Model.** BrewEntry zawiera id, sessionId, rozpoczęcie i zakończenie w UTC, lokalną datę lub strefę, metodę, id i wersję przepisu, kopię kroków i parametrów, dawkę, wodę, lód, bypass, temperatury, uzysk szacowany i zmierzony osobno, czasy z PR 10, młynek, nastawę zaleconą i rzeczywistą, opcjonalne beanId i waterProfileId z kopią nazw i parametrów, ocenę 1–5, znaczniki smaku, notatkę, status i wersję schematu. Nie przypisuj braku oceny do zera.

**Przechowywanie.** Android używa lokalnej relacyjnej bazy z migracjami, preferencyjnie Room po sprawdzeniu zgodności projektu. PWA korzysta z IndexedDB. Nie trzymaj rosnącej historii w pojedynczym JSON preferencji. Dodaj indeksy po dacie, ziarnach i metodzie. Użytkownik może przejść do historii z Moich. Zapewnij widok szczegółów, edycję własnych pomiarów, usuwanie z cofnięciem, filtrowanie po dacie, ziarnie, metodzie, ocenie i młynku oraz powtórzenie zachowanej konfiguracji.

**Porównanie.** Pozwól wybrać dwa parzenia albo dwie receptury. Pokaż różnice w dawce, proporcji, temperaturze, wodzie, mieleniu, czasie i krokach. Wspólną jednostkę stosuj wyłącznie w prezentacji. Klików różnych młynków nie odejmuj od siebie. Oznacz zmiany metody i ziarna utrudniające interpretację. Po usunięciu przepisu bazowego starszy wpis nadal jest czytelny i można utworzyć z niego kopię.

**Odbiór.** Dwa tapnięcia Zapisz dają jeden wpis. Anulowana, pominięta i zakończona sesja zachowują się odmiennie. Przy 1000 wpisów historia ładuje się stronami bez wczytywania wszystkich kroków. Zmiana języka i jednostek nie modyfikuje pomiarów. Backup przywraca pełny wpis i relacje. Testuj usunięcie powiązanego przepisu oraz zmianę wersji aplikacji.

## PR 12 • Dial In

Gałąź feat/dial-in. Zbuduj lokalny silnik reguł z identyfikatorami, wersją i krótkim uzasadnieniem po polsku i angielsku. Wejścia to metoda, sprzęt, ziarno, rzeczywiste parametry, opcjonalny czas spływu, ocena i odczucia. Rozróżnij kwaśność, gorycz, cierpkość, zbyt małą lub dużą intensywność, szybki i wolny przepływ. Pozwól odróżnić przyjemną kwasowość od niepożądanej.

Zwróć jedną hipotezę i jedną zmianę głównej zmiennej. Pokaż wartość przed i po, uzasadnienie, ograniczenia i przycisk „Wypróbuj”. Dodatkowe przeliczenia wynikające z tej samej proporcji oznacz jako pochodne. Przy sprzecznych objawach poproś o wskazanie priorytetu lub zaproponuj próbę kontrolną. Bez wiarygodnej kalibracji podawaj kierunek zmiany zamiast fałszywie precyzyjnej liczby klików. Nigdy nie zapisuj korekty ani nowej receptury bez działania użytkownika.

**Przykład testowy.** Przy tej samej kawie i V60, odnotowanej cierpkości oraz długim spływie reguła może zaproponować grubsze mielenie na C40 z 23 do 25 klików. Pozostałe wartości są zamrożone. W kolejnym wpisie połącz próbę z poprzednią oraz zapisz „lepiej / gorzej / bez różnicy”. Nie przedstawiaj wyniku jako dowodu przyczynowości. Dla immersji nie stosuj automatycznie reguł czasu spływu V60.

Testuj deterministyczność na wspólnych danych, brak młynka, przeciwny kierunek skali, skrajne nastawy, brak oceny i brak poprzedniej próby. Nie zalecaj tego samego nieudanego eksperymentu w pętli. W historii pokaż, która zmienna została zmieniona.

## PR 13 • Kreator własnych receptur

Gałąź feat/recipe-editor. Dodaj „Nowy przepis”, „Duplikuj” i „Edytuj własny”. Źródła wbudowane i community pozostają bez zmian. Użytkownik wybiera metodę, dawkę, wodę lub uzysk, temperaturę, mielenie, czas, ograniczenia sprzętu i ewentualne dodatki. Nie wymagaj wprowadzenia mikronów, jeśli użytkownik zna wyłącznie ustawienie młynka. Wersjonuj nowy wariant danych i przewiduj czytelną prezentację nieznanej wartości.

**Kroki.** Dodawanie, duplikowanie, zmiana kolejności uchwytem i przyciskami, usuwanie z cofnięciem. Obsłuż nalewanie, czekanie, mieszanie, swirl, pressing, zmianę temperatury, zawór, lód, bypass i własny tekst. Edycja czasu w m:ss lub h:mm:ss. Rozróżniaj czas od startu i czas czynności. Pozwól wpisać dolewkę albo cel sumaryczny, przechowuj jednolity format. Przesunięcie kroku wymaga aktualizacji czasu albo widocznego konfliktu. Nie gub równoczesnych zdarzeń ani kroku końcowego.

**Podgląd.** Wyświetl czytelną oś czasu, sumę wody, prognozowany napój, cel główny oraz ostrzeżenia przy konkretnym polu. Własny przepis może mieć tekst jednego języka z jawnym fallbackiem. Zachowaj źródło i autorstwo kopii. Oddziel lokalny szkic od gotowych receptur. Odzyskaj szkic po zamknięciu. Zmiana aktywnego przepisu tworzy nową wersję dla przyszłych sesji.

**Odbiór.** Odtwórz V60 pięciu nalań, Switch 90/70 °C, espresso z końcowym celem i WAC z bypassem. Każdy wariant przechodzi zapis, ponowne otwarcie, skalowanie, timer i eksport. Błędne czasy, ujemna dolewka lub niezgodny ostatni cel blokują tylko zatwierdzenie wadliwego szkicu. Użytkownik może go poprawić bez utraty treści.

## PR 14 • Udostępnianie plikiem i linkiem

Gałąź feat/recipe-sharing. Udostępniaj jedną recepturę przez systemowy arkusz, pobranie JSON lub skopiowanie linku. Zachowaj istniejące URL wbudowanych receptur. Prosty odnośnik przenosi id i opcjonalną konfigurację. Dla prywatnej receptury zapakuj wyłącznie publiczne dane przepisu w wersjonowany fragment URL. Zanim użytkownik udostępni, pokaż zakres przekazywanych danych. Link jest czytelny dla każdego odbiorcy i nie stanowi szyfrowania.

Obsłuż Android App Links na kontrolowanej domenie dopiero po potwierdzeniu konfiguracji domeny i powiązania aplikacji. Zawsze zapewnij otwarcie w PWA i ręczny import pliku. Nie zakładaj instalacji Androida. Nie wysyłaj danych do skracaczy linków. Określ limit długości na podstawie prób z docelowymi aplikacjami. Zbyt długi link skutkuje ofertą pliku. Nie twórz infrastruktury przechowywania publicznych receptur poza istniejącym community.

Import otwiera podgląd pełnego przepisu z autorem i źródłem. Dostępne akcje to rozpoczęcie, zapis kopii i anulowanie. Nie otwieraj automatycznie linków do źródeł. Nie importuj ustawień, aktywnej sesji ani notatek z dziennika. Sprawdź zgodność PL/EN, spacje, polskie litery, uszkodzony fragment, nieznaną wersję, brak sieci po instalacji, użytkownika bez aplikacji i ponowny import tego samego przepisu.

## PR 15 • Water Lab

Gałąź feat/water-lab. Rozwijaj lib/water.ts i domain/Water.kt z zachowaniem obecnych receptur z wody destylowanej i dwóch soli. Dodaj profile wody wejściowej, docelowej i koncentratów. Wewnętrznie stosuj ppm jako CaCO₃ dla GH i KH. Wyświetlaj również °dH i gpg. Nie utożsamiaj TDS z GH ani KH. Podawaj założenia, objętość końcową i jednostkę każdego składnika.

**Tryb mieszania.** Dla dwóch źródeł i udziału f stosuj dla obu parametrów C = f × A + (1 − f) × B. Sprawdź, czy jeden udział spełnia oba cele. Gdy nie, pokaż uzyskiwane wartości i różnicę. Obsłuż identyczne źródła, równy jeden parametr, zerową twardość, ujemne wejścia i cele poza zakresem. Dla RO pozwól wpisać zmierzone parametry zamiast przyjmować bezwarunkowo zero.

**Tryb korekty.** Uwzględnij objętość wypieraną przez koncentraty. Dla każdego parametru suma iloczynów objętości i stężeń składników musi odpowiadać iloczynowi objętości końcowej i celu. Suma objętości ma równać się partii. Nie dopuszczaj ujemnych ilości. Jeżeli potrzebne jest rozcieńczenie, pokaż je przed mineralizacją. Rozróżnij gramy, mililitry i założenie o gęstości roztworu. Ostrzegaj, gdy dawka jest poniżej rozdzielczości ustawionej wagi. Proponuj większą partię albo koncentrat.

**Rozszerzenie wapń/magnez.** Wprowadź osobne stężenia jonów wyłącznie z udokumentowanymi przelicznikami, jawnie podaną postacią soli i niezależnym sprawdzeniem obliczeń. Nie wyprowadzaj proporcji Ca/Mg z samego GH. Każdy nowy składnik wymaga weryfikacji zastosowania spożywczego i źródeł. Nie przypisuj profilom automatycznej zgodności z konkretnymi ekspresami. Import etykiety wykonaj jako opcjonalny ostatni krok. Najpierw wprowadzanie ręczne i formularz przeliczeń. Wynik rozpoznawania wymaga potwierdzenia wartości i jednostek.

**Odbiór.** 500 ml wody 100/40 i 500 ml 0/0 daje litr 50/20. Z tych samych źródeł samym mieszaniem nie uzyskasz 50/30. Dla 1 l celu 60/23 z zerowej bazy i dwóch niezależnych koncentratów 1000 ppm oczekuj 60 i 23 ml oraz 917 ml bazy przy modelu objętościowym. Sprawdź również bazę niezerową, różne stężenia i wyniki po zaokrągleniu. Profil można przypisać do wpisu dziennika i odtworzyć po zmianie ustawień.

## PR 16 • Biblioteka ziaren

Gałąź feat/beans. Rozdziel opis kawy od konkretnej paczki. Coffee zawiera palarnię, nazwę, kraj, region, odmianę i obróbkę. Bag przechowuje id kawy, masę początkową, datę palenia, otwarcia, archiwizacji i notatki. Pozwól szybko dodać paczkę z samą nazwą i masą. Użytkownik bez ewidencji ziaren nadal parzy bez dodatkowych kroków.

Zużycie zapisuj jako zdarzenie z id wpisu, masą i przyczyną. Zapis parzenia i zdarzenia ma być atomowy. Ponowny zapis lub import nie odejmuje dawki drugi raz. Zmiana dawki przelicza różnicę, zmiana paczki przenosi zużycie. Przy usunięciu wpisu zapytaj, czy skorygować stan fizyczny. Odróżnij kawę wypitą, zmarnowaną i korektę inwentaryzacji. Nie ukrywaj rozbieżności przez automatyczne zerowanie ujemnego stanu.

Pokaż ostatnią i najlepiej ocenioną próbę dla paczki oraz metody. Przy remisie preferuj nowszą ocenioną próbę. Oznacz liczbę ocen i umożliw ręczne przypięcie. Nie przypisuj nowej paczce wyniku innej partii bez informacji o pochodzeniu. Przycisk „Powtórz” przywraca parametry po sprawdzeniu aktualnego sprzętu.

**Odbiór.** Paczka 250 g, dawka 20 g, zapis dwa razy daje 230 g. Zmiana dawki na 18 g daje 232 g. Przy świadomym wycofaniu zużycia wraca 250 g. Eksport/import nie zmienia bilansu. Archiwizacja nie usuwa dawnych wpisów. Powiązania działają zarówno z istniejącym przepisem, jak i z jego historyczną kopią.

## PR 17 • Połączenie z wagą Bluetooth

Gałąź feat/scale-integration. Najpierw zapisz decyzję techniczną w docs/adr. Wybierz model wyłącznie na podstawie dostępnego sprzętu, udokumentowanego interfejsu i możliwości testów. Ustal kompatybilność Androida i przeglądarek, koszt utrzymania, licencję i wymagane uprawnienia. Nie deklaruj obsługi wagi na podstawie samego wykrycia urządzenia. Jeśli brak urządzenia lub dokumentacji, dostarcz testowy symulator i wykaż blokadę wdrożenia sterownika.

Interfejs ScaleProvider udostępnia stan połączenia, masę w gramach, czas próbki, jej aktualność i obsługiwane funkcje. Zaimplementuj wariant ręczny oraz testowy strumień próbek. Pierwsza integracja sprzętowa tylko do odczytu. Nie uruchamiaj automatycznie tary i nie steruj sprzętem bez jawnej akcji. Przechowuj rzeczywisty wynik oddzielnie od prognozy. Po utracie połączenia oznacz odczyt jako nieaktualny i natychmiast przywróć ręczne parzenie bez resetu timera.

Przetestuj odmowę uprawnień, niedostępne API, uśpienie aplikacji, szum, nieaktualną próbkę, rozłączenie i powrót. Odbiór sterownika wymaga próby na rzeczywistej wadze i porównania z jej wyświetlaczem. Bez tego pozostaw integrację poza domyślną ścieżką. Wear OS w dalszym ciągu odzwierciedla sesję telefonu.

## Procedura odbioru każdego PR

**Kontrola bazowa.** Zapisz wersje Node, JDK, Gradle i Android SDK. Użyj wrappera repozytorium i aktualnego lockfile. Porównaj stan przed i po. Polecenia startowe poniżej dostosuj do obecnych nazw zadań, zachowując zakres sprawdzenia.

```bash
git status --short
git rev-parse HEAD
(cd web && npm ci && npm run check && npm test && BASE_PATH=/coffeecalculator npm run build)
(cd android && ./gradlew testDebugUnitTest assembleDebug assembleRelease lintDebug)
git diff --check
```

Dla zmian UI uruchom również aktualny zestaw E2E i connectedDebugAndroidTest przy dostępnym emulatorze. Dla Wear sprawdź osobno kompilację i testy modułu zegarka. Weryfikuj liczbę uruchomionych testów. Nie używaj prywatnych danych w fixture’ach, logach i zrzutach. Nie wysyłaj plików do produkcyjnych usług na potrzeby testu.

**Definicja ukończenia.** Powiązany test błędu przechodzi w obu silnikach. Wsteczna zgodność jest sprawdzona na danych poprzedniej wersji. Brak utraty informacji podczas zapisu i ponownego odczytu. UI działa w PL/EN i obu układach jednostek. Nowa funkcja nie wymusza połączenia, jeśli jej istota tego nie wymaga. Zmiany danych mają ścieżkę odzyskania i test przerwanej migracji. README, CLAUDE.md i dokumentacja modułu odpowiadają faktycznemu zachowaniu. Telefon nadal wymaga API 36. Repo nie zawiera implementacji QR.

**Raport dla właściciela.** Podaj cel, SHA, odnośnik do PR, zakres i uzasadnienie, wynik przed i po, liczbę testów, status PASS / FAIL / BLOCKED / pominięto z uzasadnieniem, urządzenia, zrzuty, wpływ na rozmiar, migrację i rollback. Oddziel test na urządzeniu od symulacji i przeglądu statycznego. Jeśli zmiana modyfikuje zapis, wyjaśnij skutki powrotu do poprzedniego klienta. Sam revert kodu może nie odwrócić migracji danych.

## Pierwszy cel do demonstracji

Zacznij od A01–A05 i PR 01–04. Demonstracja gotowości polega na przygotowaniu konfiguracji WAC, zapisaniu jej, odtworzeniu po restarcie i przekazaniu przez oba formaty bez zmiany wyniku. Pokaż następnie dwa niezależne zapisy w różnych kartach i wspólną pauzę. Dopiero po spełnieniu tych warunków traktuj wydanie stabilizacyjne jako gotowe do decyzji właściciela.

Docelowy scenariusz produktu łączy paczkę ziaren, C40, profil Holy Water i V60 Hedricka. Użytkownik odnajduje poprzednią ocenioną próbę, zmienia jedną nastawę, prowadzi sesję na telefonie lub z podglądem na zegarku, rejestruje faktyczny czas, porównuje wynik i odzyskuje całą historię z kopii. Ten scenariusz jest testem integracyjnym końcowego wydania.
