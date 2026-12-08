# Fas 12.3 – Inventering: uppspelningstimeout och fastnad buffring

**Typ:** ren inventering. Ingen produktionskod, inga tester, ingen APK, inga versionsnummer, inga
commits eller pushar har rörts. Endast den här filen har tillkommit.

**Utförd:** 7 dec. 2026.

**Frågan:** vad händer i NorthStream TV när en kanal, film eller ett avsnitt aldrig börjar spela, och
när en pågående uppspelning fastnar i buffring?

**Svar i en rad:** appen har i dag **ingen tidsgräns för buffring alls** – ingen timer, ingen
watchdog, ingen räknare i `playback`-paketet. En ström som aldrig blir READY utan att Media3 kastar
ett fel lämnar "Buffrar…"-pillen på skärmen för alltid. Allt annat som en timeout behöver finns
redan: en enda `ExoPlayer`-instans per spelarskärm, generationsskydd mot gamla callbacks, en
befintlig enkel-timers-abstraktion (`ReconnectScheduler`), felpanel med Retry/Back och en enda
stängningsväg.

---

## 1. Metod och avgränsning

Läst igenom och spårat: `playback/`, `playback/internal/`, `ui/player/`, `ui/NorthStreamApp.kt`,
`ui/mobile/NorthStreamMobileApp.kt`, `data/playback/`, samt de befintliga testen för spelaren.
Sökningar som ligger bakom påståendet att ingen timeout finns:
`grep -rni "stall|watchdog|startTimeout|bufferingTimeout" app/src/main` gav **noll träffar i
spelarkoden** (endast `PlaybackProfile`-kommentaren om "after a stall" och `NetworkPolicy`, som gäller
datahämtning, inte uppspelning).

Ingen emulator och ingen riktig ström har använts i den här fasen. Alla iakttagelser om beteende är
lästa ur koden; det som kräver mätning är markerat som osäkerhet i avsnitt 11.

---

## 2. Kartläggning av befintlig spelarkod

### 2.1 Media3/ExoPlayer

| Beroende | Version | Fil |
| --- | --- | --- |
| `androidx.media3:media3-exoplayer` | **1.4.1** | `app/build.gradle.kts:101` |
| `media3-exoplayer-hls` | 1.4.1 | `app/build.gradle.kts:102` |
| `media3-exoplayer-dash` | 1.4.1 | `app/build.gradle.kts:103` |
| `media3-ui` (endast `PlayerView`/`AspectRatioFrameLayout`) | 1.4.1 | `app/build.gradle.kts:104` |
| `media3-session` (låsskärm/medieknappar) | 1.4.1 | `app/build.gradle.kts:107` |

Spelaren byggs på exakt ett ställe: `ExoPlaybackEngine.kt:80-82`, som
`ExoPlayer.Builder(c).setLoadControl(loadControl).build()` med appens egen `ProfileLoadControl`.
**Ingen** `HttpDataSource.Factory`, ingen `MediaSource.Factory`, ingen `setLoadErrorHandlingPolicy`
och inga egna connect/read-timeouts konfigureras (verifierat med grep över `app/src/main`). Det
betyder att Media3:s standarder gäller: `DefaultHttpDataSource` (8 s connect + 8 s read per
förfrågan) och `DefaultLoadErrorHandlingPolicy`. `Reconnect.kt:43-49` dokumenterar att det ger
3 försök för on-demand och 6 för progressiv live innan ett `PlaybackException` når appen – den
siffran är kodens egen uppgift och har inte verifierats i den här fasen.

### 2.2 Lager och ansvar

| Fil | Klass / ansvar |
| --- | --- |
| `playback/PlaybackEngine.kt` | Interfacet UI:t känner: `state`, `prepare`, `play`, `pause`, `seekTo`, `retry`, `clearNotice`, `onNetworkStatusChanged`, `release`. Inga Media3-typer läcker ut. |
| `playback/internal/ExoPlaybackEngine.kt` | **Enda** stället som rör `ExoPlayer`. Äger `Player.Listener`, reconnect, format-fallback, resume, nätverksväntan, release. |
| `playback/PlaybackState.kt` | `PlaybackStatus{IDLE,BUFFERING,READY,ENDED}`, `PlaybackFailure(reason, codeName, candidateCount)`, `PlaybackNotice(kind, attempt, maxAttempts, positionMs)`, `PlaybackState`. |
| `playback/PlaybackController.kt` | Overlayns enda ingång: `start`, `retry`, `togglePlay`, `onBackground`/`onForeground`, `seekBy`/`seekTo`, `saveProgress`, `close`, `dispose`. Äger `closed`-flaggan. |
| `playback/PlaybackProfile.kt` | `ZAP` (live) och `STABLE` (VOD) bufferparametrar. |
| `playback/internal/ProfileLoadControl.kt` | `LoadControl` vars profil kan bytas på en körande spelare (inget `setLoadControl` i Media3 1.4.1). |
| `playback/internal/Reconnect.kt` | `ReconnectScheduler` + `HandlerReconnectScheduler` (en pending åt gången), `ReconnectPolicy` (live 2, VOD 1 försök, 1 s→2 s→4 s med ±20 % jitter). |
| `playback/internal/AndroidNetworkMonitor.kt` | `NetworkAvailability{OFFLINE, UNVALIDATED, ONLINE}` (`playback/NetworkAvailability.kt:12`) → `engine.onNetworkStatusChanged`. |
| `playback/internal/PlaybackCommandGuard.kt` | Låsskärm/medieknappar: paus tillåts alltid, play i bakgrunden nekas; pausar som gjorts utanför appen registreras i `ViewerPauseRequests`. |
| `ui/player/PlayerScreen.kt` (899 rader) | Overlayn: buffrings-pill, notices, felpanel, kontroller, livscykel, stängning. |
| `ui/player/Media3PlayerScreen.kt` | Host: skapar **en** `ExoPlaybackEngine` per skärm, kopplar `MediaSessionBridge`, nätverksmonitor och `PlayerView`-ytan. |
| `ui/NorthStreamApp.kt` / `ui/mobile/NorthStreamMobileApp.kt` | Äger `PlaybackSession?`, kanalzappning och `closePlayback()`. |

### 2.3 Player-instansens livscykel

* **En instans per spelarskärm.** `Media3PlayerScreen.kt:62-87`: `remember { ExoPlaybackEngine(...) }`
  med `sessionFactory`, en `PlaybackController` per engine, en `AndroidNetworkMonitor` (endast
  produktion). Skärmen komponeras så länge `playback != null` i `NorthStreamApp.kt:145-176`.
* **Kanalbyte bygger inte ny spelare.** Zappningen (`NorthStreamApp.kt:161-173`) sätter en ny
  `PlaybackSession` med ny `request`; `PlayerScreen.kt:184-193` (`LaunchedEffect(request)`) nollställer
  skärmens per-ström-state och anropar `controller.start(...)` →
  `PlaybackController.start` (`:60`) → `engine.prepare` (`ExoPlaybackEngine.kt:431`). Samma
  `ExoPlayer`, samma yta, samma ljudfokus: `loadCandidate` (`:690`) gör `setMediaItem` + `prepare` +
  `play` och ger strömmen ett nytt `activeMediaId` (`"stream-${++loadGeneration}"`).
* **Stängning.** `PlaybackController.close(sink)` (`:191`) och `dispose(sink)` (`:200`) är identiska
  förutom namnet: spara position en gång, sätt `closed = true`, `engine.release()`.
  `engine.release()` (`ExoPlaybackEngine.kt:500`) är idempotent (`released`-flagga), avbryter
  reconnect och releasar sessionen före spelaren. `PlayerScreen.kt:196-200` (`DisposableEffect`)
  kallar `dispose` om kompositionen lämnas utan tryck.

### 2.4 `Player.Listener` och state-mappningen

`ExoPlaybackEngine.kt:141-190`. Allt sker på huvudtråden.

| Media3 | Kod | `PlaybackState` | Vad UI:t gör |
| --- | --- | --- | --- |
| `STATE_IDLE` | `:147` | `IDLE` | inget särskilt |
| `STATE_BUFFERING` | `:148-149` | `BUFFERING` | "Buffrar…"-pill (`PlayerScreen.kt:404-443`) |
| `STATE_READY` | `:151-163` | `READY`, `failure = null`, `notice = null`; nollställer `reconnectAttempt`, `awaitingNetwork`, `reconnectScheduled`; `applyResumeOnce()` | kontroller |
| `STATE_ENDED` | `:164-165` | `ENDED` | sparar position (`PlayerScreen.kt:273-277`) |
| `onPlayerError` | `:143` → `handleFatalError` (`:196`) | ev. `failure` | felpanel |
| `onIsPlayingChanged` | `:169` | `isPlaying` | play/pause-ikon |
| `onPlayWhenReadyChanged` | `:180` | `playWhenReady` | används av `onBackground` |
| `onPlaybackSuppressionReasonChanged` | `:185` | `suppressedByAudioFocus` | avgör om bakgrundspaus ska gälla |

**Viktigt för timeout:** `isActiveLoad()` (`:713`) jämför `player.currentMediaItem?.mediaId` mot
`activeMediaId`, och **endast** `STATE_READY` kontrollerar den. Övriga states skrivs rakt in i
`mutableState`. En gammal kanals `BUFFERING`-callback kan alltså i teorin sätta `BUFFERING` på en ny
kanal – i dag ofarligt (båda buffrar), men en watchdog får **inte** lita på `status` ensamt.

### 2.5 Befintlig felhantering och retries (tre nivåer)

1. **Media3 internt:** last- och read-fel retryas av `DefaultLoadErrorHandlingPolicy`
   (3/6 försök enligt `Reconnect.kt`), först därefter kommer `onPlayerError`.
2. **Motorn:** `handleFatalError` (`:196`) mappar felet till `PlaybackFailureReason`
   (`HTTP`, `NETWORK`, `TIMEOUT`, `NOT_FOUND`, `PARSE`, `DECODER`, `OTHER`, `:741-766`).
   - Retrybart (`NETWORK`, `TIMEOUT`) och ingen nätverksförbindelse → `awaitingNetwork`,
     `publishWaitingForNetwork()` – ingen budget spenderas.
   - Retrybart och budget kvar → `scheduleReconnect` (`:217`): **en** timer, `reconnectScheduled`
     som spärr, `scheduledFor = activeMediaId` som generationskontroll, 1 s/2 s/4 s + jitter.
   - Annars → `fallBackOrFail` (`:269`): nästa kandidatformat, eller `PlaybackFailure` när listan är
     slut.
3. **UI:t:** felpanelen (`PlayerScreen.kt:524-580`) med `player_failed`, orsakstext, `retry` och
   `back`. `Retry` → `controller.retry()` → `engine.retry()` (`:480`): nollställer kandidatlistan och
   börjar om från första formatet, på samma spelare.

Det finns **ingen** återhämtning för det fall där inget fel alls kommer: anslutningen står,
spelaren ligger kvar i `BUFFERING`, och ingen av de tre nivåerna har något att reagera på.

### 2.6 Live, film och serie

| | Live | Film | Avsnitt |
| --- | --- | --- | --- |
| Request | `PlaybackRequests.live` (`PlaybackRequest.kt:84`), `isLive = true` | `PlaybackRequests.movie` (`:103`) | `PlaybackRequests.episode` (`:111`) |
| Bufferprofil | `ZAP` (6 s / 20 s / start 800 ms / återstart 1 500 ms) | `STABLE` (50/50/2 500/5 000) | `STABLE` |
| Resume | aldrig (`applyResumeOnce`, `:717`) | en gång efter första READY, `RESUME_MIN_MS = 5 s`, 10 s skyddsmarginal mot slutet | samma |
| Zappning | ja, via `PlaybackSession.canZap`/`channelAfter` | nej | nej |
| Kanal-/titelbyte | ny `request` på samma spelare | samma | samma |
| Position sparas | nej (`saveProgress` returnerar direkt för live) | var 10:e sekund medan `isPlaying` + vid `ENDED` + vid close | samma |

Skillnaden som spelar roll för timeout: en livekanal **förväntas** visa bild nästan omedelbart
(800 ms startbuffert), en film får vänta 2,5 s, och en film har dessutom en känd position som inte
får tappas av en timeout.

### 2.7 Navigation in och ut ur spelaren

* In: `LibraryScreen.onPlay` → `playback = session` (TV: `NorthStreamApp.kt:126`; mobil:
  `NorthStreamMobileApp.kt` motsvarande). Spelaren ligger *ovanpå* biblioteket – biblioteket behålls
  i kompositionen.
* Ut: X-knappen, back-gesten och felpanelens "Back" går alla via `closePlayer()`
  (`PlayerScreen.kt:178-181`) → `controller.close(...)` + `onBack()` → `closePlayback()`
  (`NorthStreamApp.kt:55-58`) → `playback = null`, `playbackClosedToken++`.
* `playbackClosedToken` används av biblioteket för att återställa fokus till rätt kort
  (`LibraryScreen.kt`), dvs. en kontrollerad återgång finns redan. **En timeout som publicerar
  `failure` behöver alltså inte hitta på någon ny navigering** – den kan använda samma väg som en
  vanlig stängning.

### 2.8 Nätverksavbrott och återanslutning

`AndroidNetworkMonitor` → `controller.onNetworkStatusChanged` (`:79-83`, no-op efter stängning) →
`engine.onNetworkStatusChanged` (`:317`):

* Nätet borta: avbryt pending reconnect, **återbetala** den spenderade försöksbudgeten
  (`:334-338`), sätt `awaitingNetwork` om något var avbrutet, publicera **en** väntetext
  (`NETWORK_OFFLINE`/`NETWORK_WAITING`, `:372`).
* Nätet tillbaka: endast om `awaitingNetwork` **och** `playWhenReady` → `scheduleReconnect` igen.
* Spelaren pausad av användaren samtidigt → ingen automatisk återupptagning (`:352-355`).

Detta är den enda "tidsmässiga" mekanism som finns i dag, och den är reaktiv (väntar på ett event)
– inte en klocka.

---

## 3. De tre situationerna

### 3.1 A – Live-TV som inte startar

**I dag:** `prepare` → `BUFFERING` → `loadCandidate` (setMediaItem/prepare/play). Blir det aldrig
READY: "Buffrar…" i all oändlighet. Kommer det ett fel: reconnect (max 2 för live, 1 s/2 s), sedan
nästa kandidatformat, sedan felpanelen. Ingen tidsgräns.

**Vad en timeout måste bestämma:**

| Fråga | Förslag |
| --- | --- |
| När startar klockan? | I `prepare` (dvs. när en ny kanal laddas), inte vid första `BUFFERING`-callbacken – annars kan en kanal som aldrig ens når buffring slippa undan. |
| När återställs den? | Vid `STATE_READY`, vid `engine.play()` efter användarens paus, och vid ny `prepare`/`retry`. **Inte** vid kandidatbyte och inte vid reconnect: en kanal ska ha en gemensam tidsbudget, annars blir värsta fallet 3 kandidater × 2 reconnect × 25 s. |
| Kanalbyte under timeout | Ny `request` → `prepare` → klockan nollas och den gamla avbryts. Skyddas av samma generations-id som reconnect använder. |
| Tillbaka till föregående kanal? | Ja, men **en gång** och bara om en tidigare kanal i samma session faktiskt blev READY. Kräver ett litet minne i värden (`NorthStreamApp`/`PlaybackSession`), inte i motorn. Utan minne: felpanel + "Tillbaka" till kanallistan. Aldrig automatiskt upprepat (risk för zapp-loop när leverantören är nere). |
| Felmeddelande | Felpanelen som redan finns, med kanalens namn (`player_error_title` finns), en ny orsakstext för "kanalen svarade inte i tid", Retry + Tillbaka. |

### 3.2 B – Film eller serie som inte startar

**I dag:** samma väg som live, men med `STABLE`-profilen (2,5 s innan start) och max 1 reconnect.
Ingen tidsgräns; ingen skillnad mellan "har aldrig startat" och "buffrar om".

**Vad som krävs:**

* En flagga per ström: `hasBeenReady`. Utan den går A/B (aldrig startat) och C (fastnade efter
  start) inte att skilja åt – och en 45 s stall-timeout skulle då också gälla första starten.
* Kopplingen till rätt titel och rätt instans: klockan måste bära `(requestToken, activeMediaId)`
  och vid fyring kontrollera att båda fortfarande gäller, precis som `scheduleReconnect` gör med
  `scheduledFor` (`:240-244`). Titelnamnet behöver inte in i motorn – `PlayerScreen` beskriver redan
  felet med `request.title` (`describeFailure`, `:840`).
* Lämnar användaren spelaren före timeout: `close`/`dispose` → `engine.release()` → timern avbryts.
  Redan mönstret i `release()` (`:500-508`).
* Återgång: felpanelen → "Back" → `closePlayer()` → biblioteket, med fokusåterställning via
  `playbackClosedToken`. **Fungerar redan** – det enda som saknas är att något sätter `failure`.

### 3.3 C – Pågående uppspelning som fastnar i buffring

**I dag:** `STATE_BUFFERING` mitt i en film ger samma "Buffrar…"-pill, utan tidsgräns. Media3
återstartar själv när `bufferForPlaybackAfterRebufferMs` (5 000 ms VOD / 1 500 ms live) är uppfyllt.
Kommer ett fel går det genom reconnect-vägen. Kommer inget fel: ingen återhämtning.

**Vad som krävs:**

* Skilja legitim buffring från fastlåsning: klockan får bara gå medan **alla** dessa gäller –
  `status == BUFFERING`, `playWhenReady == true`, ingen `suppressedByAudioFocus`, nätet
  `ONLINE`, ingen `failure`, ingen pågående reconnect.
* Återställs vid `READY` (samma ställe som i dag nollställer reconnect-budgeten, `:151-163`).
* Pausad uppspelning: en paus (från overlay, låsskärm eller bakgrund) ska **avbryta** klockan, inte
  pausa den. Vid återupptagning startar en ny full budget – annars kan en paus på 10 minuter följas
  av en timeout efter 2 sekunder.
* Nätavbrott: medan `awaitingNetwork` eller när monitorn säger `OFFLINE`/`WAITING` får ingen
  uppspelningstimeout gå – appen väntar redan medvetet och visar rätt text.
* Retry-försök: reconnect-försöken får avslutas först. Enklaste regeln: klockan står still medan en
  reconnect är schemalagd eller `RECONNECTING`-notisen visas. 45 s är dessutom större än hela
  reconnect-kedjan för live (1 s + 2 s + lasttid), så i praktiken hinner försöken alltid före.

---

## 4. Säkerhet och samtidighet

### 4.1 Befintliga skydd som lösningen kan luta sig mot

| Krav | Finns redan |
| --- | --- |
| En instans, ett `release` | `released`-flagga (`:500`), `closed` i controller (`:191`), `releaseCalls` räknas i testfaken |
| Gammal callback får inte påverka ny ström | `activeMediaId` + `isActiveLoad()` (`:713`), `scheduledFor` i reconnect (`:240`) |
| En timer åt gången | `HandlerReconnectScheduler` (`Reconnect.kt:21-40`) avbryter föregående `postDelayed` |
| Ingen återupplivning efter stängning | `controller.onNetworkStatusChanged` returnerar om `closed`; `release()` avbryter pending |
| Ingen automatisk start i bakgrunden | `PlaybackCommandGuard` + `onBackground()` (`:116`) |
| Ett felmeddelande i taget | `failure` är ett enskilt fält i `PlaybackState`; `notice` ersätts, aldrig staplas |

### 4.2 Föreslagen komponent: `PlaybackWatchdog`

Liten klass i `playback/internal/`, **ägd av `ExoPlaybackEngine`**, med samma formspråk som
`ReconnectScheduler` (injicerbar, testbar utan klocka):

```kotlin
internal class PlaybackWatchdog(
    private val scheduler: ReconnectScheduler,   // en EGEN instans, delar inte reconnectens slot
    private val timeoutMs: (PlaybackRequest, phase: Phase) -> Long = { _, _ -> ... },
) {
    fun arm(requestToken: Int, mediaId: String, phase: Phase)   // Phase.START | Phase.STALL
    fun disarm()                                                // idempotent
    var onTimeout: ((requestToken: Int, mediaId: String, phase: Phase) -> Unit)?
}
```

* **Två faser, en klocka.** `START` (har aldrig varit READY) och `STALL` (har varit READY). Fasen
  avgör värdet (25/30 s respektive 45 s) och texten.
* **En pending åt gången**, egen `ReconnectScheduler`-instans så att en stall-timeout aldrig kan
  äta reconnectens slot (och tvärtom). Ingen ny coroutine, ingen `CoroutineScope`, ingen
  `delay()`-loop: samma `Handler`-mönster som redan finns och redan är testat.
* **Ingen release, ingen navigering.** Watchdogen publicerar bara ett fel; stängning och navigering
  fortsätter att gå genom `controller.close`/`dispose`. Det är det som garanterar "player släpps
  aldrig två gånger".

### 4.3 Arming/disarming – exakta punkter i `ExoPlaybackEngine`

| Händelse | Var | Åtgärd |
| --- | --- | --- |
| `prepare()` | `:431` | `disarm()` (gammal ström) → efter `loadCandidate`: `arm(START)` |
| `retry()` | `:480` | `disarm()` → `arm(START)` |
| `loadCandidate()` (kandidatbyte) | `:690` | `arm(START)` **endast om** `!hasBeenReady` och ingen timer redan går för strömmen – annars oförändrad deadline |
| `scheduleReconnect` | `:217` | `disarm()`; reconnect-arbetet får sin tid |
| reconnect-tasken laddar | `:245-264` | `arm` igen med oförändrad `requestToken`, men ny `mediaId` |
| `STATE_READY` | `:151` | `hasBeenReady = true`, `disarm()` |
| `STATE_ENDED`, `STATE_IDLE` | `:147`, `:164` | `disarm()` |
| `pause()` (användaren) | `:464` | `disarm()` |
| `play()` efter paus | `:453` | `arm` med **full** ny budget (fasen avgör START/STALL) |
| `onIsPlayingChanged(true)` | `:169` | `disarm()` (bilden rullar) |
| `STATE_BUFFERING` **efter** READY | `:148` | `arm(STALL)` |
| nätet otillgängligt | `:317-345` | `disarm()`; väntetexten tar över |
| audio-fokus-suppression | `:185` | `disarm()` (plattformen har pausat, inte nätet) |
| `release()` | `:500` | `disarm()` före `player.release()` |

Vid fyring (körs på huvudtråden, samma som alla andra callbacks):

```
if (released) return
if (requestToken != token || activeMediaId != mediaId) return      // gammal timeout
if (player.playbackState != Player.STATE_BUFFERING) return          // hann bli READY
if (!player.playWhenReady) return                                   // pausad
if (awaitingNetwork || network != ONLINE) return                    // medveten väntan
if (mutableState.value.failure != null) return                      // rapportera en gång
mutableState.update { it.copy(status = BUFFERING, failure = PlaybackFailure(reason = …, …)) }
```

Det är exakt samma dubbelkontroll som `scheduleReconnect` redan gör innan den laddar om
(`:240-266`), vilket gör beteendet igenkännbart och testbart på samma sätt.

### 4.4 Krav → garanti

| Krav | Hur det garanteras |
| --- | --- |
| Gammal timeout stoppar aldrig ny kanal | `requestToken` + `activeMediaId` kontrolleras vid fyring; `prepare` disarmar först |
| Timeout avbryts när användaren lämnar spelaren | `release()` → `disarm()`; `closed` i controller hindrar allt efteråt |
| Timeout avbryts vid READY | `STATE_READY` → `disarm()` |
| Inga dubbla felmeddelanden vid kanalbyte | En `failure` i state; fyringen returnerar om `failure != null`; `prepare` nollställer state |
| Player släpps aldrig flera gånger | Watchdogen releasar aldrig; `released`/`closed` är kvar som enda väg |
| Ingen timer/callback lever vidare | Egen scheduler-instans, `cancelPending()` i `disarm()` och `release()`; ingen coroutine |
| Ingen timeout vid användarens paus | `pause()` disarmar; fyringen kräver `playWhenReady` |

---

## 5. Användarupplevelsen

### 5.1 Vad som redan finns

* "Buffrar…"-pill i nedre högra hörnet (`PlayerScreen.kt:404-443`) – **utan** tidsgräns.
* Felpanel med rubrik `player_failed`, titel `player_error_title` ("Kunde inte spela ”%s”."),
  orsakstext, tipsrad, `Retry` och `Back` (`:524-580`, fokus sätts på Retry, `:279-284`).
* Notices för `RECONNECTING`, `TRYING_NEXT_FORMAT`, `RESUMED_FROM`, `NETWORK_OFFLINE`,
  `NETWORK_WAITING` (`:827-838`).
* Svenska strängar finns komplett i `res/values-sv/strings.xml` (t.ex. `player_buffering` =
  "Buffrar…", `player_reason_timeout` = "Servern slutade svara. Anslutningen tog för lång tid.").

### 5.2 Vad som behöver implementeras

| Behov | Status |
| --- | --- |
| Begripligt fel på svenska vid timeout | **Delvis** – panelen finns, men ingen orsakstext för "ingen bild i tid". Nya strängar krävs, se 5.3. |
| Ingen oändlig laddningsindikator | **Saknas** – det är precis vad watchdogen ger. |
| Kontrollerad avslutning av spelaren | **Finns** – `closePlayer()` → `controller.close` → `engine.release`. |
| VOD: tillbaka till menyn | **Finns** – `Back`/X → `closePlayback()` → biblioteket med fokusåterställning. Bara triggern saknas. |
| Live: tillbaka till föregående fungerande kanal | **Saknas** – kräver ett litet minne i värden (senast READY-kanal) och en engångsregel. |
| Live: annars fel + välja annan kanal | **Delvis** – panelen finns; "Back" leder till Live-listan, men ingen text säger det. |

### 5.3 Föreslagna texter (svenska, att lägga i `values-sv` + `values`)

| Nyckel | Svenska | Kommentar |
| --- | --- | --- |
| `player_start_timeout_live` | "Kanalen gav ingen bild inom 25 sekunder. Den kan vara nere eller redan upptagen av en annan anslutning." | A |
| `player_start_timeout_vod` | "Uppspelningen startade inte inom 30 sekunder. Servern svarade men skickade ingen bild." | B |
| `player_stalled` | "Uppspelningen har stått stilla i 45 sekunder och avbröts." | C |
| `player_live_fallback` | "Tillbaka till %1$s – kanalen du tittade på." | notice vid engångsfallback |
| `player_back_to_channels` | "Tillbaka till kanallistan" | knapp, live |
| `player_reason_start_timeout` | "Ingen bild kom fram i tid." | rad i felpanelen |

Panelen behåller dagens upplägg (rubrik, titel, orsak, Retry, Back) – ingen ny dialog, ingen ny
skärm.

### 5.4 Flöden

**A – live som inte startar**
1. 25 s utan READY → panel: "Kunde inte spela ”Kanal 7”." + ingen bild i tid + Retry/Back.
2. Om en tidigare kanal i samma session blev READY: gå tillbaka till den **en gång**, visa
   `player_live_fallback` i 5 s och låt Retry erbjuda den andra kanalen igen. Misslyckas även den →
   panel, ingen ny automatisk zappning.
3. Annars: panel med "Tillbaka till kanallistan" som primär väg.

**B – VOD som inte startar:** 30 s → panel → Retry (samma titel, från samma position) eller Back
(tillbaka till biblioteket, fokus på titeln man kom ifrån – fungerar redan idag).

**C – fastnad buffring:** 45 s → panel med `player_stalled` + Retry. Positionen är bevarad
(`failedPositionMs`, `:196-205`) så en retry fortsätter där filmen stod.

---

## 6. Föreslagna timeoutvärden och motivering

| Situation | Värde | Varför just det |
| --- | --- | --- |
| A. Live startar inte | **25 s** | `ZAP` kräver bara 800 ms buffert innan bild; en frisk kanal visar bild på 1–6 s (första HLS-segmentet 2–6 s). 25 s är 4–25× normalvärdet, rymmer Media3:s egna read-timeout (8 s) med marginal och två reconnect-försök, men är kortare än den tid en tittare accepterar en tom skärm (~30 s). |
| B. VOD startar inte | **30 s** | `STABLE` kräver 2 500 ms innan start och en film kan ha en stor första segment/moov-atom; på långsam mobil kan 10–20 s vara legitimt. 30 s ger marginal utan att bli "oändligt". Samma siffra som appens läs-timeout i `NetworkPolicy` – konsekvent, även om ExoPlayer inte använder den. |
| C. Fastnad buffring | **45 s** | Ska bara slå till när inget händer. Är större än Media3:s återstartsbuffert (5 000 ms) och hela reconnect-kedjan (1 s + 2 s + lasttid), så legitima försök hinner alltid före; är mindre än tittarens tålamod (~1 min). |

Gemensamt: värdena ska bo i **ett** objekt (t.ex. `PlaybackTimeouts` i `playback/`), inte spridas som
literaler, och injiceras i watchdogen så att testerna kan använda korta tider.

---

## 7. Testplan

Nivåer: **JVM/Robolectric** (motorn med `RecordingPlayer` + `FakeScheduler`), **Compose**
(`createComposeRule` mot `PlayerScreen` med fejkad controller), **emulator** (QA-mock som aldrig
svarar), **verklig ström**.

| # | Scenario | Nivå | Förväntat |
| --- | --- | --- | --- |
| 1 | Live som aldrig når READY | JVM | Efter 25 s ett `PlaybackFailure` med start-timeout-orsak; exakt **en** publicering |
| 2 | VOD som aldrig når READY | JVM | Samma med 30 s; `candidateIndex` oförändrad, ingen release |
| 3 | Buffring under pågående uppspelning | JVM | Kräver `hasBeenReady`; 45 s → `player_stalled`; position bevarad |
| 4 | Buffring som blir READY före timeout | JVM | `scheduler.pending == null` efter READY, inget `failure` |
| 5 | Användaren pausar under buffring | JVM | Klockan avbryts; ingen timeout efter 60 s virtuell tid; play igen → ny full budget |
| 6 | Kanalbyte under pågående timeout | JVM | Gammal task får inte sätta `failure` på nya kanalen (samma mönster som `ChannelSwitchTest`) |
| 7 | Användaren lämnar spelaren under timeout | JVM | `release()` → ingen fyring, `releaseCalls == 1`, inga callbacks efter release |
| 8 | Gammal timeout mot ny uppspelning | JVM | Task fyras manuellt efter ny `prepare` → ingen tillståndsändring |
| 9 | Upprepade fel utan dubbletter | JVM | Två fel i rad → ett `failure`, ett `release`; reconnect-timern staplas inte |
| 10 | Normal uppspelning | JVM | Ingen timeout alls under 2 min virtuell tid; inga extra `setMediaItem` |
| 11 | Nätet borta under buffring | JVM | Ingen timeout; `NETWORK_OFFLINE`-notice (bygger vidare på `NetworkReconnectTest`) |
| 12 | Audio-fokus-suppression | JVM | Ingen timeout medan samtalet pågår |
| 13 | Panelens text, fokus och knappar | Compose | `player_failed` + ny orsakstext, fokus på Retry, Back stänger |
| 14 | Live-fallback till föregående kanal | Compose/emulator | Exakt **en** återgång, sedan panel om den också fallerar |
| 15 | Spinner → panel i verklig tid | Emulator | QA-mocken accepterar anslutning men skickar inga segment: pillen försvinner, panelen kommer efter 25 s |
| 16 | Verklig leverantör, långsam start | Verklig ström | Att 25/30/45 inte ger falska timeouts på en långsam men frisk kanal |

**Automatiskt:** 1–13. **Kräver emulator (eller mock i Cloud):** 14–15 (även om 14 kan göras i
Compose med fejkad controller). **Kräver verklig IPTV-ström:** 16.

### 7.1 Testhinder som måste lösas i implementationsfasen

* `RecordingPlayer.getState()` (`FakePlaybackPlayer.kt:79-117`) rapporterar **READY så fort ett
  media item finns** – den kan inte visa `STATE_BUFFERING`. Utan en `var reportedState` (och
  `publishState()`) blir testerna 1–5 och 10 meningslösa: de skulle aldrig hamna i buffring.
* `FakeScheduler` finns i **fyra kopior** (`ReconnectTest`, `PlaybackPositionTest`,
  `PlayerSeekPositionTest`, `NetworkReconnectTest`). Watchdog-testen behöver en gemensam, annars blir
  det fem kopior.
* Ingen test finns i dag som låter en `PlaybackState` stå kvar i `BUFFERING` över tid; närmast är
  `PlayerRetryPositionTest`, som sätter `BUFFERING` manuellt i en fejkad controller.

---

## 8. Identifierade risker

| # | Risk | Allvar | Åtgärd i förslaget |
| --- | --- | --- | --- |
| R1 | Ingen timeout i dag: evig "Buffrar…" när inget fel kastas | **Hög** | Hela den här fasen |
| R2 | Timeout som slår till under en legitim reconnect-kedja | Medel | Disarma vid `scheduleReconnect`; 45 s > hela kedjan |
| R3 | Live-fallback som zappar i loop när leverantören är nere | Medel | Engångsregel + krav på att föregående kanal faktiskt var READY |
| R4 | 30 s för VOD kan vara för kort på mycket långsam länk | Medel | Ett enda konfigurerbart objekt; mät i fas 16 ovan |
| R5 | 45 s kan slå till vid ett långt seek i en obuffrad del av en film | Medel | Osäkerhet 11.2; överväg att inte arma under pågående seek (`seeking` finns i overlayn) |
| R6 | Timeout som publicerar fel medan appen är i bakgrunden | Låg | `onBackground` pausar → `disarm`; `PlaybackCommandGuard` hindrar start i bakgrunden |
| R7 | Ny timerarkitektur som krockar med reconnect | Låg | Egen scheduler-instans, samma interface, ingen coroutine |
| R8 | Dubbel release om watchdogen stänger spelaren | Låg | Watchdogen får bara publicera `failure` |

---

## 9. Vad som redan stöds kontra vad som kräver implementation

**Finns:** felpanel med Retry/Back, en enda stängningsväg, generationsskydd mot gamla callbacks,
reconnect-policy med budget, format-fallback, nätverksväntan utan att bränna budget, paus i
bakgrunden, fokusåterställning i biblioteket efter stängning, svenska strängar för det som redan
visas.

**Krävs:** `PlaybackWatchdog` (ny, liten), `hasBeenReady` per ström, två nya
`PlaybackFailureReason`-värden (t.ex. `START_TIMEOUT`, `STALLED`) + texter, `arm`/`disarm` på de
punkter som listas i 4.3, live-fallback-minne i värden, och en utökning av `RecordingPlayer` så
tester kan stå i buffring.

---

## 10. Kvarstående osäkerheter

1. **Media3:s egna tidsgränser** (8 s connect/read, 3/6 lastförsök) är lästa ur dokumentation och ur
   kodens egen kommentar, inte mätta här. Om de i praktiken ger ett `PlaybackException` inom 25 s för
   en död kanal, blir watchdogen sällan den som avgör – men den behövs fortfarande för fallet "200 OK,
   inga användbara segment".
2. **Om 45 s räcker** för att skilja en fastlåsning från ett långt seek i en obuffrad del av en film
   på långsam länk. Kräver mätning mot verklig leverantör.
3. **Om en gemensam tidsbudget per kanal** (i stället för per kandidatformat) kan skära av en
   långsam men fungerande andra kandidat. Bedöms som osannolikt eftersom kandidaterna är samma ström
   i olika format, men är inte verifierat.
4. **Exakt hur länge en livekanal normalt behöver** innan första bilden på en Android TV-box med
   `ZAP`-profilen – inga mätningar finns i repo.
5. **Live-fallbackens UX**: om en automatisk återgång upplevs som hjälpsam eller som att appen "bytte
   kanal själv". Kräver produktbeslut; förslaget är en engångsåtergång med tydlig text.

---

## 11. Slutsats

Avsaknaden av en tidsgräns är den enda riktiga luckan: allt annat – en spelare, en stängningsväg,
generationsskydd, en enkel timer-abstraktion, en felpanel med svenska texter – finns redan och är
testat. Den föreslagna lösningen är därför liten: en `PlaybackWatchdog` på ~60 rader i
`playback/internal/`, ägd av `ExoPlaybackEngine`, med samma `ReconnectScheduler`-mönster som
reconnect och med samma dubbelkontroll vid fyring. Inga nya coroutines, ingen ny timerstack, ingen
ny navigering, ingen release utanför `controller.close`/`dispose`.

Timeoutvärdena 25 s (live), 30 s (VOD) och 45 s (fastnad) är rimliga mot buffertprofilerna och
Media3:s egna tider, men de bör ligga i ett konfigurerbart objekt och verifieras mot en verklig
leverantör innan de låses.

---

*Endast den här filen har tillkommit i fas 12.3. Ingen produktionskod, inga tester, ingen APK, inga
versionsnummer, inga commits eller pushar – och fas 12.1:s och 12.2:s godkända ändringar är orörda.*
