# Dane i biblioteki zewnętrzne w APK

| Co | Skąd | Licencja | Gdzie |
|----|------|----------|-------|
| Public Suffix List | https://publicsuffix.org (github.com/publicsuffix/list) | MPL-2.0 | `core/engine/src/main/resources/io/github/jack4b/shield/engine/public_suffix_list.txt` |
| ClearURLs Rules | https://github.com/ClearURLs/Rules | LGPL-3.0 | `core/engine/src/main/resources/io/github/jack4b/shield/engine/clearurls.json` |
| Space Grotesk (font) | https://github.com/floriankarsten/space-grotesk (Google Fonts) | SIL OFL 1.1 | `app/src/main/res/font/space_grotesk.ttf`, licencja w `assets/licenses/` |
| JetBrains Mono (font) | https://github.com/JetBrains/JetBrainsMono (Google Fonts) | SIL OFL 1.1 | `app/src/main/res/font/jetbrains_mono.ttf`, licencja w `assets/licenses/` |
| ZXing core | https://github.com/zxing/zxing | Apache-2.0 | zależność Gradle |
| Tesseract4Android (Tesseract 5, Leptonica, libjpeg, libpng) | https://github.com/adaptech-cz/Tesseract4Android | Apache-2.0 (Leptonica BSD-2-Clause, libjpeg IJG, libpng) | zależność Gradle z jitpack.io, tylko ARM |
| Tesseract 5, Leptonica i JavaCPP (JavaCPP Presets) | https://github.com/bytedeco/javacpp-presets | Apache-2.0 (Leptonica BSD-2-Clause) | zależność Gradle — Tarcza dla Windows (odczyt tekstu ze zrzutów) |
| Modele odczytu tekstu `pol`, `eng` | https://github.com/tesseract-ocr/tessdata_fast | Apache-2.0 | `app/src/main/assets/tessdata/`, licencja w `assets/licenses/`; te same pliki w Tarczy dla Windows |
| Bouncy Castle (bcpkix, bcprov, bcutil) | https://www.bouncycastle.org | MIT (Bouncy Castle Licence) | zależność Gradle — tylko Tarcza dla Windows (lokalny certyfikat filtrowania HTTPS) |
| JNA (jna, jna-platform) | https://github.com/java-native-access/jna | Apache-2.0 (lub LGPL-2.1) | zależność Gradle — Tarcza dla Windows (DPAPI dla kluczy API) |
| Compose Multiplatform, org.json | JetBrains / JSON.org | Apache-2.0 / Public Domain | zależności Gradle — Tarcza dla Windows |
| AndroidX, Jetpack Compose, Material 3, Room, kotlinx | Google / JetBrains | Apache-2.0 | zależności Gradle |

Obie listy danych są przekształcone (bez komentarzy, IDN → punycode, wybrane pola ClearURLs) skryptem
`docs/update-bundled-lists.py` — ten sam skrypt odświeża je przed wydaniem. Listy blokera reklam
(MajkiIT, KAD, HaGeZi…) **nie** są w APK — pobiera je telefon na prośbę użytkownika.
