# NorthStream TV

Native Android TV / Google TV-app byggd med **Kotlin**, **Jetpack Compose for TV** och
**AndroidX Media3 ExoPlayer**. Projektet byggs helt i molnet med GitHub Actions – ingen dator
eller Android Studio krävs.

## Funktioner

**Gränssnitt (Compose for TV)**

- Sju destinationer i vänsterpanelen: **Hem**, **Live-TV**, **Filmer**, **Serier**, **Favoriter**,
  **TV-guide** och **Inställningar**. Panelen, korten och kategorilistorna är byggda för
  fjärrkontrollens D-pad (OK/Back) och fungerar även med pekskärm.
- **Hem** visar bara rader som har data: *Fortsätt titta*, *Favoritkanaler*, *Favoritfilmer*,
  *Favoritserier*, *Nya filmer* och *Nya serier*. Nya-raderna byggs enbart på leverantörens egna
  `added`/`last_modified`-tidsstämplar, aldrig på påhittade datum.
- Filmaffischer i 2:3, kanallogotyper, tydlig fokusram/skala, laddnings-, tom- och felvyer per
  sektion samt hantering av saknade bilder (initialbokstav i stället för trasig bild).
- Katalogerna renderas lazy (`LazyVerticalGrid`/`LazyRow`) och filtreringen räknas bara om när ett
  filter faktiskt ändras, så en katalog med tiotusentals filmer aldrig kopieras vid varje omritning.

**Favoriter (kanaler, filmer och serier)**

- Stjärna på varje kort i Live-TV, Filmer, Serier, M3U-vyn och i TV-guiden. Favoritstatus syns
  direkt i korten, och en stjärnfiltrerad vy finns i varje katalog.
- **Favoriter**-vyn samlar allt med filter för *Alla / Kanaler / Filmer / Serier*, direktuppspelning
  från korten och genvägar till sektionerna.
- Nycklar är stabila provider-id:n (`live:<id>`, `vod:<id>`, `series:<id>`) och lagras per profil.
  M3U-kanaler får id:n som härleds från ström-URL:en (FNV-1a), inte från listpositionen, så en
  omsorterad spellista tappar inte favoriter. Nyckelformatet är oförändrat sedan tidigare
  versioner, så redan sparade favoriter fungerar utan migrering.
- Ett tillfälligt nätverksfel eller en saknad post raderar aldrig favoriten: nyckeln ligger kvar och
  kortet dyker upp igen när katalogen finns. Dubbletter kan inte uppstå (`StringSet`), och
  favoriterna följer profilen. Antal saknade favoriter visas i vyn.

**TV-guide**

- Tidsbaserat rutnät: kanaler i vänsterkolumnen, programblock på en tidslinje med timmarkeringar,
  en markerad "nu"-linje och **PÅGÅR**-markering för aktuellt program.
- Programdetaljer med titel, kanal, start/sluttid och beskrivning, plus **Spela kanal** och
  favoritmarkering direkt i dialogen.
- Favoritfilter (`★ Favoritkanaler`), **Uppdatera** (tvingar ny hämtning) och start av en kanal
  direkt från guidekolumnen.
- Guiden hämtas som **XMLTV** i ett enda anrop (`xmltv.php`) och cachas i minnet i 10 minuter, så
  den gör aldrig ett anrop per synlig kanal. Saknar panelen XMLTV-data visas en förklaring och
  guiden faller tillbaka på den tidigare kanal-för-kanal-tablån (`get_short_epg` med
  `get_simple_data_table` som reserv) – ingen programinformation hittas på.
- Tiderna tolkas med den offset som står i XMLTV-dokumentet och visas i enhetens lokala tidszon.

**Fortsätt titta**

- Spelaren sparar position och längd per profil och objekt (max 20 poster). Endast metadata och en
  innehållsnyckel lagras – aldrig ström-URL:er eller inloggningsuppgifter.
- Ett påbörjat VOD-avsnitt/film visas på Hem med progressbar och "X min kvar"; nästa uppspelning
  fortsätter från sparad position (positioner under 5 s eller nära slutet ignoreras).
- Kan rensas i Inställningar och raderas när en profil tas bort.

**Spelare**

- Tydlig **X-knapp** uppe till höger, alltid synlig under uppspelning och åtkomlig med D-pad
  (Upp från kontrollerna, OK för att stänga).
- X-knappen, systemets backgest/Back-knapp och felpanelens **Tillbaka** använder samma
  stängningsfunktion: positionen sparas, den enda spelarinstansen stoppas och släpps, och appen
  återgår till vyn som startade uppspelningen. Inget ljud fortsätter i bakgrunden.
- Egna kontroller i Compose (paus/spela, −10 s, +10 s, tid och progress) som tonas ut automatiskt
  efter sex sekunder och visas igen vid första knapptryck. Ingen dubbel spelare skapas.
- Leverantörens format provas först (`allowed_output_formats`, `container_extension`) med
  reservformat (`.ts`, `.mp4`, `.mkv`) innan ett tydligt fel visas.

**Xtream Codes (prioriterad väg)**

- Inloggningsformulär: profilnamn (valfritt), serveradress med protokoll och port, användarnamn,
  lösenord (dolt som standard med **Visa lösenord**-knapp), **Anslut** och **Spara**.
- **Anslut** verifierar kontot mot `player_api.php` och visar status, utgångsdatum,
  anslutningsgräns och vilka format servern tillåter. **Spara** lagrar profilen på enheten.
- Fullständig API-klient för de dokumenterade anropen: `player_api.php` (konto),
  `get_live_categories`, `get_live_streams`, `get_vod_categories`, `get_vod_streams`,
  `get_series_categories`, `get_series`, `get_series_info`, `get_short_epg` (med
  `get_simple_data_table` som reserv) samt `xmltv.php` för TV-guiden.
- Kategorier, sökning och favoriter i varje sektion, laddningsindikatorer och tydliga
  felmeddelanden per sektion (ett trasigt API-område gömmer inte de andra).

**Övrigt**

- M3U/M3U8-spellistor via URL (kanaler, grupper, logotyper, `tvg-id`) som sekundärt alternativ.
- Inbyggd demolista med enbart öppna, offentliga testströmmar – fungerar utan konto.
- Profiler sparas lokalt och lösenord **krypteras med Android Keystore (AES/GCM)**.
  Äldre klartextposter migreras automatiskt vid första läsningen.
- Inget lösenord och inga fullständiga autentiserade URL:er skrivs till loggar; en
  redigeringsfunktion (`Redaction`) finns för URL:er som ändå behöver visas.

## Xtream: så byggs anropen

| Ändamål | Endpoint |
| --- | --- |
| Konto/status | `player_api.php?username=…&password=…` |
| Live | `action=get_live_categories` + `action=get_live_streams` |
| Film | `action=get_vod_categories` + `action=get_vod_streams` |
| Serier | `action=get_series_categories` + `action=get_series` + `action=get_series_info&series_id=…` |
| EPG (per kanal) | `action=get_short_epg&stream_id=…&limit=…`, reserv: `action=get_simple_data_table&stream_id=…` |
| EPG (hela kontot) | `xmltv.php?username=…&password=…` |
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

## TV-guiden: XMLTV i stället för ett anrop per kanal

`xmltv.php` returnerar hela kontots programtablå (flera megabyte för många kanaler). Svaret läses
därför som en **ström** och `XmltvParser` plockar bara ut `<programme>`-element för profilens
`epg_channel_id` inom det visade tidsfönstret (en timme bakåt, elva timmar framåt). Antalet
program som behålls är hårt begränsat (20 000) och parsern bygger aldrig ett DOM-träd, vilket
håller minnet platt även på billiga TV-boxar.

Resultatet cachas i minnet per profil i 10 minuter (`XtreamGuide`), så att bläddra mellan
sektioner inte hämtar guiden igen. **Uppdatera** tvingar en ny hämtning. Om panelen svarar med
HTML, 404 eller en tom tablå visas ett tydligt meddelande och den gamla kanalvisa tablån används
i stället – guiden fyller aldrig i program som leverantören inte skickat.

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

Nya vyer påverkar inte detta: Hem, Favoriter och guiden återanvänder katalogerna som redan är
inlästa, filtrerar dem bara när ett filter ändras och renderar lazy. Coil-cachen är begränsad
till `min(heap/8, 24 MB)` i stället för standardvärdet 25 % av heapen.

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
     skapas enklast som en GitHub Release (se "Begränsningar" nedan).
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
- Kör **`./gradlew testDebugUnitTest`** (179 JVM-/Robolectric-tester) och
  **`./gradlew assembleDebug`**.
- Laddar upp `app/build/outputs/apk/debug/app-debug.apk` med **`actions/upload-artifact@v4`**
  som artifacten `northstream-tv-debug-apk`. Vid testfel laddas även testrapporten upp.

Projektet använder **Gradle Wrapper 8.7**, AGP 8.5.2, Kotlin 2.0.21, compileSdk/targetSdk 34,
minSdk 24.

## Arkitektur

```
app/src/main/java/com/northstream/tv/
├── MainActivity.kt                  Compose for TV-startpunkt (immersive mode)
├── NorthStreamApplication.kt        Äger AppContainer + begränsad Coil-cache
├── core/AppContainer.kt             Manuell DI (lätt att byta mot Hilt)
├── data/
│   ├── model/Playlist.kt            PlaylistSource, Category, Channel, StreamKind
│   ├── model/Content.kt             Movie, SeriesSummary/Detail, EpgEntry, XtreamAccount
│   ├── ContentRepository.kt         Interface för Live/Filmer/Serier/EPG/Guide/Konto
│   ├── PlaylistRepository.kt        Interface + RemotePlaylistRepository
│   ├── Redaction.kt                 Tar bort uppgifter ur URL:er före visning/logg
│   ├── playback/PlaybackRequest.kt  Kandidatlistor per format + innehållsnyckel
│   ├── epg/Guide.kt                 Guide-modeller, tidsfönster, GuideRepository
│   ├── epg/XmltvParser.kt           Strömmande XMLTV-läsare + tidszonsmedveten tidsparser
│   ├── m3u/M3uParser.kt             Ren Kotlin-parser med URL-baserade stabila id:n
│   ├── m3u/M3uPlaylistRepository.kt
│   ├── xtream/XtreamApi.kt          API-klient med felöversättning
│   ├── xtream/XtreamGuide.kt        XMLTV-hämtning + 10-minuterscache per profil
│   ├── xtream/XtreamUrls.kt         URL-byggare (player_api.php, strömmar, xmltv.php)
│   ├── xtream/XtreamParser.kt       JSON → domänmodell (konto, VOD, serier, EPG)
│   ├── xtream/XtreamJson.kt         Tålig JSON-läsning + strömmande VOD-array
│   ├── xtream/XtreamLogin.kt        Formulärvalidering (ren Kotlin)
│   ├── xtream/XtreamRepository.kt   Repository för en profil
│   ├── local/SourceStore.kt         Profiler med krypterat lösenord + migrering
│   ├── local/CredentialCipher.kt    AES/GCM via Android Keystore
│   ├── local/FavoritesStore.kt      Typade favoriter per profil (live/vod/series)
│   ├── local/ContinueWatchingStore.kt  Positioner per profil, utan URL:er
│   └── http/HttpFetcher.kt          OkHttp med timeouts; strömmar stora svar
└── ui/
    ├── NorthStreamApp.kt            Tillståndsbaserad navigering + progresslagring
    ├── sources/                     Startvy + M3U-dialog + Xtream-inloggning
    ├── library/                     Hem, kataloger, favoriter, TV-guide, seriedetalj, inställningar
    ├── browse/                      Kanalvy för M3U/demo med favoritfilter
    ├── player/                      Media3-spelare med X-knapp, kontroller och resume
    └── components/                  MediaCard, TvButton, TvTextField, fokus, lägen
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
API- och XMLTV-tester körs mot MockWebServer eller inbyggda fixturer.

## Verifierat resultat

Kört i molnmiljö (Ubuntu 24.04, JDK 17, Android SDK 34, Gradle Wrapper 8.7):

- `./gradlew clean testDebugUnitTest assembleDebug` → **BUILD SUCCESSFUL**
- **179 tester, 0 fel, 0 överhoppade**:
  - `M3uParserTest` 8 (inkl. stabila id:n vid omsortering och dubbla URL:er),
    `M3uPlaylistRepositoryTest` 4
  - `XtreamUrlsTest` 4, `XtreamParserTest` 5
  - `XtreamApiTest` 13 (MockWebServer: konto, live, VOD, serier, serieinfo, EPG + reserv-EPG,
    HTTP 503, HTML-svar, ogiltig JSON, timeout, saknade uppgifter – och att felmeddelanden
    aldrig innehåller användarnamn/lösenord)
  - `XtreamGuideTest` 7 (XMLTV-mappning via `epg_channel_id`, okända kanaler, 10-minuterscache,
    tvingad uppdatering, HTML/404, kanaler utan EPG-id, saknade uppgifter)
  - `XmltvParserTest` 11 (offset i dokumentet, entiteter, CDATA, halvöppet tidsfönster,
    kanalfilter, programtak, avkortad XML, skräptider, lokal tidszon)
  - `XtreamContentParserTest` 15, `XtreamLoginValidatorTest` 9, `XtreamRepositoryTest` 2
  - `PlaybackRequestsTest` 7, `RedactionTest` 4
  - `SourceStoreTest` 6 (kryptering på disk, migrering, favoritisolering)
  - `FavoritesStoreTest` 7 (typade favoriter, dubbletter, persistens, profiler, gamla nycklar)
  - `ContinueWatchingStoreTest` 8 (position, klart-objekt, tak, isolering, ingen URL i lagringen,
    trasig payload)
  - `LibraryScreenTest` 10 (sektioner, sökning, kategorier, favoritfilter, guide-fallback,
    inställningar, fel + "Försök igen", D-pad-start av uppspelning, profilredigering)
  - `HomeAndFavoritesTest` 11 (Hem-rader bara med data, Fortsätt titta, favoritfilter,
    favoritvy med direktuppspelning, ta bort favorit, D-pad i sektionspanelen)
  - `GuideGridTest` 7 (rutnät, PÅGÅR, programdetaljer + spela kanal, favoritfilter, uppdatering,
    saknad/felande guide)
  - `PlayerScreenTest` 7 (X-knapp för live/film/avsnitt, X och backgest stänger och släpper
    spelaren, X nås med D-pad + OK, kontroller)
  - `NavigationInteractionTest` 4 (Demokanaler → kanalvy, Tillbaka, felvy, M3U-favorit + filter)
  - `SourcesScreenInteractionTest` 8, `XtreamLoginDialogTest` 8
  - `XtreamCatalogStreamingTest` 11, `XtreamLargeCatalogApiTest` 1
  - `XtreamCatalogMemoryTest` 2 (12 000 filmer i 40 MB heap; gamla strategin får OOM)
- APK: `app/build/outputs/apk/debug/app-debug.apk`, ca **13 MB** (storleken varierar något mellan byggen).
- `aapt2 dump badging` bekräftar paketet `com.northstream.tv`, version **1.2.0 (versionCode 4)**,
  minSdk 24/targetSdk 34, leanback-launcher-activity, TV-banner och ikon.

**Inte verifierat automatiskt:** faktisk uppspelning, Keystore-kryptering, TV-guidens utseende på
stor skärm och interaktion på en fysisk Android TV/Google TV-enhet eller emulator – molnmiljön
saknar enhetsemulering och Android Keystore finns bara på en riktig enhet. Testerna injicerar
riktiga pek- och tangenthändelser (inkl. D-pad) och använder en fejkad Media3-spelare för att
verifiera stängningslogiken, men en manuell kontroll återstår. Testa särskilt:

1. **Hem** – att raderna stämmer med ditt abonnemang och att "Fortsätt titta" dyker upp efter att
   du pausat en film och gått tillbaka.
2. **Favoriter** – markera kanal/film/serie, starta om appen och kontrollera att stjärnorna finns
   kvar och att Favoriter-vyn visar dem.
3. **TV-guide** – att din panel faktiskt publicerar `xmltv.php`; annars visas förklarande
   fallback. Kontrollera att tiderna stämmer med din tidszon och att "NU"-linjen ligger rätt.
4. **X-knappen** – att den syns i övre högra hörnet för live, film och avsnitt, att den nås med
   piltangenter och att ljudet tystnar direkt när du stänger.
5. Att Live-TV, filmer och serier fortfarande spelar som förut.

## Begränsningar och manuella steg

- **Ingen enhetsverifiering i molnet.** Se ovan; det är det enda som inte är automatiskt testat.
- **TV-guiden kräver XMLTV-stöd** hos leverantören för rutnätet. Utan det används den kanalvisa
  tablån, och då visas bara en kanal i taget.
- Guiden visar ett fönster på en timme bakåt och elva timmar framåt. Program utanför fönstret
  hämtas inte, och extremt stora tablåer klipps vid 20 000 program (markeras i vyn).
- **Fortsätt titta** gäller filmer och serieavsnitt. Livekanaler har ingen resume-position, och
  avsnitt som inte längre finns i katalogen visas inte på Hem (positionen sparas ändå per nyckel).
- Textinmatning på TV använder systemets skärmtangentbord. På en del TV-fjärrkontroller är det
  omständligt att skriva långa lösenord; använd en touchfjärr eller telefon-app om möjligt.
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
