# Fas 12.9.3C del D – sista fokusverifieringen (skrivskyddad)

Ingen produktionskod och ingen testfil är ändrad. Endast mätning på emulatorn och läsning av
koden. Endast granskningsverktyg (mockens `MOCK_DELAY`) är använt.

## Svar i korthet

**Ja.** Varje riktningsknapp på laddningsvyn sätter flaggan, även när fokus inte flyttas. Trycker
användaren RIGHT eller DOWN på laddningsvyn händer ingenting på skärmen, men återställningen
blockeras. När uppdateringen är klar finns ingen fokusägare kvar och fokus faller till Home. Det
är samma symptom som V3 skulle bort från.

## Kodgranskning

`LivePane.kt` rad 430–441, på laddningsvyns fokusnod:

```kotlin
.onPreviewKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown && event.key.isDpadDirection()) {
        focusLeftLoading = true
    }
    false
}
```

* Flaggan sätts av **varje** piltangent. Det finns ingen kontroll av om fokus faktiskt flyttade.
* `isDpadDirection()` (rad 1938) räknar de fyra pilarna, inget annat.
* Effekten återställer bara om `!focusLeftLoading` (rad 406). En tangent utan förflyttning
  blockerar alltså återställningen, och då finns ingen som tar fokus när laddningsvyn försvinner.
* Nollställning sker på två ställen: ny uppdatering (rad 494) och Try again (rad 458), samt när
  laddningsvyn får fokus igen (rad 432). En ny uppdatering ärver alltså **inte** en gammal flagga.

## Mätning på emulatorn (1920×1080@320, mock med fördröjning)

| Tangent | Flyttar fokus? | Var fokus hamnade | Slutligt fokus |
| --- | --- | --- | --- |
| LEFT | Ja → Favorites i railen | Favorites `[6,514][447,614]` | **Favorites** (kvar, 30 s) |
| UP | Ja → Home i railen | Home `[6,148][447,248]` | **Home** (kvar, 30 s) |
| RIGHT | Nej | laddningsvyn `[212,127][1872,1040]` | **Home** (fel: återställningen blockerad) |
| DOWN | Nej | laddningsvyn | **Home** (fel: återställningen blockerad) |
| Ingen tangent | – | laddningsvyn | **Update now** (korrekt) |

RIGHT och DOWN mättes med lyckad nedladdning: skärmbilden visar raderna tillbaka
("28 of 28 channels · fetched 9 Dec 18:07", knappen "Update now") och fokus på Home.
Skärmbild: `screens/e-down-end.png`. RIGHT-mätningen: `screens/e-right-end2.png`.

LEFT och UP är mätta i del D (två körningar för LEFT), och "ingen tangent" är mätt två gånger i
del D, där fokus gick tillbaka till Update now.

## Varför det blir Home

Laddningsvyn är den enda fokusnoden i innehållet. När den tas bort måste Compose välja en
närliggande nod, och det blir Home i railen. Utan återställning står fokus där resten av tiden.

## Bedömning: är `onFocusChanged` en säkrare signal?

Ja i princip, men bara med ett skydd. `onFocusChanged` beskriver verklig fokus, inte en gissning.
Problemet är att samma återkallelse ("inte fokuserad") kommer både när användaren flyttar fokus
och när noden tas bort ur kompositionen. Utan skydd skulle den andra händelsen se ut som en
användarflytt och blockera återställningen i det vanliga fallet – alltså motsatt fel.

Två säkra varianter:

1. **Bekräfta efter en bildruta.** Sätt en "möjlig flytt" på tangenten och kontrollera nästa
   bildruta om `loadingFocused` fortfarande är sant. Är den det flög ingen flytt och flaggan
   nollställs. Då räknas bara en verklig förflyttning.
2. **Riktig fokusförlust med skydd.** Sätt flaggan i `onFocusChanged` när `isFocused` blir falskt,
   men bara om nedladdningen pågår och noden fortfarande är kvar i trädet. Det kräver en
   `DisposableEffect`-flagga eller motsvarande, och ordningen mellan borttagning och återkallelse
   måste mätas innan den litas på.

Alternativ 1 är minst och rör bara den egna filen.

## Risk i nuvarande lösning

* **Fokusförlust vid RIGHT/DOWN.** En oavsiktlig pil på laddningsvyn kostar fokus: det hamnar på
  Home när uppdateringen är klar. Risken är störst vid långsam server, då vyn står kvar länge.
* Ingen risk för fokusstöld: användarens egen flytt respekteras fortfarande.
* Ingen ärvd flagga mellan uppdateringar.

## Git

Ingen ändring i `app/src`. HEAD `328a1a0`. Ingen commit, ingen push, ingen release.
