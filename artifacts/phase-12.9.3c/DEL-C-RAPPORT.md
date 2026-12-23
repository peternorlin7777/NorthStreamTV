# Fas 12.9.3C, del C – V3: fokus vid uppdatering

Omfattning: endast V3. V1, V2, V4 och V6 är oförändrade i beteende. Ingen commit, ingen push,
ingen release.

## 1. Rotorsak (mätt, inte gissad)

V3 hade **två** orsaker, och båda gav samma symptom: fokus hamnade på Home i navigeringen.

**Orsak A – knappen blev ofokuserbar.** Knappen renderades med `enabled = !refresh.busy`.
`Modifier.clickable(enabled = false)` tar bort nodens fokusmål. Compose ogiltigförklarar då
fokuset och väljer närmaste nod, vilket är Home i railen. När hämtningen var klar kom fokus
aldrig tillbaka.

Mätt med ett test mot den gamla koden (`LiveRefreshFocusTest`, 6 tester): 4 föll, och
semantikdumpen visade noden med `[Disabled]` och `Focused = 'false'`.

**Orsak B – hela kolumnen byts ut.** En hämtning sätter katalogen till `Loadable.Loading`, och
`LivePane` renderar då `LoadingPane` i stället för kolumnen. Knappen finns inte kvar i trädet,
så fokus kan inte stanna på den. Mätt på emulatorn: 300 ms efter OK visade skärmen
"LOADING… / Fetching live channels from the server…" och fokus låg på Home.

## 2. Vald lösning

Två delar, båda i `LivePane.kt`:

1. **Knappen behåller sin fokusnod.** `enabled` tas bort; i stället hålls åtgärden tillbaka:
   `onClick = { if (!refresh.busy) onRefreshRequested() }`. Etiketten växlar mellan
   "Update now" och "Updating…", så statusen syns. Fokus rör sig aldrig, och ett tryck under
   en pågående hämtning startar ingen ny.
2. **Statusytan äger fokus när kolumnen är borta.** `LoadingPane` får en egen fokusnod
   (`focusRequester(loadingFocus).focusable()`) med texten som semantik, och en tydlig ring
   (2 dp accent) när den har fokus. En `LaunchedEffect` flyttar fokus enligt läget, men bara om
   användaren själv startade uppdateringen (`refocusAfterRefresh`):
   * `Loading` → statusytan,
   * `Ready` → tillbaka till Update now,
   * `Failed` → Try again (`retryFocus` på `ErrorPane`), och ett tryck där sätter flaggan igen.

Ingen fokus flyttas till Home eller till en orelaterad kontroll, och inget händer vid första
öppningen av panelen (flaggan är då falsk).

## 3. Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | Tre nya `FocusRequester` (`refreshFocus`, `loadingFocus`, `retryFocus`), flaggan `refocusAfterRefresh`, `LaunchedEffect` som flyttar fokus enligt läget, fokusnod + ring på `LoadingPane`, `retryFocus` på `ErrorPane`, `refreshFocus`/`onRefreshRequested` genom `LiveGroupColumn` och `GroupColumnControls`, och knappen utan `enabled`. |
| `app/src/test/java/com/northstream/tv/ui/LiveRefreshFocusTest.kt` | Ny: 7 regressionstester. |
| `artifacts/phase-12.9.3c/many_groups_mock.py` | `MOCK_DELAY` (miljövariabel) så hämtningen kan göras långsam och fönstret läsbart. Endast granskningsverktyg. |
| `artifacts/phase-12.9.3c/del_c.py` | Granskningsskript för emulatorn. |

Ingen ändring i `PlayerScreen.kt`, `TvButton.kt`, `StateViews.kt`, `LibraryViewModel.kt`,
favoritordning, sortering, IME eller uppspelning. Ingen versionshöjning, inget applicationId,
ingen signering.

## 4. Nya tester (`LiveRefreshFocusTest`, 7)

1. `updateNowHasTheFocusBeforeThePress` – fokus före aktivering.
2. `theFocusStaysOnTheButtonWhileTheRowsStay` – hämtning som behåller raderna: fokus kvar på knappen, etikett "Updating…".
3. `theLoadingStatusHoldsTheFocusWhileTheColumnIsGone` – kolumnen byts ut: statusytan har fokus.
4. `theFocusReturnsToTheButtonWhenTheDownloadEnds` – fokus tillbaka på Update now.
5. `aFailedDownloadFocusesTryAgainAndAllowsAnotherTry` – fel: fokus på Try again, nytt försök startar en ny hämtning, sedan tillbaka till Update now.
6. `repeatedDownloadsKeepTheFocus` – tre hämtningar i rad, samma fokusägare varje gång.
7. `aPressWhileBusyDoesNotStartASecondDownload` – ett tryck under hämtningen startar ingen ny.

Före rättningen föll 4 av 6 (test 1 och 6 fanns då i en tidigare form). Efter rättningen: 7 av 7.

## 5. Testresultat

```
./gradlew --offline :app:testDebugUnitTest
BUILD SUCCESSFUL in 9m 24s   (före den sista visuella ändringen)
klasser=119  tester=1011  failures=0  errors=0  skipped=0

BUILD SUCCESSFUL in 9m 18s   (hela sviten, slutlig kod)
klasser=119  tester=1011  failures=0  errors=0  skipped=0
```

Efter del B: 118 klasser, 1004 tester. Del C lägger till 7 tester i 1 klass. Inga flakiga tester
observerade i någon av körningarna. Den sista ändringen (fokusringen på statusytan) ändrar bara
ritning, inte fokuslogik; `LiveRefreshFocusTest` kördes separat efter den: 7 av 7 gröna.

## 6. Emulatorresultat (1920×1080@320, mock med `MOCK_DELAY=2`)

### Lyckad uppdatering

| Steg | Fokus |
| --- | --- |
| 1. Före OK | Update now `[202,430][638,530]` |
| 2. Direkt efter OK | LOADING… / Fetching live channels from the server… `[212,127][1872,1040]` (med ring) |
| 3. Under hämtningen | samma statusyta |
| 4. Klar | Update now `[202,430][638,530]` |
| 5. Andra tryckningen | LOADING… / Fetching live channels… |
| 6. Klar igen | Update now `[202,430][638,530]` |

Fokus gick aldrig till Home. Skärmbilder: `screens/v3-before-ok.png`, `v3-during-ok.png`,
`v3-after-ok.png`, `v3-second-ok.png`.

### Misslyckad uppdatering (mocken stoppad)

| Steg | Fokus |
| --- | --- |
| 1. Före OK | Update now `[202,430][638,530]` |
| 2. Direkt efter OK | Update now `[202,398][638,498]` |
| 3. Efter 30 s | Update now (raderna och knappen är kvar, ingen Home) |
| 4. Andra tryck (mocken nere) | Update now |
| 5. Efter 6 s | Update now |

En misslyckad hämtning behåller den sparade katalogen, så kolumnen och knappen finns kvar och
fokus stannar där. Användaren kan trycka igen direkt. Skärmbild: `screens/v3-fail-panel.png`.

### Återhämtning efter fel

| Steg | Fokus |
| --- | --- |
| 1. Mocken startad igen, före OK | Update now `[202,398][638,498]` |
| 2. Direkt efter OK | LOADING… / Fetching live channels… |
| 3. Klar (22 s med långsam mock) | Update now `[202,430][638,530]` |

### Regression på emulatorn

| Start | Tangent | Slut |
| --- | --- | --- |
| Filter groups… `[240,755][600,851]` | RIGHT | Kanal 01 A `[676,352][1068,464]` (V6) |
| Kanal 01 A | LEFT | Filter groups… `[240,755][600,851]` (V6-retur) |
| Search channel… `[240,247][600,343]` | UP | ★ `[1756,123][1852,219]` (V2) |
| ★ `[1756,123][1852,219]` | UP | Search channel… `[240,247][600,343]` (V2) |
| Filter groups… | DOWN | All groups `[210,840][630,936]` |
| All groups | DOWN | Favorites `[210,840][630,936]` |
| Favorites | DOWN | Kategori 05 `[210,840][528,936]` |
| Kategori 05 | RIGHT | ★ `[528,840][624,932]` (V1) |

V4 (felpanelen i spelaren) rörs inte av del C: `PlayerScreen.kt` är oförändrad och
`PlayerCloseAccessibilityTest` (17 tester) är grön i sviten.

## 7. Git

```
HEAD 328a1a0  Release NorthStream TV 2.2.3 with the group favorite focus fix [skip ci]
31 poster i git status
```

Del C ändrar en källfil (`LivePane.kt`) och lägger till en testfil (`LiveRefreshFocusTest.kt`),
plus två granskningsskript. Ingen commit, ingen push, ingen release. APK byggdes endast lokalt
och installerades på emulatorn.

## 8. Begränsningar

* Statusytan är en enda fokusnod: LEFT når railen, men UP/DOWN stannar där. Det är avsiktligt –
  ingen fokusfälla, ingen gissad granne.
* En hämtning som lyckas men behåller raderna (mocken svarar direkt) visar aldrig statusytan;
  då stannar fokus på knappen hela tiden. Båda vägarna är testade.
* Filmer och Serier har samma knappmönster i `CatalogPane.kt` (`enabled = !refresh.busy`). Den
  ligger utanför V3 och är **inte** ändrad. Säg till om den ska åtgärdas i en egen del.
