# Fas 12.5 – automatisk enprofilstart och profilhantering i Inställningar

**Typ:** avgränsad produktionsändring + tester. Ingen APK, ingen release, ingen commit, ingen push.
`versionCode 6` / `versionName 2.1.0` / `applicationId com.northstream.tv`, signeringen och
credential-hanteringen är oförändrade.

**Utförd:** 8 dec. 2026.

**Resultat i rad:** vid en kall start öppnar appen den enda sparade profilen direkt – till samma
destination ett klick på kortet hade gett – medan noll profiler visar välkomstflödet och två eller
fler visar profillistan precis som förut. Inställningarna har fått "Lägg till Xtream-profil" och
"Lägg till M3U-profil" på både TV och mobil, som återanvänder startskärmens formulär och validering
och som lämnar tittaren kvar i Inställningar. 18 nya tester; riktade 18/18 gröna, hela sviten
**105 klasser / 818 tester / 0 fel / 0 errors / 0 skippade** (3m 43s).

---

## 1. Ändrade filer

| Fil | Diff | Ändring |
| --- | --- | --- |
| `MainActivity.kt` | 8/2 | `val coldStart = savedInstanceState == null` (en recreation är inte en start) och flaggan skickas till båda shellen |
| `ui/NorthStreamApp.kt` | 42/15 | `autoOpenSingleProfile` (standard `false`), `initialScreen(...)` i `remember`, `screenFor(...)` som filfunktion (klicket använder den nu också), borttagning av den gamla inline-routingen, id-baserat navigeringsbeslut i `onProfileSaved` |
| `ui/mobile/NorthStreamMobileApp.kt` | 38/15 | samma, mot `MobileScreen` |
| `ui/library/LibraryScreen.kt` | 6/0 | skickar `connectionTester` + `onAddProfile` till `SettingsPane`, KDoc för `onProfileSaved` |
| `ui/mobile/MobileLibraryScreen.kt` | 6/0 | samma mot `MobileSettingsScreen` |
| `ui/library/SettingsPane.kt` | 59/0 | två "lägg till"-knappar, bekräftelserad, `XtreamLoginDialog`/`M3uSourceDialog` som dialoger |
| `ui/mobile/MobileSettingsScreen.kt` | 65/0 | samma i mobilens kortstil |
| `ui/sources/SourcesScreen.kt` | 7/2 | `M3uSourceDialog` är `internal` i stället för `private` (formuläret återanvänds, inget flyttat) |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | 7/0 var | `settings_add_xtream`, `settings_add_m3u`, `settings_profile_added` |
| `src/test/java/.../ui/SingleProfileStartTest.kt` | **ny**, 327 rader | 13 tester för startbeslutet |
| `src/test/java/.../ui/SettingsAddProfileTest.kt` | **ny**, 219 rader | 5 tester för tillägg från Inställningar (TV + mobil, Xtream + M3U) |
| `docs/phase-12.5-report.md` | **ny** | den här rapporten |

`SourceStore`, `AppContainer`, `ProfileViewModelHost`, `ProfileIdentity`, `XtreamLoginDialog`,
`PlaylistSource` och manifestet är orörda. Inga orelaterade filer har ändrats (avsnitt 7).

---

## 2. A – automatisk profilstart

### 2.1 Beslutet, en gång

```kotlin
// MainActivity.onCreate
// A recreation (a configuration change the activity does not handle itself, or a restore after
// process death) is not a start: the shells keep their documented behaviour and compose the
// profile list again.
val coldStart = savedInstanceState == null
...
NorthStreamApp(container, autoOpenSingleProfile = coldStart)        // TV
NorthStreamMobileApp(container, autoOpenSingleProfile = coldStart)  // mobil
```

```kotlin
// NorthStreamApp.kt / NorthStreamMobileApp.kt
var sources by remember { mutableStateOf(container.sourceStore.load()) }
var screen by remember { mutableStateOf(initialScreen(sources, autoOpenSingleProfile)) }
```

```kotlin
/** The one routing rule: who opens the library and who opens the browser. */
private fun screenFor(source: PlaylistSource): Screen =
    if (source.type == SourceType.XTREAM && !source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)) {
        Screen.Library(source)
    } else {
        Screen.Browse(source)
    }

private fun initialScreen(sources: List<PlaylistSource>, autoOpenSingleProfile: Boolean): Screen {
    val only = sources.singleOrNull() ?: return Screen.Sources
    return if (autoOpenSingleProfile) screenFor(only) else Screen.Sources
}
```

`remember` utan nycklar utvärderar initialvärdet **en gång** när shellen komponeras. Det finns ingen
`LaunchedEffect` som reagerar på `sources`, så:

* **BACK / "Switch profile"** (`btn_back`) sätter `screen = Sources` och ingenting hoppar tillbaka –
  listan är en destination.
* **Borttagning** (`onProfileDeleted`) sätter `screen = Sources`; att en profil då återstår öppnar
  den inte.
* **Tillägg** rör bara `sources`-listan, aldrig `screen`.
* **Recreation** komponerar shellen igen med `coldStart = false` → listan, precis som
  `AppProfileRecreationTest` dokumenterar.

### 2.2 Routing-paritet

`screenFor` är den **befintliga** regeln, utbruten ur `onOpenSource`-lambdan så att startbeslutet och
klicket inte kan glida isär. En ensam M3U-/demoprofil öppnas därför i `Browse`, inte i biblioteket.
Standardvärdet `false` gör att varje annan anropare (alla tester som komponerar shellen) beter sig
exakt som före fasen.

---

## 3. B – profilhantering i Inställningar

### 3.1 Formulären återanvänds

`SettingsPane` (TV) och `MobileSettingsScreen` (mobil) har fått två knappar i det befintliga
profilkortet:

| Testtagg | Formulär | Validering |
| --- | --- | --- |
| `btn_add_profile_xtream` | `XtreamLoginDialog(existing = null)` (samma dialog som "Redigera profil" och startskärmen) | `XtreamLoginValidator` oförändrad; "Anslut" valfritt, "Spara" validerar fälten lokalt |
| `btn_add_profile_m3u` | `M3uSourceDialog` (nu `internal`, samma kod som startskärmen) | `M3uUrl.problem` + `M3uUrl.normalize` oförändrade |

Sparvägen är den befintliga: `onAddProfile` → `LibraryScreen`/`MobileLibraryScreen`
(`onAddProfile = onProfileSaved`) → shellen → `container.sourceStore.save(source)`, alltså samma
krypterade lagring som i dag. Efter sparningen stängs dialogen, en rad
(`settings_profile_added`, tagg `profile_added_note`) bekräftar, och **ingenting navigerar**.

### 3.2 Varför `onProfileSaved` och inte en ny callback

En ny parameter i `LibraryScreen`/`MobileLibraryScreen` hade krävt ändringar i ett tiotal
testanropare. I stället bär `onProfileSaved` nu båda fallen – redigering och tillägg – och shellen
skiljer dem på ett sätt som är exakt och lokalt:

```kotlin
onProfileSaved = { stored ->
    sources = container.sourceStore.save(stored)
    // An edit keeps the profile's id and reopens the workspace on the new connection. A profile
    // added in settings is new, so it is only stored.
    if (stored.id == current.source.id) screen = Screen.Library(stored)
},
```

En redigering behåller profilens id (`XtreamLoginValidator.toSource(id = existing?.id ?: UUID…)`), ett
tillägg får ett nytt UUID. Beteendet för redigering är alltså oförändrat (ny `workspaceKey` → ny
workspace), och ett tillägg lämnar tittaren kvar i Inställningar.

### 3.3 Borttagning

Oförändrad: `btn_delete_profile` → bekräftelsedialog → `onDeleteProfile` (favoriter +
fortsätt-titta rensas, shellen tar bort profilen, katalogcachen och sätter `screen = Sources`).
Ingen auto-öppning av en återstående profil – se avsnitt 2.1.

---

## 4. Krav för krav

| Krav | Hur | Test |
| --- | --- | --- |
| A: en profil vid kall start öppnar direkt | `initialScreen(sources, coldStart)` | 2, 3, 12 |
| A: två eller fler visar listan | `sources.singleOrNull()` | 4, 13 |
| A: noll visar välkomstflödet | `Screen.Sources` som förut | 1, 5 |
| A: samma `screenFor` som klicket | regeln utbruten och använd av båda | 3 (M3U → Browse) |
| A: beslutet en gång, ingen löpande effekt | `remember { mutableStateOf(initialScreen(...)) }`, ingen `LaunchedEffect` | 7, 9, 10 |
| A: BACK/Switch profile alltid tillbaka | `screen = Sources` rör inte beslutet | 9, 14 |
| A: tillägg/borttagning under sessionen auto-öppnar inte | `screen` sätts bara av klick, redigering och borttagning | 8, 10, 15 |
| A: recreation är inte en kall start | `savedInstanceState == null` | 7 |
| B: lägg till Xtream och M3U från Inställningar, TV + mobil | fyra knappar/dialoger, samma formulär | 15–18 |
| B: befintligt formulär och validering återanvänds | `XtreamLoginDialog`, `M3uSourceDialog`, `SourceStore.save` | 15–18 |
| B: borttagning finns kvar | `btn_delete_profile` oförändrad | 10, 11 |
| B: kvar i Inställningar efter tillägg | id-beslutet i `onProfileSaved` | 15–18 |
| B: ingen auto-öppning efter borttagning | se avsnitt 2.1 | 10, 11 |
| Tekniskt: ingen ny arkitektur, credentials oförändrade | inga nya stores, ingen ny persistens | – |

---

## 5. Tester

### 5.1 Nya tester

`SingleProfileStartTest` (13, TV + mobil) kör de riktiga shellen med en riktig `AppContainer` och en
fejkad `CredentialCipher`, och skickar `autoOpenSingleProfile` explicit – det är shellens beslut som
prövas.

| # | Test | Täcker |
| --- | --- | --- |
| 1 | `an empty install starts on the welcome screen` | noll profiler |
| 2 | `one xtream profile opens straight into the library` | en Xtream-profil (TV) |
| 3 | `one m3u profile opens the browser it would have been clicked into` | en M3U/demoprofil + routing-paritet |
| 4 | `two profiles start on the list and both cards are offered` | två eller fler |
| 5 | `the first start after installation shows the setup, never a profile` | första starten efter installation |
| 6 | `a cold restart opens the only profile again` | kall omstart med en profil |
| 7 | `a recreation is not a cold start and shows the profile list` | recreation |
| 8 | `back from the auto-opened profile shows the list and stays there` | BACK/Switch profile |
| 9 | `deleting the only profile returns to the welcome screen and its data is gone` | borttagning av aktiv/enda profil |
| 10 | `deleting one of two profiles lands on the list instead of the remaining one` | borttagning så att en återstår |
| 11 | `one profile opens straight into the phone library` | mobil, en profil |
| 12 | `two profiles keep the phone on the profile list` | mobil, två profiler |
| 13 | `system back from the auto-opened phone profile shows the list` | mobil, BACK |

`SettingsAddProfileTest` (5) går via Inställningarna i de riktiga shellen och skriver i fälten med
`performTextInput`, så dialogernas egen validering och den riktiga `SourceStore` används.

| # | Test | Täcker |
| --- | --- | --- |
| 14 | `settings offers both add forms on the television` | båda knapparna + orörd redigera/bortta |
| 15 | `adding an m3u profile from the television settings stays in settings` | M3U på TV; kvar i Inställningar, bekräftelse, 2 i lagret, tillbaka → 2 kort utan auto-öppning |
| 16 | `adding an xtream profile from the television settings does not open it` | Xtream på TV; kvar i Inställningar, typ/användarnamn i lagret |
| 17 | `adding an m3u profile from the phone settings stays in settings` | M3U på mobil |
| 18 | `adding an xtream profile from the phone settings does not open it` | Xtream på mobil |

### 5.2 Befintliga tester som ska vara gröna (urval)

`AppProfileRecreationTest` (recreation → profillistan med standardflaggan `false`),
`ProfileEditWorkspaceTest` (redigering av profil; `onProfileSaved`-kontraktet),
`NavigationInteractionTest`, `SourcesDeleteConfirmTest`, `SourcesScreenInteractionTest`,
`SourcesWelcome*`, `MobileLibraryScreenTest`, `MobileFocusRestoreTest`. Ingen befintlig testfil är
ändrad.

---

## 6. Testresultat

### 6.1 Riktade tester

```
~/gradle-lowmem.sh testDebugUnitTest \
  --tests "com.northstream.tv.ui.SingleProfileStartTest" \
  --tests "com.northstream.tv.ui.SettingsAddProfileTest" \
  --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 1m 3s`. Ur `app/build/test-results/testDebugUnitTest/TEST-*.xml`:

| Klass | Tester | Fel | Errors | Skipped |
| --- | --- | --- | --- | --- |
| `SingleProfileStartTest` | 13 | 0 | 0 | 0 |
| `SettingsAddProfileTest` | 5 | 0 | 0 | 0 |

### 6.2 Hela sviten

```
~/gradle-lowmem.sh testDebugUnitTest --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 3m 43s` (logg `artifacts/phase-12.5-test.log`), räknat ur `TEST-*.xml`:

| | Före fasen (12.4) | Efter fasen |
| --- | --- | --- |
| Klasser | 103 | **105** |
| Tester | 800 | **818** |
| Fel / errors / skipped | 0 / 0 / 0 | **0 / 0 / 0** |

`+2` klasser och `+18` tester är exakt de två nya filerna; inget test är borttaget.

---

## 7. Diffkontroll

Ändrade filer i fasen är de tio i avsnitt 1 plus de två nya testfilerna och den här rapporten.
`git diff --numstat` för fasens produktionsfiler står i tabellen ovan. Repositoryt innehåller sedan
tidigare ocommittade ändringar från fas 12.1–12.4 (`PlaybackState.kt`, `ExoPlaybackEngine.kt`,
`MediaCard.kt`, `CatalogPane.kt`, `FavoritesPane.kt`, `HomePane.kt`, `LivePane.kt`,
`MobileComponents.kt`, `PlayerScreen.kt`, `Tokens.kt`, `FakePlaybackPlayer.kt`,
`LibraryScreenTest.kt`, `PlayerSeekTest.kt`, `docs/phase-12.*`); **ingen av dem är rörd i den här
fasen**. Inga resurser utöver de tre nya strängarna, inget manifest, ingen `applicationId`, inget
versionsnummer och ingen signering.

---

## 8. Avvikelser från inventeringen

| Inventeringen föreslog | Vad som byggdes | Varför |
| --- | --- | --- |
| Ny parameter `onProfileAdded` i `LibraryScreen`/`MobileLibraryScreen` | `onProfileSaved` bär både redigering och tillägg; shellen skiljer på `stored.id == current.source.id` | Undviker att ändra ett tiotal testanropare och håller navigeringsbeslutet i shellen, där profillistan och `screen` bor |
| Egen sektion i Inställningar för de två knapparna | Knapparna ligger i det befintliga profil-kortet | En ny sektion hade krävt ytterligare rubriksträng och mer yta; profilhantering hör till profilkortet |
| `M3uSourceDialog` flyttas till egen fil | Bara `private` → `internal` | Minsta möjliga ändring: samma kod, samma fält-taggar, inga nya filer |

---

## 9. Begränsningar

1. **`MainActivity.savedInstanceState` testas inte.** Shell-testerna skickar
   `autoOpenSingleProfile` explicit, eftersom `createEmptyComposeRule` + `ActivityScenario` inte kan
   starta den riktiga `MainActivity` med appens `AppContainer` och Keystore-kryptering på ett
   meningsfullt sätt. Raden `val coldStart = savedInstanceState == null` är därför verifierad genom
   läsning, inte genom körning. Test 7 visar det beteende raden ger (`autoOpenSingleProfile = false`
   vid recreation).
2. **Ingen emulator-/enhetskörning.** Inga enheter var anslutna (`adb devices` tomt) och AVD:erna
   `tv`/`phone` finns men var inte startade. En kontroll av TV- och mobilflödena i emulator kräver att
   appen byggs och installeras, vilket fasen uttryckligen förbjuder ("Ingen APK"). Flödena är i
   stället verifierade i Robolectric mot de riktiga shellen, texterna och lagringen.
3. **Fälten skrivs med `performTextInput`**, inte på en riktig fjärrkontroll. Fokuskedjorna i
   dialogerna är oförändrade från startskärmen, men just de här två knapparna är nya noder i
   Inställningarna och deras D-pad-ordning är inte prövad på en TV.
4. **Starttiden.** En auto-öppnad Xtream-profil börjar hämta kataloger direkt i stället för efter ett
   klick. Att det inte ger en långsammare upplevd start på en billig box är inte mätt; katalogerna
   läses från den lokala copyn när den är färsk.
5. **Kravtolkning B.** Tillägg sker nu i Inställningarna, men startskärmens `btn_add_*` finns kvar
   orörda (de behövs när inga profiler finns och när man byter profil). Fasen har inte tagit bort
   någon väg in.

---

## 10. Bekräftelse

Ingen APK och ingen release är byggd, inga versionnummer, `applicationId` eller
signeringsinställningar är rörda, ingenting är committat eller pushat. Credential-hanteringen
(`SourceStore` + `CredentialCipher`) och den synkrona livscykeln är oförändrade: profillistan läses
fortfarande synkront i shellens första komposition, och den nya auto-öppningen fattar sitt beslut på
den läsningen utan att lägga till någon väntan.

Fasen stannar här och inväntar granskning.

---

## 11. Slutgranskning

**Granskad:** 8 dec. 2026, utan kodändringar och utan testkörning. Underlag: fasens diff
(`git status`, `git diff`), `MainActivity.kt`, båda shellen, `SettingsPane.kt`,
`MobileSettingsScreen.kt`, `LibraryScreen.kt`, `MobileLibraryScreen.kt`, `XtreamLoginDialog.kt`,
`M3uSourceDialog` (i `SourcesScreen.kt`), `XtreamLoginValidator` (`XtreamLogin.kt`),
`SourceStore.save`, `AndroidManifest.xml` och de 18 nya testerna. Inga tester kördes i den här fasen.

### 11.1 Startvägarna

`MainActivity` är appens enda aktivitet, manifestet har en enda `<intent-filter>` (MAIN +
LEANBACK_LAUNCHER + LAUNCHER) och `launchMode="singleTask"`. `setContent` anropas bara i `onCreate`
och det finns ingen `onNewIntent`-hantering, så beslutet fattas exakt en gång per aktivitetsskapning:

| Väg | `savedInstanceState` | Följd |
| --- | --- | --- |
| Kall start (ikon, force-stop, omstart, efter `finish()`) | `null` | auto-öppning tillåten |
| Recreation (konfigurationsändring) | icke-null | profillistan |
| Restore efter processdöd | icke-null | profillistan |
| Rotation / TV- eller mobilformbyte | – | ingen recreation: `configChanges` täcker `orientation`, `screenSize`, `screenLayout`, `smallestScreenSize`, `uiMode`, `keyboard*`, `navigation` |
| Ikonen igen medan aktiviteten lever | – | `onNewIntent`, ingen ny `onCreate`, inget nytt beslut |

Ingen känd väg räknar en recreation, en återställning eller ett formbyte som kallstart. Två
gränsfall är medvetna: (a) en återställning visar listan i stället för att öppna profilen igen – det
är vad kravet säger; (b) skapas aktiviteten utan sparat tillstånd (force-stop, omstart) räknas det som
kallstart och profilen öppnas – önskat. Konfigurationsändringar som **inte** står i `configChanges`
(språk, teckensnittsskala, densitet) recrear aktiviteten och landar på listan, alltså samma
dokumenterade recreation-beteende som `AppProfileRecreationTest` beskriver.

### 11.2 Samma flagga och samma regel i båda shellen

`coldStart` skickas till `NorthStreamApp` och `NorthStreamMobileApp` i samma `setContent`, och båda
har `initialScreen`/`screenFor` med identisk kropp (enda skillnaden är returtypen `Screen` /
`MobileScreen`). Samma funktioner används av både startbeslutet och `onOpenSource`, så klick och
start kan inte ge olika destination. Regeln finns i två kopior eftersom shellen redan är två filer –
**risk (låg):** kopiorna kan glida isär vid en framtida ändring; en gemensam `internal`-hjälpfunktion
vore den naturliga åtgärden då, inte nu.

### 11.3 Beslutet en gång

`var screen by remember { mutableStateOf(initialScreen(sources, autoOpenSingleProfile)) }` har inga
nycklar och shellen har ingen `LaunchedEffect` som läser `sources`. Varje ändring av `screen` är en
explicit skrivning: klick (`screenFor`), redigering (`Library(stored)`), borttagning (`Sources`),
BACK/Switch profile (`Sources`). Tillägg rör bara `sources`-listan. En ändrad profillista kan därför
inte starta om beslutet, och en recreation komponerar om shellen med flaggan `false`. Verifierat i
kod och av test 7–10.

### 11.4 `onProfileSaved`: redigering eller tillägg

* **Redigering:** `LibraryScreen`/`MobileLibraryScreen` öppnar `XtreamLoginDialog(existing = source)`
och `XtreamLoginValidator.toSource(id = existing?.id ?: UUID…)` behåller id:t → `stored.id ==
current.source.id` → `Library(stored)`, alltså oförändrat beteende (ny `workspaceKey`).
* **Tillägg:** båda formulären skapar `UUID.randomUUID()`; `SourceStore.save` matchar på id och
lägger till poster, så ett tillägg varken skriver över eller förväxlas med den öppna profilen. Ett
tillägg kan heller aldrig få den aktiva profilens id: Inställningarna nås bara från `Library`, och
dit kommer bara en Xtream-profil utan asset-URL (`screenFor`). Bytet är alltså säkert i båda
riktningarna – ett tillägg navigerar aldrig, och en redigering tappar aldrig sin `Library`-öppning.
* **Profil byts eller tas bort medan formuläret är öppet:** båda formulären är modala `Dialog`-fönster
som äger fokus och inmatning, så knapparna bakom kan inte användas och ingen samtidig borttagning
eller profilväxling kan ske. En recreation med formuläret öppet stänger det (fälten är vanliga
`remember`, precis som de befintliga dialogerna), shellen visar listan och inget halvsparat tillstånd
uppstår – samma beteende som före fasen.

### 11.5 Formulär och credentials

`XtreamLoginDialog(existing = null)` och `M3uSourceDialog` är oförändrad kod (den senare bara
`private` → `internal`), så `XtreamLoginValidator`, `M3uUrl.problem`/`M3uUrl.normalize` och
sparvägen `onAddProfile → onProfileSaved → SourceStore.save` (kryptering via `CredentialCipher`) är
exakt samma kod som på startskärmen. Inga nya stores, ingen ny persistens, ingen ny loggning och inga
nya resurser utöver de tre strängarna. Bekräftelseraden visar profilens **namn** – med tomt namn
standardnamnet `Xtream · <användarnamn>`, samma text som profilkkortet redan visar – aldrig lösenordet.
Redigeringsvägen (`btn_edit_profile` → `editingProfile` → `XtreamLoginDialog(existing = source)`) är
orörd.

### 11.6 D-pad och touch

De två nya knapparna är `TvButton`, samma komponent som raden ovanför: `clickable(role =
Role.Button)` + `focusable`, etiketten som tillgängligt namn, minhöjd 46 dp och ingen `compact`.
Ordningen i kompositionen följer läsordningen (Redigera → Ta bort, sedan Lägg till Xtream → Lägg till
M3U) och inga explicita `focusProperties`/`FocusRequester` har lagts till, så Compose 2D-sökning
används precis som i den befintliga knappraden. Korten ligger först i den scrollande kolumnen, så
knapparna är på skärmen när sektionen öppnas, och när ett formulär öppnas tar dialogens egen
`LaunchedEffect` (`serverFocus`/`urlFocus`) över fokus. **Inte verifierat på enhet:** den nya
nodernas D-pad-ordning på en TV är bara läst, inte prövad (avsnitt 9.3). Mobilens touchflöde påverkas
inte strukturellt: bara två nya rader inuti det befintliga profilkortet, `LazyColumn`-nycklarna och
övriga kort oförändrade. **Kosmetisk risk:** på en 411 dp-bred telefon är knapparna halvbreda med
`Type.button` och 22 dp sidopadding, så de svenska etiketterna kan bli avkortade (`maxLines = 1`);
det är inte kontrollerat visuellt.

### 11.7 Borttagning

Oförändrad väg: `btn_delete_profile` → bekräftelsedialog → `onDeleteProfile` (favoriter och
fortsätt-titta rensas) → shellen tar bort profilen och katalogcachen och sätter `screen = Sources`.
Startbeslutet utvärderas inte om, så en kvarvarande profil öppnas aldrig – vare sig från en
auto-öppnad session (test 9) eller när två profiler fanns från början (test 10). Borttagning från
profillistan själv kan inte heller öppna något.

### 11.8 Testerna

13 + 5 = 18 nya tester täcker kravtabellen i avsnitt 4: noll/en/flera profiler, Xtream och M3U,
mobil och TV, BACK/Switch profile, recreation, borttagning av enda respektive en av två profiler,
och tillägg av båda typerna på båda plattformarna med bekräftelse och kvarvaro i Inställningar.
Ingen befintlig testfil ändrades i fasen (`git status` visar bara de två nya, ountrackade testfilerna;
diffarna i `LibraryScreenTest.kt`, `PlayerSeekTest.kt` och `FakePlaybackPlayer.kt` innehåller inga spår
av fasens taggar eller flagga), och sviten gick från 103/800 till 105/818 – inget test är borttaget.
Täckningsluckor, inga fel: `MainActivity`s `savedInstanceState`-rad läses, inte körs; de nya
formulärens *avvisade* validering (tom/ogiltig URL, ogiltiga Xtream-fält) prövas inte via
Inställningarna – samma dialoger täcks av `XtreamLoginDialogTest` och källskärmens tester; M3U-
autoöppning är bara testad på TV, inte på mobil; D-pad-ordningen för de nya knapparna saknar test.

### 11.9 Risker

| Risk | Allvar | Kommentar |
| --- | --- | --- |
| Bekräftelseraden sätts innan sparningen, och dialogen stängs före `onAddProfile` | låg | Ett kastat undantag i `SourceStore.save` (t.ex. Keystore-fel) stänger formuläret utan att profilen sparas och utan att felet syns, medan raden påstår att den lades till. Startskärmen sparar i stället före stängning. Robusthetsfix för en senare fas: sätt raden efter lyckad sparning. Påverkar inte fasens krav eller normalfallet. |
| Etiketterna kan avkortas på smal mobil | låg/kosmetisk | Halvbreda knappar med `maxLines = 1`; inte visuellt kontrollerat. |
| D-pad-ordning och fjärrkontrollsbeteende för de nya TV-knapparna | medel som verifieringsskuld | Bara läst, inte prövad på enhet/emulator. |
| Två kopior av routingregeln i de två shellen | låg | Medveten, dokumenterad; kan samlas i en `internal`-funktion när shellen ändå rörs. |
| Återställning efter processdöd öppnar inte profilen igen | låg | Avsiktligt enligt kravet; landar på listan. |
| `savedInstanceState`-raden är inte körd av ett test | låg | Harneskbegränsning (avsnitt 9.1); beteendet raden ger är testat via flaggan. |

### 11.10 Bedömning

**Godkänd.** Fas 12.5 uppfyller A och B som de är formulerade: en profil öppnas vid kall start till
samma destination som ett klick, noll och två eller fler beter sig som förut, beslutet fattas en gång,
och Xtream- och M3U-profiler kan läggas till från Inställningarna på TV och mobil med befintlig
validering, befintlig krypterad lagring och utan att något öppnas eller att redigering påverkas.
Ingen korrigering krävs för fasens krav; de två anmärkningarna i 11.9 (bekräftelseradens ordning vid
sparundantag, etikettbredd på smal mobil) är icke-blockerande och hör till en senare fas.

**Kvarstående verifieringsskuld:** emulator-/enhetsverifiering saknas fortfarande. Ingen APK byggdes,
`adb devices` var tomt och AVD:erna `tv`/`phone` startades inte – flödena är verifierade i Robolectric
mot de riktiga shellen, inte på en TV eller telefon. Det som återstår att se på enhet är i första hand
D-pad-ordningen och fokusmålen för de två nya knapparna, etikettbredden på en smal telefon samt
starttiden för en auto-öppnad Xtream-profil.

Ingen APK, ingen release, ingen versionshöjning, ingen commit och ingen push i den här granskningen.
