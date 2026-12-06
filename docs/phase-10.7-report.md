# Fas 10.7 – fjärrkontroll: PageUp/PageDown och öppen spårpanel

Åtgärdar fynd 2 och 3 från [`docs/phase-10.6-inventory.md`](phase-10.6-inventory.md). Ingen commit,
ingen push, ingen staging; HEAD är fortfarande `2914281`.

## 1. Rotorsaker (verifierade före ändring)

| Fynd | Kodväg | Rotorsak |
| --- | --- | --- |
| 2 | `LivePane.kt:294-305` `.onPreviewKeyEvent` på panelens `Column` fångade `ChannelUp/PageUp` och `ChannelDown/PageDown` → `zap()`. Sökfältet ligger i samma `Column` (`:494`), och `TvTextField` konsumerar bara piltangenter (`TvTextField.kt:159-205`). | Kanaltangenterna hanterades i **preview**-fasen på en förälder som också innehåller ett textfält, så PageUp/PageDown nådde aldrig fältet. |
| 3 | `PlayerScreen.kt:302-319` zappade på kanaltangenter utan att titta på `settingsOpen`; kanalknapparna (`PlayerControls`, `:611-621`) anropade `onZap` direkt. Kontrast: pek-hanteraren `:295-301` kräver uttryckligen `!settingsOpen`. | Panelen behandlades som modal för pekning men inte för tangentbord/knappar — ingen gemensam spärr. |

Båda rotorsakerna gällde oförändrat; ingen kod hade ändrats sedan inventeringen.

## 2. Ändringar

### 2.1 `components/TvTextField.kt`

- Ny valfri parameter `onFocusChange: (Boolean) -> Unit = {}`, anropad från den `onFocusChanged` som
  redan styr ram och fokusring. Ingen beteendeändring för andra fält (default no-op).

### 2.2 `ui/library/LivePane.kt` (TV)

- Ny state `var searchFocused by remember { mutableStateOf(false) }` i `LivePane`.
- Kolumnen får `onSearchFocusChange = { searchFocused = it }`, som skickas vidare till sökfältets
  `TvTextField` via `onFocusChange`.
- Tangenthanteraren delas upp: `ChannelUp`/`ChannelDown` zappar som förut; `PageUp`/`PageDown`
  returnerar `false` (tangenten går vidare till fältet) när `searchFocused` är sant, annars zappar de
  som förut. Ingen global tangentändring: bara denna panes preview-hanterare rörs.

### 2.3 `ui/player/PlayerScreen.kt`

- `zapUnlessPanelOpen` (`((Int) -> Unit)?`) skapas av `currentZap` och gör ingenting när
  `settingsOpen` är sant; den används av `PlayerControls(onZap = …)` så **både** `Kanal −` och
  `Kanal +` blockeras. Knapparna ligger kvar (layouten hoppar inte när panelen öppnas).
- Tangenthanteraren får en `settingsOpen -> false`-gren före kanaltangenterna, så fjärrkontrollens
  `ChannelUp/PageUp/ChannelDown/PageDown` inte zappar under en öppen panel.
- Panelen stängs **inte** automatiskt; back/`Klar` stänger den och sedan fungerar tangenterna igen.
- Ingen ändring i spelarmotor, MediaSession, kanalbyte i skalet, profilhantering, nätverk, EPG eller
  lagring.

## 3. Tester

### Nya (8)

`LiveRemoteTest` (TV, Compose, +5):

| Test | Vad den bevisar |
| --- | --- |
| `PageUp does not change the channel while the search box is focused` | krav 1 |
| `PageDown does not change the channel while the search box is focused` | krav 2 |
| `page keys still change the channel when the channel list has the focus` | krav 3 (PageUp + PageDown) |
| `channel keys still change the channel while the search box is focused` | kanaltangenterna är inte textinmatning (avsiktligt bevarat) |
| `typing in the search box still filters the list` | tangenten försämrar inte textinmatning/sökning (krav: ingen försämring) |

`PlayerScreenTest` (+3):

| Test | Vad den bevisar |
| --- | --- |
| `remote channel keys are blocked while the track panel is open` | krav 4 (tangentvägen), panelen stannar kvar, och tangenterna fungerar igen efter stängning |
| `the on screen channel buttons are blocked while the track panel is open` | krav 4 (knappvägen) + krav 5 efter stängning |
| `the open panel does not block play pause` | krav 6 (play/pause opåverkat, ingen kanaländring) |

Alla går genom de riktiga händelsevägarna: fokus sätts med `requestFocus` på `live_search` respektive
på en kanalrad, tangenterna skickas med `performKeyInput` till de faktiska noderna, och knapparna
trycks med `performClick`.

### Befintliga tester

Ingen test ändrades, togs bort eller försvagades. `LiveRemoteTest` (7 befintliga) och
`PlayerScreenTest` (16 befintliga) körs oförändrade och gröna.

### Motprov

Med de två vakterna borttagna (PageUp/PageDown ovillkorliga i `LivePane`, `settingsOpen`-grenen och
`zapUnlessPanelOpen` borttagna i `PlayerScreen`) föll **exakt de fyra** nya test som låser felen:

```
LiveRemoteTest > PageUp does not change the channel while the search box is focused FAILED
LiveRemoteTest > PageDown does not change the channel while the search box is focused FAILED
PlayerScreenTest > the on screen channel buttons are blocked while the track panel is open FAILED
PlayerScreenTest > remote channel keys are blocked while the track panel is open FAILED
31 tests completed, 4 failed
```

Filerna återställdes och är byte-identiska med backupen.

### Hela sviten

`rm -rf app/build/test-results/testDebugUnitTest app/build/reports/tests` följt av
`testDebugUnitTest --no-build-cache`:

| | |
| --- | --- |
| Resultat | **664 tester, 90 klasser, 0 fel** (2m58s) |
| Före fasen | 656 tester, 90 klasser |
| Nya | 8 (5 + 3) |
| Instabila | inga i denna körning |

Logg: `artifacts/qa/fas107/full-suite-green.log`.

## 4. APK

| | |
| --- | --- |
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | 18 145 303 B |
| SHA-256 | `7894f93daf11f484dd190f000b5b585ffa0ed5161576f6ea27ad2eff98e84690` |
| versionCode / versionName | 5 / 2.0.0 (oförändrade) |
| Signeringscertifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |

Installerad och startad på `emulator-5554` (telefon) och `emulator-5558` (TV).

## 5. Emulatorverifiering

### 5.1 TV (`emulator-5558`, 1920×1080, TV-skal)

Underlag: en Xtream-profil mot en lokal QA-mock (14 kanaler) för Live-vyn, och en M3U-profil med
lokalt genererad WAV för spelaren (mockserverns HLS proxar internet, som den här maskinen inte når,
så Xtream-strömmarna faller på formatet innan panelen kan öppnas).

| Steg | Resultat |
| --- | --- |
| Live-vy, **sökfältet** fokuserat (pekat), `KEYCODE_PAGE_UP` | kvar i Live-vyn, ingen uppspelning startad — **blockerat** |
| Samma, `KEYCODE_PAGE_DOWN` | kvar i Live-vyn — **blockerat** |
| Spelaren (panelen stängd), `KEYCODE_PAGE_UP` | kanalbyte `NORDSK 1` → `NORDSK 2` (**fungerar fortfarande**) |
| Spelaren, panelen öppen, `KEYCODE_CHANNEL_UP` | `Lokal Tre` kvar, panelen kvar — **blockerat** |
| Spelaren, panelen öppen, `KEYCODE_CHANNEL_DOWN` | `Lokal Tre` kvar, panelen kvar — **blockerat** |
| Spelaren, panelen öppen, knappen `Kanal +` (pek) | `Lokal Tre` kvar, panelen kvar — **blockerat** |
| `Klar` (panelen stängd) + `KEYCODE_CHANNEL_UP` | `Lokal Tre` → `Lokal Två` — **fungerar igen** |

Varför knappen fungerar trots att panelen ligger ovanpå: panelen är högerställd och kontrollradens
kanalknappar ligger kvar under den vänstra delen, så peken träffar knappen — och den är avsiktligt
gjord till en no-op, inte borttagen.

**Begränsning:** jag lyckades inte flytta fokus från sökfältet med `DPAD_DOWN` på den här builden
(fokus stannade på fältet), så "PageUp zappar med listfokus" är på enhet verifierat via **spelaren**
(ovan) och i Live-listan via det automatiserade testet, inte genom att fokusera en kanalrad manuellt.

### 5.2 Mobil (`emulator-5554`, 1080×2400, mobilskal)

| Steg | Resultat |
| --- | --- |
| Öppna kanal `Lokal Ett`, spela upp | uppspelning går (00:14 → 01:37), kontrollrad, stäng-knapp, `Pausa`/`Spela` fungerar |
| `Spår` → panelen `Ljud, undertext och bild` | panelen öppnas (ljudspår `Spår 1 · PCM · Mono`, inga undertexter, bildformat) |
| Panelen öppen + `Kanal +` | `Lokal Ett` kvar, panelen kvar — **blockerat** |
| Panelen öppen + `Spela` | uppspelningen återupptas (`Pausa` visas), panelen kvar, kanalen oförändrad — **ingen sidoregression** |
| `Klar` + `Kanal +` | `Lokal Ett` → `Lokal Två` — **fungerar igen** |

Ingen regressionssignal i mobilens spelarbeteende: uppspelning, play/pause, stängning och
kanalbyte fungerar som förut; det enda som ändrats är att kanalbytet är blockerat medan panelen är
öppen (avsiktligt).

### 5.3 Vad som är automatiskt respektive enhetsverifierat

- **Automatiskt:** alla sex kraven i fasen (8 nya tester, 664/664 gröna, motprov 4/4).
- **Enhetsverifierat:** TV – sökfältets blockering av PageUp/PageDown, PageUp i spelaren, panelens
  blockering av både tangent och knapp, samt att tangenterna fungerar efter stängning. Mobil –
  panelens blockering av `Kanal +`, att play/pause är opåverkat och att `Kanal +` fungerar efter
  `Klar`.
- **Inte enhetsverifierat:** PageUp med fokus på en kanalrad i Live-vyn (se begränsningen ovan).

## 6. Git och signering

| | |
| --- | --- |
| HEAD | `2914281` (oförändrad, ingen commit) |
| Staging | tom (`git diff --cached` = 0 filer) |
| Ändrade produktionsfiler | `components/TvTextField.kt`, `ui/library/LivePane.kt`, `ui/player/PlayerScreen.kt` |
| Ändrade testfiler | `ui/PlayerScreenTest.kt` (+3), `ui/LiveRemoteTest.kt` (+5; filen är ny sedan tidigare oförändrad fas) |
| Nya QA-filer | `artifacts/qa/fas107/xtream_mock.py`, `artifacts/qa/fas107/wav_mock.py`, `artifacts/qa/fas107/full-suite-green.log` |
| Signeringsnyckel | oförändrad (samma SHA-256 som 10.5) |
| versionCode/versionName | oförändrade (5 / 2.0.0) |

## 7. Kvarstående begränsningar

1. **PageUp med listfokus i Live-vyn** kunde inte framkallas manuellt på TV-emulatorn (fokus gick
   inte att flytta ur sökfältet med `DPAD_DOWN` i den här builden). Täcks av det automatiserade
   testet och av att PageUp fungerar i spelaren. Att `DPAD_DOWN` inte lämnar sökfältet är ett
   *befintligt* beteende som inte rörs av denna fas och som bör inventeras separat om det upplevs som
   ett problem.
2. **Spelaren på enhet** kunde bara verifieras med en lokal WAV (mockserverns HLS når inte internet
   från den här maskinen). Panelens logik är plattformsoberoende och testad på båda skalen, men ingen
   riktig videoström spelades upp i denna fas.
3. QA-profilerna på emulatorerna skrevs via appens egen migrering av äldre plaintext-lösenord
   (`shared_prefs/northstream_sources.xml` via `run-as`); enhetsläget är därför ändrat jämfört med
   före fasen. Mockarna ligger kvar som skript i `artifacts/qa/fas107/` och kan startas om:
   `python3 artifacts/qa/fas107/xtream_mock.py` (port 8089 upptagen av en äldre mock) respektive
   `python3 artifacts/qa/fas107/wav_mock.py` (8091).
4. Ingen mätning av tangentlatens eller fokusbeteende i övrigt; inga andra skärmar rördes.
