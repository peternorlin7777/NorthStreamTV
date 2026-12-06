# Fas 6 – Premiumdesign och genomgripande UI-ombyggnad

**Datum:** 2026-12-05
**Utgångspunkt:** commit `2914281` (oförändrad – inga commits gjorda)
**Status:** genomförd. 351/351 tester gröna, APK bygger, signaturen oförändrad.

---

## 1. Designspråket

Utgångsläget var inte tomt: appen hade redan en egen mörk "receiver"-estetik. Det som saknades var
**system**: färger, typografi, avstånd och former valdes på varje skärm för sig (13/14/15/17/18/21/
22/30 sp, noll/8/10/12/14/16 dp-radier, `Color(0xCC000000)` på ett ställe och `SurfaceDark` på ett
annat). Resultatet var att två skärmar som *såg* lika ut aldrig var exakt lika, och att en ändring
aldrig slog igenom överallt.

Nu finns tre nivåer, och allt annat läser dem:

```
Tokens.kt   färger · Space · Radius · Motion · gradienter
Type.kt     display · title · headline · section · cardTitle · body · caption · eyebrow · button · numeric
components  TvButton (3 varianter) · MediaCard · FocusableTile · NavPill · InfoPanel · GlassPanel
            PageHeader · AppBackdrop · StateViews · MetaChip · StatusBadge · ProgressTrack · StarButton
```

**Palett.** Deep ink-navy (`#060A11`) i stället för blågrått, tre ytnivåer (`SurfaceDark`,
`SurfaceRaised`, `SurfaceElevated`), en enda cyan accent (`#52D3F6`) med en djupare ton för
gradienter, och guld (`#FFC46B`) reserverat för betyg. Ingen ren svart eller vit: på en OLED-panel
ser `#000` ut som ett hål, och `#FFF` bländar i ett mörkt rum.

**Typografi.** En familj, nio steg, kontrast genom storlek/vikt/teckenspacing i stället för en andra
typsnitt. `eyebrow` (11 sp, versalt, spärrat) bär sektionsrubriker och "LIVE"; `display` (42 sp) bär
profilnamnet på hemskärmen; `numeric` (spärrade siffror) används för klockor och räknare så att
siffror inte hoppar när de ändras.

**Rörelse.** Fyra fasta tider (120/140/200/260 ms) i `Motion`. Fokus är det snabbaste – en D-pad ska
kännas direkt – och fokuslyftet är litet (1,035 för kort, 1,05 för knappar) eftersom en posterrad
som hoppar 8 % tappar läsbarheten.

**Material.** Två ytor: `SurfaceDark` för innehållskolumner och `Glass` (translucent + hårfin kant +
ljus toppkant) för flytande lager som spelarens kontrollbar, spårpanelen och dialogerna.

**Fokus som designspråk.** Fokus är den enda interaktionssignal som en TV-tittare navigerar efter,
så den är konsekvent överallt: varm yta → vit 2 dp-ring → litet lyft, i den ordningen, på varje
kort, knapp, rad och flik. Det är också därför "pill"-inversionen (vit pill, mörk text) behålls som
markerat/aktivt läge: den syns på fem meters håll och på både mörk yta och omslagsbild.

**En övergång, inte åtta.** Sektionsbyten fasar in sitt innehåll via `SectionFade`, som animerar
**ett** träd. En `Crossfade` hade legat nära till hands, men den håller två träd levande under
animationen – det duplicerar varje textnod och varje fokuserbart mål, vilket bryter fokusordning,
tillgänglighet och UI-tester. Det är därför sektionsbytet är en alfa-övergång, inte en korsning.

## 2. Före → efter, skärm för skärm

### Startsidan (TV)
**Före:** profilnamn 30 sp, två knappar, rader med 18 sp-rubriker och 152/210 dp-kort på en
gradientbakgrund som ritades lokalt i `LibraryScreen` (`HomeArtwork`).
**Efter:** riktig hero – varumärkes-kicker (`app_name`), profilnamn i `Type.display`, katalog-
sammanfattning i `Type.caption`, "▶ Live TV" som `PRIMARY` och "TV Guide" som `GHOST`; radrubriker i
`Type.section` med "Visa alla" som kompakt ghost-knapp; jämnare rytm (12 dp inom rad, 24 dp mellan
rader) och 168/240 dp-kort. Bakgrunden är nu appens gemensamma `AppBackdrop` (med `home_backdrop`-
taggen kvar), så hemskärmens artwork och övriga sektioner delar samma vinjettering.

### Live-TV
**Före:** gruppkolumn och kanallista i princip textrader; EPG-block som färgade rektanglar; tidslinje
med tunna etiketter.
**Efter:** gruppkolumnen har statusbadge ("PÅGÅR"), räknare och hämtningstid i `numeric`, hårlinje och
"TV-guide" som primär åtgärd; kanalraderna har större logo, kanalnamn i `Type.cardTitle` med grupp som
sekundärrad (skiljer likanamnade kanaler), aktiv kanal med accentband; programblocken är rundade med
accentram för pågående program och en 2 dp progress; tidslinjen har datum/tid i `eyebrow`,
halvtimmesetiketter, hårlinje och en tydlig "nu"-linje med markör. Kanalinfon har logoyta på panel,
programtitel i `Type.headline`, tidsrad i `Type.body` och progress i `numeric`.

### TV-guiden
**Före:** rubrik + panoreringsknappar, tablå med 60 dp-rader och små blocketiketter.
**Efter:** `PageHeader` med statusrad, "Nu" som `PRIMARY` och panoreringsknapparna som `GHOST`;
tablån har högre ruler med `KANAL`-etikett och tider i `numeric`, 200 dp kanalkolumn, 68 dp rader,
"nu"-linje med markör i toppen och programblock med titel/tid i systemets typografi samt progress för
pågående program. Programdialogen är `SurfaceElevated` med `Type.headline`/`Type.body` och badge.

### Filmer (katalog)
**Före:** 132 dp-posters i ett grid, betyg som lös siffra, hero-kort som en textruta.
**Efter:** 164 dp-posters med 2:3-ark, `Radius.md`, hårfin kant och vit fokusring som animerar i
140 ms; betyg som guldkapsel, titel i `Type.cardTitle`; hero-kortet har `Radius.lg`, titel i
`Type.title`, `MetaChipRow` och handling i `Type.body`; rubrikraden visar antal i `numeric`.
Gruppkolumnens rader har fått tintat markeringsband och 3 dp accentbar (delas med Live-TV, så båda
kolumnerna talar samma språk).

### Filmdetalj
**Före:** poster till vänster, titel, informationsrader och knappar – funktionell men platt.
**Efter:** tvåkolumns-hero med 232 dp poster, kategori som `eyebrow`, titel i `Type.title`,
metadata-chips, handling i `Type.body`, informationsrader med jämn etikettkolumn och guld för betyg,
"fortsätt titta" som kompakt remsa med progress. Spela = `PRIMARY`, favorit = `SECONDARY`/`GHOST`,
tillbaka = `GHOST`.

### Serier och avsnitt
**Före:** omslag 118×177, säsongsväljare och avsnittsrader som textrader.
**Efter:** omslag med `Radius.md`, serienamn i `eyebrow` + `Type.title`, chips för metadata, handling
i `Type.body`; säsongsväljare med aktiv säsong i accent; avsnitten som kort där senast sedda avsnittet
har 3 dp accentbar och spelade avsnitt är nedtonade (alpha 0,55) – inget är borttaget, bara lägre i
hierarkin.

### Sök
**Före:** titel, sökfält, statistikrad och träffrader med badge.
**Efter:** `PageHeader`, sökfältet på en glasrad i full bredd med statistik i `numeric`, träffgrupper
med accentfärgad rubrik och antal, träffrader som kort med typbadge (kanal/film/serie/program) och
chevron. All sök-, debounce- och grupperingslogik är orörd.

### Favoriter
**Före:** rubrik, sortering, chips och ett grid.
**Efter:** `PageHeader` med antal sparade som underrad, kategori-chips som `SECONDARY` med bevarade
taggar, hårlinje mot rutnätet, 172 dp adaptiva kolumner och gruppkort på 240 dp.

### Profiler och profilval (källor)
**Före:** lista med profiler och tre åtgärdsknappar.
**Efter:** välkomstskärm på `AppBackdrop` med wordmark i display-storlek, tre vägar in (Xtream
`PRIMARY`, M3U och demo `GHOST`), sparade profiler som kort med typbadge, namn i `Type.section` och
trunkerad adress i `Type.caption`; på bred skärm i högerkolumn, på telefon staplat. Säkerhetsnotisen
ligger diskret under.

### Inställningar
**Före:** sektioner som lösa rubriker och rader.
**Efter:** `PageHeader` och varje sektion som ett upplyst kort med accentmarkering; etikettkolumn
(200 dp) och värde i `Type.body`, förklaringar i `Type.caption`; raderingsdialogen är omstylad med
bevarade taggar. Alla uppgifter, intervallval, favorit-/fortsätt-titta-rensning och profilåtgärder
finns kvar.

### Spelaren
**Före:** svart kontrollyta med textknappar och en 4 dp-linje som progress.
**Efter:** titelblocket är en glaspanel med `LIVE`-eyebrow och titel i `Type.headline`; kontrollraden
är en glasbar med rundade hörn, hårfin kant och `Space`-rytm, play/pause är enda `PRIMARY`-knappen,
tiden står i `numeric` och progressen är en 5 dp rundad bana med accentfyllning. Stäng-knappen är en
glascirkel som växer och får vit ring vid fokus. Buffringsindikatorn och notiser är glaspiller med
accentprick. Felpanelen är ett glaskort med `Type.headline`, orsakstext, tips och `PRIMARY`
"Försök igen" + `GHOST` "Tillbaka". Spårpanelen använder samma glas, `Type.eyebrow` för sektioner och
`Type.section` för rubriken.

### Laddning, tomma vyer och fel
**Före:** tre olika mittställda textblock.
**Efter:** en gemensam form – ett mjukt upplyst kort med en ritad accentmarkering, rubrik i
`Type.headline`, förklaring i `Type.body`/`Type.caption` och (för fel) primär + sekundär åtgärd.
`StatusBanner` har en färgad prick och ton (info/success/warning/error). Inga oändliga animationer:
en testklocka ska aldrig vara det ett test väntar på.

### Mobil och surfplatta
**Före:** Material 3-standard (NavigationBar, OutlinedTextField, kort med Material-former) med
delade TV-komponenter ovanpå.
**Efter:** `MobileTheme` mappar tokens till Material (så kvarvarande textfält/dialoger inte längre ser
ut som standard-Material), `AppBackdrop` som bakgrund, **egen bottennavigation** (60 dp, aktiv flik med
accent och indikator, samma taggar), touchbaserade kort (poster 112–132 dp, kanalrader 72 dp, stjärna
40 dp), `MobileCard`/`MobileSectionHeader`/`MobileSearchField`/`MobileFilterChip` som gemensam bas,
hero med `Type.display` på hemskärmen, detaljskärmar med stor titel och fullbredds primär CTA, och
inställningar i sektionerade kort. Inget förlitar sig på hover eller fokus.

### M3U/demo-browse
**Före:** egen rubrik, sökfält och kanalkort.
**Efter:** `AppBackdrop` + `PageHeader` med kanalantal, kategorier som `NavPill` i en `SurfaceDark`-
panel (samma språk som bibliotekets gruppkolumner), kanalkort som `FocusableTile` med glasstjärna,
och delade `LoadingPane`/`EmptyPane`/felpanel.

## 3. Nya och ändrade komponenter

**Nya**

| Fil | Innehåll |
|---|---|
| `ui/theme/Tokens.kt` | Palett, `Space`, `Radius`, `Motion`, gradienter, semantiska färger. |
| `ui/theme/Type.kt` | Nio typografiska steg. |
| `ui/components/Motion.kt` | `focusScale`, `SectionFade` (ett träd). |
| `ui/components/AppChrome.kt` | `AppBackdrop` (gradient + artwork + vinjett), `PageHeader` (eyebrow/titel/underrad/actions), `GlassPanel`. |
| `ui/mobile/MobileComponents.kt` (utökad) | `MobileSectionHeader`, `MobilePosterCard`, `MobileChannelRow`, `MobileSearchField`, `MobileFilterChip`, `MobileCard`, `MobilePrimaryAction`, `MobileTextAction`. |

**Ändrade (API oförändrat om inget annat anges)**

| Fil | Ändring |
|---|---|
| `components/TvButton.kt` | Ny `variant` (`PRIMARY`/`SECONDARY`/`GHOST`); gradient, animerad fyllning, vit ring, lyft, ink-text på accent (kontrast). |
| `components/MediaCard.kt` | `Radius.md`, toppscrim, glasstjärna, gradientprogress, typografi från skalan. |
| `components/FocusableTile.kt` | Animerad bakgrund och lyft via `focusScale`; samma API. |
| `components/NavPill.kt` | Animerad pill-bakgrund, `Space`/`Type`, accentbadge. |
| `components/TvSurfaces.kt` | `SectionLabel`, `MetaChip`, `InfoLine`, `InfoPanel`, `ProgressTrack`, `StatusBadge`, `StarButton` i tokens (etiketterna versaliseras **inte** längre). |
| `components/StateViews.kt` | `LoadingPane`/`EmptyPane`/`ErrorPane`/`StatusBanner` som upplysta kort med ritad markering. |
| `components/TvTextField.kt` | Fokuserad ring, `eyebrow`-etikett, `Type.body`-värde. |
| `ui/player/PlayerScreen.kt` | Glaspanel för titel, kontrollbar, glasstängknapp, ny progress, glas för buffring/notis/fel, typografi. |
| `ui/player/PlayerMenus.kt` | Glas + `Type`, tokens i stället för lokala färger. |
| `ui/library/LibraryScreen.kt` | `AppBackdrop` för hela arbetsytan, `SectionFade` vid sektions-/detaljbyte. |
| `ui/library/SideNav.kt` | Premium-rail: bredd 226/88, 50 dp rader, 3 dp accentbar för aktiv sektion, gradient-wordmark, `Type`/`Space`. |

## 4. Funktionalitet bevarad

* **Alla tester från fas 0–5 är gröna oförändrade** (345 av 351). Det är den starkaste kontrollen:
  de täcker Xtream-API:t, M3U, XMLTV/EPG, cachar, profiler, favoriter, fortsätt-titta, katalogfilter,
  sortering, gruppfavoriter, sökning, guidegrid, navigering, livscykel, ljudfokus, återanslutning,
  generationsskydd, spårval, undertexter, bildformat, fjärrkontrollsknappar och de nio taggarna.
* **De nio testtaggarna** finns kvar och verifieras nu dessutom explicit i ett eget test:
  `player_surface`, `btn_close_player`, `btn_play_pause`, `btn_seek_back`, `btn_seek_forward`,
  `btn_channel_prev`, `btn_channel_next`, `btn_retry_playback`, `btn_playback_back`.
* **109 statiska `testTag`-strängar** i produktionskoden, plus de dynamiska (`live_channel_<id>`,
  `movie_item_<id>`, `season_<n>`, `episode_<id>` …), är oförändrade. Inga taggar döptes om.
* **Datalagret är orört.** Ända ändringen under `data/` i hela arbetsträdet är `PlaybackRequest.kt`
  från fas 5 (externt undertextfält). Xtream-, M3U-, EPG-, profil- och lagringslagren har noll
  ändringar i fas 6.
* **Spelarens funktioner** (ljudspår, undertexter, bildformat, återanslutning, notiser, fokus, X/back,
  kanaltangenter, paus i bakgrunden) är oförändrade – bara ytan är ny. Spelarkontrollerna har
  dessutom ett nytt test för att fokus vandrar åt höger genom raden.
* Inga funktioner har tagits bort eller förenklats för designens skull: alla filter, sorteringar,
  chips, dialoger, knappar och listor som fanns finns kvar med samma etiketter.

## 5. Testresultat

```
46 testklasser, 351 tester, 0 failures, 0 errors, 0 skipped
BUILD SUCCESSFUL
```

345 befintliga + 6 nya i `DesignSystemTest`:

| Test | Vad det skyddar |
|---|---|
| `the type scale is strictly ordered from display to caption` | Att typografin förblir en skala och inte glider isär igen. |
| `every button variant can be pressed with touch and with the d-pad` | Alla tre varianter fungerar med både touch och OK-knapp. |
| `focus moves down the column in the order the buttons are laid out` | Fokusordning följer layouten, inte slumpen. |
| `the backdrop paints even when the provider sent no artwork` | Ingen skärm kan bli en svart rektangel. |
| `the player exposes the seven everyday test tags and moves focus to the right` | Sju av de nio taggarna + fokusordning i kontrollraden. |
| `the failure panel keeps the retry and back test tags` | De två sista taggarna + att fokus hamnar på "Försök igen". |

## 6. APK och signatur

| Mått | Fas 5 | Fas 6 |
|---|---:|---:|
| APK-fil | 15 677 274 B | **16 114 918 B** |
| Dex-innehåll (okomprimerat) | 36 404 564 B | **36 499 600 B** (+95 036) |
| Dex-filer / filer i APK | 18 / 433 | 18 / 433 |

```
Signer #1 certificate DN: CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE
Signer #1 certificate SHA-256 digest: 457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944
```

Signeringskonfigurationen är orörd: `git diff` mot `app/build.gradle.kts`, `gradle.properties` och
`keystore/` är tom, och `keystore/northstream-debug.jks` är inte modifierad. Inga commits, inga pushar
(HEAD är fortfarande `2914281`).

Omfattning i diffen: 39 spårade filer ändrade (3 555 tillägg / 2 371 borttagningar) **plus** nya filer
– siffran gäller hela det ocommittade arbetet från fas 1–6, eftersom inget committats. Samtliga
fas 6-ändringar ligger under `ui/`.

## 7. Kända begränsningar och vad som kräver fysisk enhet

**Detta är inte visuellt verifierat.** Det finns ingen Android-enhet och ingen skärmdumpsteknik i
miljön (ingen Paparazzi/Roborazzi, och jag lägger inte till ett nytt beroende för det). Allt ovan är
byggt, kompilerat och testat beteendemässigt – men **ingen har tittat på pixlarna**. Det som behöver
granskas på en riktig TV och telefon först:

* hur typografin faktiskt läses på tre meters avstånd (särskilt `Type.caption` 12 sp och
  `Type.eyebrow` 11 sp, som är små med flit men kan vara för små på en billig panel),
* om kontrasten i glasytorna (`Glass` över artwork) räcker när undertexten är ljus,
* att kontrollraden i spelaren och `PageHeader` med fem knappar ryms på 960 dp bredd utan att titeln
  klipps (verifierat vid 1280×720 i test, inte vid 960),
* att Live-TV:s höjda radhöjd (56/68 dp) ger rätt antal kanaler synliga utan att listan känns trång,
* fokusordningen i praktiken med en riktig fjärrkontroll, inklusive att railen fälls ut/ihop utan att
  fokus tappas, och att kanaltangenterna inte krockar med spelarpanelen,
* hur de större korten (164 dp posters) påverkar antal synliga poster per rad på 1080p respektive 4K,
* mobil/surfplatta på riktig hårdvara: tumvänlighet i bottennavigationen, tangentbordets IME mot
  sökfälten, och grid-kolumnerna vid 600–900 dp,
* animationernas känsla (140/200/260 ms) på en långsam box – de är valda för att kännas snabba, men
  det är en bedömning, inte en mätning.

**Medvetna avvägningar**

* Ingen korsningsanimation mellan sektioner (se avsnitt 1): en `Crossfade` duplicerar noder och bryter
  fokus/tester. Övergången är en alfa-fade på ett träd.
* Inga nya ikoner eller typsnitt: systemets sans och ritade markeringar (`AccentMark`, wordmark) i
  stället för ett ikonpaket, för att undvika ett nytt beroende och en ny licens.
* Material 3 finns kvar på mobilsidan för textfält och dialoger, men är mappad till tokens. Att byta
  ut dem helt hade varit en separat ombyggnad utan vinst för användaren.
* Ingen ljus tema-variant: en TV ses i ett mörkt rum, och en ljus variant hade slagits med varje
  omslagsbild.
