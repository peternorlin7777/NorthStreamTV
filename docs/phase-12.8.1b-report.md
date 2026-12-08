# Fas 12.8.1b – Rapport: emulatorverifiering av gruppfokus

**Typ:** manuell verifiering på TV-emulator. **Ingen kodändring, ingen release-APK, ingen
versionsändring, ingen commit, ingen push, ingen publicering.** Inget fel hittades, så inget
reparerades.

**Resultat:** de godkända beteendena från 12.8.1 håller på en riktig Android TV-enhet. Fokus flyttas
till nästa grupp som ännu inte är favoritmarkerad i **alla tre sektionerna**, den sista
icke-favoritgruppen behåller fokus, avfavoritmarkering lämnar fokus på samma grupp, listan sorteras
med favoriterna överst och D-pad upp/ner fungerar normalt efter flera markeringar i rad.

---

## 1. Emulator och app

| | |
| --- | --- |
| AVD | `tv` – `android-tv` / `x86`, API 31, 1920×1080, 320 dpi, `hw.device.name = tv_1080p`, `hw.keyboard = no` |
| Uppstart | `emulator -avd tv -port 5556 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -accel on` (KVM), headless |
| Enhet | `emulator-5556`, `sys.boot_completed=1` |
| App | **debug**-bygge av arbetskopian (`assembleDebug`, 16,8 MB) installerat med `install -r` över tidigare installation (samma delade nyckel) |
| Version | `versionCode=9`, `versionName=2.2.2` – oförändrade, varken i `app/build.gradle.kts` eller i den installerade APK:n |
| Inmatning | `adb shell input keyevent` (DPAD_UP 19, DPAD_DOWN 20, DPAD_CENTER 23, TAB 61) – riktiga fjärrkontrollshändelser |
| Avläsning | `uiautomator dump --compressed` (fokuserad nod + `content-desc` + bounds), `run-as … cat shared_prefs/northstream_favorites.xml` (lagrat läge), `screencap -p` (visuell kontroll) |

## 2. Testdata

En lokal attrapp till Xtream-panel (`/tmp/fake-xtream.py`, port 8089) svarar på `player_api.php`
med `get_live_*`, `get_vod_*` och `get_series_*`. AVD:n hade redan profilen **Xtream · qa** med
adress `http://10.0.2.2:8089` (lösenordet dekrypteras av appen själv på enheten – inga uppgifter
skrevs in). Gruppnamnen är valda så att **leverantörens ordning inte är alfabetisk**, så en
felsortering skulle synas direkt:

| Sektion | Leverantörens gruppordning (6 grupper) | Innehåll |
| --- | --- | --- |
| Live | Svensk TV 1, Svensk TV 2, Svensk TV 3, Svensk TV 4, Svensk TV 5, Svensk TV 6 | en kanal per grupp, samma namn |
| Filmer | Zulu KOMEDI, Alfa ACTION, Mike DRAMA, Bra THRILLER, Yankee KLASSIKER, Charlie BARN | en film per grupp |
| Serier | Zulu DOKUMENTAR, Alfa DRAMA, Mike KOMEDI, Bra KRIM, Yankee NATUR, Charlie SPORT | en serie per grupp |

Innan körningen rensades AVD:ns gamla katalogcache (`files/catalogs`) och de gamla favoriterna, så
testet startade på **0 sparade grupper**. (Det är testuppsättning på enhetens appdata, inte kod.)

## 3. Resultat – Live

Utgångsläge: fokus på stjärnan för **Svensk TV 1** (vit fokusring kring stjärnan), inga favoriter.
Därefter trycktes **OK sex gånger i följd utan att röra D-pad**:

| Tryck | Åtgärd | Fokuserad rad efter trycket | Fokusnodens läge | Stjärna under fokus |
| --- | --- | --- | --- | --- |
| 1 | OK på Svensk TV 1 | **Svensk TV 2** | stjärna, x 528–624 | ☆ "Add group to favorites" |
| 2 | OK | **Svensk TV 3** | stjärna, x 528–624 | ☆ |
| 3 | OK | **Svensk TV 4** | stjärna, x 528–624 | ☆ |
| 4 | OK | **Svensk TV 5** | stjärna, x 528–624 | ☆ |
| 5 | OK | **Svensk TV 6** | stjärna, y 916–1012 | ☆ |
| 6 | OK på Svensk TV 6 (sista icke-favoriten) | **Svensk TV 6** (kvar) | stjärna, y 916–1012 | ★ "Remove group from favorites" |

Lagrat efteråt: `group:live|Svensk TV 1` … `group:live|Svensk TV 6` (6 nycklar).

* **Fokus hoppar inte tillbaka till toppen:** den fokuserade noden har hela tiden `content-desc`
  "Add group to favorites" och den rad som just sparades ligger *ovanför* den fokuserade raden –
  railen scrollar den fokuserade raden till vyportens överkant (befintligt scrollbeteende), men det
  är en **annan** grupp än den som sparades.
* **Sista icke-favoritgruppen:** sjätte trycket flyttade inget fokus; stjärnan blev ★ på plats.

## 4. Resultat – avfavoritmarkering och D-pad (Live)

| Steg | Fokus efter steget | Stjärna |
| --- | --- | --- |
| OK på Svensk TV 6 | **Svensk TV 6** (samma rad) | ☆ – gruppen avmarkerad, fokus kvar |
| D-pad UPP | **Svensk TV 5** | ★ |
| D-pad UPP | **Svensk TV 4** | ★ |
| D-pad NER | **Svensk TV 5** | ★ |
| D-pad NER | **Svensk TV 6** | ☆ |

Lagrat efteråt: 5 nycklar (TV 1–5). Skärmbilden visar raderna **Svensk TV 4 ★**, **Svensk TV 5 ★**,
**Svensk TV 6 ☆** med fokusringen på TV 6:s stjärna: favoriterna ligger överst, den avmarkerade
gruppen har flyttat ner igen, och upp/ner rör sig rad för rad utan att hoppa.

## 5. Resultat – Filmer

Fokus sattes på stjärnan för **Zulu KOMEDI**, sedan **OK sex gånger**:

| Tryck | Fokuserad rad efter trycket | Stjärna under fokus |
| --- | --- | --- |
| 1 | **Alfa ACTION** | ☆ |
| 2 | **Mike DRAMA** | ☆ |
| 3 | **Bra THRILLER** | ☆ |
| 4 | **Yankee KLASSIKER** | ☆ |
| 5 | **Charlie BARN** | ☆ |
| 6 | **Charlie BARN** (kvar, sista gruppen) | ★ |

Lagrat efteråt: `group:vod|Zulu KOMEDI`, `…Alfa ACTION`, `…Mike DRAMA`, `…Bra THRILLER`,
`…Yankee KLASSIKER`, `…Charlie BARN` – och inga live- eller serienycklar blandades in.

## 6. Resultat – Serier

Fokus på stjärnan för **Zulu DOKUMENTAR**, sedan **OK sex gånger**:

| Tryck | Fokuserad rad efter trycket | Stjärna under fokus |
| --- | --- | --- |
| 1 | **Alfa DRAMA** | ☆ |
| 2 | **Mike KOMEDI** | ☆ |
| 3 | **Bra KRIM** | ☆ |
| 4 | **Yankee NATUR** | ☆ |
| 5 | **Charlie SPORT** | ☆ |
| 6 | **Charlie SPORT** (kvar, sista gruppen) | ★ |

Avmarkering: OK på Charlie SPORT → fokus kvar på **Charlie SPORT** (☆), D-pad UPP → **Yankee
NATUR** (★). Charlie låg alltså under favoriterna igen.

**Redan favoritmarkerad grupp hoppas över:** med favoriterna Zulu, Alfa, Bra, Yankee (Mike och
Charlie osatta) flyttades fokus till **Mike KOMEDI** (★), OK avmarkerade (fokus kvar på Mike, som nu
låg under favoriterna, y 824), och OK igen satte tillbaka Mike och flyttade fokus **förbi** de redan
sparade Bra KRIM och Yankee NATUR direkt till **Charlie SPORT** (☆, y 916). Lagrat efteråt: 5
serienycklar.

## 7. Krav för krav

| # | Krav | Utfall |
| --- | --- | --- |
| 1 | Live: ≥5 grupper i följd | 6 i följd, enbart med OK |
| 2 | Filmer: ≥5 grupper i följd | 6 i följd |
| 3 | Serier: ≥5 grupper i följd | 6 i följd |
| 4 | Fokus på nästa ej favoritmarkerade grupp | Ja i alla tre sektionerna, inklusive överhoppning av redan sparade grupper (Serier) |
| 5 | Listan sorteras med favoriterna överst | Ja – sparad grupp flyttar till toppen, resten behåller leverantörens ordning (icke-alfabetisk testdata) |
| 6 | Fokus hoppar inte tillbaka till toppen | Nej – fokus går alltid till nästa rad, aldrig till den sparade radens nya topplacering |
| 7 | Sista icke-favoritgruppen | Fokus stannar på samma stjärna; stjärnan blir ★ |
| 8 | Avfavoritmarkering lämnar fokus på samma grupp | Ja (Live och Serier) |
| 9 | D-pad upp/ner efter flera markeringar | Ja – rad för rad, både upp och ner, utan att fastna |

## 8. Observationer utanför fasen (inga åtgärder gjorda)

* Gruppfiltrets och sökfältets textfält **sväljer D-pad ner/upp** medan de har fokus; för att nå
  grupplistan användes TAB (fokusordning) i den här körningen. Det är befintligt beteende i
  `TvTextField`, inte en följd av 12.8.1, och rördes inte.
* Ett par gånger hamnade fokus på railens **‹ Switch profile** när vänster trycktes från en grupprad,
  vilket öppnade profilväljaren. Profilen valdes om och körningen fortsatte; ingen kod påverkades.
* Vid ett tillfälle ändrades Favoriter-listans sortering till A–Z av en felträff i sorteringsmenyn;
  den återställdes till **Standard (provider order)** och påverkar inte grupprailarna (de sorteras av
  `orderGroups`, inte av katalogens sortering).
* Den inbyggda tangentbordskomponenten (Gboard) visade en mikrofonbehörighetsdialog när ett textfält
  fick fokus; den avvisades. Ingen appkod inblandad.

## 9. Begränsningar

* Verifieringen gjordes på emulator (headless, mjukvarugrafik) med adb-inmatade fjärrkontrollstryck,
  inte på en fysisk TV eller med en riktig fjärr. Långtryck, röstsökning och fjärrens egna
  snabbknappar testades inte.
* Testpanelen är en attrapp (enbart metadata, inga strömmar), så uppspelning ingick inte och behövs
  inte för fokusbeteendet.
* Klick/tap användes endast för att komma tillbaka från profilväljaren och stänga en dialog – alla
  fokusmätningar gjordes efter D-pad-tryck.
* Skärmbilder togs för visuell kontroll (`/tmp/live-after6.png`, `/tmp/live-unstarred6.png`,
  `/tmp/movies-after6.png`, `/tmp/series-unstarred-last.png` i den här miljön). De är **inte**
  tillagda i repot och inget är committat.
* Debug-APK:n byggdes endast för installationen; ingen release-APK byggdes och versionsnumren är
  oförändrade (`versionCode 9`, `versionName 2.2.2`).

## 10. Slutsats

Inget fel upptäcktes, ingen kodändring gjordes och inget är committat eller pushat. Arbetsträdet
innehåller fortfarande bara 12.8.1:s fem filer (tre produktionsfiler, två testfiler) plus
dokumentationen. Väntar godkännande innan nästa steg (version, commit, push, APK, publicering).
