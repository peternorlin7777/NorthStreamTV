# NorthStream TV

Native Android TV / Google TV-app byggd med **Kotlin**, **Jetpack Compose for TV** och
**AndroidX Media3 ExoPlayer**. Projektet byggs helt i molnet med GitHub Actions – ingen dator
eller Android Studio krävs.

## Funktioner

**Xtream Codes (prioriterad väg)**

- Inloggningsformulär: profilnamn (valfritt), serveradress med protokoll och port, användarnamn,
  lösenord (dolt som standard med **Visa lösenord**-knapp), **Anslut** och **Spara**.
- **Anslut** verifierar kontot mot `player_api.php` och visar status, utgångsdatum,
  anslutningsgräns och vilka format servern tillåter. **Spara** lagrar profilen på enheten.
- Fullständig API-klient för de dokumenterade anropen: `player_api.php` (konto),
  `get_live_categories`, `get_live_streams`, `get_vod_categories`, `get_vod_streams`,
  `get_series_categories`, `get_series`, `get_series_info`, `get_short_epg` (med
  `get_simple_data_table` som reserv).
- Fem separata vyer: **Live-TV**, **Filmer**, **Serier**, **TV-guide** och **Inställningar**.
- Kategorier, sökning och favoriter i varje sektion, laddningsindikatorer och tydliga
  felmeddelanden per sektion (ett trasigt API-område gömmer inte de andra).
- Uppspelning via Media3/ExoPlayer med leverantörens format först (`allowed_output_formats`,
  `container_extension`) och automatiska reservformat (`.ts`, `.mp4`, `.mkv`) innan ett tydligt
  fel visas.

**Övrigt**

- M3U/M3U8-spellistor via URL (kanaler, grupper, logotyper, `tvg-id`) som sekundärt alternativ.
- Inbyggd demolista med enbart öppna, offentliga testströmmar – fungerar utan konto.
- Profiler sparas lokalt och lösenord **krypteras med Android Keystore (AES/GCM)**.
  Äldre klartextposter migreras automatiskt vid första läsningen.
- Inget lösenord och inga fullständiga autentiserade URL:er skrivs till loggar; en
  redigeringsfunktion (`Redaction`) finns för URL:er som ändå behöver visas.
- D-pad-anpassat gränssnitt: startfokus, fokusramar och skalbara kort i alla vyer.

## Xtream: så byggs anropen

| Ändamål | Endpoint |
| --- | --- |
| Konto/status | `player_api.php?username=…&password=…` |
| Live | `action=get_live_categories` + `action=get_live_streams` |
| Film | `action=get_vod_categories` + `action=get_vod_streams` |
| Serier | `action=get_series_categories` + `action=get_series` + `action=get_series_info&series_id=…` |
| EPG | `action=get_short_epg&stream_id=…&limit=…`, reserv: `action=get_simple_data_table&stream_id=…` |
| Liveström | `{server}/live/{user}/{pass}/{stream_id}.{ext}` |
| Film | `{server}/movie/{user}/{pass}/{stream_id}.{container_extension}` |
| Avsnitt | `{server}/series/{user}/{pass}/{episode_id}.{container_extension}` |

Serveradressen normaliseras: `http://` läggs till om det saknas, avslutande snedstreck tas bort
och en inklistrad `…/player_api.php`-URL reduceras till basadressen. Adresser med andra
protokoll eller sökvägar avvisas i formuläret med ett konkret felmeddelande.

Felöversättning: timeout, okänd värd, TLS-fel, HTTP-fel, HTML-svar (fel serveradress) och
ogiltig JSON blir alla läsbara `XtreamException`-meddelanden utan uppgifter i klartext.
Saknar leverantören en funktion (t.ex. ingen EPG eller inga filmer) visas en tom vy med
förklaring i stället för ett fel.

## Stora filmkataloger (minnesfix)

`get_vod_streams` är det enda Xtream-svaret utan praktisk storleksgräns. En del paneler
returnerar tiotusentals filmer (flera megabyte JSON). Tidigare lästes hela svaret in som en
sträng och byggdes sedan upp till ett komplett JSON-träd, vilket kan bli många gånger större än
själva svaret och gav `OutOfMemoryError` på TV-boxar med liten heap – Live-TV och serier
fungerade samtidigt som filmerna inte kunde tolkas.

Nu strömmas filmsvaret: `HttpFetcher.useStream` lämnar OkHttp-svaret som en `InputStream` och
`XtreamJson.objectSequence` tolkar en film i taget. Bara den färdiga `List<Movie>` behålls i
minnet, och kategorierna hämtas före filmsvaret så att båda svaren aldrig ligger i minnet
samtidigt. Övriga endpoints (konto, kategorier, serier, EPG) är små och läses som förut, så
Live-TV och serieuppspelning är oförändrade.

Skyddet testas i `XtreamCatalogMemoryTest`: en syntetisk katalog med 12 000 filmer tolkas i en
separat JVM med 40 MB heap. Samma katalog med den gamla strategin (`--legacy`) får slut på minne,
vilket är precis det fel användare såg. `XtreamCatalogStreamingTest` täcker dessutom lat
inläsning (bara en liten del av svaret läses för de första posterna), stora kataloger, BOM,
tomma/avkortade/ofullständiga svar och att `OutOfMemoryError` aldrig förkläs till ”ogiltig JSON”.

Posters laddas lazy (`LazyVerticalGrid` renderar bara synliga kort) och Coil-cachen är begränsad
till `min(heap/8, 24 MB)` i stället för standardvärdet 25 % av heapen. Filtreringen i
katalogvyn räknas bara om när ett filter faktiskt ändras, inte vid varje omritning.

## Hämta APK-filen med bara en mobil

Bygget körs automatiskt vid varje push till `main` och kan även startas manuellt.

1. **Starta bygget**
   - Automatiskt: gör en ändring i repot och committa till `main` (t.ex. via GitHub-appen).
   - Manuellt: öppna `github.com/peternorlin7777/NorthStreamTV/actions` i mobilens webbläsare,
     välj **Build APK** → **Run workflow** → branch `main` → **Run workflow**.
     (Om knappen inte syns: aktivera "Desktop site" i webbläsarens meny.)
2. **Vänta på grön bock** – körningen tar normalt 3–6 minuter (första gången längre,
   eftersom Gradle och Android SDK laddas ner).
3. **Ladda ner APK:n**
   - Öppna den färdiga körningen (Actions → Build APK → senaste körningen).
   - Scrolla längst ner till **Artifacts**.
   - Tryck på **northstream-tv-debug-apk** – en zip-fil laddas ner, t.ex.
     `northstream-tv-debug-apk.zip`.
   - Packa upp zip-filen i mobilens filhanterare (Files/Google Files, ZArchiver m.fl.).
     Inuti ligger **`app-debug.apk`**.
4. **Flytta APK:n till TV:n** (välj en metod)
   - **Send files to TV** (finns både för Android-mobil och Android TV): installera på båda,
     skicka `app-debug.apk` från mobilen till TV:n och öppna den på TV:n.
   - **USB-minne** om TV:n har USB-port: kopiera APK:n till minnet och öppna den med en
     filhanterare på TV:n.
   - **Downloader (AFTVnews)** på TV:n kan hämta APK:n från en direktlänk – en sådan länk
     skapas enklast som en GitHub Release (se "Nästa steg" nedan).
5. **Tillåt installation** – första gången måste du godkänna "Installera okända appar" för den
   app du använder (Send files to TV / filhanteraren).
6. **Starta NorthStream TV** från TV:ns apprad (bannern heter *NorthStream TV*). Öppna
   **Demokanaler** för att testa uppspelning utan konto, eller **Lägg till Xtream Codes** och
   anslut med dina egna uppgifter.

> APK:n är **debug-signerad** och avsedd för sideload/test. För Google Play krävs en egen
> release-nyckel (manuellt steg, se nedan). Artifacts sparas i 30 dagar.

## Automatiskt bygge (GitHub Actions)

`.github/workflows/build-apk.yml`:

- Triggas av `push` till `main` och `workflow_dispatch` (manuell start).
- Sätter upp **JDK 17 (Temurin)** med Gradle-cache.
- Installerar **Android SDK** (`platform-tools`, `platforms;android-34`, `build-tools;34.0.0`)
  och accepterar licenser – fungerar utan Android Studio.
- Kör **`./gradlew testDebugUnitTest`** (104 JVM-/Robolectric-tester) och
  **`./gradlew assembleDebug`**.
- Laddar upp `app/build/outputs/apk/debug/app-debug.apk` med **`actions/upload-artifact@v4`**
  som artifacten `northstream-tv-debug-apk`. Vid testfel laddas även testrapporten upp.

Projektet använder **Gradle Wrapper 8.7**, AGP 8.5.2, Kotlin 2.0.21, compileSdk/targetSdk 34,
minSdk 24.

## Arkitektur

```
app/src/main/java/com/northstream/tv/
├── MainActivity.kt                  Compose for TV-startpunkt (immersive mode)
├── NorthStreamApplication.kt        Äger AppContainer
├── core/AppContainer.kt             Manuell DI (lätt att byta mot Hilt)
├── data/
│   ├── model/Playlist.kt            PlaylistSource, Category, Channel, StreamKind
│   ├── model/Content.kt             Movie, SeriesSummary/Detail, EpgEntry, XtreamAccount
│   ├── ContentRepository.kt         Interface för Live/Filmer/Serier/EPG/Konto
│   ├── PlaylistRepository.kt        Interface + RemotePlaylistRepository
│   ├── Redaction.kt                 Tar bort uppgifter ur URL:er före visning/logg
│   ├── playback/PlaybackRequest.kt  Kandidatlistor per format (m3u8/ts/mp4/mkv)
│   ├── m3u/M3uParser.kt             Ren Kotlin-parser, helt enhetstestad
│   ├── m3u/M3uPlaylistRepository.kt
│   ├── xtream/XtreamApi.kt          Dedikerad API-klient med felöversättning
│   ├── xtream/XtreamUrls.kt         URL-byggare + servervalidering
│   ├── xtream/XtreamParser.kt       JSON → domänmodell (konto, VOD, serier, EPG)
│   ├── xtream/XtreamJson.kt         Tålig JSON-läsning + strömmande VOD-array (id/rating som tal eller sträng)
│   ├── xtream/XtreamLogin.kt        Formulärvalidering (ren Kotlin)
│   ├── xtream/XtreamRepository.kt   Repository för en profil
│   ├── local/SourceStore.kt         Profiler med krypterat lösenord + migrering
│   ├── local/CredentialCipher.kt    AES/GCM via Android Keystore
│   ├── local/FavoritesStore.kt      Favoriter per profil
│   └── http/HttpFetcher.kt          OkHttp med timeouts; strömmar stora svar
└── ui/
    ├── NorthStreamApp.kt            Tillståndsbaserad navigering
    ├── sources/                     Startvy + M3U-dialog + Xtream-inloggning
    ├── library/                     Library-vy, sektioner, guide, inställningar, seriedetalj
    ├── browse/                      Enkel kanalvy för M3U/demo
    ├── player/                      Media3-spelare med formatreserv och felpanel
    └── components/                  TvButton, TvTextField, fokus, lägen (loading/error/empty)
```

## Testdata (endast öppna, legitima källor)

`app/src/main/assets/demo_playlist.m3u` innehåller enbart offentligt publicerade testströmmar:

| Kanal | Källa |
| --- | --- |
| Big Buck Bunny (Mux) | Mux offentliga HLS-testströmmar |
| Apple BipBop | Apples HLS-exempel (devstreaming-cdn.apple.com) |
| Mux Test 001 | Mux offentliga HLS-testströmmar |
| Shaka Angel One | Google Shaka-demoassets |
| Sintel trailer | W3C:s testmedia (Blender Foundation, CC-BY) |

Inga privata IPTV-konton, lösenord eller leverantörs-URL:er finns i källkoden eller i testerna.
Alla testuppgifter är påhittade (`testuser` / `synthetic-pass` mot `panel.example`), och alla
API-tester körs mot MockWebServer.

## Verifierat resultat

Kört i molnmiljö (Ubuntu 24.04, JDK 17, Android SDK 34, Gradle Wrapper 8.7):

- `./gradlew testDebugUnitTest assembleDebug` → **BUILD SUCCESSFUL**
- **118 tester, 0 fel, 0 överhoppade**:
  - `M3uParserTest` 6, `M3uPlaylistRepositoryTest` 4 (inkl. att demolistan fortfarande är giltig)
  - `XtreamUrlsTest` 4 (normalisering, kodning, live/movie/series-URL:er)
  - `XtreamApiTest` 13 (MockWebServer: konto, live, VOD, serier, serieinfo, EPG + reserv-EPG,
    HTTP 503, HTML-svar, ogiltig JSON, timeout, saknade uppgifter – och att felmeddelanden
    aldrig innehåller användarnamn/lösenord)
  - `XtreamRepositoryTest` 2, `XtreamParserTest` 5
  - `XtreamContentParserTest` 15 (konto aktivt/utgånget/avvisat, filmer, serier, säsonger,
    avsnitt, base64-kodad EPG, tomma svar)
  - `XtreamLoginValidatorTest` 9 (protokoll, port, snedstreck, `player_api.php`, obligatoriska fält)
  - `PlaybackRequestsTest` 7 (formatordning, reserver, MIME-typer, query-URL:er)
  - `RedactionTest` 4, `SourceStoreTest` 6 (kryptering på disk, migrering, favoritisolering)
  - `SourcesScreenInteractionTest` 8, `XtreamLoginDialogTest` 8 (dolt lösenord, visa/dölj,
    valideringsfel, Anslut mot fejkad server, D-pad, Spara)
  - `LibraryScreenTest` 10 (sektioner, sökning, kategorier, favoritfilter, TV-guide, inställningar,
    fel + "Försök igen", D-pad-start av uppspelning, profilredigering)
  - `NavigationInteractionTest` 3 (Demokanaler → kanalvy, Tillbaka, felvy)
  - `XtreamCatalogStreamingTest` 11 (stor filkatalog från filström, lat inläsning, BOM,
    tomma/ofullständiga svar, post utan `stream_id`, avvisad inloggning, OOM förkläs inte)
  - `XtreamLargeCatalogApiTest` 1 (6 000 filmer över HTTP/MockWebServer)
  - `XtreamCatalogMemoryTest` 2 (12 000 filmer i 40 MB heap; gamla strategin får OOM)
- APK: `app/build/outputs/apk/debug/app-debug.apk`, ca **13 MB** (storleken varierar något mellan byggen).
- `aapt2 dump badging` bekräftar paketet `com.northstream.tv`, version 1.1.0,
  minSdk 24/targetSdk 34, leanback-launcher-activity, TV-banner och ikon.

**Inte verifierat automatiskt:** faktisk uppspelning, Keystore-kryptering och interaktion på en
fysisk Android TV/Google TV-enhet eller emulator – molnmiljön saknar enhetsemulering och
Android Keystore finns bara på en riktig enhet. Allt ovan är verifierat i JVM-/Robolectric-tester
som injicerar riktiga pek- och tangenthändelser, men en manuell kontroll återstår. Testa:
installera APK:n, lägg till din Xtream-profil med **Anslut** (kontrollera statusraden), öppna
Live-TV/Filmer/Serier/TV-guide, spela en kanal, och starta om appen för att se att profilen
finns kvar med krypterat lösenord.

Minnesfixen är verifierad i JVM med begränsad heap (40 MB) och i enhetstester, men enhetens
verkliga heap och leverantörens faktiska katalogstorlek syns bara på din TV. Om filmerna
fortfarande visar minnesfel behöver vi veta hur många filmer servern returnerar.

## Begränsningar och manuella steg

- **Ingen enhetsverifiering i molnet.** Se ovan; det är det enda som inte är automatiskt testat.
- Textinmatning på TV använder systemets skärmtangentbord. På en del TV-fjärrkontroller är det
  omständligt att skriva långa lösenord; använd en touchfjärr eller telefon-app om möjligt.
- Favoriter lagras per profil och kan rensas i Inställningar. Det finns ingen historik ännu.
- M3U-import är kvar men prioriteras efter Xtream; M3U-vyn visar livekanaler, inte film/serie.
- Klartext-HTTP är tillåtet eftersom många lagliga IPTV-leverantörer fortfarande använder HTTP
  (se `res/xml/network_security_config.xml`). Stäng av om din leverantör bara använder HTTPS.
- **Release-signering** för Play Store är ett manuellt steg: skapa en keystore, lägg in
  hemligheterna i GitHub Secrets och lägg till ett signerat release-steg i workflowen.
- Första gången du laddar ner en artifact kan GitHub kräva inloggning, även i publika repon.

## Bygga lokalt (valfritt)

```bash
export JAVA_HOME=/sökväg/till/jdk-17
export ANDROID_HOME=/sökväg/till/android-sdk   # platform-tools, platforms;android-34, build-tools;34.0.0
./gradlew testDebugUnitTest assembleDebug
```

`tools/generate_artwork.py` (Python + Pillow) återskapar TV-bannern och launcher-ikonerna;
resultatet är redan incheckat så bygget kräver aldrig Python.
