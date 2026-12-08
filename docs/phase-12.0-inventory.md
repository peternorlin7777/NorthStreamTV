# Fas 12.0 – Inventering av gränssnitt, layout och visuell kvalitet

**Typ:** ren undersökning. Inga filer under `app/` har ändrats, inga tester har ändrats, ingen APK har
byggts, inga commits eller pushar har gjorts, och `versionCode`/`versionName`, `applicationId`,
signering, datalagring, releasefiler och workflows är orörda. Enda nya filen är denna rapport.

**Utförd:** 6 dec. 2026 mot NorthStream TV 2.1.0.

**Git:** HEAD `72f9910`, inga ändringar i `app/` (`git status app` = 0 poster). Endast sedan tidigare
okommitterade `artifacts/` och `docs/screenshots/` ligger kvar orörda.

**Slutsats i en rad:** appens designsystem håller fortfarande, men **tre saker drar ner helhetsintrycket
på TV**: sektionsrubriken saknas i Live/Filmer/Serier, vänsterkolumnen är en stapel av sex till åtta
lika tunga inramade rader, och samma innehållstyp får olika kortbredd i Hem/Filmer/Favoriter. På mobil är
det i stället **landskapsläget** (heron äter hela höjden, varumärket dubbleras) som är den tydligaste
svagheten. Inget av detta är en regression från fas 9.3/9.6 – de tidigare layoutfelen är lösta.

---

## 1. Metod och underlag

1. **Kodläsning** av tema/tokens, appar, alla TV-panes, alla mobila skärmar, spelaren, källor,
   komponentbiblioteket samt `MobileWindow`/`SourcesLayout`.
2. **Jämförelse mot tidigare rapporter**: `docs/visual-qa-phase-6.md` (A1–A5, B1–B5, C1–C3),
   `docs/phase-9.7-report.md` (källskärmens fönsterbaserade layout), `docs/phase-9.7b-report.md`,
   `docs/phase-9.8-inventory.md` och `docs/phase-10.11b-test-reconciliation.md`. Fasrapporterna för
   8.1–8.6 och 9.0–9.6 finns inte som filer (samma begränsning som 9.8 noterade); 9.3/9.6 går därför
   bara att bedöma via koden och via 9.7-serien, inte via egna dokument.
3. **Visuell granskning** av befintliga skärmdumpar från de installerade 2.1.0-emulatorerna:
   `artifacts/qa-tv-live2.png` (TV Live), `artifacts/qa2-tv-filmer-via-shortcut.png` (TV Filmer),
   `artifacts/qa3-phone-series.png` (mobil Serier) samt två landskapsdumpar tagna i denna fas
   (`artifacts/inv-landscape-series.png`, `artifacts/inv-landscape-catalog.png`).
4. **Reversibel fönsterkontroll:** telefonen sattes till `wm size 2400x1080` (landskap, 914×411 dp vid
   420 dpi), skärmdumpar togs och storleken återställdes med `wm size reset`. Verifierat efteråt:
   `Physical size: 1080x2400`, ingen override kvar. Ingen kod, data eller appinställning påverkades.
5. **Kontrastberäkning** på token-paren (WCAG-förhållanden), se avsnitt 3.1.

**Enheter:** telefon `emulator-5554` (1080×2400, 420 dpi → 411×914 dp; skärmdump 900×2000 px, dvs.
bildkoordinater × 1,2), TV `emulator-5556` (1920×1080, 320 dpi → 960×540 dp). Ingen fysisk enhet och
ingen 720p-TV har använts i denna fas.

**Gradering:** **V** = verifierat problem (sett på skärmdump och/eller otvetydigt i koden),
**D** = designförslag/röd tråd, inte ett fel. Fynd som bara är kodverifierade och inte fotograferade
säger det uttryckligen.

---

## 2. Nuläge per prioriterat område

### 2.1 Visuell balans, bakgrund och grafiska ytor

Bakgrunden byggs i tre–fyra lager som staplas ovanpå varandra:
`BackdropBrush` (radiell gradient, `Tokens.kt`), valfritt bakgrundsartwork, `HeroScrim`, en vertikal
gradient och en vinjett (`AppChrome.kt`, `AppBackdrop`). Ovanpå det läggs innehållsytor som *också*
har egen gradient: `InfoPanel` i `TvSurfaces.kt`, bakgrunden i `MovieDetailPane`, `SettingsPane` och
`GlassPanel`.

På TV finns dessutom en **stapel av inramade kontrolytor** i vänsterkolumnen. Det är den enskilt
största visuella skillnaden mot hur appen såg ut i fas 6:

* **Live-TV**: åtta inramade rader i följd – antal/hämtad, sökfält, sortering, "Hämta nu",
  "TV-guide/Dölj info", "Kanal upp/ner", filterfält och grupplista (`LivePane.kt`: kontrollknapparna i
  `LivePane` rad 124–455 och `LiveGroupColumn` rad 472/530).
* **Filmer/Serier**: sex ytor – antal/hämtad, sökfält, sortering, "Favoriter/Hämta nu", filterfält,
  "Alla"-rad + grupplista (`CatalogPane.kt`, kolumnen med `width(260.dp)` på rad 748).

Varje yta har samma kant, samma radie och samma vikt, så ingen av dem läses som primär. Skärmdump:
`artifacts/qa-tv-live2.png` och `artifacts/qa2-tv-filmer-via-shortcut.png`.

Kontrasten i token-paren är god: `TextMuted #7E8FA3` på bakgrund `#060A11` ≈ 6,0:1 och på
`SurfaceRaised #16212F` ≈ 4,9:1; `Accent` på bakgrund ≈ 11:1; `OnPill` på `Accent` ≈ 11:1. **Inget
token-par ligger under 4,5:1.** Den verkliga läsbarhetsrisken är i stället de små storlekarna, se V6.

Samtidigt finns **två konkurrerande "aktiv"-signaler** kvar sedan fas 6 (C1): vit fokuspill och cyan
bjäle för aktuell sektion, och railen visar bara ikoner när fokus ligger i innehållet.

### 2.2 Omslagsbilder och bilder

Bildpolicyn är genomgående: **posters 2:3 med `ContentScale.Crop`** (`MediaCard.kt` `PosterTile`,
`MobilePosterCard`) och **breda ytor 16:9 med `Fit`** för kanallogotyper. Det fungerar för de data
appen är byggd för, men fyra saker sticker ut:

1. **Heron beskär porträtt i ett brett fält.** Katalogens hero låter omslaget fylla höger 58 % av en
   bred yta med `Crop` (`CatalogPane.kt`), och hemskärmens bakgrund använder samma porträtt-URL
   uppskalad till fullskärm (`HomePane` → `LibraryScreen` → `AppBackdrop`). Ett 2:3-omslag i 16:9
   tappar ungefär hälften av höjden. Syns i `artifacts/qa2-tv-filmer-via-shortcut.png`.
2. **Fem olika kortbredder för samma innehåll** (V8). Samma poster är 164 dp i Filmer, 168 dp i Hem,
   160 dp i Favoriter, 132 dp i mobilens rails och 124/118 dp i mobilens detaljvy.
3. **Favoritrutnätet blandar bredder i en adaptive grid** (V9): cellerna dimensioneras efter 172 dp
   medan korten begär 160, 200 och 240 dp.
4. **Logotyprutan har ingen gemensam storlek** (V13): 58×40 i mobilens kanalrader, 52×30 i TV-listans
   rader, 44×28 i informationspanelen.

Ingen bild-URL begärs i en bestämd storlek – Coil dekoder till målstorleken, vilket är rätt. Minnet är
begränsat till `min(heap/8, 24 MB)` (`NorthStreamApplication.kt`), vilket är rimligt men innebär att
stora kataloger laddar om bilder när man scrollar långt.

### 2.3 Responsiv layout

* **Mobil:** `MobileWindow` har tre breddklasser (600/840 dp), `compactHeight` under 480 dp,
  tvåpanelsdetalj från 800×600 dp och `gridColumnsFor` med kortminimum 112/140/168 dp. Katalogen har
  en egen `compactHeader`-variant för korta fönster. **Hem-vyn har ingen sådan variant** – dess hero
  (42 sp + två knappar) ritas lika hög oavsett höjd.
* **Surfplatta:** samma brytpunkter som mobilen; ingen separat tabletlayout finns, vilket är rimligt.
* **Android TV:** alla paneler har fasta kolumnbredder (V18). Enda pane som är fönsterbaserad är
  källskärmen (`BoxWithConstraints` + `sourcesLayoutFor`, fas 9.7).
* **Tidigare löst:** källskärmen går från två kolumner till en i smala fönster, profilkolumnen är
  proportionell (320–560 dp), dialogen är `fillMaxWidth(0.94f).widthIn(max = 640.dp)`, och fokuskedjan
  är testad (`SourcesDpadFocusChainTest`, `SourcesResponsiveLayoutTest`). **Detta ska inte göras om.**

### 2.4 Konsekvens mellan Live-TV, Filmer, Serier, Guide, Favoriter, Profiler/Inställningar

| Aspekt | Live | Filmer/Serier | Guide | Favoriter | Sök | Inställningar |
| --- | --- | --- | --- | --- | --- | --- |
| `PageHeader` (sidtitel) | **nej** | **nej** | ja (rad 176) | ja (rad 188) | ja | ja |
| "Hämta nu" | egen full-width-knapp | `TvButton` i rad | – | – | – | – |
| Kanalkolumn | 248 dp | – | 200 dp | – | – | – |
| Radhöjd | 56 dp | – | 68 dp | – | – | – |
| Minutskala | 1,8 dp | – | 4 dp | – | – | – |
| Antal/hämtad-rad | radbryts (208 dp) | en rad (260 dp) | i headern | i headern | – | – |

Tabellen är i sig fyndet: **samma EPG-data presenteras med olika kolumnbredd, radhöjd och tidsskala i
Live och Guide**, och tre av sex sektioner saknar den rubrik de övriga har.

### 2.5 TV och fjärrkontroll

Fokusmodellen är oförändrad sedan fas 6/9.7 och fungerar: fokusring (vit 2 dp + lyft), `focusRequester`
för återställning i listor, `focusProperties` där fokuskedjan behöver styras. Guide-rutnätet komponerar
bara synliga block och återställer fokus till samma program när panelen stängs. Inget i denna
inventering kräver att fokusmodellen byts ut – men **varje visuell ändring i vänsterkolumnen ändrar
fokusordningen**, eftersom nya eller borttagna fokuserbara element flyttar stegen i sekvensen.

Två saker bör noteras (V32, V34): "Alla"-raden saknar stjärna, så `RIGHT` från "Alla" går direkt till
rutnätet medan `RIGHT` från en grupprad går till stjärnan; och fokuslyftet (1,035×) ligger nära den
4 dp-marginal som `PosterTile` har, vilket bör verifieras visuellt i stället för att antas.

---

## 3. Konkreta problem

### 3.1 Visuell balans och bakgrund

**V1 – Åtta lika tunga kontrolytor i Live-TV:s vänsterkolumn.** (skärmdump `qa-tv-live2.png`)
Antal/hämtad, sök, sortering, "Hämta nu", "TV-guide/Dölj info", "Kanal upp/ner", filter och grupplista
har alla samma ram, radie och bakgrund. Ögat får ingen ingång, och "TV-guide" (accentfylld) drunknar
bland sex mörka grannar. Kod: `LivePane.kt` rad 124–455 (kontrollknapparna) och `LiveGroupColumn`
rad 472/530.

**V2 – Sex lika tunga kontrolytor i Filmer/Serier.** (skärmdump `qa2-tv-filmer-via-shortcut.png`)
Samma mönster som V1, plus att "Hämta nu" ligger i samma rad som "Favoriter" medan Live gör den till en
egen knapp. Kod: `CatalogPane.kt` (kolumnen med `width(260.dp)`, rad 748).

**V3 – Antal/hämtad-raden radbryts i Live men inte i Filmer.** Kolumnen är 208 dp i Live
(`LivePane.kt` rad 1427) och 260 dp i katalogen (`CatalogPane.kt` rad 748). På TV radbryts
"14 av 14 kanaler · hämtad 6 dec." till två rader i Live (`08:17` hamnar på egen rad i skärmdumpen) men
får plats i Filmer. Följden är att kontrollstapeln blir en rad högre i Live än i Filmer – en synlig
obalans mellan två närliggande sektioner.

**V4 – Bakgrunden staplas i fyra lager och konkurrerar med innehållet.** `AppBackdrop` lägger
`BackdropBrush` + artwork + `HeroScrim` + vertikal gradient + vinjett, och panelerna ovanpå har egna
gradienter (`TvSurfaces.kt` `InfoPanel`, `MovieDetailPane`, `SettingsPane`). På hemskärmen ligger
därtill ett stort omslag som bakgrund *bakom* korten med samma omslag. Kod: `AppChrome.kt`
(`AppBackdrop`), `Tokens.kt` (`BackdropBrush`), `TvSurfaces.kt`.

**V5 – Scrim- och ytfärger är hårdkodade utanför tokens.** Minst 15 ställen: `MediaCard.kt`
(kortscrim, betygsbakgrund), `MobileComponents.kt` (flera `0x66…`/`0x77…`/`0xB3…`), `CatalogPane.kt`
(hero-scrims `0x99060A11`/`0xB3060A11`), `PlayerScreen.kt` (overlay, spårrad), `PlayerSeekRail.kt`,
`SourcesScreen.kt`, `XtreamLoginDialog.kt`, `TvButton.kt` (GHOST-fokus), `TvSurfaces.kt`,
`MovieDetailPane.kt`, `SettingsPane.kt`. Följden är att en ändring av "glas"- eller scrimkänslan kräver
15 redigeringar, och att nyanserna redan glider isär (0x66 vs 0x77 vs 0xB3).

**V6 – Textstorlekar ner till 9 sp.** 9 sp: betygsbadge på kort (`MediaCard.kt` rad 125), statusbadge
(`TvSurfaces.kt` rad 229), sökträffarnas eyebrow (`MobileSearchScreen.kt` rad 274), serie-detaljens
eyebrow (`MobileSeriesDetailScreen.kt` rad 666). 10 sp: gruppräknare (`LivePane.kt` rad 1312) och
mobilens rail-/navetiketter (`MobileLibraryScreen.kt` rad 820, 887). På en TV på tre meters håll är
9 sp i praktiken oläsligt, och på mobil ligger 9–10 sp under vad som brukar räknas som läsbart.

**D1 – Två aktiva signaler i railen** (kvar sedan fas 6 C1). Fokus = vit pill, aktuell sektion = cyan
bjäle. När de pekar på olika poster ser två val aktiva ut samtidigt. Designförslag: låt bjälen vara
enda "aktuell"-signal och fokus enbart vara fokusring, eller dämpa bjälen när railen är i ikonläge.

**D2 – Bakgrunden kan tonas ned i stället för att byggas om.** Ett billigt alternativ till V4 är att
sänka artworkets opacitet i `AppBackdrop` (t.ex. 0,18 → 0,10) och ta bort den ena av de två vertikala
gradienterna. Det är en justering av två tal, inte en ny komposition.

### 3.2 Bilder

**V7 – Hero beskär porträtt till 16:9.** `CatalogPane.kt` hero: bilden fyller höger 58 % med
`ContentScale.Crop`. Ett 2:3-omslag tappar cirka halva höjden; i `qa2-tv-filmer-via-shortcut.png` syns
motivet hårt beskuret i över- och underkant. Designfråga, men konsekvensen är att appens största
bildelement visar minst av bilden.

**V8 – Fem kortbredder för samma innehållstyp.** `CatalogPane.kt` rad 299 (`PosterWidth = 164.dp`),
`HomePane.kt` (168/240 dp), `FavoritesPane.kt` (160/200/240 dp), `MobileWindow.kt` (132/210 dp),
`MobileMovieDetailScreen.kt` (124×186) / `MobileSeriesDetailScreen.kt` (118×177). Samma poster byter
storlek och därmed beskärningspunkt mellan Hem, Filmer och Favoriter – och på mobilen mellan rail och
detaljvy. Kortets egen dokumentation säger uttryckligen motsatsen – "a poster in Hem, Filmer and
Favoriter is the same size and weight everywhere" (`MediaCard.kt` rad 62–64) – men storleken sätts av
anroparens `width`, inte av komponenten.

**V9 – Favoritrutnätet blandar cellbredd och kortbredd.** `FavoritesPane.kt`: `GridCells.Adaptive(172.dp)`
men korten begär 240 dp (grupp, wide), 160 dp (poster) och 200 dp (wide). Resultatet är att cellerna
blir 172 dp breda medan korten vill vara 160–240 dp, vilket ger ojämna rader, luft i vissa celler och
ihoptryckta kort i andra. Dessutom hamnar 16:9-gruppkort och 2:3-posters i samma rad, så radhöjden
styrs av det högsta kortet. **Kodverifierat; ingen favoritskärmdump finns från 2.1.0, så det visuella
utfallet är inte fotograferat i denna fas.**

**V10 – Detaljomslagen har fasta pixelytor.** `MovieDetailPane.kt` rad 201 (`width(232.dp)` + 2:3),
`MobileMovieDetailScreen.kt` (124×186 / 220×330), `MobileSeriesDetailScreen.kt` (118×177). Med `Crop`
på leverantörens `cover`/`logoUrl` kapas motivet om bilden inte är 2:3. Fungerar med dagens testdata,
men är en tyst förutsättning om bildformatet.

**V11 – Logotyprutan har tre storlekar och två beteenden.** 58×40 (`MobileComponents.kt`
`MobileChannelRow`), 52×30 (`LivePane.kt` kanalrad), 44×28 (`TvSurfaces.kt` informationspanel), alla med
`Fit`. En kvadratisk logotyp får då olika stora tomma ytor i de tre sammanhangen. I QA-datan syns
"…"-platshållare – det är testserverns bilder, inte ett renderingsfel (fas 6 B1 är åtgärdad:
`ChannelLogo.kt` har fallback till initial).

**D3 – Ingen bildplatshållare.** `AsyncImage` saknar `placeholder`/`error`-mål, så en långsam bild är en
tom mörk yta. En tonad yta i rätt bildförhållande (inte shimmer) skulle göra laddning mindre "trasig".

**D4 – Använd 16:9-backdrop när leverantören har en.** Xtream-katalogen har ofta både porträtt och
bredbild. Att välja bredbild till hero/bakgrund och porträtt till kort vore den riktiga lösningen på
V7, men kräver att modellen får ett andra bildfält – alltså en dataändring, inte bara layout.

### 3.3 Responsiv layout

**V12 – Mobilens hemskärm har ingen kompakt variant.** I landskap 914×411 dp tar heron (42 sp, två
knappar, beskrivning) nästan hela höjden och bara en remsa av "Favoritkanaler" syns ovanför
bottennaven (`artifacts/inv-landscape-catalog.png`). Katalogen har `compactHeader`
(`MobileCatalogScreen.kt`) och topbaren har en egen kort variant, men `MobileHomeScreen` får ingen
höjdparameter och ritar samma hero oavsett fönsterhöjd. `compactHeight` finns alltså i
`MobileWindow.kt` men används inte av Hem.

**V13 – Varumärket dubbleras på mobilen** (kvar sedan fas 6 C2). Topbaren visar "Xtream · qa" +
"NORTHSTREAM TV", och hemskärmens hero upprepar "NORTHSTREAM TV / Xtream · qa / 14 kanaler…" direkt
under. Verifierat i `artifacts/qa3-phone-series.png` (toppbar + eyebrow "SERIER") och i
landskapsdumpen (toppbar + herons profilnamn). Kod: `MobileLibraryScreen.kt` (topbar), `MobileHomeScreen.kt`
(hero).

**V14 – Fasta kolumnbredder på TV.** `LivePane.kt` 1414/1427 (248/208 dp), `CatalogPane.kt` 748
(260 dp), `GuidePane.kt` 381 (200 dp), `SearchPane.kt` 209 (480 dp), `SettingsPane.kt` 379 (200 dp),
`GuidePane.kt` 782 (620 dp dialog), `MovieDetailPane.kt` 201/235 (232/112 dp), `TvSurfaces.kt` `InfoLine`
(118 dp). Ingen av dessa paneler mäter fönstret; bara `SourcesScreen.kt` gör det. Vid 960×540 dp (dagens
TV) ryms allt, men vid 720p eller ett litet fönster är Live-kolumnen (208 + 16 + 248 dp) en tredjedel av
bredden innan tablån börjar. **Kodverifierat; 720p har inte körts i denna fas.**

**V15 – Guide och Live använder olika EPG-geometri.** Guide: kanalkolumn 200 dp, radhöjd 68 dp,
4 dp/minut, rubrikhöjd 32 dp (`GuidePane.kt` rad 381, `MINUTE_WIDTH`, rad 1064). Live: 248 dp,
56 dp, 1,8 dp/minut, 34 dp (`LivePane.kt` rad 1414–1428). Samma tablå ser alltså olika ut i två vyer –
Live visar drygt dubbelt så långt tidsspann per skärmbredd som Guide.

**V16 – Metadata-etiketter har olika bredd.** `InfoLine` använder 118 dp (`TvSurfaces.kt`) och
`DetailRow` 112 dp (`MovieDetailPane.kt` rad 235) för samma sorts etikett (År/Genre/Speltid/Betyg). I
praktiken startar värdena på olika x i spelarinfo, filmdetalj och profilpanel.

**D5 – Guideblockens text vid smala program.** 30 minuter = 120 dp vid 4 dp/minut; titlar klipps
("Barna tim…", "Konse…" i `qa-tv-live2.png`) och mycket korta program blir utan läsbar titel. Förslag:
minsta blockbredd med titel på två rader och tid endast när bredden räcker. Delvis en datafråga (QA-datan
har långa titlar), därför designförslag.

**D6 – Fast höjd kontra `fontScale`.** `NavBar` 60 dp, railrad 46 dp, guiderad 68 dp, `NavPill`
minHeight 44 dp, mobil rail 64 dp: alla är fasta höjder med text inuti. Vid `fontScale` 1,3–2,0 klipps
texten sannolikt. Inte testat i denna fas; föreslås som egen testpunkt i 12.1.

**V17 – Bakgrundsgradientens radie är i px.** `Tokens.kt` `BackdropBrush` använder `radius = 2200f`
rått i px, inte via `with(density)`. Gradienten får därför olika relativ utbredning på 420 dpi (telefon)
och 320 dpi (TV). Låg påverkan, men det är samma sorts densitetsberoende som fas 9.x rensade bort
på annat håll.

### 3.4 Konsekvens mellan appens delar

**V18 – Sidhuvud saknas i tre sektioner.** `PageHeader` används i Guide, Favoriter, Sök, Inställningar
och Browse (Start), men inte i Live, Filmer eller Serier. På TV börjar Filmer med "12 av 12 · hämtad…"
utan att någonstans säga "Filmer". Kombinerat med att railen bara visar ikoner (V19) betyder det att
ingen text på skärmen talar om vilken sektion man är i.

**V19 – Railen visar bara ikoner när fokus är i innehållet.** `SideNav.kt` rad 106–110 animerar railen
mellan 88 och 226 dp, och i ikonläge återstår bara ikoner + cyan bjälke. Tillsammans med V18 blir
sektionsidentiteten enbart en ikon.

**V20 – Samma handling i tre utföranden.** "Hämta nu" är (a) `TvButton` i en rad (Filmer), (b) egen
full-width-knapp (Live) och (c) textlänk (mobil, `CatalogRefreshAction`). Tre visuella vikter för samma
funktion.

**V21 – Fem stjärnkomponenter.** `TvSurfaces.kt` `StarButton` (44 dp, vit ring), `MobileComponents.kt`
`StarButton` (40 dp), `GroupFavoriteStar.kt` (44 dp, `TextPrimary`-ring 2 dp, pill alpha 0,16),
`LivePane.kt` kanalradens stjärna (28 dp, egen fokusram) och `MediaCard.kt` kortets stjärna (13 sp, utan
fokus). Färg, storlek och fokusbeteende skiljer sig mellan dem.

**V22 – Rå `TextStyle(fontSize = …)` i stället för typskalan, åtta ställen.** `PlayerScreen.kt` 821,
`ChannelLogo.kt` 74, `LivePane.kt` 410/683/769, `CatalogPane.kt` 849, `SortButton.kt` 77/81. Därtill
avvikande storlekar på enskilda ställen: hero-betygschip 12 sp (`CatalogPane.kt`), `NavPill`
labelSize 14/13, `GroupSavePill` 13, `MetaChip` 11. Typskalan (11–42 sp) är därmed inte längre den enda
källan till textstorlek.

**D7 – Vald grupp i två visuella språk.** På TV markeras vald grupp med band + vänster accentbjälke; på
mobil är vald chip en fylld cyan pill. Skillnaden är försvarbar mellan plattformar, men bör vara
medveten och dokumenterad, inte slumpmässig.

**V23 – Kortens undertext skiljer sig.** `MediaCard` ritar alltid en undertextrad även när undertexten
saknas (`subtitle.orEmpty()`, `MediaCard.kt` rad 187–197), medan `PosterTile` i katalogen inte har någon
undertext alls. Samma radkort får därför olika höjd i Hem och Filmer, och tomma undertexter lämnar en
rad tom yta.

### 3.5 TV och fjärrkontroll

**V24 – Fokusordningen blir geometrisk och därmed ojämn mellan grupprader.** "Alla"-raden saknar
stjärna, så `RIGHT` från "Alla" går till rutnätet medan `RIGHT` från en grupprad går till stjärnan.
Verifierat i fas 11.0-QA. Inte ett fel i sig, men en inkonsekvens användaren möter direkt.

**D8 – Radens marginal skiljer mellan Hem och Filmer.** Kortets inre marginal är 6 dp
(`FocusableTile.kt` rad 82), så fokusring (2 dp) + lyft (1,035×) ryms precis. Men **radens** marginal
skiljer: `HomePane` har gutters (rad 362), medan `CatalogPane` bara har `PaddingValues(end = 24.dp,
bottom = 8.dp)` (rad 393). Första kortet i Filmer/Serier har alltså ingen vänstergutter, och där kan
fokusringen närma sig radens klippyta. **Inte fotograferat** – bör verifieras i 12.2 innan kortbredderna
ändras. Det är inte samma fel som fas 6 A3, som är åtgärdat för Hem.

**D9 – Guide-dialogens fasta 620 dp.** Fungerar på 960×540 dp men är den enda dialog som inte är
proportionell; `SourcesScreen` använder `fillMaxWidth(0.94f).widthIn(max = 640.dp)`. Låg prioritet.

---

## 4. Tidigare problem som redan är lösta (ska inte återinföras)

| Fas 6-fynd | Status i 2.1.0 | Bevis |
| --- | --- | --- |
| A1 EPG-tidslinjen kollapsade till lodrät remsa | **Löst** – egen tablå med 248 dp kanalkolumn, horisontell minutskala | `qa-tv-live2.png` |
| A2 Kanalnamnet klipptes vid högerkanten | **Löst** – informationspanel med marginal, namn högerställt innanför panelen | `qa-tv-live2.png` |
| A3 Fokusringen klipptes på första kortet | **Löst** – gutters i `HomePane` + `MediaCard` inre marginal | kod + `qa2` |
| A4 "Logga ut" klipptes i railen | **Löst** – 46 dp radhöjd, "Byt profil" ersätter utloggning i railen | `qa2-tv-filmer-via-shortcut.png` |
| B1 Kanallogotyper renderades inte | **Löst/omklassat** – `ChannelLogo` har fallback; QA-seriens "…" är testserverns platshållarbilder | kod + dump |
| B2 Rubrikrader klipptes med ellips | **Delvis kvar** – nytt fynd V3 (208 dp i Live radbryter) | `qa-tv-live2.png` |
| B3 Guiden visade fel tidsfönster | **Löst** – rubriken visar datum och klockslag som stämmer med tidlinjen | `qa-tv-live2.png` |
| B4 "Pågår"-blocket saknade titel | **Löst** – alla block har titel | `qa-tv-live2.png` |
| B5 Dubblerad metadata på detaljsidorna | **Löst** – `MovieDetailPane` har en kommentar om att metadatan bara finns i etikettraderna | `MovieDetailPane.kt` rad 128–130 |
| C1 Två aktiva markeringar i railen | **Kvar** – se D1 | `qa2` |
| C2 Varumärket upprepas på mobilen | **Kvar** – se V13 | `qa3` + landskap |
| C3 Betyg saknas på TV-korten | **Delvis löst** – katalogposters visar betyg; hemkorten har ingen betygsparameter | kod |

Från fas 9.7-serien är följande **löst och ska lämnas ifred**: källskärmens tvåkolumnslayout som faller
till en kolumn i smala fönster, proportionell profilkolumn (320–560 dp), fokuskedjan i källor
(`SourcesDpadFocusChainTest`), skrollning i profillistan och rotation på startskärmen. Från fas 6 är
också designsystemets grund (typskala, färgtokens, primär/sekundär/tertiär-knappar, dialoger) fastställd
och ska inte ritas om.

---

## 5. Riskbedömning per föreslagen ändring

Risk = sannolikhet att något befintligt beteende försämras, inte hur svårt det är att skriva.

| # | Ändring | Risk | Varför | Skydd |
| --- | --- | --- | --- | --- |
| R1 | `PageHeader` i Live/Filmer/Serier (V18) | **Låg** | Ren tilläggsyta ovanför befintlig layout; påverkar höjdbudget i Live där tablån redan är trång | Fota båda skärmarna före/efter; `LiveRemoteTest`, `CatalogPaneTest` |
| R2 | Minska/omgruppera kontrolytorna i TV-kolumnen (V1, V2, V20) | **Medel** | Tar bort eller flyttar fokuserbara element → fokusordning och D-pad-steg ändras; test-TAG:ar kan försvinna | `LiveRemoteTest`, `CatalogPaneTest`, `HomeRemoteTest`; manuell D-pad-runda |
| R3 | Likrikta kolumnbredd Live 208 → 248/260 eller gemensam token (V3, V14, V15) | **Medel** | Bredare kolumn tar plats från tablån; smalare radbryter mer; guide/live-test som letar semantik kan påverkas | Fota 960×540 dp; mät tablåbredd före/efter |
| R4 | Gemensam bild-/logopolicy och färre kortbredder (V7, V8, V10, V11, D4) | **Medel–hög** | Rör alla listor samtidigt; bildval kan kräva modellfält; `FavoritesPane`-rutnätet behöver räknas om | En sektion i taget; `gridColumnsFor` återanvänds; tester per pane |
| R5 | Skriv om favoritrutnätet (V9) | **Medel** | Enda stället där kortbredd och cellbredd redan är i konflikt; grupp- och poster-kort blandas | `FavoritesPane`-tester + dump av Favoriter på TV |
| R6 | Mobil hemskärm kompakt i landskap (V12) | **Låg–medel** | Ny gren i en skärm som saknar den i dag; risk att porträtt-/tablettlayout påverkas om tröskeln sätts fel | `MobileWindow`-tröskel 480 dp; fota porträtt + landskap |
| R7 | Ta bort varumärkesdubbleringen (V13) | **Låg** | Endast text i topbar/hero; risk att skärmen känns tom om båda tas bort | Fota Hem/Serier porträtt + landskap |
| R8 | Nya tokens för fokus/scrim + bort med rå `TextStyle` (V5, V21, V22, D1) | **Låg–medel** | Ren refaktorering visuellt, men tokennamn kan kollidera och 15+ filer rörs; fokusfärg är känslig på TV | Ett token i taget; kontrastmätning; fota fokus på mörk yta och på bild |
| R9 | Höj 9–10 sp till minst 11 sp (V6) | **Låg** | Kan ge radbrytning i badge/chips | Fota kort, chips, mobil rail |
| R10 | Guide-blockens text (D5), `fontScale` (D6), px-radie (V17), dialog 620 dp (D9) | **Låg** | Lokala, få rader | Riktad dump per punkt |

---

## 6. Rekommenderad prioriteringsordning

Ordföljden är vald efter *upplevd vinst per risk*, inte efter kodvolym.

1. **Sektionsidentitet på TV** (V18, V19, V3). Störst effekt för minst risk: rubrik i Live/Filmer/Serier
   och enhetlig antal/hämtad-rad. Löser samtidigt att railen bara visar ikoner.
2. **Kontrollstapeln i TV-kolumnen** (V1, V2, V20). Gruppera sök + sortering + filter till en yta,
   låt "Hämta nu" vara sekundär. Kräver D-pad-verifiering.
3. **Kortbredder och bildbeskärning** (V7, V8, V10, V11, V23). En bredd per innehållstyp via token,
   logotypruta med gemensamt bildförhållande, hero medvetet komponerad.
4. **Favoritrutnätet** (V9). Följer naturligt på 3 eftersom det är samma komponenter.
5. **Mobil landskap** (V12, V13). Tydligast svaghet på mobil, men bara i landskap.
6. **Tokens, typografi och små texter** (V5, V6, V21, V22, D1). Städning som gör 1–5 billigare att
   underhålla; bör komma efter att besluten om ytor och kort är tagna.
7. **Senare/valfritt** (D2, D3, D5, D6, D9, V17). Bakgrundstoning, bildplatshållare, guideblockstext,
   `fontScale`-härdning, px-radie, dialogbredd.

---

## 7. Förslag på avgränsade delmoment

Varje delmoment ska vara fristående, byggbart och testbart för sig.

### Fas 12.1 – Sektionsidentitet och kolumnmått på TV (P1 + P2)
* `PageHeader` i `LivePane`, `CatalogPane` (både Filmer och Serier) med samma rubriknivå som Guide.
* En gemensam kolumnbredd för antal/hämtad + grupplista (förslag: 248 dp som Live, eller en
  `ColumnWidth`-token), så raden inte radbryts i ena sektionen och inte i den andra.
* Gruppera sök + sortering + filter till en visuell yta; "Hämta nu" blir sekundär handling i båda
  sektionerna.
* **Inte** i 12.1: kortbredder, bilder, mobil layout.
* Tester: `LiveRemoteTest`, `CatalogPaneTest`, guide-/katalogfokus; manuell D-pad-runda på TV.

### Fas 12.2 – Bilder och kort (P3 + P4)
* En bredd per innehållstyp som token (poster/wide/grupp) och en gemensam logotypruta.
* `FavoritesPane`: räkna kolumner (återanvänd `gridColumnsFor`) i stället för `Adaptive(172.dp)` med
  fasta kortbredder; separera gruppkort och poster i egna rader.
* Hero: medvetet val mellan `Crop` på bredbild och `Fit`/tonat porträtt; dokumentera i koden varför.
* Bildplatshållare i rätt bildförhållande (D3) om det ryms inom omfånget.
* **Inte** i 12.2: nytt bildfält i modellen (D4) – det är en dataändring och ska beslutas separat.
* Tester: pane-tester per sektion, `SourcesResponsiveLayoutTest` som referens för dp-assertions.

### Fas 12.3 – Mobil landskap och små höjder (P5)
* Kompakt hero i `MobileHomeScreen` när `compactHeight` (eller höjd < 480 dp) gäller.
* Ta bort varumärkesdubbleringen mellan topbar och hero.
* **Inte** i 12.3: porträttlayouten, som redan fungerar.

### Fas 12.4 – Tokens, typografi och fokus (P6)
* `FocusRing`, `FocusFill`, `SurfaceScrim`/`GlassFill` i `Tokens.kt`; ersätt de ~15 hårdkodade
  färgerna.
* Ta bort rå `TextStyle` till förmån för `Type`; höj 9–10 sp till 11 sp där texten är läsbar information.
* En stjärnkomponent med storleksparameter i stället för fem varianter.
* **Inte** i 12.4: ny färgpalett – endast konsolidering av befintliga värden.

### Fas 12.5 (förslag) – 720p/små fönster och guideblock (P7)
* `BoxWithConstraints`-trösklar i Live/Catalog (mönstret finns redan i `SourcesScreen`).
* Guideblockens text vid korta program; `fontScale`-härdning av fasta radhöjder; px-radie → dp.

---

## 8. Testplan per förbättring

Grundprincipen: en ändring i taget, samma skärmbild före och efter, och alltid både mobil och TV även
om ändringen "bara" gäller en plattform – layouten delar komponenter.

### 8.1 Mobil (`emulator-5554`, 1080×2400 @ 420 dpi)
1. **Porträtt:** Hem, Live, Filmer, Serier, Sök, Favoriter, filmdetalj, seriedetalj, Inställningar,
   Källor. Kontrollera att inget klipps vid kanterna, att chipsraden går att scrolla och att sista
   chipet inte ser avklippt ut.
2. **Landskap:** `wm size 2400x1080` → samma tio skärmar → `wm size reset`. Detta är den enda
   emulatorinställning som ändras, och den ska alltid återställas och verifieras
   (`Physical size: 1080x2400`, ingen override).
3. **Liten bredd:** `wm size 720x1600` (≈274 dp) för att kontrollera att rubrik + "Hämta nu" + sökfält
   fortfarande får plats; därefter `reset`. (Källor i denna bredd är redan verifierad i fas 9.7.)
4. **Textskala:** `adb shell settings put system font_scale 1.3`, starta om appen, kontrollera nav,
   chips och kort; återställ till 1.0.
5. **Bilder:** en katalog med både 2:3-porträtt och 16:9-still i `cover` för att se beskärningen i hero,
   detalj och kort.

### 8.2 Android TV (`emulator-5556`, 1920×1080 @ 320 dpi → 960×540 dp)
1. **Fokus:** med bara D-pad – rail → vänsterkolumn → grupplista → rutnät → tillbaka. Kontrollera att
   ringen syns på mörk yta, på bild och i radernas första/sista kort (ingen klippning).
2. **Guide:** öppna programdialog, stäng, kontrollera att fokus återgår till samma program.
3. **Live:** kanalbyte med `CHANNEL_UP/DOWN`, "Dölj info", "TV-guide"; kontrollera att tablåns
   kanalkolumn och tidsaxel linjerar.
4. **Skrollning:** lång grupplista och lång rad – fokus ska följa med och listan ska inte hoppa.
5. **720p:** `wm size 1280x720` + `wm density 240` (≈853×480 dp) på TV-emulatorn, fota Live/Filmer,
   återställ med `wm size reset` + `wm density reset`. Detta är den enda kontroll som kräver
   inställningsändring och ska bara göras i 12.1/12.5, inte i inventeringen.

### 8.3 Per ändring
| Ändring | Mobil | TV |
| --- | --- | --- |
| `PageHeader` (R1) | att rubriken inte dubbleras med topbaren | att rubriken ryms utan att tablån trycks ut |
| Kontrollytor (R2) | – | full D-pad-runda + dump av vänsterkolumnen |
| Kolumnmått (R3) | – | 960×540 **och** 853×480 |
| Kortbredd/bilder (R4) | rail + detalj + sök | Hem/Filmer/Favoriter sida vid sida |
| Favoritrutnät (R5) | favoritfliken | Favoriter på TV, både tomt och fullt |
| Landskap (R6) | 914×411 dp | – |
| Varumärke (R7) | porträtt + landskap | – |
| Tokens/typografi (R8) | fokus på mörk yta, chips, badges | fokus på bild + fokusringens kontrast |
| Små texter (R9) | 9 sp-ytorna | betygsbadge och statusrad på 3 m |

---

## 9. Begränsningar i denna inventering

* **720p-TV är inte körd.** V14 är kodverifierad; den faktiska trängseln vid 853×480 dp är inte
  fotograferad.
* **Favoritskärmen är inte fotograferad** i 2.1.0. V9 är kodverifierad, inte visuellt bekräftad.
* **Spelarens overlay** har granskats i kod (hårdkodade färger, fokusring `Color.White`) men inte
  fotograferats i denna fas; fas 6 noterade att spårpanelen aldrig nåddes med D-pad.
* **`fontScale` är inte testad** (D6) – det kräver en inställningsändring och en omstart.
* **Riktiga leverantörsbilder saknas.** QA-serverns bilder är syntetiska platshållare, så V7/V10/V11
  visar *principen* (porträtt i brett fält) men inte hur en verklig leverantörs blandning av bildformat
  ser ut.
* **Fysisk mobil/TV har inte använts** i denna fas; allt enhetsarbete är gjort på emulatorerna.
* Inga tester har körts och inga byggen gjorts – fasen är avsiktligt ren inventering. Innan 12.1
  påbörjas bör sviten köras en gång för att fastställa utgångsläget (senast kända: 750 tester, 100
  klasser, 0 fel).

---

## 10. Vad som INTE föreslås

För att undvika att tidigare arbete rivs upp föreslås **inte**: en ny färgpalett eller nytt typsnitt, en
ombyggnad av källskärmens layout, ändrad fokusmodell (fokusring + lyft behålls), ändrade brytpunkter i
`MobileWindow`, ändrad guide-rutnätslogik eller ändrad bildcache. Dessa fungerar och är verifierade i
tidigare faser.
