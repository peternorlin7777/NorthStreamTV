# Fas 12.2 – Enhetliga kortbredder och egen grupprad i Favoriter

**Typ:** avgränsad produktionsändring + verifiering. Ingen commit, ingen push, ingen release-APK,
`versionCode 6` / `versionName 2.1.0`, `applicationId com.northstream.tv` och signeringsnyckeln är
oförändrade. Ingen favoritlagring, ingen profilidentifiering, ingen bildcache och inget nätverk har
rörts.

**Utförd:** 7 dec. 2026.

**Resultat i rad:** Varje kort har nu en bredd som hör till dess form (poster 164 dp, bredkort
240 dp) med formberoende marginal (4 respektive 6 dp), och Favoriter ritar sparade grupper i en egen
rad ovanför posterna/kanalerna med egen kolumnberäkning. Sex produktionsfiler, 169 tillagda och 55
borttagna rader, en ny testklass med 8 tester. Hela sviten: 101 klasser / 759 tester / 0 fel /
0 skippade.

---

## 1. Ändrade filer

| Fil | Ändring |
| --- | --- |
| `ui/theme/Tokens.kt` | +37 rader: `object CardSize` (`poster = 164.dp`, `wide = 240.dp`, `posterInset = 4`, `wideInset = 6`) och `object CardRatio` (`poster = 2f/3f`, `wide = 16f/9f`). Inga nya `Space`-steg, ingen färg, ingen typografi. |
| `ui/components/MediaCard.kt` | 18 rader: marginalen är formberoende (`posterInset` / `wideInset`), `aspectRatio` läser `CardRatio`, de lokala `POSTER_RATIO`/`WIDE_RATIO` är borta. Posterbilden har testtaggen `<testTag>_artwork` (testkrok, ingen visuell effekt). |
| `ui/library/HomePane.kt` | 3 rader: `.width(if (card.poster) CardSize.poster else CardSize.wide)`. |
| `ui/library/CatalogPane.kt` | 25 rader: lokala `PosterWidth` borta, `CardSize.poster` i railen, `CardRatio.poster`, `padding(CardSize.posterInset.dp)`, `_artwork`-tagg i `PosterTile`. |
| `ui/library/FavoritesPane.kt` | 138 rader: grupprad som eget `LazyRow`-header-item (`GridItemSpan(maxLineSpan)`), poster/kanal i `itemsIndexed` centrerade i cellen, `favoritesGridMinSize(kind)` och `favoritesCardWidth(poster)` som `internal`-funktioner, `firstFocus` på exakt en nod. |
| `ui/mobile/MobileComponents.kt` | 3 rader: `aspectRatio(2f / 3f)` → `aspectRatio(CardRatio.poster)`. Samma värde, ingen geometriändring. |
| `src/test/java/com/northstream/tv/ui/CardGeometryTest.kt` | Ny fil, 8 tester (avsnitt 5). |

`git diff --stat` för de sex produktionsfilerna: **6 filer, 169 tillagda, 55 borttagna**.
(Utöver dessa ligger fas 12.1:s ocommittade rubrikarbete i `LivePane.kt` och `LibraryScreenTest.kt`
kvar orört.)

---

## 2. Måtten

### 2.1 Tokens

| Token | Värde | Används av |
| --- | --- | --- |
| `CardSize.poster` | 164 dp | Hem, Filmer, Serier, Favoriter (poster), mobilens kortbredd är oförändrad (fyller cellen) |
| `CardSize.wide` | 240 dp | Favoriter (kanal och grupp) |
| `CardSize.posterInset` | 4 dp | `MediaCard` när `poster = true`, `CatalogPane` |
| `CardSize.wideInset` | 6 dp | `MediaCard` när `poster = false` – det värde som alltid använts |
| `CardRatio.poster` | 2:3 | poster |
| `CardRatio.wide` | 16:9 | kanal, grupp |

Bildytorna blir därmed `164 − 2·4 = 156 dp` och `240 − 2·6 = 228 dp`.

### 2.2 Varför formberoende marginal

Marginalen låg tidigare på 6 dp för alla kort. Med en gemensam 4 dp hade bredkortet vuxit från 228
till 232 dp bildyta i Hem och på mobilen – en ändring ingen bett om. Med formberoende marginal
behåller bredkortet exakt sin bildyta och postern får 156 dp, vilket är den bildyta Hem (168 − 12)
och Filmer (164 − 8) redan ritade.

Bildytan är därför identisk i alla vyer. Utanför Favoriter ändras bara kortets *yttre* box i Hem
(168 → 164 dp), vilket drar ihop radens pitch med 4 dp. Exakta följder står i 2.5.

### 2.3 Uppmätta värden på TV (1920×1080, 320 dpi, densitet 2,0)

Ytterbredder och kortkanter nedan är lästa ur vyhierarkin med `uiautomator dump` (Compose-nodernas
`bounds`), inte ögonmätta ur skärmdumpar. Bildytan är kortet minus 2 × inset (4 dp för poster, 6 dp
för bredkort); just den siffran är aritmetik på det uppmätta yttermåttet och dessutom assertad i
testerna.

| Vy | Ytterbredd (mätt) | Bildyta | Rad/kolumner |
| --- | --- | --- | --- |
| Hem, posterrail | 328 px = 164 dp | 312 px = 156 dp | rad, 4 helt synliga + 5:e skymtar |
| Hem, favoritkanaler | 480 px = 240 dp | 456 px = 228 dp | rad (2 sparade kanaler) |
| Filmer | 328 px = 164 dp | 312 px = 156 dp | rad med 14 dp mellanrum, 3 helt synliga + 4:e skymtar |
| Serier | 328 px = 164 dp | 312 px = 156 dp | rad med 14 dp mellanrum, 3 helt synliga + 4:e skymtar |
| Favoriter / Filmer | 328 px = 164 dp | 312 px = 156 dp | rutnät, 4 kolumner, cell 196,5 dp |
| Favoriter / Kanaler | 480 px = 240 dp | 456 px = 228 dp | rutnät, 3 kolumner, cell 266 dp |
| Favoriter, grupprad | 480 px = 240 dp | 456 px = 228 dp | egen rad |

Uppmätta kortkanter i Favoriter (vyhierarkin): poster på x = 253 och 670 px, alltså pitch
417 px = 208,5 dp = cell 196,5 + 12 dp mellanrum; kanaler och gruppkort på x = 246/220 och 802 px,
alltså pitch 556 px = 278 dp = cell 266 + 12. Korten är centrerade i cellen: cellens vänsterkant
ligger på 220 px, och kortet börjar (393 − 328)/2 = 32,5 px (poster) respektive (532 − 480)/2 = 26 px
(kanal) in – mätt 33 respektive 26 px.

På Filmer och Serier är posterna en `LazyRow` med 14 dp mellanrum, inte ett rutnät: korten ligger på
x = 776, 1132 och 1488 px, pitch 356 px = 178 dp = 164 + 14, och det fjärde kortet klipps av radens
slut.

Före ändringen ritade Favoriter 148 dp bildyta (296 px) i en 172 dp-cell och kanalkort på 200 dp; det
är den största visuella skillnaden i fasen.

### 2.4 Varför testet säger 6/4 kolumner och TV:n 4/3

Samma formel, olika bredd. `GridCells.Adaptive(minSize)` ger
`n = floor((innehållsbredd + mellanrum) / (minSize + mellanrum))`, och cellen blir
`(innehållsbredd − (n − 1) × mellanrum) / n`.

| | Testfönster (Robolectric) | TV (1920×1080 @320 dpi) |
| --- | --- | --- |
| Fönsterbredd | 1280 dp (`sv-w1280dp-h720dp`) | 960 dp (1920 px vid densitet 2,0) |
| Rad-padding höger | −24 dp | −24 dp |
| Sidonav (kollapsad) | −88 dp | −88 dp |
| Spacer | −18 dp | −18 dp |
| **Pane** | **1150 dp** | **830 dp** |
| Rutnätets `contentPadding` | −8 dp (4 + 4) | −8 dp (4 + 4) |
| **Rutnätets innehållsbredd** | **1142 dp** | **822 dp** |

* Poster, test: `floor((1142 + 12) / 176) = 6`, cell `(1142 − 60) / 6 = 180,33 dp` (7 celler hade
  blivit 152,9 dp < 164 och förkastas).
* Kanal, test: `floor((1142 + 12) / 252) = 4`, cell `(1142 − 36) / 4 = 276,5 dp`.
* Poster, TV: `floor((822 + 12) / 176) = 4`, cell `(822 − 36) / 4 = 196,5 dp` – exakt den pitch som
  mättes i 2.3.
* Kanal, TV: `floor((822 + 12) / 252) = 3`, cell `(822 − 24) / 3 = 266 dp` – också den mätt.

Skillnaden är alltså enbart tillgänglig bredd: 1142 dp i testfönstret mot 822 dp på TV:n. Samma kod,
samma minsta cellbredd; TV:n får plats med färre celler. Att TV-resultatet verkligen är 4 poster- och
3 kanalkolumner vid ~830 dp bekräftas av de uppmätta cellbredderna 196,5 och 266 dp ovan, som bara
kan uppstå med 4 respektive 3 kolumner i 822 dp.

Två följder värda att känna till, båda befintliga och oförändrade av fasen:

* Sidonavet är 88 dp kollapsat och 226 dp expanderat. När fokus går till navet krymper panen till
  692 dp och Favoriter ritar 3 posterkolumner i stället för 4 (mätt: pitch 464 px = 232 dp, cell
  220 dp). Med fasens gamla `minSize` 172 dp hade det också blivit 3, så beteendet är inte nytt.
* Filmer och Serier har en kontrollkolumn till vänster, så deras rad är smalare än Favoriters rutnät
  och visar 3 kort i taget. Det är en rad, inte ett rutnät – den rullar i sidled i stället för att
  radbrytas.

### 2.5 Hemkortens bredd: 168 → 164 dp

Hemraden har 12 dp mellanrum och `contentPadding` 4 dp i start och 8 dp i slut, så 830 dp pane ger
818 dp för korten.

| | Före (168 dp) | Efter (164 dp) |
| --- | --- | --- |
| Pitch (kort + mellanrum) | 180 dp | 176 dp |
| Kortets vänsterkanter, dp från radens start | 0 / 180 / 360 / 540 / 720 | 0 / 176 / 352 / 528 / 704 |
| Helt synliga kort vid 818 dp | 4 (`5 × 180 − 12 = 888 > 818`) | 4 (`5 × 176 − 12 = 868 > 818`) |
| Synligt av det femte kortet | 818 − 720 = 98 dp av 168 (58 %) | 818 − 704 = 114 dp av 164 (70 %) |
| Mellanrum mellan bildytorna | 180 − 156 = 24 dp | 176 − 156 = 20 dp |
| Mellanrum mellan kortens boxar | 12 dp | 12 dp |

Efter-värdena är mätta: korten ligger på x = 220, 572, 924, 1276 och 1628 px, dvs 0 / 176 / 352 /
528 / 704 dp från radens start, med bredden 328 px = 164 dp. Före-värdena är räknade ur den gamla
konstanten 168 dp och oförändrade mellanrum – de kunde inte mätas utan att bygga om koden.

Vad ändringen betyder i praktiken:

* **Antal helt synliga kort:** oförändrat, 4 på TV:n. (I testfönstrets 1138 dp blir det 6 både före
  och efter – tröskeln för ett sjunde kort ligger på 1248 dp före och 1220 dp efter.)
* **Placering:** korten 2–5 flyttas 4, 8, 12 respektive 16 dp åt vänster; bildytorna hamnar 20 dp i
  stället för 24 dp från varandra. Det femte kortet skymtar 16 dp mer, vilket är den tydligaste
  skillnaden på Hem.
* **Radbrytning och scrollning:** ingen påverkan. Hem-raderna är `LazyRow` och rullar i sidled; de
  radbryts aldrig, antalet kort i raden är oförändrat och `Show all`/fokusåterställningen rörs inte.
* **Bredkorten** (kanaler, grupper) är orörda: 240 dp ytterbredd, 228 dp bildyta, pitch 252 dp – mätt
till 480 px kort och 504 px pitch, dvs oförändrat mot före fasen.

Rapportens tidigare formulering "den enda synliga ändringen är Favoriter" var därför för snäv: det
som är identiskt är bildytan och alla andra ytor, medan Hem-raden blir 4 dp tightare per kort.

---

## 3. Favoriter: egen grupprad

* Sparade grupper och stjärnmärkta objekt blandas inte längre i samma rutnät. Grupperna ligger i en
  `LazyRow` inuti ett header-item med `GridItemSpan(maxLineSpan)` överst i `LazyVerticalGrid`.
  Raden scrollar alltså bort med rutnätet i stället för att permanent stjäla höjd från det.
* Rutnätets cellbredd räknas per chip: `favoritesGridMinSize(kind)` ger 164 dp för poster och
  240 dp för kanal. En gemensam cell på 164 dp hade klämt tillbaka kanalkortet mot cellen – precis
  den obalans fasen tar bort.
* Varje kort ligger i en `Box(fillMaxWidth, Center)` i cellen, så överskottsutrymmet hamnar som
  symmetrisk marginal i stället för att korten vänsterställs.
* Fokus: `firstFocus` sätts på gruppradens första kort när grupper finns, annars på rutnätets första
  objekt – exakt en nod, aldrig båda.

---

## 4. Fokusvägar på TV (emulator)

Verifierat med riktiga D-pad-händelser (`adb shell input keyevent 19/20/22`), dokumenterat i
skärmdumpar:

| Steg | Resultat | Dumpp |
| --- | --- | --- |
| Sort (sidhuvud) → ned | Filterchip | `phase-12.2-tv-dpad-chip-down.png` |
| Chip → ned | Gruppraden (gruppkortet får fokusram) | `phase-12.2-tv-dpad-chip-to-group.png` |
| Grupprad → ned | Första postern i rutnätet | `phase-12.2-tv-dpad-group-to-poster.png` |
| Poster → upp | Tillbaka till gruppraden | `phase-12.2-tv-dpad-poster-to-group.png` |

Utan sparade grupper går chip → ned direkt till första postern (verifierat i tom/fylld vy och i
`CardGeometryTest`). Fokusordningen sidhuvud → chip → innehåll är den som fanns före fasen.

---

## 5. Tester

Ny klass `app/src/test/java/com/northstream/tv/ui/CardGeometryTest.kt`, 8 tester:

1. `a poster card is 164 dp around 156 dp of 2-3 artwork` – ytterbredd och faktisk bildbredd.
2. `a channel card is 240 dp around 228 dp of 16-9 artwork`.
3. `posters and channel cards get their own grid arithmetic` – 6 poster- mot 4 kanalkolumner i
   samma pane, plus `favoritesGridMinSize`/`favoritesCardWidth`.
4. `a saved group is a wide card in its own row above the posters`.
5. `the focus walks from the group row into the posters and back`.
6. `without saved groups the first poster owns the focus`.
7. `existing favourites stay through a chip round trip and never leak to another profile`.
8. `hem, filmer and serier all draw the same poster card and artwork`.

### 5.1 Hela sviten

| Körning | Klasser | Tester | Fel | Skippade | Tid |
| --- | --- | --- | --- | --- | --- |
| Före (oförändrad kod) | 100 | 751 | 0 | 0 | 4m57s |
| Efter | 101 | 759 | 0 | 0 | 4m13s |

Båda körda med `testDebugUnitTest --rerun-tasks --no-build-cache`; siffrorna är räknade ur
JUnit-XML:erna, loggarna ligger i `artifacts/phase-12.2-test-before.log` och
`artifacts/phase-12.2-test-after.log`.

### 5.2 Avvikelser under arbetet

Inga produktionsfel. Tre testtekniska rättelser, alla i den nya klassen:

* `_artwork`-noden hittas bara med `useUnmergedTree = true` (Compose slår ihop kortets semantik).
* Kolumnräkningen behövde 6 dp tolerans: ett fokuserat kort translateras ~4,2 dp och Compose
  rapporterar den translaterade boundsen.
* Mitt eget första påstående var fel: `favoritesGridMinSize(CHANNEL)` förväntades vara 164 dp, men
  rätt värde är 240 dp. Testet rättades till det värde koden ska ha – ingen assertion togs bort och
  ingen tolerans lades till för att dölja felet.

---

## 6. Emulator-QA

Debug-APK byggd från arbetskopian (16 787 363 byte), installerad på två emulatorer. Provider: lokal
QA-mock (`artifacts/qa/fas122/xtream_mock.py`, 14 kanaler / 12 filmer / 6 serier, syntetiska
omslag). Appens strängar visas på engelska eftersom emulatorns locale är `en-US`; det är layouten
som granskats.

### 6.1 Android TV (1920×1080, 320 dpi)

| Vy | Dumpp |
| --- | --- |
| Startskärm utan profiler | `phase-12.2-tv-start.png` |
| Profil skapad (Connect + Save) | `phase-12.2-tv-profile-saved.png`, `phase-12.2-tv-library.png` |
| Favoriter, tom | `phase-12.2-tv-favorites-empty.png` |
| Hem (poster + favoritkanaler) | `phase-12.2-tv-home.png` |
| Filmer | `phase-12.2-tv-movies.png` |
| Serier | `phase-12.2-tv-series.png` |
| Live TV | `phase-12.2-tv-live.png` |
| Favoriter / Filmer (2 poster) | `phase-12.2-tv-favorites-posters.png` |
| Favoriter / Kanaler (2 kanaler) | `phase-12.2-tv-favorites-channels.png` |
| Favoriter med grupprad + rutnät | `phase-12.2-tv-favorites-group-row.png` |
| D-pad-vägarna | `phase-12.2-tv-dpad-*.png` (4 st) |

Kolumn- och kortmåtten i 2.3–2.5 mättes i en separat session mot samma APK: appen öppnades på
profilen `Xtream · qa` och vyhierarkin lästes med `uiautomator dump` i Favoriter (Kanaler och
Filmer), Filmer, Serier och Hem. Skärmdumpar från den körningen:
`artifacts/phase-12.2-verify-tv-state.png` (Favoriter/Kanaler med två kanalkort),
`…-verify-tv-home-row.png` (Hem, favoritrader) och `…-verify-tv-home-new-movies.png`
(Hem, `New movies`-raden med det femte kortet skymtande).

Gruppen sparades i Filmer (kategorin `Action` → Save group) och syns i Favoriter som ett 240 dp
bredkort med badge `GROUP` ovanför de två posterna. Profilbytet är verifierat genom att profilen
skapades från tomt läge: inga favoriter fanns innan, och de två stjärnmärkningarna plus gruppen
ligger enbart på `Xtream · qa`.

### 6.2 Mobil (1080×2340, 420 dpi)

| Vy | Dumpp |
| --- | --- |
| Startskärm + profil skapad | `phase-12.2-phone-start.png`, `phase-12.2-phone-profiles.png` |
| Hem, porträtt | `phase-12.2-phone-home.png` |
| Hem, landskap (topp av vyn) | `phase-12.2-phone-home-landscape.png` |
| Hem, landskap (posterraden framme) | `phase-12.2-phone-home-landscape-row.png` |
| Filmer, porträtt | `phase-12.2-phone-movies-list.png` |
| Serier, porträtt | `phase-12.2-phone-series-list.png` |
| Filmer, landskap | `phase-12.2-phone-movies-landscape.png` |
| Serier, landskap | `phase-12.2-phone-series-landscape.png` |

Hem är en posterrail i båda orienteringarna (rubrik, knappar och "New movies" staplas på höjden i
porträtt och får plats på bredden i landskap). Filmer och Serier ritar 2:3-poster i 3 kolumner i
porträtt och 4 i landskap, med samma bildförhållande som före fasen. Ändringen i
`MobileComponents.kt` är en ren symbolutbyte (`2f/3f` → `CardRatio.poster`, samma värde), så
geometrin kan inte ha ändrats – och dumpparna visar samma mått.

### 6.3 Vad som inte kunnat verifieras

* Ingen fysisk TV eller Apple/Android-telefon: allt är emulator.
* Ingen riktig leverantör: QA-mocken svarar med syntetiska omslag, så bildkvalitet och
  nedskalning av verkliga logotyper är inte bedömd.
* Uppspelning (Live/EPG, hero) har inte testats i den här fasen – den rördes inte.
* I landskapsdumparna för Hem ligger posterraderna delvis under vikningen (vyn är inte scrollad i
  `phase-12.2-phone-home-landscape.png`, och bara delvis i `…-landscape-row.png`). Det som
  verifierats är att layouten lägger sig rätt och att korten inte klipps horisontellt.

---

## 7. Vad som inte ändrats

Favoritlagring och profilidentifiering, 12.1-rubrikerna, kontrollkolumnen, Live/EPG, hero, mobilens
landskapslayout, färger, typografi, fokuslogik, bildcache och nätverk. Inga nya strängar, inga nya
komponenter, inga nya beroenden. `versionCode 6`, `versionName 2.1.0`, `applicationId
com.northstream.tv` och signeringen är orörda.

---

## 8. Läge

Fas 12.2 är implementerad och verifierad. Inget är committat, pushat eller released. Arbetet stannar
här och inväntar granskning innan nästa fas.
