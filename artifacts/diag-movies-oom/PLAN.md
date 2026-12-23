# Ändringsplan: minnesproblem vid stora VOD-kataloger

Datum: 2026-12-09. **Ingen kod ändras förrän planen är godkänd.**

> **Uppdatering efter jämförelsen med release 328a1a0:** antalet filmer är nu känt –
> **217 000 filmer, 47 000 serier, 56 000 kanaler**, och heap-taket är **192 MB**. Ingen fas
> 12.9-ändring har påverkat VOD-inläsningen (data- och kataloglagret är byte-identiskt med
> `328a1a0`). Mätningen visar att katalogen **inte** ryms med handling kvar (OOM efter 142 496
> filmer vid 192 MB), men **ryms utan** `plot` och `streamUrl` (152 MB av 192 MB). Taket nedan
> ska därför vara högt (t.ex. 250 000) och bara vara ett skydd, inte 40 000–60 000. Se
> `REGRESSION-JAMFORELSE.md`.

## Del 1 – Verifierad belastning

### 1.1 Hur Hem laddar Live, Filmer och Serier

| Plats | Vad som laddas |
| --- | --- |
| `LibraryViewModel.init` | Endast Live + konto. Filmer och Serier rörs inte. |
| `LibraryScreen` (TV) rad 223–233 | `HOME` → alla tre. `FAVORITES`, `LIVE`, `GUIDE` → endast Live. `MOVIES` → endast Filmer. `SERIES` → endast Serier. |
| `MobileLibraryScreen` rad 265–275 | `HOME` och `SEARCH` → alla tre. `LIVE`/`MOVIES`/`SERIES` → bara sin egen. |
| `FavoritesPane` (fliken Kanaler/Filmer/Serier) | `FavoriteKind.MOVIE` → `ensureMovies()`, `SERIES` → `ensureSeries()`. |

`ensure*` sätter en flagga och laddar en gång. Ingenting frigörs när fliken lämnas.

### 1.2 Kataloger som måste ligga i minnet samtidigt

På mobilens **Hem** och **Sök**: Live + Filmer + Serier, plus profilens favoriter och
"Fortsätt titta". Öppnas TV-guiden tillkommer guiden (max 20 000 program). Filmer-fliken lägger
sin katalog **ovanpå** de två andra. Det är alltså tre kataloger, inte en.

### 1.3 Hur många filmer som hämtas och sparas

Antalet i den här profilen är **inte mätt** – det kräver åtkomst till hans panel (se §5).
Uppmätt i den här miljön med appens **egen** parser (`CatalogHeapProbeKt`, syntetisk katalog):

| Filmer | JSON | Retained efter parsning |
| --- | --- | --- |
| 40 000 | 12,8 MB | 33 MB |
| 50 000 | 16,1 MB | 38 MB |
| 100 000 | 32,2 MB | 67 MB |

Det är ca **0,67 kB per film** med kort handling. Mätningen i diagnosrapporten med 400 tecken
handling gav 0,95 kB per film. Verkliga paneler har ofta lång handling, så 1 kB per film är ett
rimligt antagande: 100 000 filmer ≈ 100 MB retained.

Referens för heap: TV-emulatorn (1920×1080, API 31) har `dalvik.vm.heapgrowthlimit = 192m` och
`heapsize = 384m`. Appen har **inget** `largeHeap`. Hans box kan ha lägre tak (96/128/192 MB) –
det måste mätas (§5).

Slutsats: 100 000 filmer kan rymmas i 192 MB **om inget annat ligger i heapen**. Med Live,
Serier, Coil-bilder, Compose och guiden samtidigt är marginalen liten, och på en box med 96–128 MB
räcker den inte. En krasch kan därför komma vid 40 000 filmer på en svag box och vid 150 000 på en
stark.

### 1.4 Fält i `Movie` som filmlistan använder

`MobileCatalogScreen`/`CatalogPane`: `id` (nyckel), `name` (titel, sökning), `logoUrl` (affisch),
`rating`, `year`, `duration` (undertext), `groupTitle` (gruppfilter), `addedAtSeconds` (sortering
"Nya filmer"), `providerId`/`streamUrl` (uppspelning), `genre` och `plot` (endast hero).

Sortering (`CatalogSort`) använder `name`, `year`, `rating`, `addedAtSeconds`. Sökning matchar
**endast titeln** (`contains(..., ignoreCase = true)`), aldrig handlingen. Favoriter matchar `id`.

### 1.5 Data som kan hämtas först när filmen öppnas

- `plot` – den största posten, används bara i hero och i filminformationsvyn.
- `genre` – används bara i hero/informationsvyn.
- Allt övrigt som panelen har i `get_vod_info` (skådespelare, regissör, trailer) hämtas **aldrig**
  i dag. `XtreamApi` har inget `get_vod_info`-anrop.

## Del 2 – Föreslagen optimering (fyra delar, alla behövs)

### A. Ingen handling i listan (störst vinst)

`plot` flyttas ut ur `Movie`-listan och ur cacheraden (format 3). Informationsvyn visar handlingen
via ett nytt anrop `get_vod_info` (fallback: `get_vod_info` saknas → visa "ingen handling
tillgänglig", aldrig hitta på text). Hero på TV visar handlingen när den hämtats; tills dess bara
titel, år, betyg och speltid.

Vinst: 300–800 tecken per film = 0,6–1,6 kB × antal filmer. Vid 100 000 filmer 60–160 MB.
**Detta är den enda åtgärden som ensam ger stor effekt.**

Alternativ om `get_vod_info` inte finns hos panelen: behåll handlingen men korta den till 300
tecken i listan och hämta hela i informationsvyn. Halva vinsten, ingen ny endpoint.

### B. Inga färdiga ström-URL:er i listan

Parsern bygger i dag `streamUrl` för varje film (ca 100 tecken med användarnamn och lösenord).
Behåll bara `providerId` + `containerExtension` och bygg URL:en vid uppspelning – exakt som
cache-läsningen redan gör (`movieStreamUrl` i `CachedContentRepository`).

Vinst: ca 0,2 kB per film (20 MB vid 100 000). Risk: låg, samma kod gör det redan för cache.

### C. Hem laddar inte hela kataloger i onödan

`HOME` ska bara kräva det raderna faktiskt visar:

- *Fortsätt titta* och *Favoritkanaler* – Live (behövs ändå).
- *Favoritfilmer*/*Favoritserier* – slås upp mot de inlästa katalogerna; raden visas först när
  katalogen finns.
- *Nya filmer*/*Nya serier* – kräver `addedAtSeconds` för alla filmer. Två vägar:
  (i) en lättviktslista (id, namn, logo, added) som hämtas/byggs utan att hela `Movie` skapas, eller
  (ii) raden fylls när katalogen är inläst (lat, men då syns den sent).

Rekommendation: **C(i)** först när A och B är gjorda. Då är filmkatalogen så liten att Hem kan
ladda den utan risk, och beteendet ändras inte.

### D. Frigöra kataloger som inte används

Efter A+B+kapacitetstak finns ingen akut brist. Därför: **ingen automatisk frigöring i den här
omgången.** Om det ändå behövs senare: släpp endast **filmer** när en annan flik varit aktiv i
5 minuter, läs tillbaka från cachen (lokal, < 1 s) och återställ scrollposition och fokus. Det
rör navigeringen och ska därför beslutas separat.

### Kapacitetstak och synlig rad istället för krasch

`MAX_MOVIES` (förslag 60 000) i parsern: när taket nås slutar den läsa, listan skrivs till cachen,
och vyn visar en rad: "Visar de första 60 000 filmerna – leverantören har fler." Ingen krasch, och
cachen finns kvar till nästa besök. Sökning och sortering fungerar på det som visas.

## Del 3 – Säker felhantering (OutOfMemoryError)

Nuläge: `CachedContentRepository.catalog()` fångar bara `Exception`. `OutOfMemoryError` går rakt
igenom → ingen cache skrivs → nästa besök kraschar likadant. `LibraryViewModel` visar rätt text.

Plan:

1. **Snävt fångst i parsern.** `XtreamParser.parseMovies` fångar `OutOfMemoryError` **runt
   loop-kroppen** och returnerar det som redan parsats plus flaggan `truncated`. Ingen
   `Throwable`-fångst, ingen generell catch. Kategorier/EPG/guide rörs inte.
2. **Skriv cachen även då.** `CachedContentRepository` skriver den partiella listan och returnerar
   den, så Filmer fungerar (med rad om trunkering) i stället för att krascha varje gång.
3. **Kvarvarande OOM** (t.ex. när heapen redan är full innan parsningen börjar) behåller dagens
   text men **markeras i cachen som "för stor för enheten"**, så appen inte försöker igen varje
   besök. En knapp "Hämta igen" rensar markeringen.
4. **Ingen largeHeap.** Motivering krävs separat; planen klarar målet utan.

## Tester

| Test | Innehåll | Var |
| --- | --- | --- |
| `LargeCatalogMemoryTest` | 40 000, 50 000 och 100 000 filmer: parsning, retained minne, tak och trunkering | **Egen klass, egen Gradle-uppgift** (`largeCatalogTest`), utanför `testDebugUnitTest` |
| `MovieDetailPlotTest` | Informationsvyn visar handlingen från `get_vod_info`, och "ingen handling" när anropet saknas | Vanliga sviten |
| `CatalogSlimModelTest` | Sortering (namn/år/betyg/nyast), sökning på titel och favoriter fungerar med den smala modellen | Vanliga sviten |
| `HomeLoadingTest` | Hem begär **inte** Filmer/Serier när raderna inte behöver dem (räknande fejk-repository) | Vanliga sviten |
| `CatalogCacheFormat3Test` | Format 2 läses inte in, utan leder till ny hämtning; partiell cache skrivs vid OOM | Vanliga sviten |

Stora tester separeras så här: egen testklass vars namn matchar `*LargeCatalog*`,
`testDebugUnitTest` filtrerar bort den, och en ny Gradle-uppgift `largeCatalogTest` kör bara den.
Vanliga sviten blir inte längre.

Mätning: JVM-heap via `CatalogHeapProbeKt` (före/efter), Android-heap per process med
`adb shell dumpsys meminfo com.northstream.tv` (Java Heap, Native Heap, TOTAL PSS). Skillnaden
redovisas separat – native minne påverkas inte av modellbytet.

## Riskanalys

| Risk | Nivå | Åtgärd |
| --- | --- | --- |
| Cacheformatet ändras (2 → 3): första starten laddar om Filmer | Medel | Format 2 känns igen och raderas; ny hämtning en gång. Tydlig rad i vyn om hämtningen misslyckas |
| Panelen saknar `get_vod_info` | Medel | Fallback till kortad handling från listan, annars "ingen handling" |
| Informationsvyn kräver nät vid öppning | Medel | Handling cachas per film i minnet efter första visningen; visas aldrig som fel |
| Hero på TV tappar handlingen | Låg | Hero visar metadata först, handling när den finns |
| Hem får tomma rader | Medel | Raden visas först när datan finns; ingen tom rad, ingen "hitta på" |
| Sökning/sortering/favoriter påverkas | Låg | Egna tester (§Tester) |
| Taket döljer filmer | Medel | Synlig rad med antal; "Hämta igen" och höjt tak är en separat ändring |
| Minnesmätningen i JVM säger inget om boxen | Medel | Mät på boxen med `dumpsys meminfo` före och efter |

## Ordning för genomförandet

1. Mät på hans box: antal filmer/serier och heap-tak (§5). Innan detta är känt vet vi inte om
   målet är 40 000 eller 200 000.
2. B + A (URL och handling ut ur listan) + cacheformat 3.
3. Del 3 (partiell cache vid OOM + markering).
4. Kapacitetstak med synlig rad.
5. C(i) endast om Hem fortfarande är tung efter 2–4.
6. Tester och mätning före/efter. Ingen version, applicationId eller nyckel ändras.

## 5. Vad som behövs innan kod skrivs

1. **Antal filmer och serier** i leverantörens lista (panelens egen siffra, eller antal rader i
   `files/catalogs/*/movies.tsv` via `adb shell run-as com.northstream.tv wc -l`).
2. **Heap-taket på boxen:** `adb shell dumpsys meminfo com.northstream.tv | head -20` och
   `adb shell getprop dalvik.vm.heapgrowthlimit`.
3. **Finns `get_vod_info`** hos panelen? Öppna
   `…/player_api.php?username=…&password=…&action=get_vod_info&vod_id=<id>` i en webbläsare och se
   om svaret innehåller `info`/`movie_image`.
4. **Godkännande av planen**, särskilt: cacheformat 3, kapacitetstak 60 000 och att Hem lämnas
   oförändrat till efter A+B.
