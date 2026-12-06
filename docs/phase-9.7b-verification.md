# Fas 9.7b – kompletterande verifiering före godkännande

Ren verifieringsfas. Ingen produktionskod, inga tester, ingen APK, inget manifest, inga beroenden,
ingen signering och ingen Git-historik har ändrats. Endast mätverktyget
`artifacts/qa/fas97b/verify.py`, XML/PNG-dumpar under `artifacts/qa/fas97b/` och denna rapport är
nya.

## APK:n som verifierades

Samma fil som i fas 9.7, installerad på båda emulatorerna och hämtad tillbaka från dem:

```
$ adb -s emulator-5554 shell pm path com.northstream.tv   -> /data/app/.../base.apk
$ adb -s emulator-5554 pull ... && sha256sum
798f1578b9e693110c3ee6e7a965eabc1a56f2dbe25dab29ec8cd643c54acf58
$ adb -s emulator-5558 ... samma
798f1578b9e693110c3ee6e7a965eabc1a56f2dbe25dab29ec8cd643c54acf58
```

Byggfilen lokalt har samma storlek (17 064 834 byte), samma hash och tidsstämpel `11:01` från
fas 9.7 – inget har byggts om.

## Emulatorinställningar och dp-mått

| Etikett | Fönster (`wm size`) | Densitet | dp | App-yta (faktisk) |
| --- | --- | --- | --- | --- |
| `n1-1080x2400-200` | 1080×2400 | 200 | 864×1920 | 1080×2400 px |
| `n2-2400x1080-420` | 2400×1080 | 420 | 914×411 | 2400×1080 px |
| `n3-600x1200-420` | 600×1200 | 420 | 229×457 | 600×1200 px (scroll 516×1073 px) |
| `n4-600x875-420` | 600×875 | 420 | 229×333 | 600×875 px (scroll 516×749 px) |
| `m274x400-*` | 720×1050 | 420 | 274×400 | 720×1050 px (scroll 636×924 px) |
| `n0*-720x1280-420` | 720×1280 | 420 | 274×488 | **720×1217 px = 274×463 dp** (63 px navigeringsfält) |

`wm size`/`wm density` återställdes till fysisk storlek (1080×2400 respektive 1920×1080) efter
mätningarna.

## Resultat per fönster

Alla bounds är uiautomator-bounds omräknade med den densitet enheten rapporterade.

### 864×1920 dp (`n1`) – touch, två kolumner ✔

- Gren: **TWO COLUMNS**. Ordmärke 48,150–346,200 dp; underrubrik och alla tre etiketter i full
  längd (`Lägg till Xtream Codes` 70,275–212,291 dp, `Lägg till M3U/M3U8` 266,275–397,292 dp,
  `Öppna demokanaler` 70,330–198,346 dp). Ingen etikett klipps.
- Profilkolumn: rubrik `Dina profiler` 470,150–807,170 dp → kolumnen börjar på 470 dp, dvs
  välkomstkolumnen är 470 − 32 − 48 = **390 dp** och profilkolumnen 345,6 dp. Ingen undanträngning.
- `Ta bort`-box 90×48 dp. Flaggor: inga. Skärmbild: `artifacts/qa/fas97b/n1-1080x2400-200/01-start.png`.

### 914×411 dp (`n2`) – touch, två kolumner med låg höjd ✔

- Gren: **TWO COLUMNS**. Ordmärke 48,72–347,121 dp; demo 70,251–195,267 dp; profilrubrik
  501,72–858,92 dp (välkomstkolumn 500,4 − 32 − 48 = **420 dp**).
- Demon ligger inne i välkomstkolumnens skrollviewport (48,72–415,325 dp) – synlig utan skroll.
- DPAD (`n2b-cross`): startfokus `Lägg till M3U/M3U8` → **DOWN → `Öppna demokanaler`** (44,234–221,285 dp,
  helt innanför fönstret) → RIGHT → `Lägg till Xtream Codes` → RIGHT → `Lägg till M3U/M3U8` →
  DOWN → demo. Fokus hamnar aldrig utanför fönstret och inget fokusobjekt klipps.
- `Ta bort`-box 89×48 dp. Flaggor: inga.

### 229×457 dp (`n3`) – touch, en kolumn ✔

- Gren: **ONE COLUMN**. Före skroll: ordmärke, tre åtgärder, `Dina profiler`-rubrik och noten –
  profilkortet ligger under vikningen.
- Efter **1 svep**: kortet och `Ta bort` (325,858–558,984 px = **48 dp** högt) fullt synliga,
  noten och etiketten `M3U/M3U8` med. Flaggor: inga.
- Skärmbilder: `n3-600x1200-420/01-before.png`, `02-after-swipe-1.png`.

### 229×333 dp (`n4`) – touch, en kolumn ✔

- Före skroll: bara ordmärke, underrubrik och de tre åtgärderna – profillistan syns inte alls
  (`Dina profiler` ligger under vikningen).
- Efter 1 svep: `Dina profiler`, noten och kortets överkant. Efter 2 svep: hela kortet och
  `Ta bort` (**48 dp**), namn och URL ellipsiserade (`M3U-sp…`, `http://10.0.2.…`) – avsiktligt
  `maxLines = 1` + `Ellipsis`, inget klipps av layouten och inga flaggor.
- Skärmbilder: `n4-600x875-420/01-before.png`, `02-after-swipe-1.png`, `03-after-swipe-2.png`.

## 274×400 dp – det prioriterade fallet: fullt användbart ✔

Fönster 720×1050 px @ 420 dpi, app-yta 720×1050 px, sidans skroll 636×924 px (242×352 dp).

**Före skroll** (`m274x400-scroll/01-before.png`): ordmärke 16,40–229,75 dp; `Lägg till Xtream
Codes` 38,172–179,189; `Lägg till M3U/M3U8` 35,226–167,243; `Öppna demokanaler` 38,280–163,297;
`Dina profiler` 16,336–250,355; noten börjar 374 dp. Profilkortet syns inte – det ligger under
vikningen, precis som fas 9.6 beskrev, men det finns nu i kompositionen och går att skrolla fram.

**Efter ett svep** (`m274x400-scroll/02-after-swipe.png`):

| Element | Bounds | dp |
| --- | --- | --- |
| Profilkort (klickbar yta) | 42,659–424,882 px | 146×85 dp |
| Badge `M3U/M3U8` | 92,699–236,727 px | inom kortet |
| Namn `M3U-spellista` | 74,756–355,808 px | inom kortet |
| URL `http://10.0.2.2:8089/qa.m3u` | 74,813–392,850 px | inom kortet (ellipsiseras visuellt, klipps inte) |
| **`Ta bort` (klickbar box)** | **445,708–678,834 px** | **88,8 × 48,0 dp** |

`Ta bort` har alltså 48 dp användbar höjd (kravet är ≥ 46 dp) och ligger helt inom fönstret.
Notera att mätningen i fas 9.7 på 274×488 avläste **33 dp** för samma knapp: där låg raden delvis
under skrollportens kant (ytterligare 34 px fanns under vikningen), och uiautomator rapporterar då
den klippta boxen. Efter skroll – eller efter att fokus förts dit – är boxen 48 dp.

**Touch:** tryck på `Ta bort` i det skrollade läget tog bort profilen (profilen och kontrollen
försvann, tomt läge `Inga profiler ännu` visades).

**DPAD** (`m274x400-dpad2`, `m274x400-delete-ok`, `m274x400-up`):

| Steg | Fokus | Box |
| --- | --- | --- |
| start | `Lägg till M3U/M3U8` | 209–260 dp |
| DOWN | `Öppna demokanaler` | 263–314 dp |
| DOWN | profilkortet `M3U-spellista` | 290–376 dp (sidan skrollas fram kortet) |
| RIGHT | `Ta bort` | 167,309–261,359 dp (94×50 dp) |
| UP | profilkortet igen | 290–376 dp |
| OK (på `Ta bort`) | raden tas bort, fokus flyttas till `Lägg till Xtream Codes` | 38–88 dp |
| DOWN efter borttagning | `Lägg till M3U/M3U8` | 92–142 dp |

Alltså: alla tre välkomståtgärder nås först, profilkortet nås genom både skroll och DPAD, `Ta bort`
nås med RIGHT och har 50 dp fokuserad box, och efter borttagningen står fokus på en levande kontroll
– aldrig på ett objekt som inte längre finns.

## Hur skrollning och fokus hanteras i koden

Läst i `SourcesScreen.kt` (grenarna i `SourcesScreen` samt `ProfileList`/`SourceRow`):

- **Enkolumnsläget äger sidan en enda skroll.** `Column(Modifier.fillMaxSize().padding(horizontal
  = Space.lg).verticalScroll(rememberScrollState()).padding(vertical = Space.lg))` innehåller både
  `Welcome(...)` och `ProfileList(..., scrollable = false)`. `ProfileList` ritar då en vanlig
  `Column` med `sources.forEach { SourceRow(...) }` i stället för `LazyColumn` – det finns alltså
  **ingen andra vertikal skrollbehållare** i den kompakta layouten, varken nästlad eller
  konkurrerande. Listan är inte statisk: varje rad är en `FocusableTile` (klickbar + fokuserbar) och
  en `TvButton` (klickbar + fokuserbar), och sidans skroll gör hela innehållet nåbart.
- **Tvåkolumnsläget har två skrollbärare sida vid sida, inte inuti varandra.** Välkomstkolumnen har
  `Modifier.weight(1f).verticalScroll(rememberScrollState())` (fas 9.5) och profilkolumnen får
  `ProfileList` med `scrollable = true`, dvs en `LazyColumn` med `Modifier.weight(1f)` i en kolumn
  med `fillMaxHeight()`.
- **Fokus.** Ingen egen fokuslogik i listan: fokus följer Compose standard (fokuserbara
  `clickable`+`focusable`-noder, 2D-sökning mellan dem) och den skrollbara behållarens inbyggda
  `bringIntoView` – det syns i mätningarna som att kortet skrollas fram när DOWN för fokus till det
  och att fokusboxen alltid ligger inom fönstret. `FocusRequester` används bara för startfokus
  (`m3uFocus`, annars `xtreamFocus`) och för att återställa fokus till åtgärderna när en dialog
  stängs (`requestFocusWhenReady()`).
- **Borttagning.** `SourceRow` försvinner ur kompositionen när listan töms på posten. Compose flyttar
  då fokus till närmaste levande kandidat (mätt: `Lägg till Xtream Codes`). Ingen kod begär
  uttryckligen fokus efter borttagning, vilket är varför en **touch**-borttagning (där ingen nod var
  fokuserad) lämnar skärmen utan fokusring tills nästa knapptryck.

## Rotation och ändrad fönsterstorlek

`r1-rotation` (telefonen): 1080×2400@420 → 2400×1080@420 → 1080×2400@420.

| Steg | dp | Gren | `Ta bort` | Flaggor |
| --- | --- | --- | --- | --- |
| 1 | 411×914 | ONE COLUMN | 89×48 dp | inga |
| 2 | 914×411 | TWO COLUMNS | 89×48 dp | inga |
| 3 | 411×914 | ONE COLUMN | 89×48 dp | inga |

`r2-tablet-to-phone`: 1080×2400@**200** (864×1920) → 1080×2400@**420** (411×914) → tillbaka till 200.

| Steg | dp | Gren | `Ta bort` | Fokus |
| --- | --- | --- | --- | --- |
| 1 | 864×1920 | TWO COLUMNS | 90×48 dp | `Lägg till M3U/M3U8` |
| 2 | 411×914 | ONE COLUMN | 89×48 dp | `Lägg till M3U/M3U8` |
| 3 | 864×1920 | TWO COLUMNS | 90×48 dp | `Lägg till M3U/M3U8` |

- Rätt gren väljs vid varje storleksändring, inga kontroller klipps (inga flaggor), ingen krasch
  (`logcat -b crash` tomt, processen lever).
- Efter recreation startar fokus om på `Lägg till M3U/M3U8` (startfokusets `LaunchedEffect` körs om).

**Navigation after Activity recreation.** Den bevaras, den återgår inte till profillistan:

- Telefon (`nav-recreation`): öppna `M3U-spellista` (M3U-profil) → kanalskärmen med
  `‹ Tillbaka`/felkort → storleksändring till 2400×1080 → **fortfarande samma profilskärm** →
  tillbaka till 1080×2400 → fortfarande samma skärm.
- TV (`tv-recreation`): startskärm → RIGHT till profilkortet → OK → biblioteket (`Favoriter`,
  `Kanaler (1)`, …) → `wm size 1920x750` (recreation) → **fortfarande biblioteket** → `wm size reset`
  → fortfarande biblioteket.

Jag kunde alltså inte reproducera ett fall där appen hamnar tillbaka på startskärmens profillista
efter recreation; navigationen ligger kvar där användaren var. Inget ändrades i denna fas.

## Kvarstående begränsningar (oförändrade, rapporterade – inte åtgärdade)

1. **UP från profilraden i enkolumnsläget flyttar inte fokus uppåt.** Från profilkortet på 274×400 dp
   gör tre UP-tryck varken att fokus flyttas till `Öppna demokanaler` eller att sidan skrollar;
   DOWN/RIGHT/LEFT och OK fungerar, och samma sak syns i tvåkolumnsläget på 914×411 dp där UP från
   demon inte lämnar demon. Fokus fastnar alltså inte i en återvändsgränd för touch (sidan skrollas
   med svep), men en D-pad-användare i den kompakta layouten kan inte gå uppåt igen med UP.
2. **Touch-borttagning lämnar ingen fokusring** (ingen nod var fokuserad när raden försvann); första
   piltryck återställer fokus. Vid borttagning med OK på fjärrkontroll flyttas fokus direkt till
   `Lägg till Xtream Codes`.
3. **Namn och URL ellipsiseras** vid 274 dp och 229 dp (`maxLines = 1`, `TextOverflow.Ellipsis`).
   Fullständig information finns kvar i profilen; texten klipps inte av layouten och ingen
   overflow-flagga utlöses.
4. uiautomator-dumpar tagna direkt efter start kan visa "ingen fokuserad nod" innan startfokusets
   `LaunchedEffect` hunnit köra; nästa dump visar korrekt fokus (mätt, inte en defekt).

## Bekräftelse

- Inga ändringar i `app/src/main`, `app/src/test`, `app/build.gradle.kts`, `AndroidManifest.xml`,
  resurser eller signering. Inga nya beroenden.
- Ingen ny APK: byggfilen är orörd (17 064 834 byte, SHA-256 `798f1578…`, mtime `11:01`), och båda
  emulatorerna kör exakt den APK:n (hash hämtad från enheterna).
- Git: HEAD kvar på `2914281`, inga commits, inga pushar, inga staging-ändringar.
- Nya filer i denna fas: `artifacts/qa/fas97b/verify.py`, XML/PNG-dumpar under `artifacts/qa/fas97b/`
  och denna rapport.
