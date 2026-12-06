# Fas 1 – Motorabstraktion, beteendeneutral

**Datum:** 2026-12-04
**Utgångspunkt:** commit `2914281` (samma som baseline)
**Status:** genomförd, 288/288 tester gröna, APK bygger, signaturen oförändrad. Inga commits gjorda.

---

## 1. Nya filer

| Fil | Rader | Ansvar |
|---|---:|---|
| `playback/PlaybackEngine.kt` | 55 | Gränssnittet som UI:t känner till. 8 metoder, 3 properties. Inga Compose-, Android- eller Media3-typer. |
| `playback/PlaybackState.kt` | 57 | `PlaybackStatus`, `PlaybackFailure` + `PlaybackFailureReason`, `PlaybackNotice`, `PlaybackState`. |
| `playback/PlaybackController.kt` | 76 | Seek-klampning, progress-regler, den enda stängningsvägen. Äger ingen motor och skapar ingen. |
| `playback/internal/ExoPlaybackEngine.kt` | 241 | **Enda platsen i appen som rör `ExoPlayer`.** Kandidatkedja, resume, stop/release. |
| `ui/player/Media3PlayerScreen.kt` | 77 | Host: skapar motor + kontroller, äger Media3-ytan, delegerar till `PlayerScreen`. |

Nya filer totalt: **506 rader**, varav ca 120 är KDoc som förklarar gränsen mellan lagren.

## 2. Ändrade filer

| Fil | Ändring | Diff |
|---|---|---|
| `ui/player/PlayerScreen.kt` | Omskriven till ren presentation + input. Äger ingen spelare, bygger inga media items, känner ingen Media3-typ. | 695 → 582 rader (**−113**) |
| `ui/NorthStreamApp.kt` | `PlayerScreen(` → `Media3PlayerScreen(` + import | 2 rader |
| `ui/mobile/NorthStreamMobileApp.kt` | samma | 2 rader |
| `app/src/test/.../PlayerScreenTest.kt` | samma funktionsbyte i 6 anrop + import. **Inga assertioner ändrade.** | 7 rader |

Netto för spårade filer: **+104 / −217 rader**. Inga filer i `data/`, `data/xtream/`, `data/m3u/`, `data/local/` eller `data/epg/` är rörda (verifierat med `git status`).

## 3. Arkitekturförändringar

```
Före                                   Efter
─────────────────────────────────────  ─────────────────────────────────────────
PlayerScreen                           PlayerScreen        (presentation + input)
 ├─ remember { ExoPlayer }              └─ PlaybackController  (regler)
 ├─ media item + prepare + fallback         └─ PlaybackEngine      (gränssnitt)
 ├─ Player.Listener → Compose-state              └─ ExoPlaybackEngine (Media3)
 ├─ resume-logik                                 └─ Player
 ├─ progress-regler
 └─ kontroller                      Media3PlayerScreen (host, Media3-yta)
```

Ansvar flyttat nedåt, ett lager i taget:

| Regel | Låg före i | Ligger nu i |
|---|---|---|
| Skapa/släppa spelaren | `PlayerScreen` | `ExoPlaybackEngine` |
| Kandidatkedja (m3u8 → ts) | `PlayerScreen` (LaunchedEffect) | `ExoPlaybackEngine` (fel-lyssnare) |
| Resume en gång, max `duration − 10 s`, aldrig live | `PlayerScreen` | `ExoPlaybackEngine` |
| `stop()` + `release()` exakt en gång | `PlayerScreen` | `ExoPlaybackEngine.release()` |
| Seek-klampning (0 … duration) | `PlayerScreen` (knapparna) | `PlaybackController.seekBy` |
| När en position får sparas | `PlayerScreen` | `PlaybackController.saveProgress` |
| Felorsak → text | `PlayerScreen` (`friendlyReason`) | delat: motorn ger `Reason`, vyn ger strängen |
| Media item, MIME, `prepare`, `play` | `PlayerScreen` | `ExoPlaybackEngine` |

## 4. Hur ExoPlayer nu är inkapslad

Tre filer rör Media3 i spelaren:

1. `playback/internal/ExoPlaybackEngine.kt` – skapar och äger `ExoPlayer`, registrerar lyssnaren, mappar `Player.STATE_*` → `PlaybackStatus`, `PlaybackException.errorCode` → `PlaybackFailureReason`, och exponerar spelaren **endast** via `val player` för videoytan.
2. `ui/player/Media3PlayerScreen.kt` – enda konsumenten av `engine.player`, används bara för att sätta `PlayerView.player`.
3. `app/build.gradle.kts` – beroendena.

`PlayerScreen` importerar ingen `androidx.media3.*`-typ. Det gick att verifiera: filens imports innehåller ingen Media3-rad, och den tar emot `videoSurface: @Composable BoxScope.() -> Unit` i stället för en `Player`.

Gränssnittet mot UI:t:

```kotlin
interface PlaybackEngine {
    val state: StateFlow<PlaybackState>
    val positionMs: Long
    val durationMs: Long
    fun prepare(request: PlaybackRequest, startPositionMs: Long = 0L)
    fun play(); fun pause(); fun seekTo(positionMs: Long)
    fun retry(); fun clearNotice(); fun release()
}
```

`positionMs`/`durationMs` ligger utanför `StateFlow` med avsikt: de ändras varje sekund och läses av överläggets befintliga ett-sekunds-loop, så tillståndsflödet (och därmed recomposition) förblir lågfrekvent.

## 5. Hur motorn kan bytas ut i framtiden

1. Skriv `playback/internal/VlcPlaybackEngine.kt : PlaybackEngine` (samma 8 metoder).
2. Skriv en host `ui/player/VlcPlayerScreen.kt` med samma form som `Media3PlayerScreen`: skapa motor → skapa `PlaybackController` → skicka in sin egen yta som `videoSurface`.
3. Byt namnet i de två app-skalen (2 rader per skal).

`PlayerScreen`, `PlaybackController`, `PlaybackState`, `PlaybackSession`, zapp, förloppslagring och alla 288 tester är oförändrade. Det finns ingen villkorad `if (engine is ...)`-kod någonstans, så en andra motor kräver inga ändringar i UI-lagret.

## 6. Testresultat

Kommando: `./gradlew --no-daemon ... testDebugUnitTest` (se avsnitt 8 om minnesflaggor)

```
BUILD SUCCESSFUL in 1m 6s
```

| Mått | Baseline (fas 0) | Fas 1 |
|---|---:|---:|
| Testklasser | 37 | **37** |
| Tester | 288 | **288** |
| Failures / Errors / Skipped | 0 / 0 / 0 | **0 / 0 / 0** |
| Rapporttidsstämpel | 20:05 | **20:18:58** (denna körning) |

Testtaggarna är oförändrade och verifierade i källkoden: `player_surface`, `btn_close_player`,
`btn_play_pause`, `btn_seek_back`, `btn_seek_forward`, `btn_channel_prev`, `btn_channel_next`,
`btn_retry_playback`, `btn_playback_back`.

Vad testerna faktiskt täcker i den nya strukturen: stängning via X, backgest och D-pad; att
`release()` anropas; att kanalbyte och snabba kanalbyten återanvänder **samma** spelarinstans
(`factoryCalls == 1`); att zapp-knappar bara finns för live; att överlägget göms/visas på telefon.
Det som **inte** är testat: verklig avkodning, ljud, bild och nätverk – samma gräns som före fas 1.

## 7. APK och signatur mot baseline

```
Baseline (ombyggd från HEAD för jämförelse): 15 620 463 byte, 17 dex, 432 filer
Fas 1:                                       16 050 605 byte, 18 dex, 433 filer
Skillnad:                                    +430 142 byte (+2,75 %)
```

Förklaring, mätt och inte gissad:

| Mått | Baseline | Fas 1 | Differens |
|---|---:|---:|---:|
| Okomprimerat innehåll | 37 493 907 | 37 517 759 | **+23 852 byte** |
| Dex-innehåll (okomprimerat) | 36 282 876 | 36 306 728 | **+23 852 byte** |
| Antal dex-filer | 17 | 18 | +1 |
| Antal filer i APK | 432 | 433 | +1 (den nya dex-filen) |

Den faktiska kodökningen är alltså **24 KB**. Att den färdiga APK-filen ändå växer 430 KB beror på
att D8 lade klasserna i en extra dex-fil, vilket flyttar om innehållet mellan dex-buckets och
därmed ändrar komprimeringsförhållandet. **Inga nya beroenden har tillkommit** – filantalet ökade
med exakt en dex-fil och inget annat.

Signaturen är oförändrad:

```
DN:        CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE
SHA-256:   457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944
```

Samma fingeravtryck som i baseline, så APK:n installeras ovanpå den tidigare utan att logga in igen.

## 8. Avvikelser och kvarstående problem

### Avvikelser från planen (medvetna)

1. **`PlaybackController` äger inte resume eller kandidatfallback.** De ligger i motorn, för de kräver
   ingen egen coroutine och hör till uppspelningen, inte till vyn. Kontrollern hade annars behövt en
   scope enbart för att observera sitt eget tillstånd – mer maskineri, samma beteende. Kontrollern
   fick i stället de regler som faktiskt låg i vyn: seek-klampning, progress-villkor, stängning.
2. **Ingen intern ticker i kontrollern.** Överläggets befintliga `LaunchedEffect`-loopar behölls
   oförändrade (samma 1 s-pollning, samma 10 s progress-skrivning), så tidsbeteendet är identiskt
   in i minsta detalj.
3. **Kandidatbyte sker nu direkt i fel-lyssnaren** i stället för via en recomposition-runda. Samma
   resultat, en bildruta snabbare. Ingen synlig beteendeskillnad.
4. **`dispose()` går via `engine.release()` som gör `stop()` + `release()`.** Tidigare gjorde
   dispositionsvägen bara `release()`. `release()` stänger av ljudet ändå; testet kontrollerar
   `releaseCalled` och är grönt.

### Kvarstående problem

1. **Ingen fysisk enhetsverifiering.** Ingen Android-enhet är ansluten till moln-VM:en, så fas 1 är
   verifierad genom kompilering + 288 tester, inte genom uppspelning. Förändringen är beteendeneutral
   till sin natur, men det ska sägas rakt ut: jag har inte sett en bildruta.
2. **Byggmiljön kräver minnesflaggor.** Med standardinställningar dödades Gradle-daemonen (3,9 GB RAM,
   ingen swap). Fungerande kommando:
   `./gradlew --no-daemon -Dorg.gradle.jvmargs="-Xmx1700m -XX:MaxMetaspaceSize=512m" -Dkotlin.compiler.execution.strategy=in-process <task>`
   (ligger i `~/gradle-lowmem.sh`). Detta är en miljöfråga, inte en kodfråga.
3. **Signeringsrisk om keystoren skulle saknas.** `app/build.gradle.kts` använder nyckeln villkorat
   (`if (sharedKeystore.exists())`). Filen är spårad i git, men om den någon gång inte finns faller
   bygget tyst tillbaka på maskinens `~/.android/debug.keystore` och då **byter APK:n
   fingeravtryck**. CI har en vakt (`test -f keystore/northstream-debug.jks`); den lokala
   byggkedjan har det inte. Föreslås åtgärdas i en senare fas som rör byggfilen – inte i fas 1.
4. **Samma kända luckor som före ombyggnaden** kvarstår med avsikt: ingen ljudfokus, ingen
   `MediaSession`, inga mediaknappar, ingen spårväljare, ingen återanslutning, ingen helskärm på
   telefon. De är fas 2–7.
