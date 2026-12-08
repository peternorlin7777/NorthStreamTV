# Fas 12.4 – Inventering: återgång efter avslutad VOD-uppspelning

**Typ:** ren inventering. Ingen produktionskod, ingen testkod, ingen APK, inga versionsnummer, ingen
commit och ingen push. Endast den här filen har tillkommit. Timeoutfunktionen från fas 12.3 och
Live-TV:s beteende är orörda.

**Utförd:** 8 dec. 2026.

**Frågan:** vad händer i NorthStream TV när en film eller ett serieavsnitt spelar klart normalt, och
vad krävs för att appen automatiskt ska återgå till vyn tittaren kom ifrån – med meny, scroll, vald
kategori och fokus återställda?

**Svar i en rad:** appen gör i dag **ingenting** när en VOD-uppspelning tar slut. `STATE_ENDED` blir
`PlaybackStatus.ENDED`, positionen sparas och watchdogen avväpnas – spelarskärmen ligger kvar med
sista bildrutan tills tittaren själv trycker BACK eller X. Allt som behövs för en automatisk återgång
finns redan: en enda stängningsväg (`closePlayer()`), state-baserad navigation där skärmen under
spelaren aldrig lämnar kompositionen, en `playbackClosedToken` som redan i dag driver
fokusåterställningen efter BACK, och `FocusRestoreRequest` med nycklar per film/avsnitt. Den minimala
ändringen är **en effekt i `PlayerScreen.kt`** som anropar den befintliga stängningsvägen – ingen
navigation, ingen meny och ingen scroll behöver byggas.

---

## 1. Metod och avgränsning

Läst igenom och spårat: `playback/`, `playback/internal/`, `ui/player/`, `ui/NorthStreamApp.kt`,
`ui/mobile/NorthStreamMobileApp.kt`, `ui/library/` (LibraryScreen, CatalogPane, HomePane, LivePane,
SeriesDetailScreen, MovieDetailPane, SearchPane), `ui/mobile/MobileLibraryScreen.kt`,
`data/local/ContinueWatchingStore.kt`, `data/playback/PlaybackRequest.kt`, samt de befintliga
testen för spelaren och biblioteket.

Ingen emulator, ingen enhet och ingen riktig ström har använts. Alla iakttagelser är lästa ur koden;
inga tester har körts och inget har byggts. Det som kräver mätning är markerat som osäkerhet i
avsnitt 11.

---

## 2. Var `STATE_ENDED` hanteras

| Lager | Plats | Vad som händer |
| --- | --- | --- |
| Media3 | `Player.Listener.onPlaybackStateChanged` | `Player.STATE_ENDED` när spelaren nått slutet av mediat |
| Motor | `playback/internal/ExoPlaybackEngine.kt:238-241` | `mutableState.update { status = PlaybackStatus.ENDED }` + `watchdog.disarm()`. **Ingen** release, ingen navigering, ingen notis |
| Watchdog | `PlaybackWatchdog.kt` | Avväpnad. `ENDED` är aldrig en timeout (12.3-rapporten avsnitt 4) |
| Notis/låsskärm | `playback/internal/PlaybackNotification.kt:188` | `STATE_IDLE`/`STATE_ENDED` → "spelar inte" → notisen avslutas |
| Overlay | `ui/player/PlayerScreen.kt:273-277` | `LaunchedEffect(state.status)` → `controller.saveProgress(...)`. **Enda reaktionen på ENDED i hela UI:t** |
| Navigation | — | Ingenting. Ingen konsument av `PlaybackStatus.ENDED` finns utöver raden ovan |

`grep -rn "ENDED" app/src/main/java` ger exakt tre träffar utanför `when`-grenen i motorn:
enum-deklarationen (`PlaybackState.kt:9`), motorns statusuppdatering och sparraden i `PlayerScreen`.
Det finns alltså **ingen** återgång, ingen "nästa avsnitt"-logik och ingen kvittering i något shell.

**Vad tittaren ser i dag:** sista bildrutan står kvar, ljudet är tyst, overlayn tonar bort efter
`CONTROLS_HIDE_MS = 6_000` (`PlayerScreen.kt`). Enda vägen ut är BACK (BackHandler,
`PlayerScreen.kt:297-303`) eller X-knappen. På mobil ligger overlayn redan gömd (`touchFirst`), så
det ser ut som en frusen bild.

**Varför det är ofarligt att ändra:** ingen test, ingen komponent och ingen dokumenterad princip
bygger på att overlayn stannar efter `ENDED` – det finns ingen assertion om det i sviten.

---

## 3. Hur `PlayerScreen` och navigationen öppnas och stängs

### 3.1 Navigationen är state-baserad, inte NavHost

Det finns ingen `NavHost`, inga rutter och ingen `NavController` i projektet
(`grep -rn "NavHost\|composable(" app/src/main` → 0 träffar). Båda shellen håller en
`sealed interface Screen`/`MobileScreen` och ett `PlaybackSession?` i `remember`:

```kotlin
// ui/NorthStreamApp.kt:45-58  (och ui/mobile/NorthStreamMobileApp.kt:44-56)
var screen by remember { mutableStateOf<Screen>(Screen.Sources) }
var playback by remember { mutableStateOf<PlaybackSession?>(null) }
var playbackClosedToken by remember { mutableIntStateOf(0) }

fun closePlayback() {
    playback = null
    playbackClosedToken++
}
```

Spelaren är ett **overlay ovanpå den aktuella skärmen**, inte en destination
(`NorthStreamApp.kt:146-178`, `NorthStreamMobileApp.kt:138-170`):

```kotlin
playback?.let { session ->
    Media3PlayerScreen(request = session.request, …, onBack = { closePlayback() })
}
```

Det är hela poängen med arkitekturen: skärmen under spelaren lämnar aldrig kompositionen, så
katalog, filter, detail-pane och scroll lever vidare när spelaren tas bort
(`NorthStreamApp.kt`-KDoc: "Keeping the underlying screen composed is what preserves catalog scroll,
filters and focus").

### 3.2 Öppning

| Väg | Plats | `lastPlaybackKey` (TV) |
| --- | --- | --- |
| Film från detail-pane | `LibraryScreen.kt:370` → `startPlayback(PlaybackRequests.movie(movie), movie.id)` | filmens id |
| Avsnitt från serie-detail | `LibraryScreen.kt:344` → `startPlayback(request, request.contentKey?.removePrefix("series_ep:"))` | avsnittets id |
| Kanal från Live-TV | `LibraryScreen.kt:176` `playChannel(...)` | kanalens id |
| Hem/Favoriter/Sök | `LibraryScreen.kt:393,531` → `startPlayback(request, null)` | `null` |
| M3U/demo (Browse) | `NorthStreamApp.kt:93-110` | – (endast live) |

`lastPlaybackKey` sätts i `startPlayback` (`LibraryScreen.kt:153`) och är den nyckel som
fokusåterställningen använder när spelaren stängs.

### 3.3 Stängning – en enda väg

```kotlin
// ui/player/PlayerScreen.kt:177-180
fun closePlayer() {
    controller.close(currentRequest.isLive, progressSink)
    onBack()
}
```

Används av **X-knappen** (`CloseButton(onClick = { closePlayer() })`), **systemets back-gest**
(`BackHandler { … else closePlayer() }`, `PlayerScreen.kt:297-303`) och **felpanelens "Tillbaka"**
(`btn_playback_back`). `controller.close` (`PlaybackController.kt:191-198`) sparar position, sätter
`closed = true` och release:ar motorn **exakt en gång**. `DisposableEffect(controller)` i
`PlayerScreen.kt:196-198` anropar `controller.dispose(...)` när kompositionen lämnas; den är guardad
av samma `closed`-flagga, så en stängning följd av dispose ger aldrig dubbel release.

`Media3PlayerScreen` (`ui/player/Media3PlayerScreen.kt:47-121`) bygger motor + controller + yta och
äger inget eget stängningsbeslut: den skickar bara `onBack` vidare från overlayn.

**Slutsats:** en automatisk återgång behöver inte röra navigationen. Den ska anropa `closePlayer()`
– samma väg som BACK – och då får man progress-sparning, release och fokusåterställning på köpet.

---

## 4. Hur appen sparar och återställer vy, scrollposition och fokus

### 4.1 Meny och innehållsvy

| Vad | Var det ägs | Livstid |
| --- | --- | --- |
| Aktiv sektion (TV) | `LibraryScreen.kt:95` `var section by remember(source.id)` | Överlever detail-pane och spelare; nollställs bara när profilen byts |
| Aktiv flik (mobil) | `MobileLibraryScreen.kt` `var tab by remember(source.id)` | Samma |
| Öppen detail (film/serie) | `LibraryScreen.kt:123-125` `openMovie` / `openSeries` / `seriesAutoplayEpisodeId` | **Stängs inte när spelaren öppnas** – tittaren kommer tillbaka till informationsvyn, inte till rutnätet |
| Kategorifilter, sökning, sortering | `LibraryScreen.kt:110-121` `liveFilter` / `movieFilter` / `seriesFilter` / `searchQuery` (`CatalogUiState`) | Överlever spelaren (det är därför de ligger i `LibraryScreen` och inte i paneerna) |
| Profilens vy-modell | `ProfileViewModelHost(current.source.workspaceKey())` | Överlever spelaren; kataloger laddas inte om |

Ingen av dessa är `rememberSaveable`: de överlever en spelare, en detail-pane och en sektionsväxling,
men **inte** en activity-recreation eller processdöd. Det är befintligt beteende och påverkas inte av
den här fasen.

### 4.2 Scrollposition

Scrollen sparas inte alls – den **behöver** inte sparas, eftersom paneerna aldrig lämnar
kompositionen medan spelaren är uppe. Varje pane äger sin egen `LazyListState` i `remember`:

| Pane | State |
| --- | --- |
| Film-/seriekatalog | `CatalogPane.kt:332` `rowState = rememberLazyListState()` (LazyRow med posters) |
| Hem | `HomePane.kt:177` `listState` + radens egen `rowState` (`:313`) |
| Live-TV | `LivePane.kt:221-222` `groupListState` + `gridState` |
| Säsong/avsnitt | `SeriesDetailScreen.kt:142` `episodeListState` |
| Sök | `SearchPane.kt:163` `resultsState` |

När spelaren tas bort ritas samma `LazyListState` igen med samma `firstVisibleItemIndex` – ingen
återställningskod behövs och ingen sådan finns.

### 4.3 Fokus

Fokusåterställningen är den enda delen som är explicit byggd, och den triggas redan av **spelarens
stängning**:

```kotlin
// ui/library/LibraryScreen.kt:253-259
LaunchedEffect(playbackClosedToken) {
    if (playbackClosedToken != closedTokenSeen) {
        closedTokenSeen = playbackClosedToken
        continueWatching = continueWatchingStore.resumable(source.id)
        restore = FocusRestoreRequest(lastPlaybackKey, restore.token + 1)
    }
}
```

`FocusRestoreRequest(key, token)` definieras i `ui/components/TvSurfaces.kt:64-67`; `token` räknas upp
varje gång så att samma nyckel kan fokuseras igen. Konsumenterna:

| Pane | Beteende | Rad |
| --- | --- | --- |
| Film-/seriekatalog | Scrollar railen till postern med `key` och fokuserar den | `CatalogPane.kt:348-356` |
| Seriens avsnittslista | Väljer rätt säsong, scrollar till avsnittet och fokuserar det; faller tillbaka på "Spela" | `SeriesDetailScreen.kt:155-172` |
| Hem | Hittar raden som innehåller kortet, annars senast fokuserade rad; fokuserar kortet eller index 0 | `HomePane.kt:185-210` |
| Sök | Fokuserar träffen med samma nyckel (väntar upp till 60 frames) | `SearchPane.kt:170-…` |
| Film-detail | Fokuserar **endast** "Spela" vid första kompositionen (`if (!focusGranted)`) | `MovieDetailPane.kt:86-89` |

På mobilen finns en parallell mekanism med `focusRestoreToken` + `focusRestoreKey` och en
`FocusRequester` per kort (`MobileCatalogScreen.kt:95-113`, `MobileHomeScreen.kt:80-91`,
`MobileSearchScreen.kt:113-149`). **Men** mobilens shell bumpar bara `playbackClosedToken`
(`MobileLibraryScreen.kt:213-219`) för att fräscha upp "Fortsätt titta" – den räknar **inte** upp
`focusRestoreToken` när spelaren stängs. På mobilen vilar återgången i stället på att detail-vyn
ligger kvar (`openMovie`/`openSeries`) och att dess egen fokusering gäller.

---

## 5. Skillnaden mellan normal avslutning, BACK och felavslut

| | Normal avslutning (`ENDED`) | Tittarens BACK / X | Fel (`START_TIMEOUT`, `STALLED`, nät, HTTP …) |
| --- | --- | --- | --- |
| Status i state | `ENDED` | ingen (spelaren tas bort) | `BUFFERING` + `failure != null` |
| Motor | lever, `playWhenReady` kvar, position = duration | `controller.close` → `release()` | lever – Retry ska kunna användas |
| Position sparas | ja (`PlayerScreen.kt:273-277`) med position = duration → posten **tas bort** ur "Fortsätt titta" (`ContinueWatchingStore.record`, `isFinished`) | ja, med aktuell position (partial) | ja, med aktuell position (partial) |
| Navigering | **ingen** | `closePlayback()` → `playback = null`, token++ | ingen, förrän tittaren trycker "Tillbaka" i panelen (som är `closePlayer()`) |
| Notis/låsskärm | notisen avslutas | sessionen release:as i `close()` | lever kvar (motorn lever) |
| Fokusåterställning | ingen (ingen stängning) | `playbackClosedToken` → `FocusRestoreRequest` | ingen (ingen stängning) |

Två saker följer av tabellen:

1. **`ENDED` är den enda av de tre som i dag inte leder någonstans.** Den är också den enda som
   saknar en användaravsikt – därför är det just den som ska ge en automatisk återgång.
2. **Fel får aldrig auto-stängas.** De sätter `BUFFERING` + `failure`, aldrig `ENDED`, så en grind på
   `status == ENDED` räcker; en grind på "inte spelar" vore farlig (den hade stängt felpanelen).

---

## 6. Filmer respektive serieavsnitt

| | Film | Avsnitt | Live |
| --- | --- | --- | --- |
| Request | `PlaybackRequests.movie(movie)` | `PlaybackRequests.episode(detail, episode)` | `PlaybackRequests.live(source, channel)` |
| `isLive` | `false` | `false` | `true` |
| `contentKey` | `vod:<movie.id>` | `series_ep:<episode.id>` | `live:…` (sparas inte) |
| Fokusnyckel vid start | filmens id (`LibraryScreen.kt:370`) | avsnittets id (`:344`) | kanalens id |
| Vy som ligger kvar under spelaren | `MovieDetailPane` | `SeriesDetailPane` | Live-pane/guide/sök |
| Fokusmål vid återkomst | "Spela"-knappen i panen (se risk 8.3) eller postern om panen stängts | avsnittsraden i rätt säsong (`SeriesDetailScreen.kt:155-172`) | kanalraden |
| Slutläge idag | overlay kvar | overlay kvar | overlay kvar (om strömmen tar slut) |

**Viktigt:** både film och avsnitt har `isLive = false`, så **en och samma regel** (`ENDED` +
`!isLive`) täcker båda. Ingen separat avsnittshantering behövs. Det finns ingen "nästa
avsnitt"-logik i koden (`grep -rni "next_episode\|nextEpisode\|auto_advance"` → 0 träffar);
`autoplayEpisodeId` i `SeriesDetailPane`/`MobileSeriesDetailScreen` betyder bara "öppna serien och
starta det sparade avsnittet från Fortsätt titta", inte "spela nästa".

**Live får inte påverkas.** En live-ström kan också rapportera `STATE_ENDED` (t.ex. ett HLS-flöde med
`#EXT-X-ENDLIST`, eller en kanal som stängs). Därför måste regeln uttryckligen hoppa över
`request.isLive`; annars skulle en kanal kunna kasta ut tittaren till menyn.

---

## 7. Befintligt stöd som kan återanvändas

| Behövs | Finns redan | Återanvänds genom |
| --- | --- | --- |
| En enda stängningsväg | `closePlayer()` (`PlayerScreen.kt:177-180`) | Anropas i stället för att bygga en ny "avsluta"-väg |
| Meny + innehållsvy | State-baserad navigation, skärmen under spelaren ligger kvar | Ingenting – den är redan kvar |
| Scroll | `LazyListState` i varje pane, aldrig avmonterad | Ingenting |
| Kategori/filter/sök/sortering | `CatalogUiState` i `LibraryScreen`/`MobileLibraryScreen` | Ingenting |
| Fokus på film/avsnitt | `lastPlaybackKey` + `playbackClosedToken` + `FocusRestoreRequest` | Räknas upp av samma `closePlayback()` som BACK använder |
| Progress/"Fortsätt titta" | `controller.close` → `saveProgress` → `ContinueWatchingStore.record` | Automatiskt i `closePlayer()` |
| Motor-release | `controller.close` (idempotent mot `dispose`) | Automatiskt i `closePlayer()` |
| Testharnesk | `PlayerScreenTest.render(...)` med `RecordingPlayer` + `onBack = { backCount++ }`; `RecordingPlayer.finish()` | Direkt återanvändbart för nya tester |

Det som **saknas** är bara själva triggern: att `ENDED` anropar `closePlayer()`.

---

## 8. Risker

### 8.1 Dubbel navigering och upprepade callbacks

| Risk | Analys | Åtgärd i förslaget |
| --- | --- | --- |
| Effekten körs två gånger (rekomposition innan overlayn hunnit bort) | `LaunchedEffect(state.status)` startar om varje gång nyckeln ändras; `state.status` står still på `ENDED` under en kort stund | En `endedHandled`-flagga per request (`remember(request)`) |
| Två `ENDED`-händelser (tittaren spolar tillbaka och filmen tar slut igen) | Efter första stängningen är motorn release:ad – det finns ingen spelare kvar som kan rapportera igen | Flaggan + `controller.closed` |
| `onBack` → `playbackClosedToken++` två gånger | `playback = null` är idempotent, men två `FocusRestoreRequest` i rad | Flaggan förhindrar det |
| Dubbel release | `controller.close` och `controller.dispose` delar `closed`-flagga | Ingen ändring behövs |

### 8.2 Att nästa uppspelning påverkas

| Risk | Analys |
| --- | --- |
| Posten blir kvar som "Fortsätt titta" | Nej: `saveProgress` vid `ENDED` skriver position = duration och `record` **tar bort** posten när `isFinished` (`ContinueWatchingStore.kt:83-89`) |
| Nästa uppspelning återupptas vid slutet och ger omedelbar `ENDED` i loop | Bara om posten ligger kvar. Den tas bort, och `resumable()` filtrerar bort färdiga poster – en post som skrevs vid 95 % och aldrig hann bli färdig återupptas korrekt och slutar sedan normalt |
| Motorn återanvänds av misstag | Nej: `closePlayer()` release:ar; nästa `playback = session` bygger en ny motor i `Media3PlayerScreen` |
| Låsskärm/notis ligger kvar | Nej: `controller.close` → `engine.release()` → sessionen release:as |

### 8.3 Beteende- och UX-risker

| Risk | Allvarlighet | Kommentar |
| --- | --- | --- |
| Live-ström som tar slut kastar ut tittaren | **Hög** om grinden glöms | Grind på `!request.isLive` är obligatorisk |
| Felpanelen stängs automatiskt | **Hög** om grinden är "inte spelar" | Grind på `status == ENDED` (och `failure == null`) |
| Stängning mitt i en pågående uppspelning | Låg | `ENDED` sätts bara vid mediets slut |
| Fördröjd stängning (t.ex. "spela nästa om 10 s") | Medel | En fördröjning måste avbrytas om status lämnar `ENDED` (seek bakåt startar om). Förslaget stänger **omedelbart** |
| Tittaren hinner inte se slutet | Låg | `ENDED` inträffar efter sista bildrutan; overlayn tonar ändå bort efter 6 s i dag |
| Fokus tappas när film-detail ligger kvar | **Medel** | `MovieDetailPane.kt:86-89` fokuserar bara vid första kompositionen (`focusGranted`), så en återkomst över en öppen film-detail kan lämna skärmen utan fokuserat element. Samma gäller redan i dag för BACK – inte en ny brist, men den blir vanligare när stängningen sker automatiskt |
| Mobilens rutnät får ingen fokusåterställning efter spelaren | Låg | `MobileLibraryScreen` bumpar inte `focusRestoreToken` vid spelarstängning (befintligt). Film-/serie-detail ligger dock kvar och äger fokus |
| Activity-recreation under `ENDED` | Låg | `playback`/`screen` är `remember`, inte `rememberSaveable`; efter recreation finns ingen spelare att stänga. Befintlig begränsning |

### 8.4 Vad som **inte** får ändras

* Timeoutfunktionen från 12.3: `armWatchdog`, `publishTimeout`, startbudgeten, `pauseStartClock`
  och `resumeStartClock` lämnas orörda. `ENDED` ska fortsätta vara "ingen timeout".
* Live-TV: zap, `liveChannels`/`liveIndex`, kanalnycklar och `onChannelPlay` rörs inte.
* `requestToken`, `hasBeenReady`, `timeoutReported` och `startExtensionUsed` rörs inte.

---

## 9. Minimalt implementeringsförslag

### 9.1 Ändringen (en fil, en effekt)

I `ui/player/PlayerScreen.kt`, där `ENDED` redan hanteras för progress-sparningen (`:273-277`),
utökas samma effekt. Live behåller exakt dagens beteende; VOD och avsnitt går genom den befintliga
stängningsvägen:

```kotlin
// Ett slut på en film eller ett avsnitt är ett normalt slut, inte en stängning tittaren gjorde:
// spelaren ska tillbaka till vyn den kom ifrån. Samma väg som X och BACK använder, så position,
// release och fokusåterställning blir de befintliga. Live tar aldrig den här vägen.
var endedHandled by remember(request) { mutableStateOf(false) }
LaunchedEffect(state.status, request) {
    if (state.status != PlaybackStatus.ENDED || endedHandled) return@LaunchedEffect
    endedHandled = true
    if (currentRequest.isLive) {
        // Live: oförändrat – bara positionen sparas, ingen navigering.
        controller.saveProgress(currentRequest.isLive, progressSink)
    } else {
        closePlayer()
    }
}
```

`closePlayer()` sparar position, release:ar motorn och anropar `onBack()` → shellens
`closePlayback()` → `playback = null` + `playbackClosedToken++` → `LibraryScreen` publicerar
`FocusRestoreRequest(lastPlaybackKey, token + 1)`.

**Omfattning:** ~8 rader i en fil. Ingen ändring i `NorthStreamApp`, `NorthStreamMobileApp`,
`LibraryScreen`, `MobileLibraryScreen`, `PlaybackController`, motorn eller `PlaybackState`.

### 9.2 Varför just där

* `PlayerScreen` är den enda plats som redan vet att `ENDED` betyder "klart" (den sparar där).
* `closePlayer` är den dokumenterade enda stängningsvägen; att bygga en andra väg skulle kräva
  dubbelt release-skydd och dubbla fokusvägar.
* Båda shellen får beteendet gratis, för de delar `PlayerScreen` via `Media3PlayerScreen`.

### 9.3 Berörda filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt` | Den enda produktionsändringen: `endedHandled` + utökad `LaunchedEffect(state.status, request)` |
| `app/src/test/java/com/northstream/tv/ui/PlayerEndOfPlaybackTest.kt` | **Ny** testfil (avsnitt 10) |
| `docs/phase-12.4-inventory.md` | Den här filen |

Valfritt, **utanför** minimal ändring (rekommenderas som egen liten fas): låt `MovieDetailPane`
begära fokus igen när `focusRestore.token` ändras, så återkomsten över en öppen film-detail alltid
har ett fokuserat element.

---

## 10. Testplan

### 10.1 Nya tester (overlaynivå, samma harnesk som `PlayerScreenTest`)

Ny fil `app/src/test/java/com/northstream/tv/ui/PlayerEndOfPlaybackTest.kt`,
`@RunWith(RobolectricTestRunner::class) @Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")`,
`createAndroidComposeRule<ComponentActivity>()`, `RecordingPlayer` via `playerFactory`, `videoSurface = { }`.

| # | Test | Verifierar |
| --- | --- | --- |
| 1 | `a film that plays to the end returns to where it came from` | `movie`-request → `player.finish()` → `backCount == 1`, `player.releaseCalls == 1` |
| 2 | `an episode that plays to the end returns to its series` | `PlaybackRequests.episode(series, episode)` → `finish()` → `backCount == 1` |
| 3 | `a live stream that ends does not leave the player` | `live`-request → `finish()` → `backCount == 0`, overlayn finns kvar |
| 4 | `a finished film returns exactly once` | `finish()` två gånger + `compose.waitForIdle()` → `backCount == 1` |
| 5 | `a failed film is never closed by the end of playback` | `PlayerScreen` direkt med `ExoPlaybackEngine` + `PlaybackController` (små `PlaybackTimeouts`, fake scheduler) → `START_TIMEOUT`/`STALLED` → `backCount == 0`, felpanelen finns |
| 6 | `back after the end does not close twice` | `finish()` (auto-stängning) → `backCount == 1`; därefter en sen `ENDED`-leverans → fortfarande 1 |
| 7 | `the end of a film saves the position as finished` | `onProgress`-sinken får `(position >= duration - 60 s, duration)`; posten är borta ur `ContinueWatchingStore.resumable` |

### 10.2 Tester för återställningen (biblioteksnivå, utan motor)

Återgången i sig (meny, scroll, fokus) kan verifieras utan `ENDED`, eftersom den hänger på
`playbackClosedToken`. Samma mönster som `MovieDetailTest` rad 270-308:

| # | Test | Verifierar |
| --- | --- | --- |
| 8 | `closing a player restores the catalog, its filter and the poster` | Öppna Filmer → sätt sökfilter → öppna film → `token++` (motsvarar stängning) → samma filter ("1 av 2") och fokus på `movie_item_vod_501` |
| 9 | `closing an episode player focuses the episode it started from` | Öppna serie → spela avsnitt 3 → `token++` → rätt säsong vald, avsnittsraden fokuserad (`SeriesDetailScreen.kt:155-172`) |
| 10 | `closing a player leaves scroll and section untouched` | Scrolla railen, `token++`, samma `firstVisibleItemIndex` och samma sektion |

### 10.3 Vad som ska förbli grönt (oförändrat)

* `PlaybackWatchdogTest` (32 tester) – timeoutarna och startbudgeten från 12.3 får inte röras.
* `PlayerScreenTest`, `PlayerLifecycleTest`, `PlayerSeekTest`, `PlayerRetryPositionTest` – BACK/X-
  och felpanelflödena.
* `MovieDetailTest`, `SeriesFlowTest`, `MobileFocusRestoreTest`, `LibraryScreenTest` – detail- och
  fokusflöden.
* `ContinueWatchingStoreTest` – `record`/`resumable`-semantiken som auto-stängningen lutar sig mot.

### 10.4 Testbegränsning (ärlig)

Shellen (`NorthStreamApp`/`NorthStreamMobileApp`) skapar `Media3PlayerScreen` **utan**
`playerFactory`, så en `ENDED`-händelse kan inte drivas genom hela app-roten i Robolectric. Därför
testas triggern på overlaynivå (10.1) och återställningen separat på biblioteksnivå (10.2). Ett
shell-test skulle kräva att shellen får en injicerbar `playerFactory` – en produktionsändring som
**inte** ingår i det minimala förslaget. Verifiering på enhet/emulator rekommenderas som egen fas.

---

## 11. Kvarstående osäkerheter

1. **Ingen emulator-/enhetskörning.** Att en TV verkligen landar på samma poster/avsnitt efter en
   automatisk stängning är inte sett; det är läst ur fokusåterställningens kod och de befintliga
   testerna för BACK-vägen.
2. **Fokus över en öppen film-detail.** `MovieDetailPane` fokuserar bara vid första kompositionen
   (`focusGranted`), så efter en automatisk stängning kan fokus saknas. Verifieras bäst på enhet.
3. **Live som rapporterar `ENDED`.** Att en riktig live-kanal i praktiken gör det är inte observerat
   här; grinden `!isLive` gör frågan irrelevant för beteendet, men den bör testas (test 3).
4. **Mobilens rutnät.** Ingen fokusåterställning efter spelarstängning i mobil-skalet (befintligt);
   förslaget ändrar det inte.
5. **Overlayns sista sekund.** Om Media3 rapporterar `ENDED` innan sista bildrutan visats påverkar det
   inte navigeringen, men det kan upplevas som en hård klippning. En eventuell "slutkort"-vy är en
   separat produktfråga.

---

## 12. Bekräftelse

Ingen produktionskod och ingen testkod är ändrad, ingen APK är byggd, inga versionnummer,
`applicationId` eller signeringsinställningar är rörda och ingenting är committat eller pushat.
Timeoutfunktionen från fas 12.3 och Live-TV:s beteende är orörda. Endast den här filen har
tillkommit.
