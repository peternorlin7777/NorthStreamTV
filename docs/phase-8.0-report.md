# Fas 8.0 – Teknisk inventering och prioritering

**Datum:** 2026-12-05
**Omfattning:** hela projektet (102 produktionsfiler / 23 116 rader Kotlin, 58 testfiler / 11 761 rader, 421 tester)
**Status:** ren inventering. Inga kodändringar, ingen versionsändring, inga commits eller pushar.
**Utgångspunkt:** nuvarande kod (HEAD `2914281`) och senaste gröna testsvit (`testDebugUnitTest`: 55 klasser, 421 tester, 0 failures, 0 errors).

---

## 0. Metod och vad som faktiskt är mätt

| Underlag | Hur det togs fram |
|---|---|
| Kodgranskning | Samtliga 7 områden lästa; varje fynd nedan har `fil:rad` |
| Säkerhetsfyndet (K1) | Verifierat **på enhet**: `run-as com.northstream.tv` och läsning av `files/catalogs/<profil>/live.tsv` |
| Kallstart | `adb shell am start -W`, 3 kallstarter: 2023 / 2099 / 2225 ms (median 2099 ms), debug-APK, emulator API 34 **i mobil form** (emulatorn saknar leanback-feature) |
| Minne efter start | `dumpsys meminfo`: PSS ≈ 79 MB, Java heap 11,8 MB, native 16,3 MB |
| Katalogminne | `XtreamCatalogMemoryTest` i sviten: 12 000 filmer i 40 MB heap på 0,66 s; gamla "hel body + JSON-träd"-vägen faller på samma heap |
| Hem-panens omräkning | Syntetisk JVM-mätning av exakt `buildHomeRows`-mönstret: 20k → 4,4 ms, 100k → 31,6 ms, 200k → 95,6 ms (server-CPU; TV-box 3–10× långsammare) |
| Duplicering | `difflib` på app-skalet: 104 av 123 kodrader identiska (**85 %**) |
| Testtäckning | Parsat ur `app/build/test-results/testDebugUnitTest/*.xml` per paket |

**Inte mätt (redovisas som begränsning):** TV-formens kallstart, frame-tider/jank (`gfxinfo`), heap-dump på riktig TV-box, kataloger > 12 000 poster i appen, buffertbeteende under längre uppspelning.

---

## A. Identifierade problem och förbättringsmöjligheter

### Område 1 – Android TV: D-pad, fokus, navigation, kanalbyte, uppspelning

- **A1. Zapp följer ofiltrerad kanallista.** `LivePane.kt:137` tar hela katalogen i `channels`, `:152–171` filtrerar/sorterar till det som ritas, men `zap()` (`:225–236`) räknar i `channels`. Med aktivt kategori-/sökfilter eller "endast favoriter" hoppar CH+/CH− utanför det som syns; finns den aktiva kanalen inte i filtret blir `indexOfFirst` = −1 och zappet landar på **katalogens första kanal**. `LibraryScreen.kt:186–194` (`playChannel`) skickar dessutom hela listan till spelaren, så zapp i spelaren följer leverantörens ordning även efter filtrering.
- **A2. Kanalfavorit går inte att nå med fjärrkontroll i Live-TV.** Stjärnan är `.focusProperties { canFocus = false }` (`LivePane.kt:1148–1156`, informationspanelen `:774–780`). Kommentaren hänvisar till kortets detaljpanel – men kanaler har ingen sådan (OK = spela), så på TV kan en kanal bara favoritmarkeras via TV-guiden. `LiveTelevisionTest` verifierar flödet med touch, inte med D-pad.
- **A3. Guide-griddens fokusåterkomst kan tyst misslyckas.** `GuidePane.kt:379–383` begär fokus när `restoreToken` ökar, men requestern sitter bara på cellen där `programme.id == focusedCellId` (`:528–534`). Är `focusedCellId` null (efter filterbyte, eller när cellen inte längre finns) ger `requestFocusWhenReady()` upp efter 15 frames utan spår.
- **A4. Guide- och Live-griddens rader komponerar hela dygnet/hela listan.** `GuidePane.kt:436–540` och `LivePane.kt:820–960` bygger en icke-lat `Box` med `width(totalPx)` och en tile + två `Text` per program, även utanför viewport. Korrekt beteende, men onödig komposition/layout på boxar med hundratals kanaler.
- **A5. Fokusåterställning är implicit ordningsberoende.** `HomePane.kt:296–304` begär fokus 12 gånger med 70 ms mellanrum och sväljer fel med `runCatching`; `SideNav.kt:94–96` + `requestFocusWhenReady` (15 frames) kan kollidera med panelernas egna begäranden vid sektionsbyte. Fungerar idag, men utan test som låser ordningen.
- **A6. Ingen tillgänglighetstest.** Utöver back-knappens `contentDescription` finns inga tester för talbar text/fokusordning; korten saknar egen `contentDescription` (TalkBack läser samman barnens text).

### Område 2 – Mobil och surfplatta: responsivitet, navigation, användarupplevelse

- **A7. Mobilskärmarna saknar egna tester.** ≈2 700 mobilrader mot 23 tester i `ui.mobile`, varav 13 är ren fönsterlogik (`MobileWindowTest`). Hem, Live, Sök, Film- och Serie-detalj nås bara indirekt via `MobileLibraryScreen`, så layouterna prövas bara i de flöden testerna råkar passera.
- **A8. Mobilskalets fokusåterställning och tvillinglogik.** `NorthStreamMobileApp.kt` (162 r) är en 85-procentig kopia av `NorthStreamApp.kt` (168 r) – samma profilhantering, zapp, resume-sparning och stängningslogik i två exemplar.
- **A9. Dubbel komponentuppsättning.** `MobileComponents.kt` (514 r) vid sidan av `ui/components` (`MediaCard`, `TvSurfaces`, `StateViews`). Delar är avsiktligt (pekytor vs D-pad), men sökfält, sektionsrubrik och tom-/felläge är i praktiken två implementationer.

### Område 3 – IPTV: stabilitet, återanslutning, nätverksavbrott, kanalbyte, felhantering

- **A10. IPTV-uppgifterna ligger i klartext i katalogcachen (se K1).** Bekräftat på enhet.
- **A11. Ingen nätverksmedvetenhet.** `ConnectivityManager`/`NetworkCallback`: **0 träffar** i `app/src/main`. `ReconnectPolicy` (`Reconnect.kt`) ger live 2 och film 1 återanslutning (1 s, 2 s, ±20 % jitter) och `ExoPlaybackEngine.handleFatalError` landar sedan i felvyn – även om nätet kommer tillbaka sekunden senare. `ReconnectTest` täcker retry-vägen, inte en riktig nätverkshändelse.
- **A12. HTTP-anropet går inte att avbryta.** `HttpFetcher.kt:20–39` kör blockerande `execute()` i `withContext(Dispatchers.IO)` utan `call.cancel()`/`invokeOnCancellation`; parsern kontrollerar aldrig `ensureActive`. Vid zapp, profilbyte eller stängd skärm frigörs koroutinen men inte socketen – upp till 30 s read-timeout och obegränsad body, och en stor katalog parsas klart och slängs.
- **A13. Ingen total tidsgräns och ingen retry i datalagret.** `HttpFetcher.kt:50–61`: connect 20 s, read 30 s, ingen `callTimeout`. En panel som droppar några byte då och då håller en hämtning vid liv obegränsat; övergående 5xx/connection reset försöks aldrig om (endast cache-fallback eller manuell "Hämta nu").
- **A14. Klartext-HTTP tillåts globalt och ingen varning ges.** `res/xml/network_security_config.xml`: `cleartextTrafficPermitted="true"` för alla värdar; `XtreamUrls.apiUrl` lägger uppgifterna i queryn. Medvetet för legacy-paneler, men användaren får ingen signal när profilen är `http://`.

### Område 4 – MediaSession och medienotiser

- **A15. Inga kvarstående fel efter 7.3.1–7.5.** Slutkontrollen i 7.4 (11 emulatorsteg) och controller-racet som åtgärdades i 7.5 är verifierade. Kvarstår endast underhållsrisk: bryggan, vakten, notisen och `ExoPlaybackEngine` delar livscykel genom fyra filer och en `ForwardingPlayer`-vy, vilket gör framtida ändringar lätta att göra på fel ställe (dokumenterat i KDoc, men utan arkitekturtest).

### Område 5 – Prestanda

- **A16. `buildHomeRows` körs på composition-tråden och nycklas på favoritmängden.** `HomePane.kt:115–133` (`remember(source.id, channels, movieItems, seriesItems, favorites, continueWatching, …)`) → varje stjärnklick eller återkomst från spelaren gör två fulla genomsökningar + full `sortedByDescending` (`:513–580`). Mätt: 100k titlar ≈ 32 ms på server-CPU, alltså märkbar jank på en TV-box.
- **A17. En `LibraryViewModel` per profil behålls hela aktivitetens livstid.** `viewModel(key = "library_${source.id}")` i `LibraryScreen.kt:82` och `MobileLibraryScreen.kt:132` med activity som `ViewModelStoreOwner`; inget rensar en profil vid byte/radering. Alla besökta profilers live/film/serie-listor ligger kvar i heapen.
- **A18. Disk-I/O och Keystore i composition.** `continueWatchingStore.load(source.id)` läser och JSON-avkodar SharedPreferences vid varje recomposition av filmdetaljen (`LibraryScreen.kt:345`, `MobileLibraryScreen.kt:401`); `sourceStore.load()` (dekrypterar lösenord per profil) körs i första composition (`NorthStreamApp.kt:41`, `NorthStreamMobileApp.kt:39`).
- **A19. `LibraryScreen` collectar åtta flöden på toppnivå** (`:90–105`): varje katalog-/guideändring invaliderar hela arbetsytan (rail + pane).
- **A20. `MediaCard` får inline-lambdas och `favorites.contains(...)`** (`HomePane.kt:372–395`); `focusedIndex` är composition-state, så varje fokusflytt recomponerar alla synliga kort i raden.
- **A21. 30-sekundstick recomponerar Live/Guide** (`LivePane.kt:146`, `GuidePane.kt:138`) även när inget ändrats (memoised mini-EPG begränsar kostnaden).
- **A22. Inga tråd- eller spelläckor hittades i uppspelningskedjan:** lyssnaren sitter på spelaren som släpps en gång (`ExoPlaybackEngine.kt:341–350`), reconnect-timern avbryts (`:282`), sessionen släpps före spelaren, notisens controller-race är åtgärdat, `rememberCoroutineScope` dör med composition, Coil-cachen är takad till min(heap/8, 24 MB) (`NorthStreamApplication.kt:41–48`).

### Område 6 – Kodkvalitet, arkitektur, duplicering, testtäckning

- **A23. Dubblerat app-skal med affärslogik i två kopior.** 104 av 123 kodrader identiska (85 %). Fas 7.1 visade konsekvensen: `onProfileDeleted` rättades bara i den ena kopian.
- **A24. Resume-/kortuppslagningen finns i två varianter i UI-lagret.** `HomePane.kt:404–486` och `MobileHomeScreen.kt:109–150` med samma nyckelprefix (`live:`/`vod:`/`series_ep:`) och samma fallback-`SeriesSummary`.
- **A25. Manuell DI med död yta.** `AppContainer.kt:36–37` har en tom `init {}`, och `playlistRepository`/`contentRepository` nås både som fält och via funktion.
- **A26. Stora filer försvårar granskning.** `LivePane.kt` 1249, `GuidePane.kt` 1002, `CatalogPane.kt` 916, `MobileLibraryScreen.kt` 874, `PlayerScreen.kt` 791 rader.
- **A27. Tunn testtäckning i mobilen och i `PlayerMenus.kt`** (0 testreferenser) samt ingen test mot en riktig provider-svarskropp för `loadCandidate()`/`toMediaMetadata()`.
- **A28. Småskuld:** `CredentialCipher.secretKey()` är inte trådsäker (`CredentialCipher.kt:63–85`); `Redaction` har 0 anropare i produktion; EPG-cachen håller två hela guider (`XtreamGuide.kt:29–46`); testnamnet "live categories and channels are fetched concurrently" motsäger den sekventiella hämtningen (`XtreamApi.kt:60–70`).

### Område 7 – Säkerhet och lagring

- **A29 (= K1). Klartext-uppgifter i katalogcachen.** `XtreamParser.kt:159/232/352` bygger `streamUrl` med användarnamn och lösenord i sökvägen; `CachedContentRepository.kt:134–146` skriver `channel.streamUrl` till disk. Verifierat på enhet: `files/catalogs/8e30…/live.tsv` innehåller `I … NORDSK 1 http://10.0.2.2:8089/live/qa/qa/101.m3u8 …` medan `shared_prefs/northstream_sources.xml` korrekt har `encryptedPassword="v1:…"`. Keystore-skyddet kringgås alltså för samma hemlighet, i tre filer (live/movies/series) per profil. Filhuvudet `#northstream <api-url>|<användarnamn>` bär också användarnamnet.
- **A30 (= K2). `allowBackup="true"` utan backupregler.** `AndroidManifest.xml:17`; `res/xml` innehåller endast `network_security_config.xml`, ingen `fullBackupContent`/`dataExtractionRules`. Auto Backup tar `shared_prefs` och `filesDir`, alltså K1:s klartext-URL:er och hela katalogcachen. Keystore-nyckeln följer inte med, så en återställd profil får odechiffrerbar `encryptedPassword` och faller tillbaka på det gamla fältet – hanterat, men upplevs som förlorad profil.
- **A31. Inget läcker via loggar idag:** 0 träffar på `android.util.Log` i `app/src/main`, inga hårdkodade endpoints eller uppgifter i repot, systemets trust-anchors (ingen trust-all), AES/GCM i Keystore med migrering av äldre klartextlösenord.

---

## B. Rangordning

### Kritiska
| # | Fynd | Varför kritisk |
|---|---|---|
| K1 | IPTV-uppgifter i klartext i katalogcachen (A29) | Samma hemlighet som appen uttryckligen krypterar i profilerna skrivs i klartext till disk – tre filer per profil, och den följer med i backup. På delade TV-boxar och i backuper är det en direkt exponering, och den motverkar ett skydd appen redan har. |
| K2 | `allowBackup=true` utan regler (A30) | Gör K1 till en exportkanal utanför enheten och förstör samtidigt återställda profiler (odechiffrerbart lösenord). |

*Inga krasch- eller dataförlustdefekter hittades i övrigt; K1/K2 är den enda kategorin som bör åtgärdas före allt annat.*

### Höga
| # | Fynd |
|---|---|
| H1 | Zapp följer ofiltrerad lista – fel kanal vid filter/endast favoriter (A1) |
| H2 | Kanalfavorit oåtkomlig med fjärrkontroll i Live-TV (A2) |
| H3 | Ingen nätverksmedvetenhet – uppspelning ger upp trots att nätet kommer tillbaka (A11) |
| H4 | HTTP-anrop kan inte avbrytas, ingen total tidsgräns, ingen retry (A12, A13) |
| H5 | Dubblerat app-skal, 85 % identiskt, med affärslogik i två kopior (A23, A24) |

### Medelhöga
| # | Fynd |
|---|---|
| M1 | Hem-panens rows räknas om på composition-tråden vid varje favoritändring (A16) |
| M2 | En ViewModel per profil kvarlämnas hela aktivitetens livstid (A17) |
| M3 | Disk-I/O + Keystore-dekryptering i composition (A18) |
| M4 | Guide-/Live-grid komponerar utanför viewport; guide-fokus kan tyst utebli (A4, A3) |
| M5 | Åtta flöden på `LibraryScreen`-toppnivå invaliderar hela arbetsytan (A19) |
| M6 | Mobilskärmarna och `PlayerMenus` saknar egna tester (A7, A27) |
| M7 | Klartext-HTTP globalt utan varning; uppgifter i query (A14) |
| M8 | Fokusåterställning implicit ordningsberoende utan test (A5) |

### Låga
| # | Fynd |
|---|---|
| L1 | `KeystoreCredentialCipher.secretKey()` inte trådsäker (A28) |
| L2 | `Redaction` oanvänd i produktion – koppla in eller ta bort (A28) |
| L3 | EPG-cache håller två hela guider i minnet (A28) |
| L4 | `AppContainer`: tom `init`, dubbel åtkomstväg (A25) |
| L5 | Alla kort i en rad rekomponeras vid fokusflytt (A20) |
| L6 | 30-sekundstick recomponerar Live/Guide i onödan (A21) |
| L7 | Testnamn motsäger beteende i `XtreamApiTest` (A28) |
| L8 | Stora panes (1249/1002/916 rader) (A26) |
| L9 | Ingen tillgänglighetstest (A6) |

---

## C. Förslag: Fas 8 i sex delsteg

Princip: **säkerhet före beteende, beteende före prestanda, prestanda före struktur.** Inget delsteg rör TV-designen eller spelarens funktionalitet, och varje delsteg ska vara självständigt verifierbart på enheten.

| Delsteg | Innehåll | Prioritet |
|---|---|---|
| **8.1** | Inga IPTV-uppgifter på disk (K1) + backup-hygien (K2) | Kritisk |
| **8.2** | Avbrytbar, tidsbegränsad och retry-säker nätverksstack (H4) | Hög |
| **8.3** | Nätverksmedveten återanslutning (H3) | Hög |
| **8.4** | TV-beteende: zapp över filtrerad lista + favorit med fjärr (H1, H2) | Hög |
| **8.5** | Prestanda: mät först, åtgärda Hem-rows, ViewModel-livscykel, disk-I/O ur composition (M1–M3) | Medelhög |
| **8.6** | Struktur: delad resume-uppslagning, gemensamt app-skal, mobiltester (H5, M6) | Hög/Medel |

---

## D. Delstegens innehåll, berörda filer och test

### 8.1 – Inga IPTV-uppgifter på disk
**Ändrar:** `Channel`/`Movie`/`SeriesSummary` behåller `providerId`; `streamUrl` byggs vid behov i stället för att cachas, eller så krypteras URL-fältet.
- `data/CachedContentRepository.kt` (`encodeChannel`/`decodeChannel`, `encodeMovie`/`decodeMovie`, `encodeSeries`/`decodeSeries`) – cache-raden ska inte bära autentiserade URL:er; `data/xtream/XtreamUrls.kt` + `XtreamParser.kt` används för att återskapa dem; `ContinueWatchingStore.kt` är förebilden ("aldrig en stream-URL, aldrig uppgifter").
- `data/model/Playlist.kt`/`Content.kt` om ett `providerId` behöver kompletteras.
- `AndroidManifest.xml` + ny `res/xml/backup_rules.xml` (och `data_extraction_rules.xml` för API 31+): exkludera `files/catalogs/` och `shared_prefs/northstream_sources.xml`, eller stäng av backup – produktbeslut som tas i delsteget.
**Test:** ny `CatalogCacheCredentialsTest` som läser den skrivna filen och kräver att varken lösenord eller autentiserad URL finns (faller idag – regressionsvakten), uppdaterad `CachedContentRepositoryTest` (rondtur bevarar uppspelningsbar URL), manifest-/Robolectric-test att backupregler finns och täcker cache + prefs. **Enhetsverifiering:** `run-as … cat files/catalogs/*/live.tsv` efter en hämtning, samt `adb backup`-kontroll att cachen inte ingår.

### 8.2 – Avbrytbar och tidsbegränsad nätverksstack
**Ändrar:** `data/http/HttpFetcher.kt` (registrera `invokeOnCancellation { call.cancel() }`, `callTimeout`, begränsad retry för idempotenta GET vid 5xx/connect-reset), `data/xtream/XtreamJson.kt` (`ensureActive` mellan poster), `XtreamApi.kt` där strömmar konsumeras. Beteendet för användaren är oförändrat utom att en avbruten hämtning faktiskt slutar.
**Test:** ny `HttpFetcherCancellationTest` och `HttpFetcherRetryTest` med MockWebServer (avbruten koroutin stänger anropet; 5xx försöks om innan cache-fallback; `callTimeout` ger lokaliserat fel). Befintliga `XtreamApiTest`/`CachedContentRepositoryTest` ska fortsätta grönt.

### 8.3 – Nätverksmedveten återanslutning
**Ändrar:** ny processglobal hjälpare i stil med `AppForeground` (t.ex. `playback/NetworkState.kt`) som lyssnar på `registerDefaultNetworkCallback`; `Reconnect.kt`/`ExoPlaybackEngine.kt` väntar på nätet innan sista försök i stället för att ge upp, och visar "väntar på nätverk" i stället för felvy. Ingen ändring av spelarens kontroller eller layout.
**Test:** utökad `ReconnectTest` med simulerad offline/online-sekvens (ingen ny spelare, samma `loadCandidate`-väg), samt manuell enhetskontroll: sätt flygplansläge under live, slå på igen → bilden återkommer utan knapptryck.

### 8.4 – TV-beteende: zapp och favorit
**Ändrar:** `ui/library/LivePane.kt` (`zap()` ska räkna i `ordered`, dvs. det som visas, och hantera "aktiv kanal utanför filtret" genom att börja på första synliga), `ui/library/LibraryScreen.kt` (`playChannel` skickar den visade ordningen), samt en D-pad-väg till favorit i Live (t.ex. att informationspanelens stjärna blir en fokuserbar yta – ytlig placering, ingen designändring av korten).
**Test:** nya tester i `LibraryScreenTest`/`LiveTelevisionTest`: zapp med kategori, med sökfilter och med "endast favoriter" (inkl. aktiv kanal utanför filtret), D-pad till favorit i Live. Befintliga kanaltangentstester ska vara oförändrade.

### 8.5 – Prestanda
**Ändrar (mät först, i denna ordning):**
1. Mätning: `dumpsys gfxinfo` med fokusflytt i Hem-panen + heap-dump efter profilbyte, för att bekräfta M1/M2 innan kod rörs.
2. `HomePane.kt` + `MobileHomeScreen.kt`: förberäkna "nyaste" som topp-N i `LibraryViewModel`/repository, indexera favoriter, nyckla `remember` på katalogerna i stället för på favoritmängden.
3. `LibraryScreen.kt`/`MobileLibraryScreen.kt`: en ViewModel som byter källa, eller profilspecifik `ViewModelStore` som töms vid byte/radering.
4. `LibraryScreen.kt:345`, `MobileLibraryScreen.kt:401`, `NorthStreamApp.kt:41`, `NorthStreamMobileApp.kt:39`: läs i `remember`/StateFlow på `Dispatchers.IO`.
**Test:** `HomeAndFavoritesTest` oförändrat grönt (beteendebevarande), nytt test att en raderad profils ViewModel töms, `XtreamCatalogMemoryTest` fortsatt grön, samt före/efter-siffror från `gfxinfo` redovisade i rapporten.

### 8.6 – Struktur
**Ändrar:** flytta resume-/kortuppslagningen ur `HomePane.kt:404–486` och `MobileHomeScreen.kt:109–150` till en delad funktion (beteendebevarande), därefter låta `NorthStreamApp`/`NorthStreamMobileApp` dela en `AppState`-hållare så skalet blir ett; komplettera med tester för mobilskärmarna och `PlayerMenus`.
**Test:** befintliga `HomeAndFavoritesTest`, `MobileLibraryScreenTest`, `MobileFocusRestoreTest`, `PlayerScreenTest` ska passera oförändrade; nya tester per mobilskärm (hem/live/sök/detalj) och för `PlayerMenus`.

---

## E. Detta fungerar bra och bör inte ändras

- **MediaSession-kedjan (7.3–7.5):** en session, en notis (id 7304, kanal `playback`), sessionen släpps före spelaren, bakgrundsvakten blockerar play, ingen bakgrundsuppspelning, `ForwardingPlayer`-vyn tar bort föregående/nästa. 11 emulatorsteg och 55 tester står bakom. Ändra inte utan att köra om hela sviten.
- **Strömmande katalogparsning med minnesvakt:** `XtreamApi.callStream`, `XtreamJson.objectSequence`, `HttpFetcher.useStream` + `XtreamCatalogMemoryTest`/`CatalogHeapProbe`. Detta är det som gör stora kataloger möjliga på billiga boxar.
- **`CatalogCache`:** radformat, temp-fil + atomisk rename, ägarfingerprint per leverantör/konto, vägran att cacha tomma kataloger, `expire` som behåller raderna, fallback som aldrig tömmer en skärm.
- **Felmodellen:** `UserMessage`/`UserFacingError` lokaliseras först vid rendering; 439 `stringResource` mot 509 strängar med komplett `values-sv`; felmeddelanden innehåller inga uppgifter och det finns tester som kräver det.
- **Återanslutningspolicyn:** begränsad, jittrad, live vs film, avbryts vid zapp/stängning, film återupptas på position (11 tester).
- **Keystore-krypteringen i sig:** AES/GCM, migrering av äldre klartextfält, `null` vid återställd keystore (6 tester). K1 handlar om att URL:en kringgår den, inte om att krypteringen är fel.
- **Spelararkitekturen:** en motor per skärm, profilbyte via `ProfileLoadControl` i stället för ny spelare, fokus på X när kontrollerna är dolda, en enda stängningsväg.
- **Coil-budgeten** (min(heap/8, 24 MB)) och **fokusåterställningen med separata nycklar** för katalog och sökträff (testad i `MovieDetailTest`, `SeriesFlowTest`, `UnifiedSearchTest`).
- **Lokaliseringen och avsaknaden av loggning/hårdkodade endpoints** – behåll som det är.

---

## F. Rekommendation

**Börja med 8.1.** Det är det enda delsteg som stänger en pågående exponering, det är litet och avgränsat (cache-kodning + manifest/backupregler), det kräver ingen design- eller spelarändring, och det kan verifieras både i testsvit (ny regressionsvakt som faller idag) och direkt på enhet med `run-as … cat files/catalogs/*/live.tsv`.

Därefter **8.4** (TV-beteende) om nästa mål är användarupplevelse på TV, annars **8.2 → 8.3** om nästa mål är stabilitet hos leverantörer med ostadigt nät. Prestanda (8.5) bör komma efter dessa och inledas med mätning, och strukturarbetet (8.6) sist eftersom det rör mest kod.

**Ingen implementation påbörjas förrän detta godkänts.**
