# Test na telefonie — Tarcza 0.31.0-preview

Wariant **preview** = kod jak w wersji release (R8), podpis kluczem testowym, osobna nazwa pakietu
`io.github.jack4b.shield.preview` (nie koliduje z przyszłą wersją z F-Droid).

> ⚠️ Kolejny build z innej sesji może mieć inny klucz testowy → aktualizacja wymaga odinstalowania
> (Historia i reguły zostaną usunięte — wcześniej zrób eksport reguł: Reguły → ⋮ → Eksportuj).

## 1. Instalacja (Realme UI / Android 16)

1. Pobierz `Tarcza-0.31.0-preview.apk` i otwórz go z **Pliki** (Menedżer plików).
2. Zezwól tej aplikacji na **instalowanie nieznanych aplikacji** (system zapyta sam).
3. **Play Protect blokuje instalację** („Aplikacja została zablokowana, aby chronić urządzenie”) — to
   *rozszerzona ochrona przed oszustwami*: aplikacje z pliku/przeglądarki/komunikatora, które proszą o
   dostęp do powiadomień, są blokowane bez opcji „zainstaluj mimo to”. Obejścia:
   - **A (na telefonie):** Sklep Play → awatar → **Play Protect** → ⚙ → wyłącz *Skanuj aplikacje za pomocą
     Play Protect* → zainstaluj APK → **od razu włącz skanowanie z powrotem** (przy ewentualnym ostrzeżeniu
     wybierz „Zachowaj”).
   - **B (komputer):** Opcje programisty → Debugowanie USB → `adb install tarcza-0.4.0-preview.apk`
     (instalacja przez ADB nie podlega tej blokadzie).
   - Docelowo: instalacja przez **F-Droid / Obtainium** (instalator sklepu nie jest blokowany).
   - **Aktualizacja** (np. 0.4.0 → 0.5.0) z pliku też trafia na tę blokadę — znów chwilowo wyłącz skanowanie.
     Ten sam klucz podpisu = instalacja „na wierzch”, dane zostają.

## 2. Odblokuj „ustawienia z ograniczeniami” (zrób to od razu)

Android 13+ blokuje dostęp do powiadomień dla aplikacji zainstalowanych z pliku. Bez tego
**Message Shield nie da się włączyć** (przełącznik będzie wyszarzony).

1. Ustawienia → Aplikacje → **Tarcza** (lub przytrzymaj ikonę → Informacje o aplikacji).
2. **⋮** (prawy górny róg) → **Zezwól na ustawienia z ograniczeniami** → potwierdź PIN-em/odciskiem.
   > Opcja pojawia się dopiero po pierwszej próbie włączenia dostępu do powiadomień — jeśli jej nie ma,
   > najpierw kliknij w Tarczy „Zezwól na dostęp do powiadomień”, wróć i spróbuj ponownie.

## 3. Uprawnienia — co, po co i kiedy

| Uprawnienie | Po co | Gdzie / kiedy | Wymagane? |
|---|---|---|---|
| **Aplikacja do filtrowania połączeń** (rola) | Call Shield — decyzja przed dzwonkiem | Start → Połączenia → **Włącz** (okno systemu). Ręcznie: Ustawienia → Aplikacje → Aplikacje domyślne → *Identyfikacja rozmówcy i spam* | Dla Call Shield |
| **Powiadomienia** | Info o zatrzymanym połączeniu (z „Odblokuj”), ostrzeżenia o SMS | Zaraz po włączeniu filtrowania połączeń | Zalecane |
| **Dostęp do powiadomień** | Message Shield — czytanie SMS/komunikatorów (tylko na telefonie) | Start → Wiadomości → **Włącz** → przełącznik przy Tarczy | Dla Message Shield |
| **Kontakty** | Wyjątek „kontakty zawsze przechodzą” | Dopiero przy włączeniu tego wyjątku (Połączenia → Kontakty) | Opcjonalne |
| **Działanie w tle** (bez optymalizacji baterii) | Message Shield i natychmiastowy skan nowych aplikacji nie są usypiane | Test działania → Działanie w tle → **Zezwól** (okno systemu) | Zalecane na Realme/Oppo/Xiaomi |
| **Domyślna przeglądarka** (rola) | Każdy kliknięty link najpierw do Tarczy (jak URLCheck) | Ochrona → Linki → Domyślna przeglądarka | Opcjonalne |
| **Internet** | Tylko VirusTotal / pobieranie OpenPhish, URLhaus — po Twoim kliknięciu | Nie wymaga zgody | — |

Tarcza **nie** prosi o: SMS, rejestr połączeń, lokalizację, mikrofon, pamięć.

## 4. Realme: żeby nic nie było usypiane

- Ustawienia → Aplikacje → Tarcza → **Użycie baterii** → *Zezwól na działanie w tle* (i, jeśli jest, *Zezwól na autostart*).
- Skrót: Tarcza → Wiadomości → **Działanie w tle**.
- Call Shield działa nawet bez tego (system sam budzi usługę przy połączeniu), Message Shield — może się zatrzymywać.

### Xiaomi, Redmi, POCO (HyperOS / MIUI)

Autostart jest tu osobnym przełącznikiem, domyślnie wyłączonym. Komplet ustawień z testem: Ochrona → „Dokończ” → **Ochrona przed
zamykaniem** (albo Zaawansowane, Bloker → Działanie w tle, Test działania). Ekran pokazuje baterię, pracę w tle, wstrzymywanie
nieużywanych aplikacji, autostart i okna z tła (gdy włączony jest Strażnik rozmowy), a u góry, ile razy telefon zamknął pracującą Tarczę.

„Ustaw za mnie” robi to przez **Shizuku** (potrzebne raz). Na Xiaomi w opcjach programisty trzeba do tego włączyć też „Debugowanie USB
(ustawienia zabezpieczeń)”. Numery uprawnień Xiaomi (10008 autostart, 10021 okna z tła) pochodzą z projektów społeczności, nie
z dokumentacji, więc wynik zawsze trzeba sprawdzić na telefonie.

## 5. Lista kontrolna testu

### Nowe w 6.3.0 — ochrona przed zamykaniem i aktualizacje w tle
- [ ] Xiaomi: czy „Autostart” pokazuje ✓/„Otwórz”, czy „Tego telefon nie pozwala odczytać”; czy zgadza się z ustawieniami systemu
- [ ] „Ustaw za mnie” przez Shizuku: po powrocie wszystko ma ✓; po restarcie telefonu nadal
- [ ] Wyczyszczenie ostatnich aplikacji: bloker działa dalej, a licznik zamknięć się zgadza
- [ ] Ochrona → O aplikacji → Aktualizacje → „Aktualizuj w tle”: przy następnym wydaniu Tarcza aktualizuje się przy wygaszonym ekranie, bloker wraca, zostaje powiadomienie

### Nowe w 6.2.0 — przenosiny na drugi telefon
- [ ] Wczytanie kopii otwiera „Dokończ ustawianie telefonu”, a pobieranie rusza samo
- [ ] Wyjście z aplikacji w trakcie: pobieranie i tak się kończy (najpóźniej po kilku minutach)
- [ ] Bez internetu: po powrocie sieci brakujące listy pobierają się same
- [ ] Xiaomi 14T: „Autostart” otwiera listę z przełącznikiem przy Tarczy

### Najpierw: Test działania (0.7.0) — 1 tapnięcie
Start → **Test działania** (ikona w nagłówku, lub Ochrona → Test działania). Tarcza sama sprawdza na tym telefonie:

| Moduł | Co sprawdza | Jak |
|---|---|---|
| Linki | rozpoznawanie oszustw | analizuje testowy link „dopłaty do paczki” i gov.pl |
| | bazy stron | bierze prawdziwy wpis z pobranej bazy (CERT…) i sprawdza, czy zostaje zablokowany; przypomina o odświeżeniu po 3 dniach |
| | „Otwórz za pomocą” | czy system widzi Tarczę przy linkach |
| | domyślna przeglądarka | czy Tarcza sprawdza każde kliknięcie |
| Połączenia | rola, moduł, powiadomienia | stan systemu + przyciski naprawy |
| | reguły | symulowane połączenie z +48 700 100 200 przez silnik z Twoimi regułami |
| Wiadomości | dostęp i usługa | czy usługa nasłuchu jest połączona (jeśli nie — „Połącz ponownie”) |
| | **test na żywo** | Tarcza wysyła sobie powiadomienie w stylu SMS-a z oszustwem, usługa je odbiera, ocenia i usuwa (≤ 4 s); gdy zdarzenie nie dotrze — sprawdza, czy usługa w ogóle widzi powiadomienia, i mówi, co poprawić |
| | działanie w tle | bateria, praca w tle, wstrzymywanie nieużywanych, autostart producenta i liczba zamknięć przez telefon |
| Skaner | baza, wykrywanie | skanuje niegroźny plik testowy (jak EICAR); „Zapisz plik testowy” → Skanuj folder… sprawdza całą ścieżkę |

Każdy problem ma przycisk prowadzący prosto do właściwego ustawienia. Na dole ekranu: 4 testy „w prawdziwym życiu”.

### Nowe w 0.16–0.17
- [ ] Ochrona → Kopia zapasowa → Zapisz → plik .json; Przywróć → podgląd → „Przywrócono”.
- [ ] (Nowa instalacja) kreator: Witaj → Pobierz bazy → Włącz ochronę (każdy przycisk) → Gotowe.
- [ ] Połączenia → Tylko kontakty → numer spoza kontaktów zatrzymany, drugi telefon w 5 min przechodzi.
- [ ] Skaner → Audyt uprawnień: aplikacje z „WŁĄCZONE: ułatwienia dostępu” na górze; „spoza sklepu”.
- [ ] Skaner → Pilnuj folderu Pobrane → pobierz plik testowy (Test działania → Zapisz plik testowy do Pobranych) → powiadomienie „Plik testowy Tarczy”.
- [ ] Start → ikona QR w polu wyszukiwania → zdjęcie kodu → sprawdzenie linku; Udostępnij zrzut ekranu z kodem → „Sprawdź kod QR”.
- [ ] Ochrona → Powiadomienia → Podsumowanie tygodnia → „Pokaż teraz”.
- [ ] Tryb rodzinny → Bezpieczne wyszukiwanie → Google: wyniki z filtrem SafeSearch; YouTube w trybie ograniczonym.
- [ ] Bloker → Zaawansowane → serwer Quad9 + Szyfrowany DNS → strony działają (DoH).
- [ ] Widżet: przytrzymaj ekran główny → Widżety → Tarcza → przycisk Bloker: wł./wył.

### Nowe w 0.15.0
- [ ] Historia → filtr **Reklamy (N)** → najczęściej blokowane domeny dziś / 7 dni (bez podziału na aplikacje), „Zezwól tej domenie”.

### Nowe w 0.14.0
- [ ] Bloker → Aplikacje → np. gra albo TikTok → **Bez internetu** → aplikacja nie ładuje treści (inne działają normalnie). Dziennik: wpisy „Aplikacja bez internetu”.
- [ ] „Wpuść do internetu na 15 min” → działa → po 15 min znów bez internetu.
- [ ] Dziennik → ⋮ przy wpisie → „Odetnij aplikacji internet”.
- [ ] Tryb rodzinny z PIN-em: zmiana „Bez internetu” → „Filtrowana” prosi o PIN.

### Nowe w 0.13.0
- [ ] Start → **Statystyki ochrony**: Dziś / 7 dni — reklamy i trackery, połączenia, wiadomości, linki; dotknięcie prowadzi do Raportu / Historii.
- [ ] Ochrona → Serwisy zewnętrzne → **Odświeżaj bazy automatycznie** (domyślnie wł., codziennie, tylko Wi-Fi) → „Odśwież wszystko teraz” → „Ostatnio: … · baz: N”. Następnego dnia data aktualizacji baz (np. CERT) zmienia się sama.

### Nowe w 0.12.0
- [ ] Bloker → Kontrola i raporty → **Raport aplikacji**: po kilku minutach używania aplikacje z liczbą blokad i „łączyła się z N serwerami”; dotknięcie pokazuje domeny; przełącznik Dziś / 7 dni.
- [ ] **Tryb rodzinny**: włącz → ustaw PIN → hazard + dla dorosłych; wejdź na stronę bukmachera → nie otwiera się; „Wyłącz” blokera i „Wstrzymaj” proszą o PIN; w powiadomieniu brak „Wyłącz”.
- [ ] **Harmonogram**: „Szybki start → Praca” albo własna reguła z bieżącą godziną → facebook.com nie otwiera się, w powiadomieniu nazwa reguły; po czasie działa.
- [ ] Jeszcze lepiej w przeglądarce: przyciski Firefox / uBlock Origin otwierają właściwe strony.

### Nowe w 0.11.0
- [ ] Po włączeniu blokera: stałe powiadomienie „Tarcza blokuje reklamy · Dziś zablokowano N z M”, licznik rośnie; akcje Wstrzymaj 5 min / Wznów, Dziennik, Wyłącz.
- [ ] Bloker → Dziennik i statystyki: wykres dnia, najczęściej blokowane domeny i aplikacje; ⋮ przy wpisie → „Odblokuj aplikację na 15 min” → aplikacja działa bez filtra, po 15 min blokowanie wraca.
- [ ] Pomijane aplikacje → „Odblokuj na 15 min” / „Blokuj znowu”.
- [ ] Listy w grupach; „Dodaj listę z adresu” (np. adres listy z forum) → „Dodano … domen”.
- [ ] Zaawansowane: bezpieczny DNS przeglądarek, autostart, auto-odświeżanie, licznik w powiadomieniu, IPv6, pamięć podręczna.
- [ ] Restart telefonu → bloker włącza się sam.
- [ ] Test działania → grupa „Bloker reklam”.

### Nowe w 0.10.0 — bloker reklam
- [ ] Ochrona → **Bloker reklam** (albo kafelek na Pulpicie) → Włącz blokowanie → zgoda systemu na VPN → pobierają się listy (MajkiIT, HaGeZi Light) → „Blokowanie działa”, licznik rośnie.
- [ ] Otwórz onet.pl / wp.pl w przeglądarce i grę z reklamami — mniej reklam; licznik „zablokowano” rośnie.
- [ ] Dziennik zapytań → włącz → widać domeny i aplikacje; „Zezwól” przy zablokowanej domenie działa od razu.
- [ ] Wstrzymaj 5 min → reklamy wracają → po 5 min blokowanie samo wraca. Powiadomienie: „Wstrzymaj 5 min” / „Wyłącz”.
- [ ] Pomijane aplikacje → włącz np. bank → bank działa bez filtra.
- [ ] Kafelek w Szybkich ustawieniach („Bloker reklam”) włącza/wyłącza.
- [ ] Bloker → **WireGuard** (6.0): dodaj serwer z pliku .conf i z kodu QR, włącz → „Połączony”, liczniki rosną, strona sprawdzająca adres IP pokazuje adres serwera, reklamy dalej blokowane.
- [ ] WireGuard szybko (6.1): przełącznik na Starcie, wybór innego serwera z listy, kafelek (dodaj w Bloker → WireGuard): włącz, wyłącz, przytrzymaj; to samo przy wyłączonym blokerze i na zablokowanym ekranie (wyłączenie prosi o odblokowanie).
- [ ] WireGuard: Wi-Fi ↔ LTE, tryb samolotowy, noc w bezczynności → połączenie wraca samo; wyłącz serwer → po ok. 15–25 s „nie odpowiada”, internet wstrzymany, „Wyłącz WireGuard” przywraca łącze.
- [ ] WireGuard: bank otwiera się normalnie (omija serwer); tunel tylko do domowej sieci (AllowedIPs = 192.168.x.0/24) → router i NAS dostępne, reszta zwykłym łączem.
- [ ] Ustawienia → VPN → Tarcza → Zawsze włączony VPN → restart telefonu → blokowanie działa samo.
- [ ] Inny VPN: przy włączonym blokerze połącz się innym VPN-em → powiadomienie „Bloker w gotowości”, tamten VPN działa bez przerw → rozłącz go → po kilkunastu sekundach bloker działa sam. To samo po usunięciu Tarczy z listy ostatnich aplikacji (powrót najpóźniej po ok. 15 minutach).
- [ ] Jeśli Prywatny DNS ma wpisany serwer — ekran pokazuje ostrzeżenie.

### Nowe w 0.9.0
- [ ] Start na telefonie z powiększonym rozmiarem wyświetlania: żadne słowo nie jest złamane ani ucięte (liczby i moduły układają się niżej).
- [ ] Połączenia → **Kierunki i prefiksy**: wangiri włączone (wycisz), „Polskie numery VoIP (+48 39…)”, „Wyciszaj numery zagraniczne”, wybór Wycisz/Odrzuć.
- [ ] Historia → zatrzymane połączenie → ⋮ → **Zgłoś do PhoneBlock** → kategoria → „Zgłoszony do PhoneBlock” (bez klucza: „Ustaw” prowadzi do PhoneBlock).

### Nowe w 0.8.0
- [ ] Ochrona → Serwisy zewnętrzne → **KAD — Polskie Filtry** → Pobierz teraz (~25 tys. domen) i **HaGeZi Threat Intelligence** → Pobierz teraz (~170 tys.).
- [ ] Start: liczba „groźnych stron w bazie” rośnie do ok. 325 tys.; Test działania → Bazy niebezpiecznych stron wymienia nowe bazy.
- [ ] Start: nowe Centrum kontroli — kafelki modułów i liczby są klikalne; przy dużej czcionce układ w jednej kolumnie.

### Nowe w 0.7.0 (zastępuje Hypatię i URLCheck)
- [ ] Test działania → wszystko „OK” albo „Opcja” (po naprawach).
- [ ] Ochrona → **Linki** → Domyślna przeglądarka → Tarcza → „Otwieraj w” → np. Chrome/Firefox → „Bezpieczne otwieraj od razu”.
      Kliknij link w SMS/poczcie: bezpieczny otwiera się od razu w przeglądarce, podejrzany pokazuje arkusz.
- [ ] Pliki/Pobrane → przytrzymaj plik APK → **Udostępnij → Skanuj w Tarczy** → skrót SHA-256, wynik w bazie, uprawnienia warte uwagi, VirusTotal po skrócie.
- [ ] Dotknij pliku APK w Pobranych → wybierz **Skanuj w Tarczy** (zamiast instalatora).
- [ ] Zainstaluj/zaktualizuj dowolną aplikację → Tarcza sprawdza ją automatycznie (powiadomienie tylko przy wykryciu). Wyłączenie: Skaner → „Sprawdzaj nowe aplikacje”.

### Link Shield (bez żadnych uprawnień)
- [ ] Start → wklej `http://inpost-doplata.top/paczka.apk` → **Niebezpieczny link** z powodami.
- [ ] W dowolnej aplikacji zaznacz tekst z linkiem → menu → **Sprawdź w Tarczy** → arkusz nad aplikacją.
- [ ] Udostępnij link z przeglądarki/SMS → **Tarcza** → arkusz; „Otwórz bez trackerów” otwiera przeglądarkę (nie Tarczę).
- [ ] Ochrona → Serwisy zewnętrzne → **OpenPhish → Pobierz teraz** → „Pobrano ~280 adresów”.
- [ ] URLhaus: wpisz swój Auth-Key → Pobierz teraz → ~750 adresów.
- [ ] Sprawdź link z listy OpenPhish (np. pierwszy z https://openphish.com) → „Na liście niebezpiecznych stron (OpenPhish)”.
- [ ] (Opcjonalnie) klucz VirusTotal → przycisk **VirusTotal** przy linku.

### Call Shield
- [ ] Start → Połączenia → **Włącz** → wybierz Tarczę → wróć: karta „Aktywny”.
- [ ] Reguły → **Dodaj regułę** → Numer → wpisz drugi telefon (np. bliskiej osoby) → Blokuj.
- [ ] Zadzwoń z niego → połączenie odrzucone, **powiadomienie** „Odrzucone: +48 …” z przyciskiem **Odblokuj**.
- [ ] Kliknij **Odblokuj** w powiadomieniu → Toast „dodany do zaufanych” → kolejne połączenie przechodzi.
- [ ] Połączenia → **Wycisz** zamiast Odrzuć → telefon nie dzwoni, ale można odebrać.
- [ ] Zadzwoń 2× w ciągu 5 min z numeru zatrzymanego tylko heurystyką → drugie przechodzi.
- [ ] Historia → wpis z „Odblokuj” / ⋮ „Blokuj na stałe” / Cofnij.

### Nowe w 0.6.0
- [ ] Nowy wygląd: Start (logo, karta stanu z pigułkami modułów), Ustawienia jako lista kafelków — w trybie ciemnym, jasnym i z „Kolorami z tapety”.
- [ ] Skaner → Pobierz bazę sygnatur (MalwareBazaar, ten sam klucz abuse.ch) → ~2000 skrótów → **Skanuj aplikacje** → wynik i czas.
- [ ] Skaner → **Skanuj folder…** → wybierz Pobrane.
- [ ] PhoneBlock: konto na phoneblock.net → Ustawienia konta → klucz API → w Tarczy wklej → Testuj klucz → Pobierz teraz.
- [ ] Uprawnienie „widoczność wszystkich aplikacji” (QUERY_ALL_PACKAGES) — Play Protect może ostrzegać mocniej; instalacja jak wcześniej.

### Nowe w 0.5.0
- [ ] Start → **Wzmocnij ochronę linków** → CERT Polska → Pobierz teraz (~127 tys. wpisów, kilka sekund).
- [ ] ThreatFox → pokazuje, że klucz abuse.ch jest już zapisany (z URLhaus) → Testuj klucz → „Działa” → Pobierz teraz.
- [ ] Sprawdź `https://www.google.com/url?q=http%3A%2F%2Finpost-doplata.top%2Fx` → „Przez: www.google.com”, ocena celu.
- [ ] Sprawdź `https://bit.ly/…` (dowolny skrót) → **Rozwiń skrócony link** → karta celu z „Przez: bit.ly”.
- [ ] Przy linku: **Sprawdź online** (z kluczem VirusTotal) i ⋮ → Otwórz w… / Udostępnij.
- [ ] Duża czcionka systemowa: karty modułów i statusy w jednej linii, nic się nie ucina.

### Message Shield
- [ ] Odblokuj ustawienia z ograniczeniami (pkt 2) → Wiadomości → **Włącz** → przełącznik Tarczy.
- [ ] Wiadomości → **Wypróbuj** → wklej SMS o dopłacie do paczki → Niebezpieczna wiadomość.
- [ ] Poproś kogoś o SMS: *„Twoja paczka czeka, dopłać 1,99 zł: http://inpost-doplata.top/x”*
      → ostrzeżenie Tarczy z **Sprawdź link** i **To nie oszustwo**.
- [ ] Ten sam test przez Signal / WhatsApp / Messenger.
- [ ] Zwykły SMS („Hej, będę o 18”) → **brak** ostrzeżenia.
- [ ] Historia → filtr Wiadomości → wpis z fragmentem treści.

> Android 15+ ukrywa przed aplikacjami treść powiadomień z **kodami jednorazowymi** (np. SMS z kodem z banku).
> Tarcza takich wiadomości nie zobaczy — to celowe zabezpieczenie systemu, nie błąd.

### Ogólne
- [ ] Ochrona → Wygląd → Jasny / Systemowy / Kolory z tapety.
- [ ] Reguły → ⋮ → Eksportuj do CSV → Importuj ten plik → „Dodano 0, już było N”.
- [ ] Obróć telefon / zmień rozmiar czcionki (Ustawienia → Wyświetlacz) — czy coś się nie mieści?

### Nowe w 0.18 — Sieć i linki

- [ ] Dolny pasek ma 5 pozycji, „Ustawienia” mieści się w jednej linii (także przy dużej czcionce).
- [ ] **Sieć → Przegląd**: stan blokera, wykres dnia, Wnioski, 7 dni, top domen — ✓ przy domenie = „Zezwól”.
- [ ] Sieć → **Domeny**: dziś / 7 dni, szukanie, „Pokaż kolejne”.
- [ ] Sieć → **Aplikacje**: kategorie (Z trackerami / Bez internetu / Bez filtra / Wszystkie), tapnięcie aplikacji otwiera szczegóły (zapora, 15 min / 1 godz., wykres 7 dni, serwery, ostatnie zapytania).
- [ ] Sieć → **Dziennik**: przewijanie przy wielu domenach bez crasha (0.17.1).
- [ ] Powiadomienie blokera → „Dziennik” otwiera Sieć na zakładce Dziennik.
- [ ] Link z komunikatora/Groka: przy „Pytaj za każdym razem” pojawia się okno **Tarczy** „Otwórz w” (Instagram, przeglądarki), nie puste okno systemu; „Zapamiętaj przeglądarkę” zapisuje wybór.

### Nowe w 0.19 — aplikacje i ciche godziny

- [ ] Po dniu działania „Nieustalona aplikacja” ma mało blokad (wcześniej „Nieznana aplikacja” miała większość); usługi systemowe mają nazwy (np. „System Android”).
- [ ] Sieć → Aplikacje: ikona Wi-Fi przy aplikacji odcina / przywraca internet jednym tapnięciem.
- [ ] Karta „Ciche godziny” → „Ustaw ciche godziny 22:00–7:00” → w tych godzinach komunikatory nie łączą się, połączenia i SMS działają; Dziennik pokazuje „Ciche godziny: …”.
- [ ] Reguła „Wybranym” → wybór aplikacji z listy z wyszukiwaniem.

### Nowe w 0.20 — szyfrowana kopia

- [ ] Ochrona → Zapisz kopię → „Zaszyfruj hasłem” → plik `…-szyfrowana.json`; w pliku nie widać kluczy ani ustawień (tylko zaszyfrowane dane).
- [ ] Przywróć z pliku → pytanie o hasło; złe hasło → „Złe hasło albo uszkodzony plik”; dobre → podgląd z „klucze API: N”.
- [ ] Po odinstalowaniu i instalacji: przywrócenie kopii odtwarza klucze (VirusTotal, abuse.ch…) — „Testuj klucz” działa.

### Nowe w 0.21 — języki

- [ ] Telefon po polsku: wszystko jak dotąd po polsku (także powiadomienia, kafelek, widżet).
- [ ] Ustawienia systemu → Języki → angielski: aplikacja „Shield” po angielsku, powiadomienia blokera i Testu działania też.
- [ ] Na angielskim: Sieć, Historia i ekran serwisu (np. VirusTotal → kroki klucza) bez polskich wstawek.

### Nowe w 0.35 — Sieć, Ochrona, moduły
- [ ] Sieć: w nagłówku „● bloker · doh quad9”, przycisk „1 godz.” wstrzymuje, „Wznów” wraca; zakładki jako kafelek.
- [ ] Sieć → Przegląd: dzień z wykresem i „Łącznie od …”, kafelki Aplikacje / Listy / Harmonogram / Tryb rodzinny prowadzą do właściwych ekranów.
- [ ] Ochrona: kafelki modułów pokazują stan (wł. / uwaga / wył.) zgodny z rzeczywistością; „uwaga” przy braku roli / dostępu.
- [ ] Ochrona → Serwisy zewnętrzne / Wygląd / Kopia zapasowa / O aplikacji otwierają się jako osobne strony ze strzałką wstecz; Powiadomienia jak dotąd.
- [ ] Filtr połączeń i Wiadomości: przełącznik w kafelku na górze włącza/wyłącza moduł; bez roli/dostępu jest przycisk „Włącz”.

### Nowe w 0.34 — dlaczego zablokowana, ulubione, licznik
- [ ] Sieć → Aplikacje → X (albo Nora) → tapnij domenę (np. twimg.com) → okno pokazuje listę, która ją blokuje.
- [ ] „Zezwól tylko w aplikacji X” → zdjęcia w X się ładują; w innej aplikacji / przeglądarce domena dalej blokowana (Dziennik).
- [ ] W oknie „Wyłącz listę …” → lista wyłączona (Bloker → Listy filtrów); przy trybie rodzinnym z PIN-em pyta o PIN.
- [ ] Dziennik → ⋮ przy zablokowanym zapytaniu → „Dlaczego zablokowana?”.
- [ ] Szczegóły aplikacji → gwiazdka → aplikacja w „Ulubione aplikacje” (Sieć → Przegląd i Aplikacje); przyciski Internet / Filtr przełączają od razu.
- [ ] Powiadomienie blokera: „· łącznie …”; tapnięcie otwiera Start (nie ekran blokera).
- [ ] Sieć i Bloker reklam: „Łącznie od <data>: …” rośnie z czasem.

### Nowe w 0.33 — wynik linku, Połączenia, Zdarzenia
- [ ] Start → wklej `http://inpost-doplata.top/pl/paczka.apk` → kafelek „Niebezpieczny link”, punkty i czerwony pasek ryzyka, sygnały z etykietami KRYT / WYS / ŚR, „Szczegóły techniczne” rozwijają się.
- [ ] Przy groźnym linku główny przycisk „Zamknij — nie otwieraj” wraca do poprzedniego ekranu (w arkuszu „Otwórz za pomocą” zamyka arkusz); „Otwórz mimo to” pyta o potwierdzenie.
- [ ] Kafelki akcji: Online (N) / Dodaj klucz, Blokuj domenę (przy bezpiecznym: Ufaj domenie) — wynik od razu się zmienia, Kopiuj, Więcej.
- [ ] Połączenia: nagłówek „● filtr aktywny”, pasek 4 filtrów z liczbami; tapnięcie numeru → 4 kafelki akcji; „Więcej” → Zadzwoń, PhoneBlock, Szukaj w sieci, Kopiuj.
- [ ] Zdarzenia: wpisy pogrupowane po dniach, godzina po lewej, kropka w kolorze; Odblokuj / Zgłoś / Sprawdź link / To nie oszustwo działają z wiersza; „Więcej” → Usuń z historii.

### Nowe w 0.32 — wygląd techniczny
- [ ] Start: grafitowe kafelki, nagłówek „Tarcza · offline · N stron w bazach”, ikona Testu działania w prawym rogu.
- [ ] Kafelek stanu: „● ochrona aktywna” / „▲ ochrona niepełna”, liczba N/4 i pasek segmentów; dotknięcie → Test działania.
- [ ] Pole „Sprawdź link, numer lub SMS”: wpisz `+48 222 333 444` → zakładka Połączenia z oceną numeru; `allegro.pl` → wynik linku; wklej treść SMS-a → Wiadomości → tester z wynikiem.
- [ ] „Zatrzymane · dziś” — liczba, porównanie ze średnią i wykres 7 dni; 4 liczniki prowadzą do Połączeń / Zdarzeń / Sieci.
- [ ] Szybkie akcje: bloker (włącz / wstrzymaj / wznów), zablokuj numer, skan aplikacji, Test działania; przy dużej czcionce 2 w rzędzie, bez łamania słów.
- [ ] Dolny pasek: Start, Zdarzenia, Połączenia, Sieć, Ochrona; jasny motyw (Ochrona → Wygląd) czytelny.

### Nowe w 0.31 — porządki i menu

- [ ] Ustawienia i Start: moduł nazywa się „Filtr połączeń”; zakładka „Połączenia” to lista połączeń; przycisk „Reguły” u góry Połączeń.
- [ ] Ochrona → Serwisy zewnętrzne: brak PhishTank, żadnego „Wkrótce”.

### Nowe w 0.30 — klucze, PhoneBlock, języki

- [ ] Po aktualizacji: Ochrona → Serwisy zewnętrzne — zapisane klucze API nadal są (przeniesione do nowego magazynu), „Testuj klucz” działa.
- [ ] Połączenia → numer → „PhoneBlock” (z kluczem PhoneBlock) → komunikat z liczbą zgłoszeń albo „brak zgłoszeń”.
- [ ] Ustawienia systemu → Aplikacje → Tarcza → Język: do wyboru polski i angielski.
- [ ] Message Shield → tester: angielski SMS „Royal Mail: pay the redelivery fee £1.99 …” z linkiem → ostrzeżenie.

### Nowe w 0.29 — sprawdzanie w chwili zapisu

- [ ] Skaner → Pilnuj folderu (Download) → „Sprawdzaj w chwili zapisu” → zezwól na dostęp do wszystkich plików → po powrocie wiersz mówi „W chwili zapisu”.
- [ ] Zapisz plik testowy (Test działania → plik testowy skanera) do Pobranych → powiadomienie od razu.

### Nowe w 0.28 — ClearURLs, PSL, pilnowanie na bieżąco

- [ ] Sprawdź link z Amazona / AliExpress / Allegro z długim adresem → „Usunięto trackery” z listą parametrów; strona po otwarciu działa.
- [ ] Skaner → Pilnuj folderu → Pobrane; przy włączonym Message Shield wiersz mówi „Na bieżąco”. Pobierz plik testowy z Testu działania → powiadomienie w ciągu kilku sekund.

### Nowe w 0.27 — kafelki

- [ ] Ustawienia: 8 kafelków modułów; „Reguły” otwiera ekran reguł ze strzałką wstecz.
- [ ] Skaner: kafelki skanowania wyszarzone bez bazy sygnatur; „Pilnuj folderu” pokazuje nazwę folderu.
- [ ] Sieć → Przegląd: kafelki Domeny / Aplikacje / Dziennik / Harmonogram przełączają zakładki.

### Nowe w 0.26 — szyfrowany DNS i reguły domen

- [ ] Bloker reklam → DNS: domyślnie Quad9; Test działania → „Szyfrowany DNS (DoH)” pokazuje czas odpowiedzi (np. „dns.quad9.net odpowiada przez HTTPS w 40 ms”).
- [ ] „Własny serwer (DoH)” + adres (np. z NextDNS) → Zapisz → Test działania sprawdza ten adres; strony nadal się otwierają.
- [ ] Sprawdź link → ⋮ → „Blokuj domenę …” → wynik od razu „niebezpieczny”; „Ufaj domenie …” → „bezpieczny”.
- [ ] Ochrona → Linki → „Twoje reguły domen”: dodaj / usuń domenę; reguła działa też dla linku w SMS-ie.

### Nowe w 0.25 — kafelki

- [ ] Start → Szybkie akcje: 6 kolorowych kafelków z bieżącym stanem; każdy prowadzi do właściwej funkcji, bloker wstrzymuje/wznawia od razu.
- [ ] Połączenia: kafelki Wszystkie / Nieznane / Nieodebrane / Zatrzymywane filtrują listę; po rozwinięciu numeru — Zablokuj / Zaufaj i ikony Zadzwoń, Zgłoś spam, Kopiuj, Szukaj w sieci.

### Nowe w 0.24 — szybki dostęp i „Kto dzwoni”

- [ ] Dolny pasek: zakładka **Połączenia**; Reguły otwierają się ikoną filtra (u góry) i mają strzałkę wstecz.
- [ ] Przytrzymaj ikonę Tarczy na ekranie głównym → skróty: Sprawdź numer (pole + klawiatura), Połączenia, Skanuj QR.
- [ ] Numery na liście mają opis: „Komórkowy”, „Stacjonarny · Kraków”, „Zagraniczny · …”, „Podwyższona opłata (70x)”.
- [ ] Połączenie z nieznanego numeru (np. z drugiego telefonu, spoza kontaktów) → powiadomienie „Dzwoni: …” z opisem; Zablokuj / Zaufaj działają bez otwierania aplikacji; Szczegóły → Połączenia z wpisanym numerem.
- [ ] Call Shield → „Pokaż, kto dzwoni” wyłącza te powiadomienia.

### Nowe w 0.23 — Menedżer połączeń

- [ ] Start → „Zablokuj numer” otwiera Menedżer połączeń z polem numeru i klawiaturą.
- [ ] Wpisz numer → widać, co zrobi Tarcza (odrzuci/wyciszy/przepuści i dlaczego); Zablokuj numer → Snackbar z „Cofnij”; numer pojawia się w Regułach.
- [ ] „Zezwól na dostęp do rejestru połączeń” → lista numerów z 30 dni, z etykietami (Spam, Zablokowany, Zaufany, Wangiri…); filtry działają.
- [ ] Tapnięcie numeru → Zablokuj / Odblokuj / Zaufaj / Zgłoś spam / Zadzwoń (otwiera dialer z numerem) / Kopiuj / Szukaj w sieci.
- [ ] Odmowa dostępu do rejestru (dwa razy) → przycisk otwiera ustawienia aplikacji.
- [ ] Call Shield → „Menedżer połączeń” na górze ekranu.

### Nowe w 0.22 — Start i edytor list

- [ ] Start (0.22.1): pasek stanu mieści się w jednym wierszu i mówi, czego brakuje (tapnięcie → Test działania); w polu linku ikony schowka i QR (bez osobnego przycisku); chipy akcji (wstrzymaj/wznów bloker, skan, zablokuj numer, Test działania); „Zatrzymane dziś / 7 dni” w układzie 2×2; przełączniki modułów działają bez wchodzenia w ekrany.
- [ ] „Ostatnio zatrzymane” pokazuje 3 najnowsze zdarzenia; „Wszystko” → Historia.
- [ ] Bloker reklam → Listy filtrów: sprawdź domenę (np. doubleclick.net), włącz/wyłącz, rozwiń kartę → Odśwież / Usuń pobrane dane / Ukryj; ukryta lista wraca z sekcji „Ukryte listy”.
- [ ] Własna lista: Dodaj listę → Edytuj (nazwa/adres) → Usuń.
- [ ] Przyciski z ikonami (Skaner, tester wiadomości) mają odstęp między ikoną a tekstem.

## 6. Jak zgłosić problem

Napisz, **który punkt** nie działa, co się stało i (jeśli się da) zrzut ekranu.
Przy awarii (aplikacja się zamyka): Ustawienia → Aplikacje → Tarcza → godzina awarii — wystarczy opis kroków.
