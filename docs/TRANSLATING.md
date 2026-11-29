# Tłumaczenie Tarczy

Wszystkie teksty aplikacji są w zasobach Androida:

- `app/src/main/res/values/strings.xml` — **angielski**, tekst źródłowy (domyślny dla każdego języka bez tłumaczenia),
- `app/src/main/res/values-pl/strings.xml` — polski,
- nowy język = nowy folder `values-<kod>` (np. `values-de`, `values-uk`, `values-pt-rBR`).

Od 0.30 aplikacja ma `generateLocaleConfig`, więc każdy nowy folder `values-<kod>` sam pojawia się w
**Ustawienia systemu → Aplikacje → Tarcza → Język** (Android 13+).

## Weblate (hosted.weblate.org — darmowe dla projektów FOSS)

Projekt zakłada właściciel repozytorium (konto Weblate + zgoda na dostęp do repozytorium). Ustawienia komponentu:

| Pole | Wartość |
|------|---------|
| Format pliku | Android String Resource |
| Maska plików | `app/src/main/res/values-*/strings.xml` |
| Plik bazowy (jednojęzyczny) | `app/src/main/res/values/strings.xml` |
| Szablon nowego tłumaczenia | `app/src/main/res/values/strings.xml` |
| Styl kodu języka | Android (`pt-rBR`) |
| Licencja tłumaczeń | GPL-3.0-or-later |
| Gałąź | domyślna repozytorium |

Dodatki Weblate warto włączyć: „Cleanup translation files”, „Squash Git commits”.

## Zasady dla tłumaczy

- `%1$s`, `%2$d` — wstawki; zostaw je (kolejność można zmienić, numery nie). `StringResourcesTest` sprawdza zgodność dla PL/EN.
- Tekst ze spacją na początku lub końcu jest w cudzysłowie (`" …"`) — aapt przycina spacje, cudzysłów je chroni. Zachowaj cudzysłów.
- Apostrof zapisuj jako `\'`.
- `<plurals>` — Weblate pokaże formy właściwe dla Twojego języka (polski: one / few / many / other).
- `&#160;` / twarda spacja w „1 godz.” — zostaw, żeby liczba nie odkleiła się od jednostki.
- Nazwy własne (CERT Polska, PhoneBlock, VirusTotal, Quad9, Link Shield…) zostają bez tłumaczenia.
- Krótkie etykiety (kafelki, przyciski, dolny pasek) — jak najkrócej; testy zrzutów sprawdzają ucinanie i łamanie słów
  dla polskiego i angielskiego (`TextAudit`). Dla nowego języka można dodać wariant w `ScreenshotTest.kt` (jak `EnglishScreenshotTest`).

Heurystyki wiadomości (`core/engine/.../message/MessageAnalyzer.kt`) rozpoznają oszustwa po polsku i po angielsku;
wzorce dla innych języków to osobna praca (nie przez Weblate) — mile widziane zgłoszenia z przykładami prawdziwych SMS-ów.
