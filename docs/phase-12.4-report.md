# Fas 12.4 – automatisk återgång efter avslutad VOD

**Typ:** avgränsad produktionsändring + tester. Ingen APK, ingen release, ingen commit, ingen push.
`versionCode 6` / `versionName 2.1.0` / `applicationId com.northstream.tv` och signeringen är
oförändrade. Timeoutfunktionen från fas 12.3 och Live-TV:s beteende är orörda.

**Utförd:** 8 dec. 2026.

**Resultat i rad:** när en film eller ett serieavsnitt spelar klart normalt (`STATE_ENDED`) stängs
spelaren nu av sig själv och tittaren är tillbaka i exakt den vy som låg bakom spelaren – samma meny,
samma filter, samma scroll och samma fokus, eftersom återgången går genom den befintliga
`closePlayer()`-kedjan. Live-TV stängs aldrig av funktionen, och ett fel stängs aldrig. Ändringen är
**en effect i `PlayerScreen.kt`** (+20 rader) och en ny testfil med 9 tester. Riktade tester 45/45
gröna (9 nya + 36 befintliga spelartester), hela sviten **103 klasser / 800 tester / 0 fel /
0 errors / 0 skippade** (3m 35s).

---

## 1. Ändrade filer

| Fil | Typ | Ändring |
| --- | --- | --- |
| `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt` | ändrad, 26 rader mot 6 | Den gamla `LaunchedEffect(state.status)` (bara `saveProgress`) ersätts av samma effect med två request-ägda flaggor och den befintliga stängningsvägen för VOD. Ingen annan rad i filen är rörd. |
| `app/src/test/java/com/northstream/tv/ui/PlayerEndOfPlaybackTest.kt` | **ny**, 381 rader | 9 tester (avsnitt 4). Samma harnesk som `PlayerScreenTest`/`PlayerRetryPositionTest`. |
| `app/src/test/java/com/northstream/tv/ui/PlayerSeekTest.kt` | ändrad, 6/8 | Ett test vars premiss var det gamla beteendet är omformulerat (avsnitt 6). |
| `docs/phase-12.4-report.md` | **ny** | Den här rapporten. |

Inga andra filer är ändrade. `NorthStreamApp`, `NorthStreamMobileApp`, `LibraryScreen`,
`MobileLibraryScreen`, `PlaybackController`, `ExoPlaybackEngine`, `PlaybackWatchdog`,
`PlaybackTimeouts`, `PlaybackState`, resurserna och manifestet är orörda.

Not: `PlayerScreen.kt` innehöll redan ocommittat arbete från tidigare faser när fasen började
(`git diff` mot HEAD visar 25/3 för hela filen). Fasens egen ändring är den effect som beskrivs i
avsnitt 2 – 6 rader ut, 26 rader in.

---

## 2. Implementation

### 2.1 Effekten

```kotlin
// A film or an episode that played to its end is a normal finish, not a closing the viewer
// made: the player returns to the screen it came from, through the same [closePlayer] path as
// the X and the back gesture ...
var endedArmed by remember(request) { mutableStateOf(false) }
var endedHandled by remember(request) { mutableStateOf(false) }
LaunchedEffect(state.status, request) {
    if (state.status != PlaybackStatus.ENDED) {
        endedArmed = true
        return@LaunchedEffect
    }
    if (!endedArmed || endedHandled) return@LaunchedEffect
    endedHandled = true
    if (currentRequest.isLive) {
        controller.saveProgress(currentRequest.isLive, progressSink)
    } else {
        closePlayer()
    }
}
```

`closePlayer()` (`PlayerScreen.kt`) är den enda stängningsvägen och används redan av X-knappen,
systemets backgest och felpanelens "Tillbaka". Den gör `controller.close(...)` – som sparar
positionen, sätter `closed = true` och release:ar motorn exakt en gång – och anropar `onBack()`, som i
båda shellen är `closePlayback()`: `playback = null` + `playbackClosedToken++`. Den senare driver den
befintliga fokusåterställningen i `LibraryScreen` (`LaunchedEffect(playbackClosedToken)` →
`FocusRestoreRequest(lastPlaybackKey, token + 1)`). Ingen ny navigering, ingen ny meny, ingen ny
scroll- eller fokuslogik har byggts.

### 2.2 Varför de två grindarna

| Grind | Utan den | Vad den ger |
| --- | --- | --- |
| `state.status == ENDED` | En grind på "spelar inte" hade stängt felpanelen, som sätter `BUFFERING` + `failure` | Fel (`START_TIMEOUT`, `STALLED`, nät, HTTP …) kan aldrig nå stängningen |
| `if (currentRequest.isLive)` | En live-ström som rapporterar `STATE_ENDED` (t.ex. `#EXT-X-ENDLIST`) hade kastat ut tittaren i menyn | Live behåller exakt dagens beteende: bara `saveProgress`, som dessutom är en no-op för live |
| `endedHandled`, `remember(request)` | Flera `ENDED`-uppdateringar (eller en rekomposition innan overlayn hunnit bort) hade gett flera `onBack()` och därmed flera fokusåterställningar | Exakt en stängning per uppspelning |
| `endedArmed`, `remember(request)` | En `ENDED` som ligger kvar i state när skärmen återanvänds för en ny ström hade stängt den nya uppspelningen direkt | En gammal/fördröjd händelse kan bara stänga den ström som själv lämnat `ENDED` och sedan nått det igen |
| Ingen fördröjning alls | En "stäng om 5 s" hade kunnat köra efter att status lämnat `ENDED` (t.ex. ett seek bakåt) | Lämnar status `ENDED` före hanteringen avbryts effecten av sin egen nyckel – ingen fördröjd stängning finns |

Båda flaggorna är `remember(request)`, alltså per request: en kanalväxling eller ett nytt
uppspelningsärende på samma skärm nollställer dem.

### 2.3 Vad som inte är ändrat

* **Timeoutfunktionen från 12.3:** `beginStartBudget`, `armWatchdog`, `pauseStartClock`,
  `resumeStartClock`, `publishTimeout`, `PlaybackWatchdog` och `PlaybackTimeouts` är orörda.
  `ENDED` är fortfarande "ingen timeout" (watchdogen avväpnas i motorns `STATE_ENDED`-gren).
* **Live-TV:** zap, `onZap`, kanalnycklar, `liveChannels`/`liveIndex` och `onChannelPlay` är orörda.
  Den enda live-relevanta raden är grinden `isLive`.
* **BACK/X:** `closePlayer()` och `BackHandler` är oförändrade; en manuell stängning beter sig precis
  som förut (test 6).

---

## 3. Krav för krav

| # | Krav | Hur det uppfylls | Test |
| --- | --- | --- | --- |
| 1 | Endast VOD (`isLive == false`) | Grinden `if (currentRequest.isLive)`; film och avsnitt delar samma regel eftersom båda har `isLive = false` | 1, 2 |
| 2 | Live får aldrig auto-stängas | Samma grind; live tar `saveProgress`-grenen | 3 |
| 3 | Exakt en gång per session | `endedHandled` per request | 4, 6 |
| 4 | Flera ENDED ger inte dubbel stängning | Samma flagga; `controller.closed` skyddar dessutom release | 4 |
| 5 | Fel utlöser aldrig stängning | Grinden `status == ENDED` (fel är `BUFFERING` + `failure`) | 5 |
| 6 | Manuell BACK/X oförändrad | `closePlayer()` orörd | 6 |
| 7 | Gammal/fördröjd callback stänger inte ny uppspelning | `endedArmed` + `remember(request)`; ingen timer | 9 |
| 8 | Status som lämnar ENDED före hantering stänger inte | Effekten är keyad på `state.status` och stänger direkt – ingen fördröjning att avbryta | 7 |
| 9 | Live-TV:s beteende oförändrat | Se ovan | 3 |
| 10 | Timeoutfunktionen från 12.3 orörd | Inga rader i motorn/watchdogen ändrade; `PlaybackWatchdogTest` (32 tester) grönt | hela sviten |

---

## 4. Tester

Ny fil `app/src/test/java/com/northstream/tv/ui/PlayerEndOfPlaybackTest.kt`,
`@RunWith(RobolectricTestRunner::class) @Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")`,
`createAndroidComposeRule<ComponentActivity>()`.

Två harnesk, båda befintliga mönster:

* `render(...)` – `Media3PlayerScreen` + `RecordingPlayer` (som `PlayerScreenTest`): en riktig motor
  rapporterar `ENDED` via `player.finish()`, så hela kedjan motor → controller → overlay → `onBack`
  prövas.
* `renderScripted(...)` – `PlayerScreen` + en liten `ScriptedEngine` (samma grepp som
  `PlayerRetryPositionTest.StubEngine`), för de statusbyten en riktig spelare inte kan produceras
  fram på begäran: `ENDED` → ny ström, och feltillstånd.

| # | Test | Verifierar |
| --- | --- | --- |
| 1 | `a film that plays to the end returns to where it came from` | Film → `finish()` → `backCount == 1` och `releaseCalls == 1` |
| 2 | `an episode that plays to the end returns to its series` | Avsnitt → `finish()` → `backCount == 1`, en release |
| 3 | `a live stream that ends leaves the player open` | Live → `finish()` → `backCount == 0`, ingen release, X-knappen finns kvar |
| 4 | `repeated end updates close the player exactly once` | `READY → ENDED` två gånger → en stängning, en release |
| 5 | `a failure never closes the player` | `START_TIMEOUT`, `STALLED`, `NETWORK` → `backCount == 0`, ingen release, felpanelen finns kvar |
| 6 | `back still closes playback exactly once` | Systemets backgest → `backCount == 1`, en release |
| 7 | `an end that is gone before the overlay reacts closes nothing` | `ENDED` + `READY` i samma frame → 0 stängningar; nästa riktiga `ENDED` stänger (1) |
| 8 | `the end of a film saves a finished position` | Sinken får `(duration, duration)` och posten är `isFinished` → lämnar "Fortsätt titta" |
| 9 | `a stale end can never close the next playback` | Första strömmens `ENDED` → 1; request byts medan state fortfarande är `ENDED` → fortfarande 1; den nya strömmens eget slut → 2 |

Test 7 motsvarar krav 8: eftersom implementationen stänger **omedelbart** och effecten är keyad på
statusen finns ingen fördröjning som kan köra i efterhand. Testet visar att ett `ENDED` som är
överspelat innan kompositionen hunnit reagera inte stänger något, och att spelaren fortfarande
fungerar efteråt.

### 4.1 Testbegränsning (ärlig)

Shellen (`NorthStreamApp`/`NorthStreamMobileApp`) skapar `Media3PlayerScreen` **utan** injicerbar
`playerFactory`, så en `ENDED` kan inte drivas genom hela app-roten i Robolectric. Därför verifieras
triggern på overlaynivå (test 1–9) och återställningen i sig – meny, filter, scroll, fokus – på den
nivå där den redan är testad: `playbackClosedToken` → `FocusRestoreRequest`, som körs av den
befintliga BACK-vägen (`MovieDetailTest`, `SeriesFlowTest`, `MobileFocusRestoreTest`,
`LibraryScreenTest`). Ett shell-test skulle kräva att shellen får en injicerbar `playerFactory` – en
produktionsändring som inte ingick i det godkända förslaget.

Konsekvensen är att följande **inte** är maskinellt verifierat i den här fasen: att en TV efter en
automatisk stängning faktiskt landar på samma poster/avsnitt, att `MovieDetailPane`s fokus (som bara
begärs vid första kompositionen) räcker över en öppen film-detail, och att en riktig live-kanal som
rapporterar `ENDED` beter sig som test 3 säger. Det kräver enhet/emulator.

---

## 5. Testresultat

### 5.1 Riktade tester

```
~/gradle-lowmem.sh testDebugUnitTest \
  --tests "com.northstream.tv.ui.PlayerEndOfPlaybackTest" \
  --tests "com.northstream.tv.ui.PlayerSeekTest" \
  --tests "com.northstream.tv.ui.PlayerScreenTest" \
  --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 1m 9s`. Ur `app/build/test-results/testDebugUnitTest/TEST-*.xml`:

| Klass | Tester | Fel | Errors | Skipped |
| --- | --- | --- | --- | --- |
| `PlayerEndOfPlaybackTest` | 9 | 0 | 0 | 0 |
| `PlayerSeekTest` | 17 | 0 | 0 | 0 |
| `PlayerScreenTest` | 19 | 0 | 0 | 0 |

### 5.2 Hela sviten

```
~/gradle-lowmem.sh testDebugUnitTest --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 3m 35s` (logg: `artifacts/phase-12.4-test.log`). Räkningen är läst ur
`TEST-*.xml`, inte ur loggtexten:

| | Före fasen (12.3) | Efter fasen |
| --- | --- | --- |
| Klasser | 102 | **103** |
| Tester | 791 | **800** |
| Fel | 0 | **0** |
| Errors | 0 | **0** |
| Skipped | 0 | **0** |

`+1` klass och `+9` tester är exakt den nya filen. Inget befintligt test är borttaget (det
omformulerade testet i `PlayerSeekTest` räknas fortfarande som ett test).

---

## 6. Ändrad befintlig test – och varför

`PlayerSeekTest.a seek after the credits restarts the film` byggde på det gamla beteendet: att
overlayn ligger kvar efter `ENDED` så att tittaren kan spola tillbaka i eftertexterna. Det beteendet
är nu uttryckligen borttaget på begäran (krav 1–3), så testet kunde inte vara kvar oförändrat. Det är
omformulerat till
`a film that reaches the end returns instead of leaving a rail to seek in` och prövar samma sak ur
den nya ordningen: filmen har nått sitt slut (`player.isEnded`) och overlayn har bett värden att gå
tillbaka (`backCount == 1`).

Den underliggande motoregenskapen – att ett seek efter slutet lämnar `ENDED` – är oförändrad och
fortsatt testad i `PlayerSeekPositionTest.a seek after the end is applied and leaves the ended state`
(controller- och motornivå). Ingen assertion är försvagad: det gamla testet prövade en väg som inte
längre finns för VOD.

---

## 7. Avvikelser från inventeringen

| Inventeringen föreslog | Vad som byggdes | Varför |
| --- | --- | --- |
| En flagga (`endedHandled`) | Två flaggor: `endedHandled` + `endedArmed` | Krav 7 i uppdraget ("en gammal eller fördröjd callback får inte stänga en ny uppspelning") kräver att ett `ENDED` som ligger kvar i state vid ett request-byte inte stänger den nya strömmen. En flagga per request räcker inte för det; `armed` gör att bara den egna strömmens status får stänga. |
| 7 tester på overlaynivå + 3 på biblioteksnivå | 9 tester, alla på overlaynivå | Uppdragets testlista motsvarar de 7 första plus "gammal ENDED" och "status lämnar ENDED", som båda kräver styrda statusbyten (scripted engine). Biblioteksnivåns fokusåterställning är redan testad via BACK-vägen och rördes inte av fasen; inga nya tester duplicerades dit. |
| "kicka loss `MovieDetailPane`-fokus" som egen fas | Inte gjort | Utanför den minimala ändringen; kvarstår som känd risk (avsnitt 8). |

---

## 8. Kvarstående risker

1. **Fokus över en öppen film-detail.** `MovieDetailPane` begär fokus bara vid första kompositionen
   (`focusGranted`), så en återkomst över en öppen film-detail kan lämna skärmen utan fokuserat
   element. Samma sak gäller redan i dag för BACK; den blir bara vanligare när stängningen sker
   automatiskt. Verifieras bäst på enhet, och en egen liten fas kan låta panen begära fokus igen när
   `focusRestore.token` ändras.
2. **Mobilens rutnät** får ingen fokusåterställning efter spelarstängning (`MobileLibraryScreen`
   bumpar bara `playbackClosedToken`). Befintligt beteende, oförändrat av fasen.
3. **Live som rapporterar `ENDED`.** Att en riktig live-kanal gör det är inte observerat; grinden
   `isLive` gör frågan irrelevant för beteendet, och test 3 håller den på plats.
4. **Sista bildrutan.** Stängningen sker direkt vid `ENDED`; om Media3 rapporterar slutet innan sista
   bildrutan visats kan det upplevas som en hård klippning. En eventuell "slutkort"-vy är en separat
   produktfråga.
5. **Activity-recreation under `ENDED`.** `playback`/`screen` är `remember`, inte `rememberSaveable`,
   så efter en recreation finns ingen spelare att stänga. Befintlig begränsning.

---

## 9. Bekräftelse

Ingen APK och ingen release är byggd, inga versionnummer, `applicationId` eller
signeringsinställningar är rörda, och ingenting är committat eller pushat. Timeoutfunktionen från fas
12.3 och Live-TV:s beteende är orörda. Ändrade filer: `PlayerScreen.kt`, `PlayerSeekTest.kt`,
`PlayerEndOfPlaybackTest.kt` (ny), `docs/phase-12.4-report.md` (ny). Fasen stannar här och inväntar
granskning.

---

## 10. Slutgranskning

**Utförd:** 8 dec. 2026. Ren läsning av `PlayerScreen.kt`, `PlayerEndOfPlaybackTest.kt` och
ändringen i `PlayerSeekTest.kt`. Ingen kod, inga tester och inga andra dokument är ändrade och inga
tester är körda; det här avsnittet är det enda tillägget.

**Bedömning: godkänd.** Ingen korrigering krävs.

### 10.1 De åtta kontrollerna

| # | Fråga | Svar |
| --- | --- | --- |
| 1 | Vilken identifierare skiljer en ny begäran från den föregående, och är flaggorna bundna till den? | `request: PlaybackRequest` är en `data class`, så identifieraren är **strukturell likhet över alla fält** (`title`, `subtitle`, `sources`, `externalSubtitles`, `contentKey`, `posterUrl`, `isLive`, `seriesProviderId`, `seriesName`, `seasonNumber`, `episodeNumber`, `episodeTitle`). Overlayn har ingen monoton token (motorns `requestToken` är intern), och det behövs inte: en ny session är alltid en ny `PlaybackSession` med en annan `contentKey`/titel, och samma film igen blir en ny komposition. Båda flaggorna är `remember(request)`, alltså bundna till exakt den identifieraren. |
| 2 | Kan ett `ENDED` som ligger kvar stänga en ny request? | Nej. `endedArmed` startar `false` per request och sätts bara av den egna requestens status. Samma skydd gäller om kompositionen remountas (t.ex. `ProfileViewModelHost` byter nyckel) medan state fortfarande är `ENDED`. |
| 3 | Räcker `LaunchedEffect`-nycklarna, och kan en gammal coroutine leva vidare? | Ja. `(state.status, request)` är båda tillstånd som byter när svaret ändras. Effektkroppen har **inga suspensionspunkter**: den körs antingen klart synkront eller avbryts innan den börjat, så ingen halv skrivning och ingen kvarlämnad callback/timer finns. Flaggorna skrivs inifrån effekten men är inte nycklar, så ingen omstartsslinga uppstår; upprepad `armed = true` ignoreras av Snapshot. |
| 4 | Återställs flaggorna rätt, och kan de återställas för tidigt? | De nollställs bara när `request` blir strukturellt olik. En för tidig återställning kan inte ge dubbel stängning, eftersom `armed` då är `false`: den nya requestens eget status måste först lämna `ENDED`. Enda följden är att ett `ENDED` som aldrig sägs lämna `ENDED` inte stänger – dvs. exakt beteendet före fasen. |
| 5 | Kan `closePlayer()` köras mer än en gång via auto + BACK/X? | Den automatiska vägen stänger exakt en gång (`endedHandled`). I teorin kan auto-stängningen och ett manuellt BACK träffa samma frame innan overlayn lämnat kompositionen; då blir det två `onBack()`. `controller.close` är guardad av `closed` → **en** release och **en** progress-sparning; värsta fallet är en extra `playbackClosedToken++` och därmed en dubbel fokusbegäran med samma nyckel. Samma fönster finns redan i dag för två snabba BACK-tryck, så fasen ökar inte risken. |
| 6 | Gäller `isLive`-grinden även vid request-byte? | Ja. Effekten är keyad på `request` och läser `currentRequest` (`rememberUpdatedState` → alltid senaste). Efter en zap är antingen den nya requesten live (`saveProgress`-grenen, som dessutom är en no-op för live) eller så är `armed` `false`. Live kan därför aldrig stängas av funktionen. |
| 7 | Kan `START_TIMEOUT`, `STALLED` eller andra fel tolkas som normalt slut? | Nej. Motorn publicerar fel som `BUFFERING` + `failure` (`fallBackOrFail`, `publishTimeout`) och sätter `ENDED` bara i `Player.STATE_ENDED`-grenen. Ett `failure` kan i teorin samexistera med `ENDED` bara om ett fel kommer *efter* mediets slut – och då har stängningen redan körts. En extra `failure == null`-grind behövs inte. |
| 8 | Används färdig-semantiken och `playbackClosedToken`-vägen verkligen? | Ja, båda. `closePlayer()` → `controller.close(isLive, progressSink)` → `saveProgress` → `onProgress` → `savePlaybackProgress` → `ContinueWatchingStore.record`; vid `ENDED` är position == duration, `record` tar bort färdiga poster (`isFinished`) och `resumable()` filtrerar dem. `onBack` → `closePlayback()` i **båda** shellen → `playbackClosedToken++` → `LibraryScreen.LaunchedEffect(playbackClosedToken)` → `resumable` + `FocusRestoreRequest(lastPlaybackKey, restore.token + 1)`. Kedjan är identisk i `NorthStreamApp.kt` och `NorthStreamMobileApp.kt`. |

### 10.2 De nio testerna

| Test | Krav | Observerbart eller flaggnivå | Lucka |
| --- | --- | --- | --- |
| 1. film som spelar klart | 1 (film), 3 | Observerbart: riktig motor → controller → `onBack` + release | Ingen; hela kedjan prövas |
| 2. avsnitt som spelar klart | 1 (avsnitt) | Observerbart, samma kedja | Ingen – avsnitt och film delar regel |
| 3. live som tar slut | 2, 9 | Observerbart: 0 stängningar, ingen release, X kvar | `ENDED` kommer från fejken; ingen riktig live-kanal observerad |
| 4. upprepade `ENDED` | 3, 4 | Observerbar utgång, skriptad statussekvens | Sekvensen är `READY→ENDED` två gånger, inte två identiska `ENDED` (som StateFlow dedupar); en riktig spelare kan inte lämna två efter release |
| 5. manuellt BACK | 6 | Observerbart | Prövar inte auto + manuell i samma frame (10.1 punkt 5) |
| 6. fel | 5 | Observerbar utgång | Felen är skriptade, inte producerade av watchdogen; att motorn aldrig ger `ENDED` vid timeout vilar på `PlaybackWatchdogTest` |
| 7. status lämnar `ENDED` | 8 | Observerbar utgång, men vilar på att två StateFlow-skrivningar i samma frame kollapsar | Det finns ingen fördröjning att avbryta, så testet visar indirekt att ingen fördröjd stängning finns |
| 8. position/färdig | Position + färdig-semantik | Observerbart: `onProgress`-sinken + `ContinueWatchingEntry.isFinished` | Rör inte `ContinueWatchingStore` själv (täckt av `ContinueWatchingStoreTest`) |
| 9. gammal `ENDED` | 7 | Delvis intern: utgången är observerbar, men ”ny uppspelning” är ett request-byte på en redan stängd controller | Bevisar flaggåterställningen + `armed`-grinden, inte en riktig ny session (som i appen får ny komposition och ny controller) |

Sju av nio mäter observerbart overlay-beteende; test 4 och 9 använder skriptad status för att kunna framkalla
sekvensen, vilket redan är dokumenterat i avsnitt 4.1. Ingen lucka bedöms blockerande.

### 10.3 `PlayerSeekTest`

Det omformulerade testet tog bort två assertions: att railen fortfarande kan användas efter `ENDED` och
att ett seek efter slutet lämnar `ENDED`. Den första vägen finns inte längre för VOD – det är hela
poängen med fasen. Den andra är oförändrat motorbeteende och täcks av
`PlayerSeekPositionTest.a seek after the end is applied and leaves the ended state` (controller +
`RecordingPlayer`) samt av `PlayerSeekTest.a step close to the end stops one second before it`
(skyddet mot att spola förbi slutet). Ingen unik regressionstäckning är borta och antalet tester i
klassen är oförändrat (17).

### 10.4 Risker och minsta möjliga korrigering

Ingen faktisk risk som kräver korrigering hittades. Två observationer, båda utan åtgärd:

1. **Dubbel `onBack()` i samma frame** (auto-stängning + manuellt BACK). Release och
   progress-sparning är redan guardade; bara en extra fokusbegäran kan bli följden, och fönstret
   finns i dag för två snabba BACK-tryck. Minsta möjliga korrigering om man ändå vill stänga det:
   låt `closePlayer()` sätta `endedHandled = true` (en rad) så att den manuella vägen också kvitterar
   – men det rör BACK-vägen och rekommenderas inte utan enhetstest.
2. **`failure` samtidigt som `ENDED`** är teoretiskt möjligt men sker bara efter mediets slut, då
   stängningen redan kört. Ingen extra grind behövs.

### 10.5 Kvarstående begränsning: inte verifierat på TV eller emulator

Beteendet är verifierat i Robolectric på overlaynivå, inte på en fysisk TV eller i emulatorn:

* att TV:n verkligen landar på samma poster/avsnitt efter en **automatisk** stängning (fokuskedjan är
testad via BACK-vägen, men triggern är inte körd i ett riktigt shell),
* `MovieDetailPane`s fokus över en öppen film-detail (fokus begärs bara vid första kompositionen),
* en riktig live-kanal som rapporterar `STATE_ENDED` (grinden håller, men beteendet är osett),
* om slutet upplevs som en hård klippning (sista bildrutan),
* mobilen, där endast `playbackClosedToken` uppdateras och rutnätet inte får någon
  fokusåterställning (befintligt beteende).

**Slutbedömning: godkänd.** Implementationen uppfyller krav 1–10, testerna mäter rätt saker på rätt
nivå, och de dokumenterade luckorna är ärliga och icke-blockerande.
