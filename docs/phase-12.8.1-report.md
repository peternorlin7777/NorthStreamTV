# Fas 12.8.1 – Rapport: nästa grupp får fokus efter favoritmarkering

**Typ:** implementation + tester + egen granskning. Ingen version, ingen APK, ingen commit, ingen
push, ingen publicering. Mobilkoden är orörd.

**Resultat:** de fem godkända beteendena är implementerade för TV:ns Live, Filmer och Serier.
Fokusmål räknas fram ur **leverantörens filtrerade ordning** och levereras som **gruppnamn/GroupKey**,
aldrig som listindex. Riktade tester 28/28 gröna, hela sviten **109 klasser / 910 tester / 0 failures /
0 errors / 0 skipped**.

---

## 1. Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/GroupOrder.kt` | **Ny ren funktion** `nextGroupToStar(providerOrder, scope, justStarred, favorites)` – nästa grupp i leverantörens ordning som har en nyckel och ingen stjärna, annars `null`. **Ny ren funktion** `focusAfterGroupStar(...)` – regeln för vilket namn som ska ta fokus: samma grupp vid borttagning eller när inget återstår, annars nästa icke-favorit. |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | `LiveGroupColumn` tar emot `providerOrder` (`= categoryFilter.matches`). Stjärnans `onClick` sätter `pendingStarFocus = focusAfterGroupStar(...)` i stället för den egna gruppen. Kommentaren vid `starFocus` beskriver den nya regeln. |
| `app/src/main/java/com/northstream/tv/ui/library/CatalogPane.kt` | `CategoryColumn` (Filmer **och** Serier) tar emot `providerOrder`, stjärnans `onClick` använder `focusAfterGroupStar(scope = groupScope, ...)`. Railens `LazyColumn` har fått `testTag("category_groups")` så att testerna kan scrolla railen på samma sätt som Live redan kunde via `live_groups` (testbarhet, ingen beteendeändring). |
| `app/src/test/java/com/northstream/tv/ui/library/GroupOrderTest.kt` | 9 nya enhetstester för regeln (7 → 16). |
| `app/src/test/java/com/northstream/tv/ui/GroupFavoriteOrderTest.kt` | 6 nya TV-tester med D-pad (6 → 12), plus hjälparna `focused(tag)`/`scrollCategoriesTo(tag)`; `waitForFocus` använder nu `focused(tag)` (oförändrad semantik). |

**Oförändrat:** `MobileLiveScreen.kt`, `MobileCatalogScreen.kt`, `MobileComponents.kt`,
`GroupFavoriteStar.kt`, `GroupSavePill.kt` (pillen), `CategoryRow`, `FavoritesStore`/`GroupKey`,
`orderGroups`, `LibraryScreen.kt`, `SideNav`, guide, sök, spelare, `app/build.gradle.kts`
(versionCode/versionName orörda). Diff: 3 produktionsfiler, +82/−7 rader; 2 testfiler.

## 2. Godkända beteenden och var de sitter

| # | Beteende | Implementation |
| --- | --- | --- |
| 1 | Fokus → nästa grupp i leverantörens ursprungliga, **filtrerade** ordning som ännu inte är favorit | `nextGroupToStar` söker framåt i `categoryFilter.matches`; hoppar över grupper vars `groupFavoriteKey` finns i favoriterna |
| 2 | Sista icke-favoritgruppen: fokus stannar på samma grupps stjärna | `nextGroupToStar` returnerar `null` → `?: name` |
| 3 | Borttagen favoritmarkering: fokus stannar på samma grupp | `focusAfterGroupStar` returnerar `name` direkt när `starred == true` (ingen sökning) |
| 4 | Spara-pillen exakt som idag | pillens `onClick`/`pendingPillFocus` är orörda; `GroupFavoritesTest` 7/7 grönt |
| 5 | Mobilversionen orörd | inga mobilfiler i diffen; `MobileGroupFavoriteTest` 8/8 grönt |

Identiteten är gruppnamnet genom `GroupKey` (`group:<scope>|<namn>`), och fokus levereras som ett
**namn** till den befintliga `LaunchedEffect`-kedjan (`scrollToItem` + `requestFocusWhenReady`). Ingen
ny fokusmekanism, ingen ny lagring, inga nya strängar.

## 3. Nya tester

### Enhetstester (`GroupOrderTest`, 9 nya)

* `a run of stars walks the provider order without going back` – Svensk TV-exemplet: TV 1 → fokus
  TV 2, TV 2 → fokus TV 3, TV 3 → fokus TV 4, med `orderGroups` kontrollerad vid varje steg.
* `a group that is already saved is skipped`
* `the last group leaves the focus where it is` (både sista raden och "alla andra redan sparade")
* `taking a star back keeps the focus on that group`
* `a name outside the rail has no successor`
* `a group without a key is never a focus target` (blankt namn)
* `another section's star does not hide a group` (scope i nyckeln)
* `the successor comes from the filtered rail only`
* `the successor walks past a run of saved groups`

### TV-tester med D-pad (`GroupFavoriteOrderTest`, 6 nya)

| Test | Vad det låser |
| --- | --- |
| `saving live groups in a row keeps the focus on the next unsaved one` | Tre OK i rad utan D-pad: fokus lämnar den sparade stjärnan, landar på nästa grupps stjärna, listan sorteras om vid varje steg; sista gruppen behåller fokus; till slut alla tre sparade |
| `the last group keeps the focus and OK again takes the star back` | Sista gruppen i leverantörsordningen + avfavoritmarkering (ångra) – fokus stannar på samma stjärna, ordningen går tillbaka |
| `an already saved group is skipped when the focus moves on` | Förvald favorit i mitten hoppas över |
| `the group filter decides which group follows` | Filter `T` gömmer UK: fokus kan aldrig landa på en dold rad; nästa i den filtrerade ordningen tar fokus |
| `a movie group star moves the focus on inside the movies only` | Filmer: ACTION sparas → ACTION först, fokus på DRAMA; DRAMA sparas → fokus stannar (sista), ordning `ACTION, DRAMA, KOMEDI` |
| `a series group star moves the focus on inside the series only` | Serier: DRAMA sparas → DRAMA först, fokus på KOMEDI; KOMEDI sparas → fokus stannar, ordning `DRAMA, KOMEDI, DOKUMENTÄR` |

Varje TV-test kontrollerar **både** lagrat favorites-set, **faktisk fokusstatus**
(`SemanticsProperties.Focused` via `waitForFocus`) och **listordning** (`getBoundsInRoot().top`), och
flera av dem asserterar dessutom att den sparade stjärnan *inte* längre har fokus.

## 4. Verifiering

| Kommando | Resultat |
| --- | --- |
| `testDebugUnitTest --tests "…library.GroupOrderTest" --tests "…ui.GroupFavoriteOrderTest"` | `BUILD SUCCESSFUL in 23s`, 28 tester, 0 failures |
| `testDebugUnitTest` (hela sviten, körd detached med logg pga. 5-minutersgränsen) | `BUILD SUCCESSFUL in 5m 39s` |
| Aggregering av `app/build/test-results/testDebugUnitTest/TEST-*.xml` | `classes=109 tests=910 failures=0 errors=0 skipped=0` |

Före denna fas: 895 tester. Nu 910 (+15: 9 enhetstester, 6 TV-tester). Inga befintliga tester är
borttagna, omskrivna eller försvagade – `GroupOrderTest` 16/16, `GroupFavoriteOrderTest` 12/12,
`GroupFavoritesTest` 7/7 (pillen), `MobileGroupFavoriteTest` 8/8 (mobilen).

## 5. Egen granskning

* **Fel jag rättade under arbetet:** två första utkast av ordningsassertionerna antog att det senast
  sparade ledet leder railen. Så är det inte: den sparade halvan behåller leverantörens ordning, så
  efter två sparade grupper är ordningen `MTI MALTA, SWEDEN SPORT, UK`. Testerna asserterar nu det
  faktiska, avsedda beteendet (och film/serie-testen sparar den **mellersta** gruppen först, så att
  både omflyttningen och fokussteget syns i samma test).
* **Fokusmål per namn, inte index:** `pendingStarFocus` bär ett namn som `LaunchedEffect` slår upp i
  den *nya* ordningen; ingen plats beräknas före eller efter omflyttningen.
* **Lazy-listor:** efter ett sparande scrollar railen målraden till toppen, vilket kan göra raden ovanför
  okomponerad. Testerna scrollar därför explicit (`live_groups` / nya `category_groups`) innan de
  jämför positioner – annars mäter de inget.
* **Pillen** har fortfarande `pendingPillFocus` och behåller fokus; de två vägarna är ömsesidigt
  uteslutande i samma `LaunchedEffect` (`starName ?: pillName`).
* **Enda tillägget utöver ren logik:** `testTag("category_groups")` på katalograilens `LazyColumn`
  (motsvarar `live_groups` som redan fanns). Ingen layout, inget beteende, ingen ny publik yta.

## 6. Begränsningar

* Ingen APK är byggd och inget är kört på emulator eller enhet: beteendet är verifierat i
  Robolectric/Compose-tester på `sv-w1280dp-h720dp` med riktiga D-pad-händelser, inte visuellt på TV.
* Hela sviten kan inte köras i ett enda kommando inom 5-minutersgränsen i den här miljön; den kördes
  detached med logg (`/tmp/full-suite.log`) och resultatet lästes ur Gradle-JUnit-XML.
* Inget är committat eller pushat; `git status` visar de fem ändrade filerna plus den nya
  inventeringen/rapporten.

## 7. Nästa steg – väntar godkännande

Inget mer görs förrän du säger till. Rimliga nästa steg: granska diffen, eventuellt köra en
emulator-/skärmkontroll av fokuskedjan, och därefter (efter separat godkännande) version, commit,
push, APK och publicering.
