# Fas 12.8 – Tidslinje för pekskärm: implementation

**Typ:** produktionsändring + tester. Ingen ändring av `applicationId`, `versionCode`, `versionName`
eller signering, ingen APK, ingen release, ingen commit och ingen push.

**Resultat:** pekskärmens spelare har en nedre transportrad med den runda paus/play-knappen till
vänster och, för VOD med känd och sökbar längd, förfluten tid, total längd och en dragbar tidslinje.
Tryck söker dit man trycker, drag förhandsvisar och söker **en** gång vid släpp, avbrutet drag söker
inget, och gränserna är `PlaybackController.seekTo`s egna. Live, okänd längd och icke-sökbart får
ingen tidslinje alls. TV/DPAD är oförändrad. Riktade tester i 12.8: **99 tester, 0 fel**. Hela
sviten: **109 klasser / 891 tester / 0 failures / 0 errors / 0 skipped** (`BUILD SUCCESSFUL in
5m 41s`).

> **Efter kompletteringen i fas 12.8c** (se `docs/phase-12.8c-report.md`): fyra tester till (22 i
> `PlayerTimelineTest`), BACK på telefon åtgärdad och buffringspillen följer radens uppmätta höjd vid
> stora textstorlekar. Läget nu: **103 riktade tester** och **109 klasser / 895 tester** i hela
> sviten. Test 11 nedan är rättat: det bevisar inte serienollställningen.

---

## 1. Ändrade filer

| Fil | Ändring |
| --- | --- |
| `ui/player/PlayerSeekRail.kt` | Fyra nya **valfria** parametrar: `tag`, `height`, `thumbSize`, `description`. Defaultvärdena är exakt TV:ns (`player_seek_rail`, 28 dp, 14 dp tumme, `player_seek_rail`-texten) – ingen beteende-, semantik- eller fokusändring för TV. |
| `ui/player/PlayerTimeline.kt` | **Ny.** Tidsetiketter (förfluten vänster, total höger) ovanför `PlayerSeekRail` med taggen `player_timeline_rail` och 40 dp touchhöjd (16 dp tumme). Behållaren har taggen `player_timeline`, etiketterna `player_timeline_elapsed` / `player_timeline_total`. 12.8c: `onExit` skickas vidare till railen, så BACK stänger spelaren. |
| `ui/player/PlayerScreen.kt` | Transportraden på pekskärm: paus/play (52 dp) + tidslinje i samma `Row`, 16 dp över underkanten med `displayCutout`-insets. Ny state `timelineSeekMs`, nya grindar `timelineAvailable`/`timelineEnabled`, nollställning av `seekTaps`, buffringspillen flyttad till 84 dp, konstanter `TIMELINE_CLEARANCE`/`TIMELINE_CONFIRM_MS`. 12.8c: radens höjd mäts (`onSizeChanged`) och `timelineClearance(rowHeight)` håller pillen ovanför den vid stora textstorlekar. |
| `res/values/strings.xml`, `values-sv/strings.xml` | `player_timeline_description` ("Timeline" / "Tidslinje"). |
| `test/.../PlayerTimelineTest.kt` | **Ny,** 18 tester i 12.8 + 4 i 12.8c (22). |
| `test/.../PlayerTouchUiTest.kt` | +1 test för touchgeometrin (radens placering, knappen till vänster om tidslinjen, 16 dp över kanten). |
| `docs/phase-12.8-report.md` | den här rapporten. |

**Inte rörda:** `PlaybackController.kt`, `PlaybackEngine.kt`, `SeekTapAccumulator.kt`,
`Media3PlayerScreen.kt`, `NorthStreamMobileApp.kt`, `PlayerControls`, `PlayerMenus.kt`,
`PlayerFullscreen.kt`, samtliga TV-tester.

---

## 2. Implementation

### 2.1 Transportraden

```
┌────────────────────────────────────────────────────────────┐
│  (X) (♪)                                                    │
│                                                             │
│                                                             │
│  (▶)  00:42 ────────────────────────────────  2:00:00       │
└────────────────────────────────────────────────────────────┘
  16 dp
```

* `Row` i `OverlayAlpha(visible = controlsVisible)`, `BottomStart`, `padding(start = 20, end = 20,
  bottom = 16)` + `windowInsetsPadding(WindowInsets.displayCutout)`.
* Paus/play är oförändrad `PlayerCircleButton` (52 dp, samma ikoner, samma `togglePlay()`), bara
  placerad i raden i stället för ensam i hörnet. Dess underkant ligger nu 16 dp över kanten i
  stället för 20 dp – radens inset.
* Tidslinjen tar resten av bredden (`Modifier.weight(1f)`): på 411 dp blir railen ca 307 dp.

### 2.2 Tidslinjen

`PlayerTimeline(positionMs, durationMs, previewMs, enabled, description, onSeekTo, onPreview,
onSeekingChange)`:

* Etikettrad: `formatClock(previewMs ?: positionMs)` till vänster och `formatClock(durationMs)` till
  höger – samma formatering som TV-raden.
* Railen är `PlayerSeekRail` med ny tagg/höjd/beskrivning: tryck → `onSeekTo(targetAt(x))`, drag →
  `onPreview` + `onSeekingChange(true/false)`, **en** sökning i `onDragEnd`, inget i
  `onDragCancel`, `ProgressBarRangeInfo` och `disabled()` i semantiken.

### 2.3 Sökning och gränser

All sökning går genom `PlaybackController.seekTo`, som nekar live/okänd längd/icke-sökbart och
klämmer till `0 … duration − 1 000 ms`. Ingen söklogik är duplicerad. Etiketten visar det klämda
målet direkt efter en lyckad sökning (`timelineSeekMs`), och faller tillbaka på den pollade
positionen efter 1,5 s så att siffran aldrig studsar tillbaka till den gamla positionen.

`timelineSeekMs` nollställs också vid ett nytt `request`.

### 2.4 Dubbeltryckssökningen

* Railen ligger som barn till videoytan och konsumerar sina egna tryck och drag, så ytans
  `awaitFirstDown()` (okonsumerat) aldrig ser dem: ett tryck på tidslinjen växlar inte overlayn och
  startar ingen serie.
* `seekTaps.reset()` + `seekFeedback = null` körs **både** när ett drag börjar (`onSeekingChange(true)`)
  och när ett tryck söker, så en pågående 15-sekundersserie kan aldrig fortsätta från positionen före
  tidslinjen.
* 12.6c-logiken (`SeekTapAccumulator`, 15 s per tryck, riktningsbyte, 1 s-fönstret) är orörd.

### 2.5 Synlighet

```kotlin
timelineAvailable = touchFirst && !request.isLive && durationMs > 0 &&
                    failure == null && controller.isSeekable
timelineEnabled   = timelineAvailable && seekingAllowed   // seekingAllowed kräver stängd panel
```

| Läge | Tidslinjen |
| --- | --- |
| VOD, känd längd, sökbar | visas, aktiv |
| Live-TV | **ingår inte** – ingen rad, inga etiketter |
| Okänd längd | **ingår inte** (dyker upp när längden är läst, inom ~1 s) |
| `isSeekable = false` | **ingår inte**, och tryck där raden skulle ligga söker inget |
| Track-panelen öppen | **visas men inaktiverad** (`disabled()`, inga drag/tryck) |
| Överlayn gömd | borta ur trädet (samma `OverlayAlpha` som de tre knapparna) |

Autohide: tidslinjen ligger i overlayn, och `seeking` är redan en nyckel i autohide-effekten – ett
drag håller overlayn uppe, och timern startar om vid släpp/avbrott.

### 2.6 Buffringspillen

På pekskärm med synliga kontroller flyttas den från 24 dp till **84 dp** (16 + 52 + 16), så den
aldrig ligger över raden. Statuspillen ligger kvar på 96 dp; tidslinjens överkant är ~76 dp, alltså
20 dp luft.

### 2.7 TV/DPAD

`PlayerControls` komponeras fortfarande bara när `!touchFirst`, med samma rad, kanalknappar,
tidsutskrift, rail, fokuskedja, OK/Enter, BACK och fjärrsökning. `PlayerSeekRail`s defaultvärden är
oförändrade, så TV-railens tagg, höjd, utseende och fokus är exakt som före fasen. Tidslinjen har egna
taggar och `player_seek_rail` förekommer aldrig i pekskärmsvyn.

---

## 3. Tester

### 3.1 Ny klass: `PlayerTimelineTest` (18 i 12.8 + 4 i 12.8c = 22, `sv-w411dp-h891dp`)

| # | Test | Vad den låser |
| --- | --- | --- |
| 1 | `a film shows the elapsed and the total time` | `player_timeline` finns, totalen är `2:00:00`, förfluten tid är en klocka |
| 2 | `the elapsed time follows playback` | tiden rör sig framåt mellan två läsningar och stannar under totalen |
| 3 | `a tap on the timeline seeks there` | ett tryck = en sökning, ≈ halva filmen |
| 4 | `a drag forward previews and seeks once on release` | ett drag = **en** sökning, ≈ 60 % |
| 5 | `a drag back seeks once` | bakåt, ≈ 30 % |
| 6 | `the drag previews the time under the finger` | etiketten visar `1:00:00` under draget, ingen sökning förrän släpp |
| 7 | `a cancelled drag seeks nothing` | avbruten gest söker inget, raden finns kvar |
| 8 | `the timeline clamps at the start and at the end` | exakt `0` och `duration − 1 000` |
| 9 | `the label shows the position after a seek` | `1:00:00` direkt efter sökningen, inte den gamla positionen |
| 10 | `play and pause still work beside the timeline` | `[true, false, true]`, inga sökningar |
| 11 | `a tap on the timeline is not a tap seek on the video` | en sökning, ingen kvittens, overlayn kvar. **Rättelse (12.8c):** testet bevisar *inte* att en pågående 15-sekundersserie nollställs – det fanns ingen serie att nollställa, eftersom tidslinjens tryck aldrig når videoytan. Se `a timeline move ends the running double tap series` nedan |
| 12 | `a double tap on the video still seeks fifteen seconds` | 12.6c orörd: 120 000 → 135 000 |
| 13 | `live television has no timeline` | ingen rad, ingen etikett, ingen `player_seek_rail` |
| 14 | `an unknown duration has no timeline` | ingen rad |
| 15 | `an unseekable film has no timeline` | ingen rad, tryck i botten söker inget |
| 16 | `the track panel leaves the timeline visible but disabled` | syns, `assertIsNotEnabled`, tryck söker inget |
| 17 | `the timeline hides with the overlay and a drag keeps it up` | borta efter 6,5 s, tillbaka vid tap, kvar under 7 s drag, sedan auto-hide igen |
| 18 | `the television keeps its rail and gets no phone timeline` | TV: `player_seek_rail` och `btn_player_tracks` kvar, `player_timeline*` borta |
| 19 | `a timeline move ends the running double tap series` | **12.8c:** en aktiv serie (120 000 → 135 000, kvittens 15 s), tidslinjetryck till 1 800 000, sedan ett nytt dubbeltryck som söker till 1 815 000 och kvitterar 15 s – en fortsättning av den gamla serien hade gett 150 000 och 30 s |
| 20 | `a failed stream has no timeline` | **12.8c:** VOD med känd, sökbar längd visar tidslinjen; vid `failure` finns varken rad, etikett eller rail kvar, bara retry |
| 21 | `the buffering pill clears the measured transport row` | **12.8c:** clearancen är 84 dp vid normal rad (74 dp) och 98 dp vid 2,0× text (90 dp) |
| 22 | `back closes the player while the timeline has the keyboard focus` | **12.8c:** BACK på fokuserad rail stänger spelaren i stället för att sväljas |

### 3.2 Geometri

`PlayerTouchUiTest.the timeline shares the bottom row with the play button` (12:e testet i klassen)
kräver att paus/play ligger till vänster om tidslinjen, att raden håller 16 dp över underkanten och
att hela raden är förankrad i botten.

### 3.3 Riktade tester

```
~/gradle-lowmem.sh testDebugUnitTest \
  --tests "...PlayerTimelineTest" --tests "...PlayerTouchUiTest" \
  --tests "...PlayerSeekTouchTest" --tests "...PlayerSeekTest" \
  --tests "...PlayerDoubleTapSeekTest" --tests "...PlayerScreenTest" \
  --tests "...DesignSystemTest" --no-build-cache
```

`BUILD SUCCESSFUL` (logg `artifacts/phase-12.8-targeted3.log`; efter 12.8c: `artifacts/phase-12.8c-targeted.log`):

| Klass | Tester | Fel |
| --- | --- | --- |
| `PlayerTimelineTest` | 22 | 0 |
| `PlayerTouchUiTest` | 12 | 0 |
| `PlayerSeekTouchTest` | 5 | 0 |
| `PlayerSeekTest` | 17 | 0 |
| `PlayerDoubleTapSeekTest` | 22 | 0 |
| `PlayerScreenTest` | 19 | 0 |
| `DesignSystemTest` | 6 | 0 |
| **Summa** | **103** | **0** |

### 3.4 Hela sviten

```
~/gradle-lowmem.sh clean testDebugUnitTest --no-build-cache
```

`BUILD SUCCESSFUL in 5m 41s` i 12.8 och `in 6m 8s` efter 12.8c (loggar
`artifacts/phase-12.8-test.log` / `artifacts/phase-12.8c-full.log`), räknat ur `TEST-*.xml`:

| | Före fasen | Efter fasen |
| --- | --- | --- |
| Klasser | 108 | **109** (109 efter 12.8c) |
| Tester | 872 | **891** i 12.8, **895** efter 12.8c |
| Failures / errors / skipped | 0 / 0 / 0 | **0 / 0 / 0** |

`+18` är den nya `PlayerTimelineTest` och `+1` är geometritestet i `PlayerTouchUiTest`. Inget test är
borttaget och ingen befintlig assertion är ändrad eller försvagad.

### 3.5 Justeringar under vägen

1. Ett `assertEquals(Long, Long, Long)` finns inte i JUnit – dubbeltryckstestet jämför nu med
   `abs(...) <= 5` och ett tydligt felmeddelande.
2. De två första tidsvisningstesterna krävde `00:00`, men testfaken härleder positionen ur testets
   egen förflutna tid (därför pinnar `PlayerDoubleTapSeekTest` sin bas med `moveTo` före varje gest).
   Testerna låser nu i stället att etiketten är en klocka, att den går framåt och att den exakta tiden
   efter en sökning visas (`1:00:00`). Ingen produktionskod ändrades för detta.

---

## 4. Krav för krav

| Krav | Hur |
| --- | --- |
| Rund paus/play till vänster, 52 dp, oförändrad | samma `PlayerCircleButton`, samma `togglePlay()`, samma ikoner |
| Förfluten tid vänster, total höger | `player_timeline_elapsed` / `player_timeline_total` |
| Dragbar tidslinje under tidsinformationen | `PlayerSeekRail` med `player_timeline_rail` |
| Tillräcklig beröringsyta | 40 dp band kring en 5 dp linje, 16 dp tumme |
| 16 dp över nederkanten + cutout | radens `padding` + `windowInsetsPadding(displayCutout)` |
| Buffringspillen 84 dp, status 96 dp | `TIMELINE_CLEARANCE`, status oförändrad |
| Tryck söker, drag förhandsvisar, en sökning vid släpp, avbrott söker inget | railens befintliga modell; tester 3–9 |
| Klämning 0 … duration − 1 000 | `controller.seekTo`; test 8 |
| Tiden korrekt efter sökning | `timelineSeekMs`; test 9 |
| Ingen dubbeltryckssökning från tidslinjen | konsumtion + test 11 |
| `seekTaps.reset()` vid drag/tryck | `onSeekingChange(true)` och lyckad sökning; **12.8c:** test 19 bevisar serienollställningen (test 11 gjorde det inte) |
| 15-sekunderssökningen intakt | `SeekTapAccumulator` orörd; test 12 + hela `PlayerDoubleTapSeekTest` |
| Endast VOD med känd, sökbar längd | `timelineAvailable`; tester 13–15 |
| Panelen: synlig men inaktiverad | `timelineEnabled`; test 16 |
| Auto-hide, ingen overlay som försvinner under drag | `seeking`-nyckeln; test 17 |
| Inga osynliga touchmål | `OverlayAlpha` tar bort noderna; test 17 |
| Separat `PlayerTimeline`, återanvänd rail | `PlayerTimeline.kt` + parametriserad rail |
| Egna taggar, `player_seek_rail` aldrig på telefon | `player_timeline*`; test 18 + `PlayerTouchUiTest` |
| TV oförändrad | defaultvärden, `!touchFirst`-grinden, orörda TV-sviter |

---

## 5. Begränsningar

1. **Ingen enhets- eller emulatorverifiering.** Ingen APK byggs i fasen, så tumkänsla, dragtröghet
   och landskapslayout är bara verifierade i Robolectric. Ingen skärmbild har tagits.
2. **Tidsvisningen är delvis indirekt testad.** Att etiketten visar exakt den valda positionen efter
   en sökning är exakt testat; att den "rör sig framåt" är testat som förflyttning, eftersom testfaken
   härleder sin position ur testets egen tid.
3. **`isSeekable` är inte observerbar.** Den läses vid komposition; ett statusbyte (READY) utlöser
   recomposition, och `seekTo` nekar ändå. På en enhet som aldrig rapporterar sökbarhet förblir
   tidslinjen dold – vilket är det avsedda säkra beteendet.
4. **Paus/play flyttades 4 dp** (underkant 20 → 16 dp) för att dela radens inset. Storlek, stil,
   ikoner och beteende är oförändrade.
5. **Statuspillen är inte testad mot tidslinjen.** Avståndet är beräknat (radens överkant ~76 dp,
   statuspillen 96 dp) men inget test framkallar en notis.
6. **Panelen kan ligga över radens högra del** på en smal telefon eftersom den är `CenterEnd`; raden
   är då inaktiverad, så ingen gest kan träffa fel.
7. **Ingen RTL-/lokalanpassning** av tidslinjen har granskats utöver de två strängarna.

---

## 6. Bekräftelse

`applicationId`, `versionCode` (8), `versionName` (2.2.1) och signeringen är orörda. Ingen APK, ingen
release, ingen commit och ingen push har gjorts. Fasens ändringar ligger ocommittade i
arbetskatalogen: `PlayerScreen.kt`, `PlayerSeekRail.kt`, de två `strings.xml`, `PlayerTouchUiTest.kt`
samt de nya `PlayerTimeline.kt` och `PlayerTimelineTest.kt`.

Arbetet stannar här och inväntar granskning och godkännande.
