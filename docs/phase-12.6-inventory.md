# Fas 12.6 – inventering: pekskärmens dubbeltryckssökning

**Typ:** ren inventering. Ingen produktionskod eller testkod är ändrad, inga tester har körts, ingen
APK är byggd, inget versionsnummer är rört och ingenting är committat eller pushat.

**Frågan fasen ska svara på:** vad krävs för att ett dubbeltryck på vänster/höger sida av videon ska
hoppa −15/+15 sekunder, ackumulera per sida, visa en tillfällig återkoppling, fungera för filmer och
serieavsnitt, bara fungera på live när strömmen faktiskt är sökbar, och lämna TV/D-pad, seek rail,
fokusordning och befintliga knappar exakt som de är.

**Kort svar:** funktionen är genomförbar utan att röra seek rail, fokuskedja eller timeoutfunktion.
Den enda riktigt känsliga punkten är att spelaren redan äger sin enda touchgest på rotnoden
(`player_surface`), och att Compose fördröjer ett enkeltryck när en dubbeltrycksdetektor läggs i samma
`detectTapGestures`. Allt annat – zonindelning, ackumulering, gränser, återkoppling, avstängning på
TV – är lokal kod i `PlayerScreen.kt` plus en liten ren hjälpklass.

---

## 1. Hur `PlayerScreen` skiljer pekskärm från TV/D-pad

Spelaren har **två separata inmatningsvägar** och de delar bara state, aldrig noder.

| Väg | Ägare | Kod |
| --- | --- | --- |
| Touch | rotnoden `player_surface` | `PlayerScreen.kt:331-338` |
| D-pad/fjärr | fokuskedjan i `PlayerControls`, `PlayerSeekRail` och `CloseButton` | `.focusRequester`/`.focusProperties`/`.onPreviewKeyEvent` |

Touchvägen är uttryckligen avstängd på TV:

```kotlin
// PlayerScreen.kt:331-338
.pointerInput(touchFirst, settingsOpen) {
    if (!touchFirst) return@pointerInput
    detectTapGestures {
        // While the panel is open a tap on the video must not hide it.
        if (failure == null && !settingsOpen) toggleControls()
    }
}
```

* `touchFirst` (parameter, standard `false`, `PlayerScreen.kt:125`) är **den enda grinden**. Den slås
  på på exakt ett ställe i produktionen: mobilens shell, `NorthStreamMobileApp.kt:172`
  (`touchFirst = true`). TV-shellet skickar aldrig parametern, så TV får `false` och rotnoden
  installerar då ingen gest alls (`return@pointerInput` innan `detectTapGestures`).
* `PlayerScreen` räknar dessutom ut `isTelevision = context.deviceForm() == DeviceForm.TELEVISION`
  (`PlayerScreen.kt:130`) för fullscreen/orientering. `deviceForm()` (`ui/DeviceForm.kt:18-24`) frågar
  `UiModeManager.currentModeType`, `FEATURE_LEANBACK` och `FEATURE_TELEVISION`. Den flaggan är en
  färdig, andra grind om en extra spärr önskas.
* D-pad-vägen tar aldrig emot pekarhändelser: `onPreviewKeyEvent` hanterar bara kanal-upp/ner
  (`Key.ChannelUp/PageUp/ChannelDown/PageDown`) och seek railens `LEFT`/`RIGHT`/`BACK`. En
  fjärrkontroll producerar `KeyEvent`, aldrig `PointerEvent`, så en touchgest kan inte triggas av en
  fjärr så länge gesten ligger i `pointerInput`.
* Enkeltrycket är på TV redan omöjligt av samma skäl: `PlayerScreenTest` (TV, 19 tester) klickar
  aldrig på `player_surface`; bara de två mobiltesterna gör det.

**Slutsats:** `touchFirst` är både nödvändig och tillräcklig grind, och den sätts bara av
mobilshellet. En dubbeltrycksfunktion som läggs i samma `pointerInput`-block kan per konstruktion
aldrig aktiveras av D-pad eller fjärrkontroll.

---

## 2. Videons touchyta och overlay-komponenterna

Allt ligger i **en** `Box` (`player_surface`, `Modifier.fillMaxSize().background(Color.Black)`), i
den här ordningen:

| Lager | Innehåll | Testtagg | Not |
| --- | --- | --- | --- |
| 1 | `videoSurface()` – `AndroidView(PlayerView)` | – | `useController = false`, `isClickable = false`, `isFocusable = false`, `FOCUS_BLOCK_DESCENDANTS` (`Media3PlayerScreen.kt`) – interop-vyn konsumerar inga tryck och tar ingen fokus |
| 2 | titelblock, topp-start | – | `WindowInsets.displayCutout` + 24/18 dp |
| 3 | stängknappen X, topp-slut | `btn_close_player` | `OverlayAlpha(visible = controlsVisible \|\| !touchFirst)` |
| 4 | buffrande pill, botten-slut (ovanför kontrollraden) | – | `CONTROL_BAR_CLEARANCE` = 124 dp när rad är synlig |
| 5 | statusmeddelande, botten-start 96 dp | – | notiser (återansluter, nästa format, återupptagen) |
| 6 | spårpanelen, center-slut | `player_settings_panel` | bara när `settingsOpen` |
| 7 | kontrollraden, botten-center | `btn_play_pause`, `btn_seek_back`, `btn_seek_forward`, `btn_channel_*`, `btn_player_tracks`, `player_seek_rail`, `player_seek_thumb` | `OverlayAlpha(visible = controlsVisible)` |
| 8 | felpanelen (helskärm) | `btn_retry_playback`, `btn_playback_back` | bara vid `failure` |

Två saker följer av layouten:

1. **Tryckytan för gesten är hela `Box`-en**, inte bara bilden. En touch på en knapp träffar knappens
   egen nod (barnet träffas före föräldern i hit-testet) och konsumeras där; bara tryck som ingen
   kontroll tar emot når rotens detektor. Det är därför enkeltrycket i dag kan växla overlayn utan att
   krocka med knapparna.
2. **Undertexten ritas inte av appen.** Den kommer från Media3:s `SubtitleView` inne i `PlayerView`,
   alltså i lager 1, längst ner i bildytan. Appen har ingen `SubtitleView`-override (`git grep`
   `SubtitleView|setSubtitle` i `ui/player` ger inga träffar). Undertexten och kontrollraden delar
   alltså botten, vilket är precis den zon återkopplingen måste undvika.

`OverlayAlpha` tar bort sitt innehåll ur trädet när alfan är 0 ("en helt genomskinlig overlay får
inte ligga kvar: dess knappar skulle fortfarande vara tryckytor"). När kontrollerna är dolda finns
alltså bara lager 1 och rotnoden – hela skärmen är då ett enda gestområde.

---

## 3. Befintlig sökfunktion och dess tester

Sökfunktionen kommer från **fas 10.14** och ligger i tre filer:

| Fil | Roll |
| --- | --- |
| `ui/player/PlayerSeekRail.kt` | själva reglaget: fokusmål för fjärren, drag/tap för fingret, förhandsvisning |
| `ui/player/PlayerScreen.kt` | äger `seekPreviewMs`/`seeking`, skickar `controller.seekTo`, visar tiden |
| `playback/PlaybackController.kt` | klämmer målet till mediat och avgör om en sökning får göras alls |

Reglaget är **ett** reglage med två vägar in: `LEFT`/`RIGHT` flyttar `SEEK_STEP_MS = 30_000` per
tryck (och stegar från `pendingMs`, inte från den pollade positionen), `BACK` lämnar reglaget utan att
stänga spelaren; ett tryck på reglaget söker där det landar, ett drag förhandsvisar och söker **en**
gång när fingret lyfts (ett drag = en sökning, en avbruten dragning söker inget).

Viktigt för 12.6: **det finns redan två olika steglängder**, och 15 sekunder blir en tredje.

| Väg | Steg | Konstant |
| --- | --- | --- |
| Seek rail, fjärrens vänster/höger | 30 s | `SEEK_STEP_MS` (`PlayerSeekRail.kt`) |
| Knapparna `btn_seek_back` / `btn_seek_forward` | 10 s | `SKIP_MS` (`PlayerScreen.kt`, botten) |
| Dubbeltryck (önskat) | 15 s | ny konstant |

Reglaget komponeras bara när `seekingAllowed` är sant (`PlayerScreen.kt:174`):

```kotlin
val seekingAllowed = !request.isLive && durationMs > 0 && failure == null && !settingsOpen
```

Det är samma uttryck som en dubbeltrycksfunktion bör använda: live, okänd längd, öppen spårpanel och
felpanelen stänger av funktionen utan ny logik.

### Testerna

| Testfil | Tester | Plattform | Vad den låser |
| --- | --- | --- | --- |
| `ui/PlayerSeekTest.kt` | 17 | TV (`sv-w1280dp-h720dp`) | reglaget finns för film, saknas för live och okänd längd, `DOWN` från play/pause når reglaget, 30 s per piltryck, 5 tryck = 5 sökningar, 1 s säkerhetsmarginal vid slutet, `BACK` lämnar reglaget utan att söka/stänga, pilar utanför reglaget söker inte, öppen panel tar bort reglaget, thumb-geometri, hela fokuskedjan (även live med kanalknappar), panelen öppnas/stängs med fjärren, film som tar slut går tillbaka |
| `ui/PlayerSeekTouchTest.kt` | 5 | mobil (`sv-w411dp-h891dp`) | tryck på reglaget söker där det landar, drag förhandsvisar och söker en gång, overlayn stannar kvar under dragningen, avbruten dragning söker inget, **live har inget reglage och ett tryck söker inte** |
| `playback/PlayerSeekPositionTest.kt` | 6 | enhet (Robolectric, ingen UI) | retry/formatsbyte/återanslutning återupptar på den sökta positionen, sökningen är det som sparas vid stängning, sökning efter slut lämnar ENDED, **en live-ström med DVR-fönster söks aldrig via controller** |

Dessutom finns `ui/PlayerScreenTest.kt` (19 tester) där de två mobiltesterna
`phone playback hides the overlay after the delay and a tap restarts it` och
`phone playback hides the overlay on tap and shows it again` är **det som definierar enkeltrycket i
dag**: ett `click()` på `player_surface` växlar overlayn direkt, utan att någon klocka behöver dras
fram. De två testerna är den skarpaste bevakningen av att 12.6 inte fördröjer enkeltrycket.

---

## 4. `seekTo()` och Media3: position, seekbarhet, gränser

Vägen är `PlayerScreen → PlaybackController → PlaybackEngine → ExoPlayer`:

```kotlin
// PlaybackController.kt
fun seekTo(positionMs: Long): Boolean {
    if (closed || liveStream) return false
    val duration = engine.durationMs
    if (duration <= 0) return false
    val lastAllowed = (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L)   // SEEK_END_GUARD_MS = 1_000
    engine.seekTo(positionMs.coerceIn(0L, lastAllowed))
    return true
}
```

```kotlin
// ExoPlaybackEngine.kt
override fun seekTo(positionMs: Long) {
    if (released) return
    player.seekTo(positionMs)
    if (hasBeenReady && !timeoutReported) armWatchdog(PlaybackWatchdog.Phase.STALL)
}
```

Fakta som styr 12.6:

1. **Seekbarhet frågas aldrig.** Det finns ingen `isCurrentMediaItemSeekable`, ingen
   `availableCommands.contains(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)` och ingen `SeekParameters` i
   `ExoPlaybackEngine` (grep ger noll träffar). Seekbarhet approximeras med `!isLive && duration > 0`.
2. **Gränser:** `coerceIn(0, duration − 1 000)`. Noll är golvet, och filmen kan inte köras i mål av
   en sökning – reglaget till slutet hamnar 1 s före `ENDED`. `PlayerSeekTest`
   (`a step close to the end stops one second before it`) vaktar detta.
3. **Slutet är inte ofarligt ändå:** `durationMs` måste vara känd för att `seekTo` ska göra något alls;
   `seekBy` (knapparna) har **ingen** sådan kontroll – den klämmer bara mot 0 och mot duration när den
   är känd. Se punkt 5.
4. **Efter sökning:** watchdogen armar STALL (en sökning in i obuffrat material buffrar legitimt), och
   `PlayerSeekPositionTest` visar att retry/formatsbyte/återanslutning återupptar på den sökta
   positionen samt att sökningen är det som sparas vid stängning.
5. **Efter `ENDED`:** sedan fas 12.4 går en film som spelat klart tillbaka till biblioteket
   (`PlayerEndOfPlaybackTest`, 9 tester). En sökning som råkar träffa slutet skulle alltså stänga
   spelaren – ett skäl att behålla `SEEK_END_GUARD_MS` som sista spärr även för dubbeltryck.
6. **Fake-spelaren** (`FakePlaybackPlayer.kt`, `RecordingPlayer`) registrerar varje sökning i
   `seekPositions`, har `durationMs`, `moveTo(positionMs)` för att flytta rapporterad position och
   `finish()`. Den flyttar **inte** positionen av sig själv vid en sökning, vilket är precis varför en
   ackumulerande funktion måste räkna från ett eget basvärde och inte från `controller.positionMs`.
7. **Positionen pollas** bara medan kontrollerna är synliga (`LaunchedEffect(controller,
   controlsVisible)`, en gång i sekunden). `player`-positionen är därför upp till en sekund gammal i
   overlajn. Reglaget löser det med `pendingMs`; dubbeltrycket måste göra motsvarande.

---

## 5. `isLive`, catch-up och timeshift i uppspelningsmodellen

* **`isLive` är en `Boolean` på `PlaybackRequest`** (`data/playback/PlaybackRequest.kt:52`), satt till
  `true` bara av `PlaybackRequests.live(...)`. `PlaybackController.start()` kopierar den till
  `liveStream`, och det är den flaggan `seekTo` vägrar på.
* **Det finns ingen catch-up-modell.** `PlaybackRequests` har exakt tre byggare – `live`, `movie`,
  `episode` – och ingen av dem tar en tid, ett arkivfönster eller en `start`-parameter. `Channel`
  (`data/model/Playlist.kt:39-56`) har inget arkivfält.
* **Arkivmetadatan finns men används inte för uppspelning:** `EpgEntry.hasArchive`
  (`data/model/Content.kt:93`) fylls från Xtream-panelen (`XtreamParser.kt:412`, `has_archive`), men
  läses bara av EPG/guide-UI. Ingen spelarkod tittar på den.
* **En live-kanal med DVR-fönster kan rapportera en längd** – och då är `durationMs > 0` men
  `isLive` fortfarande `true`. `PlayerSeekPositionTest` låser att en sådan ström **inte** söks via
  `controller.seekTo` ("a live stream with a dvr window is never seeked through the controller").
* **Obefintlig, men viktig, inkonsekvens:** `seekingAllowed` gäller reglaget, men knapparna
  `btn_seek_back`/`btn_seek_forward` komponeras **alltid**, även på live, och de anropar
  `controller.seekBy(±SKIP_MS)`, som saknar både live- och duration-kontroll. `PlayerSeekTest` visar
  att de finns och är fokuserbara på live (fokuskedjan går play/pause → seek_back → seek_forward →
  channel_prev …). På live kan alltså ±10 s redan skicka en `seekTo` till ExoPlayer i dag. Det är
  befintligt beteende som fasen **inte** ska ändra, men det är ett skäl att dubbeltrycket inte får
  återanvända `seekBy`.

**För 12.6:** den ärliga minsta lösningen är att återanvända `seekingAllowed`. Då är dubbeltryck
automatiskt avstängt på live, och "live som faktiskt är sökbar" (catch-up/timeshift) blir en egen fas:
den kräver dels ett fält i `PlaybackRequest` (t.ex. `isSeekable`/`seekWindowMs`), dels en byggare för
catch-up-URL:er, dels att `PlaybackController.seekTo` slutar vägra på `liveStream` när fönstret är
känt. Inget av det hör till 12.6, och inget av det kan smygas in utan att röra `PlaybackController`.

---

## 6. Kan kontrollerna fånga dubbeltryck utan att störa enkeltryck, paus/play och overlayn?

Det här är fasens enda verkliga designfråga, och svaret beror på **var** detektorn sitter.

### Vad Compose gör

`detectTapGestures(onTap = …, onDoubleTap = …)` kan inte ge båda omedelbart: när `onDoubleTap` finns
väntar detektorn `viewConfiguration.doubleTapTimeoutMillis` (typiskt 300 ms) innan `onTap` får köras,
och om ett andra tryck kommer **uteblir** `onTap` helt. Det betyder:

* enkeltryck växlar overlayn ~300 ms senare än i dag,
* ett dubbeltryck växlar den inte alls.

Det är standardbeteendet i Android-spelare, men det ändrar enkeltryckets timing, och de två befintliga
mobiltesterna i `PlayerScreenTest` klickar och förväntar sig omedelbar effekt utan att dra fram
klockan. Risken är att de blir röda (eller måste ändras) – vilket kravet "enkeltryck fungerar som
tidigare" inte vill.

### Två genomförbara varianter

| | **B (rekommenderad): egen tryckloop, enkeltrycket orört** | **A: `onDoubleTap` i befintlig detektor** |
| --- | --- | --- |
| Enkeltryck | exakt som i dag (växlar på `up`, ingen väntan) | växlar efter ~300 ms |
| Dubbeltryck | seek + återkoppling; overlayn växlar **en** gång (första trycket) | seek + återkoppling; overlayn växlar inte alls |
| Befintliga tester | förblir gröna utan ändring | de två mobila enkeltryckstesterna påverkas |
| Kod | rotens `detectTapGestures { }` byts mot en liten `awaitEachGesture`-loop som behåller `toggleControls()` på första trycket och känner igen ett andra tryck inom fönstret | en rad: `onDoubleTap = { … }` |
| Ny risk | ett dubbeltryck växlar overlayn en gång (syns som att kontrollerna tänds/släcks) | fördröjt enkeltryck; testpåverkan |

**Rekommendation:** B. Den rör ingen befintlig timing, inga befintliga tester och ingen annan nod;
den lägger bara till igenkänning av ett andra tryck i samma gestägare. Overlayn växlar en gång per
dubbeltryck, vilket dessutom är önskvärt: kontrollerna tänds och söktiden syns i tidsraden.

### Paus/play

`btn_play_pause` är en egen nod **ovanpå** rotnoden. Ett tryck där konsumeras av knappen och når aldrig
gesten; två snabba tryck blir två `onClick` (paus + play). Det är ofarligt men onödigt, och det är
ännu ett skäl att bara aktivera gesten i videoområdet (rotnoden) och inte i kontrollraden. På samma
sätt skyddas `btn_seek_back`/`btn_seek_forward` (10 s), reglaget (egen tap/drag-detektor) och X.

### Spårpanelen och felpanelen

`seekingAllowed` är `false` när `settingsOpen` är sant, och felpanelen ligger överst. Gesten ska
tidigt returnera när `!seekingAllowed`; ingen ny logik behövs utöver det befintliga uttrycket.

---

## 7. Ackumuleringens livscykel: när sekvensen startar, byter riktning och nollställs

En sekvens = (sida, antal steg, basposition). Förslag:

| Händelse | Ska göra |
| --- | --- |
| Första dubbeltrycket | bas = aktuell position, riktning = sida, mål = bas ± 15 s, feedback "+15 sek" / "−15 sek" |
| Nytt dubbeltryck, **samma** sida inom fönstret | mål = bas ± 30 s, sedan ±45 s … (målet räknas alltid från **basen**, inte från den pollade positionen, så fem tryck ger exakt +75 s) |
| Nytt dubbeltryck, **annan** sida inom fönstret | riktningen byts; basen flyttas till det senaste målet och den nya riktningens steg börjar räknas (första steget i den nya riktningen är ±15 s från det senaste målet) |
| Uteblivet andra tryck / paus i sekvensen | eget fönster, **inte** `CONTROLS_HIDE_MS`: en konstant i storleksordningen 900–1 200 ms, mätt från föregående tryck. Därefter börjar nästa dubbeltryck en ny sekvens från aktuell position |
| Träffar början (0) eller slutet (duration − 1 s) | kläm; antingen visa den faktiskt utförda deltat eller sluta ackumulera. Enklast: kläm målet och visa den **utförda** deltan, så "+75 sek" aldrig påstås när bara +12 sek kunde göras |
| Byte av kanal (zap) | `PlaybackRequest` ändras → `LaunchedEffect(request)` (`PlayerScreen.kt`) nollställer redan position, duration, panel, förhandsvisning och startar strömmen → sekvensen ska nollställas där |
| Ny uppspelning (ny film/avsnitt) | samma `LaunchedEffect(request)`; `PlayerScreen` komponeras om per session i båda shellen |
| Spårpanelen öppnas / fel uppstår | `seekingAllowed` blir `false`; sekvensen ska nollställas (annars kan en gammal bas användas när panelen stängs) |
| Paus/play | ingen återställning – positionen står still, sekvensen kan fortsätta om nästa dubbeltryck kommer inom fönstret |
| Bakgrund/framgrund, recreation | `PlayerScreen` lämnar kompositionen; `remember`-state försvinner. Ingen extra hantering |
| Stängning | `closePlayer()`; ingen återställning behövs |

Reglagets `pendingMs` är förebilden: stega från ett eget mål, nollställ när reglaget lämnas. Samma
mönster, en annan yta.

---

## 8. Återkoppling utan att skymma kontroller eller undertext

Upptaget idag: topp-start (titel), topp-slut (X), botten-center (undertext från `PlayerView`, och
kontrollraden med `CONTROL_BAR_CLEARANCE` = 124 dp), botten-slut (buffrande pill), botten-start 96 dp
(statusnotis), center-slut (spårpanelen).

**Lediga ytor:** center-vänster och center-höger – dvs. exakt där tummen dubbeltrycker. Förslag:
en pill med ikon (⏪/⏩) och text, placerad i den tryckta sidans tredjedel, vertikalt centrerad,
`padding(horizontal = 32.dp)` in från kanten, `testTag("seek_feedback")`, samma `Glass`/`GlassEdge`/
`Radius.pill` som de andra pillerna så den känns som en del av spelaren.

* **Inte** i botten: där ligger undertexten (Media3 ritar den själv) och kontrollraden.
* **Inte** i topp: titel och X.
* **Inte** i mitten: titelblocket kan växa med långa namn.
* Text: `+45 sek` / `−30 sek` (samma U+2212 som `player_seek_back` = "−10 s" använder idag, så
  minustecknet blir konsekvent). Två nya strängar med `%1$d`, en i `values/` och en i `values-sv/`.
* Synlighet: egen state med egen tidsgräns (~700–900 ms) och `animateFloatAsState`/`AnimatedVisibility`;
  den ska **inte** vara en del av `OverlayAlpha(visible = controlsVisible)`, eftersom den måste synas
  även när kontrollerna är dolda – men den får inte heller förlänga overlayns autohide.
* Tillgänglighet: en ren `Text` i en `Box` (som statusmeddelandet i dag). Ingen `liveRegion` behövs i
  den här fasen; den tillgängliga vägen till att söka är fortfarande reglaget och ±10 s-knapparna.

---

## 9. Risker för att en touch även aktiverar befintlig klickhantering

| Risk | Bedömning | Åtgärd |
| --- | --- | --- |
| En touch på en knapp når även rotens gest | Låg – knappen är ett barn och konsumerar trycket; rotens detektor ser det inte | ingen |
| Dubbeltryck på play/pause blir paus+play | Låg men verklig | gesten lever bara på rotnoden, aldrig på knapparna; inget att göra |
| Gesten råkar söka när användaren drar på reglaget | Ingen – reglaget har egen drag-/tap-detektor och konsumerar sina händelser | – |
| Gesten söker medan spårpanelen är öppen | Medel om `seekingAllowed` inte återanvänds | använd `seekingAllowed` (punkt 5) |
| Enkeltryck fördröjs eller uteblir | **Högst** – det är hela risken i variant A | välj variant B (punkt 6), behåll dagens `toggleControls()` på första trycket |
| En dubbeltryckning växlar overlayn en gång | Låg/kosmetisk, förväntat i variant B | dokumenteras; kontrollerna tänds och visar söktiden |
| `player_surface` är rotnoden och dess `testTag` används av befintliga tester | Låg – taggen sitter kvar; bara gestens kropp ändras | inga teständringar krävs |
| Två sökningar skickas för ett dubbeltryck (en per tryck) | Medel – skulle ge +15 och +15 i två steg, inte +30 | sök bara på det **igenkända** dubbeltrycket, aldrig på det första trycket |
| Ackumulering baserad på pollad position driver | Medel | eget basvärde + eget mål (punkt 7) |
| TalkBack/Switch Access äter gesten | Låg i den här fasen – samma sak gäller redan för enkeltrycket | dokumenteras; reglaget är den tillgängliga vägen |
| Återkopplingen skymmer undertext eller kontrollrad | Medel | center-vänster/höger (punkt 8) |

---

## 10. Att funktionen aldrig aktiveras med TV-fjärr eller D-pad

Fyra oberoende skydd, varav de tre första redan finns:

1. **Gestgrinden:** `if (!touchFirst) return@pointerInput` (`PlayerScreen.kt:332`). `touchFirst` är
   `true` bara från `NorthStreamMobileApp.kt:172`; TV-shellet skickar aldrig parametern (standard
   `false`).
2. **Enhetsgrinden:** `deviceForm()` (`ui/DeviceForm.kt:18-24`) returnerar `TELEVISION` för
   `UI_MODE_TYPE_TELEVISION`, `FEATURE_LEANBACK` eller `FEATURE_TELEVISION`. `PlayerScreen` räknar
   redan ut `isTelevision`; en extra kontroll (`!isTelevision`) kan läggas i samma uttryck som
   `seekingAllowed` utan att påverka något annat.
3. **Händelsetypen:** en fjärrkontroll eller D-pad producerar `KeyEvent`; `pointerInput` tar bara
   `PointerEvent`. Ingen key-väg leder till gesten, och ingen gestväg leder till key-hanteringen.
4. **Testgrind:** nya tester ska köra både mobil (`touchFirst = true`) och TV (`touchFirst = false`)
   och bevisa att TV ger noll sökningar och ingen återkopplingsnod vid `doubleClick` på ytan, samt att
   `PlayerSeekTest` (17 tester) förblir grönt orört.

---

## 11. Föreslagen testplan

Alla tester nedan är **nya** filer; inga befintliga testfiler ändras. Den rena logiken testas utan
Compose (deterministiskt, ingen klocka), gesten testas i Robolectric mot de riktiga shell-/spelarkomponenterna
med `RecordingPlayer` (`FakePlaybackPlayer.kt`), precis som `PlayerSeekTest`/`PlayerSeekTouchTest` gör.

### 11.1 Ren ackumulering (`DoubleTapSeekAccumulatorTest`, ~11 tester, ingen UI)

| # | Test | Förväntan |
| --- | --- | --- |
| 1 | ett dubbeltryck till vänster | −15 000 ms |
| 2 | ett dubbeltryck till höger | +15 000 ms |
| 3 | fem dubbeltryck till höger | +75 000 ms (sista målet), mellanliggande 15/30/45/60 |
| 4 | byte av riktning | nya riktningens första steg är ±15 000 från föregående mål |
| 5 | riktningsbyte tillbaka | ackumuleringen börjar om på den sidan, inte på den gamla summan |
| 6 | korrekt summering av 15-sekunderssteg | varje steg är exakt 15 000, ingen drift |
| 7 | gräns vid början | mål 0, utförd delta rapporteras (t.ex. −4 000 när basen är 4 000) |
| 8 | gräns vid slutet | mål ≤ duration − 1 000, aldrig förbi slutet |
| 9 | timeout/utebliven andra tryckning | efter fönstret startar nästa tryck en ny sekvens från aktuell position |
| 10 | ny uppspelning/`reset()` | sekvensen är tom och nästa tryck ger ±15 000 |
| 11 | okänd duration (0) | inget mål alls (samma regel som `seekingAllowed`) |

### 11.2 Gesten i spelaren (`PlayerDoubleTapSeekTest`, mobilqualifiers, ~9 tester)

| # | Test | Förväntan |
| --- | --- | --- |
| 12 | dubbeltryck vänster/höger | `player.seekPositions` = [bas − 15 000] / [bas + 15 000]; två tryck, **en** sökning |
| 13 | upprepade dubbeltryck åt samma håll | efter fem: sista sökningen = bas + 75 000, fem sökningar |
| 14 | byte av riktning | sista sökningen = föregående mål − 15 000 |
| 15 | gräns vid början | sökningen är 0 och aldrig negativ |
| 16 | gräns vid slutet | sökningen ≤ duration − 1 000; `player.isEnded` är falskt; `backCount` är 0 (filmen stängs inte) |
| 17 | ny uppspelning återställer | `setContent` med ny `PlaybackRequest` → nästa dubbeltryck ger ±15 000 från den nya basen |
| 18 | timeout/utebliven andra tryckning | en enkel `down/up` följd av väntan över fönstret söker **inget** och växlar overlayn som förut |
| 19 | enkeltryck fungerar som tidigare | ett `click()` växlar overlayn **utan** att klockan dras fram (samma assertion som `PlayerScreenTest` i dag) |
| 20 | paus/play fungerar som tidigare | ett tryck på `btn_play_pause` pausar; ett dubbeltryck på knappen söker **inget** |
| 21 | live utan seekbarhet ignorerar dubbeltryck | `PlaybackRequests.live(...)`, duration 0 → inga sökningar, ingen återkopplingsnod |
| 22 | live med DVR-längd ignorerar dubbeltryck | live med `durationMs > 0` → fortfarande inga sökningar (samma regel som `PlayerSeekPositionTest` låser) |
| 23 | sökbar catch-up/timeshift | **kan inte testas förrän modellen finns** (punkt 5); testet skrivs i den fasen, inte nu |

### 11.3 Oförändrat (`PlayerSeekTest`, `PlayerSeekTouchTest`, `PlayerScreenTest` – orörda)

| # | Kontroll | Hur |
| --- | --- | --- |
| 24 | TV/D-pad och seek rail oförändrade | `PlayerSeekTest` (17) körs oförändrad: 30 s per piltryck, fokuskedja, `BACK`, gräns vid slutet, live utan reglage |
| 25 | touch-reglaget oförändrat | `PlayerSeekTouchTest` (5) oförändrad |
| 26 | ingen dubbeltrycksfunktion på TV | nytt test: `touchFirst = false` + `doubleClick` på `player_surface` → inga sökningar, ingen `seek_feedback`; fokuskedjan fungerar som förut |
| 27 | controller/engine oförändrade | `PlayerSeekPositionTest` (6) oförändrad |

**Teknik för gesttesterna:** `performTouchInput` med explicita `down()`/`up()`-par och
`advanceEventTime(...)` mellan dem (i stället för `doubleClick`, som inte ger kontroll över fönstret),
och `compose.mainClock.advanceTimeBy(...)` för återkopplingens livslängd. Baspositionen sätts med
`player.moveTo(...)` + `readDuration()`, exakt som `PlayerSeekTest` gör i dag.

---

## 12. Minimalt implementeringsförslag

### 12.1 Berörda filer

| Fil | Ändring |
| --- | --- |
| `ui/player/SeekTapAccumulator.kt` | **ny**, ren Kotlin: `enum class SeekSide`, `class SeekTapAccumulator(stepMs = 15_000, windowMs ≈ 1_000)` med `fun tap(side, nowMs): Long` (ackumulerat mål) och `fun reset()`. Tiden skickas in som parameter – ingen klocka i klassen, därför helt deterministisk att testa |
| `ui/player/PlayerScreen.kt` | rotens `pointerInput`-block: `detectTapGestures { toggleControls() }` ersätts av en liten `awaitEachGesture`-loop som (a) behåller `toggleControls()` orörd på första trycket, (b) känner igen ett andra tryck inom fönstret på samma/andra sidan och då anropar `controller.seekTo(mål)` via `seekingAllowed`, (c) sätter återkopplingsstate. Plus: `val seekTaps = remember { SeekTapAccumulator() }`, `LaunchedEffect(request)` nollställer, `LaunchedEffect(settingsOpen)` nollställer, och en liten `SeekFeedback`-pill i center-vänster/höger med `testTag("seek_feedback")` |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | två nya strängar: `player_seek_feedback_forward` = `+%1$d s` / `+%1$d sek`, `player_seek_feedback_back` = `−%1$d s` / `−%1$d sek` (U+2212 som i `player_seek_back`) |
| `playback/PlaybackController.kt` | **valfritt, en rad:** `SEEK_END_GUARD_MS` blir `internal` i stället för `private`, så ackumulatorn klämmer med exakt samma marginal i stället för en kopia. Ingen beteendeändring; `seekTo` är orörd |
| `test/.../ui/DoubleTapSeekAccumulatorTest.kt` | **ny**, ~11 rena tester (11.1) |
| `test/.../ui/PlayerDoubleTapSeekTest.kt` | **ny**, ~9–10 gesttester (11.2) + TV-grinden (26) |

**Rörs inte:** `PlayerSeekRail.kt`, `SEEK_STEP_MS`, `SKIP_MS`, `CONTROLS_HIDE_MS`,
`PlayerControls`, fokuskedjan, `CloseButton`, `BackHandler`, `PlayerMenus.kt`, `Media3PlayerScreen.kt`,
`PlaybackEngine`-interfacet, `ExoPlaybackEngine`, alla befintliga testfiler.

### 12.2 Steg

1. Skriv `SeekTapAccumulator` + dess rena tester först (grönt utan UI).
2. Byt gestens kropp i `PlayerScreen` mot tryckloopen; håll `toggleControls()` på första trycket
   (variant B) så att dagens enkeltryck och dagens tester är orörda.
3. Koppla sökningen till `controller.seekTo(target)` – **inte** `seekBy` – så att live, okänd längd,
   spårpanel och 1-sekundersmarginalen vid slutet gäller automatiskt. Bas + mål hålls lokalt.
4. Lägg återkopplingen som en egen pill utanför `OverlayAlpha`, center-vänster/höger, med egen
   tidsgräns.
5. Nollställ i `LaunchedEffect(request)` och när `settingsOpen` blir sant.
6. Kör de nya testerna, sedan `PlayerSeekTest`, `PlayerSeekTouchTest`, `PlayerSeekPositionTest`,
   `PlayerScreenTest`, `PlayerEndOfPlaybackTest` och till sist hela sviten.

### 12.3 Vad som medvetet **inte** görs

* Ingen ändring av seek railen, dess 30-sekunderssteg, `pendingMs` eller dess tap/drag-detektorer.
* Ingen ändring av `CONTROLS_HIDE_MS` eller av overlayns autohide; dubbeltrycksfönstret är en egen
  konstant.
* Ingen ändring av ±10 s-knapparna – inklusive deras befintliga, inkonsekventa beteende på live.
* Ingen catch-up/timeshift-modell, ingen `isSeekable` i `PlaybackRequest`, ingen ändring av
  `PlaybackController.seekTo`.
* Ingen dubbeltrycksfunktion på TV och ingen ny fokusnod.

---

## 13. Samlade risker

| Risk | Allvar | Kommentar |
| --- | --- | --- |
| Enkeltryckets timing förändras | **hög** om variant A väljs | variant B behåller exakt dagens beteende; A fördröjer växlingen ~300 ms och påverkar två befintliga tester |
| Ett dubbeltryck växlar overlayn en gång | låg | följd av variant B; kontrollerna tänds och visar söktiden |
| Live med catch-up kan inte stödjas förrän modellen finns | medel som omfattning | `isLive` är en boolean och `PlaybackController.seekTo` vägrar live; kräver eget fält + byggare + kontrollerändring i en senare fas |
| ±10 s-knapparna söker redan på live | låg (befintligt) | dokumenterat; dubbeltrycket får inte återanvända `seekBy` |
| `SEEK_END_GUARD_MS` dupliceras | låg | lös med `private` → `internal` (en rad, ingen beteendeändring) |
| Ackumulering från pollad position | medel | eget basvärde + eget mål; samma lärdom som reglagets `pendingMs` |
| Undertext/kontrollrad skyms av återkopplingen | medel | center-vänster/höger, aldrig botten |
| TalkBack/Switch Access | låg | gesten är osynlig för tillgänglighetslagret; reglaget förblir den tillgängliga vägen |
| Gesten utlöses av en touch på en kontroll | låg | barnet konsumerar; verifieras av test 20 |
| Ingen enhetsverifiering | medel som verifieringsskuld | känslig gest (15/30/75 s, fönster, zonbredd) bör ses på en riktig telefon |

---

## 14. Begränsningar

1. **Inga tester har körts** och ingen produktions- eller testkod är ändrad. Inventeringen bygger på
   läsning av `PlayerScreen.kt`, `Media3PlayerScreen.kt`, `PlayerSeekRail.kt`, `PlayerController.kt`,
   `PlaybackEngine.kt`, `PlaybackState.kt`, `PlaybackRequest.kt`, `ExoPlaybackEngine.kt` (seak- och
   resume-vägarna), `DeviceForm.kt`, manifestet, båda shellen samt `PlayerSeekTest`,
   `PlayerSeekTouchTest`, `PlayerSeekPositionTest`, `PlayerScreenTest`, `PlayerEndOfPlaybackTest` och
   `FakePlaybackPlayer.kt`.
2. **Ingen emulator eller enhet.** Gesten är den mest enhetskänsliga funktionen hittills (fönster,
   zonbredd, dubbeltryck vs. enkeltryck); Robolectric kan bevisa logiken och sökningarna, men inte
   känslan i tummen.
3. **"PlayerSeekPositionTest"** finns, men i `test/.../playback/` (inte i `ui/`), och driver
   `PlaybackController`/`ExoPlaybackEngine` direkt utan UI – den beskrevs därför i punkt 3 och 4, inte
   som en gest.
4. **Catch-up/timeshift** kan inte inventeras djupare än till "modellen finns inte": `hasArchive` är
   EPG-metadata, `Channel` saknar arkivfält och `PlaybackRequests` har ingen byggare för en
   arkiv-URL. Vad panelen faktiskt erbjuder (`tv_archive`, `tv_archive_duration`) parsas inte alls i
   dag.

Ingen APK, ingen release, ingen versionshöjning, ingen commit och ingen push. Inventeringen stannar
här och inväntar granskning.
