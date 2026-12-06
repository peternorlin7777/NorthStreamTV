# Fas 8.5.1 – Prestandabaslinje och åtgärdsplan

Ren mät- och analysfas. Ingen produktionskod har ändrats, ingen optimering gjorts och inga
commits/pushar skapats. Alla siffror nedan kommer från mätningar som beskrivs i avsnitt 2; där ett
verktyg saknats står det uttryckligen i stället för en gissning.

---

## 1. Sammanfattning av nuläget

- **Ingen kritisk flaskhals kunde påvisas i den miljö som står till buds.** Appens eget UI-arbete
  per bildruta är litet: 0,14–0,17 ms median och under 0,31 ms p90 i alla uppmätta vyer (Favoriter,
  Live, Guide, öppna/stäng guide). Det som dominerar bildrutorna på emulatorn är swiftshader
  (mjukvarugrafik), inte Compose.
- **De verkliga kostnaderna ligger i arbete som görs i onödan, inte i rendering:**
  1. `buildHomeRows` körs på UI-tråden i composition och bygger om *allt* vid varje favoritväxling
     och varje återkomst till Hem: **2,9–8,2 ms** median (5 000 titlar: 8,2 ms, p90 10,0 ms) i
     syntetisk JVM-mätning.
  2. `favorites: Set<String>` är en **instabil** parameter i varje pane (Compose-kompilatorn
     rapporterar `unstable favorites: Set<String>`), så en favoritväxling rekomponerar Hem, Live,
     Filmer, Serier, Favoriter och Guide. I katalogvyn triggar den dessutom en full omfiltrering
     även när favoritfiltret är av (`CatalogPane.kt:156`).
  3. **En `LibraryViewModel` per besökt profil behålls för alltid** i activityns `ViewModelStore`
     (mätt: 3 profiler → 3 modeller). Varje modell håller hela live-/film-/serielistan, guide och
     EPG. På en billig TV-box med stora kataloger är det ren minnesretention.
  4. Filmvyn på TV läser och JSON-avkodar "Fortsätt titta" **vid varje rekomposition**
     (`LibraryScreen.kt:353`), medan mobilvyn redan gör rätt (`MobileLibraryScreen.kt:401`).
- **Låsta områden är orörda:** kanalzappning, favoritkontroller, guidefokus (fas 8.4), MediaSession,
  nätverksövervakning/återanslutning, cache/HTTP, mobil-/surfplattelayout och uppspelningslogik.

---

## 2. Mätmiljö och reproducerbarhet

| | Syntetiska mätningar | Enhetsmätningar |
|---|---|---|
| Enhet | Ingen – Robolectric 4.x på JVM (Linux x86_64) | Android TV-emulator, AVD `tv` |
| Android | SDK 33 (Robolectric-konfig) | API 34 (android-tv/x86), 1920×1080 @ 320 dpi |
| Bygge | `debug`, unit tests | `debug` (samma APK som fas 8.4, SHA-256 `ee64aeac…`) |
| Grafik | – | swiftshader (mjukvarugrafik), headless |
| Testdata | 100 kanaler, 100/500/1 000/5 000 filmer + lika många serier, 0/10/20/200 favoriter, 20 Fortsätt-titta-poster | Demo-profil "Xtream · qa": 14 kanaler, 12 filmer, 6 serier; guidefönster 48 program/kanal |
| Upprepningar | 5 värmekörningar + 30 mätiterationer per fall; 200 iterationer för lagringsläsningar | Kallstart 5×; frame stats 3 mätfönster per yta; UI-tråd 3 körningar per scenario; PSS 7 mätpunkter |
| Statistik | median + p90 (min/max noterat) | median, p90 där verktyget ger percentiler; median av körningars medianer för UI-tråd |

Kommandon:

```
# syntetiskt (ny mätfil, endast test-källa)
~/gradle-lowmem.sh testDebugUnitTest --tests "com.northstream.tv.perf.PerformanceBaselineTest"

# enhet
adb -s emulator-5558 shell am force-stop com.northstream.tv
adb -s emulator-5558 shell am start -W -n com.northstream.tv/.MainActivity
adb -s emulator-5558 shell dumpsys gfxinfo com.northstream.tv reset
adb -s emulator-5558 shell input keyevent KEYCODE_DPAD_DOWN   # …scenario…
adb -s emulator-5558 shell dumpsys gfxinfo com.northstream.tv [framestats]

# omkompositionsdata (Compose-kompilatorn, tillfälligt påslag som återställdes)
composeCompiler { reportsDestination = …; metricsDestination = … }
```

**Kallstart vs varmstart (enhet, debug):** kallstart (`force-stop` + `am start -W`) median
**2 343 ms** TotalTime (2 154–2 419 ms, 5 körningar). Varm återupptagning: **0 ms** TotalTime,
4–5 ms WaitTime (aktiviteten levde). Kallstarten innehåller debugbyggets overhead och emulatorns
långsamma I/O; den kan inte delas upp i faser utan Macrobenchmark/Perfetto.

**Syntetiskt vs faktisk användning:** JVM-siffrorna är relativa och visar **skalning**, inte
absoluta millisekunder på TV-hårdvara (Robolectric saknar ART, JIT-värmning och riktig
SharedPreferences-disk). Enhetssiffrorna är faktisk användning men på en emulator vars GPU gör
totala bildrutetider oanvändbara.

---

## 3. Mätresultat

### A. HomePane och `buildHomeRows`

`buildHomeRows` är en privat toppnivåfunktion (`HomePane.kt:404`) som anropas inifrån `remember`
i composition (`HomePane.kt:112–131`) – alltså **på UI-tråden**. Mätt via reflektion på
`HomePaneKt.buildHomeRows` (verifierad signatur utan `Composer`-parameter), 100 kanaler,
20 Fortsätt-titta-poster, 30 iterationer:

| Katalog | Favoriter | median | p90 | min–max |
|---|---|---|---|---|
| 100 titlar | 10 | 3,10 ms | 5,54 ms | 1,97–6,98 |
| 500 titlar | 10 | 2,86 ms | 3,22 ms | 2,06–3,53 |
| 1 000 titlar | 10 | 3,34 ms | 7,16 ms | 2,48–12,79 |
| 5 000 titlar | 10 | **8,20 ms** | **10,02 ms** | 6,75–23,06 |
| 5 000 titlar | 0 | 6,42 ms | 8,16 ms | 5,45–16,40 |
| 5 000 titlar | 20 | 5,83 ms | 6,42 ms | 5,48–12,46 |
| 5 000 titlar | 200 | 7,07 ms | 8,00 ms | 4,38–15,78 |
| 1 000 titlar | 10 → 11 (en växling) | 1,90 → 1,77 ms | 4,95 → 2,21 ms | – |

Slutsatser:

- Kostnaden skalar med katalogstorleken (≈2–3 ms vid 100–1 000, ≈6–8 ms vid 5 000). 100-titlarfallet
  är något högre än 500 på grund av JIT/resursuppslag – brus, inte skalning.
- **En enda favoritväxling kostar en full ombyggnad** (samma tid före och efter växling): `favorites`
  är en `remember`-nyckel.
- Funktionen körs också om varje gång Hem-panen komponeras igen efter att ha lämnats (remember
  överlever inte ett sektionsbyte) och när `continueWatching` uppdateras (stängd spelare, se
  `LibraryScreen.kt:250–255`).
- `remember`-nycklarna är hela listor (`channels`, `movieItems`, `seriesItems`) och jämförs med
  **djup** `equals` vid varje rekomposition av HomePane, även när inget ändrats.
- Favorit-raderna är obegränsade (`favouriteChannels/Movies/Series` i `HomePane.kt:520–570`), medan
  "Nytt"-raderna är begränsade till 20. 500 favoriter ger 500 kort att bygga vid varje ombyggnad.

Övriga hemkostnader: `context.getString(...)` per kort (resursuppslag per rad), `PlaybackRequests.live/movie`
per kort, samt två `sortedByDescending` över hela film-/seriekatalogen för "Nytt" (O(n log n), även
när bara 20 kort behövs).

### B. LibraryViewModel

Mätt med en egen `ViewModelStoreOwner` som motsvarar activityns, `LibraryScreen` först för profil A,
sedan B och C:

```
PERF viewmodels after profile a: [library_a]
PERF viewmodels after profile b: [library_a, library_b]
PERF viewmodels after profile c: [library_a, library_b, library_c]
PERF viewmodels retained=3
```

- **Antal instanser:** en per besökt profil och aktivitetens livstid (`LibraryScreen.kt:81`,
  `MobileLibraryScreen.kt:131`; nyckel `library_${source.id}`, owner = activity).
- **Livstid:** till aktiviteten förstörs. Inget rensar vid profilbyte eller profilradering.
- **Arbete som fortsätter:** inga pågående nedladdningar lämnas kvar (modellen startar bara arbete
  när något efterfrågas), men `catalogsLoading` är `stateIn(..., SharingStarted.Eagerly)` – en
  koroutin per modell som lever så länge modellen gör det. Guiden cachas i repository i 10 minuter.
- **Minnesökning efter upprepad navigering:** PSS på enheten gick från 75,2 MB (profilsidan) till
  85,8 MB (öppnad profil) och 114,7–118,6 MB efter Live + Guide, för att sedan pendla 99–119 MB över
  sex profilöppningar. Ingen monoton tillväxt i den korta serien, men serien kan inte skilja
  retention från GC-beteende. Det som *bevisligen* behålls är modellerna och deras listor.

### C. Diskläsning och Keystore

Mätta kostnader (Robolectric/JVM, 200 iterationer):

| Operation | median | p90 | max |
|---|---|---|---|
| `FavoritesStore.load` (200 favoriter) | 0,007 ms | 0,008 ms | 3,11 ms |
| `ContinueWatchingStore.resumable` (20 poster) | 0,077 ms | 0,178 ms | 1,06 ms |
| `ContinueWatchingStore.load` (20 poster) | 0,041 ms | 0,062 ms | 0,26 ms |
| `CatalogSettings` (intervall + tre sorteringar) | 0,004 ms | 0,004 ms | – |

Payloaden för Fortsätt titta är **2 942 tecken JSON** som avkodas vid varje `load`/`resumable`.

Diskoperationer som sker under composition:

| Plats | Vad | När |
|---|---|---|
| `LibraryScreen.kt:109` | `favoritesStore.load` (SharedPreferences) | första compositionen per profil |
| `LibraryScreen.kt:110–112` | `continueWatchingStore.resumable` (JSON-avkodning) | första compositionen per profil |
| `LibraryScreen.kt:114–128` | fyra `CatalogSettings`-läsningar | första compositionen per profil |
| `LibraryScreen.kt:353` | `continueWatchingStore.load` **utan `remember`** | **varje rekomposition** med en filmdetalj öppen |
| `LibraryScreen.kt:247` | `resumable` i `LaunchedEffect(section, live)` | när Hem öppnas och när live-katalogen byts |
| `NorthStreamApp.kt:41` | `sourceStore.load()`: JSON + **Keystore-dekryptering per profil** | appens första composition, samt efter spara/radera profil |
| `NorthStreamApp.kt:136` | `positionFor(...)` (SharedPreferences + JSON) | när spelaren öppnas/kanalbyts (composition) |
| `MobileLibraryScreen.kt:401` | samma läsning, men korrekt i `remember(movie.id, continueWatching)` | mobil layout (orörd; referens för rätt mönster) |

Bedömning: de uppmätta läsningarna är **för små för att ensamma ge UI-stopp** (0,004–0,08 ms).
Den enda som sker per bildruta är `LibraryScreen.kt:353`, och den är fortfarande under 0,1 ms.
**Keystore-kostnaden är inte mätt** – Android Keystore finns inte i Robolectric och kan inte
isoleras i appens kallstart utan Perfetto/trace. Antalet dekrypteringar är däremot känt: en per
sparad profil, vid varje `sourceStore.load()`. Det ska mätas innan något ändras.

### D. Omkompositioner

Compose-kompilatorns modulrapport (tillfälligt påslag, återställt):

- 552 composables, **247 skippable**, 539 restartable.
- 9 282 argument: 8 954 kända stabila, **277 kända instabila**, 51 okända.
- 78 inferred unstable-klasser, 51 stabila, 658 memoized lambdas (Strong skipping = på).

Viktiga paneler är skippable, men med **instabila parametrar**:

```
fun HomePane(                    unstable source, favorites: Set<String>,
                                 continueWatching: List<ContinueWatchingEntry>,
                                 live/movies/series: Loadable<…> )
fun LibraryScreen(               unstable source, favoritesStore, continueWatchingStore,
                                 catalogSettings )
fun CatalogPane(                 unstable favorites: Set<String>, state: Loadable<…> )
fun LivePane(                    unstable favorites, sort: CatalogSort<Channel>? )
fun GuidePane(                   unstable favorites: Set<String> )
fun MediaCard(                   alla parametrar stabila )
```

Eftersom strong skipping jämför instabila argument med **instansidentitet** räcker det att
`favorites` ersätts med en ny `Set`-instans för att pane-n ska köras igen, även om innehållet är
oförändrat. En favoritväxling gör precis det (`LibraryScreen.kt:389`, `:395` m.fl.).

Effekter av en favoritväxling i dag:

1. `favorites` blir ett nytt `Set` → **LibraryScreen, SideNav och alla paneler** rekomponeras.
2. `HomePane` bygger om alla rader (avsnitt A, 2–8 ms).
3. `CatalogPane` kör om sitt filter (avsnitt nedan).
4. `GuidePane`/`LivePane` rekomponeras (guiden ritar om synliga rader; uppmätt UI-tid per bildruta
   är dock bara ~0,15 ms).

Bredare omkomposition än nödvändigt kommer också från att **åtta StateFlows samlas in högst upp i
`LibraryScreen`** (`LibraryScreen.kt:84–99`): `live`, `movies`, `series`, `account`, `guide`, `epg`,
`guideChannel`, `catalogFetchedAt`, `catalogsLoading`. Varje utslag rekomponerar hela arbetsytan
(rail + panel), även när bara en liten del använder värdet – till exempel `epg` som bara
informationspanelen i Live bryr sig om, och `guide` som bara Guide/Live använder.

Stora listor genom många nivåer: `HomeCard`/`HomeRow` (privata data-klasser) → `HomeRowContent` →
`MediaCard` → `FocusableTile`, och i katalogen `CatalogPane` → `CategoryColumn` + `PosterGrid` →
`MediaCard`. Det är få nivåer, men varje nivå får hela `favorites`-mängden och (i katalogen) hela
den filtrerade listan.

### E. Scrollning och navigering

- **UI-trådens arbete per bildruta** (`gfxinfo framestats`: `DrawStart − PerformTraversalsStart`):

| Scenario | keyevents | bildrutor | UI median | UI p90 | UI max | total median (GPU) |
|---|---|---|---|---|---|---|
| Favoriter | 10×DOWN + 10×UP | 20/18/20 | 0,161 ms | 0,305 ms | 3,35 ms | 215 ms |
| Live kanallista | 20×DOWN | 29/15/14 | 0,151 ms | 0,207 ms | 3,34 ms | 326 ms |
| Guide | 15×DOWN + 5×RIGHT | 76/47/44 | 0,144 ms | 0,221 ms | 7,91 ms | 276 ms |
| Öppna/stäng guide | CENTER + BACK ×2 | 16–18 per varv | 0,155 ms | 0,225 ms | 5,41 ms | 388 ms |

- **Bildrutor per tangenttryck** (arbetsmängd, inte tid): Favoriter 1,0; Live 1,45; Guide **3,8**.
  Guiden ritar alltså mest per steg (horisontell förflyttning + radbyten), men varje bildruta kostar
  bara ~0,15 ms UI-tid.
- **Totala bildrutetider** (190–720 ms) och `Janky frames 93–100 %` är **emulatorns GPU**, inte
  appen: `dumpsys gfxinfo` visar 100 % janky och GPU-percentil ~4 950 ms redan vid stillastående
  skärm. De siffrorna kan därför inte användas för att rangordna ytor.
- **Fokusförflyttning:** varje DPAD-steg gav 1–4 nya bildrutor; ingen mätning visar att fokus
  "halkar efter" (ingen sådan observation kunde beläggas med dump/logg).
- **Öppning/stängning av centrala vyer:** guide öppna/stäng gav 16–18 bildrutor för två åtgärder,
  dvs. ingen dyr omkomposition på UI-tråden. Film-/seriedetaljens frame stats kunde **inte
  verifieras** (efter ENTER visade dumpen fortfarande kataloglayouten), så den siffran citeras inte.
- **Kallstart:** median 2 343 ms (avsnitt 2). Ingen fasuppdelning möjlig utan Macrobenchmark.

---

## 4. Identifierade flaskhalsar

| # | Flaskhals | Fil:rad / metod | Bevis |
|---|---|---|---|
| F1 | `buildHomeRows` bygger hemrader på UI-tråden i composition, varje favoritväxling och varje återkomst till Hem; obegränsade favorit-rader; djupa `equals` på hela listor som `remember`-nycklar | `HomePane.kt:112–131`, `:404–604`, favoritrader `:520–570` | 2,9–8,2 ms median, 10,0 ms p90 vid 5 000 titlar; samma kostnad före/efter favoritväxling |
| F2 | `favorites: Set<String>` är instabil → favoritväxling rekomponerar alla paneler; `Strong skipping` jämför med instansidentitet | `HomePane.kt:100`, `LivePane.kt:128`, `GuidePane.kt:119`, `CatalogPane.kt` param `favorites`, `LibraryScreen.kt:389/395` | Kompilatorrapport: `unstable favorites`; 277 instabila argument |
| F3 | `CatalogPane` filtrerar om hela katalogen när `favorites` ändras, även med favoritfiltret av | `CatalogPane.kt:156` (`LaunchedEffect(allItems, query, selectedCategory, onlyFavorites, favorites, …)`) | Kodväg: `favorites` är nyckel oavsett `onlyFavorites`; off-thread men allokerar och byter `visible`-instans |
| F4 | En `LibraryViewModel` per besökt profil behålls i activityns `ViewModelStore` med hela kataloger, guide och EPG | `LibraryScreen.kt:81`, `MobileLibraryScreen.kt:131` (nyckel `library_<id>`, owner = activity) | Mätt: 3 profiler → 3 modeller kvar; PSS +10,6 MB vid profilöppning, +29 MB med Live/Guide |
| F5 | TV:ns filmdetalj läser och JSON-avkodar Fortsätt titta vid varje rekomposition | `LibraryScreen.kt:353` | 0,041 ms/anrop mätt; mobil gör rätt i `remember` (`MobileLibraryScreen.kt:401`) |
| F6 | Åtta StateFlows samlas in högst upp i arbetsytan → varje utslag (t.ex. `epg`, `guide`) rekomponerar rail + panel | `LibraryScreen.kt:84–99` | Kodväg + uppmätt att panelerna är skippable men får nya instabila argument |
| F7 | Keystore-dekryptering per profil i `sourceStore.load()` under första composition – **omätt** | `NorthStreamApp.kt:41`, `SourceStore.kt:40–76`, `CredentialCipher.kt:36–66` | Struktur: en AES/GCM-dekryptering per sparad profil per `load()`; ingen mätning möjlig i JVM |
| F8 | 30-sekundersticker i Live och Guide rekomponerar panelen | `LivePane.kt:143–148`, `GuidePane.kt:140–145` | Kodväg; kostnad liten (bara synliga rader) |
| F9 | `HomePane` anropar `onArtwork` i `LaunchedEffect(rows)` → extra state-utslag i arbetsytan vid varje ombyggnad | `HomePane.kt:133–141` | Kodväg |
| F10 | Kallstart/ramverktyg saknas (ingen Macrobenchmark, ingen baseline-profil, debug-only) | – | Kallstart 2 343 ms median utan fasuppdelning; `gfxinfo` mättar vid 100 % janky |

---

## 5. Prioritering, nytta och risk

| # | Prioritet | Förväntad nytta | Regressionsrisk | Tester som krävs |
|---|---|---|---|---|
| F1 | **Hög** | Tar 3–8 ms (p90 10 ms) UI-arbete bort från favoritväxling och hemöppning; vid 5 000 titlar ungefär en halv till en hel 60 Hz-bildruta. Skalar linjärt, så större kataloger vinner mer | Medel: hemfokus och bakgrundsartwork hänger på att `rows` finns; asynkron framställning kan ge tom första bildruta och flytta fokusförfrågan | `HomeAndFavoritesTest`, `LibraryScreenTest`, `NavigationInteractionTest`, `LargeCatalogCompositionTest`, ny mätning av `buildHomeRows` |
| F2 | **Hög** | En favoritväxling slutar rekomponera paneler vars indata inte ändrats. Störst nytta i Guide/Live där rader annars ritas om | Låg–medel: `@Immutable`-wrapper måste användas konsekvent, annars uteblir effekten | `GroupFavoritesTest`, `LiveRemoteTest`, `GuideFocusTest`, `HomeAndFavoritesTest` |
| F3 | **Hög** (del av F2) | Ingen omfiltrering/allokering när filtret är av; mindre GC-pauser i stora kataloger | Låg | `LibraryScreenTest`, `UnifiedSearchTest`, `GroupFavoritesTest` |
| F4 | **Hög** (minne) | Frigör hela katalogen per lämnad profil. Avgörande på boxar med litet heap och 100 kataloger | Medel–hög: återkomst till profil läser från disk-cache (OK), men får inte bryta fokusåterställning efter spelaren eller profilbyte | `LibraryScreenTest`, `NavigationInteractionTest`, `MobileFocusRestoreTest`, `LargeCatalogCompositionTest` |
| F5 | **Medel** | Tar bort en disk-/JSON-läsning per bildruta i filmvyn; små men gratis vinster | Mycket låg | `MovieDetailTest` |
| F6 | **Medel** | Smalare omkomposition (t.ex. bara LivePanel vid `epg`) | Medel: lätt att tappa insamling så en panel slutar uppdateras | Hela UI-sviten, särskilt `LiveTelevisionTest`, `GuideGridTest` |
| F7 | **Medel** (mät först) | Okänd tills mätt; kan vara 1–10 ms per profil vid start | – (ingen ändring före mätning) | Perfetto/trace på enhet; `SourceStoreTest` |
| F8 | **Låg** | Marginellt | Låg | `LiveTelevisionTest`, `GuideGridTest` |
| F9 | **Låg** | Marginellt | Låg | `LibraryScreenTest` |
| F10 | **Låg** (infra) | Gör riktiga mätningar möjliga (release, baseline-profil, frame timing) | Ingen produktionsrisk | – |

**Kritisk:** ingen åtgärd bedöms kritisk. Inget mätt UI-arbete i appen närmar sig en bildruta
(16,7 ms) i de vyer som gick att mäta, och ingen yta visade en konkret tappad bildruta som kunde
härledas till appens kod. Det som kan bli kritiskt på riktig hårdvara är F4 (minne) vid stora
kataloger och F1 om katalogerna är mycket stora – därför hög prioritet, inte kritisk.

---

## 6. Konkreta kostnadsexempel

1. **Favoritstjärna på Hem** (5 000 filmer): klick → `favoritesStore.toggle` → ny `Set` →
   `LibraryScreen` + `HomePane` + alla paneler rekomponeras → `buildHomeRows` filtrerar tre listor,
   sorterar hela film- och seriekatalogen två gånger, slår upp resurssträngar per kort och bygger upp
   till 5 000 favoritkort (om man har många favoriter). Mätt funktionstid: 8,2 ms median, 10,0 p90.
2. **Öppna katalogvyn med ett filter aktivt** och växla en favorit: `LaunchedEffect` startar om,
   väntar 120 ms (`FILTER_DEBOUNCE_MILLIS`), filtrerar hela katalogen på `Dispatchers.Default` och
   skriver en ny lista till `visible` – trots att filtret inte handlar om favoriter när
   `onlyFavorites == false`.
3. **Byta profil fram och tillbaka**: varje profil skapar en `LibraryViewModel` som behåller
   `live`/`movies`/`series`-listorna för alltid. Med 100 000 titlar per sektion är det den största
   enskilda minnesposten i appen, och den frigörs först när aktiviteten dör.
4. **Öppna en film på TV** och låta spelarens progress uppdatera: filmvyn ligger kvar under
   spelaren, och varje rekomposition av arbetsytan gör en ny SharedPreferences-läsning + JSON-avkodning
   (`LibraryScreen.kt:353`). Mobilvyn gör samma läsning en gång tack vare `remember`.
5. **Guiden**: 20 tangenttryck gav 76 bildrutor (3,8 per tryck) men bara ~0,15 ms UI-tid per bildruta.
   Det är mycket ritarbete, inte mycket beräkning – och på en riktig GPU är det sannolikt osynligt.

---

## 7. Förslag på uppdelning inför 8.5.2 (små, isolerade implementationer)

1. **T1 – `FavoriteKeys` (litet, isolerat).** Inför en `@Immutable`-wrapper runt favoritmängden och
   använd den i panelernas signaturer. Mät omkompositioner före/efter med kompilatorrapporten
   (skippable/instabila argument) och en enhetskörning av guide-/live-scroll.
2. **T2 – `CatalogPane`-filtret (litet).** Gör `favorites` till nyckel endast när `onlyFavorites` är
   sant. Test: favoritväxling med filtret av ska inte starta om filtreringen.
3. **T3 – filmvyns läsning (litet).** `remember(movie.id, continueWatching)` på TV-sidan, exakt som
   mobilen redan gör. Test: `MovieDetailTest`.
4. **T4 – `buildHomeRows` utanför UI-tråden (medel).** Beräkna raderna i `produceState` på
   `Dispatchers.Default` med oförändrade rader som resultat, och låt fokus-/artwork-effekterna hänga
   på ett stabilt id (inte på listinstansen). Kräver nya tester för första bildruta, fokus vid
   återkomst och artwork.
5. **T5 – profilscopad `ViewModelStore` (medel–stor).** Töm modellen när profilen lämnas (eller en
   modell som byter källa), med bevarad fokusåterställning efter spelaren. Mät PSS före/efter.
6. **T6 – mät Keystore/`sourceStore.load` med Perfetto (endast mätning).** Ingen kodändring förrän
   siffran finns.
7. **T7 – mätinfrastruktur (infra).** Macrobenchmark-modul + releasebygge + baseline-profil, så
   kallstart och frame timing kan mätas på riktig enhet i stället för på swiftshader.

---

## 8. Rekommendation

Genomför **T2 och T3 först** (små, låg risk, omedelbar effekt), därefter **T1** och **T4** som
tillsammans tar bort den enda kostnad som mätts till flera millisekunder på UI-tråden. **T5** bör
göras därför att minnesretentionen skalar med katalogstorleken och slår hårdast på billiga boxar.
**T6/T7** är mätningar, inte optimeringar, och bör ligga före alla ytterligare ingrepp i
startvägen – särskilt som Keystore-kostnaden är den enda misstänkta posten som ännu inte kunnat
mätas.

Inget i denna fas motiverar ändringar i zappning, favoritkontroller, guidefokus, MediaSession,
nätverk, cache/HTTP, mobil layout eller uppspelning.

---

## 9. Begränsningar i mätningen

- **Emulator med swiftshader**: totala bildrutetider och jank-procent är oanvändbara
  (`gfxinfo` 100 % janky, GPU-percentil ~4 950 ms vid stillastående skärm). Endast UI-trådens
  `DrawStart − PerformTraversalsStart` och bildrutor-per-tangentryck används som signaler.
- **Debugbygge**: ingen R8, inga baseline-profiler, debug-overhead i kallstarten (2 343 ms).
- **Robolectric/JVM**: relativa siffror; ART, JIT, disk-I/O och Keystore beter sig annorlunda.
- **Ingen fysisk enhet, ingen Android Studio-profilerare, ingen Macrobenchmark** i projektet.
- **Keystore-kostnaden är omätt** och ska inte antas.
- Enhetsmätningarna är 3 körningar per scenario (median av medianer), inte ett statistiskt säkert
  urval; `uiautomator`-dumpar låg utanför mätfönstren men belastade systemet mellan dem.
- Emulatorn kraschade två gånger under arbetet och startades om; kallstart och Favoriter-mätningen
  är tagna före, övriga enhetsmätningar efter omstarten.
- Film-/seriedetaljens frame stats kunde inte verifieras och citeras därför inte.

---

## 10. Slutkontroll

- **Produktionskod:** oförändrad i denna fas. Enda tillägget är mätfilen
  `app/src/test/java/com/northstream/tv/perf/PerformanceBaselineTest.kt` (4 tester, skriver
  `PERF …`-rader; inga prestandatrösklar).
- **Compose-kompilatorns rapportpåslag** lades till i `app/build.gradle.kts` för mätningen och
  återställdes; filens SHA-256 är identisk med före (`33d253b5…`) och diffen mot HEAD är densamma som
  före arbetet (endast den tidigare `media3-session`-raden).
- **Testsvit:** `testDebugUnitTest` efter analysen: **65 klasser / 491 tester, 0 fel, 0 överhoppade**
  (64/487 före fasen + mätklassen med 4 tester).
- **Git:** 82 rader i `git status --short` mot 81 före arbetet; den enda nya posten är
  `?? app/src/test/java/com/northstream/tv/perf/`. `docs/` var redan ospårad och rymmer denna
  rapport. Inga commits, inga pushar; HEAD kvar på `2914281`.
