# Shield (Tarcza)

**FOSS, privacy-first ochrona przed oszustwami na Androidzie — linki, SMS-y, połączenia, reklamy i złośliwe aplikacje.**
Wszystko działa na telefonie: bez konta, bez telemetrii, bez reklam. Tarcza **nie zastępuje** aplikacji Telefon ani SMS —
sprawdza połączenia, wiadomości i linki, zanim zrobią szkodę.

<p>
<img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/1.png" width="200" alt="Start: stan ochrony, pole Sprawdź, zatrzymane dziś">
<img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/2.png" width="200" alt="Wynik sprawdzenia groźnego linku z punktami ryzyka">
<img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/3.png" width="200" alt="Połączenia: ocena numerów i blokowanie">
<img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/4.png" width="200" alt="Zdarzenia: oś czasu zatrzymanych połączeń, wiadomości i linków">
</p>
<p>
<img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/5.png" width="200" alt="Sieć: bloker reklam, wykres dnia, top domen">
<img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/6.png" width="200" alt="Dlaczego zablokowana: lista blokująca domenę i zezwolenie w jednej aplikacji">
<img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/7.png" width="200" alt="Ochrona: moduły ze stanem i ustawienia">
<img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/8.png" width="200" alt="Wiadomości: tester SMS-a z werdyktem">
</p>

## Funkcje

| Moduł | Co robi |
|---|---|
| **Linki** | Ocena offline z punktami ryzyka: podszywanie się pod marki, homografy, podejrzane domeny, pliki APK, przekierowania. Bazy oszustw na telefonie (CERT Polska, KAD, HaGeZi, OpenPhish, URLhaus, ThreatFox), usuwanie trackerów (ClearURLs), rozwijanie skróconych linków, własne reguły domen. Działa z „Otwórz za pomocą”, „Udostępnij”, zaznaczania tekstu i jako domyślna przeglądarka. |
| **Filtr połączeń** | Blokady numerów i prefiksów, zaufane, kontakty, tryb „tylko kontakty”, wangiri i VoIP, numery zagraniczne, STIR/SHAKEN. „Kto dzwoni” offline (rodzaj numeru, miasto / kraj, zgłoszenia PhoneBlock — bez wysyłania numeru), menedżer połączeń z oceną. **Strażnik rozmowy** ostrzega, gdy w rozmowie z obcym numerem otwierasz bank albo zdalny pulpit. |
| **Wiadomości** | Ostrzeżenia o oszustwach w SMS-ach i komunikatorach (dopłata do paczki, BLIK, „mamo, nowy numer”) po polsku i angielsku — przez dostęp do powiadomień, bez uprawnień SMS. Zrzut ekranu z wiadomością Tarcza czyta sama, bez internetu. [Sprawdź wyniki testu](docs/SKUTECZNOSC.md). |
| **Bloker reklam** | Lokalny VPN tylko dla DNS (ruch nie jest podsłuchiwany), szyfrowany DNS (DoH), polskie i światowe listy, „Dlaczego zablokowana?” z zezwoleniem w jednej aplikacji, ulubione aplikacje, odcinanie internetu, ciche godziny, tryb rodzinny z PIN-em, licznik od początku. Własny serwer **WireGuard** działa razem z blokerem. |
| **Skaner** | Aplikacje i pliki porównywane ze skrótami znanego malware (MalwareBazaar, ThreatFox — baza rośnie z każdym odświeżeniem), opcjonalnie online po skrócie w VirusTotal, Kaspersky OpenTIP, Koodous i CIRCL (także automatycznie dla nowych aplikacji i plików), wysłanie nieznanego pliku do VirusTotal, pilnowanie folderu Pobrane, audyt ryzykownych uprawnień. |
| **Zdarzenia** | Oś czasu wszystkiego, co Tarcza zatrzymała, z akcjami przy wpisie (odblokuj, zgłoś, to nie oszustwo). |

**Prywatność:** serwisy online (VirusTotal, Google Safe Browsing, AbuseIPDB, Kaspersky OpenTIP, Koodous, CIRCL) są opcjonalne,
działają tylko z Twoją zgodą (i kluczem, gdy jest wymagany), a dla plików wysyłają tylko skrót SHA-256. Klucze API są szyfrowane w Android Keystore. Kopia zapasowa może być szyfrowana hasłem.
Test działania sprawdza każdy moduł na Twoim telefonie. Aplikacja po polsku i angielsku.

## Instalacja

- **Windows** — instalator `tarcza-windows-<wersja>.msi` w [wydaniach na GitHubie](https://github.com/Jack4B/twierdza_telefon/releases) (od 1.2.0): **bloker reklam i zagrożeń dla całego systemu (od 1.3.0, jak AdGuard)** — lokalny serwer DNS z listami jak w telefonie, szyfrowany DNS, dziennik zapytań, ikona w zasobniku; sprawdzanie linków, wiadomości i plików, reguły domen i słów kluczowych, kopia zapasowa zgodna z telefonem (także szyfrowana); od 3.5.0 „Coś nie działa?”, przewodnik „Podejrzewam oszustwo” i ostrzeżenie, gdy WireGuard omija Tarczę; od 3.6.0 sprawdzanie zrzutów ekranu (Ctrl + V); od 3.7.0 ostrzeżenie, gdy działa zdalny pulpit (AnyDesk, TeamViewer), a otwierasz stronę banku; od 3.8.0 programy bez filtra i zgoda Zapory Windows dla programów takich jak LocalSend. Instalator nie jest podpisany — SmartScreen pokaże „Nieznany wydawca” → Więcej informacji → Uruchom mimo to.

- **F-Droid** — zgłoszenie w przygotowaniu (`docs/FDROID.md`).
- **Obtainium** — z wydań na GitHubie (podpisany APK dodawany automatycznie przy tagu `v*`, `.github/workflows/release.yml`).

Instalacja APK „z pliku” jest blokowana przez Play Protect (rozszerzona ochrona przed oszustwami blokuje aplikacje
czytające powiadomienia — tego wymaga ochrona wiadomości). Instalator sklepu (F-Droid, Obtainium) nie jest blokowany.

Wymagania: Android 10 (API 29) lub nowszy.

## Budowanie

```bash
./gradlew :core:engine:test             # testy silnika (JVM)
./gradlew :app:testDebugUnitTest        # testy aplikacji (Robolectric)
./gradlew :app:recordRoborazziDebug     # zrzuty wszystkich ekranów + audyt tekstów (PL/EN, 3 rozmiary)
./gradlew :app:assembleRelease          # wydanie (R8; podpis z keystore.properties, jeśli jest)
python3 docs/store-screenshots.py       # zrzuty do sklepu i README z wyników Roborazzi
```

JDK 17+, Android SDK 36. Build jest powtarzalny (dwa czyste buildy → identyczny APK).

## Technologia

Kotlin, Jetpack Compose, Material 3, Room, DataStore. Moduł `core/engine` to czysty Kotlin (analiza linków, wiadomości,
numerów, filtr DNS) testowany na JVM. Bez Google Play Services, Firebase i bibliotek śledzących.

## Dokumentacja

- `CLAUDE.md` — stan projektu, architektura i wszystkie decyzje
- `docs/FDROID.md` — wydanie w F-Droid, uprawnienia, klucz wydania
- `docs/SKUTECZNOSC.md` — wyniki na prawdziwych oszustwach i zwykłych wiadomościach
- `docs/device-testing.md` — test na telefonie (lista kontrolna)
- `docs/design-system.md`, `docs/ux-flows.md` — wygląd i przepływy
- `docs/TRANSLATING.md` — tłumaczenia (Weblate)
- `docs/THIRD_PARTY.md` — licencje list, czcionek i bibliotek
- `docs/konspekt.md` — pierwotna koncepcja

## Licencja

**GPL-3.0-or-later** (`LICENSE`). Listy i czcionki na własnych licencjach — `docs/THIRD_PARTY.md`.

---
*Shield — Tarcza przed oszustwami.*
