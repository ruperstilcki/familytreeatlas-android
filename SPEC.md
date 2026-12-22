# Family Tree Atlas: specifikacija

> Verzija 0.1 · 28. 11. 2026 · usklađeno sa kodom 23. 12. 2026 · status: faze 1, 2, 3 i 6 urađene; Android 0.1.0 ide na Play (Closed testing – Alpha) sa GitHub-a; Drive sync (faza 4) i web aplikacija (faza 7) još nisu počeli
> Redosled rada je u [ROADMAP.md](ROADMAP.md).

---

## 1. Vizija

**Family Tree Atlas** je besplatna aplikacija za porodično stablo za Android i web (PWA, radi i na iPhone-u).

- Nema reklama, ne prati korisnike i radi bez interneta.
- Podaci pripadaju korisniku i stoje na njegovom telefonu i na njegovom Google Drive-u.
- Stablo se lako prenosi iz i u druge programe (GEDCOM).
- Dva korisnika mogu da spoje svoja stabla, slično kao `git merge`.

## 2. Principi

1. **Lokalni podaci su glavni (local-first).** Lokalna baza je izvor istine, a aplikacija radi potpuno offline.
2. **Nalog nije potreban.** Google prijava se traži samo kad korisnik uključi sync. Nalog na našem serveru se pravi samo za opcionu varijantu "Atlas Cloud".
3. **Podaci pripadaju korisniku.** Čuvaju se na njegovom Drive-u, u njegovoj kvoti. Cela aplikacija radi bez našeg servera.
4. **Otvoreni formati.** GEDCOM i dokumentovan JSON. Korisnik nikad nije zaključan u aplikaciji.
5. **Bez reklama i praćenja.** Nema analitike ni SDK-ova za praćenje. Za padove aplikacije dovoljni su Android vitals iz Play Console-a.
6. **Ništa se ne briše tiho.** Kod sync-a i spajanja korisnik uvek vidi šta se menja, a svako spajanje može da se poništi.

## 3. Identitet

| Šta | Vrednost |
|---|---|
| Ime aplikacije | Family Tree Atlas |
| Naslov na Google Play-u | Family Tree Atlas: Genealogy (28/30 znakova) |
| Paket (applicationId) | `app.familytreeatlas` (ne može da se menja posle prve objave) |
| Adresa (za sada) | Besplatna: `familytreeatlas.pages.dev` (Cloudflare Pages), za sajt i politiku privatnosti |
| Domeni (kasnije) | `familytreeatlas.app` (glavni), `familytreeatlas.com` (opciono): kupuju se posle testiranja aplikacije |
| Web aplikacija | na besplatnoj adresi, kasnije `https://familytreeatlas.app` |

**Domen može da se promeni i posle objave.** Paket (`applicationId`) ne zavisi od domena i ostaje isti. Pri prelasku se menjaju:
- URL politike privatnosti u Play Console-u (menja se bilo kad);
- OAuth podešavanja (domen na consent screen-u i potvrda u Search Console-u);
- adresa web aplikacije.

Web treba preseliti pre nego što dobije korisnike, jer su lokalni podaci u browseru vezani za adresu sajta. Stara besplatna adresa može da ostane kao preusmerenje na novu.
⚠️ Dok se ne kupi, neko drugi može da zauzme `familytreeatlas.app` (oba domena slobodna 28. 11. 2026).

## 4. Platforme i arhitektura

```
┌──────────── Android ────────────┐      ┌────────── Web (PWA) ──────────┐
│ Jetpack Compose (UI)            │      │ React + TypeScript (UI)       │
│ Room (lokalna baza)             │      │ IndexedDB / Dexie (lokalna)   │
│ WorkManager (sync u pozadini)   │      │ Service worker (offline)      │
└───────────────┬─────────────────┘      └───────────────┬───────────────┘
                │                                        │
                └──────────►  core (Kotlin Multiplatform) ◄┘
                    model · GEDCOM · raspored stabla · SVG ·
                    sync merge · spajanje stabala · provere
                                   │
                              SyncProvider
                 ┌─────────────────┴──────────────────┐
         DriveSyncProvider                    CloudSyncProvider (kasnije)
         Google Drive korisnika               Atlas Cloud (Supabase, EU)
```

### 4.1 Tehnologije

- **Android**:
  - Kotlin i Jetpack Compose, Room, WorkManager.
  - Credential Manager za "Sign in with Google" i `AuthorizationClient` za Drive dozvolu.
  - minSdk 24, targetSdk 37.
  - Za sada (pre faze 4) aplikacija nema WorkManager, prijavu ni dozvolu za internet; to stiže sa Drive sync-om.
- **Web** (faza 7; za sada je u `web/` samo statični sajt sa politikom privatnosti):
  - React, TypeScript i Vite.
  - IndexedDB preko Dexie-ja, i service worker za offline rad i instalaciju.
  - Google Identity Services i Drive REST API.
  - Hosting na Cloudflare Pages, sa objavom na svaki `git push` repo-a `web/`.
- **`core`**: Kotlin Multiplatform modul sa metama **Android** i **JS** (`@JsExport` za React). Sadrži samo logiku, bez UI-ja:
  - model podataka i validaciju;
  - GEDCOM parser i pisač;
  - `.fta.zip` format;
  - **raspored stabla** (koordinate čvorova), da su prikaz i izvoz isti na obe platforme;
  - SVG izvoz (čist tekst);
  - sync merge i spajanje stabala;
  - normalizaciju imena i provere konzistentnosti.

  Razlog: spajanje stabala je najsloženija logika u aplikaciji i ne pišemo je dva puta.

### 4.2 Struktura repozitorijuma

Dva git repo-a, kao kod Saldo-a. Oba su na GitHub-u: Android repo je `ruperstilcki/familytreeatlas-android` (javan, od 3. 12. 2026; iz njega GitHub Actions šalje aplikaciju na Play), a `web/` je `ruperstilcki/familytreeatlas`.

```
FamilyTreeAtlas/        git → GitHub ruperstilcki/familytreeatlas-android
  app/                  Android aplikacija
  core/                 zajednička logika (KMP)
  spec/schema/          JSON Schema za .fta format
  spec/fixtures/        zajednički test fajlovi: GEDCOM, JSON, scenariji spajanja
  store/  tools/        Play materijal, skripte
  SPEC.md  ROADMAP.md
  web/                  poseban git repo → GitHub → Cloudflare Pages (u root-u je u .gitignore)
    public/             sajt i politika privatnosti; u fazi 7 i React PWA
  .github/workflows/    play.yml (testovi, AAB, slanje na Play)
```

- **`core` na webu:** Gradle prevodi `core` u JavaScript sa TypeScript tipovima. Rezultat se kopira u `web/` i commit-uje tamo, pa Cloudflare gradi samo `npm run build`, bez Jave i Gradle-a.

## 5. Model podataka

### 5.1 Polja koja ima svaki zapis

| Polje | Opis |
|---|---|
| `id` | UUID v4, globalno jedinstven, nikad se ne menja |
| `createdAt`, `updatedAt` | ISO 8601, UTC, uvek u obliku `2026-11-28T10:15:00.000Z` (tačno milisekunde). Sve oznake su iste dužine, pa poređenje stringova daje isti redosled kao poređenje vremena. Na tome se oslanja sync. |
| `deleted` | tombstone: obrisan zapis ostaje kao oznaka, da bi se brisanje prenelo sync-om |
| `contributor` | ko je uneo ili poslednji menjao zapis (lokalni ID korisnika). Ime za prikaz je u listi `contributors` u `tree.json`. |
| `mergedFrom` | lista UUID-ova zapisa koji su spojeni u ovaj |

### 5.2 Entiteti

Model prati GEDCOM (osoba, porodica, deca u porodici), da uvoz i izvoz budu bez gubitaka.

- **Person**: `givenNames`, `surname`, `birthSurname` (devojačko), `nickname`, `sex` (M / F / X / U), `living` (`null` = automatski po pravilu ispod, `true`/`false` = ručno), `graveHidden` (korisnik je isključio lokaciju groba, vidi ispod), `primaryPhotoId`.
- **Family**: `partner1Id`, `partner2Id` (oba opciona, pa može i samohrani roditelj), `type` (brak, vanbračna zajednica, veridba, nepoznato).
- **FamilyChild**: `familyId`, `childId`, `pedigree` (biološko, usvojeno, pastorče, hranjenik, nepoznato).
- **Event**: `ownerId` (osoba ili porodica), `type`, `date`, `placeId`, `description`, `isAlternative`. Tipovi su rođenje, krštenje, smrt, sahrana, venčanje, razvod, zanimanje, prebivalište i prilagođen tip (naziv mu je u `customType`). Venčanje i razvod pripadaju porodici, prilagođen tip osobi ili porodici, a ostali osobi. `isAlternative` služi za čuvanje oba podatka posle spajanja.
- **GenDate**: genealoški datum.
  - `qualifier`: tačno, oko (ABT), procenjeno (EST), izračunato (CAL), pre (BEF), posle (AFT), između (BET…AND) ili od-do (FROM…TO).
  - `year`, `month` i `day` mogu biti prazni. Za BET…AND i FROM…TO drugi datum je u `endYear`, `endMonth` i `endDay`.
  - `calendar`: gregorijanski ili julijanski. Crkvene knjige u Srbiji su do 1919. vođene po julijanskom kalendaru.
  - Kalendar se bira u Podešavanjima (Datumi → Julijanski kalendar). Podrazumevano je gregorijanski. Svi datumi se prikazuju i unose u izabranom kalendaru:
    - Pun datum zapisan u drugom kalendaru se preračunava (6. 5. 1912. po julijanskom je 19. 5. 1912. po gregorijanskom). Godina, ili mesec i godina, ostaju isti, jer ne mogu tačno da se preračunaju.
    - Kad je uključen julijanski kalendar, ispod svakog datuma piše "po julijanskom kalendaru". Gde to ne može (CSV zaglavlja, podnaslov grafikona), oznaka ide u zagradu iza teksta. Godine u kućicama stabla i u spiskovima nemaju oznaku.
    - Otkucan datum se čita u izabranom kalendaru i tako se čuva. Datum koji korisnik nije menjao ostaje kakav je bio (svoj kalendar i originalni tekst).
    - Podešavanje ne menja stablo. Isti dan zapisan u različitim kalendarima pri spajanju nije razlika.
  - Uvek se čuva i originalni tekst (`text`). Datum koji ne može da se razume ima samo tekst.
- **Place**: `name` (mesto), `municipality`, `district`, `country`, opciono `lat`/`lng`, istorijski nazivi (`historicalNames`).
- **Media**: `fileName`, `mimeType`, `sha256`, `width`/`height`, `caption`, oznake osoba.
- **Note**: tekst vezan za bilo koji zapis, sa opcionim datumom (`date`).
- **Association** (kumstvo, GEDCOM `ASSO`): `ownerId`, `associateId` (kum) i `role` (kršteni ili venčani kum). Za krštenog kuma `ownerId` je kumče (osoba), a za venčanog kuma par (porodica).
- **Source** (kasnije): izvor podatka (matična knjiga, popis, usmeno...).

**Pravilo za "živu osobu":** osoba je živa ako nema događaj smrti i rođena je pre manje od 100 godina, ili joj je datum rođenja nepoznat a nema drugih podataka. Korisnik može ručno da promeni oznaku.

- Smrt ili sahrana znači da osoba nije živa.
- Ako je datum rođenja nepoznat, ali postoje drugi događaji sa godinom, najraniji od njih je gornja granica za godinu rođenja (niko nema događaje pre rođenja). Primer: prebivalište 1900. znači da osoba nije živa.
- Nesiguran datum se čita kao najkasniji mogući ("posle 1900" ne dokazuje ništa, "između 1920. i 1930." se čita kao 1930). U nedoumici osoba se tretira kao živa, jer je bolje sakriti jednu osobu viška nego prikazati živu.

**Forma osobe:** status se bira čekboksom "Osoba je preminula". Čekboks se lako slučajno klikne, zato isključivanje nikad ništa ne briše, nego samo sakriva.

- Na početku čekboks pokazuje šta važi za osobu (po pravilu iznad ili po ručnoj oznaci). Za novu osobu je isključen.
- Kad je uključen, otvara se datum smrti. Mesto smrti se ne unosi; ako je već zapisano (npr. iz GEDCOM-a), ostaje.
- Preminula osoba bez datuma smrti dobija smrt bez datuma (GEDCOM `1 DEAT Y`), osim ako je već preminula po pravilu.
- Kad korisnik isključi čekboks, ništa se ne briše. Osoba dobija ručnu oznaku "živa", a smrt i sahrana (sa grobom) ostaju sačuvane, samo se ne prikazuju nigde u aplikaciji ni u izvozima za čitanje (CSV, PDF, slike). GEDCOM i `.fta.zip` ih zadržavaju, uz oznaku `_FTA_LIVING`.
- Kad se čekboks ponovo uključi, sačuvani datum smrti i grob se ponovo prikazuju.
- Ako se osobi označenoj kao živa doda događaj smrti ili sahrane, ručna oznaka se skida.
- Ručna oznaka `living` se upisuje samo kad se izbor ne slaže sa pravilom (npr. živa osoba rođena pre više od 100 godina).
- Ako korisnik ne dira čekboks kod žive osobe, odluku donosi pravilo. Primer: predak kome je upisana samo godina rođenja 1850.

**Braća i sestre** nisu poseban zapis. Vide se iz porodica, kao u GEDCOM-u:

- Brat i sestra su deca iste porodice. Ako osoba nema roditelje, pravi se porodica bez roditelja za oboje, pa roditelj dodat kasnije važi za oba deteta.
- Polubrat i polusestra po ocu su deca druge porodice istog oca (isto važi po majci). Novi polubrat ide u izabranu drugu porodicu tog roditelja (npr. drugi brak) ili u novu porodicu sa nepoznatom majkom.
- Ako zajednički roditelj nije unet, aplikacija ga doda bez imena, da veza bude zapisana. Ime se dopiše kasnije.
- Braća, sestre i kumovi se vide na profilu osobe. Stablo ih ne prikazuje oko osobe u centru, nego kao decu roditelja.

**Kumovi:**

- Kršteni kum je kum osobe, a venčani kum je kum para.
- Kum je osoba u stablu: nova, ili neko ko je već unet (kumstvo se često nasleđuje).
- Na profilu kuma piše i kome je kum (kumčad). Uklanjanje kumstva ne briše osobu, a brisanje osobe briše i njena kumstva.
- Opcija "sakrij žive osobe" izbacuje kumstvo ako je kum ili kumče živa osoba.

**Beleške:**

- Beleška može da ima datum, ali ne mora. Datum se unosi kao kod događaja: samo godina ("1937"), "oko 1937" ili tačan dan.
- Tako se beleže dešavanja koja nisu poseban događaj, npr. "1937 – napravio kuću" ili "1941 – preselio se u Beograd".
- Na profilu su beleške lista sa tačkama. Prvo idu beleške sa datumom, po datumu, a za njima ostale, redom kojim su unete.

**Lokacija groba** (opciono):

- Uključuje se u Podešavanjima (Osobe → Lokacija groba) za celu aplikaciju. Podrazumevano je isključena. Isključivanje samo sakriva grobove, a u stablu oni ostaju.
- Kad je uključena, preminula osoba u formi ima čekboks "Lokacija groba" (podrazumevano isključen). Uz njega se unose groblje i koordinate groba.
- Isključen čekboks kod osobe koja ima grob ne briše grob, nego ga sakriva (`graveHidden`). Kad se ponovo uključi, sačuvano groblje i koordinate se vraćaju. Grob se briše samo kad korisnik obriše naziv groblja.
- Sakriven grob (podešavanje isključeno ili `graveHidden`) znači da se mesto sahrane ne prikazuje nigde: ni na profilu, u listi događaja i dijalogu događaja, ni u CSV-u i porodičnoj knjizi. Datum sahrane se i dalje vidi. GEDCOM (`_FTA_GRAVE_HIDDEN`) i `.fta.zip` čuvaju sve. Pri spajanju stabala razlike se pokazuju u celosti, da ne bi izgledale kao iste.
- Groblje je mesto sahrane, a koordinate su `lat`/`lng` tog mesta (u GEDCOM-u `BURI` → `PLAC` → `MAP`). Mesto sa koordinatama pripada jednom grobu: ako isto mesto koristi i neki drugi događaj, grob dobija svoje mesto.
- Koordinate se kopiraju iz Google mapa. Prihvataju se decimalni stepeni (`44.8125, 20.4612`), oznake N/S/E/W, stepeni-minuti-sekunde i link koji sadrži koordinate. Kratak link (`maps.app.goo.gl`) ih ne sadrži, pa forma traži koordinate.
- Na profilu osobe piše "Grob: …", a dodir otvara Google mape. Koristi se običan link (bez Maps SDK-a i API ključa), pa aplikaciji ne treba dozvola za internet. Bez koordinata se u mapama traži naziv groblja.

### 5.3 Primer `tree.json`

Tačna šema je u `spec/schema/tree.schema.json`. Polja sa vrednošću `null` ili podrazumevanom vrednošću se ne upisuju. Nepoznata polja se pri čitanju preskaču, zato **svaka promena formata podiže `formatVersion`**: starija aplikacija tada odbije noviji fajl umesto da tiho izgubi podatke.

```json
{
  "formatVersion": 1,
  "tree": { "id": "b1e0…", "name": "Petrovići", "homePersonId": "3f2c…" },
  "contributors": [{ "id": "a7d1…", "displayName": "Ana" }],
  "persons": [{
    "id": "3f2c…", "createdAt": "2026-11-28T10:15:00.000Z", "updatedAt": "2026-11-28T10:15:00.000Z", "deleted": false,
    "givenNames": "Milan", "surname": "Petrović", "birthSurname": null,
    "sex": "M", "living": false, "contributor": "a7d1…"
  }],
  "families": [{ "id": "9c4e…", "partner1Id": "3f2c…", "partner2Id": "d8a0…", "type": "MARRIED" }],
  "familyChildren": [{ "id": "51bb…", "familyId": "9c4e…", "childId": "e2f3…", "pedigree": "BIRTH" }],
  "events": [{
    "id": "77aa…", "ownerId": "3f2c…", "type": "BIRTH", "placeId": "p001…",
    "date": { "qualifier": "ABOUT", "year": 1890, "calendar": "JULIAN", "text": "ABT @#DJULIAN@ 1890" }
  }],
  "places": [], "media": [], "notes": [], "associations": []
}
```

## 6. Funkcije v1

- Dodavanje, izmena i brisanje osoba, porodica i dece, uz brze akcije "dodaj roditelja / supružnika / dete / brata ili sestru / kuma".
- **Prikaz stabla** sa zoom-om i pomeranjem i "kućnom" osobom kao fokusom. Režimi su preci, potomci i peščani sat (oba smera).
- Profil osobe sa događajima, fotografijama i beleškama.
- **Pretraga** po imenu. Ćirilica, latinica i oblik bez dijakritika se tretiraju isto.
- **Veza između osoba.** Biraju se dve ili više osoba: pretragom, dugim pritiskom na osobu u stablu ili sa profila ("Veza sa…"). Odabrane osobe su čipovi. Umesto stabla se crta šema samo sa osobama na najkraćoj putanji između njih. Partner koji nije na putanji stoji zatamnjen pored para. Za dve osobe ispod čipova piše put, npr. "Marko › otac Petar › sestra Mara › ćerka Ana". Putanja ide preko roditelja, dece i partnera. Kumstvo se ne računa.
- Fotografije iz galerije ili kamere.
- Jezici interfejsa: engleski, srpski (latinica), srpski (ćirilica).

## 7. Sync (Google Drive)

- **Scope `drive.file`** spada u neosetljive (non-sensitive) scope-ove, pa ne traži skupu bezbednosnu proveru. Fajlovi su vidljivi u korisnikovom Drive-u i mogu da se dele. Skriveni `appDataFolder` ne može da se deli, zato ga ne koristimo.
- **Raspored fajlova na Drive-u:**
  ```
  Family Tree Atlas/
    <naziv stabla>/
      tree.fta.json
      media/<sha256>.jpg|png
      changes/<korisnik>.json     (samo za deljena stabla, faza 8)
  ```
- **Algoritam:** three-way merge. Baza je poslednje sinhronizovano stanje, sačuvano lokalno.
  1. Preuzmi udaljenu verziju, ako se promenila (`headRevisionId`).
  2. Spoji je sa lokalnom verzijom, polje po polje, prema bazi.
  3. Ako su na dva uređaja istog korisnika promenjena ista polja, pobeđuje noviji `updatedAt`, bez pitanja.
  4. Otpremi rezultat. Ako se udaljeni fajl u međuvremenu promenio, ponovi od koraka 1.
  5. Sačuvaj novu bazu.
- **Kada se pokreće:** pri pokretanju aplikacije, posle izmena (sa malim kašnjenjem), periodično preko WorkManager-a i na dugme "Sinhronizuj".
- **Tokeni** ostaju samo na uređaju, jer nema našeg servera.
- Interfejs `SyncProvider` ima dve implementacije: `DriveSyncProvider` i kasnije `CloudSyncProvider`.

## 8. Uvoz i izvoz

| Format | Uvoz | Izvoz | Namena |
|---|---|---|---|
| **GEDCOM 5.5.1** (.ged) | ✅ | ✅ podrazumevano | Razmena sa MyHeritage, Ancestry, FamilySearch, Gramps |
| **GEDCOM 7.0** (.ged / GEDZIP) | ✅ | kasnije | Noviji standard, GEDZIP pakuje i slike |
| **Family Tree Atlas** (.fta.zip) | ✅ | ✅ | Potpun backup bez gubitaka, isti format kao sync |
| **CSV** | — | ✅ | Tabela osoba za Excel |
| **PDF** (vektor) | — | ✅ | Štampa: poster ili "porodična knjiga" |
| **SVG** (vektor) | — | ✅ | Neograničen zoom, otvara se u browseru |
| **PNG** | — | ✅ uz limit veličine | Brzo deljenje na Viber/WhatsApp-u |
| JPG | — | ❌ | Lošiji od PNG-a za tekst i linije |
| Uvoz iz PNG/JPG/PDF | ❌ | — | Slika nije struktuiran podatak, pa uvoz ne bi bio pouzdan |

### 8.1 GEDCOM

- **Kodiranje pri uvozu**: čita se zaglavlje `CHAR` (UTF-8, UNICODE, ANSEL, ASCII/ANSI). Ako zaglavlje fali ili je pogrešno, korisnik bira između Windows-1250 (latinica) i Windows-1251 (ćirilica).
- Izvoz je uvek UTF-8.
- **Sopstveni tag `_FTA_ID`** čuva naš UUID. Kad se uveze fajl koji je izvezen iz Family Tree Atlas-a, osobe zadržavaju ID, pa spajanje ide brzim putem "zajedničko poreklo" (poglavlje 9).
- Nepoznati tagovi se čuvaju i vraćaju pri izvozu, da se podaci iz drugih programa ne izgube.
  - Uz svaki zapis se čuva `gedcom`: originalni `@xref@`, originalni tag kad se više tagova slika u jedan (`CHR`/`BAPM`), originalni tekst imena i mesta, i nepoznate podstrukture sa putanjom (`under`, npr. `NAME`, `PLAC`).
  - Celi nepoznati zapisi (`SOUR`, `REPO`, `SUBM`…) se čuvaju kao tekst u `gedcomRecords`.
  - Pri izvozu se originalni tekst koristi dok god znači isto što i podaci; ako je korisnik nešto promenio, piše se novo.
- Naši tagovi: `_FTA_ID` (na svim zapisima, događajima, mestima, beleškama i vezama), `_FTA_TREE` (ID i naziv stabla, kućna osoba), `_FTA_TYPE` (vrsta zajednice), `_FTA_PEDI` (pastorče i nepoznato, kojih nema u 5.5.1), `_FTA_LIVING`, `_FTA_GRAVE_HIDDEN`, `_FTA_PHOTO`, `_FTA_ALT`, `_FTA_FILE`, `_FTA_DATE` (datum beleške).
- `HEAD` se uvek piše iznova, pa se njegovi podaci iz drugih programa ne prenose.
- **Datum beleške:** GEDCOM beleška nema datum. Zato se datum piše ispred teksta (`1 NOTE 1937: Napravio kuću`), da ga vide i drugi programi, i još jednom u `_FTA_DATE`. Pri uvozu se uz `_FTA_DATE` datum skida sa početka teksta.
- **Kumovi** su `ASSO` sa `RELA`:
  - Kršteni kum ide pod kumčetov `INDI`, a venčani kum pod `FAM` para. GEDCOM 7 dozvoljava `ASSO` pod `FAM`, a 5.5.1 samo pod `INDI`.
  - `RELA` je originalni tekst iz uvezenog fajla ("Kuma"), a inače `Godfather`, `Godmother`, `Godparent` ili `Witness`.
  - Pri uvozu se kum prepoznaje po `RELA` (kum, kuma, kršteni, venčani, godfather, witness…, i ćirilicom) i po GEDCOM 7 `ROLE` (`GODP`, `WITN`), i kad je naveden pod krštenjem ili venčanjem. Ostale veze (npr. `RELA Friend`) se čuvaju kao nepoznati podaci.

### 8.2 Format `.fta.zip`

```
manifest.json    formatVersion, appVersion, exportedAt, treeId, contributor
tree.json        svi zapisi (poglavlje 5.3)
media/           fotografije, imenovane po sha256
```

`formatVersion` je ceo broj. Novija aplikacija uvek čita starije verzije.

### 8.3 Veliko stablo (vizuelni izvoz)

- **Opseg izvoza**: celo stablo, preci osobe X, potomci osobe X, N generacija oko osobe X (oba smera) ili grana (očeva ili majčina loza osobe X).
- **PDF poster**: vektorski, pa se ne mutira pri uvećanju. Dve opcije su jedna velika stranica (do oko 5 × 5 m, za štampariju; veće stablo se smanjuje) ili podela na A4/A3 listove u punoj veličini, sa preklapanjem od 1 cm, oznakama za lepljenje i mapom sklapanja na prvoj strani. Prazni listovi se ne štampaju.
- **PDF "porodična knjiga"**: tekstualni izveštaj po generacijama i osobama. Veličina nije ograničena, samo ima više strana.
- **SVG**: generiše ga `core` iz istog rasporeda kao prikaz na ekranu.
- **PNG**: najviše oko 8192 px po dužoj strani, zbog memorije telefona i limita canvas-a u browseru. Iznad toga aplikacija nudi PDF ili SVG.
- Crta se u delovima (tile), da veliki izvoz ne sruši aplikaciju zbog memorije.

### 8.4 Privatnost pri izvozu

Opcija **"sakrij žive osobe"**: za žive osobe ostaje samo "Živa osoba", bez imena, datuma i mesta. Nudi se u svakom izvozu i pri slanju stabla drugome.

Fotografije osoba putuju samo u `.fta.zip` (i kasnije u GEDZIP). Običan GEDCOM 5.5.1 ima samo putanje do slika.

## 9. Spajanje stabala ("git merge" za porodicu)

Korisnik A i korisnik B svako naprave svoje stablo. B pošalje fajl (`.fta.zip` ili `.ged`), a A izabere **"Spoji sa mojim stablom"**. Sve se radi lokalno na uređaju.

### 9.1 Dva slučaja

- **Zajedničko poreklo**: iste osobe imaju isti UUID, na primer kad je B dobio fajl od A i dopunio ga. Tada je to three-way merge prema poslednjem zajedničkom stanju, zapis po zapis i polje po polje. Konflikt nastaje samo kad su oboje promenili isto polje, i **između različitih korisnika odluku uvek donosi korisnik**.
- **Nezavisna stabla**: ista osoba ima različit UUID u svakom stablu, pa aplikacija mora da prepozna duplikate (9.2).

### 9.2 Prepoznavanje duplikata

1. **Sidro.** Korisnik označi jedan par "ovo je ista osoba". Algoritam od sidra ide kroz graf i upoređuje rođake: roditelje sa roditeljima, supružnike sa supružnicima, decu sa decom. Ovo je glavni i najprecizniji put.
2. **Bodovanje sličnosti (0–100%).** Kriterijumi:
   - ime i prezime, normalizovani tako da su ćirilica, latinica i oblik bez dijakritika isto (Ђурић = Đurić = Djuric = Duric), uz fonetsko poređenje;
   - devojačko prezime;
   - godina rođenja i smrti (±2 godine, uz "oko");
   - mesto;
   - pol (mora da se poklapa, inače se par odbacuje);
   - **poklapanje rođaka** (najveća težina).

   Kandidati se prvo grupišu po normalizovanom prezimenu i deceniji rođenja, da se ne poredi svako sa svakim.
3. **Odluka je uvek korisnikova.** Parovi se prikazuju jedan pored drugog, sa procentom i istaknutim razlikama. Korisnik bira **Spoji**, **Nisu ista osoba** ili **Preskoči**. Ništa se ne spaja automatski.

### 9.3 Različiti podaci o istoj osobi

Za svako polje koje se razlikuje korisnik bira **moje**, **njegovo** ili **oba**. "Oba" znači da se drugi podatak čuva kao alternativni događaj (`isAlternative`) sa poreklom, npr. "rođen 1890 (prema A) / 1891 (prema B)".

### 9.4 Posle spajanja

- **Mapa identiteta.** Zadržava se jedan UUID, a drugi ide u `mergedFrom`. Pamti se veza "osoba Y kod B = osoba X kod mene" i odluke "nisu ista osoba". Kad B sledeći put pošalje novu verziju, poznate osobe su već povezane, pa se uvoze samo novosti.
- **Poreklo.** Novi zapisi zadržavaju `contributor` korisnika B.
- **Provere konzistentnosti** (lista upozorenja):
  - osoba sa dva oca ili dve majke (biološki);
  - dete rođeno pre roditelja, ili posle majčine smrti;
  - osoba koja je sama sebi predak (ciklus);
  - nemoguć raspon godina (npr. roditelj mlađi od 12 godina).
- **Poništavanje.** Pre spajanja se automatski pravi backup (`.fta.zip`), a ceo merge može da se vrati jednim dugmetom.
  - Čuva se kopija pred poslednje spajanje. Poništavanje ne briše zapise, nego dodatim zapisima stavlja tombstone, a promenjenim vraća stari sadržaj kao novu izmenu, da bi se i poništavanje prenelo sync-om.

### 9.5 Kako je urađeno (faza 6)

- **Automatski se povezuju:** isti ID (zajedničko poreklo), osobe povezane ranije (mapa identiteta u `tree.json`, `mergeMemory`) i isti GEDCOM `_UID`.
- **Zajedničko poreklo bez baze:** dok sync (faza 4) ne uvede poslednje zajedničko stanje, za isti zapis sa različitim podacima pita se korisnik, a podrazumevano se nudi novija verzija. Za događaje koji nisu rođenje, krštenje, smrt ili sahrana uzima se novija verzija bez pitanja. Brisanje iz tuđeg fajla se nikad ne prenosi samo; moje brisanje važi.
- **Novi zapisi** zadržavaju ID i autora iz fajla. GEDCOM ne nosi autora, pa zapisi iz njega ostaju bez autora (ne pripisuju se meni).
- **Porodice** se ne dupliraju: porodica sa istim partnerima je ista, a porodica sa jednim roditeljem je ista kao moja ako imaju zajedničko dete (prazno mesto partnera se popuni).
- **Mesta** se prepoznaju po imenu bez obzira na pismo i dijakritike, fotografije po sha256.
- **Kumstva** se prenose kad su u mom stablu i kum i kumče (ili par). Isto kumstvo se ne duplira.
- **Beleške** se ne dupliraju: ista beleška ima isti tekst i isti datum. Isti tekst sa drugim datumom je nova beleška.

## 10. Povezivanje sa drugim korisnicima

### Varijanta A: bez servera (besplatno, podrazumevano)

1. **"Pošalji stablo" jednim dodirom.** Otvara se Android share sheet (Viber, WhatsApp, mejl, Quick Share). Aplikacija je registrovana za `.fta.zip` i `.ged`, pa kad primalac dodirne prilog, otvara se odmah ekran "Spoji sa mojim stablom".
2. **"Podeli sa…" + mejl, preko Google Drive-a.**
   - Aplikacija podeli folder stabla (`permissions.create`, uloga čitalac ili urednik), a mejl pozivnicu šalje Google.
   - Primalac jednom otvori deljeno stablo u aplikaciji, i od tada se sinhronizuje automatski.
   - Svaki korisnik piše **samo svoj fajl promena** (`changes/<korisnik>.json`), a čita i spaja tuđe. Tako se niko nikome ne prepisuje.
   - Uslov: oba korisnika imaju Google nalog.
   - ⚠️ **Rizik, proverava se prototipom pre implementacije (faza 8):** sa `drive.file` scope-om aplikacija primaoca mora jednom da dobije dozvolu za deljeni fajl. Na webu to radi Google Picker, ali on nema nativnu Android verziju. Treba proveriti i da li se dozvola data na webu prenosi na Android aplikaciju istog Cloud projekta.

### Varijanta B: sa serverom ("Atlas Cloud", kasnije)

> **Nije u prvim verzijama.** Dok se aplikacija ne istestira, stablo se deli samo fajlovima (varijanta A). Ovo je TODO za kasnije verzije (ROADMAP, faza 10 i „Kasnije“).

- **Supabase** (Postgres, Auth, Row Level Security), region EU (Frankfurt). Otvorenog je koda, pa može da se hostuje i samostalno.
- **Tok rada:** prijava (Google ili link na mejl), zatim "Pozovi" i unos **bilo kog** mejla. Pozvani dobija link i posle prijave vidi stablo.
- **Uloge:** vlasnik, urednik, čitalac. Sync promena ide skoro u realnom vremenu.
- Lokalna baza ostaje glavna, pa aplikacija radi i offline. Server čuva zapise (`trees`, `tree_members`, `invites`, `records` sa `updatedAt`/`deleted`/`author`), a spajanje radi isti `core` engine.
- **Fotografije:** na serveru su samo umanjeni prikazi, a originali ostaju na Drive-u.
- **Trošak:** na početku besplatan nivo, kasnije Pro oko 25 $ mesečno.
- **GDPR obaveze:** postajemo obrađivač ličnih podataka. Potrebni su:
  - ugovor o obradi podataka (DPA) sa Supabase-om;
  - dugme "Obriši nalog i sve podatke";
  - dopunjena politika privatnosti;
  - ažuriran Data safety formular.

**Svesno se ne radi** (ni u jednoj varijanti): javno automatsko upoređivanje sa stablima nepoznatih ljudi (kao MyHeritage Smart Matches), zbog privatnosti.

## 11. Privatnost, bezbednost i pravno

- **Politika privatnosti** na adresi sajta (`/privacy`): za sada na besplatnoj adresi, kasnije `https://familytreeatlas.app/privacy`. Obavezna je za Play i za Google OAuth.
- **Data safety:** u varijanti A podaci idu samo na uređaj i na korisnikov Drive, pa je odgovor "ne prikupljamo i ne delimo podatke". Provereno u Google-ovim pravilima (obrazloženje u `store/PLAY.md`): aplikacija nema dozvolu za internet; izvoz i slanje pokreće korisnik; Android rezervnu kopiju na korisnikov Google nalog vodi sistem. Drive sync (faza 4) traži ponovni pregled formulara, a varijanta B menja odgovor.
- **Android rezervna kopija:** stabla i podešavanja da, fotografije i kopije pre spajanja ne (iznad 25 MB Android prestaje da pravi kopiju). Prelazak na novi telefon prenosi sve.
- **Google OAuth:** consent screen sa imenom i logom aplikacije. U režimu "Testing" (do 100 test korisnika) potvrda domena nije potrebna. Za javnu objavu sa Drive sync-om domen sa politikom privatnosti mora da bude potvrđen u Search Console-u. `drive.file` ne traži bezbednosnu proveru (CASA).
- **Žive osobe:** opcija "sakrij žive osobe" pri izvozu i deljenju (8.4).
- **Bez naloga i bez servera** u osnovnoj varijanti: nema baze sa ličnim podacima koja bi mogla da procuri.

## 12. Monetizacija

- Aplikacija je besplatna, bez reklama. Na Play Console-u se označava "Contains ads: No".
- **Donacije (kasnije):**
  - Android: Google Play Billing, jednokratni "tip" proizvodi (npr. 2 €, 5 €, 10 €). Spoljni linkovi za plaćanje u Android aplikaciji podležu strogim pravilima Play-a.
  - Web: Ko-fi, Buy Me a Coffee ili GitHub Sponsors.

## 13. Van opsega (non-goals)

DNK analiza, pretraga arhiva i matičnih knjiga, AI funkcije, nativna iOS aplikacija (iPhone dobija PWA), uvoz stabla iz slike ili PDF-a.

## 14. Otvorena pitanja i rizici

| # | Pitanje / rizik | Kada se rešava |
|---|---|---|
| 1 | Dozvola za deljeni fajl sa `drive.file` na Androidu (Picker) | Faza 8, prototip |
| 2 | ~~Kako se klasifikuje Data safety kad podaci idu na korisnikov Drive~~ Rešeno: ne prikupljamo (§11); ponovo proveriti sa Drive sync-om | Faza 5 ✅, faza 4 |
| 3 | Kotlin/JS: veličina bundle-a i rad sa React-om | Faza 1 (rani prototip), faza 7 |
| 4 | Limiti i cena Supabase-a u trenutku uvođenja servera | Faza 10 |
| 5 | Žig "Family Tree Atlas" (EUIPO / TMview / USPTO) | Faza 0 |
| 6 | Zatvoreno testiranje na Play-u traži ≥12 testera tokom 14 dana (novi lični nalozi) | Testere skupljati od faze 3 |

## 15. Dnevnik odluka

| Datum | Odluka | Razlog |
|---|---|---|
| 2026-11-28 | Ime **Family Tree Atlas**, paket `app.familytreeatlas` | Slobodno na Play-u i App Store-u, slobodni su `.app` i `.com`. Odbačena su: Rootline (postoji "Rootline: Family Tree Maker" na Play-u, rootline.app je sajt za porodično stablo), Family Tree Keeper (isto ime i ideja na iOS-u), Stemma, Kinlore, Family Root(s), FamRoot (zauzeti). |
| 2026-11-28 | Kotlin, ne Java | Zvanična preporuka Google-a, Compose radi samo sa Kotlinom |
| 2026-11-28 | Android (Compose) + zaseban web (React PWA) + zajednički `core` (KMP) | Zreli alati na obe strane, a logika (GEDCOM, merge) se piše jednom |
| 2026-11-28 | Drive scope `drive.file` umesto `appDataFolder` | Omogućava deljenje stabla sa drugim korisnicima |
| 2026-11-28 | GEDCOM 5.5.1 kao podrazumevani izvoz | Najšira podrška u drugim programima |
| 2026-11-28 | Vizuelni izvoz: PDF/SVG/PNG, bez JPG-a i bez uvoza iz slika | Vektor rešava problem velikog stabla, a slika nije struktuiran podatak |
| 2026-11-28 | Dve varijante saradnje: bez servera (A) i Atlas Cloud (B, opciono) | A je besplatan i privatan, B nudi pozivnice i rad u realnom vremenu kad se to isplati |
| 2026-11-28 | Room čuva svaki zapis kao red sa JSON-om iz `tree.json`, a ne tabelu po entitetu | Nova polja u modelu ne traže migraciju baze; sync i spajanje ionako rade zapis po zapis |
| 2026-11-28 | Izmene stabla (`TreeEditor`), raspored, pretraga i parser datuma su u `core` | Web dobija isto ponašanje bez ponovnog pisanja |
| 2026-11-28 | Jezik se bira i u aplikaciji, ne samo u sistemu | Na Androidu 7–12 nema sistemskog izbora po aplikaciji, a izbor latinica/ćirilica je bitan |
| 2026-11-28 | Unos datuma prihvata slobodan tekst (srpski, engleski, GEDCOM) i pokazuje kako je shvaćen | Brže od biranja iz kalendara, a za genealogiju su česti delimični i približni datumi |
| 2026-11-28 | Nepoznati GEDCOM podaci se čuvaju uz zapis kome pripadaju, a ne u jednom bloku za ceo fajl | Ostaju uz osobu i kad se ona menja, i vraćaju se na isto mesto pri izvozu |
| 2026-11-28 | Ćirilica se generiše iz latinice skriptom (`tools/latin_to_cyrillic.py`) | Jedan izvor teksta, bez ručnog prepisivanja i grešaka |
| 2026-11-28 | Domen se kupuje kasnije, posle testiranja; do tada besplatna adresa (Cloudflare Pages ili GitHub Pages) | Domen ne utiče na aplikaciju i može da se promeni i posle objave |
| 2026-11-28 | Deljenje preko servera (Atlas Cloud) ide u kasnije verzije; prve verzije dele stablo fajlovima | Prvo istestirati aplikaciju, pa tek onda dodavati nove funkcije |
| 2026-11-28 | "Grana" u vizuelnom izvozu znači očevu ili majčinu lozu (preci preko jednog roditelja) | "Potomci osobe X" su već poseban opseg |
| 2026-11-28 | Spajanje stabala (faza 6) urađeno pre Drive sync-a (faza 4) | Deljenje fajlovima je izabrani način za prve verzije, a ne traži naloge |
| 2026-11-28 | Pravo trostrano spajanje sa bazom čeka sync; do tada korisnik odlučuje o razlikama u istom zapisu | Bezbedno je: ništa se ne gubi, samo se ponekad pita više nego što bi trebalo |
| 2026-12-01 | Zatvoreno testiranje na Play-u pre Drive sync-a; sync se radi tokom 14 dana testiranja | 12 testera čeka, a rok od 14 dana počinje tek kad dobiju aplikaciju |
| 2026-12-01 | Fotografije ne idu u Android rezervnu kopiju | Iznad 25 MB Android ne pravi nikakvu kopiju, pa bi i stablo ostalo bez nje |
| 2026-12-01 | Sajt na Cloudflare Pages iz zasebnog repo-a `web/` (GitHub); Android i `core` ostaju u lokalnom repo-u | Isti način kao Saldo; objava na svaki `git push`, a kod aplikacije nije javno izložen |
| 2026-12-03 | Android repo (sa `core`) je na GitHub-u kao javni repo `ruperstilcki/familytreeatlas-android` | Menja deo odluke od 2026-12-01: kod aplikacije više nije samo lokalni. Od 5. 12. GitHub Actions iz njega šalje build na Play |
| 2026-12-04 | Julijanski kalendar je podešavanje za sve datume, a ne izbor uz svaki datum | Jednostavniji unos, a svi datumi su u istom kalendaru; zapisani datumi zadržavaju svoj kalendar, pa se ništa ne gubi |
| 2026-12-04 | U formi osobe čekboks "Osoba je preminula" otvara datum smrti, umesto izbora automatski / živa / preminula; mesto smrti se ne unosi | Jednostavnija forma; pravilo za živu osobu i dalje važi za uvezena stabla i za osobe kojima korisnik nije menjao status |
| 2026-12-04 | Lokacija groba je opciona (podešavanje, podrazumevano isključeno): mesto sahrane sa koordinatama, koje se otvara u Google mapama preko linka | Model i GEDCOM (`BURI`, `PLAC`, `MAP`) to već podržavaju; link ne traži API ključ ni dozvolu za internet, pa privatnost i Data safety ostaju isti |
| 2026-12-04 | Isključen čekboks ("Osoba je preminula", "Lokacija groba") sakriva podatke, a ne briše ih | Čekboks se lako slučajno isključi, a korisnik ne bi znao kako da vrati obrisano |
| 2026-12-04 | `graveHidden` je dodat u format 1, bez podizanja `formatVersion` | Do prve javne objave format 1 još može da se menja (kao što piše u šemi). Starija verzija bi polje zanemarila, pa bi se grob opet video, ali se ništa ne gubi |
| 2026-12-04 | Braća i sestre se izvode iz porodica, bez novog zapisa. Za polubrata bez zajedničkog roditelja pravi se roditelj bez imena | Model i GEDCOM već tako rade, pa uvoz, izvoz i spajanje ostaju isti. Bez roditelja polubrat ne bi mogao da se razlikuje od brata |
| 2026-12-04 | Kum je zapis `Association` (GEDCOM `ASSO`) koji pokazuje na osobu u stablu, a ne samo upisano ime | Kum je često već u stablu (kumstvo se nasleđuje), a veza vodi do njegovog profila |
| 2026-12-04 | `associations` je dodat u format 1, bez podizanja `formatVersion` | Isto kao `graveHidden`: aplikacija još nije javno objavljena |
| 2026-12-04 | Beleška dobija opcioni datum, a ne pravi se novi tip događaja | Korisnik hoće kratku hroniku ("1937 – napravio kuću"), bez biranja tipa događaja i mesta |
| 2026-12-04 | U GEDCOM-u se datum beleške piše ispred teksta i u `_FTA_DATE` | GEDCOM beleška nema datum. Drugi programi bi odbacili samo `_FTA_DATE`, pa bi se godina izgubila |
| 2026-12-04 | `date` na belešci je dodat u format 1, bez podizanja `formatVersion` | Isto kao `graveHidden` i `associations` |
| 2026-12-04 | Veza između osoba se crta kao posebna šema samo sa osobama na putanji, a ne zatamnjivanjem celog stabla | Prikaz stabla ne sadrži braću, rođake ni tazbinu, pa se većina putanja ne bi videla. Celo stablo je na telefonu preveliko |
| 2026-12-04 | Kumstvo se ne računa u vezu između osoba | Odluka korisnika: veza je srodstvo i brak |
| 2026-12-04 | Uz vezu se piše niz koraka (otac, sestra, ćerka), a ne naziv srodstva (stric, sestričina) | Nazivi srodstva u srpskom su poseban veći posao, pa ostaju za kasnije |
