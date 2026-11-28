# Kluczowe flow UX — Shield (Tarcza)

Cel: każde zadanie kluczowe w **≤ 2 tapnięciach** od miejsca, w którym użytkownik akurat jest.
Legenda: ✅ zaimplementowane · 🔜 zaplanowane (etap w nawiasie).

## F1. Sprawdzenie linku z innej aplikacji ✅

> Dostaję SMS „Twoja paczka czeka, dopłać 1,99 zł: http://inpost-dopłata.top/…”

1. Długie przytrzymanie linku → **Udostępnij → Tarcza** *lub* tap w link → **Otwórz za pomocą → Tarcza** *lub* zaznaczenie tekstu → **Sprawdź w Tarczy**.
2. Arkusz (bottom sheet) nad bieżącą aplikacją, wynik **offline, natychmiast**:
   - werdykt (kolor + ikona + słowo) i 1 zdanie dlaczego,
   - lista powodów, URL z wyróżnionym hostem,
   - akcje: **Otwórz oczyszczony link** (bez trackerów) · Kopiuj · **VirusTotal** (ikona chmury; bez klucza przycisk „Dodaj VirusTotal” prowadzi do ustawień) · Otwórz mimo to (przy „Niebezpieczne” — z potwierdzeniem).
3. „Otwórz” zawsze przekazuje link do przeglądarki **z pominięciem Tarczy** (brak pętli).

## F2. Szybkie sprawdzenie linku w aplikacji ✅

Pulpit → pole „Wklej link” (chip **Sprawdź ze schowka** = 1 tap) → **Sprawdź** → ekran wyniku (te same komponenty co F1).

## F3. Klucz VirusTotal ✅

Ustawienia → **Serwisy zewnętrzne** → VirusTotal → **Wklej** → **Zapisz**.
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

## F7. Wiadomości 🔜 (etap 4)

Screening SMS (keyword + heurystyki + linki z Link Shield). Podejrzana wiadomość → powiadomienie z werdyktem linku.

## F8. Feedy offline 🔜 (etap 5)

Ustawienia → Serwisy zewnętrzne → OpenPhish / URLhaus → **Pobierz teraz** (ręcznie) → lokalna baza domen; data ostatniej aktualizacji na karcie.

## Zasady wspólne

- Natychmiastowy feedback: wynik offline < 100 ms, zapytania sieciowe z widocznym postępem i możliwością anulowania.
- Każde zablokowanie można cofnąć jednym tapem.
- Żadnych zapytań sieciowych bez akcji użytkownika i bez włączonej zgody dla danego serwisu.
