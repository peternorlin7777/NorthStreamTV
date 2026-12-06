# Fas 10.11b – read-only avstämning av testsviten

**Typ:** undersökning, endast läsning. Inga produktionsfiler, tester, APK:er, commits, staging eller pushningar har ändrats eller skapats.
**Utförd:** 6 dec. 2026.
**Slutsats i en rad:** en klass saknas i den senaste räkningen därför att fas 10.10 avslutades med `rm -rf app/src/test/java/com/northstream/tv/perf`, vilket tog bort hela `perf`-katalogen – inte bara probe-filen. Katalogen innehöll även `PerformanceBaselineTest` med **7 testmetoder**, och därför föll både klassantalet (92 → 91) och testantalet (682 → 675) med exakt samma siffror som avvikelsen.

---

## 1. Slutligt verifierat antal

| Mått | Värde | Hur det verifierades |
|---|---|---|
| Testklasser i källan | **91** | 91 `.kt`-filer under `app/src/test/java` innehåller `@Test` |
| Testmetoder i källan | **682** | summan av `@Test` över de 91 filerna |
| Kompilerade testklasser | **91** | `app/build/tmp/kotlin-classes/debugUnitTest/**/*Test.class` |
| Resultatfiler (XML) | **91** | `app/build/test-results/testDebugUnitTest/TEST-*.xml` |
| Körda testfall | **682** | 682 `<testcase>`-noder; `tests="682"` i summa |
| Skippade | **0** | `skipped="0"` i samtliga 91 XML |
| Fel / errors | **0 / 0** | `failures="0"`, `errors="0"` i samtliga 91 XML |

Alla fyra mängder är identiska: **91 klasser, 682 tester**. Det finns ingen klass som kompileras men saknar resultat, ingen XML utan kompilerad klass och ingen källfil vars `@Test` inte återfinns i resultatet. Minst en klass har 1 test, den största 19.

**Svar på fråga 6:** ja – samtliga 682 tester har körts. Varje XML har ett `tests`-antal som exakt motsvarar antalet `<testcase>`-noder i samma fil, summan är 682, och ingen klass är markerad som skippad.

---

## 2. Jämförelse mot Git HEAD `2914281` (fråga 1)

| Post | Värde |
|---|---|
| HEAD | `2914281` (`Hide the phone player overlay until the viewer taps`) |
| Testfiler i HEAD | 51 filer under `app/src/test` |
| Testfiler på disk i dag | 91 filer med tester (87 `.kt`-filer totalt i testträdet) |
| Testfiler i HEAD som saknas på disk | **inga** – alla 51 finns kvar |
| Otrackade testfiler | 36 poster (`??`) |

Slutsatsen är att **ingen spårad testfil har tagits bort** sedan HEAD. Det var också vad fas 10.11 kontrollerade – och det var där felet i 10.11-rapporten låg: `PerformanceBaselineTest.kt` var *aldrig spårad* (den skapades i fas 8.5.1 och låg kvar som `?? app/src/test/java/com/northstream/tv/perf/`), så en borttagning av den syns inte i `git status` alls. Frånvaron av ` D `-poster bevisar bara att spårade filer är intakta.

---

## 3. Test source sets och Gradle-testuppgifter (fråga 2)

| Post | Värde |
|---|---|
| Source sets under `app/src` | `main`, `test` (ingen `androidTest`, ingen `testDebug`, ingen `testRelease`, inga `testFixtures`) |
| Unit-testuppgifter | `app:testDebugUnitTest` (den som används), `app:testReleaseUnitTest` |
| Instrumenteringsuppgifter | `connectedDebugAndroidTest` m.fl. – **NO-SOURCE**, det finns inga androidTest-källor |
| Filter/exkluderingar i `app/build.gradle.kts` | inga; `testOptions` sätter bara `isReturnDefaultValues` och `isIncludeAndroidResources` |
| Byggtyper | `debug` och `release`; båda testuppgifterna kompilerar samma `app/src/test` |

Det finns alltså **en enda testsource set** och **en enda relevant testuppgift** i arbetsflödet. Ingen klass kan ha filtrerats bort av Gradle: `testDebugUnitTest` rapporterar 91 klasser, vilket är exakt antalet klasser i källan.

---

## 4. Varför klassen saknas (fråga 3 och 4)

### 4.1 Den utlösande raden

Sessionsloggen `~/agent-output.log` (rad 21415) visar hur fas 10.10 avslutades, strax efter probe-körningen och efter att baslinjen mätts:

```
$ cd /workspace/chats/4a15090805ccd3ef8c08d65d && rm -rf app/src/test/java/com/northstream/tv/perf && echo "probe borta"; \
  git status --porcelain | grep -vE "^( M| M )" | grep -E "perf|Phase1010" || echo "inga spår av proben"; …
probe borta
inga spår av proben
HEAD=2914281 staging=0
116
```

Kommandot skulle ta bort probe-filen `perf/Phase1010ProbeTest.kt` men tog bort **hela katalogen**. I `perf/` låg sedan fas 8.5.1 även `PerformanceBaselineTest.kt`. `git status`-kontrollen som följde letade bara efter poster som innehöll `perf` eller `Phase1010` bland *otrackade* filer och rapporterade därför "inga spår av proben" – men den kunde inte se att en andra, också otrackad, fil försvann i samma kommando.

### 4.2 Varför det inte syntes i Git

- `app/src/test/java/com/northstream/tv/perf/` var otrackad sedan fas 8.5.1 (`?? app/src/test/java/com/northstream/tv/perf/` syns i loggen både vid rad 2298 och 13465).
- En borttagning av en otrackad fil ger ingen `git status`-post, ingen `git log --diff-filter=D`-post och ingen `git checkout`-återställning.
- Inga andra borttagningar finns i loggen: `git clean` och `git checkout --` förekommer inte alls i sessionen, och den enda `rm` som rör testkällan utöver `rm -rf …/perf` är `rm -f …/components/CoilProbeTest.kt` (rad 19289), som skedde **före** 10.9-körningen och därför aldrig ingick i någon svit.

### 4.3 Klassens innehåll: 7 testmetoder

`PerformanceBaselineTest` fanns kvar i Gradle's byggcache som kompilerad klass från den sista kompileringen före borttagningen (cachepost `3566fd34b17dceb17597bf023d182112`, skriven 14:34; 10.9-sviten kördes 15:37 och 10.10-baslinjen 15:49, borttagningen strax efter). Klassen lästes ut till `/tmp/pb-43847.class` och räknades med `javap -p -v`:

```
7 metoder med RuntimeVisibleAnnotations → org.junit.Test:
  buildHomeRows scales with the catalog size
  buildHomeRows is re-run when only the favourites change
  home rows leave the composing thread
  local stores read during composition
  library view models are not kept for profiles that were left
  reopening a profile reads its catalogues from the stored copy
  catalog filter and sort pass over a large catalog
```

Klassen var alltså **1 klass med 7 tester** – exakt den differens som skulle förklaras.

### 4.4 Fråga 4, punkt för punkt

| Möjlig orsak | Svar |
|---|---|
| Inte längre kompileras | **Ja, indirekt** – filen finns inte längre, så den kompileras inte. Ingen kompileringsfelssituation: dagens 91 klasser kompilerar och körs. |
| Har flyttats | Nej. Ingen flytt finns i loggen; katalogen raderades. |
| Exkluderas | Nej. Inga filter/exkluderingar i Gradle-konfigurationen. |
| Bytt namn | Nej. Ingen namnändring av någon testklass i sessionen. |
| Räknas annorlunda av rapporteringsmetoden | **Nej.** Metoden är identisk i alla faser (samma skript: glob över `TEST-*.xml`, summa av `tests`-attributet). Skillnaden är en verklig borttagning, inte en mätartefakt. |

---

## 5. Avstämning siffra för siffra (fråga 5 och 7)

| Tidpunkt | Källor | Klasser | Testmetoder |
|---|---|---|---|
| Fas 10.7 | 90 filer (inkl. `PerformanceBaselineTest`) | 90 | 664 |
| Fas 10.8 | +11 tester, inga nya klasser | 90 | 675 |
| Fas 10.9 | +`ChannelLogoTest` (5) +`ChannelLogoSitesTest` (2) | 92 | 682 |
| Fas 10.10, baslinje (15:49) | oförändrat | 92 | 682 |
| **Efter `rm -rf …/perf`** | −`PerformanceBaselineTest` (7) | **91** | **675** |
| Fas 10.11, före nya tester | oförändrat | 91 | 675 |
| Fas 10.11, efter +7 i `XtreamGuideTest` | +7 | **91** | **682** |

Räkningen går jämnt ut: `682 − 7 = 675` och `92 − 1 = 91`. Differensen är alltså inte en rapporteringsartefakt utan **7 verkliga tester i 1 verklig klass** som togs bort av misstag. Att 10.11-slutsiffran råkade bli 682 igen beror på att 10.11 lade till exakt 7 nya tester i `XtreamGuideTest` – samma summa, men **inte samma svit**.

Hade `PerformanceBaselineTest` funnits kvar i dag skulle sviten vara **92 klasser / 689 tester**.

### 5.1 Metodjämförelse (varför mätningen själv inte är felet)

Samma skript användes i 10.8, 10.9, 10.10 och 10.11 (identisk text i loggen, t.ex. rad 19825 och 20863):

```python
for p in glob.glob("app/build/test-results/testDebugUnitTest/TEST-*.xml"):
    m = re.search(r'tests="(\d+)" skipped="(\d+)" failures="(\d+)" errors="(\d+)"', open(p).read(4000))
    if m: classes += 1; t += int(m.group(1)); …
```

Dagens mätning är dessutom korsverifierad mot två oberoende källor (kompilerade `.class`-filer och `@Test` i källan), vilket de tidigare rapporterna inte gjorde. Det var just den korsverifieringen som avslöjade avvikelsen.

---

## 6. Vad som gick förlorat och vad det betyder

De sju testmetoderna i `PerformanceBaselineTest` mätte prestanda/komposition:

- `buildHomeRows` skalning med katalogstorlek och omkörning vid ändrade favoriter,
- att hemraderna lämnar kompositionstråden,
- att lokala lager läses under komposition,
- att bibliotekets ViewModels inte behålls för profiler man lämnat,
- att en återöppnad profil läser katalogerna från den sparade kopian,
- filter/sortering över en stor katalog.

Det är **täckningsförlust, inte ett fel**: inget av dagens 682 tester faller, men de sex ovanstående beteendena bevakas inte längre av sin ursprungliga prob. Några av dem tangeras av `LibraryFlowLifecycleTest`, `LibraryScreenTest` och `ProfileLifecycleTest`, men de är funktionella tester, inte mätningar.

**Rekommendation (inte utförd, fasen är read-only):** återställ `app/src/test/java/com/northstream/tv/perf/PerformanceBaselineTest.kt` (7 tester, t.ex. rekonstruerad från den kompilerade klassen i `/tmp/pb-43847.class` eller från fas 8.5.1:s beskrivning) och lägg den under versionskontroll så att en framtida katalogborttagning syns i Git. Om klassen inte ska tillbaka bör borttagningen beslutas och dokumenteras som en medveten täckningsminskning.

---

## 7. Korrigeringar av tidigare rapporter

1. **`docs/phase-10.11-report.md`, avsnitt 3.3 och 7.5:** påståendet att "inga testfiler har tagits bort" gäller bara spårade filer. Korrekt: en otrackad testklass (`PerformanceBaselineTest`, 7 tester) togs bort i 10.10. Baslinjedifferensen är därmed förklarad och inte längre en öppen fråga.
2. **`docs/phase-10.10-inventory.md`, avsnitt om proben (rad 23):** "kördes och raderades" bör preciseras: kommandot raderade hela `perf/`-katalogen och därmed även `PerformanceBaselineTest`.
3. **`docs/phase-8.5.1-performance-baseline.md` (rad 354):** anger 4 tester för klassen. I sin sista kompilerade form hade den 7; den utökades alltså efter 8.5.1. Den siffran är den som gäller för avstämningen.

---

## 8. Git-status efter undersökningen

| Post | Värde |
|---|---|
| HEAD | `2914281` (oförändrad) |
| Staging | tom |
| Porcelain-poster | 121 (oförändrat sedan 10.11; `docs/` är en enda otrackad post `?? docs/`, så en ny fil där ändrar inte summan) |
| Nya eller ändrade filer av denna fas | endast `docs/phase-10.11b-test-reconciliation.md` |
| Tester/produktionskod | orörda |
| APK | ingen byggd |

Klassen som användes som bevis lästes ut till `/tmp/pb-43847.class` utanför arbetsytan; inga filer i arbetsytan skapades eller ändrades för mätningen.

---

## 9. Kvarstående begränsningar

1. De ursprungliga XML-filerna från 10.9/10.10 finns inte kvar (resultatkatalogen rensas vid varje fullkörning), så beviset för klassens 7 tester kommer från den kompilerade klassen i Gradle-cachen och från sessionsloggens kommandon – inte från en sparad `TEST-…PerformanceBaselineTest.xml`.
2. Exakt vilken sekund `rm -rf` kördes går inte att läsa ur loggen; att det skedde efter 10.10-baslinjen (15:49) och före 10.11 (16:1x) framgår av loggens ordning.
3. Klassen är inte återställd – det ligger utanför en read-only-fas och kräver ett beslut.
