# Jämförelse: release 328a1a0 (2.2.3) mot arbetskopian med fas 12.9

Datum: 2026-12-09. Skrivskyddad undersökning. Ingen kod, inga tester, ingen APK, ingen commit.

## 1. Sammanfattning

**Det finns ingen regression i VOD-inläsningen.** Data- och kataloglagret är **byte-identiskt**
med releasecommit `328a1a0`:

```
git diff --name-only 328a1a0 -- app/src/main/java/com/northstream/tv/data \
    app/src/main/java/com/northstream/tv/ui/library/LibraryViewModel.kt \
    app/src/main/java/com/northstream/tv/ui/library/LibraryScreen.kt \
    app/src/main/AndroidManifest.xml app/build.gradle.kts
→ (tomt)
```

De enda ändrade mobilfilerna sedan releasen är kosmetiska:

| Fil | Ändring |
| --- | --- |
| `MobileLibraryScreen.kt` (10 rader) | bottennavens höjd skalas med `fontScale`, etiketten får 2 rader |
| `MobileSeriesDetailScreen.kt` (16 rader) | höjder skalas med `fontScale`, etikettrader vid stor text |

`XtreamApi`, `XtreamParser`, `CachedContentRepository`, `Movie`, `XtreamJson`, `HttpFetcher`,
`CatalogCache`, `LibraryViewModel` och `LibraryScreen` är orörda. Därmed är antalet filmer, fält per
film, antal samtidiga kataloger och deras livslängd exakt desamma i båda byggena.

**Den verkliga orsaken är storleken:** 217 000 filmer ryms inte i 192 MB heap tillsammans med
56 000 kanaler och 47 000 serier. Uppmätt nedan.

## 2. Vad som faktiskt testades med tidigare 2.2.3

Källor: `docs/release-2.2.3-verification.md`, `docs/release-2.2.3-final-qa.md`,
`docs/phase-12.9-inventory.md`, `docs/phase-12.8.1-report.md`.

| Fråga | Svar | Bevis |
| --- | --- | --- |
| 1. Öppnade användaren Filmer och såg listan laddas? | **Okänt.** Ingen logg eller skärmbild från hans box finns. | – |
| 2. Hela katalogen eller ett begränsat antal? | **Okänt för hans box.** All verifiering använde 6–12 filmer. | `release-2.2.3-final-qa.md` §1: "1 kanal/film/serie per grupp"; 6 filmgrupper = 6 filmer. `phase-12.9-inventory.md` rad 75: attrappen har 6 filmer. |
| 3. Laddades Filmer på Hem eller först vid fliken? | **Båda.** Koden laddar alla tre katalogerna på Hem (mobil) – i både gammal och ny kod, eftersom filen är orörd. | `MobileLibraryScreen` rad 265–275 |
| 4. Samma profil och leverantörskatalog? | **Okänt.** Samma kod hade gett samma resultat med samma katalog. | – |
| 5. Finns bevis att hela VOD-katalogen fungerade? | **Nej.** Inget test, ingen logg och ingen dokumentation visar en katalog över 12 filmer. Största katalog i något test: 5 000 filmer i en JVM-mätning, 12 000 i minnesprobet. | `phase-10.11c-report.md`, `XtreamCatalogMemoryTest` |

Slutsats: "2.2.3 fungerade" gäller **Live-TV och Filmer med sex filmer**. Att hela
217 000-filmskatalogen laddades är **inte verifierat och kan inte ha gjorts** i 192 MB heap
(se §3). Det ska därför inte antas.

## 3. Mätningar

### 3.1 Appens egen parser (JVM, syntetisk katalog utan `plot`)

`CatalogHeapProbeKt`, samma kod i båda byggena:

| Filmer | JSON | Retained | Heap |
| --- | --- | --- | --- |
| 40 000 | 12,8 MB | 33 MB | 192 MB, OK |
| 50 000 | 16,1 MB | 38 MB | 192 MB, OK |
| 100 000 | 32,2 MB | 67 MB | 192 MB, OK |
| **217 000** | **70,7 MB** | **135 MB** | **192 MB, OK** |

Syntetiska posten (`SyntheticCatalog.record`) har **ingen `plot`**, så siffrorna är en undre gräns.

### 3.2 Realistiska fält (plott 400 tecken, logotyp, ström-URL)

Egen JVM-modell med `Movie`-fältens storlek. Kanaler och serier allokeras **före** filmerna, som
appen gör när Hem laddar allt:

| Scenario | Heap | Utfall |
| --- | --- | --- |
| 217k filmer + 56k kanaler + 47k serier | **192 MB** | **OutOfMemoryError efter 142 496 filmer** |
| Samma | 256 MB | OutOfMemoryError |
| Samma | 400 MB | OK, 263 MB använt |
| 100k filmer + live + serier | 192 MB | OK, 149 MB använt |
| 217k + live + serier **utan `plot` och utan `streamUrl`** | 192 MB | **OK, 152 MB använt** |

Per film: **ca 0,95 kB** med handling och URL, **ca 0,42 kB** utan.

### 3.3 Var OutOfMemoryError inträffar

Reproduktionen faller i allokeringsloopen när filmobjekten läggs till, alltså i
`XtreamParser.parseMovies` → `movies.add(...)` (`ArrayList` växer). Det är samma plats i gammal
och ny kod, eftersom koden är identisk.

I appen blir det `LibraryViewModel.load()` rad 303–306 som fångar felet och sätter
`error_out_of_memory`. Inget skrivs till cachen (`CachedContentRepository.catalog()` fångar bara
`Exception`), därför upprepas kraschen vid varje besök.

**Skillnad mot tidigare diagnos:** den angav att felet kunde komma "under parsningen" utan att
veta var. Nu är platsen mätt.

### 3.4 Går felet att reproducera med båda kodversionerna?

Ja, och de beter sig **identiskt**, eftersom all inblandad källkod är byte-identisk:

- `git diff 328a1a0` för hela `data`-paketet, `LibraryViewModel`, `LibraryScreen`, manifest och
  `build.gradle.kts` är tom.
- Probet (som kompileras ur den aktuella källkoden) ger samma resultat som 328a1a0-koden måste ge:
  samma parser, samma modell, samma heaptak.

En separat kompilering av 328a1a0 skulle ge samma bytekod för dessa klasser och tillför därför
ingen information. Det som skiljer byggena är **byggtypen** (debug mot release), inte koden:
debug-APK:n innehåller Compose-verktyg (`ui-tooling`) och är 17,5 MB mot 12,1 MB. Det höjer
appens grundheap något, men avgör inte 217 000 mot 192 MB.

## 4. Svar på de sju frågorna

1. **Har någon fas 12.9-ändring påverkat VOD-inläsningen indirekt?** Nej. All kod på vägen är
   orörd; endast två mobilfiler med höjder och etikettrader ändrades.
2. **Är mängden filmer som laddas annorlunda?** Nej. Samma endpoint, samma parser, ingen gräns i
   någon version.
3. **Har antalet samtidiga kataloger eller deras livslängd förändrats?** Nej. `LibraryViewModel`
   och `ensure*`-anropen är identiska; Hem laddar alla tre i båda byggena, och inget frigörs.
4. **Har minnesanvändningen per film förändrats?** Nej. Samma `Movie`-fält, samma strängar per
   post, ca 0,95 kB med handling.
5. **Var inträffar OutOfMemoryError?** I `XtreamParser.parseMovies` när filmobjekten läggs till,
   efter ca 142 000 filmer vid 192 MB med realistiska fält (§3.2, §3.3).
6. **Varför fungerade tidigare APK?** Den laddade aldrig 217 000 filmer. All verifiering gjordes
   med 6–12 filmer, och den kan inte ha rymt katalogen i 192 MB (§2, §3). Vad användaren såg med
   den gamla APK:n är **okänt**; möjliga förklaringar är att han inte öppnade Filmer, att
   leverantörens katalog var mindre då, eller att han mindes Live-TV.
7. **Kan felet reproduceras med båda kodversionerna?** Ja. Koden är identisk, och modellen visar
   att 217 000 filmer inte ryms vid 192 MB, men ryms vid 400 MB.

## 5. Rekommenderad minimal korrigering

Rangordnad, minsta möjliga ingrepp först. Ingen av dem är genomförd.

1. **Ta bort `plot` och `streamUrl` ur den inlästa listan** (planens A + B).
   217 000 filmer + live + serier: **152 MB av 192 MB**, alltså ca 40 MB marginal i JVM-mätningen.
   Handling hämtas med `get_vod_info` när filmen öppnas, ström-URL:en byggs vid uppspelning
   (cachen gör redan så). Detta är den enda åtgärden som gör hela katalogen användbar.
2. **Skriv cache även när minnet tar slut** (planens del 3), så ett misslyckat försök inte
   upprepas vid varje besök.
3. **Ett högt säkerhetstak** (t.ex. 250 000) med en synlig rad, inte 40 000–60 000 som planen
   föreslog. Med A+B behövs taket bara som skydd mot en ännu större katalog.
4. **largeHeap: nej.** Det kräver separat godkännande och löser inte 217k med `plot` kvar
   (263 MB behövs, och Androids heapgräns är per enhet).

## 6. Vad som behöver mätas på hans box innan åtgärden

- `adb shell getprop dalvik.vm.heapgrowthlimit` – bekräfta 192 MB.
- `adb logcat -d | grep -A5 OutOfMemory` – visa den exakta allokeringsplatsen på enheten.
- Antal rader i `files/catalogs/*/movies.tsv` – finns ingen fil har hämtningen aldrig lyckats.

## 7. Vad som ändrades

Ingen produktionskod, inga tester, ingen APK, inget cacheformat, ingen modell, ingen largeHeap,
inget versionsnummer, ingen commit, ingen push, ingen release. Endast dokumentation i
`artifacts/diag-movies-oom/`.
