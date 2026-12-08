# Fas 12.6e – nytt spelargränssnitt för pekskärmar

**Typ:** avgränsad produktionsändring + tester. Ingen APK, ingen release, ingen versionshöjning,
ingen commit, ingen push. `versionCode 7` / `versionName 2.2.0` / `applicationId com.northstream.tv`
och signeringen är orörda.

**Utförd:** 8 dec. 2026.

**Resultat i rad:** på en telefon finns ingen nedre kontrollrad längre. Kvar finns tre runda knappar
– X och en musiknot i övre högra hörnet, en paus/play nere till vänster – som alla följer overlayns
autohide och är riktiga touchmål. Musiknoten öppnar och stänger den befintliga panelen för ljud,
undertext och bild. 15-sekunderssökningen från 12.6c är oförändrad, live och icke-sökbart material
söker fortfarande inte, och TV-gränssnittet är exakt som förut. Riktade tester: **81 tester, 0 fel**.
Hela sviten: **108 klasser / 872 tester / 0 fel / 0 errors / 0 skipped**.

---

## 1. Berörda filer

| Fil | Ändring |
| --- | --- |
| `ui/player/PlayerScreen.kt` | Kontrollraden komponeras bara när `!touchFirst`. X och musiknot delar en `Row` i övre högra hörnet; rund paus/play nere till vänster; `CloseButton` ersatt av den delade `PlayerCircleButton` (samma mått, yta, ring och aktivering som X hade). Titelns `end`-padding 120 → 148 dp på pekskärm, buffringspillen tappar kontrollradens 124 dp-höjd på pekskärm, och de två fokusrequestrarna mot radens noder hoppas över på pekskärm. |
| `res/drawable/ic_player_audio.xml` | **ny.** Musiknot, 24 dp vit vektor i samma stil som `ic_playback_play/pause`. Ingen ny dependency. |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | Tre nya beskrivningar: `player_audio_description`, `player_pause_description`, `player_play_description`. |
| `test/.../ui/PlayerTouchUiTest.kt` | **ny,** 11 tester av pekskärmens gränssnitt. |
| `test/.../ui/PlayerSeekTouchTest.kt` | Flyttad till TV-vägen: `touchFirst = true` borttagen, TV-qualifiers och uppdaterad dokumentation. Fortsätter testa `PlayerSeekRail`, som TV fortfarande använder. |
| `test/.../ui/PlayerDoubleTapSeekTest.kt` | Ett test (`the tracks panel never seeks`) öppnar panelen med den nya musiknot-knappen i stället för den borttagna Spår-knappen. |
| `docs/phase-12.6e-ui-report.md` | den här rapporten. |

**Inte rörda:** `PlayerControls`, `PlayerSeekRail`, `PlayerMenus.kt` (`PlayerTrackPanel`),
`PlaybackController`, `PlaybackEngine`, `ExoPlaybackEngine`, `Media3PlayerScreen`,
`NorthStreamMobileApp`/`NorthStreamApp`, `SeekTapAccumulator` och 12.6c-gesten, `app/build.gradle.kts`.

---

## 2. Gränssnittet

### 2.1 Kompositionen på en pekskärm

| Lager | Villkor | Innehåll |
| --- | --- | --- |
| Video | alltid | som förut |
| Sökkvittens | efter en sökning | pillen, 800 ms, oförändrad |
| Titelblock | `controlsVisible` | `end = 148.dp` så att det slutar före knapparna |
| Övre högra hörnet | `controlsVisible` | **musiknot** (`btn_player_audio`) + **X** (`btn_close_player`), 12 dp mellan, 52 dp var |
| Nedre vänstra hörnet | `controlsVisible` | **paus/play** (`btn_play_pause`), 52 dp |
| Panel | `settingsOpen && failure == null` | befintlig `PlayerTrackPanel`, oförändrad |
| Kontrollrad | aldrig på pekskärm | – |

På TV är kompositionen identisk med före fasen: X i samma hörn (raden innehåller då bara X, samma
20/16 dp-padding), kontrollraden med Spår, ±10 s, kanalknappar, tid och rail som förut.

### 2.2 De tre knapparna

Alla tre ritas av en ny gemensam komposant, `PlayerCircleButton`, som är X:ets tidigare recept
oförändrat: 52 dp cirkel, `Glass`-yta, 1,5 dp halvtransparent ring (2,5 dp vit vid fokus), skalning
1,08 vid fokus, `clickable` + `focusable` + `onPreviewKeyEvent` (OK/Enter) och
`contentDescription`.

| Knapp | Ikon | Beskrivning | Åtgärd |
| --- | --- | --- | --- |
| X | textglyfen `✕` (oförändrad) | `player_close_description` | `closePlayer()` (oförändrad) |
| Musiknot | `ic_player_audio` | `player_audio_description` | `settingsOpen = !settingsOpen` + `interactionToken++` |
| Paus/play | `ic_playback_pause` när `playing`, annars `ic_playback_play` | `player_pause_description` / `player_play_description` | `controller.togglePlay()` + `interactionToken++` |

Musiknoten är en **toggle**: första trycket öppnar panelen, nästa stänger den. Panelen är den
befintliga – samma ljud-, undertext- och bildvalsrader, samma stängningsknapp, samma fokusbeteende.

Paus/play använder exakt samma anrop som TV-radens knapp (`controller.togglePlay()`), så
speltillstånd, notis, mediasession och bakgrundsbeteende är oförändrade. `interactionToken++` startar
om autohide-timern, precis som radens knapp gjorde.

### 2.3 Autohide

De tre knapparna ligger i `OverlayAlpha`, som tar bort innehållet ur trädet när overlayn är gömd.
Det gör dem till riktiga touchmål när de syns och till **ingenting** när de är dolda – ingen osynlig
knapp kan fånga ett tryck. En tap på videon växlar overlayn och tar tillbaka dem, som förut.

### 2.4 Sökningen

Oförändrad: gesten i `pointerInput` (bara `touchFirst`), ackumulatorn, 15 s per tryck, riktningsbyte,
netto-pillen, gränserna och spärrarna mot live/icke-sökbart/panel. Ingen −10/+10-knapp och ingen
dragbar rail finns kvar på pekskärmen; den enda sökvägen där är nu tryck på videon.

### 2.5 TV-vägen

`PlayerControls` komponeras bara när `!touchFirst`. Därmed är TV:ns kontrollrad, tidslinje,
kanalknappar, fokusordning, seek rail och tidsutskrift exakt som före fasen. Musiknoten existerar
inte i TV-läget (`touchFirst`-villkor), och den nya fokusguardien (`!touchFirst`) hoppar bara över
fokusförsök som ändå inte har någon nod på pekskärm.

---

## 3. Krav för krav

| Krav | Hur | Test |
| --- | --- | --- |
| Hela nedre raden bort på pekskärm | `PlayerControls` komponeras bara när `!touchFirst` | N1, N2 |
| Inga ersättningsknappar för kanalbyte | inga kanalknappar utanför `PlayerControls` | N2 |
| X kvar uppe till höger | oförändrad plats och åtgärd, nu i en `Row` | N3, befintliga X-tester |
| Musiknot bredvid X | `Row` med 12 dp mellanrum, `btn_player_audio` | N3 |
| Musiknot öppnar/stänger befintlig panel | `settingsOpen`-toggle, samma `PlayerTrackPanel` | N4 |
| Rund paus/play nere till vänster, som X | `PlayerCircleButton`, 52 dp, samma yta/ring | N3, N5 |
| Befintlig paus/play-logik | `controller.togglePlay()` | N5 |
| Paus-ikon vid spelning, play-ikon vid paus | ikonval på `playing` | N6 (via beskrivningen) |
| Alla tre följer autohide | alla i `OverlayAlpha` | N8 |
| Riktiga touchmål | `clickable` + `focusable` + `contentDescription` | N3, N4, N5, N8 |
| Ingen överlappning med titel/status | 148 dp titelpadding, fast radhöjd 52 dp, statuspillen 96 dp över kanten | N3 (titel) |
| 15 s-gesten kvar | oförändrad 12.6c-kod | hela `PlayerDoubleTapSeekTest` (22) |
| Ingen −10/+10 på pekskärm | raden borta | N1 |
| Live/icke-sökbart spärrat | oförändrade grindar | N9, G16, G17 |
| TV orörd | rad, rail, kanaler, fokus, tid kvar | N10, N11, `PlayerSeekTest` 17, `PlayerSeekTouchTest` 5, `DesignSystemTest` 6 |
| Inget mobil-läckage till TV | musiknot bara när `touchFirst` | N10, N11 |

Test-ID:n: **N** = `PlayerTouchUiTest`, **G** = `PlayerDoubleTapSeekTest`.

---

## 4. Tester

### 4.1 Ny klass: `PlayerTouchUiTest` (11, `sv-w411dp-h891dp`)

| # | Test |
| --- | --- |
| 1 | `the phone has no bottom control bar` |
| 2 | `the phone has no channel buttons even where the shell offers zapping` |
| 3 | `the audio and close buttons share the top corner` (52 dp, klickbara, bredvid varandra, ingen titelöverlappning) |
| 4 | `the audio button opens and closes the track panel` |
| 5 | `the round play button pauses and plays` |
| 6 | `the button shows pause while playing and play when paused` |
| 7 | `a double tap on the round play button never seeks` |
| 8 | `the three buttons hide with the overlay and come back on a tap` |
| 9 | `live on the phone has no rail and the tap seek stays blocked` |
| 10 | `the television keeps its control bar` (TV-qualifiers) |
| 11 | `the television keeps its channel buttons on live` (TV-qualifiers) |

### 4.2 Anpassade tester

* **`PlayerSeekTouchTest` (5):** `touchFirst = true` borttagen och klassen flyttad till
  `sv-w1280dp-h720dp`. Den testar nu railen på TV-vägen – samma fem beteenden (tap, drag, avbrutet
  drag, overlayn kvar under fingret, live utan rail) – i stället för en rail som inte längre finns på
  mobilen. Ingen assertion är ändrad.
* **`PlayerDoubleTapSeekTest` (22):** endast `the tracks panel never seeks` byter knapp från
  `btn_player_tracks` (borttagen på mobil) till `btn_player_audio`. Övriga 21 är orörda och gröna –
  inklusive de två som klickar på `btn_play_pause`, som nu är den runda knappen med samma tag.

### 4.3 Riktade tester

```
~/gradle-lowmem.sh testDebugUnitTest \
  --tests "com.northstream.tv.ui.PlayerTouchUiTest" \
  --tests "com.northstream.tv.ui.PlayerSeekTouchTest" \
  --tests "com.northstream.tv.ui.PlayerDoubleTapSeekTest" \
  --tests "com.northstream.tv.ui.PlayerScreenTest" \
  --tests "com.northstream.tv.ui.PlayerSeekTest" \
  --tests "com.northstream.tv.ui.PlayerVideoScaleTest" \
  --tests "com.northstream.tv.ui.DesignSystemTest" \
  --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 1m 35s` (logg `artifacts/phase-12.6e-targeted3.log`):

| Klass | Tester | Fel |
| --- | --- | --- |
| `PlayerTouchUiTest` | 11 | 0 |
| `PlayerSeekTouchTest` | 5 | 0 |
| `PlayerDoubleTapSeekTest` | 22 | 0 |
| `PlayerScreenTest` | 19 | 0 |
| `PlayerSeekTest` | 17 | 0 |
| `PlayerVideoScaleTest` | 1 | 0 |
| `DesignSystemTest` | 6 | 0 |
| **Summa** | **81** | **0** |

### 4.4 Hela sviten

```
~/gradle-lowmem.sh testDebugUnitTest --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 5m 24s` (logg `artifacts/phase-12.6e-test.log`), räknat ur `TEST-*.xml`:

| | Före fasen (12.6c) | Efter fasen |
| --- | --- | --- |
| Klasser | 107 | **108** |
| Tester | 861 | **872** |
| Fel / errors / skipped | 0 / 0 / 0 | **0 / 0 / 0** |

`+11` tester och `+1` klass är den nya `PlayerTouchUiTest`; inga tester har tagits bort och ingen
befintlig assertion är försvagad.

### 4.5 Justeringar under vägen

1. Första kompileringen föll på ett saknat `click`-import i den nya testfilen – åtgärdat i testet.
2. Första testkörningen hade ett fel: `the tracks panel never seeks` klickade på `btn_player_tracks`,
   som inte längre finns på mobilen. Testet använder nu `btn_player_audio`; produktionen var korrekt.
3. Gradle skrev en rad om att en daemon avslutades vid start; bygget gick igenom och resultatet är
   grönt (samma varning syns i tidigare faser).

---

## 5. Begränsningar och risker

1. **Ingen enhets- eller emulatorverifiering.** Fasen får inte bygga en APK, så knapparnas känsla,
   tumavstånd, landskapsläget och samspelet med systemets kantgester är bara verifierade i
   Robolectric. Ingen skärmbild har tagits och ingen visuell granskning har gjorts.
2. **Ikonbytet är verifierat via beskrivningen, inte på pixlar.** Testet bevisar att beskrivningen
   (och därmed `playing`-läget som styr både ikon och text) växlar mellan paus och play. Att själva
   vektorn ritas rätt är inte pixelgranskat.
3. **Kanal −/+ finns inte längre på mobilen.** Det följer av kravet att hela raden ska bort. På live
   kan kanalbyte fortfarande nås med fjärrkontrollens/tangentbordets kanaltangenter via
   `onPreviewKeyEvent`, men det finns ingen synlig knapp. En framtida fas kan behöva en egen
   kanalväxlare i mobilen.
4. **Ingen dragbar tidslinje eller tid på mobilen.** Absolut sökning är borta; kvar är
   15-sekundersserien. Det är avsiktligt enligt krav 4, men innebär att långa hopp kräver flera tryck.
5. **Statusmeddelandet är inte överlappstestat.** Titelns högerkant är testad mot knapparna; ett
   statusmeddelande ligger 96 dp över underkanten och knappen slutar på ~72 dp, så de möts inte i
   dagens mått. Ingen test skapar en notis för att bevisa det.
6. **Smal telefon.** Panelen behåller 300–400 dp och kläms av förälderns bredd på en 274 dp-skärm.
   Musiknoten gör panelen lättare att nå, men panelens innehåll på mycket smala skärmar är inte
   visuellt granskat.
7. **Fokusring i touchläge.** Panelen tar fortfarande fokus när den öppnas, så stängningsknappen kan
   visas med fokusring även på en telefon. Det är befintligt beteende, inte nytt i fasen.
8. **`PlayerSeekTouchTest` flyttad, inte duplicerad.** Telefonens rail-tap/drag är borta som funktion;
   täckningen gäller nu samma komponent på TV-vägen. Om railen någon gång tas bort även där ska
   testklassen tas bort med den.

---

## 6. Bekräftelse

Ingen APK och ingen release är byggd, inget versionsnummer, `applicationId` eller
signeringsinställning är rörd, och ingenting är committat eller pushat. TV-gränssnittet,
sökreglaget, fokusordningen, kanalbytets fjärrnycklar och 12.6c-gesten är oförändrade.

Fasen stannar här och inväntar granskning och godkännande innan releasearbetet börjar.
