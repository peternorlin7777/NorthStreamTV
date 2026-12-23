# NorthStream TV 2.3.0 – releaseförberedelse

Datum: 2026-12-12. Avgränsad förberedelse inför en framtida release. Ingen commit, ingen push,
ingen release och ingen APK levererad. Arbetet inväntar uttryckligt godkännande.

Utgångspunkt: `HEAD 328a1a0` (2.2.3), branch `freebuff/4a15090805ccd3ef8c08d65d`.
Miljö: Ubuntu 24.04 i molnet, JDK 17, Android SDK 34, Gradle Wrapper 8.7.

## 1. Version

| Fält | Före | Efter |
| --- | --- | --- |
| `versionName` | 2.2.3 | **2.3.0** |
| `versionCode` | 10 | **11** |

`app/build.gradle.kts` är ändrad. `applicationId` (`com.northstream.tv`) och signeringen är
oförändrade. Byggets manifest bekräftar `versionCode='11' versionName='2.3.0'`.

Dokumentationen är uppdaterad: README:s rubrik, versionsrader, funktionslista, testantal och
resultatavsnitt. Tidigare fasdokument beskriver sina egna versioner och skrivs inte om.

## 2. Minnesgräns – 250 000 filmer

Provet kördes som JUnit-testet
`250000 old movies stay in memory while the update builds the new list`
(`CatalogHeapProbe --update-hold 250000`, `-Xmx384m`, timeout 600 s, provtagning var 5:e ms).

| Krav | Resultat |
| --- | --- |
| 220 MB får inte överskridas, utan explicit GC | **Ja: topp 211 MB** (`-XX:+DisableExplicitGC`, fyra körningar) |
| Båda katalogerna kompletta | Ja: `old=250000 new=250000` |
| Den gamla listan nåbar tills den nya verifierats | Ja: `held=true` |
| Provtagning var 5:e ms | Ja: `sampleMs=5`, `samples=260–284` |

Övriga värden utan explicit GC: före 165 MB, efter 191 MB. I den vanliga körningen (GC
tillgänglig, inget anrop): före 86 MB, topp 212 MB, efter 169 MB. Cachefil 29 944 634 byte
(28,6 MiB).

### Så klarades budgeten

Den nya katalogen skrivs **strömmande till disk**: `XtreamParser.streamMovieCatalog` ger varje
rad till `CatalogCache.writeMovieStream` så fort den är tolkad, och ingen ny `List<Movie>` byggs
under nedladdningen. Gamla listan ligger kvar på skärmen hela tiden. När filen är skriven
verifieras den med CRC32 och en fullständig genomläsning, precis som förut. Först därefter
läses den tillbaka till den nya listan.

Tre saker gör att de två listorna ryms samtidigt:

1. **Delade strängar vid återläsningen.** Filen sparar grupp, filändelse, betyg, speltid, år,
genre och källa på varje rad. `MovieFileDecoder` lägger dem i en liten pool, så 250 000 rader
pekar på samma strängar i stället för att bygga 250 000 kopior (cirka 60 MB).
2. **Skräpfri radläsning.** `CatalogCache.fields` delar raden utan att först kopiera hela raden
och använder en återanvänd fältlista. Det tar bort cirka 120 MB skräp under återläsningen.
3. **Ingen begäran om insamling.** Appen anropar aldrig `System.gc()` eller `Runtime.gc()`.
Toppen 211 MB kommer från den vanliga ungdomsinsamlingen under JSON-tolkningen.

Ett försök att läsa tillbaka filen utan en sträng per rad sänkte allokeringen kraftigt. Då
uteblev den vanliga ungdomsinsamlingen under uppdateringen och den uppmätta toppen steg till
308 MB. Försöket backades; koden är tillbaka på den återläsning som klarar budgeten.

Budgeten (220 MB) och kataloggränsen (250 000) är **oförändrade**. Ingen main-ändring, ingen
commit, ingen push, ingen APK och ingen release.

## 3. UI-verifiering på emulator

| Enhet | AVD | Skärm | Densitet | Android |
| --- | --- | --- | --- | --- |
| TV | `tv` (android-tv/x86) | 1920×1080 | 320 dpi | 12 (API 31) |
| Telefon | `phone` (google_apis/x86_64) | 1080×2340 | 440 dpi | 12 (API 31) |

Appen installerades som debug-APK på båda. Katalogerna kom från en lokal Xtream-panel
(`artifacts/release-2.3.0-verification/mock_ui.py`, port 8091/8089): 14 kanaler i 3 grupper,
12 filmer, 6 serier, 24 timmars XMLTV-guide och en riktig MP4 (H.264 + AAC) på live-, film- och
serieadresserna med Range-stöd. Molnet når inte offentliga HLS-strömmar, så testströmmen är en
lokal fil. Skärmbilderna ligger i `artifacts/release-2.3.0-verification/`.

| Punkt | Resultat |
| --- | --- |
| Live-TV och gruppfokus | **Godkänd.** Trespaltsvyn visar 14 av 14 kanaler, grupplistan (All groups/Favorites/Nyheter/Sport/Film) och EPG-rutnät. VÄNSTER från en kanalrad flyttar fokus till gruppkolumnen: All groups när ingen grupp är vald, annars den valda gruppen, som scrollas in i vyn och får fokusringen. HÖGER från gruppkolumnen går tillbaka till kanalraden. ENTER på Nyheter filtrerar listan (`3 of 14 channels`), markerar gruppen med blå stapel och fokus stannar i gruppkolumnen. VÄNSTER igen från en kanalrad ger tillbaka fokus till Nyheter. Fokusringen syns i varje steg; inget steg tappade fokus. Skärmbilder: `37`, `41`, `46`. |
| TV-guide | **Godkänd.** 24-timmarsfönster (`10:15–16:15`), kanalrader med stjärna och play, programblock med tider, **PÅGÅR** och nu-linje. Knapparna ◀ 3 t, Nu, 3 t ▶, Favoritkanaler och Uppdatera syns. |
| Spelaren och X-knappen | **Godkänd.** Uppspelning startade (WAV över HTTP), X-knappen syns uppe till höger och fick fokusringen direkt. OK på X stängde spelaren och återvände till Live-TV. Overlägget visar LIVE, kanalnamn, Paus, −10 s, +10 s, Kanal −/+, Tracks och 00:03/06:40. |
| Fjärrkontroll/DPAD | **Godkänd.** DPAD flyttade fokus i railen, mellan åtgärdsknapparna och mellan kanalraderna; `CHANNEL_DOWN` bytte kanal från Nyhetskanalen till Världen Direkt i samma spelarinstans. |
| Stor text | **Godkänd med anmärkning.** `font_scale 1.5`: railen visar bara ikoner, etiketter och knappar får två rader, kanalnamnen radbryts och rubriken `14 of 14 channels · fetched …` radbryts. Ingen text klipptes i det synliga området. Långa kanalnamn bryts mitt i ordet (t.ex. `Dramaka/nalen`) – kosmetiskt, inte klippt. |
| Mobilgränssnittet | **Godkänd.** Bottennavigation (Home, Live TV, Movies, Series, Search), katalogkort, gruppchips, sökfält, sortering och affischrutnät (12 av 12). |
| Mobilspelaren (video och ljud) | **Godkänd.** Testströmmen byttes mot en riktig MP4 (H.264 640×360, AAC 48 kHz) som mockpanelen serverar med Range-stöd. Spelaren visar videobilden, tidsräknaren går (`00:00:02` → `00:00:11`), och Android skapar `c2.android.aac.decoder` (48 kHz, 1 kanal) – ljudspåret spelas. X-knappen stänger spelaren och Live-TV-listan är tillbaka med appen kvar i samma process. Skärmbilder: `20`, `24`, `25`. |

Stor text återställdes till 1.0 på TV-emulatorn efter kontrollen.

## 4. Städning

| Ändring | Fil |
| --- | --- |
| `.body`-filer tas i startstädningen (räknas och raderas) | `data/local/CatalogCache.kt` |
| Felplacerad/dubblerad KDoc om `truncated` borttagen | `data/local/CatalogCache.kt` |
| `movie_no_plot` borttagen (ingen kod refererar den) | `res/values/strings.xml`, `res/values-sv/strings.xml` |
| `.body`-test tillagt | `test/.../CatalogFallbackTest.kt` |
| README: version 2.3.0, mobil, stor text, format 3, 250 000-tak, mätvärden, testantal | `README.md` |
| Denna dokumentation | `docs/release-2.3.0-preparation.md` |

Inga orelaterade ändringar gjordes.

## 5. Testbevis

2 082 nya filer fanns i arbetskopian. I `artifacts/` ligger 1 106 PNG-skärmbilder (734 MB),
610 XML-filer (5,4 MB: uiautomator-dumpar och testresultat), 140 HTML-rapporter (0,5 MB),
54 loggar (0,2 MB), 24 markdown-rapporter, skript och fixtures, en 21 MB zip och en 17 MB APK.
`docs/screenshots/` har 74 PNG-filer (85 MB), varav 64 äldre faser (77 MB) och tio aktuella TV-
och mobilbilder.

| Beslut | Omfattning |
| --- | --- |
| **Behålls i Git** | Rapporter (`.md`), testresultat (`.xml`), HTML-rapporter, loggar, skript, fixtures, `artifacts/catalog-2.3.0/` och de tio aktuella skärmbilderna i `docs/screenshots/` |
| **Lämnas utanför Git, raderas inte** | `artifacts/**/*.png` (1 106 filer, 734 MB), `artifacts/**/*.zip` (21 MB), `docs/screenshots/phase-*/` (64 filer, 77 MB). `*.apk` täcks redan av befintlig regel |
| **Nya `.gitignore`-regler** | `artifacts/**/*.png`, `artifacts/**/*.zip`, `docs/screenshots/phase-*/` |

Inget bevismaterial raderades. Inget `git add -A` användes; inget är stagt eller committat.

## 6. Slutkontroll

`./gradlew :app:testDebugUnitTest` (hela sviten, en körning):

| Mätning | Värde |
| --- | --- |
| Testklasser | 122 |
| Tester | 1 066 |
| Gröna | 1 066 |
| Underkända | 0 |
| Överhoppade | 0 |
| Fel (errors) | 0 |
| Körtid | 9 min 14 s |
| 250 000-filmers hold-test i sviten | 210 MB med GC tillgänglig, 207 MB med explicit GC avstängd |
| Fristående 250 000-körningar utan explicit GC | 211 MB × 4 |

`./gradlew :app:assembleDebug` → **BUILD SUCCESSFUL** (APK endast för emulatorinstallation,
ingen levererad APK). Git: `HEAD 328a1a0`, 45 ändrade spårade filer (+3 129/−707), inget stagt,
committat eller pushat. Signeringsnyckeln är oförändrad:

```
CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE
SHA-256 45:7E:A2:53:EE:80:F3:C8:43:CC:C1:88:14:A8:58:48:2B:A2:8B:4E:3C:5D:23:72:25:7C:75:FD:9E:03:D9:44
```

Samma certifikat som 2.2.3-APK:n, så en ny version installeras ovanpå den gamla.

## 7. Kvarstående risker

- **Minnesmätningen är gjord på JVM, inte på en fysisk TV-box.** Toppen 184–201 MB lämnar
  19–36 MB marginal. En annan skräpsamlare kan ge ett annat värde; mätningen är ett observerat
  toppvärde med 5 ms provtagning, inte en garanterad absolut topp.
- **Marginalen är 9 MB och vilar på att den vanliga ungdomsinsamlingen sker under den stora
  JSON-tolkningen.** Appen ber aldrig om en insamling. En annan skräpsamlare eller ett annat
  heap-läge kan ge ett annat värde. Fyra körningar med samma inställning gav exakt 211 MB.
- **Fysisk TV-box och fysisk telefon är inte testade.** Emulatorns skräpsamlare, Keystore och
  mediesökväg skiljer sig från en riktig enhet. Ljudet verifierades genom att rätt dekoder
  skapades, inte genom avlyssning.
- **Videoinspelningen är 12 sekunder.** Lång uppspelning, buffring och nätverksfel i spelaren
  ingår inte i den här kontrollen.
