#!/usr/bin/env python3
"""Zrzuty do sklepu (F-Droid / README) z testów Roborazzi.

Testy renderują ekrany jako długie „taśmy” (całą przewijaną treść). Sklep potrzebuje kadru telefonu:
bierzemy górę ekranu w proporcjach 1:2,17 (jak 1080×2340) i — tam, gdzie ekran ma dolny pasek nawigacji —
doklejamy pasek z dołu taśmy, tak jak wygląda to na telefonie.

Użycie (z katalogu głównego repozytorium, po `./gradlew :app:recordRoborazziDebug`):
    python3 docs/store-screenshots.py
"""
from pathlib import Path
from PIL import Image

SRC = Path("app/build/outputs/roborazzi")
FASTLANE = Path("fastlane/metadata/android")
BAR_DP = 81          # NavigationBar 80 dp + linia 1 dp
DENSITY = 3          # testy renderują w 3×
RATIO = 2340 / 1080  # wysokość / szerokość kadru
BACKGROUND = (8, 11, 18)  # tło Obsydian (#080B12) — dopełnienie krótkich ekranów

# (nazwa zrzutu, czy ekran ma dolny pasek)
SHOTS = [
    ("55_home_full", True),
    ("03_link_dangerous", False),
    ("56_call_manager", True),
    ("18_history_mixed", True),
    ("36_network_overview", True),
    ("58_domain_info", False),
    ("06_settings", True),
    ("17_message_shield_tester", False),
    ("86_scam_guide", False),
]
LOCALES = {"pl-PL": "", "en-US": "en_narrow_large_"}


def frame(path: Path, bar: bool) -> Image.Image:
    im = Image.open(path).convert("RGB")
    w, h = im.size
    target = round(w * RATIO)
    out = Image.new("RGB", (w, target), BACKGROUND)
    if bar:
        bar_h = BAR_DP * DENSITY
        out.paste(im.crop((0, 0, w, min(h - bar_h, target - bar_h))), (0, 0))
        out.paste(im.crop((0, h - bar_h, w, h)), (0, target - bar_h))
    else:
        out.paste(im.crop((0, 0, w, min(h, target))), (0, 0))
    return out


def main() -> None:
    for locale, prefix in LOCALES.items():
        dest = FASTLANE / locale / "images" / "phoneScreenshots"
        dest.mkdir(parents=True, exist_ok=True)
        for old in dest.glob("*.png"):
            old.unlink()
        for i, (name, bar) in enumerate(SHOTS, start=1):
            src = SRC / f"{prefix}{name}.png"
            frame(src, bar).save(dest / f"{i}.png", optimize=True)
            print(dest / f"{i}.png")


if __name__ == "__main__":
    main()
