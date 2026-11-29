# Shield (Tarcza)

**FOSS, privacy-first ochrona przed spamem, phishingiem i niebezpiecznymi linkami na Androidzie.**

Lekka, modularna aplikacja, która **nie zastępuje** dialera ani SMS — tylko je screenuje.

## Funkcje

- **Call Shield** — blokowanie / wyciszanie spamowych połączeń
- **Message Shield** — ostrzeżenia o podejrzanych SMS-ach i wiadomościach z komunikatorów (przez powiadomienia, bez uprawnień SMS)
- **Link Shield** — analiza linków przed otwarciem
- **Skaner** — aplikacje i pliki sprawdzane po skrótach znanego złośliwego oprogramowania (jak Hypatia), offline
- **Otwarte bazy** — CERT Polska, KAD, HaGeZi i OpenPhish (bez klucza), URLhaus / ThreatFox / MalwareBazaar (darmowy klucz abuse.ch), PhoneBlock (darmowe konto)
- **Bloker reklam i trackerów** — lokalny VPN tylko dla DNS, szyfrowany DNS (DoH), raport aplikacji, tryb rodzinny
- **Opcjonalne API** — VirusTotal, AbuseIPDB, Google Safe Browsing (własny klucz)
- **Pełna praca offline**
- **Zero telemetrii, zero konta, zero reklam**

## Stack

- Kotlin + Jetpack Compose + Material 3
- Room (lokalna baza)
- CallScreeningService + NotificationListenerService
- Min. Android 10 (API 29)

## Status

**v0.31** — moduły: Link Shield, filtr połączeń z menedżerem połączeń i „Kto dzwoni”, Message Shield (PL + EN), bloker reklam
(VPN tylko DNS, szyfrowany DNS), skaner aplikacji i plików, wspólna Historia, kopia zapasowa szyfrowana hasłem, Test działania.
Aplikacja po polsku i angielsku. Szczegóły zmian: `CLAUDE.md` (sekcja „Decyzje”) i `fastlane/metadata/android/*/changelogs/`.

## Instalacja

Docelowo **F-Droid** (zgłoszenie w przygotowaniu — `docs/FDROID.md`) albo **Obtainium** z wydań na GitHubie.
Instalacja APK „z pliku” jest blokowana przez Play Protect (aplikacja czyta powiadomienia dla Message Shield).

## Budowanie

```bash
./gradlew :core:engine:test          # testy silnika (JVM)
./gradlew :app:assembleDebug          # APK debug
./gradlew :app:assembleRelease        # wydanie (R8; podpis z keystore.properties, jeśli jest)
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
