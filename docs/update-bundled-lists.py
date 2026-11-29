#!/usr/bin/env python3
"""Odświeża listy dołączone do silnika (uruchamiać ręcznie, wynik commitować):

- Public Suffix List (publicsuffix.org, MPL-2.0) → core/engine/.../public_suffix_list.txt
  (bez komentarzy, etykiety IDN zamienione na punycode — hosty w Tarczy są w ASCII),
- ClearURLs Rules (github.com/ClearURLs/Rules, LGPL-3.0) → core/engine/.../clearurls.json
  (tylko urlPattern, completeProvider, rules, exceptions, redirections — bez rawRules i referralMarketing).

Użycie: python3 -I docs/update-bundled-lists.py
"""
import json
import pathlib
import urllib.request

OUT = pathlib.Path(__file__).resolve().parent.parent / "core/engine/src/main/resources/io/github/jack4b/shield/engine"
PSL = "https://raw.githubusercontent.com/publicsuffix/list/main/public_suffix_list.dat"
CLEARURLS = "https://raw.githubusercontent.com/ClearURLs/Rules/master/data.min.json"


def fetch(url: str) -> str:
    with urllib.request.urlopen(url, timeout=60) as r:
        return r.read().decode("utf-8")


def label_ascii(label: str) -> str:
    if label == "*" or label.isascii():
        return label
    return "xn--" + label.encode("punycode").decode("ascii")


def psl() -> int:
    rules = []
    for line in fetch(PSL).splitlines():
        line = line.strip()
        if not line or line.startswith("//"):
            continue
        rule = line.split()[0].lower()
        prefix = "!" if rule.startswith("!") else ""
        rule = rule.lstrip("!")
        rules.append(prefix + ".".join(label_ascii(l) for l in rule.split(".")))
    (OUT / "public_suffix_list.txt").write_text("\n".join(rules) + "\n", encoding="utf-8")
    return len(rules)


def clearurls() -> int:
    data = json.loads(fetch(CLEARURLS))
    keys = ("urlPattern", "completeProvider", "rules", "exceptions", "redirections")
    providers = {n: {k: p[k] for k in keys if p.get(k)} for n, p in data["providers"].items()}
    (OUT / "clearurls.json").write_text(json.dumps({"providers": providers}, separators=(",", ":"), ensure_ascii=False), encoding="utf-8")
    return len(providers)


if __name__ == "__main__":
    print("PSL:", psl(), "reguł")
    print("ClearURLs:", clearurls(), "dostawców")
