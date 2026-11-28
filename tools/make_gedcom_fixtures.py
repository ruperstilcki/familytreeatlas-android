#!/usr/bin/env python3
"""Writes the GEDCOM test files in spec/fixtures/gedcom/.

They are hand-written imitations of what each program writes (its custom tags and habits),
not real exports. Real exports should be added next to them when available (ROADMAP phase 2).
Run: python3 tools/make_gedcom_fixtures.py
"""
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "spec/fixtures/gedcom"

MYHERITAGE = """\
0 HEAD
1 SOUR MYHERITAGE
2 NAME MyHeritage Family Tree Builder
2 VERS 5.5.1
2 CORP MyHeritage.com
1 DEST MYHERITAGE
1 DATE 28 NOV 2026
1 GEDC
2 VERS 5.5.1
2 FORM LINEAGE-LINKED
1 CHAR UTF-8
1 LANG Serbian
1 SUBM @SUB1@
1 FILE Petrovici.ged
1 _PROJECT_GUID 6A7D52C0F37B4F8A9C1E2D3B4A5F6E7D
0 @SUB1@ SUBM
1 NAME Ana Petrović
0 @I1@ INDI
1 _UPD 28 NOV 2026 10:15:00 GMT +0100
1 NAME Milan /Petrović/
2 GIVN Milan
2 SURN Petrović
1 SEX M
1 BIRT
2 DATE ABT @#DJULIAN@ 1890
2 PLAC Kragujevac, Šumadijski okrug, Srbija
3 MAP
4 LATI N44.0128
4 LONG E20.9114
1 DEAT
2 DATE 12 MAR 1950
2 PLAC Topola, Srbija
1 OCCU Kovač
1 EDUC Zanatska škola
1 RIN MH:I1
1 _UID 5D9F2A1C6B7E4D3A8F9E0D1C2B3A4F5E
1 FAMS @F1@
1 OBJE
2 FORM jpg
2 FILE https://www.myheritage.com/photos/milan.jpg
2 _FILESIZE 12345
2 _PRIM Y
0 @I2@ INDI
1 _UPD 28 NOV 2026 10:15:00 GMT +0100
1 NAME Jelena /Jovanović/
2 GIVN Jelena
2 SURN Jovanović
2 _MARNM Petrović
1 SEX F
1 BIRT
2 DATE 1895
2 PLAC Topola, Srbija
1 RIN MH:I2
1 _UID 1A2B3C4D5E6F7A8B9C0D1E2F3A4B5C6D
1 FAMS @F1@
0 @I3@ INDI
1 NAME Petar /Petrović/
2 GIVN Petar
2 SURN Petrović
1 SEX M
1 BIRT
2 DATE 3 FEB 1915
2 PLAC Kragujevac, Šumadijski okrug, Srbija
1 RIN MH:I3
1 FAMC @F1@
0 @F1@ FAM
1 _UPD 28 NOV 2026 10:15:00 GMT +0100
1 HUSB @I1@
1 WIFE @I2@
1 CHIL @I3@
1 MARR
2 DATE @#DJULIAN@ 6 MAY 1912
2 PLAC Kragujevac, Šumadijski okrug, Srbija
1 RIN MH:F1
1 _UID 9F8E7D6C5B4A39281706F5E4D3C2B1A0
0 TRLR
"""

ANCESTRY = """\
0 HEAD
1 SOUR Ancestry.com Family Trees
2 NAME Ancestry.com Member Trees
2 VERS 2026.11
2 _TREE Marković Family Tree
3 RIN 123456789
1 DEST GED55
1 DATE 28 Nov 2026
1 SUBM @SUBM@
1 GEDC
2 VERS 5.5.1
2 FORM LINEAGE-LINKED
1 CHAR UTF-8
0 @SUBM@ SUBM
1 NAME Ancestry.com Member Trees Submitter
0 @I101@ INDI
1 NAME Jovan /Marković/
1 SEX M
1 BIRT
2 DATE 14 Sep 1871
2 PLAC Valjevo, Kolubarski, Serbia
2 SOUR @S1@
3 PAGE Knjiga rođenih 1871, str. 12
3 _APID 1,1234::5678
1 DEAT
2 DATE 1938
2 PLAC Beograd, Serbia
1 RESI
2 DATE 1910
2 PLAC Valjevo, Kolubarski, Serbia
1 FAMS @F10@
1 OBJE @O1@
0 @I102@ INDI
1 NAME Stana /Lazić/
1 SEX F
1 BIRT
2 DATE abt 1875
1 FAMS @F10@
0 @I103@ INDI
1 NAME Milica /Marković/
1 SEX F
1 BIRT
2 DATE 1899
1 FAMC @F10@
0 @I104@ INDI
1 NAME Dragan /Marković/
1 SEX M
1 BIRT
2 DATE 1903
1 FAMC @F10@
1 NOTE Usvojen nakon smrti roditelja u epidemiji.
2 CONT Podatak iz porodične priče.
0 @F10@ FAM
1 HUSB @I101@
1 WIFE @I102@
1 MARR
2 DATE 1897
2 PLAC Valjevo, Kolubarski, Serbia
1 CHIL @I103@
2 _FREL Natural
2 _MREL Natural
1 CHIL @I104@
2 _FREL Adopted
2 _MREL Adopted
0 @S1@ SOUR
1 TITL Matične knjige Valjevo
1 AUTH Crkvena opština Valjevo
1 REPO @R1@
0 @R1@ REPO
1 NAME Istorijski arhiv Valjevo
0 @O1@ OBJE
1 FILE https://mediasvc.ancestry.com/v2/image/namespaces/1093/media/abc.jpg
2 FORM jpg
2 TITL Jovan, oko 1900.
0 TRLR
"""

FAMILYSEARCH = """\
0 HEAD
1 SOUR FamilySearch Family Tree
2 NAME FamilySearch
1 DATE 28 NOV 2026
1 GEDC
2 VERS 5.5.1
2 FORM LINEAGE-LINKED
1 CHAR UTF-8
1 SUBM @SUBM1@
0 @SUBM1@ SUBM
1 NAME FamilySearch
0 @P1@ INDI
1 _FSFTID LZ5K-ABC
1 NAME Nikola /Stojanović/
1 SEX M
1 CHR
2 DATE 10 JAN 1850
2 PLAC Šabac, Mačvanski, Srbija
1 BURI
2 DATE 1921
2 PLAC Šabac, Mačvanski, Srbija
1 BAPL
2 DATE 4 APR 1990
2 TEMP BELGR
1 NOTE @N1@
1 FAMS @FAM1@
0 @P2@ INDI
1 _FSFTID LZ5K-DEF
1 NAME Ljubica /Stojanović/
1 NAME Ljubica /Nikolić/
2 TYPE birth
1 SEX F
1 FAMS @FAM1@
0 @P3@ INDI
1 _FSFTID LZ5K-GHI
1 NAME Đorđe /Stojanović/
1 SEX M
1 CHR
2 DATE 1878
1 FAMC @FAM1@
2 PEDI birth
1 SLGC
2 FAMC @FAM1@
2 DATE 1991
0 @FAM1@ FAM
1 HUSB @P1@
1 WIFE @P2@
1 CHIL @P3@
1 MARR
2 DATE BET 1870 AND 1875
0 @N1@ NOTE Nikola je bio trgovac stokom i držao je kafanu na pijaci. Ovaj red je namerno dugačak da bi se proverilo spajanje linija preko CONC, koje neki programi koriste kod du
1 CONC gih beleški.
1 CONT Drugi red beleške.
0 TRLR
"""

GRAMPS = """\
0 HEAD
1 SOUR Gramps
2 VERS 5.2.3
2 NAME Gramps
1 DATE 28 NOV 2026
2 TIME 10:15:00
1 SUBM @SUBM@
1 FILE /home/user/stablo.ged
1 COPR Copyright (c) 2026 Pera Perić.
1 GEDC
2 VERS 5.5.1
2 FORM LINEAGE-LINKED
1 CHAR UTF-8
1 LANG Serbian
0 @SUBM@ SUBM
1 NAME Pera Perić
0 @I0000@ INDI
1 NAME Pera /Perić/
2 GIVN Pera
2 SURN Perić
2 NICK Perica
1 SEX M
1 BIRT
2 TYPE Birth of Pera
2 DATE 1 JAN 1940
2 PLAC Niš, Nišavski, Srbija
1 EVEN
2 TYPE Slava
2 DATE 19 DEC 1960
2 PLAC Niš, Nišavski, Srbija
1 FAMS @F0000@
1 _UID 3A4B5C6D7E8F90A1B2C3D4E5F6A7B8C9D0E1
1 CHAN
2 DATE 28 NOV 2026
3 TIME 10:15:00
0 @I0001@ INDI
1 NAME Mara /Perić/
2 GIVN Mara
2 SURN Perić
1 SEX F
1 FAMS @F0000@
1 ASSO @I0000@
2 RELA Kuma
0 @I0002@ INDI
1 NAME Ivana /Perić/
1 SEX F
1 BIRT
2 DATE FROM 1965 TO 1966
1 FAMC @F0000@
2 PEDI foster
1 NOTE Hraniteljka, @@ email: ivana@@primer.rs
0 @F0000@ FAM
1 HUSB @I0000@
1 WIFE @I0001@
1 CHIL @I0002@
1 MARR
2 DATE EST 1962
1 _UID 4B5C6D7E8F90A1B2C3D4E5F6A7B8C9D0E1F2
0 TRLR
"""

# The Unicode text below is encoded by write() for the files with old encodings.
SERBIAN_LATIN = """\
0 HEAD
1 SOUR STARIPROGRAM
1 GEDC
2 VERS 5.5.1
2 FORM LINEAGE-LINKED
1 CHAR {char}
0 @I1@ INDI
1 NAME Đorđe /Đurić/
1 SEX M
1 BIRT
2 DATE 1901
2 PLAC Čačak, Moravički, Srbija
0 @I2@ INDI
1 NAME Žarko /Šćekić/
1 SEX M
0 TRLR
"""

SERBIAN_CYRILLIC = """\
0 HEAD
1 SOUR STARIPROGRAM
1 GEDC
2 VERS 5.5.1
2 FORM LINEAGE-LINKED
1 CHAR {char}
0 @I1@ INDI
1 NAME Ђорђе /Ђурић/
1 SEX M
1 BIRT
2 DATE 1901
2 PLAC Чачак, Моравички, Србија
0 @I2@ INDI
1 NAME Жарко /Шћекић/
1 SEX M
0 TRLR
"""

GEDCOM7 = """\
0 HEAD
1 GEDC
2 VERS 7.0
1 SOUR SomeApp
2 VERS 3.1
1 SCHMA
2 TAG _SKYPE http://xmlns.com/foaf/0.1/skypeID
0 @I1@ INDI
1 NAME Sava /Savić/
2 TYPE BIRTH
1 SEX X
1 BIRT
2 DATE JULIAN 3 MAR 1880
2 PLAC Kruševac, Rasinski, Srbija
1 EXID 123
2 TYPE https://example.com
1 SNOTE @N1@
1 FAMS @F1@
0 @I2@ INDI
1 NAME Mila /Savić/
1 SEX F
1 FAMS @F1@
0 @I3@ INDI
1 NAME Stevan /Savić/
1 SEX M
1 FAMC @F1@
2 PEDI ADOPTED
3 PHRASE Usvojen od ujaka
0 @F1@ FAM
1 HUSB @I1@
2 PHRASE Otac
1 WIFE @I2@
1 CHIL @I3@
1 MARR
2 DATE 1905
0 @N1@ SNOTE Zabeleženo u porodičnoj Bibliji.
0 TRLR
"""


def ansel(text: str) -> bytes:
    """Unicode to ANSEL for the letters used in the fixtures (diacritic byte before the letter)."""
    spacing = {"Đ": 0xA3, "đ": 0xB3}
    marks = {"́": 0xE2, "̌": 0xE9}  # acute, caron
    import unicodedata
    out = bytearray()
    for ch in text:
        if ch in spacing:
            out.append(spacing[ch]); continue
        d = unicodedata.normalize("NFD", ch)
        if len(d) == 2 and d[1] in marks:
            out.append(marks[d[1]]); out += d[0].encode("ascii"); continue
        out += ch.encode("ascii")
    return bytes(out)


def write(name: str, data: bytes) -> None:
    (OUT / name).write_bytes(data)
    print("wrote", name, len(data), "bytes")


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    write("myheritage.ged", MYHERITAGE.encode("utf-8"))
    write("ancestry.ged", b"\xef\xbb\xbf" + ANCESTRY.encode("utf-8"))  # Ancestry writes a BOM
    write("familysearch.ged", FAMILYSEARCH.encode("utf-8"))
    write("gramps.ged", GRAMPS.encode("utf-8"))
    write("gedcom7.ged", GEDCOM7.encode("utf-8"))
    write("ansel.ged", ansel(SERBIAN_LATIN.format(char="ANSEL")))
    write("windows-1250-ansi.ged", SERBIAN_LATIN.format(char="ANSI").encode("cp1250").replace(b"\n", b"\r\n"))
    write("windows-1251-no-char.ged", SERBIAN_CYRILLIC.replace("1 CHAR {char}\n", "").encode("cp1251").replace(b"\n", b"\r\n"))
    write("utf16.ged", SERBIAN_CYRILLIC.format(char="UNICODE").encode("utf-16"))  # with BOM


if __name__ == "__main__":
    main()
