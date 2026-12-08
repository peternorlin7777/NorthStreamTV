# Fas 12.6f – slutgranskning av sökfunktion och pekskärmsgränssnitt

**Typ:** oberoende, read-only granskning. Ingen kod, ingen APK, ingen versionsändring, ingen commit,
ingen push. Inga tester har körts i den här fasen.

**Bedömning: GODKÄND.** Inga blockerande problem hittades.

**Granskat:** produktionskoden i `PlayerScreen.kt`, `Media3PlayerScreen.kt`, `SeekTapAccumulator.kt`,
resurserna (`strings.xml`, `values-sv/strings.xml`, `ic_player_audio.xml`) samt de faktiska
assertionerna i `PlayerTouchUiTest`, `PlayerSeekTouchTest`, `PlayerDoubleTapSeekTest`,
`PlayerScreenTest`, `PlayerSeekTest`, `SeekTapAccumulatorTest`, `PlayerTrackPanelTest`,
`PlayerEndOfPlaybackTest`, `DesignSystemTest`, `PlayerVideoScaleTest`.

**Testunderlag:** `app/build/test-results/testDebugUnitTest/TEST-*.xml` från den senaste fulla
körningen (logg `artifacts/phase-12.6e-test.log`, `BUILD SUCCESSFUL in 5m 24s`). XML:en räknades om
per klass i stället för att lita på sammanräkningen i rapporten:

| | Värde ur XML |
| --- | --- |
| Klasser | 108 |
| Tester | 872 |
| Failures / errors / skipped | 0 / 0 / 0 |

Rapportens siffror i `docs/phase-12.6e-ui-report.md` stämmer med XML:en.

---

## 1. Pekskärmsgränssnittet

### 1.1 Hela den gamla kontrollraden saknas

`PlayerControls` komponeras bara när `failure == null && !touchFirst`
(`PlayerScreen.kt:666`). Alla radens delar – Spår, −10 s, +10 s, kanal −/+, seek rail, tid och
speltid – ligger inne i den funktionen.

*Testbevis:* `PlayerTouchUiTest.the phone has no bottom control bar` kräver att `btn_seek_back`,
`btn_seek_forward`, `btn_player_tracks`, `player_seek_rail`, `btn_channel_prev` och
`btn_channel_next` **inte existerar** (`assertDoesNotExist`) på en telefon, och att de tre nya
knapparna finns i stället.

### 1.2 Kanal upp/ner, tidslinje och gamla sökknappar komponeras inte

Sökning i produktionskoden: taggarna `btn_seek_back`, `btn_seek_forward`, `btn_channel_prev`,
`btn_channel_next` och `btn_player_tracks` förekommer **enbart** på rad 852–903, inne i
`PlayerControls`. Ingen annan komposition skapar dem. Tidsutskriften finns bara i samma funktion och
har ingen egen tagg; att railen och de fyra knapparna är borta täcker kravet.

`PlayerTouchUiTest.the phone has no channel buttons even where the shell offers zapping` bevisar
dessutom att kanalknapparna är borta även när skalet skickar in `onZap` (live), dvs. de är inte bara
villkorligt dolda.

### 1.3 X-knappen fungerar

X komponeras i den övre raden med `onClick = { closePlayer() }` – samma anrop som före fasen, ingen
ny logik. Den är klickbar, 52 dp, har `contentDescription` (`player_close_description`) och
`focusable` + OK/Enter-hantering via den delade `PlayerCircleButton`.

*Testbevis:* `PlayerScreenTest.close button releases the player and returns to the previous screen`
klickar X och kräver både `backCount == 1` och att spelaren släpps; samma test finns för OK-vägen
(`close button is reachable with the d-pad and closes on OK`). På telefon bevisar
`PlayerTouchUiTest.the audio and close buttons share the top corner` att knappen finns, är 52 dp och
har klickåtgärd.

*Observation O2:* själva stängningen är inte testad med telefon-qualifiers – den delade knappen
täcks på TV-vägen, och telefonens test bevisar närvaro/åtgärd, inte att klicket stänger. Kodvägen är
identisk, så det är en täckningslucka, inte en funktionslucka.

### 1.4 Musiknoten öppnar och stänger rätt panel

`onClick = { settingsOpen = !settingsOpen }` (`PlayerScreen.kt:527–530`) och panelen är den befintliga
`PlayerTrackPanel` som redan renderas för `settingsOpen` – samma komposant, samma tagg
`player_settings_panel`, samma innehåll (ljud, undertext, bild), samma stängningsknapp
`btn_close_player_settings`.

*Testbevis:* `PlayerTouchUiTest.the audio button opens and closes the track panel` kräver att panelen
**inte** finns från början, att ett tryck skapar `player_settings_panel`, att panelens egen
stängningsknapp tar bort den utan att stänga spelaren (`backCount == 0`), och att ett nytt tryck på
noten öppnar samma panel igen – dvs. toggle-beteendet.

### 1.5 Paus/play pausar och återupptar

Den runda knappen anropar `controller.togglePlay()` – exakt samma anrop som TV-radens knapp – och
`interactionToken++` som startar om autohide.

*Testbevis:* `PlayerTouchUiTest.the round play button pauses and plays` kräver
`playWhenReadyCalls == [true, false, true]`: förberedelsen startar uppspelning, första trycket pausar,
andra trycket återupptar. Det är ett beteendeassert, inte bara ett klicktest.

### 1.6 Ikonen följer uppspelningstillståndet

`painterResource(if (playing) ic_playback_pause else ic_playback_play)` där `playing = state.isPlaying`,
och beskrivningen väljs av samma boolean (`PlayerScreen.kt:560–576`).

*Testbevis:* `...the button shows pause while playing and play when paused` kräver att beskrivningen
`player_pause_description` finns initialt, `player_play_description` efter ett tryck och
`player_pause_description` igen efter nästa. Eftersom ikon och beskrivning läses ur samma värde är
det ett giltigt indirekt bevis.

*Observation O4:* själva vektorn är inte pixelgranskad – testet ser beskrivningen, inte ritad ikon.

### 1.7 Alla tre följer OverlayAlpha och autohide

X och musiknoten ligger i `OverlayAlpha(visible = controlsVisible || !touchFirst)` – på telefon blir
det exakt `controlsVisible`. Paus/play ligger i `OverlayAlpha(visible = controlsVisible)`. Autohide
styrs av `LaunchedEffect(interactionToken, touchFirst, settingsOpen, seeking)` med 6 000 ms, och
panelen/gesten håller overlayn uppe som förut.

*Testbevis:* `...the three buttons hide with the overlay and come back on a tap` kräver att alla tre
finns, att alla tre är **borta** efter 6,5 s, och att alla tre finns igen med klickåtgärd efter en tap
på `player_surface`.

### 1.8 Inga osynliga touchmål

`OverlayAlpha` komponerar innehållet bara när `visible || alpha > 0.01f`; när alfan har nått 0 tas noderna bort ur trädet i stället för att lämnas kvar som genomskinliga men klickbara. Under själva uttoningen (några hundra millisekunder) ligger knapparna kvar med alpha < 1 – de är då synliga och på väg bort, inte osynliga. Testet ovan kräver `assertDoesNotExist` efter att animationen hunnit klart (6,5 s framflyttade klockor) – inte bara att knappen är osynlig – så en kvarvarande nod skulle fällas.

### 1.9 Ingen överlappning med titel, buffring eller status

* **Titel:** titelns `end`-padding är 148 dp på pekskärm; knapparna börjar på `20 + 52 + 12 + 52 =
  136` dp från högerkanten. Avståndet är 12 dp och oberoende av skärmbredd eftersom båda sidorna är
  fasta.
  *Testbevis:* `...the audio and close buttons share the top corner` kräver
  `title.right <= audio.left` och `audio.right <= close.left` med `getUnclippedBoundsInRoot`.
* **Statusmeddelande:** `BottomStart`, `bottom = 96.dp`. Paus/play slutar på `20 + 52 = 72 dp` över
  underkanten, alltså 24 dp under statuspillen. De kan inte mötas.
* **Buffringsmeddelandet:** `BottomEnd` med `end = Space.xl`, `bottom = Space.xl` (24 dp) på telefon.
  Paus/play ligger i motsatt hörn (`BottomStart`), och X/musiknoten i övre högra hörnet – ingen
  horisontell eller vertikal kollision.

*Observation O3:* titelavståndet är testat; buffrings- och statuspillens avstånd är verifierade i mått
och kod, men inget test skapar en buffring eller en notis för att bevisa det.

### 1.10 Touchmål och tillgänglighet

Alla tre är 52 dp (över rekommenderade 48 dp), har `clickable`, `focusable`, `contentDescription` och
en egen svensk/engelsk beskrivning i båda `strings.xml`. Ikonerna har `contentDescription = null` så
skärmläsaren inte läser dubbelt.

*Testbevis:* `assertWidthIsEqualTo(52.dp)`, `assertHeightIsEqualTo(52.dp)`, `assertHasClickAction`,
samt beskrivningstestet i 1.6.

---

## 2. TV / DPAD

| Krav | Kod | Bevis |
| --- | --- | --- |
| TV använder hela gamla kontrollraden | `if (failure == null && !touchFirst) PlayerControls(...)` (`PlayerScreen.kt:666`) | `PlayerSeekTest` 17/0, `PlayerScreenTest` 19/0, `DesignSystemTest` 6/0 |
| Kanal upp/ner, rail och tidslinje kvar | oförändrade inuti `PlayerControls` (rad 852–903) | `PlayerTouchUiTest.the television keeps its control bar` + `...keeps its channel buttons on live`; `PlayerSeekTest` |
| Musiknoten visas inte på TV | `if (touchFirst && failure == null)` runt noten | båda TV-testerna kräver `btn_player_audio` = `assertDoesNotExist` |
| Fokusordning oförändrad | `LaunchedEffect(windowFocused)`, `controlsVisible`-effekten och `settingsOpen`-effekten är bara guardade med `!touchFirst` för de nya telefonfallen; `closeFocus`/`playFocus`/`settingsFocus` som förut | `PlayerScreenTest.close button is reachable with the d-pad…` (kräver `assertIsFocused` efter autohide), `PlayerSeekTest` (fokuskedjan) |
| OK/Enter oförändrat | `PlayerCircleButton` behåller X:ets tidigare `onPreviewKeyEvent`-gren oförändrad | `PlayerScreenTest` OK-vägen; `DesignSystemTest` |
| BACK oförändrat | `BackHandler` med `if (settingsOpen) settingsOpen = false else closePlayer()` orörd | `PlayerScreenTest.back gesture uses the same close path`, `PlayerSeekTest` |
| Fjärrkontrollens sökning oförändrad | radens tangenter (`SeekForward`/`SeekBackward`/piltangenter) orörda; gesten är `pointerInput(touchFirst, settingsOpen)` och returnerar direkt när `!touchFirst` | `PlayerSeekTest` 17/0 |

X:ets fokusrequestrar flyttades in i den delade komposanten, men ligger kvar i samma kedja
(`focusRequester(f) … focusProperties … graphicsLayer … onFocusChanged`) och fokustesterna är gröna,
så fokusbeteendet är oförändrat.

### 2.1 Flytten av `PlayerSeekTouchTest` har inte försvagat TV-täckningen

Diffen mot före fasen är exakt tre saker: dokumentationen, `qualifiers = "sv-w1280dp-h720dp"` och att
`touchFirst = true` togs bort ur `render`. **Ingen assertion är ändrad och inget test är borttaget** –
fortfarande fem tester, alla gröna. De kör nu samma fem beteenden (tap, drag, avbrutet drag, overlayn
kvar under fingret, live utan rail) mot den rail som TV fortfarande komponerar.

Den enda täckning som försvann är telefonens rail-tap/drag, som är en **borttagen funktion** enligt
godkänd spec – inte en försvagning av ett kvarvarande beteende. TV:ns rail via fjärrkontroll täcks
dessutom av `PlayerSeekTest`.

---

## 3. Sökfunktionen (12.6c + 12.6e)

| Krav | Kod | Bevis |
| --- | --- | --- |
| 2 tryck = 15 s | `SeekTapAccumulator`: steg 1 ger inget mål, steg 2 ger `±15 000` | `a right double tap seeks fifteen seconds forward`, `a left double tap seeks fifteen seconds back`, `the second press starts the series one step forward` |
| 3 tryck = 30 s | steg 3 → `±30 000` | `the third press adds a step without a new double tap`, `every press up to seven adds another fifteen seconds` |
| 4 tryck = 45 s | steg 4 → `±45 000` | samma tabelltest (`every press up to seven…`), `seven right presses add up to ninety seconds` |
| Varje ytterligare tryck +15 s | steg n → `(n−1) × 15 000`, klampat mot mål/gränser | `every press up to seven adds another fifteen seconds`, `the same press table works to the left` |
| Riktningsbyte från senaste logiska mål | ackumulatorn räknar om från `targetMs`, inte från spelarens position | `a direction change turns from the last logical target` (båda filerna) |
| 1 s inaktivitet avslutar serien | `SEEK_TAP_SEQUENCE_WINDOW_MS = 1_000`, `press()` startar om vid överskriden lucka | `a quiet second ends the series`, `a pause after a direction change still ends the series`, `the series continues at exactly one second`, `one millisecond more ends the series`, `the pair window is measured from the release to the next press` |
| Knapparna utlöser inte sökning | alla tre är `clickable`-barn till ytan och konsumerar nertrycket; gesten kräver `awaitFirstDown()` (dess default är `requireUnconsumed = true`, `PlayerScreen.kt:399`); panelen stänger dessutom av gesten (`!settingsOpen`) | `a double tap on the round play button never seeks` och `a double tap on a control never seeks` (paus/play), `the tracks panel never seeks`. X och musiknoten: se O1 |
| Live och icke-sökbart spärrat | `if (currentSeekingAllowed && controller.isSeekable)` (`PlayerScreen.kt:404`); `currentSeekingAllowed` är false för live/okänd duration | `live television is ignored`, `an unseekable film is ignored`, `a live stream with a dvr window is still ignored`, `the television gets no seek from a double tap`; `PlayerTouchUiTest.live on the phone has no rail and the tap seek stays blocked` |

Sökningen påverkades inte av 12.6e: gesten, ackumulatorn och grindarna är orörda, och alla 22
gesttester plus 21 ackumulatortester är gröna.

---

## 4. Tester och regression

### 4.1 Assertionerna är lästa, inte bara räknade

De nya testerna kräver beteenden, inte bara närvaro: `playWhenReadyCalls == [true, false, true]`,
`seekPositions.isEmpty()`, `assertDoesNotExist` efter autohide, `title.right <= audio.left`,
`backCount == 0` när panelen stängs, och dubbeltryck med `doubleClick(center)` som måste lämna
`seekPositions` tom. Inget av de nya testerna är ett rök-test som går igenom även om funktionen är
borta – motsatsen gäller: de skulle fälla den gamla kontrollraden om den kom tillbaka på mobilen och
fälla en musiknot som dök upp i TV-läget.

### 4.2 Inget borttaget, inget försvagat

| Klass | Före fasen | Efter | Kommentar |
| --- | --- | --- | --- |
| `PlayerDoubleTapSeekTest` | 22 | 22 | endast ett test byter tagg från `btn_player_tracks` till `btn_player_audio`; övriga assertions orörda |
| `PlayerSeekTouchTest` | 5 | 5 | endast `touchFirst`/qualifiers/dok; alla fem assertionerna identiska |
| `PlayerScreenTest` | 19 | 19 | oförändrad |
| `SeekTapAccumulatorTest` | 21 | 21 | oförändrad |
| `PlayerSeekTest` | 17 | 17 | oförändrad |
| `PlayerTrackPanelTest` | 8 | 8 | oförändrad |
| `PlayerEndOfPlaybackTest` | 9 | 9 | oförändrad |
| `DesignSystemTest` | 6 | 6 | oförändrad |
| `PlayerTouchUiTest` | – | **11** | ny |

872 = 861 + 11, och `git status` visar inga borttagna filer. Den enda ändringen i ett befintligt test
är den motiverade taggbytet i `PlayerDoubleTapSeekTest` (den gamla taggen finns inte längre på
mobilen); testet mäter fortfarande exakt samma sak – att panelen inte söker.

### 4.3 Täckning mot kraven

Varje krav i uppdraget har minst ett test eller en uttalad kodverifiering, med undantag för de tre
punkterna i O1–O3 (X/musiknot som inte söker, X som stänger på telefon, pillernas överlapp).

---

## 5. Blockerande problem

**Inga.**

Inget krav är obefintligt i koden, ingen gammal funktion har läckt tillbaka in på pekskärmen, inget
TV-beteende är ändrat, och inget test är borttaget eller tömt.

---

## 6. Icke-blockerande observationer

| # | Observation | Risk | Förslag |
| --- | --- | --- | --- |
| O1 | Inget test bevisar att **X** och **musiknoten** inte utlöser sökning; bara paus/play är testad. | Låg. Alla tre är samma komposant med `clickable`, som konsumerar nertrycket, och panelen stänger av gesten. | Ett test: dubbelklicka på `btn_player_audio` och kräv `seekPositions.isEmpty()` + ingen `seek_feedback`. |
| O2 | X:ets stängning är inte testad med telefon-qualifiers. | Låg. Samma `onClick` och samma komposant som TV-testet klickar. | Ett telefon-test som klickar `btn_close_player` och kräver `backCount == 1`. |
| O3 | Buffrings- och statuspillens avstånd till paus/play är verifierat i mått (96 dp / 24 dp mot 72 dp), inte med ett test. | Låg. Avstånden är fasta. | Ett test som framkallar en notis och jämför bounds, om man vill låsa det. |
| O4 | Ikonbytet är verifierat via `contentDescription`, inte på pixlar. | Låg. Ikon och text styrs av samma `playing`-värde. | Skärmbildsverifiering på enhet i en senare fas. |
| O5 | Knapparna använder `windowInsetsPadding(displayCutout)` men buffrings-/statuspillerna gör det inte. Vid en sidocutout flyttas knapparna in medan pillerna ligger kvar. | Låg, befintligt mönster; ingen vertikal kollision. | Overväg samma inset på pillerna i en framtida putsfas. |
| O6 | `closeFocus.requestFocusWhenReady()` körs även på pekskärm (i autohide-effekten och i `windowFocused`-effekten) och gör då 15 misslyckade försök eftersom X är borta. | Försumbar; ~240 ms koroutin, inget synligt. | Guarda med `!touchFirst` om man vill slippa bruset. |
| O7 | Panelens stängningsknapp tar fokus även på pekskärm, så fokusringen kan synas vid touch. | Kosmetisk, befintligt sedan tidigare faser. | Redan noterad i inventeringen; ingen åtgärd i denna fas. |
| O8 | På en telefon med tangentbord/fjärrkontroll finns ingen fokuserad nod initialt, eftersom fokusförsöken mot radens noder hoppas över. | Låg; `touchFirst` sätts bara av mobilskalet, och TV-skidt skickar aldrig parametern. | Ingen åtgärd; dokumenterat. |
| O9 | `PlayerSeekTouchTest` behåller sitt namn trots att den nu testar TV-vägen. | Ingen; namnet är dokumenterat i filens doc-kommentar och bevarar spårbarheten mot fas 10.14. | Låt namnet vara. |

---

## 7. Granskade filer

**Produktion:** `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt`,
`app/src/main/java/com/northstream/tv/ui/player/Media3PlayerScreen.kt`,
`app/src/main/java/com/northstream/tv/ui/player/SeekTapAccumulator.kt`,
`app/src/main/res/drawable/ic_player_audio.xml`,
`app/src/main/res/values/strings.xml`, `app/src/main/res/values-sv/strings.xml`.

**Tester:** `PlayerTouchUiTest.kt`, `PlayerSeekTouchTest.kt`, `PlayerDoubleTapSeekTest.kt`,
`PlayerScreenTest.kt`, `PlayerSeekTest.kt`, `SeekTapAccumulatorTest.kt`, `PlayerTrackPanelTest.kt`,
`PlayerEndOfPlaybackTest.kt`, `DesignSystemTest.kt`, `PlayerVideoScaleTest.kt`.

**Underlag:** `app/build/test-results/testDebugUnitTest/TEST-*.xml` (108 klasser / 872 tester / 0 fel),
`artifacts/phase-12.6e-test.log`, `docs/phase-12.6e-ui-report.md`,
`docs/phase-12.6e-ui-inventory.md`, `docs/phase-12.6d-review.md`.

---

## 8. Begränsningar

1. Granskningen är **statisk kodläsning plus XML-resultat**. Inga tester har körts i denna fas och
   ingen enhet/emulator har använts, så inget beteende är observerat live.
2. Ingen visuell granskning och ingen skärmbild: knapparnas placering, ikonernas utseende och
   läsbarheten på smala skärmar är bedömda ur mått och kod.
3. Robolectric kör i touch mode, vilket är känt och dokumenterat i `PlayerScreenTest`; OK/Enter på X
   är därför klickat, inte tangenttryckt, i testerna.
4. XML:en kommer från den senaste fulla körningen i den här arbetskatalogen. Den har inte
   reproducerats i fasen, enligt uppdraget att inte köra tester utan konkret behov.

---

## 9. Bekräftelse

Ingen kod är ändrad, ingen APK är byggd, inget versionsnummer, `applicationId` eller
signeringsinställning är rörd, och ingenting är committat eller pushat. Granskningen stannar här och
inväntar beslut.
