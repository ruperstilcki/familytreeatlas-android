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
| App bundle | `app/build/outputs/bundle/release/app-release.aab` (`./gradlew :app:bundleRelease`) |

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

Testing › **Closed testing** › Create track (ili "Alpha"):

1. **Countries/regions**: dodajte sve (ili bar zemlje u kojima su testeri).
2. **Testers**: "Create email list", unesite Gmail adrese 12+ testera. To moraju biti nalozi kojima su prijavljeni na Play na telefonu.
3. **Feedback URL or email**: vaš mejl.
4. **Create new release**:
   - Play App Signing: prihvatite (Google čuva ključ za potpisivanje, mi potpisujemo upload ključem).
   - Upload: `app-release.aab`.
   - Release name: `0.1.0 (1)`.
   - Release notes: ispod.
5. **Review release › Start rollout to Closed testing**. Prvi pregled kod Google-a traje od nekoliko sati do nekoliko dana.
6. Kad prođe: na stranici trake kopirajte **"Join on Android"** link i pošaljite ga testerima (poruka ispod).

**Pravilo 12 × 14:** lični nalozi napravljeni posle 13. 11. 2023. moraju imati zatvoreni test sa najmanje 12 testera koji su **neprekidno** prijavljeni 14 dana. Tek onda se može tražiti produkcija.

- Tester koji se odjavi ne računa se. Brojač se ne resetuje, ali treba da ih bude 12 sve vreme, pa je bolje pozvati 14–15 ljudi.
- Google gleda i da li se aplikacija stvarno koristi. Zamolite testere da je otvore više puta tokom dve nedelje.
- Nova verzija tokom testa je dobar znak. Za svaku novu verziju povećajte `versionCode` u `app/build.gradle.kts` (2, 3, ...) i `versionName` (0.1.1, ...).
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
> 3. Molim te da aplikaciju **držiš instaliranu bar 14 dana** i otvoriš je nekoliko puta, jer Google to traži pre javne objave.
>
> Šta da probaš: napravi stablo svoje porodice (ili uvezi GEDCOM iz MyHeritage-a ili drugog programa), pogledaj prikaz stabla, izvezi PDF poster, pošalji stablo nekom od testera da ga spoji sa svojim.
>
> Sve što ti zasmeta, nije jasno ili ne radi, javi mi (može i screenshot). Hvala!

## 7. Produkcija

Kad prođe 14 dana: Dashboard › **Apply for production**. Posle odobrenja: Production › Create new release (isti AAB ili novija verzija).
