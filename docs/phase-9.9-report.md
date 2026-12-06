# Fas 9.9 – bekräftelsedialog vid borttagning av profil

`Ta bort` på startskärmen raderar inte längre profilen direkt. En bekräftelsedialog visar vilken
profil det gäller, vad som försvinner och frågar innan något händer. Ingen commit eller push är gjord.

## Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/sources/SourcesScreen.kt` | `deleteTarget`-tillstånd, `requestDelete`/`cancelDelete`/`confirmDelete`, skydd mot försvunnen profil, ny `ConfirmDeleteDialog`; radens `Ta bort` anropar `requestDelete` i stället för borttagningen. |
| `app/src/main/res/values/strings.xml` | `sources_delete_title`, `sources_delete_body`. |
| `app/src/main/res/values-sv/strings.xml` | Samma två på svenska. |
| `app/src/test/java/com/northstream/tv/ui/SourcesDeleteConfirmTest.kt` | **Ny.** 12 beteendetester för dialogen, dataeffekterna och fokus. |
| `app/src/test/java/com/northstream/tv/ui/SourcesDpadFocusChainTest.kt` | De två borttagningstesterna går nu via dialogen (9.7-kedjan i övrigt oförändrad). |
| `app/src/test/java/com/northstream/tv/ui/SourcesOneColumnInteractionTest.kt` | Touch-testet för borttagning bekräftar i dialogen. |

Oförändrat: profilmodellen, lagringsformatet, hur favoriter/tittarhistorik/cache rensas efter en
bekräftad borttagning (`NorthStreamApp.kt:80-88` orörd), 9.7:s fokuskedja, layouterna och
skrollarkitekturen.

## Hur det fungerar

- **Radens `Ta bort`** sätter `deleteTarget` – ingen borttagning körs.
- **Dialogen** visar `Ta bort profilen?`, profilen vid namn och raden
  "”<namn>” tas bort från enheten tillsammans med favoriter, tittarhistorik och cachade kataloger
  för profilen." samt `Avbryt` (fokus vid öppning) och `Ta bort`.
- **Avbryt** stänger och fokuserar samma rads `Ta bort` igen (`rowDeleteFocus[index]`).
- **BACK** går genom `Dialog.onDismissRequest` → samma `cancelDelete()`.
- **Ta bort** läser och nollställer `deleteTarget` *innan* den befintliga callbacken anropas, så ett
  andra OK (eller ett dubblerat tangenttryck) inte kan köra borttagningen två gånger.
- **Profilen redan borta:** en `LaunchedEffect(sources)` stänger dialogen om målet inte längre finns,
  och `confirmDelete` kontrollerar att profilen finns kvar innan callbacken anropas. Ingen
  borttagning, inget fel.
- **Tom lista:** inga `Ta bort`-knappar finns, alltså kan dialogen inte öppnas.

## Enhetsverifiering (emulator, APK `e67fb059…`)

Telefon `emulator-5554` 720×1050 px @ 420 dpi (274×400 dp, enkolumn) och TV `emulator-5558`
1920×1080 px @ 320 dpi (960×540 dp, tvåkolumn). D-pad: 19 upp, 20 ner, 21 vänster, 22 höger,
23 OK, 4 BACK. Dumpar: `artifacts/qa/fas99/`.

| Steg | Telefon 274×400 | TV 960×540 |
| --- | --- | --- |
| DOWN ×2 → RIGHT → OK | dialogen öppnas: `Ta bort profilen?` + `”M3U-spellista” tas bort … favoriter, tittarhistorik och cachade kataloger`; fokus på `Avbryt` (126,651–361,784) | dialogen öppnas med samma text; fokus på `Avbryt` (1396,572–1576,672) |
| OK på `Avbryt` | dialogen stängs, fokus tillbaka på radens `Ta bort` (439,809–684,942) | – |
| BACK | dialogen stängs, fokus tillbaka på `Ta bort`; "Sparade profiler: 2" → profilen kvar | samma; "Sparade profiler: 1" → profilen kvar |
| RIGHT i dialogen | fokus flyttas till dialogens `Ta bort` (381,651–626,784) | fokus flyttas (22 från `Avbryt`) |
| OK på dialogens `Ta bort` | profilen raderas: "Sparade profiler: 1", ett kort kvar, exakt en nod fokuserad (radens `Ta bort`) | – (avbröts med BACK för att behålla TV:ns enda profil) |

Touch-vägen (klick på radens knapp, på `Avbryt` och på `Ta bort`) verifieras i testerna.

## Tester

- **Nya `SourcesDeleteConfirmTest`: 12 tester, alla gröna.** De täcker: dialog visas och namnger
  profilen; Avbryt behåller profil + data; BACK behåller profil; bekräftelse tar bort och rensar
  favoriter/historik/cache exakt en gång; dubbelt OK raderar en gång; `Avbryt` har initialfokus och
  LEFT/RIGHT växlar; fokus återgår till samma `Ta bort` efter avbrott; fokus hamnar på en levande
  kontroll efter borttagning; tvåkolumnsläget (bekräfta + BACK); profil som försvinner medan
  dialogen är öppen stänger den utan att radera; tom lista har inget att bekräfta.
- **Uppdaterade:** `SourcesDpadFocusChainTest` (båda borttagningstesterna bekräftar nu i dialogen)
  och `SourcesOneColumnInteractionTest` (touch-borttagning bekräftar). Övriga 9.7-tester orörda.
- **Riktad körning:** 27 tester (nya + de två uppdaterade klasserna) gröna.
- **Hela sviten två gånger:**
  - körning 1 (build-cache): **85 klasser, 614 tester, 0 fel** – `BUILD SUCCESSFUL in 2m 54s`
  - körning 2 (`rm -rf` av resultaten + `--no-build-cache`): **85 klasser, 614 tester, 0 fel** –
    `> Task :app:testDebugUnitTest`, `26 actionable tasks: 1 executed, 25 up-to-date`, 2m 50s.
- 9.7:s DPAD-kedja och responsiva layouter: `SourcesDpadFocusChainTest` (14 tester),
  `SourcesResponsiveLayoutTest`, `SourcesWelcomeDpadTest`, `SourcesOneColumnInteractionTest` och
  `SourcesLayoutTest` är gröna i båda körningarna.

## APK

| | |
| --- | --- |
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | 18 145 303 byte |
| SHA-256 | `e67fb0590b3224a435cf1d372dd122efb04b89f8c2a82d75183d615d6d0e67e5` |
| versionCode / versionName | 5 / 2.0.0 |
| Signeringscertifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |

Installerad på båda emulatorerna; den utdragna APK:n från telefonen har samma SHA-256.
Storleken är 1,08 MB större än 9.8-bygget trots att bara två strängar och en dialog tillkommit:
båda APK:erna innehåller 966 filer och den okomprimerade summan skiljer bara 19 320 byte – skillnaden
sitter i hur bygget komprimerat/packat om, inte i nya filer eller beroenden.

## Git

- HEAD `2914281` (oförändrad), `git diff --cached` tomt, inga commits, inga pushar.
- Fasens ändringar ligger ocommittade ovanpå tidigare fasers ocommitterade arbete: 3 modifierade
  filer (SourcesScreen, två strings-filer) och den nya testklassen; de två uppdaterade testfilerna var
  redan otrackade sedan tidigare faser.
- Emulatorerna står kvar på 1080×2400 @ 420 dpi respektive 1920×1080 @ 320 dpi.

## Begränsningar

- Bekräftad borttagning på TV verifierades inte på enhet (TV:n har en profil; den avbröts med BACK
  för att inte lämna en tom lista). Samma väg är täckt av tvåkolumnstesterna.
- Att favoriter/tittarhistorik/cache rensas *efter* bekräftelse verifieras via callback-räkning i
  testet (samma wiring som `NorthStreamApp`); själva store-rensningen har egna tester sedan tidigare.
- APK-storlekens skillnad mot 9.8 är analyserad men inte åtgärdad (ingen ändring av bygget gjordes).
