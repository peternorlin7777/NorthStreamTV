# Fas 12.9.3C del D – fokusstölden efter uppdatering är borta

Omfattning: endast V3. V1, V2, V4, V5, V6, V7 och V8 är orörda. Ingen commit, ingen push, ingen
release.

**Användarens eget fokusval respekteras nu.** Om fokus lämnar laddningsvyn under en uppdatering
flyttar appen aldrig tillbaka det. Uppdateringen kan slutföras eller misslyckas utan att fokus
rörs.

## 1. Rotorsak

Del C återställde fokus ovillkorligt: `LaunchedEffect` frågade bara om flaggan
`refocusAfterRefresh` och visste inte var fokus låg. Tre fel följde av det. Alla tre är mätta.

**A. Ingen kännedom om användarens fokus.** Effekten flyttade fokus till Update now även när
användaren stod på Favorites eller Home. Det var det rapporterade felet.

**B. Flaggan kunde släckas i fel bildruta.** Trycket och nedladdningens state kommer inte i samma
bildruta. Effekten kördes en gång med det gamla `Ready`-läget, gick in i `Ready`-grenen, satte
flaggan till `false` och bad om knappens fokus. Några bildrutor senare kom `Loading`, men då var
flaggan redan släckt: ingen bad om laddningsvyns fokus och fokus föll till Home.

Mätt i loggen på emulatorn:

```
run Ready busy=false flag=true started=false
run Loading busy=true flag=false left=false      <- ingen fokusägare
```

**C. Fokusbegäran avbröts av sin egen skrivning.** `refocusAfterRefresh` var en nyckel i
`LaunchedEffect`. Att sätta den till `false` startade om effekten, som avbröt coroutinen medan
`requestFocusWhenReady()` fortfarande väntade på nästa bildruta. Fokusbegäran hann aldrig fram.

## 2. Lösning

Allt i `LivePane.kt`.

1. **Användarens flytt registreras på riktigt.** Laddningsvyn får `onPreviewKeyEvent`. En
   D-pad-piltangent som når den fokuserade statusytan sätter `focusLeftLoading = true`. Händelsen
   kommer före fokusystemets flytt, så flaggan är satt innan fokus lämnar ytan. Kommer fokus
   tillbaka till ytan (`onFocusChanged` med `isFocused`) nollställs flaggan, och ett nytt tryck på
   Update now nollställer den också.
2. **En återställning per nedladdning, bara när nedladdningen har startat och slutat.**
   `downloadStarted` sätts när `refresh.busy` eller `Loadable.Loading` syns. Först när
   nedladdningen är slut (varken busy eller Loading) och flaggan är satt återställs fokus.
3. **Ingen återställning när användaren har flyttat.** Är `focusLeftLoading` satt hoppas
   återställningen över helt. Samma regel för lyckad och misslyckad uppdatering.
4. **Ingen kapplöpning.** `refocusAfterRefresh` är inte längre en nyckel i effekten, och den
   släcks efter fokusbegäran, inte före. Effekten kan därför inte avbryta sin egen begäran.
   Laddningsvyn behåller sin synliga ring (2 dp accent) medan den har fokus.

Nätverks- och kataloglogiken är oförändrad: ingen ändring i `LibraryViewModel`, inga nya
anrop, ingen ändring i hur katalogen sparas.

## 3. Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | `focusLeftLoading` och `downloadStarted`; `onPreviewKeyEvent` + nollställning i `onFocusChanged` på laddningsvyn; effekten nycklas på `(state, refresh.busy)` och har villkorad återställning; hjälpfunktionen `Key.isDpadDirection()`. |
| `app/src/test/java/com/northstream/tv/ui/LiveRefreshFocusTest.kt` | 5 nya tester (12 totalt i klassen). |

## 4. Tester

Nya tester:

1. `theFocusStaysOnTheRailWhenTheViewerMovesLeftDuringTheLoad` – LEFT till en rad under laddningen, fokus stannar där efter svaret.
2. `theFocusStaysAboveWhenTheViewerMovesUpDuringTheLoad` – samma med UP.
3. `aFailedDownloadDoesNotTakeTheFocusBack` – misslyckad uppdatering efter flytt: fokus stannar, Try again tar det inte.
4. `repeatedDownloadsRespectAMoveAndStillRestoreWhenTheViewerStays` – två rundor med flytt (fokus stannar) och en runda utan (fokus går tillbaka).
5. `theHandOverSurvivesADownloadThatStartsAFrameLate` – kolumnen byts ut några bildrutor efter trycket; laddningsvyn får fokus ändå.

Bevis att testerna fångar felet: med den ovillkorliga återställningen (del C:s kod) föll 4 av de
nya testerna:

```
theFocusStaysOnTheRailWhenTheViewerMovesLeftDuringTheLoad FAILED
theFocusStaysAboveWhenTheViewerMovesUpDuringTheLoad FAILED
aFailedDownloadDoesNotTakeTheFocusBack FAILED
repeatedDownloadsRespectAMoveAndStillRestoreWhenTheViewerStays FAILED
```

Hela sviten på slutlig kod:

```
./gradlew --offline :app:testDebugUnitTest
BUILD SUCCESSFUL in 9m 16s
klasser=119  tester=1016  failures=0  errors=0  skipped=0
```

Del C hade 1011 tester. Del D lägger till 5. Inga flakiga tester observerade. `LiveRefreshFocusTest`
(12) och `LiveFocusPathTest` (10, V2/V6) kördes dessutom separat: gröna.

## 5. Emulatorresultat (1920×1080@320, mock med fördröjning)

| Scenario | Startfokus | Tryck | Fokus under laddning | Slutligt fokus |
| --- | --- | --- | --- | --- |
| A. Lyckad, ingen flytt | Update now `[202,430][638,530]` | OK | LOADING… `[212,127][1872,1040]` | **Update now** `[202,430][638,530]` |
| B. Lyckad, LEFT | Update now | OK | laddningsvyn | **Favorites / 5** `[6,514][447,614]` (30 s senare oförändrat) |
| C. Lyckad, UP | Update now | OK | laddningsvyn | **Home** `[6,148][447,248]` (30 s senare oförändrat) |
| D2. Misslyckad, LEFT | Update now | OK, LEFT, mocken stoppad | Favorites direkt | **Favorites / 4** (30 s senare oförändrat) |
| D3. Misslyckad, ingen flytt | Update now `[202,398][638,498]` | OK (mocken nere) | ingen laddningsvy, raderna kvar | **Update now** `[202,398][638,498]` (14 s) |

Upprepning: A kördes två gånger med samma resultat, B två gånger (båda gångerna stannade fokus på
Favorites). Fokus gick aldrig till Home av sig självt.

Skärmbilder: `screens/d-A-end.png`, `d-B-away.png`, `d-B-end.png`, `d-C-away.png`, `d-C-end.png`,
`d-D2-away.png`, `d-D2-end.png`, `d-D3-end.png`.

## 6. Git

```
HEAD 328a1a0  Release NorthStream TV 2.2.3 with the group favorite focus fix [skip ci]
```

Del D ändrar en källfil (`LivePane.kt`) och en testfil (`LiveRefreshFocusTest.kt`), plus
granskningsskript i `artifacts/`. Ingen commit, ingen push, ingen release. APK byggdes endast
lokalt och installerades på emulatorn.

## 7. Kvarvarande begränsning

Fokusflytten registreras från en D-pad-piltangent på laddningsvyn. Ett klick eller en touch på en
annan kontroll under nedladdningen registreras inte; appen skulle då återställa fokus till Update
now. På en TV med fjärrkontroll är D-pad-vägen den som används, och den är verifierad. Säg till om
touch också ska täckas.
