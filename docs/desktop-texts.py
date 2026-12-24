#!/usr/bin/env python3
"""Generuje desktop/.../Texts.kt z app/src/main/res/values-pl/strings.xml (te same opisy co w telefonie).

Mapowanie kod → zasób jak w LinkTexts (lf_<kod>, lf_<kod>_text) i MessageTexts (ms_<sygnał>, ms_<sygnał>_text).
Uruchom po zmianie tekstów w telefonie: python3 docs/desktop-texts.py
"""
import re, sys, xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parent.parent
strings = {}
for e in ET.parse(root / "app/src/main/res/values-pl/strings.xml").getroot().iter("string"):
    t = "".join(e.itertext()).strip()
    if len(t) >= 2 and t[0] == '"' and t[-1] == '"':
        t = t[1:-1]
    t = t.replace("\\'", "'").replace('\\"', '"').replace("\\n", "\n").replace("\\@", "@").replace("\\?", "?")
    strings[e.get("name")] = re.sub(r"%(\d)\$s", "%s", t)

def enum(path, name):
    src = (root / path).read_text()
    body = re.search(r"enum class %s(?:\([^)]*\))?\s*\{(.*?)(?:;|\})" % name, src, re.S).group(1)
    body = re.sub(r"/\*.*?\*/|//[^\n]*", "", body, flags=re.S)
    return [m for m in re.findall(r"\b([A-Z][A-Z0-9_]+)\b(?:\([^)]*\))?\s*(?:,|$)", body.strip())]

codes = enum("core/engine/src/main/kotlin/io/github/jack4b/shield/engine/link/LinkReport.kt", "FindingCode")
signals = None
for p in (root / "core/engine/src/main/kotlin/io/github/jack4b/shield/engine/message").glob("*.kt"):
        if "enum class MessageSignal" in p.read_text():
            signals = enum(str(p.relative_to(root)), "MessageSignal")

def kt(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$").replace("\n", "\\n") + '"'

def block(name, keys, prefix, suffix=""):
    lines = [f"    val {name}: Map<String, String> = mapOf("]
    for k in keys:
        res = f"{prefix}{k.lower()}{suffix}"
        if res not in strings:
            sys.exit(f"brak {res}")
        lines.append(f"        {kt(k)} to {kt(strings[res])},")
    return "\n".join(lines + ["    )"])

out = "\n".join([
    "package io.github.jack4b.shield.desktop",
    "",
    "// WYGENEROWANE przez docs/desktop-texts.py z app/src/main/res/values-pl/strings.xml — nie edytuj ręcznie.",
    "internal object Texts {",
    block("finding", codes, "lf_"),
    block("findingText", codes, "lf_", "_text"),
    block("signal", signals, "ms_"),
    block("signalText", signals, "ms_", "_text"),
    "    /** Przewodnik „Podejrzewam oszustwo” (sg_*) — kroki tylko o telefonie zastępuje ScamGuide.kt. */",
    block("guide", sorted(k[3:] for k in strings if k.startswith("sg_") and not k.startswith("sg_panic")), "sg_"),
    "}",
    "",
])
(root / "desktop/src/main/kotlin/io/github/jack4b/shield/desktop/Texts.kt").write_text(out)
print(len(codes), "kodów,", len(signals), "sygnałów")
