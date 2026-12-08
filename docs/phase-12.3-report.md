# Fas 12.3 – PlaybackWatchdog: start- och stall-timeout

**Typ:** avgränsad produktionsändring + tester. Ingen commit, ingen push, ingen release-APK,
`versionCode 6` / `versionName 2.1.0` / `applicationId com.northstream.tv` och signeringen är
oförändrade. Fas 12.1:s och 12.2:s godkända ändringar är orörda (samma diffstat som före fasen).

**Utförd:** 7 dec. 2026.

**Resultat i rad:** en spelare som aldrig får bild, eller som slutar göra framsteg, avslutas nu med
ett begripligt fel i stället för en oändlig "Buffrar…". Tre konfigurerbara tak (live 25 s, VOD 30 s,
stall 45 s), en `PlaybackWatchdog` på 75 rader med egen timer, och 16 nya tester. Riktade tester
16/16 gröna, hela sviten **102 klasser / 775 tester / 0 fel / 0 skippade** (4m 2s).

---

## 1. Ändrade filer

| Fil | Typ | Ändring |
| --- | --- | --- |
| `playback/PlaybackTimeouts.kt` | **ny**, 45 rader | `data class PlaybackTimeouts(liveStartMs = 25_000, vodStartMs = 30_000, stallMs = 45_000, minCandidateMs = 8_000)` med `startMs(isLive)` och `DEFAULT`. Injicerbar i motorn. |
| `playback/internal/PlaybackWatchdog.kt` | **ny**, 75 rader | En timer, två faser (`START`/`STALL`), `arm(token, mediaId, phase, timeoutMs)`, `disarm()`, `onTimeout`. Rör aldrig spelaren. |
| `playback/internal/ExoPlaybackEngine.kt` | +177/−8 | Äger watchdogen: `requestToken`, `hasBeenReady`, `timeoutReported`, startbudget, `armWatchdog`/`onWatchdogTimeout`, samt arming/disarming på nio punkter (avsnitt 2.3). |
| `playback/PlaybackState.kt` | +18/−1 | Två nya orsaker: `START_TIMEOUT` och `STALLED`. |
| `ui/player/PlayerScreen.kt` | +2 | `reasonText` mappar de två nya orsakerna till nya strängar. Ingen ny panel, ingen ny navigering. |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | +2 var | `player_reason_start_timeout`, `player_reason_stalled` på engelska och svenska. |
| `src/test/java/.../ui/FakePlaybackPlayer.kt` | +23/−1 | `reportBuffering()` / `reportReady()`: faken kan nu rapportera en riktig `Player.STATE_*` (testhinder 5 i inventeringen). |
| `src/test/java/.../playback/PlaybackWatchdogTest.kt` | **ny**, 409 rader | 16 tester (avsnitt 5). |

`git diff --numstat` för fasens filer: `PlaybackState.kt` 18/1, `ExoPlaybackEngine.kt` 177/8,
`PlayerScreen.kt` 2/0, `values-sv` 2/0, `values` 2/0, `FakePlaybackPlayer.kt` 23/1 – plus tre nya
filer. Inga andra filer har rörts.

---

## 2. Implementation

### 2.1 `PlaybackWatchdog` – medvetet dum

```kotlin
internal class PlaybackWatchdog(private val scheduler: ReconnectScheduler) {
    enum class Phase { START, STALL }
    var onTimeout: ((requestToken: Int, mediaId: String, phase: Phase) -> Unit)? = null
    fun arm(requestToken: Int, mediaId: String, phase: Phase, timeoutMs: Long)
    fun disarm()
}
```

* **Egen scheduler-instans**, skapad i `ExoPlaybackEngine` (`PlaybackWatchdog(HandlerReconnectScheduler())`).
  En schemalagd reconnect och en pågående stall-timeout kan därför aldrig avbryta varandra – de har
  var sin slot.
* **En timer i taget**, `cancelPending()` före varje `postDelayed`, samma mönster som reconnect
  redan använder. Ingen coroutine, ingen ny timerstack, ingen `delay()`-loop.
* **Stänger sin egen klyka först.** Varje armad lambda fångar *sin* `(token, mediaId, phase)`; när
  den körs kontrollerar den att exakt den deadlinen fortfarande är den armade, och nollställer
  tillståndet innan `onTimeout` anropas. En uppgift som redan lämnat `Handler`-kön kan därför aldrig
  fyra för en nyare ström, och en timeout är single-shot.
* **Rör aldrig spelaren.** Ingen `stop`, ingen `release`, ingen navigering – den rapporterar bara.

### 2.2 Startbudget: kandidater får inte bli 75 sekunder

`ExoPlaybackEngine` sätter `startBudgetAt = nu + timeouts.startMs(isLive)` i `prepare`/`retry` och
låter varje armad START-deadline vara `max(startBudgetAt − nu, timeouts.minCandidateMs)`:

* Alla formatkandidater och reconnect-försök delar **en** budget per begäran, så tre format kan inte
  göra en död kanal till 3 × 25 s.
* Men en kandidat som börjar ladda sent får alltid `minCandidateMs` (8 s) – en långsam men fungerande
  alternativkandidat klipps alltså inte av i samma stund som den startar. Det är den fälla
  instruktionen pekade på, och den är testad (test 15).

### 2.3 Var watchdogen armas och avbryts

| Händelse | Kod | Åtgärd |
| --- | --- | --- |
| `prepare` (ny ström, kanalbyte) | `prepare` | `cancelPendingReconnect()` → `watchdog.disarm()`; `requestToken++`, `hasBeenReady = false`, `timeoutReported = false`, ny budget |
| `retry` | `retry` | samma nollställning (ett medvetet försök får rapportera en timeout igen) |
| varje `loadCandidate` (första kandidaten, reconnect, nästa format) | `loadCandidate` | `arm(START)` med den budget som återstår, nytt `mediaId` |
| `STATE_BUFFERING` efter en bild | `onPlaybackStateChanged` | `arm(STALL)` om `hasBeenReady && isActiveLoad && playWhenReady && !suppressed && nätet ONLINE` |
| `STATE_READY` | `onPlaybackStateChanged` | `hasBeenReady = true`, `disarm()` |
| `STATE_IDLE`, `STATE_ENDED` | `onPlaybackStateChanged` | `disarm()` – **`ENDED` är en normal avslutad uppspelning, aldrig en timeout** |
| `scheduleReconnect` | `scheduleReconnect` | `disarm()` – reconnect-försöket äger väntetiden |
| `play()` efter paus | `play` | ny full budget för den fas strömmen är i |
| `pause()` | `pause` | `disarm()` |
| `seekTo()` | `seekTo` | `arm(STALL)` med full tid – ett seek får sin egen väntan |
| nätet otillgängligt | `onNetworkUnusable` | `disarm()` (väntetexten tar över) |
| nätet tillbaka | `onNetworkUsable` | `arm()` igen om strömmen fortfarande buffrar |
| audio-fokus-suppression | `onPlaybackSuppressionReasonChanged` | `disarm()` när samtalet pausar, `arm()` när det släpper |
| `release` | `cancelPendingReconnect` (anropas av `release`) | `disarm()` |

### 2.4 Kontrollen vid fyring

`onWatchdogTimeout` (huvudtråden, samma som alla andra callbacks) avvisar deadlinen om något av
följande gäller:

```kotlin
if (released || timeoutReported) return
if (requestToken != this.requestToken) return          // annan generation
if (activeMediaId != mediaId || !isActiveLoad()) return // annat media item
if (player.playbackState != Player.STATE_BUFFERING) return
if (!player.playWhenReady) return                       // pausad av användaren
if (!network.canReachProvider()) return                 // medveten nätväntan
if (mutableState.value.failure != null) return          // redan rapporterat
```

Därefter sätts `timeoutReported = true` och **ett** `PlaybackFailure` publiceras med
`START_TIMEOUT` eller `STALLED` och det befintliga `candidateCount`. Felet går alltså in i exakt
samma flöde som ett Media3-fel: felpanelen visas, `Retry` anropar `engine.retry()`, `Back`/X går
genom `controller.close()` → `engine.release()`.

### 2.5 Vad som medvetet inte gjorts

* **Ingen automatisk kanalåtergång** och ingen ny navigeringsmekanism (uttryckligt undantaget i
  fasen). Live följer befintlig kanal- och felhantering; VOD följer befintlig stängning.
* **`STATE_ENDED` hanteras inte alls** av watchdogen; automatisk återgång till menyn när en film tar
  slut är ett separat framtida krav.
* Ingen ändring i reconnect-policyn, kanalzappningen, buffertprofilerna eller fokuslogiken.

---

## 3. Timeoutvärden

| Situation | Värde | Fält |
| --- | --- | --- |
| Live-TV startar inte | 25 s | `PlaybackTimeouts.liveStartMs` |
| Film/serie startar inte | 30 s | `PlaybackTimeouts.vodStartMs` |
| Pågående uppspelning fastnar | 45 s | `PlaybackTimeouts.stallMs` |
| Golv per sen kandidat | 8 s | `PlaybackTimeouts.minCandidateMs` |

Motivering: `ZAP`-profilen startar på 800 ms buffert och första HLS-segmentet är 2–6 s, så 25 s för
live är 4–25× normalvärdet men under den tid en tittare accepterar en tom skärm. `STABLE` väntar
2 500 ms och en films första segment kan vara stort, därför 30 s. Ett stall får 45 s eftersom Media3
återstartar efter 1,5–5 s och hela reconnect-kedjan är kortare – men en verkligt fastlåst ström ska
inte få stå en minut. Alla fyra går att injicera, och testerna använder 100/200/300/50 ms.

---

## 4. Testhindret från inventeringen

`RecordingPlayer` (`FakePlaybackPlayer.kt`) rapporterade alltid `STATE_READY` så fort ett media item
fanns, så ingen test kunde hamna i buffring. Faken har nu:

```kotlin
fun reportBuffering()   // invalidateState() → Player.STATE_BUFFERING
fun reportReady()       // invalidateState() → Player.STATE_READY
```

`getState()` använder överstyrningen när den är satt, annars det gamla beteendet (READY/ENDED/IDLE).
Det gör att testerna driver **spelarens faktiska tillstånd**: motorn reagerar via sin
`Player.Listener`, och watchdogen läser `player.playbackState` vid fyring – ingen testflagga
kontrolleras i stället för spelaren.

`FakeScheduler` finns fortfarande i fyra befintliga testfiler; den nya testklassen har en egen liten
kopia (med möjlighet att köra en redan avbruten uppgift, vilket "sen timeout" kräver). Ingen av de
fyra andra rördes – den minsta säkra lösningen.

---

## 5. Tester (16, `PlaybackWatchdogTest`)

| # | Test | Verifierar |
| --- | --- | --- |
| 1 | `a live channel that never shows a picture fails after the live ceiling` | Live når aldrig READY → `START_TIMEOUT` efter konfigurerad tid (100 ms), en laddning |
| 2 | `a film that never shows a picture fails after the on-demand ceiling` | VOD når aldrig READY → `START_TIMEOUT` efter VOD-taket |
| 3 | `a stream that had a picture and then stalls fails after the stall ceiling` | READY → BUFFERING → `STALLED` |
| 4 | `buffering that returns to READY before the deadline is not a failure` | Återhämtning före deadline → ingen timer, inget fel, `READY` |
| 5 | `a pause during buffering cancels the deadline and resuming starts a new one` | Paus → ingen timeout; play → ny full tid |
| 6 | `a channel chosen during a deadline is not failed by the old one` | Kanalbyte under timeout; gamla deadlinen dödar inte nya kanalen |
| 7 | `leaving the player cancels the deadline and nothing fires afterwards` | `release()` → timer borta, ingen sen fyring |
| 8 | `a deadline armed for an older request is rejected by the engine` | Gammal token/media-id når motorn → avvisas |
| 9 | `repeated firings produce exactly one timeout` | Samma uppgift två gånger → samma `PlaybackFailure`-instans, inte två |
| 10 | `the timeout never releases the player itself` | Timeout → 0 release; livscykeln → exakt 1 release |
| 11 | `an offline network cancels the deadline instead of failing the stream` | Offline → timer borta, ingen fel, `NETWORK_OFFLINE`-notis |
| 12 | `the deadline is armed again when the network comes back` | Online igen → ny deadline, fyrar korrekt |
| 13 | `normal playback never schedules a deadline` | Normal uppspelning → ingen timer, inget fel |
| 14 | `a reconnect owns the wait and the watchdog takes over again after it` | Reconnect + watchdog: reconnect disarmar, laddar om, watchdogen tar över; timeout schemalägger ingen ny reconnect |
| 15 | `a late format candidate gets its own floor and the old deadline cannot fire it` | Kandidatbyte vid 90 % av budgeten → ny kandidat får `minCandidateMs`, gammal deadline avvisas, `candidateCount = 2` |
| 16 | `seeking and resuming do not turn into a permanent failure` | Seek → ny full stall-tid; READY → disarm, inget fel |

Alla tider är injicerade (100/200/300/50 ms) och alla timers är fake – inget test väntar 25–45 s.

---

## 6. Resultat

**Riktade tester** (`--tests PlaybackWatchdogTest`): 16 tester, 0 fel, 0 skippade, 3,2 s.

**Hela sviten** (`testDebugUnitTest --rerun-tasks --no-build-cache`):
**102 klasser / 775 tester / 0 fel / 0 errors / 0 skippade**, `BUILD SUCCESSFUL in 4m 2s`
(logg: `artifacts/phase-12.3-test-after.log`, siffrorna räknade ur JUnit-XML:erna).
Före fasen: 101 klasser / 759 tester (12.2) → +1 klass, +16 tester.

**Regression i de berörda sviterna** (alla gröna):

| Svit | Tester |
| --- | --- |
| `PlaybackWatchdogTest` (ny) | 16 |
| `ReconnectTest` | 11 |
| `NetworkReconnectTest` | 16 |
| `ChannelSwitchTest` | 5 |
| `PlaybackPositionTest` | 17 |
| `PlayerSeekPositionTest` | 6 |
| `PlaybackProfileTest` | 4 |
| `PlaybackSessionTest` | 5 |
| `PlayerLifecycleTest` | 8 |
| `PlayerRetryPositionTest` | 1 |
| `PlayerScreenTest` | 19 |
| `PlaybackSeekTest`, `PlayerSeekTest`, `PlayerTrackPanelTest`, `MediaSession*` | gröna |

Ingen assertion har tagits bort, ingen tolerans lagts till och inget test har skippats.

---

## 7. Kvarstående begränsningar

* **Ingen emulator- eller enhetskörning i den här fasen.** Beteendet är verifierat på JVM-nivå mot
  `RecordingPlayer`; att "Buffrar…" faktiskt ersätts av panelen efter 25 s på en TV med en verkligt
  död kanal är inte sett. Ingen APK byggdes.
* **45 s vid seek** i en obuffrad del av en film är fortfarande en bedömning; ett mycket långsamt
  seek kan i teorin nå taket. Seeken får i och för sig en ny full tid, vilket mildrar det.
* **`minCandidateMs` (8 s)** är en avvägning: den skyddar en långsam kandidat men gör att en död kanal
  med tre format kan ta upp till ~41 s innan felet kommer.
* **`START_TIMEOUT` och `STALLED`** är nya orsaker i `PlaybackFailureReason`; de påverkar inga andra
  konsumenter (endast `PlayerScreen.reasonText` mappar dem), men en framtida diagnostikvy bör känna
  till dem.
* **Live-fallback till föregående kanal** är medvetet inte implementerad (utesluten i fasen).

---

## 8. Bekräftelse

Ingenting har committats och ingenting har pushats. Inga versionnummer, `applicationId` eller
signeringsinställningar har ändrats, ingen release-APK har byggts och ingenting har publicerats.
Fas 12.1:s och 12.2:s ändringar är orörda.

---

## 9. Kompletterande säkerhetsgranskning (7 dec. 2026)

**Avgränsning:** endast granskning av den kod som fasen redan levererat. **Ingen produktionskod och
ingen testkod har ändrats, inga tester har körts om, ingen emulator har använts, ingenting har
committats eller pushats.** Avsnittet är en komplettering; avsnitt 1–8 står oförändrade.

Läshänvisningarna (`ExoPlaybackEngine.kt:NNN`) gäller den granskade revisionen.

### 9.1 Total startbudget och alternativa format

**Hur budgeten räknas.** `prepare` (rad 504–515) och `retry` (rad 577–590) sätter en gång per
begäran:

```kotlin
startBudgetAt = nowMillis() + timeouts.startMs(request.isLive)   // 25 s live, 30 s VOD
```

Varje armad START-deadline räknas vid armningstillfället (`armWatchdog`, rad 824–837):

```kotlin
budget = maxOf(startBudgetAt - nowMillis(), timeouts.minCandidateMs)   // golv 8 s
watchdog.arm(requestToken, mediaId, START, budget)
```

**Är 25 sekunder en absolut gräns?** Nej. 25 s är en **budget för hela begäran**, inte ett tak för
användarens väntan. Exakt en laddning kan aldrig överskrida budgeten (första kandidaten armar
`startBudgetAt − nu` ≈ 25 s). Allt som laddas *efter* att budgeten är slut får i stället golvet
8 s, och varje sådan laddning kan lägga till ytterligare 8 s.

**Hur `minCandidateMs = 8_000` påverkar totaltiden.** Golvet tillämpas på **varje** armning efter
att budgeten tagit slut – inte bara på en ny *formatkandidat*, utan också på varje
**reconnect-försök** (reconnect går via `loadCandidate`, rad 814, som armar START igen). Antalet
laddningar per begäran är därför:

| Ström | Per kandidat | 3 kandidater |
| --- | --- | --- |
| Live (`maxAttempts = 2`) | 1 start + 2 reconnect = 3 laddningar | 9 laddningar |
| VOD (`maxAttempts = 1`) | 1 start + 1 reconnect = 2 laddningar | 6 laddningar |

**Samma princip för VOD?** Ja, identisk kod – endast `startMs(isLive)` skiljer (30 s i stället för
25 s). Golvet och reconnect-arithmetiken är desamma.

**Maximal faktisk väntetid vid tre misslyckade kandidater** – två helt olika fall:

| Fall | Live | VOD | Varför |
| --- | --- | --- | --- |
| Kandidaterna **hänger** (ingen bild, inget fel) | **25 s** | **30 s** | Första START-timeouten är terminal: den publicerar felet och ingen fallback sker. Alternativa format provas aldrig. |
| Kandidaterna **felar sent** (fatalt fel precis före varje deadline) | **≈ 89 s + ~9 s backoff ≈ 98 s** | **≈ 70 s + ~3 s backoff ≈ 73 s** | 25 s (första laddningen) + 8 × 8 s (åtta efterföljande laddningar), plus reconnect-backoff 1 s/2 s per kandidat |

Siffran **~41 s i avsnitt 7** motsvarar `25 + 8 + 8`, det vill säga **bara de tre
formatkandidaterna** och inga reconnect-försök. Den är alltså korrekt för det fallet men **underskattar
den absoluta övre gränsen**; rätt läsning är tabellen ovan.

Två observationer som hör hit:

1. **En hängande första kandidat provar aldrig format 2 och 3.** Watchdog-timeouten publicerar felet
i stället för att gå vidare i `fallBackOrFail`. Det gör 8-sekundersgolvet verkningslöst i just det
fall där ett alternativt format hade kunnat rädda kanalen – och det gör att "tre kandidater" i
praktiken betyder "en kandidat" så länge kandidaterna hänger i stället för att fela.
2. **Reconnects får samma golv som kandidater.** Det är den enskilt största källan till att
25-sekundersbudgeten kan bli ~90 s.

#### Förslag: en förlängning per begäran (rekommenderat)

Behåll budgeten och golvet, men gör golvet till en **engångsförlängning** i stället för ett golv per
armning:

```kotlin
// nytt fält
private var floorGranted = false

// i armWatchdog, START-grenen
val remaining = startBudgetAt - nowMillis()
val floor = if (!floorGranted && remaining < timeouts.minCandidateMs &&
                 /* denna laddning är en ny formatkandidat, inte en reconnect */
                 isNewFormatCandidate) {
    floorGranted = true
    timeouts.minCandidateMs
} else 0L
val budget = maxOf(remaining, floor)
```

* `floorGranted` nollställs i `prepare`/`retry` tillsammans med `timeoutReported`.
* Reconnect-laddningar skickar `isNewFormatCandidate = false` och får alltså **bara** den budget som
  återstår – de kan aldrig förlänga väntan.
* Om budgeten är slut och förlängningen redan är använd armar vi inget: felet publiceras direkt i
  stället för att vänta i ytterligare 8 s.

**Resultat:** absolut övre gräns **25 + 8 = 33 s live** och **30 + 8 = 38 s VOD**, oberoende av antal
kandidater och reconnect-försök. En långsam men fungerande kandidat får fortfarande sina fulla 8 s –
den får dem bara en gång per begäran. Det uppfyller båda kraven i uppdraget samtidigt, och regeln går
att uttrycka i en rad och testa med befintliga tidsinjektioner (100/200/300/50 ms).

#### Alternativ (om en förlängning inte räcker som garanti)

* **B – hårt tak.** Inför `hardStartAt = prepareTid + startMs + minCandidateMs` och klipp varje
  deadline mot den: `min(max(remaining, minCandidateMs), hardStartAt − now)`. Samma 33/38 s, men en
  kandidat som startar sent kan få mindre än 8 s (i värsta fall ~0,1 s), vilket äter upp själva
  syftet med golvet. Kombinera då med regeln "starta ingen ny kandidat senare än
  `hardStartAt − minCandidateMs`".
* **C – trimning.** Sänk `minCandidateMs` till 4–5 s och klipp mot `startMs + minCandidateMs`.
  Enklast, men ger svagare skydd för en långsam kandidat och löser inte reconnect-multiplikationen.

#### Separat produktbeslut (ingår inte i förslaget)

Om man vill att en **hängande** kandidat ska prova nästa format måste START-timeouten få falla
vidare *en* gång till en oprövad kandidat innan felet publiceras. Det ändrar regeln "endast ett fel
per begäran" till "ett fel först när inget mer finns att prova" och bör beslutas separat – det är
inte en buggfix, utan en beteendeändring.

### 9.2 Paus, nätverk och bakgrundsläge

| Situation | Avaktiveras | Återaktiveras | Timeout efter återupptagning |
| --- | --- | --- | --- |
| **Paus under START** | `pause()` → `watchdog.disarm()` (rad 554–559) | `play()` (rad 532–552): `startBudgetAt` sätts **om** till `nu + startMs` och START armas | Full ny starttid: 25 s live / 30 s VOD |
| **Paus under STALL** | samma `pause()` → `disarm()` | `play()` → `arm(STALL)` med full tid | 45 s |
| **Återupptagning efter paus** | – | `play()`; fasen väljs av `hasBeenReady` (rad 538), budgeten nollställs bara när strömmen aldrig fått bild (rad 541) | 25/30 s om aldrig READY, annars 45 s |
| **Nätverk offline under START** | `onNetworkUnusable()` (rad 391–411) → `watchdog.disarm()` (rad 398), väntetext publiceras | `onNetworkUsable()` (rad 413–440): `arm(START)` om status fortfarande är BUFFERING | `max(återstod, 8 s)` – se 9.2.1 |
| **Nätverk offline under STALL** | samma `disarm()` | `onNetworkUsable()` → `arm(STALL)` | 45 s (full tid) |
| **Nätverk åter online** | – | Om `awaitingNetwork`: `scheduleReconnect()` → `loadCandidate()` → `arm(START)`. Annars direkt `arm()` med aktuell fas | 8 s eller återstod vid START; 45 s vid STALL |
| **Appen i bakgrunden** | `PlayerScreen` `ON_STOP` → `controller.onBackground()` → `engine.pause()` → `disarm()` (rad 202–209 i `PlayerScreen.kt`) | `ON_START` → `onForeground()` → `engine.play()` → ny full budget | 25/30 s respektive 45 s, exakt som efter en manuell paus |

**Ingen timer försvinner permanent** i någon av de åtta raderna: varje `disarm()` ligger i ett par med
en explicit återarmning, och alla återarmningar är idempotenta (`arm()` avbryter föregående uppgift
först). Två detaljer som skyddar mot falska fyringar i bakgrunden och vid standby:

* `pause()` avbryter timern **innan** appen lämnar skärmen, så en timeout kan aldrig publiceras medan
  användaren inte ser spelaren.
* Budgetklockan är `SystemClock.uptimeMillis` (rad 122–124) och `Handler.postDelayed` använder samma
  klocka. Båda står stilla under djup sömn, så budget och timer kan inte hamna i otakt efter en lång
  standby – en timer som "gått ut i fickan" kan inte uppstå.

**9.2.1 – Startbudgeten äts upp av ett nätavbrott (mindre, men verkligt).** `startBudgetAt` är
väggklocka och pausas inte i `onNetworkUnusable`. Efter ett längre avbrott under START är budgeten
slut, och `onNetworkUsable` armar då med golvet: **användaren får 8 s på sig** när nätet kommer
tillbaka, oavsett om avbrottet var 20 sekunder eller 20 minuter. Motorn gör tvärtom för
reconnect-budgeten – `onNetworkUnusable` återbetalar ett avbrutet försök uttryckligen – så det här är
en inkonsekvens, inte ett medvetet val. Samma sak gäller efter ett långt telefonsamtal under START
(`onPlaybackSuppressionReasonChanged`, rad 233–243, armar utan att nollställa budgeten).

*Förslag:* behandla nätåterkomst under START som en ny chans – nollställ `startBudgetAt` en gång
(eller använd samma `floorGranted`-flagga som i 9.1) när `onNetworkUsable` armar START. Det är två
rader och gör att avbrottet inte straffar ut strömmen.

**9.2.2 – Medvetet timerlöst fönster.** Under själva reconnect-backoffen (1–2 s) finns ingen
deadline, eftersom `scheduleReconnect` disarmar och först `loadCandidate` armar igen. Fönstret är
bundet av backofftiden och därför ofarligt, men det bör stå i rapporten att det finns.

### 9.3 Generationsskydd och felrapportering

| Fall | Skydd | Resultat |
| --- | --- | --- |
| **Ny kanal medan gammal timeout väntar** | `prepare` → `cancelPendingReconnect()` (disarm + `scheduler.cancelPending()`) → `requestToken++` → nytt `mediaId` i `loadCandidate` | Gammal uppgift är både avregistrerad och, om den ändå körs, avvisad på token **och** media-id |
| **Ny VOD-titel medan gammal timeout väntar** | Exakt samma väg (`prepare`); dessutom nollställs `failedPositionMs` och `hasBeenReady` | Samma som ovan, plus att föregående titels felposition inte följer med |
| **Gammal avbruten timer som ändå körs** | Lambdan fångar `(token, mediaId, phase)` och jämför mot de armade fälten innan den gör något; `onWatchdogTimeout` jämför en gång till mot `requestToken`/`activeMediaId`/`isActiveLoad()` | Avvisas tyst. Ingen sidoeffekt, ingen felpublicering |
| **Två timeout-signaler nära varandra** | Timern är single-shot (nollställer sig innan callbacken), `timeoutReported` sätts före publicering (rad 859), och både `armWatchdog` (rad 826) och `onWatchdogTimeout` (rad 851) vägrar när den är satt | Exakt **ett** `PlaybackFailure`; den andra signalen kan inte ens armas |
| **Release samtidigt som timeout ska utlösas** | Allt körs på huvudtråden (`HandlerReconnectScheduler` postar till `Looper.getMainLooper()`), `release()` → `cancelPendingReconnect()` → `disarm()` och sätter `released = true`; `onWatchdogTimeout` kontrollerar `released` först | Antingen publiceras felet strax före release (ofarligt – ingen navigering, ingen release) eller avvisas. Watchdogen rör aldrig spelaren, så ingen användning efter `player.release()` är möjlig |

Skyddet är **två oberoende lager** (watchdoggens egen deadline-identitet och motorns generationskontroll),
vilket är rätt konstruktion: även om en uppgift skulle slinka igenom `removeCallbacks` avvisas den av
motorn. `timeoutReported` är det som gör "endast ett fel per begäran" till en invariant i stället för
en förhoppning.

**9.3.1 – `timeoutReported` överlever en sen återhämtning (verkligt hål).** `STATE_READY` nollställer
`failure` men **inte** `timeoutReported` (rad 203–215):

```kotlin
Player.STATE_READY -> {
    mutableState.update { it.copy(status = READY, failure = null, notice = null) }
    hasBeenReady = true          // timeoutReported är fortfarande true
    watchdog.disarm()
}
```

Scenario: START-timeouten firar vid 25 s och panelen visas → strömmen får data vid 27 s → `READY`,
panelen försvinner, bilden spelas. `timeoutReported` är kvar som `true`, så när strömmen senare
buffrar vägrar `armWatchdog` (rad 826) att arma – **och även `play()` (rad 537), `seekTo()` (rad 566)
och `onNetworkUsable()` (rad 422) är blockerade för resten av begäran**. Resultatet är precis det
fasen skulle eliminera: oändlig buffring, nu utan timer, tills användaren trycker Retry eller byter
kanal. Samma sak gäller efter en `STALLED` som återhämtar sig.

Sannolikheten är låg (kräver återhämtning *efter* att timeouten redan firit), men konsekvensen är
allvarlig och mekanismen är exakt den här fasens ansvar.

*Förslag:* nollställ `timeoutReported` när en rapporterad timeout följs av en bild – det vill säga
i `STATE_READY`, om `failure?.reason` var `START_TIMEOUT` eller `STALLED`. Regeln blir då "ett fel per
sammanhängande försök" i stället för "ett per begäran". Det är den tolkning som krävs för att
löftet ska hålla; den bokstavliga tolkningen (ett per begäran) är oförenlig med en sen återhämtning.
Om man absolut vill behålla ett fel per begäran måste spelaren i stället stoppas vid timeout, vilket
är en större ändring och inte rekommenderas. Implementationen behöver ett test för just
"timeout → sen READY → ny buffring" när beslutet är taget.

### 9.4 Slutsats

**Mekanismerna är säkra:** ingen timer kan ligga kvar och fyra för en avslutad ström, inget fel kan
rapporteras två gånger, ingen release kan krocka med en fyring, och ingen kodväg lämnar en armad
timer efter `release`. Paus-, nätverks- och bakgrundsflödena har alla ett explicit par av
avaktivering och återaktivering.

**Två saker bör åtgärdas innan fasen slutgodkänns som "användaren kan aldrig fastna i oändlig
buffring":**

1. **9.3.1** – `timeoutReported` måste nollställas när en bild kommer tillbaka, annars finns en
   (smal) väg tillbaka till exakt den bugg fasen stänger.
2. **9.1** – 25 s är en budget, inte ett tak; med reconnect-försök kan en felande kanal ta
   ~90 s (live) / ~73 s (VOD). Förslaget "en förlängning per begäran" ger 33 s / 38 s utan att
   försämra villkoret för en långsam men fungerande kandidat.

**Rekommendation:** åtgärda 9.3.1 och välj 9.1-alternativ A (gärna tillsammans med 9.2.1) i en
liten uppföljning med två–tre nya tester, varefter fasen kan slutgodkännas. Utan de ändringarna är
implementationen fortfarande en stor förbättring och tekniskt välbyggd, men rubrikens löfte gäller
med två dokumenterade undantag.

Vid den här granskningen ändrades ingen produktionskod och ingen testkod, inga tester kördes om,
ingen APK byggdes och ingenting committades eller pushades.

---

## 10. Korrigering av de tre granskningsfynden (7 dec. 2026)

**Typ:** avgränsad produktionsändring + 12 nya tester. Ingen commit, ingen push, ingen release-APK.
`applicationId com.northstream.tv`, `versionCode 6`, `versionName 2.1.0` och signeringen är oförändrade.
Fas 12.1:s och 12.2:s ändringar är orörda (samma diffstat som före fasen). `PlayerScreen.kt`,
strängarna och `PlaybackWatchdog.kt` ändrades **inte** i det här steget.

### 10.1 Aktiv starttid och en engångsförlängning

`startBudgetAt` (en väggklocksdeadline) är ersatt av tre fält i `ExoPlaybackEngine`:

| Fält | Betydelse |
| --- | --- |
| `startRemainingMs` | vad som återstår av startbudgeten, mätt i **aktiv** tid |
| `startCountedAt` | när den aktiva klockan senast startade, `0` = frusen |
| `startExtensionUsed` | om begärans **enda** förlängning är förbrukad |

```kotlin
// budgeten räknas bara medan motorn faktiskt väntar på bild och nätet når panelen
startRemaining(now) = if (startCountedAt == 0L) startRemainingMs
                      else (startRemainingMs - (now - startCountedAt)).coerceAtLeast(0)

// armning av START
budget = if (untriedCandidate && !startExtensionUsed && remaining < minCandidateMs) {
    startExtensionUsed = true              // engångsförlängning, endast för oprövad kandidat
    maxOf(remaining, minCandidateMs)
} else remaining
if (budget <= 0L) publishTimeout(START)    // inget att vänta med -> felet rapporteras direkt
```

* `beginStartBudget()` sätter `startRemainingMs = startMs(isLive)` och startar klockan – men bara om
  nätet når panelen (`resumeStartClock`). Anropas **bara** av `prepare` och `retry` – sedan
  korrigeringen i avsnitt 12 även formellt, eftersom `play` inte längre ger en ny budget.
* `pauseStartClock()`/`resumeStartClock()` fryser respektive återupptar klockan **utan att nollställa**
  budgeten.
* `fallBackOrFail` skickar `untriedCandidate = true` till `loadCandidate`; `prepare`, `retry` och
  reconnect skickar `false`. Därmed kan en reconnect varken använda eller återställa förlängningen.
* När både grundbudget och förlängning är slut publiceras `START_TIMEOUT` **direkt** i stället för att
  arma en deadline som inte kan hinnas. `publishTimeout()` avbryter samtidigt en eventuell kvarvarande
  deadline, så en timer kan aldrig ligga kvar bakom felpanelen.

**Tak (standardvärden):**

| Ström | Grundbudget | Förlängning | **Tak, aktiv starttid** |
| --- | --- | --- | --- |
| Live | 25 s | +8 s, en gång | **33 s** |
| VOD | 30 s | +8 s, en gång | **38 s** |

Antalet formatkandidater och reconnect-försök kan aldrig höja taket: de delar budgeten, och
förlängningen delas ut högst en gång per begäran. (Tidigare kunde `minCandidateMs` återanvändas vid
varje armning; avsnitt 7:s ~41 s och avsnitt 9.1:s ~90 s gäller därför inte längre.)

**Aktiv starttid vs total väggklocktid.** Taket gäller den tid motorn faktiskt väntar på en bild.
Väggklockan kan vara längre:

* tid med nätet otillgängligt räknas **inte** (se 10.3),
* reconnect-backoff (1–2 s per försök) räknas däremot som aktiv tid – det är tid användaren väntar –
  men den kan aldrig förlänga budgeten,
* en paus som tittaren själv gör räknas inte: `pause()` fryser klockan och `play()` fortsätter på
  samma återstod (korrigerat i avsnitt 12; före korrigeringen startade `play()` en ny budget). En
  paus kan aldrig ge en ny förlängning.

### 10.2 `timeoutReported` återställs vid verklig återhämtning

`STATE_READY` läser felet **innan** statusen skrivs och nollställer flaggan tillsammans med felet:

```kotlin
val recoveredFromTimeout = mutableState.value.failure?.reason.isTimeout()
mutableState.update { it.copy(status = READY, failure = null, notice = null) }
if (recoveredFromTimeout) timeoutReported = false
hasBeenReady = true
watchdog.disarm()
```

* Flaggan och felet kan aldrig hamna i otakt: de nollställs i samma andetag.
* Nästa buffringsperiod armas normalt (`STALL`), så en senare fastlåsning kan inte spinna utan timer.
* Två signaler i **samma** väntperiod ger fortfarande ett fel: `publishTimeout` sätter flaggan före
  publicering, `armWatchdog` och `onWatchdogTimeout` vägrar när den är satt, och en gammal timer
  avvisas av watchdoggens `(token, mediaId, phase)`.
* En gammal timer kan inte påverka en återhämtad uppspelning: efter `READY` är deadlinen avbruten,
  och skulle `Handler` ändå leverera den faller den på fas/bytestjämförelsen och på kravet att
  spelaren ska vara i `STATE_BUFFERING`.

**Felpanelen och statusen vid READY efter timeout.** `PlayerScreen` ritar panelen med
`failureMessage?.let { … }` och får `failure` från `PlaybackState`. Eftersom `READY` sätter
`status = READY` och `failure = null` i **samma** state-uppdatering försvinner panelen och
uppspelningsläget slås på samtidigt – ingen halv övergång, ingen panel kvar över en spelande bild.
`seekingAllowed` (som kräver `failure == null`) och `LaunchedEffect(failure)` (som fokuserar
Retry) reagerar på samma värde. Ingen UI-kod behövde ändras.

### 10.3 Startbudgeten bevaras vid nätavbrott

`onNetworkUnusable()` fryser klockan (`pauseStartClock(now)`), och samma sak gör den offline-gren i
`handleFatalError` som går till `awaitingNetwork`. `onNetworkUsable()` återupptar den
(`resumeStartClock(now)`) **innan** watchdogen armas igen, så nästa deadline får det som återstod –
aldrig en ny budget och aldrig flera förlängningar.

* Ett avbrott på tio minuter ger alltså samma återstående starttid som ett avbrott på en sekund.
* **Total väggklocktid kan därför överstiga 33/38 s** när nätet ligger nere. Det är avsiktligt:
  taket gäller aktiv starttid, och tiden i väntan på nätet är inte strömmens fel.
* Upprepade avbrott kan inte skapa nya budgetar: grundbudgeten sätts bara av `prepare` och `retry`
  (avsnitt 12), aldrig av nätverkshändelser, och förlängningen är en engångsflagga per begäran.

### 10.4 Nya tester (12, nummer 17–28 i `PlaybackWatchdogTest`)

| # | Test | Verifierar |
| --- | --- | --- |
| 17 | `a live start can never exceed the active ceiling` | Live: 100 ms grund + 50 ms förlängning = **150 ms (33 s)**; tredje formatet får ingen deadline, felet rapporteras direkt |
| 18 | `a film start can never exceed the on-demand ceiling` | VOD: 200 + 50 = **250 ms (38 s)**, samma princip |
| 19 | `an untried format candidate may use the one extension` | Kandidat som startar med 10 ms kvar får hela förlängningen |
| 20 | `a reconnect can neither use nor reset the one extension` | Reconnect får bara återstoden (10 ms); den oprövade kandidaten får fortfarande 50 ms |
| 21 | `no number of candidates can buy more than the ceiling` | Sex kandidater: taket hålls, alla sex laddas, inget fel före taket |
| 22 | `an outage during the start keeps the remaining budget` | 64 ms väggklocka, 100 ms aktiv start; 600 ms avbrott kostar ingenting |
| 23 | `the load after an outage is watched again with the preserved budget` | Offline-fel → väntan → online → reconnect → watchdog med bevarad budget → `START_TIMEOUT` |
| 24 | `repeated outages never hand out a new budget or a new extension` | Tre avbrott ger samma 40 ms; förlängningen delas ut en gång; 900 ms avbrott räknas inte |
| 25 | `a picture after a timeout clears the report and the flag behind it` | `READY` efter timeout: panel borta, status READY, ny `STALL`-deadline armad |
| 26 | `the buffering after a recovery can time out again` | Ny buffringsperiod ger ett **nytt** `STALLED`-fel |
| 27 | `two signals for the same waiting period still give one failure` | `play`, `reportBuffering`, `seekTo` och en dubbellevererad deadline ger samma felobjekt och ingen kvarvarande timer |
| 28 | `a cancelled deadline cannot disturb the playback that recovered` | En avbruten START-uppgift som körs sent felar inget och tar inte den nya STALL-deadlinen med sig |

Alla använder fake scheduler och injicerade millisekunder (100/200/300/50 ms); ingen väntar 25–45 s.
Två rättelser gjordes under skrivandet: en aritmetikmiss i test 24 (60 ms förbrukat, inte 40) och
`assertNotSame`-importen.

### 10.5 Resultat

**Riktade tester** (`--tests PlaybackWatchdogTest`): **28 tester, 0 fel, 0 errors, 0 skippade**, 3,19 s.

**Hela sviten** (`testDebugUnitTest --rerun-tasks --no-build-cache`):
**102 klasser / 787 tester / 0 fel / 0 errors / 0 skippade**, `BUILD SUCCESSFUL in 3m 48s`
(logg: `artifacts/phase-12.3-fix-test.log`; siffrorna räknade ur JUnit-XML:erna).
Före korrigeringen: 102 klasser / 775 tester → **+12 tester, samma klassantal**. Ingen assertion har
tagits bort, ingen tolerans lagts till och inget test har skippats.

### 10.6 Ändrade filer i det här steget

| Fil | Ändring |
| --- | --- |
| `playback/internal/ExoPlaybackEngine.kt` | Den aktiva budgeten (tre fält + fyra hjälpfunktioner), `publishTimeout`, `isTimeout`, `untriedCandidate`-flaggan, återställning i `STATE_READY`, frysning vid nätavbrott, reconnect-spärr när en timeout redan rapporterats. **+102/−2** i steget (287/10 mot HEAD, var 185/8). |
| `playback/PlaybackTimeouts.kt` | Endast KDoc: `minCandidateMs` beskrivs nu som en engångsförlängning (46 rader, var 45). Ingen beteendeändring i värdena. |
| `src/test/java/.../PlaybackWatchdogTest.kt` | 12 nya tester (17–28) + två request-byggare; 738 rader (var 409). |
| `docs/phase-12.3-report.md` | Det här avsnittet. |

`git diff --stat` för `PlayerScreen.kt` (2/0), `values/strings.xml` (2/0), `values-sv/strings.xml` (2/0),
`app/build.gradle.kts`, `AndroidManifest.xml` och `gradle/` är oförändrat sedan godkännandet:
`versionCode 6`, `versionName 2.1.0`, `applicationId com.northstream.tv`.

### 10.7 Kvarstående begränsningar

* **Ingen emulator- eller enhetskörning.** Beteendet är verifierat på JVM-nivå mot `RecordingPlayer`;
  att panelen faktiskt ersätter "Buffrar…" efter 33 s på en TV är fortfarande inte sett. Ingen APK byggdes.
* **Väggklockan kan överstiga 33/38 s** när nätet ligger nere. Avsiktligt; taket gäller aktiv starttid.
* ~~En paus som tittaren gör startar en ny aktiv budget.~~ **Åtgärdat i avsnitt 12:** pausen fryser
  budgeten och återupptagandet fortsätter på återstoden, så 33/38 s gäller per begäran även efter
  upprepad paus/play.
* **En timeout gör ingen fallback.** När budgeten är slut rapporteras felet även om ett oprövat format
  finns kvar (kandidaten laddas, men får ingen deadline). Det är samma princip som tidigare och den
  som gör taket möjligt; en fallback på timeout är ett separat produktbeslut (avsnitt 9.1).
* **Timeouten release:ar eller navigerar fortfarande inte.** Felpanelen med Retry/Back är enda vägen ut.

### 10.8 Bekräftelse

De tolv nya testerna och hela sviten är gröna. Ingenting har committats och ingenting har pushats.
Inga versionnummer, `applicationId` eller signeringsinställningar har ändrats, ingen release-APK har
byggts och ingenting har publicerats. Fas 12.1:s och 12.2:s ändringar är orörda.

---

## 11. Granskning: startbudgeten vid upprepad paus/play (7 dec. 2026)

**Typ:** avgränsad granskning. Ingen produktionskod och ingen testkod är ändrad, inga tester har
körts, ingen APK har byggts och ingenting har committats eller pushats. Avsnittet finns för att
förtydliga vad 33/38 s-taket i 10.1 faktiskt omfattar.

### 11.1 De fem kontrollerna

| # | Fråga | Svar | Underlag |
| --- | --- | --- | --- |
| 1 | Kan upprepad paus/play skjuta upp START-timeouten obegränsat? | **Ja.** Varje `play()` som träffar en buffrande ström börjar om med full budget. | `play()` rad 572–594: `if (status == BUFFERING && !timeoutReported)` → `beginStartBudget(timeouts.startMs(…))` (rad 583). `beginStartBudget` (rad 904) sätter `startRemainingMs = 25 000/30 000` och startar klockan. |
| 2 | Återställs `startExtensionUsed`? | **Nej.** Engångsförlängningen förblir förbrukad. | Flaggan nollställs bara i `prepare` (rad 553) och `retry` (rad 627); `play()` rör den inte. |
| 3 | Är `requestToken` oförändrad vid paus/play? | **Ja.** | `requestToken++` finns bara i `prepare` (rad 550) och `retry` (rad 624). En ny full budget delas alltså ut **inom samma generation**. |
| 4 | Är det bara `prepare`/`retry` som ska ge ny budget? | **Nej, det är avvikelsen.** `prepare` (rad 554) och `retry` (rad 628) gör rätt; `play()` (rad 583) gör det också. | — |
| 5 | Hur påverkas STALL av paus/återupptagning? | **Varje paus/play ger en ny full STALL-tid (45 s).** Startbudgeten läses aldrig i STALL. | `pause()` (rad 596–601) → `watchdog.disarm()`; `play()` → `armWatchdog(STALL)`, och STALL-grenen i `armWatchdog` (rad 872–877) använder alltid `timeouts.stallMs`. Samma gäller `seekTo()` (rad 603–612). |

**Hur `play()` nås i praktiken.** `togglePlay()` (PlaybackController rad 101–105) väljer `play()` när
`isPlaying == false` – och under en buffrande start är `isPlaying` alltid false. Ett enda tryck på
play/pause-knappen i overlayen (PlayerScreen rad 491) räcker alltså, utan att tittaren först pausat.
Samma sak ger `onBackground()`/`onForeground()` (PlayerScreen rad 205–206): appen tillbakakopplad
till telefonen under en långsam start ger en ny full budget varje gång. Notisen och låsskärmen går
**inte** den vägen – deras play skickas via `MediaController` → sessionen → `player` och anropar
aldrig `engine.play()`.

**En detalj som göms av återställningen.** `pause()` fryser inte den aktiva klockan
(`pauseStartClock` anropas bara vid nätavbrott, rad 289 och 431). Klockan fortsätter alltså ticka
under en tittarpaus och når 0 – men det syns aldrig, eftersom `play()` ändå kastar bort resten och
börjar om. På samma sätt fortsätter klockan efter `READY`: `STATE_READY` nollställer `hasBeenReady`
og disarmar, men pausar inte klockan. Det är i dag ofarligt (START armas aldrig igen inom samma
begäran efter en bild), men det betyder att "bevarad budget" bara gäller så länge ingen pause/play
sker.

### 11.2 Princip för princip

| Princip | Status |
| --- | --- |
| En och samma begäran har en sammanhängande startbudget | **Uppfylls inte.** Budgeten är sammanhängande per *opausat* startförsök, inte per begäran. |
| Pausen fryser återstoden | **Uppfylls inte.** `play()` ersätter den med en ny full budget; någon frysning vid `pause()` finns inte. |
| Återupptagandet fortsätter på samma återstod | **Uppfylls inte.** Det börjar på 25/30 s igen. |
| Engångsförlängningen återställs aldrig av paus/play | **Uppfylls.** Se 11.1 fråga 2. |
| Ny begäran via `prepare`/`retry` får ny budget | **Uppfylls.** Rad 554 och 628. |
| Nätavbrott bevarar återstoden | **Uppfylls.** `pauseStartClock`/`resumeStartClock` (rad 289, 431, 448, 919, 931); test 22–24. |

**Vad det betyder för taket i 10.1.** 33 s (live) och 38 s (VOD) gäller aktiv starttid i en
obruten startfas. Med paus/play blir den aktiva starttiden obegränsad: varje återupptagande ger upp
till 25/30 s till, och engångsförlängningen kan aldrig användas mer än en gång – men den behövs inte
heller för att komma förbi taket. Det är samma sak som 10.7 redan noterar; det som saknades var att
koppla det till `play()`-raden och till att det också gäller ett tryck utan föregående paus.

### 11.3 Bedömning

**En kodkorrigering behövs** om principen "en sammanhängande startbudget per begäran" ska gälla.
Den är liten och rör bara `play()`/`pause()`:

1. Ta bort `beginStartBudget(…)` ur `play()` (rad 583). Kvar blir `armWatchdog(START)`, som redan
   anropar `resumeStartClock` och räknar med `startRemaining` – alltså återstoden.
2. Låt `pause()` frysa klockan (`pauseStartClock(nowMillis())`) i stället för att bara disarma.
3. Låt `prepare`/`retry` behålla sina `beginStartBudget`-anrop; de är de enda som får ge ny budget.

Med den ändringen blir även ett *överflödigt* `play()` (knappen intryckad medan strömmen redan
buffrar, eller appen som kommer tillbaka) ofarligt: `armWatchdog` armar om med samma återstod i
stället för att lägga till tid. `startExtensionUsed` behöver inte röras – den delas redan ut högst en
gång per begäran.

**STALL är en separat fråga.** STALL har inget tak i kravet, och att en paus/play eller ett seek ger
en ny full 45 s är det beteende test 5 och test 16 uttryckligen slår fast. Om samma princip ska gälla
där krävs ett eget återstodsfält för STALL (mätt från `READY`/`BUFFERING`), vilket är en egen
uppgift – inte en del av den här korrigeringen.

**Tester som korrigeringen behöver** (nummer 29–32 i `PlaybackWatchdogTest`, med samma fake
scheduler): paus/play under START behåller återstoden; upprepad paus/play kan inte överskrida
25/30 s; ett `play()` utan föregående paus lägger inte till tid; engångsförlängningen är fortfarande
förbrukad efter paus/play. Test 5 måste fortsätta vara grönt – det mäter STALL, inte START, och ska
därför inte behöva ändras.

**Rapportens 10.1** bör i så fall omformuleras: raden om att `play()` "startar en ny aktiv startbudget"
blir då fel, och taket gäller per begäran även efter paus.

Ingen produktionskod, ingen testkod och inga tester har ändrats i det här steget.

---

## 12. Korrigering: en sammanhängande startbudget per begäran (8 dec. 2026)

**Typ:** avgränsad produktionsändring + fyra tester, enligt rekommendationen i 11.3. Ingen
versionshöjning, ingen APK, ingen commit, ingen push; `versionCode 6` / `versionName 2.1.0` /
`applicationId com.northstream.tv` och signeringen är oförändrade. Inget annat i
watchdog-implementationen är ändrat: STALL-budgeten, `PlaybackWatchdog`, nätverkshanteringen,
`requestToken` och förlängningsregeln står kvar som de var.

### 12.1 Ändringen i `ExoPlaybackEngine.kt`

**`play()` – ingen ny budget längre.** Anropet till `beginStartBudget(…)` är borttaget; kvar står
fasvalet och `armWatchdog`:

```kotlin
player.play()
if (mutableState.value.status == PlaybackStatus.BUFFERING && !timeoutReported) {
    armWatchdog(if (hasBeenReady) PlaybackWatchdog.Phase.STALL else PlaybackWatchdog.Phase.START)
}
```

Det räcker, eftersom START-grenen i `armWatchdog` redan gör det som behövs: `resumeStartClock(now)`
startar den frysta klockan och `startRemaining(now)` ger återstoden – ingen ny budget tilldelas.
Budgeten är därmed knuten till begäran i stället för till startförsöket.

**`pause()` – fryser i stället för att tappa.** Klockan fryses **innan** deadlinen tas bort, så det
finns inget fönster där en deadline kan fyra efter att budgeten slutat räknas:

```kotlin
player.pause()
pauseStartClock(nowMillis())
watchdog.disarm()
```

**Oförändrat:** `prepare()` och `retry()` är nu de enda som anropar `beginStartBudget`;
`startExtensionUsed` nollställs fortfarande bara där; `requestToken++` finns fortfarande bara där;
`onNetworkUnusable()`, offline-grenen i `handleFatalError()` och `onNetworkUsable()` fryser och
återupptar klockan precis som förut.

### 12.2 Paus efter READY – kontrollerat

* Efter `STATE_READY` sätts `hasBeenReady = true`, och START armas aldrig igen inom samma begäran:
  `loadCandidate` kräver `!hasBeenReady`, och `play()`, `onNetworkUsable()` samt
  `onPlaybackSuppressionReasonChanged()` väljer `STALL` när flaggan är satt. `startRemaining` läses
  därför inte i STALL-fasen.
* `pauseStartClock` är dessutom en no-op när klockan redan står stilla (`startCountedAt <= 0`), vilket
  den gör efter en förbrukad budget.
* STALL mäts uteslutande med `timeouts.stallMs` och armeras om vid `play()`/`seekTo()` som förut –
  pausen påverkar den inte. Test 5 och test 16 är oförändrade och gröna.

### 12.3 Effekt

| Situation | Före korrigeringen | Efter |
| --- | --- | --- |
| Play-tryck under buffring (utan föregående paus) | ny full 25/30 s | samma återstod |
| Paus → play under START | ny full 25/30 s | pausen fryser; play fortsätter på återstoden |
| App i bakgrunden → fram under START | ny full budget per växling | ingen ny budget |
| `prepare()` / `retry()` | ny budget | ny budget (oförändrat) |
| Nätavbrott under START | fryser/återupptar återstoden | oförändrat |
| Engångsförlängningen | förbrukas högst en gång per begäran | oförändrat |
| STALL efter paus/play eller seek | ny full 45 s | oförändrat (egen fråga, se 12.7) |

Taket i 10.1 gäller därmed **per begäran** även efter upprepad paus/play: 33 s (live) och 38 s (VOD)
aktiv starttid, oavsett hur många gånger tittaren pausar och återupptar.

### 12.4 Nya tester (29–32 i `PlaybackWatchdogTest`)

| # | Test | Verifierar |
| --- | --- | --- |
| 29 | `a pause freezes the start budget and the resume continues with the remainder` | 30 av 100 ms förbrukas, pausen fryser 70 ms; 600 s paus kostar ingenting; `play()` armar exakt 70 ms; `START_TIMEOUT` efter 30 + 70 ms aktiv starttid |
| 30 | `repeated pause and play can never extend the active start time` | Fem cykler om 20 ms aktiv tid ger återstoderna 80/60/40/20/0; den sista `play()` armar ingen deadline utan rapporterar `START_TIMEOUT` direkt; 2 s väggklocka, 100 ms aktiv start |
| 31 | `a play press while the stream is already buffering buys no new budget` | 40 ms förbrukade → `play()` armar 60 ms; tre tryck till → 30 ms; timeout vid 100 ms aktiv tid trots fyra tryck |
| 32 | `the one extension stays spent across a pause and a play` | Förlängningen använd vid 90 ms (50 ms armade); de sista 10 ms förbrukas under pausen; `play()` armar inget alls (`lastDelayMs` står kvar på 50 ms) och `START_TIMEOUT` rapporteras – ingen andra förlängning |

Alla fyra mäter **faktisk deadline och faktisk timeout**, inte bara att en intern metod anropades:
de läser `watchdogScheduler.lastDelayMs` (den tid watchdogen fick) och låter deadlinen fyra, samt
räknar aktiv starttid som väggklocka minus paustid.

### 12.5 Verifiering

* **Riktade tester** (`--tests PlaybackWatchdogTest --rerun-tasks --no-build-cache`):
  **32 tester, 0 fel, 0 errors, 0 skippade** (0,52 s enligt JUnit-XML; kommandot 1m 1s inklusive
  kompilering). `BUILD SUCCESSFUL`.
* **Hela sviten** (`testDebugUnitTest --rerun-tasks --no-build-cache`):
  **102 klasser / 791 tester / 0 fel / 0 errors / 0 skippade**, `BUILD SUCCESSFUL in 3m 22s`
  (logg: `artifacts/phase-12.3-pausefix-test.log`; siffrorna räknade ur JUnit-XML:erna, inte ur
  loggtexten). Före steget: 102 klasser / 787 tester → **+4 tester, samma klassantal**.
* Inga befintliga tester är ändrade, borttagna eller skippade, ingen assertion är mjukad och ingen
  tolerans tillagd. Test 5 (STALL efter paus/play) och test 16 (STALL efter seek) är orörda.

### 12.6 Ändrade filer i det här steget

| Fil | Ändring |
| --- | --- |
| `playback/internal/ExoPlaybackEngine.kt` | `beginStartBudget` borttagen ur `play()`; `pauseStartClock(nowMillis())` tillagd i `pause()`; kommentarerna beskriver den nya principen. **Netto +2 rader** (289/10 mot HEAD, var 287/10 före steget) – alla inom `play()` och `pause()`. |
| `src/test/java/.../PlaybackWatchdogTest.kt` | Fyra nya tester (29–32), 738 → 871 rader. |
| `docs/phase-12.3-report.md` | Det här avsnittet, samt rättade rader i 10.1, 10.3 och 10.7 som beskrev det gamla beteendet. |

Inga andra filer är rörda i steget. `git status` visar utöver dessa bara de sedan tidigare
ocommittade 12.1/12.2/12.3-filerna; `app/build.gradle.kts`, `AndroidManifest.xml` och `gradle/` är
oförändrade.

### 12.7 Kvarstående begränsningar

* **Ingen emulator- eller enhetskörning.** Beteendet är verifierat på JVM-nivå mot `RecordingPlayer`;
  att en TV faktiskt väntar 33 s även efter tio paus/play är inte sett i en app. Ingen APK byggdes.
* **STALL har fortfarande ingen sammanhängande budget.** En paus/play eller ett seek ger en ny full
  45 s (test 5/16). Det kräver ett eget återstodsfält och är uttryckligen utanför den här uppgiften.
* **Väggklockan kan fortsatt överstiga 33/38 s vid nätavbrott** (avsiktligt, se 10.3) – men inte
  längre genom paus/play.
* **En paus förlänger väggklockan utan att korta budgeten:** tiden i paus räknas inte, så en begäran
  kan sträcka sig över godtycklig väggklocka, men aldrig över 33/38 s aktiv starttid.

### 12.8 Bekräftelse

De fyra nya testerna och hela sviten är gröna, ingenting har committats och ingenting har pushats.
Inga versionnummer, `applicationId` eller signeringsinställningar har ändrats, ingen release-APK har
byggts och ingenting har publicerats. Fas 12.1:s och 12.2:s ändringar är orörda, och ingen del av
watchdog-implementationen utanför `play()`/`pause()` har ändrats.
