# Fas 12.8b – Oberoende slutgranskning av tidslinjen (12.8)

**Omfattning:** read-only granskning av fas 12.8. Ingen produktionskod, test, version eller konfiguration
har ändrats; ingen APK, commit eller push. Endast denna fil är ny.

**Underlag:** den faktiska diffen (`git diff` mot `b9a39c0`), de nya filerna, `PlayerSeekRail`s
gestkod, temats mått (`Type`, `Space`), samt de inspelade testkörningarna från 12.8 (riktat 99/0,
hela sviten 109 klasser / 891 tester / 0 fel). Testerna har **inte** körts om – det fanns inget
konkret skäl, och inget i granskningen krävde en ny mätning.

---

## 1. Beslut

**Godkänd.** Inga blockerande problem i produktionskoden.

Fasens krav är uppfyllda i den faktiska koden: tidslinjen är en ny komponent som återanvänder
`PlayerSeekRail`, TV-vägen är orörd, alla sökningar går genom `PlaybackController.seekTo`, och
gestkonflikterna med 12.6c är lösta strukturellt (inte bara i tester). De nio anmärkningarna nedan är
icke-blockerande; **O1** och **O2** bör stängas i nästa fas eftersom de gäller vad som faktiskt är
bevisat, inte vad som är implementerat.

> **Uppföljning (fas 12.8c):** O1, O2, O4 och O5 är åtgärdade och O3 samt O6–O9 kvarstår som
> dokumenterade observationer. Vad som gjordes, och vad som fortfarande inte går att bevisa, står i
> avsnitt 9 och i `docs/phase-12.8c-report.md`.

---

## 2. Produktionskod

| # | Kontroll | Resultat | Bevis |
| --- | --- | --- | --- |
| 1 | `PlayerTimeline` finns och är placerad i transportraden | **OK** | `ui/player/PlayerTimeline.kt` (Column: etikettrad + rail); `PlayerScreen.kt:544–650`, `Column`/`Row` med `weight(1f)` till höger om knappen |
| 2 | Railen återanvänds, ingen duplicerad söklogik | **OK** | `PlayerTimeline` anropar `PlayerSeekRail(onSeekTo, onPreview, onSeekingChange, tag, height, thumbSize, description)`; all sökning går via `controller.seekTo` (`PlayerScreen.kt:619`), klämning i `PlaybackController` |
| 3 | Standardparametrarna bevarar TV | **OK** | `tag = "player_seek_rail"`, `height = RAIL_HEIGHT` (28 dp), `thumbSize = THUMB_SIZE` (14 dp), `description = null → stringResource(player_seek_rail)`, fokus/`onPreviewKeyEvent` orörda. Diffen rör bara `.height()`, `.testTag()`, tumbens `requiredSize` och beskrivningsuttrycket |
| 4 | Förfluten tid och total längd visas korrekt | **OK** | `formatClock(shownMs)` / `formatClock(durationMs)`, `SpaceBetween`, `Type.numeric`; `2:00:00` i test, timmar först över 60 min (`formatClock`, `PlayerScreen.kt:1173`) |
| 5 | Tiden uppdateras efter sökning och under uppspelning | **OK** | `timelineSeekMs` sätts direkt i `onSeekTo` (klämt mot `duration − 1 000`) och nollas efter 1,5 s av `LaunchedEffect`; annars `positionMs` från 1 s-pollningen |
| 6 | Drag söker en gång vid släpp | **OK** | `PlayerSeekRail.onDragEnd`: `onSeekingChange(false)`, `showPreview(null)`, `dragTarget?.let(onSeekTo)`, `dragTarget = null` |
| 7 | Avbruten dragning söker inte | **OK** | `onDragCancel` nollställer preview och `onSeekingChange(false)`, anropar aldrig `onSeekTo` |
| 8 | Tryck söker direkt | **OK** | `detectTapGestures { onSeekTo(targetAt(offset.x, size.width)) }` i egen `pointerInput`, bara när `accessible` |
| 9 | Gränser vid början/slutet | **OK** | `targetAt` klämmer `x/width` till `0f..1f`, därefter `PlaybackController.seekTo` till `0 … duration − SEEK_END_GUARD_MS`; testet ger exakt `0` och `7 199 000` |

Anmärkning på 5: `timelineSeekMs` släpps efter 1,5 s även om en långsam nätverkssökning ännu inte
slagit igenom; i värsta fall visas den gamla positionen en sekund (se O7).

---

## 3. Gestkonflikter

| # | Kontroll | Resultat | Bevis |
| --- | --- | --- | --- |
| 1 | Tidslinjens tryck/drag läcker inte till videoytans dubbeltryck | **OK** | Railens `detectTapGestures` konsumerar down, och draget konsumerar sina moves; ytans detektor kräver okonsumerad down. Dessutom ligger railen som träffbart barn ovanpå ytan. Test `a tap on the timeline is not a tap seek on the video` (1 sökning, ingen `seek_feedback`, overlayn kvar) |
| 2 | Interaktionen återställer 15-sekundersserien | **OK i kod, ej bevisat i test** | `seekTaps.reset()` + `seekFeedback = null` i `onSeekTo` (`PlayerScreen.kt:629`) och i `onSeekingChange(true)` (`:641`). Testet som påstås bevisa det gör det inte – se O1 |
| 3 | Drag ger inte fler sökningar än avsett | **OK** | En sökning i `onDragEnd`; drag-testen kräver exakt 1, klämningstestet exakt 2 för två gester |
| 4 | Overlayn hålls synlig under drag och döljs normalt efteråt | **OK** | `seeking` är nyckel i autohide-effekten (`LaunchedEffect(interactionToken, touchFirst, settingsOpen, seeking)` → `if (settingsOpen \|\| seeking) return`), sätts via `onSeekingChange`; `interactionToken++` vid sökning startar om timern |
| 5 | Paus/play söker inte | **OK** | Knappen är oförändrad `PlayerCircleButton` → `controller.togglePlay()`; den ligger i raden, inte i railen. Test `play and pause still work beside the timeline` (`[true, false, true]`, inga sökningar) |
| 6 | Panelen inaktiverar tidslinjen utan oavsiktliga sökningar | **OK** | `timelineEnabled = timelineAvailable && seekingAllowed`, och `seekingAllowed` kräver `!settingsOpen`; railen får `accessible = false` → båda `pointerInput`-blocken returnerar direkt, `canFocus = false`, `disabled()` i semantiken. Test `the track panel leaves the timeline visible but disabled` |

En ny, liten kant: railen är `focusable()` även på telefon och `onExit = {}` (`PlayerTimeline`). Med
ett kopplat tangentbord/fjärrkontroll på en telefon och fokus på railen konsumeras BACK av
`onPreviewKeyEvent` utan att göra något (se O5).

---

## 4. Synlighet och layout

### 4.1 Grindar

| Läge | Kod | Test |
| --- | --- | --- |
| VOD, känd längd, sökbar | `touchFirst && !request.isLive && durationMs > 0 && failure == null && controller.isSeekable` | `a film shows the elapsed and the total time`, `a tap on the timeline seeks there` |
| Live-TV | `!request.isLive` är false → ingen rad | `live television has no timeline` |
| Okänd längd | `durationMs > 0` är false → ingen rad | `an unknown duration has no timeline` |
| Icke-sökbart | `controller.isSeekable` = `ExoPlaybackEngine.isCurrentMediaItemSeekable` (`ExoPlaybackEngine.kt:550`), inte bara duration | `an unseekable film has no timeline` (även tryck i botten → ingen sökning) |
| Öppen panel | `timelineEnabled` false → syns men `disabled()` | `the track panel leaves the timeline visible but disabled` |
| Felstatus | `failure == null` → raden komponeras inte alls | **inget test** (O2) |
| Dolda kontroller | `OverlayAlpha(visible = controlsVisible)` tar bort noderna; ingen dold träffyta | `the timeline hides with the overlay and a drag keeps it up` |

`isSeekable` är alltså en riktig signal från Media3 (`setIsSeekable`/`isCurrentMediaItemSeekable`), inte
en omskrivning av duration – det var värt att kontrollera, eftersom `PlaybackEngine`s default annars
hade gjort grenen oåtkomlig.

### 4.2 Mått (räknade ur temats värden, inte antagna)

`Type.numeric` = 12 sp / lineHeight 16 sp → etikettraden 16 dp. Tidslinjen = 16 + 2 + 40 = **58 dp**,
alltså **16 … 74 dp** över underkanten med radens `padding(bottom = 16.dp)`.

| Element | Undre kant | Övre kant | Mot tidslinjen |
| --- | --- | --- | --- |
| Tidslinjen | 16 dp | 74 dp | – |
| Paus/play (52 dp, centrerad i 58 dp) | 19 dp | 71 dp | – |
| Buffringspillen (`TIMELINE_CLEARANCE` 84 dp, 32 dp hög) | 84 dp | 116 dp | **10 dp luft** |
| Statuspillen (96 dp, 32 dp hög) | 96 dp | 128 dp | **22 dp luft** |
| Spelfältet | 20 dp | – | till vänster |

* Ingen överlappning vid normal textstorlek. Pillerna ligger på motsatta sidor (`BottomEnd` /
  `BottomStart`), så de krockar bara om en notis är mycket bred (O3).
* `windowInsetsPadding(WindowInsets.displayCutout)` ligger **före** `padding(bottom = 16.dp)`, så
  insetten adderas och 16 dp gäller ovanför utskärningen – korrekt.
* Touchmål: railens träffyta är hela 40 dp-bandet (linjen 5 dp, tummen 16 dp), knappen 52 dp.
  Ingen osynlig yta när overlayn är borta (noderna tas bort, test 17).
* Vid systemets textförstoring växer etiketterna: 1,5× → rad 82 dp (2 dp luft), 2,0× → rad 90 dp
  (**6 dp in i buffringspillen**). Se O4.

**Robolectric-måttens begränsning:** geometritestet mäter i px medan Robolectrics typsnittsmetrik är
konstgjord (den förflutna etiketten rapporterades som 6×35 px). Det exakta påståendet
`timeline.bottom <= surface.bottom - 16.dp` är tillförlitligt; `timeline.top >= surface.bottom - 120.dp`
är en grov gräns och säger inget om etiketthöjden. Layouterna ovan är därför räknade ur temats
`lineHeight`, inte ur testets px.

---

## 5. TV-regression

| Kontroll | Resultat | Bevis |
| --- | --- | --- |
| `PlayerControls` orörd | **OK** | Inga diff-hunkar inom `PlayerControls` (`git diff` rör bara state, phone-raden, buffringspillen och konstanter); `grep` i funktionen ger 0 träffar på tidslinjen |
| Fokusordning, DPAD, OK/Enter, BACK, fjärrsökning | **OK** | Railens `onPreviewKeyEvent`, `focusProperties`, `focusRequester` och `onFocusChanged` är oförändrade; `PlayerSeekTouchTest` (5), `PlayerSeekTest` (17), `PlayerDoubleTapSeekTest` (22), `PlayerScreenTest` (19) är orörda filer och gröna |
| TV använder fortfarande `player_seek_rail` | **OK** | Default `tag = "player_seek_rail"`; `the television keeps its rail and gets no phone timeline` |
| Tidslinjen komponeras inte i TV-vyn | **OK** | `if (touchFirst && failure == null)` + `PlayerControls` bara `if (failure == null && !touchFirst)`; samma test kräver `player_timeline` och `player_timeline_rail` borta, `btn_player_tracks` kvar |

Även `DesignSystemTest` (6) är grön och oförändrad, vilket skyddar ikoner/tokens som raden använder.

---

## 6. Testerna: vad de faktiskt bevisar

| Krav | Test | Bevisar det? |
| --- | --- | --- |
| En sökning vid släpp, inte under drag | `the drag previews the time under the finger` | **Ja.** Etiketten visar `1:00:00` och `seekPositions` är tom *medan fingret är nere*; efter `up()` exakt 1 sökning |
| | `a drag forward previews and seeks once on release`, `a drag back seeks once` | **Ja**, exakt 1 sökning per gest, rätt mål (±2 %) |
| Ingen sökning vid avbruten drag | `a cancelled drag seeks nothing` | **Delvis.** Inga sökningar, men den kontrollerar inte att preview/`seeking` släpptes (O6) |
| Korrekt position efter sökning | `the label shows the position after a seek` | **Ja.** `1:00:00` direkt efter tryck, medan pollad position är ~1 s – bara möjligt via `timelineSeekMs` |
| Ingen dubbeltryckssökning från tidslinjen | `a tap on the timeline is not a tap seek on the video` | **Ja.** 1 sökning, ingen `seek_feedback`, overlayn kvar |
| Återställning av dubbeltrycksserien | samma test, sista blocket | **Nej** (O1) |
| Live och icke-sökbart ger ingen tidslinje | `live television has no timeline`, `an unseekable film has no timeline`, `an unknown duration has no timeline` | **Ja**, inklusive `player_seek_rail` borta och ett tryck i botten som inte söker |
| TV-testerna inte försvagade | – | **Ja.** `git diff --stat` tom för de fem TV-sviterna; `git status` visar bara `PlayerTouchUiTest` ändrad och `PlayerTimelineTest` ny; 872 → 891 tester (+19), 0 borttagna |
| Klämning | `the timeline clamps at the start and at the end` | **Ja**, exakt `0` och `7 199 000` |
| Panelen | `the track panel leaves the timeline visible but disabled` | **Ja** (`assertIsNotEnabled` + klick → inga sökningar) |
| Autohide/drag | `the timeline hides with the overlay and a drag keeps it up` | **Ja** (borta efter 6,5 s, 7 s drag håller den uppe, sedan autohide igen) |

---

## 7. Anmärkningar (ingen blockerande)

**O1 – `seekTaps.reset()` är inte bevisat i test, och rapporten påstår motsatsen.** I
`a tap on the timeline is not a tap seek on the video` följs tidslinjetrycket av *ett* tryck på
videon. Ett första tryck på videon är alltid en enkel tap, oavsett om serien nollställdes – serien
börjar ju där. Assertionen är därför vacuös för just den egenskapen, och inget test startar en serie
på videon och rör sedan tidslinjen. Koden gör rätt (`PlayerScreen.kt:629` och `:641`), så beteendet
är verifierat genom läsning, inte genom test. `docs/phase-12.8-report.md` (tabellrad 11 och kravraden
"`seekTaps.reset()` vid drag/tryck") bör rättas, och ett test bör läggas: tryck på videon (startar
serien) → drag/tryck på tidslinjen → tryck på videon igen ska ge **+15 s från den nya positionen**,
inte ett hopp från den gamla.

**O2 – felstatus är otestad för den nya raden.** Grinden `failure == null` finns, men inget test visar
att `player_timeline` är borta vid ett fel. Litet hål i en annars tät matris.

**O3 – buffrings- och statuspillen delar höjdintervall.** 84…116 dp mot 96…128 dp. De ligger på var
sin sida (`BottomEnd` / `BottomStart`), så det krockar bara vid en bred notis; TV har redan samma
mönster (124…156 mot 96…128, 4 dp). Kosmetiskt.

**O4 – konstanten 84 dp förutsätter normal textstorlek.** Vid `fontScale` ≈ 1,5 är luften 2 dp och vid
2,0 överlappar tidslinjens etiketter buffringspillen. Robustare: härled clearance ur radens faktiska
höjd (t.ex. `onSizeChanged`) i stället för en konstant.

**O5 – BACK kan sväljas på telefon med tangentbord.** Railen är `focusable()` och `PlayerTimeline`
skickar `onExit = {}`; `onPreviewKeyEvent` returnerar `true` för `Key.Back`/`Escape`. På TV är det
avsiktligt, på telefon blir BACK verkningslös när railen har fokus. Låg risk (kräver kopplat
tangentbord), men en ny kant jämfört med före 12.8.

**O6 – avbrutet drag kontrollerar inte återställningen.** Testet bevisar bara "ingen sökning" och att
tidslinjen finns kvar. En assertion på att etiketten går tillbaka till positionen (och att overlayn
återgår till normal autohide) skulle stänga luckan som `onDragCancel` faktiskt implementerar.

**O7 – `timelineSeekMs` släpps efter 1,5 s oavsett om sökningen hunnit slå igenom.** På ett långsamt
nät kan etiketten visa den gamla positionen en sekund efter en sökning. Kosmetiskt; kommentaren i
koden är ärlig om avvägningen.

**O8 – tre separata semantiska noder för tid och rail.** TalkBack läser "Tidslinje", sedan etiketterna
var för sig; ingen samlad beskrivning som "1:23 av 2:00:00". Fungerar, men en `stateDescription` på
raden vore bättre. Etiketterna använder `TextMuted` utan scrim över videon – samma behandling som
TV-raden, alltså konsekvent men låg kontrast på ljusa scener.

**O9 – paus/play flyttades 4 dp ned** (underkant 20 → 16 dp) eftersom den delar radens inset. Rätt mot
specen, dokumenterat i rapporten, men det är en synlig 4 dp-förflyttning av en befintlig knapp och
inget test mäter den mot den gamla positionen.

---

## 8. Begränsningar i granskningen

1. Inga tester har körts om; slutsatserna om grönt läge vilar på de inspelade körningarna i 12.8
   (riktat 99/0, hela sviten 109/891/0) plus läsning av testkoden.
2. Ingen enhet eller emulator: tumkänsla, dragtröghet, faktisk textmetrik och landskapslayout är
   räknade, inte sedda. Robolectrics typsnittsmetrik duger inte för att mäta etiketthöjd.
3. Layouthöjderna i avsnitt 4.2 är härledda ur `Type.numeric` (12 sp/16 sp) och `Space`/`Radius`;
   avvikelser i tillgänglighetstext eller lokala typsnitt är inte mätta.
4. `displayCutout`-insetten är granskade i koden, inte simulerade i en utskärningskonfiguration.
5. Fokus/DPAD på TV är verifierade via orörda tester och orörd kod, inte genom manuell
   fjärrstyrning.

---

## 9. Uppföljning efter fas 12.8c

| Anmärkning | Status | Vad som gjordes | Bevis |
| --- | --- | --- | --- |
| **O1** – serien nollställs inte bevisad | **Stängd** | Nytt test som startar en aktiv serie, rör tidslinjen och sedan startar en ny serie. | `a timeline move ends the running double tap series`: 120 000 → 135 000 (kvittens 15 s), tidslinjetryck till 1 800 000, nytt dubbeltryck → 1 815 000 och kvittens 15 s. En fortsättning hade gett 150 000 och 30 s. Rapporten 12.8 är rättad. |
| **O2** – felstatus otestad | **Stängd** | Ett scriptat `PlaybackEngine` som failar på begäran, med VOD, känd längd och sökbarhet uppfyllda. | `a failed stream has no timeline`: raden finns före, retry-knappen finns efter, `player_timeline*` är borta. |
| **O4** – 2,0× text | **Åtgärdad** | Minsta möjliga justering: radens höjd mäts med `onSizeChanged` och pillen använder `timelineClearance(rowHeight) = max(84 dp, row + 8 dp)`. Normalstorleken är oförändrad (74 dp rad → 84 dp) och TV tar aldrig grenen. | `the buffering pill clears the measured transport row` (84 dp vid 74/58 dp rad, 98 dp vid 90, växer monotoniskt). Den *renderade* överlappningen vid 2,0× går inte att mäta i Robolectric – se begränsningen nedan. |
| **O5** – BACK sväljs | **Stängd (verkligt fel)** | `PlayerTimeline` fick `onExit`, som skickas vidare till railen; spelaren skickar sin egen `onBack`. Ingen påverkan på TV/DPAD (TV använder `PlayerControls`) eller på pekgesten. | `back closes the player while the timeline has the keyboard focus`: testet föll före åtgärden (`expected:<1> but was:<0>`) och passerar efter. |
| **O3, O6–O9** | Kvarstår | Kosmetiska/förstärkande observationer; ingen produktionsändring gjord. | – |

**Ny begränsning som upptäcktes:** Robolectrics typsnittsmetrik är konstgjord (etiketten mäts till
6×35 px vid normal textstorlek), så varken den verkliga etiketthöjden eller den renderade
överlappningen vid 2,0× text kan verifieras i testmiljön. O4 är därför verifierad som *beslut* (ren
funktion med temats mått) och genom kodläsning, inte genom en renderad mätning. Det kräver en enhet
eller ett skärmdumpsprov för att stängas helt.

---

## 10. Bekräftelse

Ingen kod, test, version, signering eller konfiguration är ändrad av granskningen. `applicationId`,
`versionCode` 8 och `versionName` 2.2.1 står kvar, och `HEAD` är fortfarande `b9a39c0` med fasens
ändringar ocommittade. Inget är byggt, committat eller pushat.
