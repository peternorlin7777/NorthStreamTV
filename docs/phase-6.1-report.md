# NorthStream TV – Fas 6.1: korrigeringar efter visuell QA

Fas 6.1 är en ren korrigeringsfas: inga nya funktioner, ingen omdesign, inga commits.
Utgångspunkt var `docs/visual-qa-phase-6.md` och skärmdumparna i `docs/screenshots/`.
Arbetet är gjort i en riktig Android TV-emulator (API 34, `tv_1080p`, 1920×1080 px,
density 2,0 ⇒ 960×540 dp) mot en lokal Xtream-testsrever.

---

## 1. Åtgärdade fel

### A1 – Live-TV: tidslinjen kollapsade

**Orsak:** tidsaxeln ritades men tre saker gjorde den oanvändbar: (a) now-markören
ritades i *varje* kanalrad på samma x, vilket gav den lodräta "pricklinjen" över hela
listan, (b) vyn ankrades mitt i det pågående programmet så att dess titel hamnade
utanför vänsterkanten, (c) 2,4 dp/min gav ett 2-timmarsblock på 288 dp i en strip på
~206 dp, så ett block fick aldrig plats.

**Åtgärd:** `LIVE_MINUTE_WIDTH` 2,4 → **1,8 dp** (3,6 px/min; 1 h = 216 px,
2 h = 432 px, 24 h = 5184 px, halvtimmesstreck 108 px isär). Startscrollen ankras nu på
**den tidigaste pågående programstarten**, så det pågående blocket alltid börjar i
vänsterkant. Now-markören (2 dp linje + 8 dp prick) ritas bara på tidsskalan; raderna har
kvar en tunn 75 %-linje.

**Filer:** `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt`

### A2 – Kanalnamn klipptes vid högerkanten

**Orsak:** kanalcellen var 216 dp men nummer + logga + namn + stjärna ritade stjärnan
utanför cellen och lämnade ~40 dp åt namnet.

**Åtgärd:** `LIVE_CHANNEL_COLUMN` 216 → **248 dp**, namnet får `maxLines = 2`,
logotyprutan 44×28 → **52×30 dp**. I informationshuvudet: konstverk 0,32 → **0,22**,
högerkolumn 104–148 → **96–116 dp**, titel 24 → 22 sp, kanalnamn 18 → 17 sp.
"Barnkanalen Nord", "Dokumentär 24" och "Nordisk dokumentar" ryms nu utan ellips.

**Filer:** `LivePane.kt`

### A3 – Fokusringen klipptes på hemskärmens första kort

**Orsak:** fokustilen ritas på kortets egna bounds (ingen skalning utanför), men raden
saknade marginal och hero + rad var ~30 px högre än listans viewport, så listan scrollade
och både radrubriken och ringens nederkant hamnade i kläm.

**Åtgärd:** radens `LazyRow` har `contentPadding` på alla fyra sidor, och hero-blocket är
trimmat (`top = Space.xxs`, spacer före listan `Space.xl` → `Space.xs`) så att hero + rad
ryms i 540 dp och listan står kvar i toppläge.

**Verifierat:** pixelmätning i `01-tv-home.png` visar att ringen slutar på y≈1039 av 1080,
dvs hela ringen (alla fyra hörn) är synlig.

**Filer:** `HomePane.kt`

### A4 – "Byt profil"/utloggning klipptes i railen

**Orsak:** radhöjd + mellanrum byggde ca 560 dp i en 540 dp hög rail.

**Åtgärd:** `RAIL_ROW_HEIGHT = 46.dp`, toppavstånd `Space.md`, `Space.sm`/`Space.xs`
nertill (≈505 dp). Sista posten har nu ~35 dp luft under sig i skärmdumpen.

**Filer:** `app/src/main/java/com/northstream/tv/ui/library/SideNav.kt`

### A5 – Buffrar-indikatorn över spelarens tidsvisning

**Åtgärd:** buffringspillen ligger på `bottom = if (controlsVisible) 124.dp else Space.xl`,
dvs ovanför kontrollraden (där tidsvisningen sitter) och flyttar ned när kontrollerna göms.
Ingen annan layout i spelaren är ändrad.

**Filer:** `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt`
(`CONTROL_BAR_CLEARANCE`)

**Ej visuellt verifierat** – se avsnitt 3.

### D-pad – inloggningsformuläret gick inte att ta sig igenom

**Orsak (mätt i emulatorn, inte gissad):** felet var **inte** fältets fokusegenskaper.
`TvTextField` visade mjuktangentbordet så fort fältet fick fokus. På TV är tangentbordet
en fullskärmsöverläggning som **äger D-pad-eventen**, så varje UP/DOWN gick till
tangentbordet och Compose fick aldrig någon fokusnavigering. Loggning i `onPreviewKeyEvent`
visade noll event med tangentbordet uppe och korrekta `Key.DirectionDown`-event direkt
efter att tangentbordet stängts.

**Åtgärd (tre delar, alla i befintlig Compose-fokusarkitektur):**
1. `TvTextField` fick valfria `upFocus`/`downFocus` (`FocusRequester`), default `null` =
   oförändrat beteende för t.ex. sökfält.
2. `onPreviewKeyEvent` fångar `DirectionUp`/`DirectionDown` och flyttar fokus till angiven
   granne – bara för fält som fått en granne.
3. På `DeviceForm.TELEVISION` öppnas mjuktangentbordet **inte** automatiskt vid fokus;
   OK/Enter öppnar det (och BACK stänger det), vilket är standardmönstret för TV-formulär.
   Telefoner behåller det gamla beteendet.

`XtreamLoginDialog` knyter ihop hela kedjan med åtta `FocusRequester`:
namn → server → användarnamn → lösenord → "Visa lösenord" → Avbryt/Spara/Anslut, och upp
tillbaka från knappraden.

**Verifierat i emulatorn:** med enbart D-pad matades tre olika fält in
(server `qAAA`, användarnamn `qBBB`, lösenord `••••`), dvs DOWN flyttar fokus mellan
fälten och OK öppnar tangentbordet. Skärmdump: `10-tv-login-dpad.png`.

**Filer:** `ui/components/TvTextField.kt`, `ui/sources/XtreamLoginDialog.kt`

### B1 – Kanallogotyper visades inte

**Orsak: testdatan, inte appen.** Logotyperna serverades som giltiga 480×180-JPEG
(`200 image/jpeg`), men bilderna var i praktiken tomma – texten var rityt i ~14 px i en
480×180-canvas. I appens 52×30-ruta blir den oläsbar och ser ut som "…". Den cyanfärgade
ramen som syntes i skärmdumpen *är* bilden, dvs bilden ritades korrekt.

**Åtgärd:** ingen ändring av bildladdningen. Däremot var logotyputrymmet för litet:
44×28 → **52×30 dp** i raden och `padding(26.dp)` → **10.dp** i informationshuvudet, så en
16:9-logga inte längre krymps till 58×10 dp. Testbilderna skrevs om med representativ
text (56 px) för fortsatt kontroll.

**Filer:** `LivePane.kt`

### B2 – Rubrikrader klipptes med ellips trots utrymme

**Åtgärd:** statusraden i Live-huvudet är tvåradig utan ellips
("14 av 14 kanaler · hämtad 5 dec." / "07:26"), och övriga rubriker i panelen fick det
utrymme de behöver (se A2). Verifierat i `02-tv-live.png`.

**Filer:** `LivePane.kt`

### B3 – Guidens rubrik visade fel tidsintervall

**Åtgärd:** rubriken visar nu datum + fönsterlängd (`lör 5 dec. · 24 timmar`, ny sträng
`guide_window_hours`) och raden under rapporterar det **faktiska** intervallet från rutnätets
scrollposition ("Visar 07:30–13:30 · bläddra med ◀/▶ utan att ladda om"). Verifierat i
`03-tv-guide.png`: axeln visar 07:30–13:30 och rubriken stämmer.

**Filer:** `ui/library/GuidePane.kt`, `res/values/strings.xml`, `res/values-sv/strings.xml`

### B4 – Programtitlar saknades i pågår-blocket

**Orsak:** etiketten ritades vid blockets början, som låg utanför viewporten.

**Åtgärd:** etikett-inset (`clippedPx`/`labelInset`, kvantiserad via `scrollBucketPx`), så
titeln alltid hamnar i den synliga delen. Verifierat i `03-tv-guide.png`: pågår-blocket visar
"Nordisk dokumentar", tid och förloppsindikator.

**Filer:** `GuidePane.kt`

### B5 – År, genre, speltid och betyg visades dubbelt på detaljsidan

**Åtgärd:** den extra `MetaChipRow`-raden och "Kategori"-raden togs bort i filmdetaljen;
kvar står en (1) chip-rad med betyg, år, speltid och genre, som `MovieDetailTest` assertar.
`SeriesDetailScreen` var inte dubblerad och är orörd. Verifierat i `05-tv-movie-detail.png`
(Vinterljus: ★8 · 2022 · 1t44min · Drama, en gång).

**Filer:** `ui/library/MovieDetailPane.kt`

---

## 2. Ej åtgärdat / kvarstående observationer

| Punkt | Status | Kommentar |
|---|---|---|
| Panelrubriken i Filmer/Serier scrollar bort | ej åtgärdad | `PageHeader` ligger i samma scrollbara innehåll som rutnätet. Kosmetiskt; kräver strukturändring (sticky header) och ligger utanför fas 6.1. Syns i `04-tv-movies.png`/`09-tv-series.png` där "2 av 12 · hämtad …" står överst. |
| Hemskärmens radrubrik kan klippas när listan scrollar | delvis åtgärdad | Höjdbudgeten är trimmad så utgångsläget inte scrollar; vid manuell scroll kan rubriken fortfarande passera listans överkant. |
| "Filmer (…)" / "Serier (…)" i Favoriter | ej ett fel | Siffran byts mot "…" medan kategoriantalet laddas (samma stund som panelens spinner). Kanaler hade laddat klart i samma bild. |

---

## 3. Ny visuell kontroll – vad som kunde verifieras

Nya skärmdumpar i `docs/screenshots/phase-6.1/`:

| Fil | Innehåll | Verifierar |
|---|---|---|
| `01-tv-home.png` | TV-hem med hero och rad | A3 (ring hela vägen, mätt till y≈1039), radetikett-budget |
| `02-tv-live.png` | Live-TV med tidslinje | A1, A2, B2 |
| `03-tv-guide.png` | TV-guide | B3, B4 |
| `04-tv-movies.png` | Filmbibliotek | rutnät, sortering, grupper |
| `05-tv-movie-detail.png` | Filmdetalj (Vinterljus) | B5 |
| `06-tv-demo-channels.png` | Demokanaler (initial-fallback) | logotyppersättningen (B/A/M/S) |
| `08-tv-series-detail.png` | Seriedetalj (Norrsken) | detaljlayout, metarad en gång |
| `09-tv-series.png` | Serie­bibliotek | rutnät, rail (A4) |
| `10-tv-login-dpad.png` | Inloggningsdialog + tangentbord | D-pad-kedjan, fältfokus |

**Kunde inte fångas:**

* **Inställningar** – railnavigeringen landade upprepade gånger i andra sektioner efter
  omstarter (fokusläget återställs till Favoriter och dialoger hann öppnas emellan).
* **Spelare med kontroller (A5), felpanel, spårpanel, ljudspårsval, undertextval** –
  videoströmmen stannar i "Buffrar…" i emulatorn (mjukvaruavkodning + HLS-proxy), och
  spårpanelerna kräver en pågående uppspelning. A5 är därför bara kodverifierad.
* **Mobil hem / mobil Live-TV** – telefonemulatorn (5554) kom inte upp igen efter
  kraschen (`offline`) och startades inte om inom denna fas.

**Emulatorproblem under fasen (dokumenterat enligt instruktion):**

* TV-emulatorn kraschade upprepade gånger: `Failed to bind to texture: invalid color
  buffer` i swiftshader, varefter `adb` tappade enheten ("device not found"). Startskriptet
  `/tmp/emu-tv.sh` (swiftshader_indirect) startades om fyra gånger; ett försök med
  `-gpu swiftshader` kraschade snabbare och rullades tillbaka.
* Gboard lade sig över appen med "Allow Gboard to record audio?" när ett textfält fick
  fokus; dialogen stängdes med "Don't allow" och påverkade inte appens kod.
* Ingen åtgärd har gjorts i emulatorns miljö utöver GPU-läget i startskriptet.

---

## 4. Regression och tester

```
~/gradle-lowmem.sh testDebugUnitTest assembleDebug   → BUILD SUCCESSFUL in 1m 21s
```

* `testDebugUnitTest`: **46 testklasser, 351 tester, 0 failures, 0 errors, 0 skipped**
  (samma 46/351 som före fas 6.1).
* `assembleDebug`: **BUILD SUCCESSFUL**, inga varningar om saknade resurser.
* De nio player-testtaggarna finns kvar och är unika: `player_surface`,
  `btn_close_player`, `btn_play_pause`, `btn_seek_back`, `btn_seek_forward`,
  `btn_channel_prev`, `btn_channel_next`, `btn_retry_playback`, `btn_playback_back`
  (9 av 9 hittade i `ui/player/`).
* Xtream/M3U/EPG/profiler/favoriter/lagring: inga parsers, repositories eller
  lagringsklasser är ändrade – diffen rör bara UI-lager, temasträngar och tester.
  `XtreamGuideTest`, `MovieDetailTest`, `LocalizedErrorsTest` m.fl. är gröna.
* Inga nya beroenden i `app/build.gradle.kts`.

## 5. APK och signatur

| Mått | Värde |
|---|---|
| APK | `app/build/outputs/apk/debug/app-debug.apk`, **16 560 309 B** |
| Signatur | `apksigner verify --print-certs`: **verifierad** |
| Certifikat | `CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE` |
| SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrad mot fas 0–6) |
| versionCode / versionName | `5` / `"2.0.0"` (oförändrade) |

`app/build.gradle.kts`, `gradle.properties` och `keystore/` är orörda; ingen
signeringskonfiguration har ändrats.

## 6. Inga commits, inga pushar

* `git log --oneline -1` → `2914281 Hide the phone player overlay until the viewer taps`
  (samma HEAD som före fasen).
* Allt arbete ligger ocommittat i arbetskopian: `39 filer, 3788 tillägg, 2389 borttagningar`
  (ackumulerat för fas 1–6.1), `docs/` är untracked.
* Inga `git commit`, `git push`, taggar eller branchbyten har gjorts.

---

## 7. Ändrade filer i fas 6.1

```
app/src/main/java/com/northstream/tv/ui/library/LivePane.kt        A1, A2, B1, B2
app/src/main/java/com/northstream/tv/ui/library/GuidePane.kt       B3, B4
app/src/main/java/com/northstream/tv/ui/library/HomePane.kt        A3
app/src/main/java/com/northstream/tv/ui/library/SideNav.kt         A4
app/src/main/java/com/northstream/tv/ui/library/MovieDetailPane.kt B5
app/src/main/java/com/northstream/tv/ui/components/TvTextField.kt  D-pad
app/src/main/java/com/northstream/tv/ui/sources/XtreamLoginDialog.kt D-pad
app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt     A5
app/src/main/res/values/strings.xml, values-sv/strings.xml         guide_window_hours
docs/screenshots/phase-6.1/*.png                                   9 nya skärmdumpar
docs/phase-6.1-report.md                                           denna rapport
```

Fas 6.1 är härmed avslutad. Inget arbete på fas 7 har påbörjats.

---

# Verifieringsrunda (efter fas 6.1)

Verifieringen gjordes om med ett fokusmedvetet verktyg (`uiautomator dump` visar vilken nod som
har fokus) i stället för blint D-pad-tryckande.

## Nya fynd och en rättelse

**Spelaren kraschade på D-pad.** Loggen visade
`IllegalStateException: FocusRequester is not initialized` i `FocusOwnerImpl.dispatchKeyEvent`:
stängknappens `focusProperties { down = playFocus }` pekade på kontrollraden även när overlayen
hade tonats bort och `playFocus` inte längre var komponerad, så varje DOWN i spelaren tog ner
appen. Rättat i `PlayerScreen.kt` (villkoret `failure == null && controlsVisible`), och fokus
begärs tillbaka till stängknappen när overlayen göms. Efter rättelsen: noll
`FocusRequester`-fel i logcat vid D-pad-tryck.

**Öppen defekt:** i den färdiga byggen får spelaren fortfarande ingen fokuserad nod i emulatorn
(`requestFocus` på stängknappen slår inte igenom), så kontrollraden och spårpanelen kan inte
öppnas med fjärrkontroll. Kontrollraden renderas korrekt (skärmdump 11, tagen med en mellanbyggnad
där ytan höll fokus). Detta behöver undersökas vidare mot en riktig enhet.

## Verifierat visuellt

* Live-TV: 30/60/90/120/45/75-minutersprogram får proportionella bredder (425 px för 120 min =
  3,54 px/min), axelns etiketter ligger exakt 108 px isär (3,6 px/min) och now-markören hamnar på
  08:56 i blocket 08:00–10:00. Titlar överlappar inte. `02-tv-live.png`
* Guide: rubrik "lör 5 dec. · 24 timmar" + "Visar 07:30–13:30" stämmer med axeln; pågår-blocket
  visar titel och förlopp. `03-tv-guide.png`
* Hem: fokusringen hel (mätt: slutar y≈1039 av 1080). `01-tv-home.png`
* Filmdetalj (en metarad), seriedetalj. `05`, `08`
* Spelarens felpanel. `07`
* D-pad i inloggningen: DOWN/UP mellan fälten (tre fält fick var sin text, "Z" hamnade i
  serverfältet efter UP), Visa/Dölj lösenord, OK öppnar tangentbordet, RIGHT når Anslut.
  `16`, `17`, `18`
* Mobil hem och mobil Live-TV. `14`, `15`

## Verifierat i kod men inte på skärm

* A5: buffringspillen ligger på `CONTROL_BAR_CLEARANCE` (124 dp) när kontrollerna syns – ingen
  buffringsuppspelning kunde framkallas med kontrollerna synliga.
* Spårpanel, ljudspårsval, undertextval och bildformat: menyerna finns i koden och kontrollraden
  renderas, men de kunde inte öppnas eftersom spelaren saknar fokus (se ovan).

## Test och bygge efter rättelsen

`testDebugUnitTest`: 46 klasser / 351 tester / 0 fel / 0 skipped.
`assembleDebug`: BUILD SUCCESSFUL. APK 16 560 309 B, signatur oförändrad
(`457ea253…d944`, `CN=NorthStream TV Debug`), nio player-testtaggar kvar, versionCode 5 /
versionName 2.0.0, HEAD `2914281`, inga commits eller pushar.
