# Fas 12.6c – ackumulerande tryckbaserad sökning

**Typ:** avgränsad produktionsändring + tester. Ingen APK, ingen release, ingen versionshöjning,
ingen commit, ingen push. `versionCode 7` / `versionName 2.2.0` / `applicationId com.northstream.tv`
och signeringen är orörda.

**Utförd:** 8 dec. 2026.

**Resultat i rad:** första trycket söker inte och växlar overlayn direkt som förut; det andra trycket
inom dubbeltrycksfönstret startar sökningen med 15 sekunder; **varje** ytterligare tryck på samma
sida lägger till 15 sekunder utan att ett nytt dubbeltryck krävs (1–7 tryck = 0/15/30/45/60/75/90 s);
ett riktningsbyte vänder från det senaste logiska målet och återkopplingen visar seriens
sammanlagda förflyttning (`+30 sek` efter `+45 s` och ett vänstertryck); serien tar slut efter en
sekunds tystnad och en ny serie börjar då från aktuell position. Gränserna 0 och `duration − 1 000`
respekteras, live/icke-sökbart material, spårpanelen och TV-vägen söker aldrig. 17 nya tester; hela
sviten **107 klasser / 861 tester / 0 fel / 0 errors / 0 skippade**.

---

## 1. Vad som var fel i 12.6 – och vad som ändras

12.6 krävde ett **nytt dubbeltryck för varje 15-sekunderssteg**. Ackumulatorn parade tryck två och
två: det första trycket i varje par väntade, det andra sökte, och ett tredje tryck blev det första
trycket i ett nytt par (och växlade overlayn i stället för att söka). Det gav rätt tabell
(15/30/45 …) men bara om varje steg gjordes som ett nytt dubbeltryck.

Fas 12.6c ersätter parningen med en **tresfasmodell**:

| Fas | Vad som händer | Vad ett tryck gör |
| --- | --- | --- |
| **Väntar på andra trycket** | första trycket sparas med sin sluttid | söker inte, växlar overlayn direkt (oförändrat enkeltryck) |
| **Aktiv serie** | ett andra tryck inom dubbeltrycksfönstret startade serien | **varje** tryck ger ett nytt steg på 15 s, oavsett hur snabbt det kommer |
| **Avslutad serie** | mer än en sekund utan tryck | nästa tryck är ett vanligt första tryck igen; paret efter det startar en ny serie |

Det finns alltså ingen parning alls medan serien är aktiv: tryck 3, 4, 5 … är steg, inte
"första trycket i ett nytt par". Det är den enda beteendeskillnaden mot 12.6, och den är hela
poängen med fasen.

---

## 2. Berörda filer

| Fil | Ändring |
| --- | --- |
| `ui/player/SeekTapAccumulator.kt` | **omskriven.** `DoubleTapSeek` heter nu `TapSeek` (en sökning som ett tryck gav). `SeekTapAccumulator` har faserna väntande/aktiv/avslutad, tar både `downMs` och `upMs`, och räknar `deltaMs` som seriens netto från startpositionen. |
| `ui/player/PlayerScreen.kt` | Gesten skickar tryckets down- och uptid; `acknowledgeSeek` tar `TapSeek` och hoppar över pillen när nettot är 0; `SeekFeedbackPill` väljer tecken från `deltaMs` i stället för från sidan. |
| `test/.../ui/player/SeekTapAccumulatorTest.kt` | **omskriven,** 21 tester (var 11). |
| `test/.../ui/PlayerDoubleTapSeekTest.kt` | **omskriven,** 22 tester (var 15). |
| `docs/phase-12.6c-report.md` | den här rapporten. |

**Inte rörda:** `PlaybackController.kt`, `PlaybackEngine.kt`, `ExoPlaybackEngine.kt`,
`PlaybackTimeouts.kt`, `PlayerSeekRail.kt`, `PlayerControls`, fokuskedjan, `NorthStreamApp.kt`,
`NorthStreamMobileApp.kt`, `Media3PlayerScreen.kt`, `res/values*/strings.xml`, `app/build.gradle.kts`
och alla andra testfiler.

---

## 3. Den faktiska koden

### 3.1 Ackumulatorn (`SeekTapAccumulator.kt`)

```kotlin
    fun press(
        side: SeekSide,
        downMs: Long,
        upMs: Long,
        positionMs: Long,
        minMs: Long,
        maxMs: Long,
        doubleTapWindowMs: Long,
    ): TapSeek? {
        // A running series takes every press as another step, however quickly it follows the last
        // one. Only a quiet window ends it.
        val lastUp = lastPressUpAt
        if (seriesActive && lastUp != null && downMs - lastUp <= windowMs) {
            pendingUpAt = null
            lastPressUpAt = upMs
            return step(side, minMs, maxMs)
        }

        // Too quiet to continue: the series is over and this press starts over as a new first press.
        seriesActive = false
        val previousUp = pendingUpAt
        pendingUpAt = upMs
        // The pair is measured from the previous release to this press's down, so a long second
        // press still completes it as long as it began inside the window.
        if (previousUp == null || downMs - previousUp > doubleTapWindowMs) return null
        pendingUpAt = null
        return start(side, upMs, positionMs, minMs, maxMs)
    }
```

`start` läser spelarens position **bara** när serien börjar, klämmer den till mediets gränser och
går ett steg:

```kotlin
        val from = positionMs.coerceIn(minMs, maxMs)
        val target = (from + stepOf(side)).coerceIn(minMs, maxMs)
        …
        if (target == from) return null
        return TapSeek(targetMs = target, deltaMs = target - from)
```

`step` går alltid från det **logiska målet**, aldrig från spelarens rapporterade position, och
rapporterar seriens netto:

```kotlin
        val from = targetMs ?: return null
        val target = (from + stepOf(side)).coerceIn(minMs, maxMs)
        targetMs = target
        if (target == from) return null
        return TapSeek(targetMs = target, deltaMs = target - (seriesStartMs ?: from))
```

### 3.2 Gesten (`PlayerScreen.kt`)

```kotlin
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val side =
                        if (down.position.x < size.width / 2f) SeekSide.LEFT else SeekSide.RIGHT
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    val seek = if (currentSeekingAllowed && controller.isSeekable) {
                        seekTaps.press(
                            side = side,
                            downMs = down.uptimeMillis,
                            upMs = up.uptimeMillis,
                            positionMs = controller.positionMs,
                            minMs = 0L,
                            maxMs = (controller.durationMs - SEEK_END_GUARD_MS).coerceAtLeast(0L),
                            doubleTapWindowMs = doubleTapWindowMs,
                        )
                    } else null
                    if (seek != null) {
                        if (controller.seekTo(seek.targetMs)) acknowledgeSeek(seek, side)
                    } else if (controller.state.value.failure == null && !settingsOpen) {
                        toggleControls()
                    }
                }
```

* **Ett anrop per fysiskt tryck.** Loopen ligger kvar i `pointerInput` och gör ett varv per
  nedtryck/uppsläpp, så varje tryck registreras exakt en gång.
* **Första trycket** returnerar `null` och `toggleControls()` körs direkt på `up` – ingen väntan,
  ingen 300 ms-fördröjning. Samma kodrad som före fasen.
* **Andra trycket** returnerar seriens första steg; `seekTo` körs och pillen visas.
* **Tredje och följande tryck** i en aktiv serie returnerar också ett steg – de växlar inte
  overlayn och kräver inget nytt dubbeltryck.
* `down.uptimeMillis`/`up.uptimeMillis` är pekarhändelsens egen klocka, inte en väggklocka, så
  testerna kan styra båda fönstren exakt med `advanceEventTime`.

### 3.3 Tidsfönstren

| Fönster | Värde | Mätt mellan | Ägs av |
| --- | --- | --- | --- |
| Två tryck startar serien | `LocalViewConfiguration.current.doubleTapTimeoutMillis` (≈300 ms) | **förra släppet → detta nedtryck** | ramverket |
| Serien fortsätter | `SEEK_TAP_SEQUENCE_WINDOW_MS = 1 000` | **förra släppet → detta nedtryck** | `SeekTapAccumulator` |
| Steg | `SEEK_TAP_STEP_MS = 15 000` | – | `SeekTapAccumulator` |
| Pillen syns | `SEEK_FEEDBACK_MS = 800` | – | `PlayerScreen` |
| Overlayns autohide | `CONTROLS_HIDE_MS = 6 000` | – | oförändrad |

Att båda fönstren mäts från **släpp till nästa nedtryck** är ett medvetet val:

1. Det är samma regel som plattformen använder för sitt eget dubbeltryck (första up → andra down),
   så ett långt andra tryck som *börjar* i tid fortfarande räknas som ett dubbeltryck. 12.6 mätte
   up → up och tappade därför ett långsamt andra tryck (granskningens observation O1).
2. För serien betyder det "en sekund utan nya tryck": tiden fingret vilar på skärmen räknas inte
   som tystnad, men tiden mellan två tryck gör det.

Ett tryck som hålls nere länge i en aktiv serie ger fortfarande **ett** steg (det registreras på
släppet), och serien lever vidare från släppet.

### 3.4 Återkopplingen

`TapSeek.deltaMs` är `target − seriesStart`, alltså seriens **sammanlagda** förflyttning, och det är
den pillen visar:

| Tryck (från 600 s) | Mål | `deltaMs` | Pill |
| --- | --- | --- | --- |
| 1 (höger) | – | – | ingen (enkeltryck) |
| 2 (höger) | 615 000 | +15 000 | `+15 sek` |
| 3 (höger) | 630 000 | +30 000 | `+30 sek` |
| 4 (höger) | 645 000 | +45 000 | `+45 sek` |
| 5 (vänster) | 630 000 | +30 000 | `+30 sek` |
| 6 (vänster) | 615 000 | +15 000 | `+15 sek` |
| 7 (vänster) | 600 000 | 0 | **ingen pill** |
| 8 (vänster) | 585 000 | −15 000 | `−15 sek` |

Två saker följer av det och är medvetna:

* **Tecknet kommer från nettot, inte från sidan.** Ett vänstertryck mitt i en framåtserie kan alltså
  visa `+30 sek`; sidan avgör bara var pillen sitter (den tryckta halvan).
* **Netto noll visar ingen pill.** Sökningen utförs (spelaren flyttas tillbaka), men `+0 sek`/
  `−0 sek` skulle vara sämre återkoppling än ingen alls. Kontrollraden hålls synlig och dess
  autohide startas om även då.

Textsträngarna är oförändrade (`+%1$d sek` / `−%1$d sek`, U+2212), och sekunderna är
`abs(deltaMs) / 1 000`, minst 1 – samma formatering som före fasen.

### 3.5 Gränser och felvägar

* Målet klämms två gånger: `coerceIn(minMs, maxMs)` i ackumulatorn (där `maxMs` är
  `duration − SEEK_END_GUARD_MS`) och `coerceIn(0, duration − 1 000)` i `PlaybackController.seekTo`.
* Ett steg som inte kan flytta (vid 0 eller vid slutmarginalen) returnerar `null`: ingen sökning,
  ingen pill, men serien lever vidare – nästa tryck räknas fortfarande, och ett riktningsbyte
  fungerar från gränsen.
* `deltaMs` är alltid den **faktiskt utförda** förflyttningen, så `+75 sek` påstås aldrig när bara
  en kort bit återstår (t.ex. `+4 sek` vid slutet).
* Om `controller.seekTo` skulle returnera `false` (strömmen stängs, längden blir okänd mellan
  trycket och anropet) visas ingen pill – samma beteende som i 12.6.

### 3.6 Vad som aldrig söker

| Väg | Varför |
| --- | --- |
| Live | `seekingAllowed` kräver `!request.isLive`; gesten anropar då inte `press()` alls, och `seekTo` vägrar dessutom på `liveStream`. Ingen catch-up-modell har lagts till. |
| Icke-sökbar VOD | `controller.isSeekable` (Media3:s `isCurrentMediaItemSeekable`) kontrolleras före `press()`, och `seekTo` kontrollerar den igen. |
| Okänd längd | `durationMs > 0` i grinden och i `seekTo`. |
| Spårpanelen | `settingsOpen` gör `seekingAllowed` falsk och stänger av växlingen; panelen nollställer dessutom ackumulatorn när den öppnas, så en serie aldrig kan spänna över ett panelbesök. |
| Knappar och reglage | `awaitFirstDown()` kräver ett okonsumerat nedtryck; knappar och seek railen konsumerar sina. |
| TV | `if (!touchFirst) return@pointerInput` står före loopen – TV installerar ingen gest alls, och fjärrkontrollen producerar `KeyEvent`, inte `PointerEvent`. |
| Nytt `PlaybackRequest` | `LaunchedEffect(request)` nollställer ackumulatorn och pillen. |

---

## 4. Krav för krav

| Krav | Hur | Test |
| --- | --- | --- |
| Första trycket söker inte | `pendingUpAt` sparas, `press()` returnerar `null` | A1, G7 |
| Andra trycket inom fönstret = 15 s | `start()` | A2, G1, G2 |
| Varje ytterligare tryck +15 s utan nytt dubbeltryck | den aktiva seriens gren tar varje tryck | A3, A4, G3, G4 |
| Tabellen 1–7 tryck = 0/15/30/45/60/75/90 s | `step()` från logiska målet | A4, A5, G3, G4 |
| Samma tabell åt vänster (minus) | `stepOf(side)` | A5, G4 |
| Varje fysiskt tryck exakt en gång | ett `press()`-anrop per varv; 7 tryck = 6 sökningar | A4, G3 |
| Riktningsbyte från senaste logiska målet | `step()` från `targetMs` | A6, G5 |
| Nettoexempel: +45 s + vänstertryck = +30 s | `deltaMs = target − seriesStart` | A6, G5 |
| Återkopplingen visar sammanlagd förflyttning | `SeekFeedbackPill` från `deltaMs` | G3, G4, G5 |
| Netto noll ger ingen felaktig `±0 sek`-pill | `acknowledgeSeek` hoppar över pillen | A7, G6 |
| Serien slutar efter ~1 s tystnad | `SEEK_TAP_SEQUENCE_WINDOW_MS` | A12, A13, A14, G10 |
| Exakt 1 000 ms fortsätter, 1 001 ms avslutar | `<= windowMs` | A12, A13 |
| Ny serie efter paus från aktuell position | `start()` läser positionen | A14, G10 |
| Olika trycklängder | down→förra släppet; långt tryck = ett steg | A8, A9, A10, G9 |
| Gränsen 0 | `coerceIn` + `target == from → null` | A16, A17, G21 |
| Gränsen `duration − 1 000` | `SEEK_END_GUARD_MS` | A18, G20 |
| Serien lever vidare vid gränsen | målet ligger kvar | A17, A18 |
| Endast sökbar VOD | `seekingAllowed` + `isSeekable` + `seekTo` | G15, G16, G17 |
| Live ignoreras alltid | `!isLive` + `liveStream` | G16, G17 |
| Spårpanelen utlöser ingen sökning | `settingsOpen` + `reset()` | G18 |
| Knappar/reglage utlöser ingen sökning | konsumtion + `awaitFirstDown` | G14, befintliga `PlayerSeekTouchTest` |
| Enkeltryck växlar direkt, utan 300 ms | `toggleControls()` på `up` | G7, G8, befintliga `PlayerScreenTest` |
| TV/D-pad och seek rail oförändrade | inga ändringar i dessa filer | G22 + befintliga `PlayerSeekTest` (17), `PlayerSeekPositionTest` (6) |
| Ingen ny uppspelning/`ENDED` av misstag | endast `seekTo`, aldrig `start`/`retry` | G20, befintliga `PlayerEndOfPlaybackTest` |

Test-ID:n: **A** = `SeekTapAccumulatorTest`, **G** = `PlayerDoubleTapSeekTest` (numren är
ordningen i avsnitt 5).

---

## 5. Tester

### 5.1 `SeekTapAccumulatorTest` (21, ren Kotlin, ingen Robolectric, ingen klocka)

| # | Test |
| --- | --- |
| 1 | `the first press never seeks` |
| 2 | `the second press starts the series one step forward` |
| 3 | `the third press adds a step without a new double tap` |
| 4 | `every press up to seven adds another fifteen seconds` |
| 5 | `the same press table works to the left` |
| 6 | `a direction change turns from the last logical target` |
| 7 | `a series tapped back to its start still seeks, with nothing to announce` |
| 8 | `a long second press still completes the double tap` |
| 9 | `the pair window is measured from the release to the next press` |
| 10 | `a long press inside the series is one step` |
| 11 | `a press outside the pair window starts a new pair` |
| 12 | `the series continues at exactly one second` |
| 13 | `one millisecond more ends the series` |
| 14 | `a new series starts from where the video is now` |
| 15 | `a pause after a direction change still ends the series` |
| 16 | `a seek at the beginning stops at zero` |
| 17 | `nothing happens at the very beginning` |
| 18 | `a seek at the end stops one second before it` |
| 19 | `a new playback resets the accumulation` |
| 20 | `a reset in the middle of a pair forgets the waiting press` |
| 21 | `repeated calls with the same times are deterministic` |

### 5.2 `PlayerDoubleTapSeekTest` (22, mobilqualifiers `sv-w411dp-h891dp`, riktig `Media3PlayerScreen` + `RecordingPlayer`)

| # | Test | Täcker |
| --- | --- | --- |
| 1 | `a left double tap seeks fifteen seconds back` | `−15 sek`, exakt en sökning |
| 2 | `a right double tap seeks fifteen seconds forward` | `+15 sek` |
| 3 | `seven right presses add up to ninety seconds` | 615→690 s, `+90 sek`, sex sökningar |
| 4 | `seven left presses add up to ninety seconds back` | 585→510 s, `−90 sek` |
| 5 | `a direction change turns from the last logical target` | +45 → 630 → 615, `+15 sek` netto |
| 6 | `a series tapped back to its start has no acknowledgement` | netto 0, sökning utan pill |
| 7 | `a single tap still toggles the overlay straight away` | ingen väntan, ingen sökning |
| 8 | `a second press after the window is another single tap` | två växlingar, noll sökningar |
| 9 | `a long second press still counts as one step` | 250 ms hålltid = ett steg |
| 10 | `a quiet second ends the series` | 615/630 sedan 615 igen |
| 11 | `a double tap leaves the controls visible` | radens slutläge |
| 12 | `the acknowledgement disappears on its own` | pillen försvinner efter 800 ms |
| 13 | `playing and pausing are unchanged` | `[true, false, true]` |
| 14 | `a double tap on a control never seeks` | knappen äger sina tryck |
| 15 | `an unseekable film is ignored` | Media3-sökbarhet av |
| 16 | `live television is ignored` | live utan längd |
| 17 | `a live stream with a dvr window is still ignored` | live med längd |
| 18 | `the tracks panel never seeks` | panelen äger skärmen |
| 19 | `a new playback starts a new sequence` | ny titel → nästa serie +15 |
| 20 | `the seek stops one second before the end` | 7 199 000 → 7 184 000 |
| 21 | `the seek stops at zero` | 0 → 15 000 |
| 22 | `the television gets no seek from a double tap` | TV-isolering + railen oförändrad |

Test 7 och 8 är de som bevisar att enkeltrycket fortfarande är omedelbart: assertionen sker utan att
någon klocka dragits fram, vilket hade varit omöjligt med `detectTapGestures(onDoubleTap = …)`.

### 5.3 Riktade tester

```
~/gradle-lowmem.sh testDebugUnitTest \
  --tests "com.northstream.tv.ui.player.SeekTapAccumulatorTest" \
  --tests "com.northstream.tv.ui.PlayerDoubleTapSeekTest" \
  --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 1m 8s` (logg `artifacts/phase-12.6c-targeted3.log`):

| Klass | Tester | Fel | Errors | Skipped |
| --- | --- | --- | --- | --- |
| `SeekTapAccumulatorTest` | 21 | 0 | 0 | 0 |
| `PlayerDoubleTapSeekTest` | 22 | 0 | 0 | 0 |

### 5.4 Hela sviten

```
~/gradle-lowmem.sh testDebugUnitTest --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 4m 56s` (logg `artifacts/phase-12.6c-test.log`), räknat ur `TEST-*.xml`:

| | Före fasen (2.2.0) | Efter fasen |
| --- | --- | --- |
| Klasser | 107 | **107** |
| Tester | 844 | **861** |
| Fel / errors / skipped | 0 / 0 / 0 | **0 / 0 / 0** |

`+17` tester är exakt de två omskrivna filerna (11 → 21 och 15 → 22); inga klasser har tillkommit
eller tagits bort, och ingen befintlig testfil är ändrad.

### 5.5 Justeringar under vägen

Fyra testfel upptäcktes vid första körningen och åtgärdades i **fasens egna tester**, inte i
produktionskoden:

1. `the first press never seeks` använde samma tidsstämpel för två olika accumulators tryck och
   parade dem därför (negativt gap räknades som "inom fönstret"). Testet använder nu en egen
   accumulator per riktning.
2. `a pause after a direction change still ends the series` förväntade `+15 s` men fick `−15 s`:
   den nya serien startar med det **vänstertryck** som paret består av, så första steget går bakåt.
   Förväntan rättades (mål 585 000, delta −15 000) – produktionen var korrekt.
3. `a double tap leaves the controls visible` dolde overlayn med ett tryck och parade sedan det
   trycket med dubbeltryckets första tryck (nya modellen gjorde då tre tryck till två steg).
   Testet låter nu overlayn autohide:a i stället, så paret är ett riktigt nytt par.
4. `the seek stops at zero` pinnade positionen till exakt 0; fejkens position driver 1–2 ms per
   snapshot, så första vänstersteget blev en sökning till 0 i stället för `null`. Testet utgår nu
   från 10 sekunder och verifierar `[0, 15 000]`, alltså samma gränsbeteende utan att hänga på
   millisekunddrift.

Ingen assertion i en befintlig testfil är ändrad eller försvagad.

---

## 6. Enhetsverifiering

**Ingen enhets- eller emulatorverifiering har gjorts, och det var inte möjligt inom fasens ramar:**
fasen förbjuder uttryckligen APK-bygge, och utan APK kan appen inte installeras på en enhet. Allt
ovan är Robolectric-tester som driver de riktiga komponenterna (`Media3PlayerScreen` →
`PlaybackController` → `ExoPlaybackEngine` → den delade fejkade spelaren). Inget påstås om hur
serien känns i handen.

---

## 7. Begränsningar och risker

1. **Ingen enhetsverifiering.** Rytmen i en riktig hand (hur snabbt 1–7 tryck kommer, om 1 sekunds
   tystnad känns lagom) är bara verifierad i Robolectric. Det här är den mest tidskänsliga
   funktionen hittills.
2. **Sekundens fönster är en avvägning.** Trycker man långsammare än en sekund mellan trycken
   startar varje par en ny serie, och då blir det 15 s per par i stället för 30/45/… Fönstret är
   konstanten `SEEK_TAP_SEQUENCE_WINDOW_MS` och kan justeras utan att röra logiken.
3. **Första trycket växlar overlayn.** Det följer av kravet att enkeltrycket ska växla direkt, och
   `acknowledgeSeek` ser till att raden alltid slutar synlig. En serie på sju tryck växlar alltså
   overlayn en gång, vid det första trycket.
4. **Netto noll visar ingen pill.** Sökningen utförs, men `+0 sek`/`−0 sek` valdes bort. Det är en
   produktbeslut som granskningen bör känna till; alternativet vore en egen `0 sek`-sträng.
5. **Pillens tecken kan gå emot sidan.** Efter ett riktningsbyte visar ett vänstertryck `+30 sek`
   (nettot), inte `−15 sek`. Det följer av kravet att visa den sammanlagda förflyttningen.
6. **Olika sidor i samma par.** Två snabba tryck på olika halvor startar serien med det **andra**
   tryckets riktning; serien mäter sedan nettot från startpositionen. Det är konsekvent men innebär
   att ett osymmetriskt dubbeltryck tolkas som ett riktningsbyte.
7. **Fönstren mäts i händelsetid.** `uptimeMillis` är rätt klocka för både par och serie, men en
   enhet som levererar hackiga tidsstämplar kan dela upp ett dubbeltryck i två enkeltryck. Samma
   risk fanns i 12.6 och är nu något mindre, eftersom paret mäts från släpp till nedtryck.
8. **`seekBy` på live är fortfarande oförändrat.** ±10 s-knapparna går via `seekBy` och saknar
   live-/sökbarhetskontroll – befintligt beteende som fasen medvetet inte rör.
9. **TalkBack/Switch Access.** Serien är osynlig för tillgänglighetslagret; den tillgängliga vägen
   att söka är fortfarande seek railen och ±10 s-knapparna.

---

## 8. Bekräftelse

Ingen APK och ingen release är byggd, inget versionsnummer, `applicationId` eller
signeringsinställning är rörd, och ingenting är committat eller pushat. Timeoutfunktionen från 12.3,
återgången efter VOD-slut från 12.4 och sökreglaget/D-pad-vägen är oförändrade.

Fasen stannar här och inväntar granskning.
