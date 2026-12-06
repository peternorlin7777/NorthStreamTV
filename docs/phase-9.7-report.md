# Fas 9.7 – responsiv profilskärm för smala fönster

Implementerad lösning från fas 9.6: startskärmens layout avgörs av fönstrets faktiska mått, den
tvåkolumnsliga profilkolumnen får en andel av bredden i stället för en fast maxbredd, och
enkolumnslayouten skrollar hela sidan så att profilkort och `Ta bort` alltid går att nå.

## Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/sources/SourcesLayout.kt` | **Ny.** `SourcesLayout`, `sourcesLayoutFor(television, widthDp)`, `profileColumnWidthDp(windowWidthDp)`, `SOURCES_TWO_COLUMN_CHROME_DP`. Återanvänder `mobileLayoutFor`/`MobileWindowClass` från `ui/mobile/MobileWindow.kt`. |
| `app/src/main/java/com/northstream/tv/ui/sources/SourcesScreen.kt` | `Box` → `BoxWithConstraints`; layoutval ur `maxWidth`; `when (layout)` med tvåkolumns- och enkolumnsgren; profilkolumnen får `width(profileColumnWidthDp(...))` i stället för `widthIn(min = 380.dp, max = 560.dp)`; enkolumnsgrenen är en enda `verticalScroll`; `ProfileList(scrollable = false)` i enkolumnsläget (vanliga rader, ingen `LazyColumn`). |
| `app/src/test/java/com/northstream/tv/ui/sources/SourcesLayoutTest.kt` | **Ny.** 4 rena aritmetiktester (layoutval TV/touch, profilkolumn, vänsterkolumn). |
| `app/src/test/java/com/northstream/tv/ui/SourcesResponsiveLayoutTest.kt` | **Ny.** 6 layouttester på 720×1600, 864×1920, 914×411, 274×488, 274×400 och 960×540 dp (NATIVE-grafik). |
| `app/src/test/java/com/northstream/tv/ui/SourcesOneColumnInteractionTest.kt` | **Ny.** 5 interaktionstester på enkolumnslayouten: Xtream, M3U, demo, öppna/ta bort profil, DPAD ned till profilkortet. |
| `app/src/test/java/com/northstream/tv/ui/SourcesWelcomeDpadTest.kt` | Omriktad till den geometri där startskärmens knappar faktiskt radbryts (se avvikelser); samma två DPAD-tester. |
| `artifacts/qa/fas97/measure.py` | **Ny.** Mät- och verifieringsharnesk för telefon- och TV-emulatorn (XML-dumpar, PNG, flaggor, flikgenomgång). |
| `docs/phase-9.7-report.md` | Denna rapport. |

Inga ändringar i `versionCode`/`versionName`, signeringskonfiguration, MediaSession, spelare,
nätverk, cache eller demovägen till `BrowseScreen`. Inga nya beroenden.

## Hur layoutvalet fungerar

`SourcesScreen` läser fönstret via `BoxWithConstraints` (en gång, som `val windowWidth = maxWidth`,
eftersom `maxWidth` inte går att referera implicit inne i `Row`/`Column`-scope). Valet är ren
aritmetik i `sourcesLayoutFor`:

- **TV:** `DeviceForm.TELEVISION` kommer från `deviceForm()`, som frågar plattformen
  (`UiModeManager.currentModeType == UI_MODE_TYPE_TELEVISION`, `FEATURE_LEANBACK` eller
  `FEATURE_TELEVISION`) – inget gissande ur storlek eller densitet. TV får alltid `TWO_COLUMN`,
  oavsett fönsterbredd, och behåller sin visuella grundstruktur (samma `Row`, samma yttre padding,
  samma välkomstkolumn, samma säkerhetstext).
- **Touch:** `mobileLayoutFor(widthDp, heightDp = 0f).windowClass` – fönsterklassen är en funktion av
  bredden allena (`COMPACT` < 600 dp, `MEDIUM` < 840 dp, `EXPANDED` ≥ 840 dp). COMPACT/MEDIUM →
  `ONE_COLUMN`, EXPANDED → `TWO_COLUMN`. Höjden påverkar inte valet; den hanteras av skroll.
- **Tvåkolumns profilkolumn:** `profileColumnWidthDp(w) = (w * 0.40f).coerceIn(320f, 560f)`, dvs.
  profilkolumnens tidigare maxbredd (560 dp) är kvar som tak och korten behåller sina funktioner.
  Välkomstkolumnen behåller `weight(1f)` och blir `w − 128 − profilkolumn`.

## Kolumnbredder

Beräknat (`SOURCES_TWO_COLUMN_CHROME_DP = 128` = 48 + 48 + 32 dp), och verifierat i
`SourcesLayoutTest`:

| Fönster | Profilkolumn | Välkomstkolumn | Krav |
| --- | --- | --- | --- |
| 720 dp | 320 dp | 272 dp | ≥ 272 dp ✔ |
| 864 dp | 345,6 dp | 390,4 dp | ≈ 390 dp ✔ |
| 914 dp | 365,6 dp | 420,4 dp | ≈ 420 dp ✔ |
| 960 dp | 384 dp | 448 dp | ≈ 448 dp ✔ |

Uppmätt på TV-emulatorn (uiautomator-bounds, 320 dpi): profilkolumn **528–912 dp (384 dp)**,
välkomstkolumn **48–496 dp (448 dp)** – exakt 960×540-fallet ovan, identiskt vid 1920×1080,
1920×750 och 1920×600.

Före/efter vid samma bredd (fas 9.6): vänsterkolumn var 32 dp @720, 176 dp @864, 226 dp @914,
272 dp @960. Nu 272 / 390 / 420 / 448 dp.

## Skrollning, fokus och säkerhet

- Enkolumnslayouten har **en** `verticalScroll` för hela sidan: välkomstinnehåll och profillista är
  delar av samma yta, så ingen av dem kan permanent tränga undan den andra. `ProfileList` ritar i
  detta läge vanliga rader (`scrollable = false`) i stället för en `LazyColumn` – ingen nästlad
  skrollning som kan slåss med sidans skroll eller med DPAD-fokus.
- `Ta bort` mäts i `SourcesResponsiveLayoutTest` till minst 46 dp användbar höjd vid 274×488 dp
  (knappnoden, inte textnoden).
- Sista kortet följs av `Spacer(Space.xl)` så att inget hamnar bakom bottennavigation eller
  systemfält; ingen flagga `OVERFLOW-BOTTOM`/`ZERO-SIZE` i någon emulatordump.

## Fas 9.5 är bevarad

- Tvåkolumnslayouten scrollar fortfarande välkomstkolumnen (`verticalScroll` innanför `weight(1f)`).
- `TrustNote()` ligger kvar utanför skrollcontainern och bottenankrad i välkomstkolumnen.
- Demoknappen finns i layouten även vid låg höjd (FlowRow får obegränsad höjd av skrollen).
- DPAD flyttar fokus till demon och skrollar fram den; OK öppnar demo, BACK återgår – verifierat både
  i `SourcesWelcomeDpadTest` (JVM) och på TV-emulatorn (1× DOWN → fokus på demon, OK → demo med
  5 kanaler, BACK → komplett startskärm).
- 960×540 dp: två kolumner och demon synlig utan skrollning (`227–244 dp` av 540 dp).

## Testresultat

Nya/utökade tester (alla gröna):

| Klass | Antal | Innehåll |
| --- | --- | --- |
| `sources.SourcesLayoutTest` | 4 | TV alltid två kolumner; touch en kolumn < 840 dp och två kolumner ≥ 840 dp; profilkolumn 40 % med golv/tak; vänsterkolumn 272/390,4/420,4/448 dp. |
| `SourcesResponsiveLayoutTest` | 6 | 720×1600 en kolumn (ordmärke och alla tre åtgärder hela); 864×1920 två kolumner; 914×411 två kolumner + demo nåbar via skroll och inom fönstret; 274×488 kort + `Ta bort` ≥ 46 dp; 274×400 kortet nåbart via skroll; 960×540 två kolumner med demon synlig. |
| `SourcesOneColumnInteractionTest` | 5 | Xtream-formulär, M3U-formulär, demo, öppna + ta bort profil, DPAD ned till profilkortet (411×560). |
| `SourcesWelcomeDpadTest` | 2 | DPAD ned från M3U till demoknappen i radbruten layout; OK öppnar demon. |

Hela sviten:

- Körning 1 (med `assembleDebug`): **83 klasser / 592 tester, 0 fel, 0 errors** (2 min 16 s).
- Körning 2 (påtvingad omkörning med `--rerun`, `--no-build-cache`): **83 klasser / 592 tester,
  0 fel, 0 errors** (2 min 9 s).

Inga timeouts har höjts och inga tester har hoppats över. Den enda omkörningen under arbetet gällde
ett nytt test som föll (`dpad walks from the actions down to the profile card`): orsaken var att
startskärmens initialfokus vid 411 dp landar på en annan åtgärd än M3U, inte applikationsfel – testet
sätter nu fokus explicit och går ned därifrån.

## Emulatorresultat

Telefon `emulator-5554` (fysisk 1080×2400 @ 420 dpi):

| Fönster | Layout | Profilkort / `Ta bort` | Mobilflikar |
| --- | --- | --- | --- |
| 720×1280 @420 → 274×488 dp | en kolumn (rubrik 338 dp, demo slutar 299 dp) | `Ta bort` helt inom fönstret (1171–1214 av 1280 px), 0 svep | Live-TV 14/14 kanaler, Filmer 12/12, Serier 6/6, Sök, Inställningar ✔ |
| 900×1600 @420 → 343×610 dp | en kolumn (344 / 305 dp) | helt inom fönstret, 0 svep | alla fem flikar ✔ |
| 800×1280 @320 → 400×640 dp | en kolumn (291 / 252 dp) | helt inom fönstret, 0 svep | alla fem flikar ✔ |
| 1080×2400 @420 → 411×914 dp | en kolumn (285 / 246 dp) | `Ta bort` tryckt: profilen försvann, kontrollen försvann, tomt läge "Inga profiler ännu" ✔ | (flikarna verifierade på de tre andra storlekarna) |

Inga `OVERFLOW-RIGHT`, `OVERFLOW-BOTTOM` eller `ZERO-SIZE`-flaggor i någon dump.

TV `emulator-5558` (1920×1080 @ 320 dpi):

| Fönster | Layout | Demon | DPAD → OK → BACK |
| --- | --- | --- | --- |
| 1920×1080 → 960×540 dp | två kolumner, profil 528–912 dp, välkomst 48–496 dp | synlig utan skroll (227–244 dp) | 1× DOWN → fokus på demon → OK: demo med 5 kanaler → BACK: startskärm med profiler och demo ✔ |
| 1920×750 → 960×375 dp | två kolumner, samma bredder | synlig utan skroll (227–244 dp) | samma resultat ✔ |
| 1920×600 → 960×300 dp | två kolumner, samma bredder | synlig utan skroll (207–224 dp) | samma resultat ✔ |

`wm size`/`wm density` återställdes efter varje kombination.

## APK

- Fil: `app/build/outputs/apk/debug/app-debug.apk`
- Storlek: **17 064 834 byte**
- SHA-256: `798f1578b9e693110c3ee6e7a965eabc1a56f2dbe25dab29ec8cd643c54acf58`
- `versionCode` **5**, `versionName` **"2.0.0"** (oförändrade)
- Signeringscertifikat: `CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE`,
  SHA-256 `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944`
  (samma nyckel som tidigare faser)

## Git

- HEAD är kvar på `2914281` ("Hide the phone player overlay until the viewer taps").
- **Inga commits, inga pushar** har gjorts. Ändringarna ligger som arbetskopia/untracked filer,
  tillsammans med de tidigare fasernas ej incheckade arbete.

## Avvikelser och observationer

1. **`SourcesWelcomeDpadTest` bytte fönster.** Vid 800 dp bredd är layouten nu en kolumn enligt den
   nya regeln, och Robolectrics stub-typsnitt gör varje åtgärd ~62 dp bred, så tre åtgärder delar rad
   i varje realistiskt fönster. Klassen kör därför på 228 dp (den bredd där åtgärderna faktiskt
   radbryts) och bevisar DPAD-vägen ned till demon; TV:ns tvåkolumns-DPAD verifieras på emulatorn.
2. **Höjdmätningen av `Ta bort`** görs i JVM-testet på knappnoden (≥ 46 dp). uiautomator exponerar
   bara textnoden (16 dp hög) på emulatorn, så där verifieras i stället att kontrollen ligger helt
   inom fönstret och att ett tryck tar bort profilen.
3. **Profilkolumnens kortbredd** ändras inte av den nya andelen: `widthIn(min = 380.dp)` band aldrig
   och har tagits bort; korten fyller profilkolumnen och behåller sina funktioner (öppna, `Ta bort`).
4. Vid 960×375 och 960×300 dp ryms demon utan skroll på TV:n; skrollbanan för riktigt låga fönster
   täcks av `SourcesWelcomeScrollTest` (375/350 dp) och av enkolumnstesterna (274×400 dp).
