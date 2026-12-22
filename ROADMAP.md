# Family Tree Atlas: roadmap

> Šta i kako je opisano u [SPEC.md](SPEC.md). Ovde stoji **redosled**.
> Faze idu redom, a svaka se završava aplikacijom koja radi.
> **Trenutna faza: testiranje** faza 1–3 na telefonu, pa faza 4 (iz faze 0 ostala je provera žiga; domen i server su u odeljku [Kasnije (TODO)](#kasnije-todo))
> **Faza 5 (stanje 23. 12. 2026):** od 5. 12. svaki push koji menja aplikaciju ide sa GitHub-a na Closed testing – Alpha; fale testeri (12 × 14 dana).

| Faza | Cilj | Status |
|---|---|---|
| 0 | Osnova projekta | 🔄 ostala provera žiga |
| 1 | MVP Android, offline | ✅ |
| 2 | Uvoz i izvoz podataka | ✅ (prave GEDCOM izvoze treba dodati u testove) |
| 3 | Vizuelni izvoz (PDF, SVG, PNG) | ✅ (skupljanje testera je na tebi) |
| 4 | Google Drive sync | ⏳ |
| 5 | Objava na Google Play-u | 🔄 Alpha preko GitHub-a; fale testeri |
| 6 | Spajanje stabala | ✅ (urađeno pre faza 4 i 5, po dogovoru) |
| 7 | Web PWA | ⏳ |
| 8 | Deljeno stablo bez servera (Drive) | ⏳ |
| 9 | Donacije | ⏳ |
| 10 | Atlas Cloud (server) | ⏸ kasnije (TODO) |
| 11 | Dalje | 🔄 veza između osoba urađena |

---

## Faza 0: Osnova projekta

- [x] Izbor imena: **Family Tree Atlas** (SPEC §3, §15)
- [x] SPEC.md i ROADMAP.md
- [x] Preimenovanje projekta i paketa u `app.familytreeatlas`
- [x] Preimenovanje foldera projekta u `FamilyTreeAtlas`
- [x] Git repozitorijum i prvi commit
- [x] Šablon prebaciti na Jetpack Compose i dodati `MainActivity` (prazan ekran "Family Tree Atlas")
- [ ] Provera žiga "Family Tree Atlas" (EUIPO / TMview / USPTO)
  - ✅ USPTO (28. 11. 2026): nema živih žigova "Family Tree Atlas", "Tree Atlas" ni "Family Atlas". "FAMILY ATLAS" (Parsons Technology, klasa 9, genealoške mape) je poništen 2003, a "ANCESTRAL ATLAS" je takođe poništen.
  - ⚠️ RootsMagic i dalje prodaje program **Family Atlas** (genealoške mape, Windows). Registrovan žig nema, ali korišćenje imena može da mu da prava i bez registracije (common law). Ime je blisko, a oblast ista.
  - [ ] TMview (pokriva EUIPO i Srbiju) ručno: pretraga "family tree atlas" i "family atlas", klase 9, 42 i 45
- [x] Domen odložen: za sada besplatna adresa, a `familytreeatlas.app` se kupuje kasnije (vidi [Kasnije (TODO)](#kasnije-todo))

**Gotovo kad:** aplikacija se pokreće na telefonu sa Compose ekranom, a kod je u git-u.

## Faza 1: MVP Android, offline

- [x] `core` modul (Kotlin Multiplatform, mete Android + JS) i rani prototip: build za JS i poziv iz malog JS test fajla (SPEC §14, rizik 3)
  - JS: ES moduli + TypeScript definicije; `./gradlew :core:jsSmokeTest` uvozi build iz Node.js. Veličina za sad zanemarljiva (~0,7 KB gzip), prava mera kad se izveze model.
- [x] Model podataka u `core`: Person, Family, FamilyChild, Event, GenDate, Place, Media, Note (SPEC §5)
  - Uz model: čitanje i pisanje `tree.json` (`TreeJson`), provera ispravnosti (`validate`), pravilo za živu osobu (`isLiving`), ID-jevi i vremenske oznake.
- [x] JSON Schema za `tree.json` u `spec/schema/` (test proverava da se slaže sa `TreeJson`)
- [x] Room baza i repozitorijum
  - Svaki zapis je red sa svojim `tree.json` oblikom (JSON), pa nova polja u modelu ne traže migraciju baze. Otvoreno stablo se drži i u memoriji.
- [x] Unos, izmena i brisanje osoba (tombstone), i brze akcije "dodaj roditelja / supružnika / dete"
  - Logika je u `core` (`TreeEditor`), da je web koristi istu.
- [x] Braća i sestre, polubraća po ocu i po majci, kršteni i venčani kumovi (4. 12. 2026, SPEC §5.2)
  - Braća su deca iste porodice, a kum je zapis `Association` (GEDCOM `ASSO`). Proverava `SiblingsAndGodparentsTest`.
- [x] Profil osobe: događaji, fotografije, beleške
  - Fotografije iz galerije ili kamere, čuvaju se kao `media/<sha256>.<ext>`.
- [x] Beleške sa datumom koji nije obavezan, kao hronika na profilu (4. 12. 2026, SPEC §5.2)
  - U GEDCOM-u datum ide ispred teksta i u `_FTA_DATE`. Proverava `DatedNotesTest`.
- [x] Raspored stabla u `core` (preci, potomci, peščani sat)
- [x] Prikaz stabla u Compose-u: zoom, pomeranje, kućna osoba
  - Dodir na osobu je postavlja u centar, dodir na centralnu otvara profil. Broj generacija 1–10.
- [x] Pretraga sa normalizacijom imena (ćirilica, latinica, dijakritici)
- [x] Prevodi: engleski, srpski (latinica), srpski (ćirilica)
  - Ćirilica se generiše iz latinice: `python3 tools/latin_to_cyrillic.py`. Jezik se bira u aplikaciji (Podešavanja), a na Androidu 13+ i u sistemskim podešavanjima.

**Gotovo kad:** stablo od 3 generacije može da se napravi, prikaže i pretražuje bez interneta.

✅ Proverava `PhaseOneFlowTest` (UI test kroz pravu aplikaciju). Aplikacija nema dozvolu za internet, pa offline rad važi po konstrukciji.

## Faza 2: Uvoz i izvoz podataka

- [x] Format `.fta.zip` (manifest, tree.json, media) za uvoz i izvoz (SPEC §8.2)
  - Fotografije se pri uvozu proveravaju po sha256.
- [x] GEDCOM 5.5.1 uvoz: zaglavlje `CHAR`, izbor Windows-1250/1251, čuvanje nepoznatih tagova
  - Kodiranja: UTF-8, UTF-16, ANSEL, Windows-1250/1251/1252, CP437, Mac Roman. Kad `CHAR` fali ili ne odgovara bajtovima, korisnik bira, a dijalog prikazuje imena u obe verzije.
  - Nepoznato se čuva uz zapis kome pripada (`GedcomData`), a celi nepoznati zapisi (izvori, repozitorijumi) u `gedcomRecords`.
- [x] GEDCOM 5.5.1 izvoz: UTF-8, tag `_FTA_ID`
  - `_FTA_ID` ide i na događaje, mesta, beleške i veze dete–porodica, pa ponovni uvoz daje isto stablo.
- [x] GEDCOM 7.0 uvoz (i GEDZIP sa fotografijama)
- [x] CSV izvoz (UTF-8 sa BOM za Excel, zaštita od formula)
- [~] `spec/fixtures/`: GEDCOM fajlovi iz MyHeritage, Ancestry, FamilySearch i Gramps, i test uvoz → izvoz → uvoz bez gubitaka
  - ✅ Test postoji i prolazi za 9 fajlova, ali to su **imitacije** dijalekata (vidi `spec/fixtures/README.md`).
  - [ ] Dodati prave izvoze iz tih programa.

**Gotovo kad:** GEDCOM iz MyHeritage-a se uveze, i posle izvoza i ponovnog uvoza stablo je identično.

✅ Proveravaju `GedcomFixturesTest` (core) i `ImportExportTest` (kroz aplikaciju na uređaju), za imitaciju MyHeritage fajla. Konačna potvrda je pravi MyHeritage izvoz.

## Faza 3: Vizuelni izvoz

- [x] Dijalog za izbor opsega: celo stablo, preci, potomci, N generacija, grana
  - Grana = očeva ili majčina loza osobe u centru prikaza. Celo stablo = stabla potomaka od svih najstarijih predaka, složena u redove.
- [x] SVG izvoz (iz `core` rasporeda)
- [x] PDF poster: jedna velika stranica, ili A4/A3 listovi sa oznakama za lepljenje
  - Jedna strana najviše 14 400 pt (oko 5 m), veće stablo se smanjuje. Listovi su 1:1, preklapaju se 1 cm, prazni se preskaču, a prva strana je mapa sklapanja.
- [x] PDF "porodična knjiga" (tekstualni izveštaj)
- [x] PNG izvoz sa limitom od oko 8192 px i crtanjem u delovima
  - Sopstveni PNG enkoder upisuje traku po traku. Kad je stablo preveliko za oštru sliku, aplikacija predlaže PDF ili SVG.
- [x] Opcija "sakrij žive osobe" (SPEC §8.4), za sve formate, i podatke i prikaze
- [x] Raspored potomaka zbijen po konturama (Reingold–Tilford): celo stablo od 600 osoba je 17% uže
- [ ] Početi sa skupljanjem testera za fazu 5 (potrebno ≥12)

**Gotovo kad:** stablo od 500+ osoba se izveze u PDF bez pada aplikacije i odštampa se čitko.

✅ `VisualExportTest` na uređaju, stablo od 600 osoba: A4 poster (138 listova, nazivi 13 pt, bez praznih listova) 0,3 s; jedna strana u razmeri 0,6 (nazivi ~8 pt) 0,1 s; porodična knjiga 77 strana; PNG i SVG. Pravu štampu treba proveriti ručno.

## Faza 4: Google Drive sync

- [ ] Google Cloud projekat, OAuth consent screen, scope `drive.file`
- [ ] Prijava: Credential Manager + `AuthorizationClient`
- [ ] `SyncProvider` interfejs i `DriveSyncProvider`
- [ ] Three-way merge sa bazom (poslednje sinhronizovano stanje) u `core`
- [ ] Sync u pozadini (WorkManager) i dugme "Sinhronizuj"
- [ ] Upload i download fotografija (`media/<sha256>`)
- [ ] Prikaz statusa sync-a i grešaka

**Gotovo kad:** izmena na jednom telefonu se pojavi na drugom telefonu istog korisnika, i ne izgubi se nijedna izmena kad se oba menjaju offline.

## Faza 5: Objava na Google Play-u

- [x] Jednostavan sajt sa politikom privatnosti (`/privacy`) na besplatnoj adresi (Cloudflare Pages `*.pages.dev` ili GitHub Pages)
  - Sajt je u `web/` (EN + SR), zasebnom git repo-u kao kod Saldo-a, na https://familytreeatlas.pages.dev, sa objavom na svaki `git push`.
- [ ] OAuth u režimu "Testing" za zatvoreno testiranje (bez potvrde domena); potvrda brenda i domena tek sa pravim domenom
  - Nije potrebno dok nema Drive sync-a (faza 4).
- [x] Data safety formular (SPEC §14, pitanje 2)
  - Odgovor: ne prikupljamo i ne delimo podatke. Obrazloženje je u `store/PLAY.md`.
- [x] Ikonica, screenshot-ovi, opis (EN + SR), naslov "Family Tree Atlas: Genealogy"
  - Ikonica i grafike: `tools/make_icons.py`. Screenshot-ovi: `tools/store_screenshots.py`. Tekstovi: `store/listing/`.
- [x] Potpisivanje (Play App Signing) i release build sa R8
  - Upload ključ je van git-a (`keystore.properties`). Release je proveren smoke testom na emulatoru (adb + uiautomator).
- [x] Kod na GitHub-u (`ruperstilcki/familytreeatlas-android`), potpisan AAB na svaki push na `main`
- [x] Slanje na Play iz GitHub-a: svaki push koji menja aplikaciju ide na Closed testing – Alpha (`PLAY_TRACK=alpha`, `store/PLAY.md`, korak 8)
- [x] Android rezervna kopija: stabla i podešavanja idu na korisnikov Google nalog, a fotografije ne (limit od 25 MB)
- [x] Samo jezici aplikacije u APK-u (`localeFilters`: en, sr, sr-Latn)
- [ ] Zatvoreno testiranje: ≥12 testera tokom 14 dana
  - Uputstvo za Play Console i poruka za testere: `store/PLAY.md`.
  - Faza 4 (Drive sync) radi se tokom testiranja.
- [ ] Produkcija

**Gotovo kad:** aplikacija je javno dostupna na Google Play-u.

## Faza 6: Spajanje stabala

- [x] Normalizacija imena i fonetsko poređenje u `core`
- [x] Bodovanje sličnosti i grupisanje kandidata po prezimenu i deceniji
- [x] Spajanje od sidra kroz graf
  - Posle svakog potvrđenog para, roditelji, supružnici i deca tog para dolaze prvi među predlozima. "Ista je kao…" na novoj osobi je ručno sidro.
- [x] Ekran za pregled parova: Spoji / Nisu ista osoba / Preskoči
  - "Kasnije" pomera predlog na kraj; neodlučene osobe se dodaju kao nove.
- [x] Rešavanje razlika: moje / njegovo / oba (`isAlternative`)
  - Podrazumevano: ono što fali kod mene uzima se od njih; precizniji datum iste godine nudi se njihov; inače moje.
- [x] Mapa identiteta, `mergedFrom`, pamćenje odluka "nisu ista osoba"
  - Pamti se i GEDCOM `_UID`, pa i fajl iz MyHeritage-a ili Gramps-a poslat ponovo ne pravi duplikate.
- [x] Provere konzistentnosti (dva oca, ciklus, nemogući datumi)
- [x] Automatski backup pre spajanja i poništavanje jednim dugmetom (meni stabla, poslednje spajanje)
- [x] "Pošalji stablo" (share sheet) i otvaranje `.fta.zip`/`.ged` priloga direktno na ekranu za spajanje
- [x] Scenariji u `spec/fixtures/merge/` (ulaz A + ulaz B, pa očekivani rezultat)
  - `independent/`: dva nezavisna stabla (26 i 32 osobe, 20 zajedničkih), tačni odgovori su u `_TEST_SAME`.
- [ ] Pravo trostrano spajanje prema zajedničkom ranijem stanju (baza) — sa sync-om u fazi 4. Do tada se kod istog zapisa sa različitim podacima pita korisnik.

**Gotovo kad:** dva nezavisno napravljena stabla sa 20 zajedničkih osoba se spoje bez duplikata, a drugo slanje istog stabla uveze samo novosti.

✅ `MergeScenarioTest` (core): 20/20 pronađeno, nijedan pogrešan predlog, bez duplikata; drugo slanje iz aplikacije doda samo 3 nove osobe bez ijednog pitanja; isti fajl iz drugog programa poslat ponovo ne menja ništa. `MergeFlowTest` (na uređaju): prijem fajla kao iz Vibera, spajanje kroz ekran, poništavanje.

## Faza 7: Web PWA

- [ ] React + TypeScript + Vite projekat u `web/`
- [ ] Integracija `core` modula (Kotlin/JS)
- [ ] IndexedDB (Dexie), service worker, instalacija kao aplikacija
- [ ] Iste funkcije kao Android: stablo, profil, pretraga, uvoz i izvoz, spajanje
- [ ] Google Identity Services i Drive sync
- [ ] Hosting na besplatnoj adresi, a na `familytreeatlas.app` čim se domen kupi (pre nego što web dobije korisnike: lokalni podaci u browseru vezani su za adresu)

**Gotovo kad:** isto stablo se uređuje na telefonu i u browseru, i sinhronizuje se preko Drive-a.

## Faza 8: Deljeno stablo bez servera (Drive)

- [ ] **Prvo prototip:** dozvola za deljeni fajl sa `drive.file` na Androidu i na webu (SPEC §10, rizik 1). Ako ne radi, ova faza se zamenjuje fazom 10.
- [ ] "Podeli sa…" + mejl (`permissions.create`, uloga čitalac ili urednik)
- [ ] Otvaranje stabla koje je neko podelio sa mnom
- [ ] Fajl promena po korisniku (`changes/<korisnik>.json`) i spajanje tuđih promena
- [ ] Prikaz ko je šta menjao (`contributor`)

**Gotovo kad:** dva korisnika sa različitim Google nalozima uređuju isto stablo, i izmene stižu jednom drugom bez slanja fajlova.

## Faza 9: Donacije

- [ ] Google Play Billing: jednokratni "tip" proizvodi
- [ ] Ko-fi / GitHub Sponsors na webu
- [ ] Ekran "Podrži projekat"

## Faza 10: Atlas Cloud (server) — kasnije

> **TODO za kasnije verzije.** Prve verzije dele stablo samo fajlovima. Kreće tek kad je aplikacija istestirana i kad donacije ili broj korisnika to opravdaju.

- [ ] Supabase projekat u EU (Frankfurt) i DPA
- [ ] Šema: `trees`, `tree_members`, `invites`, `records`, i Row Level Security
- [ ] Opciona prijava (Google ili link na mejl)
- [ ] Pozivnice na bilo koji mejl i uloge (vlasnik, urednik, čitalac)
- [ ] `CloudSyncProvider` i sync skoro u realnom vremenu
- [ ] Umanjeni prikazi fotografija na serveru
- [ ] "Obriši nalog i sve podatke"
- [ ] Ažurirana politika privatnosti i Data safety

## Faza 11: Dalje

- [ ] GEDCOM 7.0 izvoz i GEDZIP
- [ ] Izvori (`Source`) i citati
- [ ] Tabela nadimaka za poređenje imena (Jovan = Jova = Joca, Milica = Mica)
- [ ] Lepeza predaka (fan chart)
- [ ] Zaključavanje aplikacije biometrijom
- [x] Veza između osoba: čipovi i šema putanje (4. 12. 2026, SPEC §6)
  - Osobe se biraju pretragom, dugim pritiskom u stablu ili sa profila. Proverava `ConnectionTest`.

## Kasnije (TODO)

Odloženo dok se aplikacija ne istestira (odluka 28. 11. 2026):

- [ ] **Domen.** Kupiti `familytreeatlas.app` (opciono i `.com`) za par meseci, posle testiranja. Oba su bila slobodna 28. 11. 2026, ali do kupovine neko može da ih zauzme.
  - Do tada: besplatna adresa za sajt i politiku privatnosti.
  - Pri prelasku: novi URL politike privatnosti u Play Console-u, OAuth consent screen i potvrda u Search Console-u, adresa weba (stara ostaje kao preusmerenje).
  - Paket `app.familytreeatlas` se ne menja: ne zavisi od domena.
- [ ] **Deljenje preko servera** (Atlas Cloud, faza 10): pozivnice na bilo koji mejl, uloge, izmene skoro u realnom vremenu.
  - Do tada se stablo deli fajlovima: izvoz `.fta.zip`/`.ged` (radi već sada), pa "Pošalji stablo" i "Spoji sa mojim stablom" (faza 6).
- [ ] **Nazivi srodstva u vezi između osoba** (stric, ujak, sestričina, šurak…) umesto niza koraka.
- [ ] **Izvoz šeme veze** (PDF, PNG, SVG).
