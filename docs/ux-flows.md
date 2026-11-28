# Kluczowe flow UX — Shield (Tarcza)

Cel: każde zadanie kluczowe w **≤ 2 tapnięciach** od miejsca, w którym użytkownik akurat jest.
Legenda: ✅ zaimplementowane · 🔜 zaplanowane (etap w nawiasie).

## F1. Sprawdzenie linku z innej aplikacji ✅

> Dostaję SMS „Twoja paczka czeka, dopłać 1,99 zł: http://inpost-dopłata.top/…”

1. Długie przytrzymanie linku → **Udostępnij → Tarcza** *lub* tap w link → **Otwórz za pomocą → Tarcza** *lub* zaznaczenie tekstu → **Sprawdź w Tarczy**.
2. Arkusz (bottom sheet) nad bieżącą aplikacją, wynik **offline, natychmiast**:
   - werdykt (kolor + ikona + słowo) i 1 zdanie dlaczego,
   - lista powodów, URL z wyróżnionym hostem,
   - przekierowania (google.com/url, l.facebook.com, Outlook SafeLinks…) rozpakowane offline: „Przez: google.com → cel poniżej”,
   - skrócony link: **Rozwiń skrócony link** (pyta tylko skracacz, nie stronę docelową),
   - akcje: **Otwórz oczyszczony link** (bez trackerów) · **Sprawdź online (N)** — wszystkie skonfigurowane serwisy naraz; bez żadnego: „Dodaj sprawdzanie online” → Ustawienia · Kopiuj · ⋮ (Otwórz w…, Udostępnij, Otwórz oryginał) · Otwórz mimo to (przy „Niebezpieczne” — z potwierdzeniem).
3. „Otwórz” zawsze przekazuje link do przeglądarki **z pominięciem Tarczy** (brak pętli).

## F2. Szybkie sprawdzenie linku w aplikacji ✅

Pulpit → pole „Wklej link” (chip **Sprawdź ze schowka** = 1 tap) → **Sprawdź** → ekran wyniku (te same komponenty co F1).

## F3. Klucze API — kreator ✅

Ustawienia → **Serwisy zewnętrzne** → np. Google Safe Browsing → karta **„Jak zdobyć klucz — 4 kroki”** (każdy krok z przyciskiem do właściwej strony: załóż konto / włącz API / pokaż klucz) → **Wklej** → **Zapisz zaszyfrowany** → **Testuj klucz** („Działa” / „Odrzucony”).
- URLhaus i ThreatFox dzielą jeden klucz abuse.ch — wpisany raz działa w obu.
- Klucz szyfrowany lokalnie (EncryptedSharedPreferences, klucz główny w Android Keystore).
- Po zapisie widoczne tylko `••••abcd`; akcje: Zamień / Usuń.
- Przełącznik „Zezwól na zapytania” (włącza się sam po zapisaniu klucza) = wyraźna zgoda. Bez zgody przycisk prowadzi do ustawień zamiast wysyłać zapytanie.
- Ekran mówi wprost, **co** zostanie wysłane (adres linku bez trackerów) i **dokąd** (virustotal.com).
- Bez klucza przycisk przy linku brzmi „Dodaj VirusTotal” i prowadzi prosto do tego ekranu (1 tap).

## F4. Włączenie Call Shield ✅

Pulpit → karta **Połączenia** → „Włącz” → systemowe okno roli *Filtrowanie połączeń* (`RoleManager.ROLE_CALL_SCREENING`) → powrót z potwierdzeniem na karcie → (Android 13+) od razu prośba o powiadomienia.
Brak dodatkowych ekranów; uprawnienie do kontaktów (dla reguły „zawsze przepuszczaj kontakty”) proszone dopiero przy włączaniu tej reguły.

## F5. Zablokowane połączenie → fałszywy alarm ✅

- Powiadomienie: „Zablokowano +48 22 … (Lista spam)” z akcjami **Odblokuj** i **To spam**.
- Historia: przycisk **Odblokuj** przy każdym wpisie (dodaje do zaufanych), menu ⋮ → **Blokuj na stałe** / **Usuń z historii**; zawsze Snackbar **Cofnij**. (Gesty swipe — do rozważenia w etapie 7.)
- Powtórne połączenie z tego samego numeru w ciągu 5 min przechodzi (o ile numer nie jest jawnie zablokowany).

## F6. Dodanie reguły ✅ (połączenia)

- Z Historii: menu ⋮ → „Blokuj na stałe” (1 tap + Cofnij).
- Z zakładki Reguły: FAB → Blokuj/Zaufaj → Numer/Prefiks → wartość → Zapisz. Podgląd na żywo: „Zablokuje wszystkie numery: +44 70…”. Usunięcie reguły z Cofnij. (Słowa i domeny — etapy 4/5.)

## F7. Wiadomości ✅

1. Pulpit → karta **Wiadomości** → „Włącz” → systemowy ekran dostępu do powiadomień (od razu na przełączniku Tarczy, Android 11+). Jeśli przełącznik jest wyszarzony (Android 13+, instalacja spoza sklepu) — podpowiedź i przycisk do „Informacji o aplikacji”.
2. Przychodzi SMS / wiadomość z komunikatora → analiza offline → przy podejrzeniu **osobne powiadomienie Tarczy**: werdykt + nadawca + 3 główne powody, akcje **Sprawdź link** (arkusz Link Shield) i **To nie oszustwo** (zaufany nadawca, 1 tap).
3. Historia → filtr **Wiadomości**: nadawca, główny powód, fragment treści, „Sprawdź link”; menu ⋮ → „Ufaj nadawcy” / „Usuń”, zawsze z Cofnij.
4. Ekran Wiadomości → **Wypróbuj**: wklejasz treść SMS-a i od razu widzisz werdykt z powodami (nic nie jest zapisywane).
5. Reguły → „Słowo w SMS” — własne słowa kluczowe (wielkość liter i polskie znaki bez znaczenia).

## F8. Feedy offline ✅

Pulpit → karta **„Wzmocnij ochronę linków”** (widoczna, dopóki nie ma żadnej bazy) → CERT Polska → **Pobierz teraz** → „Pobrano 127 090 wpisów” → od teraz linki z listy są oznaczane „Na liście niebezpiecznych stron (CERT Polska)” — offline, natychmiast.
Analogicznie KAD — Polskie Filtry i HaGeZi (bez klucza, polecane razem z CERT), OpenPhish (bez klucza), URLhaus i ThreatFox (klucz abuse.ch).
- URLhaus: najpierw darmowy Auth-Key („Skąd wziąć klucz?” → auth.abuse.ch), potem Pobierz teraz (1000 najnowszych adresów; klucz wysyłany w nagłówku, nie w adresie).
- Karta pokazuje liczbę adresów i datę; po 3 dniach przypomina o odświeżeniu. „Usuń bazę” kasuje dane i wyłącza źródło.
- Błąd pobierania (sieć, zły klucz) → komunikat, stara baza zostaje.

## F9. Historia linków ✅

Podejrzane i niebezpieczne linki (z „Udostępnij” i z aplikacji) trafiają do Historii → filtr **Linki** → „Szczegóły” otwiera pełny wynik; ⋮ → Usuń (z Cofnij). Bezpieczne sprawdzenia nie zostawiają śladu.

## F10. Import / eksport reguł ✅

Reguły → ⋮ → **Eksportuj do pliku CSV** (systemowy wybór miejsca, np. Dysk / Pobrane) albo **Importuj z pliku CSV** → podgląd („Numery: 120, Słowa kluczowe: 4, pominięte linie: 3, 7”) → **Importuj** → „Dodano 117, już było 3”. Przyjmuje też zwykłą listę numerów, jeden w linii.

## Zasady wspólne

- Natychmiastowy feedback: wynik offline < 100 ms, zapytania sieciowe z widocznym postępem i możliwością anulowania.
- Każde zablokowanie można cofnąć jednym tapem.
- Żadnych zapytań sieciowych bez akcji użytkownika i bez włączonej zgody dla danego serwisu.

## F11. Skaner aplikacji i plików ✅ (jak Hypatia, offline)

Pulpit → moduł **Skaner** (lub Ustawienia → Skaner) → jeśli brak bazy: „Pobierz bazę sygnatur” → MalwareBazaar (klucz abuse.ch, ten sam co URLhaus) → Pobierz teraz.
Potem **Skanuj aplikacje** (postęp na żywo, Anuluj) albo **Skanuj folder…** (np. Pobrane — systemowy wybór folderu, bez uprawnień do pamięci).
Wynik: „Nic nie znaleziono — sprawdzono 143 aplikacje w 11 s” albo lista zagrożeń z rodziną (np. SpyNote) i akcjami **Odinstaluj** / **Usuń plik** / **VirusTotal** (wysyła tylko skrót).

## F12. PhoneBlock ✅

Ustawienia → Serwisy zewnętrzne → Numery telefonów → PhoneBlock → kreator (konto → ustawienia konta → klucz API) → Testuj klucz → **Pobierz teraz**.
Od teraz Call Shield blokuje numery z ≥ 4 głosami społeczności — sprawdzanie na telefonie, numer dzwoniącego nigdy nie jest wysyłany. „Odśwież” pobiera tylko zmiany.

## F13. Test działania ✅ (0.7.0)

Pulpit → **Test działania** (lub Ustawienia → Ochrona) → 15 testów w 4 grupach, każdy: OK / Uwaga / Problem / Opcja + 1 zdanie + przycisk naprawy (rola, uprawnienie, okno baterii, pobranie bazy). Test na żywo Message Shield: Tarcza publikuje powiadomienie-SMS ze znacznikiem, własna usługa je ocenia i usuwa (nic nie trafia do Historii). Skaner: plik testowy jak EICAR. Po powrocie z ustawień systemu wyniki odświeżają się same.

## F14. Każde kliknięcie przez Tarczę (jak URLCheck) ✅

Ustawienia → **Linki** → Domyślna przeglądarka (rola systemowa) → **Otwieraj w** (wybór przeglądarki docelowej; przy jednej — automatycznie) → opcjonalnie **Bezpieczne otwieraj od razu**: kliknięty link oceniony offline jako bezpieczny idzie prosto do przeglądarki, arkusz tylko przy podejrzanych/niebezpiecznych.

## F15. Plik / APK → Tarcza (jak Hypatia) ✅

Udostępnij plik (application/*) → **Skanuj w Tarczy** albo dotknięcie APK → „Otwórz za pomocą” → arkusz: werdykt (baza skrótów / plik testowy / ryzykowne uprawnienia), aplikacja (nazwa, pakiet, wersja, „aktualizacja zainstalowanej”), uprawnienia warte uwagi (ułatwienia dostępu, SMS, nakładki, administrator…), SHA-256 do skopiowania, **VirusTotal (tylko skrót)**. Nowe instalacje i aktualizacje są skanowane automatycznie (natychmiast, gdy działa usługa powiadomień; inaczej przy uruchomieniu Tarczy) — powiadomienie z **Odinstaluj** tylko przy wykryciu.

## F16. Kierunki i prefiksy + zgłaszanie spamu ✅ (0.9)

Połączenia → **Kierunki i prefiksy**: wangiri (domyślnie wł., wycisz), polskie VoIP +48 39 (wył.), numery zagraniczne (wył.), akcja Wycisz/Odrzuć. Kontakty, zaufane i powtórne połączenie zawsze przechodzą.
Historia → ⋮ → **Zgłoś do PhoneBlock** → okno z kategoriami (oszustwo, reklama, głuchy telefon/wangiri, ankieta, hazard, inne) i informacją, że wysyłany jest tylko numer i kategoria → Snackbar „Zgłoszony”. Bez klucza: „Ustaw” → ekran PhoneBlock.
