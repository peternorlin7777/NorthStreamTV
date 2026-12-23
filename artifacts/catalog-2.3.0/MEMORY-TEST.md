# Minnestest – 217 000 filmer (2.3.0, komplettering)

Datum: 2026-12-11. Separat prov, inte en del av den vanliga testsviten.
Provet körs som egen JVM via `CatalogHeapProbe`.

## Miljö och budgetar

| Prov | Heap-tak | Budget | Syfte |
|---|---|---|---|
| `--update` | `-Xmx192m` | 140 MB | Appens verkliga uppdateringsväg, ingen gammal lista i minnet |
| `--update-hold` | `-Xmx320m` | 220 MB | Gammal lista kvar i minnet medan den nya byggs |
| `217000` | `-Xmx192m` | – | Kall parsning av hela katalogen |
| `217000 --cycles 200` | `-Xmx192m` | – | Upprepad sökning och sortering |

Budgetarna kontrolleras automatiskt i provet och i JUnit-testet. Ett överskridande ger
underkänt. De höjdes aldrig för att få ett godkänt resultat.

## Resultat

| Scenario | Före | Under | Efter | Utfall |
|---|---|---|---|---|
| Kall start, 217 000 | – | 105 MB | 105 MB | OK |
| Uppdatering utan gammal lista | 4 MB | 84–104 MB | 75 MB | OK, 140 MB-budget, marginal 36–56 MB |
| Uppdatering med gammal lista i minnet | 75 MB | **216–220 MB** | 145 MB | OK, 220 MB-budget, marginal 0–4 MB |
| 200 sök-/sortvarv, två omgångar | 105 MB | 104 MB | 104 MB | Stabilt |
| Tak: 3 000 titlar, gräns 2 500 | – | – | – | `keep=2500`, ingen OOM |

`--update-hold` rapporterar `old=217000 new=217000 held=true` och `sampleMs=5`, alltså
provtagning var femte millisekund under hela förloppet. Efter kontrollsumman gav tre
mätningar 220, 219 och 217 MB, och den fullständiga sviten gav 216 MB. Före
kontrollsumman låg mätningarna på 208–212 MB.
Ökningen beror på den extra genomläsningen för CRC32, inte på att listorna blivit större:
`afterMb` är 145 MB i båda fallen.

## Vad som minskade minnet

| Ändring | Effekt |
|---|---|
| Strängdelning för betyg, år, genre, tid och filändelse | Varje unik sträng lagras en gång i stället för en gång per film. `beforeMb` föll från 105 till 75 MB, `afterMb` från 209 till 145 MB |
| Filändelsen normaliseras en gång per unikt värde | Ingen ny sträng per film |
| Årtal kopieras bara när det är längre än fyra tecken | Ingen `substring` per film |
| Förallokerad filmmatris | Inga tillväxtkopior av 217 000-referensmatrisen |
| Filmraden skrivs direkt till filen | Ingen fältlista per film vid cachen |
| Tidsstämpeln skrivs som siffror med en återanvänd buffer | Ingen `toString` per film |
| Verifieringen räknar byte, inte rader | Ingen sträng per rad efter nedladdningen |
| CRC32 beräknas strömmande i samma genomläsning | Ingen extra pass över raderna vid skrivning |

## Vad mätningen betyder

- 208–212 MB är det högsta **observerade** värdet med provtagning var 5:e ms. Det är inte en
  garanterad absolut topp; en kortare topp mellan två prover kan ha missats.
- Värdet innehåller både den gamla listan, den nya listan och skräp som skräpsamlaren ännu
  inte hunnit ta.
- Att två 217 000-listor inte får plats i 192 MB är bekräftat. Appens egen väg håller aldrig
  båda: sektionen sätts till Loading innan den nya hämtningen, och den lagrade filen öppnas
  bara när den ska visas.

## OOM-skydd i provet

| Resultat | Betydelse | Exitkod |
|---|---|---|
| `OOM catalog` | Parsern fick slut på minne och returnerade en delvis lista | 2 |
| `OOM harness` | Provets egen JVM fick slut på minne utanför katalogens signal | 3 |
| `PARTIAL` | Listan blev kortare än väntat utan minnessignal | 4 |

## 250 000 filmer – hold-test (2026-12-12)

Samma prov som 217 000, men med det högsta tillåtna antalet filmer. Provet kördes som
JUnit-testet `250000 old movies stay in memory while the update builds the new list`
(`-Xmx384m`, timeout 600 s, provtagning var 5:e ms).

| Mätning | Värde |
|---|---|
| Gamla listan | `old=250000` |
| Nya listan | `new=250000` |
| Gamla listan nåbar under bygget | `held=true` |
| Före | 165 MB utan explicit GC, 86 MB med |
| **Topp** | **211 MB utan explicit GC** (fyra körningar; 207 MB i sviten), 212 MB med GC tillgänglig |
| Efter | 191 MB utan explicit GC, 169 MB med |
| Budget | 220 MB |
| Marginal | 9 MB |
| Prov | `sampleMs=5`, `samples=260–284` |
| Cachefil | `cacheBytes=29 944 634` (28,6 MiB) |

**Resultat: budgeten hålls utan explicit GC.** Båda katalogerna är kompletta, den gamla listan
är nåbar under hela bygget och toppen är 211 MB i fyra körningar med `-XX:+DisableExplicitGC`
och 212 MB i den vanliga körningen. Den tidigare toppen 278 MB kom från listvägen.

### Strömmande skrivning

`CatalogCache.writeMovieStream` tar emot varje rad från `XtreamParser.streamMovieCatalog` och
skriver den direkt till `.body`-filen under CRC32-beräkning. Ingen ny `List<Movie>` existerar
under nedladdningen. Filen skrivs till en temp-fil, byts in atomiskt, verifieras med CRC32 och
en fullständig genomläsning, och läses först därefter tillbaka som den nya katalogen. Fel,
avbrott och `OutOfMemoryError` faller tillbaka på den lagrade katalogen.

Tre ändringar sänkte toppen:

| Ändring | Effekt |
|---|---|
| `MovieFileDecoder` delar grupp, filändelse, betyg, speltid, år, genre och källa | 250 000 rader pekar på samma strängar i stället för 250 000 kopior; cirka 60 MB |
| `fields` delar raden på plats och återanvänder en fältlista | Ingen radkopia och ingen lista per rad; cirka 120 MB mindre skräp vid återläsning |
| Inget explicit GC-anrop | Kravet är att appen inte får be om en insamling. Anropet är borttaget; toppen är 211 MB ändå |

Budgeten (220 MB) och kataloggränsen (250 000) är **oförändrade**.

## Kvarstående begränsning

Provet körs på JVM i utvecklingsmiljön, inte på den fysiska TV-boxen. Siffrorna visar vad
appen begär av heapen, inte hur Android-delens skräpsamlare beter sig på boxen. Marginalen är
9 MB. Toppen ligger under budgeten därför att den vanliga ungdomsinsamlingen sker under den
stora JSON-tolkningen; appen ber aldrig om en insamling. Ett försök med en magrare återläsning
sänkte allokeringen så mycket att ungdomsinsamlingen uteblev och toppen steg till 308 MB. Den
vägen är därför inte använd. En annan skräpsamlare kan ge ett annat värde.
