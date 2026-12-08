# Fas 12.6 – dubbeltryckssökning på pekskärm

**Typ:** avgränsad produktionsändring + tester. Ingen APK, ingen release, ingen versionshöjning,
ingen commit, ingen push. `versionCode 6` / `versionName 2.1.0` / `applicationId com.northstream.tv`
och signeringen är oförändrade.

**Utförd:** 8 dec. 2026.

**Resultat i rad:** på telefonen söker ett dubbeltryck på vänster halva 15 sekunder bakåt och på
höger halva 15 sekunder framåt; varje nytt dubbeltryck i samma riktning lägger på ytterligare 15
sekunder (upp till +75 s i exemplet), ett riktningsbyte vänder från det senaste logiska målet, och en
liten pill på den tryckta sidan visar `+45 sek` / `−30 sek`. Enkeltrycket växlar overlayn direkt som
förut, TV/D-pad, seek railen och fokuskedjan är orörda, och live, okänd längd och icke-sökbart
material ignoreras. 26 nya tester; hela sviten **107 klasser / 844 tester / 0 fel / 0 errors /
0 skippade**.

---

## 1. Berörda filer

| Fil | Ändring |
| --- | --- |
| `ui/player/SeekTapAccumulator.kt` | **ny.** Ren Kotlin: `SeekSide`, `DoubleTapSeek`, `SeekTapAccumulator`. Avgör när två tryck är ett dubbeltryck, håller det logiska målet och räknar steg per riktning. Ingen klocka, ingen Compose, ingen spelare – tiden är en parameter. |
| `ui/player/PlayerScreen.kt` | Gesten: den befintliga `detectTapGestures { toggleControls() }` ersatt av en `awaitEachGesture`-loop med ett tryck per varv. Ackumulator, återkopplingspill (`seek_feedback`), nollställning i `LaunchedEffect(request)` och när spårpanelen öppnas. |
| `playback/PlaybackEngine.kt` | Ny `isSeekable` med standard `durationMs > 0`, så varje befintlig motor och teststub fortsätter fungera. |
| `playback/internal/ExoPlaybackEngine.kt` | `isSeekable` override med Media3:s egen `player.isCurrentMediaItemSeekable` (plus `!released`, `request != null`, `currentMediaItem != null`). |
| `playback/PlaybackController.kt` | `isSeekable` exponerad; `seekTo` vägrar när motorn säger att objektet inte kan sökas. `SEEK_END_GUARD_MS` är `internal` i stället för `private` så spelaren klämmer med exakt samma marginal. |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | `player_seek_feedback_forward` / `player_seek_feedback_back` (`+%1$d s` / `−%1$d s` och `+%1$d sek` / `−%1$d sek`, minustecken U+2212). |
| `test/.../ui/player/SeekTapAccumulatorTest.kt` | **ny,** 11 tester av ackumuleringen. |
| `test/.../ui/PlayerDoubleTapSeekTest.kt` | **ny,** 15 gest- och integrationstester. |
| `test/.../ui/FakePlaybackPlayer.kt` | Testharnesket: `var seekable` (standard `true`) som sätts på `MediaItemData.setIsSeekable`. Ingen befintlig testfil har ändrat sina assertions. |
| `docs/phase-12.6-report.md` | den här rapporten. |

**Inte rörda:** `PlayerSeekRail.kt`, `SEEK_STEP_MS`, `SKIP_MS`, `CONTROLS_HIDE_MS`,
`PlayerControls`, fokuskedjan, `CloseButton`, `BackHandler`, `PlayerMenus.kt`,
`Media3PlayerScreen.kt`, `PlaybackTimeouts.kt`/watchdogen (12.3), återgången efter VOD-slut (12.4),
`NorthStreamMobileApp.kt`, `NorthStreamApp.kt`, alla befintliga testfiler.

---

## 2. Funktionen

### 2.1 Gesten: ett tryck per varv

`detectTapGestures(onDoubleTap = …)` användes medvetet **inte**: den håller varje enkeltryck kvar i
`viewConfiguration.doubleTapTimeoutMillis` (≈300 ms) och släpper det helt när ett andra tryck kommer.
Kravet är att enkeltrycket fortsätter växla overlayn omedelbart, så gesten är i stället en egen loop:

```kotlin
.pointerInput(touchFirst, settingsOpen) {
    if (!touchFirst) return@pointerInput        // TV-vägen: ingen gest alls
    awaitEachGesture {
        val down = awaitFirstDown()             // ett tryck som en kontroll konsumerat når aldrig hit
        val side = if (down.position.x < size.width / 2f) SeekSide.LEFT else SeekSide.RIGHT
        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
        val seek = if (currentSeekingAllowed && controller.isSeekable) {
            seekTaps.press(side, up.uptimeMillis, controller.positionMs, 0L,
                (controller.durationMs - SEEK_END_GUARD_MS).coerceAtLeast(0L), doubleTapWindowMs)
        } else null
        if (seek != null) { if (controller.seekTo(seek.targetMs)) acknowledgeSeek(seek, side) }
        else if (controller.state.value.failure == null && !settingsOpen) toggleControls()
    }
}
```

* **Första trycket** blir alltid ett vanligt enkeltryck: `toggleControls()` körs på `up`, exakt som
  `detectTapGestures` gjorde, utan väntan.
* **Andra trycket** inom ramverkets dubbeltrycksfönster returnerar ett mål från ackumulatorn i
  stället för att växla igen. Två tryck ger alltså **en** sökning och **en** växling.
* `up.uptimeMillis` är tryckets egen tidsstämpel, inte en väggklocka: samma klocka som
  ackumuleringen räknar med, och deterministisk i tester (`advanceEventTime`).
* Ett tryck som en knapp, reglaget eller spårpanelen tar emot konsumeras av den noden
  (`awaitFirstDown` kräver okonsumerat), så gesten kan aldrig dubbla en knapptryckning.

### 2.2 Dubbeltrycksfönster och sekvensfönster

| Fönster | Värde | Vem äger det |
| --- | --- | --- |
| Två tryck = ett dubbeltryck | `LocalViewConfiguration.current.doubleTapTimeoutMillis` (≈300 ms) | ramverket |
| Ackumuleringen fortsätter | `SEEK_TAP_SEQUENCE_WINDOW_MS = 1 000` | `SeekTapAccumulator` |
| Steg | `SEEK_TAP_STEP_MS = 15 000` | `SeekTapAccumulator` |
| Återkopplingen syns | `SEEK_FEEDBACK_MS = 800` | `PlayerScreen` |

`CONTROLS_HIDE_MS` (6 000) och därmed overlayns autohide är orörd; sekvensfönstret är en egen
konstant.

### 2.3 Ackumuleringen

`SeekTapAccumulator` har tre regler:

1. **Målet räknas från det senaste logiska målet.** Basen läses från spelaren bara när en sekvens
   startar (inget aktivt mål, eller fönstret har löpt ut). Under sekvensen flyttas målet 15 sekunder i
   taget, så en `seekTo` som fortfarande behandlas kan aldrig räknas dubbelt eller tappas.
2. **Riktningsbyte vänder från det senaste målet.** Efter +15/+30/+45 ger ett vänsterdubbeltryck
   `+30 s` (−15 s från målet), nästa `+15 s` (−30 s), och återkopplingen visar den nya riktningens
   ackumulering.
3. **Ett steg som inte kan flytta returnerar `null`.** Vid början (position 0) och vid
   `duration − 1 000` söks inget och inget annonseras; sekvensen lever vidare, så nästa dubbeltryck
   fortsätter räkna i stället för att starta om. `deltaMs` är alltid den **faktiskt utförda**
   förflyttningen, så `+75 sek` aldrig påstås när bara en kort bit återstår.

Nollställning (`reset()`): nytt `PlaybackRequest` (`LaunchedEffect(request)`), spårpanelen öppnas, och
sekvensfönstret löper ut (lazy, vid nästa tryck). Ny uppspelning är samma väg som kanalbyte.

### 2.4 Säker sökning

* Sökningen går genom `PlaybackController.seekTo(target)` – aldrig `seekBy`.
* `seekTo` vägrar när kontrollern är stängd, när strömmen är live, när längden är okänd **och** när
  motorn rapporterar att objektet inte kan sökas. Den behåller `coerceIn(0, duration − 1 000)`, så en
  sökning kan varken gå bakåt förbi noll eller köra filmen i mål och därmed trigga 12.4:s
  `ENDED`-återgång.
* **Media3:s faktiska sökbarhet:** `ExoPlaybackEngine.isSeekable` läser
  `player.isCurrentMediaItemSeekable` (Media3:s eget svar för det objekt som spelas), inte en gissning
  från längden. `PlaybackEngine` har fått egenskapen med standarden `durationMs > 0`, så befintliga
  motorer och teststubbar är oförändrade.
* Live ignoreras alltid: `seekingAllowed` kräver `!request.isLive`, och `seekTo` vägrar dessutom på
  `liveStream`. Ingen catch-up/timeshift-modell har lagts till.

### 2.5 Återkopplingen

`seek_feedback` är en pill i `Glass`/`GlassEdge`/`Radius.pill` – samma yta som spelarens övriga
piller – placerad **center-vänster eller center-höger**, 40 dp in från kanten och vertikalt centrerad.
Det är den enda lediga zonen: titelblocket och X äger toppen, kontrollraden och Media3:s egen
`SubtitleView` äger botten, spårpanelen äger center-slut. Pillen ligger utanför
`OverlayAlpha(visible = controlsVisible)` och försvinner efter 800 ms; ett nytt dubbeltryck ersätter
den och startar om timern (`id` i state-objektet).

**Medvetet beslut:** eftersom första trycket måste växla direkt kan ett dubbeltryck inte undvika den
växlingen. `acknowledgeSeek` sätter därför kontrollraden **synlig** och startar om dess autohide, så
två tryck alltid lämnar radens läge förutsägbart (synlig) i stället för halvvägs.

---

## 3. Krav för krav

| Krav | Hur | Test |
| --- | --- | --- |
| Dubbeltryck vänster = −15 s, höger = +15 s | sida från `down.position.x` mot halva bredden | 1, 2 |
| Varje nytt dubbeltryck +15 s (15/30/45/60/75) | logiskt mål i ackumulatorn | 3, 4 |
| Riktningsbyte vänder från senaste målet | `directionBase`/`target` i ackumulatorn | 5, 6 |
| Två fysiska tryck, inte en sökning per tryck | `press()` returnerar bara på det andra trycket | 1–6, 2.1 |
| Tillfällig återkoppling `+45 sek` / `−30 sek` | `seek_feedback` + U+2212-strängar | 1, 5, 7 |
| Sekvensen tar slut efter ~1 s | `SEEK_TAP_SEQUENCE_WINDOW_MS` | 8 |
| Enkeltryck ofördröjt, oförändrat | egen tryckloop, `toggleControls()` på `up` | 9, 12 |
| Två tryck lämnar inte raden i fel läge | `acknowledgeSeek` visar raden | 10 |
| Knappar/reglage/spårpanel utlöser inte sökning | konsumtion + `awaitFirstDown` + `seekingAllowed` | 11, 13 |
| Paus/play oförändrat | knappen är egen nod | 11 |
| Ny uppspelning nollställer | `reset()` i `LaunchedEffect(request)` | 14 |
| VOD med känd längd och faktisk sökbarhet | `seekingAllowed` + `engine.isSeekable` + `seekTo` | 1–6 |
| Okänd längd / icke-sökbar ignoreras | `PlaybackController.seekTo` + grinden | 15 |
| Gränser vid början och slutet, marginal före duration | `SEEK_END_GUARD_MS`, `coerceIn` | 16, 17 |
| Ingen felaktig ny uppspelning eller ENDED | endast `seekTo`, ingen `start`/`retry` | 17 |
| Live alltid ignorerat, ingen catch-up | `!isLive` + `liveStream` i kontrollern | 18, 19 |
| Endast mobilens `touchFirst`-väg | tidig retur i `pointerInput` | 20 |
| Ingen gest i TV-shellet | `NorthStreamApp` skickar aldrig `touchFirst` | 20 |
| Seek rail, D-pad, fokus, KeyEvent orörda | inga ändringar i dessa filer | 20 + alla 17 i `PlayerSeekTest` |

---

## 4. Tester

### 4.1 Nya tester

**`SeekTapAccumulatorTest`** (11, ren Kotlin, ingen Robolectric, ingen klocka):

| # | Test |
| --- | --- |
| 1 | `a left double tap seeks fifteen seconds back` |
| 2 | `a right double tap seeks fifteen seconds forward` |
| 3 | `five right double taps add up to seventy five seconds` |
| 4 | `a press outside the pair window starts a new pair` |
| 5 | `a direction change turns from the last logical target` |
| 6 | `a new playback resets the accumulation` |
| 7 | `a seek at the beginning stops at zero` |
| 8 | `a seek at the very beginning has nothing to do` |
| 9 | `a seek at the end stops one second before it` |
| 10 | `the sequence ends when the window passes` |
| 11 | `repeated calls with the same time are deterministic` |

**`PlayerDoubleTapSeekTest`** (15, mobilqualifiers `sv-w411dp-h891dp`, riktig `Media3PlayerScreen` +
`RecordingPlayer`):

| # | Test | Täcker |
| --- | --- | --- |
| 1 | `a double tap on the left seeks fifteen seconds back` | ett dubbeltryck = exakt en sökning, `−15 sek` |
| 2 | `a double tap on the right seeks fifteen seconds forward` | `+15 sek` |
| 3 | `five right double taps add up to seventy five seconds` | 615/630/645/660/675 s – ett steg per dubbeltryck |
| 4 | `a direction change turns from the last logical target` | +45 → 630 → 615, `−15`/`−30 sek` |
| 5 | `a single tap still toggles the overlay straight away` | enkeltryck utan att klockan dras fram |
| 6 | `a second press after the window is another single tap` | uteblivet andra tryck: ingen sökning, två växlingar |
| 7 | `a double tap leaves the controls visible` | radens läge är förutsägbart |
| 8 | `the acknowledgement disappears on its own` | pillen försvinner efter pausen |
| 9 | `playing and pausing are unchanged` | `[true, false, true]`, inga sökningar |
| 10 | `a double tap on a control never seeks` | dubbelklick på play/pause |
| 11 | `an unseekable film is ignored` | Media3-sökbarhet av |
| 12 | `live television is ignored` | live utan längd |
| 13 | `a live stream with a dvr window is still ignored` | live med längd |
| 14 | `a new playback starts a new sequence` | ny titel → nästa dubbeltryck är ett steg |
| 15 | `the television gets no seek from a double tap` | TV-isolering + railen fungerar |

`FakePlaybackPlayer` har fått `seekable` (standard `true`, satt via `MediaItemData.setIsSeekable`) så
att test 11 kan bevisa att en icke-sökbar VOD ignoreras. Standardvärdet gör att varje befintlig
testfil beter sig exakt som före fasen.

### 4.2 Enkeltryckets omedelbara beteende – hur det verifierats

1. **Nytt test (5):** ett `click` på `player_surface` följt av `assertDoesNotExist` på titeln, **utan
   att någon klocka dras fram**. Med `detectTapGestures(onDoubleTap = …)` hade overlayn fortfarande
   varit synlig vid det påståendet (trycket väntar ~300 ms på ett andra tryck).
2. **Nytt test (6):** två tryck med 400 ms mellanrum (utanför dubbeltrycksfönstret) ger två
   växlingar och noll sökningar – samma sak som två enkeltryck före ändringen.
3. **Befintliga tester, orörda och gröna:** `PlayerScreenTest` (19, bl.a.
   `phone playback hides the overlay after the delay and a tap restarts it` och
   `phone playback hides the overlay on tap and shows it again`) samt `PlayerSeekTouchTest` (5). Ingen
   av dem är ändrad; de kräver fortfarande att trycket växlar direkt.
4. **Paus/play (9):** ett tryck per `playWhenReady`-anrop, inga sökningar.

### 4.3 TV/D-pad-isoleringen – hur den verifierats

1. `touchFirst` är `true` bara i `NorthStreamMobileApp.kt:172`; TV-shellet skickar aldrig parametern.
2. Gesten ligger i `pointerInput`, och raden `if (!touchFirst) return@pointerInput` står **före**
   loopen, så TV installerar ingen gest alls. En fjärrkontroll producerar dessutom `KeyEvent`, aldrig
   `PointerEvent`.
3. **Nytt test (15):** `touchFirst = false`, två dubbeltryck på ytan → `player.seekPositions` är tom,
   `seek_feedback` finns inte, **och** seek railen söker fortfarande exakt en gång med
   `DirectionRight` efter `requestFocus`.
4. **Befintliga tester, orörda och gröna:** `PlayerSeekTest` (17: 30 s per piltryck, hela fokuskedjan,
   `BACK`, gränsen vid slutet, live utan reglage), `PlayerSeekPositionTest` (6) och
   `PlayerEndOfPlaybackTest` (9).

---

## 5. Testresultat

### 5.1 Riktade tester

```
~/gradle-lowmem.sh testDebugUnitTest \
  --tests "com.northstream.tv.ui.player.SeekTapAccumulatorTest" \
  --tests "com.northstream.tv.ui.PlayerDoubleTapSeekTest" \
  --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 59s` (logg `artifacts/phase-12.6-targeted3.log`):

| Klass | Tester | Fel | Errors | Skipped |
| --- | --- | --- | --- | --- |
| `SeekTapAccumulatorTest` | 11 | 0 | 0 | 0 |
| `PlayerDoubleTapSeekTest` | 15 | 0 | 0 | 0 |

### 5.2 Hela sviten

```
~/gradle-lowmem.sh testDebugUnitTest --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 4m 9s` (logg `artifacts/phase-12.6-test.log`), räknat ur `TEST-*.xml`:

| | Före fasen (12.5) | Efter fasen |
| --- | --- | --- |
| Klasser | 105 | **107** |
| Tester | 818 | **844** |
| Fel / errors / skipped | 0 / 0 / 0 | **0 / 0 / 0** |

`+2` klasser och `+26` tester är exakt de två nya filerna; ingenting är borttaget.

### 5.3 Regressioner under vägen (och varför de inte kvarstår)

Ingen befintlig testfil ändrades, men två saker upptäcktes när testerna kördes och åtgärdades i
fasens egen kod:

1. **Första körningen:** 20 fel, bl.a. `PlayerSeekTest`/`PlayerSeekTouchTest`. Orsak: den nya
   sökbarhetskontrollen gick mot `player.isCurrentMediaItemSeekable`, och Media3:s `SimpleBasePlayer`
   läser den ur *tidslinjens fönster* (`Timeline.Window.isSeekable`), som byggs från
   `MediaItemData.isSeekable` – vilket den delade fejken aldrig satte. Fejken sätter nu
   `.setIsSeekable(seekable)` (standard `true`), vilket är hur en riktig `ExoPlayer` svarar för en
   vanlig film. Därefter var alla 47 befintliga spelartester gröna igen.
2. **Andra körningen:** 8 fel, alla i de nya gesttesterna, med 1–1503 ms avvikelse. Orsak: fejkens
   position avancerar med klockan mellan avläsningarna, så basen drev när `readDuration()` hann före
   trycket. Testerna pinnar nu basen direkt före gesten och jämför mål med 5 ms tolerans (samma princip
   som `PlayerSeekTest` använder för piltryck).

Ingen av dessa krävde en ändring i en befintlig testfil, och ingen befintlig assertion är försvagad.

---

## 6. Emulatorverifiering

**Ingen emulatorverifiering har gjorts, och den var inte möjlig i den här miljön:**

* `adb devices` är tomt – ingen enhet eller emulator är ansluten.
* Emulatorbinären i arbetsytan kan inte ens starta: den avbryter med
  `error while loading shared libraries: libX11.so.6: cannot open shared object file`.
* En emulatorkörning hade dessutom krävt att appen byggdes och installerades som APK, vilket fasen
  uttryckligen förbjuder.

Allt ovan är **automatiserade Robolectric-tester** som driver de riktiga komponenterna
(`Media3PlayerScreen` → `PlaybackController` → `ExoPlaybackEngine` → den delade fejkade spelaren).
Ingen fysisk telefon och ingen emulator har testats, och inget påstås om hur gesten känns i handen.

---

## 7. Begränsningar och risker

1. **Ingen enhetsverifiering.** Dubbeltryckskänsla, zonbredd (halva ytan), pillens placering på en
   riktig skärm och samspelet med systemets egna gester (t.ex. bakåtgest från kanten) är bara
   verifierade i Robolectric. Det här är den mest enhetskänsliga funktionen hittills.
2. **Ett dubbeltryck växlar overlayn en gång.** Det följer av kravet att första trycket ska växla
   direkt; `acknowledgeSeek` ser till att raden alltid slutar synlig. Ett alternativ (fördröjt
   enkeltryck) valdes bort enligt kravet.
3. **Motstående sidor i samma par.** Två snabba tryck på olika halvor räknas som ett dubbeltryck på
   den *andra* halvan (riktningsbyte). Det är konsekvent med regeln "vänd från senaste målet", men
   innebär att ett osymmetriskt dubbeltryck tolkas som ett riktningsbyte.
4. **Ackumuleringen mäts i tryckets tidsstämpel.** `up.uptimeMillis` är rätt klocka för både par och
   sekvens, men om ett test eller en enhet levererar händelser med hackig tidsstämpel kan ett
   dubbeltryck hamna utanför fönstret och bli två enkeltryck. Fönstren är ramverkets 300 ms och 1 s.
5. **Live med catch-up är fortfarande inte stöd** och kan inte bli det utan en modell för
   arkivfönster (`hasArchive` är EPG-metadata, `Channel` saknar arkivfält, `PlaybackRequests` har
   ingen arkivbyggare). Fasen ignorerar live helt, som beställt.
6. **`seekBy` på live är oförändrat.** ±10 s-knapparna finns även på live och går fortfarande via
   `seekBy`, som saknar live- och sökbarhetskontroll. Det är befintligt beteende som fasen medvetet
   inte rör – men det är en inkonsekvens värd en egen fas.
7. **Den delade fejken har fått en flagga.** `seekable` påverkar bara `MediaItemData`, inte någon
   befintlig assertions; standardvärdet `true` gör alla äldre tester identiska. Den 1 ms-drift som
   fejken uppvisar kompenseras med 5 ms tolerans i de nya testerna.
8. **TalkBack/Switch Access.** Gesten är osynlig för tillgänglighetslagret; den tillgängliga vägen att
   söka är fortfarande seek railen och ±10 s-knapparna.

---

## 8. Bekräftelse

Ingen APK och ingen release är byggd, inget versionsnummer, `applicationId` eller
signeringsinställning är rörd, och ingenting är committat eller pushat. Timeoutfunktionen från 12.3
(`PlaybackTimeouts`, watchdogen, `CONTROLS_HIDE_MS`) och den automatiska återgången efter VOD-slut från
12.4 är oförändrade; `ENDED`-återgången skyddas dessutom av `SEEK_END_GUARD_MS` i den nya sökvägen.

Fasen stannar här och inväntar granskning.
