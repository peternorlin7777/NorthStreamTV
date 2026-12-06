# Fas 7.1 – Fjärrkontroll och fokusarkitektur

Kartläggningen i fas 7 pekade ut sju fokusproblem (V1–V7). Den här fasen åtgärdar dem
utan att röra spelarens fokusarkitektur från 6.2, designen från fas 6, signeringen eller
versionsnumren.

## Ändrade filer

| Fil | Ändring |
|---|---|
| `ui/library/SideNav.kt` | Railen tar bara fokus när arbetsytan öppnas (`requestFocusOnEnter`), inte när den komponeras om efter en stängd detaljvy. |
| `ui/library/LibraryScreen.kt` | `railFocusOnEnter` styr railen; `detailFocusKey` minns vilken nyckel som öppnade detaljvyn (katalogpost eller sökträff) och används vid `closeDetail`. |
| `ui/library/HomePane.kt` | Tar emot `focusRestore`, minns senast fokuserade kort och scrollar/återställer fokus med retry tills kortet rapporterar fokus. |
| `ui/library/SearchPane.kt` | Återställer den träff som öppnades i stället för att alltid fokusera sökfältet; väntar in att resultatlistan byggs upp igen. |
| `ui/library/GuidePane.kt` | Radknapparna (`guide_fav_*`, `guide_play_*`) fick fokusring; programkortet får initialfokus på "Spela kanal" och lämnar tillbaka fokus till blocket när det stängs. |
| `ui/library/SettingsPane.kt` | Dialogen för borttagning av profil begär fokus på "Avbryt" när den öppnas. |
| `ui/components/MediaCard.kt` | Favoritstjärnan är inte längre ett D-pad-stopp (`canFocus = false`) men fortfarande klickbar. |
| `ui/library/LivePane.kt` | Samma sak för kanalradens favoritknappar. |
| `ui/components/TvTextField.kt` | Textfält utan angivna grannar släpper UP/DOWN till fokussystemet, och LEFT/RIGHT när markören står vid textens kant – fältet kan inte längre fånga fjärrkontrollen. |

## Åtgärder

- **V1** – Railen begär inte längre fokus när en detaljvy stängs; panelen äger återställningen.
- **V2** – Guide-blockens favorit-/spelknappar är nåbara (LEFT från blocket) och ritar en vit ring med accentfyllning när de har fokus.
- **V3** – Guidekortet fokuserar "Spela kanal" vid öppning; radera-profil-dialogen fokuserar "Avbryt". BACK stänger och fokus går tillbaka till det som öppnade dialogen (verifierat för radera-profil).
- **V4** – Klickbara komponenter kontrollerades mot emulatorn: `FocusableTile`/`MediaCard`/`NavPill`/`RailRow` får fokus genom `clickable` (verifierat på rail, katalogkort och guideblock), så ingen extra `.focusable()` lades till och inga dubbla fokusmål skapades. `TvButton` behåller `.focusable(interactionSource)` av skälet som dokumenteras i filen.
- **V5** – Favoritstjärnor inuti kort och kanalrader togs ur D-pad-ordningen: de kunde bara nås av misstag och visade då ingen fokusering. Favoriter med fjärren görs i detaljvyn och i guidekortet.
- **V6** – Sök återställer den träff som öppnades (nycklarna `search_movie_*`/`search_series_*` minns i `LibraryScreen`), inte sökfältet.
- **V7** – Hem återställer både senaste rad och exakt kort efter spelaren eller en serie­detalj.

## Verifiering i emulatorn (1920×1080, D-pad via `input keyevent` + `uiautomator dump`)

| Steg | Före | Efter | Resultat |
|---|---|---|---|
| Inträde i arbetsytan | – | railrad `(6,532)-(447,632)` | railen får fokus ✓ |
| Seriedetalj → BACK | kort `(770,482)-(1110,1033)` | samma ruta | exakt återställd ✓ |
| Hem → kort → spelare → BACK | kort `(214,458)-(562,1047)` | samma ruta | exakt återställd ✓ |
| Sök → träff → detalj → BACK | träff `(183,404)-(1901,522)` | samma ruta | exakt återställd ✓ |
| Guideblock → kort | – | "Spela kanal" `(562,582)-(811,682)` | initialfokus ✓ |
| Guidekort → RIGHT/LEFT | Spela kanal | Favorit `(824,582)-(1042,682)` och tillbaka | navigering ✓ |
| Guideblock → LEFT ×3 | block | 30 dp-knapp `(518,442)-(614,538)` | nåbar + ring ✓ |
| Inställningar → Ta bort profil | knapp `(538,337)-(803,437)` | dialog "Avbryt" `(564,593)-(744,693)` | initialfokus ✓ |
| Radera-dialog → BACK | – | knappen `(538,337)-(803,437)` | återställt ✓ |
| Katalogfält → DOWN | "Filtrera grupper…" | chip `(209,468)-(735,564)` | fältet släpper fokus ✓ |
| Live-rad → RIGHT | rad | rad (inget stjärnstopp) | inget dolt fokusmål ✓ |

Skärmdumpar: `docs/screenshots/phase-7.1/`.

## Kvarvarande / ej verifierat

- Guidekortets fokus **efter** stängning kunde inte mätas: `uiautomator` rapporterar inget
  fokuserat nod för guideblocken (inte heller före dialogen). En explicit återställning är
  inbyggd (`restoreToken`), men beteendet är inte bekräftat på enheten.
- Själva borttagningen av profilen kördes aldrig (bara navigeringen i dialogen).
- Railens vandring upp/ner verifierades (Favoriter → Guide → Sök → Inställningar), men inte
  varje sektion i ett svep.
- Telefonens skal rördes inte; surfplatta och MediaSession hör till 7.2/7.3.

## Regression

- `~/gradle-lowmem.sh testDebugUnitTest assembleDebug` → BUILD SUCCESSFUL,
  46 testklasser / 351 tester / 0 fel / 0 skipped.
- APK 16 577 347 B, signatur `CN=NorthStream TV Debug`, SHA-256 `457ea253…e03d944`,
  versionCode 5 / versionName 2.0.0 – oförändrade.
- Spelarens filer (`PlayerScreen.kt`, `PlayerMenus.kt`, `Media3PlayerScreen.kt`,
  `PlayerFullscreen.kt`) är orörda; de nio ursprungliga testtaggarna finns kvar
  (`btn_close_player`, `btn_play_pause`, `btn_seek_back`, `btn_seek_forward`,
  `btn_channel_prev`, `btn_channel_next`, `btn_player_tracks`, `btn_playback_back`,
  `btn_close_player_settings`).
- Inga ändringar i Gradle-filer, manifest eller resurser; inga commits eller pushar.

## Kompletterande verifiering (efter godkännandet)

### Guidekortets fokusåtergång

`uiautomator` rapporterar inget fokuserat nod för guideblocken (varken före eller efter en
dialog), så fokus mättes funktionellt i stället: om OK efter BACK öppnar **samma** programkort
låg fokus kvar på blocket, och om pilen därifrån går till grannblocket låg fokus på rätt plats i
rutnätet.

| Steg | Resultat |
|---|---|
| Block "NORDSK 1 · 10:30–12:00" → OK | kort öppnas, fokus på "Spela kanal" |
| BACK → OK | **samma** program (NORDSK 1 · 10:30–12:00) öppnas igen → fokus tillbaka på blocket |
| BACK → RIGHT → OK | grannblocket (NORDSK 1 · 12:00–14:00 · PÅGÅR NU) öppnas → fokus ligger i rutnätet, inte på railen |

Ingen ändring av fokusarkitekturen behövdes; den explicita återställningen (`restoreToken`)
fungerar.

### Profilborttagning (testprofil "TEST")

| Steg | Resultat |
|---|---|
| Två profiler: "Xtream · qa" + "TEST" | "Sparade profiler: 2" |
| TEST → Inställningar → "Ta bort profil" → OK | dialog: "”TEST” och dess sparade uppgifter tas bort…", fokus på **Avbryt** |
| RIGHT → "Ta bort" → OK | tillbaka till Källor |
| Listan direkt efter | "Sparade profiler: **1**", bara "Xtream · qa" kvar (inget omstart behövdes) |
| Fokus efter | `(87,462)-(449,562)` = "Lägg till M3U/M3U8" – skärmens ordinarie startfokus |
| Lagring | `northstream_sources.xml` innehåller bara qa-profilen; `northstream_favorites.xml` och `northstream_playback.xml` har oförändrad storlek och tidsstämpel |
| qa-profilen efteråt | öppnas och laddar katalog och rail som förut |

**Bugg som verifieringen avslöjade:** borttagningen tog bort profilen ur lagringen men
`NorthStreamApp.onProfileDeleted` uppdaterade aldrig `sources`-listan, så kortet låg kvar på
skärmen till nästa appstart. Fixat i `ui/NorthStreamApp.kt` (samma rad fanns i
`ui/mobile/NorthStreamMobileApp.kt` och rättades där också).
