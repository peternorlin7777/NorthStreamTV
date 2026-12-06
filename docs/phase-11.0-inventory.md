# Fas 11.0 – inventering: favoritmarkera grupper i Live-TV, Filmer och Serier

Strikt read-only. Inga produktionsfiler, tester, resurser, byggfiler eller Git-tillstånd har
ändrats; ingen APK har byggts och ingen commit/push gjorts. Endast denna rapport är ny.
HEAD är `e2cfddb` ("Add verified NorthStream TV 2.0.0 release APK [skip ci]").

Ingen testkörning har gjorts i denna fas (den är read-only och kräver ingen). Senast kända resultat
från fas 10.16 är 725 tester / 96 klasser / 0 fel; det är **inte** omkört här.

---

## 1. Huvudfynd (läs detta först)

**Gruppfavoriter finns redan – för TV-appens tre gruppfält.** Fas 9.x/10.x lade in
`FavoriteKind.GROUP`, `GroupScope`, `GroupKey`, `GroupSavePill` och en egen sektion i Favoriter.
Det som faktiskt saknas för fas 11.0 är:

| Krav i fas 11.0 | Nuläge |
| --- | --- |
| Favoritmarkera/avmarkera grupp, Live-TV | **Klart** (TV): stjärna i raden + pill under vald grupp |
| Favoritmarkera/avmarkera grupp, Filmer | **Klart** (TV): samma mekanism, `GroupScope.MOVIES` |
| Favoritmarkera/avmarkera grupp, Serier | **Klart** (TV): samma mekanism, `GroupScope.SERIES` |
| Favoritgrupper **före** övriga grupper | **Saknas helt** – gruppfälten visar providerns ordning oförändrad |
| Ursprunglig ordning bevaras inom kategorierna | Gäller idag, men ingen sortering finns att bevara den igenom |
| Stjärna per grupp på **mobil** | **Saknas helt** – mobilens gruppchips har ingen stjärna och inget sätt att spara en grupp |
| Fokusbevarande vid omordning (TV) | **Saknas** – ingen omordning sker idag, så ingen fokusåterställning finns |
| Separata listor per område och profil, överlevnad efter omstart | **Klart** i lagringen (se §7–§8) |
| Individuella favoriter orörda | **Klart** – separata nyckelprefix, ingen delad struktur |

Slutsats: fas 11.0 blir i praktiken **sortering + mobil gränssnitt + fokusbevarande + tester**, inte
en ny lagringsmodell. Det är den lägsta risken och bevarar alla tidigare godkända funktioner.

---

## 2. Hur grupper skapas

### 2.1 Modellen

| Typ | Fil:rad | Fält |
| --- | --- | --- |
| `Category` | `data/model/Playlist.kt:33-37` | `id`, `name`, `kind` (`StreamKind`) |
| `Channel` | `Playlist.kt:44-63` | `groupTitle` (default `"—"`) |
| `Movie` | `data/model/Content.kt:12-38` | `groupTitle` (default `"—"`) |
| `SeriesSummary` | `Content.kt:40-52` | `groupTitle` (default `"—"`) |

Varje katalog är `Catalog<T>(categories, items)` (`Content.kt:7-10`). **Inget objekt bär
kategori-id** – bara gruppens *namn* i `groupTitle`. Kategori-id:t finns bara i `Category.id` och
används inte av något gränssnitt.

### 2.2 M3U

`M3uParser.kt:105-112`: kategorierna byggs ur kanalernas `groupTitle` i den ordning grupperna
först dyker upp (`distinct()`), och `Category.id = "group_<position>"`. Id:t är alltså **positionellt
och instabilt** vid omordning; namnet är det enda stabila. En M3U-profil ger bara Live-TV –
`M3uPlaylistRepository` har endast `loadPlaylist` (`data/m3u/M3uPlaylistRepository.kt:23`), inga
film- eller serieanrop.

### 2.3 Xtream

`XtreamParser.parseCategories` (`data/xtream/XtreamParser.kt:96-104`) behåller providerns ordning
och sätter `Category.id` = panelens `category_id`, `name` = `category_name`. Kanaler/filmer/serier
får sedan `groupTitle` via `category_id → category_name`-kartan (`XtreamParser.kt:118` m.fl.).
Panelen kan alltså ha ett stabilt kategori-id, men **det når aldrig fram till objekten** – bara
namnet gör det.

### 2.4 Cache

`CachedContentRepository` skriver/ läser gruppnamnet som kolumn 3 i varje rad
(`encodeChannel`/`decodeChannel`, `encodeMovie`/`decodeMovie`, serie-motsvarigheten) och
`CatalogCache` sparar `K`-rader med `Category(id, name, kind)` (`local/CatalogCache.kt:219-242`,
`337-343`). Efter en omladdning från disk är gruppidentiteten alltså fortfarande namnet – cachen
inför ingen ny identitet.

---

## 3. Gruppidentitet – analys och rekommendation

### 3.1 Dubbletter av gruppnamn

Alla tre gruppfält gör `categories.map { it.name }.distinct()` innan de renderas
(`LivePane.kt:167`, `CatalogPane.kt:141-143`, `MobileLiveScreen.kt:75-77`,
`MobileCatalogScreen.kt:118-120`). Två Xtream-kategorier med **samma namn men olika
`category_id`** blir därför redan idag **en enda rad**, och alla objekt med det namnet hamnar under
den. Det finns alltså ingen dubblettrad att hantera – men inte heller någon möjlighet att skilja dem.

`GroupKey` (`local/FavoritesStore.kt:45-70`) är byggd på exakt detta: `group:<scope>|<namn>`.
En stjärna på en dubblett gäller därmed hela den sammanslagna gruppen, konsekvent med vad som visas.
Samma namn i olika områden krockar inte: `GroupScope` (`LIVE`/`MOVIES`/`SERIES`) är en del av nyckeln
och har egna tester (`FavoritesStoreTest`: "groups are saved per section so identical names stay
separate").

### 3.2 Kan ett gruppnamn ändras?

Ja. Panelen kan döpa om en kategori. Då gäller:

* Den gamla nyckeln ligger kvar i `SharedPreferences` som en **föräldralös nyckel**. Den renderas
  aldrig (ingen grupp med det namnet finns) och orsakar inget fel.
* Den nya namnnyckeln är inte favoritmarkerad – stjärnan "försvinner" vid omdöpning.
* Byter panelen tillbaka namnet återkommer stjärnan automatiskt, eftersom nyckeln är densamma.
* Ingen migrering, inget skräpstädningsbehov och ingen risk för krasch: uppslagningen är en
  mängdkontroll per rad.

### 3.3 Rekommendation

**Behåll namnet som gruppidentitet.** Skäl:

1. Det är den enda identitet som finns i **alla tre** källor (M3U `group-title`, Xtream
   `category_name`, och `groupTitle` på varje objekt).
2. Ett kategori-id skulle bara finnas för Xtream, inte för M3U, och skulle inte kunna kopplas till
   objekten utan att lägga till ett nytt fält i `Channel`/`Movie`/`SeriesSummary` **och** i
   cacheformatet – en datamigrering helt utan vinst för visningen, eftersom raden ändå slås ihop på
   namn idag.
3. Namnet är det användaren ser och pekar på; en stjärna som "hoppar" mellan två osynliga id:n vore
   svårare att förstå än en stjärna som följer namnet.

Begränsningen (omdöpning tappar stjärnan, återkomst återställer den) ska dokumenteras i
slutrapporten, inte "lagas" med ett alias-system i denna fas.

---

## 4. Var gruppfälten renderas

| Yta | Fil:rad | Form |
| --- | --- | --- |
| TV Live-TV | `ui/library/LivePane.kt:167`, `658-690` | `LazyColumn` (`live_groups`), `CategoryRow` + `GroupSavePill` under vald rad |
| TV Filmer | `ui/library/CatalogPane.kt:141-143`, `825-860` | `LazyColumn` i 260 dp-kolumn, samma `CategoryRow` + pill |
| TV Serier | samma `CatalogPane` (anropas med `GroupScope.SERIES`, `LibraryScreen.kt:483`) | samma |
| Mobil Live-TV | `ui/mobile/MobileLiveScreen.kt:175-210` | `LazyRow` med `MobileFilterChip` |
| Mobil Filmer | `ui/mobile/MobileCatalogScreen.kt:276-305` | `LazyRow` med `MobileFilterChip` |
| Mobil Serier | samma `MobileCatalogScreen` (anropas från `MobileLibraryScreen.kt:540`) | samma |

`CategoryRow` (`CatalogPane.kt:869-931`) är delad mellan Live-TV och katalogerna: 44 dp minhöjd,
`clickable` (dvs. fokuserbar), fokusmarkering via skalning + `Pill`-bakgrund, vald rad som tintad
yta med accentbar, och `★` sist i raden när `starred = true` (`:925-931`).

`MobileFilterChip` (`ui/mobile/MobileComponents.kt:431-457`) är en **enda** `clickable` yta, 40 dp
minhöjd, ingen stjärna, ingen separat träffyta. Den används också av serieinfo och inställningar
(`MobileSeriesDetailScreen.kt`, `MobileSettingsScreen.kt`) – en ändring måste vara bakåtkompatibel
för dessa.

---

## 5. Ursprunglig sorteringsordning

* **M3U:** första förekomsten av varje gruppnamn (`M3uParser.kt:107-112`) – oförändrad idag.
* **Xtream:** panelens `get_live_categories` / `get_vod_categories` / `get_series_categories`-ordning
  (`XtreamParser.parseCategories`), oförändrad idag.
* **Cachen** bevarar ordningen (`CatalogCache` skriver `K`-rader i samma följd).
* **Ingen** av de fyra grupplistorna sorterar idag. `ContentSort` (`ui/library/CatalogSort.kt`) gäller
  **objekten** i katalogen, aldrig grupperna.
* Undantag: grupplistan i Favoriter sorteras alfabetiskt (`FavoritesPane.kt:376-380`,
  `sortedBy { it.name }`). Den listan är en genvägslista, inte ett gruppfält, och ska **inte**
  ändras av fas 11.0.

Kravet "ursprunglig ordning bevaras inom favoritgrupperna och bland övriga" uppfylls genom en
**stabil partition** – inte genom sortering på namn:

```kotlin
// Föreslagen ren hjälpare (ny fil), ingen Compose, lätt att enhetstesta:
internal fun orderGroups(
    groups: List<String>,
    scope: GroupScope,
    favorites: Set<String>,
): List<String> {
    val (starred, rest) = groups.partition { name ->
        GroupKey.of(scope, name)?.key?.let(favorites::contains) == true
    }
    return starred + rest
}
```

`partition` är stabil i Kotlin, så båda delarna behåller providerns inbördes ordning. Hjälparen ska
användas på **den filtrerade** listan också, så att gruppsökningen visar träffar i samma ordning.

---

## 6. Vald grupp: hur den sparas och återställs

* Vald grupp ligger i `CatalogUiState.category` (`ui/library/LibraryState.kt:44-52`) – ett
  **gruppnamn**, inte ett id.
* TV: `liveFilter`/`movieFilter`/`seriesFilter` ägs av `LibraryScreen` (`LibraryScreen.kt:111-121`)
  med `remember(source.id)`, så de överlever detaljvy, spelare och sektionsbyten men **inte**
  processterminering.
* Mobil: samma mönster i `MobileLibraryScreen.kt:156-161`.
* Endast **sorteringen** persistas (`CatalogSettings.liveSort/movieSort/seriesSort`,
  `local/CatalogSettings.kt:32-52`). Vald grupp är alltså sessionstillstånd idag – det ska inte
  ändras i fas 11.0 om inte användaren uttryckligen vill det.
* Genväg från Favoriter sätter `category` och byter sektion (`LibraryScreen.kt:533-552`).
* Fokus vid öppning: Live `scrollToItem(index + 3)` (`LivePane.kt:230`; tre header-rader: filter,
  Alla, Favoriter), katalog `scrollToItem(index + 2)` (`CatalogPane.kt:702`; filter, Alla). **Dessa
  index räknas mot listan som renderas** – införs favorit-först måste index räknas mot den
  ordnade listan, annars scrollar vyn fel.

---

## 7. Individuella favoriter och lagring idag

`FavoritesStore` (`local/FavoritesStore.kt`):

| Del | Detalj |
| --- | --- |
| Fil | `SharedPreferences` `northstream_favorites` |
| Per profil | nyckel `favorites_<sourceId>` (`:119`) |
| Prefix | `live:` kanal, `vod:` film, `series:` serie, `group:` grupp (`FavoriteKind`, `:12-28`) |
| Gruppnyckel | `group:<scope.id>\|<namn>` (`GroupKey.key`, `:53`) |
| Typ | `StringSet` – inga dubbletter, ingen ordning, atomär toggle (`:76-95`) |
| Rensning | endast vid profilborttagning (`favoritesStore.clear(source.id)`) |

Gruppfavoriter och individuella favoriter delar alltså samma fil men **aldrig samma nycklar**, och
`ofKind()` (`:96-97`) filtrerar på prefix. Att spara en grupp rör inte en kanal/film/serie och
tvärtom – det finns redan ett test för det (`GroupFavoritesTest`: "an unsaved group is not marked and
saving it does not touch the catalogue items").

`FavoriteKeys` (`ui/library/FavoriteKeys.kt`) är en oföränderlig snapshot som panes får i stället för
rå `Set`, så en stjärna i ett område inte recomponerar alla andra. Den ska fortsätta användas; ingen
ny lagring skapas.

**Favoriter-sektionen** visar grupper som genvägar: `buildEntries` (`FavoritesPane.kt:369-380`) och
`countFor` (`:435-451`) räknar `group:`-nycklar per scope, och klick öppnar rätt sektion filtrerad
på gruppen. Den funktionen är godkänd och ska bevaras oförändrad.

---

## 8. Profilisolering

* Nyckeln är `source.id` – samma id som profilen har i `SourceStore`.
* `LibraryScreen` läser `favoritesStore.load(source.id)` i `remember(source.id)`
  (`LibraryScreen.kt:95-98`) och mobilen gör motsvarande; ett profilbyte ger nytt tillstånd och nya
  nycklar.
* `workspaceKey()` (anslutningsfingerprint) används för **cachade kataloger och ViewModels**, inte för
  favoriter. Det är avsiktligt: ett adressbyte på samma profil behåller favoriterna.
* Vid profilborttagning rensas favoriterna (`NorthStreamMobileApp.kt`, motsvarande i TV-skalet).
* Inga credentials lagras i favoritnycklarna – bara gruppnamn och provider-id:n.

Det finns idag **inget** test som växlar profil och kontrollerar gruppstjärnor i alla tre fält; det
är en av luckorna i §10.

---

## 9. DPAD-fokus idag (TV)

| Element | Fokusbeteende |
| --- | --- |
| `CategoryRow` | `clickable` → ett fokusstopp per rad; OK väljer gruppen; fokusmarkering = skalning 1.01 + ljus pill + accentbar (`CatalogPane.kt:869-931`) |
| `GroupSavePill` | `NavPill` (`ui/components/NavPill.kt:60-140`), `clickable`, minhöjd 44 dp, `starred` visar ★; ligger **direkt under** vald rad, alltså ett D-pad-steg ned |
| Radens `★` | **inte** ett eget fokusstopp – bara text i raden |
| Fokus efter toggle | bevaras idag eftersom raden/pillen ligger kvar på samma plats och `items(categories, key = { it })` nycklas på namnet |
| Startfokus | `requestFocusWhenReady()` (`ui/components/RequestFocusWhenReady.kt`) mot Alla/vald rad |
| Varför ingen stjärna per rad | uttryckligen motiverat i `GroupSavePill.kt:10-16`: hundratals grupper × två fokusstopp = dubbelt så många fjärrpressar |

**Risk vid fas 11.0:** när favorit-först införs flyttar den valda gruppen till en annan index. Då
måste vyn (a) scrolla till gruppens **nya** index och (b) återge fokus till raden/pillen efter
omordningen. Utan det tappar fjärrkontrollen fokus mitt i listan – exakt den bugg som
`requestFocusWhenReady` löser vid öppning. Ingen global `onPreviewKeyEvent` får läggas till för
detta; återställningen ska ske i en `LaunchedEffect` nycklad på favoritmängden.

Kravet "stjärnan ska vara fokuserbar" innebär att varje rad får ett **eget** stjärnfokusstopp.
Det bryter mot den ursprungliga avvägningen i `GroupSavePill`, men är vad fas 11.0 uttryckligen ber
om. Rekommendation: stjärnan läggs som sista element i raden (44 dp träffyta), DPAD **höger** från
raden → stjärnan, OK togglar, **vänster** → tillbaka till raden; pillen under vald grupp behålls som
den befintliga, testade genvägen. Båda togglar samma nyckel och visar samma tillstånd.

---

## 10. Befintliga tester och täckningsluckor

### 10.1 Tester som rör grupper/favoriter idag

| Test | Täcker |
| --- | --- |
| `ui/GroupFavoritesTest.kt` (7 tester) | spara live-grupp med OK + fokus kvar på pillen; filmgrupp isolerad från live; seriegrupp med D-pad; grupper listas i Favoriter och öppnar rätt sektion filtrerad; osparad grupp påverkar inte objekt; tomt gruppnamn; udda gruppnamn i lagringen |
| `data/local/FavoritesStoreTest.kt` (gruppdel, 5 tester) | samma namn i olika scope; nyckelns round-trip och avvisning av trasiga värden; persistens efter ny butik + profilscoop; grupper och objekt räknas separat; prefix → kind |
| `ui/HomeAndFavoritesTest.kt` | favoriter per profil överlever sektionsbyten; Favoriter delar upp kanaler/filmer/serier |
| `ui/LibraryScreenTest.kt` | gruppfilter filtrerar kanalrutnätet; kategoriraden kan filtreras; sortering väljs och minns |
| `ui/LiveRemoteTest.kt` | kanaltangenter stannar inom vald grupp |
| `ui/CatalogFilterTest.kt` | gruppchip begränsar katalogen; favoritfilter kombineras med grupp |
| `data/m3u/M3uParserTest.kt` | gruppordning bevaras och dubbletter tas bort; `#EXTGRP` fallback |
| `data/xtream/XtreamParserTest.kt` | kategorier parsas, tomma namn släpps |

### 10.2 Luckor som fas 11.0 måste täcka

1. Ingen test för **favorit-först-ordning** – varken Live, Filmer eller Serier.
2. Ingen test för att **ursprunglig ordning** bevaras i båda delarna.
3. Ingen test för gruppstjärna på **mobil** (chipsen har ingen stjärna).
4. Ingen test för **DPAD vänster/höger** mot en stjärna, eller fokus efter omordning.
5. Ingen test för att **vald grupp förblir vald** när listan ordnas om.
6. Ingen test för **profilbyte** som visar rätt gruppstjärnor i alla tre fält.
7. Ingen UI-test för **borttagen/återkommande grupp** (lagringsnivån är delvis täckt).
8. Ingen test för att **M3U-grupper** kan favoritmarkeras i Live-fältet.
9. Ingen test för att Live-gruppstjärnor **inte** påverkar ordningen i Filmer/Serier.
10. `MobileFilterChip` används av serieinfo/inställningar – ändringen behöver en
    bakåtkompatibilitetstest.

---

## 11. Föreslagen lösning

### 11.1 Lagring (oförändrad)

Ingen ny lagring, inget nytt format, ingen migrering. `group:<scope>|<namn>` i
`northstream_favorites` per profil är redan rätt modell: separat per område, separat per profil, inga
credentials, robust mot borttagna grupper och återkomst.

### 11.2 Gemensam sortering

Ny liten ren fil (t.ex. `ui/library/GroupOrder.kt`) med `orderGroups(...)` enligt §5. Den används av
alla fyra gruppfält (TV Live, TV Filmer/Serier, mobil Live, mobil Filmer/Serier) och av
gruppsökningens träfflista. Ingen ändring av `distinct()`-steget och ingen ändring av
`FavoritesPane`-listan.

### 11.3 TV

* Stjärnan i raden blir ett eget fokusstopp (44 dp), med tydlig fokusring; OK togglar, höger/vänster
  flyttar mellan rad och stjärna.
* Den befintliga `GroupSavePill` under vald grupp behålls (befintlig funktion och befintliga tester).
* Efter toggle: scrolla till gruppens nya index (`+3` Live / `+2` katalog) och återge fokus till
  stjärnan/pillen i en `LaunchedEffect(favorites)`. Ingen global tangenthantering.
* Valt innehåll rörs inte: `uiState.category` är oförändrat och filtreringen sker på namn.

### 11.4 Mobil

* `MobileFilterChip` får en valfri stjärna (leading, enligt exemplet "★ SWEDEN HD") som **egen**
  träffyta på minst 40×40 dp inuti chipet; chipets etikett beter sig som idag.
* Stjärntryck togglar bara favoriten – det får **inte** välja/avmarkera gruppen. Nested `clickable`
  konsumerar tappen, och horisontell svepning går fortfarande till `LazyRow`:en eftersom stjärnan
  inte konsumerar drag.
* Chipsen renderas i favorit-först-ordning; vald grupp ligger kvar som vald.
* Serieinfo och inställningar som också använder chipet påverkas inte (stjärnan är opt-in).

### 11.5 Filer som förväntas ändras i steg 2

| Fil | Ändring |
| --- | --- |
| `ui/library/GroupOrder.kt` (ny) | ren `orderGroups`-hjälpare |
| `ui/library/LivePane.kt` | ordnad grupplista, fokuserbar stjärna, fokus/scroll efter toggle |
| `ui/library/CatalogPane.kt` | samma för Filmer/Serier (delad `CategoryRow`) |
| `ui/mobile/MobileComponents.kt` | `MobileFilterChip` med valfri stjärna |
| `ui/mobile/MobileLiveScreen.kt`, `ui/mobile/MobileCatalogScreen.kt` | ordning + stjärna + toggle-callback |
| `ui/mobile/MobileLibraryScreen.kt` | skicka `onToggleFavorite`/`FavoriteKeys` till gruppchipsen |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | content description för gruppstjärnan (återanvänder `group_save`/`group_remove` där det går) |
| `app/src/test/...` | nya riktade tester enligt §12 |

`FavoritesStore.kt`, cachen, parsers, spelaren, EPG:n och `PerformanceBaselineTest.kt` rörs inte.
`applicationId`, version och signering rörs inte.

---

## 12. Testmatris för steg 3 (17 punkter)

| # | Krav | Planerad testnivå |
| --- | --- | --- |
| 1 | Live-grupp favorit/av | Enhetstest `orderGroups` + UI-test (TV) |
| 2 | Film-grupp favorit/av | UI-test (TV) |
| 3 | Serie-grupp favorit/av | UI-test (TV) |
| 4 | Favoriter först i varje område | Enhetstest + UI-test per område |
| 5 | Ursprunglig ordning bevaras | Enhetstest (stabil partition, båda delarna) |
| 6 | Överlever omstart/återläsning | `FavoritesStoreTest`-utökning (ny instans) |
| 7 | Isoleras per profil | Enhetstest + UI-test med två profiler |
| 8 | Isoleras mellan Live/Filmer/Serier | Enhetstest + UI-test (stjärna i ett område ändrar inte ett annat) |
| 9 | Dubbletter av gruppnamn | Enhetstest (sammanslagning, en stjärna) |
| 10 | Borttagen grupp kraschar inte | Enhetstest + UI-test (nyckel utan grupp) |
| 11 | Återkommande grupp får tillbaka stjärnan | Enhetstest |
| 12 | M3U och Xtream | `M3uParser`-baserat UI-test + Xtream-befintliga |
| 13 | Vald grupp förblir vald | UI-test efter toggle/omordning |
| 14 | Individuella favoriter orörda | UI-test (befintligt mönster) |
| 15 | Mobil tryck och svep | UI-test: stjärntryck väljer inte grupp; `LazyRow`-svep oförändrat |
| 16 | TV DPAD-fokus och OK i alla tre | UI-test: höger→stjärna→OK→vänster; fokus kvar efter omordning |
| 17 | Profilbyte visar rätt grupper | UI-test över alla tre områden |

Motprov: osparad grupp ska inte flyttas, stjärntryck får inte ändra `uiState.category`, och Live-
stjärnor får inte påverka Filmer/Serier-ordningen (test 8/13/15 är just motprov).

---

## 13. Kvarvarande begränsningar att redovisa efter steg 4

* Gruppidentiteten är namnet: en omdöpt grupp tappar sin stjärna; kommer namnet tillbaka återställs
  den. Ingen aliasmigrering införs.
* Två panelkategorier med identiskt namn är redan idag en rad och får en gemensam stjärna.
* Vald grupp är sessionstillstånd (som idag), inte persisterad över processterminering.
* M3U ger bara Live-TV i denna app; film-/seriegrupper är Xtream-only.
* Fysisk enhetstestning kan inte påstås – endast emulator (mobil + TV) kan verifieras i steg 4.

---

## 14. Begärt godkännande

Inventeringen föreslår:

1. **Behåll** namnet som gruppidentitet och den befintliga lagringsmodellen oförändrad.
2. **Lägg till** en delad, stabil favorit-först-sortering i alla fyra gruppfält.
3. **Lägg till** fokuserbar stjärna per grupprad (TV) och stjärna i gruppchipet (mobil), med bevarat
   fokus och oförändrad vald grupp.
4. **Behåll** `GroupSavePill` och Favoriter-genvägarna som de är.
5. **Täck** de 17 punkterna i §12 med riktade tester och motprov.

Ingen implementation påbörjas förrän användaren godkänt ovanstående.
