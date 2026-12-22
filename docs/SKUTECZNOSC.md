# Test skuteczności Tarczy

Ten plik powstaje z testu (`EffectivenessTest`), a nie ręcznie. Test liczy te same reguły, które działają w aplikacji.
Wydanie nie przejdzie, gdy wyniki różnią się od opisanych tutaj. Dane testowe: 22.12.2026.

## Oszustwa: ile Tarcza zatrzymuje

Im więcej, tym lepiej. „Razem” to niebezpieczne i podejrzane.

| Zbiór | Liczba | Niebezpieczne | Podejrzane | Razem |
|---|---|---|---|---|
| Fałszywe SMS-y po polsku, część kontrolna | 37 | 13 | 19 | 86.5% |
| Fałszywe SMS-y po polsku, część robocza | 41 | 13 | 26 | 95.1% |
| 1000 najnowszych stron z listy CERT Polska, bez pobranych baz | 1000 | 129 | 558 | 68.7% |

## Zwykłe treści: ile razy Tarcza myli się

Im mniej, tym lepiej.

| Zbiór | Liczba | Niebezpieczne | Podejrzane | Razem |
|---|---|---|---|---|
| Zwykłe wiadomości po polsku | 66 | 0 | 0 | 0.0% |
| Trudne zwykłe wiadomości po polsku | 60 | 0 | 0 | 0.0% |
| Zwykłe SMS-y po angielsku, część kontrolna | 913 | 0 | 1 | 0.1% |
| Zwykłe SMS-y po angielsku, część robocza | 966 | 0 | 0 | 0.0% |
| Popularne strony, część kontrolna | 2000 | 0 | 12 | 0.6% |
| Popularne strony, część robocza | 2160 | 0 | 1 | 0.0% |

## Jak to czytać

- **Część kontrolna jest ważniejsza.** Reguły poprawiamy tylko na części roboczej. Test nie wypisuje, które wiadomości kontrolne przeszły. Nie jest to jednak próba w pełni ślepa: te same osoby zbierały wiadomości i pisały reguły, więc na zupełnie nowych oszustwach wynik może być gorszy.
- **Przed poprawkami w 5.1** część kontrolna miała 56.8%, a z listy CERT Tarcza rozpoznawała 49.0% stron. Na polskich zwykłych wiadomościach myliła się w 3.0% przypadków.
- **Strony z listy CERT sprawdzamy celowo bez baz.** Po pobraniu bazy CERT Polska w aplikacji wszystkie te adresy są blokowane, więc taki wynik nic by nie mówił. Liczba w tabeli mówi, ile rozpoznaje sam wygląd adresu, zanim strona trafi na jakąkolwiek listę. Większość fałszywych sklepów i „inwestycji” ma zwyczajne nazwy, dlatego bazy są potrzebne. Listę podejrzanych końcówek (.digital, .casa) uzupełniliśmy na podstawie starszych wpisów z tej samej listy, dlatego świeże kampanie z innymi końcówkami wypadną słabiej.
- **Wiadomości oceniamy bez baz**, czyli tak, jak na telefonie, na którym nic nie pobrano.

## Skąd są dane

- **Fałszywe SMS-y**: treści pokazane w publicznych ostrzeżeniach CERT Orange Polska, policji i mediów. Adres źródła jest przy każdej wiadomości w `scam-pl.tsv`. Część przepisano ze zrzutów ekranu.
- **Strony wyłudzające dane**: Lista Ostrzeżeń CERT Polska (hole.cert.pl).
- **Zwykłe wiadomości po polsku**: napisane przez autorów na wzór prawdziwych powiadomień. „Trudne” mają nazwy firm, linki, kwoty i terminy, a dwie pomyłki z tej grupy posłużyły do poprawek. Nie znaleźliśmy publicznego zbioru polskich SMS-ów, więc to najsłabsza część testu.
- **Zwykłe SMS-y po angielsku**: SMS Spam Collection, T. Almeida i J. Hidalgo, UCI (CC BY 4.0), co piąta zwykła wiadomość w każdej części.
- **Popularne strony**: polskie serwisy wybrane przez autorów i 2000 pierwszych domen z OpenDNS Top Domains. Część kontrolna to miejsca 2001–4000. Ta lista ma już swoje lata, więc brakuje na niej nowych końcówek, takich jak .shop czy .digital. Zwykła strona z taką końcówką może dostać ocenę „podejrzana”.

## Czego ten test nie mówi

- Zbiór wiadomości jest mały i pokazuje oszustwa, które ktoś już opisał. Nowe mogą wyglądać inaczej.
- Nie obejmuje połączeń, skanera aplikacji ani blokera reklam.

Dane: `core/engine/src/test/resources/effectiveness/`. Powtórz u siebie: `./gradlew :core:engine:test --tests '*EffectivenessTest'`.
