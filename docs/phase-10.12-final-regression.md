# Fas 10.12 – slutlig regression och kvarvarande risker

**Utförd:** systematisk slutkontroll efter faserna 9.7–10.11d.
**Omfattning:** inventering i faktisk kod, full testregression, genomgång av alla kvarvarande fynd från 9.8, 10.6 och 10.10. Inga produktionsfiler, inga tester och ingen staging har ändrats. Ingen APK byggdes. Ingen commit, ingen push.

**Slutsats: godkänd med reservationer.** Sviten är grön (689/92/0/0), samtliga nio kritiska flöden har automatiserad täckning, och de fem allvarligaste fynden från 9.8 är åtgärdade och testade. Två reservationer kvarstår: **ingen absolut seek i VOD-spelaren** (B5, oförändrat sedan 9.8) och **ingen miljö där emulator-/enhetsverifiering är möjlig** (`adb` saknas, ingen `androidTest`-katalog) – all verifiering i denna fas är JVM/Robolectric.

---

## 1. Git-status

### 1.1 Före kontrollen

| Post | Värde |
|---|---|
| HEAD | `2914281566a0439a9e99e7814a71905ed5e4fb21` (`2914281`) |
| Senaste commit | `2914281 Hide the phone player overlay until the viewer taps`, 2026-11-19 11:52 UTC |
| Antal commits | 37 |
| Staged | exakt en fil: `app/src/test/java/com/northstream/tv/perf/PerformanceBaselineTest.kt` (+578 rader) |
| Staged blob | `95f2ec24ed6da0e3f3c3b7a1370575de5e7fe00e` |
| Arbetsfilens blob | `95f2ec24ed6da0e3f3c3b7a1370575de5e7fe00e` (**identisk**) |
| SHA-256 arbetsfil | `41542b66a5969f1aa4daa2171922ef08c7ccc977ee92c10b45a4dbb097929e4c` |
| Ostagat | 62 ändrade (` M`), 59 otrackade poster (`??`) – samtliga befintliga sedan tidigare faser |
| `app/src/main` nyare än 10.11d (16:15) | **0 filer** |

Staging var alltså exakt som 10.11d lämnade den – ingen avvikelse, ingen anledning att avbryta.

### 1.2 Efter kontrollen

| Post | Värde |
|---|---|
| HEAD | oförändrad `2914281` |
| Staged | oförändrad: samma enda fil, samma blob `95f2ec24…` |
| Nya filer i fasen | endast denna rapport (`docs/phase-10.12-final-regression.md`) |
| Produktionsfiler | oförändrade (0 filer i `app/src/main` med ny mtime) |
| Testfiler | oförändrade (även `PerformanceBaselineTest.kt`, mtime 16:35) |
| Commit / push | ingen |

---

## 2. Fullständig testregression

Kommando (resultatkatalogen raderad först, ingen byggcache):

```
rm -rf app/build/test-results/testDebugUnitTest app/build/reports/tests
~/gradle-lowmem.sh testDebugUnitTest --no-build-cache
BUILD SUCCESSFUL in 3m 46s
26 actionable tasks: 1 executed, 25 up-to-date
```

| Mått | Gradle/XML | Förväntat | Avvikelse |
|---|---|---|---|
| Testklasser | **92** | 92 | 0 |
| Tester | **689** | 689 | 0 |
| `<testcase>`-noder | 689 | 689 | 0 |
| Skippade | **0** | 0 | 0 |
| Fel | **0** | 0 | 0 |
| Errors | **0** | 0 | 0 |

Alla 92 klasser har en `TEST-*.xml`, alla XML har en källklass, inga dubbletter. **Ingen avvikelse att utreda.**

### 2.1 De sju återställda prestandatesterna ingår

| Test | Tid |
|---|---|
| `buildHomeRows scales with the catalog size` | 4,88 s |
| `home rows leave the composing thread` | 1,14 s |
| `library view models are not kept for profiles that were left` | 2,76 s |
| `buildHomeRows is re-run when only the favourites change` | 0,31 s |
| `reopening a profile reads its catalogues from the stored copy` | 1,23 s |
| `local stores read during composition` | 3,12 s |
| `catalog filter and sort pass over a large catalog` | 0,29 s |

### 2.2 Varningar, flakiga och långsamma tester

- **Kompileringsvarningar:** 0 (`^w:`/`warning:` i byggloggen).
- **Flakiga tester:** inga i denna körning (0 fel, 0 omkörningar). En enstaka grön körning bevisar inte flake-frihet; jämfört med baslinjerna i 10.6 (656/90), 10.10 (682/92) och 10.11 (682/91) är antalet stabilt och diffen förklaras helt av tillkomna tester.
- **Långsammaste testerna** (informativt, inga tidsgränser är satta för dem):

| Tid | Test |
|---|---|
| 6,20 s | `SourcesResponsiveLayoutTest.an 864 dp touch window has room for both columns` |
| 6,16 s | `PlayerLifecycleTest.returning after the call ended resumes playback` |
| 6,12 s | `PlayerLifecycleTest.a call that already paused playback still gets paused in the background` |
| 5,22 s | `LocalizedErrorsTest.a login validation error is English by default` |
| 4,88 s | `PerformanceBaselineTest.buildHomeRows scales with the catalog size` |
| 3,12 s | `PerformanceBaselineTest.local stores read during composition` |
| 2,96 s | `AppProfileRecreationTest.a recreated activity returns to the profile list and releases the retained profile` |

Logg: ingen ny artefaktkopia lades till i denna fas utöver `/tmp/fas1012-full.log` i arbetsmiljön (fasen fick inte skapa kodändringar; loggen är transient).

---

## 3. Regression av kritiska flöden

**Verifieringsnivåer i denna fas:** all automation är Robolectric/JVM-tester (`testDebugUnitTest`), inga instrumenterade tester finns (`app/src/androidTest` existerar inte) och `adb` är inte installerat i miljön – **ingen emulator- eller enhetskörning har gjorts**. Nedan betyder "emulator: nej" alltså att flödet inte gick att köra i en simulator här, inte att det är opålitligt.

348 av svitens 689 tester ligger i de klasser som bär flödena nedan.

| # | Flöde | Automatiserat test (faktisk kod läst) | Emulator |
|---|---|---|---|
| 1 | Profil: skapa, redigera, ta bort **med bekräftelsedialog** | `SourcesDeleteConfirmTest` (12), `SourcesScreenInteractionTest` (11), `SourceStoreTest` (11), `ProfileLifecycleTest` (6). Koden: `SourcesScreen.confirmDelete()` + dialog med `onConfirm = ::confirmDelete`; fokus på Avbryt, fokus tillbaka till samma kontroll, fokus på levande kontroll efter bekräftad borttagning (`SourcesDpadFocusChainTest`, 10) | nej |
| 2 | Redigering: ny server/inloggning ⇒ **ny arbetsyta, ingen gammal katalogdata** | `ProfileEditWorkspaceTest` (7), `LibraryFlowLifecycleTest` (8), `CatalogCacheSecretsTest` (11), `XtreamGuideTest` (14). Koden: `source.workspaceKey()` innehåller `connectionFingerprint()` (URL + användare + SHA-256 av lösenord), `key = "library_$workspace"`, båda skalen skickar `source.workspaceKey()` till `ProfileViewModelHost` | nej |
| 3 | M3U: giltig http/https accepteras; tom, felaktig och ej stödd avvisas | `SourcesScreenInteractionTest` (11: tom, icke-URL, `ftp://`, https med port/sökväg/query sparas oförändrad), `M3uPlaylistRepositoryTest` (7), `M3uParserTest` (9). Koden: `M3uUrl.problem()` → `BLANK` / `MALFORMED` / `UNSUPPORTED_SCHEME` + OkHttp-hostkontroll | nej |
| 4 | Kanalbilder: saknad/trasig bild ⇒ fallback utan att layout eller fokus går sönder | `ChannelLogoTest` (5: ingen adress, tom adress, trasig adress, misslyckad nedladdning utan omförsök, lyckad bild), `ChannelLogoSitesTest` (2: TV-browsekort och mobil kanalrad visar initialen) | nej |
| 5 | Live-sökning: PageUp/PageDown ska **inte** byta kanal när sökfältet har fokus | `LiveRemoteTest` (12), varav `PageUp does not change the channel while the search box is focused`, `PageDown …`, `page keys still change the channel when the channel list has the focus`, `channel keys still change …`. Koden: `LivePane.kt:310/316` grenar på `searchFocused` | nej |
| 6 | Spårspanelen blockerar kanalbyte medan den är öppen, fungerar efter stängning | `PlayerScreenTest` (19), varav `remote channel keys are blocked while the track panel is open` och `the on screen channel buttons are blocked while the track panel is open`; `the tracks button opens the panel and closes it again`. Koden: `PlayerScreen.kt:312-319` kväver `ChannelUp`/`PageUp` med panelen öppen | nej |
| 7 | VOD: retry och fallback bevarar positionen; live/kanalbyte ärver den inte | `PlaybackPositionTest` (17), `PlayerRetryPositionTest` (1), `ChannelSwitchTest` (5), `NetworkReconnectTest` (16), `ReconnectTest` (11). Koden: `retry()` och `fallBackOrFail()` anropar `loadCandidate(resumeFor(active))`; `resumeFor = if (!isLive && resumeApplied) failedPositionMs else 0L` | nej |
| 8 | EPG: utgången guideperiod laddas om; ändrad anslutning återanvänder inte gammal cache | `GuideRefreshTest` (15), `GuideWindowTest` (6), `GuideRefreshUiTest` (2), `GuideGridTest` (8), `XtreamGuideTest` (14). Koden: `guideNeedsRefresh(...)` + `GUIDE_REFRESH_MARGIN_MS`, utgånget fönster hämtas med `force = true`; cache-nyckel `"${source.id}@${source.connectionFingerprint()}"` | nej |
| 9 | Navigering och fokus (TV-DPAD, mobil touch) | TV: `SourcesDpadFocusChainTest` (10), `GuideFocusTest` (7), `DesignSystemTest` (6), `GuideRefreshUiTest` (2, fokus + scroll bevaras), `SourcesResponsiveLayoutTest` (6). Mobil: `MobileFocusRestoreTest` (3), `MobileNarrowLayoutTest` (10), `MobileWindowTest` (13), `MobileLibraryScreenTest` (3), `PlayerFullscreenTest` (4: touch låser landskap, TV orörd), `NavigationInteractionTest` (4) | nej |

Mobil och TV delar spellarmotor, guide, katalogcache och lagring; de skilda skalarna täcks av `Mobile*-testerna` ovan och av `PerformanceBaselineTest` (test 5 kör den riktiga `LibraryScreen` i båda skalsorterna via `ProfileViewModelHost`).

**Vad som inte kunde verifieras i denna fas:** varje punkt ovan på emulator eller fysisk enhet; se avsnitt 5.

---

## 4. Riskregister

Klassificering: **Å** = åtgärdat, **VA** = verifierat acceptabelt, **L** = kvarstående låg risk, **M/H** = kvarstående medel/hög risk, **IV** = inte tillräckligt verifierat.

### 4.1 Bekräftade buggar från 9.8

| ID | Fynd | Status i koden (verifierad nu) | Klass |
|---|---|---|---|
| B1 | Borttagning utan bekräftelse | `SourcesScreen.confirmDelete()` + dialog; 12 + 10 tester | **Å** |
| B2 | Redigerad profil använde gammal server | `workspaceKey()`/`connectionFingerprint()` i båda skalen; 7 + 8 tester | **Å** |
| B3 | Retry/formatbyte startade filmen på 0:00 | `loadCandidate(resumeFor(active))` i båda vägarna; 17 + 1 tester | **Å** |
| B4 | EPG uppdaterades aldrig när fönstret gått ut | `guideNeedsRefresh` + tvingad hämtning vid utgång; 15 + 6 tester | **Å** |
| B5 | **Ingen absolut seek – bara ±10 s** | `PlayerScreen.kt:485/489` `seekBy(±SKIP_MS)`, `SKIP_MS = 10_000`; ingen slider/`seekTo` någonstans i spelar-UI | **H** |
| B6 | M3U-adress validerades bara mot tom sträng | `M3uUrl.problem()` med tre felklasser; 11 + 7 tester | **Å** |
| B7 | PageUp/PageDown zappade med sökfältet fokuserat | `LivePane.kt:310/316`; 2 dedikerade tester + 2 motprov | **Å** |
| B8 | Kanalbyte med spårspanelen öppen | `PlayerScreen.kt:312-319`; 2 dedikerade tester | **Å** |
| B9 | Dekrypteringsfel såg ut som fel lösenord | Redan åtgärdat före 9.8 (10.6 fynd 4 bekräftade det) | **Å** |
| B10 | Trasig logotyp gav tom ruta | `ChannelLogo` med initial-fallback; 5 + 2 tester | **Å** |
| B11 | `live:` skrivs aldrig – död "senast sedda kanal"-gren | `PlaybackController` skriver ingen `live:`-nyckel; grenen i `HomePane` kvar | **L** |
| B12 | Profilinläsning dekrypterar på huvudtråden | Oförändrat; 10.10 mätte `load()` ≤ 0,6 ms för 10 profiler (utan Keystore) | **VA** (P3) |

**B5 – konsekvens och rekommendation.** En VOD-tittare kan bara flytta sig 10 sekunder per tryck; på en 2-timmarsfilm är det 720 tryck till mitten. Positionen bevaras nu vid retry (B3), men att *hitta* en position är fortfarande oanvändbart, och det är den enda kvarvarande kärnfunktionsbristen. **Rekommendation:** egen liten fas – en seek-rad i `PlayerScreen` (progress + `controller.seekTo`), med test som täcker VOD (absolut position), live (knappen gömd/inaktiv) och att positionen skrivs till fortsätt-titta efter seek. Kräver ny metod i `PlaybackController`/`PlaybackEngine`, alltså inte en radändring.

### 4.2 Sannolika risker från 9.8 (4.2)

| ID | Risk | Status nu | Klass |
|---|---|---|---|
| R1 | **Spårpanelens D-pad-ordning** inne i `verticalScroll` | `PlayerMenus.kt:100` har fortfarande bara `verticalScroll`, ingen `focusProperties`; `PlayerTrackPanelTest` (8) använder enbart `performClick()` – ingen `performKeyInput`. Ordningen är alltså fortfarande overifierad | **M** (IV) |
| R2 | 30-sekundersticken recomposerar kanalgriden | `LivePane.kt:149-154` tickar `nowMillis` var 30 s; mini-EPG:n memoiseras på `nowMillis / 30_000`, men listan själv recomposeras. Ingen mätning på enhet | **L** |
| R3 | Mini-EPG byggs för alla guidekanaler på huvudtråden | `Guide.kt:81` `channels.associate { … }`, anropad i komposition (`LivePane.kt:161`, `MobileLiveScreen.kt:89`) | **L** |
| R4 | Session per zap | `LibraryScreen.kt:154` skapar `PlaybackSession` per spelanrop; kvar | **L** |
| R5 | **"Fortsätt titta"-poster för borttagna titlar gallras aldrig** | `ContinueWatchingStore` har bara `load`/`resumable`/`record`/`clear` (taket `MAX_ENTRIES = 20`); raden filtreras vid visning mot katalogen, men lagringen behåller döda poster. 20 döda poster ⇒ tom rad | **M** |
| R6 | Sökningens 40-tak visas som totalantal | `SearchPane.kt:399` `MAX_PER_GROUP = 40`, rubriken skriver `${group.hits.size}` (kapat antal) | **L** |
| R7 | Serie-sökning bara på namn | Oförändrat; inte omverifierat i denna fas | **L** |
| R8 | Katalogfiltret nollställs vid uppdatering | `CatalogPane` filtrerar memoiserat; beteendet oförändrat, inte omverifierat | **L** |
| R9 | **Tom HTTP-body klassas som övergående fel** | `EmptyResponseException : IOException` (`HttpFetcher.kt:230`); `NetworkPolicy.isTransientNetworkFailure` returnerar `true` för allt utom `UnknownHostException`/`SSLException` ⇒ 3 försök, upp till 240 s innan "tomt svar" visas | **L** |
| R10 | `FavoritesStore` saknar låsning | Ingen `synchronized`/`Mutex` i klassen; bara main thread skriver idag | **L** |
| R11 | Död "senast sedda kanal"-gren | Se B11 | **L** |
| R12 | Dubbla profiler tillåts | Ingen dubblettkontroll i `SourceStore`; kvar | **L** |
| R13 | `CatalogSettings` är app-global men visas per profil | Oförändrat | **L** |

**R1 – konsekvens och rekommendation.** På TV kan D-pad-fokus i en `verticalScroll` utan `focusProperties` hoppa mellan rader i en annan ordning än den visuella (exakt det som mättes trasigt uppåt i `SourcesScreen` i 9.7c). Följden är att tittaren kan behöva trycka nedåt för att komma upp i spårlistan, eller fastna mellan ljud- och textraderna. **Rekommendation:** en test-först-fas: `PlayerTrackPanelTest` kompletteras med `performKeyInput`-sekvens (DOWN × antal, UP tillbaka) som assertar fokusordningen, och om den fallerar läggs `focusProperties { up/down }` på panelens rader. Kostar 15–30 rader i produktionen.

**R5 – konsekvens och rekommendation.** En användare som tar bort serier/filmer från panelen behåller poster som pekar på försvunnet innehåll. Efter tillräckligt många borttagningar kan "Fortsätt titta"-raden bli tom trots att lagringen är full – och nya poster tränger då ut levande poster ur 20-taket. **Rekommendation:** gallra vid `record`/`load` mot de källor som faktiskt finns (en `prune(sourceId, survivingKeys)` i `ContinueWatchingStore`, anropad där katalogen ändå är laddad), med test för "post för borttagen titel försvinner vid nästa katalogvisning".

### 4.3 Fynd från 10.6

| # | Fynd | Status | Klass |
|---|---|---|---|
| 1 | M3U-URL validerades bara som icke-tom | `M3uUrl.problem()` finns och används | **Å** |
| 2 | PageUp/PageDown zappade med fokus i sökfältet | `searchFocused`-skydd + tester | **Å** |
| 3 | Kanalbyte med spårspanelen öppen | `PlayerScreen`-skydd + tester | **Å** |
| 4 | Dekrypteringsfel som "fel lösenord" | Redan åtgärdat | **Å** |
| 5 | Trasiga kanalbilder blev tomma ytor | `ChannelLogo`-fallback + tester | **Å** |
| 6 | `save(null)` kan radera befintlig krypterad credential | Kvar i koden, men oåtkomligt i UI:t; testet `a new profile without a password stores no credential` täcker den nåbara vägen | **L** |
| 7 | Profilinläsning dekrypterar på huvudtråden | 10.10: ≤ 0,6 ms för 10 profiler; startpausen på enheten kunde inte tillskrivas `load()` | **VA** (P3) |
| 8 | En ViewModel per serie behålls | Kvar; 10.10 mätte ~37 KiB per besökt serie, frigörs vid profilbyte | **VA** (P3) |
| E1 | Guidecachen nycklades på profil, inte anslutning | `XtreamGuide` nycklar på `id@connectionFingerprint()` sedan 10.11 | **Å** |
| E2 | M3U bygger fortfarande `xmltv.php` | Koden kvar, men biblioteket öppnas bara för `SourceType.XTREAM` (`NorthStreamApp.kt:71`, `NorthStreamMobileApp.kt:68`) – oåtkomligt | **VA** |

### 4.4 Fynd från 10.10 (prestanda)

| # | Fynd | Status | Klass |
|---|---|---|---|
| 1 | Keystore-dekryptering i `SourceStore.load()` på huvudtråden | Uppmätt acceptabelt (≤ 0,6 ms JVM, 10 profiler); enhetsmätning saknas fortfarande | **VA** / **IV** för enhetsdelen |
| 2 | En `LibraryViewModel`/`SeriesViewModel` per profil/serie | Uppmätt ~37 KiB per serie; `PerformanceBaselineTest` test 5 visar att aktivitetens `ViewModelStore` bara behåller profilhållaren (`profile_view_model_stores`), inte besökta profilers `library_*`-nycklar | **VA** |

### 4.5 Processdöd, AppContainer och testluckor

| Område | Status | Klass |
|---|---|---|
| Processdöd (inte bara Activity-återskapande) | `AppProfileRecreationTest` (1) täcker Activity-återskapande och att den kvarhållna profilen släpps. Ingen test dödar processen; ingen `androidTest`-katalog finns. Fortsätt-titta ligger i `SharedPreferences` och överlever processdöd, men spelarläget återupptas inte | **IV** |
| `AppContainer`-wiring (att `HttpFetcher`/`OkHttpClient`/cachen skapas en gång) | `AppContainer` används som beroende i tre tester men ingen test assertar engångsskapandet. Ingen dubbelinitiering observerad i kod (`init { }` är tom) | **L** (IV) |
| Absolut seek (B5) som testlucka | Ingen test finns, eftersom funktionen inte finns | **H** |

---

## 5. Vad som inte kunde verifieras

1. **Emulator och fysisk enhet:** `adb` är inte installerat i denna miljö och repot har ingen `androidTest`-katalog. Ingen av de nio flödespunkterna har körts i en simulator eller på en TV-box/telefon i denna fas. Tidigare fassers enhetsverifieringar (9.7e, 9.9b, 10.11) gäller fortfarande som historik men har **inte** upprepats här.
2. **Ingen APK byggdes** – det krävdes inte för någon av kontrollerna, och utan emulator hade den inte kunnat installeras eller köras.
3. **Ingen mätning på enhet** av R2/R3 (30-sekunderstick, mini-EPG på huvudtråden) eller av Keystore-latensen (10.10 fynd 1). Siffrorna i 10.10 är JVM-mätningar.
4. **Ingen klockmanipulation** för att bevisa B4 på enhet; beviset är kod + `GuideRefreshTest`/`GuideWindowTest`.
5. **Ingen flake-analys över flera körningar**; en grön fullkörning (689/92/0/0) plus tre historiska baslinjer är vad som finns.

---

## 6. Slutsats

**Godkänd med reservationer.**

- **Godkänt:** samtliga fem allvarliga buggar från 9.8 som blockerade ett normalt TV-flöde är åtgärdade i kod och låsta av tester (profilborttagning med bekräftelse, profilredigering mot ny anslutning, VOD-position vid retry/fallback, EPG-fönstrets utgång, logotyp-fallback). M3U-validering, PageUp/PageDown, kanalbyte med spårspanelen öppen och EPG-cachenyckeln är också stängda. Hela sviten är grön: **689 tester, 92 klasser, 0 fel, 0 skippade**.
- **Reservation 1 (hög):** B5 – spelaren saknar absolut seek. Positionen bevaras men går i praktiken inte att navigera i en lång film.
- **Reservation 2 (medel):** R1 – spårpanelens D-pad-ordning är fortfarande overifierad (bara klicktester) och kan ge omvänd/hoppande fokus på TV.
- **Reservation 3 (medel):** R5 – döda "Fortsätt titta"-poster gallras aldrig och kan tränga ut levande poster ur 20-taket.
- **Reservation 4 (metod):** all verifiering i fasen är Robolectric/JVM. Inget i denna rapport är en enhets- eller emulatorverifiering.

Rekommenderad ordning efter godkännande: B5 (seek) → R1 (D-pad-test + vid behov `focusProperties`) → R5 (gallring) → enhetskörning av de nio flödena när en emulator finns tillgänglig.
