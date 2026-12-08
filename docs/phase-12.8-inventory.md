# Fas 12.8 – Inventering: tidslinje för pekskärm

**Typ:** read-only inventering och förslag. Ingen produktionskod, inga tester, inga versioner och
ingen APK är ändrade; inget är committat eller pushat.

**Kort slutsats:** kravet går att bygga utan att röra `PlaybackController`, `PlaybackEngine`,
`SeekTapAccumulator`, TV-raden eller dubbeltryckssökningen. Den befintliga `PlayerSeekRail` har redan
exakt den sökmodell som behövs (tryck = position, drag = förhandsvisning + en sökning vid släpp,
gränser via `controller.seekTo`), men den är dimensionerad och taggad för TV. Rekommendationen är att
**parametrisera railen** (tagg, höjd, beskrivning) med oförändrade defaultvärden och sätta den i en ny
`PlayerTimeline`-behållare med tidsetiketter, komponerad endast på pekskärm. Tidslinjen ska **döljas
helt** när längd eller sökbarhet saknas (live, okänd längd, icke-sökbart) – aldrig visas som en falsk
eller död yta.

---

## 1. Nuläge: position och längd

| Data | Källa | Uppdatering |
| --- | --- | --- |
| `positionMs` | `controller.positionMs` (`PlaybackEngine.positionMs`) | `LaunchedEffect(controller, controlsVisible)` pollar **en gång per sekund, bara medan overlayn syns** |
| `durationMs` | `controller.durationMs`, `coerceAtLeast(0)` | samma poll-loop |
| spelstatus | `controller.state` (`StateFlow`) | `collectAsState`, reaktiv |
| sökbarhet | `controller.isSeekable` → `engine.isSeekable` (default `durationMs > 0`) | **getter, inte state** – läses vid behov, ingen recomposition när den flippar |
| sparat läge | `onProgress` + `saveProgress` var 5:e sekund | oförändrat |

Slutsats: det finns redan en färdig positions-/längdmodell i `PlayerScreen` som tidslinjen kan läsa
utan nya datakällor. Att pollingen bara går medan overlayn syns är rätt för en tidslinje som ligger i
overlayn.

`PlaybackState` har också ett `positionMs`-fält, men overlayn använder det inte; tidslinjen bör
 fortsätta med `controller.positionMs` så att alla siffror kommer från samma källa som TV-raden.

---

## 2. Befintliga, återanvändbara delar

| Komponent | Fil | Kan återanvändas? |
| --- | --- | --- |
| `PlayerSeekRail` | `ui/player/PlayerSeekRail.kt` | **Ja, med parametrar.** Tryck → `onSeekTo(targetAt(x))`, drag → förhandsvisning via `onPreview`, `onSeekingChange(true/false)`, en sökning vid släpp, avbrutet drag söker inget, `ProgressBarRangeInfo` + `disabled()` i semantiken, fokusring och piltangenter för TV. Fast 28 dp höjd, fast tagg `player_seek_rail`, fast beskrivning `player_seek_rail`. |
| `PlayerControls` (TV-raden) | `PlayerScreen.kt:790` | Nej – den är TV:ns fokuskedja. Ska lämnas orörd. |
| `formatClock(millis)` | `PlayerScreen.kt:1103` | **Ja.** `mm:ss` under en timme, `h:mm:ss` över. |
| `seekPreviewMs` / `seeking` | `PlayerScreen.kt:166–168` | **Ja.** Redan host-ägd state som railen rapporterar in i; `seeking` håller overlayn uppe under drag. |
| `SeekFeedbackPill` | `PlayerScreen.kt` | Nej – hör till dubbeltryckssökningen. |
| `player_time` (`%1$s / %2$s`) | `strings.xml` | Endast om en etikett ska vara kombinerad; förslaget använder två separata texter (vänster/höger). |
| `Type.numeric`, `Glass`, `Accent`, `Radius` | designsystemet | Ja, samma glasstil som övriga overlayn. |

Det finns **ingen** Material3-`Slider` i projektet och ingen sådan användning i övriga skärmar.
Rekommendationen är att inte införa en ny komponentstil: återanvänd railens utseende och beteende.

---

## 3. Sökmodellen som måste återanvändas

`PlaybackController.seekTo(positionMs): Boolean`

1. nekar när `closed` eller `liveStream`,
2. nekar när `durationMs <= 0`,
3. nekar när `!engine.isSeekable`,
4. klämmer målet till `0 .. duration − SEEK_END_GUARD_MS` (1 000 ms) och skickar till engine,
5. returnerar `true`/`false`.

Dubbeltryckssökningen använder samma klämning genom `maxMs = duration − SEEK_END_GUARD_MS` och
`minMs = 0`, och läser grindarna vid **tryckögonblicket** via `currentSeekingAllowed`
(`!isLive && durationMs > 0 && failure == null && !settingsOpen`) plus `controller.isSeekable`.

Tidslinjen ska därför:

* anropa `controller.seekTo(...)` för både tryck och släpp – aldrig `engine.seekTo`,
* visa förhandsvisning med samma klämning som railen (`targetAt` klämmer fraktionen 0..1; `seekTo`
  klämmer millisekunderna),
* inte själv avgöra sökbarhet, utan bara fråga `seekingAllowed && controller.isSeekable`.

Därmed är gränserna vid början och slutet identiska med TV-railens och dubbeltryckssökningens
(0 respektive 1 s före slutet), utan ny logik.

---

## 4. Gestkonflikt: tidslinje vs. dubbeltryck på videon

Ytan har en `pointerInput` på rot-`Box`en (`PlayerScreen.kt:392`) med `awaitEachGesture` +
`awaitFirstDown()` (default `requireUnconsumed = true`) och `waitForUpOrCancellation()`. Den räknar
bara en **okonsumerad** nedtryckning som en tap, och en tap som inte blir en sökning växlar overlayn.

Tidslinjen blir ett **barn** till samma `Box` och ligger ovanpå videon. Compose kör Main-fasen
innerst först, så railens egna detektorer (drag + tap ur `PlayerSeekRail`) ser händelsen före ytan:

* `detectTapGestures` konsumerar ned- och upphändelsen → ytans `awaitFirstDown()` får inget
  okonsumerat nedtryck och varken söker eller växlar overlayn.
* `detectDragGestures` konsumerar rörelserna → ytans `waitForUpOrCancellation()` returnerar `null`
  och gesten avbryts utan tap.
* Samma mekanism är redan bevisad för de runda knapparna: `PlayerTouchUiTest` och
  `PlayerDoubleTapSeekTest` visar att ett dubbeltryck på paus/play varken söker eller visar kvittens.

Riskerna som återstår och som måste låsas med tester:

1. att ett **dubbeltryck på tidslinjen** råkar bli två sökningar (acceptabelt men ska vara avsiktligt:
   två tryck på samma x ger samma mål) eller startar en +15 s-serie (får inte ske),
2. att en **tap på tidslinjen** växlar overlayn (får inte ske),
3. att ett **drag som börjar på videon och slutar över tidslinjen** – ytan får aldrig tolka det som
   en tap; befintlig logik gör det redan, men ett test bör låsa det.

Rekommendation: lägg tidslinjen i overlayn (som redan har `seeking`-grinden) och låt railens
detektorer konsumera; lägg **ingen** extra `clickable` på behållaren, eftersom den skulle kunna
konkurrera med railens tap-detektor.

---

## 5. Visning och döljning

* Tidslinjen ska ligga i `OverlayAlpha(visible = controlsVisible)` – exakt som paus/play-knappen –
  så att den följer autohide (6 000 ms), försvinner ur trädet när alfan når 0 och kommer tillbaka vid
  en tap på videon.
* `seeking` (som railen redan rapporterar via `onSeekingChange`) är en nyckel i autohide-effekten:
  ett drag håller overlayn uppe hur länge som helst. Ingen ny mekanism behövs.
* Track-panelen: `seekingAllowed` är redan `false` när panelen är öppen. TV-raden byter då ut railen
  mot en statisk linje (`PlayerControls` komponerar `PlayerSeekRail` bara när `seekingAllowed`).
  Rekommendation för pekskärmen: **behåll tidslinjen synlig men inaktiv** – längden är känd och
  sökbar, det är bara panelen som tillfälligt äger skärmen – så att layouten inte hoppar när panelen
  stängs. Den ska ha `disabled()` i semantiken och inte ta emot drag.
* När overlayn är gömd ska tidslinjen vara borta ur trädet – inga osynliga touchmål.

---

## 6. Placering, mått och kollisioner

Telefonen är immersiv: `PlayerFullscreen` gömmer systemets status- och navigationsrader
(`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`). Det finns alltså ingen fast navigationsyta, men den
transienta svep-zonen längst ned bör undvikas, och `WindowInsets.displayCutout` måste respekteras i
landskap (notch på sidan).

**Förslag: en nedre transportrad (52–56 dp hög) i stället för att stapla allt på höjden**

```
┌────────────────────────────────────────────────────────────┐
│  (X) (♪)                                     (top, 16/20)   │
│                                                            │
│                                                            │
│  (▶)   00:42 ────────────────────────────────  2:00:00     │
└────────────────────────────────────────────────────────────┘
  16 dp från underkant
```

* Vänster: den befintliga runda paus/play-knappen (52 dp), oförändrad storlek och stil.
* 12 dp mellanrum.
* Resten: en kolumn med tidsetiketter (förfluten tid vänster, total längd höger, `Type.numeric`) och
  under dem själva railen med **40 dp touchhöjd** (5 dp linje centrerad, 14 dp tumme).
* Yttre marginal: `start = 20 dp`, `end = 20 dp`, `bottom = 16 dp`, plus
  `windowInsetsPadding(WindowInsets.displayCutout)`.
* På en 411 dp-bred telefon blir railen ca **307 dp** bred – fortfarande ett brett dragområde.

Kollisioner och vad som måste justeras:

| Element | Nu | Konflikt | Åtgärd |
| --- | --- | --- | --- |
| Paus/play | `BottomStart`, 20 dp | ligger i samma rad som tidslinjen | flyttas in i transportraden, samma 52 dp; `padding(bottom = 16)` |
| Buffringspillen | `BottomEnd`, `Space.xl` (24 dp) | hamnar under/över tidslinjens högerände | flyttas upp till `bottom = 84 dp` (16 + 52 + 16) |
| Statusmeddelandet | `BottomStart`, `bottom = 96 dp` | tidslinjens överkant är 68 dp | **ingen ändring** (28 dp luft) |
| Sök-kvittensen | `CenterStart/End` | ingen | ingen ändring |
| Titelblocket | topp | ingen | ingen ändring |
| Track-panelen | `CenterEnd` | ligger över höger halva | accepterat; panelen är modal och railen inaktiv |
| Skärmkanter/cutout | – | notch i landskap | `displayCutout`-insets på raden |

Alternativet – att lägga tidslinjen **ovanför** den runda knappen – kräver att knappen, buffrings-
och statuspillerna flyttas upp 60–70 dp och ger en smalare yta. Det rekommenderas inte.

---

## 7. Live, okänd längd och icke-sökbart: dölj eller inaktivera?

| Fall | Beteende idag (TV) | Rekommendation för pekskärm |
| --- | --- | --- |
| Live | ingen rail; tiden visar `live` | **Dölj hela tidslinjen** (även etiketterna). Titelblocket visar redan `LIVE`. |
| VOD, längd ännu okänd (första ~1 s) | ingen rail | **Dölj** tills `durationMs > 0`; den dyker upp inom en sekund. |
| VOD, längd känd men `isSeekable = false` | rail med `disabled()` | **Dölj** – en död progressbar ser ut som en fungerande tidslinje. |
| Panel öppen | statisk linje (ingen rail) | **Visa men inaktivera** (layouten ska inte hoppa). |

Motivering: kravet säger uttryckligen att live och icke-sökbart inte får få en falsk eller fungerande
tidslinje. En inaktiv rad med 00:00/00:00 eller en låst rad är lätt att läsa som ett fel. Att dölja
hela raden är det säkraste och billigaste; när längden är känd och sökbar finns inget skäl att dölja.

---

## 8. TV/DPAD lämnas oförändrat

* Ny komposition grindas med `touchFirst && failure == null` – exakt samma mönster som de tre runda
  knapparna och musiknoten.
* `PlayerControls` (rad, kanalknappar, tid, rail, fokuskedja) rörs inte; den komponeras fortsatt bara
  när `!touchFirst`.
* `PlayerSeekRail` behåller **oförändrade defaultvärden**: tagg `player_seek_rail`, 28 dp höjd,
  beskrivning `player_seek_rail`, fokusring. Alla TV-tester (`PlayerSeekTouchTest` 5,
  `PlayerSeekTest` 17, `PlayerDoubleTapSeekTest` 22, `DesignSystemTest` 6) ska fortsätta gälla utan
  ändring.
* Tidslinjen får en **egen tagg** (`player_timeline*`), så `PlayerTouchUiTest`:s befintliga krav att
  `player_seek_rail` inte finns på telefon förblir sant och meningsfullt.
* Ingen ny fokusnod skapas på pekskärm; inga fokusförsök läggs till (12.6e-guarderna är kvar).

---

## 9. Rekommenderad implementation

### 9.1 Filer

| Fil | Ändring |
| --- | --- |
| `ui/player/PlayerSeekRail.kt` | Nya valfria parametrar med oförändrade defaults: `tag: String = "player_seek_rail"`, `height: Dp = RAIL_HEIGHT`, `description: String = …`, `thumbSize: Dp = THUMB_SIZE`, `accessibilityRange: Boolean` (TV behåller allt). Ingen beteendeändring för TV. |
| `ui/player/PlayerTimeline.kt` | **Ny.** Behållare: rad med tidsetiketter + `PlayerSeekRail` (tagg `player_timeline_rail`, höjd 40 dp) och en `contentDescription` (`player_timeline_description`). Tar `positionMs`, `durationMs`, `previewMs`, `enabled`, `onSeekTo`, `onPreview`, `onSeekingChange`, `modifier`. |
| `ui/player/PlayerScreen.kt` | Komponera tidslinjen i overlayn på pekskärm; flytta in paus/play i transportraden; flytta buffringspillen; ny `timelineSeekMs`-state för korrekt tid efter sökning; nollställ `seekTaps`/kvittensen när tidslinjen söker. Inga ändringar i `PlayerControls`. |
| `res/values/strings.xml`, `values-sv/strings.xml` | `player_timeline_description` ("Tidslinje" / "Timeline"). Inga andra strängar behövs; `player_live` finns. |
| `test/.../PlayerTimelineTest.kt` | **Ny testklass** (se avsnitt 10). |
| `test/.../PlayerTouchUiTest.kt` | Endast om paus/play flyttas: bounds-testet uppdateras (knappen ligger kvar nere till vänster, men ovanför/ihop med raden). |

**Rörs inte:** `PlaybackController.kt`, `PlaybackEngine.kt`, `SeekTapAccumulator.kt`,
`Media3PlayerScreen.kt`, `NorthStreamMobileApp.kt`, `PlayerControls`, TV-testerna.

### 9.2 State och flöde

```
timelineVisible = touchFirst && failure == null && !request.isLive && durationMs > 0
timelineEnabled = seekingAllowed && controller.isSeekable
                     (seekingAllowed = !isLive && durationMs > 0 && failure == null && !settingsOpen)

visad position = timelineSeekMs ?: seekPreviewMs ?: positionMs
```

* Vid tryck/släpp: `if (controller.seekTo(target)) { timelineSeekMs = target; seekTaps.reset();
  seekFeedback = null; interactionToken++ }`.
* `timelineSeekMs` nollas när den pollade positionen ligger inom ~1,5 s från målet (sökningen har
  landat) eller efter en kort timeout – annars kan en långsam sökning visa fel siffra för länge.
* `seekTaps.reset()` är viktigt: annars kan en tap inom 1 s efter ett drag fortsätta en gammal serie
  från en position som pollades före sökningen.
* `onSeekingChange(true)` håller overlayn uppe under draget – återanvänd `seeking`.
* Ingen ny fokusnod, ingen ny key-hantering, ingen ändrad autohide-tid.

### 9.3 Varför inte en helt ny rail

En separat dragimplementation skulle duplicera klämning, förhandsvisning, avbrutet drag och
semantik – exakt de beteenden som redan är testade på TV. Parametrisering är den minsta ändringen som
ger pekskärmen rätt storlek och tagg utan att TV-beteendet rörs.

---

## 10. Testplan

Ny klass `PlayerTimelineTest` (`@Config(qualifiers = "sv-w411dp-h891dp")`, `touchFirst` via
`Media3PlayerScreen` som mobilskalet), plus två kompletteringar i `PlayerTouchUiTest`.

| # | Test | Förväntan |
| --- | --- | --- |
| T1 | `a film shows the elapsed and the total time` | `player_timeline`, `player_timeline_elapsed` `00:00`, `player_timeline_total` `2:00:00` (7 200 000 ms) |
| T2 | `a tap on the timeline seeks there` | ett tryck i mitten → exakt en `seekPositions`, ≈ halva längden (±1 %) |
| T3 | `a drag forward previews and seeks once on release` | 20 % → 60 % → en sökning vid släpp, ≈ 60 % |
| T4 | `a drag back seeks once` | 80 % → 30 % → en sökning, ≈ 30 % |
| T5 | `the drag previews the time under the finger` | etiketten visar förhandsvisad tid under draget och positionen efter |
| T6 | `the start and the end are clamped` | drag till x = 0 → 0; till x = bredd → `duration − 1 000` |
| T7 | `the elapsed time follows playback` | efter en sekund/poll visar etiketten nästa värde |
| T8 | `play and pause still work beside the timeline` | `playWhenReadyCalls == [true,false,true]`, inga sökningar |
| T9 | `a double tap on the video still seeks fifteen seconds` | oförändrad 12.6c-serie |
| T10 | `a tap on the timeline does not start a tap seek` | ingen `seek_feedback`, ingen extra sökning utöver positionen |
| T11 | `the timeline never appears on live` | `player_timeline` finns inte, ingen `player_seek_rail` |
| T12 | `an unknown duration has no timeline` | duration 0 → ingen tidslinje |
| T13 | `an unseekable film has no timeline` | `RecordingPlayer.seekable = false` → ingen tidslinje, inga sökningar |
| T14 | `the track panel leaves the timeline visible but disabled` | noden finns, `assertIsNotEnabled`, drag söker inte |
| T15 | `the timeline hides with the overlay and a drag keeps it up` | efter 6,5 s borta; drag → kvar; släpp → borta igen |
| T16 | `the television keeps its rail and gets no phone timeline` | TV: `player_seek_rail` finns, `player_timeline` finns inte |
| A1 | `PlayerTouchUiTest`: uppdaterad geometri | paus/play 52 dp kvar nere till vänster, ingen överlappning med tidslinjen |
| A2 | `PlayerTouchUiTest`: `the phone has no bottom control bar` | `player_seek_rail` fortfarande borta (ny tagg på tidslinjen) |

Befintliga klasser som ska vara **orörda och gröna**: `PlayerSeekTouchTest` (5),
`PlayerSeekTest` (17), `PlayerDoubleTapSeekTest` (22), `PlayerScreenTest` (19), `DesignSystemTest` (6),
`SeekTapAccumulatorTest` (21). Utgångsläge: **108 klasser / 872 tester**. Efter implementation
förväntas ca **109 klasser / 888 tester** (16 nya + 2 uppdaterade).

---

## 11. Risker

| # | Risk | Sannolikhet | Påverkan | Motåtgärd |
| --- | --- | --- | --- | --- |
| R1 | Drag/tap på tidslinjen läcker till videoytans tap/dubbeltryck | Medel | Fel sökning eller overlay som växlar mitt i ett drag | Tester T2/T3/T10 + att railen konsumerar; ingen extra `clickable` på behållaren |
| R2 | Två sökningar per drag | Låg | Hopp, hackig upplevelse | Railen söker bara i `onDragEnd` (befintligt beteende); T3 verifierar `size == 1` |
| R3 | Overlayn hinner fade:a under ett drag | Låg | Tidslinjen försvinner under fingret | `seeking` är redan nyckel i autohide-effekten; T15 |
| R4 | Fel tid efter sökning (pollad position ligger efter) | Medel | Siffran studsar tillbaka | `timelineSeekMs` + tolerans/timeout; T5/T6 |
| R5 | Gammal dubbeltrycksserie fortsätter efter ett drag | Medel | +15 s från fel bas | `seekTaps.reset()` vid lyckad tidslinjesökning; test i `PlayerTimelineTest` |
| R6 | Tidslinje på live/okänd längd ser fungerande ut | Låg | Vilseledande UI | Dölj helt (avsnitt 7); T11–T13 |
| R7 | Kollision med buffrings-/statuspill eller navigationssvep | Medel | Överlapp eller missade tryck | Transportrad 16 dp över kanten, buffring flyttas till 84 dp, `displayCutout`-insets; A1 |
| R8 | TV-beteende ändras av parametriseringen | Låg | Fokus-/testregression | Defaultvärden identiska; hela TV-sviten orörd; T16 |
| R9 | `isSeekable` är inte observerbar | Låg | Tidslinjen kan bli kvar dold/tänd till nästa recomposition | Läses vid komposition; statusbyten (READY) utlöser recomposition; `seekTo` nekar ändå |
| R10 | Railen blir för smal på smala telefoner | Låg | Svårt att träffa exakt | 307 dp på 411 dp; tummen 14 dp; tap tolereras med ±1 % i test |

---

## 12. Begränsningar i inventeringen

1. Ingen kod, inga tester, ingen APK och ingen version är ändrad; inget är committat eller pushat.
2. Måtten är härledda ur koden (dp-värden, 411 × 891 dp-telefon), inte mätta på en enhet. Ingen
   skärmbild har tagits och ingen emulator-/enhetskörning har gjorts i denna fas.
3. `isSeekable` antas flippa till `true` när Media3 får en tidslinje (READY). Det är engine-kontraktet
   (`durationMs > 0`) men inte verifierat mot en riktig ström i denna fas.
4. Testplanen är ett förslag; exakta testnamn och toleranser kan justeras vid implementation.
5. Ingen bedömning av hur tidslinjen känns med tummen (drag-tröghet, tumstorlek) har gjorts – det
   kräver en enhet och hör till en senare verifieringsfas.

---

## 13. Nästa steg

1. Godkänn placeringen (transportrad längst ned med paus/play till vänster) och beslutet att **dölja**
   tidslinjen när längd/sökbarhet saknas.
2. Implementera enligt avsnitt 9, kör `PlayerTimelineTest` + berörda klasser, sedan hela sviten.
3. Skriv `docs/phase-12.8-report.md` med resultat och begränsningar.
