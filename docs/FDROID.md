# Wydanie w F-Droid

Tarcza musi trafiać do ludzi przez sklep (F-Droid / Obtainium): Play Protect blokuje instalację z pliku aplikacji,
która czyta powiadomienia (Message Shield). Repozytorium jest przygotowane — brakuje tylko kroków po stronie autora.

## Co jest gotowe w repozytorium

- **Metadane sklepu**: `fastlane/metadata/android/{pl-PL,en-US}/` — tytuł, krótki i pełny opis, ikona 512 px,
  8 zrzutów ekranu (PL i EN, generowane z testów: `python3 docs/store-screenshots.py`), lista zmian `changelogs/<versionCode>.txt` (dla każdej wersji dopisz nowy plik).
- **Przepis fdroiddata**: `docs/fdroid/io.github.jack4b.shield.yml` (kategorie, licencja, anty-funkcja NonFreeNet, build).
- **Build bez niewolnych elementów**: brak Google Play Services, Firebase i bibliotek śledzących; zależności na licencjach
  Apache-2.0 / GPL-zgodnych (`docs/THIRD_PARTY.md`); `dependenciesInfo` wyłączone (bez blobu podpisanego przez Google).
- **Powtarzalny build**: dwa czyste `./gradlew clean :app:assembleRelease` dają bajtowo identyczny
  `app-release-unsigned.apk` (sprawdzone dla 0.31.0 i 0.36.0). Listy danych w APK (PSL, ClearURLs) są w repozytorium,
  nie pobierane w czasie budowania.
- **Wrapper Gradle z sumą kontrolną** (`distributionSha256Sum`).
- **Podpis wydania** z pliku `keystore.properties` (poza repozytorium, w `.gitignore`); bez pliku build jest niepodpisany.

## Anty-funkcje

- **NonFreeNet** — opcjonalne serwisy online (VirusTotal, Google Safe Browsing, AbuseIPDB) i pobieranie baz
  (abuse.ch, PhoneBlock). Wszystko domyślnie wyłączone, wymaga klucza użytkownika i działa tylko na jego żądanie.
  Bazy CERT Polska, KAD, HaGeZi, OpenPhish i listy blokera to publiczne pliki — F-Droid zwykle ich nie oznacza.

## Kroki autora

1. **Klucz wydania** (raz, przechowuj bezpiecznie — utrata = brak aktualizacji dla obecnych użytkowników):
   ```bash
   keytool -genkeypair -v -keystore tarcza-release.jks -alias tarcza -keyalg RSA -keysize 4096 -validity 10000
   ```
   i plik `keystore.properties` w katalogu głównym (nie commitować):
   ```
   storeFile=/pełna/ścieżka/tarcza-release.jks
   storePassword=…
   keyAlias=tarcza
   keyPassword=…
   ```
2. **Tag wersji**: `git tag v0.36.0 && git push origin v0.36.0` (F-Droid wykrywa nowe wersje po tagach `v*`).
3. **Zgłoszenie**: fork `gitlab.com/fdroid/fdroiddata`, skopiuj `docs/fdroid/io.github.jack4b.shield.yml` do `metadata/`,
   sprawdź `fdroid lint io.github.jack4b.shield` i `fdroid build -v -l io.github.jack4b.shield`, otwórz Merge Request.
   Formularz MR pyta m.in. o anty-funkcje i uprawnienia — opisy są w `CLAUDE.md` (sekcja „Decyzje”).
4. **(Opcjonalnie) Twój podpis zamiast podpisu F-Droid** — dzięki powtarzalnym buildom F-Droid może publikować APK
   podpisane Twoim kluczem: dodaj do przepisu `Binaries:` (adres APK z wydania na GitHubie) i `AllowedAPKSigningKeys:`
   (SHA-256 certyfikatu: `apksigner verify --print-certs app-release.apk`). Wtedy można przechodzić między F-Droid,
   Obtainium i GitHub Releases bez odinstalowania.
5. **Obtainium** działa od razu po wydaniu na GitHubie (Releases z podpisanym APK).

## Uprawnienia, o które zapyta recenzja

| Uprawnienie | Po co | Kiedy proszone |
|---|---|---|
| Rola filtra połączeń | Call Shield (CallScreeningService) | przy włączaniu modułu |
| Dostęp do powiadomień | Message Shield (bez READ_SMS) | przy włączaniu modułu |
| READ_CONTACTS | wyjątek „kontakty”, tryb „tylko kontakty” | przy włączaniu opcji |
| READ_CALL_LOG | menedżer połączeń (lista z oceną) | po tapnięciu „Zezwól” |
| QUERY_ALL_PACKAGES | skaner aplikacji, raport blokera | — (normalne) |
| BIND_VPN_SERVICE | bloker reklam: VPN tylko dla DNS | przy włączaniu blokera |
| MANAGE_EXTERNAL_STORAGE | opcjonalne sprawdzanie pliku w chwili zapisu | po tapnięciu w Skanerze |
| INTERNET | pobieranie baz, serwisy na żądanie | — |
