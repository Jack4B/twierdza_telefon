# CLAUDE.md

## Projekt

**Nazwa:** Shield (Tarcza)  
**Cel:** Lekka, modularna aplikacja FOSS na Androida chroniąca przed spamem, phishingiem i niebezpiecznymi linkami.  
**Pozycjonowanie:** Nie zastępuje dialera ani SMS — screenuje połączenia, wiadomości i linki.  
**Stack:** Kotlin + Jetpack Compose + Material 3 + Room

## Kluczowe zasady

- **Privacy-first** — on-device first, brak telemetrii, brak konta, brak reklam
- **FOSS** — MIT lub GPL-3.0, reproducible builds, F-Droid ready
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

## Pamięć

1. Ten plik
2. `docs/`
3. Historia decyzji

---
*Ostatnia aktualizacja: 28 listopada 2026*
