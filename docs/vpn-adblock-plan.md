# Konspekt: bloker reklam i trackerów przez lokalny VPN (moduł „Reklamy”)

Stan: **plan, nic nie zaimplementowane.** Dane o listach sprawdzone 28.11.2026.

## 1. Cel i zakres

Jeden przełącznik → reklamy, trackery i strony oszustów nie ładują się **w żadnej aplikacji ani przeglądarce**, na telefonie, bez konta, bez wysyłania czegokolwiek do Tarczy.

| Blokujemy (poziom DNS) | Nie blokujemy (świadomie) |
|---|---|
| Serwery reklamowe w aplikacjach i grach, banery na stronach | Reklamy z tej samej domeny co treść (YouTube, Instagram, Facebook w aplikacji) |
| Trackery, telemetrię, „pixele” | Filtry kosmetyczne (ukrywanie pustych ramek) — wymagają przeglądarki z dodatkiem |
| Phishing i malware z baz, które już mamy (CERT, KAD, HaGeZi TIF) — **dla wszystkich aplikacji**, nie tylko linków przez Tarczę | Filtrowanie HTTPS jak AdGuard (własny certyfikat i podsłuch ruchu). Odrzucone: łamie prywatność, a od Androida 7 aplikacje i tak nie ufają certyfikatom użytkownika |

## 2. Architektura: VPN „tylko DNS”

Tak działają Blokada, personalDNSfilter i tryb DNS w RethinkDNS. AdGuard ma pełny tunel i filtrowanie HTTPS — tego nie robimy.

```
aplikacja ──zapytanie DNS──▶ wirtualny serwer 10.111.222.1 (tun)
                                   │
                         ShieldVpnService (Tarcza)
                     ┌─────────────┴──────────────┐
                 zablokowane                   dozwolone
           odpowiedź 0.0.0.0 / ::        przekazanie do DNS operatora
           (albo NXDOMAIN)               (gniazdo chronione protect()), cache TTL
```

- **Do tunelu trafia tylko DNS.** `Builder.addAddress` + `addDnsServer(10.111.222.1)` + `addRoute(10.111.222.1/32)`, analogicznie dla IPv6. Reszta ruchu idzie normalnie: zero wpływu na prędkość i baterię, nie trzeba obsługiwać TCP ani przepisywać pakietów.
- **Pętla tunelu:** wątek czyta pakiety IP/UDP z deskryptora tun. Parsuje zapytanie (nazwa, typ), decyduje i zapisuje odpowiedź. Odpowiedzi z upstreamu idą przez gniazdo chronione `VpnService.protect()`.
- **Upstream:** domyślnie DNS sieci (z `LinkProperties`), żeby nie zmieniać, komu ufasz. Opcjonalnie DoH/DoT (Quad9, Cloudflare, AdGuard DNS bez filtrowania), aby ukryć zapytania przed operatorem.
- **Cache:** LRU z TTL (ok. 2 tys. wpisów). Odpowiedź z cache < 1 ms.

### Moduły kodu

| Gdzie | Co | Testy |
|---|---|---|
| `:core:engine/dns` | `DnsMessage` (parser i budowanie pakietów, kompresja nazw), `IpUdpPacket` (IPv4/IPv6 + suma kontrolna UDP) | JVM: prawdziwe pakiety z pliku |
| `:core:engine/dns` | `DomainSet`: posortowana tablica 64-bitowych skrótów + dopasowanie sufiksu domeny. ~350 tys. domen ≈ 3 MB RAM; `HashSet<String>` zająłby ~40 MB | JVM: wydajność, kolizje |
| `:core:engine/dns` | `FilterListParser`: format hosts, gołe domeny, podzbiór składni AdGuard/ABP sensowny w DNS: `\|\|domena^`, `@@\|\|domena^` (wyjątki), `$important`. Kosmetyczne (`##`), `$domain=`, ścieżki i regexy pomijane z licznikiem „pominięto N reguł” | JVM: prawdziwe listy (`*_SAMPLE`, jak dziś) |
| `:app/vpn` | `ShieldVpnService`, `TunnelLoop`, `UpstreamResolver` (UDP → DoH/DoT), `DnsCache`, `QueryLog` (opcjonalny, tylko w pamięci, maks. 500) | Robolectric + test na telefonie |
| `:app/data` | Listy jako kolejne źródła w `FeedRepository` (nowy `ServiceKind.ADBLOCK`) — to samo pobieranie, deduplikacja i „Odśwież”. Tabela `dns_exceptions` (domeny, aplikacje) w Room | migracja Room testowana |

## 3. Listy — polskie na pierwszym miejscu

| Lista | Rozmiar | Format | Licencja | Uwagi |
|---|---|---|---|---|
| **MajkiIT — Polskie Filtry, `polish-pihole-filters/adservers.txt`** | 42,5 tys. hostów | hosts | CC BY-NC-SA 4.0 | Główna polska lista reklam dla DNS. |
| MajkiIT `polish-pihole-filters/hostfile.txt` | 1,4 tys. | hosts | jw. | Oszustwa (np. fałszywe „TVP news”). |
| MajkiIT `polish-adblock-filters/adblock.txt` | 5,9 tys. reguł | ABP | jw. | **~82% to reguły kosmetyczne** — przez DNS bezużyteczne; bierzemy tylko reguły `\|\|domena^` (~290). |
| KADhosts (już w Tarczy) | 25,6 tys. | hosts | CC BY-SA 4.0 | Przekręty, subskrypcje SMS. |
| HaGeZi Light / Pro | 80 tys. / 239 tys. | domeny | GPL-3.0 | Reklamy + trackery. Pro: lepsza skuteczność, minimalnie więcej fałszywych blokad. |
| CERT Polska, HaGeZi TIF (już w Tarczy) | ~300 tys. | domeny | — / GPL-3.0 | Phishing i malware zablokowane dla wszystkich aplikacji. |
| AdGuard DNS filter | ~60 tys. | ABP | GPL-3.0 | Opcjonalnie. |

- **Licencja niekomercyjna (NC) MajkiIT:** listy pobiera telefon użytkownika (jak dziś feedy), nie są dołączone do APK. To zgodne z NC i z zasadami F-Droid. W „O liście” podajemy autorstwo i licencję.
- **Domyślny zestaw:** MajkiIT adservers + hostfile, HaGeZi Light i bazy bezpieczeństwa. Razem ok. 400 tys. domen po deduplikacji.

## 4. UX

- **Pulpit / Centrum kontroli:** piąty kafelek „Reklamy” z licznikiem „zablokowano dziś: 1 234”.
- **Ekran modułu:**
  - przełącznik (pierwsze włączenie pokazuje systemowe okno zgody na VPN, jednorazowo),
  - **Wstrzymaj na 5 min** (gdy coś nie działa),
  - statystyki: dziś, top 10 domen i top aplikacje,
  - log zapytań — **domyślnie wyłączony**; włączony trzyma 500 wpisów w pamięci. Na każdym wpisie: „Zezwól tej domenie” (1 tap, z Cofnij),
  - **wyjątki aplikacji:** `addDisallowedApplication` (bank, Android Auto, gry). Podpowiedzi przy pierwszym włączeniu: aplikacje bankowe z listy, które często mają problemy,
  - listy filtrów z przełącznikami, liczbą domen, datą i „Odśwież” (reuse `FeedSection`).
- **Kafelek w Szybkich ustawieniach** (`TileService`): włącz/wyłącz/wstrzymaj.
- **Test działania:** nowa grupa „Reklamy”:
  - VPN aktywny,
  - Prywatny DNS nie omija Tarczy (`LinkProperties.isPrivateDnsActive`),
  - zapytanie o domenę testową zwraca 0.0.0.0,
  - „Zawsze włączony VPN” (instrukcja, bo Realme potrafi ubić usługę).

## 5. Ograniczenia i ryzyka

| Problem | Rozwiązanie |
|---|---|
| Android pozwala na **jeden VPN naraz** (konflikt z firmowym VPN, WireGuard, Proton) | Jasny komunikat. Od 6.0 własny serwer WireGuard działa w tym samym tunelu co bloker; inne aplikacje VPN nadal go wyłączają. |
| **Prywatny DNS** (DoT, Ustawienia → Sieć) omija lokalny DNS | Wykrywanie + przycisk do ustawień („Automatycznie” lub „Wyłączony”); wynik w Teście działania. |
| Chrome „Bezpieczny DNS”, Firefox DoH | Instrukcja wyłączenia. Opcjonalnie lista znanych serwerów DoH zwracanych jako zablokowane (`dns.google`, `cloudflare-dns.com`, `mozilla.cloudflare-dns.com` → przeglądarka wraca do zwykłego DNS). |
| Aplikacje z wpisanym na sztywno 8.8.8.8 / 1.1.1.1 | Trasy dla tych IP do tunelu i obsługa UDP/53 (TCP/53 i DoH — nie). |
| Fałszywe blokady (linki śledzące w mailach, bankowość) | Wstrzymaj, wyjątki aplikacji, „Zezwól domenie” z logu, domyślnie lista Light, nie Pro. |
| Usypianie przez system (Realme/ColorOS) | Always-on VPN + bateria „bez ograniczeń” (już obsługujemy w Teście działania). |
| Play Protect / sklep | Dystrybucja przez F-Droid / Obtainium (jak cała Tarcza). |
| Android 14+: wymagania usług pierwszoplanowych | `VpnService` jest wiązana przez system; stałe powiadomienie „Tarcza filtruje DNS” z akcją Wstrzymaj. |

**Prywatność:**
- zapytania nie opuszczają telefonu inaczej niż do tego samego DNS, który i tak by je dostał,
- log tylko na żądanie, wyłącznie w pamięci,
- zero telemetrii,
- w ustawieniach jasno: „Tarcza widzi nazwy odwiedzanych domen, nie zapisuje ich”.

## 6. Szybka alternatywa bez VPN (krok 0, ~1 dzień)

Asystent „Prywatny DNS”: przycisk otwiera ustawienia sieci i podpowiada adres, np. `dns.adguard-dns.com` (reklamy) albo `dns.quad9.net` (malware).

- **Zalety:** zero kodu filtrującego, działa nawet obok innego VPN.
- **Wady:** bez polskich list MajkiIT, bez wyjątków aplikacji, a ufamy zewnętrznemu dostawcy.

Warto dać obie drogi.

## 7. Etapy (małe, testowalne kroki)

| Etap | Zakres | Kryterium ukończenia |
|---|---|---|
| E1 | `:core:engine/dns`: pakiety DNS/IP/UDP, `DomainSet`, parser list | Testy JVM; 400 tys. domen wczytane < 1,5 s, wyszukiwanie < 5 µs |
| E2 | `ShieldVpnService` w trybie tylko DNS, upstream UDP, cache, powiadomienie | Na telefonie: strony i aplikacje działają, domena testowa = 0.0.0.0, brak różnicy w baterii po 24 h |
| E3 | Listy jako źródła w `FeedRepository`, ekran modułu, statystyki, kafelek w Centrum kontroli | MajkiIT + HaGeZi Light pobrane; liczniki rosną |
| E4 | Wyjątki aplikacji, Wstrzymaj, log z „Zezwól”, kafelek QS, Test działania, wykrywanie Prywatnego DNS | Lista kontrolna w `device-testing.md` |
| E5 | Upstream DoH/DoT, blokada znanych DoH przeglądarek | Zapytania nie widoczne u operatora (test na telefonie) |
| E6 | Strojenie na Realme GT7T / Android 16: Always-on, bateria, IPv6 | Tydzień codziennego używania bez „nie działa aplikacja X” |

Szacunek: E1–E3 to główna praca. Moduł działa sensownie po E3, a dopracowanie dają E4–E6.

## Postęp wdrożenia

- [x] E1 silnik `:core:engine/dns` — `IpUdpPacket`, `DnsQuery` (odpowiedzi 0.0.0.0/::/NODATA/NXDOMAIN), `DomainSet` (skróty FNV-1a, sufiksy), `DnsFilter` (własne zezwól > własne blokuj > wyjątki list > listy), `FilterListParser` (hosts, domeny, `||domena^`, `@@`). Na prawdziwych listach: HaGeZi Pro 238 602 domen w 0,3 s, wyszukiwanie ~0,4 µs; MajkiIT adservers 42 531; MajkiIT adblock.txt: 297 reguł DNS, 5 583 pominiętych (kosmetyczne).
- [x] E2 `ShieldVpnService` (tylko DNS: 10.111.222.1 / fd00:7a72::1), upstream UDP przez `protect()` (sieć / Quad9 / Cloudflare / AdGuard / Google, awaryjnie 9.9.9.9), cache 60 s, wstrzymanie (filtr omijany do godziny, tunel zostaje), pomijane aplikacje (`addDisallowedApplication`), powiadomienie z „Wstrzymaj 5 min” / „Wyłącz” (przez `AdblockActionReceiver`, bez startu usługi z tła), Always-on (`SUPPORTS_ALWAYS_ON`), `onRevoke`, wznowienie przy starcie aplikacji. Zmiana reguł → przebudowa filtra w locie; zmiana aplikacji/serwera → ponowne zestawienie tunelu.
- [x] E3 listy: MajkiIT (reklamy, oszustwa, reguły domenowe), HaGeZi Light/Pro, AdGuard DNS filter — pliki w `filesDir/adblock`, pobierane przy pierwszym włączeniu lub „Odśwież”; bazy bezpieczeństwa Tarczy (`FeedDao.domainHosts`) dla wszystkich aplikacji.
- [x] E4 ekran „Bloker reklam” (stan, licznik, wstrzymaj 5 min / 1 h, listy, bazy bezpieczeństwa, pomijane aplikacje z wyszukiwarką, własne domeny blokuj/zezwól, dziennik 300 zapytań z aplikacją i „Zezwól/Blokuj” jednym tapnięciem, serwer DNS, NXDOMAIN, Always-on), ostrzeżenie o Prywatnym DNS z nazwą serwera.
- [x] E5 (część) kafelek w Szybkich ustawieniach, kafelek w Centrum kontroli, wpis w Ustawieniach → Ochrona.
- [ ] Dalej: Test działania (VPN aktywny, Prywatny DNS, domena testowa), statystyki dzienne (top domen/aplikacji), DoH/DoT do serwera DNS, blokada znanych DoH przeglądarek, test na telefonie (Realme GT7T / Android 16), bateria po 24 h.

## Następna runda (prośba użytkownika, 28.11.2026 wieczorem — start po resecie o 21:10)

1. **Stałe powiadomienie z informacją o działaniu**: „Tarcza blokuje reklamy · zablokowano N dziś”, licznik odświeżany (co ~10 s, bez dźwięku), stan wstrzymania z godziną, akcje Wstrzymaj / Wyłącz / Dziennik. Kanał o ważności LOW (MIN chowa ikonę), prośba o zgodę na powiadomienia przy włączaniu.
2. **Tymczasowe odblokowanie aplikacji**: 15 min / 1 h / do odwołania — z dziennika („Odblokuj tę aplikację”) i z listy aplikacji; automatyczny powrót (ponowne zestawienie tunelu po czasie); widoczne odliczanie.
3. **Efektowny dziennik VPN** (osobny ekran): wykres zapytań/blokad na godzinę, filtry Wszystkie / Zablokowane / Dozwolone, wyszukiwarka, grupowanie po aplikacji, top domen i aplikacji, kolorowe pigułki, akcje Zezwól / Blokuj / Odblokuj aplikację, aktualizacja na żywo.
4. **Więcej ustawień**: blokada znanych DoH przeglądarek (dns.google, cloudflare-dns.com…), IPv6 wł./wył., autostart po restarcie, automatyczne odświeżanie list (co 7 dni, tylko Wi-Fi), treść powiadomienia, czas pamięci podręcznej.
5. **Test działania** dla blokera: VPN aktywny, Prywatny DNS, domena testowa zablokowana.
6. **Własne listy + więcej gotowych** (dopisane 28.11 wieczorem):
   - „Dodaj listę z adresu URL” (hosts / domeny / AdGuard `||domena^`): podgląd liczby domen i pominiętych reguł przed zapisem, nazwa, włącz/wyłącz, odśwież, usuń; zapis jak listy wbudowane (`filesDir/adblock/custom_<id>.txt`).
   - Więcej polskich list (sprawdzić aktualność, licencję i format przed dodaniem): FiltersHeroes/KAD (sekcje DNS), PolishFilters-Team (tylko części domenowe — reszta kosmetyczna), ewentualne listy fake-news/hazard.
   - Popularne światowe (sprawdzić adresy i rozmiary): OISD small/big, StevenBlack hosts, 1Hosts Lite/Pro, Peter Lowe (pgl.yoyo.org), HaGeZi Multi Normal/Ultimate, EasyList + EasyPrivacy (tylko reguły domenowe), Dan Pollock (someonewhocares). Pogrupować w ekranie: Polskie / Reklamy / Prywatność / Bezpieczeństwo / Własne; przy każdej liczba domen, licencja, data.

### Zrobione w 0.11.0
- [x] 1. Stałe powiadomienie: usługa pierwszoplanowa (`specialUse` — `systemExempted` wymagałby uprawnień do dokładnych alarmów), kanał LOW `adblock_status`, „Dziś zablokowano N z M”, stan wstrzymania z godziną, akcje Wstrzymaj/Wznów, Dziennik, Wyłącz; prośba o zgodę na powiadomienia przy włączaniu.
- [x] 2. Tymczasowe odblokowanie aplikacji (15 min / 1 godz.) z dziennika i z listy aplikacji, „Blokuj znowu”, automatyczny powrót (ponowne zestawienie tunelu po czasie).
- [x] 3. Dziennik: wykres godzinowy (licznik dnia zapisywany, przetrwa restart usługi), liczby dnia, top domen i aplikacji z paskami, filtry, wyszukiwarka, grupowanie po aplikacji, akcje w menu.
- [x] 4. Ustawienia: blokada DoH przeglądarek (+ kanarek Firefoksa `use-application-dns.net` → NXDOMAIN), IPv6, autostart po restarcie (BOOT_COMPLETED), automatyczne odświeżanie list co 7 dni na Wi-Fi, licznik w powiadomieniu, pamięć podręczna 0/1/5 min.
- [x] 5. Test działania: VPN blokera, filtr (próbna domena doubleclick.net), Prywatny DNS.
- [x] 6. Własne listy z URL (sprawdzenie przed zapisem) + katalog w grupach: Polskie (MajkiIT ×3, KAD Przekręty, KADhosts), Reklamy (HaGeZi Light/Multi/Pro, AdGuard DNS — mirror GitHub, StevenBlack, 1Hosts Lite, OISD small, Peter Lowe), Prywatność (EasyPrivacy, EasyList — tylko reguły domenowe). Odrzucone: Polskie Filtry Elementów Irytujących (7–12 reguł DNS, reszta kosmetyczna), KADfakenews (404). OISD, Peter Lowe — adresy niedostępne z serwera budowania (proxy), sprawdzane przy pobraniu na telefonie (pusta lista = błąd).
- [ ] Dalej: szyfrowany DNS do serwera (DoT/DoH), test na telefonie.

### Zrobione w 0.12.0
- [x] Podpowiedź „Firefox + uBlock Origin” z Polskimi Filtrami (instrukcja + przyciski).
- [x] Raport aplikacji: dziś / 7 dni, liczba blokad, „łączyła się z N serwerami reklamowymi i śledzącymi”, domeny po dotknięciu, wykres tygodnia.
- [x] Tryb rodzinny: hazard, dla dorosłych, media społecznościowe, zakupy; PIN (sól + SHA-256).
- [x] Harmonogram: reguły z kategoriami i domenami, dni, godziny (także przez północ), gotowe: Praca / Nauka / Noc.
- [x] HaGeZi Fake (fałszywe sklepy) w bezpieczeństwie.
- [ ] Dalej: szyfrowany DNS do serwera, Bezpieczne wyszukiwanie (SafeSearch przez DNS), test na telefonie.
