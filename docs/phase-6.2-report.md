# Fas 6.2 – D-pad-fokus i spelaren

## Sammanfattning

Spelarens kontrollrad renderades korrekt men den färdiga APK:n hade ingen fokuserad nod, så
fjärrkontrollen kunde inte öppna spelarens menyer. Felet är rättat: fokus ligger nu alltid på en
synlig nod i spelaren (kontrollraden när den syns, stängknappen när overlayn är gömd), D-pad
navigerar hela raden, Spår-menyn tar emot fokus, undertexter och bildformat går att välja, och
menyn går att stänga utan att fokus tappas.

Rättat i fyra filer, verifierat i den färdiga debug-APK:n på TV-emulatorn med dokumenterad fokusnod
per steg (avsnittet *Verifiering i den färdiga APK:n*).

## Vad som skilde mellanbygget från den slutliga implementationen

Mellanbygget hade `.focusable()` på spelarens rot-Box. Det gjorde att **Compose-trädet hade en
fokusnod över huvud taget**: tangenttryck nådde Compose och overlayn kunde visas. Den slutliga
implementationen tog bort rotlagret (det svalde navigeringen – rotnoden låg ovanför barnen och
fångade D-pad-eventen) utan att ersätta det med något som faktiskt kunde ta emot fokus. Kvar blev
en spelare där `FocusRequester.requestFocus()` rapporterade framgång men ingen nod blev fokuserad,
och därför nådde heller inga fjärrtangenter fram.

Det var alltså inte en vanlig regress i fokuskedjan: **ingen nod i spelarens overlay kunde bli
fokuserad alls**. Mätningen som visade det:

```
FocusQA : close button focused=false
FocusQA : windowFocused=true controls=true
FocusQA : closeFocus.requestFocus -> Success(kotlin.Unit)   ← rapporterar framgång
FocusQA : closeFocus.requestFocusWhenReady -> true
uiautomator: fokus: None                                    ← men ingen nod har fokus
```

## Rotorsaker

1. **`Modifier.clickable` gav ingen fokusnod som `FocusRequester` kunde träffa.** I spelarens
   overlay var stängknappen och radens knappar byggda med enbart `clickable`. `clickable` är bara
   fokuserbart i icke-touch-läge, så i den miljö där verifieringen gjordes fanns det ingen fokusnod
   att begära fokus på – begäran "lyckades" utan att något hände. Samma sak gällde radens knappar
   (`TvButton`). En explicit `.focusable()` intill `clickable` gav en riktig fokusnod.
   Beviset: med `.focusable()` på stängknappen loggade `onFocusChanged` `focused=true` och
   `uiautomator` visade rektangeln `(1772, 28, 1884, 140)`.
2. **Utan fokuserad nod nådde inga tangenter Compose.** När rot-Boxen gjordes fokuserbar kom
   `key Key code: 85899345920` in i `onPreviewKeyEvent`; utan en fokuserad nod kom ingenting alls.
   Det förklarar varför spelaren "svalde" fjärren: fokus fanns inte, alltså fanns ingen mottagare.
3. **Spelarytan kunde ta fokus från Compose.** `PlayerView` i `AndroidView`-interop tog
   tangentfokus i vissa lägen, och ett geometriskt DOWN från stängknappen landade på interop-vyn i
   stället för på kontrollraden – då tappade Compose fokus igen. `PlayerView` är nu
   `isFocusable=false`, `isFocusableInTouchMode=false` och `FOCUS_BLOCK_DESCENDANTS`.
4. **Stängknappen och raden konkurrerade om fokus.** Stängknappen låg kvar i fokus-trädet även när
   raden syntes, så RIGHT från radens sista knapp hoppade upp till stängknappen. Nu är stängknappen
   ofokuserbar medan raden syns (`focusProperties { canFocus = !controlsVisible || failure != null }`)
   och DOWN/visning av raden begär fokus till play/pause. Bara ett fokusområde är aktivt i taget.
5. **Fokusbegäran kunde köras innan målnoden fanns.** Overlayns innehåll komponerades först när
   toningen börjat (`alpha > 0.01`), och Spår-panelen begärde fokus från föräldern i samma bildruta
   som den komponerades. Overlayn komponeras nu så snart den är synlig, panelen begär fokus själv i
   `LaunchedEffect(Unit)`, och radens fokus begärs i en effekt som väntar in den bildruta som
   komponerar raden – inte i tangenthanteringen.
6. **OK på stängknappen i touch-läge.** `clickable` tar inte Enter/DPAD_CENTER när enheten är i
   touch-läge. Stängknappen hanterar därför OK/Enter explicit i `onPreviewKeyEvent` (och konsumerar
   eventet, så klicket inte kan köras två gånger).

## Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt` | Stängknappen får en riktig fokusnod (`.focusRequester(...).clickable(...).focusable()`), OK/Enter hanteras explicit, `focusProperties { canFocus = !controlsVisible }` så bara ett fokusområde är aktivt, fokus begärs till play/pause när raden blir synlig och tillbaka till stängknappen när overlayn göms, `OverlayAlpha` komponerar innehållet så snart det är synligt, `playFocus`-begäran flyttad från tangenthantering till effekt. |
| `app/src/main/java/com/northstream/tv/ui/player/Media3PlayerScreen.kt` | `PlayerView` kan inte längre ta fokus: `isFocusable = false`, `isFocusableInTouchMode = false`, `descendantFocusability = FOCUS_BLOCK_DESCENDANTS`. |
| `app/src/main/java/com/northstream/tv/ui/components/TvButton.kt` | `.focusable(interactionSource = interactionSource)` efter `clickable`, så varje TV-knapp har en fokusnod som `FocusRequester` kan nå och som fortfarande skickar fokus till fokusringen. |
| `app/src/main/java/com/northstream/tv/ui/player/PlayerMenus.kt` | Spår-panelen begär fokus till sin egen stängknapp när den komponeras. |
| `app/src/test/java/com/northstream/tv/ui/PlayerScreenTest.kt` | Testet för stängknappen följer den nya fokusmodellen: fokus ligger på raden medan den syns och på stängknappen när overlayn tonats bort; klickvägen verifieras med `performClick()` eftersom Robolectric kör i touch-läge där `clickable` inte tar D-pad-tangenten (OK-vägen är verifierad på emulatorn, se nedan). |

Inga ändringar i Xtream-, M3U-, EPG- eller lagringslagren. Inga commits, inga pushar, ingen fas 7,
oförändrat versionsnummer (versionCode 5 / versionName 2.0.0) och oförändrad signeringskonfiguration.
De nio player-testtaggarna är intakta: `btn_play_pause`, `btn_seek_back`, `btn_seek_forward`,
`btn_channel_prev`, `btn_channel_next`, `btn_player_tracks`, `btn_close_player`,
`btn_close_player_settings`, `player_settings_panel`.

## Verifiering i den färdiga APK:n

Debug-APK byggd med `assembleDebug` och installerad på TV-emulatorn (`emulator-5556`, 1920×1080).
Fokusnoden lästes med `uiautomator dump` (`focused="true"`) efter varje steg. Skärmdumpar ligger i
`docs/screenshots/phase-6.2/`.

| Steg | Åtgärd | Fokusnod | Skärmdump |
| --- | --- | --- | --- |
| 1 | Spelaren öppnad, DOWN | Pausa `(76, 898, 252, 998)` – vit fokusring | `01-player-controls.png` |
| 2 | 1 RIGHT | −10 s `(268, 898, 435, 998)` | – |
| 3 | 5 RIGHT | Spår `(1047, 900, 1195, 996)` | `01-player-controls.png` |
| 4 | OK | Spår-menyn öppnas, fokus på Klar `(1744, 315, 1840, 411)` | `02-player-spar-panel.png` |
| 5 | DOWN | Ljudspårsraden (fokusringen flyttar in i panelen) | – |
| 6 | DOWN | Nästa rad – Bildformat "Beskär" (den här strömmen saknar undertextrader) | `03-player-panel-format.png` |
| 7 | BACK | Menyn stängd, fokus tillbaka på Spår | `04-player-panel-closed.png` |
| 8 | 6 s utan tangenttryck | Overlayn gömd, fokus på stängknappen `(1772, 28, 1884, 140)` | `05-player-overlay-hidden.png` |
| 9 | OK | Spelaren stängs, fokus tillbaka i kanallistan på Tillbaka `(59, 48, 275, 148)` | `06-player-closed.png` |
| 10 | Apple BipBop (ström med undertexter): DOWN, 5 RIGHT, OK, 2 DOWN | Fokus på undertextraden "Av" `(1086, 467, 1858, 567)` | `07-player-subtitle-focus.png` |

Därutöver verifierat i samma APK: ingen `FocusRequester is not initialized` och ingen krasch i
logcat under hela sekvensen, och Spår-panelen visar ljudspår, undertextrader (Av, CEA-608,
X-MEDIA3-CUES) och bildformat (Anpassa, Fyll, Beskär) med synlig fokusmarkering.

## Regression

```
~/gradle-lowmem.sh testDebugUnitTest assembleDebug
BUILD SUCCESSFUL
46 testklasser / 351 tester / 0 fel / 0 skipped
```

- APK: `app/build/outputs/apk/debug/app-debug.apk`, 16 560 309 B.
- Signatur oförändrad: `CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE`,
  SHA-256 `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944`.
- HEAD `2914281` ("Hide the phone player overlay until the viewer taps"), inga nya commits.

## Begränsningar

- Ingen fysisk Android TV-box finns tillgänglig; allt är verifierat på TV-emulatorn
  (`emulator-5556`) med `input keyevent`-events, vilket är samma väg som fjärrkontrollen använder.
- Emulatorn startar i touch-läge när skärmen trycks, och `Modifier.clickable` tar då inte D-pad.
  Det var själva upptäckten ovan; efter rättelsen fungerar fokus och OK även i det läget. I
  Robolectric (som alltid kör i touch-läge) verifieras därför klickvägen med `performClick()` i
  stället för tangent, medan OK-vägen är verifierad på emulatorn (steg 9).
- `uiautomator dump` kan returnera en tom eller släpande trädbild medan videon ritar om; därför
  togs skärmdumparna direkt efter tangenttrycket och fokusdumparna med en kort väntan.
