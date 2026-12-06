# Fas 10.5 – EPG-giltighet och automatisk guideuppdatering

Implementering av den minsta säkra lösningen från
[`docs/phase-10.4-epg-inventory.md`](phase-10.4-epg-inventory.md). Ingen commit, ingen push; HEAD är
fortfarande `2914281`.

## 1. Vad som ändrades

En produktionsfil ändrades, plus två nya testfiler. Ingen annan produktionsfil och ingen befintlig test rördes.

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/LibraryViewModel.kt` | klocka, fönsterbokföring, giltighetsregel, force vid utgång, bibehållen `Ready` under laddning, kanalskydd i `loadEpg` |
| `app/src/test/java/com/northstream/tv/ui/library/GuideRefreshTest.kt` | ny, 15 tester på ViewModel-nivå |
| `app/src/test/java/com/northstream/tv/ui/GuideRefreshUiTest.kt` | ny, 2 tester (fokus/scroll och uppspelning) |

Det fanns inget tekniskt hinder för att hålla sig till `LibraryViewModel`: regeln är en ren funktion i
samma fil, och UI:t behövde inte ändras eftersom `GuidePane` redan nycklar sin vy på fönstrets start
och `LivePane` läser samma `guide`-flöde.

## 2. Regeln

```kotlin
internal fun guideNeedsRefresh(window: GuideWindow?, loadedAtMillis: Long, nowMillis: Long): Boolean {
    if (window == null) return true
    if (nowMillis >= window.endMillis - GUIDE_REFRESH_MARGIN_MS) return true   // 30 minuter kvar
    return nowMillis - loadedAtMillis >= GUIDE_MAX_AGE_MS                      // 6 timmar gammal
}
```

- **Giltigt fönster:** ingen omladdning. Guiden behålls så länge dess fönster täcker "nu" med mer än
  30 minuter kvar **och** den hämtades för mindre än 6 timmar sedan.
- **Utgånget fönster** (mindre än 30 minuter kvar av de 24 timmarna): ny laddning.
- **Äldre än 6 timmar** även om fönstret räcker: ny laddning. Det håller en TV som står på färsk hela
  dygnet utan att guiden blir ett pollingobjekt; 6 timmar är valt för att en session sällan är längre
  och för att det ligger långt utanför leverantörens tio-minuterscache.
- **Saknad data** (`window == null`, t.ex. första besök eller senast misslyckat svar): normal första
  laddning, utan force.
- **Klockan bakåt** (NTP-justering) kan bara göra guiden yngre: `now - loadedAt` blir negativ och
  fönstret ligger kvar i framtiden, så ingen hämtloop kan uppstå. Klockan framåt upptäcks av båda
  villkoren.

Gränsvärdena är inklusiva: exakt `endMillis - 30 min` och exakt 6 timmar ger omladdning, en
millisekund innan ger ingen. Båda testas.

## 3. Utlösning och force

Utlösaren är oförändrad: sektionseffekten i `LibraryScreen.kt:232-240` (och
`MobileLibraryScreen.kt:273-275`) anropar `loadGuide()` när Guide/Live/Sök öppnas. Ingen timer och
ingen bakgrundstjänst lades till — en utgången guide laddas alltså om när tittaren kommer tillbaka
till en guidesektion, vilket är precis vad fasen efterfrågar.

- Vid **utgånget fönster** anropas repositoryt med `force = true` (`LibraryViewModel.kt:198`), så
  `XtreamGuide`s tio-minuterscache (nycklad per profil, inte per fönster) inte kan returnera det
  gamla fönstret.
- Vid **6-timmarsregeln** krävs ingen force: sex timmar ligger långt utanför cachen, och ett
  icke-tvingat anrop kan då aldrig träffa ett gammalt svar. Det håller också leverantörscachen
  användbar för det fallet.
- Ett **misslyckat** svar (`GuideResult.Failed` eller undantag) bokförs inte som färskt: nästa besök
  försöker igen i stället för att vänta sex timmar.

## 4. Ingen tom `Loading` när guiden redan syns

`Loading` sätts bara när det inte finns ett `Ready` (`LibraryViewModel.kt:202`). Under en
utgångsbaserad omladdning ligger de gamla raderna kvar på skärmen tills det nya svaret är framme —
testat med ett spärrat repository: samma `Ready`-instans är kvar medan begäran pågår.

Dessutom finns **en** guidebegäran i taget (`guideLoading`, `LibraryViewModel.kt:78`). En andra
anropare — sektionsbyte, dubbeltryck på "Uppdatera", `refreshGuide()` mitt i en laddning — ansluter
till den pågående laddningen i stället för att starta en ny XMLTV-ström.

## 5. Kanalskydd i EPG-listan

`loadEpg` skriver bara tillbaka svaret om den valda kanalen fortfarande är densamma
(`LibraryViewModel.kt:277`):

```kotlin
if (_guideChannel.value?.id == channel.id) _epg.value = loaded
```

Ett långsamt svar för kanal A kan därmed inte längre ersätta det program som visas för kanal B. Det
var det enda verkliga gammalt-svar-vinner-fel som inventeringen hittade.

## 6. Fokus, scroll och uppspelning

- **Scroll/fokus:** `GuidePane` nycklar `viewportStartMillis`, `scrollPx` och `focusGranted` på
  `window.startMillis`. En omladdning som returnerar **samma** fönster (t.ex. 6-timmarsregeln inom
  samma halvtimme) lämnar därför scroll och fokus orörda; en utgångsbaserad omladdning flyttar
  fönstret och får då en kontrollerad ompositionering via `restoreTargetId`, som redan fanns. Ingen
  UI-kod ändrades. Testat: fokuserad cell behåller fokus över en "Uppdatera" med samma fönster.
- **Markerad kanal:** `_guideChannel` rörs aldrig av en guideomladdning, så valet i guidepanelen och
  EPG-listan består.
- **Uppspelning:** ingen ändring i spelarlogiken och ingen ny koppling. Testat: en guideomladdning
  med en pågående liveuppspelning ger varken ny `setMediaItem`, seek eller stop.

## 7. Tester

### Nya tester (17)

`GuideRefreshTest` (15, ViewModel med injicerad klocka och ett inspelande repository):

| Test | Vad den låser |
| --- | --- |
| `a fresh guide is not fetched again` | giltig guide kostar inget anrop |
| `an expired window is fetched again, with force` | utgång ⇒ exakt en ny laddning, `force = true`, nytt fönster |
| `a guide older than six hours is fetched again` | 6-timmarsregeln, utan force |
| `a missing guide is loaded on the first visit` | första laddningen, utan force |
| `returning to the guide after a long time refreshes it` | återkomst efter 20 h (samma väg som sektionseffekten) |
| `the refresh boundary is thirty minutes before the window ends` | gränsvärde 30 min, ±1 ms |
| `the six hour boundary is exact` | gränsvärde 6 h, ±1 ms |
| `a guide without a known window is always refreshed` | `window == null` |
| `a clock that moves backwards does not refetch` | klocka bakåt ger ingen hämtloop |
| `an expired guide stays on screen while it is fetched again` | ingen tom `Loading`, gammal data kvar |
| `two callers make one request` | en begäran i taget trots tre anrop (inkl. force) |
| `a partial guide keeps the channels that have data` | delvis EPG: 1 rad kvar, `channelsWithoutEpg = 1` |
| `a failed load is not remembered as fresh` | misslyckat svar försöks igen |
| `a stale channel epg cannot replace the newer selection` | kanal A:s sena svar ersätter inte B |
| `every workspace keeps its own guide freshness` | två profiler har var sin giltighet, ingen korssmitta |

`GuideRefreshUiTest` (2, Compose/Robolectric):

| Test | Vad den låser |
| --- | --- |
| `a refresh of the same window keeps the focused cell and the scroll position` | fokus och scroll över en "Uppdatera" med samma fönster (2 anrop) |
| `a guide refresh never touches playback` | liveuppspelning: en `setMediaItem`, inga seeks, ingen stop |

### Resultat

| Körning | Resultat |
| --- | --- |
| Riktade tester (`GuideRefreshTest`, `GuideRefreshUiTest`) | 17/17 gröna |
| **Hela sviten** (`--no-build-cache`, resultat raderade) | **656 tester, 90 klasser, 0 fel** (2m19s) |
| Motprov: gamla ovillkorliga `Ready`-vakten återinsatt | **6 av 15** `GuideRefreshTest` faller (utgånget fönster, 6 h, återkomst, bibehållen data, profilgiltighet, misslyckat svar försöks igen) |

639 tidigare + 17 nya = 656. Inga tidigare tester ändrades och inga instabila tester
observerades. Logg: `artifacts/qa/fas105/full-suite-green.log`.

## 8. APK

| | |
| --- | --- |
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | 18 145 303 B |
| SHA-256 | `19f3efc5d98b7aa9a66a6ebf7342b59d87a02a10cdc08ec8320abe001442080e` |
| versionCode / versionName | 5 / 2.0.0 |
| Signeringscertifikat (SHA-256) | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |
| Installerad | `emulator-5554` och `emulator-5558`, båda startade `com.northstream.tv/.MainActivity`, ingen krasch i crash-loggen |

## 9. Begränsningar

- Ingen enhetsreproduktion av B4 (kräver att klockan flyttas 18 timmar eller att appen står på i ett
  dygn). Beviset är de deterministiska testerna med injicerad klocka plus motprovet ovan; APK:n är
  installerad och startad men EPG-utgången är inte framkallad på enheten.
- Ingen mätning av XMLTV-svarets storlek, alltså ingen kostnadsbild för 6-timmarsregeln. Regeln är
  medvetet konservativ; den kan höjas utan att något annat påverkas.
- Två kvarstående punkter från inventeringen är avsiktligt **inte** åtgärdade eftersom de ligger
  utanför B4: guidecachen nycklas fortfarande bara på `source.id` (en anslutningsändring kan ge upp
  till tio minuter gammal guide — nu begränsat av att en utgången guide alltid hämtas med force), och
  M3U-profiler bygger fortfarande en `xmltv.php`-adress som i praktiken ger `Failed`/`Empty`.
- Guideuppdateringen sker vid återkomst till Guide/Live/Sök, inte medan tittaren sitter kvar i
  rutnätet. En guide som står öppen över fönstrets slut uppdateras alltså först vid nästa besök i en
  guidesektion — medvetet val för att inte flytta rutnätet under tittaren (fasens krav 9).
