# Fas 9.7c – diagnostik av DPAD-UP i profilskärmen

Ren diagnostik. Ingen produktionskod, inga tester, ingen APK och ingen Git-historik har ändrats. Inga
temporära ingrepp gjordes i appen – all mätning skedde utanför den, med
`artifacts/qa/fas97c/diag.py` (nytt mätverktyg) mot den installerade APK:n.

## Underlag

- APK: `798f1578b9e693110c3ee6e7a965eabc1a56f2dbe25dab29ec8cd643c54acf58` (17 064 834 byte, byggd
  11:01 i fas 9.7, oförändrad).
- Telefon `emulator-5554` (1080×2400, 420 dpi) och TV `emulator-5558` (1920×1080, 320 dpi),
  `wm size`/`wm density` för de fönster som anges och återställda efteråt.
- Varje mätpunkt: fokusnodens bounds före och efter tryckningen, plus ett **OK-test** – efter UP
  trycks OK och man ser vilken åtgärd som faktiskt körs. Det skiljer "fokus flyttades" från "bara
  uiautomators flagga är gammal".

## Reproduktion av fokusvägarna

Fokus före → efter, med bounds i px. Alla körningar på startskärmen om inte annat anges.

### Telefon 274×400 dp (720×1050 px @ 420 dpi), enkolumnslayout

| Väg | Före | Efter | Resultat |
| --- | --- | --- | --- |
| 1. M3U → DOWN → demo | `Lägg till M3U/M3U8` 31,549–499,682 | `Öppna demokanaler` 31,691–496,824 | **DOWN fungerar** |
| 1b. demo → UP | `Öppna demokanaler` 31,691–496,824 | oförändrad, samma box | **UP flyttar inte fokus** |
| 1c. OK efter UP | – | demon öppnades (`Demo – HLS`, `Demo – Film (MP4)`) | fokus låg kvar på demon |
| 2. demo → DOWN → profilkort | `M3U-spellista` 35,762–431,987 | samma | **DOWN fungerar** |
| 2b. kort → UP | `M3U-spellista` 35,762–431,987 | oförändrad | **UP flyttar inte fokus** |
| 2c. OK efter UP | – | M3U-profilen öppnades | fokus låg kvar på kortet |
| 3. kort → RIGHT → `Ta bort` | `Ta bort` 439,809–684,942 | – | **RIGHT fungerar** |
| 3b. `Ta bort` → UP | `M3U-spellista` 35,760–431,987 | – | **UP fungerar** (samma `Row`) |
| 4. M3U → UP | `Lägg till M3U/M3U8` 31,549–499,682 | oförändrad | **UP når inte Xtream** |
| 4b. OK efter UP | – | M3U-dialogen öppnades | fokus låg kvar på M3U |
| extra: kort 2 → UP | `M3U-spellista` (rad 2) | oförändrad | **UP når inte kort 1** (två profiler) |

DOWN-kedjan med två profiler fungerar hela vägen (M3U → demo → kort 1 → kort 2), medan UP från
kort 2 inte flyttar fokus till kort 1.

### Telefon 411×914 dp (1080×2400 px @ 420 dpi), enkolumnslayout

- M3U 549,416–1017,549 → DOWN → demo 31,558–496,691 → UP → **oförändrad**.
- Kort 35,76x–431,987 → UP → **oförändrad**.

### Demoskärmen (BrowseScreen, `LazyColumn`/`LazyVerticalGrid`) – kontroll

- Kort 91,617–697,749 (`Demo – Film (MP4)`) → UP → **`‹ Tillbaka` 77,189–357,322**.

UP *fungerar* alltså på en annan skärm i samma app på samma emulator, men hoppar över kortet
närmast ovanför och landar på toppraden utanför listan.

### TV 960×540 dp (1920×1080 px @ 320 dpi), tvåkolumnslayout

| Väg | Före | Efter | Resultat |
| --- | --- | --- | --- |
| 5a. M3U → DOWN → demo | `Lägg till M3U/M3U8` 488,312–850,412 | `Öppna demokanaler` 87,420–451,520 | DOWN fungerar |
| 5b. demo → UP | demo 87,420–451,520 | oförändrad | **UP flyttar inte fokus** |
| 5c. OK efter UP | – | demon öppnades (5 kanaler) | fokus låg kvar på demon |
| 5d. demo → DOWN | demo | oförändrad | inget fokusobjekt under demon – förväntat |

**Felet finns i båda layouterna.** Det sitter i välkomstkolumnen, som är identisk i de två lägena
(`Modifier.weight(1f).verticalScroll(...)` med `FlowRow` för åtgärderna). Enkolumnsläget har
dessutom profillistan i samma skrollbehållare, så där saknar även profilkorten en UP-väg.

## Vad mätningen utesluter

- **Inte enbart en gammal flagga i uiautomator:** OK-testet visar att den åtgärd som låg fokuserad
  före UP också körs efter.
- **Inte skrollning:** ordmärkets position (`wordmark top`) är oförändrad efter UP i alla körningar,
  dvs varken fokus eller skrollposition rör sig. Det är alltså inte "fokus flyttades men blev
  osynlig" och inte "fokus stannade men behållaren skrollade".
- **Inte en återvändsgränd i skrollbehållaren som sådan:** UP fungerar från `Ta bort` till
  profilkortet, och båda ligger i samma `verticalScroll`.

## Rotorsak

Kombinationen av mätningarna ger en exakt, reproducerbar beskrivning:

1. **UP når bara syskon i samma `Row`.** `Ta bort` → profilkortet fungerar (samma `Row` i
   `SourceRow`), medan UP mellan två profilkort (två rader i samma `Column`), mellan åtgärdsknapparna
   i samma `FlowRow` och från kortet upp till demon inte flyttar fokus alls. DOWN tar sig däremot
   över samma gränser (FlowRow → Column → profilrader).
2. **Alla fokusbara objekt på startskärmen ligger i samma skrollbehållare**, och de tänkta
   UP-målen ligger alltid i en *annan förälder* än den fokuserade noden (`FlowRow` för åtgärderna,
   `Column` för profilraderna, `LazyColumn` i tvåkolumnsläget). UP-sökningen har därför ingen
   destination, Compose lämnar fokus orört och tangenten faller vidare till plattformen.
3. **Appkoden har ingen fokusstyrning på skärmen.** Genomsökning av `app/src/main` visar att
   `focusGroup`, `focusRestorer`, `focusProperties` och `onPreviewKeyEvent`/`onKeyEvent` bara
   förekommer i `XtreamLoginDialog`, `TvTextField`, `LivePane`, `LibraryScreen`, `PlayerScreen` och
   `MediaCard` – inte i `SourcesScreen`, `ProfileList`, `SourceRow`, `FocusableTile` eller `TvButton`.
   `SourcesScreen` använder `FocusRequester` bara för startfokus (`m3uFocus`, annars `xtreamFocus`)
   och för att återställa fokus efter en dialog.
4. **Skrollbehållaren i Compose 1.7.0 konsumerar inte piltangenter.** Ur den installerade AAR:en
   (`androidx.compose.foundation:foundation-android:1.7.0`, `javap` på `ScrollableNode`):
   `onKeyEvent` hanterar bara `PageUp`/`PageDown`, `onPreKeyEvent` returnerar `false`, och
   `applyFocusProperties(FocusProperties)` sätter `canFocus = false` på behållarens
   innehålls-fokustarget. `Modifier.verticalScroll` lägger alltså ingen egen UP-logik – den enda
   effekten är att innehållet får ett icke-fokuserbart fokustarget ovanpå sig, plus
   `BringIntoViewResponderNode` för fokusskrollning.
5. **Kodbasen har redan mött samma asymmetri och löst den manuellt:** `XtreamLoginDialog` sätter
   `focusProperties { up = ... }` på sina knappar och `TvTextField` mappar `Key.DirectionUp/Down` i
   `onPreviewKeyEvent` – båda ligger i `verticalScroll`-behållare. Startskärmen har ingen sådan
   uppkoppling, vilket är varför felet syns just där.

**Det som är fullt utrett:** att UP inte flyttar fokus, att det gäller båda layouterna, att DOWN
fungerar, att ingen appkod fångar tangenten, att skrollbehållaren inte konsumerar piltangenter, och
att UP bara lyckas mellan syskon i samma `Row`.

**Det som inte är fullt utrett:** den exakta interna anledningen till att Compose:s 2D-sökning
lyckas nedåt men inte uppåt över föräldragränser på den här skärmen. Det kräver instrumentering inuti
`FocusOwnerImpl`/`FocusSearch` (tillfällig kod i appen), vilket denna fas inte tillåter. Slutsatsen
ovan räcker för att peka ut var felet ska åtgärdas, och den föreslagna åtgärden kringgår mekanismen
på samma sätt som dialogerna redan gör.

## Föreslagen lösning (ingen implementerad)

### A. Explicit fokuskedja med `focusProperties` – rekommenderad, minsta säkra ändring

Ge startskärmens kontroller uttalade UP/DOWN-destinationer med `FocusRequester`, precis som
`XtreamLoginDialog` gör i dag:

```
Xtream ⇄ M3U ⇄ demo ⇄ första profilkortet ⇄ (rad 2) ⇄ …
Ta bort  up = sitt eget kort,  kort  up = demo (första raden)
```

- **Korrekt DPAD-navigation:** ja, för alla vägar som rapporten namnger; kan byggas generisk per rad
  med `sources.forEachIndexed` + `remember`-ade requesters om man vill ha hela listan.
- **Fokusåterställning efter skrollning:** oförändrad – `verticalScroll` behåller sin
  `bringIntoView`, så framskrollning fungerar som i dag.
- **Risk för TV-navigationen:** låg. Vänster/höger mellan kolumnerna rörs inte; kedjan ska bara
  sättas på välkomstkolumnen och profilraderna, och TV:ns tvåkolumnslayout använder samma
  `Welcome`-komposit.
- **Risk för fel kolumn/kontroll:** låg–medel. Ketten måste peka rätt även när listan är tom (då ska
  `demo.down` vara `Default`), och när en profil tas bort.
- **Gemensamma komponenter:** inga. `TvButton`/`FocusableTile` lämnas orörda (destinationerna sätts
  utifrån via `Modifier.focusProperties`), så biblioteket, spelaren och TV-panelen påverkas inte.

### B. `onPreviewKeyEvent` på skärmens skrollbehållare

Fånga `Key.DirectionUp` på sidans `Column` och kör `focusManager.moveFocus(FocusDirection.Up)`
(endast när fokus ligger i åtgärds- eller profildelen), annars `false`.

- **Korrekt DPAD-navigation:** ja, men bara om `moveFocus(Up)` i praktiken gör en annan sökning än
  den som redan misslyckas – sannolikt krävs ändå en requesterkedja, varför B i praktiken glider
  över i A.
- **Risk för TV-navigationen:** medel. En tangentmappning högt i trädet kan stjäla UP från textfält
  och dialoger om den placeras fel.
- **Gemensamma komponenter:** inga, men en global tangenthanterare på skärmen är svårare att
  resonera om än fyra destinationer.

### C. Byt sidans `verticalScroll` mot en `LazyColumn`

Samma typ av behållare som `BrowseScreen`/`LivePane`, där upp/ned fungerar bättre: en item för
välkomstinnehållet och en item per profil.

- **Korrekt DPAD-navigation:** troligen ja och generisk, men inte verifierad i denna fas (UP inne i
  den lazy listan på demoskärmen hoppade över kortet ovanför – så lazy containers är inte heller
  felfria).
- **Risk för TV-navigationen:** högst. Det rör fas 9.5-lösningen (en enda skroll för sidan,
  `TrustNote` utanför och bottenankrad, `FlowRow`-höjd, skrolläge) och kräver omkörning av hela
  9.5- och 9.7-sviten samt ny emulatorverifiering.
- **Gemensamma komponenter:** inga, men strukturen på skärmen ändras.

**Rekommendation:** A (den minsta säkra ändringen), med C som separat utredning om man vill ha en
generisk lösning. A kringgår exakt samma mekanism som `XtreamLoginDialog` och `TvTextField` redan
kringgår och rör varken delade komponenter eller 9.5-skrollen.

## Tester som bör kompletteras

- `SourcesWelcomeDpadTest` (finns): lägg till `UP` från demo → M3U, `UP` från M3U → Xtream, och
  motsvarande på 960×540 dp i tvåkolumnsläget. Klassen trycker i dag bara `DOWN` och `DirectionCenter`
  – därför har sviten varit grön.
- `SourcesOneColumnInteractionTest` (finns): `UP` från profilkortet → demo på 411×560 dp.
- Ny `SourcesDpadOrderTest`: två sparade profiler (UP rad 2 → rad 1), `Ta bort` → UP → kortet,
  samt fokusläget efter borttagning (ska hamna på `Lägg till Xtream Codes`, vilket redan är mätt).
- `SourcesResponsiveLayoutTest` (finns): oförändrad; den mäter layout, inte fokusvägar.

## Bekräftelse

- Inga filer under `app/` har ändrats (kontrollerat med `find app -newermt` efter fasens start:
  tomt resultat). Inga tester, ingen APK, inget manifest, inga beroenden, ingen signering.
- APK:n är orörd: 17 064 834 byte, SHA-256 `798f1578…`, tidsstämpel 11:01.
- Git: HEAD kvar på `2914281`, inget staging-innehåll, inga commits eller pushar.
- Inga temporära ändringar i appen behövde tas bort – diagnostiken kördes helt via ADB. Nya filer:
  `artifacts/qa/fas97c/diag.py`, XML/PNG-dumpar under `artifacts/qa/fas97c/` och denna rapport.
- Enhetstillstånd: telefonemulatorn har nu två sparade M3U-profiler (`M3U-spellista` ×2) från
  mätningen; `wm size`/`wm density` är återställda på båda emulatorerna.
