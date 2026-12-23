# Static analysis: font_scale 1.5×/2× and display-size risks (NorthStream TV 2.2.3)

Method: code inspection only (no device run). All file paths under
`app/src/main/java/com/northstream/tv/`.

## Headline

* The whole type scale is in **sp** (`ui/theme/Type.kt`), and no `LocalDensity`/`Density()` override
  exists anywhere (`grep fontScale` → only `LocalDensity.current` for px math in
  LivePane/GuidePane/PlayerSeekRail/PlayerScreen). User text scaling **is honoured everywhere**;
  nothing bypasses it.
* The breakage is therefore not "text does not scale" but **fixed-height containers built for one
  text size**: TV EPG/live rows, the TV rail item, the phone bottom bar. At 2× they clip.
* Several "grow" components are already safe: `TvButton` (`defaultMinSize(minHeight=…)` + padding,
  `maxLines=1` + ellipsis), `NavPill` (`minHeight=44.dp`, `maxLines=2`), `MobileChannelRow`
  (`heightIn(min=72.dp)`), `MobileTextAction` (`heightIn(min=40.dp)`), dialogs/panels that scroll.

## Findings

| # | file:line | element | what is fixed | failure at 1.5× / 2× | severity |
|---|---|---|---|---|---|
| 1 | `ui/library/LivePane.kt:1440` (`LIVE_ROW_HEIGHT = 56.dp`), used `:1020`, `:1162` | Live channel row (name `Type.cardTitle` 14 sp ×2 lines + `Type.caption` 12 sp programme line + star) | Row height 56 dp | 1.5×: 21 sp title + 18 sp caption ≈ 60 dp → bottom line clipped. 2×: ≈ 80 dp → programme text cut, star squeezed | **high** |
| 2 | `ui/library/LivePane.kt:1096` (`Row(...).height(34.dp)`) with `Type.eyebrow` (11 sp, letterSpacing 1.6 sp) | Live EPG ruler (date/time + half-hour labels) | 34 dp strip, no padding | 2×: 22 sp ≈ 26–28 dp line → labels clip top/bottom; hour marks unreadable | **high** |
| 3 | `ui/library/GuidePane.kt:1065` (`ROW_HEIGHT = 68.dp`), used `:524` | Guide row (channel label + programme titles, `maxLines = 1/2`) | 68 dp row | 1.5×: 2×21 sp ≈ 54 dp + padding = borderline; 2×: ≈ 76 dp+ → programme title clipped, channel name cut | **high** |
| 4 | `ui/library/GuidePane.kt:480` (`Row(...).height(32.dp)`) | Guide time ruler (`Type.numeric` 12 sp / `eyebrow`) | 32 dp strip | 2×: 24 sp ≈ 30 dp + letterSpacing → clipped | **medium** |
| 5 | `ui/mobile/MobileLibraryScreen.kt:855-858` (`Row(...).height(60.dp)`) | Phone bottom nav: 2 dp indicator + 4 dp spacer + 22 dp icon + `10.sp` label | 60 dp bar, `fillMaxHeight` per tab | 1× already ≈60 dp; 1.5× label 15 sp ≈ 20 dp → ≈64 dp; 2× label 20 sp ≈ 26 dp → ≈70 dp → label clipped / touches icon | **high** |
| 6 | `ui/library/SideNav.kt:205` (`RAIL_ROW_HEIGHT = 46.dp`), used `:246`; labels `maxLines=1` `:282/292/337/346` | TV rail item (21 dp icon + `Type.button` 14 sp) | 46 dp row, 1 line | 1.5×: 21 sp ≈ 27 dp + padding → tight; 2×: 28 sp ≈ 36 dp + padding > 46 dp → clipped label | **medium** |
| 7 | `ui/sources/XtreamLoginDialog.kt:155-177` | Add/edit-profile dialog: header + intro outside the scrolling body; only the field column scrolls | Dialog height; body `weight(1f).verticalScroll` | 2×: header + intro + inline field errors squeeze the scroll area; the action row below can be pushed off, fields become a 1-line scroller. Poorly usable on 720p TV at 2× | **medium** |
| 8 | `ui/player/PlayerMenus.kt:83-88` (`widthIn(min=300.dp, max=400.dp)`), `:96-99` (`heightIn(max=420.dp).verticalScroll`) | Player audio/subtitle panel; track labels are one joined string (`language · label · codec · channels · flags`) | Panel width 300–400 dp; no `maxLines` on `TrackRow`/`Hint` | 2×: 300 dp panel + 5 joined parts → multi-line rows, panel covers most of 720p; scroll prevents loss but reading order suffers | **low-medium** |
| 9 | `ui/player/PlayerTimeline.kt:60-76` | Phone timeline labels: elapsed left / total right, `SpaceBetween`, `Type.numeric` 12 sp, no `maxLines` | Rail 40 dp / thumb 16 dp (text-free) | 2×: two 24 sp clocks ≈ 2 × ~100 dp → fits ≥320 dp; only >99 h collides. Safe in practice | **low** (safe) |
| 10 | `ui/player/PlayerSeekRail.kt:259-261` (`RAIL_HEIGHT = 28.dp`, thumb 14 dp) | TV seek rail | No text inside | Text scaling has no effect; the readout is a separate single `Text` in `PlayerScreen.kt:995-1003` | **low** (safe) |
| 11 | `ui/player/PlayerScreen.kt:1074` (`size(52.dp)`), `:1103` icon 24 dp, glyph fallback | Phone round buttons (X, audio, pause/play) | 52 dp circle; glyph drawn as `Text` | 2×: glyph outgrows the circle → clipped glyph (button still works) | **low-medium** |
| 12 | `ui/library/SeriesDetailScreen.kt:501` (`.height(38.dp)`) | Small text-bearing chip/row in series detail | 38 dp | 2×: 28 sp ≈ 36 dp + padding → clipped | **medium** (element identity needs device confirmation) |
| 13 | `ui/library/LivePane.kt:1317` (`.height(30.dp)`), `ui/library/GuidePane.kt:704/743` (`.size(30.dp)`) | Numeric counters/badges | 30 dp | 2×: 24 sp ≈ 30 dp → clipped digits | **low** |
| 14 | `ui/mobile/MobileSeriesDetailScreen.kt:242` (`width(118.dp).height(177.dp)`) | Cover placeholder with `Type.title` initial | 118 × 177 dp | 2×: 60 sp letter still fits | **low** (safe) |
| 15 | `maxLines = 1` sites (~30 TV, ~15 mobile), e.g. `SideNav.kt:282`, `LivePane.kt:1332/1338`, `CatalogPane.kt:392/507/530`, `MobileCatalogScreen.kt:387`, `MobileComponents.kt:113` | Channel/group/film/series titles and subtitles | 1 line + ellipsis | No clipping, but **information loss grows with font size** ("Svensk TV 12" → "Svensk…" at 2×) | **low** |
| 16 | `ui/theme/Type.kt` | Whole type scale | sp only; `lineHeight` in sp; no clamp | Correct behaviour; a 2× user gets a 2× UI, which is exactly why rows 1–6 break | info |
| 17 | `ui/components/TvButton.kt:150-165` | All TV buttons | `minHeight 38/46 dp` + padding, `maxLines=1` + ellipsis | Grows with text; no clipping | **low** (safe) |
| 18 | `ui/components/NavPill.kt:92-105` | Rail pills incl. `GroupSavePill` ("Spara grupp") | `minHeight 44 dp`, `maxLines=2` | Grows; tall at 2× but not clipped | **low** (safe) |

## Cross-cutting notes

* **No text inside Canvas** (`drawText`/`nativeCanvas`/`TextMeasurer` → zero hits), so no text
  escapes scaling.
* `NavPill(labelSize: Int = 14)` / `GroupSavePill(labelSize = 13)` pass an **sp number**, so they do
  scale; they are the only font sizes given as `Int` instead of a `Type` style (inconsistent).
* `Type.eyebrow` (11 sp + 1.6 sp letterSpacing) sits inside the tightest fixed strips (both rulers,
  live header) → worst offender at 2×.
* `PlayerMenus` track labels join up to 5 parts; at 2× inside a 300 dp panel this is the longest
  single string in the app.

## Suggested fixes (later phase, not now)

1. Fixed heights → `heightIn(min = …)` keeping today's value as the minimum: `LIVE_ROW_HEIGHT`,
   GuidePane `ROW_HEIGHT`, both rulers (34/32 dp), `RAIL_ROW_HEIGHT`, mobile nav bar `60.dp`.
2. If `heightIn` alone still clips the two text lines in Live/Guide rows, derive the row height from
   `LocalDensity.current.fontScale`.
3. Mobile bottom bar: icon-only fallback at ≥1.5× (label hidden, `contentDescription` kept).
4. `PlayerCircleButton`: cap glyph size inside the 52 dp box (`maxLines = 1`, autosize/scale).
5. `SeriesDetailScreen.kt:501`: `height(38.dp)` → `heightIn(min = 38.dp)`.
6. Profile dialog: put the action row inside the scrollable column (or bound the body height) so the
   buttons remain reachable at 2×.
7. Add a Compose test rendering each screen at `fontScale = 2f`
   (`CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f))`) asserting no
   clipped text — no test in the repo references `fontScale` today.

## Not verified here

Everything above is static. No device/Robolectric rendering was done in this pass; the real pixel
outcome at 1.5×/2× (especially #1–#5) still needs emulator screenshots with
`adb shell settings put system font_scale 1.5|2.0`.
