# Fas 10.6 – inventering av återstående användarbuggar

Strikt read-only: ingen produktionsfil eller test ändrad, ingen APK byggd, inga beroenden eller
datamodeller rörda, ingen commit eller push. HEAD är `2914281`, staging tom.

## 0. Nuläge

| Kontroll | Resultat |
| --- | --- |
| Hela sviten (`--no-build-cache`, resultat raderade) | **656 tester, 90 klasser, 0 fel** (2m49s) |
| Instabila tester | inga i denna körning |

Logg: `artifacts/qa/fas106/full-suite-green.log`.

## 1. Sammanfattning

| # | Fynd | Finns kvar? | Allvarlighet | Prio |
| --- | --- | --- | --- | --- |
| 1 | M3U-URL kontrolleras bara som icke-tom | **ja** | medel/låg | Bör |
| 2 | PageUp/PageDown zappar när sökfältet har fokus | **ja** | medel | **Måste** |
| 3 | Kanalbyte sker när ljud-/textspårspanelen är öppen | **ja** | medel | **Måste** |
| 4 | Dechiffreringsfel presenteras som felaktigt lösenord | **nej, redan åtgärdat** | – | Ingen åtgärd |
| 5 | Trasiga kanalbilder blir tomma ytor | **ja** | låg (kosmetisk) | Bör |
| 6 | `save(null)` kan radera befintlig krypterad credential | **ja, men oåtkomligt i UI:t** | låg (latent) | Bör |
| 7 | Profilinläsning dekrypterar på huvudtråden | **ja** | låg/medel | Kan lämnas |
| 8 | En ViewModel per serie behålls | **ja** | låg/medel | Kan lämnas |
| E1 | Guidecache nycklas på profil, inte anslutning | **ja** | låg | Separat förbättring |
| E2 | M3U bygger fortfarande `xmltv.php` | **ja, men oåtkomligt** | ingen | Ingen åtgärd |

Inget av fynden innebär dataförlust eller krasch i en väg användaren kan nå i dag. De två som bör
åtgärdas före slutrelease (2 och 3) är båda i TV:ns huvudflöde, billiga att rätta och entydigt fel.

## 2. Fynd 1 – M3U-URL kontrolleras endast som icke-tom

**Finns kvar: ja.**

- `SourcesScreen.kt:651`: `if (url.isBlank()) { error = urlRequired; return@TvButton }` — enda
  kontrollen. Därefter byggs `PlaylistSource(type = M3U, url = url.trim())` (`:655-666`) och sparas.
- Nätverkssteget har samma minimala kontroll: `HttpFetcher.kt:76` `require(url.isNotBlank())`, och
  `M3uPlaylistRepository.loadPlaylist` skickar strängen rakt till `http.get(source.url)` (`:35`).
  OkHttp kastar då `IllegalArgumentException: Expected URL scheme 'http' or 'https'` för `hej`,
  `192.168.1.10:8080/list.m3u` utan schema eller `ftp://…`, vilket blir ett generiskt fel först när
  profilen öppnas.

**Rotorsak:** det finns ingen delad URL-validering. Xtream-sidan har en (`
XtreamLoginValidator.validate` → `XtreamUrls.normalizeServer`, kräver http/https, `XtreamLogin.kt:47-60`),
men M3U-dialogen är en egen liten form utan motsvarande regel.

**Användarpåverkan:** en profil som ser sparad och klar ut men aldrig kan öppnas; felmeddelandet
kommer först vid öppning och säger inget om adressen. Ingen dataförlust — profilen kan raderas.

**Befintliga tester:** `SourcesScreenInteractionTest` täcker att formuläret finns och att en giltig
`https://…/list.m3u` sparas (`:138-150`); `SourcesOneColumnInteractionTest` samma sak i en kolumn.
**Ingen** test täcker avvisande av ogiltig adress — det finns inget att testa i nuläget.

**Minsta säkra ändring:** en liten ren funktion (t.ex. `M3uUrlValidator.validate(raw): UserMessage?`)
som kräver `http://` eller `https://` och en host; acceptera även `asset://` **endast** för demokällor
(demokällor skapas via `onOpenDemo`, inte via dialogen, så gränsen kan dras vid dialogen). Anropa den
i save-knappen i stället för `isBlank()` och visa felet i dialogens `error`-fält. Ingen modell- eller
lagringsändring.

**Regressionsrisk:** låg. Risk att avvisa adresser användare faktiskt använder (t.ex. `http://` utan
`www`, eller en adress med port och query) — regeln ska bara kräva schema + host, inget mer. Båda
skalen använder samma `SourcesScreen` (`NorthStreamApp.kt:65`, `NorthStreamMobileApp.kt:63`), så en
ändring i dialogen gäller TV och mobil samtidigt; layouten är responsiv och testas i
`SourcesOneColumnInteractionTest` (en kolumn) respektive `SourcesResponsiveLayoutTest`.

## 3. Fynd 2 – PageUp/PageDown zappar när sökfältet har fokus

**Finns kvar: ja.**

- `LivePane.kt:294-305`: hela panelens `Column` har `.onPreviewKeyEvent` som fångar
  `ChannelUp/PageUp → zap(-1)` och `ChannelDown/PageDown → zap(1)`. Preview-fasen går före det
  fokuserade fältet, så tangenten når aldrig textfältet.
- Sökfältet ligger inne i samma `Column`: `TvTextField` på `LivePane.kt:494-497`.
- `TvTextField` hanterar bara riktningstangenter i sin egen preview-fas (`TvTextField.kt:159-205`) och
  konsumerar därför aldrig PageUp/PageDown.
- Precedent för rätt mönster finns: `LibraryScreen.kt:290` använder `onKeyEvent` (bubblar från fältet
  först) för "skriv för att söka".

**Rotorsak:** kanaltangenterna hanteras i preview-fasen på en förälder som också innehåller ett
textfält. `ChannelUp/ChannelDown` är riktiga fjärrkontrollstangenter som ett textfält aldrig vill ha,
men `PageUp/PageDown` är sidnavigering som hör till fältet när det har fokus.

**Användarpåverkan:** tittaren söker i kanallistan, trycker PageUp (förekommer på tangentbord,
luftmöss och en del fjärrkontroller) och i stället för att flytta markören byts kanal och uppspelning
startar — sökningen och fokus tappas. Inte krasch, men tappad kontext i ett primärflöde.

**Befintliga tester:** `LiveRemoteTest` täcker `ChannelUp/ChannelDown` med filter och wrap
(`:217-282`). **Ingen** test nämner PageUp/PageDown någonstans i testsviten (grep: noll träffar), och
ingen test har fokus i sökfältet samtidigt som en kanaltangent trycks.

**Minsta säkra ändring:** låt fältet äga tangenten när det har fokus. Två små steg:
1. `TvTextField` får en valfri `onFocusChanged: (Boolean) -> Unit = {}` som kopplas till den
   `onFocusChanged` som redan finns (`TvTextField.kt:206-210`) — ingen beteendeändring för andra fält.
2. `LivePane` håller `var searchFocused by remember { mutableStateOf(false) }` och returnerar `false`
   ur preview-hanteraren när `searchFocused` är sant, så PageUp/PageDown går vidare till fältet.
   `ChannelUp/ChannelDown` kan fortsätta zappa även då (de kan inte skrivas in).

**Regressionsrisk:** låg men inte noll. `ChannelUp` ska fortfarande zappa med fältet fokuserat (det är
avsiktligt i dag och kan vara det enda sättet att byta kanal medan man söker). Testet måste alltså
låsa båda beteendena: PageUp i fältet ⇒ ingen zap, ChannelUp i fältet ⇒ zap. Mobilen har ingen
motsvarighet (ingen preview-hanterare i mobilskelettet) och spelaren har inget sökfält.

## 4. Fynd 3 – Kanalbyte när spårspanelen är öppen

**Finns kvar: ja.**

- `PlayerScreen.kt:302-319`: `onPreviewKeyEvent` på spelarytan zappar på `ChannelUp/PageUp` och
  `ChannelDown/PageDown` utan att titta på `settingsOpen`.
- Samma fil visar motsatt avsikt för pekinput: `:295-301` zappar/togglear bara när
  `failure == null && !settingsOpen` ("While the panel is open a tap on the video must not hide it").
- Panelen ritas ovanpå kontrollraden när `settingsOpen && failure == null` (`:429-...`), så ett
  kanalbyte sker under en öppen meny och panelen fortsätter visa den nya kanalens spår.

**Rotorsak:** panelen behandlas som modal för pekning men inte för fjärrkontrollens kanaltangenter.
Ingen gemensam "är en meny öppen"-flagga: `settingsOpen` läses bara på tre ställen, aldrig i
tangentvägen.

**Användarpåverkan:** tittaren öppnar spårpanelen, trycker PageUp (eller ChannelUp på en del
fjärrkontroller) för att bläddra i listan och byter i stället kanal. Panelen blir kvar över en annan
kanal, vilket ser ut som ett fel och kan leda till oavsiktlig kanalbyte under en film (där zapp är
avstängt, så där är risken noll).

**Befintliga tester:** `PlayerScreenTest` täcker zap på samma spelarinstans (`:177`, `:214`), att
panelen öppnas/stängs (`:369`), att back stänger panelen före uppspelningen (`:383`) och att panelen
står kvar när kontrollerna tonar (`:406`). **Ingen** test kombinerar zap med öppen panel.

**Minsta säkra ändring:** i tangenthanteraren, hoppa över zapp när `settingsOpen` är sant
(`if (settingsOpen) return false` före `when`) — eller stäng panelen och zappa. Rekommendation: stäng
panelen och zappa, eftersom kanaltangenten är ett medvetet kanalbyte; men det enklaste och mest
förutsägbara är att låta tangenten gå till panelen (den har egen fokusnavigering) och inte zappa.
Beslut bör tas explicit i fasen; båda är en rad.

**Regressionsrisk:** låg. Enda beteende som ändras är zap med panelen öppen; `PlayerScreenTest`s
zap-tester har panelen stängd. Påverkar inte mobilen (samma skärm) eller live-listan.

## 5. Fynd 4 – Dechiffreringsfel som "felaktigt lösenord"

**Finns kvar: nej.** Fyndet är redan åtgärdat, sannolikt i 9.x-serien.

- `KeystoreCredentialCipher.decrypt` returnerar `null` när något går fel (`CredentialCipher.kt:35-49`)
  och `SourceStore.toDomain` gör då `password = null` (`SourceStore.kt:101`).
- Ett tomt lösenord ger **inte** ett inloggningsfel hos leverantören: `XtreamApi.kt:181-186` kastar
  `MissingCredentialsException(UserMessage(R.string.error_missing_password))` innan något anrop görs
  ("The password is missing from the profile. Edit the profile and enter it again.").
  Guiden har samma sak: `XtreamGuide.kt:63` → `guide_error_missing_credentials`.
- Inställningarna visar samma besked i profilkortet: `SettingsPane.kt:104` och
  `MobileSettingsScreen.kt:88` → `settings_password_missing`.
- Det finns en test som låser beteendet: `SourceStoreTest` "unreadable passwords degrade to a clear
  missing password instead of crashing" (`:117-124`) med en trasig cipher.

**Kvar att notera (inte en bugg):** beskedet säger "saknas", inte "kunde inte dekrypteras". Det är
korrekt ur användarens synvinkel (åtgärden är densamma: skriv lösenordet igen) men döljer för
support att keystore kan ha nollställts. En framtida förbättring kan skilja på "aldrig sparat" och
"kunde inte läsas" i loggen (aldrig i UI:t, aldrig med lösenordet).

**Åtgärd:** ingen. Ingen testlucka värd att fylla.

## 6. Fynd 5 – Trasiga kanalbilder blir tomma ytor

**Finns kvar: ja.**

- `ChannelLogo.kt:29-34`: `AsyncImage(model = logoUrl, …)` utan `error`/`fallback`-painter och utan
  `SubcomposeAsyncImage`. Reservinitialen (`name.take(1)`) ritas **bara** i `else`-grenen, alltså när
  `logoUrl` är null eller tom (`:35-48`).
- En URL som finns men inte kan hämtas (död host, 404, utgången token, HTTP 403 från leverantören)
  ger därför ingen bild och ingen initial — en tom ruta på den plats där logotypen ska vara.
- Samma komponent används i live-listan (`LivePane.kt:725`, `:1207`), i korten (`MediaCard.kt:95`),
  i detaljvyerna (`SeriesDetailScreen.kt:299`, `MovieDetailPane.kt:216`), i Browse (`BrowseScreen.kt:326`)
  och i mobilens komponenter (`MobileComponents.kt:310`), så felet syns i alla listor med kanaler.

**Rotorsak:** `AsyncImage` har inget felläge; komponenten skiljer på "ingen adress" och "adressen
svarade inte".

**Användarpåverkan:** kosmetisk. Kanalraden blir svårare att känna igen på långt avstånd, men namnet
finns bredvid. Ingen funktion påverkas.

**Befintliga tester:** inga (`ChannelLogo` nämns inte i någon test).

**Minsta säkra ändring:** byt till `SubcomposeAsyncImage` med `error`- och `loading`-slot som ritar
samma initial-box som null-fallet (bryt ut den till en liten privat composable så båda vägarna delar
kod). Ingen ny beroende — `coil-compose` används redan.

**Regressionsrisk:** låg. Coil:s minnescache och `NorthStreamApplication`s cacheinställning
(`:36`) påverkas inte. Testet blir det svåra: en felande URL kräver antingen en fejkad `ImageLoader`
eller en `waitUntil` på initialen; rekommendationen är att testa den utbrutna reserv-composablen
direkt och låta `SubcomposeAsyncImage`-kopplingen vara visuellt verifierad på enhet.

## 7. Fynd 6 – `save(null)` kan skriva över befintlig krypterad credential

**Finns kvar: ja, som latent fälla. Oåtkomligt via UI:t i dag.**

- `SourceStore.save` (`:31-50`) räknar `password == null` som "rensa": `encrypted = if
  (source.password.isNullOrEmpty()) "" else cipher.encrypt(...)`, och skriver en helt ny
  `StoredSource` med `encryptedPassword = encrypted`. Den tidigare ciphertexten för samma `id` finns
  inte kvar.
- Enda vägarna till `save` i produktionen är `onSaveSource` (ny profil, lösenord ifyllt),
  `onProfileSaved` efter redigering (`NorthStreamApp.kt:129-132`, `NorthStreamMobileApp.kt:122-125`)
  och `onProfileDeleted`. Redigeringen går genom `XtreamLoginDialog`, som förifyller lösenordet från
  `existing?.password.orEmpty()` (`:90`, `:121`) och **kräver** ett lösenord
  (`XtreamLoginValidator`: `validation_password_required`, `XtreamLogin.kt:56-58`). Därför kan ett
  tomt lösenord inte sparas i dag.
- Undantaget: om dekrypteringen misslyckades (`password = null`) öppnas dialogen med tomt fält; då
  måste användaren skriva lösenordet igen — det gamla skrivs över, men det var ändå oläsbart.

**Rotorsak:** `save` skiljer inte på "behåll det som finns" (`null`) och "rensa" (`""`), trots att
`PlaylistSource.password` är nullable och att `toDomain` kan ge `null` för en profil som *har* en
lagrad credential.

**Användarpåverkan:** i dag ingen. Risken är att en framtida anropare (t.ex. en "byt namn"-genväg
eller en migrering) skickar en källa utan lösenord och tyst raderar användarens inloggning — en
dataförlust som inte syns förrän nästa start.

**Befintliga tester:** `SourceStoreTest` täcker spara/läsa, uppdatering, radering, migrering och
oläsbart lösenord; `SourceStoreConcurrencyTest` täcker samtidighet. **Ingen** test sparar en källa
utan lösenord över en befintlig post.

**Minsta säkra ändring:** i `save`, när `source.password == null`, behåll `encryptedPassword` från den
befintliga posten med samma `id` (och skriv `""` endast för `password == ""`). Tre rader, ingen
formatändring.

**Regressionsrisk:** låg. M3U-profiler har inget lösenord alls och en tom lagrad post — "behåll"
betyder där samma sak som i dag. Testet ska låsa båda: `null` bevarar, `""` rensar (om "rensa"
behövs alls — annars kan `""` behandlas som `null`).

## 8. Fynd 7 – Profilinläsning dekrypterar på huvudtråden

**Finns kvar: ja.**

- `NorthStreamApp.kt:44`: `var sources by remember { mutableStateOf(container.sourceStore.load()) }`.
  Samma i `NorthStreamMobileApp.kt:42`. `load()` körs alltså **under första kompositionen**, på
  huvudtråden.
- `SourceStore.load` (`:26-29`) gör under ett lås: JSON-parse av alla profiler,
  `migrateLegacyPasswords` (som kan **kryptera** och skriva om lagringen) och `toDomain` per post som
  anropar `cipher.decrypt` (`:101`).
- `KeystoreCredentialCipher.decrypt` gör ett Keystore-uppslag och en AES/GCM-operation per profil
  (`:35-49`); `secretKey()` (`:60-85`) skapar nyckeln vid första användning — den dyraste vägen, som
  bara inträffar en gång per installation men just då fördröjer första bildrutan.

**Rotorsak:** lagringslagret är synkront och anropas från kompositionen; det finns ingen
"läs profiler i bakgrunden och visa listan när den är klar"-väg.

**Användarpåverkan:** fördröjd första bildruta, mest på billiga TV-boxar och vid första starten efter
installation (nyckelgenerering). Inget ANR-bevis: arbetet är litet per profil, och efterföljande
starter läser samma lista utan nyckelgenerering. Ingen mätning är gjord — se begränsningar.

**Befintliga tester:** inga. `Sources*Test` och `AppProfileRecreationTest` matar in `sources` direkt i
skalen och rör aldrig den synkrona läsningen.

**Minsta säkra ändring:** läs listan i en `LaunchedEffect` på `Dispatchers.IO` och håll
`sources: List<PlaylistSource>?` i state; visa källvyn först när listan finns (den är redan en
`Loading`-vänlig skärmyta). `SourceStore.load()` blir oförändrad. Båda skalen måste ändras.

**Regressionsrisk:** medel. Detta rör första bildrutan i båda skalen och kan ge en kort tom yta; test
som `SourcesWelcomeDpadTest`/`SourcesWelcomeScrollTest` komponerar skärmen direkt och påverkas inte,
men `AppProfileRecreationTest` och skalen bör köras. Därför "kan lämnas till senare" om inget annat
kräver det — men den bör mätas först (t.ex. `am start -W` + `dumpsys gfxinfo` med fem profiler).

## 9. Fynd 8 – En ViewModel per serie behålls

**Finns kvar: ja.**

- `SeriesDetailScreen.kt:117-121` och `MobileSeriesDetailScreen.kt:101-105`:
  `viewModel(key = "series_detail_${series.id}", factory = …)`.
- `viewModel(key=…)` lägger instansen i den *närmaste* `ViewModelStoreOwner`, vilket i biblioteket är
  profilens store från `ProfileViewModelHost` (`ProfileViewModelHost.kt:62-80`). Den töms bara när
  profilen lämnas (`ProfileViewModelStores.leave`/`leaveActive`/`onCleared`).
- Varje `SeriesDetailViewModel` håller hela `SeriesDetail` (`SeriesDetailScreen.kt:587-621`), dvs.
  alla säsonger och avsnitt med strömadresser. Ingen städning sker när tittaren lämnar serien.

**Rotorsak:** nyckeln ger isolation mellan serier (rätt) meningen mekanism för att släppa en serie
när panelen lämnas — `viewModel()` har ingen "ta bort denna nyckel".

**Användarpåverkan:** minnet växer med antalet serier som öppnats i samma profilsession och släpps
först när profilen lämnas. På en TV-box med liten heap kan många öppnade serier (stora säsongslistor)
bidra till GC-tryck; inget kraschbevis och ingen mätning. Mobilen påverkas mindre (kortare sessioner).

**Befintliga tester:** inga. `AppProfileRecreationTest`/`LibraryFlowLifecycleTest` handlar om
profilens store, inte om serier.

**Minsta säkra ändring:** samma mönster som redan finns för profiler — en liten
`SeriesViewModelHost(seriesId)` som ger panelen en egen `ViewModelStore` via
`CompositionLocalProvider(LocalViewModelStoreOwner provides owner)` och `clear()`:ar den i
`DisposableEffect.onDispose` när panelen lämnas. Då behålls isolationen mellan serier, men bara den
öppna serien ligger i minnet. Koden är ~25 rader och återanvänder ett beprövat mönster.

**Regressionsrisk:** medel. Felaktig städning kan tömma en ViewModel som fortfarande visas (t.ex. när
panelen komponeras om vid terminalskifte) och då laddas serien om — ett synligt "blink". Kräver test:
öppna serie A, gå tillbaka, öppna A igen ⇒ ett nytt anrop; öppna A, öppna B, tillbaka till A ⇒ A:s
state finns kvar medan B städats. Både TV- och mobilpanelen måste använda samma host.

## 10. De två EPG-punkterna från 10.5

### E1 – Guidecachen nycklas på profil men inte anslutningsfingerprint

**Finns kvar: ja.** `XtreamGuide.kt:66`/`:111` använder `source.id` som nyckel; cachen håller
`CacheEntry(result, fetchedAtMillis)` och `CACHE_TTL_MS = 10 min` (`:116`).

Sedan 10.5 är risken begränsad: en guide vars fönster löpt ut hämtas alltid med `force = true`
(`LibraryViewModel.kt:198`), och 10.1 ser till att ett anslutningsbyte ger en ny arbetsyta med tom
guide direkt. Kvar är ett fönster på upp till tio minuter där en guide från den *gamla* servern kan
serveras för en profils vars `id` är oförändrat men anslutningen bytts — men bara om ett icke-tvingat
anrop sker inom TTL, vilket kräver att guiden laddas om utan att ha gått ut (6-timmarsregeln) inom
tio minuter efter bytet. Det kan i praktiken bara ske om anslutningen byts och guiden samtidigt
tvingas fram.

**Bedömning:** separat förbättring, inte denna fas. Minsta fix är att nyckla på
`"${source.workspaceKey()}|${windowStartMillis}"` (finns redan i `ui/library/ProfileIdentity.kt` som
`workspaceKey()`; data-lagret får då inte bero på UI-paketet, så en egen `connectionFingerprint` i
`data/` är renare). Det rör cacheformatet i minnet — tillåtet men bör få egen fas med test.

### E2 – M3U bygger fortfarande en `xmltv.php`-adress

**Finns kvar i koden, men är oåtkomligt i produktionen.** Båda skalen routar M3U-profiler till
`Browse`, inte till biblioteket:

- `NorthStreamApp.kt:71-79`: `Screen.Library(source)` endast om `source.type == XTREAM` **och** inte
  en asset-källa; annars `Screen.Browse(source)` med `playlistRepository`.
- `NorthStreamMobileApp.kt:68-73`: exakt samma grind.
- `AppContainer.kt:65`: `contentRepository()` returnerar alltid Xtream-repositoryt (inpackat i
  `CachedContentRepository`), så `guide`/`epg` för en M3U-källa skulle bygga
  `…/xmltv.php?username=&password=` (`XtreamUrls.kt:77-82`) — men den vägen anropas aldrig, eftersom
  biblioteket inte öppnas för M3U.

**Bedömning:** ingen åtgärd behövs före release. Det som finns kvar är en död möjlighet i
`ContentRepository.guide`s standardvärde (`guide_unavailable_for_profile`), som aldrig kan nås
eftersom delegaten alltid är Xtream-repositoryt. Rekommendation: antingen ta bort standardvärdet
(tydligare kontrakt) eller, om M3U någon gång ska in i biblioteket, routa `contentRepository` per
källtyp i samma fas. Dokumentera hellre begränsningen i release-noterna: "M3U-profiler visar sin
spellista i Browse-läget; de har ingen TV-guide."

## 11. Prioritering och föreslagen ordning

| Prio | Fynd | Motivering |
| --- | --- | --- |
| **Måste före slutrelease** | 2, 3 | TV:ns primärflöde, fjärrkontrollsfel som tittaren inte kan förutse, båda en till tre rader plus ett test var |
| **Bör (låg risk)** | 1, 5, 6 | 1 ger en död profil; 5 är kosmetisk men syns i tre listor; 6 är en latent dataförlustfälla som kostar tre rader |
| **Kan lämnas till senare** | 7, 8 | Båda kräver mätning (starttid respektive minne) och rör skal/paneler; ingen känd användarpåverkan i dag |
| **Ingen åtgärd** | 4, E2 | 4 är redan åtgärdat och testat; E2 är oåtkomligt |
| **Separat förbättring** | E1 | Kräver ny cachenyckel och eget test; risken är i dag begränsad av 10.5 |

**Föreslagen ordning**

1. **Fas 10.7 – fjärrkontrollens kanaltangenter (2 + 3).** Samma tema (tangenthantering), två filer
   (`LivePane`, `PlayerScreen`, plus en valfri parameter i `TvTextField`), fyra tester. Störst
   användarnytta per rad.
2. **Fas 10.8 – källformulär och lagringskontrakt (1 + 6).** Delad URL-regel för M3U, `save`-kontraktet
   för `null`/`""`, tester i `SourceStoreTest` och en ny `M3uUrlValidator`-test.
3. **Fas 10.9 – kanallogotypens felläge (5).** Liten, kan slås ihop med 10.8 om man vill hålla nere
   antalet faser.
4. **Fas 10.10 – mät och städa (7 + 8).** Mät starttid och minne först, därefter
   `SeriesViewModelHost` och bakgrundsläsning av profiler. Här finns den enda mätbara
   förbättringen, så den bör ha en före/efter-mätning.
5. **Senare version – E1** (guidecachenyckel) som egen liten fas om man vill.

## 12. Konkreta regressionstester per fynd

| # | Test (föreslaget namn) | Assertion |
| --- | --- | --- |
| 1 | `M3uUrlValidatorTest.an address without a scheme is rejected` | `"hej"`, `"192.168.1.10/list.m3u"`, `"ftp://x/y.m3u"` ⇒ felmeddelande; `"http://…"`, `"https://…"` ⇒ ok |
| 1 | `an invalid m3u address cannot be saved` (Compose, `SourcesScreenInteractionTest`) | skriv `hej`, tryck Spara ⇒ ingen profil sparad, feltext synlig |
| 1 | `a valid m3u address is still saved` | befintligt test ska förbli grönt |
| 2 | `PageUp in the live search field does not zap` | fältet fokuserat + PageUp ⇒ `onPlay` inte anropad, `live:…`-val oförändrat |
| 2 | `ChannelUp in the live search field still zaps` | fältet fokuserat + ChannelUp ⇒ nästa kanal spelas |
| 2 | `PageUp zaps when the field is not focused` | regression för det som fungerar i dag |
| 3 | `channel keys do not zap while the track panel is open` | panelen öppen + ChannelUp/PageDown ⇒ samma kanal, panelen kvar |
| 3 | `channel keys zap again once the panel is closed` | stäng panelen + ChannelUp ⇒ nästa kanal |
| 4 | (finns) `unreadable passwords degrade to a clear missing password` | oförändrat; komplettera eventuellt med att `error_missing_password` visas i bibliotekets felvy |
| 5 | `a failing logo url still shows the channel initial` | trasig URL ⇒ initialen syns (kräver fejkad `ImageLoader` eller test av den utbrutna reserv-composablen) |
| 5 | `a missing logo url shows the channel initial` | befintligt beteende, låses så det inte regredierar |
| 6 | `saving without a password keeps the stored one` | spara med lösenord, spara igen med `password = null` ⇒ `load()` ger samma lösenord |
| 6 | `an empty password clears it` (om "rensa" ska finnas kvar) | `password = ""` ⇒ `load()` ger `null` |
| 7 | `the profile list is read off the main thread` | läsningen sker i en `LaunchedEffect`, aldrig under första kompositionen; källvyn visar listan när den är klar |
| 8 | `leaving a series releases its view model` | öppna A, lämna, öppna A ⇒ nytt `seriesDetail`-anrop (städning skedde) |
| 8 | `a series keeps its state while it is shown` | öppna A, öppna B, tillbaka till A ⇒ inget nytt anrop för A medan B städats |
| E1 | `a guide from another address is not reused` | samma `source.id`, annan anslutning ⇒ ny begäran |

## 13. Begränsningar

- Allt är kodverifierat läsande. Ingen enhetsreproduktion av 2, 3 eller 5 (kräver fjärrkontrollens
  PageUp respektive en död logotyp-URL); ingen APK byggdes i denna fas.
- Ingen mätning av starttid (7) eller minnesförbrukning per öppnad serie (8) — båda bör mätas innan
  de implementeras, annars är "förbättring" en gissning.
- Fynd 4 konstateras åtgärdat genom kod, befintlig test och de tre användarmeddelandena; jag har inte
  framkallat en nollställd keystore på en enhet.
- Båda skalen delar `SourcesScreen`, så fynd 1 gäller TV och mobil samtidigt och behöver bara testas
  en gång, gärna plus ett varv i enkolumnsläget.
