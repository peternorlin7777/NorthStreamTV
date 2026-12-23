# Filmcache: livscykel vid övergången 2 → 3

Gäller filmer i `CatalogCache`. Live-TV och Serier är kvar i format 2 och påverkas inte.

## Filer i en profil

| Fil | Innehåll |
|---|---|
| `movies.tsv` | Format 3: rubrik med fingeravtryck, trunkeringsflagga och radantal; rader utan handling och utan URL |
| `movies.v2.tsv` | 2.2.3:s format 2, kvar som reserv. Handling finns i raden men läses aldrig |
| `movies.stamp` | Tidpunkten för den senaste verifierade format 3-skrivningen |

Format 3-rubriken: `#northstream<TAB>3<TAB><fingeravtryck><TAB><trunkerad><TAB><antal rader><TAB><crc32>`.
Kontrollsumman är CRC32 över varje byte efter rubrikraden, skriven som åtta hexsiffror.

## När en gammal fil byts

Vid första cacheanropet i processen (start):

1. En filmfil vars rubrik är version 2 byts namn till `movies.v2.tsv` och behålls.
2. En filmfil med version 3 gör att en befintlig reserv raderas, men bara om filen är
   komplett: inte trunkerad, rubrikens radantal stämmer med filen och varje rad har tolv fält.
3. En filmfil som är version 3 men trunkerad, kort eller trasig behåller reserven.
4. Format 1 (rubrik utan version, autentiserad URL) raderas direkt, även utan nät.
5. Andra versioner, halvskrivna `.tmp`-filer och främmande rubriker raderas.

## När reserven används

`read` öppnar `movies.tsv` först. Saknas den eller har den fel version läses `movies.v2.tsv`
med `decodeMovieV2`, som hoppar över handlingskolumnen. Reserven räknas alltid som
inaktuell: `meta` svarar bara för format 3, så nästa start försöker hämta igen.

## När en ny katalog godkänns

1. Filen skrivs till `movies.tsv.tmp`.
2. Tempfilen byter namn till `movies.tsv`.
3. Rubriken läses tillbaka: version 3, rätt fingeravtryck och rubrikens radantal måste vara
   exakt listans storlek.
4. Hela filen läses som byte: antalet `I`-rader måste vara samma, varje rad måste ha tolv
   tabbar, och CRC32 över filens innehåll måste stämma med rubriken. Inget minne byggs upp
   och ingen sträng skapas per rad.
5. Först då skrivs `movies.stamp`.
6. Om katalogen inte är trunkerad raderas `movies.v2.tsv`.
7. Om verifieringen misslyckas raderas den nya filen, stämpeln skrivs inte, och reserven
   ligger kvar.

## Vad verifieringen kontrollerar

| Kontroll | Ja |
|---|---|
| Rubrikens prefix och formatversion 3 | Ja |
| Fingeravtryck för server och konto | Ja |
| Rubrikens radantal mot listan | Ja |
| Rubrikens radantal mot filen | Ja |
| Antal rader i filen | Ja |
| Tolv fält i varje rad | Ja |
| Trunkeringsflagga för reservradering | Ja |
| CRC32 för filens innehåll | Ja, både vid skrivning och vid återläsning |
| Varje rad avkodas som text | Nej, se nedan |

Raderna skrevs från giltiga `Movie`-objekt, så innehållet var läsbart när det skrevs.
Verifieringen kontrollerar struktur, antal och CRC32, men avkodar inte varje rad. CRC32
upptäcker ändrade byte, men är ingen kryptografisk signatur. Avkodning av varje rad hade
kostat just det skräp som minnesbudgeten inte har råd med direkt efter en nedladdning.

## Fel och avbrott

| Händelse | `movies.tsv` | `movies.v2.tsv` |
|---|---|---|
| Hämtning misslyckas | orörd | orörd |
| Hämtning avbryts | orörd | orörd |
| OOM under parsning | orörd (reserven visas) | orörd |
| OOM under skrivning | tempfil städas | orörd |
| Verifieringen underkänner filen | ny fil raderas | orörd |
| Processkrasch före namnbyte | orörd | orörd |
| Processkrasch efter namnbyte | ny fil finns | raderas vid nästa start om v3 är komplett |

## Nedgradering till 2.2.3

2.2.3 behåller bara filer vars rubrik har version 2. En format 3-fil tas bort, så ingen rad
kan läsas med fel kolumnordning. `movies.v2.tsv` har rubrik 2 och lämnas orörd av svepet,
men 2.2.3 öppnar den aldrig. Filmer laddas då ner på nytt.

Reglerna är hämtade från 2.2.3:s egen källkod i release-commit `328a1a0`, och den faktiska
APK:en (`release/NorthStreamTV-2.2.3.apk`, versionName 2.2.3, versionCode 10,
SHA-256 `7852dab4…`) kördes på en emulator med **Android 12 (API 31)**:

- Första cacheåtkomsten i en ny process tog bort `movies.tsv` (format 3) och dess stämpel.
- `movies.v2.tsv` var byte-identisk efteråt (SHA-256 `029a09b3…`).
- `northstream_sources.xml` och `northstream_favorites.xml` var byte-identiska.
- Inget undantag syntes i logcat, och de två befintliga profilerna fanns kvar.

## Profiler

Varje profil har sin egen katalogmapp. Svepet går igenom alla profiler, men rör bara
reservfiler som är överflödiga. En profils hämtning skriver och raderar aldrig i en annan
profils mapp.
