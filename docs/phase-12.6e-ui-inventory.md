# Fas 12.6e – inventering: pekskärmens spelargränssnitt (read-only)

**Typ:** inventering inför en separat implementation. **Ingen produktionskod är ändrad**, ingen APK,
ingen versionsändring, ingen commit, ingen push. Inga tester har körts för det här dokumentet; det
bygger på läsning av koden.

**Målbild som ska implementeras senare (pekskärm only):**

1. Hela nedre kontrollraden bort: Paus, −10 s, +10 s, Spår och tidslinjen.
2. X-knappen uppe till höger behålls.
3. En rund musiknot-knapp bredvid X som öppnar befintlig panel för ljud och undertexter.
4. En rund paus/play-knapp nere till vänster, visuellt som X.
5. 15-sekunderssökningen från 12.6c används via tryck på videobilden.
6. TV/DPAD-gränssnittet helt oförändrat.

---

## 1. Nuvarande uppbyggnad

### 1.1 Kompositionsordningen i `PlayerScreen` (från botten)

| Lager | Villkor | Innehåll |
| --- | --- | --- |
| `videoSurface()` | alltid | Media3:s `PlayerView` (`useController = false`, ej fokuserbar) |
| `SeekFeedbackPill` | när en sökning nyss gjorts | pillen center-vänster/höger, egen 800 ms-timer, **utanför** `OverlayAlpha` |
| Titelblock | `OverlayAlpha(controlsVisible)` | live-etikett, titel, säsong/avsnitt, `end = 120.dp` |
| `CloseButton` | `OverlayAlpha(controlsVisible \|\| !touchFirst)` | X, 52 dp cirkel, `TopEnd`, `top = 16.dp, end = 20.dp`, tag `btn_close_player` |
| Buffrings-pill | `buffering` | `BottomEnd`, `bottom = if (controlsVisible) 124.dp else 24.dp` |
| Statusmeddelande | `state.notice` | `BottomStart`, `bottom = 96.dp`, `start = 24.dp` |
| `PlayerTrackPanel` | `settingsOpen && failure == null` | panelen, `CenterEnd`, `end = 24.dp` |
| `PlayerControls` | `failure == null`, `OverlayAlpha(controlsVisible)` | **hela nedre raden + railen** |
| Felpanel | `failure != null` | retry/back |

### 1.2 `PlayerControls` – det som ska bort på pekskärm

En `Column` i en `Glass`-yta, `BottomCenter`, `fillMaxWidth`, `padding(horizontal = 24.dp, vertical = 18.dp)`:

* **Rad 1:** Spela/Paus (`btn_play_pause`, `ButtonVariant.PRIMARY`), −10 s (`btn_seek_back`),
  +10 s (`btn_seek_forward`), eventuellt Kanal −/Kanal + (`btn_channel_prev`/`btn_channel_next`,
  endast när `onZap != null`, dvs. live med zap), Spår (`btn_player_tracks`), spacer och
  tidsutskriften `%1$s / %2$s` (ingen testTag).
* **Rad 2:** `PlayerSeekRail` när `seekingAllowed` (VOD med känd längd), annars en tunn icke-interaktiv
  linje (live/okänd längd).

Allt detta – inklusive tidsutskriften – är det som försvinner på pekskärm enligt krav 1.

### 1.3 `touchFirst` är den enda mobil/TV-växeln i spelaren

* Sätts till `true` endast i `NorthStreamMobileApp.kt:172` (mobilens shell).
* `NorthStreamApp` (TV) skickar aldrig parametern → `false`.
* Används i dag på tre ställen: gesten (`if (!touchFirst) return@pointerInput`), X:ets synlighet
  (`controlsVisible || !touchFirst`) och autohide-effektens nycklar.
* Det finns alltså redan en etablerad, testad gräns att hänga den nya layouten på. Ingen ny
  enhetsdetektering behövs.

### 1.4 Track panelen – återanvänds som den är

`PlayerTrackPanel` (`PlayerMenus.kt`) är redan byggd för både fjärr och touch: alla val är
`TvButton` (`clickable` + `focusable`), panelen har `testTag("player_settings_panel")`,
stängningsknappen `btn_close_player_settings` och tar fokus via `closeFocus` när den komponeras.
Den ritas i `CenterEnd`, `widthIn(min = 300.dp, max = 400.dp)`, `padding(end = 24.dp)`.

* På en 411 dp-bred telefon blir panelen ≈387 dp bred – den får plats.
* På en 274 dp-telefon kläms den till förälderns bredd (min-gränsen kan inte överträffa förälderns
  max), så den blir smal men användbar. Värt att verifiera visuellt vid implementation.
* Panelen behöver **ingen** ny kod, ny layout eller ny ikon.

### 1.5 Paus/play-logiken – återanvänds som den är

`controller.togglePlay()` (anropas i dag av radens play-knapp) och `state.isPlaying`/`playing` styr
etiketten. Radens `onTogglePlay` gör dessutom `interactionToken++` så autohide-timern startas om.
Den runda knappen behöver exakt samma två rader – ingen ny spellogik, inget nytt state.

### 1.6 Ikoner – vad som finns och vad som saknas

| Behov | Tillgång | Rekommendation |
| --- | --- | --- |
| Paus/play | `res/drawable/ic_playback_pause.xml`, `ic_playback_play.xml` (24 dp, vit vektor, används av notisens åtgärdsknappar) | återanvänd via `painterResource`; ingen ny dependency |
| X | textglyfen `"✕"` i `CloseButton` | oförändrad |
| Musiknot | **saknas** | ny liten vektor `ic_player_audio.xml` i samma stil, **eller** textglyfen `"♪"` som X. `Icons.Filled.MusicNote` ligger i `material-icons-extended`, som inte är en dependency (och drar in ~10 MB) – lägg inte till den för en ikon |
| Övriga | `material-icons-core` finns (PlayArrow m.fl. används i mobilbiblioteket) | används inte här |

Den runda paus/play-knappen visar `ic_playback_pause` när `playing` och `ic_playback_play` annars.
`contentDescription` ska växla med läget (`player_pause`/`player_play` finns redan som etiketter och
kan återanvändas, men en egen `*_description`-sträng är tydligare).

### 1.7 Fokus – vad som gäller och vad som måste skyddas

Fokusrequestrar i spelaren: `closeFocus` (X), `playFocus` (radens play), `seekRailFocus` (rail),
`settingsFocus` (Spår), `panelCloseFocus`, `retryFocus`. `requestFocusWhenReady()` försöker i upp till
15 bildrutor och returnerar `false` tyst om noden aldrig dyker upp.

På pekskärm försvinner noderna för `playFocus`, `seekRailFocus` och `settingsFocus`. Kvarvarande
anrop måste hanteras:

| Anrop | I dag | På pekskärm utan rad |
| --- | --- | --- |
| `LaunchedEffect(controlsVisible) { playFocus.requestFocusWhenReady() }` | fokuserar radens play | noden finns inte → 15 misslyckade försök varje gång overlayn visas (ofarligt men onödigt) |
| `LaunchedEffect(settingsOpen)` (stängning) | `settingsFocus.requestFocusWhenReady()` | samma sak |
| `onExitSeekRail = { playFocus.requestFocus() }` | körs från railen | oåtkomlig (ingen rail) |

**Rekommendation:** lägg `!touchFirst` som villkor på de två första effekterna (eller flytta dem in i
`PlayerControls`, som bara komponeras på TV). Det rör ingen TV-logik.

X:ets `focusProperties { canFocus = !controlsVisible || failure != null }` gäller bara X. Nya runda
knappar ska ligga i samma `OverlayAlpha` som X så att de **lämnar trädet** när overlayn göms –
kommentaren i `OverlayAlpha` säger uttryckligen varför (annars blir osynliga knappar kvar som
touchmål).

### 1.8 Touchhantering – vad som redan fungerar

* Ytan: `awaitEachGesture` med ett tryck per varv, `awaitFirstDown()` kräver okonsumerat nedtryck.
  Ett tryck på en knapp når aldrig gesten.
* X: `onPreviewKeyEvent` (fjärr-OK i touchläge) + `clickable` + `focusable` + `semantics`.
* Panelen: `TvButton` = `clickable` + `focusable`, fungerar med finger.
* Railen: egen `detectTapGestures` + `detectDragGestures` (försvinner med raden på pekskärm).

---

## 2. Återanvändning per krav

| Krav | Återanvänds | Nytt |
| --- | --- | --- |
| 1. Ta bort nedre raden | allt innehåll i `PlayerControls` lämnas orört för TV; på pekskärm komponeras det inte alls | en `if (!touchFirst)`-gren i `PlayerScreen` |
| 2. X uppe till höger | `CloseButton` oförändrad, samma tag, samma plats, samma synlighetsregel | – |
| 3. Musiknot → panelen | `settingsOpen = true`, `interactionToken++`, `PlayerTrackPanel`, `panelCloseFocus`, stängningsknappen | en rund knapp (samma mått/stil som X), en ikon, en beskrivningssträng |
| 4. Rund paus/play nere till vänster | `controller.togglePlay()`, `playing`, `interactionToken++`; X:ets visuella recept (52 dp, `Glass`, cirkel, border, fokusring) | en rund knapp, ikonval per läge, beskrivningssträng |
| 5. 15 s-sökning via video | hela 12.6c-gesten, ackumulatorn, pillen, grindarna | – |
| 6. TV oförändrat | `PlayerControls`, railen, fokuskedjan, alla taggar | – |

**Inget nytt behövs för:** panelen, spellogiken, sökningen, ikonbibliotek, speltillstånd eller
någon ny dependency.

---

## 3. Konkret ändringsförslag (skiss – ingen kod skriven)

1. **Rad-borttagning:** `if (failure == null && !touchFirst) { OverlayAlpha { PlayerControls(...) } }`.
   `PlayerControls`-signaturen och dess fokuskedja lämnas orörda; på pekskärm blir parametrarna
   `seekPreviewMs`, `seeking`, `onSeekPreview`, `onSeekingChange` oanvända (ofarligt).
2. **Topprad på pekskärm:** en `Row` i `OverlayAlpha(controlsVisible)`, `align(TopEnd)`,
   `windowInsetsPadding(displayCutout)`, `padding(top = 16.dp, end = 20.dp)`, med musiknot-knappen
   och X – eller musiknoten i eget block med `end = 84.dp` (52 + 20 + 12) så att X behåller exakt
   sin plats. Titeln får `end = 188.dp` på pekskärm (52 + 12 + 52 + 20 + marginal) i stället för
   120 dp.
3. **Nedre vänster:** rund paus/play i `OverlayAlpha(controlsVisible)`, `align(BottomStart)`,
   `windowInsetsPadding(displayCutout)`, `padding(start = 20.dp, bottom = 20.dp)`, 52 dp.
4. **Fokus:** `!touchFirst`-villkor på de två `requestFocusWhenReady`-effekterna (1.7).
5. **Buffringspillen:** på pekskärm behövs ingen `CONTROL_BAR_CLEARANCE` (124 dp) – använd
   `Space.xl`, annars svävar den onödigt högt.
6. **Knappkomponent:** antingen ett litet `PlayerCircleButton(icon/description/tag/onClick)` som
   `CloseButton` bryts ut till (X återanvänder den, dess fyra tester är skyddsnätet), eller en
   separat komposant med samma recept. Rekommendation: bryt ut, eftersom tre knappar ska se likadana
   ut och X:ets 40-radiga recept annars kopieras två gånger.
7. **Taggar:** behåll `btn_play_pause` på den runda paus/play-knappen (fyra befintliga tester pekar
   på den; se 6.3). Musiknoten får en egen tag, t.ex. `btn_player_audio`; `btn_player_tracks`
   förblir TV-radens.
8. **Strängar:** nya beskrivningar i `values/` och `values-sv/` (t.ex. `player_audio_description`,
   `player_pause_description`, `player_play_description`).

Uppskattad storlek: ~100 rader i `PlayerScreen.kt`, en liten vektor, 3 strängar × 2 språk, ~8 nya
tester. Ingen ändring i `PlayerControls`, `PlayerSeekRail`, `PlayerTrackPanel`, `PlaybackController`,
`Media3PlayerScreen` eller shellen.

---

## 4. Risker

| # | Risk | Allvar | Åtgärd |
| --- | --- | --- | --- |
| R1 | **Kanal −/+ försvinner på mobil.** Raden är enda stället som visar `onZap`-knapparna; på live finns då inget synligt kanalbyte kvar (fjärrnycklarna i `onPreviewKeyEvent` fungerar bara med tangentbord/fjärr). | Medel (produkt) | Bekräfta att det är accepterat, eller planera en separat lösning. Kravet säger uttryckligen att hela raden ska bort. |
| R2 | **Ingen rail på mobil.** Ingen drag-/absolut sökning och ingen tidsutskrift kvar; endast 15 s-serier. Dessutom förutsätter `PlayerSeekTouchTest` (5 tester, `touchFirst = true`) att railen finns på mobil – de fem testarna måste flyttas till TV-vägen eller tas bort (se 5.3). | Medel (avsiktligt) | Ingår i krav 1 + 5. Dokumentera i release notes och hantera de fem testarna i implementationsfasen. |
| R3 | **Fokusrequestrar mot borttagna noder.** 15 misslyckade försök per overlay-visning; inget kraschar. | Låg | `!touchFirst`-villkor enligt 1.7. |
| R4 | **Osynliga touchmål.** Om de nya knapparna ligger utanför `OverlayAlpha` blir de klickbara när overlayn är "gömd". | Hög om det görs fel | Lägg dem i `OverlayAlpha(controlsVisible)`, precis som X. |
| R5 | **X:ets plats och titelns bredd.** Två 52 dp-knappar + marginal tar 136 dp uppe till höger; titelblocket har i dag 120 dp `end`-padding och kan kollidera på smala telefoner (274 dp-test finns i sviten). | Medel | Utöka `end`-paddingen och verifiera på `sv-w274dp-*` och `sv-w411dp-h891dp`. |
| R6 | **Status-/buffringspiller.** Statusmeddelandet ligger `BottomStart` med `bottom = 96.dp`; den nya knappen slutar på ~72 dp. Nära men inte överlappande i dag – med drawout-insets kan det bli trångt. | Låg | Mät vid implementation; flytta vid behov statusmeddelandet uppåt på pekskärm. |
| R7 | **Panelen på smal telefon.** `widthIn(min = 300.dp)` mot 274 dp-skärm ger en mycket smal panel (kläms av föräldern). | Låg | Verifiera visuellt; ev. sänk min-bredden på pekskärm. |
| R8 | **Fokusring i touchläge.** Panelen tar fokus även på mobil, så "Klar" kan visas med fokusring – befintligt beteende när panelen öppnas från raden, inte nytt. | Låg | Acceptera eller dölj fokusindikator i touchläge (utanför scope). |
| R9 | **Tag-byte.** Om den runda knappen får en ny tag i stället för `btn_play_pause` måste fyra befintliga tester uppdateras (`PlayerScreenTest` två mobilfall, `PlayerDoubleTapSeekTest` två fall). | Låg | Återanvänd `btn_play_pause`. |
| R10 | **Tillgänglighet.** Ikonknappar utan `contentDescription` blir tysta för TalkBack; X har redan en beskrivning. | Medel | Nya strängar + `semantics`/`Icon(contentDescription = …)`, test med `onNodeWithContentDescription`. |
| R11 | **Musiknotens beteende när panelen är öppen.** Knappen ligger kvar ovanpå panelen; ska den stänga panelen eller bara öppna? | Låg (UX) | Föreslå toggle (öppna/stäng) så den motsvarar en vanlig ikonknapp; annars är panelens "Klar" enda vägen ut. |
| R12 | **Autohide.** De runda knapparna försvinner efter 6 s som X. Då krävs en tap på videon först, och den tappen växlar overlayn (vilket är meningen). | Låg (UX) | Bekräfta att knapparna ska följa overlayn; alternativet är att låta paus/play alltid synas. |
| R13 | **Dubbeltryck på de runda knapparna.** Ett dubbeltryck på paus/play får inte bli en sökning. | Låg | Knapparna konsumerar tryck (samma som X/`TvButton`); test G12-motsvarighet. |

---

## 5. Föreslagna tester

### 5.1 Nya tester (pekskärm, `sv-w411dp-h891dp`, `touchFirst = true`)

| # | Test | Assertion |
| --- | --- | --- |
| 1 | `the phone has no bottom control bar` | `btn_seek_back`, `btn_seek_forward`, `player_seek_rail` finns inte; ingen tidsutskrift |
| 2 | `the phone keeps the close button at the top right` | `btn_close_player` finns och är 52 dp |
| 3 | `the audio button opens the track panel` | `btn_player_audio` → `player_settings_panel` finns |
| 4 | `the panel closes back to the player` | `btn_close_player_settings` → panelen borta, `backCount == 0` |
| 5 | `the round play button pauses and plays` | `playWhenReadyCalls == [true, false, true]`, inga sökningar |
| 6 | `a double tap on the round play button never seeks` | `seekPositions` tom, ingen `seek_feedback` |
| 7 | `the round buttons hide with the overlay and return on a tap` | efter 6,5 s: `btn_close_player`/`btn_play_pause`/`btn_player_audio` borta; tap → tillbaka |
| 8 | `the phone still seeks fifteen seconds per press series` | 3 tryck → 615/630, `+30 sek` (befintlig gest, ny layout) |
| 9 | `live on the phone has no bar and no rail` | live: `btn_seek_back`/`player_seek_rail` borta, tryck söker inte |
| 10 | `the round buttons have content descriptions` | `onNodeWithContentDescription` för X, musiknot, paus/play |

### 5.2 Tester som måste förbli gröna utan ändring

* `PlayerSeekTest` (17) – TV: pilar, fokuskedja, rail, panel, live.
* `PlayerScreenTest` (19) – alla TV-fall; de två mobilfallen förutsatt att `btn_play_pause`
  återanvänds på den runda knappen.
* `PlayerDoubleTapSeekTest` (22) – alla, förutsatt att `btn_play_pause` återanvänds; annars måste
  `playing and pausing are unchanged` och `a double tap on a control never seeks` byta tag.
* `PlayerVideoScaleTest` (1), `PlayerEndOfPlaybackTest` (9), `PlayerFullscreenTest` (4),
  `PlayerSeekPositionTest` (6), `PlayerLifecycleTest`.

### 5.3 Tester som måste ändras eller ersättas

* **`PlayerSeekTouchTest` (5) – blockerande att glömma.** Klassen är `sv-w411dp-h891dp` **och**
  renderar med `touchFirst = true` (rad 84), alltså precis den mobilväg som ska tappa raden. Alla fem
  testarna (`en tap = en sökning`, drag, avbrutet drag, live utan rail, m.m.) utgår från att
  `player_seek_rail` finns på mobil. När raden tas bort måste de antingen:
  * flyttas till TV-vägen (`touchFirst` utelämnas, `@Config` med TV-qualifiers) så att de fortsätter
    skydda `PlayerSeekRail`, som TV fortfarande använder, eller
  * tas bort med en tydlig motivering i implementationsrapporten, eftersom funktionen inte längre
    finns på mobil.

  Rekommendation: flytta dem. Railens tap/drag-kod är orörd och används av TV-vägen; att behålla
  täckningen kostar bara att `touchFirst = true` tas bort och doc-kommentaren uppdateras. Att bara
  radera dem vore att tappa täckning av en komponent som fortfarande lever.
* `PlayerScreenTest`: de två mobilfallen (`phone playback hides the overlay after the delay…`,
  `phone playback hides the overlay on tap…`) bör utökas med de nya knapparna i stället för att bara
  nämna `btn_play_pause`.
* Om taggen för musiknoten blir `btn_player_audio` behöver ingen befintlig TV-test ändras.

---

## 6. Öppna frågor att bekräfta före implementation

1. Ska musiknot-knappen **växla** panelen (öppna/stäng) eller bara öppna den?
2. Ska de runda knapparna följa overlayns autohide (som X), eller ska paus/play alltid vara synlig?
3. Är det accepterat att **kanal −/+ försvinner på mobil** (live), eller ska de flyttas någon
   annanstans i en senare fas?
4. Är det accepterat att **tid/längd och dragbar tidslinje** inte längre visas på mobil?
5. Ska panelen på mobil bli bredare (närmare full bredd) eller behålla 300–400 dp?

---

## 7. Bekräftelse

Ingen produktionskod, testkod, resurs eller konfiguration är ändrad i det här steget. Inga tester har
körts för inventeringen. Ingen APK, ingen versionsändring, ingen commit och ingen push.

Implementationen börjar först efter godkännande av frågorna i avsnitt 6.
