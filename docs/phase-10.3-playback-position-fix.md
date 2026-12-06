# Fas 10.3 – bevara uppspelningsposition vid retry och fallback

Implementerad enligt `docs/phase-10.2-inventory.md`. Ingen commit, ingen push; HEAD är `2914281`.
Ingen UI- eller lagringsformatändring, inga nya beroenden.

## 1. Ändringen

Allt ligger i `app/src/main/java/com/northstream/tv/playback/internal/ExoPlaybackEngine.kt`.

**Positionstillstånd**

```kotlin
/** Where a film stood when it failed. Captured while Media3 still reports it; live never uses it;
 *  a new stream clears it in prepare(). */
private var failedPositionMs = 0L
```

**Fångst vid felet** – i `handleFatalError`, direkt efter att den aktiva strömmen hämtats och före
alla beslut:

```kotlin
if (!active.isLive) failedPositionMs = player.currentPosition.coerceAtLeast(0L)
```

**Var positionen används** – en enda helper, som både `retry()` och `fallBackOrFail` skickar in i
`loadCandidate`:

```kotlin
private fun resumeFor(active: PlaybackRequest): Long =
    if (!active.isLive && resumeApplied) failedPositionMs else 0L
```

- `retry()`: `loadCandidate(resumeFor(active))` — `resumeApplied` lämnas orörd, så ingen
  `RESUMED_FROM`-notis och ingen dubbel seek.
- `fallBackOrFail`: `loadCandidate(resumeFor(active))` — nästa format startar på samma ställe.
- `prepare()`: `failedPositionMs = 0L` — en ny ström kan aldrig ärva föregående position.

**Retry före första READY** löses av samma helper: `resumeApplied == false` ⇒ `0`, precis som förut,
och `applyResumeOnce` gör den enda seeken till den sparade resume-positionen när READY kommer. Två
positioner konkurrerar alltså aldrig.

**Manuell seek under backoff** – reconnect-vägen ändrades bara i en detalj: positionen fångas
fortfarande när felet inträffar, men vid avfyrningen läses spelarens position om **om den är > 0**
(och item är detsamma, vilket `activeMediaId`-kontrollen redan garanterar). Utan en seek under
backoffen är värdet identiskt med det fångade, så reconnect beter sig exakt som förr; med en seek
vinner den nyare avsikten. `resumeApplied = true` och `loadCandidate(resumeAtMs)` som förut.

**Skydd mot dubbla/sena callbacks** är oförändrat: `isActiveLoad()` filtrerar callbacks från en
ersatt `MediaItem`, `reconnectScheduled` hindrar staplade timers, och den nya fångsten är en ren
läsning som inte påverkar något av det.

## 2. Krav för krav

| Krav | Uppfyllt av |
| --- | --- |
| VOD behåller position vid retry | `retry()` → `resumeFor` → `loadCandidate(pos)` |
| VOD behåller position vid fallback | `fallBackOrFail` → `resumeFor` → `loadCandidate(pos)` |
| Live får aldrig VOD-resume | `resumeFor` returnerar 0 för `isLive`; fångsten hoppar över live; `applyResumeOnce` oförändrad |
| Live ärver aldrig gammal position | samma två vakter + `failedPositionMs = 0` i `prepare` |
| Retry före första READY | `resumeApplied`-villkoret ger 0 + `applyResumeOnce` (en seek, till sparad position) |
| Nollställning vid ny ström | `prepare()` |
| Manuell seek under backoff | omläsning vid avfyrning när positionen är > 0 |
| Dubbla fel-callbacks | `isActiveLoad()` + `reconnectScheduled` (befintligt), verifierat med tester |
| Fortsätt-titta skrivs inte ned | positionen efter retry är den återupptagna, inte 0 (test + kontrollertest) |
| Reconnect oförändrad | enda skillnaden är omläsningen ovan; `ReconnectTest`/`NetworkReconnectTest` gröna |

## 3. Tester

**Ny svit:** `app/src/test/java/com/northstream/tv/playback/PlaybackPositionTest.kt` (17 tester) mot
`RecordingPlayer` + `FakeScheduler`. `started(...)` förbereder och levererar första READY så att
strömmen är i det läge en tittare är i efter en stund.

| Test | Vad det bevisar |
| --- | --- |
| `a movie retried after a failure resumes where it stopped` | 120 000 används av retry, ingen notis, ingen extra seek |
| `a live channel retried after a failure returns to the live edge` | live-retry laddar 0, inga seeks |
| `the next format starts where the failed one stopped` | fallback till kandidat 2 på 90 000, `TRYING_NEXT_FORMAT` |
| `a live fallback starts at the live edge` | live-fallback 0, inga seeks |
| `a retry before the first READY starts from the stored resume` | laddning på 0 + exakt en seek till 60 000 |
| `a channel change forgets the failed position` | varken 90 000 som start eller seek efter byte |
| `each film applies its own stored resume position` | 90 000 respektive 7 000, aldrig korsvis |
| `a seek made during the backoff is where the stream resumes` | seek till 150 000 under backoffen vinner |
| `a reconnect without a seek keeps the position it failed on` | oförändrad reconnect (120 000) |
| `duplicate failure callbacks restart only once` | ingen extra `setMediaItem`, ingen seek |
| `a duplicate error during the backoff does not spend the budget twice` | en omladdning, sedan 120 000 |
| `a film that failed at the very start still restarts at the start` | position 0 → 0, ingen seek |
| `a film that failed near its end keeps that position` | 7 000 000 förs vidare oförändrat |
| `every format keeps the place, and the last failure still reports it` | 90 000 → 95 000 → tredje kandidat, sedan fel med 3 kandidater |
| `a retried film reports the resumed position, so progress is not written down to zero` | `engine.positionMs == 120 000` efter retry |
| `the controller saves the current position of a retried film, never a reset zero` | `saveProgress` skriver 121 000 |
| `the controller does not save a position for live or before anything played` | live och 0 sparas aldrig |

**Ny overlay-svit:** `app/src/test/java/com/northstream/tv/ui/PlayerRetryPositionTest.kt` (1 test):
felpanelen syns, `btn_retry_playback` anropas en gång, overlayn gör **ingen** seek, positionen är
kvar på 2:00 och panelen försvinner när retryn är igång.

**Motprov:** med `resumeFor` tillfälligt neutraliserad föll 5 av de 17 testerna (VOD retry, VOD
fallback, position nära slutet, dubbla callbacks, upprepade fallbacks); live-, noll- och
READY-testerna passerade som de skulle. Ändringen återställdes direkt.

**Inga befintliga tester ändrade.**

## 4. Verifiering

| Steg | Resultat |
| --- | --- |
| Riktade sviter (`PlaybackPositionTest`, `PlayerRetryPositionTest`) | **18/18 gröna** |
| Hela sviten, `--no-build-cache`, rensade resultat | **639 tester, 88 klasser, 0 fel** (3m02s), `BUILD SUCCESSFUL` |
| Före fasen | 621 tester, 86 klasser (nu +18 tester, +2 klasser) |
| Reconnect/kanalbyte | `ReconnectTest`, `NetworkReconnectTest`, `ChannelSwitchTest` gröna utan ändring |
| Instabila tester | inga i denna körning (den kända `MobileFocusRestoreTest`-flaken från 10.0 återkom inte) |

**APK** (`app/build/outputs/apk/debug/app-debug.apk`):

| Egenskap | Värde |
| --- | --- |
| SHA-256 | `06ad7695c36ded393ec2845d4683c9b3a413ef7ab41aa989337995fe106fb07c` |
| Storlek | 18 145 303 B (oförändrad) |
| versionCode / versionName | 5 / `2.0.0` |
| Signeringscertifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |
| Installerad | `emulator-5554` och `emulator-5558`; appen startar och är `topResumedActivity` på båda |

## 5. Begränsningar

- **Enhetsbevis saknas för själva positionen.** En verklig retry kräver ett verkligt fel mitt i en
  film; det gick inte att framkalla kontrollerat på emulatorn inom fasen. Beviset är enhets- och
  overlaytester som driver motorns riktiga felväg, plus att APK:n installerar och startar på båda
  enheterna.
- **Testspelaren kan inte skicka en ny READY för ett ersatt item** (`SimpleBasePlayer` rapporterar
  READY hela tiden, så ingen tillståndsändring sker). Därför verifieras "ny ström får sin egen
  resume-position" med två separata spelare i stället för ett byte på samma spelare. Produktionens
  `ExoPlayer` går via BUFFERING → READY och träffar `applyResumeOnce` som förut.
- **Manuell seek under backoff** bygger på att spelaren fortfarande rapporterar positionen för samma
  item. Om Media3 skulle rapportera 0 vid avfyrningen behålls det fångade värdet – det kan inte göra
  saken sämre än före fasen.
- Positionsfångsten sker vid felet, inte vid knapptrycket, eftersom det inte är verifierat att
  `currentPosition` är stabilt läsbar efter att `ExoPlayer` gått till `STATE_IDLE` (noterat redan i
  10.2).

## 6. Ändrade filer

- `app/src/main/java/com/northstream/tv/playback/internal/ExoPlaybackEngine.kt` (positionstillstånd,
  fångst, `resumeFor`, retry/fallback, nollställning i `prepare`, omläsning vid backoff-avfyrning).
- Ny: `app/src/test/java/com/northstream/tv/playback/PlaybackPositionTest.kt`.
- Ny: `app/src/test/java/com/northstream/tv/ui/PlayerRetryPositionTest.kt`.
- `artifacts/qa/fas103/full-suite-green.log`.

Ingen commit, ingen push, inga ändringar i UI, lagringsformat, reconnect- eller kanalbyteslogik
utöver den beskrivna omläsningen.
