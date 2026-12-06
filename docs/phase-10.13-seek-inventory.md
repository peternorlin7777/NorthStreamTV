# Fas 10.13 – inventering och plan för absolut VOD-sökning

**Läge:** endast inventering och plan. **Ingen kod, inget test, ingen staging, ingen APK, ingen commit/push har ändrats.** Fyndet som adresseras är **B5** från fas 9.8 ("Ingen absolut seek: bara ±10 sekunder"), kvarstående med **hög** prioritet i `docs/phase-10.12-final-regression.md`.

Allt nedan är läst ur nuvarande kod (HEAD `2914281` + arbetskatalogen), inte ur tidigare rapporter.

---

## 1. Inventering av faktisk implementation

### 1.1 ExoPlayer och seek-API:t

| Plats | Vad som finns |
|---|---|
| `playback/PlaybackEngine.kt:45` | `fun seekTo(positionMs: Long)` – **finns redan** i gränssnittet. Ingen dokumentation om clampning eller live. |
| `playback/internal/ExoPlaybackEngine.kt:469-472` | `override fun seekTo(positionMs: Long) { if (released) return; player.seekTo(positionMs) }` – ren vidarebefordran. **Ingen** clampning, inget live-skydd; Media3 tar emot vilket värde som helst (negativt blir 0, förbi slutet blir ENDED). |
| `ExoPlaybackEngine.kt:425-429` | `positionMs` = `player.currentPosition` (0 efter release), `durationMs` = `player.duration` (≤ 0 när längden är okänd, typiskt live). |
| `ExoPlaybackEngine.kt:202` | Vid fel sparas `failedPositionMs = player.currentPosition` för VOD – det är den position som retry/fallback återupptar från. |
| `ExoPlaybackEngine.kt:687-688` | `resumeFor(active) = if (!active.isLive && resumeApplied) failedPositionMs else 0L`. |
| `ExoPlaybackEngine.kt:480-493`, `:269-300` | `retry()` och `fallBackOrFail()` anropar båda `loadCandidate(resumeFor(active))` (B3, åtgärdat i 10.3). |
| `ExoPlaybackEngine.kt:728` | `player.seekTo(target)` i resume-vägen, skyddad av `RESUME_GUARD_MS` mot att hamna exakt på slutet. |

Slutsats: **motorn kan redan söka absolut.** Det som saknas är ett API som klämmer och live-skyddar, och ett gränssnitt som använder det.

### 1.2 `PlaybackController` – reglerna bor här

| Plats | Vad som finns |
|---|---|
| `playback/PlaybackController.kt:146-151` | `seekBy(deltaMs)`: `(positionMs + delta).coerceAtLeast(0)`, sedan `min(target, duration)` om `duration > 0`. Det är den **enda** vägen från UI till `engine.seekTo` idag. |
| `PlaybackController.kt:156-162` | `saveProgress(isLive, sink)`: sparar bara när `duration > 0 && position > 0`, och aldrig för live. |
| `PlaybackController.kt:168-186` | `close`/`dispose`: en enda stängningsväg som sparar position och släpper motorn. |

Kommentaren i klassens KDoc säger uttryckligen att kontrollern äger "clamping a seek to the media" – så en absolut seek hör hemma här, inte i UI:t och inte i motorn.

### 1.3 `PlayerScreen` – TV-gränssnittet (och mobilens, samma kompositör)

- **Kontrollraden** (`PlayerScreen.kt:583-670`): play/pause, `−10 s`, `+10 s`, kanal −/+ (endast när `onZap != null`, dvs. live), spårknapp, samt **tidsvisning** `player_time` = `formatClock(positionMs) / formatClock(durationMs)` eller ordet "live" när `durationMs <= 0` (`strings.xml:335-336`).
- **Progressindikatorn** (`PlayerScreen.kt:656-670`): en 5 dp hög rundad rad med en accentfärgad "play head" vars bredd är `positionMs / durationMs`. **Den är read-only** – ingen `clickable`, ingen `focusable`, ingen gest.
- **Testtaggar**: `player_surface`, `btn_close_player`, `btn_play_pause`, `btn_seek_back`, `btn_seek_forward`, `btn_channel_prev`, `btn_channel_next`, `btn_player_tracks`, `btn_retry_playback`, `btn_playback_back`, `player_settings_panel`, `track_audio_*`, `track_text_*`, `scale_*`.
- **Uppdateringstakt**: `LaunchedEffect(controller, controlsVisible)` pollar `controller.positionMs/durationMs` **var 1 000 ms** medan kontrollerna syns (`:245-250`); positionssparning var 10 000 ms (`PROGRESS_SAVE_INTERVAL_MS`, `:803`).
- **Överläggets synlighet**: TV (`touchFirst = false`) – dolt som standard, visas av vilken fjärrkontrollstangent som helst via `interactionToken`, döljs efter `CONTROLS_HIDE_MS = 6 000` (`:796`). Telefon (`touchFirst = true`) – tap togglar; tap på videon medan panelen är öppen döljer den inte (`:298-310`).
- **Fokus**: `closeFocus` (X-knappen, alltid fokuserad när spelaren startar, `:230-240`), `playFocus` (play/pause, fokus när kontrollraden blir synlig, `:237-242`), `settingsFocus` (tillbaka till spårknappen när panelen stängs, `:281-288`), `retryFocus` vid fel (`:271-276`).
- **BACK**: `BackHandler` stänger panelen först, annars spelaren (`:290-298`).
- **Tangenter**: enda `onPreviewKeyEvent` på ytan hanterar `ChannelUp/PageUp/ChannelDown/PageDown` för zapp, och returnerar `false` när panelen är öppen (`:308-331`). **Vänster/höger gör ingenting idag** utanför fokusnavigeringen – det finns alltså ingen kollisionsrisk med en seek-rad.

### 1.4 Mobilens spelargränssnitt

Mobilen använder **samma** `Media3PlayerScreen` → `PlayerScreen`, med `touchFirst = true` (`NorthStreamMobileApp.kt:139-170`). TV:n skickar `touchFirst` default `false` (`NorthStreamApp.kt:147`). Det betyder att en seek-komponent byggs **en gång** och får två interaktionssätt, men också att den måste vara ofarlig för touch när den är fokuserbar för D-pad.

### 1.5 VOD, live och återupptagning

| Område | Beteende idag |
|---|---|
| Live | `PlaybackRequest.isLive` är sant; `durationMs` är ofta ≤ 0 men **kan vara > 0** på streams med DVR-fönster – därför måste ett live-skydd gå på `isLive`, inte på durationen. Zappknappar visas bara när `onZap != null` (`:623-635`). |
| VOD/avsnitt | `durationMs > 0` efter READY; `resumePositionMs` skickas till `prepare` och appliceras **en gång** efter första READY (`PlaybackEngine.kt:36-39`; `applyResumeOnce`). |
| Återupptagning | `saveProgress` skriver till fortsätt-titta via `onProgress`-sinken; anropas var 10 s, vid `PlaybackStatus.ENDED`, vid close och dispose. |
| Retry/fallback | Bevarar position via `failedPositionMs` (B3). En seek **före** ett fel ingår automatiskt eftersom felet läser `player.currentPosition` vid felögonblicket – och `PlaybackPositionTest.a seek made during the backoff is where the stream resumes` bevisar att en seek under backoff respekteras. |

### 1.6 Befintliga tester för seek, retry, fallback och position

| Klass | Antal | Relevans |
|---|---|---|
| `playback/PlaybackPositionTest` | 17 | retry/fallback/reconnect-position, live-beteende, "a seek made during the backoff is where the stream resumes", "the controller does not save a position for live or before anything played" |
| `ui/PlayerRetryPositionTest` | 1 | "retrying from the failure panel keeps the position and asks the engine once" – innehåller en `StubEngine` med `val seeks = mutableListOf<Long>()`, exakt den inspelningsmekanism en seek-test behöver |
| `ui/PlayerScreenTest` | 19 | knappar, fokus, panel, touch-overlay, "play pause and skip controls are available", "remote channel keys are blocked while the track panel is open" |
| `ui/PlayerLifecycleTest` | 8 | bakgrund/paus/återkomst |
| `ui/NetworkReconnectTest` / `playback/ReconnectTest` | 16 / 11 | återanslutning och backoff |
| `ui/FakePlaybackPlayer` | – | inspelande Media3-`Player` med `seekPositions` **och** `mediaStartPositions` – båda behövs för absoluta seek-tester |

**Ingen test finns för absolut seek, och ingen UI-kod anropar `controller.seekTo`.** Det finns alltså ingen dold funktion att bygga vidare på; funktionen är frånvarande i UI:t.

### 1.7 Vad som fattas, konkret

1. `PlaybackController` saknar en absolut seek-väg med clampning och live-skydd (motorn har `seekTo`, men utan regler).
2. `PlayerScreen` saknar en **fokuserbar/berörbar** seek-rad; den 5 dp-indikatorn är read-only.
3. Ingen testtagg, ingen sträng och inget fokusmål finns för en seek-rad.

Det som **inte** behöver ändras: motorns seek-, retry-, fallback- och reconnect-logik. Den är redan korrekt och testad.

---

## 2. Föreslaget beteende

### 2.1 Gemensam princip

Progressraden blir en **seek-rad** – men bara när innehållet är VOD med känd längd:

```
seekingAllowed = !request.isLive && durationMs > 0
```

Är `seekingAllowed` falskt (live, okänd längd, före första READY) renderas **ingen** seek-rad alls: ingen `focusable`, ingen `clickable`, ingen testtagg, ingen gest. Den tunna indikatorn och texten "live" blir kvar precis som idag. Ett live-gränssnitt kan alltså aldrig se ut som om det går att söka.

### 2.2 Controller-API (enda produktionslogiken som tillkommer)

```kotlin
/** Absolute seek for VOD. Returns false when the media cannot be seeked. */
fun seekTo(positionMs: Long): Boolean {
    val duration = engine.durationMs
    if (duration <= 0) return false                    // live eller okänd längd
    val target = positionMs.coerceIn(0L, duration - SEEK_END_GUARD_MS)
    engine.seekTo(target)
    return true
}
```

- `SEEK_END_GUARD_MS = 1_000`: att dra till 100 % ska inte omedelbart ge `ENDED`/svart bild och en "färdigtittad"-post. Naturligt slut (uppspelning till slutet) påverkas inte.
- Ingen ändring i `seekBy`, `saveProgress`, `retry`, `close`, `dispose` eller i motorn.
- Skyddet ligger i kontrollern eftersom den redan äger "clamping a seek to the media" och är det enda UI:t känner till.

### 2.3 TV: D-pad

| Handling | Beteende |
|---|---|
| Fokus | Seek-raden blir ett eget fokusmål **under** knappraden. `DOWN` från play/pause → seek-raden; `UP` → tillbaka till knappraden. `closeFocus` (X) är oförändrat fokusmål när spelaren öppnas. |
| `LEFT` / `RIGHT` på seek-raden | Stegar direkt: **±30 s**, klämt mot `[0, duration − 1 s]`. Tidsvisningen uppdateras direkt (lokal förhandsvisning) och `seekTo` anropas **en gång per steg**. |
| `OK` på seek-raden | Gör ingenting destruktivt – fokus ligger kvar, positionen är redan den man ser. (Alternativet "OK bekräftar en pendlande markör" förkastas: det kräver en extra tillståndsmaskin och ger en position som kan bli inaktuell om uppspelningen rullar vidare.) |
| `BACK` på seek-raden | Lämnar raden, fokus tillbaka till play/pause, **ingen** ytterligare seek, ingen stängning av spelaren. Precis som dagens panelhantering (`BackHandler` stänger panelen först). |
| Övriga tangenter | `ChannelUp/Down`, `PageUp/Down` hanteras som idag på ytan; seek-raden rör dem inte. |
| Panelen öppen | Spårpanelen ligger ovanpå; seek-raden är då inte fokuserbar (panelen har eget fokus och `settingsOpen` styr redan tangentflödet). |

Ingen global tangentmappning läggs till: `LEFT`/`RIGHT` fångas **inne i** seek-radens egen `onPreviewKeyEvent`, alltså bara när raden har fokus. Det uppfyller kravet "ingen oavsiktlig sökning när användaren navigerar i andra paneler" utan att röra befintliga paneler.

### 2.4 Mobil: touch

- Seek-raden får en **24 dp hög träffyta** (den synliga linjen är kvar 5 dp) med en 14 dp rund "thumb" som blir synlig när kontrollerna visas.
- **Tap** var som helst på raden → hoppa dit (en `seekTo`).
- **Drag** → tidsvisningen följer fingret (lokal förhandsvisning, ingen seek under draget), **ett** `seekTo` vid release. Det ger exakt en sökning per gest och undviker seek-spam mot ExoPlayer.
- Överlägget får inte auto-döljas under ett drag: `detectTapGestures`/`detectDragGestures` sätter en `seeking`-flagga som pausar `CONTROLS_HIDE_MS`-timern, på samma sätt som panelen redan håller kontrollerna vid liv.
- `+10 s`/`−10 s` finns kvar oförändrade – de är det snabba valet och fungerar även när radens träffyta är svår att pricka.

### 2.5 Säkerhet i kanterna

| Fall | Beteende |
|---|---|
| Sök till 0 | Tillåtet, `seekTo(0)`. |
| Sök nära slutet | Kläms till `duration − 1 000 ms`; ingen omedelbar `ENDED`, ingen nollställd fortsätt-titta. |
| Okänd längd (`durationMs <= 0`) | Ingen seek-rad; `seekTo` returnerar `false` och motorn anropas aldrig. |
| Live | Samma som ovan, **även** om `durationMs > 0` (DVR): gaten är `!isLive && duration > 0`. |
| Ogiltigt värde (negativt, `NaN`-liknande skräp, förbi slutet) | `coerceIn` i kontrollern; `seekTo` kan aldrig skicka ett värde utanför `[0, duration − 1 s]`. |
| Upprepade sökningar | Varje steg är en separat `seekTo`; ingen ackumulering, ingen eftersläpning. |
| Seek medan ett fel/backoff pågår | Tillåts (som idag); felets `failedPositionMs` läses vid felögonblicket, så retry återupptar från den sökta positionen. |
| Seek efter `ENDED` | Raden är kvar (duration känd); en seek startar uppspelningen igen via `playWhenReady` – samma mekanik som `retry` använder. Det ska verifieras i test, inte antas. |

---

## 3. Implementationsomfång (för nästa fas, inte denna)

| Fil | Ändring | Uppskattning |
|---|---|---|
| `playback/PlaybackController.kt` | `seekTo(positionMs): Boolean` med `SEEK_END_GUARD_MS` | ~10 rader |
| `ui/player/PlayerSeekRail.kt` (ny) | fokuserbar/touchbar rad: `focusRequester`, `onPreviewKeyEvent` (LEFT/RIGHT/BACK), `pointerInput` (tap/drag), `semantics { progressBarRangeInfo }`, testtagg `player_seek_rail`, thumb | ~140 rader |
| `ui/player/PlayerScreen.kt` | skicka `onSeekTo`/`seekingAllowed` till `PlayerControls`; byta ut den read-only `Box`-raden mot `PlayerSeekRail`; hålla kontrollerna vid liv under drag; fokusåtergång från raden till `playFocus` | ~40 rader ändrade |
| `res/values/strings.xml` + `values-sv/strings.xml` | `player_seek_rail` (innehållsbeskrivning), ev. `player_seek_position` ("Till %1$s") | 2–4 strängar |
| Tester (nya filer) | se avsnitt 4 | ~25 tester |

Ingen ändring i `ExoPlaybackEngine`, `PlaybackEngine`-gränssnittet, `seekBy`, `retry`, `fallBackOrFail`, reconnect eller `saveProgress`.

---

## 4. Testplan

Alla tester kan köras i Robolectric med `FakePlaybackPlayer` (som redan registrerar `seekPositions` och `mediaStartPositions`) och `StubEngine`-mönstret från `PlayerRetryPositionTest` (registrerar `seeks`). Inga emulatorberoenden.

### 4.1 Ny `playback/PlaybackSeekTest` (kontroller/regler)

| # | Test | Assertion |
|---|---|---|
| 1 | `an absolute seek reaches the engine once` | `seekTo(90_000)` → `engine.seeks == [90_000]`, returvärde `true` |
| 2 | `a seek to the start is allowed` | `seekTo(0)` → `seeks == [0]` |
| 3 | `a seek past the end is clamped before the media ends` | `duration = 7_200_000`, `seekTo(9_999_999)` → `seeks == [7_199_000]` |
| 4 | `a negative seek is clamped to the start` | `seekTo(-5_000)` → `seeks == [0]` |
| 5 | `a live stream is never seeked` | `durationMs = 0` → retur `false`, `seeks` tom |
| 6 | `a live stream with a dvr window is never seeked` | `isLive`-flaggan styrd av anroparen, `durationMs = 600_000` → UI-gaten håller raden borta (testas i 4.2), kontrollern får inget anrop |
| 7 | `an unknown duration is never seeked` | `durationMs = -1` → `false` |
| 8 | `repeated seeks keep the last target and never accumulate` | 10 anrop → `seeks` = de 10 målen i ordning |

### 4.2 Ny `ui/PlayerSeekTest` (TV, D-pad, Robolectric med fjärrtangenter)

| # | Test | Assertion |
|---|---|---|
| 9 | `the seek rail is offered for a movie` | `onNodeWithTag("player_seek_rail").assertExists()` |
| 10 | `the seek rail is not offered for live` | `assertDoesNotExist()`; zappknapparna finns kvar |
| 11 | `the seek rail is not offered while the duration is unknown` | VOD med `duration = 0` → `assertDoesNotExist()` |
| 12 | `down from play pause focuses the seek rail` | `assertIsFocused()`; `UP` → play/pause fokuserad igen |
| 13 | `right and left on the rail seek thirty seconds` | `performKeyInput { pressKey(Key.DirectionRight) }` → `player.seekPositions` innehåller `position + 30_000`, `LEFT` tillbaka |
| 14 | `a seek near the end stays one second from the end` | upprepade `RIGHT` → sista värdet `duration − 1_000`, `status != ENDED` |
| 15 | `back on the rail returns focus without seeking` | fokus på play/pause, `seekPositions` oförändrad, spelaren stängs inte |
| 16 | `left and right outside the rail never seek` | fokus på play/pause, `LEFT`/`RIGHT` → `seekPositions` tom |
| 17 | `the open track panel leaves no seek target` | panelen öppen → `player_seek_rail` `assertDoesNotExist()` eller ej fokuserbar; `RIGHT` → ingen seek |
| 18 | `repeated steps seek as many times as they are pressed` | 5 × `RIGHT` → 5 poster, stigande |

### 4.3 Ny `ui/PlayerSeekTouchTest` (mobil, touch)

| # | Test | Assertion |
|---|---|---|
| 19 | `a tap on the rail seeks there` | `performTouchInput { click(Offset(width * 0.5f, centerY)) }` → en seek nära mitten, ±1 s tolerans |
| 20 | `a drag previews and seeks once on release` | `swipe`/`down`+`moveTo`+`up` → **exakt en** post i `seekPositions`, och tidsvisningen visade förhandspositionen under draget |
| 21 | `the overlay stays visible during a drag` | efter 7 s (mer än `CONTROLS_HIDE_MS`) med finger nere → raden finns kvar |
| 22 | `tap on live video does not seek` | live → ingen rad; tap → ingen seek, kontrollerna togglar som idag |

### 4.4 Position efter sökning (`ui/PlayerSeekPositionTest` eller tillägg i befintlig stil)

| # | Test | Assertion |
|---|---|---|
| 23 | `retry after a seek resumes at the sought position` | seek till X, framkalla fel, `retry()` → `mediaStartPositions.last() == X` (mönster från `PlaybackPositionTest`) |
| 24 | `a format fallback after a seek keeps the position` | första kandidaten fel efter seek → andra kandidaten startar på X |
| 25 | `a reconnect after a seek resumes at the sought position` | som #23 men via `onNetworkStatusChanged` |
| 26 | `a seek is written to resume when the player closes` | seek till X, `close()` → `onProgress`-sinken fick `(X, duration)`; live skriver inget |

### 4.5 Avbruten eller ogiltig sökning

| # | Test | Assertion |
|---|---|---|
| 27 | `a cancelled drag seeks nothing` | `down`+`moveTo`+`cancel()` → `seekPositions` tom, position oförändrad |
| 28 | `an invalid target never reaches the engine` | kontrollern matad med negativt/för stort värde → alltid inom `[0, duration − 1 s]` (täcks av 3, 4, 7) |
| 29 | `seeking after the stream ended restarts playback` | status `ENDED`, seek → `playWhenReady` satt igen (verifierar antagandet i 2.5) |

**Regressionskydd:** de 689 befintliga testerna ska fortsätta gå grönt, särskilt `PlayerScreenTest` (19), `PlaybackPositionTest` (17), `PlayerRetryPositionTest` (1), `PlayerTrackPanelTest` (8) och `PlayerFullscreenTest` (4). `PlayerRetryPositionTest` assertar idag `"the overlay never seeks by itself"` – den måste fortsätta gälla (ingen seek utan att användaren rör raden), vilket samtliga nya tester respekterar.

---

## 5. Risker och motåtgärder

| Risk | Sannolikhet | Konsekvens | Motåtgärd |
|---|---|---|---|
| Oavsiktlig sökning vid fokusnavigering | medel | tittaren hoppar i filmen när den bara byter knapp | `LEFT`/`RIGHT` fångas bara i radens egen `onPreviewKeyEvent`; ingen global mappning; test 16 |
| Seek-spam under drag | medel | hackig uppspelning, buffertstormar | förhandsvisning lokalt, **ett** `seekTo` vid release; test 20 |
| Svart bild/"färdigtittad" vid drag till 100 % | medel | tittaren tror filmen tog slut | `SEEK_END_GUARD_MS = 1 000`; test 14 |
| Live får sökgränssnitt (DVR-stream med känd duration) | låg men allvarlig | missvisande UI på en kanal som inte går att söka i | gaten är `!isLive && duration > 0`, inte duration ensam; test 10/11 |
| Fokus tappas när raden försvinner (panelen öppnas, fel uppstår) | medel | fjärrkontrollen slutar fungera (samma klass av fel som 9.7c) | raden är bara fokuserbar när den finns; fokusåtergång till `playFocus`/`settingsFocus` enligt befintligt mönster; test 12/17 |
| Positionssparning skriver förbi slutet | låg | fortsätt-titta pekar på en position som genast ger ENDED | `saveProgress` klämmer redan mot duration; guard-värdet håller sökningen innanför; test 26 |
| `resumeApplied`/notisen "Resuming from" störs | låg | dubbel seek vid återupptagning | `seekTo` rör inte `resumeApplied`; test 23–25 |
| Touch-träffyta för liten på telefon | medel | gesten träffar videon istället | 24 dp träffyta + 14 dp thumb + kvarvarande ±10 s-knappar; test 19 |
| Tillgänglighet | låg | skärmläsare får ingen position | `semantics { progressBarRangeInfo }` + innehållsbeskrivning i båda språkfilerna |

---

## 6. Vad som medvetet inte föreslås

- **Ingen seek i live-TV** – varken DVR-fönster eller "hoppa till live"-knapp. Det är en egen funktion med egen riskbild (`seekable`-kontroll, providerberoenden).
- **Ingen ny motormetod** – `PlaybackEngine.seekTo` räcker; inga ändringar i ExoPlayer-konfigurationen.
- **Ingen ändring av `seekBy`, retry, fallback eller reconnect** – de är testade och korrekta.
- **Ingen scrollbar/scrub-meny på TV med OK-bekräftelse** – mer tillstånd, mer risk, ingen vinst över direkta steg.

---

## 7. Git-status

| Post | Värde |
|---|---|
| HEAD | `2914281` (oförändrad) |
| Staging | oförändrad: endast `app/src/test/java/com/northstream/tv/perf/PerformanceBaselineTest.kt` (blob `95f2ec24…`) |
| Ändrade produktionsfiler i denna fas | inga |
| Ändrade testfiler i denna fas | inga |
| Nya filer | endast denna rapport |
| APK / commit / push | ingen / ingen / ingen |

---

## 8. Rekommendation

Genomför som en egen fas i den här ordningen: (1) `PlaybackController.seekTo` + `PlaybackSeekTest` (ren logik, inga UI-beroenden), (2) TV-raden med D-pad och `PlayerSeekTest`, (3) touch-beteendet med `PlayerSeekTouchTest`, (4) positions- och avbrottstesterna (4.4–4.5). Steg 1 kan levereras och verifieras utan att en enda pixel ändras, vilket håller risken för spelarens befintliga flöden nära noll.
