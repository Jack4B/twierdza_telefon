---
name: shield-android
description: "Budowa aplikacji Shield (Tarcza) – FOSS, privacy-first ochrona przed spamem, phishingiem i niebezpiecznymi linkami na Androidzie. Kotlin + Jetpack Compose + Material 3. Nowoczesny design + mega funkcjonalne UX, modularna architektura, offline-first, opcjonalne API (VirusTotal i inne)."
---

# Shield Android Skill

Lekka, modularna aplikacja FOSS na Androida.  
Nie zastępuje dialera ani SMS — screenuje połączenia, wiadomości i linki.

## Stack

- Kotlin
- Jetpack Compose + Material 3
- Room
- CallScreeningService
- NotificationListenerService
- Min. Android 10 (API 29)

## Design & UX

- Material 3
- Nowoczesny, czysty, minimalistyczny wygląd
- **Mega funkcjonalne UX:**
  - Szybki dostęp do kluczowych akcji
  - Czytelne statusy
  - Łatwe zarządzanie regułami
  - Szybkie odblokowanie i raportowanie
  - Minimum kliknięć
  - Intuicyjna nawigacja
  - Osobna sekcja „Serwisy zewnętrzne” w ustawieniach
- Dark mode first
- Duże, czytelne elementy
- Feedback w czasie rzeczywistym

## Serwisy zewnętrzne (opcjonalne)

- **VirusTotal** — sprawdzanie linków (klucz API użytkownika)
- **PhoneBlock** — baza numerów (hash, bez klucza)
- **OpenPhish / URLhaus** — lokalne feedy
- **AbuseIPDB** — reputacja IP (opcjonalny klucz)
- **Google Safe Browsing** — opcjonalny klucz
- ~~PhishTank~~ — usunięty w 0.31 (serwis nie wydaje kluczy)

**Zasada:** Klucze API tylko lokalnie (EncryptedSharedPreferences). Żadnych zapytań bez zgody.

## Moduły MVP

1. Call Shield
2. Message Shield (podstawowy)
3. Link Shield
4. Historia
5. Lokalna baza + import feedów
6. Ustawienia → miejsce na klucz VirusTotal (i inne)

## Zasady

- Privacy-first (on-device, brak telemetrii)
- FOSS (MIT / GPL-3.0)
- Nowoczesny Material 3 UI + mega funkcjonalne UX
- Modularna architektura
- Offline-first
- Małe, testowalne kroki
- Po każdym etapie aktualizuj CLAUDE.md

## Etapy

1. Design system + podstawowy UI (fokus na UX)
2. Call Shield
3. Link Shield (+ miejsce na VirusTotal API)
4. Message Shield
5. Historia + baza
6. Ustawienia serwisów zewnętrznych
7. Testy i dopracowanie UX

Po każdym etapie aktualizuj pamięć projektu.
