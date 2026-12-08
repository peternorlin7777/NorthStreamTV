# Fas 12.1 – Sektionsrubriker på Android TV

**Typ:** avgränsad produktionsändring + verifiering. Ingen commit, ingen push, ingen release-APK,
`versionCode 6` / `versionName 2.1.0`, `applicationId com.northstream.tv` och signeringsnyckeln
(`keystore/northstream-debug.jks`, delad med release) är oförändrade. Ingen datalagring, inga favoriter
och inga workflows har rörts.

**Utförd:** 6 dec. 2026.

**Resultat i en rad:** Live-TV, Filmer och Serier har nu samma `PageHeader` som Guide, Favoriter, Sök
och Inställningar – 44 dp hög (30/36 sp titel + 8 dp lucka), utan åtgärdsknappar. Tablån i Live-TV
visar lika många kanalrader som före ändringen; den enda mätbara bieffekten är att en grupprad i
Live-vänsterkolumnen hamnat under vikningen (listan scrollar som förut).

---

## 1. Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/CatalogPane.kt` | +12 rader: `PageHeader(title = title)` överst i panelens `Column`, med `Modifier.testTag("<prefix>_header")`, följt av `Spacer(Space.sm)`. Ingen annan rad ändrad. |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | +11 rader: `PageHeader(title = stringResource(R.string.nav_live))` överst i panelens `Column`, `Modifier.testTag("live_header")`, följt av `Spacer(Space.sm)`. Ingen annan rad ändrad. |
| `app/src/test/java/com/northstream/tv/ui/LibraryScreenTest.kt` | +39 rader: en ny riktad testmetod för de tre rubrikerna, samt en scroll före klicket i det befintliga kategoritestet (motivering i avsnitt 4.2). |

`git diff --stat`: 3 filer, 62 tillagda rader, 0 borttagna.

Rubrikerna använder befintliga komponenter och tokens: `PageHeader` (`components/AppChrome.kt`),
`Type.title` och `Space.sm` (`theme/`). Ingen ny komponent, inget nytt token, ingen ny sträng – Live
återanvänder `R.string.nav_live`, Filmer/Serier återanvänder den `title` som redan skickas in
(`R.string.nav_movies` / `R.string.nav_series`).

---

## 2. Placering och utformning

### 2.1 Placering

Rubriken ligger överst i panelens `Column`, **ovanför** den `Row` som innehåller kontrollkolumnen och
innehållsytan. Det är samma läge som Guide och Favoriter har (rubrik först, sedan innehåll), och samma
läge som panelen redan använder för laddnings- och felvyerna.

```
LivePane / CatalogPane
└─ Column (pane)
   ├─ PageHeader            ← ny, 36 dp titelrad
   ├─ Spacer(Space.sm)      ← 8 dp
   ├─ when (state) …        ← oförändrat: LoadingPane / ErrorPane / EmptyPane
   └─ Row / innehåll        ← oförändrat
```

Rubriken ritas för alla tillstånd (laddar, fel, tom, klar), så sektionen heter samma sak hela tiden.

### 2.2 Utformning

| Egenskap | Värde | Källa |
| --- | --- | --- |
| Komponent | `PageHeader` | `AppChrome.kt` |
| Titel | `Type.title`: 30 sp / 36 sp radhöjd, Bold | `Type.kt` |
| Eyebrow | ingen (Guide/Sök/Inställningar har ingen) | – |
| Underrad | ingen – antal/hämtad stannar i kontrollkolumnen | krav: rör inte den raden |
| Åtgärder | inga – alla kontroller ligger kvar i sin kolumn | krav 5 |
| Lucka till innehåll | `Space.sm` = 8 dp | `Tokens.kt` |
| Total höjd | 44 dp | 36 + 8 |
| Testtagg | `live_header`, `movie_header`, `series_header` | för riktade tester |

Live-rubriken följer railens etikett (`R.string.nav_live` → "Live-TV" på svenska, "Live TV" på
engelska), så rubriken och railposten aldrig kan glida ifrån varandra.

---

## 3. Testresultat före och efter

Båda körningarna: `~/gradle-lowmem.sh testDebugUnitTest --rerun-tasks --no-build-cache`, med
`app/build/test-results/testDebugUnitTest` raderat före start.

| Körning | Klasser | Tester | Fel | Skippade | Tid | Logg |
| --- | --- | --- | --- | --- | --- | --- |
| Före (oförändrad kod) | 100 | 750 | 0 | 0 | 4m 55s | `artifacts/phase-12.1-test-before.log` |
| Efter (12.1) | 100 | **751** | **0** | 0 | 5m 03s | `artifacts/phase-12.1-test-after2.log` |

Utgångsläget stämmer med det dokumenterade läget för 2.1.0 (750 tester, 100 klasser, 0 fel).

### 3.1 Nytt riktat test

`LibraryScreenTest.each tv section names itself in a page header above its content`:

* Live: noden `live_header` finns och innehåller texten "Live-TV", och dess överkant ligger **ovanför**
  `live_info` (alltså överst i panelen, inte vid sidan om innehållet).
* Filmer: `movie_header` finns med texten "Filmer".
* Serier: `series_header` finns med texten "Serier".

Testet går via railen (`rail_live` → `rail_movies` → `rail_series`) och väntar på innehållet mellan
stegen, så det täcker både rubriken och att sektionsbytet fortfarande fungerar.

### 3.2 Ändring av ett befintligt test (avvikelse)

Den första efterkörningen föll på **ett** test: `LibraryScreenTest.category filters the channel grid`.
Orsak: testet klickade `live_category_Nyheter` utan att scrolla, och med rubriken på plats ligger tredje
gruppen under vikningen i testfönstret (720 dp högt) – `LazyColumn` komponerar den då inte alls.

Ändringen är en scroll innan klicket:

```kotlin
compose.onNodeWithTag("live_groups")
    .performScrollToNode(hasTestTag("live_category_Nyheter"))
```

Testet prövar fortfarande samma sak (att gruppfiltret filtrerar kanalrutnätet) och bevisar dessutom att
gruppen går att nå. Det är den enda teständringen i fasen. Se risken i avsnitt 7.

---

## 4. Verifiering på TV-emulatorn

Enhet: `emulator-5556`, 1920×1080 px @ 320 dpi = 960×540 dp. Debug-APK (`app/build/outputs/apk/debug/
app-debug.apk`, 16 787 363 byte) installerades med `adb install -r` – samma signeringsnyckel som den
installerade 2.1.0, så appdata och favoriter bevarades (ingen avinstallation).

| Före | Efter |
| --- | --- |
| `artifacts/qa-tv-live2.png` | `artifacts/phase-12.1-tv-live-after.png` |
| `artifacts/qa2-tv-filmer-via-shortcut.png` | `artifacts/phase-12.1-tv-movies-after.png` |
| (ingen TV-dump av Serier fanns i 12.0; se avsnitt 7) | `artifacts/phase-12.1-tv-series-after.png` |

**Mätning i dumpen:**

* **Live-TV:** rubriken "Live-TV" står överst, därefter informationspanelen och tablån.
  Tablån visar **6 kanalrader** både före och efter (samma rader, samma radhöjd, samma tidsaxel) – den
  har alltså inte tryckts ihop. Vänsterkolumnens grupplista visar "Alla", "Favoriter" och en delvis
  synlig grupprad; före ändringen syntes en grupprad mer. Listan är oförändrat scrollbar.
* **Filmer:** rubriken "Filmer" överst, heron har krympt (den har `weight(1f)` sedan tidigare) och
  plottexten klipps nu efter två rader i stället för tre. Posterraden och dess bildtexter är intakta,
  grupplistan visar fem grupper.
* **Serier:** rubriken "Serier" överst, heron krympt på samma sätt, alla fyra grupperna och
  posterbildtexterna syns.

---

## 5. DPAD-verifiering

Utförd på Filmer med bara fjärrkontakten (`input keyevent 21/22`):

1. **Innehåll → rail:** två `LEFT` fäller ut railen, fokus hamnar på "Hem" (vit pill), Filmer har kvar
   sin cyan bjäle. `artifacts/phase-12.1-tv-dpad-rail.png`.
2. **Rail → innehåll:** två `RIGHT` fäller ihop railen igen och fokus återvänder till innehållsytan
   (först fokuserbara element är sökfältet, som förut). `artifacts/phase-12.1-tv-dpad-content.png`.
3. Rubriken är en ren `Text` utan fokuserbara element, så den kan inte fånga fokus eller ändra
   fokusordningen. Inga `focusRequester`/`focusProperties` har tillkommit eller tagits bort.

Fokusåterställning (tillbaka från detalj/uppspelning) rörs inte: rubriken ligger före innehållet i
kompositionen men utanför fokuskedjan, och `FocusRestoreRequest`-logiken i `CatalogPane`/`LivePane` är
oförändrad.

---

## 6. Mobil

Mobilens skärmar använder inte `PageHeader` (de har `MobileTopBar` + egen eyebrow), och ingen mobil fil
är ändrad. Samma debug-APK installerades på `emulator-5554` och Serier-dumpen
`artifacts/phase-12.1-phone-series-after.png` är identisk med 2.1.0:s mobilvy: toppbar, eyebrow
"SERIER", fyra kontrollrader, rutnätet och bottennaven – ingen ny rubrik, ingen förskjutning. Ingen
dubblering av rubriker på mobil.

---

## 7. Avvikelser och kvarstående risker

1. **Live-grupplistan tappar en synlig rad.** Rubriken tar 44 dp från panelens höjd, och
   vänsterkolumnens grupplista är den trånga delen (den klipptes redan i 2.1.0). På 1080p-TV betyder det
   att en grupprad flyttat nedanför vikningen; listan scrollar oförändrat med D-pad. Detta är den
   medvetna avvägningen: alternativet – rubrik bara över innehållsytan – hade i stället kapat tablårader,
   vilket krav 4 uttryckligen förbjuder. Åtgärdas bäst i 12.5 (små fönster/kontrollkolumnens höjd).
2. **Herons plottext i Filmer/Serier klipps tidigare.** Heron har `weight(1f)` och absorberar rubrikens
   44 dp; plottexten visar två rader i stället för tre. Ingen bild eller kortbredd är ändrad, och
   posterradens bildtexter är hela.
3. **Ett befintligt test ändrades** (avsnitt 3.2) – en scroll före klick, ingen försvagad assertion.
4. **Ingen "före"-dump för Serier på TV** fanns från 12.0, så jämförelsen för Serier vilar på koden
   (identisk panel som Filmer) och på efterdumpen.
5. **Fokus landar i sökfältet** när man går tillbaka från railen till innehållet. Det beteendet fanns
   före ändringen och är oförändrat; det är inte åtgärdat här.
6. **Rubriken saknar åtgärder.** Guide och Favoriter har knappar i headern; Live/Filmer/Serier har
   medvetet inga, eftersom kontrollerna ska ligga kvar i sin kolumn (krav 5). Det gör rubrikraderna
   visuellt lugnare än Guides – en skillnad som hör till 12.4 om headern ska bära åtgärder.

---

## 8. Vad som inte har ändrats

Kontrollkolumnens utformning, kolumnbredder (248/208/260/200 dp), antal/hämtad-raden, kortbredder,
bilder, EPG-geometri (minutskala, radhöjd, rubrikhöjd), mobilens layout, färgtokens och typografi.
Ingen ny APK för release, ingen ändring av `versionCode`/`versionName`/`applicationId`/signering, ingen
commit och ingen push.

Installationen på emulatorerna är en **debug**-APK byggd för verifieringen; den är inte publicerad och
ligger inte i `release/`.
