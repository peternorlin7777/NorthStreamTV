# Fas 12.9.3C del C – kompletterande fokusverifiering (skrivskyddad)

Ingen kod och ingen testfil är ändrad. Endast mätning på emulatorn och läsning av koden.
Mockens fördröjning (`MOCK_DELAY`) och ett mätskript är verktyg, inte appkod.

## Fråga

Vad händer om användaren själv flyttar fokus bort från laddningsvyn innan uppdateringen är klar?

## Svar i korthet

Fokus **tvångsflyttas tillbaka till Update now** när uppdateringen är klar, även om användaren
själv har flyttat fokus till en annan kontroll. Det gäller både lyckad och misslyckad
uppdatering, och det upprepas vid varje ny uppdatering.

## Mätning på emulatorn (1920×1080@320, `MOCK_DELAY=3`)

### LEFT under pågående hämtning

| Steg | Handling | Fokus |
| --- | --- | --- |
| 1 | Före OK | Update now `[202,398][638,498]` |
| 2 | OK | LOADING… / Fetching live channels from the server… `[212,127][1872,1040]` |
| 3 | LEFT | Favorites / 4 `[6,514][447,614]` – användarens eget mål |
| 4 | t=1…10 s | Favorites / 4 (ligger kvar) |
| 5 | t=11 s, hämtningen klar | **Updating…** `[202,430][638,530]` – fokus flyttat tillbaka |

Samma sak uppmättes två gånger (första körningen med `MOCK_DELAY=2`: Favorites i 10 s, sedan
Update now i 30 s). Skärmbilder: `screens/v3v-fail-away.png` (Favorites markerad medan
laddningsvyn visas) och `screens/v3v-LEFT-end.png` (Update now markerad efteråt).

### UP under pågående hämtning

| Steg | Handling | Fokus |
| --- | --- | --- |
| 1 | OK | laddningsvyn har fokus |
| 2 | UP | Home `[6,148][447,248]` |
| 3 | t=1…11 s | Home |
| 4 | t=12 s, klart | **Update now** `[202,430][638,530]` |

### DOWN

DOWN flyttade fokus till TV Guide `[207,518][419,618]`, och fokus **stannade** där i 14 s. I det
läget hade hämtningen redan hunnit bli klar: vid trycket stod knappen på "Updating…", alltså var
kolumnen redan tillbaka och återställningen redan gjord. Användarens eget hopp kom efteråt och
rördes inte. Det visar att tvångsflytten sker vid själva övergången, inte senare.

Noterats: i en körning svaldes LEFT direkt när laddningsvyn dök upp (fokus låg kvar på knappen i
några hundra millisekunder). Fokus var då aldrig på laddningsvyn, så inget tvång inträffade.

### Misslyckad uppdatering (mocken stoppad mitt i hämtningen)

| Steg | Fokus |
| --- | --- |
| 1 | Update now |
| 2 | OK → laddningsvyn har fokus |
| 3 | LEFT → laddningsvyn (trycket kom i samma ögonblick som vyn dök upp) |
| 4 | mocken stoppad, t=1…28 s | Update now `[202,398][638,498]` |

Hämtningen föll, de sparade raderna kom tillbaka och fokus låg på Update now. Ingen Home, ingen
förlorad fokus. Try again-panelen (`Loadable.Failed`) nåddes inte, eftersom en misslyckad
uppdatering med sparade rader går tillbaka till `Loadable.Ready`. Ett nytt tryck fungerar.

### Upprepat försök

Andra och tredje uppdateringen beter sig likadant: LEFT under hämtningen → användarens mål, sedan
tvångsflytt tillbaka när svaret kommer. Flaggan `refocusAfterRefresh` sätts till `false` efter
återställningen och till `true` igen vid nästa tryck, så mönstret upprepas.

## Kodgranskning

`LivePane.kt`, kring rad 376:

```kotlin
LaunchedEffect(state, refresh.busy, refocusAfterRefresh) {
    if (!refocusAfterRefresh) return@LaunchedEffect
    when (state) {
        Loadable.Loading -> loadingFocus.requestFocusWhenReady()
        is Loadable.Ready -> {
            refreshFocus.requestFocusWhenReady()
            refocusAfterRefresh = false
        }
        is Loadable.Failed -> {
            retryFocus.requestFocusWhenReady()
            refocusAfterRefresh = false
        }
    }
}
```

1. **När anropas `requestFocus`?** Effekten körs när `state`, `refresh.busy` eller flaggan
   ändras. `requestFocus` sker på övergången till `Loading`, till `Ready` och till `Failed`.
   `requestFocusWhenReady` försöker i flera bildrutor, så den kan vinna en kapplöpning mot ett
   snabbt tangenttryck.
2. **Återställs fokus ovillkorligt?** Ja. Villkoret är bara `refocusAfterRefresh`, som betyder
   "användaren startade uppdateringen". Det finns inget villkor om var fokus ligger just nu.
3. **Kan lösningen skilja på de två fallen?** Nej. `loadingFocused` finns, men sätts av
   `onFocusChanged` och används bara för att rita ringen. Det finns inget `if (loadingFocused)`
   före `requestFocusWhenReady()`.
4. **Misslyckat och upprepat:** samma ovillkorliga väg. `Failed` ger fokus till Try again även om
   användaren står någon annanstans. I praktiken nås `Failed` bara när det inte finns sparade
   rader; med rader blir det `Ready` och fokus går till knappen.

## Risk

* **Fokusstöld.** En användare som öppnar Favorites, Home eller en kanal medan en långsam
  hämtning pågår kastas tillbaka till Update now när svaret kommer. Det motsäger principen att
  appen inte ska flytta fokus från ett mål som användaren själv har valt.
* Risken är störst vid långsam server, vilket är just när användaren hinner navigera.
* Ingen risk för fokusförlust: fokus finns alltid på en namngiven nod.

## Möjlig rättning (inte gjord, ingen kodändring tillåten)

Spara vilken nod som hade fokus när uppdateringen startade, och återställ bara om fokus
fortfarande ligger kvar på laddningsvyn, till exempel:

```kotlin
is Loadable.Ready -> {
    if (loadingFocused) refreshFocus.requestFocusWhenReady()
    refocusAfterRefresh = false
}
```

Samma villkor behövs för `Failed`. Villkoret ska även täcka kapplöpningen: sätt flaggan till
`false` så snart fokus lämnar laddningsvyn (`onFocusChanged`), så att en sen återställning inte
kan ske.
