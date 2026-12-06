# Fas 2 – Livscykel, ljudfokus, helskärm och orientering

**Datum:** 2026-12-04
**Utgångspunkt:** commit `2914281` (oförändrad – inga commits gjorda)
**Status:** genomförd, 296/296 tester gröna (288 befintliga + 8 nya), APK bygger, signaturen oförändrad.

---

## 1. Nya filer

| Fil | Rader | Ansvar |
|---|---:|---|
| `ui/player/PlayerFullscreen.kt` | 63 | Helskärm och orientering på pekskärm. Allt återställs i `onDispose`. |
| `app/src/test/.../FakePlaybackPlayer.kt` | 90 | Den fejkade spelaren, utbruten ur `PlayerScreenTest` så två testklasser delar en kopia i stället för två. |
| `app/src/test/.../PlayerLifecycleTest.kt` | 126 | 5 tester: bakgrundspaus, återupptagning, användarens egen paus, ljudfokus, rotation. |
| `app/src/test/.../PlayerFullscreenTest.kt` | 64 | 3 tester: landskapslås, återställning, TV orörd. |

## 2. Ändrade filer

| Fil | Ändring |
|---|---|
| `playback/PlaybackState.kt` | Nytt fält `playWhenReady` (+9 rader dokumentation). |
| `playback/internal/ExoPlaybackEngine.kt` | Ljudattribut med `handleAudioFocus = true`, paus vid urkopplade hörlurar, `onPlayWhenReadyChanged` → state. |
| `playback/PlaybackController.kt` | `onBackground()`, `onForeground()`, flaggan `pausedBySystem`. |
| `ui/player/PlayerScreen.kt` | Livscykelobservatör, `PlayerFullscreen`, `displayCutout`-padding på titel och X. `findActivity()` flyttad till `PlayerFullscreen.kt` (en definition, inte två). |
| `app/src/test/.../PlayerScreenTest.kt` | Den inre `RecordingPlayer` borttagen (flyttad); 78 rader bort, **inga påståenden ändrade**. |

Diff för spårade filer: **+135 / −289**. Inga filer i data-, Xtream-, M3U- eller lagringslagret är rörda.

## 3. Hur livscykelhanteringen fungerar

`PlayerScreen` registrerar en `LifecycleEventObserver` på `LocalLifecycleOwner` och skickar två händelser
till kontrollern:

| Händelse | Vad som händer |
|---|---|
| `ON_STOP` | `controller.onBackground()`: om spelaren vill spela – `playWhenReady` **eller** ljudfokussuppression – pausas den och flaggan `pausedBySystem` sätts. |
| `ON_START` | `controller.onForeground()`: spelaren återupptas **endast** om `pausedBySystem` är satt, och flaggan nollställs. |
| Användarens egen paus | `togglePlay()` nollställer `pausedBySystem`, så en avsiktlig paus återupptas aldrig av en återkomst. |

Tre detaljer som är medvetna:

* **`playWhenReady`, inte `isPlaying`.** En ström som fortfarande buffrar har `isPlaying = false` men
  `playWhenReady = true`; med `isPlaying` som villkor skulle ljudet kunna starta i bakgrunden. Därför
  bär `PlaybackState` nu även `playWhenReady`, matad från `onPlayWhenReadyChanged`.
* **`ON_STOP`, inte `ON_PAUSE`.** En telefon som visar en delvis genomskinlig dialog ovanpå appen ska
  inte tappa bilden; `ON_STOP` täcker dessutom skärmen som släcks och appen som lämnas.
* **Samma logik på TV.** TV:n påverkas inte av helskärmskoden, men bakgrundspausen gäller även där —
  det är avsiktligt: inget ljud ska fortsätta spela när appen lämnas, oavsett enhet.

Stängning går fortfarande genom `controller.close()`, som sparar position, stoppar och släpper motorn
exakt en gång. `dispose()` (om composition lämnas utan knapptryck) nollställer också `pausedBySystem`
så att en släppt motor aldrig kan återupptas av en senare `ON_START`.

## 4. Hur Audio Focus fungerar

Ingen egen `AudioManager`-kod och inget nytt beroende: motorn deklarerar strömmen som media och låter
ExoPlayer sköta fokus.

```kotlin
player.setAudioAttributes(
    AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .setUsage(C.USAGE_MEDIA)
        .build(),
    /* handleAudioFocus = */ true,
)
(player as? ExoPlayer)?.setHandleAudioBecomingNoisy(true)
```

Det ger, enligt Media3:s `AudioFocusManager`:

| Situation | Beteende |
|---|---|
| Telefonsamtal (`AUDIOFOCUS_LOSS_TRANSIENT`) | Pausar. Spelar upp igen automatiskt när fokus kommer tillbaka. |
| Annan app tar över permanent (`AUDIOFOCUS_LOSS`) | Pausar och **återupptar inte** av sig själv – användaren får trycka play. |
| Kort avbrott där duckning är tillåten (`..._CAN_DUCK`) | Sänker volymen till 20 % och höjer den igen. |
| Hörlurar dras ur (`ACTION_AUDIO_BECOMING_NOISY`) | Pausar. |

`setHandleAudioBecomingNoisy` finns på `ExoPlayer` men inte på `Player`-gränssnittet, så den anropas
via en säker cast; en injicerad testspelare hoppar helt enkelt över det anropet.

## 5. Hur helskärm och rotation fungerar

`PlayerFullscreen(enabled = !isTelevision)` monteras i `PlayerScreen`, alltså en gång per
uppspelning, och gör i `DisposableEffect`:

1. `WindowCompat.setDecorFitsSystemWindows(window, false)` – ritar bakom systemfälten.
2. `hide(systemBars())` + `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` – inga fält, men ett svep från
   kanten visar dem tillfälligt, så systemgester fortsätter fungera.
3. `requestedOrientation = SCREEN_ORIENTATION_SENSOR_LANDSCAPE` – landskap åt båda hållen, följer
   sensorn, så telefonen kan hållas hur som helst.

I `onDispose` återställs allt: tidigare orientering, `setDecorFitsSystemWindows(window, true)`,
`show(systemBars())` och `BEHAVIOR_DEFAULT`. Katalogen, guiden och inställningarna ser alltså ut som
före uppspelningen.

**Varför rotation inte tappar positionen:** `MainActivity` deklarerar redan
`configChanges="keyboard|keyboardHidden|navigation|orientation|screenSize|screenLayout|smallestScreenSize|uiMode"`.
Att sätta `requestedOrientation` startar därför ingen omstart av aktiviteten – `remember`-ade
`ExoPlaybackEngine`-instansen lever vidare och positionen rör sig inte en bildruta. Detta är numera
bevakat av ett test som läser activity-infon ur manifestet.

**Varför TV:n inte påverkas:** `deviceForm()` returnerar `TELEVISION` när enheten rapporterar
`UI_MODE_TYPE_TELEVISION` eller leanback/tv-feature, och då monteras aldrig `PlayerFullscreen`.
`MainActivity` har redan sin egen immersiva hantering för TV:n, och den rörs inte.

**Urskärningar:** titelblocket och X-knappen får `windowInsetsPadding(WindowInsets.displayCutout)`, så
de hamnar aldrig under en notch i landskap. Kontrollraden ligger centrerad längst ned och berörs inte
av sidourskärningar.

**Undviks dubbel motor:** helskärms- och orienteringsbytet sker inuti samma composition, så
`remember { ExoPlaybackEngine(...) }` behåller sin instans. De befintliga testerna
`rapid channel changes keep the last one on one player` och `channel keys zap on the same player
instance` bevakar fortfarande att fabriken bara anropas en gång.

## 6. Testresultat

```
BUILD SUCCESSFUL in 2m 3s
39 testklasser, 300 tester, 0 failures, 0 errors, 0 skipped
```

| Klass | Tester |
|---|---:|
| Befintliga (oförändrade påståenden) | 288 |
| `PlayerLifecycleTest` (ny) | 8 |
| `PlayerFullscreenTest` (ny) | 4 |
| **Summa** | **300** |

De nya testerna i detalj:

* `playback pauses when the app goes to the background` – `moveToState(CREATED)` ger sista
  `playWhenReady = false`.
* `returning to the app resumes what the system paused` – `CREATED` → `RESUMED` ger `true`.
* `a pause the viewer made is not undone by returning` – pausknappen, sedan bakgrund/förgrund, lämnar
  `playWhenReady = false`.
* `the engine asks the platform for audio focus` – spelaren fick `handleAudioFocus = true`.
* `rotation does not recreate the activity that owns the player` – manifestets `configChanges` täcker
  orientation, screenSize, screenLayout och smallestScreenSize.
* `touch playback locks the screen to landscape`, `leaving playback restores the previous orientation`,
  `a television is left untouched`.
* Och de fyra som tillkom i den riktade kontrollen, se avsnitt 9.

Testtaggarna är oförändrade: `player_surface`, `btn_close_player`, `btn_play_pause`, `btn_seek_back`,
`btn_seek_forward`, `btn_channel_prev`, `btn_channel_next`, `btn_retry_playback`, `btn_playback_back`.

## 7. APK och signatur

| Mått | Fas 1 | Fas 2 |
|---|---:|---:|
| APK-fil | 16 050 605 byte | 16 050 605 byte |
| Dex-innehåll (okomprimerat) | 36 306 728 byte | 36 319 656 byte (+12 928) |
| Dex-filer / filer i APK | 18 / 433 | 18 / 433 |

Koden växte 11 KB okomprimerat; att den färdiga filen landar på exakt samma byteantal är en
komprimeringsslump, inte en återanvänd artefakt (dex-innehållet skiljer sig).

Signaturen är oförändrad:

```
DN:       CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE
SHA-256:  457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944
```

**Signeringskonfigurationen är inte ändrad i denna fas**, enligt instruktion. Den kända svagheten
(att `app/build.gradle.kts` använder nyckeln villkorat och tyst faller tillbaka på maskinens
`~/.android/debug.keystore` om filen saknas) är dokumenterad i
[player-baseline.md avsnitt 8](player-baseline.md) och ska åtgärdas i bygg- och releasefasen.

## 8. Begränsningar som kräver fysisk enhet

Inget av följande kan verifieras i den här miljön (ingen Android-enhet ansluten), och inget av det
påstås vara testat:

1. **Att systemfälten faktiskt försvinner** och att ett svep från kanten visar dem tillfälligt.
   Robolectric kör orienteringsbytet, men ritar inga systemfält.
2. **Att rotationen känns rätt**: animationsövergång, att videon fyller panelen i båda
   landskapslägen och att urskärningspadden hamnar rätt på en telefon med notch.
3. **Riktiga avbrott**: telefonsamtal, Teams/Zoom som tar fokus, duckning vid navigationstoner och
   paus vid urkopplade hörlurar.
4. **Att ljudet verkligen tystnar** när appen lämnas och att det kommer tillbaka utan att hoppa i
   tiden (positionen är densamma, men avkodarens beteende vid paus/återupptagning är enhetsberoende).
5. **TV:n oförändrad**: att `deviceForm()` ger `TELEVISION` på en riktig box och att
   `MainActivity`s immersiva läge fortfarande är intakt efter att spelaren stängts.

Kvarvarande känd begränsning i koden: om aktiviteten mot förmodan **återskapas** (density- eller
teckenstorleksändring, eller processdöd) tappas sessionen – appen landar då på källor-skärmen.
Positionen är ändå sparad var tionde sekund och erbjuds via "Fortsätt titta". Det beteendet är
oförändrat sedan tidigare och ligger utanför denna fas.

---

## 9. Riktad kontroll efter granskning

Granskningen bad om tre specifika kontroller. En av dem avslöjade ett verkligt fel som nu är rättat.

### 9.1 ON_STOP/ON_START mot Audio Focus

**Fynd: hål för ljud i bakgrunden.** Den första versionen pausade bara om `playWhenReady` var sant.
Scenario: ett samtal tar ljudfokus (spelaren pausas av plattformen, `playWhenReady` blir `false` med
suppression `TRANSIENT_AUDIO_FOCUS_LOSS`), användaren lämnar appen, samtalet tar slut medan appen
ligger i bakgrunden. Då hade ingen paus skickats, spelaren behöll sin spelavsikt, och Media3 hade
återupptagit ljudet i bakgrunden.

**Rättelse:**

* `PlaybackState.suppressedByAudioFocus` matas från `onPlaybackSuppressionReasonChanged`.
* `onBackground()` pausar när spelaren vill spela – `playWhenReady` **eller** suppression. Den
  explicita pausen är också det som får motorn att släppa fokusförfrågan, så ingen
  återupptagning kan komma medan appen ligger i bakgrunden.
* `onForeground()` återupptar bara om `pausedBySystem` är satt och spelaren inte är suppression-pausad.
  Ett play-anrop under ett pågående samtal avvisas av plattformen: ingen hör något, och uppspelningen
  startar först när fokus kommer tillbaka.

**Användarens egen paus:** `togglePlay()` nollställer `pausedBySystem`; en egen paus har varken
`playWhenReady` eller suppression, så varken `onBackground()` eller `onForeground()` rör den. Det
bevakas av `a pause the viewer made is not undone by returning`.

**Nya tester (3):**

| Test | Vad den låser fast |
|---|---|
| `a call that already paused playback still gets paused in the background` | Att pausen skickas även när samtalet redan pausat, och att ljudet **inte** startar när samtalet tar slut i bakgrunden. |
| `returning after the call ended resumes playback` | Att appen spelar igen när man kommer tillbaka efter avslutat samtal. |
| `returning while the call is still active keeps the audio off` | Att `isPlaying` är falskt under pågående samtal och blir sant först när fokus släpps. |

### 9.2 Återställning i PlayerFullscreen

* Stängningsvägarna (X, backgest, felpanelens "Tillbaka", övergiven composition) går alla genom
  samma `closePlayer()`/`dispose()`, som tar bort spelarskiktet ur compositionen – då kör
  `PlayerFullscreen`s `onDispose` och återställer orientering, `decorFitsSystemWindows` och
  systemfälten.
* **Fynd: kryphål vid oväntad navigering.** Om aktiviteten rivs medan spelaren är öppen (t.ex.
  återskapande eller att appen stängs) kunde återställningen prata med en redan förstörd window och
  krascha. Nu sker orienteringsåterställningen alltid, medan window-återställningen hoppas över när
  `activity.isDestroyed` är sant.
* `setDecorFitsSystemWindows(window, true)` återställs ovillkorat. Det är korrekt för telefoner,
  eftersom `MainActivity` sätter `true` där; på TV körs koden aldrig. Antagandet står dokumenterat i
  filens KDoc.
* Nytt test: `tearing the player down while the activity is recreated leaves the window unlocked` –
  rivs aktiviteten med spelaren öppen får det inte kasta, och den nya aktiviteten ska inte bli
  kvar i påtvingat landskap.

### 9.3 SENSOR_LANDSCAPE

Avsiktligt, och motivet: video ska fylla panelen, båda landskapsriktningarna ska fungera (sensorn
avgör), och uppspelningen får överstyra systemets rotationslås – samma beteende som YouTube och
Netflix. När spelaren stängs återställs `previousOrientation`, som på telefon är
`SCREEN_ORIENTATION_UNSPECIFIED` (satt av `MainActivity`): appen följer då igen användarens egen
rotationsinställning. Båda riktningarna bevakas av `touch playback locks the screen to landscape` och
`leaving playback restores the previous orientation`.

### 9.4 Rättelse av ett eget test

Det första försöket till recreat-test antog att kompositionen monteras om efter `recreate()`, vilket
den inte gör i testriggen. Testet föll (förväntade 6, fick −1) och är omskrivet till det som faktiskt
gäller: ingen krasch vid teardown och ingen kvarlämnad landskapslåsning. Felet rapporteras här i
stället för att tystas.
