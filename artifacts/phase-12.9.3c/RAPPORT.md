# Fas 12.9.3C – fokus och DPAD, skrivskyddad granskning

Ingen produktionskod och ingen testkod är ändrad. Det som ligger i den här mappen är
granskningsverktyg (mock och skript) och skärmbilder.

## 1. Sammanfattning

| # | Fynd | Allvar | Status |
|---|------|--------|--------|
| V1 | Live vid 1,0× text: fokusringen försvinner efter OK på en gruppstjärna (railens scroll hamnar en rad för långt ned) | Hög | Verifierat |
| V2 | UP från gruppfiltret hoppar till kanalhuvudets stjärna och är sedan en återvändsgränd | Medel | Verifierat |
| V3 | "Update now" tappar fokus till navigeringsraden och fokus kommer inte tillbaka | Medel | Verifierat |
| V4 | "Playback failed"-overlayn har ingen fokus alls – knapparna nås inte med DPAD | Hög | Verifierat |
| V5 | Fokusvägen skiljer sig mellan 1920×1080@320 och 1280×720@213 | Medel | Verifierat |
| V6 | RIGHT från gruppfiltret går nedåt till "Hide info" i stället för till innehållet | Låg | Verifierat |
| V7 | Favoriter: DOWN från ett kort i första raden går till nav-raden, inte till knapparna under | Låg | Verifierat |
| V8 | Movies: DOWN från sista gruppraden går till nav-raden "Switch profile" | Låg | Verifierat |

V1 förklarar det "sporadiska fokussteget" som rapporten från 12.9.3 beskrev: det är inte
slumpmässigt. Det slår alltid till vid 1,0× text, utom när listans scroll tar slut längst ned.
Därför ser det slumpmässigt ut.

## 2. Metod och miljö

- TV-emulator `emulator-5556`: 1920×1080@320 (standard) och 1280×720@213.
  Textstorlek `font_scale` 1.0, 1.5 och 2.0.
- Profil i appen: `qa · http://10.0.2.2:8090` (mock `many_groups_mock.py`):
  14 live-grupper, 28 kanaler, 12 filmer, 6 serier, ingen XMLTV.
- Fokus mäts med `uiautomator dump`: noden med `focused="true"` plus etiketten på textnoden
  innanför samma bounds. Skärmbild tas vid varje viktigt steg.
- Verktyg: `artifacts/phase-12.9.3c/audit.py` (tangenter, fokusavläsning, skärmbilder),
  `artifacts/phase-12.9.3c/many_groups_mock.py` (14 grupper + film/serie-data).
- Skärmbilder: `artifacts/phase-12.9.3c/screens/`.

Compose lägger fokus på en container (raden eller kortet), inte på texten. Därför är
fokusavläsningen gjord som "fokuserad nod + texten innanför densamma".

Viktigt om mätningen: när en LazyColumn scrollar så att den fokuserade raden behåller samma
y-läge ser bounds likadana ut mellan två tryck. Etiketten innanför bounds visar då vilken rad
som faktiskt har fokus. Alla steg nedan är lästa så.

## 3. Verifierade fel

### V1 – Live vid 1,0×: fokusringen försvinner efter stjärnväxling (Hög)

Reproduktion (1920×1080@320, `font_scale 1.0`, 14 grupper):

1. Öppna Live TV med profilen ovan.
2. Navigera till gruppraden "Kategori 01" (DOWN i gruppkolumnen).
3. RIGHT → fokus på radens stjärna.
4. OK (markera gruppen).

Resultat: railen hoppar till "Kategori 03 / 04 / 05" och **ingen fokusring syns**.
Fokuserad nod är stjärnan för Kategori 02 med bounds `[528,712][624,756]`.
Railens vy är `[212,760][628,1040]`. Fokus ligger alltså 48 px ovanför vyn och klipps bort.

Samma sak vid avmarkering (OK en gång till på samma stjärna) och vid markering av sista
gruppen (Kategori 14 → fokus på `[528,712][624,756]`).

Undantag: när listans scroll tar slut längst ned stannar fokus kvar i vyn.
Markering av Kategori 13 gav fokus på Kategori 14:s stjärna `[528,916][624,1012]`, synlig.
Det är därför felet ser sporadiskt ut.

Orsak (kod): `LivePane.kt`

```kotlin
val groupRowOffset = if (isLargeText()) 2 else 3      // rad 233 och rad 525
...
listState.scrollToItem(index + groupRowOffset)        // rad 243 och rad 542
```

LazyColumn i 1,0×-grenen har bara **två** poster före grupperna:
`item { GroupFilterField(...) }` och `item { AllGroupsAndFavorites(...) }`.
Grupp `index` ligger alltså på lazy-index `index + 2`. Koden scrollar till `index + 3`,
det vill säga en rad för långt ned, och den fokuserade raden hamnar ovanför vyn.
Kommentaren räknar "filter, Alla och Favoriter" som tre rader, men Alla och Favoriter är
**en** lazy-post (`AllGroupsAndFavorites` är en Column med två `CategoryRow`).

Vid 1,5× och 2,0× är offset 2 och då stämmer det (den grenen har två poster före grupperna:
kontrollposten och kanalsteg/filter/Alla+Favoriter-posten). Verifierat: markering av
Kategori 09 vid 1,5× gav fokus på Kategori 10:s stjärna `[528,722][624,818]`, synlig.
Markering av Kategori 08 vid 2,0× gav fokus på Kategori 10:s stjärna `[528,532][624,628]`, synlig.

Samma offset används också i `LaunchedEffect` vid rad 243, som öppnar en sparad grupp från
Favoriter. Där blir följden att vyn scrollar en rad för långt ned innan
`selectedGroupFocus.requestFocusWhenReady()` sätter fokus (inte separat mätt i den här rundan,
men samma kodväg och samma konstant).

Movies/Series använder `CatalogPane.kt` med `categoryState.scrollToItem(index + 2)` och den
räknar rätt. Verifierat: markering av gruppen "Drama" i Movies gav fokus på nästa ostjärnade
grupps stjärna `[632,808][728,904]`, synlig, och avmarkering behöll fokus på samma stjärna.

Bevis: `screens/p1-after-star.png` (ingen ring, railen visar 03–05),
`screens/p1-unstar.png`, `screens/p1-star-k13.png` (fokus synlig, scroll tog slut),
`screens/p3-15x-star.png`, `screens/p3-20x-star.png`, `screens/p4-movies-star2.png`.

### V2 – UP från gruppfiltret hoppar till kanalhuvudets stjärna (Medel)

Reproduktion: Live TV → fokus i "Search channel…" → UP.

Resultat: fokus hamnar på stjärnan uppe till höger (`[1756,123][1852,219]`, "Make channel a
favorite"). UP en gång till gör ingenting – stjärnan har ingen granne ovanför.

Fältet har alltså ingen egen UP-granne i kolumnen, och den nod som ligger närmast ovanför
tillhör den andra panelen. Verifierat vid 1,0×, 1,5× (där både UP och upprepad UP gav samma
stjärna) och 2,0×.

Anmärkning: nedanför fältet fungerar UP/DOWN som tänkt (fältet → kanalknapparna,
fältet → All groups). Det är bara UP som går fel väg.

Bevis: `screens/p3-15x-top.png`, `screens/p3-15x-top2.png`.

### V3 – "Update now" tappar fokus till navigeringsraden (Medel)

Reproduktion: Live TV → fokus på "Update now" → OK.

Resultat: hämtningen startar ("Fetching live channels from the server…") och fokus flyttar
till nav-raden "Home". När hämtningen är klar (räknaren visar ny tid) ligger fokus kvar på
"Home". Användaren måste navigera tillbaka in i kolumnen själv.

Orsak (kod): knappen är `enabled = !refresh.busy` (`GroupColumnControls`). När den blir
inaktiverad medan den har fokus flyttar Compose fokus till närmaste fokuserbara nod, och det
är nav-raden.

Verifierat vid 1,5× och 1,0×.

Bevis: `screens/p3-15x-update.png`, `screens/p3-15x-updated.png`.

### V4 – "Playback failed"-overlayn har ingen fokus (Hög)

Reproduktion: sök upp en kanal (Search → "ka" → OK på en träff), låt uppspelningen misslyckas.

Resultat: dialogen "Playback failed" med knapparna "Try again" och "Back" visas.
Fokus ligger först på "Close playback" uppe till höger. DOWN därifrån ger **ingen fokuserad
nod**. Fem DOWN och tre UP i följd gav fortfarande ingen fokuserad nod, och skärmbilden visar
ingen fokusring någonstans i dialogen. "Try again" gick att nå en gång (efter tre DOWN), men
när fokus väl lämnat den gick det inte att komma tillbaka.

Konsekvens: med bara fjärrkontrollen går det inte att välja "Try again" eller dialogens
"Back". BACK-knappen på fjärren lämnar spelaren, så användaren är inte inlåst, men dialogen
går inte att använda.

Bevis: `screens/p4-player.png`, `screens/p4-player-final.png`.

### V5 – Fokusvägen skiljer sig mellan upplösningarna (Medel)

Uppmätt väg, samma app och samma profil:

| Steg | 1920×1080@320 | 1280×720@213 |
|------|----------------|----------------|
| Nav → RIGHT | kontroll i gruppkolumnen (Sök/Sort) | kanalhuvudets stjärna (uppe till höger) |
| Kanalhuvudets stjärna → DOWN | gridstjärnorna (kanalraderna) | gridstjärnorna |
| Kanalhuvudets stjärna → RIGHT | stannar (återvändsgränd) | – |
| Gridstjärna → RIGHT | stannar (återvändsgränd) | kanalhuvudets stjärna (hopp tillbaka upp) |
| Nav "Home" → LEFT | kanalhuvudets stjärna | – |
| Grupprad → RIGHT | gruppens stjärna | gruppens stjärna |
| Gruppstjärna → LEFT | gruppraden | – |
| Gruppstjärna → RIGHT | kanalrad i gridet | – |
| Grupprad → LEFT | nav-raden | – |
| Gridrad → LEFT | kontroll i gruppkolumnen på samma höjd ("Hide info", "Update now") | – |

Bedömning: ja, fokusvägen bör göras konsekvent mellan upplösningarna. I dag bestäms vägen av
geometrin, och eftersom panelernas pixlar skiljer sig får samma knapptryck olika mål. De två
tydligaste avvikelserna är nav → RIGHT och gridstjärna → RIGHT.

Bevis: `screens/p2-grid.png`, `screens/p2-star.png`, `screens/p2-720-paths.png`,
`screens/p2-720-live.png`.

### V6 – RIGHT från gruppfiltret går nedåt till "Hide info" (Låg)

Reproduktion: Live TV, 1,0×, fokus i "Search channel…" → RIGHT.

Resultat: fokus hamnar på "Hide info" (`[421,518][633,618]`), en kontroll längre ned i samma
kolumn, i stället för i innehållet. Fältet och "Hide info" överlappar horisontellt, så
geometrin väljer den.

Bevis: `screens/p2-grid.png`.

### V7 – Favoriter: DOWN från kortet går till nav-raden (Låg)

Reproduktion: Favoriter med fyra sparade grupper, fokus på första kortet → DOWN.

Resultat: fokus hamnar på nav-raden "Settings" (`[6,840][447,940]`), inte på knapparna
"Go to Live TV / Go to movies / Go to series" som ligger under korten (`y 946–1042`).
Knapparna går att nå: nav "Switch profile" → RIGHT → "Go to Live TV". Ingen återvändsgränd,
men hoppet är oväntat.

Bevis: `screens/p4-favorites.png`, `screens/p4-fav-buttons.png`.

### V8 – Movies: DOWN från sista gruppraden går till nav-raden (Låg)

Reproduktion: Movies, fokus på sista gruppen ("Dokumentär") → DOWN.

Resultat: fokus hamnar på nav-raden "Switch profile". Inget fokus tappas, men steget lämnar
kolumnen utan att användaren bett om det.

Bevis: `screens/p4-movies-walk.png`.

## 4. Potentiella problem (inte verifierade som fel)

- **P1 – Movies: första RIGHT från en grupprad flyttade inte fokus.** Från "Dokumentär" gick
  RIGHT inte till stjärnan (fokus låg kvar på raden), men från "Action" fungerade samma steg.
  Hände en gång; inte återskapat. Kan vara tidsberoende (fokus sattes nyss via nav-raden).
- **P2 – Live vid 1,0×: railens vy är bara ca 280 px** (`[212,760][628,1040]`) eftersom
  filterfältet, All groups och Favoriter tar ca 270 px. Det ryms knappt tre grupprader.
  Med 14 grupper krävs mycket scrollning, och V1 blir mycket synligare än den skulle vara.
- **P3 – Krasch vid dubblerade `stream_id`.** `LiveGuideGrid` använder
  `itemsIndexed(..., key = { _, row -> row.first.id })`. När mocken råkade skicka samma
  `stream_id` två gånger kraschade appen med
  `IllegalArgumentException: Key "<id>" was already used`. Felet ligger i mocken, men appens
  robusthet mot dubbletter från en leverantör är oprövad och bör täckas.
- **P4 – BACK från varje biblioteksvy går till Sources.** Verifierat från Live TV och från
  TV Guide (båda landade på "NorthStream TV / Add Xtream Codes / Your profiles"). Konsekvent
  över vyerna, alltså troligen design, men det betyder att BACK aldrig tar användaren tillbaka
  till föregående vy.
- **P5 – Filtret öppnar tangentbordet vid OK.** DOWN går då till tangentbordet och inte till
  All groups. Det är normalt Android-beteende (IME har fokus), men det betyder att DOWN inte
  lämnar fältet förrän användaren trycker BACK. Uppmätt vid 1,5×.

## 5. Resultat per deluppgift

### Del 1 – Gruppfavoriter

- Markering: fokus flyttas till nästa ostjärnade grupp (enligt `focusAfterGroupStar`) – stämmer
  i alla tre textstorlekarna. Vid 1,0× hamnar fokus utanför vyn (V1).
- Avmarkering: fokus stannar på samma grupp – stämmer. Vid 1,0× utanför vyn (V1).
- UP/DOWN efter steget: fungerar, ingen fokusfälla. Från en stjärna utanför vyn flyttar DOWN
  fokus till en synlig stjärna.
- Rätt grupp efter sortering: ja. Markering av Kategori 13 gav Kategori 14 (nästa ostjärnade i
  leverantörens ordning), inte nästa rad på skärmen.
- Många grupper och scrollning: 14 grupper, railen scrollar, ingen fokusfälla. Men se P2.

### Del 2 – Fokusväg mellan innehåll och gruppkolumn

Se tabellen under V5. Alla funktioner går att nå, men vägen skiljer sig mellan upplösningarna
och har två återvändsgränder (kanalhuvudets stjärna RIGHT, gridstjärna RIGHT vid 1080p).

### Del 3 – Gruppkolumnen vid stora textstorlekar

Vid 1,5× och 2,0× går hela kolumnen att nå med DPAD, i den här ordningen:

`Sök → Sort → Update now → TV Guide → Hide info → Channel up → Channel down → Filter groups → All groups → Favorites → grupperna`

- Sökning: nås, OK gör fältet redigerbart, text filtrerar listan. DOWN lämnar fältet när
  tangentbordet är stängt (P5).
- Sortering: nås, OK öppnar menyn (Standard / Title A–Z / Title Z–A / Close), valet tillämpas
  ("Sort: A–Z") och fokus återgår till sort-knappen.
- Uppdatering: nås och startar hämtningen, men fokus tappas (V3).
- TV Guide: nås och öppnar vyn, fokus på första kanalkortet; UP når rubrikens knappar
  (◀ 3 h / Now / 3 h ▶ / ☆ Favorite channels / Refresh).
- Scrollning: inga fokusfällor vid 1,5× eller 2,0×.
- Filter, All groups, Favorites: fungerar. OK på All groups släpper gruppvalet. OK på Favorites
  filtrerar till favoriter ("No channels match" när inga kanaler är favoriter) och OK igen
  släpper filtret.

### Del 4 – Övriga TV-vyer

- **Live**: se V1, V2, V3, V6.
- **Movies**: kolumnen nås i ordningen Sök → Sort → Favorites → Filter groups → All → grupper.
  Gruppstjärnan fungerar, fokus stannar i vyn (till skillnad från Live). Sista raden → DOWN går
  till nav-raden (V8). Se P1.
- **Series**: inte granskad med data i den här rundan (mocken hade serier, men tiden räckte inte).
  Samma komponenter som Movies (`CatalogPane`), så V1 gäller inte där.
- **TV Guide**: fokusordning och rubrikens knappar fungerar. BACK går till Sources (P4).
  Programkolumnen kunde inte granskas (mocken har ingen XMLTV).
- **Search**: fokus på fältet, OK gör det redigerbart, DOWN går till första träffen och listan
  scrollar utan att tappa fokus. Inga dubbla noder.
- **Favorites**: se V7.
- **Player controls**: kontrollraden kunde inte granskas i uppspelat läge (mocken har ingen
  stream, så uppspelningen misslyckades). Feloverlayn har ingen fokus (V4).

## 6. Berörda filer

| Fil | Roll i fyndet |
|-----|----------------|
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | `groupRowOffset` (rad 233, 525) = 3 vid 1,0× men bara 2 lazy-poster före grupperna → V1. `ScrollToItem` rad 243, 542. `GroupFilterField` up/down-mål → V2, V6. `LiveGuideGrid` `key = { row.first.id }` → P3. |
| `app/src/main/java/com/northstream/tv/ui/library/CatalogPane.kt` | `scrollToItem(index + 2)` räknar rätt → V1 gäller inte Movies/Series. `CategoryRow`. |
| `app/src/main/java/com/northstream/tv/ui/library/GroupOrder.kt` | `focusAfterGroupStar`, `nextGroupToStar` – fokusstegets mål (fungerar som dokumenterat). |
| `app/src/main/java/com/northstream/tv/ui/library/GroupFavoriteStar.kt` | Stjärnans fokusnod (44 dp, syskon till raden). |
| `app/src/main/java/com/northstream/tv/ui/components/RequestFocusWhenReady.kt` | Fokusbegäran med 15 försök. |
| `app/src/main/java/com/northstream/tv/ui/components/TvTextField.kt` | `upFocus`/`downFocus` för fältet → V2, V6. |
| `app/src/main/java/com/northstream/tv/ui/components/TvButton.kt` | `enabled`-styrning som tappar fokus → V3. |
| `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt` | Feloverlayns fokus och `canFocus` → V4. |
| `app/src/main/java/com/northstream/tv/ui/library/FavoritesPane.kt` | Kortgrid och knapprad → V7. |
| `app/src/main/java/com/northstream/tv/ui/library/SideNav.kt` | Nav-radens grannar (nav → RIGHT/LEFT) → V5. |
| `app/src/main/java/com/northstream/tv/ui/library/GuidePane.kt` | TV Guidens fokusordning (fungerar). |

## 7. Prioriterad åtgärdsplan

1. **V1 (högst).** Sätt `groupRowOffset` till 2 i 1,0×-grenen i `LivePane.kt` (både
   `LaunchedEffect` för stjärnbytet och den som öppnar en sparad grupp). Lägg ett test som
   mäter att den fokuserade raden ligger inom railens vy efter både markering och avmarkering
   vid 1,0×. Det återställer också den godkända gruppfavoritfunktionen – semantiken i
   `GroupOrder.kt` rörs inte.
2. **V4.** Sätt fokus i feloverlayn när den visas (t.ex. "Try again") och se till att båda
   knapparna går att nå med UP/DOWN. Kontrollera `canFocus` i `PlayerScreen.kt` rad 599.
3. **V3.** Behåll fokus på "Update now" medan hämtningen pågår: låt knappen vara fokuserbar men
   inte klickbar, eller flytta fokus med flit till en granne och tillbaka när jobbet är klart.
4. **V2 och V6.** Ge gruppfiltret tydliga grannar: UP till föregående kontroll i kolumnen
   (kanalknapparna) och RIGHT till innehållet. `TvTextField` har redan `upFocus`/`downFocus`,
   så det behövs en `rightFocus` eller en `focusProperties` på kolumnen.
5. **V5.** Bestäm en fokusväg och gör den oberoende av upplösning. Enklast är att sätta
   `focusProperties` på de två kolumnerna (nav → RIGHT går alltid till kolumnens första
   kontroll, gridstjärna → RIGHT går alltid till nästa kolumn) i stället för att lita på
   geometrin.
6. **V7 och V8.** Låt sista raden i en kolumn gå till knapparna under vyn i stället för till
   nav-raden (kosmetiskt, men det tar bort ett oväntat hopp).
7. **P3.** Täck dubbletter av `stream_id` med ett test, så appen inte kraschar på en leverantör
   som skickar samma id två gånger.

## 8. Begränsningar i granskningen

- Ingen produktionskod, testkod, APK, version, commit eller push är ändrad. Worktreen hade
  ocommitterade 12.9.3B-ändringar redan före granskningen (källfiler senast ändrade 11:24);
  den här granskningen har bara skrivit i `artifacts/phase-12.9.3c/`.
- Movies granskades med data; Series inte.
- Player: bara feloverlayn. Kontrollraden (Play, −10 s, +10 s, Channel −/+) kunde inte
  granskas eftersom mocken inte levererar någon stream.
- TV Guide: ingen EPG-data i mocken, så programkolumnen och tidsaxeln är inte granskade.
- 1280×720@213 användes bara för fokusvägen (del 2), inte för stora textstorlekar.
- Fokus är mätt via `uiautomator`; Compose interna fokustillstånd är inte läst.
