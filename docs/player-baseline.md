# NorthStream TV – Baseline före spelarombyggnaden (Fas 0)

**Datum:** 2026-12-04
**Commit vid mätningen:** `2914281` (branch `freebuff/4a15090805ccd3ef8c08d65d`, utgångspunkt `main`)
**Syfte:** fastställa att den befintliga testsviten är grön och dokumentera spelarens utgångsläge innan någon kod ändras.
**Status:** Fas 0 genomförd. Inga produktionsfiler ändrade, inga commits gjorda.

---

## 1. Miljö

| Komponent | Värde |
|---|---|
| OS | Ubuntu 24.04.5 LTS (kernel 7.0.0-38-generic), 2 vCPU, 3,9 GB RAM |
| JDK | Eclipse Temurin 17 (Adoptium `latest/17/ga`), installerad i `$HOME/jdk17` |
| Gradle | 8.7 (projektets wrapper, nedladdad vid första körningen) |
| Android SDK | `platform-tools` 37.0.3, `platforms;android-34`, `build-tools;34.0.0` i `$HOME/android-sdk` |
| npm/Node | används inte |
| Enhet ansluten | **nej** – `adb devices` returnerar tom lista |

Miljön hade ingen JDK och inget Android SDK och ingen passwordless sudo. Verktygen installerades
därför användarlokalt via `~/setup-android.sh` (JDK + command line tools + SDK-paket).
`local.properties` skapades med `sdk.dir=$HOME/android-sdk`; filen är redan gitignorerad (`.gitignore` rad 4).

> Skripten och SDK:t ligger i hemkatalogen och ingår **inte** i repot och följer inte med en
> checkpoint. Efter en återställd miljö måste de installeras om – se avsnitt 6.

---

## 2. Testsamlingen – resultat

Kommando: `./gradlew testDebugUnitTest`

```
BUILD SUCCESSFUL in 4m 2s
26 actionable tasks: 25 executed, 1 from cache
```

Aggregerat ur `app/build/test-results/testDebugUnitTest/*.xml`:

| Mått | Värde |
|---|---|
| Testklasser (XML-rapporter) | **37** |
| Tester | **288** |
| Fel (failures) | **0** |
| Errors | **0** |
| Överhoppade | **0** |
| Summerad testtid i klasserna | 74,3 s |

**Slutsats: sviten är grön.** 288/288 är den siffra varje senare fas måste hålla.

### Per klass

| Klass | Tester | Tid |
|---|---:|---:|
| LibraryScreenTest | 19 | 3,9 s |
| XtreamContentParserTest | 16 | 0,0 s |
| HomeAndFavoritesTest | 14 | 2,6 s |
| XtreamApiTest | 13 | 0,8 s |
| PlayerScreenTest | 13 | 1,6 s |
| CachedContentRepositoryTest | 11 | 0,2 s |
| XmltvParserTest | 11 | 0,2 s |
| FavoritesStoreTest | 11 | 0,5 s |
| XtreamCatalogStreamingTest | 11 | 0,3 s |
| ContinueWatchingStoreTest | 10 | 4,7 s |
| M3uParserTest | 9 | 0,0 s |
| XtreamLoginValidatorTest | 9 | 0,0 s |
| CatalogSortTest | 9 | 0,0 s |
| LiveTelevisionTest | 9 | 1,5 s |
| GuideGridTest | 8 | 2,4 s |
| SourcesScreenInteractionTest | 8 | 1,2 s |
| XtreamLoginDialogTest | 8 | 1,4 s |
| PlaybackRequestsTest | 7 | 0,0 s |
| XtreamGuideTest | 7 | 0,2 s |
| GroupFavoritesTest | 7 | 5,8 s |
| MediaMetaTest | 7 | 0,3 s |
| MovieDetailTest | 7 | 1,3 s |
| SeriesFlowTest | 7 | 1,5 s |
| UnifiedSearchTest | 7 | 1,8 s |
| GuideWindowTest | 6 | 0,0 s |
| SourceStoreTest | 6 | 0,3 s |
| XtreamParserTest | 5 | 0,0 s |
| PlaybackSessionTest | 5 | 0,0 s |
| LocalizedErrorsTest | 4 | 38,7 s |
| RedactionTest | 4 | 0,0 s |
| M3uPlaylistRepositoryTest | 4 | 0,1 s |
| XtreamUrlsTest | 4 | 0,0 s |
| NavigationInteractionTest | 4 | 0,4 s |
| MobileLibraryScreenTest | 3 | 1,0 s |
| XtreamCatalogMemoryTest | 2 | 1,4 s |
| XtreamRepositoryTest | 2 | 0,1 s |
| XtreamLargeCatalogApiTest | 1 | 0,1 s |

### Kompileringsvarningar (oförändrade, ej åtgärdade)

```
DeviceForm.kt:22:56            'FEATURE_TELEVISION' is deprecated
MobileLibraryScreen.kt:72:46   Icons.Filled.List → använd AutoMirrored
MobileLibraryScreen.kt:487:48  Icons.Filled.ArrowBack → använd AutoMirrored
```

Inga fel, bara deprecations. De rörs inte i fas 0.

---

## 3. Byggresultat

Kommando: `./gradlew assembleDebug`

```
BUILD SUCCESSFUL in 1m 52s
```

| Mått | Värde |
|---|---|
| APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | 15 620 463 byte (**14,9 MiB**) |
| Filer i APK | 432 |
| Paket | `com.northstream.tv` |
| versionCode / versionName | 5 / 2.0.0 |
| minSdk / targetSdk / compileSdk | 24 / 34 / 34 |
| Appnamn | NorthStream TV |
| Signatur | `CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE` |
| Certifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` |
| Signaturverifiering | OK (`apksigner verify --print-certs`, build-tools 34.0.0) |

Signeringskonfigurationen lämnas **orörd** under hela ombyggnaden (beslut 4). SHA-256-fingeravtrycket
ovan är referensen: samma nyckel ska ge samma fingeravtryck i varje fas, annars går APK:n inte att
installera ovanpå den föregående.

---

## 4. Vad som **inte** kunde mätas här – och varför

Ingen fysisk enhet är ansluten till molnmiljön (`adb devices` tomt), ingen leverantör är inloggad och
Android Keystore finns bara på riktig enhet. Följande är därför **inte** mätt och ska inte påstås
vara verifierat:

| Mått | Varför det inte kunde mätas | Så mäts det |
|---|---|---|
| Kallstart till Favoriter | ingen enhet | `adb shell am start -W -n com.northstream.tv/.MainActivity` |
| Tid till första bild, live (median av 10 byten) | ingen enhet, ingen leverantör | manuell tidtagning + `adb logcat -s ExoPlayerImpl` |
| Tid till första bild, VOD | samma | samma |
| Heap efter kataloginläsning | ingen enhet | `adb shell dumpsys meminfo com.northstream.tv` |
| Heap före/efter 50 kanalbyten | ingen enhet | samma, före och efter |
| Faktisk avkodning, HDR, flera ljudspår, DVB-text | ingen enhet/leverantör | manuell kontroll enligt checklista |
| Keystore-kryptering av lösenord | kräver riktig enhet | manuell kontroll: spara profil, starta om |
| Batteri/termik vid 30 min live | ingen enhet | manuell |
| Beteende på Android TV | ingen TV-enhet | manuell (rapporteras separat som ej utfört) |

**Detta är den ärliga gränsen för fas 0 i molnet.** Användaren har en Android-mobil tillgänglig för
fysisk testning; den kopplas in i senare faser och då fylls raderna ovan i med verkliga siffror.

---

## 5. Regressionsgrindar för fas 1–10

En fas är inte godkänd förrän:

1. `./gradlew testDebugUnitTest` → **288/288 eller fler, 0 fel, 0 errors** (nya tester får adderas, inga tas bort).
2. `./gradlew assembleDebug` → BUILD SUCCESSFUL.
3. APK-signaturens SHA-256 är **oförändrad** mot avsnitt 3.
4. Alla befintliga `testTag`-namn i spelaren finns kvar:
   `player_surface`, `btn_close_player`, `btn_play_pause`, `btn_seek_back`, `btn_seek_forward`,
   `btn_channel_prev`, `btn_channel_next`, `btn_retry_playback`, `btn_playback_back`.
5. Fasens manuella kontrollpunkter är utförda, eller explicit rapporterade som ej utförda.

Målvärden för prestanda (fastställs som budget i fas 3, mäts på enhet):

| Mått | Mål |
|---|---|
| Kanalbytestid, HLS, samma leverantör | ≤ 2,0 s till första bild |
| Kallstart till Favoriter med cachad livekatalog | ≤ 1,5 s |
| Heap efter 200 000-titelskatalog | ≤ 40 % av `maxMemory` |
| XMLTV-anrop vid start med färsk cache | 0 |
| Kvarvarande `ExoPlayer`/`Surface` efter 50 byten | 0 |

---

## 6. Reproduktion

```bash
# 1. Verktygskedja (engångs, användarlokalt)
~/setup-android.sh          # JDK 17 + Android SDK 34 till $HOME
printf 'sdk.dir=%s\n' "$HOME/android-sdk" > local.properties

# 2. Tester
~/gradle-run.sh testDebugUnitTest

# 3. APK
~/gradle-run.sh assembleDebug

# 4. Rapporter
#    app/build/reports/tests/testDebugUnitTest/index.html
#    app/build/test-results/testDebugUnitTest/*.xml
```

`~/gradle-run.sh` sätter `JAVA_HOME`, `ANDROID_HOME` och `ANDROID_SDK_ROOT` och kör `./gradlew`
med `--console=plain`.

---

## 7. Avvikelser mellan README och verkligheten (ej åtgärdade i fas 0)

| Påstående i README | Verkligt värde |
|---|---|
| "283 tester i 36 testklasser" | **288 tester i 37 klasser** |
| APK "ca 13 MB" | **14,9 MiB** (15 620 463 byte) |
| `testDebugUnitTest` + `assembleDebug` i CI | stämmer |
| Gradle 8.7, AGP 8.5.2, Kotlin 2.0.21, compileSdk/targetSdk 34, minSdk 24 | stämmer |

README uppdateras i fas 8, inte nu.

---

## 8. Signeringsnyckelns bevarande (krav från fas 1)

Debug-nyckeln får inte bytas under ombyggnaden, eftersom Android då vägrar installera den nya
APK:n ovanpå den gamla och användaren förlorar inloggning, favoriter och inställningar.

### Vad som garanterar det

| Mekanism | Detalj |
|---|---|
| Nyckeln ligger i git | `keystore/northstream-debug.jks` är **spårad** (`git ls-files` bekräftar) och **inte** gitignorerad. En `git checkout`/`git clone` återställer den, även efter att molnmiljön arkiverats och skapats på nytt. |
| Fast sökväg i bygget | `app/build.gradle.kts` rad 27: `rootProject.file("keystore/northstream-debug.jks")` – ingen miljövariabel, ingen maskinbunden sökväg. |
| Fasta inloggningsuppgifter | `storePassword`/`keyAlias`/`keyPassword` är hårdkodade i byggfilen (avsiktligt; det är en debug-nyckel, inte en release-hemlighet). |
| CI vaktar den | `.github/workflows/build-apk.yml` har steget *Check that the shared signing key is present* (`test -f keystore/northstream-debug.jks`) och skriver ut certifikatets SHA-256 vid varje bygge. |
| Fingeravtryck att jämföra mot | Certifikat `CN=NorthStream TV Debug`, SHA-256 `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944`, giltigt till 2056-11-09. |
| Nyckelns filhash | `keystore/northstream-debug.jks` = `393f760d21dec592f65f504a3132b159d4f391b5bb26399b5f01db668a0bf264` (SHA-256). Samma hash ⇒ samma nyckel. |

### Så verifieras det efter en återställd miljö

```bash
sha256sum keystore/northstream-debug.jks          # ska ge 393f760d…bf264
git ls-files keystore/                            # ska lista filen

./gradlew --no-daemon assembleDebug
PATH="$HOME/jdk17/bin:$PATH" "$ANDROID_HOME/build-tools/34.0.0/apksigner" \
  verify --print-certs app/build/outputs/apk/debug/app-debug.apk | grep SHA-256
# ska ge 457ea253…d944
```

### Känd svaghet

Byggfilen använder nyckeln **villkorat**: `if (sharedKeystore.exists())`. Saknas filen faller bygget
tyst tillbaka på maskinens `~/.android/debug.keystore`, som genereras ny per maskin och ger ett annat
fingeravtryck. CI har en vakt mot detta; den lokala byggkedjan har det inte. Åtgärdas lämpligen i en
fas som rör byggfilen (fas 10), inte i spelarombyggnaden.
