# Design system — Shield (Tarcza)

Material 3, **dark mode first**, priorytet: czytelność statusu i szybkie akcje.
Implementacja: `app/src/main/java/io/github/jack4b/shield/ui/theme/` oraz `ui/components/`.

## 1. Zasady

1. **Status przede wszystkim.** Na każdym ekranie użytkownik w ≤1 s widzi: czy jest chroniony, co zostało zablokowane, co jest podejrzane.
2. **Kolor nigdy sam.** Każdy status = kolor + ikona + słowo (dostępność, daltonizm).
3. **Akcja tam, gdzie problem.** Odblokuj / zgłoś / dodaj regułę bezpośrednio przy elemencie (przycisk, swipe), bez przechodzenia do ustawień.
4. **Duże cele dotyku.** Min. 48 dp, główne przyciski 56 dp, karty z paddingiem 20 dp.
5. **Bez niespodzianek sieciowych.** Każda akcja, która wysyła dane na zewnątrz, ma ikonę chmury i jest uruchamiana wyłącznie ręcznie.

## 2. Kolory (od 0.32 — wygląd techniczny)

### Zasady
- **Grafit + morski akcent**: tło `#0B0E12`, kafelki `#12161C` z obramowaniem 1 dp `#232A34`, akcent `#5ED6C3`.
  Paleta dobrana ręcznie do zaakceptowanych makiet (0.6–0.31 była generowana z indygo `#3B5BDB` skryptem
  `docs/palette-gen.mjs` — skrypt zostaje w historii, nie jest już źródłem `Color.kt`).
- **Kontrast sprawdzony wzorem WCAG**: tekst ≥ 4,5:1 (akcent na tle 10,9:1, `onSurfaceVariant` 8,6:1,
  etykiety `muted` 6,1:1), obramowania pól (`outline`) ≥ 3:1. Jasny wariant: te same role, akcent `#00695B`.
- **Kolor statusu tylko tam, gdzie niesie informację**: kropka, etykieta stanu, segmenty paska, ikona.
  Karty stanu mają neutralne tło z delikatnym gradientem kontenera statusu w rogu.
- Statusy bez harmonizacji z akcentem (czerwień ma wyglądać jak ostrzeżenie). Każdy status: `content`, `container`, `onContainer`.
- `ShieldTheme.muted` — przygaszony kolor etykiet technicznych (ciemny `#8B97A6`, jasny `#5E6A78`).

### Główne tokeny

| Rola | Ciemny | Jasny |
|------|--------|-------|
| `primary` (akcent) | `#5ED6C3` | `#00695B` |
| `primaryContainer` | `#17302B` | `#CDEFE8` |
| `tertiary` | `#F2B84B` | `#845400` |
| `surface` / tło | `#0B0E12` | `#F3F5F8` |
| `surfaceContainer` (kafelek) | `#12161C` | `#FFFFFF` |
| `surfaceContainerHighest` | `#1F2832` | `#E4E8EE` |
| `outlineVariant` (obramowanie, linie) | `#232A34` | `#D4DAE2` |
| `outline` (pola) | `#687587` | `#737E8C` |

| Status | content (ciemny / jasny) | container (ciemny / jasny) |
|--------|--------------------------|----------------------------|
| Bezpieczne | `#57D68D` / `#0F7A45` | `#143326` / `#D3F2E0` |
| Podejrzane | `#F2B84B` / `#8A5600` | `#3A2D14` / `#FFE3B5` |
| Niebezpieczne | `#FF8A8A` / `#B3261E` | `#3A1A1E` / `#FFDAD6` |
| Nieznane | `#A9B4C2` / `#4F5B69` | `#1F2832` / `#E1E6EC` |

Dynamic color (Material You) — opcjonalny przełącznik, domyślnie wyłączony; statusy zostają stałe.

## 3. Typografia

Trzy kroje: **Space Grotesk** (nagłówki: `display*`, `headline*`, `titleLarge`), **JetBrains Mono**
(liczby, adresy, numery, etykiety techniczne) — oba SIL OFL 1.1, pliki zmiennej grubości w `res/font`
(~320 KB), licencje w `assets/licenses/` i `docs/THIRD_PARTY.md` — oraz systemowy **Roboto** (treść).

| Token | Krój / rozmiar | Użycie |
|-------|----------------|--------|
| `headlineSmall` | Space Grotesk 24 sp Bold | Tytuły ekranów |
| `titleLarge` | Space Grotesk 22 sp SemiBold | Werdykt w kafelku stanu |
| `titleMedium` / `titleSmall` | Roboto SemiBold | Nazwy kafelków i elementów |
| `bodyLarge` / `bodyMedium` | Roboto 16 / 14 sp | Treść, opisy |
| `TechType.label` | Mono 11 sp, wersaliki (`TechLabel`) | Nagłówki sekcji, etykiety liczników, podpisy techniczne |
| `TechType.number` | Mono 22 sp SemiBold, `tnum` | Liczby w kafelkach |
| `TechType.value` | Mono 12 sp, `tnum` | Krótkie wartości („Dziś: 1 284”) |
| `MonoStyle` | Mono 14 sp | URL-e i numery telefonów |

## 4. Kształty, odstępy, elewacja

- Siatka 4 dp. Tokeny: `xs 4`, `s 8`, `m 12`, `l 16`, `xl 20`, `xxl 24`, `xxxl 32`; odstęp kafelków `tileGap 10`.
- Kształty: `extraSmall 6`, `small 10`, `medium 12`, `large 16` (kafelki), `extraLarge 20` (okna).
- **Grupa wierszy** (`GroupCard`) = jeden kafelek z obramowaniem 1 dp; wiersze oddzielone linią 1 dp
  (linię rysuje wiersz u swojej góry przez `segmentBackground`). Dowolna treść w grupie → `GroupItem`.
- Elewacja: płasko — hierarchię budują obramowania i odcienie `surfaceContainer*`, nie cienie.

## 5. Komponenty

| Komponent | Opis |
|-----------|------|
| `TechLabel` / `SectionHeader` | Etykieta mono w wersalikach, kolor `muted`; nagłówek sekcji wyrównany do krawędzi kafelków. |
| `StatusCard` | Kafelek stanu modułu: ikona w zaokrąglonym kwadracie, gradient kontenera statusu. |
| `ActionTile` | Kafelek akcji z ikoną, tytułem i krótkim stanem (mono). |
| `CountTile` | Kafelek-filtr z liczbą; zaznaczony = kontener akcentu z obramowaniem. |
| `CounterTile` | Licznik dnia: etykieta + kropka stanu, liczba, podpis (Start). |
| `QuickTile` | Kwadratowa szybka akcja: ikona nad krótką etykietą (Start). |
| `TileGrid` | Siatka kafelków o równej wysokości. |
| `IconBubble` | Ikona w zaokrąglonym kwadracie (promień 30% boku). |
| `UrlBlock` | URL mono, host pogrubiony, ciemniejsze tło z obramowaniem. |
| `ModuleHero` | Kafelek ekranu modułu: etykieta stanu, tytuł, przełącznik, liczby (0.35). |
| `ShieldBottomBar` | Dolny pasek: tło ekranu, linia u góry, wybrany cel w kolorze akcentu. |
| `EmptyState` | Ikona + tytuł + jedno zdanie + opcjonalne CTA. |

## 6. Nawigacja

Dolny pasek (5 celów): **Start** (stan, jedno pole „Sprawdź link, numer lub SMS”, aktywność dnia, szybkie akcje),
**Zdarzenia** (wszystko, co zatrzymano), **Połączenia** (menedżer połączeń), **Sieć** (bloker i analityka),
**Ochrona** (moduły, reguły, ustawienia). Pole na Starcie rozpoznaje treść (`engine/input/QuickInput`):
numer → Połączenia z oceną numeru, link → Link Shield, tekst → tester wiadomości.

Ekrany szczegółów otwierają się nad paskiem ze strzałką wstecz.
Link Shield działa też **poza aplikacją**: „Otwórz za pomocą”, „Udostępnij” i menu zaznaczania tekstu otwierają arkusz z werdyktem nad bieżącą aplikacją.

## 7. Mikrocopy

- Krótko, po ludzku, bez żargonu: „Ten link udaje stronę InPost”, nie „Brand impersonation heuristic triggered”.
- Werdykt zawsze z przyczyną.
- Akcje czasownikiem: „Otwórz oczyszczony link”, „Odblokuj”, „Zgłoś spam”.
