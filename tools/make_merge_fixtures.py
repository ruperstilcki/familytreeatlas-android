#!/usr/bin/env python3
"""Writes the merge scenario in spec/fixtures/merge/independent/ (ROADMAP phase 6).

Two family trees made independently by two people, with 20 persons in common:
  a.ged  user A: Latin script, exact dates, places as "Town, Country"
  b.ged  user B: partly Cyrillic, approximate or slightly different dates, other place
         spellings, a wife under her maiden name, and 12 persons A does not have.
Every person of B that is also in A has "1 _TEST_SAME @<A's xref>@": the right answer for tests.
B's persons also carry _UID, like MyHeritage or Gramps exports.
Run: python3 tools/make_merge_fixtures.py
"""
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "spec/fixtures/merge/independent"

# (xref, given, surname, sex, birth, birth place, death, birth surname)
A_PERSONS = [
    ("A1", "Jovan", "Petrović", "M", "12 MAR 1850", "Kragujevac, Srbija", "1920", None),
    ("A2", "Stana", "Petrović", "F", "1855", "Topola, Srbija", "4 JAN 1930", "Ilić"),
    ("A3", "Milan", "Petrović", "M", "3 FEB 1880", "Kragujevac, Srbija", "1950", None),
    ("A4", "Jelena", "Petrović", "F", "1885", "Kragujevac, Srbija", "1960", "Jovanović"),
    ("A5", "Petar", "Petrović", "M", "1883", "Kragujevac, Srbija", "1944", None),
    ("A6", "Mara", "Petrović", "F", "1887", "Valjevo, Srbija", "1970", "Lazić"),
    ("A7", "Desanka", "Savić", "F", "1886", "Kragujevac, Srbija", None, "Petrović"),
    ("A8", "Radomir", "Savić", "M", "1882", "Čačak, Srbija", "1940", None),
    ("A9", "Dragan", "Petrović", "M", "5 MAY 1910", "Kragujevac, Srbija", "1985", None),
    ("A10", "Ljubica", "Popović", "F", "1913", "Kragujevac, Srbija", "2001", "Petrović"),
    ("A11", "Živko", "Petrović", "M", "1916", "Kragujevac, Srbija", "1942", None),
    ("A12", "Nikola", "Petrović", "M", "1912", "Valjevo, Srbija", "1990", None),
    ("A13", "Sava", "Petrović", "M", "1915", "Valjevo, Srbija", "1999", None),
    ("A14", "Vesna", "Petrović", "F", "1915", "Niš, Srbija", "2005", "Kostić"),
    ("A15", "Milutin", "Petrović", "M", "1940", "Beograd, Srbija", None, None),
    ("A16", "Olga", "Petrović", "F", "1943", "Beograd, Srbija", None, None),
    ("A17", "Zorka", "Petrović", "F", "1918", "Šabac, Srbija", "2008", None),
    ("A18", "Branko", "Petrović", "M", "1945", "Valjevo, Srbija", None, None),
    ("A19", "Ruža", "Petrović", "F", "1948", "Valjevo, Srbija", None, None),
    ("A20", "Danica", "Petrović", "F", "1942", "Beograd, Srbija", None, "Ristić"),
    ("A21", "Ana", "Petrović", "F", "1970", "Beograd, Srbija", None, None),
    ("A22", "Marko", "Petrović", "M", "1973", "Beograd, Srbija", None, None),
    ("A23", "Stefan", "Popović", "M", "1910", "Kraljevo, Srbija", "1980", None),
    ("A24", "Milica", "Popović", "F", "1940", "Kraljevo, Srbija", None, None),
    ("A25", "Jovanka", "Savić", "F", "1910", "Čačak, Srbija", "1995", None),
    ("A26", "Lazar", "Savić", "M", "1912", "Čačak, Srbija", "1970", None),
]
# (xref, husband, wife, children, marriage)
A_FAMILIES = [
    ("F1", "A1", "A2", ["A3", "A5", "A7"], "1878"),
    ("F2", "A3", "A4", ["A9", "A10", "A11"], "6 MAY 1908"),
    ("F3", "A5", "A6", ["A12", "A13"], "1910"),
    ("F4", "A8", "A7", ["A25", "A26"], "1908"),
    ("F5", "A9", "A14", ["A15", "A16"], "1938"),
    ("F6", "A12", "A17", ["A18", "A19"], "1943"),
    ("F7", "A15", "A20", ["A21", "A22"], "1968"),
    ("F8", "A23", "A10", ["A24"], "1935"),
]

# B: (xref, same-as, given, surname, sex, birth, birth place, death, birth surname)
B_PERSONS = [
    ("B1", "A1", "Јован", "Петровић", "M", "ABT 1850", "Крагујевац", None, None),
    ("B2", "A2", "Стана", "Петровић", "F", "ABT 1855", None, "1930", "Илић"),
    ("B3", "A3", "Milan", "Petrović", "M", "1881", "Kragujevac", "1950", None),
    ("B4", "A4", "Jelena", "Jovanović", "F", "1885", None, None, None),
    ("B5", "A5", "Petar", "Petrović", "M", "1883", "Kragujevac", "17 OCT 1944", None),
    ("B6", "A6", "Mara", "Lazić", "F", "12 APR 1887", "Valjevo", "1970", None),
    ("B7", "A7", "Desanka", "Petrović", "F", "ABT 1886", None, "1965", None),
    ("B8", "A9", "Dragan", "Petrović", "M", "1910", None, "1985", None),
    ("B9", "A10", "Ljubica", "Petrović", "F", "1913", None, None, None),
    ("B10", "A11", "Živko", "Petrović", "M", "1916", None, "1942", None),
    ("B11", "A12", "Nikola", "Petrović", "M", "1912", "Valjevo", "1990", None),
    ("B12", "A13", "Sava", "Petrović", "M", "1915", "Valjevo", None, None),
    ("B13", "A14", "Vesna", "Kostić", "F", "1915", None, "2005", None),
    ("B14", "A15", "Milutin", "Petrović", "M", "1940", None, None, None),
    ("B15", "A16", "Olga", "Petrović", "F", "1943", None, None, None),
    ("B16", "A17", "Zorka", "Petrović", "F", "1918", None, "2008", None),
    ("B17", "A18", "Branko", "Petrović", "M", "3 JUN 1945", "Valjevo", None, None),
    ("B18", "A19", "Ruža", "Ilić", "F", "1948", "Valjevo", None, "Petrović"),
    ("B19", "A20", "Danica", "Ristić", "F", "1942", None, None, None),
    ("B20", "A21", "Ana", "Petrović", "F", "1970", None, None, None),
    # Only in B: Mara's family, Branko's and Ruža's families
    ("B21", None, "Đorđe", "Lazić", "M", "1860", "Valjevo", "1925", None),
    ("B22", None, "Kosara", "Lazić", "F", "1862", "Valjevo", "1930", None),
    ("B23", None, "Lazar", "Lazić", "M", "1890", "Valjevo", "1960", None),
    ("B24", None, "Smilja", "Lazić", "F", "1893", "Užice", "1975", None),
    ("B25", None, "Vojin", "Lazić", "M", "1920", "Valjevo", "1999", None),
    ("B26", None, "Kosa", "Lazić", "F", "1923", "Valjevo", "2010", None),
    ("B27", None, "Jovanka", "Petrović", "F", "1950", "Šabac", None, "Marković"),
    ("B28", None, "Stefan", "Petrović", "M", "1975", "Beograd", None, None),
    ("B29", None, "Milica", "Petrović", "F", "1978", "Beograd", None, None),
    ("B30", None, "Dušan", "Ilić", "M", "1946", "Valjevo", None, None),
    ("B31", None, "Vuk", "Ilić", "M", "1972", "Valjevo", None, None),
    ("B32", None, "Mila", "Ilić", "F", "1975", "Valjevo", None, None),
]
B_FAMILIES = [
    ("F1", "B1", "B2", ["B3", "B5"], None),          # Desanka is not linked in B
    ("F2", "B3", "B4", ["B8", "B9", "B10"], "1908"),
    ("F3", "B5", "B6", ["B11", "B12"], "ABT 1910"),
    ("F4", "B8", "B13", ["B14", "B15"], None),
    ("F5", "B11", "B16", ["B17", "B18"], "1943"),
    ("F6", "B14", "B19", ["B20"], None),
    ("F7", "B21", "B22", ["B6", "B23"], "1885"),
    ("F8", "B23", "B24", ["B25", "B26"], "1918"),
    ("F9", "B17", "B27", ["B28", "B29"], "1973"),
    ("F10", "B30", "B18", ["B31", "B32"], "1970"),
]


def person(lines, xref, given, surname, sex, birth, place, death, birth_surname, extra=()):
    lines.append(f"0 @{xref}@ INDI")
    lines.append(f"1 NAME {given} /{surname}/")
    if birth_surname:
        lines += [f"1 NAME {given} /{birth_surname}/", "2 TYPE maiden"]
    lines.append(f"1 SEX {sex}")
    if birth or place:
        lines.append("1 BIRT")
        if birth:
            lines.append(f"2 DATE {birth}")
        if place:
            lines.append(f"2 PLAC {place}")
    if death:
        lines += ["1 DEAT", f"2 DATE {death}"]
    lines += list(extra)


def families(lines, fams):
    for xref, husband, wife, children, marriage in fams:
        lines.append(f"0 @{xref}@ FAM")
        lines.append(f"1 HUSB @{husband}@")
        lines.append(f"1 WIFE @{wife}@")
        lines += [f"1 CHIL @{c}@" for c in children]
        if marriage:
            lines += ["1 MARR", f"2 DATE {marriage}"]


def head(name):
    return ["0 HEAD", f"1 SOUR {name}", "1 GEDC", "2 VERS 5.5.1", "2 FORM LINEAGE-LINKED", "1 CHAR UTF-8"]


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    a = head("USER_A")
    for p in A_PERSONS:
        person(a, *p)
    families(a, A_FAMILIES)
    a.append("0 TRLR")
    (OUT / "a.ged").write_text("\n".join(a) + "\n", encoding="utf-8")

    b = head("USER_B")
    for i, (xref, same, *rest) in enumerate(B_PERSONS):
        extra = [f"1 _UID B0000000000000000000000000000{i:03d}"]
        if same:
            extra.append(f"1 _TEST_SAME @{same}@")
        person(b, xref, *rest, extra=extra)
    families(b, B_FAMILIES)
    b.append("0 TRLR")
    (OUT / "b.ged").write_text("\n".join(b) + "\n", encoding="utf-8")
    shared = sum(1 for p in B_PERSONS if p[1])
    print(f"a.ged: {len(A_PERSONS)} persons, b.ged: {len(B_PERSONS)} persons, {shared} shared")


if __name__ == "__main__":
    main()
