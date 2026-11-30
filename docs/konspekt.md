# Shield / Tarcza – Koncepcja aplikacji

> Pierwotna koncepcja z początku projektu (listopad 2026), zostawiona dla historii.
> Aktualny stan, architektura i decyzje: `CLAUDE.md`; dla użytkowników: `README.md`.

**FOSS, privacy-first ochrona przed spamem, phishingiem i niebezpiecznymi linkami na Androidzie**

---

## 1. Cel i pozycjonowanie

**Shield** (robocza nazwa: *Tarcza*) to lekka, modularna aplikacja FOSS, która **nie zastępuje** domyślnego telefonu ani aplikacji SMS, tylko je screenuje.

Łączy najlepsze cechy istniejących rozwiązań (SpamBlocker, URLCheck, PhoneBlock) w jednym spójnym narzędziu z naciskiem na:

- otwarte bazy danych,
- lokalne heurystyki + opcjonalne AI,
- maksymalną prywatność,
- łatwe raportowanie do community.

### Główne problemy, które rozwiązuje
- Spamowe i phishingowe połączenia telefoniczne
- Spamowe / phishingowe SMS-y i powiadomienia z innych aplikacji
- Niebezpieczne lub podejrzane linki (phishing, malware, trackery)
- Brak wygodnego, otwartego narzędzia łączącego te funkcje w jednym miejscu

---

## 2. Główne moduły

| Moduł                  | Funkcje                                      | Sposób działania |
|------------------------|----------------------------------------------|------------------|
| **Call Shield**        | Blokowanie / wyciszanie spamowych połączeń   | `CallScreeningService` (Android 10+). Reguły: kontakty, prefiksy, STIR/SHAKEN, powtórzone połączenia, bazy spamowe, Instant Query |
| **Message Shield**     | Screening SMS + powiadomień (WhatsApp, Signal, RCS…) | Screening provider + NotificationListener. Keyword + heurystyki + lokalne AI |
| **Link Shield**        | Analiza odnośników przed otwarciem           | Intermediary (jak URLCheck). Unshorten, usuwanie trackerów, hosts checker, patterny phishingowe, opcjonalnie VirusTotal / OpenPhish |
| **Database & Community** | Otwarte bazy + własne raporty              | Pobieranie feedów, lokalna baza, raportowanie numerów i linków |
| **Certificate Helper** (opcjonalny) | Sprawdzanie certyfikatów aplikacji + podstawowe info o HTTPS | KeyStoreViewer-style + prosty checker dla stron |

---

## 3. Kluczowe funkcje

### MVP (v1.0)
- Call screening z regułami (kontakty, prefiksy, własne listy, import CSV)
- Integracja z PhoneBlock API (hashowane zapytania)
- Prosty SMS screening (keyword + podstawowe heurystyki)
- Link checker: unshorten + ClearURLs + StevenBlack hosts + patterny (non-ASCII, http→https)
- Lokalna baza + ręczny import feedów (OpenPhish, URLhaus)
- Historia zablokowanych połączeń / SMS / linków
- Pełna praca offline (bazy lokalne)

### v1.5–2.0
- Lokalne AI do SMS (prosty model TFLite / heurystyki + możliwość trenowania na własnych przykładach)
- Screening powiadomień z innych aplikacji
- Automatyczna aktualizacja baz (OpenPhish, PhoneBlock, community feed)
- Raportowanie do community (tylko numer/link + opcjonalny kontekst)
- Geolokalizacja + carrier blocking
- Eksport/import reguł i backup (szyfrowany)
- Prosty checker certyfikatów podpisów aplikacji

---

## 4. Prywatność i bezpieczeństwo (zasady projektu)

- **On-device first** – decyzje podejmowane lokalnie
- Zapytania do zewnętrznych baz tylko hashowane (SHA-1/SHA-256 numeru) lub przez użytkownika (np. VirusTotal)
- Brak konta, brak telemetrii, brak reklam
- Wszystkie uprawnienia opcjonalne i wyraźnie opisane
- Reproducible builds (F-Droid)
- Kod na GitHubie od pierwszego dnia (licencja MIT lub GPL-3.0)

---

## 5. Źródła danych (otwarte)

- **Numery**: PhoneBlock API/blocklist, community listy GitHub, własne raporty użytkowników
- **Phishing / malware URL**: OpenPhish, PhishTank (pobieralne), URLhaus
- **Hosts**: StevenBlack
- **Lokalne**: własne reguły użytkownika + trenowane heurystyki

---

## 6. Proponowany tech stack

- **Język / UI**: Kotlin + Jetpack Compose + Material 3
- **Architektura**: Clean Architecture / MVVM + Room (lokalna baza)
- **Screening**: CallScreeningService + NotificationListenerService
- **AI (opcjonalnie)**: TFLite (mały model lokalny)
- **Sieć**: tylko do pobierania baz i opcjonalnych zapytań
- **Build**: Gradle, reproducible, F-Droid ready
- **Min. Android**: 10 (API 29) – dla CallScreeningService

---

## 7. Model rozwoju

1. **Faza 0** – prototyp Call + Link Shield z PhoneBlock + OpenPhish
2. **Faza 1** – publiczne repo, F-Droid, podstawowe reguły
3. **Faza 2** – community reporting + lokalne AI
4. **Faza 3** – rozszerzenia (powiadomienia, certyfikaty, polskie feedy jeśli powstanie community)

---

## 8. Różnicowanie względem istniejących rozwiązań

- **SpamBlocker** jest bardzo mocny w regułach – Shield może być prostszym, bardziej spójnym narzędziem z lepszym Link Shield i community.
- **URLCheck** robi linki świetnie – Shield integruje je z ochroną połączeń/SMS w jednym miejscu.
- **PhoneBlock** ma bazę – Shield może być dobrym klientem + miejscem do raportowania.

---

## 9. Ryzyka i ograniczenia

- Uprawnienia SMS są coraz bardziej ograniczone → lepiej stawiać na screening provider + notyfikacje.
- Jakość baz zależy od community (trzeba aktywnie zachęcać do raportowania).
- Fałszywe pozytywy → zawsze dawać użytkownikowi łatwą możliwość odblokowania i feedbacku.
- Konkurencja z systemowymi funkcjami Google (Phone app spam detection) – FOSS wygrywa prywatnością i otwartością.

---

## 10. Podsumowanie

Sensowna aplikacja to **lekki, modularny shield** skupiony na screeningu (nie pełny dialer/SMS), silnie oparty na otwartych bazach i lokalnych regułach, z dobrym Link Shield.

Najlepiej zacząć od forka/rozszerzenia istniejącego kodu (SpamBlocker + URLCheck) niż pisać wszystko od zera.

---

*Dokument koncepcyjny – wersja 1.0*  
*Data: listopad 2026*
