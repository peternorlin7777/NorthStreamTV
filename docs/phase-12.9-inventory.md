# NorthStream TV – Fas 12.9: Kompatibilitets- och tillgänglighetsinventering

**Typ:** skrivskyddad inventering. **Ingen produktionskod, inga tester, inget versionsnummer, ingen
APK, ingen commit, ingen push, ingen release och ingen ändring av tidigare releaser har gjorts.**
All emulatorinställning som ändrades under provet är återställd (se §3).

**Utgångspunkt:** publicerad 2.2.3 (versionCode 10) med fas 12.8.1 implementerad och verifierad.

---

## 1. Sammanfattning av nuläget

Appen är genomgående byggd i `dp`/`sp` med vikter och `BoxWithConstraints`, inte i pixlar. Det gör
att den **skalar med skärmstorlek och densitet** utan att något klipps horisontellt på de vanliga
TV-konfigurationerna, och att mobilens skal byter mellan bottennavigering och sidorail vid 600/840 dp
(`ui/mobile/MobileWindow.kt`, `mobileLayoutFor`). 1080p-TV, realistisk 720p-TV (961×541 dp), mobil
stående/liggande och surfplatta (1067×1707 dp) fungerar; fokusmarkeringen är tydlig (2 dp vit ring +
1,035 skala på kort, 2 dp ring på knappar och stjärnor).

De tre verkliga svagheterna är:

1. **Stor text.** Vid 1,5×/2× textstorlek klipps TV:ns guide-dialog (förklaringen och "Try again"
   hamnar utanför dialogrutan – fotograferat), och flera fasta höjder (kanalrad 56 dp, guide-räler
   34/32 dp, rail-rad 46 dp, mobilens bottenbar 60 dp) är dimensionerade för 1× text.
2. **Spelarens överlägg i liggande läge.** Stängknappen (X) syns i sin helhet och tar emot pektryck, men dess nod rapporterar 0×0 bounds
   i semantikträdet, vilket är en **potentiellt allvarlig tillgänglighetsbrist**; faktisk TalkBack-navigering har inte testats
   (TalkBack är inte installerad i emulatorn). Knappen ritas dessutom delvis inne i navigationsfältets band, eftersom
   spelaren bara tar hänsyn till `displayCutout` och inte till systemfälten. Mätt i §15.
3. **Skärmläsare.** De flesta ikonknappar har bra `contentDescription` (stjärnan annonserar till och
   med *tillstånd*: "Add/Remove group from favorites"), men **textfält saknar etikett i
   semantikträdet**, **inget valt tillstånd** finns på flikar/chips/rail, och **inget annonseras**
   (ingen `liveRegion`, inga rubriker, ingen `progressBarRangeInfo` på tidslinjen).

Det finns **inga blockerande** fel. Två områden är **hög** prioritet (guide-dialogen vid stor text och
spelarens stängknapp/insets), resten är medel/låg. Flera luckor som fas 12.0 uttryckligen lämnade
öppna är nu stängda: 720p-TV, `font_scale`, Favoriter-skärmen och spelarens överlägg (fel-läget) är
fotograferade och dokumenterade i §4 och §8.

## 2. Metod och evidensnivåer

| Nivå | Vad som gjorts | Trovärdighet |
| --- | --- | --- |
| **Kodinspektion** | Fyra parallella läsningar av `ui/**` (TV-paneler, mobilskal, spelare, komponenter, tema/tokens), `res/values*`, `AndroidManifest.xml`, `MainActivity.kt`, `DeviceForm.kt` | Påståenden om *kod* och *avsikt*; inget om hur det ser ut |
| **Skärmbilder (emulator)** | 29 PNG i `artifacts/phase-12.9/` (antalet verifierat mot ZIP-arkivets 29 poster 2026-12-08), tagna med `adb exec-out screencap`; innehållet i varje bild verifierat med `uiautomator dump` före/efter | Visuell evidens för den konfiguration som står i filnamnet |
| **Semantikträd (emulator)** | `uiautomator dump --compressed` på 2.2.3 i båda emulatorerna; nodnamn, `content-desc`, bounds | Vad tillgänglighetstjänster *faktiskt* ser – men **inte** TalkBacks uppläsning |
| **Automatiserade tester** | Inga körda i denna fas (inventering). Relevanta befintliga sviter: `PlayerTimelineTest`, `PlayerTouchUiTest`, `MobileWindow`-testerna | Hänvisas till, inte verifierade här |
| **Fysisk enhet** | Ingen | – |
| **Skärmläsare** | **Ingen TalkBack finns installerad** i någon av emulatorerna (`pm list packages` tomt, `enabled_accessibility_services = null`) | Uppläsning, läsordning och fokusflöde med skärmläsare är **inte** observerade |

Inget i dokumentet påstås vara visuellt verifierat om det bara är kodläst; varje fynd anger evidens.

## 3. Testmiljö och dess faktiska konfigurationer

| Enhet | AVD / avbild | Fysisk storlek | Densitet | dp-yta | App |
| --- | --- | --- | --- | --- | --- |
| `emulator-5556` | AVD `tv`, AOSP Android TV x86, API 31 | 1920×1080 | 320 | 960×540 | 2.2.3 (10) |
| `emulator-5554` | AVD `phone`, sdk_gphone64_x86_64, API 31 | 1080×2340 | 440 | 393×851 | 2.2.2 → **uppgraderad till 2.2.3** med `adb install -r release/NorthStreamTV-2.2.3.apk` (Success) |

**Simulerade konfigurationer** (ingen surfplatte-AVD finns installerad; endast `android-31` och
`android-34`-avbilder finns, båda telefon-/TV-varianter):

| Konfiguration | Hur | Resulterande dp |
| --- | --- | --- |
| TV 720p (realistisk) | `wm size 1280x720` + `wm density 213` | 961×541 dp |
| TV 720p (stress) | `wm size 1280x720` + `wm density 320` | 640×360 dp |
| Textstorlek 1,5× / 2× | `settings put system font_scale 1.5` / `2.0` | – |
| Mobil liggande | `accelerometer_rotation 0` + `user_rotation 1` | 851×393 dp |
| Surfplatta (simulerad) | `wm size 1600x2560` + `wm density 240` | 1067×1707 dp |

**Återställt efter provet:** TV `wm size reset` + `wm density reset` + `font_scale 1.0`;
mobil `wm size reset` + `wm density reset` + `font_scale 1.0` + `accelerometer_rotation 1`,
`user_rotation 0`. Kontrollerat: TV 1920×1080/320/1.0, mobil 1080×2340/440/1.0.
Appdata rördes inte (samma profil `Xtream · qa`, 16 sparade grupper hela tiden).

**Testdata:** attrapp-Xtream på `http://10.0.2.2:8089` – 6 live-grupper (1 kanal var), 6 filmer,
6 serier/avsnitt. Namnen är **korta** ("Svensk TV 1", "Det sista fyret"), så verkligt långa namn är
inte fotograferade; 2× text användes som motsvarande stress (dubbelt så bred text).

**Spelaren:** servern vägrar strömmen (`HTTP error`), så **ingen video spelades upp**. Spelarens
fel-läge fotograferades i stället (TV 1,5×, mobil liggande); mediats tidslinje, dubbeltryck och
reglage kunde därför **inte** verifieras visuellt i denna fas.

## 4. Inventerade skärmstorlekar och layouter

| Konfiguration | Observatör | Skärmbild | Bedömning |
| --- | --- | --- | --- |
| TV 1080p (960×540 dp), 1× | Rail (utfälld vid fokus) + paneler; Favoriter, Live, Guide, Inställningar, Sök, film-/seriechips, seriepanel | `tv-1080-01-profiles`, `-02-favorites`, `-03-live`, `-04-guide`, `-05-settings`, `-06-search`, `-07-favorites-movies`, `-08-favorites-series`, `-08-series-pane` | Hela skalet ryms; tre kolumner (grupp 208 dp, kanal 248 dp, info) får plats. **OK** |
| TV 1080p, 1,5× text | Favoriter + Live + fel-/profilskärm i spelaren | `tv-1080-15x-favorites`, `-15x-live`, `-15x-player-error` | Kort och knappar växer; rubriker börjar klippas. **Delvis OK** |
| TV 1080p, 2× text | Favoriter, Live, Guide-dialog, profiler | `tv-1080-20x-favorites`, `-20x-live`, `-20x-profiles` | **Guide-dialogen klipps** (se P2); rail-etiketter blir "Favor…"/"Switch …"; rubriken klipps ("northstrea"). |
| TV 720p@213 (961×541 dp) | Favoriter, Live | `tv-720-01-favorites`, `tv-720-02-live` | Layouten ryms, men **"Channel up/down" klipps till "Channel …"** (P4); guiden "Save group"-pillen ligger dikt an panelens nederkant. |
| TV 720p, 2× text | Profilväljare (appen startade om vid konfigändringen) | `tv-720-20x-profiles` | Ryms; knapparna staplas. **OK** |
| TV 640×360 dp (1280×720@320) | Favoriter, Live | `tv-640dp-01-favorites`, `tv-640dp-02-live` | **Info-kolumnen kläms** ("The provid…"), grupplistan hamnar utanför bild, "Channel …" klipps (P5). Ovanlig densitet men visar att det inte finns någon horisontell reservplan. |
| Mobil stående (393×851 dp) | Home i två scrollägen | `phone-01-portrait-home`, `phone-02-portrait-home-scrolled` | Bottennavigering med 5 flikar, hero, kortrader. **OK**. Mobila Live-/seriepanelerna fotograferades inte separat (§13). |
| Mobil stående 2× text | Profilväljare | `phone-07-20x-portrait-home` | Knappar staplas, texten ryms; adressen trunkeras med "…" (godkänt). **OK** |
| Mobil liggande | Home | `phone-06-landscape-home` | Skalet behåller bottennavigeringen, innehållet scrollar. **OK** |
| Mobil liggande, spelarens fel-läge | Player overlay | `phone-05-landscape-player-error` | Dialogen ryms. **X-knappen syns i sin helhet** (50 px/18 dp till skärmkanten), men noden rapporterar **0×0 bounds** och knappen ritas delvis i navigationsfältets band (P3, §15). |
| Surfplatta (simulerad, 1067×1707 dp) | Home | `phone-08-tablet-home` | Skalet byter automatiskt till **vänsterrail** (Home/Live TV/Movies/Series/Search + Settings) i stället för bottenbar; kortraderna visar 5–6 kort i bredd. **OK** |
| Rotation under användning | `configChanges` täcker orientation/screenSize (AndroidManifest rad 29) → activity återskapas inte; spelarens position bevaras | – (kod + rotation i emulator) | Rotationen fungerar utan omstart; TV tvingas till landskap (`MainActivity.kt:37`). |

**Vad som inte klipps fast det borde:** `CategoryRow` använder `heightIn(min = 44.dp)` och växer med
 texten; `MediaCard` har två raders titel med `Ellipsis`; `TvButton` och `NavPill`/`GroupSavePill`
 använder `heightIn`/padding i stället för fast höjd.

## 5. Tillgänglighet (semantik och skärmläsare)

### 5.1 Vad som är bra (verifierat i semantikträdet på 2.2.3)

* **Ikonknappar har beskrivningar.** I Live-panelen: `Remove group from favorites`,
  `Make channel a favorite`, `Close playback`; i spelaren: `player_close_description`,
  `player_audio_description`, `player_pause_description`/`player_play_description`
  (`ui/player/PlayerScreen.kt:552,562,607`). 41 `contentDescription`-användningar i `ui/**`.
* **Favoritens tillstånd annonseras i texten**, inte bara som glyf: `Add group to favorites` ↔
  `Remove group from favorites` (`ui/library/GroupFavoriteStar.kt:58,75`) – samma sträng byts när
  stjärnan slås om, vilket syns i domen: `desc='Remove group from favorites'` med glyfen `★`.
* **Dekorativa bilder är tysta:** `contentDescription = null` på kanallogotyper, omslag och banner
  (`ui/components/ChannelLogo.kt:54`, `AppChrome.kt:72`).
* **Sökfältet på mobilen** är ett riktigt `OutlinedTextField` med platshållare; fel-lägen har
  läsbar text ("Could not fetch the TV guide…"), inte bara ikon.

### 5.2 Luckor

| # | Fynd | Evidens | Allvar |
| --- | --- | --- | --- |
| A1 | **Textfält saknar etikett i semantikträdet.** Etiketten ritas som ett syskon-`Text` ovanför `BasicTextField` utan semantisk koppling – gäller sökfält, gruppfilter, guidefilter, M3U-fält och Xtream-inloggning. Skärmläsaren möter en namnlös redigeringsruta. | `ui/components/TvTextField.kt:123-132` (kod) | Medel |
| A2 | **Inget "valt" tillstånd.** Ingen `selectable`/`toggleable`/`Role.Tab`/`Role.Switch` någonstans i `ui/**`; bottennav, rail, filterchips och spårval markerar bara med färg/glyf. | `ui/mobile/MobileLibraryScreen.kt:752-775`, `ui/components/NavPill.kt:68`, `ui/player/PlayerMenus.kt:186` (kod) | Medel |
| A3 | **Inget annonseras.** Ingen `liveRegion`, `stateDescription`, `heading()` eller `paneTitle`. Fel-/tomlägen (`StateViews.kt:70-144`), "Buffering…/Reconnecting…" och sök-kvitteringen läses inte upp förrän användaren navigerar dit. Tidslinjen saknar `progressBarRangeInfo` → positionen läses aldrig upp. | kod + semantikträd | Medel |
| A4 | **Kollapsad rail saknar etiketter.** I semantikträdet på TV är railens nio objekt klickbara noder 144×96 px **utan text och utan `content-desc`**; etiketten finns bara på den fokuserade raden. | `uiautomator` på 2.2.3 | Medel |
| A5 | **Dekorativ text hamnar i kortets uppläsning.** Ett favoritkort läses som `S GROUP Svensk TV 1 Live TV · 1 channel Remove favorite` eftersom inget använder `clearAndSetSemantics`. | `uiautomator` + `ui/library/FavoritesPane.kt:284`, `ui/components/TvSurfaces.kt:212-229` | Låg–medel |
| A6 | **Spelarens stängknapp har 0×0 bounds i liggande läge** (samma rot som P3) – 0×0 bounds är ett semantiskt problem och en tydlig risk för skärmläsartillgängligheten, men TalkBack har inte testats. Knappen är synlig och tar emot pektryck (§15). | `uiautomator` (mobil, landskap) | Hög (a11y) |
| A7 | **Dialogfel annonseras inte** (`SourcesScreen.kt:603`, `ui/sources/XtreamLoginDialog.kt:177-221`) – feltexten syns men läses inte upp när den dyker upp. | kod | Medel |
| A8 | **`app_name` finns bara på engelska** (418 strängar i `values-sv` mot 419 i `values`). | `res/values*/strings.xml` | Låg |

**Inte observerat:** faktisk uppläsning, läsordning, fokusordning med skärmläsare, om glyfen `★`
 läses utöver beskrivningen, och om dolda spelarkontroller lämnar trädet – ingen TalkBack finns i
 emulatorerna (§13).

## 6. Kontrast och visuella tillstånd

Beräknat ur `ui/theme/Tokens.kt` med WCAG 2.1:s relativa luminans (kodinspektion; inte mätt ur
pixlar):

| Par | Kvot | Krav | Status |
| --- | --- | --- | --- |
| TextPrimary / bakgrund | 18,45:1 | AA 4,5 | ✔ AAA |
| TextSecondary / bakgrund | 11,52:1 | AA | ✔ AAA |
| TextMuted / bakgrund | 5,99:1 | AA | ✔ (AAA kräver 7) |
| Accent / bakgrund | 11,34:1 | AA | ✔ |
| Text på pill (OnPill/Pill) | 18,94:1 | AA | ✔ |
| Text på accentknapp (OnPill på Accent) | 11,54:1 | AA | ✔ (vit text hade gett 1,63:1 – medvetet undviket) |
| Rating / Danger / Success | 12,6 / 8,7 / 12,8:1 | AA | ✔ |
| **TextMuted / SurfaceElevated** | **4,39:1** | AA 4,5 | **✘ marginell brist** (P11) |
| **Pilltext / AccentDeep (gradientens mörka ände)** | **4,46:1** | AA 4,5 | **✘ gränsfall** (P11) |
| PanelEdge / bakgrund | 1,29:1 | dekorativ | ✔ (avsiktligt subtil) |

**Tillstånd som bara kommuniceras med färg:**

* **Gruppradens fokus på TV** saknar ring – den visas som 16 % vit tint + 3×16 dp accentstapel +
  fetstil + 1,01 skala (`ui/library/CatalogPane.kt:978-1010`). Nästan enbart ljushet/färg (P9).
* Aktiv kanal: färg **och** fetstil **och** 35 % ram (bra). Favoritstjärna: glyf **och** färg **och**
  beskrivning (bra). Sorteringsknapp/chips: text + färg (bra).
* Allmän fokusmarkering på kort/knappar/stjärnor är stark: 2 dp vit ring + 1,035 skala + 14 %
  accenttint (`ui/components/FocusableTile.kt:88-100`), 2 dp ring på `TvButton` (142) och
  `GroupFavoriteStar` (64-78). På 720p syns ringen tydligt (fotograferat).

## 7. Tryckytor och touch (mobil) – separat från TV/DPAD

| Kontroll | Uppmätt (kod) | Krav | Status |
| --- | --- | --- | --- |
| X / ljudnot / paus-play i spelaren | 52 dp cirklar, 12 dp glapp | ≥48 dp | ✔ |
| Tidslinjens träffband | 40 dp högt, grepp 16 dp (`ui/player/PlayerTimeline.kt:88-94`) | ≥48 dp | **✘** (P10) |
| Favoritstjärna på mobil | 40 dp (`ui/mobile/MobileComponents.kt:257,268`) | ≥48 dp | **✘** (P10) |
| Filterchips | 44 dp | ≥48 dp | **✘ marginellt** (P10) |
| `MobileTextAction` (t.ex. "Show all") | 40 dp | ≥48 dp | **✘** (P10) |
| Favoritstjärna på TV-kanalrad | **28 dp** (`ui/library/LivePane.kt:1330-1350`) | – (DPAD) | Låg: fokusring finns, men liten träffyta om pekskärm används |

**Tidslinje + dubbeltryck:** fungerar ihop enligt kod och enhetstester – `seekTaps.reset()` vid
 tryck/drag, tidslinjen är `enabled = false` när ljudpanelen är öppen, ett drag ger **ett** sök vid
 släpp (`ui/player/SeekTapAccumulator.kt`, `PlayerTimeline.kt`; testerna `PlayerTimelineTest`,
 `PlayerTouchUiTest`). **Inte visuellt verifierat** i denna fas (ingen uppspelning möjlig, §3).

**Kanter/insets:** spelaren går edge-to-edge men använder bara `WindowInsets.displayCutout` (12
 träffar i `ui/`, alla `displayCutout`), ingen `systemBars`/`navigationBars`; bottenraden har 16 dp
 marginal (`PlayerScreen.kt:604`). Ingen `imePadding()` och ingen `windowSoftInputMode` i manifestet
 → sökträffar kan hamna under tangentbordet (P12).

## 8. Vy-för-vy-inventering

| Vy | Vad som kontrollerats | Evidens | Status |
| --- | --- | --- | --- |
| Profilval / welcome-setup | 1080p 1×, 1,5×, 2×; mobil 2×; knappar staplas, text ryms | `tv-1080-01-profiles`, `-15x-profiles`, `-20x-profiles`, `tv-720-20x-profiles`, `phone-07-20x-portrait-home` | OK. Vid 2× klipps inget i väljaren. |
| Profilhantering (redigera/radera, Xtream-inloggning) | Dialogens höjd/scroll, feltext | kod (`XtreamLoginDialog.kt:155-177`) | Huvud och åtgärdsrad ligger **utanför** det scrollande partiet → risk vid 2× (P6). Ej fotograferat. |
| Startsida och navigation | TV-rail (utfälld/kollapsad), mobil bottennav, surfplattas rail | `tv-1080-*`, `phone-01/06/08` | OK visuellt; rail etikettlös i trädet när den är kollapsad (A4). |
| Live-TV | Gruppkolumn, kanalrader, info, EPG-rad, stjärnor, "Save group"-pill | `tv-1080-03-live`, `tv-720-02-live`, `tv-640dp-02-live` | OK på 1080p/720p; klippta knappetiketter på 720p (P4) och klämd info på 640 dp (P5). |
| Grupphantering och gruppfavoriter | Stjärna (fokus, tillstånd), pill, radfokus | `tv-1080-03-live`, `tv-1080-02-favorites` + fas 12.8.1b/QA | 12.8.1-beteendet intakt; pillen fångar **ner** från vald rad (P8, känt). |
| Kanalrader och kanalinformation | Radhöjd 56 dp, två textrader, ellips | kod (`LivePane.kt:1355,1440`) | Kanalnamn har 2 rader + ellips (bra); **radhöjden** är fast (P7). |
| EPG / programguide | Guide-dialog 1×, fel-läge, 2× | `tv-1080-04-guide`, `tv-1080-20x-live` | 1× OK; **2× klipper dialogen** (P2). Rälerna 32/34 dp (P7). |
| Filmer | Favoriter-chips, katalogpanel, kort | `tv-1080-07-favorites-movies`, `phone-01-portrait-home`, `phone-08-tablet-home` | OK. |
| Serier och avsnitt | Seriepanel, säsongs-/avsnittslistor | `tv-1080-08-series-pane`, kod (`SeriesDetailScreen.kt:413,501`, `MobileSeriesDetailScreen.kt:344-413`) | OK på TV; fasta 220/260/180 dp-höjder kring fel-/tompaneler på mobil (P7). |
| Sökning och filter | Sökpanel (tomt läge), filterfält, fältens DPAD-beteende | `tv-1080-06-search`, kod (`TvTextField.kt:180`) | Tomt läge har förklarande text (bra); fälten **sväljer upp/ner** (P8, känt) och saknar etikett för skärmläsare (A1). |
| Favoriter | Chip-bytes, kort, stjärnor, antal | `tv-1080-02-favorites`, `-07`, `-08` | OK. |
| Spelaren | Överlägg, fel-läge, stängknapp, insets | `tv-1080-15x-player-error`, `phone-05-landscape-player-error` | **Stängknapp: 0×0 bounds i landskap** (P3, §15); tidslinje/reglage ej verifierbara utan video (§3). |
| Ljud- och undertextinställningar | Panelens bredd, spårval, tillstånd | kod (`PlayerMenus.kt:186`) | Panel 300–400 dp, radbrytning kan bli ojämn vid 2× (P7); spårval markeras med `"✓ "` i texten (A2). |
| Fel- och tomlägen | Guide-fel (TV 1×/2×), spelfel (TV, mobil landskap), sök-tomt | `tv-1080-04-guide`, `tv-1080-20x-live`, `tv-1080-15x-player-error`, `phone-05-landscape-player-error`, `tv-1080-06-search` | Bra texter; guide-fel klipps vid 2× (P2); annonseras inte (A3). |
| Inställningar och dialoger | Inställningspanel, värderad, etikettkolumn 200 dp | `tv-1080-05-settings` | OK på 1080p; etikettkolumnen fast (P7). |

## 9. Problem och risker

Allvarlighetsgrad: **Blockerande** (appen oanvändbar) – **Hög** (funktion går inte att nå eller blir
 fel) – **Medel** (försämrad användbarhet/tillgänglighet) – **Låg** (kosmetiskt/polish).

**P1 (blockerande): inga.** Ingen inventerad konfiguration gör appen oanvändbar. Numreringen nedan
 börjar på P2.

| # | Problem | Evidens | Allvar | Fil/komponent |
| --- | --- | --- | --- | --- |
| **P2** | **TV-guide-dialogen klipps vid stor text (2×).** Förklaringen kapas mitt i en mening och **"Try again" hamnar utanför dialogrutan**, så felet går inte att åtgärda utan att lämna vyn. Dialogen är 620 dp bred och saknar `verticalScroll`, och innehållet är högre än dialogens tak. | Foto `tv-1080-20x-live.png` (2×) mot `tv-1080-04-guide.png` (1×) | **Hög** | `ui/library/GuidePane.kt:782` (guidefel-dialog) |
| **P3** | **Spelarens stängknapp (X) har 0×0 bounds i tillgänglighetsträdet i liggande läge.** X syns i sin helhet (ring 153×153 px, 50 px/18 dp till skärmkanten) och tar emot tryck på den ritade positionen, men noden rapporterar `[0,0][0,0]` och den omgivande `ComposeView` rapporterar `[136,0][2072,1080]` – en rektangel som inte ens innehåller knappens ritade läge. uiautomator-baserad träffsökning når därför inte knappen, vilket är en potentiell allvarlig tillgänglighetsbrist för skärmläsare; faktisk TalkBack-navigering har inte verifierats (ingen TalkBack finns i emulatorn). X ritas dessutom delvis inne i navigationsfältets band (2208–2340 px), eftersom spelaren bara använder `displayCutout`-insets. Verifierat i §15. | Nya foton `artifacts/phase-12.9-corrections/x-01…`, `x-12…` + träfftest + `uiautomator` (desc `Close playback`, bounds 0×0) | **Hög** (a11y), låg visuellt | `ui/player/PlayerScreen.kt` (överläggets topprad), `ui/player/PlayerFullscreen.kt` |
| **P4** | **"Channel up/down" klipps till "Channel …" på 720p.** Knapparna ligger två och två i en kolumn som blir för smal vid 961 dp bredd när höjden (och därmed radavståndet) krymper. | Foto `tv-720-02-live.png` (1280×720@213) | Medel | `ui/library/LivePane.kt` (kanalknapparna), `ui/components/TvButton.kt` |
| **P5** | **640 dp bredd (1280×720@320): kanalinfo-kolumnen kläms och grupplistan hamnar utanför bilden.** Ingen horisontell reservplan när dp-ytan blir mycket liten. | Foto `tv-640dp-02-live.png` | Medel (ovanlig densitet) | `ui/library/LibraryScreen.kt:323`, `LivePane.kt:1439-1452` |
| **P6** | **Dialoger med fast höjd vid stor text** – guidefel (P2), Xtream-inloggning (huvud/åtgärdsrad utanför det scrollande partiet, `XtreamLoginDialog.kt:155-177`), seriedetaljens fel-/tompaneler 220/260/180 dp (`MobileSeriesDetailScreen.kt:344,357,413`). | Kod; P2 fotograferad | Medel | se respektive fil |
| **P7** | **Fasta höjder med text inuti.** Kanalrad 56 dp (`LivePane.kt:1440`), guide-räler 34 dp (`LivePane.kt:1096`) och 32 dp (`GuidePane.kt:480`), TV-rail 46 dp (`SideNav.kt:205`), mobilens bottenbar 60 dp (`MobileLibraryScreen.kt:855-860`), seriedetalj 38 dp (`SeriesDetailScreen.kt:501`). Vid 1,5–2× text klipps innehållet; rail-etiketterna blir "Favor…"/"Switch …" (fotograferat). | Foto `tv-1080-20x-live.png` (rail) + kod | Medel | se filerna |
| **P8** | **DPAD fångas av pill och textfält.** Ner från den **valda** radens stjärna går till "Save group"-pillen (som sparar gruppen i stället för att flytta fokus), och "Filter groups…"/sökfälten sväljer upp/ner så grupplistan inte nås uppifrån. | **Känt sedan 12.8.1b/QA** (dokumenterat i `docs/release-2.2.3-final-qa.md` §5) + kod `TvTextField.kt:180` | Medel (känt, ej nytt) | `ui/components/GroupSavePill.kt`, `ui/components/TvTextField.kt:180` |
| **P9** | **Gruppradens fokus är nästan bara färg.** Ingen ring, bara tint + accentstapel + fetstil + 1,01 skala. Svårast att upptäcka av alla fokustillstånd på TV. | Kod `CatalogPane.kt:978-1010`; jämför `FocusableTile.kt:88-100` | Medel | `ui/library/CatalogPane.kt` (`CategoryRow`) |
| **P10** | **Tryckytor under 48 dp:** tidslinjens träffband 40 dp med 16 dp grepp, favoritstjärna 40 dp på mobil, chips 44 dp, `MobileTextAction` 40 dp. | Kod `PlayerTimeline.kt:88-94`, `MobileComponents.kt:257,268` | Medel | se filerna |
| **P11** | **Två kontrastpar under AA:** `TextMuted` på `SurfaceElevated` 4,39:1 och pilltext på gradientens mörka ände 4,46:1. | Beräknat ur `ui/theme/Tokens.kt` | Låg–medel | `ui/theme/Tokens.kt`, berörda ytor |
| **P12** | **Tangentbord/insets:** ingen `imePadding()`, ingen `windowSoftInputMode`; spelaren bara `displayCutout`. Sökträffar kan hamna under tangentbordet. | Kod + manifest | Medel | `ui/mobile/MobileSearchScreen.kt`, `AndroidManifest.xml` |
| **P13** | **Ellipsis saknas på ~45 ställen** med `maxLines = 1` (default `Clip`): `NavPill:113,121`, `TvSurfaces:230`, `LivePane:880,897`, `CatalogPane:530,659,1013`, `HomePane:217,230`, `GuidePane:640`, `SeriesDetailScreen:433,549`, `GroupFavoriteStar:83`, `SideNav:292,337`, `PlayerScreen:514`. Vid stor text klipps texten hårt i stället för "…". | Kod | Låg | se filerna |
| **P14** | **Semantik-luckor A1–A5, A7** (textfält utan etikett, inget valt tillstånd, ingen annonsering, etikettlös kollapsad rail, dekorativ text i kortens uppläsning, dialogfel utan annonsering). | Semantikträd + kod | Medel | se §5.2 |
| **P15** | **Kosmetiskt:** appens rubrik klipps vid 2× ("northstrea", "T…"); surfplattan har ingen maxbredd på innehållet (kort ~300 dp med tom yta); `app_name` saknar svensk översättning. | Foton + kod | Låg | `AppChrome.kt`, `MobileHomeScreen.kt`, `res/values-sv` |

## 10. Tidigare kända observationer – separata kontrollpunkter

| Kontrollpunkt | Status i 2.2.3 | Bedömning |
| --- | --- | --- |
| DPAD kring "Save group"-pillen | Kvarstår: **ner** från vald rads stjärna går till pillen. Pillens egen åtgärd utförs med OK. | **Känt sedan 12.8.1b**, ej en regression av 12.8.1. Dokumenterat i `docs/release-2.2.3-final-qa.md` §5. |
| Filterfält som fångar DPAD upp/ner | Kvarstår i `TvTextField` (både sökfält, gruppfilter och guidefilter). | **Känt**, oförändrat. |
| Fokusmarkeringens synlighet och placering | Stark och konsekvent på kort/knappar/stjärnor (2 dp vit ring, skala 1,035); svagast på gruppraden (P9). Syns tydligt på 720p (fotograferat). | Ny nyans: **gruppradens** fokus är svagare än övriga. |
| Spelarens tidslinje vid 2× textstorlek | **Inte verifierad** – ingen uppspelning möjlig i denna miljö (§3). Kod: tidslinjens etiketter är `sp` i en rad utan fast höjd, så risken är låg, men det är **inte** visuellt bekräftat. | Öppen punkt – kräver enhet med spelbar stream. |
| Mobilens layout vid rotation | `configChanges` hindrar återskapande; landskapet fotograferat och fungerar (bottennav kvar, innehåll scrollar). Spelaren tvingar landskap och återställer sedan. | **OK**, med undantaget P3 (X: 0×0 bounds i trädet; syns och tar emot tryck). |
| Tidigare layoutproblem från 12.0 och senare | 12.0:s luckor (720p ej körd, favoritskärmen ej fotograferad, spelaroverlägget ej fotograferat, `fontScale` ej testad) är **stängda här**. 12.0:s mönster "fasta höjder med text" (V6) återfinns i bottenbaren (P7). | Delvis stängda, P7 kvarstår som mönster. |

## 11. Prioriterad uppdelning i implementeringsfaser

| Fas | Innehåll | Problem | Motiv |
| --- | --- | --- | --- |
| **12.9.1 – Stor text och dialoger** | Guide-dialogen: `verticalScroll` + `heightIn(max)` så att text och "Try again" alltid ryms; fasta höjder → `heightIn(min)` (kanalrad, guide-räler, rail-rad, bottenbar, seriedetalj); `overflow = Ellipsis` på de ~45 `maxLines = 1`-ställena; Xtream-dialogens huvud/åtgärdsrad innanför scrollen | P2, P6, P7, P13, P15 | Störst användarpåverkan: en fel-dialog som inte går att åtgärda och text som klipps bort |
| **12.9.2 – Spelarens insets och stängknapp** | `systemBars`-insets (och `navigationBars`) i stället för bara `displayCutout`; X utanför navigationsfältets band och med korrekt semantikgeometri (bounds ≠ 0); `imePadding()` + `windowSoftInputMode` för sökfältet | P3, P12, A6 | Stängknappen har 0×0 bounds i semantikträdet i landskap (potentiell tillgänglighetsbrist; TalkBack ej testad) och ritas delvis i navigationsfältets band |
| **12.9.3 – TV-fokus och DPAD** | Ring på gruppraden (samma 2 dp som övriga); "Channel up/down"-etiketterna (kortare text eller bredare knapp); överväg att hoppa över pillen vid **ner** från vald rad och låta fält lämna fokus vid upp/ner | P4, P8, P9 | Ren TV-användbarhet; P8 är känt sedan tidigare och bör åtgärdas medvetet |
| **12.9.4 – Semantik för skärmläsare** | Etikett på textfält (`semantics { }`/`TextField`-label), `selectable`/`Role.Tab` + `stateDescription` på flikar/chips/rail, `liveRegion` på fel/status, `progressBarRangeInfo` på tidslinjen, `clearAndSetSemantics` på dekorativ text, etikett på kollapsad rail | A1–A5, A7, P14 | Krävs för att appen ska gå att använda med TalkBack; kan verifieras med `uiautomator` även utan TalkBack |
| **12.9.5 – Touch-ytor och kontrast** | Tidslinjens träffband ≥48 dp, stjärna 48 dp, chips 48 dp, `MobileTextAction` 48 dp; `TextMuted`/`SurfaceElevated` och pilltext/gradient justeras | P10, P11 | Sista polishen; låg risk |

Beroenden: 12.9.1 och 12.9.2 är oberoende av varandra; 12.9.4 rör samma filer som 12.9.1 i
 dialogerna och bör tas efter. 12.9.5 kan göras när som helst.

## 12. Testmatris för kommande verifiering

| Konfiguration | Vy | Vad som ska kontrolleras | Metod |
| --- | --- | --- | --- |
| TV 1920×1080@320, 1× | Favoriter, Live, Guide, Inställningar, Sök, film-/seriedetalj | Ingen klippning, fokusring på alla fokuserbara objekt, DPAD genom alla sektioner | Emulator + foton + `uiautomator` |
| TV 1920×1080@320, **1,5×/2×** | Guide-dialog (fel och innehåll), Xtream-dialog, Inställningar, Live-rader, rail | Dialogens text **och** åtgärdsknapp synliga; radinnehåll klipps inte; rail-etiketter läsbara | Foton; P2 är acceptanskriterium |
| TV 1280×720@**213** (961×541 dp), 1×/2× | Live (kanalknappar), Guide, Favoriter | "Channel up/down" i sin helhet; guide-räler utan klippning; pillen inte utanför panelen | Foton |
| TV 1280×720@**320** (640×360 dp) | Live, Favoriter | Info-kolumn och grupplista nåbara (eller medvetet dokumenterad begränsning) | Foton |
| TV 1920×1080, **osynligt fokus** | Alla paneler | Fokusringen syns mot både mörk bakgrund och markerad rad (P9) | Foto med fokus på grupprad vs kort |
| Mobil 393×851 dp, 1×/1,5×/2× | Home, Live, Sök, Inställningar, detaljer | Bottenbar-etiketter, sökträffar med tangentbord, detaljpanelers scroll | Emulator + foton |
| Mobil **liggande**, 1×/2× | Spelarens överlägg, detaljer | X utanför navigationsfältets band och med `bounds ≠ 0`; tidslinje ovanför gestområdet | Emulator + `uiautomator` (bounds ≠ 0) |
| Mobil **med video** (kräver spelbar stream) | Spelaren | Tidslinjen vid 1×/1,5×/2×, drag vs dubbeltryck, träffband ≥48 dp, X/ljud/paus | Fysisk enhet eller emulator med lokal media |
| Surfplatta 1067×1707 dp + rotation | Home, Live, detaljer | Rail istället för bottennav, rotation utan återskapande, spelarens position bevarad | Emulator |
| **TalkBack** (kräver installation) | Profilval, Home, Live, Guide, Sök, spelaren | Etiketter läses, valt tillstånd annonseras, fel annonseras, tidslinjens position läses | Fysisk enhet företrädesvis |
| Regressionssvit | – | Hela `testDebugUnitTest` grön, samma antal klasser/tester som före ändringen | Gradle |

## 13. Begränsningar i testmiljön

* **Ingen TalkBack** i någon emulator (`pm list packages` tomt, `enabled_accessibility_services = null`). Allt om skärmläsare bygger på **semantikträdet** och **koden**, inte på uppläsning.
* **Ingen spelbar stream.** Attrapp-providern nekar strömmen (HTTP-fel), så spelarens video, tidslinje, dubbeltryck och reglage är **inte** visuellt verifierade – bara fel-läget och överläggets placering.
* **Ingen surfplatte-AVD** finns i SDK:t; surfplattan är **simulerad** med `wm size`/`wm density` på telefonemulatorn. Verklig surfplatta med annan fönsterhantering kan bete sig annorlunda.
* **720p-TV är simulerad** med `wm size`/`wm density` på 1080p-avbilden. En riktig 720p-TV kan rapportera annan densitet (160/213/320), vilket ändrar dp-ytan (P5 täcker extremfallet).
* **Korta namn i testdatan.** Verkligt långa grupp-, kanal-, film- och serietitlar är inte fotograferade; 2× text användes som motsvarande breddstress.
* **2× text** ligger över Androids vanliga gränssnittsval (som stannar kring 1,3×) men är tillåtet via API och används av bl.a. Android 14:s 200 %-skalning. 1,5× är realistiskt.
* **Inga automatiska tester kördes** i denna fas; hänvisningar till `PlayerTimelineTest`/`PlayerTouchUiTest`/`MobileWindow`-testerna är *befintliga* tester, inte resultat från idag.
* **Ingen fysisk enhet** och ingen webbläsarbaserad granskning. Den kompletterande
  X-undersökningen (§15) gjordes 2026-12-08 på samma emulator (`emulator-5554`, 2.2.3) och med
  samma simulerade konfiguration – även den utan fysisk enhet, fysisk TV eller fysisk mobil.
* **Mobilens Live-, serie- och inställningspaneler fotograferades inte separat.** Mobilens skal
  verifierades via Home (två lägen), liggande, 2× text, surfplatta och spelarens fel-läge; de övriga
  mobila panelerna är granskade i kod och via semantikträdet.
* **Färgkvoter är beräknade** ur tokens, inte mätta ur skärmbilder.
* **Kodgranskningen** är gjord av fyra separata läsningar; enskilda radnummer kan glida om filerna ändras.

## 14. Rekommendation

**Bör åtgärdas först (hög prioritet, små ingrepp):**

1. **P2 – guide-dialogens klippning vid stor text.** En dialog vars enda åtgärd ("Try again") hamnar
   utanför rutan är en verklig återvändsgränd. Åtgärd: `verticalScroll` + tak på höjden. Litet,
   isolerat, hög effekt.
2. **P3 – spelarens stängknapp och insets i liggande läge.** X syns i sin helhet och tar emot pektryck men rapporterar 0×0 bounds i semantikträdet; samma ändring (rätt insets) löser även P12 (tangentbord) och A6.

**Bör åtgärdas därefter:**

3. **P7/P13 – fasta höjder och utebliven ellips** (12.9.1 fortsatt): rail-etiketter som "Favor…",
   bottenbarens 60 dp och de ~45 `maxLines = 1`-ställena. Störst nytta per rad kod.
4. **P9/P4/P8 – TV-fokus och DPAD** (12.9.3): ring på gruppraden, "Channel up/down" som ryms, och ett
   medvetet beslut om pillen/fälten. P8 är känt sedan tidigare och bör inte lämnas som "så var det".
5. **P14/A1–A7 – semantik** (12.9.4): utan detta går appen sannolikt inte att använda med skärmläsare, hur bra
   den än ser ut.

**Kan accepteras tills vidare:**

* **P5** (640×360 dp) – ovanlig densitet på en 720p-TV; dokumenteras som känd begränsning.
* **P11** (två kontrastpar 4,39/4,46:1) – marginellt under AA och bara på sekundärytor.
* **P15** (rubrikklippning vid 2×, surfplattans tomma bredd, `app_name`) – kosmetiskt.
* **A5/A8** – störande men inte blockerande förståelse.

**Sammanfattat:** inget är blockerande; **12.9.1 + 12.9.2 är de två faserna som bör göras först**,
 eftersom de tar bort de enda ställena där en funktion faktiskt inte går att nå (guide-felet vid stor
 text och stängknappen i landskap). Därefter 12.9.3–12.9.5 i ordning.

---

## 15. Kompletterande verifiering: spelarens stängknapp i liggande mobilvy

Den tidigare slutsatsen i P3/A6 byggde på `phone-05-landscape-player-error.png`, som inte entydigt
visade någon klippning. Därför gjordes **2026-12-08** en ny, skrivskyddad mätning på samma emulator
och konfiguration som inventeringen: `emulator-5554` (AVD `phone`, sdk_gphone64_x86_64, API 31,
1080×2340 px, 440 dpi → 393×851 dp), app **2.2.3** (versionCode 10), `accelerometer_rotation 0` +
`user_rotation 1`, samma attrapp-provider (`http://10.0.2.2:8089`) som nekar strömmen. Inga
kodändringar, inga tester, ingen APK, ingen commit och ingen release.

**Fönstren i liggande läge (från `dumpsys window`):** telefonen har en kamerautskärning till
vänster (`mDisplayCutout insets=Rect(136, 0 - 0, 0)`) och navigationsfältet ligger i bandet
**x 2208–2340** (132 px). Statusfältet är 77 px högt.

| # | Fråga | Svar | Evidens |
| --- | --- | --- | --- |
| 1 | X-knappens faktiska visuella position | Ringens ytterkant ligger på **x 2137–2289, y 39–191** (153×153 px ≈ 56 dp inklusive 1 dp ram); centrum **(2213, 115)**, dvs **50 px (18 dp) från högerkanten** och **39 px (14 dp) från överkanten**. I inspelningar före fel-läget mäts 55 px (20 dp) respektive 44 px (16 dp) med samma centrum. | Pixelmätning (Pillow) på `x-01-landscape-1x-player-error.png`, `x-2x-player-overlay.png`, `phone-05-landscape-player-error.png` |
| 2 | Är hela knappen synlig? | **Ja.** Ringen är sluten, glyfen `✕` är komplett och **inga** pixlar når skärmkanten (0 icke-bakgrundspixlar i sista kolumnen). Ingen del klipps bort. Bilden visar alltså inte det som P3 tidigare påstod. | Samma mätning + `zoom-phone05-corner.png` (2× förstoring av originalets hörn) |
| 3 | X-knappens faktiska layoutbounds i hierarkin | `uiautomator` rapporterar den klickbara `View`-noden **och** dess `content-desc="Close playback"`-barn som **`[0,0][0,0]`**. Närmaste förälder med geometri är `ComposeView` `[136,0][2072,1080]` – en rektangel som **inte innehåller** knappens ritade läge (2137–2289). Rapporterad geometri beskriver alltså varken knappens storlek eller dess plats. | `uiautomator dump` + föräldrakedja (`probe_x.py`, `xhittest.py`) |
| 4 | Rapporterar uiautomator verkligen 0×0? | **Ja, och det är inte en klippningseffekt.** 0×0 gäller både före och efter att fel-dialogen öppnats, vid 1× och 2× text, och drabbar även andra noder i samma överlägg (`Buffering…`, sökbekräftelsen) samt kanalradernas favoritstjärnor på Live-skärmen. Det är hur komponenten **exponeras** i semantikträdet, inte hur den är placerad: den ritade knappen ligger kvar på samma ställe. | Fyra oberoende dumps i två lägen och två textskalor |
| 5 | Har knappen en fungerande klick-/träffyta? | **Ja, för pekskärm.** Träfftest: tryck på det **synliga** X:et (2213, 115) stänger spelaren (tillbaka till Live-listan); tryck på den rapporterade layoutpositionen (1945, 115) och på spelarytan (800, 600) gör det inte. Träffen följer alltså den ritade positionen, inte den rapporterade. | `hit-test/probe-2213-115-*.png`, `probe-1945-115-*.png`, `probe-800-600-*.png` |
| 6 | Visuellt, semantiskt, interaktionsmässigt eller kombination? | **Semantiskt (hög) + delvis visuellt/insets (låg).** Semantiskt: noden har 0×0 bounds; uiautomator-baserad träffsökning når den därför inte, och för skärmläsare saknas geometri att fokusera, vilket är en potentiell allvarlig tillgänglighetsbrist; faktisk TalkBack-navigering har inte verifierats (TalkBack är inte installerad). Visuellt/insets: X ritas delvis inne i navigationsfältets band (högerkanten 2289 ligger 81 px in i bandet 2208–2340) eftersom spelaren bara använder `displayCutout` och inte `systemBars`/`navigationBars`; det syns inte som klippning i denna konfiguration men är fel utgångspunkt. **Interaktionen fungerar** med pekskärm. | Ovanstående fyra mätningar + `dumpsys window` |
| 7 | Uppstår felet vid normal och förstorad text? | **Ja, identiskt.** Vid `font_scale 2.0` rapporterar noden fortfarande `[0,0][0,0]`, X ritas på exakt samma plats (samma bbox, centrum (2213, 115), 50 px till kanten) och träffen på det synliga X:et stänger spelaren. Felet är alltså **inte** textskaleberoende. | `x-2x-player-overlay.png`, `x-12-2x-player-error-settled.png`, `x-2x-after-hit.png` |

**Korrigering av P3/A6:** den tidigare beskrivningen av X som avklippt vid högerkanten
är **felaktig** och är ersatt i §1, §4, §8, §10, §11, §12 samt i P3 och A6. Kvar står det som är
belagt: 0×0-bounds i semantikträdet (potentiellt allvarligast för skärmläsare, men faktisk TalkBack-navigering är inte testad), att knappen ritas in i
navigationsfältets band, och att pekinteraktion fungerar.

**Rådata och nya bilder** ligger i `artifacts/phase-12.9-corrections/` (originalets 29 bilder i
`artifacts/phase-12.9/` är orörda): `x-01-landscape-1x-player-error.png`,
`x-02-landscape-1x-settled.png`, `x-12-2x-player-error-settled.png`, `x-2x-player-overlay.png`,
`x-2x-after-hit.png`, `hit-test/`, `zoom-phone05-corner.png`, `probe_x.py`, `xhittest.py`.
SHA-256 för de nya bilderna finns i `artifacts/phase-12.9-corrections/README.md`.

---

## Bilaga: skärmbilder

Samtliga i `artifacts/phase-12.9/` (ocommittade, skapade för denna rapport):

| Fil | Visar |
| --- | --- |
| `tv-1080-01-profiles.png` | Profilval, TV 1080p, 1× |
| `tv-1080-02-favorites.png` | Favoriter med 16 sparade grupper, 1× |
| `tv-1080-02-live.png` | Live-panelen, 1× (ligger i paketet men refereras inte i texten – not 2) |
| `tv-1080-03-live.png` | Live-panelen (rail, gruppkolumn, kanalrad, EPG) |
| `tv-1080-04-guide.png` | Guide-dialogen vid fel (1×) – allt ryms |
| `tv-1080-05-settings.png` | Inställningspanelen |
| `tv-1080-06-search.png` | Sökpanelens tomma läge |
| `tv-1080-07-favorites-movies.png` | Favoriter med filmchip |
| `tv-1080-08-favorites-series.png` | Favoriter med seriechip |
| `tv-1080-08-series-pane.png` | Seriepanelen |
| `tv-1080-15x-favorites.png` | Favoriter vid 1,5× text |
| `tv-1080-15x-guide.png` | Spelarens överlägg vid 1,5× trots filnamnet – not 1 |
| `tv-1080-15x-live.png` | Live vid 1,5× text |
| `tv-1080-15x-player-error.png` | Spelarens fel-läge vid 1,5× (X, rubrik, meddelande, Try again/Back) |
| `tv-1080-15x-profiles.png` | Profilval vid 1,5× |
| `tv-1080-20x-favorites.png` | Favoriter vid 2× text |
| `tv-1080-20x-live.png` | 2× text – **guide-dialogen klipps** (P2), rail-etiketter trunkeras |
| `tv-1080-20x-profiles.png` | Profilval vid 2× text |
| `tv-640dp-01-favorites.png` | 1280×720@320 (640×360 dp), favoriter |
| `tv-640dp-02-live.png` | 1280×720@320 – klämd info (P5) |
| `tv-720-01-favorites.png` | 1280×720@213 (961×541 dp), favoriter |
| `tv-720-02-live.png` | 1280×720@213 – **"Channel …"** (P4) |
| `tv-720-20x-profiles.png` | 720p vid 2× text |
| `phone-01-portrait-home.png` | Mobil stående, Home |
| `phone-02-portrait-home-scrolled.png` | Mobil stående, Home scrollad |
| `phone-05-landscape-player-error.png` | Spelarens fel-läge i landskap – X syns helt men 0×0 i trädet (P3, §15) |
| `phone-06-landscape-home.png` | Mobil liggande, Home |
| `phone-07-20x-portrait-home.png` | Mobil 2× text |
| `phone-08-tablet-home.png` | Surfplatta (simulerad) – rail i stället för bottennav |

Kodgranskningarnas arbetsanteckningar ligger i `artifacts/fas12.9-tv-layout-notes.md`,
 `artifacts/phase-12.9-mobile-code-review.md` och `artifacts/phase-12.9/textscale-static.md`.

