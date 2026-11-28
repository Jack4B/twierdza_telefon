# Design system — Shield (Tarcza)

Material 3, **dark mode first**, priorytet: czytelność statusu i szybkie akcje.
Implementacja: `app/src/main/java/io/github/jack4b/shield/ui/theme/` oraz `ui/components/`.

## 1. Zasady

1. **Status przede wszystkim.** Na każdym ekranie użytkownik w ≤1 s widzi: czy jest chroniony, co zostało zablokowane, co jest podejrzane.
2. **Kolor nigdy sam.** Każdy status = kolor + ikona + słowo (dostępność, daltonizm).
3. **Akcja tam, gdzie problem.** Odblokuj / zgłoś / dodaj regułę bezpośrednio przy elemencie (przycisk, swipe), bez przechodzenia do ustawień.
4. **Duże cele dotyku.** Min. 48 dp, główne przyciski 56 dp, karty z paddingiem 20 dp.
5. **Bez niespodzianek sieciowych.** Każda akcja, która wysyła dane na zewnątrz, ma ikonę chmury i jest uruchamiana wyłącznie ręcznie.

## 2. Kolory (od 0.6 — redesign)

### Zasady
- **Jedna paleta z jednego koloru bazowego**: indygo `#3B5BDB`, schemat **Fidelity** z oficjalnej biblioteki
  `@material/material-color-utilities` (HCT — ta sama matematyka co Material You). Wszystkie role M3
  (primary…surfaceContainerHighest) są wygenerowane, nie dobierane ręcznie → pełna harmonia i kontrast.
- **Kolor statusu tylko tam, gdzie niesie informację**: ikona, pigułka modułu, nagłówek werdyktu linku.
  Karty stanu (Pulpit, Połączenia, Wiadomości) mają neutralne tło `surfaceContainerHigh` — dzięki temu nic
  nie gryzie się z kolorami marki ani z kolorami z tapety (dynamic color).
- **Statusy zharmonizowane z marką** (`Blend.harmonize`): zieleń, bursztyn, szary; **czerwień celowo bez
  harmonizacji** (ostrzeżenie ma wyglądać jak ostrzeżenie). Kontenery statusów mają ograniczoną chromę
  (stonowane tła), tekst/ikony pełne nasycenie.
- Każdy status: `content` (na zwykłym tle), `container` (tło), `onContainer` (tekst na tle).

### Główne tokeny

| Rola | Ciemny | Jasny |
|------|--------|-------|
| `primary` | `#B8C3FF` | `#1A40C2` |
| `primaryContainer` | `#3B5BDB` | `#3B5BDB` |
| `secondaryContainer` | `#394475` | `#BCC6FF` |
| `tertiary` (akcent) | `#FFB691` | `#863700` |
| `surface` | `#12131A` | `#FBF8FF` |
| `surfaceContainer` | `#1E1F27` | `#EEEDF8` |
| `surfaceContainerHigh` | `#282932` | `#E8E7F2` |

| Status | content (ciemny / jasny) | container (ciemny / jasny) |
|--------|--------------------------|----------------------------|
| Bezpieczne | `#61DCB0` / `#006C50` | `#1B4F3D` / `#CDF0DF` |
| Podejrzane | `#FFB86A` / `#895200` | `#623F14` / `#FFE3CA` |
| Niebezpieczne | `#FFB3B0` / `#B5242F` | `#842326` / `#FFE1E0` |
| Nieznane | `#BCC6E1` / `#545E75` | `#3D475D` / `#E0E8FF` |

### Generowanie palety
`docs/palette-gen.mjs` (Node + `@material/material-color-utilities@0.3.0`) wypisuje gotowy Kotlin
do `ui/theme/Color.kt` i `StatusColors.kt`. Zmiana marki = zmiana `SEED` i ponowne uruchomienie — bez ręcznych poprawek.

Dynamic color (Material You) — opcjonalny przełącznik, domyślnie wyłączony; statusy zostają stałe.

## 3. Typografia

Systemowy Roboto (bez dołączanych fontów — mniejszy APK, F-Droid).

| Token | Rozmiar / waga | Użycie |
|-------|----------------|--------|
| `displaySmall` | 36 sp / SemiBold | Werdykt w hero („Niebezpieczne”) |
| `headlineSmall` | 24 sp / SemiBold | Tytuły ekranów |
| `titleLarge` | 22 sp / Medium | Nagłówki kart |
| `titleMedium` | 16 sp / SemiBold | Nazwy elementów listy |
| `bodyLarge` | 16 sp | Treść (domyślnie większa niż standard) |
| `bodyMedium` | 14 sp | Opisy pomocnicze |
| `labelLarge` | 14 sp / SemiBold | Przyciski |
| `labelMedium` | 12 sp / Medium | Chipy, badge |

URL-e i numery: `FontFamily.Monospace` w kontenerze `surfaceContainerHigh` — łatwo wyłapać literówki i podmienione znaki.

## 4. Kształty, odstępy, elewacja

- Siatka 4 dp. Tokeny: `xs 4`, `s 8`, `m 12`, `l 16`, `xl 20`, `xxl 24`, `xxxl 32`.
- Margines ekranu: 16 dp. Odstęp między kartami: 12 dp.
- Kształty: `small 12`, `medium 16`, `large 24`, `extraLarge 32 dp` (karty stanu, werdykt, arkusze).
- **Listy segmentowe** (jak ustawienia Androida 16): `GroupCard` = osobne kafelki `surfaceContainer`,
  przerwa 2 dp, zewnętrzny promień 24 dp, wewnętrzny 6 dp. Dowolna treść w grupie → `GroupItem`.
- Nagłówki ekranów: kompaktowy `TopAppBar` (bez pustej przestrzeni dużego nagłówka); Pulpit z logo.
- Elewacja: płasko — hierarchię budują kolory `surfaceContainer*`, nie cienie.

## 5. Komponenty

| Komponent | Opis |
|-----------|------|
| `StatusCard` / `StatusHero` | Karta stanu: neutralne tło, status w kolorowym kole z ikoną, tytuł, opis, akcje. Na Pulpicie dodatkowo pigułki modułów i „Dziś zatrzymano”. |
| `QuickLinkCheck` | Pole w stylu paska wyszukiwania (pigułka) z ikoną wklejania; „Sprawdź ze schowka” jednym dotknięciem. |
| `ModuleRow` | Moduł w liście segmentowej: ikona, nazwa, kolorowe słowo statusu + opis, przełącznik lub „Włącz”. |
| `StatusBadge` | Pastylka statusu: kolor + ikona + słowo. |
| `VerdictHeader` | Nagłówek wyniku analizy: duży werdykt + jedno zdanie „dlaczego”. |
| `FindingRow` | Pojedynczy powód (ikona ważności + tytuł + opis). |
| `UrlBlock` | URL monospace, host wyróżniony pogrubieniem. |
| `ServiceRow` | Serwis zewnętrzny: nazwa, czy wymaga klucza, stan (Wyłączony / Klucz zapisany / Aktywny), ikona chmury. |
| `ApiKeyField` | Pole klucza: maskowanie, „Wklej”, „Pokaż”, „Usuń”; po zapisie widoczne tylko `••••1234`. |
| `EmptyState` | Ikona + tytuł + jedno zdanie + opcjonalne CTA. |

## 6. Nawigacja

Dolny pasek (4 cele, zawsze widoczny na ekranach głównych):

1. **Pulpit** — stan ochrony, szybkie sprawdzenie linku, moduły.
2. **Historia** — wszystko, co zablokowano / oznaczono, z akcjami swipe.
3. **Reguły** — listy blokad/zaufanych (numery, prefiksy, słowa, domeny).
4. **Ustawienia** — moduły, wygląd, **Serwisy zewnętrzne**, prywatność.

Ekrany szczegółów (Sprawdź link, Serwis zewnętrzny) otwierają się nad paskiem ze strzałką wstecz.
Link Shield działa też **poza aplikacją**: „Otwórz za pomocą”, „Udostępnij” i menu zaznaczania tekstu otwierają arkusz z werdyktem nad bieżącą aplikacją.

## 7. Mikrocopy

- Krótko, po ludzku, bez żargonu: „Ten link udaje stronę InPost”, nie „Brand impersonation heuristic triggered”.
- Werdykt zawsze z przyczyną.
- Akcje czasownikiem: „Otwórz oczyszczony link”, „Odblokuj”, „Zgłoś spam”.
