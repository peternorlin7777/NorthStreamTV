# Fas 12.5 – Inventering: automatisk start med en profil

**Typ:** ren inventering. Ingen produktionskod, ingen testkod, ingen APK, inga versionsnummer, ingen
commit och ingen push. Endast den här filen har tillkommit. Profilhanteringen är oförändrad.

**Utförd:** 8 dec. 2026.

**Frågan:** hur hanterar NorthStream TV profiler vid appstart, och vad krävs för att appen ska öppna
den enda profilen direkt – utan att profilväljaren visas – medan två eller fler profiler, noll
profiler, tillägg och borttagning fungerar precis som i dag?

**Svar i en rad:** appen har **ingen profilväljare som separat skärm**. Startskärmen `SourcesScreen`
*är* både välkomstflödet, profillistan och formulären för att lägga till profiler, och den visas alltid
eftersom båda shellen startar på `Screen.Sources`. Profilantalet läses **synkront** vid första
kompositionen, inget profilval sparas mellan starter, och en profil öppnas bara genom ett klick.
Den minimala ändringen är därför **ett startbeslut i vardera shellen** (plus en flagga från
`MainActivity` som skiljer en kall start från en recreation): finns exakt en profil öppnas den med
samma routing som ett klick använder. Någon ny väljare, ny skärm eller ny profilhantering behövs inte.

---

## 1. Metod och avgränsning

Läst igenom och spårat: `MainActivity`, `NorthStreamApplication`, `core/AppContainer`,
`data/local/SourceStore`, `ui/NorthStreamApp`, `ui/mobile/NorthStreamMobileApp`,
`ui/sources/SourcesScreen` (+ `SourcesLayout`, `XtreamLoginDialog`), `ui/library/LibraryScreen`,
`ui/mobile/MobileLibraryScreen`, `ui/library/SettingsPane`, `ui/mobile/MobileSettingsScreen`,
`ui/library/ProfileViewModelHost`/`ProfileIdentity`, `SideNav`, `DemoPlaylist`, samt de befintliga
testerna för startskärmen, profillivscykeln och recreation (`AppProfileRecreationTest`,
`ProfileLifecycleTest`, `ProfileViewModelHostTest`, `SourcesDeleteConfirmTest`,
`SourcesScreenInteractionTest`, `SourcesWelcome*`).

Ingen emulator, ingen enhet och ingen riktig panel har använts. Allt är läst ur koden; inga tester har
körts och inget har byggts.

---

## 2. Startflödet och beslutet setup / profilväljare / huvudvy

### 2.1 Kedjan

```
MainActivity.onCreate (MainActivity.kt:24)
  ├─ deviceForm() → TELEVISION?            (:29)
  └─ setContent (:48)
       ├─ TV:     NorthStreamApp(container)         (:58)
       └─ mobil:  NorthStreamMobileApp(container)   (:63)
                     ↓
             var sources = container.sourceStore.load()        (NorthStreamApp.kt:44 / mobil :42)
             var screen  = Screen.Sources                      (NorthStreamApp.kt:45 / mobil :43)
                     ↓
             SourcesScreen(...)                               (NorthStreamApp.kt:62-93)
```

Det finns **ingen splash**, ingen asynkron grind, ingen `NavHost` och ingen återställd navigering.
Båda shellen börjar alltid på `Sources`; en recreation börjar också där, eftersom navigeringen ligger i
`remember` (det finns ingen `rememberSaveable` i `app/src/main` – `grep` ger noll träffar).

### 2.2 Det finns inget separat "setup"-steg

`SourcesScreen` (`ui/sources/SourcesScreen.kt:94`) renderar *alltid* tre saker samtidigt:

| Del | Rad | Innehåll |
| --- | --- | --- |
| Välkomstkolumnen | `Welcome(...)` `:309`, knappar `btn_add_xtream` `:352`, `btn_add_m3u` `:364`, `btn_demo` `:378` | Ord-/varumärke, en rad copy, de tre vägarna in |
| Profillistan | `ProfileList(...)` `:386` | Sparade profiler som kort; tomt läge `sources_empty` `:429` ("No profiles yet. Add an Xtream account or open the demo channels…") |
| Dialoger | `XtreamLoginDialog` / `M3uSourceDialog` / `ConfirmDeleteDialog` `:302`, `:720` | Lägg till, redigera, bekräfta borttagning |

Med **noll profiler** är det alltså samma skärm som med profiler – bara listan är tom. Det finns ingen
särskild onboarding. **Setup, profilväljare och "lägg till profil" är en och samma vy.**

### 2.3 Beslutet till huvudvyn

Huvudvyn nås bara genom ett klick på ett profil-kort, via en enda routingregel:

```kotlin
// NorthStreamApp.kt:69-78 (och motsvarande i NorthStreamMobileApp.kt:66-75)
onOpenSource = { source ->
    screen = if (
        source.type == SourceType.XTREAM &&
        !source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)
    ) {
        Screen.Library(source)      // Xtream → biblioteket
    } else {
        Screen.Browse(source)       // M3U / demo → Browse
    }
}
```

`Screen`/`MobileScreen` är `private sealed interface` i respektive fil (`NorthStreamApp.kt:28-32`,
`NorthStreamMobileApp.kt:29-33`), och regeln är **duplicerad** i de två shellen. Den enda sparade "profilen" i minnet är `screen`-värdet.

---

## 3. Var profilantalet hämtas – och att det är synkront

| Fråga | Svar |
| --- | --- |
| Källa | `container.sourceStore.load()` (`SourceStore.kt:44-47`): SharedPreferences (`northstream_sources` / `sources_json`) → JSON → `toDomain()` med **Keystore-dekryptering av lösenordet per profil** |
| När | En gång per shell-komposition, i `remember { ... }` (`NorthStreamApp.kt:44`, mobil `:42`) |
| Asynkront? | **Nej.** Ingen `Flow`, ingen suspend, ingen laddningsflagga, ingen observer. Listan är ett vanligt `List<PlaylistSource>` i Compose-state |
| Ändringar | Shellen skriver tillbaka resultatet direkt: `sources = container.sourceStore.save(source)` (`:79-81`, `:129-132`) och `sources = container.sourceStore.delete(id)` (`:85-89`, `:127-131`) |
| Immun mot ras | `SourceStore` har en processvid lås (`STORE_LOCK`) eftersom save/delete är read-modify-write |

**Konsekvens för fasen:** antalet profiler är känt redan vid första bildrutan. Ett startbeslut kan
fattas **synkront i kompositionen** – ingen "tom lista som blinkar förbi", ingen väntan. Priset är den
Keystore-dekryptering som redan sker i dag (en per profil, på huvudtråden vid första kompositionen).

---

## 4. Hur valt profil-ID sparas och återställs

**Det gör det inte.** Det finns ingen persistens för "senast valda profil":

* ingen preferensnyckel för ett valt profil-ID (`grep` efter `lastProfile|selectedProfile|activeProfile`
  → 0 träffar i `app/src/main`),
* ingen `rememberSaveable` i `app/src/main` → navigeringen överlever varken recreation eller processdöd,
* `screen` är `remember { mutableStateOf(...) }` (`NorthStreamApp.kt:45`, mobil `:43`).

Det som *sparas* per profil är i stället data kopplade till profilens `id`: favoriter
(`FavoritesStore`), fortsätt-titta (`ContinueWatchingStore`), katalogcachen (`CatalogCache`, nycklad på
`id@url|user`-fingeravtryck) och kataloginställningar (`CatalogSettings`, globala).

**Konsekvens:** en "omstart med redan vald profil" kan i dag inte återuppta ett val – appen vet inte
vilken profil som användes. Med exakt en profil spelar det ingen roll (det finns bara en), och med två
eller fler ska listan visas som i dag (krav 2). Fasen behöver alltså **inte** införa någon
"senast vald"-lagring; det vore en större ändring och ingår inte i det minimala förslaget.

---

## 5. Profilbyte i befintlig app

| Plattform | Väg tillbaka till profillistan | Rad |
| --- | --- | --- |
| TV | Vänsterrailens rad **"‹ Switch profile"** (testtagg `btn_back`) → `onBack` | `ui/library/SideNav.kt:187-195`, kopplad i `LibraryScreen.kt:314` → `NorthStreamApp.kt:124` → `screen = Screen.Sources` |
| TV | Systemets BACK i biblioteket (när ingen detail-pane är öppen) | `LibraryScreen.kt:261` `BackHandler(enabled = !detailOpen, onBack = onBack)` |
| Mobil | Systemets BACK från HOME-fliken (`settingsOpen` → stäng, annan flik → HOME, annars `onBack()`) | `MobileLibraryScreen.kt:282-288` → `NorthStreamMobileApp.kt:119` |
| Mobil | Ingen synlig "byt profil"-kontroll i toppraden (den har bara tillbaka för settings/detail) | `MobileLibraryScreen.kt:332-377` |

Profilbytet är alltså **inte** en egen mekanism: det är samma startskärm som öppnas igen, och där väljer
(tillägg: lägger till) man vidare. Det är den vy krav 4 säger att man *inte* ska återinföra som
"profilväljare i enprofilsläge" – men den finns redan som den befintliga vägen tillbaka, och fasen ska
inte röra den.

---

## 6. Var profiler läggs till och tas bort i UI:t

### 6.1 Lägga till

Endast på startskärmen:

| Kontroll | Rad | Vad som händer |
| --- | --- | --- |
| `btn_add_xtream` | `SourcesScreen.kt:352` | `XtreamLoginDialog` → `onSave` → `onSaveSource` → shell `sourceStore.save(source)` → **ingen navigering**; kortet dyker upp i listan |
| `btn_add_m3u` | `:364` | `M3uSourceDialog` → samma väg |
| `btn_demo` | `:378` | Öppnar demodata direkt (ingen profil sparas) |

Det finns **ingen "lägg till profil" i Inställningar**. Det är den enda riktiga målkonflikten i
uppdraget (se risk R7).

### 6.2 Ta bort

Två ställen, med samma slutresultat:

| Ställe | Rad | Flöde |
| --- | --- | --- |
| Profilkortets papperskorg på startskärmen | `SourcesScreen.kt:494` (kortet), `:720` `ConfirmDeleteDialog`, `:136-144` `confirmDelete` | `onDeleteSource` → shell: `favoritesStore.clear`, `continueWatchingStore.clear`, `catalogCache.clear`, `sourceStore.delete` (`NorthStreamApp.kt:81-90`) |
| **Inställningar → Profil → "Ta bort profil"** | TV `SettingsPane.kt:116-119` (dialog `:315`), mobil `MobileSettingsScreen.kt:107-109` (dialog `:292`) | `onDeleteProfile` i `LibraryScreen.kt:632-636` / `MobileLibraryScreen.kt:425-429`: rensar favoriter + fortsätt-titta, sedan shellens `onProfileDeleted` (`NorthStreamApp.kt:133-140` / mobil `:126-131`): `catalogCache.clear`, `sourceStore.delete`, **`screen = Sources`** |

### 6.3 Redigera

Inställningar → "Redigera profil" (`SettingsPane.kt:111-114`, mobil `:96-101`) → `XtreamLoginDialog`
med `existing = source` (`LibraryScreen.kt:658-668`) → `onProfileSaved(updated)` → shellen sparar och
går till `Screen.Library(updated)` (ny `workspaceKey` → ny workspace). Den vägen är **bara för Xtream**;
M3U-profiler har ingen editor.

---

## 7. Vad en borttagning gör med session och lagrade data

| Sak | Effekt | Var |
| --- | --- | --- |
| Profilposten | Tas bort ur `SourceStore` | `SourceStore.delete` |
| Favoriter | `favoritesStore.clear(id)` | `LibraryScreen.kt:633`, mobil `:426`, shell `:85` |
| Fortsätt titta | `continueWatchingStore.clear(id)` | samma rader |
| Katalogcache | `catalogCache.clear(source)` (diskbunden, körs i `rememberCoroutineScope`) | `NorthStreamApp.kt:87-89`, mobil `:128-130` |
| Öppen workspace | `ProfileViewModelHost` lämnar kompositionen → `stores.leave(id)` rensar profilens `ViewModelStore` | `ProfileViewModelHost.kt:86-92` |
| Navigering | `screen = Sources` → profillistan (eller välkomstläget om listan nu är tom) | `NorthStreamApp.kt:139` |
| Spelarsession | **Påverkas inte** av borttagningen – men den går inte att utföra medan något spelas: spelaren är ett overlay ovanpå allt och Inställningar ligger under den | `NorthStreamApp.kt:146-178` |

Borttagning av **den aktiva** profilen lämnar alltså alltid profillistan – aldrig en halvöppen
workspace. Det är den egenskapen fasen måste bevara (krav 8).

---

## 8. Kan tillägg/borttagning ge felaktig automatisk navigering?

Ja, om auto-öppningen knyts till *listan* i stället för till *starten*. Tre konkreta fällor:

1. **BACK/"Switch profile" blir en återvändsgränd.** Om `Sources`-grenen öppnar den enda profilen så
   fort den renderas, studsar tittaren direkt tillbaka in i profilen. Då går det inte att lägga till en
   andra profil eller redigera den – krav 4 bryts.
2. **Borttagning 2 → 1 kastar in tittaren i den kvarvarande profilen.** `onProfileDeleted` sätter
   `screen = Sources`; en listdriven auto-öppning skulle direkt öppna den enda kvarvarande profilen.
   Det är exakt den "felaktiga automatiska navigeringen" som krav 8 varnar för.
3. **Recreation räknas som start.** Shellen komponeras från början vid en recreation
   (`AppProfileRecreationTest` dokumenterar att tittaren då hamnar på profillistan). En auto-öppning
   utan grind skulle i stället landa i biblioteket – beteendet skulle ändras och testet gå sönder.

Tillägg i sig är ofarligt: `onSaveSource` navigerar inte, så ett nytt kort dyker bara upp i listan.
Redigera är också ofarligt: `onProfileSaved` går till `Library(updated)` – det är ett medvetet val av
en profil som redan är öppen, inte en automatisk öppning.

**Slutsats:** auto-öppningen måste vara ett **engångsbeslut vid appstart**, inte en regel som gäller
närhelst listan visas.

---

## 9. TV mot mobil

| Aspekt | TV (`NorthStreamApp`) | Mobil (`NorthStreamMobileApp`) |
| --- | --- | --- |
| Startskärm | `SourcesScreen` (`:62-93`) | samma `SourcesScreen` (`:60-92`) |
| Shell-state | `Screen` (`:28-32`), `sources`/`screen`/`playback`/`playbackClosedToken` (`:44-47`) | `MobileScreen` (`:29-33`), samma fyra state (`:42-45`) |
| Routing vid klick | `:69-78` | `:66-75` (identisk regel, duplicerad) |
| Välkomstvy | två kolumner / en kolumn (`SourcesLayout`) | samma skärm, samma layoutval (fönsterbredd) |
| Startsektion i huvudvyn | **Favoriter** (`LibraryScreen.kt:95`) | **Home** (`MobileLibraryScreen.kt:146`) |
| Väg tillbaka till listan | rail-raden "‹ Switch profile" eller BACK | endast systemets BACK |
| Borttagning i Inställningar | `SettingsPane` | `MobileSettingsScreen` (samma kontrakt) |

Beteendet är alltså i praktiken identiskt, men **koden är duplicerad**: två `Screen`-typer, två
`onOpenSource`-regler och två `onProfileDeleted`-kedjor. En auto-öppning måste läggas i båda – eller
lyftas till en delad hjälpfunktion.

---

## 10. Minimalt implementeringsförslag

### 10.1 Princip

Ett och samma beslut, fattat en gång, med den **befintliga** routingregeln:

> Vid en **kall start** (aktiviteten skapas utan sparat tillstånd): finns exakt en profil, öppna den.
> Annars: `Screen.Sources`, precis som i dag.

Inget annat ändras. Ingen ny skärm, ingen ny väljare, ingen ny lagring, ingen ny sträng, ingen ändring i
`SourceStore`, `SourcesScreen`, `SettingsPane` eller `MobileSettingsScreen`.

### 10.2 Ändringen (tre filer, ~10 rader per shell + 2 rader i aktiviteten)

**`MainActivity.kt`** – skilj en kall start från en recreation och skicka med det:

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // A recreation (config change the activity does not handle itself, process-death restore) is
    // not a start: the viewer stays where the app puts them today - the profile list.
    val coldStart = savedInstanceState == null
    ...
    if (television) NorthStreamApp(container, autoOpenSingleProfile = coldStart)
    else NorthStreamMobileApp(container, autoOpenSingleProfile = coldStart)
```

**`NorthStreamApp.kt`** – ett startvärde i stället för ett fast `Screen.Sources`, och den befintliga
routingregeln lyfts ut så att klick och startbeslut aldrig kan glida isär:

```kotlin
@Composable
fun NorthStreamApp(container: AppContainer, autoOpenSingleProfile: Boolean = false) {
    var sources by remember { mutableStateOf(container.sourceStore.load()) }
    var screen by remember { mutableStateOf(initialScreen(sources, autoOpenSingleProfile)) }
    ...
    onOpenSource = { source -> screen = screenFor(source) },   // samma regel som förut
}

// filnivå, privata: bara den här skärmen har dessa typer
private fun screenFor(source: PlaylistSource): Screen =
    if (source.type == SourceType.XTREAM &&
        !source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)
    ) Screen.Library(source) else Screen.Browse(source)

/**
 * Where the app starts: one saved profile opens straight away, anything else starts on the list.
 * Decided once, on a cold start - never when the list is merely shown again (back, "switch
 * profile", a deleted profile), which would make the list unreachable.
 */
private fun initialScreen(sources: List<PlaylistSource>, autoOpen: Boolean): Screen {
    val only = sources.singleOrNull() ?: return Screen.Sources
    return if (autoOpen) screenFor(only) else Screen.Sources
}
```

`NorthStreamMobileApp.kt` får exakt samma två funktioner mot `MobileScreen`
(`Screen.Library` → `MobileScreen.Library`, `Screen.Browse` → `MobileScreen.Browse`).

### 10.3 Varför just så

* **Standardvärdet `false`** gör att varje befintlig anropare (alla tester som komponerar shellen, t.ex.
  `AppProfileRecreationTest`, `NavigationInteractionTest`) beter sig precis som förut; bara
  `MainActivity` slår på beteendet, och bara vid en kall start.
* **Beslutet ligger i shellen, inte i `SourcesScreen`.** `SourcesScreen` vet inte vad ett klick leder
  till (den bara kallar `onOpenSource`), och en effekt där skulle slå till varje gång listan visas
  (fällorna i avsnitt 8).
* **Samma routingregel** används av startbeslutet och av klicket → en enprofilinstallation med en
  M3U-/demoprofil hamnar i `Browse`, precis som om tittaren hade klickat på kortet.
* **`savedInstanceState == null`** är den enda tillgängliga signalen för "kall start" utan ny
  lagring. Alternativet – en engångs-spärr i `AppContainer` (`var startHandled`) – ger samma
  beteende per process men lägger tillstånd i DI-containern; det är reservvalet om granskningen hellre
  vill ha "en gång per process" än "en gång per aktivitetsskapelse".

### 10.4 Vad som *inte* ingår (och varför)

* **"Lägg till profil" i Inställningar.** Krävs av krav 4 om man läser det bokstavligt, men det är inte
  en rad: `XtreamLoginDialog` kopplas i dag till `onProfileSaved`, som betyder "den öppna profilen
  redigerades" och navigerar till `Library(updated)` (`LibraryScreen.kt:658-668`). En "lägg till" där
  behöver en egen callback som *inte* navigerar, plus en ny sektion/knapp i två settings-vyer och nya
  strängar. Den befintliga vägen (railens "Switch profile" respektive systemets BACK → startskärmen →
  `btn_add_xtream`) finns kvar orörd och uppfyller "via Inställningar, inte via en ny väljare" i den
  meningen att ingen ny väljare införs. **Rekommendation:** lämna som det är i den här fasen och
  besluta separat om en settings-knapp önskas.
* **"Senast valda profil"** (auto-öppna vald profil när det finns flera) – inget sådant sparas i dag och
  krav 2 säger att väljaren ska fortsätta fungera oförändrat.

---

## 11. Berörda filer

| Fil | Ändring | Omfattning |
| --- | --- | --- |
| `app/src/main/java/com/northstream/tv/MainActivity.kt` | `val coldStart = savedInstanceState == null` + skicka flaggan till båda shellen | +3/−2 |
| `app/src/main/java/com/northstream/tv/ui/NorthStreamApp.kt` | parameter med standardvärde `false`, `initialScreen(...)` i `remember`, `screenFor(...)` som filfunktion, `onOpenSource` använder den | ~+14/−7 |
| `app/src/main/java/com/northstream/tv/ui/mobile/NorthStreamMobileApp.kt` | samma, mot `MobileScreen` | ~+14/−7 |
| `app/src/test/java/com/northstream/tv/ui/SingleProfileStartTest.kt` | **ny** testfil (avsnitt 12) | ~250 rader |

Orörda: `SourcesScreen`, `SettingsPane`, `MobileSettingsScreen`, `SourceStore`, `AppContainer`,
`ProfileViewModelHost`, `LibraryScreen`, `MobileLibraryScreen`, resurser, manifest.
Ingen ny sträng, ingen ny testarkitektur (harnesket kopieras från `AppProfileRecreationTest`).

---

## 12. Testplan

### 12.1 Nivåer

* **Shellnivå (huvuddelen).** Samma harnesk som `AppProfileRecreationTest`: riktig `AppContainer(context,
  fakeCipher)`, `SourceStore` seedad med 0/1/2 profiler, `ActivityScenario<ComponentActivity>` och
  `NorthStreamApp(container, autoOpenSingleProfile = …)`. Flaggan skickas **explicit** i testet, så
  testet mäter beslutet och inte `savedInstanceState`-plumbningen (den är tre rader i `MainActivity`).
* **Mobilnivå.** Samma tester mot `NorthStreamMobileApp` med `qualifiers = "sv-w411dp-h891dp"`.
* **Butiksnivå.** Borttagning verifieras i `SourceStore`, `FavoritesStore`, `ContinueWatchingStore` och
  `CatalogCache` (mönstret finns i `SourcesDeleteConfirmTest` och `ProfileLifecycleTest`).

### 12.2 Scenarier

| # | Scenario | Test | Förväntat |
| --- | --- | --- | --- |
| 1 | **Noll profiler** | `an empty install starts on the welcome screen` | `btn_add_xtream`, `btn_add_m3u`, `sources_empty` finns; ingen `rail_*`/`tab_*`; ingen profil öppnas |
| 2 | **Exakt en Xtream-profil** | `one xtream profile opens straight into the library` | Biblioteket komponeras (rail/flikar finns), `source_<id>`-kortet finns **inte**; `ProfileViewModelStores.openId()` == profilens `workspaceKey()` |
| 3 | **Exakt en M3U-/demoprofil** | `one m3u profile opens the demo browser` | `BrowseScreen` komponeras, inte biblioteket – samma resultat som ett klick på kortet |
| 4 | **Två eller fler profiler** | `two profiles still start on the profile list` | Båda korten finns, ingen workspace öppen (`openId()` null) |
| 5 | **Första starten efter installation** | `the first start after installation shows the setup` | Identiskt med 1, men med helt tom `SourceStore`/`FavoritesStore`/`ContinueWatchingStore` (ingen smitta från andra tester) |
| 6 | **Omstart med redan vald profil** | `a restart opens the profile again when it is the only one` | Med en profil: öppnas igen. Med två profiler: listan (ingen "senast vald"-logik finns) |
| 7 | **Tillägg av en andra profil** | `adding a second profile leaves the viewer on the list` | En profil auto-öppnas → `btn_back`/systemets BACK → listan stannar kvar (ingen studs tillbaka in) → lägg till via `btn_add_xtream` → två kort, fortfarande på listan; ny kall start → listan |
| 8 | **Borttagning så att bara en återstår** | `deleting one of two profiles lands on the list, not inside the remaining one` | Efter `btn_delete_profile` → `btn_confirm_delete`: listan med ett kort, ingen workspace; nästa kalla start → den öppnas |
| 9 | **Borttagning av aktiv profil** | `deleting the only profile returns to the welcome screen and clears its data` | `sources_empty` + välkomstknappar; `SourceStore` tom, favoriter/fortsätt-titta/katalogcache rensade för id:t; `ProfileViewModelStores.openId()` null |
| 10 | **Recreation är inte en start** | `a recreation with one profile still shows the profile list` | `scenario.recreate()` → `btn_add_xtream` finns; dokumenterar grinden och håller `AppProfileRecreationTest` grönt |
| 11 | **TV och mobil** | 2, 4, 7 och 8 körs både mot `NorthStreamApp` (`sv-w1280dp-h720dp`) och `NorthStreamMobileApp` (`sv-w411dp-h891dp`) | Samma resultat; på mobilen används systemets BACK i stället för rail-raden |

### 12.3 Vad som ska förbli grönt (oförändrat)

`AppProfileRecreationTest` (recreation → profillistan), `ProfileLifecycleTest`,
`ProfileViewModelHostTest`, `ProfileActivityRecreationTest`, `SourcesDeleteConfirmTest`,
`SourcesScreenInteractionTest`, `SourcesWelcomeDpadTest`, `SourcesWelcomeScrollTest`,
`SourcesLayoutTest`, `NavigationInteractionTest` (demo-knappen), `ProfileEditWorkspaceTest` – alla
komponerar antingen `SourcesScreen` direkt eller shellen med standardflaggan `false`.

### 12.4 Testbegränsning (ärlig)

`MainActivity`s egen rad (`savedInstanceState == null`) testas inte av shell-testerna. Ett test som
startar den riktiga `MainActivity` kräver `NorthStreamApplication`s riktiga `AppContainer` med
`KeystoreCredentialCipher`; det är möjligt i Robolectric men gör testet beroende av Keystore i stället
för av beslutet. Rekommendation: verifiera den raden manuellt på enhet/emulator (avsnitt 14).

---

## 13. Risker

| # | Risk | Allvarlighet | Åtgärd i förslaget |
| --- | --- | --- | --- |
| R1 | Auto-öppning knyts till listan i stället för till starten → "Switch profile"/BACK studsar tillbaka in i profilen, och borttagning 2 → 1 kastar in tittaren i den kvarvarande profilen | **Hög** | Beslutet fattas en gång, vid kall start (`initialScreen`, `remember`) – inte i en effekt på `sources` |
| R2 | Recreation räknas som start → tittaren hamnar i biblioteket i stället för på listan; `AppProfileRecreationTest` går sönder | **Hög** om grinden glöms | `savedInstanceState == null` som grind; test 10 låser beteendet |
| R3 | En M3U-/demoprofil ensam öppnas i biblioteket (fel skärm) | Medel | Samma `screenFor(...)` som klicket använder; test 3 |
| R4 | En profil vars lösenord inte kan dekrypteras auto-öppnas rakt in i felpaneler (i dag ser tittaren kortet och kan redigera det) | Medel/låg | Ingen grind i den minimala ändringen. Valfri rad: `only.password != null` för Xtream – men det ändrar vilka profiler som öppnas och bör beslutas separat. BACK/"Switch profile" finns kvar, så det är återställbart |
| R5 | Standardvärdet `false` på shell-parametern → en framtida anropare som glömmer flaggan får ingen auto-öppning | Låg | Bara `MainActivity` anropar shellen i produktion; test 2/3 skickar flaggan explicit |
| R6 | Regeln dupliceras i TV- och mobil-shellet och kan glida isär | Låg | En liten privat funktion per shell, som dessutom används av klicket; ett delat `StartDestination`-objekt är möjligt men kräver en ny fil |
| R7 | Krav 4 ("lägg till via Inställningar") uppfylls inte – tillägg sker fortfarande på startskärmen | **Medel** (kravtolkning) | Medvetet utanför den minimala ändringen; kräver egen callback + ny knapp i två vyer + strängar (avsnitt 10.4). Kräver granskarens beslut |
| R8 | Keystore-dekryptering på huvudtråden vid start när profilen auto-öppnas | Låg | Sker redan i dag i `sourceStore.load()`; antalet profiler är ett, så kostnaden är oförändrad |

---

## 14. Kvarstående osäkerheter

1. **Ingen enhet/emulator.** Att en TV faktiskt startar i biblioteket (Favoriter) och en mobil i Home
   utan att listan blinkar förbi är inte sett; det är läst ur kompositionen och den synkrona
   `sourceStore.load()`.
2. **`savedInstanceState` på riktig TV-box.** Att en recreation (t.ex. språkbyte eller teckenstorlek)
   verkligen ger icke-null `savedInstanceState` är standardbeteende men inte mätt här; fallback är
   engångsspärren i `AppContainer` (avsnitt 10.3).
3. **Starttid.** En auto-öppnad Xtream-profil börjar ladda kataloger direkt i stället för efter ett
   klick. Att det inte ger en långsammare upplevd start på en billig box är inte mätt (katalogerna
   läses från cachen, men `LibraryViewModel` startar nu utan att tittaren bad om det).
4. **M3U-profil utan editor.** En ensam M3U-profil som auto-öppnas i Browse kan bara tas bort via
   startskärmens kort eller Inställningar – oförändrat, men vägen dit går nu via "Switch
   profile"/BACK i stället för att listan visades först.
5. **Flerprofilsläget** antas vara helt oförändrat (ingen auto-öppning alls när `sources.size != 1`).

---

## 15. Bekräftelse

Ingen produktionskod och ingen testkod är ändrad, ingen APK är byggd, inga versionnummer,
`applicationId` eller signeringsinställningar är rörda och ingenting är committat eller pushat.
Profilhanteringen (tillägg, val, borttagning, redigering) är orörd. Endast den här filen har
tillkommit. Fasen stannar här och inväntar granskning.
