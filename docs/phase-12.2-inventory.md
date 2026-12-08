# Fas 12.2 – Inventering: kortbredder och bildhantering

**Typ:** inventering + förslag. **Ingen produktionskod, inget test, ingen APK, ingen commit, ingen
push och ingen versionsändring.** `versionCode 6`, `versionName "2.1.0"`, `applicationId
com.northstream.tv` och signeringen är orörda.

**Utförd:** 7 dec. 2026. **Git:** HEAD `72f9910` på `main`; arbetsbranchen har kvar fas 12.1:s tre
ändrade filer (CatalogPane.kt, LivePane.kt, LibraryScreenTest.kt, +62 rader) och de ocommitterade
dokumenten. Inga nya filer i `app/` har skapats eller ändrats i denna fas (se avsnitt 10).

**Frågan fasen svarar på:** vilka kortbredder och bildformat som faktiskt gäller i Hem, Favoriter,
Filmer och Serier, vilka skillnader som är avsiktliga och vilka som är inkonsekvenser – samt den
minsta säkra ändring som ger en förutsägbar kortlayout utan att röra hero, kontrollkolumn, Live/EPG,
mobil landskapslayout, färger, typografi eller fokuslogik.

---

## 1. Sammanfattning

1. Det finns **två kortfamiljer**, inte fem: 2:3-poster och 16:9-bredkort. Båda behövs och båda
   används rätt (poster till film/serie, bredkort till kanaler/grupper/logotyper).
2. Det finns **ingen gemensam källa** för måtten. Varje anropare sätter sin egen bredd, och
   bildförhållandet `2f / 3f` skrivs på fyra ställen. `MediaCard`s egen dokumentation lovar att en
   poster är "the same size and weight everywhere" – men storleken bestäms av anroparen, inte av
   komponenten (`MediaCard.kt:61–64` mot `HomePane.kt:393` / `FavoritesPane.kt:288`).
3. Den **största belagda inkonsekvensen finns i Favoriter**: rutnätets cell är 196,5 dp men korten
   begär 160, 200 och 240 dp. Postern lämnar 36,5 dp tomt i varje cell, bredkortet trycks ihop, och
   gruppkort (16:9) delar rad med posters (2:3) när antalet grupper inte går jämnt upp i kolumnerna.
4. **Hem och Filmer är redan nästan identiska** där det syns: kortets yttre bredd skiljer 4 dp
   (168 mot 164), men den inre marginalen skiljer lika mycket (6 mot 4), så **bildytan är 156 dp i
   båda**. Skillnaden är alltså i boxen, inte i postern – och den försvinner helt om måttet flyttas
   till ett token som beskriver bildytan.
5. **Förslaget är två breddtokens, en marginal per kortform, två ratio-konstanter och en
   omstrukturering av Favoriter** (grupper i egen rad, kort i tokenbredd centrerade i cellen). Hem,
   Filmer och Serier behåller sin bildyta på dp:n;
   Favoriter rätas upp. Inga nya godtyckliga tal: 164 och 240 är de värden som redan används.

---

## 2. Metod och vad som är mätt

* Kodläsning av alla ytor som ritar kort: `HomePane`, `FavoritesPane`, `CatalogPane`,
  `MediaCard`, `MobileHomeScreen`, `MobileCatalogScreen`, `MobileComponents`, `MobileWindow`,
  detaljvyerna och `FocusableTile`.
* **Aritmetik**, inte ögonmått: pane-bredd och cellbredd är uträknade ur `LibraryScreen`s layout
  (960 dp − 24 dp högermarginal − 88 dp rail − 18 dp mellanrum = **830 dp pane**) och ur
  `GridCells.Adaptive`s formel (samma formel som `gridColumnsFor` i `MobileWindow.kt:137–152`).
* Befintliga skärmdumpar har använts som referens: `artifacts/phase-12.1-tv-movies-after.png`,
  `artifacts/phase-12.1-tv-series-after.png`, `artifacts/qa3-phone-series.png`,
  `artifacts/inv-landscape-catalog.png`.
* **Inte fotograferat i denna fas:** Favoriter på TV (ingen dump finns sedan 12.0) och ingen ny
  mätning på enhet. Alla sifferuppgifter nedan är därför kod- och layoutaritmetiskt belagda, inte
  avlästa ur en bild. Det står uttryckligen vid varje fynd som vilar på det.

---

## 3. Exakta ställen som styr kortbredd och bildformat

### 3.1 Bredder

| Fil:rad | Kod | Gäller |
| --- | --- | --- |
| `library/HomePane.kt:393` | `.width(if (card.poster) 168.dp else 240.dp)` | Hem, alla rader (poster + bredkort) |
| `library/FavoritesPane.kt:253` | `GridCells.Adaptive(minSize = 172.dp)` | Favoriter, cellmått |
| `library/FavoritesPane.kt:272` | `Modifier.width(240.dp)` | Favoriter, gruppkort |
| `library/FavoritesPane.kt:288` | `.width(if (entry.poster) 160.dp else 200.dp)` | Favoriter, poster + kanalkort |
| `library/CatalogPane.kt:311` | `private val PosterWidth = 164.dp` | Filmer och Serier (delad pane) |
| `library/CatalogPane.kt:418` | `.width(PosterWidth)` | Filmer/Serier, posterrail |
| `library/CatalogPane.kt:748` | `.width(260.dp)` | Kontrollkolumnen (**rörs inte**) |
| `mobile/MobileWindow.kt:115–124` | `railCardWidthDp` 132/148/168, `channelCardWidthDp` 210/236/264 | Mobilens rails, per fönsterklass |
| `mobile/MobileCatalogScreen.kt:333–337` | `GridCells.Fixed(gridColumns)` / `Adaptive(112.dp)` | Mobilens kataloggrid |
| `mobile/MobileHomeScreen.kt:277,295,316,336,356,379,402` | `.width(posterWidth)` / `.width(channelWidth)` | Mobilens Hem-rails |
| `components/FocusableTile.kt:48,73` | `contentPadding: Int = 12` → `.padding(contentPadding.dp)` | Kortets **inre** marginal (inte bredd, men avgör bildytan) |
| `library/CatalogPane.kt:555–560` | `PosterTile` + `.padding(4.dp)` | Filmer/Seriers inre marginal |

Mobilens tal är **härledda per fönsterklass** (`MobileWindow.kt:115–124`) och testas redan
(`MobileWindowTest:24,63–64`). De är avsiktliga och föreslås orörda.

### 3.2 Bildförhållande och beskärning

| Fil:rad | Kod | Beteende |
| --- | --- | --- |
| `components/MediaCard.kt:206–207` | `POSTER_RATIO = 2f/3f`, `WIDE_RATIO = 16f/9f` | De två formerna |
| `components/MediaCard.kt:89` | `.aspectRatio(if (poster) POSTER_RATIO else WIDE_RATIO)` | Ytan |
| `components/MediaCard.kt:104` | `contentScale = if (poster) Crop else Fit` | Poster beskärs, bred yta ryms |
| `library/CatalogPane.kt:590,603` | `aspectRatio(2f/3f)` + `Crop` | `PosterTile` |
| `library/CatalogPane.kt:462` | `Crop`, `fillMaxWidth(0.58f)`, `CenterEnd` | **Heron** (rörs inte) |
| `mobile/MobileComponents.kt:155,163` | `aspectRatio(2f/3f)` + `Crop` | `MobilePosterCard` |
| `library/MovieDetailPane.kt:201–212` | `width(232.dp)` + `aspectRatio(2f/3f)` + `Crop` | Filmdetalj (rörs inte) |
| `library/SeriesDetailScreen.kt:282–295` | `width(118.dp).height(177.dp)` + `Crop` | Seriedetalj (rörs inte) |
| `mobile/MobileMovieDetailScreen.kt:108,162` | 220×330 (tvåpan) / 124×186 | Mobil detalj (rörs inte) |
| `mobile/MobileSeriesDetailScreen.kt:241,547,552` | 200×300 (staplad) / 118×177 | Mobil detalj (rörs inte) |

`2f / 3f` förekommer alltså i **fyra** filer och `16f / 9f` i **två** (MediaCard samt LivePanes
EPG-block, `LivePane.kt:807`, som inte är ett kort). Det finns ingen delad konstant.

### 3.3 Text under bilden

| Komponent | Titel | Undertext |
| --- | --- | --- |
| `MediaCard` (`:184–200`) | `Type.cardTitle` 14/19 sp, **max 2 rader**, ellips | `Type.caption` 12/16 sp, **alltid en rad** – även när undertexten är tom (`subtitle.orEmpty()`) |
| `PosterTile` (`:662–674`) | `Type.cardTitle` 14/19 sp, **max 2 rader**, ellips | ingen undertext alls |
| `MobilePosterCard` (`:232–245`) | `Type.cardTitle` 2 rader, ellips | `Type.caption`, endast om den finns |

---

## 4. Mätning: vad varje yta faktiskt ritar

TV: 960×540 dp (1920×1080 @ 320 dpi), rail 88 dp hopfälld, pane 830 dp. Bildyta = yttre bredd −
2 × inre marginal.

| Yta | Yttre bredd | Inre marginal | **Bildyta** | Form | `ContentScale` | Cell |
| --- | --- | --- | --- | --- | --- | --- |
| Hem, poster | 168 dp | 6 + 6 | **156 dp** | 2:3 | Crop | – (LazyRow) |
| Hem, bredkort (kanal) | 240 dp | 6 + 6 | **228 dp** | 16:9 | Fit | – |
| Filmer/Serier, poster | 164 dp | 4 + 4 | **156 dp** | 2:3 | Crop | – |
| Favoriter, poster | 160 dp | 6 + 6 | **148 dp** | 2:3 | Crop | 196,5 dp |
| Favoriter, kanal (bred) | 200 dp | 6 + 6 | **188 dp** | 16:9 | Fit | 196,5 dp |
| Favoriter, grupp | 240 dp → **196,5 dp** | 6 + 6 | **184,5 dp** | 16:9 | Fit | 196,5 dp |
| Mobil, rail-poster | 132/148/168 dp | 0 | 132/148/168 dp | 2:3 | Crop | – |
| Mobil, rail-bredkort | 210/236/264 dp | 6 + 6 | 198/224/252 dp | 16:9 | Fit | – |
| Mobil, kataloggrid (411 dp bred telefon) | cell ≈ 118 dp | 0 | ≈ 118 dp | 2:3 | Crop | 118,3 dp |

**Cellaritmetik (Favoriter, 830 dp pane):**
`Adaptive(172.dp)` med `Space.xs` (4 dp) padding och `Space.md` (12 dp) mellanrum ger
`floor((822 + 12) / (172 + 12)) = 4` kolumner och `(822 − 3×12) / 4 = **196,5 dp**` per cell.

**Höjder (TV):**
* `MediaCard` poster: 234 (bild) + 8 + 2×19 (titel) + 16 (undertext) + 12 (marginal) ≈ **308 dp**.
* `PosterTile`: 234 + 8 + 2×19 + 8 ≈ **288 dp** (20 dp lägre – ingen undertextrad).
* `MediaCard` bredkort: 135 + 8 + 38 + 16 + 12 ≈ **197 dp**.
* Hem-radens höjd sätts av det högsta kortet; kommentaren i `HomePane.kt:248–254` räknar med
  ~330 dp för en posterrad, vilket stämmer med 308 + radens 4+4 dp-gutter.

---

## 5. Avsiktliga skillnader (ska behållas)

| Skillnad | Varför den är riktig |
| --- | --- |
| 2:3-poster **och** 16:9-bredkort | Filmaffischer är porträtt; kanallogotyper och grupper är liggande. Att tvinga in logotyper i 2:3 skulle beskära dem. |
| `Crop` på poster, `Fit` på bredkort | En poster ska fylla sin yta; en logotyp får aldrig beskäras. Beteendet står i `MediaCard.kt:104` och är genomgående. |
| Mobilens 132/148/168 och 210/236/264 | Härledda ur fönsterklass (COMPACT/MEDIUM/EXPANDED), testade i `MobileWindowTest`. Att låsa dem till TV-måtten skulle göra telefonens rails fel i alla tre klasserna. |
| Mobilens kataloggrid är cellbred | Rutnätets kort **ska** följa cellen; det är därför `gridColumnsFor` räknar kolumner i stället för att sätta kortbredd. |
| Detaljvyernas omslag (232/220/200/124/118) | Egna ankar­ytor i egna layouter, inte kort i en lista. Utanför fasens omfång. |
| Hem-raden har både poster och bredkort | Innehållstypen avgör (kanal = 16:9, film/serie = 2:3). Blandningen i *en* rad är däremot en egen fråga, se P5. |

---

## 6. Inkonsekvenser som kan beläggas

### P1 – Favoriter: cellen är 196,5 dp men postern är 160 dp (36,5 dp tomt per cell)

`GridCells.Adaptive(172.dp)` (`FavoritesPane.kt:253`) bestämmer cellen; kortet sätter sin egen bredd
till 160 dp (`:288`). Resultatet är att varje posterkort vänsterställs i en 36,5 dp bredare cell.
Högerkanten blir ojämn mellan rader med poster och rader med bredkort, och det uppstår en
"död" remsa som ser ut som ett trasigt rutnät snarare än som avsiktlig luft.
**Bevis:** ren aritmetik på två rader kod; ingen bild behövs för att se att 160 ≠ 196,5.

### P2 – Favoriter: gruppkortet begär 240 dp men ritas i 196,5 dp, och blandar 16:9 med 2:3

`Modifier.width(240.dp)` (`:272`) kan inte bli bredare än cellens `maxWidth`, så Compose klampar
den till 196,5 dp. Kortet blir alltså **inte** det mått som står i koden. Värre: grupperna ligger
först i samma rutnät som posterna. Är antalet grupper inte en multipel av 4 delar en grupp (135 dp
hög) rad med posters (246 dp höga), och radhöjden styrs av postern – gruppkortet lämnar ~111 dp tomt
under sig. Det är precis den blandning som efterfrågan säger ska undvikas.
**Bevis:** kod + cellaritmetik. Visuellt utfall ej fotograferat (ingen Favoriter-dump finns).

### P3 – Samma poster är 148 dp i Favoriter och 156 dp i Hem/Filmer

Bildytan skiljer 8 dp (5 %). Det är litet men mätbart, och det gör att samma titel radbryts olika
tidigt: vid 148 dp får en lång titel plats med färre tecken per rad innan 2-radsgränsen och
ellipsen slår till. Hem och Filmer skiljer sig däremot **inte** i bildyta (156 dp båda) trots att
yttre bredd är 168 mot 164 – skillnaden ligger i den inre marginalen (6 mot 4). Det betyder att
12.0:s fynd "fem kortbredder" delvis mäter olika saker: två av dem är samma poster i olika box.
**Bevis:** `FocusableTile.kt:73` + `CatalogPane.kt:560`; 168−12 = 164−8 = 156.

### P4 – Samma kanal är 228 dp bred i Hem och 188 dp i Favoriter

Bredkortet skiljer 40 dp i bildyta (17 %). En kanalrad som ser ut att fylla sin plats i Hem ser
mindre ut i Favoriter, trots att det är samma logotyp och samma komponent.

### P5 – "Fortsätt titta" blandar 16:9 och 2:3 i samma rad (känd, låg frekvens)

`buildHomeRows` lägger live-kanaler (`poster = false`) och filmer/serier (`poster = true`) i samma
`continue`-rad (`HomePane.kt:478–540`). En rad med en kanal och en film får ett 197 dp högt kort
bredvid ett 308 dp högt: den breda kortets text hamnar ~111 dp över grannens, och raden får ett
"hål" under bredkortet. Samma sak gäller mobilens Hem (`MobileHomeScreen.kt:264–300`).
**Bedömning:** verkligt men sällsynt (kräver att senast tittade är en livekanal), och åtgärden rör
radmodellen (`HomeRow`/`HomeRowsController`), inte bara kortmåtten. Föreslås **inte** i 12.2 –
se avsnitt 8.5.

### P6 – Bildförhållandet har ingen gemensam källa

`2f / 3f` skrivs i `MediaCard.kt:206`, `CatalogPane.kt:590`, `MobileComponents.kt:155` och
`MovieDetailPane.kt:202`. `16f / 9f` i `MediaCard.kt:207` och
`LivePane.kt:807`. Ändras en av dem glider ytorna isär utan att någon test fångar det.
**Bevis:** sökning på `2f / 3f` gav fyra träffar i fyra filer.

### P7 – `MediaCard` reserverar en undertextrad även när den är tom

`subtitle.orEmpty()` (`MediaCard.kt:196`) ritar alltid 16 dp, medan `PosterTile` inte har någon
undertext alls. Hem-kortet blir därför 20 dp högre än Filmer-kortet. Det är konsekvent *inom* varje
yta och klipper ingen text, så det är inte ett fel – men det är en höjddifferens som måste kännas
till när radhöjder jämförs.

---

## 7. Förslag: minsta säkra ändring

### 7.1 Princip

**Ett mått per korttyp, uttryckt som bildyta, och ett bildförhållande per form.** Kortet äger sina
mått; anroparen väljer *typ* (`poster` / `wide`), inte *tal*. Rutnät får fortfarande en cellbredd
som är härledd ur utrymmet, men kortet inuti är alltid lika brett som postern på en rail.

Två tokens räcker, och båda är **befintliga värden** – inga nya godtyckliga tal:

* `CardSize.poster = 164.dp` – Filmer/Seriers nuvarande bredd. Med 4 dp inre marginal ger den
  bildytan 156 dp, som Hem redan har i dag.
* `CardSize.wide = 240.dp` – Hemmens nuvarande bredkort (bildyta 228 dp).
* `CardRatio.poster = 2f / 3f`, `CardRatio.wide = 16f / 9f` – flyttade, inte ändrade.

### 7.2 Konkret ändring, fil för fil

**1. `theme/Tokens.kt` – nya tokens (endast tillägg).**

```kotlin
/** Card geometry: one width per kind of card, so a poster is the same size in every list. */
object CardSize {
    /** 2:3 poster on a TV rail and in a grid (156 dp of artwork with the 4 dp inset). */
    val poster: Dp = 164.dp
    /** 16:9 card for a channel logo or a saved group (228 dp of artwork). */
    val wide: Dp = 240.dp
}

/** Artwork shapes. Posters are portrait, channel artwork is landscape; never mix the two. */
object CardRatio {
    const val poster: Float = 2f / 3f
    const val wide: Float = 16f / 9f
}
```

**2. `components/MediaCard.kt` – läser tokens i stället för lokala konstanter.**

* `POSTER_RATIO`/`WIDE_RATIO` tas bort; `aspectRatio(...)` använder `CardRatio.poster`/`.wide`.
* `contentPadding` blir **formberoende**: `4` för poster (samma värde som `PosterTile`s `Space.xs`)
  och `6` för bredkort (dagens värde, oförändrat). Då behåller Hem sin posterbildyta exakt
  (168 − 12 = 164 − 8 = 156 dp) **och** bredkortet behåller 240 − 12 = 228 dp. Ett gemensamt värde
  på 4 hade gjort varje bredkort 4 dp bredare i Hem och på mobilens Hem, vilket inte efterfrågas – se
  kompletteringen i avsnitt 11.1.
* `Crop`/`Fit`-valet lämnas orört och får en kommentar om varför (poster fyller, logotyp beskärs
  aldrig).

**3. `library/HomePane.kt` – en rad.**

```kotlin
.width(if (card.poster) CardSize.poster else CardSize.wide)
```

Bildytan blir oförändrad (156/228 dp). Den yttre boxen krymper 4 dp och kortet blir 4 dp lägre,
vilket bara ökar marginalen mot radens 330 dp-budget.

**4. `library/CatalogPane.kt` – två rader, ingen annan ändring.**

* `private val PosterWidth = 164.dp` tas bort; `:418` blir `.width(CardSize.poster)`.
* `PosterTile`s `aspectRatio(2f / 3f)` → `CardRatio.poster`.
* Hero, `width(260.dp)`, kolumnbredder och EPG rörs inte.

**5. `library/FavoritesPane.kt` – den enda strukturella ändringen.**

Dagens enda rutnät blandar grupper och poster med fasta kortbredder. Ny struktur, samma taggar och
samma `entries`-lista:

```
Column
├─ PageHeader (12.1, orörd) + chips + avdelare
├─ LazyRow            ← ENDAST om grupper finns: gruppkort, CardSize.wide
└─ LazyVerticalGrid   ← ENDAST poster/kanaler:
     minSize = if (kind == CHANNEL) CardSize.wide else CardSize.poster
     varje cell: Box(fillMaxWidth, Center) { MediaCard(width = CardSize.poster/wide) }
```

* Gruppkortet blir 240 dp som det står i koden, i stället för att tyst klamps till 196,5 dp.
* Postern blir 164 dp i en 196,5 dp cell, **centrerad** – 16 dp luft på båda sidor i stället för
  36,5 dp på ena. Cellen behåller 4 kolumner (samma `Adaptive`-aritmetik), så antalet kort per rad
  ändras inte för poster/kanaler.
* Kanalkortet (16:9) får `minSize = CardSize.wide`: 3 kolumner om 266 dp, kortet 240 dp centrerat.
  I dag är cellen 196,5 och kortet 200 → 3,5 dp ihopklampning.
* Grupper och posters kan inte längre hamna i samma rad.

**6. `mobile/MobileComponents.kt` – en rad.** `aspectRatio(2f / 3f)` → `CardRatio.poster`.
Värdet är identiskt; ingenting flyttar sig. Mobilens bredder (`MobileWindow.kt`) lämnas orörda.

**Omfattning:** 6 filer, ~35 rader netto (varav ~20 är den nya gruppraden i Favoriter). Inga nya
strängar, inga nya komponenter, ingen ändrad färg, typografi eller fokuslogik.

### 7.3 Varför inte "låt korten fylla cellen"

Det var det första alternativet och det är billigare (bara `fillMaxWidth()`), men det gör postern
196,5 dp bred i Favoriter mot 156 dp i Hem och Filmer – alltså exakt den inkonsekvens fasen ska ta
bort, bara i motsatt riktning. Centrering med fast tokenbredd behåller en enda posterstorlek i hela
appens TV-läge och gör cellens extrautrymme symmetriskt.

### 7.4 Vad som uttryckligen inte föreslås

Hero (höjd, `Crop`, 58 %-ytan), kontrollkolumnen (260 dp), Live/EPG, mobilens `MobileWindow`-mått
och landskapslayout, detaljvyernas omslag, bildplatshållare (`placeholder`/`error`), ett andra
bildfält i modellen (D4), Coil-konfiguration, bildcache och nätverkslogik.

---

## 8. Risker och hur de ska testas

| # | Risk | Sannolikhet | Skydd |
| --- | --- | --- | --- |
| R1 | Favoriter: gruppraden ovanför rutnätet flyttar ned chipsen och minskar antalet synliga kortrader | Hög (men avsiktlig) | Skärmdump före/efter på 1080p; kontrollera att grupper + minst två posterrader syns; D-pad: grupp → DOWN → rutnät |
| R2 | Favoriter: fokusordningen ändras när grupperna lämnar rutnätet | Medel | `GroupFavoritesTest` (taggar oförändrade) + manuell D-pad-runda: chips → grupprad → rutnät → sidfot |
| R3 | Favoriter: kanalchipet går från 4 till 3 kolumner (240 dp-kort) | Medel | Räkna kolumner i dumpen; kontrollera att inget kort klipps och att sista raden inte hamnar under sidfoten |
| R4 | `MediaCard`s inre marginal 6 → 4 ändrar textbredd och kortets höjd med 4 dp | Låg | Hem-radens höjd mäts i dumpen; 330 dp-budgeten har marginal; kontrollera att 2-radsrubriker fortfarande får plats |
| R5 | Någon anropare behåller en lokal ratio/bredd och inkonsekvensen återuppstår | Låg | Efter ändringen: sök på `2f / 3f`, `16f / 9f` och `.width(` i `ui/` – endast tokens och icke-kort ska återstå |
| R6 | Mobilens rail ser annorlunda ut trots att värdet är identiskt | Låg | Skärmdump porträtt + landskap före/efter; ska vara pixelidentisk |
| R7 | 12.1-rubrikerna eller fokusåterställningen försämras | Låg | `LibraryScreenTest` (rubrikerna), `HomeAndFavoritesTest`, `HomeRemoteTest`; manuell D-pad rail↔innehåll |
| R8 | Rutnätet i Favoriter klipper fokusringen när kortet är 164 i en 196,5-cell | Låg | Fokusringen ritas på kortets bounds och kortet har 16 dp luft; fota fokus på första/sista kortet |

**Testplan efter godkännande (i denna ordning):**

1. **Före:** full svit `~/gradle-lowmem.sh testDebugUnitTest --rerun-tasks --no-build-cache`, logg
   `artifacts/phase-12.2-test-before.log` (förväntat: 100 klasser / 751 tester / 0 fel, enligt 12.1).
2. **Nya riktade tester:**
   * `MediaCard`/`PosterTile`/`MobilePosterCard`: bildytans förhållande är 2:3 respektive 16:9
     (mät nodens bredd/höjd; kräver en `artwork`-testtagg på bildrutan, en rad utan visuell effekt).
   * `HomeAndFavoritesTest`: Hem-poster är `CardSize.poster` bred, Hem-bredkort `CardSize.wide`.
   * `LibraryScreenTest`/`CatalogPaneTest`: Filmer/Seriers poster är `CardSize.poster` bred.
   * Ny `FavoritesLayoutTest`: alla posterkort i rutnätet har **samma** bredd = `CardSize.poster`;
     gruppkortet är `CardSize.wide` och dess överkant ligger **ovanför** första posterns (egen rad);
     inget kort är bredare än sin yta.
   * `MobileWindowTest` (befintlig) täcker mobilens klassbredder; komplettera med att
     `MobilePosterCard` har 2:3.
3. **Efter:** samma fulla svit med `--rerun-tasks --no-build-cache`, logg
   `artifacts/phase-12.2-test-after.log`; jämför klass-/testantal.
4. **TV `emulator-5556`:** Hem (poster + bredkort), Favoriter (Kanaler/Filmer/Serier, med och utan
   sparade grupper), Filmer, Serier. Dumpa alla fyra; mät kortbredd i pixlar (dp × 2 vid 320 dpi).
   D-pad: rail → innehåll → rail, grupprad → rutnät, fokusåterställning från detalj.
5. **Telefon `emulator-5554`:** Hem, Favoriter, Filmer, Serier i **porträtt** och **landskap**;
   kontrollera att inget kort är bredare än skärmen, att bilder inte sträcks och att bildtexter inte
   klipps.
6. **Bildkontroll:** inga sträckta bilder (Crop/Fit oförändrat), ingen text klippt (2-radsgräns +
   ellips), inga nya fasta bredder utanför tokens.

---

## 9. Vad som inte ändras i fasen

Hero (höjd, `Crop`, 58 %-ytan) och dess plottext; kontrollkolumnens bredd (260 dp) och utformning;
Live-TV:s grupplista och EPG-geometri (minutskala, radhöjd, rubrikhöjd); mobilens landskapslayout och
`MobileWindow`-trösklar; färgpalett, typografiska tokens och fokuslogik; bildcache och nätverkslogik;
12.1-rubrikerna i Live/Filmer/Serier. Ingen commit, push, release eller versionsändring –
`versionCode 6`, `versionName "2.1.0"`, `applicationId com.northstream.tv` och
`keystore/northstream-debug.jks` är orörda.

---

## 10. Bekräftelse: inga produktionsfiler har ändrats

`git status --porcelain` efter inventeringen visar **exakt samma** poster som före:

```
 M app/src/main/java/com/northstream/tv/ui/library/CatalogPane.kt
 M app/src/main/java/com/northstream/tv/ui/library/LivePane.kt
 M app/src/test/java/com/northstream/tv/ui/LibraryScreenTest.kt
?? artifacts/
?? docs/phase-12.0-inventory.md
?? docs/phase-12.1-report.md
?? docs/screenshots/
```

De tre `M`-posterna är fas 12.1:s godkända ändring (+62 rader, `git diff --stat` oförändrad). Den
enda nya filen i denna fas är detta dokument. Inga tester har körts och ingen APK har byggts, eftersom
ingen kod har ändrats.

---

## 11. Komplettering (7 dec. 2026): mått och sidoeffekter

Granskningen godkände riktningen men efterfrågade fyra preciseringar: vilka kort som använder 6
respektive 4 dp, om marginaländringen rör bredkort, den nya Favoriter-strukturens kolumner och
fokusväg, samt en före/efter-tabell. Kompletteringen ändrar **inte** förslaget i sak, men den ändrar
**en** detalj: marginalen blir formberoende i stället för gemensam, just för att bredkorten ska vara
pixelidentiska.

### 11.1 `MediaCard` – vilka kort använder 6 respektive 4 dp?

| Kompositör | Inre marginal | Var den används |
| --- | --- | --- |
| `MediaCard` → `FocusableTile(contentPadding = 6)` (`MediaCard.kt:79–82`) | **6 dp** på alla fyra sidor | Hem: poster **och** bredkort. Favoriter: poster, kanal, grupp. Mobilens Hem: kanalbredkort |
| `PosterTile` → `.padding(4.dp)` (`CatalogPane.kt:585`) | **4 dp** på alla fyra sidor | Filmer och Serier (posterrailen) |
| `MobilePosterCard` (`MobileComponents.kt:128`) | **0 dp** (ingen inre marginal) | Mobilens rails och kataloggrid |
| Övriga `FocusableTile`-anrop | 8 dp (`BrowseScreen.kt:323`, `GuidePane.kt:617`), 12 dp (`SearchPane.kt:306`, `SeriesDetailScreen.kt:411`), 14 dp (`SeriesDetailScreen.kt:480`), standard 12 dp (`SourcesScreen.kt:515`) | Kanalrutor, sökträffar, guideblock, avsnittsrader – **inte** mediabilder |

Alltså: **6 och 4 dp är de två marginaler som bara mediabilder använder.** 6 dp är `FocusableTile`s
egen kortmarginal (dokumenterad som "Cards on the artwork use no container"), 4 dp är `PosterTile`s
motsvarighet. Att de skiljer sig är hela förklaringen till att Hem (168 − 12) och Filmer (164 − 8)
redan har samma bildyta.

**Före och efter, med formberoende marginal (poster 4 dp, bredkort 6 dp):**

| Kort | Före: yttre | Före: marginal | Före: bild | Efter: yttre | Efter: marginal | Efter: bild | Delta bild |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Poster | 168 (Hem) / 164 (Filmer) / 160 (Favoriter) | 6 / 4 / 6 | 156 / 156 / **148** | **164** | **4** | **156** | Hem 0, Filmer 0, Favoriter **+8 dp** |
| Bredkort | 240 (Hem) / 200 (Favoriter) | 6 | 228 / 188 | **240** | **6** | **228** | Hem **0**, Favoriter **+40 dp** |
| Grupp | 240 → 196,5 (klampat) | 6 | 228 → 184,5 | 240 (egen rad) | 6 | **228** | **+43,5 dp** (och inte längre klampat) |

**Svar på frågan om 6 → 4 ökar bredkortens bildyta:** ja, om marginalen ändras **gemensamt**.
`MediaCard` har en enda `contentPadding` för båda formerna, så `6 → 4` hade gett bredkortet
240 − 8 = **232 dp** i stället för 228 dp (+4 dp, höjden 128,25 → 130,5 dp). Det gäller Hem **och**
mobilens Hem, där `MediaCard` används för kanalrader (`MobileHomeScreen.kt:264,307`, `poster = false`)
med bredderna 210/236/264 → bildytorna 198/224/252 hade blivit 202/228/256. Det är en sidoeffekt som
inte efterfrågats, och den syns tydligast på mobilen där bredkortet är det enda `MediaCard` som ritas.

**Förslag för att bevara bredkortens utseende:** låt marginalen följa formen i stället för att vara
en gemensam siffra.

```kotlin
// components/MediaCard.kt
contentPadding = if (poster) CardSize.posterInset else CardSize.wideInset,

// theme/Tokens.kt
object CardSize {
    /** 2:3 poster width; 4 dp inset gives the 156 dp artwork Hem and Filmer already use. */
    val poster: Dp = 164.dp
    /** 16:9 card width; keeps the 228 dp artwork every wide card has today. */
    val wide: Dp = 240.dp
    /** Poster inset (= Space.xs). */
    val posterInset: Int = 4
    /** Wide-card inset: MediaCard's existing 6 dp, kept so no wide card moves. */
    val wideInset: Int = 6
}
```

`wideInset = 6` är inget nytt mått: det är det värde `MediaCard` har haft sedan kortet skrevs. Att det
inte finns i `Space`-skalan (2/4/8/12/16/24/32/48) är skälet att det får ett eget namn med en
kommentar, inte att det skrivs löst i komponenten. Alternativet – en enda marginal på 4 dp och
postertoken 168 dp – bevarar också bredkorten, men flyttar då Filmer/Seriers yttre kortbox 4 dp och
kräver 6 dp i `PosterTile`; det rör alltså en yta som i dag är pixelidentisk. Det förkastas därför.

### 11.2 Favoriter – struktur, kolumner och fokus

**Ny struktur** (samma `entries`-lista, samma testtagger, samma chips och sidfot):

```
Column (favorites_pane)
├─ PageHeader "Favoriter" + sortering            ← 12.1, orörd
├─ Rad med kategori-chips (favorites_filter_*)
├─ ev. "stranded"-rad + avdelare
├─ LazyRow            (endast om grupper finns)
│    └─ MediaCard  CardSize.wide (240 dp), badge "Grupp"
└─ Box(weight = 1f)
     └─ LazyVerticalGrid
          ├─ chip CHANNEL:  GridCells.Adaptive(CardSize.wide)   → kanalkort 240 dp
          └─ chip MOVIE/SERIES: GridCells.Adaptive(CardSize.poster) → posterkort 164 dp
          └─ varje cell: Box(fillMaxWidth, Center) { MediaCard(width = token) }
```

Gruppraden ritas bara när det finns sparade grupper; utan grupper är layouten och höjden exakt som i
dag. `LazyRow` + `LazyVerticalGrid(weight(1f))` är två oberoende rullriktningar i en `Column`, alltså
ingen nästlad vertikal scroll.

**Förväntat antal kolumner vid 960×540 dp (pane 830 dp, 4 dp grid-padding, 12 dp mellanrum):**

| Chip | `minSize` | Formel | Kolumner | Cell | Kort | Luft per sida |
| --- | --- | --- | --- | --- | --- | --- |
| Filmer / Serier | 164 dp | `floor((822 + 12) / (164 + 12))` | **4** | (822 − 3×12) / 4 = **196,5 dp** | 164 dp | 16,25 dp |
| Kanaler | 240 dp | `floor((822 + 12) / (240 + 12))` | **3** | (822 − 2×12) / 3 = **266 dp** | 240 dp | 13 dp |
| Grupprad (LazyRow) | – | 240 + 12 mellanrum | **3 hela** + del av fjärde | – | 240 dp | – |

Posterchipet behåller alltså **4 kolumner** (samma som i dag), medan kanalchipet går från 4 till 3 – det
är priset för att kanalkortet ska få sin riktiga bredd i stället för att klampas till 196,5 dp.

**D-pad-vägen (med sparade grupper):**

1. **Chips → grupprad:** `DOWN` från en chip landar på det gruppkort som ligger geometriskt närmast
   under chipens centrum (Compose väljer närmaste fokuserbara nod, inte alltid kort 1).
2. **Inom gruppraden:** `LEFT`/`RIGHT` flyttar mellan gruppkorten; raden scrollar horisontellt som
   Hem-raderna.
3. **Grupprad → rutnät:** `DOWN` går till närmaste kort i rutnätets översta synliga rad, i den kolumn
   som ligger under gruppkortet. Rutnätet behåller sin scrollposition.
4. **Rutnät → grupprad:** `UP` från rutnätets **första** rad går tillbaka till gruppraden. Från en rad
   längre ned går `UP` som förut till raden ovanför (gruppraden nås genom att scrolla till toppen).
5. **Grupprad → chips:** `UP` från gruppraden går till chips/sorteringsknappen. Utan grupper går
   `DOWN` från chip direkt till rutnätets första rad, precis som i dag.
6. **Fokus vid chipbyte/återkomst:** `LaunchedEffect(kind, entries)` begär fokus på den nod som bär
   `firstFocus`. Efter delningen måste den requestern sitta på **exakt en** nod: första gruppkortet om
   gruppraden finns, annars rutnätets index 0. Sitter den kvar på ett gruppkort som inte längre ritas
   (chip utan grupper) misslyckas begäran tyst och fokus stannar på chipsen.

**Kan ändringen isoleras till TV?** Ja. `FavoritesPane` anropas bara från `LibraryScreen.kt:522`, och
mobilen har ingen favoritflik: `MobileTab` innehåller `HOME, LIVE, MOVIES, SERIES, SEARCH`
(`MobileLibraryScreen.kt:99–105`). Mobilens "favoriter" är `onlyFavorites`-filtret i `MobileLiveScreen`
respektive `MobileCatalogScreen`, som ritar vanliga listor/rutnät. Dessutom används `MediaCard` på
mobilen **endast** med `poster = false` (`MobileHomeScreen.kt:271,312`), så poster-marginalen 4 dp
körs aldrig där. Favoriter-omstruktureringen kan alltså inte påverka mobilen.

### 11.3 Före/efter – alla fyra ytor

Bildbredd = yttre bredd − 2 × marginal. Bildförhållandet är oförändrat (2:3 respektive 16:9);
bildhöjden följer av bredden (× 3/2 respektive × 9/16).

| Yta | Kort | Före: yttre | Före: bild | Före: bildhöjd | Efter: yttre | Efter: bild | Efter: bildhöjd | Form |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Hem** | poster | 168 | 156 | 234 | 164 | **156** | 234 | 2:3, Crop |
| **Hem** | bredkort | 240 | 228 | 128,25 | 240 | **228** | 128,25 | 16:9, Fit |
| **Filmer** | poster | 164 | 156 | 234 | 164 | **156** | 234 | 2:3, Crop |
| **Serier** | poster | 164 | 156 | 234 | 164 | **156** | 234 | 2:3, Crop |
| **Favoriter** | poster | 160 | **148** | 222 | 164 | **156** | 234 | 2:3, Crop |
| **Favoriter** | kanal | 200 | **188** | 105,75 | 240 | **228** | 128,25 | 16:9, Fit |
| **Favoriter** | grupp | 240 → 196,5 (klampat) | 184,5 | 103,8 | 240 | **228** | 128,25 | 16:9, Fit |
| Mobil, rail | poster | 132/148/168 | 132/148/168 | 198/222/252 | oförändrat | oförändrat | oförändrat | 2:3, Crop |
| Mobil, rail | bredkort | 210/236/264 | 198/224/252 | 111,4/126/141,75 | oförändrat | oförändrat | oförändrat | 16:9, Fit |

**Varför 148 dp blir 156 dp:** 148 dp är Favoriters gamla posteryta, `160 − 2×6` (yttre bredd 160 med
`MediaCard`s 6 dp-marginal). 156 dp är **inte ett nytt mått** – det är precis vad Hem (`168 − 2×6`) och
Filmer/Serier (`164 − 2×4`) redan ritar i dag. Ändringen tar alltså bort en avvikare och låter
Favoriter ärva den storlek de andra tre ytorna redan har: +8 dp bredd (5,4 %) och +12 dp höjd, vilket
ger plats för något fler tecken per rad innan 2-radsgränsen och ellipsen slår till. Textstilarna
(14/19 sp titel, 12/16 sp undertext, max 2 rader) rörs inte, så ingen bildtext kan klippas.

Kortens totala höjd ändras bara där bildytan ändras: Hem-poster 308 → 304 dp (4 dp mindre inre
marginal, samma bild), Favoriter-poster 296 → 304 dp, Favoriter-kanal 179,75 → 202,25 dp. Hem-radens
330 dp-budget får alltså 4 dp mer marginal, inte mindre.

### 11.4 Slutligt, minimalt ändringsförslag

| # | Fil | Ändring | Radnetto |
| --- | --- | --- | --- |
| 1 | `theme/Tokens.kt` | `CardSize` (poster 164, wide 240, posterInset 4, wideInset 6) + `CardRatio` (2:3, 16:9) | +20 |
| 2 | `components/MediaCard.kt` | läser `CardRatio`; `contentPadding = if (poster) posterInset else wideInset`; kommentar om Crop/Fit | ±6 |
| 3 | `library/HomePane.kt` | `.width(if (card.poster) CardSize.poster else CardSize.wide)` | ±1 |
| 4 | `library/CatalogPane.kt` | `PosterWidth` bort; `.width(CardSize.poster)`; `CardRatio.poster`; `PosterTile`-marginalen 4 dp uttrycks som `CardSize.posterInset.dp` | ±4 |
| 5 | `library/FavoritesPane.kt` | grupprad som egen `LazyRow`; `minSize` per chip; kort i tokenbredd centrerade i cellen; `firstFocus` på en nod | +25 |
| 6 | `mobile/MobileComponents.kt` | `CardRatio.poster` (identiskt värde) | ±1 |

**Nettoeffekt: endast Favoriter ändras visuellt.** Hem behåller 156/228 dp bildyta (boxen krymper
4 dp, höjden 4 dp), Filmer och Serier är pixelidentiska, mobilen är pixelidentisk. Det är den minsta
ändring som ger en enda posterstorlek och en enda bredkortsstorlek i hela TV-läget utan nya
godtyckliga tal.

**Nya risker som kompletteringen lägger till** (utöver R1–R8 i avsnitt 8):

| # | Risk | Skydd |
| --- | --- | --- |
| R9 | Två marginaler (4/6) kan glida isär | Test som mäter bildytan: poster = 156 dp, bredkort = 228 dp – samma siffror som i tabellen |
| R10 | Grupprad finns men rutnätet är tomt (sparad grupp utan stjärnmärkta objekt) → `DOWN` har inget mål | Fota/testa scenariot; fokus ska stanna på gruppkortet, inte försvinna |
| R11 | `firstFocus` på fel nod → tyst fokusförlust vid chipbyte | Test: byt chip med grupper och utan, asserta att första kortet har fokus |
| R12 | Kanalchipet 4 → 3 kolumner | Räknas i dump; sista raden får inte hamna under sidfoten |

### 11.5 Bekräftelse

Endast `docs/phase-12.2-inventory.md` har ändrats i denna komplettering. Inga produktionsfiler, inga
tester, ingen APK, ingen commit och ingen push – `versionCode 6`, `versionName "2.1.0"`,
`applicationId com.northstream.tv` och signeringen är orörda. Implementationen väntar på ett
explicit godkännande av tabellen i 11.4.