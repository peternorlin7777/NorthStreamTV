# Fas 12.8c – Kompletterande verifiering av tidslinjen

**Typ:** fyra kompletteringar (O1, O2, O4, O5) efter slutgranskningen i 12.8b, plus rättad
dokumentation. Ingen ändring av `applicationId`, `versionCode` 8, `versionName` 2.2.1, signering eller
APK. Ingen commit, ingen push.

**Resultat:** riktade tester **103 / 0 fel**; hela sviten **109 klasser / 895 tester / 0
failures / 0 errors / 0 skipped** (`BUILD SUCCESSFUL in 6m 8s`). BACK-testet föll medvetet före sin
åtgärd, vilket bevisar att det inte är vakuöst.

---

## 1. Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt` | Radens höjd mäts (`onSizeChanged` + `LocalDensity`); buffringspillen använder `timelineClearance(transportRowHeight)`; ny `internal fun timelineClearance(rowHeight: Dp)`; `PlayerTimeline` får `onExit = onBack`. |
| `app/src/main/java/com/northstream/tv/ui/player/PlayerTimeline.kt` | Ny parameter `onExit: () -> Unit`, skickas till railen i stället för `{}`. |
| `app/src/test/java/com/northstream/tv/ui/PlayerTimelineTest.kt` | +4 tester, `assertFeedbackSeconds`-hjälpare, `backCount` i `render`. 18 → 22 tester; inga befintliga tester borttagna eller försvagade. |
| `docs/phase-12.8-report.md` | Rättat testtäckningen (test 11 bevisade inte serienollställningen), lagt till de fyra nya testerna och uppdaterat siffrorna. |
| `docs/phase-12.8b-review.md` | Nytt avsnitt 9: hur O1–O5 hanterats, inklusive den nya begränsningen. |
| `docs/phase-12.8c-report.md` | den här rapporten. |

`PlaybackController`, `PlaybackEngine`, `PlayerSeekRail`, `PlayerControls`, strängar och alla TV-tester
är orörda.

---

## 2. O1 – verklig dubbeltrycksserie

`a timeline move ends the running double tap series` gör fyra saker i tur och ordning, utan att någon
klocka hinner rinna iväg mellan dem (testets händelsetider styrs bara av `advanceEventTime`):

1. `player.moveTo(120_000)` pinnar basen (faken härleder annars sin position ur testets egen tid).
2. Två tryck på videons högra halva = en **aktiv serie**: exakt en sökning, till `135 000`, med
   kvittensen `15` sekunder (`assertFeedbackSeconds(15)`, enhetsoberoende eftersom svenskan skriver
   "sek").
3. Ett tryck på `player_timeline_rail` vid 25 % = sökning till `1 800 000` (kontrolleras), och
   `seekTaps.reset()` + `seekFeedback = null`. Testet flyttar sedan faken till `1 800 000`, eftersom
   faken medvetet inte rör sin rapporterade position vid en sökning.
4. Ett nytt dubbeltryck söker till **`1 815 000`** och kvitterar **15** sekunder.

Poängen är att en *fortsättning* av den gamla serien hade stegat från `135 000` till `150 000` och
kvitterat **30** sekunder (seriens totala rörelse från `120 000`). Båda observablerna – sökmålet och
kvittensens tal – skiljer fallen åt, så påståendet vilar inte på att en metod anropats.

## 3. O2 – felstatus

`a failed stream has no timeline` renderar `PlayerScreen` direkt med en `PlaybackController` runt en
`FailingEngine` (VOD, `durationMs = 7 200 000`, `isSeekable` sant via durationen, `READY`,
`touchFirst = true`). Testet kräver att `player_timeline` **finns** innan felet – alltså att alla
andra villkor verkligen är uppfyllda – och sedan att `btn_retry_playback` finns men `player_timeline`,
`player_timeline_elapsed` och `player_timeline_rail` är borta.

## 4. O4 – textförstoring

### Granskning vid 2,0×

`Type.numeric` är 12 sp med `lineHeight = 16 sp`. Vid `fontScale = 2,0` blir etikettraden 32 dp och
transportraden 32 + 2 + 40 = **74 dp**, alltså 16 + 74 = **90 dp** över underkanten. Den gamla
konstanten 84 dp la buffringspillen (32 dp hög, 84…116 dp) **6 dp in i etiketterna**. Statuspillen på
96 dp klarar sig även då (6 dp luft), och paus/play centreras i raden utan att ändras.

### Åtgärd (minsta möjliga)

```kotlin
internal fun timelineClearance(rowHeight: Dp): Dp = maxOf(TIMELINE_CLEARANCE, rowHeight + Space.sm)
```

Raden mäter sig själv med `onSizeChanged` **före** `windowInsetsPadding` och `padding`, så värdet är
hela avståndet från underkanten (74 dp vid normal text, 90 dp vid 2,0×). Pillens `bottom` blir därmed:

| Textstorlek | Rad | Clearance | Luft |
| --- | --- | --- | --- |
| 1,0× | 74 dp | 84 dp (oförändrat) | 10 dp |
| 2,0× | 90 dp | 98 dp | 8 dp |

Normalstorleken är alltså exakt den godkända 84 dp, TV tar aldrig grenen (`!touchFirst` har egen
konstant), och inga andra mått rörs.

**Varför inget renderat test:** Robolectrics typsnittsmetrik är konstgjord – den förflutna etiketten
mäts till 6×35 px vid normal textstorlek – så varken den verkliga etiketthöjden eller den renderade
överlappningen vid 2,0× kan mätas i testmiljön. Det som är verifierat är *beslutet*:
`the buffering pill clears the measured transport row` kräver 84 dp för 58 och 74 dp rad, 98 dp för
90 dp rad och monoton tillväxt. Den renderade layouten vid 2,0× kräver en enhet eller en skärmbild.

## 5. O5 – BACK med tangentbord

**Verkligt problem, bekräftat.** Railen är `focusable()` även på pekskärm, och `onPreviewKeyEvent`
returnerar `true` för `Key.Back`/`Key.Escape`. Med `onExit = {}` konsumerades BACK utan att göra
något: en telefon med tangentbord eller fjärrkontroll kunde inte lämna spelaren när railen hade fokus.

**Åtgärd:** `PlayerTimeline` fick `onExit`, som skickas vidare till railen, och `PlayerScreen` skickar
sin egen `onBack`. TV påverkas inte (den använder `PlayerControls` med sin egen `onExit` som stänger
kontrollraden), och pekgesten är orörd.

**Bevis:** `back closes the player while the timeline has the keyboard focus` (`requestFocus()` på
`player_timeline_rail`, `performKeyInput { pressKey(Key.Back) }`, `backCount == 1`). Testet kördes
**före** åtgärden och föll med `expected:<1> but was:<0>` – det fångar alltså regressionen.

## 6. Testresultat

### Riktade tester

```
~/gradle-lowmem.sh testDebugUnitTest \
  --tests "...PlayerTimelineTest" --tests "...PlayerTouchUiTest" \
  --tests "...PlayerSeekTouchTest" --tests "...PlayerSeekTest" \
  --tests "...PlayerDoubleTapSeekTest" --tests "...PlayerScreenTest" \
  --tests "...DesignSystemTest" --no-build-cache
```

`BUILD SUCCESSFUL` (logg `artifacts/phase-12.8c-targeted.log`):

| Klass | Tester | Fel |
| --- | --- | --- |
| `PlayerTimelineTest` | 22 | 0 |
| `PlayerTouchUiTest` | 12 | 0 |
| `PlayerSeekTouchTest` | 5 | 0 |
| `PlayerSeekTest` | 17 | 0 |
| `PlayerDoubleTapSeekTest` | 22 | 0 |
| `PlayerScreenTest` | 19 | 0 |
| `DesignSystemTest` | 6 | 0 |
| **Summa** | **103** | **0** |

Före åtgärden (`artifacts/phase-12.8c-pre.log`) föll exakt två tester: BACK-testet
(`expected:<1> but was:<0>`) och O1-testet på en kvittenssträng som svenskan skriver "+15 sek" i
stället för "+15 s" – assertionen är nu enhetsoberoende.

### Hela sviten

```
~/gradle-lowmem.sh clean testDebugUnitTest --no-build-cache
```

`BUILD SUCCESSFUL in 6m 8s` (logg `artifacts/phase-12.8c-full.log`), räknat ur `TEST-*.xml`:

| | 12.8 | 12.8c |
| --- | --- | --- |
| Klasser | 109 | **109** |
| Tester | 891 | **895** |
| Failures / errors / skipped | 0 / 0 / 0 | **0 / 0 / 0** |

`+4` är de nya testerna i `PlayerTimelineTest`; inget test är borttaget, och de 18 tidigare testerna i
klassen har samma assertions som före (endast `onBack`-räknaren och den nya hjälparen tillkom).

## 7. Begränsningar

1. Ingen enhet eller emulator: den renderade layouten vid 2,0× text, tumkänsla och dragtröghet är
   fortfarande inte sedda. O4 vilar på temats mått och en ren funktion, inte på en mätning i pixlar.
2. Robolectrics textmetrik duger inte för absoluta mått (6×35 px för en etikett), så inget test kan
   bevisa den faktiska överlappningen mellan etiketter och pillen.
3. BACK-testet bevisar tangentbordsvägen i Robolectric; en riktig fjärrkontroll/tangbordshändelse på
   en enhet är inte provad.
4. O1-testet är beroende av att testets händelsetider inte avancerar mellan gesten och tidslinjen –
   det är deterministiskt i den här testmiljön, men det är inte samma sak som en riktig tumme.

## 8. Bekräftelse

`applicationId`, version 8 / 2.2.1 och signeringen är orörda. Ingen APK, release, commit eller push.
Fasens ändringar ligger ocommittade på `b9a39c0` tillsammans med 12.8.
