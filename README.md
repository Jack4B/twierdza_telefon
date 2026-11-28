# Shield (Tarcza)

**FOSS, privacy-first ochrona przed spamem, phishingiem i niebezpiecznymi linkami na Androidzie.**

Lekka, modularna aplikacja, która **nie zastępuje** dialera ani SMS — tylko je screenuje.

## Funkcje

- **Call Shield** — blokowanie / wyciszanie spamowych połączeń
- **Message Shield** — ostrzeżenia o podejrzanych SMS-ach i wiadomościach z komunikatorów (przez powiadomienia, bez uprawnień SMS)
- **Link Shield** — analiza linków przed otwarciem
- **Skaner** — aplikacje i pliki sprawdzane po skrótach znanego złośliwego oprogramowania (jak Hypatia), offline
- **Otwarte bazy** — CERT Polska i OpenPhish (bez klucza), URLhaus / ThreatFox / MalwareBazaar (darmowy klucz abuse.ch), PhoneBlock (darmowe konto)
- **Opcjonalne API** — VirusTotal, AbuseIPDB, Google Safe Browsing (własny klucz)
- **Pełna praca offline**
- **Zero telemetrii, zero konta, zero reklam**

## Stack

- Kotlin + Jetpack Compose + Material 3
- Room (lokalna baza)
- CallScreeningService + NotificationListenerService
- Min. Android 10 (API 29)

## Status

**v0.10.** Nowe: **bloker reklam i trackerów** (lokalny VPN tylko dla DNS, polskie listy MajkiIT, HaGeZi, AdGuard; pomijane aplikacje, własne domeny, wstrzymanie, dziennik, kafelek w Szybkich ustawieniach). **v0.9:** kierunki wangiri i VoIP, wyciszanie numerów zagranicznych, zgłaszanie spamu do PhoneBlock, poprawione łamanie polskich tekstów (automatyczny audyt), konspekt blokera reklam przez VPN (`docs/vpn-adblock-plan.md`). **v0.8:** polska lista **KAD (KADhosts)** i światowa **HaGeZi** jako bazy offline, nowe **Centrum kontroli** na Pulpicie. **v0.7:** **Test działania** (każdy moduł sprawdzany na telefonie, z naprawą jednym tapnięciem), Tarcza jako **domyślna przeglądarka** (każde kliknięcie sprawdzane — jak URLCheck), **skan pliku/APK z „Udostępnij”** z analizą uprawnień i **automatyczny skan nowych aplikacji** (jak Hypatia). Działa: **Link Shield** (offline: heurystyki, przekierowania, trackery, bazy CERT Polska / OpenPhish / URLhaus / ThreatFox; online na żądanie: VirusTotal, Google Safe Browsing, AbuseIPDB), **Call Shield** (reguły, wyjątki, STIR/SHAKEN, lokalna lista PhoneBlock), **Message Shield**, **Skaner aplikacji i plików** (jak Hypatia, skróty MalwareBazaar/ThreatFox, offline), wspólna **Historia**, import/eksport reguł CSV. Nowy wygląd Material 3 (paleta generowana algorytmem HCT). Przetestowane na Realme GT7T (Android 16).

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
