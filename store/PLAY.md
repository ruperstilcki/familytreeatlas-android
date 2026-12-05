# Google Play: objava i zatvoreno testiranje

Sve što treba za Play Console, korak po korak. Materijal je u ovom folderu:

| Šta | Gde |
|---|---|
| Naslov, kratak i pun opis (EN, SR latinica, SR ćirilica) | `listing/*.txt` (delovi su razdvojeni sa `---`) |
| Ikonica 512 × 512 | `play/icon-512.png` |
| Feature graphic (baner) 1024 × 500 | `play/feature-graphic-{en,sr-latn,sr-cyrl}.png` |
| Screenshot-ovi za Play (naslov + okvir telefona), 1080 × 1920 | `play/{en,sr-Latn}/` |
| Obični screenshot-ovi iz aplikacije, 1080 × 2160 | `screenshots/{en,sr-Latn}/` |
| Politika privatnosti i sajt | `../web/public/` (poseban git repo, adresa: vidi korak 2) |
| App bundle | prvi put ručno: `app/build/outputs/bundle/release/app-release.aab` (`./gradlew :app:bundleRelease`); posle toga ga pravi i šalje GitHub (korak 8) |
| „What's new“ za sledeću verziju | `whatsnew/whatsnew-en-US`, `whatsnew/whatsnew-sr` |

Ikonica i grafike se prave sa `python3 tools/make_icons.py`, obični screenshot-ovi sa `tools/store_screenshots.py` (emulator, release APK), a slike za Play od njih sa `python3 tools/store_frames.py`.

## 1. Pre svega: rezervna kopija ključa

Upload ključ je `~/keystores/familytreeatlas-upload.jks`, a lozinka je u `keystore.properties` (nisu u git-u).

- Kopirajte oba na sigurno mesto van ovog računara (password manager, USB u fioci).
- Uz Play App Signing gubitak upload ključa nije katastrofa (Google ga može zameniti na zahtev), ali traje danima.

## 2. Sajt sa politikom privatnosti

- Politika: `web/public/privacy/index.html` (engleski i srpski na jednoj strani).
- `web/` je poseban git repo na GitHub-u; Cloudflare Pages objavljuje svaki `git push` (vidi `web/README.md`).
- Adresa za Play Console: `https://familytreeatlas.pages.dev/privacy/`.
- Mora da bude javna HTML stranica (ne PDF), dostupna bez prijave.

## 3. Napravite aplikaciju

Play Console › **Create app**:

- App name: `Family Tree Atlas: Genealogy`
- Package name: `app.familytreeatlas`, pa Check availability (posle se ne menja; mora biti isto kao u AAB-u)
- Default language: English (United States) – en-US
- App or game: **App**; Free or paid: **Free**
- Potvrdite Developer Program Policies i US export laws.

## 4. Dashboard › "Provide app information and create your store listing"

| Stavka | Odgovor |
|---|---|
| **Privacy policy** | adresa iz koraka 2 |
| **Sign in details** | All functionality in my app is available without any access restrictions (aplikacija nema prijavu; Google prijava stiže sa Drive sync-om i biće opciona) |
| **Ads** | No, my app does not contain ads |
| **Content rating** | vidi ispod |
| **Target audience** | 13–15, 16–17, 18 and over. "Appeal to children": No |
| **Data safety** | vidi ispod |
| **Government app** | No |
| **Financial features** | My app doesn't provide any financial features |
| **Health** | My app does not have any health features |
| **Advertising ID**, **News apps** (ako se pojave) | No |
| **Select an app category and provide contact details** | Books & Reference (tu je i MyHeritage); mejl (javno se prikazuje), telefon prazno, sajt iz koraka 2; External marketing ostaje uključen |

### Content rating (IARC upitnik)

- Category: **Reference, News, or Educational**.
- Nasilje, seks, psovke, droge, kockanje, strašan sadržaj: **No** na sve.
- "Do users interact or exchange content?": **No**. Fajl se šalje preko drugih aplikacija (share sheet); u samoj aplikaciji nema razmene sa drugim korisnicima.
- "Shares user's current location": **No**. "Digital purchases": **No**.
- Očekivana ocena: Everyone / PEGI 3.

### Data safety

Proveren u Google-ovim pravilima ([Data safety](https://support.google.com/googleplay/android-developer/answer/10787469)):

- "Does your app collect or share any of the required user data types?" **No.**
- Rezultat na Play-u: "No data collected", "No data shared".

Zašto je to tačno:

- Aplikacija **nema dozvolu za internet** (`INTERNET` nije u manifestu), pa ništa ne može da pošalje sama.
- "Collect" znači slanje podataka sa uređaja autoru ili trećoj strani. Podaci se obrađuju samo na uređaju.
- Izvoz i "Pošalji stablo" su korisnikova radnja ka aplikaciji koju sam izabere. Pravila to ne računaju kao deljenje ("user-initiated action, where the user reasonably expects the data to be shared").
- Android rezervna kopija ide na korisnikov Google nalog i vodi je sistem, a autor nema pristup. Isti princip važi kao za Drive/Dropbox u Google-ovom FAQ-u: ne prijavljuje se.
- Čak i bez prikupljanja, formular i politika privatnosti su obavezni.
- ⚠️ Sa Drive sync-om (faza 4) odgovor ostaje "ne prikupljamo" samo ako podaci idu isključivo na korisnikov Drive. Tada treba ponovo pregledati formular i dopuniti politiku.

## 5. Store listing

Grow users › Store presence › **Main store listing**:

- **en-US**: iz `listing/en.txt`, feature graphic `play/feature-graphic-en.png`, screenshot-ovi `play/en/` (redom 01–05).
- **Serbian (sr)**: na istoj strani, padajući meni "Select a language to edit" › dodavanje jezika (ne Grow users › Translations, to je plaćeni prevod). Tekst iz `listing/sr-Latn.txt`, feature graphic `play/feature-graphic-sr-latn.png`, screenshot-ovi `play/sr-Latn/`.
  - Play ima samo jedan srpski (`sr`). Predlog je latinica, jer su i screenshot-ovi na latinici. Ćirilična verzija je spremna u `listing/sr-Cyrl.txt` i `play/feature-graphic-sr-cyrl.png`.
- App icon: `play/icon-512.png`.
- Review › **AI asset declaration**: **Don't label assets**. Deklaracija važi za slike i video ([pomoć](https://support.google.com/googleplay/android-developer/answer/17262077)). Ikonica i baner su nacrtani kodom (`tools/make_icons.py`), a screenshot-ovi su iz prave aplikacije; nijednu sliku nije napravio AI model. Ako ikad stavimo sliku iz AI generatora, nju treba označiti.

Pravila za tekstove i slike ([Metadata policy](https://support.google.com/googleplay/android-developer/answer/9898842), [Best practices](https://support.google.com/googleplay/android-developer/answer/13393723)):

- Bez cene i promocije: „free“, „no ads“, „besplatno“, „bez reklama“, „#1“, „best“. To je primer kršenja pravila, a ne samo savet. Play sam prikazuje da je aplikacija besplatna i da nema reklama.
- Bez gomile tuđih brendova. Činjenica o kompatibilnosti je u redu („GEDCOM iz MyHeritage-a ili FamilySearch-a“); spisak imena nije.
- Bez naslova velikim slovima („BUILD YOUR TREE“) i bez ponavljanja kratkog opisa u punom.
- Tvrdnje moraju biti tačne: kad stigne Drive sync, „no internet permission“ i „bez internet veze“ se menjaju.

## 6. Zatvoreno testiranje

Test and release › Testing › **Closed testing**. Jedna traka već postoji (obično "Closed testing – Alpha") › **Manage track**. "Create new release" je sivo dok zadaci sa Dashboard-a nisu gotovi.

1. **Countries / regions**: dodajte sve (ili bar zemlje u kojima su testeri).
2. **Testers** › **Create email list**: Gmail adrese 12+ testera, razdvojene zarezom › Save changes › Create, pa čekirajte listu. To moraju biti nalozi kojima su prijavljeni na Play na telefonu.
3. **Feedback URL or email address**: vaš mejl › Save changes.
4. **Create new release**:
   - Play App Signing: prihvatite (Google čuva ključ za potpisivanje, mi potpisujemo upload ključem).
   - Upload: `app-release.aab`.
   - Release name: `0.1.0 (1)` (vidi se samo u Console-u).
   - What's new in this release?: ispod (do 500 znakova po jeziku).
5. **Next** › Preview and confirm (greške moraju da se reše, upozorenja ne) › **Save** (ili "Start rollout to Closed testing").
6. **Publishing overview › Send changes for review**. Prvi pregled kod Google-a traje od nekoliko sati do nekoliko dana, za nov nalog i do nedelju dana.
7. Kad status postane **Published**: Testers › link za prijavu (**Join on Android**) › Copy link, i pošaljite ga testerima (poruka ispod). Link proradi tek posle objave, nekad i nekoliko sati kasnije.

**Pravilo 12 × 14:** lični nalozi napravljeni posle 13. 11. 2023. moraju imati zatvoreni test sa najmanje 12 testera koji su **neprekidno** prijavljeni 14 dana. Tek onda se može tražiti produkcija.

- 14 dana se broji za svakog testera od njegove prijave. Tester koji se odjavi pre 14. dana ne računa se, a ako se ponovo prijavi, brojanje kreće iz početka. Zato je bolje pozvati 14–15 ljudi i zamoliti ih da se prijave prvog dana.
- Google gleda i da li se aplikacija stvarno koristi. Zamolite testere da je otvore više puta tokom dve nedelje.
- Nova verzija tokom testa je dobar znak. Nove verzije šalje GitHub na svaki push (korak 8), a `versionCode` raste sam.
- Beležite šta su testeri prijavili i šta je promenjeno. Prijava za produkciju pita baš to: kako ste našli testere, kakve su povratne informacije bile i šta ste ispravili.

### Release notes (0.1.0)

```
<en-US>
First test version. Please try: create a tree, import a GEDCOM file from another program, print a poster, and send your tree to another tester to merge. Every comment helps!
</en-US>
<sr>
Prva test verzija. Probajte: napravite stablo, uvezite GEDCOM iz drugog programa, odštampajte poster i pošaljite stablo drugom testeru da ga spoji. Svaki komentar pomaže!
</sr>
```

### Poruka za testere

> Zdravo! Hvala što ćeš testirati **Family Tree Atlas**, aplikaciju za porodično stablo.
>
> 1. Na telefonu otvori ovaj link, prijavljen istim Gmail nalogom koji si mi dao: **<Join on Android link>**
> 2. Dodirni "Become a tester", pa "Download it on Google Play" i instaliraj.
> 3. Molim te da aplikaciju **držiš instaliranu i ostaneš prijavljen kao tester bar 14 dana**, i da je otvoriš nekoliko puta, jer Google to traži pre javne objave.
>
> Šta da probaš: napravi stablo svoje porodice (ili uvezi GEDCOM iz MyHeritage-a ili drugog programa), pogledaj prikaz stabla, izvezi PDF poster, pošalji stablo nekom od testera da ga spoji sa svojim.
>
> Sve što ti zasmeta, nije jasno ili ne radi, javi mi (može i screenshot). Hvala!

## 7. Produkcija

Kad prođe 14 dana: Dashboard › **Apply for production**. Tri strane (Next, Next, **Apply**; bez toga se odgovori gube):

1. **About your closed test**: koliko je bilo lako naći testere, kako su koristili aplikaciju (sve funkcije, kao pravi korisnici?), šta su prijavili i kako su utisci skupljeni.
2. **About your app**: kome je namenjena, šta nudi, procena instalacija u prvoj godini.
3. **Production readiness**: šta je promenjeno posle testa i kako je odlučeno da je spremna.

Odgovor obično stiže za 7 dana ili manje. Ako testera nije bilo dovoljno ili aplikaciju nisu koristili, Google traži nastavak testa.

Posle odobrenja: Production › Create new release (isti AAB ili novija verzija) › Countries / regions › Save › Publishing overview › Send changes for review.

Izvori: [testiranje](https://support.google.com/googleplay/android-developer/answer/9845334), [12 testera i 14 dana](https://support.google.com/googleplay/android-developer/answer/14151465), [release](https://support.google.com/googleplay/android-developer/answer/9859348).

## 8. Automatsko slanje sa GitHub-a

Kod je na GitHub-u: `ruperstilcki/familytreeatlas-android` (javni repo). Upload ključ i lozinke su u šifrovanim GitHub tajnama, ne u kodu.

Svaki `git push` na `main` koji menja aplikaciju (`app/`, `core/`, Gradle fajlovi, `store/whatsnew/`) pokreće `.github/workflows/play.yml`:

1. testovi (`:core:check`, `:app:testDebugUnitTest`),
2. AAB potpisan upload ključem,
3. slanje na traku iz GitHub promenljive `PLAY_TRACK`. Sada je to `alpha`, tj. **Closed testing – Alpha**, gde su testeri.

Tok se prati na GitHub-u, kartica **Actions**. AAB ostaje sačuvan i tamo (artifact, 90 dana). Push koji menja samo dokumentaciju ili web ne pravi novu verziju.

### Verzija

- `versionCode` je broj commit-a na `main` (`git rev-list --count HEAD`). Svaki push ima veći broj, pa se ne menja ručno.
- `versionName` (`0.1.0`) menjate ručno u `app/build.gradle.kts`, kad hoćete novu oznaku.
- Lokalni build ima `versionCode` 1. Takav AAB služi samo za prvo, ručno slanje (korak 6).
- „What's new“ je u `whatsnew/whatsnew-en-US` i `whatsnew/whatsnew-sr` (do 500 znakova). Testeri ga vide uz svaki update, pa promenite tekst pre push-a kad verzija donosi nešto novo.

### Jednom: ključ za Play (urađeno)

GitHub tajne su postavljene: `SIGNING_*` (upload ključ) i `PLAY_SERVICE_ACCOUNT_JSON` (ključ service account-a kojim GitHub šalje na Play). Bez ovog drugog workflow napravi AAB, ali ga ne šalje (žuto upozorenje u Actions). Ako ključ treba zameniti:

1. Prva verzija mora ručno (korak 6). Google ne dozvoljava da prvi AAB stigne preko API-ja.
2. https://console.cloud.google.com › projekat (gore levo) › uključite **Google Play Android Developer API**: https://console.cloud.google.com/apis/library/androidpublisher.googleapis.com › **Enable**.
3. ☰ › IAM & Admin › Service Accounts › **Create service account** › ime › **Create and continue** › bez uloga › **Continue** › **Done**. Cloud projekat ne treba povezivati u Play Console-u (stranica API access više nije potrebna).
4. Klik na mejl service account-a › **Keys** › Add key › **Create new key** › **JSON** › Create. Fajl se skine samo jednom; čuvajte ga van projekta, ne ide u git.
5. Play Console › **Users and permissions** › Invite new users › mejl service account-a (`…@….iam.gserviceaccount.com`) › App permissions › Add app › Family Tree Atlas › **Release apps to testing tracks** › Apply › Invite user. Za produkciju treba i „Release to production…“.
6. Ključ u GitHub, pa JSON fajl obrišite ili sklonite u password manager:
   ```bash
   gh secret set PLAY_SERVICE_ACCOUNT_JSON --repo ruperstilcki/familytreeatlas-android < ~/Downloads/kljuc.json
   ```
7. GitHub › Actions › Release to Google Play › **Run workflow**, da proverite da sve radi.

### Od push-a do testera

- Push › nova verzija je na Closed testing i odmah ide Google-u na pregled. Posle prvog odobrenja pregled obično traje od nekoliko minuta do nekoliko sati.
- Kad je odobrena, testeri je dobijaju kao običan update sa Play-a (sam, ili Play Store › Manage apps & device › Update). Link za prijavu ne treba ponovo.
- Publishing overview › **Managed publishing** treba da bude isključen; inače odobrena verzija čeka da je ručno objavite.
- Druga traka: GitHub promenljiva `PLAY_TRACK` (`internal` interno testiranje bez pregleda, `alpha` zatvoreno testiranje, `production` produkcija; za produkciju service account treba i dozvolu „Release to production…“):
  ```bash
  gh variable set PLAY_TRACK --body production --repo ruperstilcki/familytreeatlas-android
  ```

### Ako slanje ne uspe

- „Only releases with status draft may be created on draft app“: aplikacija još nije prošla prvi pregled. Do tada verzije idu kao nacrt (u Console-u kliknete Review › Start rollout):
  ```bash
  gh variable set PLAY_RELEASE_STATUS --body draft --repo ruperstilcki/familytreeatlas-android
  ```
  Posle prvog odobrenja vratite na automatski rollout: `gh variable delete PLAY_RELEASE_STATUS --repo ruperstilcki/familytreeatlas-android`.
- „The caller does not have permission“ ili „Package not found“: service account nema dozvolu za aplikaciju u Play Console-u (tačka 5), ili još nije počela da važi (nekad treba i nekoliko sati).
- Testovi ili build padnu: ništa ne ide na Play. Greška je u kartici Actions, u koraku koji je crven.
