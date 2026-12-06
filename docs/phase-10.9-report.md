# Fas 10.9 – robust fallback för trasiga kanalbilder

Åtgärdar fynd 5 från [`docs/phase-10.6-inventory.md`](phase-10.6-inventory.md). Ingen commit, ingen push
och ingen staging; HEAD är fortfarande `2914281`.

## 1. Inventering

### 1.1 Komponenten

`ui/components/ChannelLogo.kt` var 48 rader: `if (!logoUrl.isNullOrBlank()) AsyncImage(...) else Box { initial }`.

**Rotorsak:** grenen tog bara hand om *frånvaron* av en adress. `AsyncImage` hade ingen
`error`/`fallback`-hantering, så när en adress fanns men bilden inte kunde visas ritade Coil ingenting
och den tomma ytan låg kvar – på en TV tio fot bort läses det som ett renderingsfel. Samma sak för en
ogiltig adress (Coil hittar ingen fetcher), för HTTP-fel och för en kropp som inte går att avkoda.

### 1.2 Anropsställen

Samma komponent används på alla ställen; ingen egen bildladdning finns i listorna:

| Anropsställe | Roll | Storlek/form |
| --- | --- | --- |
| `library/LivePane.kt:1227` | TV: rad i kanallistan | 52×30 dp, egen radie/bakgrund |
| `library/LivePane.kt:745` | TV: förhandsvisning i info-panelen | 22 % bredd, 16:9, 10 dp padding |
| `browse/BrowseScreen.kt:326` | TV: kanalkort i Browse-rutnätet | fyller kortet (156 dp högt) |
| `ui/mobile/MobileComponents.kt:310` | Telefon: rad i Live-listan | 58×40 dp i en 72 dp-rad |
| `components/MediaCard.kt:95` | TV: kort utan bild | fyller kortet (affisch/bred) |
| `library/SeriesDetailScreen.kt:299` | TV: seriehuvud utan omslag | fyller ytan |
| `library/MovieDetailPane.kt:216` | TV: filmhuvud utan omslag | fyller ytan |

De tre sista skickar redan `logoUrl = null` (de använder komponenten som textplatshållare), så de
påverkas inte av ändringen mer än att de får samma utbrutna initial-komposabel. **En enda
initialstorlek (22 sp) behölls** – den är komponentens befintliga identitet och sitter i alla storlekar
i dag; att införa olika storlekar per anropsställe vore en designändring, inte en fallback-fix.

### 1.3 Befintlig testinfrastruktur

Inga bildtester fanns. Compose-testerna körs under Robolectric (`createComposeRule`), och beroenden är
låsta (ingen `coil-test` tillåts), så testet använder Coils egen `ImageLoader` med en `Interceptor`.

## 2. Ändringar

Endast `ui/components/ChannelLogo.kt`:

```kotlin
val url = logoUrl?.trim().orEmpty()
var failed by remember(url) { mutableStateOf(false) }

if (url.isEmpty() || failed) {
    ChannelLogoInitial(name = name, modifier = modifier.testTag(TAG_INITIAL))
    return
}

AsyncImage(
    model = url,
    contentDescription = null,
    contentScale = ContentScale.Fit,
    onState = { state -> if (state is AsyncImagePainter.State.Error) failed = true },
    modifier = modifier.testTag(TAG_IMAGE),
)
```

- **Saknad och tom adress** → initial (som förut, nu även för enbart blanksteg efter `trim`).
- **Ogiltig adress, HTTP-fel, avkodningsfel, avbruten hämtning** → Coil går till `State.Error` →
  initial i samma `modifier`, alltså samma storlek, radie och bakgrund som bilden hade.
- **Ingen layoutförskjutning:** båda grenarna får anroparens `modifier`; inget omslutande `Box` och
  ingen storleksändring tillkommer.
- **Ingen oändlig loop:** `failed` är nycklad på adressen (`remember(url)`), och när initialen visas är
  `AsyncImage` borta ur kompositionen – ingen ny request startas. En ny adress (kanalen lämnar och
  återvänder i en lista, eller adressen ändras) nollställer försöket.
- **Fokus/klick/fjärrkontroll orörda:** inga fokuserbara eller klickbara modifierare läggs till;
  komponenten ligger kvar inuti samma `FocusableTile`/rad som förut.
- **Lyckad bild oförändrad:** samma `AsyncImage`, `ContentScale.Fit`, `contentDescription = null`.
- Initialen bröts ut till `ChannelLogoInitial` (privat) så att alla vägar delar exakt samma utseende.
- Testtaggarna `channel_logo_image` / `channel_logo_initial` sätts på respektive gren (samma mönster som
  resten av appens `testTag`).

Inga andra bildkomponenter, ingen cache- eller nätverksarkitektur och inga beroenden rördes.

## 3. Tester

### 3.1 Nya (7)

`ui/components/ChannelLogoTest.kt` (5) – komponenten med Coils riktiga request-pipeline:

| Test | Vad den bevisar |
| --- | --- |
| `a channel without a logo address shows its initial` | saknad URL → initial, ingen request |
| `a blank logo address shows its initial` | tom/blank URL → initial, ingen request |
| `a malformed logo address shows its initial instead of an empty box` | `inte en bildadress` → Coils fetcher-lookup misslyckas → initial (fynd 5) |
| `a logo that fails to download shows its initial and is not retried` | hämtning som startat och fallerar → initial, exakt **en** request |
| `a logo that loads is displayed instead of the initial` | lyckad hämtning → bilden visas, initialen borta |

`ui/components/ChannelLogoSitesTest.kt` (2) – samma fel i de två verkliga anropsställena:

| Test | Vad den bevisar |
| --- | --- |
| `the tv browse card shows the initial when the logo fails` | TV: kanalkortet i Browse visar initialen i kortets bildyta och kortet går fortfarande att klicka |
| `the phone channel row shows the initial when the logo fails` | Telefon: `MobileChannelRow` visar initialen i 58×40-boxen och raden går fortfarande att klicka |

Klickbarheten kontrolleras med `performClick` mot det riktiga kortet/raden, inte mot komponenten.

### 3.2 Begränsning i harnesken

Coils riktiga transport (HTTP eller `file:`) **kan inte köras** i Compose-harnesken här: under
Robolectric rapporterar `ConnectivityManager` ingen aktiv nätverk och Coil parkerar requesten, så både
en `MockWebServer`-kropp och en lokal PNG hänger tills testet timeoutar (verifierat: 404 och fil gav
ingen `onState` alls, medan den ogiltiga adressen – som aldrig når nätet – gav `Error` direkt). Därför
stubbas **endast transporten** i Coils egen `Interceptor`; request, decode-beslut, state, painter och
komposition är produktionskod. Att lasta en verklig bild över HTTP verifierades i stället på
emulatorerna (avsnitt 5), där mocken serverar en riktig PNG.

### 3.3 Motprov

`ChannelLogo` återställdes till den gamla grenen (`isNullOrBlank` → `AsyncImage`, annars initial).
Då föll **exakt de fyra fallback-testerna**, medan saknad/tom adress och lyckad bild fortfarande var
gröna – precis den gamla bristen:

```
ChannelLogoTest > a malformed logo address shows its initial instead of an empty box FAILED
ChannelLogoTest > a logo that fails to download shows its initial and is not retried FAILED
ChannelLogoSitesTest > the tv browse card shows the initial when the logo fails FAILED
ChannelLogoSitesTest > the phone channel row shows the initial when the logo fails FAILED
7 tests completed, 4 failed
```

Filen återställdes och är byte-identisk med backupen (`cmp`).

### 3.4 Hela sviten

`rm -rf app/build/test-results/testDebugUnitTest app/build/reports/tests` följt av
`testDebugUnitTest --no-build-cache`:

| | |
| --- | --- |
| Resultat | **682 tester, 92 klasser, 0 fel** (2m41s) |
| Före fasen | 675 tester, 90 klasser |
| Nya | 7 (5 + 2), två nya klasser |
| Instabila | inga i denna körning |

Logg: `artifacts/qa/fas109-full-suite.log`.

## 4. APK

| | |
| --- | --- |
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | 17 217 903 B |
| SHA-256 | `761504ca6a71a791186c10358aa884b0c5e44916e3052e7cb0010348431d6c84` |
| versionCode / versionName | 5 / 2.0.0 (oförändrade) |
| Signeringscertifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |

Installerad och startad på `emulator-5558` (TV) och `emulator-5554` (telefon).

## 5. Emulatorverifiering

För att kunna se alla fyra lägena på en riktig enhet utökades QA-mocken
(`artifacts/qa/fas107/wav_mock.py`, ingen appkod) med `/qa-logos.m3u`:

- `Logga Fungerar` – `tvg-logo` mot `/media/ok.png` (riktig 1×1 PNG, HTTP 200)
- `Logga Saknas` – `tvg-logo` mot `/media/missing.png` (HTTP 404)
- `Logga Trasig` – `tvg-logo` mot `/media/broken.png` (HTTP 200 med bytes som inte är en bild)
- `Logga Utan` – ingen `tvg-logo` alls

### 5.1 TV (`emulator-5558`, 1920×1080)

Profilen lades in via M3U-formuläret och öppnades; skärmbild `/tmp/tv_logos.png`.

| Kanal | Resultat |
| --- | --- |
| Logga Fungerar | bilden visas (oförändrat) |
| Logga Saknas (404) | **"L"** i bildytan – ingen tom ruta |
| Logga Trasig (200, ej bild) | **"L"** |
| Logga Utan (ingen URL) | **"L"** |

Alla fyra korten har samma storlek och bildyta – ingen förskjutning när bilden uteblir. D-pad flyttade
fokus från "Alla kanaler" till "Loggor" och vidare (`/tmp/tv_logos_focus.png`), alltså ingen
fokusregression; spelarens kanalbyte testades inte om i denna fas (orört).

### 5.2 Telefon (`emulator-5554`, 1080×2400)

Samma profil, skärmbild `/tmp/phone_logos.png`: `Logga Fungerar` visar bilden, de tre andra visar "L" i
samma box, korten har identisk storlek. Ett tryck på kortet `Logga Saknas` öppnade spelaren (listan
ersattes av uppspelningsytan), så klickvägen fungerar fortfarande; spelarens kontrollrad visades inte i
det läget (överlägget väntar på ett tryck, som i 10.7) och kontrollerades därför inte vidare.

### 5.3 Automatiskt respektive enhetsverifierat

- **Automatiskt:** alla fem bildlägena och de två anropsställena (7 nya tester, 682/682 gröna, motprov 4/4).
- **Enhetsverifierat:** på både TV och telefon visas initialen för 404, trasig bild och saknad logga
  medan en fungerande bild fortfarande visas; korten/raderna har samma storlek och layout; fokus (TV)
  och klick (telefon) fungerar.
- **Inte enhetsverifierat:** en avbruten hämtning (processen avslutas mitt i) är bara täckt av
  komponenttestets felväg, inte framkallad på en enhet.

## 6. Git och skyddsräcken

| | |
| --- | --- |
| HEAD | `2914281` (oförändrad, ingen commit) |
| Staging | tom (`git diff --cached` = 0 filer) |
| Ändrad produktionsfil | `app/src/main/java/com/northstream/tv/ui/components/ChannelLogo.kt` |
| Nya testfiler | `app/src/test/java/com/northstream/tv/ui/components/ChannelLogoTest.kt` (5), `.../ChannelLogoSitesTest.kt` (2) |
| QA-filer | `artifacts/qa/fas107/wav_mock.py` (utökad med loggspellistan), `artifacts/qa/fas109-full-suite.log` |
| Oförändrat | andra bildkomponenter, cache/nätverk, profilmodell, versionCode/versionName, signeringsnyckel, beroenden |

## 7. Kvarstående begränsningar

1. **Transporten är stubbad i testerna**, av skälet i 3.2; den verkliga HTTP-hämtningen verifierades på
   emulatorerna i stället.
2. **En initialstorlek (22 sp)** behölls för alla anropsställen. I den stora detaljytan ser den liten ut
   jämfört med bilden, men att variera storleken per yta vore en designändring och ligger utanför
   denna fas.
3. **Ingen egen bildcache eller nya beroenden** infördes; Coils befintliga cache används som förut.
4. **Avbruten hämtning** (t.ex. att användaren lämnar vyn mitt i) täcks bara av komponentens felväg.
5. QA-profilen `M3U-spellista` (loggspellistan) ligger kvar på båda emulatorerna; den kan tas bort i
   appens profilista. Telefonens profilfil återställdes efter ett misslyckat försök att redigera den
   utanför appen – alla tre ursprungliga profiler finns kvar och fungerar.
