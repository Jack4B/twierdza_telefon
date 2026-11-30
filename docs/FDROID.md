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
2. **Tag wersji**: `git tag v1.0.0 && git push origin v1.0.0` (F-Droid wykrywa nowe wersje po tagach `v*`).
3. **Zgłoszenie**: fork `gitlab.com/fdroid/fdroiddata`, skopiuj `docs/fdroid/io.github.jack4b.shield.yml` do `metadata/`,
   sprawdź `fdroid lint io.github.jack4b.shield` i `fdroid build -v -l io.github.jack4b.shield`, otwórz Merge Request.
   Formularz MR pyta m.in. o anty-funkcje i uprawnienia — opisy są w `CLAUDE.md` (sekcja „Decyzje”).
4. **(Opcjonalnie) Twój podpis zamiast podpisu F-Droid** — dzięki powtarzalnym buildom F-Droid może publikować APK
   podpisane Twoim kluczem: dodaj do przepisu `Binaries:` (adres APK z wydania na GitHubie) i `AllowedAPKSigningKeys:`
   (SHA-256 certyfikatu: `apksigner verify --print-certs app-release.apk`). Wtedy można przechodzić między F-Droid,
   Obtainium i GitHub Releases bez odinstalowania.
5. **Obtainium** działa od razu po wydaniu na GitHubie (Releases z podpisanym APK).

## Podpis na GitHubie (automatyczne wydania)

Workflow `.github/workflows/release.yml` na każdy tag `v*` buduje `assembleRelease`, podpisuje APK kluczem
z sekretów repozytorium, sprawdza podpis (`apksigner`) i dodaje `tarcza-<wersja>.apk` + `.sha256` do Releases.
Tag musi być równy `versionName` (inaczej build się zatrzymuje). Ręczne uruchomienie (Actions → Release →
Run workflow) zostawia APK jako artefakt, bez publikacji.

1. Utwórz klucz **na swoim komputerze** (krok 1 wyżej). Zrób kopię `.jks` i haseł w menedżerze haseł / na nośniku offline.
2. Zakoduj plik w Base64 (jedna linia):
   ```bash
   base64 -w0 tarcza-release.jks > tarcza-release.b64      # Linux
   base64 -i tarcza-release.jks -o tarcza-release.b64      # macOS
   ```
   Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("tarcza-release.jks")) | Out-File tarcza-release.b64`
3. GitHub → repozytorium → **Settings → Secrets and variables → Actions → New repository secret** (albo w środowisku
   **Settings → Environments → release**, gdzie można dodać wymóg zatwierdzenia przed użyciem klucza):

   | Nazwa | Wartość |
   |---|---|
   | `RELEASE_KEYSTORE_BASE64` | zawartość `tarcza-release.b64` |
   | `RELEASE_STORE_PASSWORD` | hasło magazynu |
   | `RELEASE_KEY_ALIAS` | `tarcza` |
   | `RELEASE_KEY_PASSWORD` | hasło klucza |

4. Usuń `tarcza-release.b64` z dysku. Klucza ani haseł nigdy nie wklejaj do issue, czatu ani plików w repo.
5. Wydanie: `git tag v1.0.0 && git push origin v1.0.0` → zakładka Actions → po kilku minutach APK w Releases.
   W podsumowaniu przebiegu jest **SHA-256 certyfikatu** — to wartość do `AllowedAPKSigningKeys` (krok 4 wyżej)
   i do zweryfikowania przez użytkowników Obtainium (AppVerifier).

Sekrety nie są dostępne dla workflow z forków, a klucz jest usuwany z maszyny po buildzie.

### Wydanie po podbiciu wersji (bez ręcznego tagu)

Autor zgodził się (30.11.2026), żeby kolejne wydania publikowały się bez ręcznego kliknięcia. Push na gałąź domyślną
z nową `versionName` (i `versionCode`) w `app/build.gradle.kts`, dla której nie ma jeszcze tagu, uruchamia pełne wydanie:
workflow sam tworzy tag `v<wersja>` na tym commicie, buduje i podpisuje APK, a opis wydania składa z
`fastlane/metadata/android/{pl-PL,en-US}/changelogs/<versionCode>.txt` + odcisk certyfikatu. Zwykły push bez zmiany wersji
kończy się na krótkim sprawdzeniu (job `check`). Tag wypchnięty ręcznie działa jak dotąd.

### Klucz bez Javy (OpenSSL, np. Termux na telefonie)

Plik PKCS#12 z OpenSSL działa jako `storeFile` (sprawdzone: build podpisany, `apksigner verify` OK). Jedno hasło
= `RELEASE_STORE_PASSWORD` i `RELEASE_KEY_PASSWORD`, alias = `-name`.
```bash
pkg install openssl termux-api          # termux-api + aplikacja Termux:API → schowek
openssl req -x509 -newkey rsa:4096 -sha256 -nodes -keyout key.pem -out cert.pem -days 10000 -subj "/CN=Tarcza"
openssl pkcs12 -export -inkey key.pem -in cert.pem -name tarcza -out tarcza-release.p12   # pyta o hasło
openssl x509 -in cert.pem -noout -fingerprint -sha256
shred -u key.pem cert.pem
base64 -w0 tarcza-release.p12 | termux-clipboard-set     # ~5,7 tys. znaków → Bitwarden i sekret GitHuba
```
Odtworzenie z kopii: `base64 -d tarcza-release.b64 > tarcza-release.p12`.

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
