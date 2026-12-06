# Fas 10.2 – inventering: uppspelningsposition vid retry och formatfallback

Strikt read-only. Inga produktionsfiler, tester, beroenden, modeller eller lagringsformat är
ändrade; ingen APK byggd; ingen commit eller push. HEAD är `2914281`.

## 0. Nuläge

| Kontroll | Resultat |
| --- | --- |
| Hela testsviten (`--no-build-cache`, resultat raderade) | **621 tester, 86 klasser, 0 fel** (2m53s) |
| Instabila tester i denna körning | inga |
| Känd instabilitet (sedan 10.0) | `MobileFocusRestoreTest > search hit takes focus back when the movie detail closes` föll 1 gång av 3 helkörningar (10.0). Ej återkommande i 10.1 eller 10.2 |
| APK | ej byggd i denna fas |

## 1. Flödet från Play till Media3

| Steg | Kod |
| --- | --- |
| Play på en film | `LibraryScreen.kt:366` / `MobileLibraryScreen.kt:405` skickar `resumePositionMs = entry?.positionMs ?: 0` in i `PlaybackSession` |
| Skalets spelare | `NorthStreamApp.kt:147-152` / `NorthStreamMobileApp.kt:139-144`: `Media3PlayerScreen(request, resumePositionMs = continueWatchingStore.positionFor(sourceId, contentKey))` |
| Sparad position | `ContinueWatchingStore.positionFor` (`:74-77`): 0 när ingen post finns – live-kanaler får därför alltid 0 |
| En motor per skärm | `Media3PlayerScreen.kt:58-80`: `remember { ExoPlaybackEngine(...) }`, `remember(engine) { PlaybackController(engine, viewerPauses) }`. Ett kanalbyte byter `MediaItem` på **samma** motor |
| Start av en ström | `PlayerScreen.kt:170-175` `LaunchedEffect(request)` nollställer overlayns klocka och anropar `controller.start(request, resumePositionMs)` → `PlaybackController.start` → `engine.prepare(request, resume)` |
| Motorn laddar | `ExoPlaybackEngine.prepare` (`:413-431`): `startPositionMs`, `resumeApplied = false`, `candidateIndex = 0`, `loadCandidate()` (`:430`) |
| Själva laddningen | `loadCandidate(startPositionMs: Long = 0L)` (`:656`): `player.setMediaItem(mediaItem, startPositionMs)` + `prepare()` + `play()` |
| Första READY | `applyResumeOnce` (`:683-707`): `if (resumeApplied) return; resumeApplied = true`, sedan seek till `min(startPositionMs, duration - 10 s)` om `> 5 s` och inte live, med notisen `RESUMED_FROM` |
| Positionen i UI | `PlayerScreen.kt:236-243` poll varje sekund: `controller.positionMs` (`= engine.positionMs = player.currentPosition`) |
| Spara vid stängning | `PlaybackController.saveProgress` (`:156-165`): hoppar över live, kräver `duration > 0 && position > 0`; `close` (`:167`) och `dispose` anropar den |

## 2. Var positionen hämtas, sparas och återanvänds

| Väg | Position | Kod |
| --- | --- | --- |
| Första öppningen (VOD med fortsätt-titta) | `resumePositionMs` → seek efter första READY | `prepare` + `applyResumeOnce` |
| Första öppningen (live) | 0, ingen seek (`!active.isLive`-vakten) | `applyResumeOnce` |
| **Nätverksreconnect** (efter fel) | `player.currentPosition` fångas **vid felet**, skickas till `loadCandidate(resumeAtMs)`; `resumeApplied = true` så ingen dubbel seek | `scheduleReconnect` `:205-249`, fångst `:212`, avfyrning `:246-247` |
| **Retry** ("Försök igen") | **0** | `retry()` `:458-472`, `loadCandidate()` `:470` |
| **Formatfallback** (nästa kandidat) | **0** | `fallBackOrFail` `:251-277`, `loadCandidate()` `:270` |
| Manuell seek | `controller.seekBy` → `engine.seekTo` → `player.seekTo` | `PlaybackController:146-151`, `ExoPlaybackEngine:452-455` |
| Kanalbyte | Nollställs av `prepare` (startPosition för den nya strömmen) | `prepare:413-431` |

## 3. Rotorsak per felväg

**B3 bekräftas, med en precis mekanism.** Två saker samverkar:

1. `loadCandidate()` har `startPositionMs: Long = 0L` (`:656`) och anropas **utan argument** i
   `retry()` (`:470`) och i fallbacken (`:270`). `player.setMediaItem(item, 0L)` kastar därmed den
   position spelaren stod på – Media3 börjar om från början på den nya `MediaItem`:n.
2. `applyResumeOnce` (`:683-685`) returnerar omedelbart eftersom `resumeApplied` redan är `true`
   sedan första READY (och `retry()` lämnar den medvetet orörd, `:455-457`). Ingen korrigerande seek
   görs, och ingen notis visas.

Resultatet är att en film tyst börjar om från 0:00 både vid "Försök igen" och när nästa
formatkandidat provas. Felet är alltså **inte** i Media3 utan i appens egen omladdning: reconnect-vägen
visar att positionen är läsbar precis när felet inträffar (`:212`), och samma tillfälle används av
fallbacken.

**Sekundär konsekvens:** efter en retry från 0:00 spelar tittaren om från början; lämnar hen efter
tre minuter skriver `saveProgress` (position > 0) över den riktiga positionen med 3:00. Även
fortsätt-titta-posten försämras alltså, inte bara den aktuella visningen.

**Vad som redan fungerar**

- Första öppningen med sparad position: seek efter READY + `RESUMED_FROM`-notis, klampad till
  `duration - 10 s` och bara över 5 s (`applyResumeOnce`).
- Reconnect efter nätverks-/timeoutfel: positionen bevaras, inget dubbelt hopp, notisen
  `RECONNECTING` (täcks av `ReconnectTest`).
- Live: reconnect går alltid till livekanten (`:212`), `applyResumeOnce` och `saveProgress` hoppar
  över live – ingen oavsiktlig seek eller återupptagning finns i live-vägen.
- Formatfallbacken väljer rätt nästa kandidat (URL + mime) och ger den egen reconnect-budget
  (`:255-268`); bara startpositionen är fel.
- Kanalbyte ärver aldrig föregående ströms resume-position (`ChannelSwitchTest`).
- Stängning sparar position och gör det aldrig för live; buffertprofilen följer strömmen.

**Vad Media3 själv gör (fråga 5)**

`setMediaItem(item, startPositionMs)` är den enda vägen som nollställer positionen: en ny
`MediaItem` börjar på den angivna positionen, och Media3 ärver aldrig en position mellan två items.
Inom **samma** item behåller ExoPlayer sin senast kända position när den går till `STATE_IDLE` efter
ett fel – det är därför reconnect-vägen kan läsa `player.currentPosition` i `handleFatalError`. Det
finns alltså ingen Media3-mekanism som "räddar" positionen åt oss så länge appen själv byter item
utan position; och appen skriver inte över en korrekt position någon annanstans än i
`loadCandidate`-anropen ovan. `applyResumeOnce` skulle kunna korrigera i efterhand, men bara om
`resumeApplied` var `false` – vilket den inte är efter en spelad ström.

## 4. Risken med en naiv rättning

Att bara skicka `player.currentPosition` in i `retry()`/fallbacken är **nästan** rätt, men har tre
kanter:

- **Före första READY** är `resumeApplied == false`. Då gör `applyResumeOnce` en seek till
  `startPositionMs` när READY kommer – och den körs *efter* inläsningen. Skickar man dessutom in en
  annan position i `setMediaItem` vinner `startPositionMs` ändå, och man har två konkurrerande
  positioner. Rätt är att bara använda den fångade positionen när `resumeApplied` redan är `true`.
- **Live** får aldrig använda en fångad position: en livekanal ska till livekanten, annars spolas den
  bakåt av misstag.
- **Kanalbyte mitt i en retry:** fångas positionen i ett fält måste `prepare()` nollställa det,
  annars kan en gammal films position appliceras på nästa ström.

## 5. Risker och race conditions

| ID | Risk | Bedömning |
| --- | --- | --- |
| R1 | Dubbel seek när `resumeApplied == false` (retry före första READY) | Undviks genom att bara använda fångad position när `resumeApplied` är true; annars behålls dagens beteende (0 i laddningen + `applyResumeOnce`) |
| R2 | Manuell seek under backoff (1–8 s) eller efter fel | Positionen fångas vid felet; en seek som görs *under* backoffen går förlorad när `loadCandidate(resumeAtMs)` laddar om. Felet är idag detsamma i reconnect-vägen. **Valfri** förbättring: vid avfyrning, om `player.currentMediaItem?.mediaId == scheduledFor` och `currentPosition > 0`, använd det värdet i stället |
| R3 | Upprepade/duplicerade fel-callbacks | Redan skyddade: `isActiveLoad()` (`:708-710`) filtrerar callbacks från en ersatt `MediaItem`, och `reconnectScheduled` hindrar staplade timers/budgetslitage (`:206`). En ren läsning av positionen ändrar inte det |
| R4 | Kanal-/filmbyte under pågående retry | `prepare` avbryter reconnect och nollställer kandidat/resume; det nya fältet **måste** nollställas där. Testas |
| R5 | Dubbeltryck på "Försök igen" | Två omladdningar på samma position; den andra ersätter item och den förstas callbacks filtreras. Ofarligt, kan lämnas |
| R6 | Fortsätt-titta skrivs över efter en retry från 0:00 | Följdeffekt av B3; försvinner när positionen bevaras. `saveProgress` ignorerar redan 0 |
| R7 | Live råkar få VOD-logik | Störst risk med rättningen; kräver eget regressionstest (retry och fallback på live = 0, ingen seek) |
| R8 | Fallback till ett format med annan längd | `setMediaItem(item, pos)` klampar positionen till det nya mediats längd; samma beteende som reconnect redan har |

## 6. Tester: nuläge och luckor

**Befintlig täckning** (spelarnära sviter: 12 klasser, 107 tester):

- `ReconnectTest` (11): budget, `live restarts at the live edge` (`:219-226`, assertar
  `mediaStartPositions.last() == 0`), `a movie resumes where it stopped` (`:228-236`, assertar
  `42_000`), stale timer, release.
- `ChannelSwitchTest` (5): buffertprofil per ström, "the previous stream's position is never applied
  to the next one" (60 000 tillämpas en gång), sena callbacks.
- `NetworkReconnectTest` (16), `TrackSelectionTest` (13), `MediaSession*` (41), `PlaybackProfileTest`
  (4), `MediaMetadataTest` (5).
- Overlay: `PlayerScreenTest`, `PlayerLifecycleTest`, `PlayerVideoScaleTest`; `DesignSystemTest`
  kontrollerar att `btn_retry_playback` finns och får fokus.

**Luckor (alla relevanta för B3):**

1. Ingen test anropar `engine.retry()` över huvud taget (grep: noll träffar).
2. Ingen test assertar startpositionen för en **fallback**-kandidat (ingen test rör
   `TRYING_NEXT_FORMAT`).
3. Ingen test för retry/fallback **före** första READY (där `applyResumeOnce` fortfarande är aktiv).
4. Ingen test för live + retry/fallback (endast reconnect är täckt).
5. Ingen test att en retry inte visar `RESUMED_FROM` eller gör en extra seek.
6. Ingen test att en gammal fångad position inte följer med till nästa ström.
7. Overlaynivå: ingen test trycker "Försök igen" och kontrollerar att klockan inte nollställs.

## 7. Rekommenderad minsta implementation

Endast `app/src/main/java/com/northstream/tv/playback/internal/ExoPlaybackEngine.kt`, fyra små
ändringar – ingen ändring i UI, kontroll, lagring eller live-vägen:

```kotlin
/** Where the stream stood when it failed; live streams have no position. Reset by prepare(). */
private var lastPositionMs = 0L

// prepare()  (:413-431)
lastPositionMs = 0L

// handleFatalError(), direkt efter `val active = request ?: return`  (:187-190)
if (!active.isLive) lastPositionMs = player.currentPosition.coerceAtLeast(0L)

// fallBackOrFail()  (:270)  och  retry()  (:470)
loadCandidate(resumeFor(active))

/**
 * Where a failed stream starts again: the position it failed on for a film that had already
 * resumed, and the live edge for everything else. A film that failed before its first READY still
 * gets its stored resume position from applyResumeOnce, exactly as today.
 */
private fun resumeFor(active: PlaybackRequest): Long =
    if (!active.isLive && resumeApplied) lastPositionMs else 0L
```

- `resumeApplied` lämnas orörd i `retry()` (som idag) → ingen `RESUMED_FROM`-notis, ingen dubbel seek.
- Reconnect-vägen (`:205-247`) är oförändrad; den kan vid behov uttryckas med samma helper utan
  beteendeändring.
- Live får `0` i alla vägar, eftersom `resumeFor` och `applyResumeOnce` båda vaktar på `isLive`.
- Ingen ändring i `PlaybackController`, `PlayerScreen`, `ContinueWatchingStore` eller
  `PlaybackState`.

## 8. Konkreta regressionstester

Mot `RecordingPlayer` + `FakeScheduler` (befintliga hjälpare i `ExoPlaybackEngine`-sviterna):

| # | Test | Assertion |
| --- | --- | --- |
| 1 | `a movie retried after a failure resumes where it stopped` (VOD, retry) | `prepare(movie)`, `player.moveTo(120_000)`, fel → `retry()`: `mediaStartPositions.last() == 120_000`, ingen `RESUMED_FROM`-notis, `seekPositions` oförändrad |
| 2 | `a live channel retried after a failure returns to the live edge` (live, retry) | samma väg med live: `mediaStartPositions.last() == 0`, `seekPositions.isEmpty()` |
| 3 | `the next format starts where the failed one stopped` (VOD, fallback) | film med flera kandidater, position 90 000, `handleFatalError(httpError())`: `mediaUris.last()` = kandidat 2 och `mediaStartPositions.last() == 90_000`, ingen failure ännu |
| 4 | `a live fallback starts at the live edge` (live, fallback) | samma med livekanal: `0` |
| 5 | `a retry before the first READY starts from the stored resume` | `prepare(movie, 60_000)`, fel före READY, `retry()`, READY: exakt en seek till `60_000`, ingen seek till 0 |
| 6 | `a channel change forgets the failed position` | film A fel vid 90 000 → `prepare(movieB, 5_000)`: `mediaStartPositions.last() == 5_000`, ingen 90 000 någonstans |
| 7 | `a seek made before the failure is what a retry uses` (manuellt seek) | `engine.seekTo(90_000)` + `player.moveTo(90_000)`, fel, `retry()`: `90_000` |
| 8 | `duplicate failure callbacks restart only once` | två `handleFatalError` i följd: `setMediaItemCalls` ökar med ett, positionen fångas en gång, budgeten spenderas en gång |
| 9 | `retrying from the failure panel keeps the clock` (overlay, VOD) | `PlayerScreenTest`-stil: felet syns, tryck `btn_retry_playback`, fejkad motor som rapporterar 120 000 → overlayns klocka visar 2:00, inte 0:00 |

Test 1, 3, 5, 6 och 2/4 (live-skyddet) är de som faktiskt fångar B3; 7–9 täcker kanterna som
inventeringen lyfter.

## 9. Begränsningar

- Allt är kodverifierat läsande; ingen enhetsreproduktion gjord i denna fas (read-only, ingen APK).
- Huruvida `player.currentPosition` är stabilt läsbar *efter* att ExoPlayer gått till `STATE_IDLE`
  (dvs. vid knapptrycket "Försök igen") är inte verifierat mot en riktig `ExoPlayer` – därför fångas
  positionen vid felet i förslaget, inte vid knapptrycket. Det gör också R2 (seek under backoff)
  kvarstående.
- Ingen mätning av hur ofta fallback faktiskt inträffar utanför testriggen.
