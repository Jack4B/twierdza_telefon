# Kluczowe flow UX — Shield (Tarcza)

Cel: każde zadanie kluczowe w **≤ 2 tapnięciach** od miejsca, w którym użytkownik akurat jest.
Legenda: ✅ zaimplementowane · 🔜 zaplanowane (etap w nawiasie).

## F1. Sprawdzenie linku z innej aplikacji ✅

> Dostaję SMS „Twoja paczka czeka, dopłać 1,99 zł: http://inpost-dopłata.top/…”

1. Długie przytrzymanie linku → **Udostępnij → Tarcza** *lub* tap w link → **Otwórz za pomocą → Tarcza** *lub* zaznaczenie tekstu → **Sprawdź w Tarczy**.
2. Arkusz (bottom sheet) nad bieżącą aplikacją, wynik **offline, natychmiast**:
   - werdykt (kolor + ikona + słowo) i 1 zdanie dlaczego,
   - lista powodów, URL z wyróżnionym hostem,
   - akcje: **Otwórz oczyszczony link** (bez trackerów) · Kopiuj · **Skanuj w VirusTotal** (tylko jeśli jest klucz, ikona chmury) · Otwórz mimo to (przy „Niebezpieczne” — z potwierdzeniem).
3. „Otwórz” zawsze przekazuje link do przeglądarki **z pominięciem Tarczy** (brak pętli).

## F2. Szybkie sprawdzenie linku w aplikacji ✅

Pulpit → pole „Wklej link” (chip **Ze schowka**) → **Sprawdź** → ekran wyniku (te same komponenty co F1).

## F3. Klucz VirusTotal ✅

Ustawienia → **Serwisy zewnętrzne** → VirusTotal → **Wklej** → **Zapisz**.
- Klucz szyfrowany lokalnie (EncryptedSharedPreferences, klucz główny w Android Keystore).
- Po zapisie widoczne tylko `••••abcd`; akcje: Zamień / Usuń.
- Przełącznik „Pozwól na zapytania” = wyraźna zgoda. Bez zgody przycisk skanowania się nie pojawia.
- Ekran mówi wprost, **co** zostanie wysłane (pełny URL) i **dokąd** (virustotal.com).
- Jeśli użytkownik tapnie „Skanuj w VirusTotal” bez klucza → przejście prosto do tego ekranu (1 tap).

## F4. Włączenie Call Shield 🔜 (etap 2)

Pulpit → karta **Połączenia** → „Włącz” → systemowe okno roli *Filtrowanie połączeń* (`RoleManager.ROLE_CALL_SCREENING`) → powrót z potwierdzeniem na karcie.
Brak dodatkowych ekranów; uprawnienie do kontaktów (dla reguły „zawsze przepuszczaj kontakty”) proszone dopiero przy włączaniu tej reguły.

## F5. Zablokowane połączenie → fałszywy alarm 🔜 (etap 2/5)

- Powiadomienie: „Zablokowano +48 22 … (Lista spam)” z akcjami **Odblokuj** i **To spam**.
- Historia: swipe w prawo = **Odblokuj** (dodaje do zaufanych), swipe w lewo = **Zgłoś / Zablokuj**; zawsze Snackbar **Cofnij**.

## F6. Dodanie reguły 🔜 (etap 2/5)

- Z Historii: długie przytrzymanie → „Blokuj numer / prefiks / domenę” (pole wypełnione).
- Z zakładki Reguły: FAB → typ (numer, prefiks, słowo, domena) → wartość → Zapisz. Walidacja w czasie rzeczywistym, podgląd „pasuje do: …”.

## F7. Wiadomości 🔜 (etap 4)

Screening SMS (keyword + heurystyki + linki z Link Shield). Podejrzana wiadomość → powiadomienie z werdyktem linku.

## F8. Feedy offline 🔜 (etap 5)

Ustawienia → Serwisy zewnętrzne → OpenPhish / URLhaus → **Pobierz teraz** (ręcznie) → lokalna baza domen; data ostatniej aktualizacji na karcie.

## Zasady wspólne

- Natychmiastowy feedback: wynik offline < 100 ms, zapytania sieciowe z widocznym postępem i możliwością anulowania.
- Każde zablokowanie można cofnąć jednym tapem.
- Żadnych zapytań sieciowych bez akcji użytkownika i bez włączonej zgody dla danego serwisu.
