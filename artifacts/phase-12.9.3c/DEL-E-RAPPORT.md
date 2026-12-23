# Fas 12.9.3C del E – falsk fokusförflyttning (V3)

## Rotorsak

Varje D-pad-riktningsknapp på laddningsvyn satte `focusLeftLoading = true`, utan att kontrollera
om fokus faktiskt flyttade. Flaggan betyder "användaren har valt en annan kontroll", så
återställningen ställdes in även när inget hade hänt. Då fanns ingen fokusägare kvar när
laddningsvyn försvann, och fokus föll till Home – samma symptom som V3 skulle bort från.

Mätt i del D:s kontrollprov: RIGHT och DOWN blockerade återställningen och slutläget blev Home.
Utan knapptryckning gick fokus tillbaka till Update now.

## Lösning

`svar`-flaggan sätts fortfarande direkt vid tangenten (den kommer före fokussystemet), men två
saker avgör nu om flytten var verklig:

1. **En frame senare** läses `loadingFocused`. Har laddningsvyn fortfarande fokus har ingen
   flytt skett, och flaggan går ner igen. En räknare (`focusMovePresses`) avgör vilket tryck
   kontrollen hör till, så en gammal kontroll aldrig rör en senare flytt eller en ny uppdatering.
2. **Verklig fokusförlust** i `onFocusChanged` sätter flaggan, men bara när vyn *hade* fokus
   (`hadFocus`) och nedladdningen pågår (`currentState is Loadable.Loading`). Det fångar en
   flytt som fokussystemet löser sent, och det hoppar över den förlust som uppstår när vyn lämnar
   trädet (då är svaret redan inne och state är inte längre Loading).

Ny uppdatering och Try again nollställer flaggan som förut. Ingen nätverks- eller kataloglogik är
ändrad.

## Mätt ordning på enheten

Loggrader (tillfälliga, borttagna i slutlig kod):

```
keyDown            (onPreviewKeyEvent, flaggan sätts)
focusChanged       LEFT/UP: +6 ms      DOWN (ett prov): +711 ms
frameCheck         +22…140 ms (en frame)
```

Slutsats: tangenten kommer först, den verkliga flytten kommer i samma sändning (några ms) eller
ibland en bit senare (711 ms), och frame-kontrollen ligger efter båda i normalfallet. Därför
behövs båda signalerna. Ingen godtycklig tidsfördröjning används – bara `withFrameNanos`.

## Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | `focusMovePresses`, frame-kontrollen i `LaunchedEffect(focusMovePresses)`, verklig fokusförlust i `onFocusChanged` med `hadFocus` + `currentState`-vakt, `rememberUpdatedState(state)`. |
| `app/src/test/java/com/northstream/tv/ui/LiveRefreshFocusTest.kt` | 5 nya tester (17 totalt i klassen). |
| `artifacts/phase-12.9.3c/del_e_device.py` | Emulatorhjälp för scenarierna (verktyg, inte produktionskod). |

V1, V2, V4, V6, V5, V7 och V8 är orörda.

## Tester

`LiveRefreshFocusTest`: 17 tester, 0 fel. Nya:

* `aRightPressThatMovesNothingStillReturnsTheFocusToTheButton`
* `aDownPressThatMovesNothingStillReturnsTheFocusToTheButton`
* `pressesThatMoveNothingDoNotHideALaterMove`
* `twoPressesInTheSameFrameKeepTheRealMove`
* `aNewDownloadDoesNotInheritTheMoveFlag`

Mutation: med frame-kontrollen avstängd faller 3 av de nya testerna (RIGHT, DOWN, ny uppdatering).
De befintliga testerna för ingen tangent, LEFT, UP, misslyckad nedladdning och upprepade
nedladdningar är gröna.

Hela sviten: **119 klasser, 1021 tester, 0 failures, 0 errors, 0 skipped** (11m07s). Del D: 1016.
V1/V2/V4/V6-klasserna gröna: `LiveGroupStarFocusTest` 8, `LiveFocusPathTest` 10,
`PlayerCloseAccessibilityTest` 17.

## Emulator (1920×1080@320, slutlig kod)

Mock med fördröjning så att laddningsvyn hinner få fokus.

| Scenario | Startfokus | Efter tangent | Slutligt fokus |
| --- | --- | --- | --- |
| Ingen tangent | Update now | – (laddningsvyn) | **Update now** |
| RIGHT (1) | Update now | laddningsvyn | **Update now** |
| RIGHT (2) | Update now | laddningsvyn | **Update now** |
| DOWN (1) | Update now | laddningsvyn | **Update now** |
| DOWN (2) | Update now | laddningsvyn | **Update now** |
| LEFT | Update now | Favorites | **Favorites** (kvar) |
| UP | Update now | Home | **Home** (kvar) |

Skärmbilder: `screens/j-none.png`, `screens/i-right.png`, `screens/i-down.png`,
`screens/i-left.png`, `screens/j-up.png`.

Anmärkning: RIGHT och DOWN flyttade inte fokus i dessa körningar. I ett tidigare prov (samma kod)
gick DOWN till Home efter 711 ms; den flytten respekteras nu av fokusförlust-signalen i stället
för att ångras.

Enstaka gånger visade `uiautomator`-dumpen en stjärna som "fokuserad" medan Compose behöll fokus
på laddningsvyn. Compose-loggen och skärmbilden är avgörande där, och de visar laddningsvyn.

## Git

HEAD `328a1a0`. Ingen commit, ingen push, ingen release, ingen versionsändring.
