# Fas 12.6d – slutgranskning av 12.6c (read-only)

**Typ:** granskning. Ingenting är ändrat: ingen produktionskod, ingen testkod, ingen APK, ingen
versionshöjning, ingen commit, ingen push. Utöver läsning har endast de två testklasserna för
funktionen körts om på det nuvarande trädet (43 tester, se 2.7).

**Bedömning:** **godkänd.** Ingen blockerande brist hittades. Fyra observationer med låg allvar
dokumenteras i avsnitt 4; ingen av dem ändrar funktionen i något scenario som kraven beskriver.

---

## 1. Underlag

| Underlag | Vad som lästs |
| --- | --- |
| `ui/player/SeekTapAccumulator.kt` | hela filen: faser, fönster, `start`/`step`, `reset`, konstanter |
| `ui/player/PlayerScreen.kt` | gesten i `pointerInput`, `acknowledgeSeek`, `SeekFeedbackPill`, `LaunchedEffect(request)`, `LaunchedEffect(settingsOpen)`, grindarna, konstanterna |
| `ui/player/PlayerSeekRail.kt`, `ui/player/PlayerMenus.kt` | bekräftat att de är orörda och vad som fortfarande gäller |
| `test/.../SeekTapAccumulatorTest.kt`, `test/.../PlayerDoubleTapSeekTest.kt` | samtliga 43 tester och deras assertioner |
| `docs/phase-12.6c-report.md` | hela rapporten, inklusive tabeller, test-ID:n och sifferuppgifter |
| `git diff` av `PlayerScreen.kt` | samtliga ändrade rader, för att skilja funktionsändringar från de senare kommentarändringarna |
| `app/build/test-results/...` | testantal och felstatus ur XML |

Körningar:

```
~/gradle-lowmem.sh testDebugUnitTest \
  --tests "com.northstream.tv.ui.player.SeekTapAccumulatorTest" \
  --tests "com.northstream.tv.ui.PlayerDoubleTapSeekTest" \
  --rerun-tasks --no-build-cache
```

`BUILD SUCCESSFUL in 1m 4s` (logg `artifacts/phase-12.6d-review-targeted.log`):
`SeekTapAccumulatorTest` 21/0/0/0 och `PlayerDoubleTapSeekTest` 22/0/0/0.

---

## 2. Punkt för punkt

### 2.1 Varje fysiskt tryck registreras exakt en gång

**Kod:** gesten är en `awaitEachGesture`-loop med **ett** varv per nedtryck/uppsläpp
(`PlayerScreen.kt`, `pointerInput`). Varje varv:

1. `awaitFirstDown()` – kräver ett **okonsumerat** nedtryck, så knappar, reglaget och panelen aldrig
   når hit.
2. `waitForUpOrCancellation()` – `null` (drag, avbrott, konsumerad rörelse) avslutar varvet **utan**
   att `press()` anropas. Ett avbrutet tryck är alltså inte ett tryck, vilket är rätt.
3. Exakt **ett** `seekTaps.press(...)`-anrop per fullbordat tryck, med tryckets egna
   `down.uptimeMillis`/`up.uptimeMillis`.
4. `press()` muterar tillståndet en gång och returnerar **högst en** `TapSeek`; antingen söks det
   (`seekTo`) eller så växlas overlayn – aldrig båda, aldrig två sökningar.

**Accumulatorn:** den aktiva seriens gren returnerar direkt efter `step()`; det finns ingen väg där
ett anrop både stegar och startar en ny serie. Parningstillståndet (`pendingUpAt`) nollställs när
ett par fullbordas, så ett tredje tryck kan inte återanvända det.

**Bevis i tester:**

* A4 `every press up to seven adds another fifteen seconds`: sju tryck ger **exakt sex** sökningar
  med målen 615/630/645/660/675/690 s.
* G3 `seven right presses add up to ninety seconds`: samma sak genom den riktiga gesten
  (`assertSeeks` kräver exakt antal).
* G8 `a second press after the window is another single tap`: två tryck utanför fönstret ger noll
  sökningar och två växlingar – ingen dold sökning.
* G12 `a double tap on a control never seeks`: knappen konsumerar sina tryck.

**Slutsats:** ja. Ett tryck = ett `press()`-anrop = högst en sökning, och overlayn växlar bara när
`press()` returnerar `null`.

### 2.2 2–7 tryck ger rätt ackumulerad sökning

Tabellen i kravet (0/15/30/45/60/75/90 s) följer direkt av att `step()` alltid utgår från
`targetMs`:

| Tryck | `start`/`step` | `targetMs` | `deltaMs` |
| --- | --- | --- | --- |
| 1 | `press` → `null` (sparar `pendingUpAt`) | – | – |
| 2 | `start` från position | 615 000 | 15 000 |
| 3 | `step` från 615 000 | 630 000 | 30 000 |
| 4 | `step` från 630 000 | 645 000 | 45 000 |
| 5 | `step` från 645 000 | 660 000 | 60 000 |
| 6 | `step` från 660 000 | 675 000 | 75 000 |
| 7 | `step` från 675 000 | 690 000 | 90 000 |

Samma tabell åt vänster (585 000 … 510 000, −15 … −90 s). Verifierat av A4, A5, G3 och G4, både på
ackumulatorn och genom den riktiga gesten. Ingen positionsläsning sker mellan stegen, så en sökning
som spelaren fortfarande applicerar kan varken räknas dubbelt eller tappas.

### 2.3 Riktningsbyte och nettoförflyttning

**Kod:** `step()` beräknar `target = (from + stepOf(side)).coerceIn(minMs, maxMs)` och rapporterar
`deltaMs = target − seriesStartMs`. Riktningsbytet behöver ingen särskild gren: det är bara ett steg
med motsatt tecken från det senaste logiska målet. Seriens startposition (`seriesStartMs`) sätts en
gång i `start()` och ändras aldrig under serien.

**Bevis:**

* A6: fyra höger (+45 s) följt av vänster ger `deltaMs` 30 000, 15 000, 0, −15 000 och målen
  630 000, 615 000, 600 000, 585 000. Kravets exempel (+45 → +30 netto) är exakt detta.
* G5: samma sak genom gesten; sista sökningen är 615 000 och pillen visar `+15 sek` – alltså
  **nettot**, inte det enskilda steget.
* A7/G6: när serien trycks tillbaka till startpositionen söks det (målet ändras) men `deltaMs` är 0
  och ingen pill visas.

`SeekFeedbackPill` väljer tecken från `deltaMs > 0`, inte från sidan, så ett vänstertryck mitt i en
framåtserie visar `+30 sek`. Det stämmer med kravet "visa den sammanlagda förflyttningen".

### 2.4 Tidsgränserna och avslutet efter en sekund

| Gräns | Jämförelse | Precis på gränsen | Ett steg över |
| --- | --- | --- | --- |
| Par (startar serien) | `downMs − previousUp > doubleTapWindowMs` | 300 ms → par | 301 ms → nytt första tryck |
| Serie (fortsätter) | `downMs − lastPressUp > windowMs` | 1 000 ms → fortsätter | 1 001 ms → serien avslutas |

Båda mäts **från förra släppet till nästa nedtryck**, vilket är plattformens egen regel för
dubbeltryck och gör att ett långt andra tryck fortfarande räknas (det börjar i tid).

**Bevis:** A8 (långt andra tryck), A9 (290 ms parar, 301 ms parar inte), A12 (exakt 1 000 ms
fortsätter med +30 s), A13 (1 001 ms avslutar; nästa tryck startar en ny serie med +15 s), A14 (ny
serie läser aktuell position, 915 000 från 900 000), A15 (paus efter riktningsbyte), G9 (250 ms
hålltid = ett steg), G10 (1 400 ms tystnad → 615/630 sedan 615 igen).

Sekvensen hålls vid liv även av ett steg som inte kan flytta (A18), vilket är konsekvent: serien
"tar slut" bara av tystnad, inte av att gränsen är nådd.

### 2.5 Sökgränser och seekability

Fyra oberoende spärrar är kvar och oförändrade:

1. `seekingAllowed = !request.isLive && durationMs > 0 && failure == null && !settingsOpen`, läst via
   `rememberUpdatedState` vid trycket.
2. `controller.isSeekable` (Media3:s `isCurrentMediaItemSeekable`) kontrolleras **före** `press()`.
3. `PlaybackController.seekTo` vägrar dessutom när kontrollern är stängd, strömmen är live, längden
   är okänd eller motorn säger att objektet inte kan sökas.
4. Två klämningar: ackumulatorn mot `minMs`/`maxMs` (`duration − SEEK_END_GUARD_MS`) och `seekTo`
   mot `0 … duration − 1 000`.

Ett steg som inte kan flytta returnerar `null` (ingen sökning, ingen pill) men lämnar serien levande.
`deltaMs` är den faktiskt utförda förflyttningen – G12 visar `+4 sek` vid slutet, inte `+15`, och G20
visar `−11 sek` när serien startade 5 s före slutet.

Sökningen går alltid genom `seekTo` (aldrig `start`/`retry`), så 12.4:s `ENDED`-återgång kan inte
triggas av ett för långt steg.

**Bevis:** A16–A18, G15 (icke-sökbar VOD), G16 (live utan längd), G17 (live med DVR-fönster), G20,
G21.

### 2.6 TV/DPAD och befintliga sökreglage

* `PlayerSeekRail.kt`, `PlayerMenus.kt`, `PlaybackController.kt`, `PlaybackEngine.kt`,
  `ExoPlaybackEngine.kt` och `app/build.gradle.kts` är **orörda** i fasen.
* Gesten installeras bara när `touchFirst` är sant: `if (!touchFirst) return@pointerInput` står före
  loopen. TV-shellen skickar aldrig `touchFirst` (endast `NorthStreamMobileApp.kt:172` gör det), så
  TV får ingen pekargest alls.
* Fokuskedjan i `PlayerControls`, X:ets `canFocus`-regel, seek railens `LEFT`/`RIGHT`/`BACK`,
  `SEEK_STEP_MS` (30 s), ±10 s-knapparna (`seekBy`) och `CONTROLS_HIDE_MS` är oförändrade.
* G22 bevisar i samma test att TV inte får någon sökning från gesten **och** att railen fortfarande
  söker exakt en gång med `DirectionRight`.
* `PlayerSeekTest` (17), `PlayerSeekTouchTest` (5), `PlayerSeekPositionTest` (6) och
  `PlayerEndOfPlaybackTest` (9) ingår i den fulla sviten som var grön i 12.6c (861 tester).

Ingen TV-väg har ändrats av fasen, och de ändringar som gjorts (gest, ackumulator, pill) ligger alla
innanför `touchFirst`-grenen eller i komponenter som bara den använder.

### 2.7 Kommentarändringarna efter testsuiten

Efter den gröna fulla sviten gjordes sex ändringar i `PlayerScreen.kt`. Samtliga är kommentarer eller
KDoc – inga kodtoken:

1. Kommentaren vid `seekTaps`-deklarationen ("double tap seek" → "accumulating tap seek").
2. Kommentaren vid `LaunchedEffect(seekFeedback)` ("a new double tap" → "a new step").
3. Kommentaren ovanför `awaitEachGesture` ("completed a double tap" → "starts or continues a seek
   series").
4. Kommentaren vid `SeekFeedbackPill`-platsen ("The double tap acknowledgement" → "The seek
   acknowledgement").
5. KDoc för `SeekFeedback` ("double tap seek" → "tap seek series").
6. KDoc för `SEEK_FEEDBACK_MS` ("double tap acknowledgement" → "seek acknowledgement").

Verifiering:

* `git diff` av filen visar att ändringarna ligger på kommentarsrader; ingen uttrycksrad, inget
  argument, ingen konstant och ingen förgrening ändrades.
* `compileDebugKotlin` efter ändringarna: `BUILD SUCCESSFUL in 45s`.
* De två testklasserna kördes **efter** ändringarna på det nuvarande trädet: 43 tester, 0 fel, 0
  errors, 0 skipped (`BUILD SUCCESSFUL in 1m 4s`).
* Den fulla sviten (107 klasser / 861 tester) kördes före kommentarändringarna. Eftersom ändringarna
  är kommentarer och de två berörda klasserna är gröna på det nuvarande trädet, finns ingen
  funktionell skillnad att täcka med en ny full körning.

---

## 3. Rapportens riktighet

Kontrollerat mot kod och testresultat:

| Påstående i `phase-12.6c-report.md` | Status |
| --- | --- |
| 21 tester i `SeekTapAccumulatorTest`, 22 i `PlayerDoubleTapSeekTest` | stämmer (XML) |
| 107 klasser / 861 tester / 0 fel / 0 errors / 0 skipped | stämmer (XML från 12.6c-körningen) |
| +17 tester mot 2.2.0, inga klasser tillkomna/borttagna | stämmer (861 − 844 = 17) |
| Fil-listan (fyra ändrade filer + rapporten) | stämmer med `git status` |
| Konstanterna 15 000 / 1 000 / 800 / 6 000 | stämmer |
| Kodutdragen i 3.1–3.2 | stämmer med filerna (två kommentarsrader i 3.2 har den äldre formuleringen; koden är aktuell) |
| "Ingen befintlig testfil är ändrad" | stämmer (`git status`: endast de två omskrivna testfilerna) |
| "Ingen APK, version eller commit" | stämmer (`app/build.gradle.kts` orörd, `git log` oförändrad) |

**Dokumentationsanmärkning (D1):** numreringen i rapportens avsnitt 5.2 är rapportens egen ordning
och skiljer sig från ordningen i testfilen (t.ex. är `a long second press still counts as one step`
nummer 7 i filen men nummer 9 i rapporten). Rapporten säger uttryckligen att numren är ordningen i
avsnitt 5, och avsnitt 4 hänvisar konsekvent till den ordningen, så det är internt korrekt – men en
läsare som slår upp testfilen kan bli förvirrad. Kosmetiskt, ingen funktionell påverkan.

---

## 4. Observationer (låg allvar, inga blockerare)

**O1 – Negativt gap behandlas som "inom fönstret".** Både par- och seriejämförelsen är
`downMs − tidigare <= fönster`, utan undre gräns. Går tidsstämpeln bakåt (konstgjorda händelser,
klockomställning i en testharness) fortsätter serien i stället för att starta om. `uptimeMillis` är
monoton på en riktig enhet, så risken är teoretisk. Om man vill stänga den räcker
`downMs >= tidigare && …`.

**O2 – En grind som fladdrar kan återuppta en gammal serie.** `press()` anropas inte när
`seekingAllowed`/`isSeekable` är falskt, men ackumulatorn nollställs bara vid nytt
`PlaybackRequest` och när spårpanelen öppnas. Om sökbarheten försvinner och kommer tillbaka inom en
sekund (t.ex. en kort re Prepare) kan nästa tryck fortsätta från det gamla logiska målet.
Sannolikheten är låg och konsekvensen är ett hopp från ett inaktuellt mål – inte en krasch eller ett
`ENDED`. En framtida rad `LaunchedEffect(seekingAllowed) { if (!seekingAllowed) seekTaps.reset() }`
skulle stänga den.

**O3 – Netto noll är tyst.** A7/G6 visar att sökningen utförs men pillen uteblir. Det är dokumenterat
och medvetet (hellre ingen pill än `±0 sek`), men det är den enda sökningen i serien som inte får
någon synlig bekräftelse. Om man vill ha en bekräftelse behövs en egen `0 sek`-sträng.

**O4 – Pillens tecken kan gå emot den tryckta sidan.** Efter ett riktningsbyte visas `+30 sek` på
vänster halva. Det följer av kravet att visa nettot och av att sidan bara styr placeringen. Inte en
bugg, men värt att känna till vid en framtida designöversyn av pillen.

---

## 5. Vad granskningen inte omfattar

* **Ingen enhet eller emulator.** Ingen APK får byggas i fasen, så gestens känsla i handen, 1
  sekunds tystnad i praktiken och samspelet med systemets kantgester är fortfarande overifierade.
* **Ingen ny full svit efter kommentarändringarna.** De två berörda klasserna och kompileringen är
  gröna på det nuvarande trädet; den fulla sviten (861) är grön på koden före de sex
  kommentarändringarna.
* **Ingen granskning av fas 12.1–12.5.** Fokus har varit 12.6c och dess direkta grannar.

---

## 6. Slutsats

Fasen uppfyller kraven: ett tryck registreras en gång, 2–7 tryck ger 15/30/45/60/75/90 s i båda
riktningarna, riktningsbyte vänder från senaste logiska mål och visar nettot, serien avslutas efter
en sekund, gränser och seekability respekteras, och TV/D-pad samt seek railen är orörda.
Kommentarändringarna efter testsuiten är beteendeneutrala och verifierade.

**Godkänd för nästa steg.** Observationerna O1–O4 är förbättringar för en senare fas, inte krav för
att gå vidare.
