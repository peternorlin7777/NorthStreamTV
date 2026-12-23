# Fas 12.9.3C del A – V1 och V4

Godkänd omfattning: endast V1 (gruppfavoriternas fokus) och V4 (playback failed-overlayn).
V2, V3, V5, V6, V7 och V8 är orörda. Ingen version, applicationId eller signering är ändrad.
Ingen commit, push eller release.

## 1. Ändrade filer

| Fil | Ändring |
|-----|---------|
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | `groupRowOffset` är nu 2 på båda ställena (rad 237 och 531). Kommentarerna beskriver att båda layouterna har två listposter före grupperna. Ingen ändring av sorteringsordningen, ingen ändring av `focusAfterGroupStar`. |
| `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt` | Ny `backFocus`. Felpanelens knappar namnger varandra: Try again (UP → X, DOWN → Back, LEFT/RIGHT → sig själv) och Back (UP → Try again, DOWN/LEFT/RIGHT → sig själv). X:en får `down = retryFocus` bara när ett fel visas. X:ens `canFocus`, etikett, klick och semantik är oförändrade. |
| `app/src/test/java/com/northstream/tv/ui/LiveGroupStarFocusTest.kt` | Ny fil. 8 regressionstester för V1. |
| `app/src/test/java/com/northstream/tv/ui/PlayerCloseAccessibilityTest.kt` | 4 nya tester för V4. `FailingEngine.fail()` har fått parametern `candidateCount` (standard 1) så ett nytt fel kan skickas. |

Varför V1 var fel: LazyColumn har två poster före grupperna i båda layouterna – filterfältet
och `AllGroupsAndFavorites` (som är **en** post med två rader), respektive kontrollposten och
posten med kanalknappar/filter/Alla+Favoriter. `scrollToItem(index + 3)` hamnade därför en rad
för långt ned, och den rad som fick fokus låg ovanför railens vy.

## 2. Testresultat

Hela sviten (`./gradlew :app:testDebugUnitTest`): **994 tester, 0 fel, 117 klasser**
(var 981 tester i 12.9.3B).

Nya tester:

| Klass | Antal | Resultat |
|-------|-------|----------|
| `LiveGroupStarFocusTest` | 8 | alla gröna |
| `PlayerCloseAccessibilityTest` | 17 (4 nya) | alla gröna |

`LiveGroupStarFocusTest` mäter den fokuserade stjärnans bounds mot railens (`live_groups`)
bounds vid markering, avmarkering, sista gruppen och två markeringar i rad, vid 1,0×, 1,5× och
2,0× text.

Kontroll att testet har tänder: med det gamla värdet (`groupRowOffset = 3`) faller alla 8 tester,
till exempel:

```
markingKeepsTheFocusedStarInTheRailAtNormalText
  Expected exactly '1' node but could not find any node that satisfies:
  (TestTag = 'live_group_star_Grupp 02')
```

Stjärnan för nästa grupp fanns alltså inte ens i den composerade listan – den hade scrollats
bort. Med `2` är alla gröna.

Nya V4-tester: `down from try again reaches back and up comes back`,
`left and right stay on the focused panel button`,
`the close button leads into the panel and the panel leads back`,
`the focus stays in the panel when the error is reported again`,
`a failed retry keeps the panel focused`.

## 3. Emulatorresultat (1920×1080@320)

### V1

| Textstorlek | Steg | Fokus efter OK | Ring syns |
|--------------|------|----------------|-----------|
| 1,0× | avmarkera Kategori 08 | Kategori 08:s stjärna `[528,756][624,848]` | ja |
| 1,0× | markera Kategori 08 | Kategori 10:s stjärna `[528,840][624,932]` (nästa ostjärnade) | ja |
| 1,0× | avmarkera sista gruppen Kategori 14 | Kategori 14:s stjärna `[528,916][624,1012]` | ja |
| 1,5× | avmarkera Kategori 08 | Kategori 08:s stjärna `[528,626][624,722]` | ja |
| 2,0× | avmarkera Kategori 09 | Kategori 09:s stjärna `[528,360][624,456]` | ja |

Railens vy vid 1,0× är `[212,760][628,1040]`. Före rättelsen låg fokus på `[528,712][624,756]`,
alltså ovanför vyn och utan ring. Skärmbilder: `screens/v1-10x-unmark.png`,
`v1-10x-mark.png`, `v1-10x-last.png`, `v1-15x.png`, `v1-20x.png`.

### V4

Uppspelningsfel framkallades genom att spela en kanal som mocken inte levererar:

- När felet kommer tar panelen fokus direkt: `Try again` `[851,618][1069,718]`.
  Före rättelsen låg fokus på `Close playback`.
- DOWN → `Back` `[880,730][1041,830]`.
- DOWN igen → `Back` (stannar kvar, ingen återvändsgränd).
- UP → `Try again`. UP igen → `Close playback` (X:en).
- DOWN från X:en → `Try again`.
- RIGHT och LEFT på `Try again` → stannar på `Try again` (inget fokus tappas).
- OK på `Try again` → nytt försök. När det misslyckas igen är fokus tillbaka på `Try again`.
- Ring syns tydligt på båda knapparna (skärmbilder `v4-try-again.png`, `v4-back.png`,
  `v4-second-failure.png`).
- Touch: tryck på `Try again` startar ett nytt försök, tryck på X:en stänger spelaren.

### Telefon

Ingen telefon-emulator finns i miljön. Telefonens touch-väg täcks av de befintliga Robolectric-
testerna med telefonmått (`sv-w411dp-h891dp`, `touchFirst = true`): X:en stänger, `Try again`
startar ett nytt försök och `Back` stänger. Alla är gröna. X:ens semantik är oförändrad: en
namngiven klickbar nod med samma `contentDescription` (testet `the close button is exactly one
named node with the click action`).

## 4. Git-status

```
 M app/src/main/java/com/northstream/tv/ui/library/LivePane.kt
 M app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt
?? app/src/test/java/com/northstream/tv/ui/LiveGroupStarFocusTest.kt
```

`app/src/test/java/com/northstream/tv/ui/PlayerCloseAccessibilityTest.kt` är fortfarande en
otrackad fil från 12.9.3B; de nya testerna ligger i den. Övriga `M`-filer i worktreen kommer från
12.9.3B och är orörda av det här steget.

Ingen commit, ingen push, ingen APK-release.
