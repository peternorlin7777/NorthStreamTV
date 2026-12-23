# TV-layout & fokus: statisk analys (fas 12.9, read-only)

Källa: kod på `main` @ 328a1a0. Ingen emulator/adb användes i denna delanalys.

## 1. Layoutmodell
- Ingen `WindowSizeClass`, ingen `LocalConfiguration.screenWidthDp`, inga brytpunkter. Enda adaptiva
  verktygen är `BoxWithConstraints` (LivePane guide-strip 1058, GuidePane 450, SourcesScreen 165,
  PlayerSeekRail 123, MobileLibraryScreen 294) och `weight(1f)`.
- Skalet: fast sidorail + pane med vikt. `SideNav.kt:107,114` rail `226.dp` expanderad / `88.dp`
  kollapsad; `LibraryScreen.kt:323` innehållet `weight(1f)` → panes krymper/växer med bredden.
- Manifestet behåller activity vid rotation: `AndroidManifest.xml:29`
  `configChanges=...orientation|screenSize|screenLayout|smallestScreenSize|uiMode`.
  `deviceForm()` avgörs en gång (`MainActivity.kt:29`); TV låses till landskap (`MainActivity.kt:37`).

## 2. Fasta mått (dp) och risk
| Fil:rad | Element | Mått | Risk |
|---|---|---|---|
| LivePane.kt:1452,549 | gruppkolumn | 208 dp fast | långa gruppnamn → ellips efter ~18 tecken; vid 1,5–2× text ~9–12 |
| LivePane.kt:1439 | kanalkolumn i guide | 248 dp | kanalnamn 2 rader (1355) + grupp 1 rad (1372) |
| LivePane.kt:1440,1009 | kanalradshöjd | 56 dp fast | två textrader (14sp+10sp) klipps vid 1,5–2× text |
| LivePane.kt:1096 | guide-räler | 34 dp fast | 11 sp eyebrow klipps vid 2× text |
| GuidePane.kt:480 | guide-räler | 32 dp fast | samma |
| GuidePane.kt:782 | programdetalj-dialog | 620 dp bred, ingen verticalScroll | lång beskrivning + 2× text → innehåll utanför dialogen |
| GuidePane.kt:874 | detaljkolumn | 300 dp fast | brödtext i smal kolumn |
| CatalogPane.kt:769 | kategorigolumn | 260 dp | gruppnamn ellipsis (CategoryRow 993) |
| BrowseScreen.kt:238 | kategorigolumn (browse) | 236 dp | samma |
| BrowseScreen.kt:163 | sökfält | 320 dp | — |
| SearchPane.kt:209 | sökfält | 480 dp | — |
| SettingsPane.kt:438 | etikettkolumn | 200 dp | etikett + värde i rad |
| MovieDetailPane.kt:201 | posterkolumn | 232 dp | 2:3-poster |
| SeriesDetailScreen.kt:283,413 | poster/banner | 118×177, 176 dp | fast bildyta |
| TvSurfaces.kt:151 | InfoLine-etikett | 118 dp | lång etikett → radbrytning |
| CardSize (Tokens.kt) | poster 164 / wide 240 dp | fasta kortbredder | 1,035-fokusskala → ~8 px överlapp mot granne |

Total bredd är dp-baserad: 1280×720 @ density 1 = 1280 dp, 1920×1080 @ density 2 = 960 dp. Vid 960 dp
ger rail 226 + pane-padding 48 + grupp 208 + kanalkolumn 248 ≈ 730 dp, kvar ~230 dp guide-strip
(≈128 min vid 1,8 dp/min). Ingen horisontell overflow hittad i koden; det som kan klippas är höjder
och texter.

## 3. Textklippning
- De flesta `Text` har `maxLines` + `TextOverflow.Ellipsis` (79 träffar). Utan `overflow`
  (default Clip → hackad text): NavPill.kt:113,121; TvSurfaces.kt:230 (StatusBadge);
  LivePane.kt:880,897; CatalogPane.kt:530,659,1013; HomePane.kt:217,230; GuidePane.kt:640;
  SeriesDetailScreen.kt:433,549; GroupFavoriteStar.kt:83; SideNav.kt:292,337; PlayerScreen.kt:514.
- Kanalnamn 2 rader + ellipsis (LivePane.kt:1355); film/serietitel 2 rader + ellipsis
  (MediaCard.kt:199); gruppnamn 1 rad + ellipsis (CategoryRow 993) men smal kolumn.
- `CategoryRow` använder `heightIn(min = 44.dp)` (CatalogPane.kt:981) → växer med texten.
- `TvButton` `defaultMinSize(38/46 dp)` + padding (TvButton.kt:155) → växer, men `maxLines = 1` +
  ellipsis kan klippa långa knapptexter i smala kolumner vid 2×.

## 4. Fokusmarkering
- `FocusableTile` (kort/paneler): 2 dp `Pill` ring + 1,035 skala + 14 % accenttint
  (FocusableTile.kt:88–100) — stark.
- `CategoryRow` (grupprad): ingen ring; endast 16 % vit tint + 3×16 dp accentstapel + fetstil +
  1,01 skala (CatalogPane.kt:978–1010). Svagaste fokusmarkeringen i appen.
- `GroupFavoriteStar`: 2 dp `TextPrimary`-ring vid fokus, annars 0 dp (GroupFavoriteStar.kt:64–78).
- `StarButton`/kanalstjärna: ring 2 dp; kanalstjärnan är bara 28 dp (LivePane.kt:1330–1350).
- `TvButton`: 2 dp `Pill`-ring vid fokus (TvButton.kt:142).

## 5. Kontrast (WCAG, ur Tokens.kt)
| Par | Ratio |
|---|---|
| TextPrimary/Background | 18,45:1 |
| TextSecondary/Background | 11,52:1 |
| TextMuted/Background | 5,99:1 (AA ✔, AAA ✘) |
| TextMuted/SurfaceDark | 5,59:1 |
| Accent/Background | 11,34:1 |
| Accent/SurfaceRaised | 9,29:1 |
| OnPill/Pill | 18,94:1 |
| OnPill på Accent (primärknapp) | 11,54:1 (vit text vore 1,63:1 – medvetet undviket, TvButton.kt:118) |
| Rating / Danger / Success mot Background | 12,6 / 8,7 / 12,8:1 |
| PanelEdge (hårlinje) | 1,29:1 (dekorativ) |

Färg-only: favoritstjärnan byter både glyf (★/☆) och färg; aktiv kanal har accentfärg + fetstil +
35 % accentram; "PÅGÅR"-badge har text + färg. Fokus på grupprad är i praktiken nästan bara en svag
tint (§4) — enda stället där tillstånd nästan enbart är färg/ljushet.

## 6. Kända punkter (12.8.1/12.9)
- "Save group"-pillen under vald rad: `Down` från vald rads stjärna går till pillen
  (GroupSavePill.kt + pillplaceringen i LiveGroupColumn). Känt, accepterat.
- Textfälten (`TvTextField` BasicTextField) konsumerar upp/ner (TvTextField.kt:180) → DPAD fastnar i
  filterfältet. Känt, accepterat.
- Guide-dialogen saknar scroll (GuidePane.kt:782) — risk vid 2× text.

## 7. Kräver emulatorverifiering
- Faktisk density på AVD tv 1080p/720p (styr antalet dp).
- 56 dp-kanalrad och 34/32 dp-räler vid 1,5×/2× font scale.
- Guide-dialogens höjd vid 2× text.
- Fokusringens synlighet på 720p (2 dp ≈ 2 px vid density 1).
- TalkBack-läsordning (kräver skärmläsare).
