# Fas 10.4 – inventering: EPG- och guideuppdatering (B4)

Strikt read-only. Inga produktionsfiler eller tester ändrade, ingen APK byggd, inga beroenden,
datamodeller eller lagringsformat rörda, ingen commit eller push. HEAD är `2914281`.

## 0. Nuläge

| Kontroll | Resultat |
| --- | --- |
| Hela sviten (`--no-build-cache`, resultat raderade) | **639 tester, 88 klasser, 0 fel** (2m27s) |
| Instabila tester | inga i denna körning (känd flake: `MobileFocusRestoreTest`, 1 gång i 10.0) |

## 1. Flödet från nätverk till guide-UI

| Steg | Kod |
| --- | --- |
| Utlösare (TV) | `LibraryScreen.kt:232-240`: `LaunchedEffect(section, viewModel) { if (section in GUIDE/LIVE/SEARCH) viewModel.live.collect { viewModel.loadGuide() } }` |
| Utlösare (mobil) | `MobileLibraryScreen.kt:273-275`: samma mönster för fliken Live |
| Manuell uppdatering | Endast guidens egen knapp: `LibraryScreen.kt:596` `onRefreshGuide = viewModel::refreshGuide` → `loadGuide(force = true)`. Live-vyn har ingen sådan knapp |
| ViewModel | `LibraryViewModel.loadGuide(force)` (`:163-190`): hämtar kanaler ur `_live`, sätter `_guide = Loading`, beräknar fönstret, anropar `repository.guide(...)` |
| Fönstret | `GuideWindow.around(now)` (`Guide.kt:50-63`): `now - 6 h` avrundat nedåt till halvtimme, längd 6 h + 18 h = 24 h |
| Repository | `CachedContentRepository.guide` (`:93-99`) → **ingen cache**, rakt vidare till `XtreamRepository.guide` (`:54-60`) → `XtreamApi.guide` (`:142-148`) → `XtreamGuide.guide` |
| Bulk-cache | `XtreamGuide` (`:34-118`): in-memory `LinkedHashMap` per **`source.id`**, TTL **10 min**, max 2 profiler. `force` kringgår TTL. Nyckeln innehåller **inte** fönstret |
| Nätverk | En `xmltv.php`-begäran (`XtreamUrls.xmltvUrl`), strömmas genom `XmltvParser.parse(input, windowStart, windowEnd, channelIds)` — bara `<programme>` inom fönstret och för kontots `epgChannelId`, tak 20 000 |
| Resultat | `GuideResult.Ready(channels, windowStart, windowEnd, truncated, channelsWithoutEpg)` / `Empty` / `Failed` |
| UI | `GuideSection` → `GuidePane` (`:116-300`) renderar rutnätet; `LiveSection` → `LivePane` använder `guide` för mini-EPG (`:160-161`); `SearchSection` använder den för kanalträffar |

Guiden **persistas inte**: ingen diskcache, ingen `CatalogCache`-sektion. Efter processdöd laddas den
om vid nästa besök; B4 gäller alltså långa sessioner — exakt TV-appens användningsmönster.

## 2. Rotorsak

**B4 bekräftas.** Två saker samverkar, och den första är den avgörande:

1. **`loadGuide` har ingen giltighetskontroll.** `LibraryViewModel.kt:168`:
   ```kotlin
   if (!force && (current is Loadable.Loading || current is Loadable.Ready)) return
   ```
   Ingen tidsstämpel, inget fönster, ingen `now`-jämförelse. Så fort guiden är `Ready` en gång under
   en profils livstid laddas den aldrig om — inte vid återkomst till Guide, inte när Live-vyn
   återöppnas, inte vid appen-i-bakgrunden-och-tillbaka, inte på timer. Enda vägen är guidens
   "Uppdatera"-knapp (som inte finns i Live-vyn).
2. **Fönstret är bundet till laddningstillfället.** `GuideWindow.around(now)` beräknas när laddningen
   sker och sparas i `GuideResult.Ready`. Efter 18 timmar ligger hela det sparade fönstret i det
   förflutna, medan UI:t jämför mot `now`: `GuideChannel.liveProgramme(now)` → null,
   `miniEpg(now)` → tom (`Guide.kt:65-84`), `LivePane.kt:695` `isLiveAt(now)` → false. Guiden öppnar
   på gårdagens datum (`GuidePane.kt:164` formaterar `windowStartMillis`).

Symtomen är alltså exakt de som 9.8 beskrev: ingen "pågår nu"/"nästa" i Live-listan, "Ingen
programinformation" per kanal, och ett rutnät som börjar i det förflutna — utan att något fel visas,
eftersom `Ready` fortfarande är `Ready`.

**Sekundär orsak (latent, inte B4):** `XtreamGuide`-cachen är nycklad på `source.id` men **inte på
fönstret**. En icke-tvingad omladdning inom 10 minuter returnerar den *tidigare* fönsterresultatet
(med gamla `windowStart/End`) i stället för att hämta det nya fönstret. Med en fönsterbaserad
utlösare (≥18 h) kan det aldrig inträffa, men en TTL-baserad omladdning skulle kunna träffa det.

## 3. När laddas guiden? (fråga 3)

| Händelse | Laddar guiden? |
| --- | --- |
| Profilstart | nej |
| Guide öppnas (TV) / Live-fliken (mobil) | **ja** — en gång, via `live`-collectorn |
| Återkomst till Guide/Live/Search | **ja, men** `loadGuide` returnerar direkt eftersom `Ready` finns |
| Live-katalogen laddas om (Hämta nu, retry, intervall) | collectorn får en ny emission → `loadGuide()` → returnerar direkt |
| Appen i bakgrunden och tillbaka | nej (ingen livscykelhook för guiden; `PlayerScreen` har en, men bara för uppspelning) |
| Klockan passerar fönstrets slut | **nej** (ingen timer, ingen jämförelse) |
| "Uppdatera" i guiden | ja (`force = true`), endast i Guide-vyn |

## 4. Saknad, delvis och utgången data (fråga 4)

- **Saknad:** `GuideResult.Empty` → egen förklaring i guiden (`GuidePane`-statusrad) och per-kanal
  `epg` som reserv; Live-listan visar ingenting alls (ingen rad, ingen förklaring).
- **Delvis:** kanaler utan program filtreras bort ur `rows` (`XtreamGuide.kt:96-104`);
  `channelsWithoutEpg` och `truncated` bärs med i resultatet. Guiden blir alltså inte tom av att en
  kanal saknar data — men ingen UI-test kontrollerar räkningen.
- **Utgången:** ser ut som giltig. `Ready` + tomma mini-EPG:er + gammalt datum. Ingen notis, ingen
  omladdning, ingen möjlighet för användaren att förstå varför (utom att trycka Uppdatera i Guide).

## 5. Parallella laddningar (fråga 5)

- **Bulk-guide, en ViewModel:** `Loading|Ready`-vakten hindrar dubbletter för icke-tvingade anrop.
  `force` kringgår vakten → två snabba tryck på "Uppdatera" startar två `xmltv.php`-begäranden.
- **Flera skärmar/ViewModels:** sedan 10.1 finns exakt en arbetsyta per profil (nycklad på profil +
  anslutning), och TV- och mobilskelettet är ömsesidigt uteslutande. Ingen parallell guideladdning
  mellan skärmar kan uppstå.
- **Per kanal:** `selectGuideChannel` → `loadEpg` (`:215-231`) har **ingen** vakt alls.

## 6. Gamla svar som skriver över nyare (fråga 6)

| Väg | Kan ett äldre svar vinna? |
| --- | --- |
| Bulk-guide, två tvingade laddningar | **Ja** — sista *avslutade* anropet skriver `_guide`, oavsett vilket som startade först. Två svar från samma källa och samma fönster, så konsekvensen är liten (möjligen olika `windowStart` vid halvtimmesgräns) |
| Per kanal (`_epg`) | **Ja, och det är ett riktigt fel**: `loadEpg(channel)` sätter `_epg = Ready(EpgData(channel, …))` utan att kontrollera att `_guideChannel.value` fortfarande är samma kanal. Väljer tittaren kanal A och sedan B snabbt, kan A:s långsammare svar landa sist och visa A:s program under B |
| Kanalbyte av katalog (Live laddas om) | Nej — `_guide` behålls med flit; mini-EPG:n nycklas på kanal-id |

## 7. Cacheisolering per profil och källa (fråga 7)

- `XtreamGuide`-cachen nycklas på `source.id`, håller max 2 profiler (LRU) → inget läckage mellan
  profiler. `LibraryViewModel._guide` lever i profilens `ViewModelStore` och rensas när profilen
  lämnas (10.1) ✓.
- **Anslutningsbyte (10.1):** cachen nycklas inte på anslutningen. Efter att ha bytt serveradress i
  en profil återanvänds en guide hämtad från den *gamla* servern i upp till 10 minuter. Litet fönster,
  men samma klass av fel som 10.0/10.1.
- **M3U:** det finns bara en `ContentRepository` för innehåll (`AppContainer.kt:56-64` använder
  `XtreamRepository` även för M3U-profiler; `M3uPlaylistRepository` bygger bara spellistan). Därför
  byggs `xmltv.php`-adressen även för en M3U-profil, vilket i praktiken ger `Failed`/`Empty` snarare
  än fel data. Inget EPG-läckage mellan källor, men värt att känna till.
- Cachen är en `LinkedHashMap` utan lås; åtkomst sker från anropande coroutine. I dag alltid
  huvudtråden (ViewModel), men två samtidiga guideladdningar från olika dispatchers skulle kunna
  kollidera (teoretiskt).

## 8. Tid, tidszoner och sommartid (fråga 8)

- `XmltvTime.parse` (`XmltvParser.kt:189-210`) använder `SimpleDateFormat("yyyyMMddHHmmss Z")` med
  `isLenient = false`. Mönstret innehåller explicit offset, så `+0200` i dokumentet avgör tolkningen
  och resultatet blir en absolut tid — enhetens tidszon påverkar inte. Sommartid hanteras därmed av
  leverantörens egna offsetar.
- **Undantag:** XMLTV-tider *utan* offset träffar mönstren utan ` Z` och tolkas då i enhetens
  tidszon. Det är en rimlig gissning, men den kan bli en timme fel kring ett DST-byte om leverantören
  blandar former.
- `GuideWindow.around` räknar på absoluta millis och rundar till halvtimme → DST flyttar bara
  gränsen, aldrig längden.
- **Klockan bakåt** (NTP-justering): ett fönster som beräknats "i framtiden" kan ge tom guide tills
  tiden kommer ikapp. Ingen kod hanterar det; relevant om en framtida fix jämför `now` mot
  `windowEndMillis` (använd `>=` och klamp, se R4).

## 9. Påverkan på fokus, scroll och uppspelning (fråga 9)

`GuidePane` nycklar sin vy på fönstrets start:

| Tillstånd | Nyckel | Effekt av en omladdning |
| --- | --- | --- |
| `viewportStartMillis` (`:152`) | `remember(guideWindow?.startMillis)` | nollställs om fönstret flyttas |
| `scrollPx` (`:385`) | `remember(window.startMillis)` | hoppar till 0 vid nytt fönster |
| `focusGranted` (`:392`) | `remember(window.startMillis)` | fokus tilldelas om |
| `focusedCellId` (`:391`) | inget | behålls, men `restoreTargetId` (`:402-414`) filtrerar bort celler som inte finns i de nya raderna och faller tillbaka på "programmet som går nu på första raden" → `listState.scrollToItem(index)` |

Alltså: en omladdning **inom samma halvtimme** (samma `windowStart`) bevarar scroll och fokus; en
omladdning som flyttar fönstret **nollställer scrollen och flyttar fokus** till första radens
pågående program. Det är avgörande för hur en fix ska utlösas (helst när tittaren öppnar Guide, inte
medan hen sitter i rutnätet).

**Uppspelning:** guide- och katalogladdningar rör bara ViewModel-state. Spelaren ligger ovanpå i
`Media3PlayerScreen` med en egen motor (en per skärm) och anropas aldrig från guidekoden
(`prepare` sker bara i `LaunchedEffect(request)`). En guideuppdatering kan därför inte stoppa, seeka
eller starta om en pågående uppspelning. Ingen test täcker det, men det finns ingen koppling att
bryta.

## 10. Tester: nuläge och luckor

**Befintlig täckning**

- `GuideWindowTest` (6): fönstrets längd/history/prime time, panorering, mini-EPG (pågår/nästa,
  mellan program, kanal utan data, nyckling).
- `XtreamGuideTest` (7): xmltv-URL, mappning mot `epgChannelId`, **TTL + force med injicerad klocka**
  (`{ now }`, +11 min ⇒ ny begäran), tomt svar, HTTP-fel cachas inte, kanaler utan epg-id, saknade
  uppgifter.
- `LibraryFlowLifecycleTest`: "the guide is loaded once per visit, not on every catalog update"
  (assertar `guideCalls == 1` efter två `retryLive` och efter att ha lämnat/återvänt till Guide),
  kolektoravbrott vid profilbyte, "a slow guide load of the previous profile stays with that profile".
- UI-sviter med fejk-repository: `GuideGridTest`, `GuideFocusTest`, `LiveTelevisionTest`,
  `LiveRemoteTest`, `LibraryScreenTest`, `LibrarySectionFlowTest`, `HomeAndFavoritesTest`,
  `UnifiedSearchTest`.

**Luckor**

1. **Ingen test anropar `loadGuide`/`refreshGuide` direkt** (grep: noll träffar) → hela
   giltighetslogiken är otestad.
2. Ingen test för utgånget fönster eller återkomst efter lång tid (kräver injicerad klocka i VM:n).
3. Ingen test för två samtidiga/tvingade laddningar.
4. Ingen test för att ett äldre per-kanal-EPG-svar inte får skriva över det nyare valet.
5. Ingen test för att en guideuppdatering bevarar scroll/fokus (varken samma eller nytt fönster).
6. Ingen test för att en *oförändrad* guide inte tappar data vid omladdning (delvis EPG).
7. Ingen test för att guideuppdatering inte påverkar uppspelning.

## 11. Bedömning av de föreslagna testfallen

| Testfall | I dag | Kommentar |
| --- | --- | --- |
| Giltig cache ger ingen omladdning | **passerar** | indirekt via `LibraryFlowLifecycleTest`; blir först riktigt meningsfullt med injicerad klocka |
| Utgången cache leder till ny laddning | **faller** | rotorsaken; ingen sådan test finns |
| Saknad cache laddas normalt | passerar | `Loading` → hämtning |
| Delvis EPG-data töms inte | passerar på modellnivå | `rows` filtreras per kanal; ingen UI-assertion på `channelsWithoutEpg` |
| Två samtidiga begäranden ger inte dubbelt anrop | delvis | gäller icke-tvingade; `force` och per-kanal är oskyddade |
| Äldre svar skriver inte över nyare | **faller** (per kanal) | bulk-guiden är i praktiken ofarlig, `_epg` är inte |
| Profilbyte isolerar EPG | passerar | `LibraryFlowLifecycleTest` + cache per `source.id` |
| Återkomst till Guide efter lång tid uppdaterar | **faller** | samma rotorsak |
| Uppdatering bevarar fokus/scroll | delvis | bevaras bara om fönstret inte flyttas |
| EPG-uppdatering påverkar inte liveuppspelning | strukturellt sant | ingen koppling; ingen test |

## 12. Risker

| ID | Risk |
| --- | --- |
| R1 | En fix som laddar om *medan* guiden visas flyttar fönstret och nollställer scroll/fokus (§9) |
| R2 | En fix som sätter `Loading` vid omladdning tömmer guiden till en snurra mitt i tittandet |
| R3 | En TTL-baserad fix kan returnera `XtreamGuide`-cachens **gamla fönster** (cache key utan fönster) om den inte tvingar |
| R4 | Klockan bakåt → fönstret kan ligga i framtiden; jämförelser måste vara robusta (`>=`, klamp) |
| R5 | För aggressiv TTL (t.ex. 15 min) ger onödiga `xmltv.php`-anrop på en TV som står på — guiden är ett stort svar |
| R6 | `force`-knappen kan dubbelstarta; utan vakt två parallella XMLTV-strömmar |
| R7 | Per-kanal-racet (§6) kan visa fel kanals program — finns redan i dag, oberoende av B4 |
| R8 | En omladdning som misslyckas får inte ersätta en fungerande (men gammal) guide med ett fel; gammal data är bättre än ingen |

## 13. Rekommenderad minsta säkra implementation

Endast `LibraryViewModel` (plus en valfri liten vakt i `loadEpg`). Ingen UI-, format- eller
parserändring, ingen timer, ingen livscykelhook.

1. **Kom ihåg laddningen**, inte bara resultatet:
   ```kotlin
   private var guideWindow: GuideWindow? = null
   private var guideLoadedAtMillis = 0L
   private val clock: () -> Long = System::currentTimeMillis   // konstruktorparameter med default
   ```
2. **Giltighetsregel i `loadGuide`** i stället för den ovillkorliga `Ready`-vakten:
   ```kotlin
   if (!force && current is Loadable.Loading) return
   val loaded = current as? Loadable.Ready
   if (!force && loaded != null) {
       val window = guideWindow
       val now = clock()
       val expired = window == null || now >= window.endMillis - REFRESH_MARGIN_MS
       val old = now - guideLoadedAtMillis >= GUIDE_MAX_AGE_MS
       if (!expired && !old) return
   }
   ```
   med `REFRESH_MARGIN_MS = 30 min` (ladda om innan sista programrutan tar slut) och
   `GUIDE_MAX_AGE_MS = 6 h` (håller en TV-session färsk utan att guiden blir ett pollingobjekt).
3. **Behåll bilden under omladdningen:** sätt `Loadable.Loading` bara när det inte redan finns ett
   `Ready`. Då syns den gamla guiden tills den nya är framme (R2, R8).
4. **Tvinga vid utgång:** skicka `force = true` när omladdningen beror på utgång, så
   `XtreamGuide`-cachen inte kan returnera det gamla fönstret (R3). Alternativt nyckla cachen på
   `source.id + windowStartMillis` — större ingrepp.
5. **Utlösningen räcker som den är:** sektionseffekten anropar `loadGuide()` varje gång Guide/Live/Sök
   öppnas, så en utgången guide laddas om när tittaren kommer tillbaka. Ingen timer behövs (undviker
   R1 och R5). Om man vill ha det ännu enklare: jämför bara mot `window.endMillis` och hoppa över
   `GUIDE_MAX_AGE_MS`.
6. **Valfri liten tilläggsvakt (R7):** i `loadEpg`, ignorera svaret om `_guideChannel.value` inte
   längre är samma kanal (eller avbryt föregående jobb). Två rader, löser ett verkligt fel.
7. **Oförändrat:** fönsterstorlek (6 h/18 h), XMLTV-parsern, `GuideResult`, cachen, all UI.

## 14. Regressionstester som krävs

Med injicerad klocka i `LibraryViewModel` (default `System::currentTimeMillis`, så
produktionsfabriken är orörd):

| # | Test | Assertion |
| --- | --- | --- |
| 1 | `a fresh guide is not fetched again` | `loadGuide()` två gånger inom giltighetstiden ⇒ ett `guide`-anrop |
| 2 | `an expired window is loaded again` | klocka +19 h ⇒ andra anropet hämtar, nytt fönster i resultatet |
| 3 | `a guide older than the maximum age is loaded again` | klocka +7 h (fönstret kvar) ⇒ ny hämtning |
| 4 | `a missing guide is loaded on the first visit` | ett anrop, `Loading` → `Ready` |
| 5 | `a partial guide keeps the channels that have data` | 3 kanaler, 1 utan program ⇒ 2 rader kvar, `channelsWithoutEpg == 1` |
| 6 | `two loads do not both hit the network` | två `loadGuide()` utan force, andra under pågående ⇒ ett anrop |
| 7 | `a refresh while loading does not blank the guide` | `force` under pågående laddning ⇒ `_guide` är kvar `Ready` tills svaret kommer |
| 8 | `a stale channel epg cannot replace the newer selection` | välj A (gate), välj B, släpp A ⇒ `_epg` visar B |
| 9 | `switching profiles does not reuse the guide` | redan täckt av `LibraryFlowLifecycleTest`; utöka med två profiler med samma `id` men olika anslutning (10.1) om man vill |
| 10 | `returning to the guide after a long time refreshes it` | klocka +19 h, `loadGuide()` igen ⇒ ny hämtning |
| 11 | `a guide update keeps the scroll and focus within the same window` | `GuidePane` med samma `windowStart` och ny data ⇒ `scrollPx`/fokus oförändrade |
| 12 | `a guide update never touches playback` | guide-omladdning med en pågående `Media3PlayerScreen` ⇒ `RecordingPlayer` får inga nya `setMediaItem`/`seek` |

Test 2, 3, 10 och 8 är de som fångar B4 respektive det närliggande per-kanal-racet; 7 och 11 skyddar
UX-kraven; 6 och 12 skyddar mot regressioner i det som redan fungerar.

## 15. Begränsningar

- Allt är kodverifierat läsande. Ingen enhetsreproduktion (kräver att klockan flyttas 18 h eller att
  appen står på i ett dygn); ingen APK byggd.
- Ingen mätning av hur stort `xmltv.php`-svaret är i praktiken, alltså ingen kostnadsbild för en
  framtida TTL — därför rekommenderas en konservativ `GUIDE_MAX_AGE_MS`.
- Per-kanal-racet (R7) och anslutningsnycklingen av guidecachen (R3) konstateras men är inte
  reproducerade i test; de ligger utanför B4 och bör få egna faser om de prioriteras.
