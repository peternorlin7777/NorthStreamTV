# Filmkatalogen: minnessnål omarbetning

Datum: 2026-12-09. Utgångspunkt: HEAD `328a1a0` (branch `freebuff/4a15090805ccd3ef8c08d65d`).
Ingen commit, ingen push, ingen versionsändring och ingen release har gjorts.

## 1. Varför den gamla katalogen inte rymdes

Varje `Movie`-post bar handling (`plot`) och en färdig, autentiserad ström-URL
(`streamUrl`). Mätt i en JVM med samma storlek som boxens heap:

| Katalog | Heap | Resultat |
|---|---|---|
| 217 000, plot + URL | 192 MB | `OutOfMemoryError` efter 142 496 filmer |
| 217 000, plot + URL | 256 MB | `OutOfMemoryError` |
| 217 000, plot + URL | 400 MB | klart, 263 MB kvar i heapen |

Orsaken är att panelen skickar en lång handling per film; strängen behålls för alla
217 000 rader. Ström-URL:en kostade dessutom en unik sträng per rad (med användarnamn
och lösenord) och skrevs till cachen.

## 2. Ändrade filer

Produktionskod:

- `data/model/Content.kt` – `Movie` har ingen `plot` längre. `Catalog<T>` har `truncated`
  och `outOfMemory`. Ny `MoviePlot` (den enda uppgift som behövs från `get_vod_info`).
- `data/xtream/XtreamParser.kt` – `parseMovies`/`movie()` sätter varken handling eller
  URL. Ny `parseMovieCatalog(...)` med tak (`MAX_CATALOG_ITEMS = 250 000`), trunkerings-
  flagga och återhämtningsbar minnesfelssignal. Ny `parseMoviePlot(body)`.
- `data/xtream/XtreamApi.kt` – `movies()` returnerar tak/flaggor; ny
  `moviePlot(source, providerId)` mot `get_vod_info`.
- `data/ContentRepository.kt`, `data/xtream/XtreamRepository.kt` – `moviePlot` i
  gränssnittet (default `null`), delegeras i Xtream-implementationen.
- `data/CachedContentRepository.kt` – egen `movies()`-väg: skyddar fungerande cache vid
  minnesfel, skriver inte tom katalog. `encodeMovie`/`decodeMovie` i format 3 (12 kolumner).
- `data/local/CatalogCache.kt` – filmrader i format `3`, live/serier kvar i `2`.
  Trunkeringsflaggan sparas i filmfilens header (`#northstream\t3\t<fingerprint>\t<0|1>`).
- `data/playback/PlaybackRequest.kt` – `movie(source, movie)` bygger ström-URL:en från
  den sparade profilen + `providerId` + `containerExtension` vid uppspelning.
- `ui/library/LibraryState.kt`, `LibraryViewModel.kt`, `LibraryScreen.kt`,
  `MovieDetailPane.kt`, `CatalogPane.kt`,
  `ui/mobile/MobileLibraryScreen.kt`, `MobileMovieDetailScreen.kt`,
  `MobileCatalogScreen.kt` – handling laddas när filmen öppnas, utelämnas när den
  saknas, trunkeringsrad i både TV- och mobilkatalogen.
- `res/values/strings.xml`, `res/values-sv/strings.xml` – `catalog_truncated`.

Test:

- `data/MovieCatalogTests.kt` (ny, 11 tester), `data/xtream/CatalogHeapProbe.kt`
  (`--cap`, `--cycles`), `XtreamContentParserTest.kt`, `XtreamCatalogStreamingTest.kt`,
  `ui/MovieDetailTest.kt`, `CatalogCacheSecretsTest.kt`, `ui/mobile/MobileFocusRestoreTest.kt`,
  `MobileTabletLayoutTest.kt`.
- `artifacts/movie-catalog-memory/tools/big_mock.py` – Xtream-panel med 217 000 filmer för
  emulatorprovet.

## 3. Den nya datamodellen

Kvar per film: `id`, `name`, `groupTitle`, `logoUrl`, `containerExtension`, `rating`,
`duration`, `year`, `genre`, `sourceId`, `addedAtSeconds`, `providerId`. Allt som behövs för
att visa, identifiera, sortera och söka.

Borttaget: `plot` helt; `streamUrl` fylls aldrig för katalograder. Fältet finns kvar som
kompatibilitetsfält för källor som inte är Xtream (och för test), med tomt värde i katalogen.
Kostnaden för det tomma fältet är 8 byte per rad (ca 1,7 MB för 217 000) och är inräknad i
mätningarna nedan.

Vid öppning: `get_vod_info` för en film, en begäran, resultatet hålls bara medan just den
filmen är öppen. Vid uppspelning: URL:en byggs av profilens host/användare/lösenord och
filmens `providerId` + `containerExtension`.

## 4. Cacheformatet

- Filmrader: format 3, 12 kolumner, ingen handling och ingen URL.
- Live-TV och serier: oförändrat format 2 (laddas inte om i onödan).
- En filmcache i format 2 eller 1 är inte kompatibel: startskanningen tar bort den, Filmer
  laddas om **en** gång och skrivs i format 3. Därefter används cachen normalt.
- Trunkeringsflaggan ligger i filmfilens header, så den syns även efter omstart.

## 5. Skydd och återhämtning vid minnesfel

`parseMovieCatalog` fångar endast `OutOfMemoryError` under inläsningen och returnerar de
rader som hann byggas med `outOfMemory = true` och `truncated = true` – inget annat fel
döljs. `CachedContentRepository.movies()`:

1. läser cachen först; färsk cache används utan nätverk,
2. vid `outOfMemory` **och** en fungerande cache returneras cachen och filen lämnas orörd,
3. utan cache skrivs den ofullständiga listan (sektionen är användbar, raden "fler titlar
   än appen kan visa" visas),
4. nästa försök börjar om från början – ingen flagga eller halvskriven fil kan fastna,
   eftersom skrivningen går via `.tmp` + atomisk rename och bara sker när listan inte är tom.

Taket är 250 000. Större svar kapas, skrivs till cachen och rapporteras i gränssnittet; inget
kastas, inget kraschar. Ingen `largeHeap`, ingen höjd minnesgräns.

## 6. Minnesanvändning före och efter

JVM-mätning, samma parser, 192 MB heap:

| | Före (plot + URL) | Efter (lättviktsmodell) |
|---|---|---|
| 217 000 filmer | OOM vid 142 496 | klart, 105 MB kvar efter inläsning |
| 200 sök/sorteringsvarv över 217 000 | – | 104 MB kvar, delta 0 MB |

Emulator (API 31, `dalvik.vm.heapgrowthlimit=192m`, 1920×1080), samma 217 000 filmer:

- inläsning från nätet: Java-heap 85 MB som mest, 74 MB efter inläsning,
- omstart från cachen: 88 MB allokerat, stabilt efter tre varv Hem ↔ Filmer,
- logcat: 0 `OutOfMemoryError`, 0 `FATAL EXCEPTION`,
- cachen på enheten: 23 208 718 byte, 217 003 rader (217 000 filmer + header + 2 kategorier),
  noll förekomster av `/movie/` och noll av användarnamnet.

## 7. Antal inlästa filmer

217 000 av 217 000 (`Movies · 217000 of 217000`), både vid nedladdning och vid omstart från
cachen. Endast en `get_vod_streams`-begäran gjordes under hela provet.

## 8. Testresultat

Full svit: `./gradlew --offline :app:testDebugUnitTest` → **120 klasser, 1032 tester,
0 fel, 0 errors, 0 skipped** (8 min 23 s).

| # | Krav | Test | Resultat |
|---|---|---|---|
| 1 | 217 000 filmer | `MovieCatalogTests.the whole 217000 movie catalog parses in a 192 MB heap` + emulatorprov | Godkänt |
| 2 | Ingen OOM | samma prov, `-Xmx192m`; emulatorloggen | Godkänt |
| 3 | Sökning över hela katalogen | `search reaches the last title of a 5000 title catalog` | Godkänt |
| 4 | Handling via `get_vod_info` | `opening a film fetches its plot from get_vod_info` + emulatorprov (handlingen syntes i vyn, servern fick en `get_vod_info`) | Godkänt |
| 5 | Fallback utan `get_vod_info` | `a panel without get_vod_info still opens the film`, `MovieDetailTest` (blocket saknas helt) | Godkänt |
| 6 | Ström-URL vid uppspelning | `playback builds the stream URL from the saved profile` + emulatorprov (`GET /movie/tvtest/tvtest/4.mp4`) | Godkänt |
| 7 | Minnesfel bevarar cachen | `an out of memory read keeps the working cache` | Godkänt |
| 8 | Återhämtning | `the next attempt recovers after an out of memory read` | Godkänt |
| 9 | Ett omladdning vid formatbyte | `the format change reloads the movies exactly once` + emulatorprov (omstart: 0 nya katalogbegäranden) | Godkänt |
| 10 | Tak | `a catalog above the safety ceiling is cut instead of crashing` (3 000 filmer, tak 2 500) | Godkänt |
| 11 | Stabilt minne vid navigering | `memory stays stable across repeated catalog passes` (delta 0 MB) + tre varv i emulatorn | Godkänt |
| 12 | Befintliga tester | hela sviten ovan | Godkänt |

## 9. Kvar att testa på fysisk TV-box

- Att Filmer laddar 217 000 på boxens egen heap och att bildrullningen känns normal där.
- Att boxens panel svarar på `get_vod_info` (annars öppnas filmen utan handling, vilket är
  det avsedda beteendet).
- Att uppspelning startar mot den riktiga leverantören (emulatorn hade ingen mediafil).
- Att fjärrkontrollens fokus och farten i katalogen är som förut på boxens GPU.

## 10. Kvarvarande begränsningar

- Hero-ytan i Filmer visar inte längre någon handling: listraderna bär ingen. Handlingen
  finns i informationsvyn, en begäran per öppnad film. Detta är en medveten ändring.
- Första starten efter uppdateringen laddar om Filmer en gång (format 2 → 3). Kan
  leverantören inte nås då visas felvyn i stället för den gamla filmcachen – den cachen är
  uttryckligen inkompatibel.
- `Movie.streamUrl` finns kvar som tomt kompatibilitetsfält (8 byte per rad).
- Endast TV-emulatorn (1920×1080) är körd i den här omgången. Mobil-UI:t kompilerar och
  dess Compose-tester (detalj, fokus, surfplatta) passerar, men ingen telefonemulator kördes.
- Den fysiska TV-boxen är inte testad här; användarens test är den avgörande verifieringen.
