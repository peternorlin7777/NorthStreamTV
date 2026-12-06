# Fas 7.2 – responsiv surfplatteanpassning

Touch-gränssnittet har gått från en layout för alla pekskärmar till en layout som styrs av
fönstrets storlek. Telefonens utseende och beteende är oförändrat; surfplattan får permanent
navigeringsrail, bredare rutnät med tak på innehållsbredden och tvådelade detaljvyer.
TV-versionen, spelaren, datalagret och profilerna är orörda.

## 1. Enhets- och fönsteranpassning

**Nuläget:** `ui/DeviceForm.kt` klassificerar enheten en gång vid start (`UiModeManager` =
`UI_MODE_TYPE_TELEVISION` eller `FEATURE_LEANBACK`/`FEATURE_TELEVISION` → `TELEVISION`, annars
`PHONE`) och `MainActivity` väljer TV-skalet eller touch-skalet utifrån det. Klassificeringen
påverkades inte: ingen ändring i `DeviceForm`, `MainActivity` eller TV-skärmen.

**Ny princip:** touch-skalet frågar i stället **hur mycket plats fönstret har**. `MobileWindow.kt`
räknar ut en `MobileLayout` ur bredd och höjd i dp (`BoxWithConstraints` i
`MobileLibraryScreen`), så rotation, split-screen och en ändrad fönsterstorlek ger en ny layout
utan omstart och utan att någon upplösning är hårdkodad.

| Fönsterbredd | Klass | Innehållstak | Rutnätskolumner | Rail | Tvådelad detalj |
|---|---|---|---|---|---|
| < 600 dp | COMPACT | inget | 1–4 (adaptive, som förut) | nej | nej |
| 600–839 dp | MEDIUM | 840 dp | 3–5 | ja, om höjd ≥ 480 dp | ja, om bredd ≥ 800 dp och höjd ≥ 600 dp |
| ≥ 840 dp | EXPANDED | 1120 dp | 5–6 | ja, om höjd ≥ 480 dp | ja, om höjd ≥ 600 dp |

Tvådelad detalj styrs av fönstrets **mått**, inte av fönsterklassen: `MobileWindow.twoPaneDetail`
är `widthDp >= 800 && heightDp >= 600` (`TWO_PANE_MIN_WIDTH_DP = 800`, `TWO_PANE_MIN_HEIGHT_DP =
600`). De 840 dp som står i klasskolumnen är bara gränsen för EXPANDED-klassen – den styr
innehållstak och kortbredder, inte detaljvyn. Ett fönster på 800–839 dp bredd får alltså
fortfarande två paneler så länge höjden är minst 600 dp.

Kolumnantalet räknas som `(bredd − 2·16 + 12) / (minKort + 12)` med minsta kortbredd 112 dp
(telefon), 140 dp (MEDIUM) och 168 dp (EXPANDED), och klipps till max 4 respektive 6 kolumner – på
en 3840 dp-skärm blir det fortfarande sex kolumner av samma bredd, inte sexton smala.

## 2. Navigering

- **Surfplatta (≥ 600 dp bred och ≥ 480 dp hög):** permanent rail, 88 dp, med samma fem
  destinationer som bottenpanelen plus Inställningar längst ned. Vald destination markeras med
  accentyta och accentikon, precis som bottenpanelen.
- **Mindre fönster:** oförändrad bottenpanel på 60 dp.
- Railen reserverar sin bredd (innehållet börjar där railen slutar), och både rail och bottenpanel
  fungerar med pekskärm, mus och D-pad/tangentbord (fokusring, se punkt 6).

## 3. Innehåll och rutnät

- Film- och seriekatalogen använder det beräknade kolumnantalet (`GridCells.Fixed`); telefonens
  adaptiva rutnät är oförändrat eftersom formeln ger samma antal som `GridCells.Adaptive` gav.
- Innehållet centreras och stannar vid taket (840/1120 dp) i stället för att dras ut över hela
  skärmen.
- Kortbredderna i hemrailsen följer klassen (132/148/168 dp), och de breda 16:9-korten
  210/236/264 dp. Hem-vyns två CTA-knappar har ett tak på 480 dp så de inte blir halvskärmsplattor.
- Sökfälten i katalog- och Live-vyn har ett tak på 420 dp på breda skärmar (de är filter, inte
  dokumentfält).
- Live-TV, favoriter och sökträffar ligger i samma centrerade innehållskolumn; sökträffar och
  kanalrader behåller sin höjd men får kortare radlängd på surfplatta.
- Låga fönster (höjd < 480 dp: landskapsmobil, splittrad panel) får **kompakt rubrik**: titel,
  sökfält och uppdateringsknapp på en rad i stället för tre staplade block, och toppradens
  underrubrik tas bort. Utan det försvann korten helt på en landskapsmobil.

## 4. Detaljvyer

- **Film:** vid ≥ 800×600 dp två paneler – omslag, titel och fakta till vänster; Spela/Favorit,
  fortsättningskort och handling till höger. Under 800 dp eller under 600 dp höjd: exakt samma
  enkolumnsvy som tidigare.
- **Serie:** samma princip – omslag och fakta till vänster, åtgärder och handling till höger,
  därefter säsongschips och avsnittslistan i full bredd under. Enkolumnsvyn på telefon är orörd.
- Panelerna rullar var för sig, så en lång handling aldrig trycker bort åtgärderna.

## 5. Design

Inga nya färger, typsnitt eller komponenter: samma `Tokens.kt`/`Type.kt`, samma glasytor, samma
accent, samma hörnradier och samma `Space`-rytm. Den enda nya ytan är railen, byggd av samma
ikoner, etiketter och markeringsspråk som bottenpanelen. Inga nya beroenden.

## 6. Fokus och interaktion

- Ny `Modifier.mobileFocusRing(shape)` – 2 dp accentkant när noden har fokus – på kort, kanalrader,
  sökträffar, avsnittsrader, stjärnknappar, filterchips, textåtgärder, cirkelknappar, rail och
  bottenpanel. `TvButton` hade redan fokusmarkering och används oförändrat.
- **Fokusåtergång:** film- och seriekatalogen minns vilket kort som hade fokus och sätter tillbaka
  fokus på det när detaljvyn stängs (samma tanke som TV-skalets restore-token, men lokalt i
  touch-skalet). Samma mekanism finns nu i hela skalet:
  - **Katalogen:** fokus på "Stjärnfallen" → OK → detalj → BACK → fokus ligger på exakt samma kort
    igen.
  - **Hem-railsen:** posterkorten i alla rails (fortsätt titta, live, nya filmer, nya serier) minns
    sig själva; seriekort öppnar seriedetaljen och får tillbaka fokus när den stängs (filmkort
    startar spelaren direkt och har därför ingen detalj att återgå från).
  - **Sökträffarna:** träffen som öppnade en detalj får fokus tillbaka. Träfflistan räknas fram på
    bakgrundstråd, så återställningen väntar några bildrutor på att raden finns i stället för att
    ge upp direkt.
  - **Inställningar:** vyn är hel, så återgångsmålet är kontrollen som öppnade den – kugghjulet i
    toppraden på telefon, railens Inställningar-post på surfplatta. Kontrollen är bortkopplad
    medan vyn är öppen, så förfrågan görs om tills den är monterad igen.
  - Ingen dubbel fokuskedja: bara en sektion (en flik) är composerad åt gången, och varje sektion
    har sin egen nyckel i en gemensam `focusRestoreToken`, så ett kort kan inte bli två mål.
    Fas 7.1:s fokuslösningar (stjärnknapparna, `TvButton`, TV-skalet) är orörda.
- Pekskärm fungerar som förut; alla mål är fortsatt minst 40–48 dp.

## 7. Ändrade filer

| Fil | Ändring |
|---|---|
| `ui/mobile/MobileWindow.kt` | **ny** – fönsterklasser, innehållstak, kolumnmatte, rail- och tvåpanelsbeslut |
| `ui/mobile/MobileLibraryScreen.kt` | `BoxWithConstraints`, rail, centrerat innehåll, kompakt topprad, fokusåtergång, parametrar till vyer |
| `ui/mobile/MobileComponents.kt` | `mobileFocusRing`, fokusring på kort/rader/chips, `onFocused` på posterkort |
| `ui/mobile/MobileCatalogScreen.kt` | beräknade kolumner, kompakt rubrik, sökfältstak, fokusåtergång per kort |
| `ui/mobile/MobileHomeScreen.kt` | kortbredder per klass, tak på CTA-raden |
| `ui/mobile/MobileLiveScreen.kt` | kompakt rubrik, sökfältstak |
| `ui/mobile/MobileMovieDetailScreen.kt` | tvådelad layout vid bredd, delade delkomponenter |
| `ui/mobile/MobileSeriesDetailScreen.kt` | tvådelad header, delade delkomponenter, fokusring på avsnitt |
| `ui/mobile/MobileSearchScreen.kt` | fokusring på träffrader |
| `app/src/test/.../mobile/MobileWindowTest.kt` | **ny** – 13 tester för layoutmatten |
| `app/src/test/.../mobile/MobileTabletLayoutTest.kt` | **ny** – 4 Robolectric-tester på 1280×800 dp (rail, kataloger, inställningar, bred filmdetalj) |
| `app/src/test/.../mobile/MobileFocusRestoreTest.kt` | **ny** – 3 Robolectric-tester för fokusåtergång (katalogkort, sökträff, railens inställningar) |
| `docs/phase-7.2-report.md`, `docs/screenshots/phase-7.2/` | rapport och 31 skärmdumpar |

Orörda: `DeviceForm.kt`, `MainActivity.kt`, hela TV-gränssnittet (`ui/library`, `ui/components`,
`ui/sources`), spelarens fyra filer, manifest, Gradle-filer, version och signering. Kontrollerat med
fil­tider: fas 7.2:s första kodändring är 12:32, och ingen fil under `ui/library`, `ui/components`,
`ui/sources` eller `ui/player` är ändrad efter 11:54 – spelarens filer är senast rörda 20:42 dagen
innan.

## 8. Tester och bygge

```
~/gradle-lowmem.sh testDebugUnitTest assembleDebug
BUILD SUCCESSFUL
49 testklasser / 371 tester / 0 fel / 0 skipped   (20 nya tester i denna fas)
APK 16 576 840 B, byggd 2026-12-05 13:55:02
  SHA-256 7c621ebd00a445504eea085312c9035e2314d9adfdd8751c6ff58dcf45b36920
versionCode 5 / versionName 2.0.0
Signatur CN=NorthStream TV Debug, SHA-256 457ea253…e03d944 (oförändrad)
HEAD 2914281, inga commits eller pushar
```

### APK-kontroll (punkt 2 i slutkontrollen)

Storleken är **inte** ett färskhetsmått. Två byggen med olika innehåll kan få exakt samma filstorlek
eftersom APK:n är ZIP-alignerad och signeringsblocket fyller ut mot en 4 KiB-gräns: vid fas 7.2:s
första bygge (13:12:24) och det efter fokusändringarna (13:24:25) var båda 16 577 347 B trots att
`sha256` skilde sig (`b0c2c6d0…` mot `e42193e5…`) och fyra dex-poster innehöll olika mycket data
(bl.a. `classes11.dex` 696 900 → 726 656 B okomprimerat). Efter den sista ändringen (13:55:02)
ändrades även filstorleken, till 16 576 840 B – 507 B mindre, vilket visar att storleken bara är en
slumpmässig summa av komprimering och utfyllnad.

Det som faktiskt visar att APK:n är byggd efter alla ändringar:

- **Byggtidpunkt** efter sista kodändringen (13:55:02, källfilerna ändrade 13:53).
- **Innehåll:** `MobileWindow` förekommer 8 gånger i `strings` på `classes*.dex`, och den nya
  layoutkoden (`mobileLayoutFor`, `twoPaneDetail`, `mobileFocusRing`) finns i dex-filerna.
- **Rätt APK i emulatorn:** `adb pull` av `/data/app/…/base.apk` gav
  `7c621ebd00a44550…` – samma hash som den lokala filen.
- **Signering och version oförändrade:** certifikatets SHA-256 `457ea253…e03d944`, versionCode 5 /
  2.0.0.

## 9. Verifieringar på emulator

| Konfiguration | dp | Resultat |
|---|---|---|
| Mobil porträtt | 411×891 | bottenpanel, 3 kolumner, enkolumnsdetalj – oförändrat utseende |
| Mobil landskap | 914×411 | bottenpanel (rail kräver 480 dp höjd), kompakt rubrik, 4 kolumner |
| Surfplatta porträtt | 800×1280 | rail, 5 kolumner, 168 dp-kort, tvådelad film- och seriedetalj |
| Surfplatta landskap | 1280×800 | rail, 6 kolumner, innehåll centrerat vid 1120 dp, tvådelad detalj |
| Krympt fönster | 500×697 | faller tillbaka till bottenpanel och telefonrubrik |
| Exakt 600 dp bred | 600×697 | rail (gränsen), inga andra överraskningar |
| D-pad | 1280×800 | fokusring på rail, på rubrikåtgärd och på kort; fokus återställs efter BACK |
| Fokus: katalog | 1280×800 | "Norrsken" → OK → seriedetalj → BACK → samma rect `(352,661)-(671,1217)` |
| Fokus: Hem-rail | 1280×800 | seriekort "Norrsken" `(352,899)-(688,1480)` → OK → detalj → BACK → samma rect |
| Fokus: Inställningar | 411×891 | kugghjul `(922,149)-(1048,275)` → OK → Profil → BACK → samma rect |
| Fokus: sökträff | 1280×800 | verifierad i `MobileFocusRestoreTest` (träffen får fokus tillbaka) |

Skärmdumpar i `docs/screenshots/phase-7.2/`:

1. `01`–`06` mobil porträtt: hem, filmer, filmdetalj, live, serier, sök
2. `07`–`08` mobil landskap: hem och filmer (kompakt rubrik)
3. `09` krympt fönster 500 dp: bottenpanel igen
4. `10`–`15` surfplatta porträtt: hem, live, filmer, filmdetalj, serier, sök
5. `16`–`22` surfplatta landskap: hem, live, filmer, filmdetalj, serier, seriedetalj, sök
6. `23`–`26` fokus: rail, rubrikåtgärd, kort före detalj, samma kort efter BACK
7. `27`–`31` slutkontroll: mobil porträtt (hem), mobil efter Inställningar med fokus tillbaka på
   kugghjulet, mobil landskap, surfplatta porträtt, surfplatta landskap med seriedetalj

## 10. Kvarstående begränsningar

- **Fokusåtergång** finns för katalogens rutnät, Hem-railsen, sökträffarna och Inställningar. Ett
  undantag: ett filmkort på Hem startar spelaren direkt och har ingen detalj att återgå från, så
  där finns inget att återställa. Återgången bygger på att kortet fortfarande är composerat; ett
  kort långt ned i en rail som stängts av virtualization återfår fokus först när det rullas in.
- **Äkta split-screen** provades inte; fönsterstorleken ändrades med `wm size`/`wm density`, vilket
  ger samma Configuration- och Compose-väg som multi-window men inte testar systemets
  letterboxning eller aktivitetslivscykel i delad skärm.
- Railen kräver 480 dp höjd. En landskapsmobil på 411 dp höjd får därför bottenpanel, vilket var
  avsiktligt men innebär att en del liggande telefoner aldrig ser railen.
- På en landskapsmobil (411 dp hög) är rubriken komprimerad men korten får fortfarande bara en
  tredjedel av höjden; något mer går inte att vinna utan att ta bort sökfältet helt.
- Tvådelad detalj kräver 800 dp bredd **och** 600 dp höjd; 600–799 dp får enkolumnslayout.
- Långa filnamn i 168 dp-kort radbryts på två rader (befintligt beteende, ingen trunkering).
- Fokusringen är verifierad på rail, rubrikåtgärd och posterkort; alla övriga komponenter har samma
  modifier men är inte fokus-vandrade en och en.
