# Mobil + spelare – responsivitet, touch och tillgänglighet (fas 12.9, kodgranskning)

Metod: **endast kodinspektion** (inga adb-/emulator-körningar, inga skärmbilder). Allt nedan är
statisk evidens med fil:rad; inget är visuellt verifierat i denna del.

## A. TV vs mobil, rotation, fönsterstorlek

| # | Evidens | Vad som gäller | Risk |
|---|---|---|---|
| A1 | `ui/DeviceForm.kt:22-24`; `MainActivity.kt:36-52`; `AndroidManifest.xml:29` | `deviceForm()` körs en gång i `onCreate`; `TELEVISION`/`PHONE` är sedan fast för aktivitetens livstid. `configChanges` innehåller `orientation\|screenSize\|screenLayout\|smallestScreenSize\|uiMode`, så aktiviteten återskapas aldrig vid rotation, fönsterändring eller UI-lägesbyte. | Låg. Rotation/resize hanteras in-process; ett UI-lägesbyte (DeX/Chromebook, box som byter läge) kräver omstart av processen. |
| A2 | `MobileLibraryScreen.kt:294-306` | Skalet räknar om `MobileLayout` ur `BoxWithConstraints(maxWidth, maxHeight)` vid varje storleksändring – inget fast device-antagande. | Ingen – bra konstruktion. |
| A3 | `MobileWindow.kt:44-120`; tester `MobileWindowTest.kt` (30 användningar), `MobileTabletLayoutTest.kt`, `MobileNarrowLayoutTest.kt` | Brytpunkter 600/840 dp, rail kräver ≥480 dp höjd, tvåpanelsdetalj ≥800×600, `gridColumnsFor` med tak (4/6 kolumner), `contentMaxWidth` 840/1120 dp. Automatiserat testat. | Ingen. |
| A4 | `MainActivity.kt:40-47` | TV: `setDecorFitsSystemWindows(false)` + gömda systemrader + låst landskap. Mobil: `true` + synliga rader + fri rotation. | Ingen. |
| A5 | `MobileLibraryScreen.kt:330-333, 405-410` | `Scaffold` med `topBar`/`bottomBar`; innehållet får sin padding ur scaffolden. Med `decorFitsSystemWindows=true` reserverar systemet status-/navigationsrad. | Ingen för skalen. |

## B. Fasta höjder och textstorlek (1,5×/2×)

| # | Evidens | Problem | Allvarlighet |
|---|---|---|---|
| B1 | `MobileLibraryScreen.kt:855-860` (`.height(60.dp)`) + `:884-897` (22 dp ikon, 10 sp etikett, `maxLines = 1` **utan** `overflow`), 2 dp indikator, `Space.xs`-padding | Bottennavigeringen har fast 60 dp höjd med text inuti. Vid `fontScale` 1,5–2,0 blir etiketten 15–20 sp och raden räcker inte: texten klipps hårt (ingen ellips) och indikator/ikon trängs. Samma mönster som 12.0:s fasta höjder med text (V6, rad 263 i `phase-12.0-inventory.md`). | **Hög** |
| B2 | `MobileLibraryScreen.kt:820-830` (rail: `heightIn(min = 64.dp)`, 10 sp, `maxLines=1` + ellips) | Rail-etiketten blir "Inställni…" vid 2×; höjden växer men etiketten kapas. | Medel |
| B3 | `MobileLibraryScreen.kt:667-681` | Toppbarens underrubrik: `maxLines = 1` utan `overflow` → klipps i stället för att ellipsas (titeln ovanför har ellips). | Låg |
| B4 | `MobileSeriesDetailScreen.kt:344`, `:357`, `:413` – `Box(height(220/260/180.dp))` kring `ErrorPane`/`EmptyPane`/`LoadingPane` (`components/StateViews.kt:84-159`, ingen scroll) | Felläget på seriedetaljen har fast höjd; vid 2× text kan rubrik + meddelande + hint + "Försök igen" överstiga 260 dp och klippas. | Medel |
| B5 | `MobileSearchScreen.kt:262-282` | Sökträffens badge är `width(64.dp)` med 9 sp text, `maxLines=1` utan ellips → klipps vid 2×. | Låg |
| B6 | `MobileComponents.kt:296-300` (`MobileChannelRow`, `heightIn(min = 72.dp)`) | Växer med innehållet – bra. | Ingen |
| B7 | `PlayerScreen.kt:596-600`, `:1222-1241` (`timelineClearance(rowHeight)`), `PlayerTimeline.kt:60-93` | Spelarens tidslinjerad mäts och buffringspillen flyttas när raden växer; kommentaren dokumenterar 2,0× = 90 dp. Enda stället i appen med uttalat 2×-stöd. | Ingen (känd lösning) |
| B8 | `grep fontScale app/src` → **0 träffar** i både main och test | Ingen automatiserad täckning av textstorlek någonstans; B1/B2/B4/B5 kan bara hittas manuellt. | Medel (täckningsgap) |

## C. Touch-ytor och spelarkontroller

| # | Evidens | Mått | Bedömning |
|---|---|---|---|
| C1 | `PlayerScreen.kt:1063-1082` (`PlayerCircleButton`) | 52 dp cirkel, 24 dp ikon, 12 dp mellan X och ljudknapp (`:544-548`) | Bra (>48 dp). |
| C2 | `PlayerScreen.kt:604-660` | Paus/play 52 dp nere till vänster, tidslinjen `weight(1f)` till höger, 12 dp glapp | Bra. |
| C3 | `PlayerTimeline.kt:88-94`; `PlayerSeekRail.kt:259-261` | Träffband 40 dp, spår 5 dp, grepp 16 dp | **Medel**: 40 dp < 48 dp rekommenderat; 16 dp grepp är litet, men "tryck var som helst" kompenserar. |
| C4 | `MobileComponents.kt:262` (`StarButton`) | 40 dp | Låg–medel: under 48 dp, sitter i rullande rader. |
| C5 | `MobileComponents.kt:456,472` (chip + chipstjärna) | 44 dp | Låg: 8 dp mellan chips (`spacedBy(Space.sm)`), godtagbart men tight. |
| C6 | `MobileComponents.kt:535` (`MobileTextAction`) | `heightIn(min = 40.dp)` | Låg. |
| C7 | `MobileLibraryScreen.kt:705` (`CircleAction`), `:806` (rail 64 dp), `:858` (bottennav 60 dp) | 48/64/60 dp | Bra. |
| C8 | `PlayerScreen.kt:489-505, 601, 745`; grep `WindowInsets.` i `ui/` = 12 träffar, **alla** `displayCutout` | Spelaren går edge-to-edge (`PlayerFullscreen.kt:44-48`) och bottenraden har bara 16 dp marginal (`:604`); ingen `navigationBars`/`systemGestures`/`ime`-inset används. | **Medel–hög**: med gestnavigering ligger tidslinjens nederkant i systemets gestområde; med 3-knappsnavigering kan raden hamna under navigationsraden. Kräver enhetsprov. |
| C9 | `AndroidManifest.xml:29-33` – ingen `windowSoftInputMode`; ingen `imePadding()` i `ui/` | Sökfältet står högst upp så fältet syns, men sista träffraderna kan hamna under tangentbordet om fönstret inte resizas. | Medel (kräver prov med tangentbord) |
| C10 | `PlayerScreen.kt:625-660`; `SeekTapAccumulator.kt` + `SeekTapAccumulatorTest.kt` | Tidslinjens drag/tryck nollställer dubbeltrycksserien (`seekTaps.reset()`), tidslinjen är `enabled=false` när ljudpanelen är öppen (`:206-208`) och railen konsumerar drag så en gest aldrig blir två sök. Enhetstestat. | Ingen – bra. |
| C11 | `PlayerFullscreen.kt:28-31, 44-48` | Låser `SENSOR_LANDSCAPE` under uppspelning och återställer i `onDispose`; tack vare `configChanges` återskapas inte aktiviteten → positionen bevaras vid rotation. | Ingen – bra. |

## D. TalkBack och semantik

| # | Evidens | Vad som finns / saknas | Allvarlighet |
|---|---|---|---|
| D1 | `PlayerScreen.kt:1074-1090` | Alla tre runda knappar har `contentDescription` (stäng, ljud, paus/play) och paus/play byter beskrivning med läget. | Bra |
| D2 | `PlayerSeekRail.kt:127-137`, `PlayerTimeline.kt:58-71` | Railen har `contentDescription`, `progressBarRangeInfo` och `disabled()` när den inte går att använda. | Bra |
| D3 | `MobileLibraryScreen.kt:752-775`; `MobileComponents.kt:458-490` | Bottennav/rail och filterchips är `clickable` med text men **utan** `selectable`/`selected`/`Role.Tab` → skärmläsaren kan inte säga vilken flik/chip som är vald (markeringen syns bara som färg + 2 dp indikator). | **Medel** |
| D4 | `MobileComponents.kt:266-269`, `:506-509` | Favoritstjärnan har "Add/Remove favourite" i både `StarButton` och chipstjärnan. | Bra |
| D5 | `MobileSeriesDetailScreen.kt:516-527` | Dekorativ "▶" i 32 dp cirkel läses upp som "▶" i radens samlade etikett. | Låg |
| D6 | grep `heading(` → 0 träffar i `ui/mobile` | Inga rubriknoder; i långa listor (Inställningar, seriedetalj) går det inte att hoppa mellan avsnitt. | Låg |
| D7 | `MobileSearchScreen.kt:150-175` | Sökfältet är en riktig `OutlinedTextField` (IME + tillgänglighet), dekorativ ikon med `contentDescription = null`. | Bra |
| D8 | `MobileLibraryScreen.kt:307-405`; `MobileHomeScreen.kt:219-260` | Alla mobila ytor är en `LazyColumn`/`Column` i visuell ordning → läsordningen följer skärmen. | Bra |

## E. Kontrast (uträknat ur `ui/theme/Tokens.kt`, WCAG 2.1)

| Par | Kontrast | Bedömning |
|---|---|---|
| TextPrimary #F4F7FB / Background #060A11 | 18,45:1 | Bra |
| TextSecondary #B9C7D6 / Background | 11,52:1 | Bra |
| TextMuted #7E8FA3 / Background | 5,99:1 | Godkänd |
| TextMuted / SurfaceDark #0C141F | 5,59:1 | Godkänd |
| TextMuted / SurfaceRaised #16212F | 4,91:1 | Godkänd |
| **TextMuted / SurfaceElevated #1C2A3B** | **4,39:1** | **Under 4,5:1** för 12 sp caption (t.ex. spelarmenyns ytor) – låg–medel |
| Accent #52D3F6 / Background | 11,34:1 | Bra |
| Danger #FF8A80 / Background | 8,68:1 | Bra |
| **OnPill #04070C / AccentDeep #1F7FA6** (nedre änden av `PrimaryButtonBrush`) | **4,46:1** | Gränsfall för 14 sp knapptext – låg–medel, kräver bildprov |
| OnPill / Accent #52D3F6 | 11,54:1 | Bra |
| Warning #FFCF6B, Success #86E3A6, Rating #FFC46B / Background | 12,6–13,6:1 | Bra |
| Fokusmarkering mobil: `MobileComponents.kt:90-94` (2 dp Accent-kant) | 11,34:1 mot bakgrund | Bra (form + färg) |

Tillstånd som bara visas med färg: vald flik/chip (färg + 2 dp indikator), spelarens
`disabled`-tidslinje (bara nedtonad, men `disabled()` finns i semantiken).
