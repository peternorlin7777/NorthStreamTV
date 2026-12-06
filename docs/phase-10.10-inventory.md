# Fas 10.10 – prestandainventering och mätning

Ren undersökningsfas: inga produktionsfiler, tester, beroenden eller datamodeller ändrades, ingen APK
byggdes, ingen commit/push/staging. HEAD är fortfarande `2914281`.

**Sammanfattning:** båda fynden är strukturellt verkliga men små i tid och minne. `SourceStore.load()`
mättes till **0,003 ms (0 profiler) – 0,60 ms (10 profiler)** inklusive en riktig AES/GCM-dekryptering
per profil, alltså långt under en bildruta; kvarhållna `SeriesDetailViewModel` kostar **~37 KiB per
serie** och frigörs när profilen lämnas. Ingen av dem motiverar en ändring utan en mätning på riktig
hårdvara som visar något annat. Prioritet: **P3 – lämna oförändrat tills vidare**, med tröskel och
minsta säkra åtgärd dokumenterade nedan.

## 1. Mätmetod

| Mätning | Verktyg | Körning |
| --- | --- | --- |
| `SourceStore.load()` totalt, med/utan dekryptering, antal dekrypteringar | temporär probe i testkällan (Robolectric, riktig `SharedPreferences`, riktig `kotlinx.serialization`, riktig JCE AES/GCM) | 3 uppvärmningar + 20 körningar, median |
| Antal skapade/kvarhållna seriedetalj-ViewModels | samma probe: `ProfileViewModelHost` + `SeriesDetailPane` med räknande `ContentRepository` | 1 körning per navigationssekvens |
| Minneskostnad per kvarhållen seriedetalj | samma probe: 20 syntetiska `SeriesDetail` (5 säsonger × 100 avsnitt) med `System.gc()` före/efter | 1 körning |
| Kallstart och huvudtrådsstopp | `adb shell am start -W` och `logcat` (Choreographer "Skipped N frames") på båda emulatorerna | 8 kallstarter per enhet, 3 loggade starter per enhet |
| Baslinje testsvit | `testDebugUnitTest --no-build-cache` med rensade resultat | **682 tester, 92 klasser, 0 fel** (2m47s) |

Proben låg i `app/src/test/java/com/northstream/tv/perf/Phase1010ProbeTest.kt`, kördes och **raderades
därefter**; `git status` innehåller inga spår av den (samma 116 förändrade filer som före fasen, alla
från tidigare faser). Källan finns i avsnitt 5 så att mätningen kan göras om.

**Vad som inte kan mätas i den här miljön:** själva Android Keystore-anropet. Det kräver en
instrumentationstest (`app/src/androidTest` finns inte och `androidx.test:runner` är inte ett beroende –
att lägga till det vore ett nytt beroende), eller ett `Trace`-avsnitt i produktionskoden (förbjudet i
denna fas). JCE-mätningen nedan är därför en **undre gräns** för dekrypteringstiden.

## 2. Del 1 – credential-dekryptering vid uppstart

### 2.1 Inventering

| Plats | Vad som händer |
| --- | --- |
| `ui/NorthStreamApp.kt:44` | `var sources by remember { mutableStateOf(container.sourceStore.load()) }` – anropas **under första kompositionen**, alltså på huvudtråden |
| `ui/mobile/NorthStreamMobileApp.kt:42` | exakt samma rad i mobilskalet |
| `data/local/SourceStore.kt:32-35` | `load()` = `loadStored()` (SharedPreferences-läsning + JSON-decode) → `migrateLegacyPasswords()` → `map { it.toDomain() }` |
| `SourceStore.kt:104-114` | `toDomain()` anropar `cipher.decrypt()` **en gång per profil** med icke-tom ciphertext |
| `data/local/CredentialCipher.kt:35-47` | `decrypt()` gör `Cipher.getInstance` + `secretKey()` |
| `CredentialCipher.kt:61-77` | `secretKey()` öppnar `KeyStore.getInstance("AndroidKeyStore")`, `load(null)`, `getKey(alias)` – **per dekryptering**, under en processvid `KEY_LOCK` |
| migrering `SourceStore.kt:78+` | äldre plaintext-poster krypteras och skrivs om vid första läsningen (extra Keystore-anrop) |

`SourceStore.load()` anropas bara från de två skalen; ingen bakgrundsväg finns.

**Rotorsak:** uppstarten läser och dekrypterar alla profiler synkront i den första kompositionen. Varje
profil kostar ett Keystore-uppslag (`KeyStore.load` + `getKey`) plus en AES/GCM-operation, och alla
dekrypteringar serialiseras genom `KEY_LOCK`. Kostnaden skalar linjärt med antalet profiler och med
Keystore-latensen på enheten.

### 2.2 Uppmätta värden (JVM/Robolectric, median av 20 körningar)

| Profiler | `load()` totalt | varav utan dekryptering (prefs + JSON) | Dekrypteringar | Dekryptering totalt |
| --- | --- | --- | --- | --- |
| 0 | 0,003 ms | 0,002 ms | 0 | 0,000 ms |
| 1 | 0,174 ms | 0,070 ms | 1 | 0,052 ms |
| 5 | 0,471 ms | 0,084 ms | 5 | 0,199 ms |
| 10 | 0,599 ms | 0,076 ms | 10 | 0,428 ms |

- Prefs + JSON är i praktiken konstant (~0,08 ms) oavsett antal profiler i det här intervallet.
- Marginalkostnaden per profil är **~0,04–0,05 ms** med en JCE-nyckel i minnet.
- Antal dekrypteringar = antal profiler med sparat lösenord (exakt 1 per profil, verifierat med
  räknande cipher). M3U-profiler utan lösenord dekrypteras inte.

### 2.3 Uppmätt på enheten (4 profiler på båda)

| Enhet | Kallstart `TotalTime` (8 körningar) | Median | Choreographer under start (3 körningar) |
| --- | --- | --- | --- |
| TV `emulator-5558` | 2837, 2479, 2729, 2107, 2283, 2408, 2430, 2203 ms | **2419 ms** | 89, 92, 119 tappade bildrutor (~1,5–2,0 s blockerad huvudtråd) |
| Telefon `emulator-5554` | 2771, 2359, 2009, 2441, 1862, 2206, 2118, 2088 ms | **2162 ms** | 87, 70, 82 tappade bildrutor (~1,2–1,4 s) |

`am start -W` visar "Displayed" för hela appstarten; loggen visar att huvudtråden står still ~1–2 s under
starten. **Den siffran kan inte tillskrivas `load()`** med de verktyg som finns här: `load()` mättes till
under 1 ms för 10 profiler, och för att separera Keystore-delen krävs instrumentation (se 1).

### 2.4 Skillnad mellan mätning och uppskattning

| Post | Status | Värde |
| --- | --- | --- |
| `load()` med 0/1/5/10 profiler (prefs + JSON + AES/GCM) | **mätt** | 0,003–0,599 ms |
| Antal dekrypteringar | **mätt** | 1 per profil med lösenord |
| På huvudtråden? | **mätt (kodväg)** | ja – `remember { load() }` i första kompositionen |
| Keystore-kostnad per profil på enhet | **uppskattning** | 0,5–5 ms per dekryptering (typiskt för `KeyStore.getKey` med hardware-backed nyckel; kan vara högre på långsam box) |
| `load()` totalt på enheten med 4 profiler | **uppskattning** | ~2–20 ms (mätt JVM-del + Keystore-uppskattning) |
| Andel av den uppmätta 1–2 s långa startpausen | **inte mätt** | bedöms liten; startpausen domineras av annat (tema, första komposition, katalog-CPU) |
| Minneskostnad för 10 profiler i listan | **uppskattning** | några tiotal KiB (namn, url, användarnamn, dekrypterat lösenord i minnet) |

### 2.5 Kan asynkron laddning införas säkert?

Ja, men det kräver en synlig tillståndsflagga, inte bara en tom lista:

- **Tom/felaktig vy:** `sources` får inte börja som `emptyList()`, för då visar `SourcesScreen` sin
  tomma vy ("Lägg till din första profil") i en eller två bildrutor. Minsta säkra form: `null` =
  "läser profiler" och en explicit laddningsvy (samma `EmptyPane`/`Loading`-mönster som biblioteket
  redan använder). På en kall start är detta enstaka bildrutor; på en varm start kan det synas.
- **Race conditions:** `load()` och `save()`/`delete()` delar redan `STORE_LOCK`, så en
  bakgrundsläsning kan inte interleavea med en skrivning. Enda nya risken är att en sparad lista
  skriver över en senare anländ laddning; det undviks genom att bara sätta `sources` från
  `LaunchedEffect` när den fortfarande är `null` (eller genom att låta `save()` vara den enda
  skrivaren av state efter att laddningen landat).
- **Förlorade profiluppdateringar:** ingen ny risk – användaren kan inte spara innan listan visats.
- **Säkerhet:** dekrypteringen sker på en annan tråd men med samma `CredentialCipher`; plaintext
  lämnar aldrig `PlaylistSource`-objektet i minnet som förut, inget loggas, inget cachas. `KEY_LOCK`
  serialiserar fortfarande Keystore-åtkomsten.
- **TV/mobilnavigation:** skalen äger `sources`-state; navigering startar först när listan finns, så
  `ProfileViewModelHost`/`ReleaseProfileViewModelStore` påverkas inte.

**Minsta säkra åtgärd:** låt `load()` gå i `LaunchedEffect` + `Dispatchers.IO` med `null` som
"laddar"-tillstånd i båda skalen (två filer + en liten tillståndsgren i `SourcesScreen`), och behåll
den synkrona `load()` som fallback om Keystore är otillgänglig.

**Risker:** en synlig "läser profiler"-rad vid varje kall start (kan upplevas som långsammare även när
den inte är det), och en ny tillståndsgren i `SourcesScreen` som måste testas i både TV- och
mobillayout. **Prioritet: P3 – lämna oförändrat.** Mätt kostnad är <1 ms utan Keystore; åtgärda först
om en mätning på riktig TV-box visar att `load()` tar mer än en bildruta (16 ms) eller om
Keystore-latensen visar sig vara tvåsiffrigt antal millisekunder per profil.

## 3. Del 2 – en ViewModel per serie

### 3.1 Inventering

| Plats | Vad som händer |
| --- | --- |
| `ui/library/SeriesDetailScreen.kt:117-122` | `viewModel(key = "series_detail_${series.id}", factory = …)` – nyckeln är **per serie**, i den store som råkar vara aktuell |
| `ui/mobile/MobileSeriesDetailScreen.kt:101-106` | exakt samma nyckel och mönster |
| `ui/library/ProfileViewModelHost.kt:67-87` | sätter `LocalViewModelStoreOwner` till profilens `ProfileViewModelStoreOwner`; `DisposableEffect` → `stores.leave(id)` när profilen lämnas |
| `ProfileViewModelHost.kt:115-148` | `ProfileViewModelStores` har **bara** `ownerFor`, `leaveActive`, `leave` och `onCleared` – alla rensar **hela** storen, ingen tar bort en enskild nyckel |
| `ui/NorthStreamApp.kt:110-140` | `Screen.Library` → `ProfileViewModelHost(current.source.workspaceKey())`; `Screen.Sources` → `ReleaseProfileViewModelStore()` |
| `ui/mobile/NorthStreamMobileApp.kt` | samma upplägg |
| `ui/library/LibraryScreen.kt:184-201` | `openSeriesDetail` / `closeDetail` är **state**, inte en navigationsstack: `openSeries = summary`, `closeDetail` nollställer den |
| `ui/mobile/MobileLibraryScreen.kt:383` | mobilen visar detaljen i en `key(...)`-gren; samma state-mönster |
| `SeriesDetailScreen.kt:587-621` | `SeriesDetailViewModel` håller `StateFlow<Loadable<SeriesDetail>>` (alla säsonger och avsnitt) och en `viewModelScope`-jobb |

**Rotorsak:** detaljens ViewModel-nyckel innehåller serie-id, men livstiden styrs av profilens store.
Att lämna detaljvyn tar bort kompositionen men inte nyckeln, så varje besökt serie behåller sitt
detaljobjekt och sin koroutin-scope till dess att profilen lämnas (eller byts).

### 3.2 Uppmätta värden

| Mätning | Resultat |
| --- | --- |
| Skapade `SeriesDetailViewModel` per serie | **1** (räknat som `seriesDetail`-anrop: serie A = 1, serie B = 1) |
| Kvar efter att detaljvyn lämnats | **1** – att öppna A igen gav **0 nya anrop** (ViewModel och dess `Ready`-state återanvändes) |
| Efter navigering mellan flera serier | **en per unik serie** (A + B = 2), inget återanvändande mellan olika id |
| Frigörs när profilen lämnas | **ja** – efter att ha lämnat profilen gav nästa öppning av A ett nytt anrop (2) |
| Minne per kvarhållen serie (100 avsnitt, 5 säsonger) | **~37 KiB** (20 detaljer = 742 KiB i JVM-proben) |

Tolkning: i en profilsession kostar varje besökt serie ~37 KiB plus en ViewModel med sin scope. 20
besökta serier ≈ 0,7 MiB; 100 ≈ 3,7 MiB. Allt frigörs när profilen lämnas, så det är begränsat till en
session och läcker inte mellan profiler (vilket `workspaceKey()`-mekanismen från 10.1 säkrar).

Uppskattning (inte mätt): på Android är objekt-overhead och strängdelning annorlunda, så verklig
kostnad per serie ligger sannolikt 1,2–1,8× JVM-siffran, dvs **~45–65 KiB**.

### 3.3 Behövs en `SeriesViewModelHost`?

En separat host skulle följa samma etablerade princip som `ProfileViewModelHost`
(`ProfileViewModelStores` → en `ViewModelStoreOwner` per identitet). Minsta form:

```
SeriesViewModelHost(seriesId) { … }   // en store per serie som aktivt visas,
                                      // föregående series store rensas när id:t byts
```

- **Tillbaka-navigation:** detaljen är state-baserad (`openSeries`/`closeDetail`) och fokus/scroll
  återställs via `FocusRestoreRequest`, inte via ViewModel – en rensning påverkar därför inte back.
- **Laddningsstatus:** en rensad ViewModel laddar om serien nästa gång (ett nätanrop). I dag visas den
  kvarhållna detaljen direkt. Det är den enda verkliga användarpåverkan: **snabbare återbesök byts mot
  mindre minne**.
- **Vald säsong/episod:** ligger i `remember(series.id)` i kompositionen, inte i ViewModel – påverkas
  inte, men nollställs ändå när panen lämnas (som i dag).
- **Uppspelning:** `onPlay` går via skalets `PlaybackSession`; ViewModel-rensning rör den inte, och
  `onCleared` avbryter bara en pågående detaljladdning.
- **Profilisolering:** hosten måste ligga *inuti* `ProfileViewModelHost`, annars blandas profiler.

**Minsta säkra åtgärd om den behövs:** en host som håller högst en seriedetalj-Store åt gången och
rensar den när `seriesId` byts (samma `ownerFor(id)`-mönster som `ProfileViewModelStores`), placerad
inuti profilen. **Risker:** ett extra nätanrop vid varje återbesök av en serie (kan synas som en
laddningssnurra där det i dag är omedelbart), och en ny livstidsmekanism som måste testas mot
rotation (actitity recreation) och profilbyte. **Prioritet: P3 – lämna oförändrat.** ~37 KiB per serie
och en hård gräns vid profilbyte motiverar ingen ändring; den kvarhållna detaljen är i dag en
användarfördel.

## 4. Del 3 – test- och verktygsunderlag

### 4.1 Befintliga tester som rör områdena

| Test | Täcker |
| --- | --- |
| `data/local/SourceStoreTest` (11) | lagring, kryptering på disk, migrering, `save(null)`-kontraktet |
| `ui/library/ProfileViewModelHostTest` (11) | **en** ViewModel per profil, rensas när profilen lämnas, överlever config change, överlever spelaren ovanpå, snabba profilbyten, återöppning laddar om, mobilens workspace |
| `ui/library/ProfileLifecycleTest` | profilens livscykel: kataloger, favoriter, resuméer |
| `ui/AppProfileRecreationTest`, `ui/library/ProfileActivityRecreationTest` | profilens store över activity-recreation |
| `ui/SeriesFlowTest`, `ui/ProfileEditWorkspaceTest` | detaljvy/säsonger/avsnitt resp. workspace-identitet vid profilredigering |
| `ui/mobile/MobileLibraryScreenTest`, `MobileFocusRestoreTest`, `MobileNarrowLayoutTest`, `MobileTabletLayoutTest`, `MobileWindowTest` | mobilvägen för bibliotek och detaljer |
| `data/xtream/CatalogHeapProbe` + `XtreamCatalogMemoryTest` | etablerat mönster för minnesprobe i testkällan |

`ProfileViewModelHostTest` bevisar att **workspace**-ViewModel:n är en per profil och frigörs. Ingen test
räknar i dag hur många *seriedetalj*-ViewModels som ligger kvar i profilen, och ingen mäter tiden för
uppstartens lagringsläsning – det är de två luckorna denna fas mätte manuellt.

### 4.2 Föreslagna regressionstester (när/om respektive åtgärd görs)

**Om asynkron `load()` införs**

1. `AppStartupSourcesTest`: skalet renderas med en `SourceStore` som blockerar i `load()` på en
   villkorlig latch; assert att skärmen visar laddningstillståndet (inte den tomma profillistan) och
   att listan visas när latchen släpps.
2. `AppStartupSourcesTest`: `load()` registrerar trådnamn; assert att det inte är huvudtråden.
3. `SourcesScreenInteractionTest`-tillägg: att spara en profil direkt efter att listan visats ger en
   lista med exakt en profil (ingen förlorad uppdatering när laddningen landar samtidigt).

**Om en `SeriesViewModelHost` införs**

4. `SeriesViewModelLifetimeTest` (modellerad på proben i avsnitt 5): öppna A → tillbaka → öppna B →
   tillbaka → öppna A; assert **exakt en** `seriesDetail`-förfrågan per serie (dvs. ingen dubblering
   och ingen kvarlämnad store).
5. Samma test: lämna profilen och öppna A igen → assert att serien hämtas på nytt (storen frigjordes).
6. Profilbyte: öppna serie `x` i profil A, byt till profil B och öppna serie `x` → assert ny hämtning
   (ingen delning mellan profiler).
7. Rotation: `AppProfileRecreationTest`-tillägg som visar att detaljens state överlever en
   activity-recreation när hosten är aktiv.

## 5. Reproducerbar mätmetod

Proben (kördes och raderades; lägg tillbaka den under `app/src/test/java/com/northstream/tv/perf/`):

```kotlin
// Del 1: riktig SharedPreferences + JSON + JCE AES/GCM (Keystore-delen saknas medvetet).
class JceCipher : CredentialCipher { /* AES/GCM med SecretKeySpec(ByteArray(32)), format "v1:iv:ct" */ }
class CountingCipher(val inner: CredentialCipher) : CredentialCipher { var decrypts = 0; var nanos = 0L /* … */ }

fun measure(count: Int) {
    // seed(count) skriver `count` Xtream-profiler via SourceStore.save(...)
    val store = SourceStore(context, CountingCipher(JceCipher()))
    repeat(3) { store.load() }                      // uppvärmning
    val times = (1..20).map { val t = System.nanoTime(); store.load(); System.nanoTime() - t }
    // median av times, räknarens decrypts/nanos per körning
}
```

```kotlin
// Del 2: riktig komposition med ProfileViewModelHost + SeriesDetailPane, räknande repository.
compose.setContent {
    ProfileViewModelHost(sourceId = "xt") {
        if (nav.open == null) Box(Modifier.size(4.dp))
        else SeriesDetailPane(source, summary(nav.open!!), countingRepository, …)
    }
}
// nav.open = "a"; stäng; nav.open = "b"; stäng; nav.open = "a" → räkna seriesDetail-anrop per id
// nav.profileOpen = false (hosten lämnas) → öppna "a" igen → anropet ska öka
```

Kommando: `~/gradle-lowmem.sh testDebugUnitTest --no-build-cache --tests 'com.northstream.tv.perf.*'`,
resultat läses ur `app/build/test-results/testDebugUnitTest/*.xml` (`system-out`).

**Mätning på enhet som saknas här (Keystore-delen):** en `androidTest` med
`KeystoreCredentialCipher().decrypt` i en loop (kräver `app/src/androidTest` + `androidx.test:runner`,
alltså ett nytt beroende och därför utanför denna fas), eller ett tillfälligt
`Trace.beginSection("sources-load")` i skalet som läses med
`adb shell am start -W --start-profiler /data/local/tmp/t.trace` + `traceconv`/Perfetto. Båda ger
millisekundstal för själva Keystore-anropet på TV-boxen.

## 6. Användarpåverkan, risker och prioritering

| Fynd | Användarpåverkan (mätt) | Risk vid åtgärd | Prioritering |
| --- | --- | --- | --- |
| 1. Dekryptering på huvudtråden | `load()` ≤ 0,6 ms för 10 profiler utan Keystore; på enheten en startpaus på 1–2 s som **inte** kan tillskrivas `load()`; skalning linjär med profilantal och Keystore-latens | synlig "läser profiler"-rad, ny tillståndsgren i `SourcesScreen`, måste testas i båda skalen | **P3 – lämna oförändrat**; åtgärda om mätning på TV-box visar >16 ms för `load()` |
| 2. ViewModel per serie | ~37 KiB (JVM) per besökt serie, frigörs vid profilbyte, ger snabbare återbesök | återbesök kräver ny hämtning, ny livstidsmekanism kring rotation/profilbyte | **P3 – lämna oförändrat**; åtgärda om en session med många serier visar minstryck på TV-boxen |

**Baslinje:** hela sviten `682 tester, 92 klasser, 0 fel` (rensade resultat, `--no-build-cache`).

## 7. Git-status

| | |
| --- | --- |
| HEAD | `2914281` (oförändrad) |
| Staging | tom |
| Ändrade produktionsfiler i denna fas | inga |
| Ändrade testfiler i denna fas | inga (proben raderades efter mätningen) |
| Nya filer | endast denna rapport |
| Signering/version/beroenden | orörda; ingen APK byggdes |
