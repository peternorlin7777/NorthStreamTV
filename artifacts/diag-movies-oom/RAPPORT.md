# Diagnos: "Kunde inte hämta Filmer" på riktig TV-box

Datum: 2026-12-09. Ingen kod, inga tester, ingen commit, ingen release.

## 1. Kommer texten verkligen från OutOfMemoryError?

Ja. Strängen `error_out_of_memory` ("Katalogen är för stor för enhetens minne…") sätts bara på
fyra ställen, alla i `LibraryViewModel.kt` (rad 218, 271, 304, 321) och alla i
`catch (outOfMemory: OutOfMemoryError)`. Nätverks-, HTTP- och parsningsfel går till
`userMessage(error)` → `error.userMessageOrNull()` och får egna texter
(`error_http_status`, `error_parse_payload`, `error_html_response`, …).

Så felet **är** ett `OutOfMemoryError` (eller något som kastas som `Error`), inte ett dolt
nätverksfel. Det finns ingen bred `catch (Throwable)` som maskerar andra fel till minnestexten.

Två detaljer som gör felet värre än texten antyder:

- `CachedContentRepository.catalog()` fångar bara `Exception`. `OutOfMemoryError` är en `Error`
  och går rakt igenom, så **cachen används inte som reserv** och **inget skrivs till cachen**
  (skrivningen sker efter lyckad hämtning). Varje besök på Filmer gör därför om hela arbetet och
  kraschar igen. Det förklarar att felet finns i alla versioner och alltid kommer tillbaka.
- Heapen kan vara slut redan innan filmparsningen börjar: på telefonlayouten laddar **Hem**
  alla tre katalogerna (`MobileLibraryScreen` rad 265–275: `HOME`/`SEARCH` → `ensureLive()`,
  `ensureMovies()`, `ensureSeries()`). Filmer-fliken lägger sin katalog ovanpå Live och Serier.

## 2. Hur mycket minne tar en filmkatalog?

Uppmätt i den här miljön (JVM, `-Xmx900m`, samma fält som `Movie` i `Content.kt`, plot 400 tecken,
logotyp-URL 80, ström-URL 110):

| Antal filmer | Retained minne |
| --- | --- |
| 10 000 | 9 MB |
| 50 000 | 45 MB |
| 200 000 | **181 MB** |

Det är **ca 950 byte per film**. Xtream-paneler har ofta 50 000–200 000 VOD-poster.

`XtreamCatalogMemoryTest` (12 000 filmer i 40 MB heap) bevisar bara att **strömningen** fungerar.
12 000 filmer är ca 11 MB, alltså långt under verkligheten. Testet skyddar mot
helkroppsbuffring, inte mot en stor katalog.

Vad som bär minnet per film: `plot` (störst), `logoUrl`, `streamUrl` (byggs per film med
användarnamn och lösenord) och `name`. `groupTitle` delas mellan filmer i samma kategori.

Osäkerhet: antalet filmer i den här profilen är **inte** känt. Det måste mätas (se §6).

## 3. Läses hela JSON-svaret in i minnet?

Nej, inte för filmlistan.

- `XtreamApi.movies()` → `callStream(source, "get_vod_streams")` → `HttpFetcher.useStream` →
  `XtreamJson.objectSequence` → `json.decodeToSequence(..., ARRAY_WRAPPED)`. Ett element i taget,
  16 KiB buffert, inget `body.string()`.
- Kategorierna hämtas **före** filmsvaret, medvetet, så båda svaren aldrig ligger i minnet samtidigt.

**Men** kategorianropet går via `http.get(url)` → `body.string()`: **hela svaret som en String**.
Samma sak gäller konto, seriedetalj och EPG-svar. Det är ofarligt för ett litet svar, men en panel
som svarar med en stor kropp på `get_vod_categories` (HTML-felsida, hela VOD-listan, dubbel
JSON) ger ett `OutOfMemoryError` **även när filmkatalogen är liten**.

## 4. Kan felet komma med en liten katalog?

Ja, i tre fall:

1. **Stor kropp på ett icke-strömmat anrop.** `get_vod_categories` läses som en String utan tak.
   Ett svar på 50–100 MB räcker för OOM oavsett katalogstorlek.
2. **Heap-taket.** Manifestet har **inget `android:largeHeap="true"`**. Appen får
   `dalvik.vm.heapgrowthlimit` (ofta 96–256 MB beroende på box). Coil-cachen tar `heap/8`
   (max 24 MB) och dekodade affischer ligger ovanpå. Hem-fliken har redan laddat Live och Serier.
3. **Inget trasig-cache-fall.** En trasig eller främmande cachefil ger `null` och en ny hämtning,
   aldrig OOM. Ett svar som inte är JSON ger `error_parse_payload` eller `error_html_response`,
   aldrig minnestexten.

## 5. Mest sannolika orsaker, i prioritetsordning

**1. Katalogen är större än heapen (mest sannolikt).**
Ca 950 B/film: 100 000 filmer ≈ 95 MB, 200 000 ≈ 181 MB. Med Live + Serier redan inlästa från
Hem, och Coil ovanpå, tar heapen slut under parsningen — innan cachen hinner skrivas.
Åtgärd:
- Släpp `plot` ur listan och hämta handlingen per film när informationsvyn öppnas
  (`get_vod_info` är ett litet anrop). Det är den största posten.
- Bygg `streamUrl` först vid uppspelning (som live-cachen redan gör) i stället för att spara den
  per film.
- Sätt ett tak (t.ex. 40 000 filmer) med en tydlig rad i vyn i stället för en krasch, och skriv
  cachen även vid taket, så nästa besök inte hämtar om allt.

**2. Hem på telefonlayouten laddar alla tre katalogerna samtidigt.**
Peaken blir live + filmer + serier, inte bara filmer.
Åtgärd: ladda bara det Hem-raderna behöver (Nya filmer kan läsas ur en lättviktslista), eller
släpp en katalog när fliken lämnas. `largeHeap="true"` som snabb lindring.

**3. Ett icke-strömmat anrop får en stor kropp.**
`get_vod_categories` (och konto/EPG) läses som en enda String utan tak.
Åtgärd: läs högst t.ex. 4 MB, avbryt med ett tydligt fel, och strömma även kategorierna om de är
stora. Detta är också den enda förklaringen som fungerar med en **liten** filmkatalog.

**Vad jag skulle prova först:** mät antalet filmer (§6). Är det över ca 50 000 → åtgärd 1 (släpp
`plot` och `streamUrl`). Är det under 10 000 → åtgärd 3, och kontrollera tiden till felet: kommer
det inom några sekunder, innan filmparsningen hunnit börja, är det kategorianropet.

## 6. Vad som behövs för att avgöra saken

1. **Antal filmer (och serier) i leverantörens lista.** Panelen visar ofta antalet; annars räcker
   det att öppna `get_vod_streams` i en webbläsare och läsa hur många poster svaret har.
2. **Antal rader i appens cache på boxen** (debug-APK:n är debuggable):
   ```
   adb shell run-as com.northstream.tv ls -l files/catalogs/
   adb shell run-as com.northstream.tv wc -l files/catalogs/*/movies.tsv
   ```
   Saknas `movies.tsv` betyder det att hämtningen aldrig lyckades — då skrivs ingen cache.
3. **Heap-taket på boxen** (körs i appens kontext, eller läs i loggen vid kraschen):
   ```
   adb shell dumpsys meminfo com.northstream.tv | head -20
   ```
4. **Tid till felet:** direkt vid tryck på Filmer (pekar mot kategorianropet) eller efter flera
   sekunder (pekar mot filmparsningen).
5. **Loggraden vid kraschen**, om `adb logcat` finns till hands:
   `adb logcat -d | grep -i -e OutOfMemory -e northstream`.

## Rättelse 2026-12-09 (efter jämförelsen med release 328a1a0)

Följande tidigare slutsatser stöds **inte** längre av mätningarna och ska inte användas:

1. *"Antalet filmer är inte känt"* – det är nu känt: **217 000 filmer, 47 000 serier,
   56 000 kanaler**.
2. *"Felet kan komma vid 40 000 filmer på en svag box"* – med realistiska fält (400 tecken
   handling + ström-URL) tog heapen slut **efter 142 496 av 217 000 filmer** vid 192 MB i JVM, med
   56 000 kanaler och 47 000 serier redan inlästa. Vid 256 MB tog den också slut; först vid
   400 MB rymdes allt (263 MB använt).
3. *"Den nya APK:n kan ha en regression"* – nej. Hela data- och kataloglagret är byte-identiskt
   med `328a1a0`. Se `REGRESSION-JAMFORELSE.md`.
4. *"Den tidigare APK:n fungerade med leverantören"* – inte verifierat. All dokumenterad
   verifiering använde 6–12 filmer; ingen katalog över 12 filmer har testats på enhet.
5. Siffrorna i §2 (ca 950 B/film) gäller **med** handling. Utan handling är det ca 420 B/film.

Det som står kvar och stämmer: texten kommer bara från `OutOfMemoryError`, ingen cache skrivs vid
minnesfel, Hem laddar alla tre katalogerna på mobilen, och filmparsningen strömmar svaret.

## 7. Vad som inte ändrades

Ingen appkod, inga tester, ingen commit, inget push, ingen release, inget versionsnummer. Endast
den här rapporten är skriven.
