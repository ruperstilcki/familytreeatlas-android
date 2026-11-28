#!/usr/bin/env python3
"""Generate Serbian Cyrillic strings (values-sr) from Serbian Latin (values-b+sr+Latn).

Usage: python3 tools/latin_to_cyrillic.py
Edit only the Latin file; run this after every change and review the diff.

Kept as is: XML markup, format placeholders (%1$s, %d, {d}), ALL-CAPS words (GEDCOM, PDF),
file extensions (.ged) and the product names in KEEP.
Latin digraphs lj, nj, dž become one letter (љ, њ, џ). Words where they are two letters
(e.g. "nadživeti", "konjunkcija") must be listed in EXCEPTIONS.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/res/values-b+sr+Latn/strings.xml"
DST = ROOT / "app/src/main/res/values-sr/strings.xml"

DIGRAPHS = {"lj": "љ", "nj": "њ", "dž": "џ", "Lj": "Љ", "LJ": "Љ", "Nj": "Њ", "NJ": "Њ", "Dž": "Џ", "DŽ": "Џ"}
LETTERS = dict(zip(
    "abvgdđežzijklmnoprstćufhcčšABVGDĐEŽZIJKLMNOPRSTĆUFHCČŠ",
    "абвгдђежзијклмнопрстћуфхцчшАБВГДЂЕЖЗИЈКЛМНОПРСТЋУФХЦЧШ",
))
# Words in which lj/nj/dž are two separate letters.
EXCEPTIONS = {"nadživeti": "надживети", "konjunkcija": "конјункција", "injekcija": "инјекција"}

PROTECTED = re.compile(r"(<[^>]+>|%\d+\$[sd]|%[sd]|\{[a-z]+\}|\b[A-Z]{2,}\b|\b[A-Z]\d+\b|\\n|\\'|&[a-z]+;|\.[a-z]+(?:\.[a-z]+)*\b)")
# Names that stay in Latin script in Cyrillic text (products, programs, the app itself).
KEEP = {"Family", "Tree", "Atlas", "MyHeritage", "Ancestry", "FamilySearch", "Gramps", "Excel", "LibreOffice",
        "Windows", "Google", "Drive", "Viber", "WhatsApp", "Android", "Play"}


def word(text: str) -> str:
    if text in KEEP:
        return text
    if text.lower() in EXCEPTIONS:
        return EXCEPTIONS[text.lower()]
    out, i = [], 0
    while i < len(text):
        pair = text[i:i + 2]
        if pair in DIGRAPHS:
            out.append(DIGRAPHS[pair])
            i += 2
        else:
            out.append(LETTERS.get(text[i], text[i]))
            i += 1
    return "".join(out)


def convert(text: str) -> str:
    return "".join(part if PROTECTED.fullmatch(part) else re.sub(r"\w+", lambda m: word(m.group()), part)
                   for part in PROTECTED.split(text))


def main() -> int:
    latin = SRC.read_text(encoding="utf-8")
    header = "<!-- Generated from values-b+sr+Latn by tools/latin_to_cyrillic.py. Do not edit. -->\n"
    DST.parent.mkdir(parents=True, exist_ok=True)
    DST.write_text(header + convert(latin), encoding="utf-8")
    print(f"wrote {DST.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
