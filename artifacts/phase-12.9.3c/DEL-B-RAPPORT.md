# Fas 12.9.3C, del B – V2 + V6

Omfattning: endast V2 (UP från gruppfiltret/kanalsökfältet) och V6 (RIGHT från gruppfiltret).
Utgångspunkt: arbetskopian efter godkänd del A (V1 + V4). Ingen commit, ingen push, ingen release.

## 1. Ändrade filer (endast del B)

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/components/TvTextField.kt` | Ny valfri parameter `rightFocus: FocusRequester? = null`. Fältet lämnar RIGHT till det namngivna innehållet när det inte skrivs i. Satt värde ger också `focusProperties { right = … }`. Utan `rightFocus` är beteendet exakt som förut (Xtream/M3U-dialoger, katalog- och sökfilter, IME, caret). |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | Tre nya `FocusRequester`: `headerStarFocus` (kanalhuvudets stjärna), `searchFocus` (kanalsökfältet), `contentFocus` (första kanalraden). Stjärnan får `up = searchFocus`; sökfältet får `rightFocus = contentFocus`; gruppfiltret får `rightFocus = contentFocus`; `LiveChannelCell` får `contentFocusModifier` som sätts på rad 0. |
| `app/src/test/java/com/northstream/tv/ui/LiveFocusPathTest.kt` | Ny: 7 regressionstester (V2, V6, LEFT tillbaka, DOWN, V1- och V4-skydd via befintliga klasser). |
| `artifacts/phase-12.9.3c/del_b*.py` | Granskningsskript för emulatorn (endast tangenttryck och skärmläsning). |

Ingen ändring i `PlayerScreen.kt`, `GroupOrder.kt`, `GroupFavoriteStar.kt`, favoritordning, gruppsortering, spelarkontroller, uppspelning, touch eller IME. Ingen versionshöjning, inget applicationId, ingen signering.

## 2. V2 – rotorsak och lösning

Rotorsak (mätt): kanalsökfältet är ett ensamt `TvTextField` utan namngivna grannar. Dess UP går via `focusManager.moveFocus(Up)` och hamnar geometriskt på kanalhuvudets stjärna `[1756,123][1852,219]`. Stjärnan ligger överst i panelen och hade ingen UP-granne, så nästa UP gav ingenting: återvändsgränd.

Lösning: stjärnan och sökfältet namnger varandra.
* `LiveChannelHeader` får `starFocus` och `upFocus`; stjärnan får `.focusRequester(starFocus).focusProperties { up = upFocus }`.
* `GroupColumnControls` får `searchFocus`; sökfältet får `.focusRequester(searchFocus)`.

Resultat: UP från sökfältet → stjärnan, UP från stjärnan → sökfältet. Sluten slinga, ingen återvändsgränd, stjärnan fortfarande nåbar med DPAD. Gruppfiltrets egen UP (`upFocus = channelDownFocus`) är oförändrad och går till "▼ Channel down".

## 3. V6 – rotorsak och lösning

Rotorsak (mätt): RIGHT i ett `TvTextField` äts av caret-logiken. Fältet lämnade aldrig ifrån sig RIGHT, och när det väl släppte (vid textens slut) valde den geometriska sökningen närmaste nod till höger, vilket var "Hide info" `[421,518][633,618]` i samma kolumn.

Lösning: `rightFocus` i `TvTextField`.
* Fältet begär fokus på det namngivna målet i preview-passet (annars hinner `BasicTextField` ta tangenten).
* Bara när fältet **inte** skrivs i (`!editing`): caret behåller RIGHT under skrivning, så IME och textredigering är oförändrade.
* Målet är `contentFocus`, satt på första kanalraden.

Teknisk detalj som kostade en felsökning: en `focusRequester` hittar bara ett fokuserbart mål **inuti** sin egen kedja. Låg den efter `.clickable(...)` (som är radens fokusmål) gjorde `requestFocus()` ingenting. Därför sätts `contentFocusModifier` före `.clickable`, medan radens egen tagg och `firstChannelFocus` ligger kvar där de låg. `firstChannelFocus` (fokus vid öppning) är orörd.

LEFT tillbaka: från kanalraden går LEFT till kolumnens kontroll på samma höjd (t.ex. "Sort: A–Z"), sedan vidare till navigeringsraden. Ingen fokusfälla, inget hopp till "Hide info".

## 4. Nya tester

`LiveFocusPathTest` (Robolectric, `sv-w960dp-h540dp`, 960×540 dp = 1920×1080@320):

1. `upFromTheGroupFilterReachesTheChannelKey` – UP från gruppfiltret → `live_info_next`.
2. `upFromTheChannelSearchReachesTheHeaderStar` – stjärnan fortfarande nåbar.
3. `upFromTheHeaderStarComesBackIntoTheColumn` – UP från stjärnan → sökfältet (ingen återvändsgränd).
4. `rightFromTheGroupFilterReachesTheChannelList` – RIGHT → `live_channel_xt_1`, inte "Hide info".
5. `rightFromTheChannelSearchReachesTheChannelList` – samma för sökfältet.
6. `leftFromTheChannelListReturnsToTheGroupColumn` – LEFT lämnar innehållet, fokus finns kvar.
7. `downFromTheGroupFilterStillReachesAllGroups` – DOWN oförändrad.

V1 skyddas av `LiveGroupStarFocusTest` (8 tester), V4 av `PlayerCloseAccessibilityTest` (17 tester). Båda körs i samma svit, tillsammans med `LiveGroupColumnLargeTextTest` (10 tester) som täcker kolumnens övriga fokusvägar.

## 5. Testresultat (hela sviten)

```
./gradlew --offline :app:testDebugUnitTest
BUILD SUCCESSFUL in 9m 33s
klasser=118  tester=1001  failures=0  errors=0  skipped=0
```

Före del B: 994 tester i 117 klasser. Del B lägger till 7 tester i 1 klass. Inga flakiga tester observerade (sviten körd en gång efter ändringarna; de fyra berörda klasserna körd separat dessförinnan med samma resultat).

## 6. Emulatorresultat

### 1920×1080, density 320, font_scale 1.0 (mock: 28 kanaler, 14 grupper)

Varje rad är startkontroll → tangent → slutkontroll.

**V2 – gruppfiltret**

| Start | Tangent | Slut |
| --- | --- | --- |
| Filter groups… `[240,755][600,851]` | UP | ▼ Channel down `[421,616][633,721]` |
| ▼ Channel down `[421,616][633,721]` | DOWN | Filter groups… `[240,755][600,851]` |
| Filter groups… | DOWN | All groups `[210,840][630,936]` |
| All groups | UP | Filter groups… |

**V2 – stjärnan**

| Start | Tangent | Slut |
| --- | --- | --- |
| Search channel… `[240,247][600,343]` | UP | ☆ `[1756,123][1852,219]` |
| ☆ `[1756,123][1852,219]` | UP | Search channel… `[240,247][600,343]` |
| Home `[6,148][447,248]` | UP | ☆ `[1756,123][1852,219]` (fortfarande nåbar) |

**V6 – RIGHT och LEFT**

| Start | Tangent | Slut |
| --- | --- | --- |
| Filter groups… `[240,755][600,851]` | RIGHT | Kanal 01 A `[676,352][1068,464]` (första kanalraden) |
| Kanal 01 A | LEFT | Sort: A–Z `[202,342][638,442]` |
| Sort: A–Z | LEFT | Movies `[6,340][447,440]` (navigeringsraden) |
| Search channel… `[240,247][600,343]` | RIGHT | Kanal 13 A `[676,352][1068,464]` |
| Kanal 13 A | LEFT | Sort: A–Z `[202,342][638,442]` |

"Hide info" `[421,518][633,618]` är inte längre ett mål för RIGHT från något av fälten.

**V1-regression**

| Start | Tangent | Slut |
| --- | --- | --- |
| Kategori 13 `[210,840][528,936]` | RIGHT | ★ `[528,840][624,936]` (gruppens stjärna) |
| ★ `[528,840][624,936]` | OK | ☆ `[528,756][624,852]` (nästa grupps stjärna, kvar i railen) |

**V4-regression** (mockens strömmar svarar 404, så panelen kommer direkt)

| Start | Tangent | Slut |
| --- | --- | --- |
| Back `[880,730][1041,830]` | UP | Try again `[851,618][1069,718]` |
| Try again | DOWN | Back `[880,730][1041,830]` |
| Back | DOWN | Back (klampar) |
| Back | RIGHT | Back |
| Back | LEFT | Back |
| Back | UP | Try again |

Skärmbilder: `screens/b4-filter-focused.png`, `b4-filter-up.png`, `b4-back-down.png`, `b4-filter-right.png`, `b4-row-left.png`, `b4-col-left.png`, `b2-search-up.png`, `b2-star-up.png`, `b2-search-right.png`, `v1-star.png`, `v1-star-ok.png`, `v4-panel.png`, `v4-state.png`.

### 1280×720, density 213

| Start | Tangent | Slut |
| --- | --- | --- |
| Filter groups… `[160,506][399,569]` | UP | ▼ Channel down `[280,412][421,483]` |
| ▼ Channel down | DOWN | Filter groups… `[160,506][399,569]` |
| Filter groups… | RIGHT | Kanal 01 A `[450,236][710,311]` |
| Kanal 01 A | LEFT | Sort: A–Z `[134,229][425,296]` |
| Search channel… `[160,166][399,229]` | UP | ☆ `[1171,83][1234,146]` |
| ☆ `[1171,83][1234,146]` | UP | Search channel… `[160,166][399,229]` |
| Search channel… | RIGHT | Kanal 01 A `[450,236][710,311]` |

Skärmbilder: `screens/b4-720-filter.png`, `b4-720-filter-up.png`, `b4-720-filter-right.png`, `b4-720-search-up.png`, `b4-720-star-up.png`.
Emulatorn är återställd till 1920×1080@320.

## 7. Begränsningar

* Robolectric saknar fönsterfokus: inget fokuseras automatiskt vid start, så testerna begär fokus explicit på startnoden. Det gör att testet mäter tangentvägen, inte startfokuset.
* Sökfältets UP går fortfarande via den geometriska sökningen (`moveFocus(Up)`), inte via en namngiven granne. Mätt korrekt på båda upplösningarna, men det är geometri, inte en garanti i koden. Gruppfiltrets UP är däremot namngiven (`upFocus`).
* V4 på emulatorn krävde en ström som fallerar; mocken svarar 404 på alla ström-URL:er, så panelen kom via kanalbyte. Panelens beteende är oförändrat av del B (ingen ändring i `PlayerScreen.kt`).
* Endast en full svitkörning efter ändringarna (9m33s). Inga flakiga tester sågs.

## 8. Git

```
HEAD 328a1a0  Release NorthStream TV 2.2.3 with the group favorite focus fix [skip ci]
```

Arbetsträdet innehåller de tidigare, ej committade ändringarna från 12.9.3B och del A (15 modifierade filer, flera nya testfiler). Del B ändrar två källfiler (`TvTextField.kt`, `LivePane.kt`) och lägger till en testfil (`LiveFocusPathTest.kt`).

Ingen commit, ingen push, ingen APK-release, ingen publicering. APK byggdes endast lokalt (`app-debug.apk`) och installerades på emulatorn för verifieringen.

---

# Komplettering: returvägen filter → kanalrad → filter

## C1. Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | Ny `FocusRequester` `filterFocus` på gruppfiltrets `TvTextField` (ny parameter `focusRequester` i `GroupFilterField`). `LiveChannelCell` får `leftFocus: FocusRequester? = null` och `.focusProperties { leftFocus?.let { left = it } }` före `.clickable`. Endast rad 0 får `leftFocus` (`firstRowLeftFocus = filterFocus`); övriga rader får `null` och behåller den geometriska vägen. |
| `app/src/test/java/com/northstream/tv/ui/LiveFocusPathTest.kt` | 3 nya tester (se C2). |

Ingen ändring i V2-kedjan (stjärna ↔ sökfält), i V1, V4, i spelaren, i dialoger eller i IME.

## C2. Nya tester

1. `leftFromTheFirstChannelRowReturnsToTheGroupFilter` – fokus på `live_channel_xt_1`, LEFT → `live_category_filter` har fokus.
2. `theFollowingRowsKeepTheirNaturalLeftAndRight` – fokus på `live_channel_xt_2`: LEFT går till kolumnen (inte till filtret), RIGHT går till `live_fav_xt_2`.
3. `sortIsStillReachableFromTheChannelSearch` – fokus på `live_search`, DOWN → `live_sort`.

Testerna för RIGHT från filtret, V2:s UP-par och DOWN ligger kvar oförändrade.

## C3. Testresultat

```
./gradlew --offline :app:testDebugUnitTest
BUILD SUCCESSFUL in 9m 56s
klasser=118  tester=1004  failures=0  errors=0  skipped=0
```

`LiveFocusPathTest`: 10 tester, 0 fel. Inga flakiga tester observerade.

## C4. Emulator

### 1920×1080, density 320

| Start | Tangent | Slut |
| --- | --- | --- |
| Filter groups… `[240,755][600,851]` | RIGHT | Kanal 01 A `[676,352][1068,464]` |
| Kanal 01 A `[676,352][1068,464]` | LEFT | Filter groups… `[240,755][600,851]` |
| Filter groups… | RIGHT | Kanal 01 A |
| Kanal 01 A | DOWN | Kanal 01 B `[676,468][1068,580]` |
| Kanal 01 B | LEFT | Update now `[202,430][638,530]` |
| Update now | RIGHT | Kanal 01 B |
| Kanal 01 B | RIGHT | ☆ `[1064,476][1160,572]` (radens stjärna) |
| ☆ | LEFT | Kanal 01 B |
| Search channel… `[240,247][600,343]` | DOWN | Sort: A–Z `[202,342][638,442]` |
| Sort: A–Z | UP | Search channel… |
| Search channel… | UP | ☆ `[1756,123][1852,219]` (kanalhuvudets stjärna, V2) |
| ☆ `[1756,123][1852,219]` | UP | Search channel… (V2, ingen återvändsgränd) |

**V1:** Kategori 05 → RIGHT → ☆ `[528,840][624,932]` → OK → fokus på nästa grupps ☆ i railen (Kategori 06), railen visar ringen. Beteendet är detsamma som i del A.

**V4:** panelen "Playback failed" kom via kanalbyte (mocken svarar 404). Back → UP → Try again, Try again → DOWN → Back, DOWN klampar, RIGHT/LEFT stannar kvar. Oförändrat.

### 1280×720, density 213

| Start | Tangent | Slut |
| --- | --- | --- |
| Filter groups… `[160,506][399,569]` | RIGHT | Kanal 01 A `[450,236][710,311]` |
| Kanal 01 A | LEFT | Filter groups… `[160,506][399,569]` |
| Filter groups… | RIGHT | Kanal 01 A |
| Kanal 01 A | DOWN | Kanal 01 B `[450,314][710,389]` |
| Kanal 01 B | LEFT | Hide info `[280,347][421,414]` |
| Search channel… `[160,166][399,229]` | DOWN | Sort: A–Z `[134,229][425,296]` |

Skärmbilder: `screens/c-filter.png`, `c-filter-right.png`, `c-row1-left.png`, `c-720-filter.png`, `c-720-filter-right.png`, `c-720-row1-left.png`, `c-720-search-down.png`.
Emulatorn är återställd till 1920×1080@320.

## C5. Git

```
HEAD 328a1a0  Release NorthStream TV 2.2.3 with the group favorite focus fix [skip ci]
30 poster i git status (samma uppsättning som före kompletteringen)
```

Ingen commit, ingen push, ingen release.

## C6. Begränsning

LEFT off the first row hoppar alltid till gruppfiltret, även om användaren kom in i listan från ett annat håll. Det är det efterfrågade beteendet. Om railen är så långt scrollad att filtret inte är komponerat fallerar fokusbegäran och Compose använder den geometriska sökningen i stället.
