# NorthStream TV 2.0

Native Android TV / Google TV-app byggd med **Kotlin**, **Jetpack Compose for TV** och
**AndroidX Media3 ExoPlayer**. Live-TV, TV-guide, filmer och serier är likvärdiga huvudområden,
utformade som en dedikerad IPTV-mottagare: mörkt tema, tydlig fokusram och ett förutsägbart
D-pad-flöde genom hela appen. Gränssnittet är inspirerat av hur en modern IPTV-box arbetar – all
kod, grafik och visuell identitet är appens egen.

Projektet byggs helt i molnet med GitHub Actions – ingen dator eller Android Studio krävs.

## Funktioner

### Live-TV

- **Trespaltsvy som i en mottagare**: sektionsrail, **kanalgrupper** i en textkolumn och en
  innehållsyta med **kanalinformation överst** och ett **EPG-rutnät under**.
- **Kanalinformationen** visar logotypen på svart, valt programs titel, tidsspann, progress,
  **kvarvarande minuter**, beskrivning, vad som är härnäst, kanalnamn och **favoritstjärna**.
- **EPG-rutnätet** har kanalnummer (leverantörens `num` / `tvg-chno`, annars listposition),
  logotyp och namn i vänsterkolumnen samt programblock på en halvtimmeslinje med datum, klocka
  och en markerad **nu-linje**. Fokuserade program scrollas automatiskt in i vyn.
- **Visa/Dölj info** fäller ihop kanalinformationen så rutnätet får mer plats.
- **Snabb kanalväxling**: knapparna *Kanal upp/ner* i gruppkolumnen och fjärrkontrollens egna
  kanalknappar (`CHANNEL_UP`/`CHANNEL_DOWN`, `PAGE_UP`/`PAGE_DOWN`) byter kanal i leverantörens
  ordning och radbryter vid slutet. Kanalbytet sker på **samma spelarinstans** – strömmen byts,
  spelaren skapas inte om.
- Favoritstjärna per kanal (i kanalraden och i informationsblocket), favoritfilter och genväg till
  hela TV-guiden.
- Egen sökning i kanalnamn, gruppfilter, sortering och *Hämta nu* i gruppkolumnen.
- Kanaler utan programdata får tomma rutnätsrader och en tydlig förklaring – ingen
  programinformation hittas på.

### TV-guide (EPG)

- Tidsbaserat **rutnät**: kanaler i vänsterkolumn, programblock på en tidslinje med
  halvtimmesmarkeringar, markerad **nu-linje** och **PÅGÅR** för aktuellt program.
- **Hela dygnet cachas**: fönstret är 6 timmar bakåt och 18 timmar framåt (24 h). Den tidigare
  12-timmarsperioden räckte inte för att bläddra till prime time eller bakåt i tablån.
- **Bläddring** med `◀ 3 t`, `Nu` och `3 t ▶` flyttar bara vyn inom det redan hämtade dygnet –
  inget nytt XMLTV-anrop och ingen omladdning av rutnätet.
- D-pad-navigering mellan kanaler och tider; fokuserade block scrollas automatiskt in i vyn.
- **Programdetaljer** med titel, kanal, start/sluttid, beskrivning, *Spela kanal* och
  favoritmarkering.
- Favoritfilter (`★ Favoritkanaler`), **Uppdatera** (tvingar ny hämtning) och start av kanal
  direkt från guidekolumnen.
- Kanaler utan programdata räknas och förklaras – ingen programinformation hittas på. Saknar
  panelen XMLTV-data används den kanalvisa tablån (`get_short_epg`, reserv
  `get_simple_data_table`).
- Tider tolkas med den offset som står i XMLTV-dokumentet och visas i enhetens lokala tidszon.

### Filmer

- **Trespaltsvy som i en mottagare**: sektionsrail, kategorikolumn och en innehållsyta med
  **hero** och **affischrad**. Den fokuserade filmen visas stort ovanför raden – backdrop tonad
  mot mörkret, titel, betyg, år, speltid, genre och handling – medan raden visar gruppens 2:3-
  affischer med betyg i hörnet och titel under.
- Sökning, sortering, favoritfilter och *Hämta nu* ligger som kompakta kontroller ovanför
  kategorilistan, så innehållsytan bara är bild och text. Kategorierna är en vanlig textlista
  med en mjuk grå markeringsrad i stället för en pill per rad.
- **Filminformationsvy** med titel, beskrivning, år, genre, speltid och betyg – endast metadata
  som leverantören faktiskt skickade. Saknas något visas en förklaring i stället för hittepå.
- **Spela** direkt från informationsvyn, **Fortsätt från mm:ss** när en position finns sparad,
  progressbar och favoritmarkering.
- **Back går tillbaka till samma kategori, samma sökning och samma kort** – katalogens filter
  ägs av arbetsytan och fokus återställs på filmen du kom ifrån.
- Den minnessnåla, **strömmade VOD-parsningen är oförändrad**: bara en film i taget tolkas.

### Serier

- Seriekatalogen använder **samma hero + affischrad** som filmerna (betyg och år när
  leverantören skickar dem) → **serieinformationsvy** →
  **säsongsväljare** → **avsnittslista** → uppspelning.
- Avsnittsrader med `S1 A4`, titel, speltid, beskrivning och progressbar där data finns.
- **SENAST SEDD** / **PÅBÖRJAD** markerar avsnitt med sparad position, och *Fortsätt 1x3*
  återupptar det senast sedda avsnittet.
- **Fortsätt titta** på Hem kan öppna serien och starta rätt avsnitt direkt.
- Favoritmarkering per serie, och **Back går stegvis tillbaka**: spelare → avsnitt → serie →
  bibliotek, med fokus på rätt avsnitt/serie.
- Säsonger och avsnitt hämtas en gång per serie; katalogen laddas aldrig om vid navigering.

### Hem, favoriter och gemensam sökning

- Appen **öppnar alltid i Favoriter**: sparade kanaler, filmer, serier och hela grupper ligger
  direkt vid start. **Hem**, Live-TV och katalogerna nås med samma rail som vanligt.
- **Hem** visar bara rader som har data: *Fortsätt titta* (filmer **och** serieavsnitt),
  *Favoritkanaler*, *Favoritfilmer*, *Favoritserier*, *Nya filmer* och *Nya serier*. Nya-raderna
  bygger enbart på leverantörens `added`/`last_modified`, aldrig på påhittade datum.
- Snabbknappar till **Live-TV** och **TV-guide** direkt i Hem-rubriken.
- **Favoriter** visar de stjärnmärkta kanalerna, filmerna och serierna i tre kategorier i stället
  för en blandad lista: `Kanaler` / `Filmer` / `Serier` (ingen "Alla") med antal per typ. Sparade
  grupper ligger först i sin egen kategori som genväg till hela kategorin. Stjärnan finns kvar i
  vyn så att en favorit kan tas bort. Ett sparat gruppkort öppnar katalogen med **gruppen vald och
  i fokus**: kategorilistan rullar fram till rätt rad även bland hundratals grupper. Nycklarna är
  stabila provider-id:n (`live:<id>`, `vod:<id>`, `series:<id>`), sparas per profil, och ett
  saknat objekt raderar aldrig favoriten.
- **Sök** söker samtidigt i kanaler, filmer, serier och – när leverantören har guide –
  **program i TV-guiden**. Träffarna är grupperade, fokuserbara och öppnas direkt: kanal/program
  startar uppspelning, film/serie öppnar informationsvyn.

### Spelare och X-knappen

- Tydlig **X-knapp** uppe till höger, alltid synlig under uppspelning och fokuserad direkt så att
  den nås med fjärrkontrollen.
- X-knappen, systemets backgest/Back-knapp och felpanelens *Tillbaka* använder **samma
  stängningslogik**: positionen sparas, den enda spelarinstansen stoppas och släpps, och appen
  återgår till vyn som startade uppspelningen. Inget ljud fortsätter i bakgrunden.
- **En spelarinstans per uppspelningsskärm.** Kanalbyte byter media item i samma ExoPlayer;
  snabba val gör att den senast valda kanalen vinner, och gamla förberedelser avbryts.
- Egna Compose-kontroller (paus/spela, −10 s, +10 s, kanal −/+, tid och progress) som tonas ut
  efter sex sekunder och visas igen vid första knapptryck.
- Leverantörens format provas först (`allowed_output_formats`, `container_extension`) med
  reservformat innan ett tydligt fel visas.

### Gränssnitt och fjärrkontroll

- Mottagarutseende: djup marinblå bakgrund och en tunn **ikonrail** som fäller ut
  sektionsnamnen när den har fokus och annars bara visar ikonerna, så katalogen får bredden.
  Fokuserat val är en **vit pill** med mörk text i railen; kategorikolumnen använder en mjuk grå
  rad i stället så att två val aldrig ser lika starka ut.
- **Filmer och Serier** är trepanelsvyer: rail, kategorikolumn och en innehållsyta där den
  fokuserade titeln visas i en **hero** med backdrop, metadata och handling ovanför gruppens
  **affischrad**. När fokus flyttas mellan affischerna byts heron till den film/serie som är på
  väg att väljas, och OK öppnar informationsvyn.
- **Hem** ligger på en helskärmsbakgrund: hemmets första tillgängliga bild (fortsätt titta,
  favorit eller nytt) tonas ut mot höger och nedåt så att rail, rubrik och kortrader förblir
  läsbara. Saknas bild återstår bara gradienten – inget påhittat omslag.
- **Live-TV** är en trespaltsvy som i en mottagare: grupper (med *Alla grupper* och *Favoriter*)
  till vänster, och till höger kanalinformation (logotyp, program, tid, kvarvarande minuter,
  kanalnamn och favorit) ovanför ett EPG-rutnät där kanalraden är kanallistan.
- Korten är genomskinliga med vit fokusring så att affischerna bär layouten; paneler, chips och
  progresslinjer använder samma accentfärg.
- Alla ikoner ritas med Canvas (`NavIcons.kt`), så appen slipper ett ikonbibliotek.
- D-pad, OK och Back fungerar i varje vy. Katalognas filter och fokus bevaras när spelaren eller
  en detaljvy öppnas, eftersom spelaren läggs ovanpå arbetsytan i stället för att ersätta den.
- Lazy rendering (`LazyColumn`, `LazyRow`, `LazyVerticalGrid`): en katalog med tiotusentals filmer
  kopieras eller filtreras inte om vid fokusförflyttning, och bara de affischer som syns på raden
  komponeras.
- **Kanal upp/ner** på fjärrkontrollen byter kanal direkt i Live-TV (och i spelaren), i
  leverantörens ordning, så informationspanelen behöver inte öppnas för att zappa.
- **Skriv för att söka**: en bokstav eller siffra var som helst i arbetsytan öppnar *Sök* med
  tecknet redan inskrivet. Händelsen fångas på bubblingspasset, så aktiva textfält behåller sina
  egna tecken och D-paden flyttar fokus som vanligt.
- **Filtrera grupper**: ett litet fält ovanför kategorilistan i Live-TV, Filmer och Serier
  begränsar hundratals leverantörsgrupper till de som matchar, utan att listans ordning ändras
  när fältet är tomt.
- **Filtrering och sortering körs på `Dispatchers.Default`** bakom en kort debounce (120 ms):
  föregående resultat ligger kvar på skärmen medan nästa räknas, så rutnätet varken hackar eller
  blinkar med en katalog på 200 000 titlar. Sökningen gör samma sak.
- Coil-cachen är begränsad till `min(heap/8, 24 MB)`. Guiden håller max 20 000 program och ett
  dygn, och cachas i 10 minuter per profil.

### Kataloger sparas på enheten

- Live-TV, filmer och serier hämtas **inte om vid varje start**. Katalogen ligger kvar som
  tabbseparerade rader (`filesDir/catalogs/<profil>`, `live` / `movies` / `series`) och läses
  lokalt tills den är äldre än det valda intervallet – då hämtas den automatiskt igen nästa gång
  appen startar.
- **Inställningar → Kataloger** väljer intervallet: **24 timmar**, **72 timmar** (standard) eller
  **1 vecka**. Förkortar du intervallet så att den sparade kopian redan är för gammal hämtas den
  direkt, utan att appen behöver startas om.
- Rubriken i Live-TV, Filmer och Serier visar `hämtad 12 nov 09:14`, så katalogens ålder syns.
- **Hämta nu** i samma rubrik hämtar alla tre katalogerna direkt, oavsett ålder. Knappen visar
  *Hämtar…* medan hämtningen pågår.
- Misslyckas hämtningen behålls den sparade katalogen, så en leverantör som ligger nere tömmer
  aldrig en sektion. Ett tomt svar sparas inte, och en katalog som hör till ett annat konto (eller
  en annan serveradress) används aldrig.
- Katalogerna läses **när sektionen öppnas**: Live-TV vid start, Filmer och Serier först när de
  öppnas (eller när deras flik i Favoriter väljs). En katalog som aldrig öppnas parsas aldrig, så
  starten väntar inte på ett filmbibliotek med 200 000 titlar. Fliken visar `(…)` tills dess
  katalog är inläst i stället för en missvisande nolla.
- När en profil tas bort försvinner även dess katalogfiler.

### Sortering

- Filmer, serier och Live-TV har en **sorteringsknapp** i rubriken (`Sortering: Standard`) som
  öppnar listan med val. Standard är leverantörens egen ordning, precis som tidigare.
- Filmer och serier: **senast inlagda först**, **bokstavsordning A–Ö**, **omvänd
  bokstavsordning Ö–A**, **högst betyg först** och **nyast först (år)**.
- Live-TV: **A–Ö** och **Ö–A**, eftersom kanalerna varken har betyg eller datum.
- Bokstavsordningen är svensk (Å, Ä och Ö efter Z, skiftlägesoberoende). Poster som saknar
  betyg eller år hamnar sist i de sorteringarna i stället för att räknas som noll, och lika
  värden behåller leverantörens ordning.
- Sorteringen sker lokalt på den redan inlästa listan – inget nytt anrop – och räknas bara om
  när listan eller valet ändras. Valet sparas och gäller nästa gång appen startas.
- **Favoriter följer samma val**: fliken *Kanaler* använder Live-TV:s ordning, *Filmer* använder
  Filmer:s och *Serier* Serier:s. Menyn finns även i favoritrubbriken och ändrar då samma
  inställning, så de två listorna kan aldrig visa olika ordning. Sparade grupper ligger alltid
  först, i namnområdning.

### Xtream Codes

- Inloggningsformulär: profilnamn (valfritt), serveradress med protokoll och port, användarnamn,
  lösenord (dolt som standard med **Visa lösenord**), **Anslut** och **Spara**.
- **Anslut** verifierar kontot mot `player_api.php` och visar status, utgångsdatum,
  anslutningsgräns och tillåtna format.
- API-klient för `player_api.php`, `get_live_categories`, `get_live_streams`,
  `get_vod_categories`, `get_vod_streams`, `get_series_categories`, `get_series`,
  `get_series_info`, `get_short_epg` (reserv `get_simple_data_table`) samt `xmltv.php`.
- Kategorier, sökning och favoriter i varje sektion, laddningsindikatorer och tydliga fel per
  sektion – ett trasigt API-område gömmer inte de andra.

### Språk

- Gränssnittet finns på **engelska** (standard, `app/src/main/res/values/strings.xml`) och
  **svenska** (`app/src/main/res/values-sv/strings.xml`). Alla skärmtexter hämtas med
  `stringResource`, så ett nytt språk är en ny `values-<språk>`-mapp.
- Enheter med annat språk än svenska får engelska. Det gäller även **fel och validering**:
  datalagret kastar typade fel (`UserMessage` med strängresurs och argument) i stället för
  färdiga meningar, och texten löses först där den visas – i Compose med `stringResource`.
  Nätverksfel, HTTP-status, Xtream-svar, TV-guidefel och inloggningsvalidering följer därför
  enhetens språk. Även speltid, avsnittsetiketter och kontosammanfattningen är resurser.
- Texter som bara är utvecklardiagnostik (loggrader och tekniska undantagsmeddelanden) är
  fortfarande engelska och visas aldrig för användaren.

### Övrigt

- M3U/M3U8-spellistor via URL (kanaler, grupper, logotyper, `tvg-id`, `tvg-chno`) som sekundärt
  alternativ, med samma favorit- och sökflöde.
- Inbyggd demolista med enbart öppna, offentliga testströmmar – fungerar utan konto.
- Profiler sparas lokalt och lösenord **krypteras med Android Keystore (AES/GCM)**. Äldre
  klartextposter migreras automatiskt vid första läsningen.
- Inget lösenord och inga fullständiga autentiserade URL:er skrivs till loggar; en
  redigeringsfunktion (`Redaction`) finns för URL:er som ändå behöver visas.
- **Fortsätt titta** lagrar bara innehållsnyckel, titel, bild-URL och position – aldrig
  ström-URL:er eller inloggningsuppgifter. Serieavsnitt sparar dessutom serie-id, säsong och
  avsnittsnummer så att rätt avsnitt kan öppnas igen; äldre poster utan dessa fält läses
  oförändrat och raderas aldrig.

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
och en inklistrad `…/player_api.php`-URL reduceras till basadressen. Felöversättning: timeout,
okänd värd, TLS-fel, HTTP-fel, HTML-svar och ogiltig JSON blir läsbara meddelanden utan
uppgifter i klartext.

## TV-guiden: XMLTV i stället för ett anrop per kanal

`xmltv.php` returnerar hela kontots programtablå (flera megabyte för många kanaler). Svaret läses
därför som en **ström** och `XmltvParser` plockar bara ut `<programme>`-element för profilens
`epg_channel_id` inom det visade dygnet. Antalet program som behålls är hårt begränsat
(20 000) och parsern bygger aldrig ett DOM-träd.

Resultatet cachas i minnet per profil i 10 minuter (`XtreamGuide`). Guiden hämtas en gång per
dygnsfönster; att bläddra i rutnätet är ren UI-state och gör inga nya anrop. **Uppdatera** tvingar
en ny hämtning. Om panelen svarar med HTML, 404 eller en tom tablå visas ett tydligt meddelande
och den kanalvisa tablån används i stället.

## Stora filmkataloger (minnesfix, oförändrad)

`get_vod_streams` är det enda Xtream-svaret utan praktisk storleksgräns. `HttpFetcher.useStream`
lämnar OkHttp-svaret som en `InputStream` och `XtreamJson.objectSequence` tolkar en film i taget.
Bara den färdiga `List<Movie>` behålls i minnet, och kategorierna hämtas före filmsvaret så att
båda svaren aldrig ligger i minnet samtidigt. Skyddet testas i `XtreamCatalogMemoryTest`
(12 000 filmer i 40 MB heap) och `XtreamCatalogStreamingTest`; de nya vyerna återanvänder samma
parsning och påverkar den inte.

## Fast nedladdningslänk (förberedd för Downloader)

**Repot är privat, så den här länken går inte att använda i Downloader i dag.** GitHub kräver
inloggning för filer i ett privat repo, och Downloader kan inte logga in – länken svarar 404.
Hämta därför APK:n som artifact från Actions enligt nästa avsnitt.

Länken är ändå förberedd: varje grönt bygge på `main` lägger APK:n i en release med den fasta
taggen `latest` och byter ut filen på samma plats, så adressen är konstant mellan versioner:

```
https://github.com/peternorlin7777/NorthStreamTV/releases/download/latest/northstream-tv.apk
```

Releaseposten döps om vid varje bygge till **NorthStream TV · bygge #N · &lt;commit&gt;**, och
anteckningarna visar byggtid, version och full commit – det är så du ser att filen är ny. Själva
publiceringsdatumet står kvar, eftersom GitHub behåller det när en release redigeras; titta på
titeln och commit-raden i stället för datumet.

Om repot någon gång blir publikt (*Settings → General → längst ner → Change visibility*) fungerar
den direkt i Downloader utan att något mer behöver ändras:

1. Installera **Downloader** (AFTVnews) på TV:n.
2. Öppna Downloader → **Browser** (URL-fältet) och skriv in länken ovan – eller använd
   **Search**-fliken och klistra in den.
3. Välj **Go**/**Download**. Filen sparas som `northstream-tv.apk`.
4. Öppna filen och välj **Installera**/**Uppdatera**. Alla byggen signeras med samma nyckel, så
   den installeras ovanpå den tidigare versionen.

Releasesidan i webbläsaren: `github.com/peternorlin7777/NorthStreamTV/releases/tag/latest`.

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
   - Tryck på **app-debug.apk**. Filen laddas ner direkt som en färdig APK – ingen zip och
     inget att packa upp, varken på mobilen eller på datorn.
4. **Flytta APK:n till TV:n** (välj en metod)
   - **Send files to TV** (finns både för Android-mobil och Android TV): installera på båda,
     skicka `app-debug.apk` från mobilen till TV:n och öppna den på TV:n.
   - **USB-minne** om TV:n har USB-port: kopiera APK:n till minnet och öppna den med en
     filhanterare på TV:n.
   - **Downloader (AFTVnews)** på TV:n kan hämta APK:n via den fasta länken i avsnittet
     **Fast nedladdningslänk** ovan – men bara om repot är publikt, vilket det inte är nu.
5. **Tillåt installation** – första gången måste du godkänna "Installera okända appar" för den
   app du använder (Send files to TV / filhanteraren).
6. **Starta NorthStream TV** från TV:ns apprad (bannern heter *NorthStream TV*). Öppna
   **Demokanaler** för att testa uppspelning utan konto, eller **Lägg till Xtream Codes** och
   anslut med dina egna uppgifter.

> APK:n är **debug-signerad** och avsedd för sideload/test. För Google Play krävs en egen
> release-nyckel (manuellt steg, se nedan). Artifacts sparas i 30 dagar.

Alla byggen signeras med samma nyckel (`keystore/northstream-debug.jks`, incheckad i repot), så en
ny version **installeras ovanpå den gamla** – inloggning, favoriter och inställningar ligger kvar och
du behöver inte skriva in uppgifterna igen. Tryck bara på APK:n på TV:n och välj **Uppdatera**.

## Automatiskt bygge (GitHub Actions)

`.github/workflows/build-apk.yml`:

- Triggas av `push` till `main` och `workflow_dispatch` (manuell start).
- Sätter upp **JDK 17 (Temurin)** med Gradle-cache.
- Installerar **Android SDK** (`platform-tools`, `platforms;android-34`, `build-tools;34.0.0`)
  och accepterar licenser – fungerar utan Android Studio.
- Kör **`./gradlew testDebugUnitTest`** (283 JVM-/Robolectric-tester) och
  **`./gradlew assembleDebug`**.
- Laddar upp `app/build/outputs/apk/debug/app-debug.apk` med **`actions/upload-artifact@v7`** som
  den **uppackade** artifacten `app-debug.apk` (`archive: false`), så att webbläsaren – även i
  mobilen – laddar ner en färdig APK i stället för en zip. Vid testfel laddas testrapporten upp.
- Publicerar APK:n som en **rullande release** med taggen `latest` (`northstream-tv.apk`). Filen
  ersätts på samma URL vid varje grönt bygge på `main`, så TV:ns Downloader-länk är konstant.
- Signerar med den incheckade debug-nyckeln och skriver ut certifikatets SHA-256 i loggen, så att
  en APK alltid kan installeras ovanpå den tidigare versionen.

Projektet använder **Gradle Wrapper 8.7**, AGP 8.5.2, Kotlin 2.0.21, compileSdk/targetSdk 34,
minSdk 24.

## Arkitektur

```
app/src/main/java/com/northstream/tv/
├── MainActivity.kt                  Compose for TV-startpunkt (immersive mode)
├── NorthStreamApplication.kt        Äger AppContainer + begränsad Coil-cache
├── core/AppContainer.kt             Manuell DI (lätt att byta mot Hilt)
├── data/
│   ├── model/Playlist.kt            PlaylistSource, Category, Channel (nummer, EPG-id)
│   ├── model/Content.kt             Movie (år/genre/speltid), SeriesDetail, Season, Episode, EpgEntry
│   ├── ContentRepository.kt         Interface för Live/Filmer/Serier/EPG/Guide/Konto
│   ├── PlaylistRepository.kt        Interface + RemotePlaylistRepository
│   ├── Redaction.kt                 Tar bort uppgifter ur URL:er före visning/logg
│   ├── playback/PlaybackRequest.kt  Kandidatlistor per format, innehållsnyckel, avsnittsmetadata
│   ├── epg/Guide.kt                 24-timmarsfönster, mini-EPG, GuideRepository
│   ├── epg/XmltvParser.kt           Strömmande XMLTV-läsare + tidszonsmedveten tidsparser
│   ├── m3u/M3uParser.kt             Ren Kotlin-parser med stabila id:n och tvg-chno
│   ├── m3u/M3uPlaylistRepository.kt
│   ├── xtream/XtreamApi.kt          API-klient med felöversättning
│   ├── xtream/XtreamGuide.kt        XMLTV-hämtning + 10-minuterscache per profil
│   ├── xtream/XtreamUrls.kt         URL-byggare
│   ├── xtream/XtreamParser.kt       JSON → domänmodell (konto, live, VOD, serier, EPG)
│   ├── xtream/XtreamJson.kt         Tålig JSON-läsning + strömmande VOD-array
│   ├── xtream/XtreamLogin.kt        Formulärvalidering (ren Kotlin)
│   ├── xtream/XtreamRepository.kt   Repository för en profil
│   ├── CachedContentRepository.kt   72-timmarskataloger på disk + manuell hämtning
│   ├── local/SourceStore.kt         Profiler med krypterat lösenord + migrering
│   ├── local/CredentialCipher.kt    AES/GCM via Android Keystore
│   ├── local/FavoritesStore.kt      Typade favoriter per profil (live/vod/series)
│   ├── local/CatalogCache.kt        Kanaler/filmer/serier som rader på disk
│   ├── local/CatalogSettings.kt     Förnyelseintervall + sortering per sektion
│   ├── local/ContinueWatchingStore.kt  Positioner + avsnittsmetadata, utan URL:er
│   └── http/HttpFetcher.kt          OkHttp med timeouts; strömmar stora svar
└── ui/
    ├── NorthStreamApp.kt            Navigering + spelaroverlägg + progresslagring
    ├── PlaybackSession.kt           Pågående uppspelning, kanallista och zapp-ordning
    ├── sources/                     Startvy + M3U-dialog + Xtream-inloggning
    ├── library/
    │   ├── LibraryScreen.kt         Arbetsyta, bakgrundsbild, fokus- och filterminne
    │   ├── SideNav.kt               Sektionsrail med ordmärke, ikoner och vit pill
    │   ├── LibraryViewModel.kt      Laddar sektionerna och guiden per profil
    │   ├── LivePane.kt              Live-TV: grupper, kanalinfo, EPG-rutnät, zapping
    │   ├── GuidePane.kt             EPG-rutnät, bläddring, programdetaljer, fallback
    │   ├── CatalogPane.kt           Kategori, hero med backdrop och affischrad (filmer/serier)
    │   ├── CatalogSort.kt           Sortering: standard, senast, A–Ö/Ö–A, betyg, år
    │   ├── SortButton.kt            Rubrikens sorteringsmeny (dialog)
    │   ├── CategoryFilter.kt        Filterfält för kategorilistan
    │   ├── MovieDetailPane.kt       Filminformation, metadata, resume, favorit
    │   ├── SeriesDetailScreen.kt    Säsonger, avsnitt, resume-markering, autoplay
    │   ├── SearchPane.kt            Gemensam sökning (kanal/film/serie/program)
    │   ├── HomePane.kt              Hem-rader, fortsätt titta, favoriter, genvägar
    │   ├── FavoritesPane.kt         Alla favoriter med filter + katalogens sortering
    │   ├── SettingsPane.kt          Konto, lagring, rensning
    │   └── MediaMeta.kt             Formatering av speltid/betyg (aldrig påhittat)
    ├── browse/                      Kanalvy för M3U/demo med favoritfilter
    ├── player/                      Media3-spelare med X-knapp, zapping och resume
    └── components/                  MediaCard, FocusableTile, NavPill, NavIcons, TvButton, lägen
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
- **283 tester, 0 fel, 0 överhoppade** i 36 testklasser. Nytt/uppdaterat för 2.0:
  - `LiveTelevisionTest` 9 (kanalnummer och programrutor, information överst, visa/dölj info,
    favorit i rad och info, kanal upp/ner med radbrytning, kanalval till spelaren, guide-genväg,
    kanal utan EPG)
  - `MovieDetailTest` 7 (katalog → informationsvy, metadata, saknad metadata, uppspelning,
    favorit, resume, back med bevarat filter och fokus)
  - `SeriesFlowTest` 7 (säsonger/avsnitt, säsongsväljare, metadata/favorit, SENAST SEDD +
    fortsätt, avsnittsmetadata för resume, första avsnittet, back till katalogen)
  - `UnifiedSearchTest` 7 (kanal/film/serie i en sökning, direkta träffar, EPG-program,
    kort sökning, inga träffar)
  - `PlaybackSessionTest` 5 (zapp-ordning, radbrytning, en kanal, live-nyckel)
  - `PlayerScreenTest` 11 (X-knapp för live/film/avsnitt, backgest, D-pad, kanalknappar,
    kanalbytesknappar, **samma spelarinstans** vid snabba kanalbyten, inga zapp-knappar för film)
  - `GuideGridTest` 8 (rutnät, PÅGÅR, programdetaljer + spela kanal, favoritfilter, uppdatering,
    **24-timmarsfönster och bläddring utan nytt anrop**, fallback, fel)
  - `GuideWindowTest` 6 (dygnsfönster, förskjutning, mini-EPG nu/nästa, tom data)
  - `MediaMetaTest` 7 (speltid i tre format, betyg, avsnittsetiketter på svenska och engelska,
    aldrig påhittat)
  - `LocalizedErrorsTest` 4 (datalagrets HTTP-fel och inloggningsvalidering blir engelska under
    standardspråket och svenska under `sv`)
  - `HomeAndFavoritesTest` 14 (Hem-rader, fortsätt titta för film **och serieavsnitt**,
    Favoriter i tre kategorier med direktuppspelning, D-pad)
  - `ContinueWatchingStoreTest` 10 (position, avsnittsmetadata över omstart, äldre poster,
    tak, isolering, ingen URL i lagringen, trasig payload)
  - `XtreamContentParserTest` 16 (filmmetadata år/genre/handling/speltid, kanalnummer,
    `providerId` för serier, oförändrad VOD/serie/EPG-parsning)
  - `M3uParserTest` 9 (inkl. `tvg-chno`/`channel-number`)
  - `CachedContentRepositoryTest` 11 (sparad katalog används i 71 timmar, hämtas om efter 72,
    *Hämta nu* går förbi cachen, valt intervall styr färskheten, trasig hämtning faller tillbaka
    på disken, tabbar/radbrytningar i titlar överlever, annat konto används aldrig, tomt svar
    sparas inte)
  - `CatalogSortTest` 9 (standardordning orörd, svensk A–Ö/Ö–A, senast inlagda, betyg och år
    med saknade värden sist, stabil ordning vid lika värden, betyg i tre format, rätt fält för
    film/serie/kanal)
  - `LibraryScreenTest` 19 (bl.a. intervallvalet i Inställningar, sorteringsvalet,
    favoritlistans följsamhet, kanalknapparna, skriv-för-att-söka, gruppfiltret,
    filtrering utanför UI-tråden, lat katalogläsning och *Hämta nu*),
    `NavigationInteractionTest` 4, `SourcesScreenInteractionTest` 8,
    `XtreamLoginDialogTest` 8, `FavoritesStoreTest` 7, `SourceStoreTest` 6,
    `PlaybackRequestsTest` 7, `RedactionTest` 4
  - `XtreamApiTest` 13, `XtreamGuideTest` 7, `XmltvParserTest` 11, `XtreamCatalogStreamingTest` 11,
    `XtreamCatalogMemoryTest` 2 (12 000 filmer i 40 MB heap), `XtreamLargeCatalogApiTest` 1
- APK: `app/build/outputs/apk/debug/app-debug.apk`, ca **13 MB** (storleken varierar något mellan
  byggen). `aapt2 dump badging` bekräftar paketet `com.northstream.tv`, version **2.0.0
  (versionCode 5)**, minSdk 24/targetSdk 34, leanback-launcher-activity, TV-banner och ikon.

**Inte verifierat automatiskt:** faktisk uppspelning mot en leverantör, Keystore-kryptering,
betende på en fysisk Google TV/Android TV-box, och det visuella intrycket på stor skärm.
Molnmiljön saknar enhetsemulering och Android Keystore finns bara på en riktig enhet. Testerna
injicerar riktiga pek- och tangenthändelser (inkl. D-pad och kanalknappar) och använder en fejkad
Media3-spelare för att verifiera stängnings- och kanalbyteslogiken, men en manuell kontroll
återstår – se listan nedan.

## Manuellt att testa på fysisk Google TV

1. **Live-TV** – att kanalnummer och logotyper stämmer, att programrutnätet visar rätt program och
   nu-linje, samt att `Visa/Dölj info` ger rutnätet mer plats.
2. **Kanalväxling** – `Kanal upp/ner` i panelen och fjärrkontrollens `CHANNEL_UP/DOWN` under
   uppspelning. Kontrollera att ljudet byts direkt, att inget dubbelt ljud hörs och att
   leverantörens anslutningsgräns inte slår till vid snabba byten.
3. **TV-guiden** – att panelen publicerar `xmltv.php`, att tiderna stämmer med din tidszon,
   att nu-linjen ligger rätt och att `◀ 3 t` / `3 t ▶` bläddrar utan att ladda om.
4. **Filmer** – att informationsvyn visar år/genre/speltid/betyg när panelen skickar dem, att
   *Fortsätt från* återupptar rätt position och att Back landar på samma kort och kategori.
5. **Serier** – att säsongsval, SENAST SEDD och *Fortsätt* öppnar rätt avsnitt, samt att Back
   går spelare → avsnitt → serie → bibliotek.
6. **X-knappen** – att den syns uppe till höger för live, film och avsnitt, att den nås direkt
   med piltangenter och att ljudet tystnar omedelbart.
7. **Favoriter och Fortsätt titta** – starta om appen och kontrollera att stjärnor och positioner
   finns kvar per profil.
8. **Sök** – att träffar från kanal, film, serie och EPG öppnas med OK.

## Begränsningar och manuella steg

- **Ingen enhetsverifiering i molnet.** Se ovan.
- **TV-guiden kräver XMLTV-stöd** hos leverantören för rutnätet. Utan det används den kanalvisa
  tablån, och då visas bara en kanal i taget.
- Guiden visar ett dygn (6 timmar bakåt, 18 framåt). Program utanför dygnsfönstret hämtas inte,
  och extremt stora tablåer klipps vid 20 000 program (markeras i vyn).
- **Sök** arbetar mot de kataloger och den guide som redan är inlästa. Den gör inga
  serversökningsanrop, så en mycket stor katalog kan behöva laddas klart först.
- **Fortsätt titta** gäller filmer och serieavsnitt. Livekanaler har ingen resume-position.
  Avsnitt som inte längre finns i katalogen visas inte på Hem, men positionen sparas.
- M3U-import är kvar men prioriteras efter Xtream; M3U-vyn visar livekanaler, inte film/serie.
- Textinmatning på TV använder systemets skärmtangentbord. På en del TV-fjärrkontroller är det
  omständligt att skriva långa lösenord; använd en touchfjärr eller telefon-app om möjligt.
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
