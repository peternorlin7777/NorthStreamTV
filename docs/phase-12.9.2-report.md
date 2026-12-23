# Fas 12.9.2 – komplettering efter slutgranskning

Status: **komplettering och sista korrigering genomförda i kod och tester, enhetsverifiering blockerad
av miljön.** Fasen är inte självgodkänd och inväntar granskning.

Utgångspunkt: arbetskopian med de ocommitterade 12.9.1-ändringarna. `HEAD` är fortfarande
`328a1a0` (ingen commit, ingen push, ingen versionshöjning, ingen release).

Denna rapport beskriver **kompletteringen** av fas 12.9.2. Vad som gjordes i det första varvet
(och vad granskningen underkände) står i avsnitt 1; resten av rapporten handlar om vad som ändrats,
vad som bevisats och vad som fortfarande inte är verifierat.

---

## 1. Vad granskningen underkände, och vad kompletteringen gjorde

| Granskningspunkt | Åtgärd i kompletteringen |
| --- | --- |
| `windowLeft` lades bara på högerpadden → enhetsspecifik kompensation; vänster/höger asymmetri; högerpositionen hanterades inte | Ersatt av en per-kant-beräkning (`safeAreaPaddingPx`) som mäter varje kant mot sin egen yttre gräns. Ingen summa av marginaler. |
| `systemBars` innehåller inte `systemGestures`/`mandatorySystemGestures` → X/seek kunde hamna i sidogestzonen | Insets läses nu som `systemBars \| displayCutout \| systemGestures \| mandatorySystemGestures`, per kant med `getInsetsIgnoringVisibility`. |
| Buffrings-pill och statusmeddelande saknade `safePadding` | Båda använder nu samma `safePadding` som resten av overleyn. |
| X: beskrivning och klickåtgärd på olika noder; kommentaren stämde inte med trädet | Semantiken flyttad intill `clickable`, glyfen gjord till ren ritning. Ett test kräver nu beskrivning **och** klickåtgärd på **samma** nod. |
| Möjlig dubbelräkning `systemBars` + `imePadding` | Ersatt av `WindowInsets.systemBars.union(WindowInsets.ime)` – per kant det större värdet, aldrig summa. |
| **Andra granskningen:** en nollstor vy (före första layout) gjorde att ramen "nådde 2204 px förbi vyn" → hela overleyn i en skärmbred marginal i första bildrutan | Vyns storlek kontrolleras innan något beräknas; `safeAreaPaddingPx` returnerar `null` och inget publiceras. Nästa layoutpass räknar igen. |
| **Andra granskningen:** en synlig ram som inte är fönstrets egen (vidare rektangel) kunde ge tusentals pixlars padding | Ramen skärs mot vyn innan avstånden mäts; icke-överlappande eller tom ram räknas som okänd och då gäller enbart insets. |
| Testerna testade inte beräkningen; Xtream-testet kontrollerade bara att noder fanns | `PlayerSafeAreaTest` har nu 14 tester (varav 8 för själva beräkningen) och `XtreamDialogImeTest` 7 tester med `assertTextEquals`, faktisk valideringstext och skillnad mellan valideringsfel och kastat anslutningsfel. |

---

## 2. Inset-beräkningen

### 2.1 Koordinatsystem

Två olika sorters tal blandas inte längre:

- **Insets** är *fönsterrelativa avstånd*: hur långt in från fönstrets egen kant ett systemområde
  når (`WindowInsetsCompat.getInsetsIgnoringVisibility(...).left/top/right/bottom`).
- **`viewBounds`** är spelarvyns rektangel i **skärmpixlar**, från `View.getLocationOnScreen` plus
  `view.width`/`view.height`.
- **`frameBounds`** är den ram Android anser vara synlig för fönstret, också i **skärmpixlar**
  (`View.getWindowVisibleDisplayFrame`). Den är i skärmkoordinater, vilket gjorde den jämförbar kant
  för kant med `viewBounds` – det var det som saknades när bara fönstrets vänsterposition lades på
  högerpadden.

`Configuration.windowConfiguration.bounds` vore det direkta svaret på ”appens yta”, men **typen**
`WindowConfiguration` finns inte i det publika SDK:t (kontrollerat: `android.app.WindowConfiguration`
saknas i `platforms/android-34/android.jar`), så den vägen är stängd utan reflektion.
`getWindowVisibleDisplayFrame` är den publika motsvarigheten och är dokumenterad i
skärmkoordinater.

### 2.2 Beräkningen

```kotlin
internal fun safeAreaPaddingPx(
    viewBounds: IntArray,   // vänster, topp, höger, botten i skärmpixlar
    insets: IntArray,       // fönsterrelativa avstånd per kant
    frameBounds: IntArray?, // synlig ram i skärmpixlar, null innan vyn har ett fönster
): IntArray

vänster = max(insets.left,   frame.left  - view.left)
topp    = max(insets.top,    frame.top   - view.top)
höger   = max(insets.right,  view.right  - frame.right)
botten  = max(insets.bottom, view.bottom - frame.bottom)
```

Principerna, punkt för punkt mot kravet:

- **Per kant, aldrig summa.** Insets och ramavståndet beskriver ofta *samma* band från varsitt håll.
  `max` tar det större; en summa hade dubbelräknat bandet och skjutit knappen in mot mitten.
- **Båda kanterna mäts mot sin egen yttre gräns.** Ett fönster som börjar efter en cutout rapporterar
  ingen vänsterinset (fönstret ligger redan innanför), men har ett avstånd till den synliga ramens
  vänsterkant. Ett fönster under ett dolt navigationsfält rapporterar högerinset men inget ramglapp.
  Varje kant får sitt eget värde.
- **Delad skärm/freeform skjuts inte in mot mitten.** Ett fönster i högra halvan har en stor
  vänsterförskjutning men ingen högerförskjutning; högerkanten mäter mot sin egen gräns och får 0.
- **TV får noll.** Både insets och ramglapp är 0 → alla fyra kanter 0, exakt som före ändringen.
- **API-nivåer.** `getWindowVisibleDisplayFrame` finns på alla API-nivåer i projektet (minSdk 24);
  returnerar den en tom rektangel (vyn har inget fönster ännu) faller beräkningen tillbaka på enbart
  insets.

Beräkningen är en ren funktion och testas därför direkt, utan Android (se 6.1).

### 2.3 Vad som mättes på enheten, och den kvarstående osäkerheten

De värden som faktiskt uppmättes på mobilen (1080×2340 @440, landskap, under uppspelning) är:

```
app=2072x1080, navigationsfält [2208,0][2340,1080] visible=false
display cutout 136 px till vänster
getInsetsIgnoringVisibility(systemBars|displayCutout) = vänster 0, topp 77, höger 132, botten 0
ComposeView [136,0] bredd 2204      → vyn slutar på skärmens högerkant
getWindowVisibleDisplayFrame       = Rect(136,0-2340,1080)
```

Med den nya beräkningen blir det på den enheten: vänster 0, topp 77, **höger 132**, botten 0.

Den gamla lösningen gav höger 268 (132 + fönstrets vänsterposition). Det var den som flyttade X till
`[1874,121][2017,264]` och fick den att rapporteras korrekt. Med 132 hamnar X i stället omkring
`[2010,121][2153,264]`.

**Detta är kompletteringens viktigaste öppna risk och den ska sägas rakt ut:** den uppmätta
tillgänglighetsramen på den emulatorn slutade vid x = 2072, alltså 268 px från skärmkanten, medan
både insets (132) och den synliga ramen (2340) säger 132. Ingen geometrisk regel för *fönstret* kan
ge 268 utan att lägga ihop två marginaler igen – vilket är precis vad granskningen underkände. Att
X ändå rapporterades korrekt efter den gamla lösningen kan bero på att emulatorns
tillgänglighetsram använder appens *bredd* som högerkoordinat i stället för dess högerkant
(2072 = 136 + 1936, dvs. appens bredd), vilket i så fall är en plattformsavvikelse, inte en
geometri. Den frågan kan bara avgöras genom att mäta igen på en enhet (avsnitt 7).

Vad som däremot är säkert: beräkningen är den korrekta tolkningen av vad Android rapporterar, den
innehåller ingen enhetsspecifik konstant, och den kan inte skjuta in kontrollerna mot mitten.
X är dessutom kvar i det visuellt riktiga området (innanför navigationsfältets band) oavsett
vilken av de två ramarna som gäller.

---

### 2.4 Sista korrigeringen: nollstor vy och ram utanför vyn

Två renodlade geometriskydd, båda i `safeAreaPaddingPx` och i `update()`:

**Nollstor vy.** `update()` avbryter innan något beräknas om `view.width <= 0 || view.height <= 0`.
En 0×0-rektangel är ingen geometri: med den blev `frame.right - view.right` lika med 2204 px, alltså
en högerpad så bred som skärmen under den första bildrutan. Nu publiceras ingenting den gången —
`padding` behåller sitt föregående värde — och `ViewTreeObserver.OnGlobalLayoutListener` kör
`update()` igen så snart vyn har mätts. Samma funktion skyddar mot en ihoptryckt (inverterad)
rektangel: `safeAreaPaddingPx` returnerar `null` när bredden eller höjden är ≤ 0, och anroparen
tolkar `null` som "behåll det vi har".

**Ram utanför vyn.** Innan något avstånd mäts skärs den synliga ramen mot vyn:

```
frame = [max(frame.left, view.left), max(frame.top, view.top),
         min(frame.right, view.right), min(frame.bottom, view.bottom)]
```

- Är skärningen tom eller inverterad (`right <= left` eller `bottom <= top`) räknas ramen som
  **okänd** och då gäller enbart insets — samma fallback som när ramen är `null`.
- Efter skärningen är varje avstånd per konstruktion en längd *inuti* vyn, så ett gap kan aldrig bli
  större än vyn. Det är geometri, inte ett godtyckligt pixeltak: inget felaktigt koordinatsystem
  döljs, det är bara den del av ramen som ligger utanför det som padderas som tas bort.
- En ram som bara delvis överlappar vyn (t.ex. rapporterad från skärmkanten medan fönstret börjar
  vid cutouten) mäter fortfarande den del som ligger innanför — det normala fallet är oförändrat.

Båda skydden påverkar inte normala fönster, delad skärm, letterboxing eller gestnavigation, vilket
testerna i 6.1 kontrollerar uttryckligen.

## 3. X-knappens semantik

### 3.1 Före (uppmätt träd, samma bygge som granskades)

```
Node (clickable=true, fokusmål, inget namn)      [1874,121][2017,264]
└── Node (contentDescription="Close playback", clickable=false)
    └── Node (text="✕")
```

Beskrivningen och klickåtgärden låg alltså på olika noder, och glyfen var en tredje. Kommentaren i
koden påstod att de satt på samma nod.

### 3.2 Efter

Ändringar i `PlayerCircleButton` (samma composable för alla runda knappar):

1. Den gamla `semantics(mergeDescendants = true) { contentDescription; onClick }` är **borttagen**
   (den var verkningslös för det här problemet).
2. Beskrivningen läggs nu **direkt efter** `clickable`:
   `.clickable(onClick = onActivate).semantics { contentDescription = description }.focusable()`.
   `focusable` ligger kvar efter, eftersom det öppnar en egen semantiknod för fokusåtgärderna; det
   var när beskrivningen låg innanför den som noden delades.
3. Glyfen (`Text("✕")`) har fått `Modifier.clearAndSetSemantics {}`: den är ritning, inte innehåll,
   och blev annars en egen nod inuti knappen.

Förväntat (och testat, se 6.1) träd:

```
Node (contentDescription="Close playback", clickable=true, bounds ≠ 0)
```

`focusRequester`, `focusProperties`, `clickable`, `focusable` och `onPreviewKeyEvent` (OK/Enter) är
orörda, så fokusordningen och DPAD-beteendet är detsamma som godkändes i 12.9.1. Kommentarerna i
koden beskriver nu det faktiska trädet.

**Begränsning:** TalkBack har inte körts. Att beskrivning och klickåtgärd nu ligger på samma
semantiknod är verifierat med Compose-test (samma `onNodeWithContentDescription(...)`-interaktion
kräver båda), inte med en skärmläsare.

---

## 4. Övriga spelaröverlägg

- **Buffrings-pillen** (nedre höger hörn) och **statusmeddelandet** (nedre vänster hörn) använder nu
  `.padding(safePadding)` före sina egna små marginaler. De kunde tidigare ritas i
  navigationsfältets band – samma band som X låg i. Placeringen i övrigt är oförändrad (samma
  ankare, samma avstånd till kontrollraden, samma utseende).
- Inga andra överlägg är flyttade.

---

## 5. Xtream-dialogen och tangentbordet

- Rotboxen använder nu `windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))` i
  stället för `.windowInsetsPadding(systemBars).imePadding()`. `union` tar per kant det större av de
  två, så navigationsfältets höjd kan inte räknas två gånger när tangentbordet är uppe – oavsett om
  dubbelräkningen inträffar på en given enhet.
- Kortets höjd är **oförändrad** (`fillMaxHeight(0.92f)`). Den höjdes inte till 100 %: en full höjd
  skulle lägga formuläret dikt an mot skärmkanterna utan kontroll över hur mycket som syns.
- Rubrik, fältområde (scrollbart) och Cancel/Save/Connect är kvar; `FlowRow`-raden från första
  varvet är orörd.
- Den kända landskapsbegränsningen (tangentbordet tar ~60 % av en 1080 px hög skärm i landskap, så
  fältområdet blir mycket litet) är oförändrad och dokumenteras som en begränsning: rubrik och alla
  tre knappar är synliga och nåbara, men bara ett fält i taget syns när man scrollar.

---

## 6. Tester

### 6.1 Automatiserade tester (Compose/Robolectric och ren Kotlin)

`app/src/test/java/com/northstream/tv/ui/PlayerSafeAreaTest.kt` – **23 tester**:

| Test | Vad det bevisar |
| --- | --- |
| `closeButtonIsOneNamedClickableNode` | Beskrivningen **och** klickåtgärden finns på samma nod (en interaktion), och noden är minst 40×40 dp |
| `closeButtonStaysInsideTheSafeContentArea` | X håller sig innanför given säker yta (160 dp höger, 40 dp topp) |
| `touchOnCloseClosesPlayback` | Touch på X stänger spelaren genom kontrollern |
| `closeButtonKeepsItsBoundsInTheFailureState` | Samma nod och samma bounds i felläget; X stänger även då |
| `televisionKeepsTheCloseButtonWithoutTouch` | TV-läget (1280×720-qualifier) har kvar X utan touch-transport |
| `bufferingPillStaysInsideTheSafeArea` | Buffrings-pillen respekterar säkert område |
| `statusMessageStaysInsideTheSafeArea` | Statusmeddelandet respekterar säkert område |
| `threeButtonNavigationDoesNotDoubleCountTheReservedBand` | Treknappsnavigering: 132, inte 264 |
| `narrowerVisibleFrameDoesNotDoubleCountTheSameBand` | Insets och ram som beskriver samma band ger 132, inte summa |
| `splitScreenRightHalfGetsNoInwardMargin` | Delad skärm, höger halva: ingen marginal inåt |
| `letterboxedWindowIsPaddedOnBothSides` | Letterboxat fönster: samma marginal på båda sidor |
| `gestureInsetsAreAppliedPerEdge` | Gestinsets vänster/höger/botten tillämpas per kant |
| `televisionGetsNoPaddingAtAll` | TV: noll marginal när insets och ram är noll |
| `missingFrameFallsBackToTheWindowInsets` | Utan ram (inget fönster) gäller enbart insets |
| `unmeasuredWidthIsNotUsedAsGeometry` | Noll bredd ger `null` – ingen beräkning publiceras |
| `unmeasuredHeightIsNotUsedAsGeometry` | Noll höjd ger `null` |
| `firstUpdateBeforeLayoutPublishesNothingAndTheMeasuredLayoutComputesThePadding` | Första uppdateringen före layout publicerar inget; nästa (mätta) layout ger (0,77,132,0) och ingen marginal större än vyn |
| `frameReachingPastTheLeftEdgeIsClippedToTheView` | Ram som börjar utanför vänsterkanten ger ingen vänstermarginal |
| `frameReachingPastTheRightEdgeIsClippedToTheView` | Ram som slutar utanför högerkanten ger ingen högermarginal |
| `frameReachingPastAllEdgesIsClippedToTheView` | Ram utanför alla fyra kanter ger noll |
| `partlyOverlappingFrameUsesOnlyThePartInsideTheView` | Delvis överlapp mäter bara delen innanför vyn |
| `emptyOrDisjointFrameFallsBackToTheInsets` | Tom och icke-överlappande ram faller tillbaka på insets |
| `normalBarsAndGesturesAreUnchangedByTheGuards` | Skydden ändrar inte 3-knappars- eller gestfallet |

De sexton sista är **rena funktionstester** av `safeAreaPaddingPx` och bevisar beräkningen i sig.
De sju första renderar `PlayerScreen` med en känd `safePadding` och bevisar att overleyn *använder*
den.

`app/src/test/java/com/northstream/tv/ui/XtreamDialogImeTest.kt` – **7 tester**:

- rubrik + Cancel/Save/Connect finns och är klickbara vid 1,5× och 2× text,
- åtgärdsraden ligger kvar i layouten i ett kort fönster (411×420 dp) vid 2× text,
- varje fält behåller **exakt** den text som skrevs in (`assertTextEquals`; lösenordsfältet jämförs
  mot sin mask, eftersom `PasswordVisualTransformation` maskerar semantiktexten),
- ett valideringsfel visar **sin egen** text (`validation_server_required`), anropet görs aldrig
  (`0` anrop) och anslutningsfelets text förekommer inte,
- ett **kastande** anslutningsförsök visar `login_connect_failed`, valideringstexten förekommer inte,
  och alla värden finns kvar,
- Save lämnar en profil med namn, server, användarnamn och lösenord som skrevs in.

**Vad testerna inte bevisar:** under Robolectric får en Compose-`Dialog` ett nollstort fönster, så
ingen av dessa tester säger något om *var* tangentbordet eller knapparna hamnar på skärmen. De är
inte bevis för fysisk IME-placering eller för att tangentbordet är synligt. Det påstås inte heller i
någon testkommentar.

### 6.2 Hela sviten

```
./gradlew :app:testDebugUnitTest --rerun-tasks
BUILD SUCCESSFUL in 6m 19s
tests=950  failures=0  errors=0  skipped=0
```

(12.9.1: 920 tester. Första varvet av 12.9.2: 931. Efter kompletteringen: 941 – `PlayerSafeAreaTest`
5 → 14, `XtreamDialogImeTest` 6 → 7. Efter sista korrigeringen: 950 – `PlayerSafeAreaTest` 14 → 23.)

Siffrorna är summerade ur `app/build/test-results/testDebugUnitTest/*.xml`
(`tests`/`failures`/`errors`/`skipped` per `<testsuite>`).

---

## 7. TV-verifiering och emulatorinställningar

### 7.1 Kan emulatorn startas?

**Nej.** Försök gjordes i den här runnern:

```
$ adb devices
List of devices attached
(inget)

$ $ANDROID_HOME/emulator/emulator -avd tv -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect
.../emulator/emulator: error while loading shared libraries: libX11.so.6:
cannot open shared object file: No such file or directory
```

AVD:erna `phone` och `tv` finns i hemkatalogen, men emulatorbinären kräver `libX11.so.6` som inte är
installerad, och `sudo` är spärrat i runnern (`The 'no new privileges' flag is set`), så biblioteket
kan inte läggas till. Ingen AVD går att boota härifrån.

### 7.2 Vad som därför saknas

- **TV 1920×1080 @320:** X-knappens bounds, position, semantik och DPAD-aktivering är **inte** mätta
  på den nya koden. Jämförelsen med `docs/screenshots/09-tv-player.png` är **inte** gjord.
- **TV 1280×720 @213:** **inte** körd alls.
- **Loggning av `getInsetsIgnoringVisibility` och gestinsets på TV:** **inte** gjord.
- **Mobil mätning av den nya beräkningen:** **inte** gjord (samma emulatorhinder). Det gäller både
  X:s nya bounds med höger 132 och gestinsets vid `navigation_mode=2`.
- **`accelerometer_rotation` på phone-AVD:n står kvar på `0`** (ursprung `1`). Inställningen kan bara
  återställas via `adb shell settings put system accelerometer_rotation 1`, vilket kräver en startad
  enhet. Den återställs så snart en enhet går att starta; inga andra inställningar ändras då.

**Inga äldre skärmbilder räknas som verifiering av den nya koden.** Skärmbilderna i
`artifacts/phase-12.9.2/screenshots/` är tagna på det **föregående** debug-bygget (det som
granskningen underkände) och visas bara som historik över vad som mättes då.

### 7.3 Emulatorinställningar

| Inställning | Ursprung | Nu | Återställning |
| --- | --- | --- | --- |
| `system font_scale` (phone) | 1.0 | 1.0 | redan återställd |
| `system accelerometer_rotation` (phone) | 1 | 0 | **kvar att göra** – kräver startad enhet |
| `system user_rotation` (phone) | 0 | 0 | oförändrad |
| `secure navigation_mode` (phone) | 0 (3-knappars) | 0 | oförändrad |
| `wm size` / `wm density` (tv) | 1920×1080 / 320 | oförändrat | oförändrat |

---

## 8. Ändrade filer

Ändrade i kompletteringen:

- `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt` – **sista korrigeringen:** storleksvakt
  i `update()` (inget publiceras för en 0×0-vy) och skärning av den synliga ramen mot vyn i
  `safeAreaPaddingPx` (som nu returnerar `IntArray?`). Samt: per-kant-beräkning
  (`safeAreaPaddingPx`, `windowFrameOnScreen`), gestinsets i `SAFE_INSET_TYPES`,
  `rememberWindowSafePadding` omskriven, `safePadding` på buffrings-pill och statusmeddelande,
  X-semantiken flyttad intill `clickable`, glyfen gjord till ritning, kommentarer och KDoc uppdaterade.
- `app/src/main/java/com/northstream/tv/ui/sources/XtreamLoginDialog.kt` – `union(systemBars, ime)` i
  stället för `systemBars` + `imePadding`.
- `app/src/test/java/com/northstream/tv/ui/PlayerSafeAreaTest.kt` – omskriven, 5 → 14 → **23** tester
  (de nio sista för nollstor vy och ram utanför vyn).
- `app/src/test/java/com/northstream/tv/ui/XtreamDialogImeTest.kt` – skärpt, 6 → 7 tester.
- `docs/phase-12.9.2-report.md` (denna fil), `artifacts/phase-12.9.2/README.md`.

Oförändrade sedan tidigare varv: `Media3PlayerScreen.kt` (skickar bara `safePadding` vidare).
De ocommitterade 12.9.1-filerna (`StateViews.kt`, `LargeText.kt`, `TvButton.kt`, `TvSurfaces.kt`,
`GuidePane.kt`, `LivePane.kt`, `SeriesDetailScreen.kt`, `SettingsPane.kt`, `SideNav.kt`,
`MobileLibraryScreen.kt`, `MobileSeriesDetailScreen.kt`, `LargeTextStatePaneTest.kt`,
`docs/phase-12.9.1-report.md`, `artifacts/phase-12.9.1-final/`) är orörda och behålls.

---

## 9. Git, version och signering

```
HEAD   328a1a0 Release NorthStream TV 2.2.3 with the group favorite focus fix [skip ci]
```

- Inga commits, ingen push, ingen ändring av GitHub Releases, `latest`, huvudgrenen eller
  granskningsgrenen.
- Alla ändringar ligger ocommittade i arbetskopian tillsammans med 12.9.1-ändringarna.
- `applicationId = "com.northstream.tv"`, `versionCode = 10`, `versionName = "2.2.3"` – oförändrade.
- Signeringskonfigurationen är inte rörd; inga release-byggen och ingen release-APK är gjorda.
- Endast lokala debug-byggen för tester (`:app:testDebugUnitTest`).

---

## 10. Ärlig bedömning

**Slutgranskningens två kodrisker är åtgärdade och testade:**

- En nollstor vy ger ingen beräkning alls (`null`), så den första bildrutan får aldrig en skärmbred
  marginal; nästa layoutpass räknar om (test: `firstUpdateBeforeLayoutPublishesNothing…`).
- Den synliga ramen skärs mot vyn innan avstånden mäts, så en ram som inte är fönstrets egen kan
  varken ge tusentals pixlar eller dölja ett felaktigt koordinatsystem; tom/icke-överlappande ram
  faller tillbaka på insets (fyra riktade test).

**Färdigt och bevisat:**

- Den asymmetriska `windowLeft`-kompensationen är borta. Beräkningen är per kant, tar både insets
  och fönstrets avstånd till sin synliga ram, summerar aldrig, och är dokumenterad i KDoc.
- Gestinsets (`systemGestures`, `mandatorySystemGestures`) ingår per kant, så X och den nedre
  kontrollraden/seek-området inte hamnar i gestzonerna.
- TV får noll marginal när insetsen är noll (testat).
- Buffrings-pill och statusmeddelande använder samma säkra geometri (testat).
- X är en enda semantiknod med beskrivning och klickåtgärd (testat), med oförändrad fokus- och
  DPAD-konfiguration.
- Xtream-dialogen summerar inte längre `systemBars` och `ime`; höjden är oförändrad; testerna
  kontrollerar faktisk text och skiljer valideringsfel från kastat anslutningsfel.
- Hela sviten: 950 tester, 0 failures, 0 errors, 0 skipped (`--rerun-tasks`).

**Blockerar slutgodkännande:**

1. **Ingen enhetsverifiering av den nya koden.** Emulatorn kan inte startas i den här runnern
   (`libX11.so.6`, `sudo` spärrat). Därmed är X:s faktiska bounds/position och DPAD-aktivering på den
   nya beräkningen omätt, och TV-verifieringen (1920×1080 @320, 1280×720 @213, jämförelse med
   `09-tv-player.png`, gestinsets-loggning) saknas helt.
2. **Risk att X klipps igen på den tidigare emulatorn.** Där slutade tillgänglighetsramen 268 px från
   skärmkanten medan insets och synlig ram säger 132. Med den nya (korrekta) beräkningen hamnar X
   omkring `[2010,121][2153,264]`; om den emulatorns ramavvikelse kvarstår kan noden rapporteras
   delvis klippt. Frågan kan bara avgöras med en mätning, och den bör avgöras innan fasen godkänns.
   Att återinföra en extra marginal på högerkanten vore att återgå till det granskningen underkände,
   så det är inte gjort.
3. **`accelerometer_rotation` på phone-AVD:n står kvar på `0`** och kan bara återställas med en
   startad enhet.
4. **TalkBack är inte kört** – en-nodsegenskapen är bevisad i Compose-test, inte med skärmläsare.
5. Xtream-dialogens fysiska IME-placering vid 1,5×/2× vilar fortfarande på mätningen från det
   föregående bygget; den nya `union`-beräkningen är inte mätt på enhet.

**Kvar efter denna korrigering:** klippningsfrågan i avsnitt 2.3 (tillgänglighetsramen 2072 vs 2208)
är fortfarande olöst och får **inte** kompenseras med ytterligare marginal — den kräver en mätning.
X-positionen är inte mätt efter ändringen, TV-verifieringen saknas, TalkBack är inte kört och
`accelerometer_rotation` står kvar på `0` tills en enhet går att starta.

Inga ytterligare ändringar görs efter den här rapporten. Fasen inväntar granskning.
