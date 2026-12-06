# Fas 11.0 – rapport: favoritmarkera grupper i Live-TV, Filmer och Serier

Implementation, tester, motprov, APK-information och kvarvarande begränsningar.
Ingen commit eller push har gjorts; inga filer är stagingade. HEAD är fortfarande
`e2cfddb` och `PerformanceBaselineTest.kt` är orörd.

---

## 1. Vad som byggdes

| Krav | Lösning |
| --- | --- |
| Favoritgrupper först, per område | Delad `orderGroups(...)` som gör en **stabil partition** av grupplistan |
| Ursprunglig ordning bevarad | `partition` behåller providerns inbördes ordning i båda halvorna; ingen `sortedBy` |
| Live/Filmer/Serier separata | Befintlig `GroupScope` (`live`/`vod`/`series`) är en del av nyckeln; ingen ny lagring |
| Separat per profil | Befintlig `FavoritesStore`, nyckel `favorites_<sourceId>` – oförändrad |
| Individuella favoriter orörda | Samma lagring, men `group:`-prefix skilt från `live:`/`vod:`/`series:`; inga delade strukturer |
| Stjärna per grupp på mobil | Stjärna i gruppchipet med egen 44 dp träffyta, skild från etikettens filtrering |
| Stjärna på TV med tydlig fokus | `GroupFavoriteStar` som **eget fokusmål** bredvid raden, 44 dp, vit fokusram |
| Fokus bevarat efter omordning | `LaunchedEffect(favorites)` scrollar till gruppens nya index och återger fokus till stjärnan/pillen |
| Vald grupp och innehåll oförändrade | Stjärnan rör aldrig `uiState.category`; filtrering sker på namn |
| Ingen spelar-/EPG-ändring | Inga filer under `playback/`, `player/` eller `data/epg/` är ändrade |
| applicationId/version/signering | Oförändrade (se §5) |

### 1.1 Gruppidentitet

Oförändrad enligt inventeringen: `group:<scope>|<namn>` via `GroupKey`.
Namnet är den enda identitet som finns i M3U (`group-title`), Xtream (`category_name`) och på
varje objekt (`groupTitle`), så ingen ny datamodell eller migrering behövdes.

**Dokumenterad begränsning:** byter panelen namn på en grupp följer favoritstatus **inte** med till
det nya namnet. Den gamla nyckeln ligger kvar i `SharedPreferences` som en föräldralös nyckel utan
att renderas eller krascha; återkommer det gamla namnet återfår gruppen sin stjärna automatiskt.
Inget alias- eller migreringssystem infördes medvetet (det skulle kräva ett kategori-id som M3U
inte har).

**Dubbletter:** appens gruppmodell slår redan ihop kategorier med samma namn inom ett område
(`distinct()` på namn i alla fyra gruppfält). En stjärna gäller därför hela den sammanslagna raden,
konsekvent med vad som visas – och en stjärna i Live-TV kan aldrig påverka Filmer/Serier eftersom
`scope` ingår i nyckeln.

---

## 2. Ändrade och nya filer

### Nya produktionsfiler

| Fil | Innehåll |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/GroupOrder.kt` | `orderGroups(groups, scope, favorites)` (stabil partition) och `groupFavoriteKey(scope, name)` |
| `app/src/main/java/com/northstream/tv/ui/library/GroupFavoriteStar.kt` | 44 dp stjärna som eget D-pad-mål, fokusram, `contentDescription`, valfri `FocusRequester` |

### Ändrade produktionsfiler

| Fil | Ändring |
| --- | --- |
| `ui/library/LivePane.kt` | Ordnad grupplista (`orderedGroupNames`), stjärna per rad, fokus/scroll-återställning efter toggle (både stjärna och "Spara gruppen"-pill) |
| `ui/library/CatalogPane.kt` | Samma för Filmer och Serier (delad `CategoryRow` används oförändrad som etikett) |
| `ui/mobile/MobileComponents.kt` | `MobileFilterChip` med valfri stjärna (`starred`, `onToggleStar`, `starTestTag`, `labelTestTag`); etiketten behåller sin egen klickyta |
| `ui/mobile/MobileLiveScreen.kt` | Ordnade livechips + stjärna per grupp |
| `ui/mobile/MobileCatalogScreen.kt` | Ny parameter `groupScope`, ordnade chips + stjärna (Filmer/Serier) |
| `ui/mobile/MobileLibraryScreen.kt` | Skickar `GroupScope.MOVIES` / `GroupScope.SERIES` till katalogskärmarna |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | `group_favorite_add` / `group_favorite_remove` (tillgänglighetsbeskrivning för stjärnan) |

`FavoritesStore.kt`, `CatalogCache`, parsers, Spelare, EPG, `FavoritesPane` (Favoriter-genvägarna),
`GroupSavePill` och `PerformanceBaselineTest.kt` är **inte** ändrade.

---

## 3. Nya tester och motprov

### Nya testfiler

| Fil | Tester |
| --- | --- |
| `ui/library/GroupOrderTest.kt` | 7 rena enhetstester för sorteringen och nyckelbygget |
| `data/local/GroupFavoriteStorageTest.kt` | 4 lagringstester: alla tre områden, omstart, profil, borttagen/återkommande grupp, individuella favoriter |
| `ui/GroupFavoriteOrderTest.kt` (TV) | 6 Robolectric/Compose-tester: live-, film- och serieordning, vald grupp oförändrad, DPAD-fokus kvar efter omordning, live-stjärna påverkar inte filmraden, saknad grupp |
| `ui/mobile/MobileGroupFavoriteTest.kt` | 8 tester: stjärntryck väljer inte grupp, etikettryck väljer (och stjärnar inte), favorit först i alla tre områden, områdesisolering, saknad grupp |

### Motprov som ingår

* **Stjärnan får inte välja gruppen:** `state.category` är `null` efter stjärntryck (mobil, både live
  och filmer), och Live-TV visar fortfarande alla kanaler efter stjärnmärkning (TV).
* **Etiketten får inte stjärna:** `toggled.isEmpty()` efter etikettryck.
* **Områdesisolering:** en sparad live-grupp lämnar film- och serierailen i providerordning
  (enhetstest + både TV- och mobiltest).
* **Andra profilen:** lagringstestet läser samma nyckel för `other` och får nej.
* **Vald grupp oförändrad:** serietestet på mobil visar att "Nordiskt drama" förblir vald och
  filtrerad (2 av 6) när "Kriminal" stjärnmärks.
* **Individuella favoriter:** stjärnmärkning av grupper ändrar inte `live:`/`vod:`/`series:`-mängderna.
* **Borttagen grupp:** nyckeln är inert, listan är oförändrad, och en återkommande grupp blir först.

### Testmatris (inventeringens 17 punkter)

| # | Krav | Täcks av | Status |
| --- | --- | --- | --- |
| 1 | Live-grupp favorit/av | `GroupFavoriteOrderTest`, `MobileGroupFavoriteTest`, `GroupOrderTest` | ✅ |
| 2 | Film-grupp favorit/av | `GroupFavoriteOrderTest`, `MobileGroupFavoriteTest` | ✅ |
| 3 | Serie-grupp favorit/av | `GroupFavoriteOrderTest`, `MobileGroupFavoriteTest` | ✅ |
| 4 | Favoriter först i varje område | alla fyra nya filer | ✅ |
| 5 | Ursprunglig ordning bevarad | `GroupOrderTest` (båda halvorna) + UI-tester | ✅ |
| 6 | Överlever omstart/återläsning | `GroupFavoriteStorageTest` (ny butik) | ✅ |
| 7 | Isoleras per profil | `GroupFavoriteStorageTest`, befintliga profil-/favorittest | ✅ |
| 8 | Isoleras mellan områdena | `GroupOrderTest`, `GroupFavoriteStorageTest`, UI-tester | ✅ |
| 9 | Dubbletter av gruppnamn | `GroupOrderTest` (en grupp) + befintlig modell (`distinct()`) | ✅ |
| 10 | Borttagen grupp kraschar inte | `GroupOrderTest`, `GroupFavoriteStorageTest`, UI-tester | ✅ |
| 11 | Återkommande grupp får stjärnan | `GroupOrderTest`, `GroupFavoriteStorageTest` | ✅ |
| 12 | M3U och Xtream | `M3uParserTest` (ordning/dubbletter) + UI ovan; M3U ger bara Live i appen | ✅ (Live) |
| 13 | Vald grupp förblir vald | TV- och mobiltester + emulator-QA | ✅ |
| 14 | Individuella favoriter orörda | `GroupFavoriteStorageTest`, `GroupFavoritesTest` (befintlig) | ✅ |
| 15 | Mobil tryck och svep | `MobileGroupFavoriteTest`; svep oförändrat (stjärnan konsumerar inga drag) | ✅ |
| 16 | TV DPAD/OK/fokus | `GroupFavoriteOrderTest` (fokus kvar efter omordning) | ✅ automatiskt; se §6 om emulatorn |
| 17 | Profilbyte visar rätt grupper | lagringstest + emulator-QA (profilbyte) | ✅ |

Inga befintliga tester är ändrade eller försvagade.

---

## 4. Testresultat

| Körning | Kommando | Resultat |
| --- | --- | --- |
| Riktade tester | `testDebugUnitTest --no-build-cache --tests …` (6 klasser) | **43 tester, 0 fel** |
| Hela sviten, rensade resultat | `rm -rf app/build/test-results/testDebugUnitTest` + `testDebugUnitTest --no-build-cache` | **750 tester, 100 klasser, 0 fel, 0 errors, 0 skippade** – `BUILD SUCCESSFUL in 4m 44s` |
| Efter städning av en oanvänd testimport | omkörning av `MobileGroupFavoriteTest` + `GroupFavoriteOrderTest` | **BUILD SUCCESSFUL in 36s** |

Sviten växte från 725 tester/96 klasser till 750/100 (+25 tester i de fyra nya klasserna). Inga
tester skippades och ingen existerande test ändrades.

---

## 5. APK

| Post | Värde |
| --- | --- |
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | **16 802 103 byte** |
| SHA-256 | `67fa1d6ee7256fe815d84b8b94ab8d8f727107d2a4e785d33b93f77db7ed1fe3` |
| Package | `com.northstream.tv` (oförändrat) |
| versionCode / versionName | **5 / 2.0.0** (oförändrat, ingen höjning) |
| Signerare | `CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE` |
| Certifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (samma som tidigare) |
| Byggkommando | `~/gradle-lowmem.sh assembleDebug --no-build-cache` |

Signeringen verifierades med `apksigner verify --print-certs` och versionen med
`aapt dump badging` i build-tools 34.0.0.

---

## 6. Emulator-QA

Båda emulatorerna körde samma APK (`install -r`, data intakt): mobil `emulator-5554`
(1080×2400) och TV `emulator-5558` (1920×1080; efter en omstart under den kompletterande QA:n
`emulator-5556`, se "Kompletterande QA" nedan). Profilerna är de lokala QA-profilerna
(`Xteam · qa` mot `10.0.2.2:8089` och M3U WAV mot `:8091`).

### Verifierat på mobil

| Moment | Resultat | Skärmdump |
| --- | --- | --- |
| Live-TV: stjärna per gruppchip | ☆/★ renderas i varje chip | `artifacts/qa-mobile-live3.png` |
| Stjärntryck på "Nyheter" | Gruppen blir ★ först; listan visar fortfarande 14 av 14, ingen grupp vald | `artifacts/qa-mobile-live-starred.png` |
| Filmchips | Stjärna per grupp; "Drama" ★ först, "Action" ☆ | `artifacts/qa-mobile-movies.png`, `artifacts/qa-mobile-movie-starred.png` |
| Seriechips | "Kriminal" ★ först medan "Nordiskt drama" förblir vald och filtrerad (2 av 6) | `artifacts/qa-mobile-series-starred.png` |
| Etikettryck på "Sport" | Gruppen väljs (blå), stjärnan står kvar som ☆, listan filtreras till 3 av 14 | `artifacts/qa-mobile-group-selected2.png` |
| Omstart | Live: ★ Nyheter först, film: ★ Drama först, serier: ★ Kriminal först | `artifacts/qa-mobile-restart-live.png`, `artifacts/qa-mobile-movies-restart.png`, `artifacts/qa-mobile-series-restart.png` |
| Individuell kanalfavorit | "NORDISK 1" blir ★ utan att gruppordningen ändras | `artifacts/qa-mobile-channel-star.png` |
| Profilbyte | M3U-profilen öppnas med egna data (inga stjärnor), tillbaka till Xtream visar ★ Nyheter och ★ NORDISK 1 kvar | `artifacts/qa-mobile-m3u-profile.png`, `artifacts/qa-mobile-profile-switch-back.png` |

Horisontell **svepning** i denna tabell utfördes inte som gest. Den verifierades senare som verklig
svepgest i alla tre flikar, se "Kompletterande QA" nedan.

### Verifierat på TV

| Moment | Resultat | Skärmdump |
| --- | --- | --- |
| Live-TV: stjärna per rad | ☆ per grupprad, "Alla grupper"/"Favoriter" oförändrade | `artifacts/qa-tv-live2.png` |
| Stjärnmärkning av "Nyheter" | Nyheter flyttar först med ★; övriga behåller providerns ordning | `artifacts/qa-tv-starred.png` |
| Filmer | "Komedi" ★ först, övriga ☆ i providerordning | `artifacts/qa-tv-movies-starred.png` |
| Serier | "Komediserie" ★ först, övriga ☆ | `artifacts/qa-tv-series-starred.png` |
| Gruppval | "Sport" får blå markering, "Spara gruppen"-pillen visas, listan filtreras till 3 av 14 | `artifacts/qa-tv-group-selected.png` |
| Omstart | ★ Nyheter kvar först i Live-listan | `artifacts/qa-tv-restart-live.png` |
| EPG/guide | Programrader, "PÅGÅR"-markering och tidslinje renderas oförändrat i Live-vyn | `artifacts/qa-tv-live2.png`, `artifacts/qa-tv-restart-live.png` |

**DPAD-fokus** i tabellen ovan är resultat av musklick. Den riktiga fokusvägen med
fjärrkontrollstangenter kartlades senare och verifierades manuellt i Live-TV, Filmer och Serier,
se "Kompletterande QA" nedan. Ingen fysisk enhet har testats.

### Kompletterande QA – verklig DPAD och verkliga svep

Körd 2026-12-06 på samma APK (`67fa1d6e…`) och samma data, **utan kodändringar**. TV:n var
`emulator-5556` (1920×1080) efter en omstart (se "Fel under QA:n"), mobilen `emulator-5554`
(1080×2400, skärmdump 900×2000 → bildkoordinater × 1,2). Favoritlagret lästes dessutom direkt ur
appens `shared_prefs/northstream_favorites.xml` (`run-as`) som oberoende bevis på vad som sparats.

#### TV – verklig DPAD (Live-TV)

Startpunkt: appen startad, profilen "QA Xtream" (`10.0.2.2:8089`) öppnad, railposten Live-TV vald;
fokus låg på första kanalraden i guide-rutnätet.

| Steg | Tangent | Resultat |
| --- | --- | --- |
| 1 | LEFT | fokus till railen |
| 2 | RIGHT | fokus på "TV-guide" |
| 3 | DOWN | "Kanal upp" |
| 4 | DOWN | gruppfiltret; IME öppnas |
| 5 | BACK | IME stängs, fokus ligger kvar i filtret (inget lämnar vyn) |
| 6 | DOWN ×3 | "Nyheter" |
| 7 | RIGHT | gruppens stjärna får vit fokusram |
| 8 | OK | ★→☆, fokus kvar på stjärnan; listan i providerordning |
| 9 | DOWN ×4 | "Sport" (4:e gruppen) |
| 10 | RIGHT | Sports stjärna |
| 11 | OK | Sport flyttar **först** med ★; övriga behåller ordning (Nyheter, Film & Serier, Barn); fokus kvar på samma stjärna |
| 12 | OK | ☆, Sport tillbaka i providerordning; fokus kvar |
| 13 | LEFT | tillbaka till gruppraden |
| 14 | OK | gruppen väljs (blå markering, "Spara gruppen", 3 av 14 kanaler); stjärnan förblir ☆ |

Skärmdumpar: `artifacts/qa2-tv-group-focus.png`, `qa2-tv-star-focus.png`, `qa2-tv-star3.png`,
`qa2-tv-star3-on.png`, `qa2-tv-unstar-sport.png`, `qa2-tv-select-row.png`.

#### TV – verklig DPAD (Filmer)

Startpunkt: biblioteket → Favoriter → genvägen "Till filmer". Genvägen öppnades med touch, och
touch flyttar inte Compose-fokus, så fokusvägen kartlades steg för steg i stället för att gissa:
UP gav fokus på "Alla"; RIGHT från "Alla" gick till affischrutnätet ("Alla" har ingen stjärna);
LEFT från rutnätet gick tillbaka till grupplistan och landade på **Komedis stjärna**, som då
expanderar till en rad med "Ta bort gruppen" och ★.

| Steg | Tangent | Resultat |
| --- | --- | --- |
| 1 | OK (på Komedis stjärna) | ★→☆; Komedi flyttar från 1:a till 5:e plats (Action, Drama, Dokumentär, Komedi, Sci-Fi); fokus kvar på samma stjärna; favoritposten för filmgruppen Komedi (`group:vod` + namn) försvinner ur favoritfilen |
| 2 | OK | ☆→★; Komedi först igen; fokus kvar; nyckeln tillbaka i favoritfilen |
| 3 | LEFT | tillbaka till gruppraden |
| 4 | OK | Komedi väljs ("1 av 12"); stjärnan förblir ★, favoritfilen oförändrad |
| 5 | BACK | biblioteket lämnas till profillistan |

Skärmdumpar: `artifacts/qa2-tv-filmer-unstar.png`, `qa2-tv-filmer-restar.png`,
`qa2-tv-filmer-select.png`, `qa2-tv-filmer-back.png`; gruppordningen lästes dessutom med
`uiautomator dump` (Alla, Komedi, Action, Drama, Dokumentär, Sci-Fi → efter avmarkering Alla, Action,
Drama, Dokumentär, Komedi, Sci-Fi → efter om-markering Alla, Komedi, …).

#### TV – verklig DPAD (Serier)

Startpunkt: railen → OK på "Serier"; fokus på "Alla" (6 av 6); ordning: Komediserie ★, Nordiskt
drama, Kriminal, Dokumentärserie.

| Steg | Tangent | Resultat |
| --- | --- | --- |
| 1 | DOWN ×4 | "Dokumentärserie" |
| 2 | RIGHT | gruppens stjärna får vit fokusram |
| 3 | OK | ★; Dokumentärserie flyttar från 4:e till 2:a plats (efter Komediserie); fokus kvar på samma stjärna |
| 4 | OK | ☆; tillbaka till 4:e plats; fokus kvar |
| 5 | LEFT | tillbaka till gruppraden |
| 6 | OK | gruppen väljs ("1 av 6"); stjärnan förblir ☆ |

Skärmdumpar: `artifacts/qa2-tv-series-row.png`, `qa2-tv-series-star.png`,
`qa2-tv-series-star-on.png`, `qa2-tv-series-unstar.png`, `qa2-tv-series-selected.png`.

#### TV – BACK och övrig DPAD

* BACK utan IME lämnade biblioteket till profillistan (Live-TV och Filmer provat); med IME öppen
  stängde BACK bara tangentbordet och vyn låg kvar.
* UP/DOWN flyttar mellan rader, RIGHT på en grupprad går till stjärnan, RIGHT på "Alla" går till
  affischrutnätet och LEFT från rutnätet går tillbaka till gruppen/stjärnan. Ingen fokusfälla
  återstår i något av de tre områdena.
* Ingen tangent orsakade oavsiktlig favorit- eller gruppändring utöver de avsedda stegen.

#### Mobil – verkliga svep (chipraden)

Svepen gjordes som riktiga gester med `adb shell input swipe` i chipraden; y anges i
enhetspixlar (1080×2400). Favoritfilen lästes efter varje moment.

| Flik | Gest | Resultat |
| --- | --- | --- |
| Live-TV | `input swipe 850 654 150 654 300` ×3 | raden rullar från Alla/Favoriter/Nyheter/Sport till Sport/Film & Serier/Barn/Dokumentär/Musik; alla grupper nås |
| Live-TV | `input swipe 200 654 900 654 300` ×3 | tillbaka till Alla först |
| Filmer | `input swipe 850 809 150 809 300` / omvänt | fler grupper (Dokumentär, Komedi, Sci-Fi) och tillbaka; "Alla" vald (12 av 12) hela tiden |
| Serier | `input swipe 850 809 150 809 300` / omvänt | Kriminal, Nordiskt drama, Dokumentärserie, Komediserie nås och "Alla" (6 av 6) ligger kvar |

Under alla svep låg vald grupp och stjärnstatus stilla: Live-TV behöll "Sport" vald (3 av 14) och
"Nyheter" som ★; Filmer behöll "Alla" och endast "Drama" som ★; Serier behöll "Alla" och
"Kriminal" som ★. Ingen svepning aktiverade en stjärna eller valde en grupp.

Tryckprov efter svepen:

| Område | Tryck | Resultat |
| --- | --- | --- |
| Filmer | stjärnan på "Action" | endast favorit: "Action" blir ★ och flyttar först, rubriken ligger kvar på 12 av 12; favoritposten för filmgruppen Action (`group:vod` + namn) tillkommer |
| Filmer | etiketten "Action" | gruppen väljs (4 av 12), stjärnan står kvar som ★, favoritfilen oförändrad |
| Serier | stjärnan på "Nordiskt drama" | endast favorit: ★ och gruppen flyttar först, rubriken ligger kvar på 6 av 6 |
| Serier | etiketten "Kriminal" | gruppen väljs (2 av 6), stjärnan står kvar som ★ |

Skärmdumpar: `artifacts/qa3-phone-live.png`, `qa3-phone-swipe-left1.png`,
`qa3-phone-swipe-left2.png`, `qa3-phone-swipe-right1.png`, `qa3-phone-movies.png`,
`qa3-phone-movies-left.png`, `qa3-phone-movies-right.png`, `qa3-phone-movies-startap.png`,
`qa3-phone-movies-labeltap.png`, `qa3-phone-series.png`, `qa3-phone-series-left.png`,
`qa3-phone-series-right.png`, `qa3-phone-series-startap.png`, `qa3-phone-series-labeltap.png`.
Efter testet återställdes mobilens favoriter till utgångsläget (Drama, Nyheter, Kriminal) genom att
avmarkera Action och Nordiskt drama (`artifacts/qa3-phone-restored.png`).

#### Fel under QA:n

1. **TV-emulatorn kraschade två gånger** under den kompletterande QA:n (processen försvann;
   ingen OOM-post i loggen). Den startades om headless på port 5556 med
   `-gpu swiftshader_indirect`; APK och appdata fanns kvar och QA:n fortsatte. `-gpu off`
   segfaultade direkt och användes inte. Inget produktfel.
2. **Ett blindt försök** (DOWN ×5 + RIGHT + OK utan kartlagd fokusväg) valde Komedi i stället för
   att stjärnmärka Sci-Fi. Det var ett testfel: fokus låg inte på "Alla" från början. Efter att
   fokusvägen kartlagts med skärmdumpar gick hela sekvensen igenom. Ingen kod ändrades.
3. **Oavsiktlig dialog:** ett felslag öppnade "Ta bort profilen?". Dialogen avbröts med OK, inget
   raderades och profilen är kvar.
4. För att minska belastningen på den instabila TV-emulatorn verifierades gruppordningen delvis med
   `uiautomator dump` och favoritfilen i stället för enbart skärmdumpar; resultaten stämmer med
   skärmdumparna.

#### Kodändringar och APK

Ingen kod ändrades och inga tester lades till eller ändrades under den kompletterande QA:n.
APK:n är densamma: 16 802 103 byte, SHA-256
`67fa1d6ee7256fe815d84b8b94ab8d8f727107d2a4e785d33b93f77db7ed1fe3`, byggd 2026-12-06 20:57 UTC.
Testresultatet från §4 (750 tester, 0 fel) gäller oförändrat.

### Iakttagelse utanför ändringen

De lokala QA-strömmarna kan inte spelas upp i emulatorn ("Alla 2 format … nekades"), vilket är
samma beteende som före fas 11.0 och beror på testserverns strömmar – inte på denna ändring.
Uppspelningslogiken är orörd.

---

## 7. Kvarvarande begränsningar

1. **Namnbyten:** en omdöpt grupp tappar sin stjärna; återkommer namnet återställs den. Ingen
   aliasmigrering (skulle kräva kategori-id som M3U saknar).
2. **Dubbletter:** två panelkategorier med identiskt namn är redan en rad och delar stjärna.
3. **Vald grupp** är fortfarande sessionstillstånd (som före fas 11.0), inte persisterad över
   processterminering.
4. **M3U** ger bara Live-TV i appen; film-/seriegrupper är Xtream-only.
5. **TV-fokus på stjärnan** är verifierat både automatiskt (`GroupFavoriteOrderTest`) och manuellt
   med riktiga DPAD-tangenter på TV-emulatorn (se §6); en fysisk fjärrkontroll har inte testats.
6. Ingen fysisk enhetstestning har gjorts.

---

## 8. Skyddsregler – kvittens

* Inga commits, inga pushar, inget stagingat.
* `PerformanceBaselineTest.kt` orörd.
* `applicationId`, signeringsnyckel och version oförändrade (versionCode 5 / versionName 2.0.0).
* Ingen spelar- eller EPG-logik ändrad.
* Inga orelaterade ändringar; endast filerna i §2.
* Den kompletterande QA:n ändrade ingen kod och inga tester; APK-hash och testresultat är därför
  oförändrade (§6).
* `git status` visar fortfarande bara de tidigare kända posterna: 8 modifierade produktionsfiler,
  6 nya käll-/testfiler, `artifacts/`, `docs/phase-11.0-inventory.md`, `docs/phase-11.0-report.md`,
  `docs/screenshots/` och `release/NorthStreamTV-2.0.0.apk.sha256`. Inget är stagingat och HEAD är
  kvar på `e2cfddb`.
