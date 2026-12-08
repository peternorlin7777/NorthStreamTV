# Fas 12.8.1 – Inventering: TV-fokus efter favoritmarkering av grupp

**Typ:** read-only inventering och förslag. Ingen produktionskod, inga tester, inga versioner, ingen
APK, ingen commit eller push är gjorda.

**Status:** godkänd och implementerad – se `docs/phase-12.8.1-report.md`.

**Kort slutsats:** fokus flyttar med den favoritmarkerade gruppen därför att railen *uttryckligen*
ber om det: klicket sätter `pendingStarFocus = category` (den grupp som just trycktes) och en
`LaunchedEffect` scrollar till och fokuserar samma namn efter att listan sorterats om. Åtgärden är
liten och lokal: räkna fram **nästa icke-favoritgrupp i leverantörens ordning** med en ren funktion
och sätt `pendingStarFocus` till *det* namnet i stället – men bara när stjärnan **läggs till**. Det
behövs ingen ny lagring, ingen ny arkitektur, ingen ny sträng och ingen ändring i mobilversionen.
Befintliga tester förblir gröna; beteendet låses med nya tester i `GroupOrderTest` och
`GroupFavoriteOrderTest`.

---

## 1. Nuläge: kedjan som flyttar fokus

Både Live-TV:s gruppkolumn och katalogernas grupprail (Filmer och Serier) är byggda på samma mönster.
Stjärnan är ett **eget D-pad-stopp** bredvid gruppraden, med en delad `FocusRequester` per rail:

| Steg | Live-TV (`LivePane.kt`) | Filmer/Serier (`CatalogPane.kt`) |
| --- | --- | --- |
| 1. Ordning | `orderGroups(categoryFilter.matches, GroupScope.LIVE, favorites)` → `orderedGroupNames` (rad 172–175), skickas som `categories` till `LiveGroupColumn` (rad 369) | `orderGroups(categoryFilter.matches, groupScope, favorites)` → `orderedGroupNames` (rad 148–150), skickas som `categories` till `CategoryColumn` (rad 250) |
| 2. Stjärnans klick | `pendingStarFocus = category; onToggleFavorite(groupKey.key)` (rad ~727–733) | `pendingStarFocus = category; onToggleGroupFavorite(groupKey.key)` (rad ~893–899) |
| 3. Återställning | `LaunchedEffect(favorites, categories, pendingStarFocus, pendingPillFocus)` (rad 515–532) | samma effekt (rad 719–735) |
| 4. Fokus | `categories.indexOf(name)` → `listState.scrollToItem(index + 3)` → `starFocus.requestFocusWhenReady()` | `categories.indexOf(name)` → `categoryState.scrollToItem(index + 2)` → `starFocus.requestFocusWhenReady()` |
| 5. Fokusägare | `starFocus` sätts bara på den rad där `pendingStarFocus == category` (rad 730–732) | samma (rad 898–900) |

Railsens `LazyColumn` använder **gruppnamnet som nyckel** (`items(categories, key = { it })`), så en
rad behåller sin identitet när listan sorteras om. Det är därför fokus kan följa en grupp till dess nya
plats överst – och det är också den mekanism som gör den föreslagna lösningen möjlig utan nya
komponenter.

## 2. Rotorsak

`orderGroups` är stabil: favoriter först, leverantörens ordning bevarad inom båda halvorna. Den enda
som *väljer* fokusmål är klicket, och det väljer fel mål med flit:

```
pendingStarFocus = category        // = gruppen som trycktes, inte nästa grupp
```

Efter `onToggleFavorite` ligger den gruppen först i `categories`, så effekten scrollar till index 0 och
sätter fokus på samma stjärna – nu högst upp. Fokus är alltså inte "trasigt", det följer bara den
grupp användaren just lämnade. För att favoritmarkera nästa grupp måste hen därför D-pad:a ner genom
hela listan igen. Ju fler grupper som markeras, desto längre blir varje steg – precis den
tidsåtgång användaren beskriver.

## 3. Varför mobilversionen redan fungerar – och inte får ändras

Mobilens gruppchips (`MobileFilterChip`, `MobileComponents.kt:440`) är **touch-only**: stjärnan ligger
inuti chipet (`onToggleStar`, rad 459–466), chipet har en `LazyRow` med namn som nyckel
(`MobileLiveScreen.kt:206`, `MobileCatalogScreen.kt:296`) och det finns **ingen `FocusRequester` och
ingen fokusåterställning i mobilens grupprailer alls**. När chipet flyttas till början av raden följer
inget fokus med – fingret står kvar på nästa chip. Mobilen har alltså inget problem att lösa, och
eftersom lösningen nedan bara rör de två TV-kompositerna (`LivePane.kt`, `CatalogPane.kt`) förblir
mobilens kod, dess `orderGroups`-anrop och dess beteende exakt oförändrade.

## 4. Ett problem, tre områden, en lösning

Live, Filmer och Serier delar två kompositer och en ordningsfunktion:

* Live → `LiveGroupColumn` i `LivePane.kt`
* Filmer → `CategoryColumn` i `CatalogPane.kt`, `groupScope = GroupScope.MOVIES`
* Serier → `CategoryColumn` i `CatalogPane.kt`, `groupScope = GroupScope.SERIES`

Därför räcker **en gemensam ren funktion i `GroupOrder.kt`** plus **två identiska anrop** (ett per
rail). Ingen separat lösning per område behövs, och scopen ingår redan i nyckeln
(`group:<scope>|<namn>`), så ett Live-stjärnmärke kan aldrig påverka film- eller serierailen.

## 5. Rekommenderad minimal lösning

**Ny ren funktion** i `GroupOrder.kt`, direkt bredvid `orderGroups`:

```kotlin
/**
 * Gruppen som ska ta över fokus efter att [justStarred] favoritmarkerats: nästa grupp i
 * leverantörens ordning som ännu inte är favorit, eller null när inget återstår efter den.
 *
 * Namnet är identiteten (samma nyckel som lagringen), aldrig listindex: railen sorteras om
 * mellan klicket och fokuseringen.
 */
internal fun nextGroupToStar(
    providerOrder: List<String>,
    scope: GroupScope,
    justStarred: String,
    favorites: Set<String>,
): String? {
    val start = providerOrder.indexOf(justStarred)
    if (start < 0) return null
    for (index in start + 1 until providerOrder.size) {
        val name = providerOrder[index]
        val key = groupFavoriteKey(scope, name) ?: continue
        if (!favorites.contains(key)) return name
    }
    return null
}
```

**Två anrop** (samma form i båda railerna; `providerOrder` är den redan filtrerade
leverantörsordningen `categoryFilter.matches`, som railen får som ny parameter):

```kotlin
onClick = {
    val starred = favorites.contains(groupKey.key)
    pendingStarFocus = if (starred) {
        // Att ta bort en stjärna är en ångra-handling: fokus stannar på samma grupp.
        category
    } else {
        // Nästa grupp som ännu inte är favorit, annars dagens beteende (samma grupp).
        nextGroupToStar(providerOrder, groupScope, category, favorites.asSet()) ?: category
    }
    onToggleGroupFavorite(groupKey.key)
}
```

Scroll- och fokusmekanismen (steg 3–5 ovan) återanvänds **oförändrad**: `pendingStarFocus` bär
fortfarande ett *namn*, effekten slår upp det i den nya ordningen och `requestFocusWhenReady` retrar
över 15 frames. Enda skillnaden är vilket namn som läggs i `pendingStarFocus`.

Omfattning: ca 10 rader i `GroupOrder.kt`, en ny parameter + ca 8 rader per rail. Inga nya strängar,
ingen ändring i `FavoritesStore`, `GroupKey`, `orderGroups`, `GroupFavoriteStar` eller `GroupSavePill`.

## 6. Kantfall och beslut

| Fall | Förslag | Motiv |
| --- | --- | --- |
| Nästa grupp finns och är ej favorit | fokus flyttas dit | kravet; upprepade OK trycker igenom listan |
| Nästa grupp är redan favorit | hoppas över, nästa icke-favorit används | "nästa grupp som ännu inte har favoritmarkerats" |
| **Sista icke-favoritgruppen markeras** | inget nästa mål → `pendingStarFocus = category`, dvs. dagens beteende (fokus på stjärnan högst upp) | det finns inget kvar att markera; ett hopp bakåt i listan vore just den desorientering fixen ska ta bort. Alternativet "wrapa till första icke-favorit var som helst" förkastas: det flyttar fokus bakåt och kan bara inträffa när användaren markerar ur ordning |
| **Gruppen avfavoritmarkeras** | fokus stannar på samma grupps stjärna (dagens beteende), ingen förflyttning till nästa | borttagning är en ångra-handling; OK igen ska lägga tillbaka samma grupp |
| Gruppen finns inte i leverantörsordningen | `nextGroupToStar` returnerar null → samma grupp | kan bara ske vid ett filterbyte mitt i ett klick; ingen gissning |
| Grupp med tomt/blankt namn (ingen `GroupKey`) | hoppas över i sökningen | raden har ingen stjärna och kan inte favoritmarkeras, så den är inget giltigt fokusmål |
| Dubbletter av gruppnamn | kan inte uppstå: båda källorna gör `.distinct()` (`LivePane.kt:168`, `CatalogPane.kt:145`) före `orderGroups` | `key = { it }` kräver unika nycklar redan idag |
| Gruppfiltret är aktivt | "nästa" söks i den **filtrerade** ordningen (`categoryFilter.matches`), samma lista railen visar | fokus får aldrig landa på en rad som filtret dolt |
| **Spara-pillen** (`GroupSavePill`) | **ändras inte** – fokus återgår till pillen | pillen är en på/av-växlare under den valda gruppen: `GroupFavoritesTest` låser att OK två gånger i rad lägger till och sedan tar bort samma grupp. Flyttades fokus efter pillen skulle andra OK markera en *annan* grupp. Den som vill markera många grupper använder stjärnorna, och det är den kedja kravet beskriver |
| Vald grupp (`uiState.category`) | orörd; favoritmarkering väljer fortfarande inget | oförändrad semantik (befintliga tester) |

## 7. Filer som behöver ändras

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/library/GroupOrder.kt` | ny `nextGroupToStar(...)` (ren funktion, ingen Compose-beroende) |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | ny parameter `providerOrder` till `LiveGroupColumn` (`= categoryFilter.matches` vid anropet, rad 366–375) + fokusval i stjärnans `onClick` |
| `app/src/main/java/com/northstream/tv/ui/library/CatalogPane.kt` | ny parameter `providerOrder` till `CategoryColumn` (`= categoryFilter.matches`, rad 249–...) + fokusval i stjärnans `onClick` (gäller både Filmer och Serier) |
| `app/src/test/java/com/northstream/tv/ui/library/GroupOrderTest.kt` | enhetstester för `nextGroupToStar` |
| `app/src/test/java/com/northstream/tv/ui/GroupFavoriteOrderTest.kt` | TV-tester för fokuskedjan i Live, Filmer och Serier |
| `docs/phase-12.8.1-report.md` | rapport när implementationen är klar (fasen efter godkännande) |

**Rörs inte:** `MobileLiveScreen.kt`, `MobileCatalogScreen.kt`, `MobileComponents.kt` (mobilen),
`GroupFavoriteStar.kt`, `GroupSavePill.kt`, `CategoryRow`, `FavoritesStore`/`GroupKey`,
`orderGroups`, `LibraryScreen.kt`, `SortButton`, `SideNav`, spelare, versioner.

## 8. Testplan

### Enhetstester – `GroupOrderTest` (ren funktion, ingen Compose)

1. `[Svensk TV 1, Svensk TV 2, Svensk TV 3]`, inga favoriter, efter `Svensk TV 1` → `Svensk TV 2`
   (användarens exempel).
2. Efter `Svensk TV 2` med `Svensk TV 1` och `Svensk TV 2` favoriter → `Svensk TV 3`.
3. Redan favoritgrupp mellan två icke-favoriter hoppas över.
4. Sista gruppen i ordningen → `null` (fokus stannar kvar).
5. Gruppen finns inte i `providerOrder` → `null`.
6. Grupp med blankt namn hoppas över (ingen nyckel).
7. Filmnyckel räddar inte en Live-grupp och tvärtom (scope i nyckeln).
8. Filtrerad ordning: bara grupper i den skickade listan kan bli mål.

### TV-tester – `GroupFavoriteOrderTest` (Robolectric, `sv-w1280dp-h720dp`)

| Område | Test |
| --- | --- |
| Live | Tre grupper i leverantörsordning; fokus på första stjärnan; OK → första gruppen överst **och** fokus på andra gruppens stjärna (`live_group_star_<namn>`); OK igen → tredje stjärnan fokuserad. Kedjan bevisar "upprepade tryck utan att navigera tillbaka" |
| Live, sista | Markera sista gruppen: ingen nästa finns → fokus kvar på samma stjärna och listan sorterad som idag |
| Live, ångra | Efter en markering: OK på samma stjärna igen → gruppen tillbaka i leverantörsordning, fokus kvar på samma stjärna |
| Live, redan favorit emellan | Förvald favorit i mitten hoppas över: fokus landar på nästa *icke*-favorit |
| Live, gruppfilter | Filter som gömmer en grupp: fokus landar aldrig på en dold rad |
| Filmer | Samma kedja via `category_group_star_<namn>`, med `group:vod|`-nycklar; Live-favoriter får inte påverka |
| Serier | Samma kedja via `category_group_star_<namn>`, med `group:series|`-nycklar |
| Spara-pillen | Befintligt beteende låst: pillen behåller fokus och OK två gånger växlar samma grupp (ingen ny test behövs, men den ska köras som regressionsskydd) |
| Mobil | `MobileGroupFavoriteTest` oförändrad och grön (mobilen rörs inte) |

Alla nya TV-tester använder D-pad (`performKeyInput { pressKey(Key.DirectionCenter) }`) och
`waitForFocus(...)`, samma hjälpare som finns i filen idag.

## 9. Risker för befintlig fokus- och DPAD-hantering

1. **Fokus utanför railen.** `requestFocusWhenReady` retrar 15 frames; om målraden inte hunnit
   komponeras faller fokus tillbaka till Compose default. Risken är densamma som idag (samma effekt,
   samma scroll), men målet ligger nu en rad längre ner. `scrollToItem` körs före fokuseringen och
   komponerar målet, så risken bedöms som låg. Testerna måste assertera `Focused`, inte bara ordning.
2. **Scroll-hopp.** `scrollToItem(index + n)` sätter målraden överst i vyn, precis som idag. Vid
   upprepad markering vandrar vyn nedåt en rad per tryck. Det är avsiktligt och speglar dagens
   beteende, men ska synas i testet (ordning + fokus), inte bara i ögat.
3. **Klick-lambda och stale state.** `onClick` läser `favorites`/`categories` som snapshot-state och
   komponeras om när favoriterna ändras, så nästa klick räknar på färska data. Samma mönster som
   `LivePane` redan använder för kanalstjärnan (`rememberUpdatedState`), ingen ny mekanism.
4. **Två state-uppdateringar i samma frame.** `pendingStarFocus` och favoritändringen sätts i samma
   klick och landar i samma komposition; annars skulle requestern fästas på fel rad. Det är exakt
   dagens ordning och därför oförändrad risk.
5. **Pillen.** Eftersom pillen medvetet behåller dagens beteende finns två fokusvägar kvar i samma
   rail (`pendingStarFocus` / `pendingPillFocus`). De är ömsesidigt uteslutande i `LaunchedEffect`
   (`starName ?: pillName`) och ska förbli det – ett klick får bara sätta en av dem.
6. **Gruppfiltret.** Om användaren filtrerar samtidigt som hen favoritmarkerar kan målnamnet falla
   utanför `categories`; effekten hoppar då över fokuseringen (`index < 0`) och nollställer pending.
   Det är dagens skydd och ska behållas.
7. **Ingen påverkan på** `SideNav`, katalogrutnätet, posterväggens fokusåterställning
   (`FocusRestoreRequest`), guide, sök eller spelare: ändringen rör bara vilket namn som läggs i
   `pendingStarFocus` i de två grupprailerna.

## 10. Beslut som väntar godkännande

1. **Sista icke-favoritgruppen:** fokus stannar på den grupp som just markerades (dagens beteende)
   i stället för att wrappa bakåt till första icke-favorit.
2. **Avfavoritmarkering:** fokus stannar på samma grupp; ingen förflyttning till nästa.
3. **Spara-pillen:** behåller dagens fokusbeteende (på/av-växlare under vald grupp) medan
   stjärnorna får den nya kedjan.

Om något av dessa ska vara annorlunda ändras det i klicket respektive i `nextGroupToStar` innan
implementationen börjar – inget annat i förslaget påverkas.
