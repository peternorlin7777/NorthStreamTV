# Fas 10.11c – återställning av PerformanceBaselineTest

**Status:** genomförd, väntar på godkännande.
**Omfattning:** en ny testfil, `app/src/test/java/com/northstream/tv/perf/PerformanceBaselineTest.kt`. Ingen produktionskod, inga andra tester, ingen APK, ingen commit, ingen staging. EPG-ändringarna från 10.11 är orörda.

---

## 1. Kunde originalet återställas?

**Nej – källtexten finns inte kvar. Testerna är rekonstruerade från den kompilerade klassen.**

Genomsökningen:

| Plats | Resultat |
|---|---|
| `~/agent-output.log` (23 000+ rader sessionslogg) | Inga utdrag av filen. Bara filnamnet i `find`-listningar, en rad IE6-referens (`PerformanceBaselineTest.kt:489: onProfileSaved = {},`) och dokumentationens omnämnanden. Inget `cat`, ingen `sed`-utskrift av innehållet. |
| `/tmp` (alla `*.bak`, `*.keep.kt`, XML-dumpar, Kotlin-daemonloggar) | Ingen kopia. `/tmp/lp.bak` visade sig vara `LibraryPane`. Kotlin-daemonloggarna innehåller bara kompileringstider. |
| `artifacts/qa/**` | Inget. |
| Git (HEAD `2914281`, hela historiken) | Filen var **aldrig spårad** – den låg under `?? app/src/test/java/com/northstream/tv/perf/` sedan fas 8.5.1. Ingen revision, inget `git fsck`-objekt. |
| Gradles byggcache | **Träff.** Cachepost `3566fd34b17dceb17597bf023d182112` (skriven 14:34 samma dag, dvs. före borttagningen) innehåller hela den kompilerade testträdet: `PerformanceBaselineTest.class` (43 847 B) och tolv innerklasser. |
| Dokumentation | `docs/phase-8.5.1-performance-baseline.md` beskriver syftet och fyra av testerna, men inte koden. |

Rekonstruktionen bygger därför på **bytekod**: klassen dekompilerades med CFR 0.152 (hämtad till `/tmp`, inget projektberoende) till 794 rader Java, och varje innerklass lästes separat – inklusive den anonyma `HarnessRepository`, `ViewModelStoreOwner`-implementationen, den composabla lambdan i test 5, coroutine-lambdan i test 6 med dess assertioner, samt `sortedBy`-comparatorn i test 7. Semantiken är alltså inte gissad: den är avläst.

---

## 2. Vad som bevarats exakt

| Element | Bevis i den kompilerade klassen | Återställt |
|---|---|---|
| Klassens sju testnamn | `@Test`-annoteringar + metodnamn | exakt, inklusive backtick-namnen |
| `@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")` och `RobolectricTestRunner` | annotationsattribut | exakt |
| Profil: id `xt`, namn `Mätpanel`, `http://panel.example:8080`, `testuser`, `synthetic-pass` | strängkonstanter | exakt |
| Kanaler/filmer/serier/fortsätt-titta/favoritnycklar som seedas | hjälpmetodernas bytekod (`Kanal $i`, `Grupp ${i % 4}`, `kanal$i.se`, `Film $i`, `Filmgrupp ${i % 6}`, `Serie $i`, `series_ep:ep_$i`, `Avsnitt ${i % 12 + 1}`, …) | exakt |
| Katalogstorlekar `100, 500, 1000, 5000` och favoritantal `0, 10, 20, 200` | test 1 | exakt |
| Uppvärmning 5 + 30 mätningar (`timeBuildHomeRows`), 10 + 200 (`timeMillis`) | defaultvärden i `…$default`-bryggorna (mask 96 respektive 200) | exakt |
| `PERF`-utskrifternas format och alla etiketter | strängkonstanter + `report`-bytekod (`median=…ms p90=…ms min=…ms max=…ms n=…`) | exakt |
| Assertioner och deras meddelanden | `Assert.*`-anrop: `the harness returned rows`, `the controller published the rows`, `the activity store must not keep the visited profiles' view models: …`, `only the profile-store holder may stay: …`, `assertEquals(5000, …)`, `ViewModelStore has no map field on this lifecycle version` | exakt |
| Tidsgränser 15 000 ms (`waitUntil`) och 20 000 ms (`withTimeout`) | konstanter i lambdorna | exakt |
| Test 5:s vy: `CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { NorthStreamTheme { ProfileViewModelHost(profileId) { LibraryScreen(…) } } }` med tomma callbacks och en `XtreamConnectionTester` som svarar `XtreamAccount("testuser", "Active", true)` | fyra nivåer anonyma composable-lambdor | exakt, samma parametrar och ordning |
| Test 5:s kontroll: ingen nyckel får innehålla `library_`, högst en nyckel får stanna, `home_pane`-taggen räknas vid varje `settle` | `storeKeys()` + `settle()`-bytekod | exakt |
| Test 6:s dekoratör (`live` kastar `not used`, `movies` returnerar katalogen, resten tomt) och loopen `1 + 30` mot `CachedContentRepository` med `CatalogCache` i en tempkatalog | `$delegate$1` och `$1` | exakt |
| Test 7:s filter (`groupTitle == "Grupp 1"`, `name.contains(query, true)`, favoritnyckel `vod:<id>`) och `sortedBy { it.name }` | `pass`-metoden + `$inlined$sortedBy$1` | exakt |
| SharedPreferences-namn som rensas i `@Before` (`northstream_favorites`, `northstream_playback`, `northstream_catalogs`) | `setUp` | exakt |

Två saker som ser ut som brister men är originalets beteende och därför behållna:

1. **`pass(...)` i test 7 filtrerar på `groupTitle == "Grupp 1"` medan filmseedningen sätter `Filmgrupp ${i % 6}`.** Träffmängden blir alltid tom. Testet mäter alltså svepets kostnad över 5 000 filmer, inte ett träffresultat – det fanns ingen assertion på resultatet i originalet heller.
2. **Test 1–4 och 7 har inga hårda tidsgränser.** De skriver ut `PERF`-rader; bara beteendet assertas. Det var avsiktligt i fas 8.5.1: en trög emulator skulle göra trösklar flakiga.

---

## 3. Vad som är nytt eller omformulerat

- **Kommentarer och KDoc** är nya (originalets kommentarer går inte att återställa ur bytekod). De förklarar syftet och att filen återställs i 10.11c.
- **Formuleringar** är Kotlin-idomatiska där bytekoden bara visar semantik, t.ex. `repeat(warmups) { … }` i stället för en `while`-loop, `buildSet { … }` i stället för en explicit `SetBuilder`, `map { … }` i stället för `mapTo(ArrayList(…))`. Samma data, samma ordning, samma antal.
- **`runOnce` är utbruten som privat metod** i stället för att ligga som en statisk hjälpfunktion med `this`-parameter; bytekoden visar att den ursprungligen var en privat funktion i klassen (`home_rows_leave_the_composing_thread$runOnce`), så det matchar.
- **`report` byggs med strängmall** där originalet kedjade `+`-uttryck (`"PERF " + label + " median=" + …`); utskriften är teckenidentisk (`median=…ms p90=…ms min=…ms max=…ms n=…`) och median/p90/min/max räknas på samma sätt (sorterad lista, `size / 2`, index `(n-1) * 0.9`).
- **`XtreamConnectionTester`-lambdan ignorerar sin parameter** och svarar ett fast konto, precis som originalet (`test(PlaylistSource)` returnerade `XtreamAccount("testuser", "Active", true, false)` oavsett indata).
- **`HarnessRepository`/dekoratören** är skrivna mot dagens `ContentRepository`-gränssnitt. Originalet kompilerades mot samma gränssnitt (klassen är från 14:34 samma dag), så ingen anpassning till nya signaturer har behövts; `guide` har fortfarande en default i gränssnittet och `HarnessRepository` overridar den som förut.

Inga nya förväntningar har lagts till: varje assertion, meddelande, storlek, tidsgräns och utskriftsetikett kommer från den kompilerade klassen.

---

## 4. Testernas innehåll

| # | Test | Vad det gör | Vad det assertar |
|---|---|---|---|
| 1 | `buildHomeRows scales with the catalog size` | Bygger hemrader för 100/500/1 000/5 000 titlar med 10 favoriter, samt 5 000 titlar med 0/20/200 favoriter; skriver `PERF buildHomeRows titles=… favourites=…` | `the harness returned rows` – raderna är inte tomma |
| 2 | `buildHomeRows is re-run when only the favourites change` | Bygger en gång med 10 favoriter och en gång efter att en film lagts till (11) vid 1 000 titlar | Inget utöver två `PERF`-rader; mäter att en favoritändring inte kollapsar bygget |
| 3 | `home rows leave the composing thread` | Jämför `buildHomeRows` på anropstråden (`UI-thread build`, etiketten från 8.5.2C) med 30 riktiga `HomeRowsController.submit`-körningar; mäter submit-kostnad och total tid till publicerade rader | `the controller published the rows`; `withTimeout(20 000)` runt väntan på att `rowsInput` blir snapshotet |
| 4 | `local stores read during composition` | 200 favoriter → `FavoritesStore.load`; 20 fortsätt-titta-poster → `ContinueWatchingStore.resumable` och `.load`; `CatalogSettings` intervall + tre sorteringar. Skriver även payloadens teckenantal | Inget; mäter läskostnaden på kompositionstråden |
| 5 | `library view models are not kept for profiles that were left` | Componerar `LibraryScreen` i `ProfileViewModelHost` med egen `ViewModelStoreOwner`, byter profil a → b → c via `mutableStateOf`, väntar in varje läge och läser `ViewModelStore`s interna map via reflektion | Ingen nyckel får innehålla `library_`; högst en nyckel får stanna (`profile_view_model_stores`) |
| 6 | `reopening a profile reads its catalogues from the stored copy` | `CachedContentRepository` över en dekoratör med 5 000 filmer, `CatalogCache` i tempkatalog: första hämtningen, sedan 30 återöppningar | `assertEquals(5000, …items.size)` både första gången och vid varje återöppning; `PERF profile reopen movies=5000 from stored copy` |
| 7 | `catalog filter and sort pass over a large catalog` | 5 000 filmer, 50 favoriter, sökord `Film 12`; 5 uppvärmningar + 30 mätningar av filter+sort-svepet | Inget; mäter svepets kostnad |

Hjälpmetoder: `channels/movies/series/continueEntries/favoriteKeys` (seedning), `timeBuildHomeRows` (5 + 30), `timeMillis` (10 + 200), `report`, `storeKeys` (reflektion över `ViewModelStore`), `settle`, `pass`, `runOnce`, samt `HarnessRepository`.

---

## 5. Verifiering

### 5.1 Riktad körning

```
~/gradle-lowmem.sh testDebugUnitTest --no-build-cache \
  --tests 'com.northstream.tv.perf.PerformanceBaselineTest'
BUILD SUCCESSFUL in 44s
tests="7" skipped="0" failures="0" errors="0"
```

Alla sju testfall körs och går igenom; `PERF`-raderna skrivs som väntat, t.ex.:

```
PERF buildHomeRows titles=5000 favourites=10 median=8.515ms p90=10.443ms min=7.148ms max=19.468ms n=30
PERF homeRows submit on the UI thread titles=5000 median=0.092ms p90=0.138ms …
PERF ViewModelStore fields=map:java.util.Map
PERF viewmodels after profile c: [profile_view_model_stores] pane_nodes=0
PERF profile reopen movies=5000 from stored copy median=10.877ms …
PERF ContinueWatchingStore payload chars=2942
PERF catalog filter+sort 5000 items median=1.644ms …
```

Siffrorna är dagens mätvärden på den här maskinen och ska inte jämföras med 8.5.1:s tabeller; de är informativa.

### 5.2 Hela sviten (rensade resultat, `--no-build-cache`)

```
rm -rf app/build/test-results/testDebugUnitTest app/build/reports/tests
~/gradle-lowmem.sh testDebugUnitTest --no-build-cache
BUILD SUCCESSFUL in 2m 30s
```

| Mått | Värde |
|---|---|
| Testklasser | **92** |
| Tester | **689** |
| `<testcase>`-noder | 689 |
| Skippade | 0 |
| Fel / errors | **0 / 0** |

Det är exakt det förväntade resultatet: 682 från 10.11 + de sju återställda testerna.

### 5.3 Korsverifiering

| Källa | Antal | Avvikelser |
|---|---|---|
| `@Test` i `app/src/test/java` | 689 i 92 filer | – |
| Kompilerade `*Test.class` | 92 | alla har en XML |
| Resultatfiler `TEST-*.xml` | 92 | alla har en källklass |
| Summa `tests`-attribut | 689 | lika med antalet `<testcase>` |

Ingen klass saknar resultat, ingen XML saknar klass. Logg: `artifacts/qa/fas1011c-full-suite.log`.

---

## 6. Git-status

| Post | Värde |
|---|---|
| HEAD | `2914281` (oförändrad – ingen commit) |
| Staging | tom (`git diff --cached` ger inget) |
| Nya filer i fasen | `app/src/test/java/com/northstream/tv/perf/PerformanceBaselineTest.kt`, `docs/phase-10.11c-report.md`, `artifacts/qa/fas1011c-full-suite.log` |
| Katalogen i Git | `?? app/src/test/java/com/northstream/tv/perf/` – **inte ignorerad** (`git check-ignore` ger ingen träff), alltså versionshanteringsbar så snart den läggs till |
| Produktionskod | oförändrad – `find app/src/main -newermt <fasstart>` ger inga träffar |
| Andra tester | oförändrade |

Katalogen är medvetet **inte** staged: fasen tillåter ingen staging. Att den syns som `??` (och inte som ignorerad) är kvittot på att den nu ligger inom versionshanteringens räckvidd – nästa `git add app/src/test/java/com/northstream/tv/perf` tar med den.

---

## 7. Kvarstående begränsningar

1. **Källtexten är rekonstruerad, inte återställd.** Beteende, data, assertioner, meddelanden, tidsgränser och utskriftsformat matchar den kompilerade klassen; kommentarer och några språkliga uttryck är nya.
2. **Mätvärdena är nya.** De sex `PERF`-tabellerna i `docs/phase-8.5.1-performance-baseline.md` kommer från en annan körning och kan inte återskapas exakt.
3. **Ingen APK byggdes och inga enheter användes** – det låg utanför fasens skyddsräcken och behövs inte för en renhetstest som körs i Robolectric.
4. **Test 7 mäter ett tomt träffresultat** (gruppfiltret matchar aldrig seedade filmer). Det är originalets beteende och behållet; om någon vill att probe faktiskt ska filtrera fram träffar är det en egen, dokumenterad ändring.
