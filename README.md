# NorthStream TV

Native Android TV / Google TV-app byggd med **Kotlin**, **Jetpack Compose for TV** och
**AndroidX Media3 ExoPlayer**. Projektet byggs helt i molnet med GitHub Actions – ingen dator
eller Android Studio krävs.

## Funktioner

- M3U/M3U8-spellistor via URL (kanaler, grupper, logotyper, `tvg-id`).
- Xtream Codes (`player_api.php`): livekategorier och livekanaler, spellist-URL:er byggs automatiskt.
- Källor sparas lokalt på enheten och kan tas bort.
- Kanalbläddring med kategorier och sökning, D-pad-anpassat gränssnitt.
- Uppspelning i helskärm med ExoPlayer (HLS, DASH och MP4).
- Inbyggd demolista med enbart öppna, offentliga testströmmar.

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
   **Demokanaler** för att testa uppspelning utan konto.

> APK:n är **debug-signerad** och avsedd för sideload/test. För Google Play krävs en egen
> release-nyckel (manuellt steg, se nedan). Artifacts sparas i 30 dagar.

## Automatiskt bygge (GitHub Actions)

`.github/workflows/build-apk.yml`:

- Triggas av `push` till `main` och `workflow_dispatch` (manuell start).
- Sätter upp **JDK 17 (Temurin)** med Gradle-cache.
- Installerar **Android SDK** (`platform-tools`, `platforms;android-34`, `build-tools;34.0.0`)
  och accepterar licenser – fungerar utan Android Studio.
- Kör **`./gradlew testDebugUnitTest`** (32 JVM-tester, varav 11 interaktionstester) och
  **`./gradlew assembleDebug`**.
- Laddar upp `app/build/outputs/apk/debug/app-debug.apk` med **`actions/upload-artifact@v4`**
  som artifacten `northstream-tv-debug-apk`. Vid testfel laddas även testrapporten upp.

Projektet använder **Gradle Wrapper 8.7**, AGP 8.5.2, Kotlin 2.0.21, compileSdk/targetSdk 34,
minSdk 24.

## Arkitektur

```
app/src/main/java/com/northstream/tv/
├── MainActivity.kt              Compose for TV-startpunkt (immersive mode)
├── NorthStreamApplication.kt    Äger AppContainer
├── core/AppContainer.kt         Manuell DI (lätt att byta mot Hilt)
├── data/
│   ├── model/Playlist.kt        PlaylistSource, Category, Channel, StreamKind
│   ├── PlaylistRepository.kt    Interface + RemotePlaylistRepository (väljer protokoll)
│   ├── m3u/M3uParser.kt         Ren Kotlin-parser, helt enhetstestad
│   ├── m3u/M3uPlaylistRepository.kt
│   ├── xtream/XtreamUrls.kt     URL-byggare (live/movie/series)
│   ├── xtream/XtreamParser.kt   JSON → domänmodell, flexibla id-typer
│   ├── xtream/XtreamRepository.kt
│   ├── local/SourceStore.kt     Sparade källor (SharedPreferences)
│   └── http/HttpFetcher.kt      OkHttp med timeouts
└── ui/                          Compose for TV: Sources, Browse, Player
```

Utbyggnadspunkter som redan finns i modellen:

- **Filmer/serier**: `StreamKind.MOVIE/SERIES` och `XtreamUrls.movieStreamUrl/seriesStreamUrl`
  finns; lägg till `get_vod_streams`/`get_series` i `XtreamRepository` och en flik i Browse.
- **EPG**: `Channel.epgChannelId` fylls redan från `tvg-id` / `epg_channel_id`; lägg till
  `xmltv.php` i en ny repository och en EPG-vy.
- **Favoriter/historik**: nya repositories vid sidan av `PlaylistRepository`; UI:t är
  tillståndsbaserat (`ui/NorthStreamApp.kt`) och enkelt att bygga ut till en `NavHost`.

## Testdata (endast öppna, legitima källor)

`app/src/main/assets/demo_playlist.m3u` innehåller enbart offentligt publicerade testströmmar:

| Kanal | Källa |
| --- | --- |
| Big Buck Bunny (Mux) | Mux offentliga HLS-testströmmar |
| Apple BipBop | Apples HLS-exempel (devstreaming-cdn.apple.com) |
| Mux Test 001 | Mux offentliga HLS-testströmmar |
| Shaka Angel One | Google Shaka-demoassets |
| Sintel trailer | W3C:s testmedia (Blender Foundation, CC-BY) |

Inga privata IPTV-konton, lösenord eller leverantörs-URL:er finns i källkoden. Alla
uppgifter du själv lägger in sparas bara lokalt på enheten.

## Verifierat resultat

Kört i molnmiljö (Ubuntu 24.04, JDK 17, Android SDK 34, Gradle Wrapper 8.7):

- `./gradlew testDebugUnitTest assembleDebug` → **BUILD SUCCESSFUL**
- **32 tester, 0 fel, 0 överhoppade**:
  - `M3uParserTest` 6 tester
  - `M3uPlaylistRepositoryTest` 4 tester (inkl. att den medföljande demolistan är giltig)
  - `XtreamParserTest` 5 tester
  - `XtreamRepositoryTest` 2 tester (mot MockWebServer)
  - `XtreamUrlsTest` 4 tester
  - `SourcesScreenInteractionTest` 8 tester (Robolectric + Compose): pektryck och D-pad
    (DPAD_CENTER) på alla tre startknapparna, M3U- och Xtream-formulären, Spara/Avbryt,
    valideringsfel och att åtgärdsknapparna ligger inom skärmen på 720p.
  - `NavigationInteractionTest` 3 tester (Robolectric + Compose): Demokanaler → kanalvy med
    den medföljande testdatat, Tillbaka till startskärmen, samt felvy med tydligt meddelande
    och "Försök igen" när laddningen misslyckas.
- APK: `app/build/outputs/apk/debug/app-debug.apk`, ca **13 MB**.
- `aapt2 dump badging` bekräftar paketet `com.northstream.tv`, version 1.0.1,
  minSdk 24/targetSdk 34, leanback-launcher-activity, TV-banner och ikon.

**Interaktionsfix (v1.0.1):** Startknapparna och dialogknapparna använder nu `TvButton`
(foundation `clickable` + TV-fokusvisualisering) i stället för `androidx.tv.material3.Button`.
Compose for TV 1.0.0 kopplar nämligen `onClick` enbart till D-pad/Enter-tangenter och
tillgänglighetsåtgärden – komponenten har ingen pekinmatning alls, så tryck på skärmen
ignorerades. Dessutom sätts startfokus först efter att layouten är klar (tidigare svaldes
undantaget), och formulärens Spara/Avbryt ligger nu i en fast sidfot så att de alltid syns.
En tillfällig diagnostikpanel högst upp visar varje registrerat tryck och resultatet.

**Inte verifierat automatiskt:** faktisk uppspelning och interaktion på en fysisk
Android TV/Google TV-enhet eller emulator – molnmiljön saknar enhetsemulering. Interaktionerna
är verifierade i JVM-tester som injicerar riktiga pek- och tangenthändelser, men en manuell
kontroll på enheten (både pekskärm och fjärrkontroll) återstår. Testa genom att installera
APK:n, trycka på de tre startknapparna och öppna **Demokanaler**.

## Begränsningar och manuella steg

- Endast **livekanaler** visas i UI:t i dag; filmer, serier, EPG, favoriter och historik är
  förberedda i arkitekturen men inte byggda.
- Inloggningsuppgifter sparas **okrypterat** i appens SharedPreferences (endast på enheten).
  Byt till `EncryptedSharedPreferences`/DataStore om källor ska synkas.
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
