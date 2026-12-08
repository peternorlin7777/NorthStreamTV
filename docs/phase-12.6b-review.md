# Fas 12.6b – kompletterande kodgranskning (read-only)

**Typ:** ren granskning. Ingenting är ändrat: ingen produktionskod, ingen testkod, inga tester körda,
ingen APK, ingen versionshöjning, ingen commit, ingen push. Underlaget är läsning av den färdiga
koden och av de tester som redan finns i repositoryt.

**Bedömning i förväg:** **godkänd.** Ingen av de åtta punkterna kräver en kodkorrigering innan fas
12.6 kan godkännas. Fem observationer med låg allvar dokumenteras i avsnitt 5; ingen av dem ändrar
funktionens beteende i något scenario som kraven beskriver.

---

## 1. Dubbeltryck och enkeltryck

### 1.1 Den faktiska koden (`PlayerScreen.kt:376-409`)

```kotlin
            .pointerInput(touchFirst, settingsOpen) {
                if (!touchFirst) return@pointerInput
                // One press per iteration, so the first press of a pair still toggles the overlay
                // immediately - `detectTapGestures(onDoubleTap = …)` would hold every single tap back
                // for the length of the double tap window. The accumulator decides whether a press
                // completed a double tap; a press that did not is an ordinary single tap.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val side =
                        if (down.position.x < size.width / 2f) SeekSide.LEFT else SeekSide.RIGHT
                    // A press a control consumed, a drag, or a cancelled gesture is not a tap at all.
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    val seek = if (currentSeekingAllowed && controller.isSeekable) {
                        seekTaps.press(
                            side = side,
                            nowMs = up.uptimeMillis,
                            positionMs = controller.positionMs,
                            minMs = 0L,
                            maxMs = (controller.durationMs - SEEK_END_GUARD_MS).coerceAtLeast(0L),
                            doubleTapWindowMs = doubleTapWindowMs,
                        )
                    } else {
                        null
                    }
                    if (seek != null) {
                        if (controller.seekTo(seek.targetMs)) acknowledgeSeek(seek, side)
                    } else if (controller.state.value.failure == null && !settingsOpen) {
                        toggleControls()
                    }
                }
            }
```

Tidsgränsen hämtas i kompositionen (`PlayerScreen.kt:188-190`):

```kotlin
    val seekingAllowed = !request.isLive && durationMs > 0 && failure == null && !settingsOpen
    // The gesture reads the gate when the press happens, not when the detector was installed: the
    // duration arrives a moment after playback starts, and the panel opens and closes meanwhile.
    val currentSeekingAllowed by rememberUpdatedState(seekingAllowed)
    // Two presses closer together than the framework's own double tap window are one double tap.
    val doubleTapWindowMs = LocalViewConfiguration.current.doubleTapTimeoutMillis
```

Återkopplingen och radens slutläge (`PlayerScreen.kt:252-274`):

```kotlin
    fun acknowledgeSeek(seek: DoubleTapSeek, side: SeekSide) {
        seekFeedbackId++
        seekFeedback = SeekFeedback(deltaMs = seek.deltaMs, side = side, id = seekFeedbackId)
        controlsVisible = true
        interactionToken++
    }

    // The acknowledgement disappears on its own; a new double tap replaces it and restarts the timer.
    LaunchedEffect(seekFeedback) {
        if (seekFeedback == null) return@LaunchedEffect
        delay(SEEK_FEEDBACK_MS)
        seekFeedback = null
    }
```

### 1.2 Första trycket

1. `awaitFirstDown()` väntar på ett **okonsumerat** nedtryck (standard `requireUnconsumed = true`),
   så ett tryck som en knapp, reglaget eller en panel redan tagit emot startar aldrig varvet.
2. `waitForUpOrCancellation()` väntar tills fingret lyfts (eller gesten avbryts/konsumeras).
3. `seekTaps.press(...)` returnerar `null` för varje tryck som inte fullbordar ett dubbeltryck.
4. Då körs `toggleControls()` – **på samma punkt i gesten som före ändringen**. Den gamla
   `detectTapGestures { toggleControls() }` anropade `onTap` vid `up`; den nya loopen gör exakt
   samma sak. "Omedelbart" betyder alltså *på det första tryckets release, utan att vänta på ett
   eventuellt andra tryck* – inte på `down`. Ingen fördröjning har tillkommit, och ingenting hålls
   tillbaka i väntan på en andra press.

### 1.3 Andra trycket kopplas till det första

Kopplingen ligger i `SeekTapAccumulator.press` (`SeekTapAccumulator.kt:68-84`):

```kotlin
    fun press(
        side: SeekSide,
        nowMs: Long,
        positionMs: Long,
        minMs: Long,
        maxMs: Long,
        doubleTapWindowMs: Long,
    ): DoubleTapSeek? {
        val previous = previousPressAt
        previousPressAt = nowMs
        if (previous == null || nowMs - previous > doubleTapWindowMs) return null
        // This press completed the pair: the next press starts a new one, whatever the sequence
        // window says.
        previousPressAt = null
        return seek(side, nowMs, positionMs, minMs, maxMs)
    }
```

* Första trycket sparar sin tid i `previousPressAt` och returnerar `null`.
* Andra trycket jämför sin tid med den sparade: inom fönstret → paret fullbordas, tiden nollställs
  och `seek(...)` räknar fram målet. Trycket växlar då **inte** overlayn (det går i `if (seek != null)`-
  grenen), så två tryck ger en växling och en sökning.
* Utanför fönstret blir det andra trycket i stället *första trycket i ett nytt par*: `previousPressAt`
  sätts till dess tid och det växlar overlayn som ett vanligt enkeltryck.

### 1.4 Tidsgränsen – och om den är identisk med Androids

* **Värdet** är identiskt: `LocalViewConfiguration.current.doubleTapTimeoutMillis` är Compose's
  motsvarighet till `android.view.ViewConfiguration.getDoubleTapTimeout()` (300 ms på Android), samma
  värde som `detectTapGestures` själv använder för `onDoubleTap`.
* **Mätpunkterna skiljer sig däremot.** Här skickas `up.uptimeMillis` in för båda trycken, så
  fönstret mäts **up → up**. Ramverkets `detectTapGestures` mäter **första up → andra down**. Eftersom
  up → up = (andra down − första up) + andra tryckets varaktighet, är det praktiska fönstret något
  *kortare* än Androids: ett andra tryck som hålls nere länge kan falla utanför trots att det började
  inom 300 ms. Skillnaden är andra tryckets hålltid (typiskt 50–120 ms); se observation O1 i avsnitt 5.
* Båda trycken läses ur **samma klocka** (pekarhändelsens egen tidsstämpel), aldrig ur en väggklocka,
  vilket är varför testerna kan styra fönstret exakt med `advanceEventTime`.

### 1.5 Precis före respektive efter gränsen

Jämförelsen är `nowMs - previous > doubleTapWindowMs` (strikt större), alltså:

| Avstånd mellan trycken (up → up) | Resultat |
| --- | --- |
| < 300 ms | dubbeltryck: **en** sökning, ingen andra växling, rad synlig, pill visas |
| **exakt 300 ms** | dubbeltryck (`>` är strikt) |
| 301 ms … | två enkeltryck: två växlingar, **ingen** sökning, ingen pill |
| 301 ms men < 1 s | fortfarande två enkeltryck – ett *par* måste bildas först; en tidigare sekvens fortsätter inte utan ett nytt dubbeltryck |

### 1.6 Olika sidor av videon

Sidan bestäms per tryck (`down.position.x` mot halva bredden) och skickas med till `press`. Själva
*parningen* är sidoberoende: två snabba tryck på olika halvor räknas som ett dubbeltryck, och det är
**det andra tryckets** sida som söker. Det är konsekvent med regeln "vänd från det senaste logiska
målet" – ett vänstertryck efter ett högertryck blir ett riktningsbyte – men innebär att ett
osymmetriskt dubbeltryck tolkas som ett riktningsbyte i stället för att ignoreras.

### 1.7 Kan en sekvens ge fler än en sökning?

* **Per dubbeltryck (två tryck): nej.** Exakt ett `press`-anrop returnerar ett mål, och
  `seekTaps.press` anropas en gång per tryck. Två tryck = en `seekTo`.
* **Per sekvens: ja, medvetet.** Varje nytt dubbeltryck inom sekvensfönstret (1 s) ger en ny sökning
  – det är kravet "varje ytterligare dubbeltryck ökar hoppet".
* **Snabba tredje/fjärde tryck:** ett tredje tryck direkt efter ett par blir första trycket i ett nytt
  par och växlar overlayn; ett fjärde tryck fullbordar nästa dubbeltryck. En "trippeltryckning" ger
  alltså en sökning + en växling, aldrig två sökningar för samma par. `previousPressAt` nollställs när
  ett par fullbordas, vilket är det som garanterar detta.

### 1.8 Läckage från knappar, reglage och spårpanel

| Yta | Kan trycket nå gesten? | Varför |
| --- | --- | --- |
| `btn_play_pause`, `btn_seek_*`, `btn_channel_*`, `btn_player_tracks`, X | **Nej** | `awaitFirstDown()` kräver okonsumerat nedtryck; `clickable`/`detectTapGestures` i knappen konsumerar det. Samma regel som före ändringen, eftersom även den gamla `detectTapGestures` började med `awaitFirstDown()` |
| `player_seek_rail` | **Nej** | Reglaget har egen `detectTapGestures`/`detectDragGestures` som konsumerar; `PlayerSeekTouchTest` bevisar dessutom "en tap = en sökning", alltså ingen extra växling eller dubbelsökning |
| Spårpanelen | **Nej, och aldrig en sökning** | Panelens knappar konsumerar sina tryck; dess yta har inga handtag, men `settingsOpen` gör `currentSeekingAllowed` falsk och `!settingsOpen` stänger av växlingen, så ett tryck på panelens tomma yta gör ingenting alls |
| Dold overlay | Gesten fungerar (det finns inga knappar kvar i trädet) | `OverlayAlpha` tar bort innehållet vid alfa 0 |

**Not (O2):** den nya loopen *konsumerar inte* sina egna händelser, medan `detectTapGestures` gjorde
det (`down.consume()`). I spelaren finns ingen annan pekarhanterare på samma nodväg (videon är
`isClickable = false`, skalet har inga gestdetektorer), så det ger ingen beteendeskillnad – men det är
en faktisk skillnad mot före ändringen och värd att känna till om spelaren någon gång får en
föräldragest.

### 1.9 Två snabba tryck och kontrollradens slutläge

| Startläge | Två tryck = dubbeltryck | Två tryck utanför fönstret |
| --- | --- | --- |
| Raden **dold** | första trycket visar den; sökningen tvingar den synlig (`acknowledgeSeek`) → **synlig** | visa → dölj → **dold** (två växlingar) |
| Raden **synlig** | första trycket döljer den; sökningen tvingar den synlig → **synlig** | dölj → visa → **synlig** |

Ett fullbordat dubbeltryck lämnar alltså **alltid raden synlig** och startar om dess 6-sekunders
autohide (`interactionToken++`), oavsett startläge. Det är medvetet: kravet att första trycket växlar
direkt gör att växlingen inte kan undvikas, så slutläget görs förutsägbart i stället. Ett par som
*inte* fullbordas beter sig exakt som två enkeltryck före ändringen (netto oförändrat).

**Undantag (O3):** om `controller.seekTo(...)` returnerar `false` körs `acknowledgeSeek` inte, och
eftersom det andra trycket ändå inte växlar (`seek != null`) stannar raden i det läge första trycket
gav – dold om den var synlig. Det kan bara inträffa om grinden släppte igenom men kontrollern ändå
vägrar (strömmen stängs, längden blir okänd eller sökbarheten ändras mellan trycket och anropet).
Ingen felaktig sökning, ingen krasch, inget `ENDED` – men det är den enda vägen runt "alltid synlig".

### 1.10 Vad testerna bevisar – och inte bevisar

| Påstående | Bevisas av | Kommentar |
| --- | --- | --- |
| Ett dubbeltryck = exakt en sökning | `a double tap on the left/right …` (`assertSeeks` med ett element) | bevisar också att första trycket inte söker |
| Första trycket växlar direkt | `a single tap still toggles the overlay straight away` (assertion utan att klockan dras fram) | bevisar att ingen 300 ms-väntan finns |
| Två tryck utanför fönstret = två enkeltryck | `a second press after the window is another single tap` (400 ms) | se nedan |
| Dubbeltryck lämnar raden synlig | `a double tap leaves the controls visible` (start dold) | startläget "synlig" är inte separat testat, men följer av samma kodrad |
| Pillen uppdateras och försvinner | `…adds up to seventy five seconds` (`+75 sek`), `the acknowledgement disappears on its own` | – |
| Paus/play oförändrat | `playing and pausing are unchanged` (`[true, false, true]`) | – |
| Knappar ger ingen sökning | `a double tap on a control never seeks` | – |
| Live och icke-sökbar VOD ignoreras | tre tester (live utan längd, live med DVR, `seekable = false`) | – |
| Ny uppspelning nollställer | `a new playback starts a new sequence` | – |
| TV får ingen gest | `the television gets no seek from a double tap` + railen söker en gång | – |

**Om 400 ms-testet:** det skickar `down/up`, `advanceEventTime(400)`, `down/up` och bevisar tre saker:
(1) fönstret mäts i händelsetid, inte i väggklocka; (2) ett avstånd på 400 ms är utanför fönstret;
(3) två sådana tryck ger två växlingar och ingen sökning. Det bevisar **inte** att fönstret är exakt
300 ms – bara att det är kortare än 400 ms – och det rör inte gränsen (300/301 ms), inte heller att
värdet hämtas från `doubleTapTimeoutMillis` (det framgår bara av koden).

**Vad testerna inte bevisar alls:** gränsen på millisekunden; parning över sidogränsen; ett
trippeltryck; en misslyckad `seekTo` (O3); beteendet när `doubleTapTimeoutMillis` ändras av en
tillverkare; flerfingerstryck (två fingrar räknas som ett tryck eftersom `waitForUpOrCancellation`
väntar tills alla pekare är uppe).

---

## 2. Sökbarhet och controller

### 2.1 Den faktiska koden

`PlaybackEngine.kt` (kontraktet):

```kotlin
    /**
     * Whether the item that is loaded right now can actually be seeked.
     *
     * The controller asks before it applies an absolute seek, so a stream the engine reports as
     * unseekable (a live window without catch-up, an item Media3 still cannot search) is refused
     * instead of guessed from the duration. Engines that cannot say keep this default, which is the
     * rule the player already used: a known length is searchable.
     */
    val isSeekable: Boolean get() = durationMs > 0
```

`ExoPlaybackEngine.kt:541-551`:

```kotlin
    /**
     * Media3's own answer for the item that is loaded right now.
     *
     * This is the platform's verdict, not a guess from the duration: a live window without DVR, and
     * an item that is not ready yet, both report `false`, and the controller then refuses an
     * absolute seek instead of sending one that would be dropped or clamped by the engine.
     */
    override val isSeekable: Boolean
        get() = !released && request != null && player.currentMediaItem != null &&
            player.isCurrentMediaItemSeekable
```

`PlaybackController.kt` (`seekTo` och den nya kontrollen):

```kotlin
    fun seekTo(positionMs: Long): Boolean {
        if (closed || liveStream) return false
        val duration = engine.durationMs
        if (duration <= 0) return false
        // A duration alone is not enough: the engine has the last word on whether this item can be
        // seeked at all (a live window the platform reports as unseekable, an item still loading).
        if (!engine.isSeekable) return false
        val lastAllowed = (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L)
        engine.seekTo(positionMs.coerceIn(0L, lastAllowed))
        return true
    }
```

Den nya kontrollen är alltså **en enda rad** i den redan befintliga grindkedjan, placerad efter de
tre kontroller som fanns före fasen (stängd, live, okänd längd) och före klämningen.

### 2.2 Varför standardvärdet `durationMs > 0` är säkert

1. Det är **exakt den regel som gällde före fasen** – `seekTo` krävde redan `duration > 0`. Standard-
   värdet kan därför aldrig tillåta en sökning som tidigare nekades; det kan bara göra grinden
   *strängare* när en motor överrider.
2. Det är en `get()` som läses vid varje anrop, inte ett värde som fångas vid start, så det följer det
   objekt som spelas just nu.
3. Det påverkar bara `seekTo`. `seekBy` (knapparna) rör det inte, så ingen befintlig väg blir mer
   restriktiv än den var.

### 2.3 Produktionsimplementationer

Det finns **exakt en** implementation i produktionskoden: `ExoPlaybackEngine`
(`grep ": PlaybackEngine"` i `app/src/main` ger bara den, plus kontrollerns fält). Den överrider
`isSeekable` med Media3:s eget svar, och `Media3PlayerScreen` är den enda värden som skapar motorn.
Alla produktionsvägar går alltså genom rätt svar.

### 2.4 Testfakes och alternativa vägar

* `RecordingPlayer` (`FakePlaybackPlayer.kt`) har `var seekable = true` som standard och sätter
  `MediaItemData.setIsSeekable(...)`, vilket är precis vad Media3:s `SimpleBasePlayer` läser
  (`BasePlayer.isCurrentMediaItemSeekable()` → `getCurrentTimeline().getWindow(...).isSeekable`,
  verifierat i media3-common-1.4.1). En framtida testfake som modellerar en icke-sökbar ström måste
  sätta flaggan; annars rapporterar den `true`. Det gäller **bara tester** – ingen produktionsväg
  använder fejken.
* `PlayerRetryPositionTest.StubEngine` ärver standarden (`durationMs = 7 200 000` → `true`), vilket är
  korrekt för den VOD den modellerar.
* Ingen alternativ uppspelningsmotor finns i produktionen. Skulle en sådan läggas till utan att
  överrida `isSeekable` får den den gamla regeln – inte "alltid sant", utan "sant när längden är
  känd".

### 2.5 `isCurrentMediaItemSeekable` innan tidslinjen finns

Ja, den kan vara tillfälligt `false` innan objektet laddats: Media3 svarar `false` när tidslinjen är
tom, och överriden kräver dessutom `currentMediaItem != null`. Det är den **säkra** riktningen – okänt
beter sig som icke-sökbart – och den sammanfaller med att `duration` ännu är `TIME_UNSET` (negativ), så
`seekingAllowed` är falsk av två oberoende skäl.

**Om användaren dubbeltrycker innan sökbarheten rapporterats:** `currentSeekingAllowed` är falsk, så
`press()` anropas inte alls; båda trycken blir enkeltryck (två växlingar, netto oförändrad rad) och
ingen sökning, ingen pill skickas. Inget kan hamna fel och inget `ENDED` kan triggas.

### 2.6 Live stoppas alltid, även om Media3 säger sökbart

Tre oberoende spärrar:

1. `seekingAllowed` kräver `!request.isLive` – och det är `PlaybackRequest.isLive`, inte Media3:s
   bedömning. Gesten anropar då inte ens `press()`.
2. `PlaybackController.liveStream` sätts i `start(request, …)` från samma flagga och gör att `seekTo`
   returnerar `false` innan något skickas till motorn.
3. Testet `a live stream with a dvr window is still ignored` kör en live-ström som *rapporterar* en
   längd (och en sökbar fejk) och bevisar noll sökningar.

En DVR-kanal som Media3 skulle kalla sökbar kan alltså inte nå sökvägen, vilket är precis vad fasen
kräver (catch-up hör till en senare fas).

### 2.7 Påverkan på befintliga sökvägar

| Väg | Använder | Påverkas av `isSeekable`? | Slutsats |
| --- | --- | --- | --- |
| Seek railens tap/drag och piltryck | `controller.seekTo` | **Ja** | För en vanlig VOD svarar Media3 `true` → oförändrat. För ett objekt som Media3 kallar icke-sökbart gör reglaget nu ingenting i stället för att skicka en död sökning. Returvärdet ignoreras i UI:t, så inget annat ändras |
| ±10 s-knapparna (`btn_seek_back`/`btn_seek_forward`) | `controller.seekBy` | **Nej** | `seekBy` är orörd och har aldrig haft live- eller sökbarhetskontroll. Live-TV:s befintliga ±10 s beter sig alltså exakt som före fasen – inklusive dess kända inkonsekvens att den söker även på live |
| Dubbeltrycket | `controller.seekTo` | Ja | Avsiktligt |
| Uppspelningens start/resume | `engine.prepare` | Nej | `applyResumeOnce` anropar `player.seekTo` direkt, utan kontrollern – oförändrat |

Ingen befintlig sökväg har blivit mer tillåtande, och den enda beteendeförändringen (reglaget på
icke-sökbart material) är den som kravet i punkt 4 uttryckligen bad om.

---

## 3. Ackumulering och gränser

### 3.1 Den faktiska koden (`SeekTapAccumulator.kt`)

```kotlin
internal class SeekTapAccumulator(
    private val stepMs: Long = SEEK_TAP_STEP_MS,
    private val windowMs: Long = SEEK_TAP_SEQUENCE_WINDOW_MS,
) {
    private var previousPressAt: Long? = null
    private var lastDoubleTapAt: Long? = null
    private var targetMs: Long? = null
    private var directionBaseMs: Long? = null
    private var side: SeekSide? = null

    fun press(...): DoubleTapSeek? {
        val previous = previousPressAt
        previousPressAt = nowMs
        if (previous == null || nowMs - previous > doubleTapWindowMs) return null
        previousPressAt = null
        return seek(side, nowMs, positionMs, minMs, maxMs)
    }

    fun reset() {
        previousPressAt = null
        lastDoubleTapAt = null
        targetMs = null
        directionBaseMs = null
        side = null
    }

    private fun seek(side, nowMs, positionMs, minMs, maxMs): DoubleTapSeek? {
        val last = lastDoubleTapAt
        val currentTarget = targetMs
        val continuing = last != null && currentTarget != null && nowMs - last <= windowMs

        val from: Long
        val base: Long
        if (continuing) {
            from = currentTarget
            base = if (this.side == side) directionBaseMs ?: currentTarget else currentTarget
        } else {
            from = positionMs.coerceIn(minMs, maxMs)
            base = from
            directionBaseMs = null
        }

        val step = if (side == SeekSide.RIGHT) stepMs else -stepMs
        val target = (from + step).coerceIn(minMs, maxMs)

        this.side = side
        this.directionBaseMs = base
        this.targetMs = target
        this.lastDoubleTapAt = nowMs

        if (target == from) return null
        return DoubleTapSeek(targetMs = target, deltaMs = target - base)
    }
}
```

Anropet från spelaren ger `minMs = 0` och `maxMs = controller.durationMs − SEEK_END_GUARD_MS`
(minst 0), dvs. samma marginal som kontrollern sedan klämmer med.

### 3.2 Verifiering punkt för punkt

| Krav | Kodanalys | Täcks av |
| --- | --- | --- |
| **Fem dubbeltryck = exakt 75 s** | Varje par ger `from + 15 000` där `from` är föregående mål; ingen positionsläsning mellan stegen → 15/30/45/60/75 | `five right double taps add up to seventy five seconds` (ackumulatorn) och gesttestet med samma namn (615/630/645/660/675 s) |
| **Riktningsbyte från senaste logiska målet** | `continuing` grenen: `from = currentTarget`; `base = currentTarget` när sidan ändras → −15 från det senaste målet, sedan −30 | `a direction change turns from the last logical target` (båda nivåerna) |
| **Ett steg som inte kan flytta skapar inget felaktigt mål** | `target = (from + step).coerceIn(...)`; `if (target == from) return null` – inget `DoubleTapSeek` returneras, ingen sökning, ingen pill; målet ligger kvar och sekvensen lever | `a seek at the very beginning has nothing to do`, `a seek at the end stops one second before it` (andra paret) |
| **Aldrig under 0 eller över slutmarginalen** | Två oberoende klämningar: `coerceIn(minMs, maxMs)` i ackumulatorn och `coerceIn(0, duration − 1 000)` i `seekTo` | `a seek at the beginning stops at zero`, `a seek at the end stops one second before it` (7 199 000 = 7 200 000 − 1 000) |
| **Nytt playback request nollställer** | `LaunchedEffect(request) { … seekTaps.reset(); seekFeedback = null; … }` | `a new playback starts a new sequence` (efter +45 s blir nästa titels första dubbeltryck +15 s) |
| **Utgånget fönster återanvänder inget gammalt mål** | `continuing` kräver `nowMs − lastDoubleTapAt <= 1 000`; annars `from = positionMs.coerceIn(...)` och `directionBaseMs = null` | `the sequence ends when the window passes` (15 s igen, inte 30 s) |

**Observation om basen:** `positionMs` läses bara när en sekvens startar. Under sekvensen är det
uteslutande `targetMs` som styr, vilket är precis kravet "läs inte spelarens position på nytt för varje
dubbeltryck". Det syns också i gesttestet: fejken flyttar aldrig sin position vid en sökning, ändå
blir serien 615/630/645/660/675.

**Observation om `deltaMs`:** återkopplingen visar `target − base`, alltså den faktiskt utförda
förflyttningen. Vid kanten visas därför `−4 sek` i stället för `−15 sek` när bara 4 sekunder återstår
– det är avsiktligt (testet `a seek at the beginning stops at zero` låser det).

---

## 4. Godkända kontroller

| # | Kontroll | Resultat |
| --- | --- | --- |
| 1 | Första trycket växlar direkt, utan dubbeltrycksfördröjning | **Godkänd** |
| 2 | Andra trycket kopplas via `previousPressAt` och ger en sökning, inte en andra växling | **Godkänd** |
| 3 | Tidsgränsen är Androids värde (300 ms) men mäts up → up (O1) | **Godkänd med observation** |
| 4 | Beteendet precis före/efter gränsen är definierat (`>` strikt) | **Godkänd** |
| 5 | Olika sidor = riktningsbyte, dokumenterat | **Godkänd** |
| 6 | Högst en sökning per dubbeltryck | **Godkänd** |
| 7 | Inget läckage från knappar, reglage, panel | **Godkänd** |
| 8 | Två snabba tryck ger förutsägbart radläge (alltid synlig vid sökning) | **Godkänd med observation (O3)** |
| 9 | `isSeekable`-standarden kan bara skärpa, aldrig luckra upp | **Godkänd** |
| 10 | Enda produktionsmotorn exponerar Media3:s faktiska sökbarhet | **Godkänd** |
| 11 | Okänd/ännu ej rapporterad sökbarhet → ingen sökning | **Godkänd** |
| 12 | Live stoppas även om Media3 säger sökbart | **Godkänd** |
| 13 | ±10 s-knapparna och `seekBy` är opåverkade | **Godkänd** |
| 14 | 15 s per steg, 75 s på fem, riktningsbyte från senaste mål | **Godkänd** |
| 15 | Gränser vid 0 och `duration − 1 000` | **Godkänd** |
| 16 | Reset vid nytt request, utgånget fönster och öppnad panel | **Godkänd** |

---

## 5. Kvarstående observationer och risker

| # | Observation | Allvar | Kräver korrigering? |
| --- | --- | --- | --- |
| O1 | Dubbeltrycksfönstret mäts **up → up** i stället för ramverkets **up → down**. Ett långsamt andra tryck (hållet nere ~100 ms) kan falla utanför 300 ms trots att det började i tid | Låg | **Nej.** Värdet är Androids; bara mätpunkterna skiljer. Kan jämnas ut i en senare fas genom att skicka `down.uptimeMillis` för parningen, men det gör fönstret *längre* än ramverkets i stället – ingen variant blir exakt, och ingen påverkar säkerheten |
| O2 | Gesten konsumerar inte längre sina egna pekarhändelser (den gamla `detectTapGestures` gjorde det) | Låg | **Nej.** Ingen annan pekarhanterare finns på nodvägen; videon är inte klickbar och skalet har inga gester. Värt att komma ihåg om spelaren får en föräldragest |
| O3 | Om `seekTo` nekar efter att grinden släppt igenom (ström stängs, längd blir okänd, sökbarhet ändras mellan tryck och anrop) växlar andra trycket varken overlayn eller söker, så raden kan stanna dold | Låg | **Nej.** Ingen felaktig sökning, inget `ENDED`, ingen krasch; fönstret är millisekunder brett. Kan stängas i en senare fas genom att växla i `else`-grenen även när `seek != null` men sökningen nekades |
| O4 | Reglaget visas fortfarande för ett objekt som Media3 kallar icke-sökbart (det gör ingenting när man trycker) | Låg/kosmetisk | **Nej.** Reglaget fick inte ändras i den här fasen; `seekingAllowed` skulle kunna inkludera `controller.isSeekable` i en senare fas |
| O5 | Testerna pinnar inte millisekundgränsen, parning över sidogränsen, trippeltryck, eller O3 | Låg (täckningsskuld) | **Nej.** Kodanalysen ovan täcker beteendet; testerna bevisar de scenarier kraven räknade upp |

**Risker som kvarstår oförändrade från fasrapporten:** ingen enhets- eller emulatorverifiering (gesten
är den mest enhetskänsliga funktionen hittills), ett dubbeltryck växlar overlayn en gång (följd av
kravet på omedelbart enkeltryck), och live med catch-up kräver fortfarande en egen modell.

---

## 6. Bedömning

**Godkänd.** Alla åtta granskningspunkter är genomgångna mot den faktiska koden:

* Gesten har en enda sökning per dubbeltryck, ett omedelbart enkeltryck utan fördröjning, en
  tidsgräns som är Androids egen och ett förutsägbart slutläge för kontrollraden.
* Sökbarheten kommer från Media3 själv i den enda produktionsmotorn, standardvärdet kan bara skärpa
  grinden, okänt/ännu ej rapporterat material ger ingen sökning, och live stoppas av tre oberoende
  spärrar.
* Ackumuleringen räknar från det logiska målet, klämmer mot 0 och `duration − 1 000`, nollställs vid
  nytt request, utgånget fönster och öppnad panel, och skapar aldrig ett mål när inget kan flyttas.
* Ingen befintlig sökväg har ändrats oavsiktligt: `seekBy` och live-TV:s ±10 s är orörda, och
  reglagets enda skillnad (ingenting händer på icke-sökbart material) är den som efterfrågades.

**Ingen kodkorrigering krävs innan fas 12.6 kan godkännas.** De fem observationerna i avsnitt 5 är
låg-allvarsförbättringar för en senare fas, inte blockerare.

---

## 7. Read-only-bekräftelse

Ingen produktionskod och ingen testkod är ändrad i den här granskningen, inga tester har körts, ingen
APK eller versionshöjning har gjorts och ingenting är committat eller pushat. Endast den här filen har
tillkommit. Granskningen stannar här och inväntar beslut.
