# CLAUDE.md

## Projekt

**Nazwa:** Shield (Tarcza)  
**Cel:** Lekka, modularna aplikacja FOSS na Androida chroniąca przed spamem, phishingiem i niebezpiecznymi linkami.  
**Pozycjonowanie:** Nie zastępuje dialera ani SMS — screenuje połączenia, wiadomości i linki.  
**Stack:** Kotlin + Jetpack Compose + Material 3 + Room

## Kluczowe zasady

- **Privacy-first** — on-device first, brak telemetrii, brak konta, brak reklam
- **FOSS** — GPL-3.0-or-later (`LICENSE`), reproducible builds, F-Droid ready
- **Modern UI + mega funkcjonalne UX** — Material 3, czysty wygląd + maksymalna użyteczność
- **Modularność** — Call Shield, Message Shield, Link Shield, Database
- **Offline-first** — lokalne bazy i reguły
- **Opcjonalne serwisy zewnętrzne** — tylko na żądanie użytkownika, z własnym kluczem API

## Moduły MVP

1. **Call Shield** — CallScreeningService, reguły, PhoneBlock (hashowane)
2. **Message Shield** — SMS screening (keyword + heurystyki)
3. **Link Shield** — unshorten, ClearURLs, hosts, patterny phishingowe + opcjonalne API
4. **Historia** — zablokowane połączenia / SMS / linki
5. **Lokalna baza** — import feedów (OpenPhish, URLhaus)

## Serwisy zewnętrzne (opcjonalne)

| Serwis | Do czego | Klucz API | Uwagi |
|--------|----------|-----------|-------|
| **VirusTotal** | Sprawdzanie linków / plików | Tak (user) | Ustawienia → klucz API |
| **PhoneBlock** | Baza numerów | Nie (hash) | Domyślnie |
| **OpenPhish** | Feed phishing | Nie | Import lokalny |
| **URLhaus** | Malware URL | Nie | Import lokalny |
| **PhishTank** | Phishing | Opcjonalny | Feed / API |
| **AbuseIPDB** | IP reputation | Tak (user) | Opcjonalnie |
| **Google Safe Browsing** | Linki | Tak (user) | Opcjonalnie |

**Zasada:** Wszystkie klucze API trzymane lokalnie (EncryptedSharedPreferences). Żadnych zapytań bez zgody użytkownika.

## Design & UX

- Material 3 + dynamic color (opcjonalnie)
- Czysty, nowoczesny, minimalistyczny wygląd
- **Mega funkcjonalne UX:**
  - Szybki dostęp do najważniejszych akcji
  - Czytelne statusy (zablokowane / dozwolone / podejrzane)
  - Łatwe zarządzanie regułami i listami
  - Szybkie odblokowanie / raportowanie
  - Intuicyjna nawigacja między modułami
  - Minimalna liczba kliknięć do kluczowych zadań
  - Osobna sekcja „Serwisy zewnętrzne” w ustawieniach
- Dark mode first
- Duże, czytelne karty i przyciski
- Feedback w czasie rzeczywistym

## Zasady pracy

- Małe, testowalne kroki
- Po każdym etapie aktualizuj ten plik
- Priorytet: prywatność > funkcje, ale UX musi być mega funkcjonalne
- Nowoczesny, spójny UI
- Kod czytelny i modularny

## Stan projektu (28.11.2026)

| Etap | Status |
|------|--------|
| 1. Design system + podstawowy UI | ✅ `docs/design-system.md`, `docs/ux-flows.md`, motyw + komponenty w kodzie |
| 3. Link Shield (offline) + miejsce na VirusTotal | ✅ silnik + ekran + arkusz „Otwórz za pomocą / Udostępnij / zaznacz tekst” |
| 6. Ustawienia → Serwisy zewnętrzne | ✅ częściowo: katalog 7 serwisów, klucze (EncryptedSharedPreferences), zgoda; działa tylko VirusTotal |
| 2. Call Shield | 🔜 następny krok |
| 4. Message Shield | 🔜 |
| 5. Historia + Room + feedy | 🔜 (Historia/Reguły to na razie puste stany) |
| 7. Testy i dopracowanie UX | 🔄 ciągle: testy silnika + zrzuty ekranów |

## Architektura

```
:core:engine   czysty Kotlin/JVM — logika bez Androida, testy JVM
  engine/link  ParsedUrl (parser odporny na IDN), Domains, LinkAnalyzer, UrlCleaner,
               LinkExtractor, Confusables (homografy), KnownLists, DomainReputation
:app           Android (Compose, M3)
  data/        settings (DataStore), secrets (ApiKeyStore → EncryptedSharedPreferences),
               services (ExternalService – katalog, VirusTotalClient)
  ui/          theme (tokeny), components, navigation (type-safe routes, dolny pasek)
  feature/     home, links (+ LinkInterceptActivity), history, rules, settings
  ShieldApp.kt AppContainer — ręczne DI
```

- Pakiet / applicationId: `io.github.jack4b.shield` (debug: `.debug`). minSdk 29, target/compile 36.
- Toolchain: AGP 8.13.2, Gradle 8.14.3, Kotlin 2.2.21, Compose BOM 2025.12.01 (stabilne, sprawdzone; aktualizacja do AGP 9 / Kotlin 2.4 — osobny krok).
- Komendy: `./gradlew :core:engine:test`, `:app:testDebugUnitTest`, `:app:recordRoborazziDebug` (zrzuty → kopiować do `docs/screenshots/`), `:app:assembleRelease` (~3,5 MB po R8).

## Decyzje

- **Link Shield jako pierwszy moduł** (przed Call Shield): działa na każdym urządzeniu bez ról systemowych, w 100% offline, testowalny na JVM; główny wyróżnik vs SpamBlocker.
- **Werdykt linku = punkty**: LOW 1, MEDIUM 2, HIGH 4, CRITICAL 10; ≥6 niebezpieczny, ≥2 podejrzany. Zaufana domena użytkownika → bezpieczny (poza `javascript:`/`data:`).
- **Kolory statusów nie podlegają dynamic color**; dynamic color domyślnie wyłączony; motyw domyślnie ciemny.
- **Zgoda na serwis** włącza się automatycznie przy zapisaniu klucza; każde zapytanie i tak wymaga tapnięcia przy linku. Do VirusTotal wysyłany jest adres **bez trackerów**.
- **Brak backupu** (`allowBackup=false` + `data_extraction_rules` wykluczają wszystko).
- **Wyłączenie Link Shield** wyłącza komponent `LinkInterceptActivity` → Tarcza znika z „Otwórz za pomocą”/„Udostępnij”.
- **Licencja GPL-3.0-or-later**: copyleft chroni użytkowników przed zamkniętymi forkami (np. z telemetrią); zgodna z kodem MIT (SpamBlocker) i danymi LGPL-3.0 (ClearURLs); standard w F-Droid.
- „Otwórz link” omija Tarczę (domyślna przeglądarka albo chooser z `EXTRA_EXCLUDE_COMPONENTS`) — brak pętli.
- Schowek: sprawdzamy tylko opis zawartości; treść czytamy dopiero po tapnięciu (Android 12+ pokazuje komunikat przy odczycie).

## Dług techniczny / otwarte kwestie

- Teksty UI są w Kotlinie (po polsku), nie w `strings.xml` → przenieść przed tłumaczeniami (Weblate/F-Droid).
- `EncryptedSharedPreferences` jest deprecated w security-crypto 1.1.0 — działa; za interfejsem `ApiKeyStore`, można podmienić na Keystore + DataStore.
- `registrableDomain` to przybliżenie bez pełnej Public Suffix List.
- Do weryfikacji przed implementacją: czy API PhoneBlock przyjmuje zapytania hashowane i czy wymaga tokenu; aktualne zasady dostępu do feedów URLhaus/PhishTank.
- Brak testów na urządzeniu (brak emulatora w środowisku CI/cloud) — UI weryfikowane zrzutami Roborazzi.

## Pamięć

1. Ten plik
2. `docs/` (design-system, ux-flows, screenshots)
3. Historia decyzji — sekcja „Decyzje” powyżej + historia git

---
*Ostatnia aktualizacja: 28 listopada 2026*
