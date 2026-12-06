# Fas 4 – Nätverk, återanslutning och felhantering

**Datum:** 2026-12-04
**Utgångspunkt:** commit `2914281` (oförändrad – inga commits gjorda)
**Status:** genomförd, 320/320 tester gröna, APK bygger, signaturen oförändrad.

---

## 1. Vad Media3 redan gör – undersökt innan egen logik byggdes

Läst ur `DefaultLoadErrorHandlingPolicy` i `media3-exoplayer-1.4.1` (verifierat med `javap`):

| Fakta | Värde |
|---|---|
| Egna omförsök per laddning, on-demand | `DEFAULT_MIN_LOADABLE_RETRY_COUNT = 3` |
| Egna omförsök per laddning, progressiv live | `DEFAULT_MIN_LOADABLE_RETRY_COUNT_PROGRESSIVE_LIVE = 6` |
| Backoff | exponentielit, tak 5 s |
| Spår exkluderas efter fel | 60 s (`DEFAULT_TRACK_EXCLUSION_MS`) |
| Hela källan svartlistas | 300 s (`DEFAULT_LOCATION_EXCLUSION_MS`) |
| HTTP-fel | `isEligibleForFallback` – 4xx ger ingen fallback |

Slutsatsen styrde designen: **Media3 har redan försökt 3–6 gånger innan en `PlaybackException` når
oss.** En egen återanslutning är därför sista steget, inte första, och antalet försök måste vara
litet. Att bygga en aggressiv retry-loop ovanpå Media3:s egna vore att hamra leverantören.

## 2. Felklassificering

| Orsak | Exempel | Åtgärd |
|---|---|---|
| `NETWORK` | anslutningen bröts / nåddes inte | **Återanslut** (begränsat) |
| `TIMEOUT` | `ERROR_CODE_TIMEOUT` | **Återanslut** (begränsat) |
| `HTTP` | servern nekade (4xx/5xx) | Nästa format, sedan fel – **aldrig** återanslutning |
| `NOT_FOUND` | 404 | Nästa format, sedan fel |
| `PARSE` | trasig manifest/container | Nästa format, sedan fel |
| `DECODER` | codec saknas | Nästa format, sedan fel |
| `OTHER` | övrigt | Nästa format, sedan fel |

HTTP ligger medvetet utanför återanslutningen: ett serversvar är inte ett nätavbrott, och att försöka
igen på en 403/404 är precis den belastning som ska undvikas.

## 3. Policy och värden

| Parameter | Live | VOD | Motiv |
|---|---:|---:|---|
| Återanslutningar | 2 | 1 | Live hackar oftast tillfälligt och tittaren förväntar sig att bilden kommer tillbaka själv. En film som dött på samma ställe två gånger är mer sannolikt borta än opålitlig – där får knappen "Försök igen" ta över. |
| Fördröjning | 1 s, 2 s | 1 s (1 försök) | Exponentiell backoff från 1 s, dubbleras per försök. |
| Jitter | ±20 % | ±20 % | Så att en leverantörsomstart inte möts av alla boxar som återansluter i samma sekund. |

**Övre gräns:** ett livekanalbyte kan som mest bli `antal format × (1 + 2)` laddningar – med
leverantörens två format alltså 6. Siffran är låst av ett test, inte av ett antagande.

## 4. Så fungerar återanslutningen

1. `onPlayerError` → `handleFatalError`. Först generationsvakten från fas 3: en callback som hör till
   en kanal tittaren redan lämnat gör ingenting.
2. Är orsaken `NETWORK`/`TIMEOUT` och återstår försök: motorn visar notisen
   *"Ansluter igen (försök 1 av 2)…"*, sätter status till buffrande och schemalägger ett försök.
3. När timern löper (main thread via `Handler`): ytterligare en vakt – är spelaren släppt, eller har
   strömmen bytts, avbryts allt. Annars laddas **samma** kandidat om.
4. Lyckas det blir spelaren READY, notisen försvinner och bilden är tillbaka.
5. Är försöken slut → befintlig fallback till nästa format (som får egen budget), annars fel med
   orsak och "Försök igen"-knapp.

**Position:** live startar om vid livekanten (`0`), film återupptas där den var. Positionen ges till
`setMediaItem(item, positionMs)` – ett kommando, ingen extra seek efter READY.

**Avbrytning (krav 6, 7, 9):**

| Händelse | Vad som händer |
|---|---|
| Kanalbyte (`prepare`) | `cancelPendingReconnect()` + generationsvakt → gammal timer kan aldrig ladda något |
| Manuell "Försök igen" | Avbryter och nollställer budgeten |
| Spelaren stängs (`release`) | Avbryter timern, `released`-flaggan gör resten inert |
| Format-fallback | Nollställer budgeten för nästa format |

Timern ägs av en `ReconnectScheduler`: i produktion en `Handler` på main thread, i tester en
inspelare som avfyrar försöket manuellt. Därför är testerna deterministiska utan klocka eller
`sleep`.

## 5. Ändrade och nya filer

| Fil | Ändring |
|---|---|
| `playback/internal/Reconnect.kt` | **Ny.** `ReconnectScheduler`, `HandlerReconnectScheduler`, `ReconnectPolicy` (försök, backoff, jitter). |
| `playback/internal/ExoPlaybackEngine.kt` | `handleFatalError`, `scheduleReconnect`, `fallBackOrFail`, avbrytning i `prepare`/`retry`/`release`, startposition till `setMediaItem`, `TIMEOUT`-mappning. |
| `playback/PlaybackState.kt` | `PlaybackFailureReason.TIMEOUT`, `PlaybackNotice.Kind.RECONNECTING` + `attempt`/`maxAttempts`. |
| `ui/player/PlayerScreen.kt` | Två `when`-grenar: notisetext och timeout-orsak. |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | `player_reconnecting`, `player_reason_timeout` på båda språken. |
| `app/src/test/.../FakePlaybackPlayer.kt` | Rapporterad position, startpositioner per laddning. |
| `app/src/test/.../ReconnectTest.kt` | **Ny.** 11 tester. |

Inga nya beroenden. Xtream-, M3U-, EPG- och lagringslagren är orörda.

## 6. Testresultat

```
42 testklasser, 320 tester, 0 failures, 0 errors, 0 skipped
BUILD SUCCESSFUL in 2m 16s
```

309 befintliga + 11 nya. Krav för krav:

| Krav i uppdraget | Test |
|---|---|
| Tillfälligt nätverksavbrott | `a temporary network error is retried instead of failing`, `a timeout is retried as well` |
| Nätverk som återkommer | `the stream is loaded again when the network comes back` |
| Misslyckad återanslutning | `retries stop at the limit and end with a failure` |
| Maximalt antal återförsök | samma test, med exakt `format × 3` laddningar |
| Kanalbyte under pågående återförsök | `changing channel throws the pending reconnect away` |
| Gammal kanals återförsök efter ny kanal | samma test (den gamla timern avfyras efteråt och gör ingenting) |
| Stängning medan återförsök pågår | `closing the player during a reconnect stops everything` |
| Live kontra VOD | `live restarts at the live edge`, `a movie resumes where it stopped`, `a movie gets fewer reconnects than a live channel` |
| Permanenta fel | `a permanent error is not retried` |
| Backoff och jitter | `the backoff doubles and stays inside its jitter window` |

De nio testtaggarna är oförändrade.

## 7. APK och signatur

| Mått | Fas 3 | Fas 4 |
|---|---:|---:|
| APK-fil | 15 701 111 byte | 16 051 946 byte |
| Dex-innehåll (okomprimerat) | 36 324 928 byte | 36 334 692 byte (+9 764) |
| Dex-filer / filer i APK | 18 / 433 | 18 / 433 |

Signaturen är oförändrad: `CN=NorthStream TV Debug`,
SHA-256 `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944`.
Signeringskonfigurationen är inte rörd.

## 8. Vad som är testat och vad som kräver enhet

**Testat (automatiskt, mot fejkad spelare och fejkad klocka):**

* att nätverksfel och timeouts schemalägger ett begränsat antal försök med rätt fördröjning och
  jitterfönster,
* att lyckad återanslutning laddar samma URL igen,
* att försöken tar slut och slutar i ett fel med rätt orsak – aldrig i en oändlig loop,
* att kanalbyte, manuell retry och stängning tar bort en schemalagd återanslutning,
* att live startar vid livekanten och att film återupptas på sin position,
* att permanenta fel inte återansluts.

**Kräver fysisk enhet (inte verifierat):**

* att ett riktigt socket-avbrott ger `ERROR_CODE_IO_NETWORK_CONNECTION_FAILED` och inte någon annan
  kod i praktiken – felkoden kommer från plattformens HTTP-stack,
* hur lång tid en återanslutning tar mot en riktig leverantör, och om 2 s backoff känns rätt,
* att Media3:s egna 3–6 försök i praktiken sväljer de flesta blippar så att vår återanslutning sällan
  behövs,
* att notisen hinner läsas innan bilden är tillbaka,
* beteendet när nätet försvinner helt en längre stund (flygplansläge, tunnel).

**Känd avvägning:** en trasig livekanal kan som mest ge 6 laddningsförsök innan felet visas. Det är
medvetet litet, men det är fortfarande 6 anrop till leverantören per kanalval – och först när
tittaren själv väljer kanalen igen blir det fler.
