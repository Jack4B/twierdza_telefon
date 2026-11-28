# Shield (Tarcza)

**FOSS, privacy-first ochrona przed spamem, phishingiem i niebezpiecznymi linkami na Androidzie.**

Lekka, modularna aplikacja, która **nie zastępuje** dialera ani SMS — tylko je screenuje.

## Funkcje

- **Call Shield** — blokowanie / wyciszanie spamowych połączeń
- **Message Shield** — ostrzeżenia o podejrzanych SMS-ach i wiadomościach z komunikatorów (przez powiadomienia, bez uprawnień SMS)
- **Link Shield** — analiza linków przed otwarciem
- **Otwarte bazy** — PhoneBlock, OpenPhish, URLhaus, StevenBlack
- **Opcjonalne API** — VirusTotal, AbuseIPDB, Google Safe Browsing (własny klucz)
- **Pełna praca offline**
- **Zero telemetrii, zero konta, zero reklam**

## Stack

- Kotlin + Jetpack Compose + Material 3
- Room (lokalna baza)
- CallScreeningService + NotificationListenerService
- Min. Android 10 (API 29)

## Status

**v0.3.** Działa: **Link Shield** (offline, „Udostępnij” / „Otwórz za pomocą” / zaznaczenie tekstu, czyszczenie trackerów, opcjonalny VirusTotal), **Call Shield** (filtrowanie połączeń: reguły numerów i prefiksów, wyjątki, STIR/SHAKEN, historia z „Odblokuj”) oraz **Message Shield** (ostrzeżenia o oszustwach w SMS-ach i komunikatorach, analiza na telefonie, słowa kluczowe, zaufani nadawcy). W przygotowaniu: feedy OpenPhish/URLhaus, import CSV, PhoneBlock.

## Budowanie

```bash
./gradlew :core:engine:test          # testy silnika (JVM)
./gradlew :app:assembleDebug          # APK debug
./gradlew :app:recordRoborazziDebug   # zrzuty ekranów → docs/screenshots (kopiuj z app/build/outputs/roborazzi)
```

Wymaga JDK 17+ i Android SDK 36.

## Prywatność

- On-device first
- Zapytania zewnętrzne tylko hashowane lub na żądanie użytkownika
- Klucze API przechowywane lokalnie (EncryptedSharedPreferences)
- Reproducible builds (F-Droid)
- Licencja **GPL-3.0-or-later** (plik `LICENSE`)

## Dokumentacja

- `konspekt.md` — pełna koncepcja
- `CLAUDE.md` — pamięć projektu
- `AGENTS.md` — role agentów

---
*Shield – Tarcza przed spamem i phishingiem.*
