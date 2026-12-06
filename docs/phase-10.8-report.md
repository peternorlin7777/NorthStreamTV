# Fas 10.8 – M3U-validering och skydd av sparade credentials

Åtgärdar fynd 1 och 6 från [`docs/phase-10.6-inventory.md`](phase-10.6-inventory.md). Ingen commit, ingen
push och ingen staging; HEAD är fortfarande `2914281`.

## 1. Inventering

### 1.1 Hur M3U-adresser används

| Plats | Användning |
| --- | --- |
| `data/m3u/M3uPlaylistRepository.kt:24-41` | enda stället som hämtar en spellista: `asset://` för demoinnehåll, annars `http.get(source.url)` |
| `SourceStore` / `PlaylistSource.url` | adressen lagras orörd i `sources_json` och kan komma från en äldre version eller en handredigerad store |
| `ui/sources/SourcesScreen.kt:650-680` | M3U-formuläret – enda stället användaren skriver en adress |
| `data/model/Playlist.kt:66` | `ASSET_SCHEME = "asset://"` för demospelistan (går aldrig över nätet) |

Adresser som faktiskt förekommer i bruk och måste fortsätta fungera: `https://panel.example:8080/get.php?username=a&password=b&type=m3u_plus&output=ts` (Xtream exporterad som M3U), `http://10.0.2.2:8091/qa-wav.m3u`, adresser med port, sökväg, query och procentkodade tecken, samt `http://host/get.php?…&output=hls`.

### 1.2 Rotorsak fynd 1

Formuläret kontrollerade bara `url.isBlank()`, så allt som inte var tomt sparades – `hej`, `ftp://…`, `192.168.1.10/list.m3u`. Därefter skickades strängen rakt in i OkHttp (`M3uPlaylistRepository.kt:35` före ändringen), som kastar `IllegalArgumentException` på en oanvändbar URL; det är ingen `UserFacingError`, så användaren fick ett allmänt fel i stället för att adressen avvisades när den skrevs. Ingen delad regel fanns: formuläret och hämtningen kände inte till varandra.

### 1.3 Rotorsak fynd 6

`SourceStore.save()` (rad 34–45 före ändringen) gjorde `if (source.password.isNullOrEmpty()) ""` – **null och tom sträng behandlades likadant** och skrev tom ciphertext över det lagrade värdet. `load()` returnerar `password = null` när ciphern inte kan dekryptera (återställd Keystore, `BrokenCipher`), så en vanlig profiluppdatering i det läget raderade den lagrade credentialen. `save()` körde dessutom utan `migrateLegacyPasswords`, så ett äldre plaintext-lösenord kunde tappas om posten skrevs innan den lästs.

## 2. Kodändringar

### 2.1 Ny delad regel: `data/m3u/M3uUrl.kt`

```kotlin
object M3uUrl {
    fun normalize(raw: String): String            // trimmar
    fun problem(raw: String): M3uUrlProblem?      // null = användbar
    fun isValid(raw: String): Boolean
}
enum class M3uUrlProblem { BLANK, MALFORMED, UNSUPPORTED_SCHEME }
```

Regeln i ett enda objekt, använd av både formuläret och nätverksgränsen:

- tomt/blanksteg → `BLANK`;
- kräver ett schema (`http://` eller `https://`) – ett schema gissas inte, så `hej` blir inte `http://hej`;
- annat schema (`ftp://`, `file://`) → `UNSUPPORTED_SCHEME`;
- resten parsas av OkHttps `toHttpUrlOrNull()`, som avvisar saknad värd, blanksteg, trasig port och tomma labels → `MALFORMED`, och `host` kontrolleras uttryckligen.

Port, sökväg, query-parametrar, användarinformation och procentkodning lämnas orörda – det är just de IPTV-adresser som ska fungera. `asset://` går inte genom regeln.

### 2.2 Formulärnivå: `ui/sources/SourcesScreen.kt`

M3U-dialogens `Spara` använder `M3uUrl.problem(url)`; `BLANK` ger `error_url_required`, allt annat `error_url_invalid`, och det sparade värdet är `M3uUrl.normalize(url)`. Dialogen står kvar med felet så att adressen kan rättas.

### 2.3 Lagrings-/nätverksgräns: `data/m3u/M3uPlaylistRepository.kt`

```kotlin
if (!M3uUrl.isValid(source.url)) {
    throw PlaylistReadException(UserMessage(R.string.error_url_invalid))
}
http.get(M3uUrl.normalize(source.url))
```

Samma regel, inte en kopia: en profil från en äldre version eller en handredigerad store får ett begripligt fel i stället för ett `IllegalArgumentException`, och inget anrop går ut. Demoinnehållet (`asset://`) passerar som förut.

### 2.4 Nya strängar

`error_url_invalid` i `res/values/strings.xml` och `res/values-sv/strings.xml`, med ett exempel som visar att port, sökväg och parametrar är tillåtna.

### 2.5 `save`-kontraktet: `data/local/SourceStore.kt`

```kotlin
val stored = migrateLegacyPasswords(loadStored())
val existing = stored.firstOrNull { it.id == source.id }
val encrypted = when {
    source.password == null -> existing?.encryptedPassword.orEmpty()  // behåll
    source.password.isEmpty() -> ""                                   // uttrycklig radering
    else -> cipher.encrypt(source.password)                           // ersätt
}
```

- **`null` = uppdateringen bär inget lösenord, behåll det lagrade.** Det är det läge `load()` ger när ciphern inte kan dekryptera, och det får aldrig radera en credential.
- **`""` = uttrycklig radering**, den enda vägen till att ta bort ett sparat lösenord. Ingen UI-väg skickar `""` i dag; vägen finns för att en avsiktlig radering ska vara möjlig utan att gå via `null`.
- **Nytt värde ersätter** och det gamla ciphertextet skrivs över – inget gammalt credential ligger kvar i lagringen.
- `migrateLegacyPasswords` körs före skrivningen, så ett äldre plaintext-lösenord migreras och kan inte tappas av "behåll".

Kontraktet är dokumenterat i klassens KDoc. Nya profiler (M3U utan lösenord) och normala Xtream-uppdateringar beter sig som förut. Krypteringsformat, `CredentialCipher`, profilmodell och signeringsnyckel är orörda. **Xtream-valideringen är orörd**: `XtreamUrls.normalizeServer` och `XtreamLoginValidator` har inte ändrats, och deras 9 tester är gröna utan ändring.

## 3. Tester

### 3.1 Nya (11)

`SourceStoreTest` (Robolectric, riktig `SharedPreferences`, fake cipher – +5):

| Test | Vad den bevisar |
| --- | --- |
| `saving without a password keeps the stored one` | `save(null)` bevarar credentialen (fynd 6) |
| `an empty password removes the stored one` | uttrycklig radering fungerar och lämnar ingen `enc:`-post |
| `a new profile without a password stores no credential` | nya M3U-profiler är tillåtna utan lösenord |
| `an update replaces the supplied password and leaves no old one behind` | nytt lösenord ersätter; det gamla ciphertextet finns inte kvar |
| `a legacy password survives an update that carries no password` | legacy-migrering sker före "behåll", plaintext skrivs aldrig tillbaka |

`M3uPlaylistRepositoryTest` (MockWebServer + riktig `HttpFetcher` – +3):

| Test | Vad den bevisar |
| --- | --- |
| `an address that is not a url is refused before anything is fetched` | `hej` → `PlaylistReadException` med `error_url_invalid`, `server.requestCount == 0` |
| `a non http scheme is refused before anything is fetched` | `ftp://…` avvisas före nätverket |
| `an address with a port, path and query parameters is fetched unchanged` | leverantörsadress med port, `/get.php` och fyra parametrar hämtas oförändrad (även med omgivande blanksteg från en handredigerad store) |

`SourcesScreenInteractionTest` (Compose, riktiga klick/inmatning – +3):

| Test | Vad den bevisar |
| --- | --- |
| `an M3U address that is not a URL is refused with a concrete hint` | formuläret visar `Ange en giltig adress…`, står kvar och sparar inget |
| `an M3U address with a non http scheme is refused` | `ftp://` avvisas i formuläret |
| `an M3U https address with a port, path and query parameters is saved unchanged` | giltig leverantörsadress sparas exakt som skriven |

Befintliga tester är oförändrade: `SourcesScreenInteractionTest` (8 sedan tidigare, inkl. tom URL), `M3uParserTest` (9), `M3uPlaylistRepositoryTest` (4, inkl. `asset://`-demon), `XtreamLoginValidatorTest` (9). Ingen test togs bort eller försvagades.

### 3.2 Motprov

Med båda skydden återställda till det gamla beteendet (`isNullOrEmpty()` → tom ciphertext, formuläret bara `isBlank()`, ingen gränskontroll i repositoryt) föll exakt de sex nya testerna som låser felen:

```
SourceStoreTest > saving without a password keeps the stored one FAILED
SourceStoreTest > a legacy password survives an update that carries no password FAILED
M3uPlaylistRepositoryTest > an address that is not a url is refused before anything is fetched FAILED
M3uPlaylistRepositoryTest > a non http scheme is refused before anything is fetched FAILED
SourcesScreenInteractionTest > an M3U address that is not a URL is refused with a concrete hint FAILED
SourcesScreenInteractionTest > an M3U address with a non http scheme is refused FAILED
29 tests completed, 6 failed
```

De 23 övriga i samma körning var gröna, och alla tre produktionsfilerna återställdes byte-identiskt (`cmp` mot backup). Att de giltiga adresserna med port/sökväg/parametrar **inte** föll i motprovet är avsiktligt: de nya reglerna får inte blockera dem.

### 3.3 Hela sviten

`rm -rf app/build/test-results/testDebugUnitTest app/build/reports/tests` följt av `testDebugUnitTest --no-build-cache`:

| | |
| --- | --- |
| Resultat | **675 tester, 90 klasser, 0 fel** (3m09s) |
| Före fasen | 664 tester, 90 klasser |
| Nya | 11 (5 + 3 + 3) |
| Instabila | inga i denna körning |

Logg: `artifacts/qa/fas108-full-suite.log`.

## 4. APK

| | |
| --- | --- |
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | 17 217 903 B |
| SHA-256 | `fe90189b3d8e6a8d0babe0767205ad208460b10a44c0aa5d6d300e484dbdeb1a` |
| versionCode / versionName | 5 / 2.0.0 (oförändrade) |
| Signeringscertifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |

Installerad och startad på `emulator-5558` (TV) och `emulator-5554` (telefon).

## 5. Emulatorverifiering

### 5.1 TV (`emulator-5558`, 1920×1080)

| Steg | Resultat |
| --- | --- |
| Startskärmen efter uppdateringen | båda befintliga profilerna kvar: `M3U WAV` (`http://10.0.2.2:8091/qa-wav.m3u`) och `QA Xtream` – "Sparade profiler: 2" |
| M3U-formuläret, `hej` + `Spara` | dialogen står kvar med **"Ange en giltig adress som börjar med http:// eller https://…"**, inget sparas |
| M3U-formuläret, `https://panel.example:8080/get.php?u=qa&t=m3u` + `Spara` | dialogen stängs och profilen sparas med adressen **exakt** som skriven (query-parametrar intakta), "Sparade profiler: 3" |
| Öppna `QA Xtream` efter M3U-sparandet | profilen autentiserar och laddar **14 av 14 kanaler** (`NORDSK 1`, `NORDSK 2`, …) – credentialen är intakt |

I lagringen efter alla steg har `QA Xtream` fortfarande sitt ciphertext `v1:c00c06bf…`, alltså inte nollställt av M3U-sparningen.

### 5.2 Telefon (`emulator-5554`, 1080×2400)

| Steg | Resultat |
| --- | --- |
| Startskärmen efter uppdateringen | båda profilerna kvar: `M3U WAV` och `Xtream · qa` – "Sparade profiler: 2" |
| M3U-formuläret, `hej` + `Spara` | samma konkreta feltext, dialogen står kvar, inget sparas |
| M3U-formuläret, `https://panel.example:8080/get.php?u=qa&t=m3u` + `Spara` | profilen sparas, "Sparade profiler: 3" |
| Öppna `Xtream · qa` | första hämtningen föll på ett tillfälligt nätfel ("Kunde inte ladda kanalerna"); **andra försöket laddade 14 kanaler · 12 filmer · 6 serier** – credentialen fungerar |

I lagringen efter alla steg har `Xtream · qa` fortfarande sitt ciphertext `v1:037e15af…`.

### 5.3 Automatiskt respektive enhetsverifierat

- **Automatiskt:** alla regler och kontrakt (11 nya tester, 675/675 gröna, motprov 6/6).
- **Enhetsverifierat:** M3U-formuläret avvisar `hej` på båda enheterna och sparar en leverantörsadress med port/sökväg/parametrar oförändrad; befintliga profiler ligger kvar efter uppdateringen och deras credentials fungerar fortfarande (Xtream-profilen autentiserar och laddar katalog på båda enheterna); ciphertexten för Xtream-profilen är oförändrad i lagringen på båda.
- **Inte enhetsverifierat:** en avsiktlig radering (`password = ""`) har ingen UI-väg, så den är bara verifierad i testet `an empty password removes the stored one`.

## 6. Git och skyddsräcken

| | |
| --- | --- |
| HEAD | `2914281` (oförändrad, ingen commit) |
| Staging | tom (`git diff --cached` = 0 filer) |
| Nya produktionsfiler | `app/src/main/java/com/northstream/tv/data/m3u/M3uUrl.kt` |
| Ändrade produktionsfiler | `data/m3u/M3uPlaylistRepository.kt`, `data/local/SourceStore.kt`, `ui/sources/SourcesScreen.kt`, `res/values/strings.xml`, `res/values-sv/strings.xml` |
| Ändrade testfiler | `data/local/SourceStoreTest.kt` (+5), `data/m3u/M3uPlaylistRepositoryTest.kt` (+3), `ui/SourcesScreenInteractionTest.kt` (+3) |
| QA-fil | `artifacts/qa/fas108-full-suite.log` |
| Oförändrat | profilmodell, `CredentialCipher` och krypteringsformat, `XtreamUrls`/`XtreamLoginValidator`, versionCode/versionName, signeringsnyckel, beroenden |

## 7. Kvarstående begränsningar

1. **Schema krävs.** En adress utan `http://`/`https://` (`panel.example:8080/list.m3u`) avvisas med en konkret uppmaning i stället för att tolkas som HTTP. Det är ett medvetet val (fältet är märkt "http/https", och ett gissat schema gjorde att rena skrivfel såg ut som riktiga adresser); Xtream-formuläret har kvar sin egen, mer toleranta normalisering för serveradresser.
2. **`save(null)` behåller credentialen även om adress eller användarnamn ändras** i samma uppdatering. Det finns ingen UI-väg som gör det (Xtream-formuläret kräver lösenord vid redigering), och alternativet – att tysta släppa credentialen – är precis det som fynd 6 handlar om.
3. **`adb`-inmatning tappade ett tecken** på telefonen (`ge.php` i stället för `get.php`); det är en artefakt av textinjektionen, inte av valideringen, och adressen är fortfarande giltig.
4. **Telefonens första kataloghämtning** för Xtream-profilen föll på ett tillfälligt nätfel och lyckades på andra försöket; samma profil och samma mock fungerade hela tiden på TV:n.
