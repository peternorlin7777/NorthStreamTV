# Fas 10.0 – inventering: profilredigering och inaktuell anslutning

Undersökning. Inga filer under `app/` ändrade, inga tester ändrade, ingen APK byggd, inga
datamodeller eller lagringsformat rörda, inga commits eller pushar. Fas 9.9-versionen är orörd
(HEAD `2914281`, APK `e67fb059…`, 18 145 303 B).

## 1. Nuläge

| Kontroll | Resultat |
| --- | --- |
| HEAD | `2914281`, inget staging-innehåll, inga commits/pushar |
| Arbetsträd | 106 poster under `app/`, samtliga från tidigare faser; inget nytt i denna fas |
| APK | `e67fb0590b3224a435cf1d372dd122efb04b89f8c2a82d75183d615d6d0e67e5`, versionCode 5 / 2.0.0 |
| Tester | 85 klasser / 614 tester |
| Nya artefakter | `artifacts/qa/fas100/testrun-1-flake.log`, `testrun-2-green.log` |

**Testresultat i denna fas:**

- Körning 1 (`--no-build-cache`, resultaten raderade): **614 tester, 1 fel** –
  `MobileFocusRestoreTest > search hit takes focus back when the movie detail closes` föll på en
  fokusassertion (noden fanns inte kvar). Klassens övriga tester passerade.
- Klassens ensam körd tre gånger: **3/3 gröna**.
- Körning 2 (samma kommando, `--no-build-cache`, resultaten raderade): **85 klasser, 614 tester,
  0 fel**, 2m44s.

Slutsats: felet är **instabilt** och uppträder under last i helsviten, inte isolerat. Se fynd F5 nedan.
Inget samband med 9.9-ändringen har kunnat påvisas (körningen i 9.9 var grön två gånger med samma kod).

## 2. Flödeskartläggning

| Steg | Kod |
| --- | --- |
| Redigeringsknapp (TV) | `LibraryScreen.kt:628` `onEditProfile = { editingProfile = true }` i `SettingsPane` |
| Redigeringsknapp (telefon) | `MobileLibraryScreen.kt:608` → samma `XtreamLoginDialog` |
| Formulär | `XtreamLoginDialog.kt:130` `id = existing?.id ?: UUID…`; fält ur `existing` förifyllda; `Spara` gör **endast** fältvalidering (`XtreamLoginValidator.validate`), ingen anslutningstest – en ändrad server sparas oavsett om den svarar |
| Sparning | `NorthStreamApp.kt:130-133` / `NorthStreamMobileApp.kt:120-123`: `sourceStore.save(updated)` + `screen = Screen.Library(updated)` (samma `id`) |
| Lagring | `SourceStore.save` (`SourceStore.kt:31-49`): `filterNot { it.id == source.id } + ny rad`, chiffer skrivs om, `id` oförändrat |
| Aktiv profil / navigering | `ProfileViewModelHost(current.source.id)` (`NorthStreamApp.kt:113`, mobil `:111`) |
| ViewModelStore | `ProfileViewModelHost.kt:101` `remember(sourceId) { stores.ownerFor(sourceId) }`; `ownerFor` (`:123-130`) returnerar **samma** ägare när id är oförändrat |
| ViewModel-nyckel | `LibraryScreen.kt:80-83` `viewModel(key = "library_${source.id}", factory = remember(source.id, repository) { LibraryViewModelFactory(source, repository) })`; mobil `MobileLibraryScreen.kt:134-135` identiskt |
| Katalogdata | `LibraryViewModel(source, repository)` (`:44-46`) anropar `repository.live/movies/series/account/guide/epg(**source**)` (`:175-225`) med den **fångade** källan |
| Engångsladdning | `LibraryViewModel.kt:86-105`: `liveStarted`/`moviesStarted`/`seriesStarted` gör att sektionerna bara laddas en gång per ViewModel; `refreshCatalogs` (`:132-146`) använder samma fångade `source` |
| Cache | `CatalogCache`: katalog per profil-**id**-katalog (`directory(source)`, `:312-313`), men varje fil bär ett `fingerprint = url|sha256(username)` (`:329-330`) som **verifieras vid läsning** (`:84`, `:224`); `clear` tar bort hela id-katalogen (`:306-310`) |
| Stream-URL:er | kanalrader lagrar leverantörens id; URL:en byggs vid läsning ur den källa som skickas in (`decodeChannel(source, …)` → `liveStreamUrl(source, providerId)`) |
| Favoriter / tittarhistorik | `FavoritesStore` och `ContinueWatchingStore` nycklas på `source.id` (bevaras med flit) |

## 3. Bevis eller avfärdande

**Slutsats: buggen är bekräftad.** En redigering med oförändrat `id` lämnar kvar den gamla
anslutningen i arbetsytan. Mekanismen är deterministisk och följer av två saker:

1. `viewModel(key = "library_${source.id}", …)` returnerar den **befintliga** instansen när nyckeln
   redan finns i store:n – fabriken (som bär den nya `source`) används då inte alls. Samma sak för
   `ProfileViewModelHost(sourceId = current.source.id)`: `ownerFor` ser samma id och behåller ägaren.
2. `LibraryViewModel` fångar `source` i konstruktorn och laddar varje sektion **en gång**.

Efter `Spara` får alltså `LibraryScreen`/`MobileLibraryScreen` den nya `source` som *parameter*
(inställningspanelen visar nya URL:en och namnet), medan all data kommer från den gamla.

| Data | Lämnas kvar med gammal konfiguration? | Kommentar |
| --- | --- | --- |
| Gammal bas-URL | **Ja** | `repository.live/movies/series/account/guide/epg(source)` använder den fångade källan; `refreshCatalogs` likaså |
| Gamla användaruppgifter | **Ja** | samma väg; ett lösenordsbyte ger 401 på alla anrop, medan UI:t visar det nya kontot i inställningarna |
| Gamla kanaler/kataloger | **Ja** (i minnet) | sektionerna laddas aldrig om; `liveStarted` etc. är redan `true` |
| Gammal EPG | **Ja** | `guide`/`epg` laddas via `LibraryViewModel` med samma källa; `epg`-cachen lever också i ViewModelStore:n |
| Gamla favoriter/tittarhistorik | **Ja, avsiktligt** | nycklas på `source.id` – ska bevaras |
| Pågående nätverksanrop | **Ja, de fullbordas** mot den gamla konfigurationen och skriver in i den ViewModel som fortfarande visas | inget korrupt tillstånd, men data från den gamla anslutningen fortsätter att fyllas på |
| Katalogcache på disk | **Nej** (korrekt) | cachead fil bär `url|sha256(username)`; en *ny* ViewModel skulle avvisa den gamla kopian och ladda ner på nytt. Men eftersom den gamla ViewModel:n aldrig byts ut sker ingen ny hämtning |

**Xtream:** bekräftat – enda vägen till redigering, och den bär hela felet.
**M3U:** ingen redigeringsväg finns i UI:t (`M3uSourceDialog` saknar `existing`, `BrowseScreen` har
ingen inställningspanel), så buggen kan inte uppstå där i dag. När M3U-redigering byggs (fas 9.8 A2)
måste samma nyckelprincip gälla.

**Vad som händer när profilen lämnas:** `ProfileViewModelHost` rensar store:n när profilen lämnas
(`:130-135`), så att gå ut och in igen ger en ny ViewModel med den nya källan – därför är buggen
"försvinner efter omstart/omöppning", vilket gör den lätt att missa.

## 4. Risker

| ID | Risk | Belägg | Allvar |
| --- | --- | --- | --- |
| R1 | **Stale ViewModel efter redigering** (huvudfyndet) | se ovan | hög |
| R2 | **Dubbelriktad inkonsekvens i inställningarna:** panelen visar nya URL:en/kontouppgifterna, Konto-blocket visar det gamla kontot | `SettingsPane(source = source)` vs `viewModel.account` | hög (användaren tror att bytet lyckades) |
| R3 | **"Hämta nu" laddar från gamla värden** | `refreshCatalogs` använder fångad `source` | hög |
| R4 | **Favoriter pekar på gamla kanal-id** efter serverbyte; de försvinner ur listorna men ligger kvar i lagringen | `FavoritesStore` per id; `HomePane` filtrerar bort olösta | låg–medel |
| R5 | **Ingen cache-städning vid serverbyte** – den gamla cachead är i praktiken oanvänd men skrivs över först när en ny ViewModel läser den | `CatalogCache.read` avvisar på fingerprint | låg |
| R6 | **Race vid byte mitt i en laddning:** idag skrivs det gamla svaret in i den synliga ViewModel:n. Med en nyckeländring (föreslagen åtgärd) rensas den gamla store:n → `viewModelScope` avbryts, och det gamla svaret kan inte längre landa. Det är en förbättring, men måste bevisas med test | `ViewModelStore.clear()` → `onCleared` | medel |
| R7 | **Profilbyte mitt i laddning** är redan säkert: `ownerFor` rensar föregående store när id:t skiljer | `ProfileViewModelHost.kt:126` | – (avfärdad) |
| R8 | **Andra profiler påverkas inte**: en store i taget, cache per id | `ProfileViewModelStores` | – (avfärdad) |
| R9 | **Instabil test** `MobileFocusRestoreTest."search hit takes focus back when the movie detail closes"` under last | se avsnitt 1 | medel (testhygien) |

## 5. Tester

**Befintlig täckning:** ingen. Alla tester som renderar `LibraryScreen`/`MobileLibraryScreen` skickar
`onProfileSaved = {}` (`LibraryScreenTest`, `LiveTelevisionTest`, `LiveRemoteTest`, `SeriesFlowTest`,
`UnifiedSearchTest`, `GuideGridTest`, `LibraryFlowLifecycleTest`, `PerformanceBaselineTest` m.fl.), och
ingen test sparar en redigerad profil eller matar in en ändrad `source` i en redan öppnad arbetsyta.
`XtreamLoginDialogTest` täcker formuläret och valideringen, men inte vad som händer efter `Spara`.

**Beteendetester som krävs** (namn och assertion):

1. `an edited Xtream profile uses the new server` – rendera arbetsytan med profil A, spara en kopia med
   samma `id` men ny `url` via `onProfileSaved`, asserta att repositoryt anropas med den nya URL:en
   (fejk-repository som spelar in källan) och att Konto-blocket laddas om.
2. `an edited M3U profile uses the new url` – samma för M3U när redigering finns; tills dess att
   nyckeln bevisas via en direkt källa-ändring i composition.
3. `an old load cannot write over the new configuration` – låt första laddningen hänga, spara den nya
   källan, släpp den gamla laddningen, asserta att arbetsytan visar den nya källans data (och att den
   gamla coroutinen avbröts).
4. `editing one profile leaves the other profile untouched` – två profiler, redigera A, asserta att B:s
   källor och data är oförändrade.
5. `favorites and watch history survive an edit` – favorit + fortsätt-titta för id:t finns kvar efter
   sparningen (och efter den nya ViewModel:n skapats).
6. `the edited profile opens without a restart` – efter sparning ska arbetsytan visa den nya
   anslutningen direkt, utan att lämna och öppna profilen igen.

## 6. Rekommendation

**Minsta säkra implementation:** låt arbetsytans identitet bestå av profilens `id` **plus** en hash av
anslutningsuppgifterna, och använd samma sträng både för `ProfileViewModelHost` och för
`viewModel(key = …)`.

```kotlin
// ui/library/ProfileIdentity.kt (ny, liten fil)
internal fun PlaylistSource.workspaceKey(): String =
    "$id@" + sha256("${url.trim()}|${username.orEmpty().trim()}|${password.orEmpty()}")
```

- `ProfileViewModelHost(sourceId = current.source.workspaceKey())` och
  `viewModel(key = "library_${source.workspaceKey()}")` i både `LibraryScreen` och
  `MobileLibraryScreen`.
- `ProfileViewModelStores.ownerFor` rensar redan föregående store när nyckeln skiljer – den gamla
  ViewModel:n frigörs och dess coroutiner avbryts (R6), och den nya läser cachen med ny fingerprint
  (R5) eller laddar ner på nytt.
- **Oförändrat:** favoriter, tittarhistorik, katalogcache-format, `SourceStore`, datamodellen, alla
  `remember(source.id)`-tillstånd (sektion, filter, redigeringsflagga) och hela UX-flödet. Lösenordet
  får aldrig stå i klartext i nyckeln – därför hashen.
- **Alternativ som inte rekommenderas:** att tömma `CatalogCache` vid sparning (onödigt, fingerprint
  sköter det) eller att lägga in en `setSource()`-metod i `LibraryViewModel` (större yta, fler
  tillstånd att återställa, och de en-gångs-laddade sektionerna måste då återstartas manuellt).

**Regressionstester som krävs:** de sex i avsnitt 5, varav 1, 3 och 6 är de som faktiskt skulle fånga
buggen. Därtill bör `MobileFocusRestoreTest`-flaken (R9) åtgärdas eller isoleras i en egen fas.

## 7. Begränsningar

- Fyndet är **kodverifierat men inte reproducerat på enhet** i denna fas: det finns ingen Xtream-profil
  på emulatorerna, och en repro kräver att Xtream-formuläret fylls i och sedan redigeras via ADB.
  Manuell repro (för nästa fas): skapa en Xtream-profil mot mocken (server `http://10.0.2.2:8089`,
  valfria uppgifter), öppna den, gå till Inställningar → Redigera profil → ändra serveradressen till
  en död port (`http://10.0.2.2:8081`) → Spara. Buggen visar sig som att Konto-blocket **fortsätter
  visa det gamla kontot utan fel** och att katalogerna inte laddas om; lämnar man profilen och öppnar
  den igen slår felet igenom direkt.
- M3U-delen kan inte verifieras i UI eftersom redigering saknas; slutsatsen där är strukturell.
- Inga ändringar i `app/`, inga commits, ingen APK. Emulatorerna är orörda (1080×2400 @ 420 dpi,
  1920×1080 @ 320 dpi).
