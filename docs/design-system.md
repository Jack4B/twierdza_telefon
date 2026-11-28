# Design system — Shield (Tarcza)

Material 3, **dark mode first**, priorytet: czytelność statusu i szybkie akcje.
Implementacja: `app/src/main/java/io/github/jack4b/shield/ui/theme/` oraz `ui/components/`.

## 1. Zasady

1. **Status przede wszystkim.** Na każdym ekranie użytkownik w ≤1 s widzi: czy jest chroniony, co zostało zablokowane, co jest podejrzane.
2. **Kolor nigdy sam.** Każdy status = kolor + ikona + słowo (dostępność, daltonizm).
3. **Akcja tam, gdzie problem.** Odblokuj / zgłoś / dodaj regułę bezpośrednio przy elemencie (przycisk, swipe), bez przechodzenia do ustawień.
4. **Duże cele dotyku.** Min. 48 dp, główne przyciski 56 dp, karty z paddingiem 20 dp.
5. **Bez niespodzianek sieciowych.** Każda akcja, która wysyła dane na zewnątrz, ma ikonę chmury i jest uruchamiana wyłącznie ręcznie.

## 2. Kolory

### Marka (statyczny schemat, domyślny)

Tarcza = morski turkus (zaufanie, spokój), neutralne grafity w tle.

| Rola | Ciemny | Jasny |
|------|--------|-------|
| `primary` | `#5ED6C3` | `#006B5E` |
| `onPrimary` | `#00382F` | `#FFFFFF` |
| `primaryContainer` | `#0F4D44` | `#9EF2E1` |
| `onPrimaryContainer` | `#A6F2E3` | `#00201B` |
| `secondary` | `#B1CCC5` | `#4A635D` |
| `tertiary` | `#A9C9E8` | `#43617C` |
| `background` / `surface` | `#0E1214` | `#F6FAF8` |
| `surfaceContainerLow` | `#151B1E` | `#EFF5F2` |
| `surfaceContainer` | `#1A2124` | `#E9EFEC` |
| `surfaceContainerHigh` | `#222A2E` | `#E3E9E6` |
| `outline` | `#8A9895` | `#6F7976` |
| `error` | `#FFB4AB` | `#BA1A1A` |

**Dynamic color (Material You)** — opcjonalny przełącznik w Ustawieniach → Wygląd, domyślnie **wyłączony**, by marka i statusy były spójne.

### Kolory statusów (semantyczne, NIGDY nie podlegają dynamic color)

| Status | Znaczenie | Ikona | Ciemny (fg / container) | Jasny (fg / container) |
|--------|-----------|-------|------------------------|------------------------|
| **Bezpieczne** | Brak sygnałów ryzyka | `VerifiedUser` | `#6FDCA4` / `#123A2A` | `#146C43` / `#C2F0D6` |
| **Podejrzane** | Heurystyki ostrzegają | `GppMaybe` | `#F5C451` / `#3D2F0C` | `#7A5900` / `#FFE08F` |
| **Niebezpieczne / Zablokowane** | Lista blokad, krytyczny sygnał | `GppBad` | `#FF8A80` / `#4A1512` | `#B3261E` / `#FFDAD5` |
| **Nieznane** | Brak danych | `HelpOutline` | `#9EB3BF` / `#22303A` | `#4D616C` / `#D6E4EC` |

Kontrast tekstu `fg` na `container` ≥ 4.5:1 w obu motywach.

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
- Kształty: `small 12 dp` (chipy, pola), `medium 16 dp` (elementy listy), `large 24 dp` (karty), `extraLarge 28 dp` (hero, bottom sheet).
- Elewacja: płasko — hierarchię budują kolory `surfaceContainer*`, nie cienie.

## 5. Komponenty

| Komponent | Opis |
|-----------|------|
| `StatusHero` | Duża karta na Pulpicie: ikona tarczy, stan ochrony („Ochrona aktywna” / „Częściowa: 1 z 3”), CTA do naprawy. |
| `QuickLinkCheck` | Pole „Wklej link” + chip „Ze schowka” + przycisk Sprawdź — sprawdzenie linku w 1–2 tapnięciach. |
| `ModuleCard` | Moduł (Połączenia / Wiadomości / Linki): ikona, status, przełącznik, krótka linia stanu. Tap = szczegóły. |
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
