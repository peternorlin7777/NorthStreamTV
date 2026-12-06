# Fas 9.8 – övergripande kvalitetsinventering

Ren undersökning. Inga filer under `app/`, inga tester, ingen APK, inga beroenden, manifest, resurser,
signering eller versionsnummer har ändrats, och inga commits eller pushar har gjorts. Nya filer:
denna rapport samt `artifacts/qa/fas98/` (testlogg och en skärmdumpsserie).

## 1. Nuläge

| Kontroll | Resultat |
| --- | --- |
| Git HEAD | `2914281 Hide the phone player overlay until the viewer taps` (oförändrad) |
| Staging | 0 filer (`git diff --cached` tomt), inga commits, inga pushar |
| Arbetsträd | 105 poster under `app/` – allt är det redan ocommittade arbetet från tidigare faser; inget nytt i denna fas |
| Version | `versionCode 5`, `versionName "2.0.0"` |
| APK | 17 064 834 byte, SHA-256 `9dac5178ef50f2186d7b0ab6fbc9998fa4852c62039a7e803ac2b1425efdb5e7` |
| Fas 9.7 kvar | `SourcesLayout.kt` finns, `SourcesScreen.kt` har 6 `focusProperties`-block, `SourcesDpadFocusChainTest.kt` finns |
| Tester | 87 testfiler → 84 testklasser, **602 tester** |
| Emulatorer | `emulator-5554` 1080×2400 @ 420 dpi, `emulator-5558` 1920×1080 @ 320 dpi (fysiska värden) |

**Tidigare rapporter:** `docs/` innehåller fas 1–7, 8.0, 8.5.1, 9.7, 9.7b–9.7e samt
`player-baseline.md`. Rapporterna för 8.1–8.6 och 9.0–9.6 finns inte som filer – de faserna
redovisades i chatten och kan därför inte läsas in här. Inventeringen utgår i stället från koden,
testsviten och 9.7-serien, och upprepar inte det 9.7-serien redan verifierat (fokuskedja, responsiv
profillista, skrollning, rotation på startskärmen).

## 2. Metod

1. Fem skrivskyddade granskningar parallellt (profiler/källor, live/EPG, katalog/serier, spelare,
   arkitektur/livscykel) med krav på `fil:rad`-belägg.
2. Egen stickprovskontroll i koden av varje fynd som får allvarlighetsgrad **hög** eller högre.
3. Full testkörning med exekvering (`rm -rf` av resultaten, `--no-build-cache`).
4. Enhetskontroll där det var möjligt utan att ändra emulatorernas inställningar.

## 3. Testresultat (exekverad i denna fas)

```
rm -rf app/build/test-results/testDebugUnitTest
~/gradle-lowmem.sh testDebugUnitTest --no-build-cache
> Task :app:testDebugUnitTest
BUILD SUCCESSFUL in 2m 33s
26 actionable tasks: 1 executed, 25 up-to-date
```
**84 klasser, 602 tester, 0 skippade, 0 fel.** Logg: `artifacts/qa/fas98/testrun.log`.

Testerna är genomgående beteendetester, inte rök tester: de trycker tangenter, väntar på semantik
och kontrollerar resultat (t.ex. `LiveRemoteTest`, `GuideGridTest`, `UnifiedSearchTest`,
`SourcesDpadFocusChainTest`, `ReconnectTest`). Luckorna nedan är täckningshål, inte svaga assertions.

## 4. Fynd

Allvarlighetsgrad: **kritisk** (dataförlust/krasch för många), **hög** (tydligt fel i vanligt flöde),
**medel** (fel i ett rimligt scenario), **låg** (kantfall/underhåll).

### 4.1 Bekräftade buggar

#### B1 – `Ta bort` raderar profilen direkt, utan bekräftelse, och tar favoriter + tittarhistorik med sig
- **Område:** A, profiler.
- **Fel:** radens `Ta bort` kör borttagningen direkt. Ingen dialog, till skillnad från
  inställningspanelen som frågar först. Borttagningen rensar dessutom favoriter, fortsätt-titta och
  katalogcachen för profilen.
- **Bevis:** `SourcesScreen.kt:503-506` `TvButton(label = …sources_delete, onClick = onDelete, …)`;
  `NorthStreamApp.kt:80-88` `favoritesStore.clear(source.id)`, `continueWatchingStore.clear(...)`,
  `catalogCache.clear(source)`, `sourceStore.delete(...)`. Motsatsen: `SettingsPane.kt:117`
  `onClick = { confirmDelete = true }`.
- **Reproduktion (verifierad på enhet):** TV, startskärm → DOWN ×2 → RIGHT → OK på `Ta bort`.
  Profilen försvann omedelbart; ingen dialog visades (fas 9.7e, dump `tv2-delete`).
- **Konsekvens:** Ett felaktigt fjärrkontrollstryck förstör profil, inloggning, favoriter och
  tittarhistorik oåterkalleligt. På en TV med otydlig fokusmarkering är det ett realistiskt misstag.
- **Allvar:** **hög**.
- **Minsta säkra åtgärd:** återanvänd bekräftelsedialogen som `SettingsPane` redan har för radens
  knapp; behåll fokus på `Avbryt` vid öppning.
- **Regressionstester:** OK på `Ta bort` visar dialog och profilen finns kvar; `Avbryt` bevarar
  profil + fokus; bekräfta tar bort och lämnar fokus på en levande kontroll.

#### B2 – En redigerad profil fortsätter använda den gamla servern/inloggningen
- **Område:** A/C, profilredigering.
- **Fel:** profilen sparas med samma `id`, och arbetsytans ViewModel är nycklad på `id`. Fabriken
  ignoreras eftersom nyckeln redan finns, så `LibraryViewModel` behåller den gamla `PlaylistSource`.
  Efter "Redigera profil" → ny server eller nytt lösenord → Spara fortsätter Live/Filmer/Serier att
  ladda från den gamla adressen; kontoblocket visar det gamla kontot.
- **Bevis:** `NorthStreamApp.kt:118-121` `onProfileSaved = { updated -> sources = …; screen = Screen.Library(updated) }`;
  `LibraryScreen.kt:81` `key = "library_${source.id}"`; `ProfileViewModelHost.kt:96-104`
  `if (current != null && profileId == id) return current`; `LibraryViewModel.kt:44-46` fångar
  `source` i konstruktorn. Katalogcachen är redan fingerad på `url|sha256(username)`
  (`CatalogCache.kt:329-330`), så en ny ViewModel skulle läsa rätt fil.
- **Reproduktion:** öppna en Xtream-profil → Inställningar → Redigera → ändra server → Spara.
  Enda botemedlet idag är att lämna profilen och öppna den igen.
- **Konsekvens:** Lösenordsbyte ger 401 på allt medan UI:t ser ut att ha lyckats; serverbyte visar
  fel innehåll. Användaren tror att appen tappat inloggningen.
- **Allvar:** **hög**. (Kodverifierat; ej reproducerat på enhet i denna fas.)
- **Minsta säkra åtgärd:** ta med anslutningsuppgifterna i ViewModel-nyckeln, t.ex.
  `"library_${source.id}@${source.url}|${source.username}"`, och låt `ProfileViewModelHost` byta
  ägare när nyckeln ändras.
- **Regressionstester:** spara en redigerad profil och verifiera att repositoryt anropas med den nya
  adressen; byt bara namn och verifiera att arbetsytan *inte* byggs om i onödan.

#### B3 – "Försök igen" och formatbyte startar om en film från 0:00
- **Område:** D, spelaren.
- **Fel:** `retry()` och `fallBackOrFail()` anropar `loadCandidate()` utan startposition (default
  `0L`), medan `resumeApplied` redan är `true` sedan första READY. Ingen seek görs, ingen notice
  visas: filmen börjar tyst om från början.
- **Bevis:** `ExoPlaybackEngine.kt:458-471` (`retry()` → `loadCandidate()`), `:251-272`
  (`fallBackOrFail` → `loadCandidate()`), `:656` (`startPositionMs: Long = 0L`), `:683-685`
  (`applyResumeOnce`: `if (resumeApplied) return; resumeApplied = true`). Kommentaren vid
  `:455-457` visar att beteendet är medvetet formulerat, men det kostar VOD-tittaren platsen.
  Reconnect-vägen gör rätt: `:214-215` `if (active.isLive) 0L else player.currentPosition`.
- **Reproduktion:** spela en film en bit in, framkalla ett fel (t.ex. 404 på en segment-URL eller
  nätavbrott tills reconnect-budgeten är slut) → tryck "Försök igen". Filmen startar på 0:00.
  Samma sak när en andra formatkandidat provas.
- **Konsekvens:** tittaren förlorar sin position, och eftersom spelaren saknar absolut seek (B5) går
  den bara att hitta igen 10 sekunder i taget.
- **Allvar:** **hög**.
- **Minsta säkra åtgärd:** skicka med `if (active.isLive) 0L else player.currentPosition` i båda
  vägarna, precis som reconnect redan gör.
- **Regressionstester:** "en film behåller sin plats när nästa format provas" och "retry återupptar
  där strömmen föll" mot `FakePlaybackPlayer.mediaStartPositions`. `retry()` har idag **noll**
  testtäckning.

#### B4 – Guiden och EPG uppdateras aldrig när tidsfönstret gått ut
- **Område:** B, live/EPG.
- **Fel:** `loadGuide` returnerar direkt när resultatet en gång är `Ready`, och fönstret är 6 h bakåt
  / 18 h framåt. Efter ett dygn i samma ViewModel ligger all EPG utanför fönstret; ingen kod laddar
  om. Enda vägen är guidens egen "Uppdatera"-knapp, som inte finns i Live-vyn.
- **Bevis:** `LibraryViewModel.kt:169`
  `if (!force && (current is Loadable.Loading || current is Loadable.Ready)) return`;
  fönstret: `Guide.kt:53-63`; konsumenter som jämför mot `now`: `Guide.kt:65-84`,
  `LivePane.kt:172-176`; laddning bara via `LibraryScreen.kt:236-240`.
- **Reproduktion:** TV, låt appen stå över natten (eller flytta klockan), gå tillbaka till Live:
  varje kanal visar "Ingen programinformation", ingen "Nästa"-rad, och guiden öppnar på gårdagens
  start.
- **Konsekvens:** En TV-app som står på tappar hela programinformationen efter ett dygn – precis det
  användningsmönster en TV-app har.
- **Allvar:** **hög**. (Kodverifierat; ej reproducerat på enhet – kräver klockmanipulation.)
- **Minsta säkra åtgärd:** behandla `Ready` som inaktuell när `windowEndMillis <= now` (eller
  hämtningen är äldre än t.ex. 60 min) i `loadGuide`, och ladda om vid återkomst till förgrunden.
- **Regressionstester:** guide laddas om när fönstret gått ut (fejkad klocka); ingen omladdning
  medan fönstret gäller; Live-headern visar pågående program efter omladdning.

#### B5 – Ingen absolut seek: bara ±10 sekunder
- **Område:** D, spelaren.
- **Fel:** förloppsraden är dekorativ (en `Box` med beräknad bredd), det finns ingen `Slider` och
  ingen gest på raden. Enda positioneringen är `SKIP_MS = 10 s` framåt/bakåt.
- **Bevis:** `PlayerScreen.kt:650-660` (`val fraction = positionMs / durationMs` i en `Box`); enda
  `pointerInput` i `ui/player/` är tap-för-att visa/dölja overrlay (`PlayerScreen.kt:295`).
- **Konsekvens:** På telefon tar ett hopp 40 minuter 240 tryck. Tillsammans med B3 blir en
  återanslutning i praktiken "börja om från början".
- **Allvar:** **hög** (funktionsbrist i kärnflödet, inte krasch).
- **Minsta säkra åtgärd:** gör raden klick-/dragbar och fokusbar och mappa den till
  `controller.seekBy` med beräknad delta – ingen ändring i spelarmotorn behövs.
- **Regressionstester:** klick på 50 % av raden ger seek till ≈ duration/2; raden är nåbar och
  hanterar OK/LEFT/RIGHT med fokus.

#### B6 – M3U-adressen valideras bara mot tom sträng
- **Område:** A.
- **Bevis:** `SourcesScreen.kt:609` `if (url.isBlank()) { error = urlRequired; return@TvButton }`,
  därefter `url.trim()` rakt in i `PlaylistSource`. Xtream har motsvarande skydd i
  `XtreamUrls.normalizeServer` (`:33-50`).
- **Reproduktion:** spara `foo` som M3U-adress → profilen skapas och kan aldrig laddas.
- **Konsekvens:** trasig profil som först felar när den öppnas (då med ett begripligt fel, se 4.4).
- **Allvar:** **medel**. **Åtgärd:** återanvänd URL-validering (http/https + host) med felfält.
  **Tester:** ogiltig URL sparas inte, giltig sparas.

#### B7 – PageUp/PageDown byter kanal, även när fokus står i sökfältet
- **Område:** B, tangentbord/tillgänglighet.
- **Bevis:** `LivePane.kt:293-306` `.onPreviewKeyEvent { … Key.ChannelUp, Key.PageUp -> { zap(-1); true } }`
  på panelens rot, ovanför både sökfälten och listorna. Inga tester nämner PageUp/PageDown.
- **Konsekvens:** tangentbordsanvändare och TalkBack-bläddring startar uppspelning i stället för att
  skrolla; textfält kan inte bläddras.
- **Allvar:** **medel**. **Åtgärd:** ta bort PageUp/PageDown ur mappningen (kanalknapparna räcker)
  eller hoppa över när fokus ligger i ett textfält. **Test:** PageDown lämnar spelad kanal oförändrad.

#### B8 – Kanal-/sidaknappar zappar medan ljud- och undertextpanelen är öppen
- **Område:** D.
- **Bevis:** `PlayerScreen.kt:309` `event.key == Key.ChannelUp || event.key == Key.PageUp -> { zap(-1); true }`
  hanteras på rotnivå före panelen; panelens lista är en `verticalScroll`
  (`PlayerMenus.kt:99-100`).
- **Konsekvens:** En tittare som bläddrar i en lång spårlista byter kanal och får listan utbytt
  under sig.
- **Allvar:** **medel**. **Åtgärd:** `if (settingsOpen) return@onPreviewKeyEvent false` före
  zap-grenen. **Test:** panel öppen + ChannelDown → `onZap` anropas inte.

#### B9 – Ett ospårbart dekrypteringsfel ser ut som "fel lösenord"
- **Område:** A/E, lagring.
- **Bevis:** `CredentialCipher.kt:14-15` `runCatching{…}.getOrNull()`;
  `SourceStore.kt:104-107` faller tillbaka på `password = null` utan att markera profilen.
- **Konsekvens:** Efter keystore-återställning/nyckelinvalidering får användaren 401 och "fel
  användarnamn eller lösenord" för ett konto de aldrig ändrat, utan ledtråd.
- **Allvar:** **medel** (sällsynt trigger, dålig diagnostik).
- **Åtgärd:** flagga `passwordUnavailable` i domänmodellen och visa "ange lösenordet igen".
  **Test:** cipher vars `decrypt` ger null → flaggan sätts.

#### B10 – Trasig logotyp-URL ger en tom ruta
- **Område:** B.
- **Bevis:** `ChannelLogo.kt:28-34`: bara `null`/blank URL får bokstavsfallback; en URL som failar
  ritar ingenting (ingen `onError`). Ingen test rör `ChannelLogo`.
- **Konsekvens:** Tom mörk ruta i kanalraden och i info-panelen – vanligt hos Xtream-paneler med
  döda logo-adresser.
- **Allvar:** **medel-låg**. **Åtgärd:** fallback till bokstavsrutan vid fel.

#### B11 – Spara med `password = null` skriver över ett lagrat chiffer med tom sträng
- **Område:** A, lagring.
- **Bevis:** `SourceStore.kt:32-37` `if (source.password.isNullOrEmpty()) "" else cipher.encrypt(...)`.
- **Konsekvens:** I scenariot "dekryptering misslyckades → profilen sparas igen" försvinner hemligheten
  permanent i stället för att kunna återställas.
- **Allvar:** **låg** (snäv trigger). **Åtgärd:** behåll befintligt `encryptedPassword` när
  `password == null`.

#### B12 – Profillistan dekrypterar på huvudtråden vid start
- **Område:** E/arkitektur.
- **Bevis:** `NorthStreamApp.kt:43` och `NorthStreamMobileApp.kt:41`
  `var sources by remember { mutableStateOf(container.sourceStore.load()) }` → `SourceStore.load()`
  → `toDomain()` → `cipher.decrypt(...)` per profil, synkront i första kompositionen.
- **Konsekvens:** Längre tid till första bildruta på billiga boxar, värst med flera profiler
  (Keystore-initiering är tiotals ms). Rotation undviks tack vare `configChanges`.
- **Allvar:** **medel**. **Åtgärd:** ladda i `produceState`/`LaunchedEffect` på `Dispatchers.IO`
  med en liten laddningstillstånd. **Test:** `load()` anropas inte på huvudtråden.

#### B13 – En kvarhållen detalj-ViewModel per öppnad serie
- **Område:** C/arkitektur.
- **Bevis:** `SeriesDetailScreen.kt:108-113` `key = "series_detail_${series.id}"` i profilens
  ViewModelStore, som töms först när profilen lämnas (`ProfileViewModelHost.kt:96-118`). Varje
  instans håller hela `SeriesDetail` med alla säsonger.
- **Konsekvens:** Minnesanvändningen växer monotont när användaren bläddrar mellan serier.
- **Allvar:** **medel** (kodverifierat; ingen mätning).

### 4.2 Sannolika risker som behöver mer verifiering

| ID | Område | Risk | Belägg | Allvar |
| --- | --- | --- | --- | --- |
| R1 | D | Spårpanelens D-pad-ordning inne i `verticalScroll` är overifierad; samma konstruktion som 9.7c mätte som trasig uppåt i `SourcesScreen`, och här finns ingen `focusProperties` | `PlayerMenus.kt:99-100`; `PlayerTrackPanelTest` klickar bara | medel |
| R2 | B | 30-sekundersticken uppdaterar `nowMillis` och recomposerar hela kanalgriden/info-blocket även med spelaroverlay | `LivePane.kt:160-166`, `GuidePane.kt:139-145` | medel |
| R3 | B | `miniEpgByChannel` byggs för alla guidekanaler på huvudtråden var 30 s | `Guide.kt:81-82` | låg–medel |
| R4 | B | Varje ChannelUp i bläddringsvyn skapar en ny `PlaybackSession` – snabba tryck kan riva/spara sessioner | `LivePane.kt:249-262`, `LibraryScreen.kt:412-414` | låg |
| R5 | C | "Fortsätt titta"-poster för borttagna titlar gallras aldrig ur lagringen; 20 döda poster tömmer raden | `ContinueWatchingStore.kt:83-91`, `HomePane.kt:499` | medel |
| R6 | C | Sökningen kapar vid 40 träffar per grupp men rubriken visar antalet som "Filmer 40" | `SearchPane.kt` `MAX_PER_GROUP` | låg |
| R7 | C | Serie-matchning söker bara på namn, filmer även på genre | `SearchPane.buildSearchGroups`, `CatalogPane.kt:174-185` | låg |
| R8 | C | Katalogfilter återställs till oﬁltrerad lista vid uppdatering och visar hela katalogen i ~120 ms | `CatalogPane.kt:155` | låg |
| R9 | Arkitektur | Tom body (200 utan innehåll) klassas som övergående → upp till 240 s budget innan "tomt svar" | `NetworkPolicy.kt:101-104` | låg |
| R10 | Arkitektur | `FavoritesStore` saknar låsningen som `SourceStore` har; ofarligt idag (bara main thread), risk vid framtida bakgrundsskrivning | `FavoritesStore.kt:87-113` vs `SourceStore.kt:135-146` | låg |
| R11 | A | "Senast sedda kanal" kan aldrig skapas (`live:` skrivs aldrig), men UI-grenen finns kvar | `PlaybackController.kt:156-157`, `HomePane.kt:447-465` | låg |
| R12 | A | Dubbletter av profiler tillåts; två kort med samma namn går inte att skilja | `SourceStore.save`, `SourcesScreen` | låg |
| R13 | E | `CatalogSettings` (uppdateringsintervall, sortering) är app-global men visas i profilens inställningar | `CatalogSettings.kt:25-60` | låg |

### 4.3 Saknade tester

| Område | Testlucka | Varför den spelar roll |
| --- | --- | --- |
| A | Bekräftelse vid borttagning (B1) | Finns ingen test alls; felet är bekräftat på enhet |
| A | M3U-urlvalidering (B6), dubbletter (R12) | Ingen kod att testa idag – luckan är i produktionen |
| A | M3U-profil kan inte redigeras (B2-syskon) | Xtream kan, M3U kan inte; kostar favoriter att rätta en URL |
| A | Felväg när `onSaveSource` kastar | Xtream har `runCatching`, M3U saknar motsvarighet |
| A | Redigerad profil → repositoryt anropas med ny adress (B2) | Alla tester skickar `onProfileSaved = {}` |
| D | `retry()` | Noll täckning; ingen test anropar metoden |
| D | Position vid formatfallback (B3), absolut seek (B5) | Kärnbeteende i VOD |
| D | Spårpanelens D-pad (R1), kanalknappar med panelen öppen (B8) | Tangentbord/D-pad i spelaren |
| D | Reconnect-/offline-notisens text i overlay | Bara `notice.kind` assertas, inte det användaren ser |
| B | Guidefönstrets utgång (B4), PageUp/PageDown (B7) | Enda kritiska luckan i Live-ytan |
| B | `ChannelLogo`: trasig URL och null-URL (B10) | Klass saknar test helt |
| C | `ContinueWatchingStore` | Ingen enhetstest alls: 20-poststaket, avslutad post, per-profil-isolering, korrupt payload, gallring (R5) |
| E | Processdöd (inte bara Activity-återskapande) | Resume-positionen ska överleva att processen dödas |
| E | `AppContainer`-wiring | Att `HttpFetcher`/`OkHttpClient`/cachen bara skapas en gång |
| E | Att profilladdningen sker utanför huvudtråden (B12) | Prestanda på billig hårdvara |

### 4.4 Förbättringar som är önskvärda men inte nödvändiga

- **Snabb profilväxling** inifrån en öppen profil (idag: BACK till listan, sedan välja). En
  genväg i inställningspanelen vore en liten UX-vinst för hushåll med flera konton.
- **"Senast sedda kanal"** (R11): antingen färdigställ eller ta bort den döda grenen.
- **Sökning på seriegenre** (R7) och tydlig markering när 40-taket nås (R6).
- **Tydliggör globala inställningar** (R13): säg i panelen att sortering/uppdateringsintervall gäller
  alla profiler, eller gör dem profilspecifika.
- **`Redaction`** används bara av sitt eget test; koppla in den när/om loggning införs (idag loggar
  appen ingenting – 0 `Log.`-anrop i `app/src/main/java`).
- **Död kod:** tom `init { }` i `AppContainer.kt:32-33`; hårdkodat `index + 3` för guidegruppens
  scroll (`LivePane.kt:214`).
- **Felhantering som redan är bra** (värt att bevara): död källa visar "Kunde inte ladda kanalerna /
  Servern svarade HTTP 404. / Kontrollera nätverket och källans adress" med "Försök igen" och
  "Tillbaka till källor" – verifierat på enhet i denna fas (dump `artifacts/qa/fas98/p-broken-source`).

## 5. Bevisläge

| Fynd | Kod | Automatiserat test | Enhet (denna fas) |
| --- | --- | --- | --- |
| B1 borttagning utan bekräftelse | ja | nej | **ja** (fas 9.7e, TV, dump `tv2-delete`) |
| B2 gammal källa efter redigering | ja | nej | nej |
| B3 retry/fallback nollställer position | ja | nej | nej |
| B4 EPG-fönstrets utgång | ja | nej | nej (kräver klockmanipulation) |
| B5 ingen absolut seek | ja | nej | nej |
| B6 M3U-urlvalidering | ja | nej | nej |
| B7 PageUp/PageDown | ja | nej | nej |
| B8 kanalknappar med panelen öppen | ja | nej | nej |
| B9 dekrypteringsfel | ja | nej | nej |
| B10 logotyp-fallback | ja | nej | nej |
| Död källa: felvy + retry | ja | ja (`LibraryScreenTest` m.fl.) | **ja** (telefon, HTTP 404-skärmen) |

Inget av fynden är verifierat på fysisk enhet – allt enhetsarbete är gjort på emulatorerna.

## 6. Prioriterade kandidater för kommande faser

Valda för användarnytta och riskreduktion per ändrad rad, inte för kodvolym.

1. **Fas 9.9 – Bekräftelse innan en profil raderas (B1).** Minsta möjliga ändring: återanvänd
   befintlig dialog i `SettingsPane`, koppla radens `Ta bort` till den. Skyddar data som inte går att
   återskapa (favoriter, tittarhistorik, inloggning) och är den enda buggen som redan är bekräftad på
   enhet. Kräver 3 riktade tester.
2. **Fas 9.10 – Redigerad profil måste gälla direkt (B2).** Nyckeländring i
   `LibraryScreen`/`ProfileViewModelHost`. Löser ett symptom användaren beskriver som "appen tappade
   mitt konto", med små kodändringar och ett tydligt regressionstest.
3. **Fas 9.11 – Spelaren: behåll platsen och går att spola (B3 + B5).** Två närliggande ändringar i
   samma fil/motsvarande vy: skicka med aktuell position i `retry()`/fallback och gör förloppsraden
   klickbar. Störst upplevd vinst för VOD; kräver nya tester för `retry()` och seek.
4. **Fas 9.12 – EPG överlever att appen står på (B4).** Liten tidskontroll i `loadGuide` plus
   omladdning vid återkomst till förgrunden. Träffar TV:ns vanligaste användningsmönster.
5. **Fas 9.13 – Billig härdning av inmatning och tangenter (B6 + B7 + B8).** URL-validering för
   M3U, PageUp/PageDown bort från zap-mappningen, kanalknappar som respekterar en öppen panel. Tre
   små, oberoende ändringar med varsitt test.

## 7. Begränsningar

- Fasrapporterna 8.1–8.6 och 9.0–9.6 finns inte som filer; deras slutsatser har inte kunnat läsas in.
- B2, B3, B4, B7, B8, R1 och R2 är kodverifierade men inte reproducerade på enhet i denna fas.
  B4 kräver klockmanipulation, B3/B8 kräver en ström som failar mitt i uppspelningen respektive en
  källa med flera ljudspår.
- Enhetskontrollerna i denna fas begränsades till en läsande dump (telefonens felvy för en död källa);
  emulatorernas storlek och densitet är oförändrade (1080×2400 @ 420, 1920×1080 @ 320) och inga
  permanenta inställningar har ändrats.
