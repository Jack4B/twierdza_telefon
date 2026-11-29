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
| 6. Ustawienia → Serwisy zewnętrzne | ✅ Bazy offline: CERT Polska, **KAD — Polskie Filtry (KADhosts)**, **HaGeZi TIF mini** (0.8), OpenPhish, URLhaus, ThreatFox, MalwareBazaar; online: VirusTotal, Google Safe Browsing, AbuseIPDB; numery: PhoneBlock (lista lokalna); kreatory kluczy + „Testuj klucz”; PhishTank wstrzymany |
| 2. Call Shield | ✅ **0.23: Menedżer połączeń** (rejestr z oceną, sprawdź/zablokuj numer); CallScreeningService, reguły numer/prefiks (Room), wyjątki, STIR/SHAKEN, powiadomienie z „Odblokuj”, Historia połączeń, ekran Reguł; **0.9**: zestawy prefiksów (wangiri, VoIP +48 39), wyciszanie numerów zagranicznych, „Zgłoś do PhoneBlock” z Historii |
| 4. Message Shield | ✅ NotificationListenerService (SMS + komunikatory), heurystyki PL, ostrzeżenia z akcjami, tester w aplikacji, słowa kluczowe, zaufani nadawcy |
| 5. Historia + Room + feedy | ✅ Room v3 (migracje 1→2→3 testowane), feedy OpenPhish + URLhaus (Auth-Key) w lokalnej bazie i indeksie w pamięci, historia linków, wspólna Historia z filtrami, import/eksport reguł CSV |
| 7. Testy i dopracowanie UX | 🔄 test na Realme GT7T / Android 16 ✅; **redesign 0.6** (paleta M3 generowana, listy segmentowe, karty stanu); **Test działania 0.7**; **Centrum kontroli 0.8**; **0.9: automatyczny audyt tekstów (TextAudit) w 3 rozmiarach ekranu**; dalej: teksty → strings.xml, TalkBack, onboarding |
| 8. Skaner (jak Hypatia) | ✅ SHA-256 aplikacji (APK + split) i plików z folderu (SAF) vs lokalna baza skrótów (MalwareBazaar: najnowsze APK + 20 rodzin Android; ThreatFox); Odinstaluj / Usuń / VirusTotal po skrócie; **0.7**: skan nowych instalacji/aktualizacji, „Udostępnij plik/APK → Skanuj w Tarczy” z analizą uprawnień |
| 10. Bloker reklam (VPN tylko DNS, jak AdGuard/Blokada) | ✅ 0.10–0.11: silnik `engine/dns`, `ShieldVpnService` (usługa pierwszoplanowa, powiadomienie z licznikiem), 15 list w grupach + własne z URL, bazy bezpieczeństwa, pomijane i tymczasowo odblokowane aplikacje, własne domeny, wstrzymanie, dziennik z wykresem, blokada DoH przeglądarek, autostart, auto-odświeżanie, kafelek QS, Test działania; 🔜 szyfrowany DNS do serwera, test na telefonie — `docs/vpn-adblock-plan.md` |
| 11. Kontrola i raporty blokera | ✅ 0.12: raport aplikacji (dziś / 7 dni, „łączyła się z N serwerami”), tryb rodzinny (hazard, dla dorosłych, media społecznościowe, zakupy; PIN), harmonogram (kategorie/domeny w dniach i godzinach, także przez północ), podpowiedź Firefox + uBlock Origin z Polskimi Filtrami |
| 12. Statystyki na Pulpicie + automatyczne odświeżanie | ✅ 0.13: karta „Statystyki ochrony” (dziś / 7 dni: reklamy i trackery, połączenia, wiadomości, linki), auto-odświeżanie wszystkich pobranych baz (JobScheduler) |
| 13. Dopracowanie 0.16–0.17 | ✅ kopia zapasowa do pliku, onboarding (4 kroki), „tylko kontakty”, audyt uprawnień, krótszy Pulpit, podsumowanie tygodnia, ekran Powiadomienia, SafeSearch w trybie rodzinnym, skaner QR (ZXing), DoH do serwera DNS, pilnowanie folderu Pobrane, widżet, audyt dostępności (NO_LABEL) |
| 15. Języki (0.21) | ✅ wszystkie teksty w zasobach: angielski domyślnie, polski w `values-pl`; audyt tekstów w obu językach |
| 14. Sekcja Sieć + analityka (0.18–0.19) | ✅ 0.19: aplikacje ustalane przed odpowiedzią, przycisk odcięcia internetu, ciche godziny; osobna zakładka dolnego paska „Sieć”: Przegląd, Domeny, Aplikacje (kategorie + zapora w szczegółach), Dziennik — listy porcjami; szczegóły aplikacji; własne okno „Otwórz w” zamiast systemowego |
| 16. Pulpit 2.0 + edytor list (0.22) | ✅ 0.22.1: zwarty Pulpit (pasek stanu, chipy); szybkie akcje, moduły z przełącznikami, ostatnio zatrzymane; edytor list (sprawdź domenę, ukryj/usuń/edytuj, rozmiar); przegląd UI (spacje w zasobach, numery, Historia → Reklamy) |
| 9. Test działania + parytet URLCheck | ✅ ekran diagnostyki (15 testów, naprawa 1 tapnięciem, test na żywo Message Shield, plik testowy skanera); Tarcza jako domyślna przeglądarka, przeglądarka docelowa, „bezpieczne otwieraj od razu” |

## Architektura

```
:core:engine   czysty Kotlin/JVM — logika bez Androida, testy JVM
  engine/link  ParsedUrl (parser odporny na IDN), Domains, LinkAnalyzer, UrlCleaner,
               LinkExtractor, Confusables (homografy), KnownLists, DomainReputation
  engine/call  PhoneNumbers (E.164 bez libphonenumber), CallRule/RuleList/RuleKind, PrefixPack (wangiri, PL VoIP),
               CallScreeningEngine (CallPolicy + IncomingCall → CallDecision), NumberReputation
  engine/message MessageAnalyzer (sygnały + punkty, wzorce PL po normalizacji bez diakrytyków)
  engine/feed  FeedParser (URL, domeny, hosts, CSV/JSON URLhaus, JSON ThreatFox; kotlinx-serialization), FeedEntries,
               FeedMatcher (wspólna reguła dopasowania), FeedIndex (w pamięci, testy), RulesCsv
  engine/link  + RedirectUnwrapper (google.com/url, l.facebook.com, SafeLinks… — offline)
  engine/feed  + PhoneBlockParser (lista numerów), HashFeedParser (skróty MalwareBazaar/ThreatFox)
  engine/dns   IpUdpPacket, DnsQuery (odpowiedzi 0.0.0.0/::/NODATA/NXDOMAIN), DomainSet (FNV-1a 64 bit, sufiksy), DnsFilter, FilterListParser
  engine/scan  ApkRisk (heurystyka uprawnień APK: ułatwienia dostępu, SMS, nakładki, admin… → LOW/ELEVATED/HIGH)
:app           Android (Compose, M3)
  data/        settings (DataStore, w tym CallPolicy), secrets (ApiKeyStore → EncryptedSharedPreferences),
               services (ExternalService – katalog, VirusTotalClient),
               db (Room v6 bez zmian w 0.7: …, feed_entries z indeksem host, number_reputation, malware_hashes; schematy w app/schemas),
               adblock (AdblockRepository: DataStore „adblock” + listy w filesDir/adblock; AdblockRuntime), scan (MalwareScanner, FileInspector, AppWatcher), selftest (SelfTestBus), calls, messages,
               feeds (FeedRepository — wyszukiwanie w bazie), links (LinkHistoryRepository, Unshortener),
               services (Http, SafeBrowsingClient, AbuseIpDbClient, OnlineVerdict, KeyTester, PhoneBlockReporter)
  ui/          theme (tokeny), components (+ Adaptive: fits, MetaRow, breakableHost), navigation (type-safe routes, dolny pasek)
  feature/     network (Sieć: NetworkScreen z zakładkami, NetworkAppScreen), adblock (ShieldVpnService, AdblockActionReceiver, AdblockTileService, AdblockScreen, AdblockListsScreen (edytor list), AdblockAppsContent, AdblockLogContent, AdblockStatsCards), home (ControlCenter = karta stanu, HomeDashboard: szybkie akcje, moduły, ostatnio zatrzymane), diagnostics (Test działania: DiagnosticsViewModel, SystemChecks), links (+ LinkInterceptActivity, LinkShieldScreen, BrowserList), calls (ShieldCallScreeningService, CallNotifier,
               CallActionReceiver, CallShieldScreen, rola/uprawnienia), messages (ShieldNotificationListener,
               MessageNotifier, MessageActionReceiver, MessageShieldScreen z testerem), scan (ScanScreen, ScanFileActivity), history,
               rules, settings
  ui/theme     Color.kt + StatusColors.kt WYGENEROWANE skryptem docs/palette-gen.mjs (nie edytować ręcznie)
  ShieldApp.kt AppContainer — ręczne DI
```

- Pakiet / applicationId: `io.github.jack4b.shield` (debug: `.debug`). minSdk 29, target/compile 36.
- Toolchain: AGP 8.13.2, Gradle 8.14.3, Kotlin 2.2.21, Compose BOM 2025.12.01 (stabilne, sprawdzone; aktualizacja do AGP 9 / Kotlin 2.4 — osobny krok).
- Komendy: `./gradlew :core:engine:test`, `:app:testDebugUnitTest`, `:app:recordRoborazziDebug` (zrzuty → kopiować do `docs/screenshots/`), `:app:assembleRelease` (~4 MB po R8), `:app:assemblePreview` (APK do testów na telefonie: R8 + podpis debug, pakiet `.preview`).
- Test na urządzeniu: `docs/device-testing.md` (instalacja, ustawienia z ograniczeniami, uprawnienia, Realme/bateria, lista kontrolna).

## Decyzje

- **Link Shield jako pierwszy moduł** (przed Call Shield): działa na każdym urządzeniu bez ról systemowych, w 100% offline, testowalny na JVM; główny wyróżnik vs SpamBlocker.
- **Werdykt linku = punkty**: LOW 1, MEDIUM 2, HIGH 4, CRITICAL 10; ≥6 niebezpieczny, ≥2 podejrzany. Zaufana domena użytkownika → bezpieczny (poza `javascript:`/`data:`).
- **Kolory statusów nie podlegają dynamic color**; dynamic color domyślnie wyłączony; motyw domyślnie ciemny.
- **Zgoda na serwis** włącza się automatycznie przy zapisaniu klucza; każde zapytanie i tak wymaga tapnięcia przy linku. Do VirusTotal wysyłany jest adres **bez trackerów**.
- **Brak backupu** (`allowBackup=false` + `data_extraction_rules` wykluczają wszystko).
- **Wyłączenie Link Shield** wyłącza komponent `LinkInterceptActivity` → Tarcza znika z „Otwórz za pomocą”/„Udostępnij”.
- **Licencja GPL-3.0-or-later**: copyleft chroni użytkowników przed zamkniętymi forkami (np. z telemetrią); zgodna z kodem MIT (SpamBlocker) i danymi LGPL-3.0 (ClearURLs); standard w F-Droid.
- **Kolejność decyzji Call Shield**: zaufane > kontakty > blokady (numer przed prefiksem, dłuższy prefiks wygrywa) > ukryte > powtórne połączenie (5 min) > reputacja > **zestawy prefiksów** > **numery zagraniczne** > STIR/SHAKEN. Heurystyki (STIR/SHAKEN, numery zagraniczne) tylko **wyciszają**, nigdy nie odrzucają; zestawy prefiksów domyślnie wyciszają (opcja: odrzuć).
- **Zestawy prefiksów (0.9)**: WANGIRI domyślnie włączony (+870, +881–883, +979 i kraje z kampanii wangiri: +222, +224, +225, +232, +235, +237, +242, +243, +252, +269, +675, +677, +678, +682, +688; kierunek własnego kraju nigdy), PL_VOIP (+48 39) domyślnie wyłączony. W historii wpis z prefiksem (synthetic `CallRule`), więc „Odblokuj” działa jak zwykle. Numer zagraniczny = `+` i inny kod niż kraj sieci/SIM.
- **Brak otwartej polskiej bazy numerów spamu** (CERT 8080 nie publikuje listy, UKE też nie; serwisy „kto dzwonił” bez API) — dlatego zestawy prefiksów + zgłaszanie do PhoneBlock.
- **Zgłoś do PhoneBlock (0.9)**: `POST https://phoneblock.net/phoneblock/api/rate`, `Authorization: Bearer`, JSON `{phone (+48…), rating (G_FRAUD, E_ADVERTISING, C_PING, D_POLL, F_GAMBLE, B_MISSED), comment:""}` — z kodu źródłowego (`RateServlet`, `RateRequest`). Tylko po wyborze kategorii w oknie, które mówi, co jest wysyłane; brak klucza → Snackbar „Ustaw” → ekran PhoneBlock.
- **Fail-open**: błąd lub przekroczenie 3 s w `CallScreeningService` → połączenie przechodzi.
- Domyślna akcja dla blokad: **Odrzuć** (zmienialna na Wycisz). Odrzucone połączenia zostają w systemowym rejestrze połączeń (`setSkipCallLog(false)`).
- **Historia zapisuje tylko zatrzymane połączenia** (przepuszczonych nie) — minimalizacja danych. Licznik „powtórnych prób” liczy się z tej historii.
- **„Odblokuj”** = usuń jawną blokadę numeru + dodaj do zaufanych (działa też przy blokadzie prefiksem); zawsze z „Cofnij”.
- Uprawnienia proszone w momencie potrzeby: rola filtra połączeń przy włączaniu modułu, powiadomienia zaraz po roli (Android 13+), kontakty dopiero przy włączaniu wyjątku „Kontakty”.
- Normalizacja numerów krajowych wg kodu kraju sieci/SIM (`TelephonyManager`), domyślnie +48.
- **Message Shield przez powiadomienia, nie uprawnienia SMS**: bez bycia domyślną aplikacją SMS nie da się blokować wiadomości, więc Tarcza **ostrzega** (osobne powiadomienie), niczego nie usuwa. Działa też dla Signal/WhatsApp/Telegram itd. Bez uprawnień READ/RECEIVE_SMS.
- **Werdykt wiadomości = punkty sygnałów**: ≥8 i silny sygnał (groźny link, prośba o BLIK/PIN, słowo użytkownika) → niebezpieczna; ≥3 → podejrzana. Same słowa bez silnego sygnału = najwyżej „podejrzana”. „Paczka” to tylko wzmacniacz (1 pkt).
- Prośba o kod rozpoznawana tylko z czasownikiem żądania i bez „nie” przed nim („Nie przekazuj nikomu kodu” ≠ oszustwo).
- **Zapisywane są tylko oznaczone wiadomości**; fragment treści (400 znaków) można wyłączyć — zostaje nadawca, powody i oczyszczone linki.
- Zakres domyślny: aplikacje SMS + popularne komunikatory (+ domyślna aplikacja SMS wykryta w systemie); opcjonalnie wszystkie aplikacje.
- Fałszywy alarm wiadomości: „To nie oszustwo” (z powiadomienia lub Historii) → nadawca do zaufanych.
- Schematy Room są w assetach **tylko wariantu debug** (testy migracji w Robolectric); release ich nie zawiera.
- **Feedy**: pierwsze pobranie tylko przyciskiem „Pobierz teraz”; zgoda na serwis = „używaj tej bazy”. **Od 0.13 automatyczne odświeżanie** (`Refresher` + systemowy `JobScheduler`, bez WorkManagera): tylko bazy już pobrane i z zgodą + listy blokera; domyślnie codziennie, tylko Wi-Fi, nie przy niskiej baterii, przetrwa restart (`setPersisted`); wyłączalne w Ustawieniach → Serwisy zewnętrzne; wynik ostatniego przebiegu na karcie. Wpisy w Room z indeksem `host`; **sprawdzanie = zapytanie do bazy** po kandydatach hosta (od 0.5; wcześniej indeks w pamięci — nie skaluje się do 127 tys. domen CERT). ~0,5 ms/link. Analiza zawsze poza wątkiem głównym (Room blokuje main). Podmiana feedu atomowa (transakcja).
- **CERT Polska** (`hole.cert.pl/domains/v2/domains.txt`, ~127 tys. domen, 2,7 MB, bez klucza) — najważniejsze źródło dla PL; Pulpit podpowiada pobranie, dopóki nie ma żadnej bazy.
- **ThreatFox** (`POST threatfox-api.abuse.ch/api/v1/ {"query":"get_iocs","days":3}`, nagłówek Auth-Key): url/domena/ip:port; `is_compromised=true` → nigdy cała domena, tylko adres. **Wspólny klucz z URLhaus** (`keyId = abuse_ch`, fallback na stare `urlhaus`). Uwaga: ponowne wygenerowanie klucza na auth.abuse.ch unieważnia poprzedni.
- **Sprawdzanie online** = jeden przycisk „Sprawdź online (N)” odpytuje równolegle wszystkie gotowe serwisy (klucz + zgoda): VirusTotal, Google Safe Browsing (klucz w nagłówku `X-Goog-Api-Key`, nie w URL), AbuseIPDB (tylko dla linków z adresem IP). Wspólny model `OnlineVerdict`.
- **Rozpakowywanie przekierowań offline** (`RedirectUnwrapper`): cel z parametru (q/u/url/to…) jest oceniany zamiast przekierowania; maks. 3 poziomy; karta pokazuje „Przez: …”.
- **Rozwijanie skrótów online** (`Unshortener`, na żądanie): HEAD/GET **tylko do hostów skracaczy** bez podążania za przekierowaniem — nigdy nie łączy się ze stroną docelową (pułapki rejestrujące kliknięcia). Maks. 5 przeskoków.
- **Kreator klucza**: `ExternalService.keySteps` (tekst + link do właściwej strony), „Testuj klucz” = lekkie zapytanie (VT: lookup google.com; URLhaus: recent/limit/1; ThreatFox: search_ioc; GSB: oficjalny URL testowy; AbuseIPDB: 127.0.0.1).
- Serwisy w Ustawieniach pogrupowane wg `ServiceKind`: Bazy offline / Sprawdzanie online / Numery — od razu widać, co wysyła dane.
- **PhoneBlock = lista lokalna** (z kodu źródłowego haumacher/phoneblock): `GET /phoneblock/api/blocklist` z `Authorization: Bearer <klucz API z ustawień konta>`; pełna lista najwyżej raz na 30 dni, potem `?since=wersja` (votes=0 = usuń). Numery w `number_reputation`, sprawdzane lokalnie w `CallScreeningService` — **numer dzwoniącego nigdy nie jest wysyłany**. Spam od 4 głosów. Odrzucone alternatywy: `/api/num/{numer}` (pełny numer), `/api/check?sha1=` (SHA-1 numeru da się odwrócić słownikiem — to pseudonimizacja, nie anonimowość).
- **Skaner (jak Hypatia)**: skrót SHA-256 całego pliku/APK porównany z `malware_hashes` (Room). Źródła: MalwareBazaar (`get_file_type apk` + `get_siginfo` dla 20 rodzin Android, ~2000 skrótów, przerwa 300 ms między zapytaniami) i skróty `sha256_hash` z ThreatFox (~800). Na żywo 28.11.2026: 2757 sygnatur. ClamAV (`database.clamav.net`) zwraca 403 poza freshclam, serwer baz Hypatii (divested.dev) nie odpowiada przez proxy — do ponownej próby. Aplikacje: `QUERY_ALL_PACKAGES` (jak Hypatia), domyślnie tylko instalowane przez użytkownika; foldery przez SAF (bez uprawnień do pamięci), limit 5000 plików / 512 MB. VirusTotal po skrócie (nigdy plik).
- **Redesign 0.6**: paleta z `@material/material-color-utilities` (SchemeFidelity, seed `#3B5BDB`), statusy zharmonizowane (czerwień bez harmonizacji), stonowane kontenery; kolor statusu tylko w ikonach/pigułkach, karty stanu neutralne (`StatusCard`) — brak konfliktu z dynamic color; listy segmentowe (`GroupCard`/`GroupItem`, styl Androida 16); kompaktowe nagłówki; pigułki w `FlowRow` (duża czcionka).
- **Test działania (0.7)**: diagnostyka sprawdza zachowanie, nie tylko flagi — prawdziwy wpis z bazy musi zostać zablokowany, silnik połączeń dostaje symulowane połączenie, Message Shield dostaje własne powiadomienie ze znacznikiem `EXTRA_SELF_TEST` (usługa ocenia je, zgłasza przez `SelfTestBus` i usuwa; nie trafia do Historii ani ostrzeżeń), skaner dostaje plik testowy (stała treść, skrót zawsze wykrywany jak EICAR; źródło `TEST`). Każdy wynik ma akcję naprawy.
- **Test na żywo Message Shield (0.7.1, po porażce na Realme GT7T)**: powiadomienie rozpoznawane po **tagu** (`tarcza_self_test`, przetrwa redakcję treści/dodatków w Androidzie 15+), kanał `self_test_v2` o zwykłej ważności bez dźwięku (część systemów nie daje „cichych” powiadomień usługom nasłuchu). Gdy zdarzenie nie dotrze w 4 s, usługa szuka go w `activeNotifications` → rozróżnienie: „nie dostaje zdarzeń na bieżąco” (WARN) vs „nie widzi wcale” (FAIL, sprawdź dozwolone typy powiadomień) vs „treść ukryta”. „Połącz ponownie” = `requestUnbind()` + `requestRebind()`.
- **Domyślna przeglądarka (jak URLCheck)**: rola `ROLE_BROWSER` dla `LinkInterceptActivity` (filtr VIEW http/https już był). `UrlOpener` wybiera: przeglądarka z ustawień → prawdziwa domyślna → jedyna inna przeglądarka → chooser bez Tarczy. „Bezpieczne otwieraj od razu” tylko dla kliknięć (ACTION_VIEW), nie dla Udostępnij/zaznaczenia.
- **Skan nowych aplikacji**: odbiornik PACKAGE_ADDED/REPLACED rejestrowany dynamicznie w `ShieldNotificationListener` (działa, dopóki działa usługa — bez osobnej usługi w tle) + przy każdym starcie `getChangedPackages(sequence)`; pierwszy start tylko zapamiętuje numer. Powiadomienie tylko przy wykryciu. Domyślnie włączone, offline.
- **Plik → Tarcza**: `ScanFileActivity` (SEND application/*, VIEW APK z content://); plik kopiowany do cache z liczeniem SHA-256, dla APK `getPackageArchiveInfo` (uprawnienia + uprawnienia usług/odbiorników), kopia usuwana od razu. Heurystyka uprawnień to podpowiedź („Ryzykowna aplikacja”), nigdy werdykt „malware”.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`: tylko okno systemowe na żądanie z Testu działania (F-Droid to akceptuje; Play ma ograniczenia — nie dotyczy).
- **Polskie i światowe listy domen (0.8)**, porównane z CERT na danych z 28.11.2026: **KADhosts** (FiltersHeroes, CC BY-SA 4.0, format hosts; 51 tys. linii = 25 589 unikalnych domen, bo połowa to duplikaty `www.`; 2 889 spoza CERT, w tym 1 119 `.pl`; obejmuje też listę hazardową MF, ostrzeżenia KNF, piractwo — opis mówi o tym wprost) i **HaGeZi TIF mini** (GPL-3.0, 171 365 domen, 113 tys. spoza CERT+KAD). Pełna HaGeZi (875 tys., 15,8 MB) za duża na telefon. Odrzucone: jarelllama (ostatnia wersja 03.2025), Phishing Army (to głównie CERT/OpenPhish/PhishTank), Phishing.Database (392 tys., 11 MB — ewentualnie później). Test na żywo: pobranie 0,5 s / 1,2 s, żadna popularna domena PL nie jest blokowana, wyszukiwanie ~0,4 ms. Brak otwartej polskiej bazy numerów spamu (CERT 8080 nie publikuje listy).
- **Centrum kontroli (0.8)**: tarcza w pierścieniu (łuk = odsetek aktywnych modułów, animowany; „oddech” poświaty tylko przy pełnej ochronie), gradient tła w kolorze statusu, 3 liczby (strony w bazach, sygnatury, zatrzymane dziś) i kafelki modułów 2×2 prowadzące do ich ekranów. Przy czcionce >115% wszystko w jednej kolumnie (zero ucinania). Zrzuty z `animate = false`.
- **Teksty bez łamania słów (0.9)**: zgłoszenie z telefonu z powiększonym rozmiarem wyświetlania (≈360 dp) — kafelki ucinały i łamały słowa („zatrzymany|ch”). Zasada: układ zależy od **faktycznej szerokości** (`BoxWithConstraints` + `fits(maxWidth, potrzebne × fontScale)`), nie tylko od czcionki; zamiast łamać słowo element przechodzi niżej (`MetaRow` = FlowRow), statusy pod nazwą na wąskich ekranach, przyciski z 2 liniami zamiast wielokropka, segmentowe przyciski z długimi etykietami → wiersze radio, domeny łamią się tylko po „.”/„-” (`breakableHost`, U+200B), numery z twardą spacją. **`TextAudit`** w testach zrzutów sprawdza każdy tekst (MID_WORD, CLIPPED, TRUNCATED ≤ 20 znaków) w 3 wariantach: 411 dp, 360 dp, 360 dp + 130% (`NarrowScreenshotTest`, `NarrowLargeFontScreenshotTest`; 96 renderów). Nowy ekran = nowy test zrzutu, wtedy audyt obejmuje go automatycznie.
- **VPN / bloker reklam**: konspekt w `docs/vpn-adblock-plan.md` (VPN tylko DNS, listy MajkiIT `polish-pihole-filters/adservers.txt` — CC BY-NC-SA, pobierane przez użytkownika, nie w APK; `adblock.txt` MajkiIT w ~82% kosmetyczny, przez DNS bezużyteczny).
- **Bloker reklam (0.10)**: VPN tylko dla DNS — tunel ma trasę wyłącznie do wirtualnego DNS (10.111.222.1, fd00:7a72::1), reszta ruchu go omija (bez podsłuchu HTTPS, bez wpływu na baterię/prędkość). Kolejność: własne zezwól > własne blokuj > wyjątki list (@@) > listy. Zablokowane: A → 0.0.0.0, AAAA → ::, inne typy NODATA (opcja NXDOMAIN). Wstrzymanie = filtr omijany do godziny (tunel zostaje, nie trzeba alarmów). Tarcza sama omija VPN (pobieranie list). Listy pobiera telefon (MajkiIT CC BY-NC-SA — nie w APK). `ACCESS_NETWORK_STATE` potrzebne do DNS sieci pod VPN-em (wykrył lint). Bloker nie wlicza się do „Jesteś chroniony” (moduł opcjonalny). Dziennik tylko w pamięci, domyślnie wyłączony; aplikacja z `getConnectionOwnerUid`.
- **Bloker 0.11**: usługa pierwszoplanowa typu `specialUse` (lint: `systemExempted` wymaga uprawnień do dokładnych alarmów), kanał LOW. Statystyki dnia (24 godziny) w `AdblockRuntime`, zapisywane co 30 s do `adblock_stats`. Tymczasowe odblokowanie = `tempExcluded` (pakiet|do kiedy) → `effectiveExcluded()`; koniec czasu = ponowne zestawienie tunelu. Listy identyfikowane po `id` (`FilterCatalog` + własne `custom_<hash URL>`), plik `filesDir/adblock/<id>.txt`. DoH przeglądarek: lista hostów DoH dodawana do blokowanych + kanarek Firefoksa → NXDOMAIN.
- **Kontrola blokera (0.12)**: kolejność decyzji DNS: tryb rodzinny (działa też przy wstrzymaniu) > wstrzymanie > własne „zezwól” > harmonogram > listy. Kategorie: HaGeZi gambling.medium (blokuje też legalne lotto.pl, sts.pl — opisane w UI), HaGeZi nsfw, HaGeZi social (blokuje też messenger.com), zakupy = wbudowana lista; listy kategorii (`ListCategory.CATEGORY`) pobierane tylko gdy potrzebne, osobne `DomainSet` sprawdzane tylko dla aktywnych reguł. PIN: sól + SHA-256 (`Pin`), `FamilySettings.locked` blokuje: wyłączenie, wstrzymanie, pomijane aplikacje, „zezwól”, usuwanie reguł; powiadomienie i kafelek QS bez akcji wyłączenia. System i tak pozwala wyłączyć VPN — UI kieruje do „Zawsze włączony VPN” + „Blokuj połączenia bez VPN”. Raport: `AppStatsCollector` (tylko zablokowane domeny, maks. 200 na aplikację) → `AdblockStatsStore` (JSON na dzień, 7 dni, `filesDir/adblock_stats`). HaGeZi Fake (fałszywe sklepy) w bezpieczeństwie, domyślnie włączona.
- **Blokowanie aplikacji (0.14)**: trzy stany aplikacji — Filtrowana (domyślnie), Bez filtra (`addDisallowedApplication`, omija VPN), Bez internetu (`blockedApps`: właściciel zapytania z `getConnectionOwnerUid` → NXDOMAIN na każde zapytanie, także przy wstrzymaniu). To blokada na poziomie DNS, nie zapora: aplikacja z adresami IP na sztywno albo własnym DoH może się połączyć (pełna zapora jak NetGuard wymagałaby tunelowania całego ruchu). Stany wykluczają się; tymczasowe odblokowanie (15 min) zdejmuje blokadę; złagodzenie w trybie rodzinnym wymaga PIN-u. Z dziennika: „Odetnij aplikacji internet”. Atrybucja UID dla zapytań z resolvera systemu (netd przypisuje gniazdu UID aplikacji) — do potwierdzenia na telefonie.
- **Top domen (0.14.1)**: liczony z danych raportu (`AppStatsCollector`, domyślnie włączony), nie z dziennika (domyślnie wyłączony) — widoczny zawsze: Raport (top 10, dziś / 7 dni, z aplikacjami), Dziennik (top 5 dziś), podtytuł „Dziś najczęściej: …” na ekranie blokera.
- **Reklamy w Historii (0.15)**: `DomainCounter` liczy zablokowane domeny niezależnie od aplikacji (bez sprawdzania właściciela zapytania, działa zawsze przy włączonym blokerze; maks. 3000 domen/dzień), zapisywany w pliku dnia (`domains`) obok raportu aplikacji. Historia → filtr „Reklamy (N dziś)”: top 25 domen dziś / 7 dni, „Zezwól tej domenie” (z PIN-em w trybie rodzinnym), czyszczenie, przejście do raportu.
- **Kopia zapasowa (0.16)**: `BackupManager` — JSON `tarcza-backup` v1: reguły połączeń/wiadomości + oba DataStore (`PrefsJson` z typami: b/i/l/f/d/s/ss); bez historii i baz; klucze API tylko w kopii szyfrowanej hasłem (0.20). Przywrócenie: ustawienia zastępowane, reguły dopisywane, brakujące listy blokera pobierane w tle; PIN trybu rodzinnego.
- **Szyfrowana kopia z kluczami API (0.20)**: na prośbę użytkownika. Zapis pyta o hasło (domyślnie włączone, min. 8 znaków, powtórzenie): z hasłem cała kopia (ustawienia, reguły i klucze API z `ApiKeyStore`) szyfrowana `BackupCrypto` — PBKDF2-HMAC-SHA256 310 000 iteracji, losowa sól 16 B → AES-256-GCM (IV 12 B, znacznik 128 bit, nagłówek jako AAD); plik JSON `tarcza-backup-encrypted` v1 (kdf, iteracje, sól, IV, dane w Base64). Bez hasła — jak dotąd jawny JSON bez kluczy. Przywracanie wykrywa szyfrowanie i pyta o hasło; złe hasło i każda zmiana pliku → `WrongPasswordException` (test). Klucze z kopii zastępują zapisane. Hasło nie jest zapisywane, tablica znaków zerowana po zapisie. Testy zrzutów okien z polem tekstowym przez `ShieldAlertDialog(inline = true)` (Robolectric zawiesza się na polu tekstowym w prawdziwym oknie).
- **Onboarding (0.16)**: `onboardingDone` w ustawieniach; 4 kroki (Witaj z „Przywróć z kopii” → bazy CERT/KAD/HaGeZi + zgoda → uprawnienia po kolei → Gotowe/Test działania); obecni użytkownicy (bazy, rola, dostęp do powiadomień) pomijają kreator automatycznie; `onboarded == null` = ekran pusty do wczytania ustawień (bez mignięcia).
- **Tylko kontakty (0.16)**: `CallPolicy.contactsOnly` po regułach i powtórnym połączeniu → akcja blokady, `DecisionReason.CONTACTS_ONLY`; włączenie prosi o kontakty.
- **Audyt uprawnień (0.16)**: `PermissionAudit` — `ApkRisk` dla zainstalowanych + faktycznie włączone (Settings.Secure `enabled_accessibility_services`, `enabled_notification_listeners`, `DevicePolicyManager.activeAdmins`) + instalator spoza sklepów (lista zaufanych: Play, F-Droid, Aurora, Obtainium, sklepy producentów). Włączone ułatwienia dostępu + spoza sklepu = wysokie ryzyko.
- **Podsumowanie tygodnia (0.16)**: `WeeklySummaryJobService` co 6 h, publikacja w niedzielę od 18:00 raz na tydzień ISO; polskie liczebniki (`WeekSummary.text`, test).
- **SafeSearch (0.17)**: `engine/dns/SafeSearch` — Google (www.google.*) → forcesafesearch.google.com 216.239.38.120 / 2001:4860:4802:32::78, YouTube → restrict.youtube.com, Bing → strict.bing.com 204.79.197.220; `DnsQuery.addressResponse`. Tylko w trybie rodzinnym (domyślnie wł.).
- **QR (0.17)**: ZXing core 3.5.3 (Apache-2.0); `TakePicture` przez FileProvider (`${applicationId}.files`, `cache/qr`, plik usuwany) — bez uprawnienia CAMERA; galeria przez Photo Picker; `QrShareActivity` (SEND image/*) → arkusz Link Shield.
- **DoH (0.17)**: `DnsUpstream.doh` (Quad9, Cloudflare, AdGuard unfiltered, Google), RFC 8484 POST; błąd → UDP + 5 min przerwy. Nie sprawdzone na żywo (proxy środowiska blokuje serwery DoH).
- **Pilnowanie folderu (0.17)**: `FolderWatcher` — trwałe uprawnienie SAF do jednego folderu; `JobScheduler` z `TriggerContentUri` (MediaStore Files + Downloads), planowany ponownie po każdym przebiegu; pliki nowsze niż ostatnie sprawdzenie (głębokość 3, maks. 500); start aplikacji też sprawdza.
- **Widżet (0.17)**: `ShieldWidget` (RemoteViews): stan, blokady dziś, włącznik blokera (`getForegroundService` → usługa od razu `startForeground`); aktualizacja co 30 s z usługi.
- **Dostępność (0.17)**: `TextAudit` sprawdza też klikalne elementy bez tekstu/opisu (`NO_LABEL`); poprawione FAB-y. Ciągi danych bez spacji (`:;=&`) traktowane jak niełamliwe.
- **Sekcja Sieć (0.18)**: na prośbę użytkownika Aplikacje (zapora), Dziennik i analityka przeniesione z ekranu Bloker reklam do 5. zakładki dolnego paska (`NetworkRoute(tab)`, `NetworkAppRoute(pkg)`, `feature/network`). Bloker reklam = tylko ustawienia (listy, DNS, domeny, tryb rodzinny, harmonogram) + skróty do Sieci. Analityka liczona lokalnie w `NetworkInsights` (czysty Kotlin, testy): wnioski (odsetek blokad, średnia dzienna, godzina szczytu, dzień z największą liczbą blokad, aplikacja z największą liczbą trackerów z udziałem %, nowe domeny dziś vs poprzednie dni, liczba serwerów w 7 dni), tydzień aplikacji (`AppWeek`), top domen (licznik domen, a gdy pusty — raport aplikacji). Etykiety dolnego paska: `NavLabel` (jedna linia, `TextAutoSize` zamiast łamania „Ustawienia” przy 5 pozycjach i 130%).
- **Sieć bez nieskończonego przewijania (0.18.1)**: 4 zakładki — Przegląd (krótki: 3 wnioski + „pokaż wszystkie”, top 5 domen i top 5 aplikacji dziś z przejściem dalej), Domeny (dziś / 7 dni, szukaj, aplikacje przy domenie), Aplikacje (kategorie: Z trackerami / Bez internetu / Bez filtra / Wszystkie, szukaj; zwarte wiersze, tryb zmienia się w szczegółach aplikacji), Dziennik. Listy porcjami (`paged`: 20 wierszy, w dzienniku 50) z przyciskiem „Pokaż kolejne N (zostało M)”. Pasek zakładek przewijany, gdy 4 etykiety nie mieszczą się (wąski ekran + duża czcionka).
- **Identyfikacja aplikacji (0.19)**: właściciel zapytania (`getConnectionOwnerUid`) ustalany **synchronicznie przed odpowiedzią** — wcześniej w tle po wysłaniu zablokowanej odpowiedzi, gdy systemowy resolver zdążył zamknąć gniazdo → większość blokad trafiała do „Nieznanej aplikacji” (zgłoszenie z telefonu: 2 941 z ~3 300). UID bez pakietu lub ze wspólnym UID systemu → `uid:<n>` z nazwą („System Android”, „Systemowy DNS”, „Stos sieciowy”…); brak UID → „Nieustalona aplikacja” (`?`) z wyjaśnieniem w szczegółach. Pamięć podręczna UID → aplikacja na czas działania usługi.
- **Szybka blokada i ciche godziny (0.19)**: przy każdej aplikacji w Sieć → Aplikacje przycisk Wi-Fi „Odetnij / Przywróć internet” (złagodzenie z PIN-em w trybie rodzinnym). Ciche godziny = reguła harmonogramu z `apps` (wybrane aplikacje) albo `allApps` (wszystkie zainstalowane; systemowe i „Bez filtra” działają, nieustalone zapytania przepuszczane — fail-open); w tym czasie zapytania aplikacji → NXDOMAIN, powód „Ciche godziny: nazwa”. Nie działają przy wstrzymaniu blokera. Zapis reguły rozszerzony o 2 pola (stare reguły wczytują się bez zmian, test). Gotowy preset 22:00–7:00; karta na górze zakładki Aplikacje.
- **Crash dziennika (0.17.1)**: A i AAAA tej samej domeny w tej samej milisekundzie → zduplikowany klucz `LazyColumn` → crash; `QueryLogEntry.id` (AtomicLong) jako klucz, regresja w teście zrzutu.
- **Otwieranie linków (0.18)**: systemowy chooser z `EXTRA_EXCLUDE_COMPONENTS` był na Realme/ColorOS (Android 16) pusty („Żadna z aplikacji nie może wykonać tej czynności”). Teraz bez systemowego okna: `UrlOpener.directTarget` (przeglądarka z ustawień → prawdziwa domyślna, także aplikacja z weryfikowanym linkiem → jedyna aplikacja dla adresu), inaczej własne okno `OpenWithDialog` (`rememberUrlOpener`): najpierw aplikacje obsługujące adres (np. Instagram), potem przeglądarki, opcja „Zapamiętaj przeglądarkę”; zawsze jawny `setPackage`. Brak aplikacji → link kopiowany + komunikat. Adres bez schematu dostaje `https://`.
- **Języki (0.21)**: `values/` = **angielski** (domyślny dla każdego języka poza polskim), `values-pl/` = polski. Teksty w Compose przez `stringResource`/`pluralStringResource` (polskie liczebniki jako `<plurals>` one/few/many/other zamiast ręcznych funkcji), enumy z `@StringRes`. Nazwa aplikacji: „Tarcza” / „Shield”. Testy zrzutów: 3 polskie warianty z kwalifikatorem `pl-rPL` + `EnglishScreenshotTest` (`en-rUS`, 360 dp + 130%) — TextAudit sprawdza oba języki. Klucze: prefiks ekranu (`onb_`, `cc_`, `set_`…), wspólne `action_*`, `status_*`, `module_*`, `nav_*`.
- **Teksty poza Compose (0.21)**: funkcje tekstowe wspólne dla ekranów i powiadomień biorą `Resources` (`CallTexts`, `MessageTexts`, w Compose przez `res()`); modele mają `@StringRes` (`ExternalService` — opis, wysyłane dane, kroki klucza; `CheckId`/`Fix`; kategorie, serwery DNS, `SpamCategory`); warstwa danych bez Contextu (klienci HTTP, `FeedRepository`, `NetworkInsights`, kopia) używa `AppText` (zasoby aplikacji ustawiane w `ShieldApp.onCreate`; w testach Robolectric — bieżąca aplikacja, bez zapamiętywania między testami). Testy tekstów z kwalifikatorem `pl-rPL`; podsumowanie tygodnia testowane w obu językach.
- **Pulpit 0.22 (redesign)**: zwarta karta stanu (pierścień 96 dp obok tytułu, 3 liczby w wierszu, „Dokończ konfigurację” → Test działania przy niepełnej ochronie), pole sprawdzania linku, **Szybkie akcje** (4 kafelki o równej wysokości: QR, wstrzymaj na 1 godz. / wznów / włącz bloker — przy PIN-ie trybu rodzinnego przez ekran blokera, skan aplikacji, zablokuj numer → Reguły), **Moduły** z przełącznikami i danymi na dziś (wiersz → ekran modułu), **Ostatnio zatrzymane** (3 najnowsze połączenia/wiadomości/linki z Historii), statystyki, Test działania. Przy 4 kafelkach w wierszu tylko gdy `fits(360 dp)`, inaczej 2×2.
- **Pulpit 0.22.1 (drugi redesign po teście na telefonie)**: karta stanu z 0.22 na ≈360 dp zajmowała pół ekranu (liczby jedna pod drugą), schowek był dwa razy (ikona + duży przycisk), kafelki akcji ogromne. Teraz: **pasek stanu w jednym wierszu** (pierścień 52 dp, tytuł, „Do włączenia: Połączenia, Wiadomości…” z `HomeUiState.missingModules`, „Dokończ konfigurację” jako tekst; cały pasek → Test działania, przy wyłączonej ochronie → włącz Linki), **jedno pole** sprawdzania z ikonami schowka (gdy coś w nim jest) i QR, **szybkie akcje jako chipy** w `FlowRow` (bloker: wstrzymaj/wznów/włącz, skan aplikacji, zablokuj numer, Test działania — nic nie jest ukryte przy dużej czcionce), **„Zatrzymane dziś / w 7 dni”**: jedna liczba + przełącznik w nagłówku, komórki 2×2 (4 w wierszu od 560 dp), potem Moduły (liczby baz tylko tu) i Ostatnio zatrzymane; wskazówka „prosto z SMS-a” tylko gdy brak ostatnich blokad.
- **Menedżer połączeń (0.23, na prośbę użytkownika — „jak Should I Answer”)**: „Zablokuj numer” z Pulpitu nic nie robił (brak podpiętej nawigacji w `ShieldNavHost`) — teraz otwiera `CallManagerRoute(focusInput = true)`; wejście także z ekranu Call Shield. Ekran: pole „Sprawdź lub zablokuj numer” (ocena na żywo: co Tarcza zrobi — odrzuci/wyciszy/przepuści i dlaczego, zgłoszenia PhoneBlock; Zablokuj numer / jako prefiks / Zaufaj / Zgłoś spam), lista numerów z **systemowego rejestru połączeń** z 30 dni (`READ_CALL_LOG` na żądanie, `CallLogReader`, maks. 500 wpisów, nazwa z `CACHED_NAME` — bez uprawnienia do kontaktów; nic nie jest zapisywane ani wysyłane), zgrupowanych po numerze (`CallManagerLogic.build`: liczba połączeń, nieodebrane, typ ostatniego), ocenionych **tym samym silnikiem co prawdziwe połączenie** przy założeniu włączonej ochrony; etykiety `CallerTag` (Zaufany, Zablokowany, Prefiks zablokowany, Spam, Zgłaszany — PhoneBlock poniżej progu, Wangiri, VoIP, Zagraniczny, Ukryty, Spoza kontaktów, Nieznany), filtry Wszystkie / Nieznane / Nieodebrane / Zatrzymywane, listy porcjami po 30. Tapnięcie wiersza rozwija akcje: Zablokuj/Odblokuj, Zaufaj/Usuń z zaufanych, Zgłoś spam (to samo okno co w Historii), Zadzwoń (`ACTION_DIAL`), Kopiuj, **Szukaj w sieci** (DuckDuckGo „numer kto dzwonił”, opisane w UI, że wysyła numer — tylko po tapnięciu). Wszystko z „Cofnij”. Tarcza nadal nie jest dialerem (bez `InCallService`). Odmowa „nie pytaj ponownie” → ustawienia aplikacji. Testy: `CallManagerLogicTest`, zrzuty 56/57.
- **Edytor list filtrów (0.22)**: osobny ekran `AdblockListsRoute` zamiast długiej listy przełączników w blokerze (ekran blokera skrócony o ~10 tys. px). Podsumowanie (włączone, domeny, MB na telefonie), **Sprawdź domenę** (które pobrane listy ją zawierają — skan plików na żądanie, bo scalony filtr nie pamięta źródła; własne reguły; „Zezwól tej domenie”), filtry kategorii w przewijanym wierszu, szukanie, karty list rozwijane tapnięciem: Odśwież, Usuń pobrane dane, **Ukryj** (wbudowane: wyłączona + dane usunięte, sekcja „Ukryte listy” z „Przywróć”), Edytuj / **Usuń** (własne; zmiana adresu = nowa lista, stara usuwana po udanym pobraniu). Wyłączenie, ukrycie i usunięcie z PIN-em w trybie rodzinnym. `hiddenLists` w DataStore, `ListStatus.bytes`. Test repozytorium (`AdblockListsTest`).
- **Spacje w zasobach (0.22, z przeglądu UI)**: aapt przycina spacje na brzegach tekstów → ikony przyklejone do etykiet i zlepione zdania składane z dwóch części. Teksty ze spacją na brzegu są w cudzysłowie; `StringResourcesTest` pilnuje tych samych kluczy i wstawek `%n$` w PL/EN oraz zachowanych spacji. Numery w Historii zwykłym fontem z cyframi tabelarycznymi (`tnum`) zamiast monospace (podwójne odstępy).
- **PhishTank**: od dawna nie wydaje nowych kluczy — pozostaje „wkrótce” z wyjaśnieniem.
- **Granulacja blokady z feedu**: host + subdomeny; na hostingach współdzielonych (docs.google.com, github.com, dropbox…) tylko konkretna ścieżka; platformy (blogspot.com, github.io, pages.dev…) nigdy w całości. Na prawdziwym feedzie OpenPhish (300 linii → 283 wpisy) żadna popularna domena nie jest blokowana.
- **URLhaus od 21.10.2026 wymaga Auth-Key** (darmowy, auth.abuse.ch); stare adresy eksportu zwracają 410. Używamy **API `GET urlhaus-api.abuse.ch/v1/urls/recent/` z nagłówkiem `Auth-Key`** (JSON, 1000 najnowszych adresów ≈ ostatnia doba, ~690 KB) — klucz nigdy w adresie URL. Odpowiedź 200 z `query_status: unknown_auth_key` traktowana jako zły klucz.
- Na prawdziwych danych URLhaus (28.11.2026): 1000 URL → 757–758 wpisów, w tym ~420 na github.com/raw.githubusercontent.com — dlatego blokada ścieżki na hostingach współdzielonych jest kluczowa.
- Analiza linku czeka maks. 2 s na wczytanie feedów (nigdy nie blokuje na zawsze) i liczy się w tle (`Dispatchers.Default`).
- **Historia linków**: zapisywane tylko podejrzane/niebezpieczne sprawdzenia, adres bez trackerów.
- **CSV reguł**: `type,list,value` (number/prefix/keyword/trusted_sender, block/allow); import przyjmuje też gołą listę numerów; podgląd i potwierdzenie przed zapisem; prefiksy numerów skróconych eksportowane z `#`.
- „Otwórz link” omija Tarczę (domyślna przeglądarka albo chooser z `EXTRA_EXCLUDE_COMPONENTS`) — brak pętli.
- Schowek: sprawdzamy tylko opis zawartości; treść czytamy dopiero po tapnięciu (Android 12+ pokazuje komunikat przy odczycie).

## Dług techniczny / otwarte kwestie

- **Teksty → zasoby**: ✅ zakończone w 0.21.0 (ok. 1 100 tekstów PL/EN, wszystkie ekrany, powiadomienia, komunikaty błędów, katalog serwisów, opisy list). Po polsku zostają celowo: źródłowe opisy wbudowanych list w `FilterCatalog` (tłumaczenie przez `FilterListTexts`), testowa treść SMS (`SelfTestMessage`), heurystyki wiadomości (silnik rozpoznaje polskie oszustwa), komentarze i logi. Dalej: Weblate / więcej języków.
- `EncryptedSharedPreferences` jest deprecated w security-crypto 1.1.0 — działa; za interfejsem `ApiKeyStore`, można podmienić na Keystore + DataStore.
- `registrableDomain` to przybliżenie bez pełnej Public Suffix List.
- Do weryfikacji przed implementacją: czy API PhoneBlock przyjmuje zapytania hashowane i czy wymaga tokenu; PhishTank (rejestracja kluczy).
- Testy na żywo (opcjonalne, sieć): `LIVE_FEEDS=1 URLHAUS_KEY=… ./gradlew :app:testDebugUnitTest --tests '*LiveFeedTest*'` oraz próbki w silniku (`OPENPHISH_SAMPLE`, `URLHAUS_SAMPLE`). Ostatnio: OpenPhish 283, URLhaus 757 wpisów, bez blokad popularnych domen.
- Środowisko chmurowe **twierdza_telefon** (osobiste): ograniczona sieć (Google/Maven/Gradle, openphish.com, urlhaus-api.abuse.ch, virustotal.com) + sekret „URLhaus Auth-Key” wstrzykiwany przez proxy jako nagłówek `Auth-Key` dla urlhaus-api.abuse.ch (wartość nigdy nie trafia do repo ani do kodu).
- Brak własnych reguł domen (blokuj/ufaj domenie) — `InMemoryDomainReputation` gotowy w silniku, brak UI/Room.
- Pełne reguły ClearURLs (LGPL, ~200 KB JSON) nie są dołączone — mamy własną listę trackerów; do rozważenia.
- Google Safe Browsing i AbuseIPDB testowane tylko na odpowiedziach przykładowych (brak kluczy w środowisku); VirusTotal/URLhaus/ThreatFox/CERT/OpenPhish — na żywo.
- UI przy czcionce 130% sprawdzane zrzutami; etykiety dla TalkBacka sprawdza `TextAudit` (NO_LABEL), pełny test z TalkBackiem na telefonie — jeszcze nie.
- Brak testów na urządzeniu (brak emulatora w środowisku CI/cloud) — UI weryfikowane zrzutami Roborazzi. **Call Shield wymaga sprawdzenia na prawdziwym telefonie** (rola, odrzucanie/wyciszanie, powiadomienie, „Odblokuj” z powiadomienia).
- PhoneBlock testowany na przykładowych odpowiedziach (brak tokenu w środowisku); ewentualne prywatne zapytania online (k-anonimowość) — do rozważenia.
- Skaner: brak skanowania plików w czasie rzeczywistym (Hypatia: FileObserver); natychmiastowy skan nowych aplikacji tylko gdy działa usługa powiadomień (inaczej przy starcie Tarczy); baza obejmuje znane próbki z ostatnich tygodni — nie zastępuje Play Protect.
- `PhoneNumbers.format` grupuje cyfry w przybliżeniu (dokładnie tylko dla PL).
- Message Shield do sprawdzenia na telefonie: wyodrębnianie treści z powiadomień różnych aplikacji (MessagingStyle vs zwykłe), deduplikacja, Android 13+ „ustawienia z ograniczeniami” dla instalacji spoza sklepu.
- Android 15+ ukrywa treść powiadomień z kodami jednorazowymi przed NotificationListenerami bez uprawnienia systemowego — Tarcza takich SMS-ów nie widzi (świadome ograniczenie systemu).
- **Play Protect — rozszerzona ochrona przed oszustwami (potwierdzone na Realme GT7T / Android 16, 28.11.2026)**: APK z pliku/przeglądarki/komunikatora deklarujący `NotificationListenerService` jest **blokowany bez opcji instalacji**. Testy: ADB albo chwilowe wyłączenie skanowania Play Protect. **Dystrybucja musi iść przez F-Droid / Obtainium** (instalator sklepu nie jest blokowany) — nie przez „pobierz APK ze strony”. Ewentualny wariant „lite” bez Message Shield instalowałby się z pliku.
- APK preview podpisany kluczem debug kontenera — kolejna sesja = inny klucz → aktualizacja wymaga odinstalowania. Docelowo: stały klucz testowy jako sekret środowiska albo podpis release.
- Heurystyki wiadomości są tylko po polsku; brak lokalnego AI (TFLite) z koncepcji v1.5.
- Nazwy aplikacji (`MessageApps.label`) mogą być niedostępne przez widoczność pakietów (Android 11+) — wtedy wyświetlany jest tylko nadawca.

## Pamięć

1. Ten plik
2. `docs/` (design-system, ux-flows, screenshots)
3. Historia decyzji — sekcja „Decyzje” powyżej + historia git

---
*Ostatnia aktualizacja: 29 listopada 2026 (0.23.0: Menedżer połączeń — rejestr z oceną numerów, blokowanie/zaufanie/zgłaszanie jednym tapnięciem; 0.22.1: zwarty Pulpit — pasek stanu, chipy akcji, „Zatrzymane” 2×2; 0.22.0: nowy Pulpit z szybkimi akcjami, edytor list filtrów, poprawki z przeglądu UI; 0.21.0: aplikacja po polsku i angielsku — wszystkie teksty w zasobach; 0.20.0: kopia szyfrowana hasłem z kluczami API; 0.19.0: lepsza identyfikacja aplikacji, przycisk odcięcia internetu, ciche godziny; 0.18.1: Sieć w 4 zakładkach, kategorie aplikacji, listy porcjami; 0.18.0: sekcja Sieć z analityką i szczegółami aplikacji, własne okno „Otwórz w”; 0.17.1: crash dziennika; 0.17.0: kopia zapasowa, onboarding, tylko kontakty, audyt uprawnień, podsumowanie tygodnia, Powiadomienia, SafeSearch, QR, DoH, pilnowanie folderu, widżet, audyt dostępności; 0.15.0: zablokowane domeny w Historii; 0.14.1: top blokowanych domen zawsze widoczny; 0.14.0: blokowanie aplikacji — bez internetu; 0.13.0: statystyki na Pulpicie, automatyczne odświeżanie baz; 0.12.0: raport aplikacji, tryb rodzinny z PIN-em, harmonogram, podpowiedź uBlock Origin; 0.11.0: powiadomienie blokera, tymczasowe odblokowanie aplikacji, dziennik z wykresem, 15 list + własne, więcej ustawień; 0.10.0: bloker reklam przez VPN tylko DNS; 0.9.0: zestawy prefiksów, zgłaszanie do PhoneBlock, audyt tekstów, konspekt VPN; 0.8.0: KADhosts + HaGeZi, Centrum kontroli; 0.7.1: odporny test na żywo wiadomości; 0.7.0: Test działania, domyślna przeglądarka jak URLCheck, skan pliku/APK i nowych aplikacji)*
