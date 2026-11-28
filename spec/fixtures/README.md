# Test fajlovi

Zajednički test fajlovi za Android i web (SPEC §4.2).

## `gedcom/`

Napravljeni skriptom `tools/make_gedcom_fixtures.py`. Ovo **nisu pravi izvozi**, nego ručno pisane imitacije onoga što svaki program piše: njegovi sopstveni tagovi i navike.

| Fajl | Šta proverava |
|---|---|
| `myheritage.ged` | `_UID`, `_UPD`, `RIN`, `_MARNM`, `OBJE` sa URL-om i `_PRIM`, julijanski datumi, `MAP` |
| `ancestry.ged` | UTF-8 sa BOM, `_FREL`/`_MREL` (usvojeno dete), izvori sa `_APID`, `SOUR`/`REPO`/`OBJE` zapisi |
| `familysearch.ged` | `_FSFTID`, `CHR`, LDS strukture (`BAPL`, `SLGC`), drugo ime `TYPE birth`, deljena beleška sa `CONC`/`CONT` |
| `gramps.ged` | `NICK`, `EVEN` + `TYPE` (slava), `ASSO`, `CHAN`, `PEDI foster`, `@@`, `FROM … TO` |
| `gedcom7.ged` | GEDCOM 7.0: `SEX X`, `JULIAN`, `SNOTE`, `EXID`, `PHRASE`, `SCHMA` |
| `ansel.ged` | ANSEL kodiranje (dijakritici kao poseban bajt ispred slova) |
| `windows-1250-ansi.ged` | `CHAR ANSI` a bajtovi u Windows-1250: korisnik bira kodiranje |
| `windows-1251-no-char.ged` | ćirilica u Windows-1251 bez `CHAR`: korisnik bira kodiranje |
| `utf16.ged` | UTF-16 sa BOM, `CHAR UNICODE` |

Test (`GedcomFixturesTest`) za svaki fajl proverava ključne podatke posle uvoza i da je **uvoz → izvoz → uvoz** identičan.

**Treba dodati:** prave izvoze iz MyHeritage, Ancestry, FamilySearch i Gramps (sa izmišljenim ili dozvoljenim podacima), da se proveri ono što imitacija ne pokriva.
