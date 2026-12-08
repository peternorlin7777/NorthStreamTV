# Fas 12.7 – Releasebygge 2.2.1

**Typ:** releasebygge och verifiering. Inga appfunktioner är ändrade, inget är committat eller pushat,
och ingen release är publicerad.

**Resultat:** signerad release-APK byggd och verifierad lokalt, uppdateringen installerad över 2.2.0
på emulatorn utan datarensning, och releasefilerna förberedda i `release/`. Publiceringen är
**inte** genomförd – den kräver en commit med APK:n, en ny workflow för v2.2.1 och en release som
inte finns ännu, vilket ligger utanför godkännandet. Se avsnitt 6.

---

## 1. Versionsuppgifter

| | Värde |
| --- | --- |
| `applicationId` | `com.northstream.tv` (oförändrat) |
| `versionName` | `2.2.1` |
| `versionCode` | `8` |
| `minSdk` / `targetSdk` / `compileSdk` | 24 / 34 / 34 |
| Signeringsnyckel | `keystore/northstream-debug.jks`, alias `northstream` (samma som 2.0.0–2.2.0) |
| Certifikatets SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` |
| Git-branch | `freebuff/4a15090805ccd3ef8c08d65d`, HEAD `d96a934` |

Källändring för versionen: `app/build.gradle.kts` – `versionCode 7 → 8`, `versionName "2.2.0" →
"2.2.1"`, samt den intilliggande kommentaren uppdaterad till fas 12.6e och föregångaren 2.2.0.
Ingen annan produktionskod är ändrad i denna fas.

---

## 2. Förkontroll

1. **Git:** branch `freebuff/4a15090805ccd3ef8c08d65d`, HEAD `d96a934`, inga staged ändringar.
   Arbetskatalogen innehöll de godkända 12.6c/12.6e-ändringarna (7 modifierade filer, 2 nya
   källfiler) samt fasrapporterna och `artifacts/`. Inga oväntade filer hittades.
2. **Version före bytet:** `versionCode = 7`, `versionName = "2.2.0"` – alltså lägre än 8, som krävt.
3. **Nyckel och certifikat:** `keytool -list -v` på `keystore/northstream-debug.jks` (alias
   `northstream`, RSA 2048, giltig till 2056-11-09) gav SHA-256
   `45:7E:A2:53:EE:80:F3:C8:43:CC:C1:88:14:A8:58:48:2B:A2:8B:4E:3C:5D:23:72:25:7C:75:FD:9E:03:D9:44`,
   dvs. exakt det efterfrågade `457ea253…03d944`. Ingen nyckel eller certifikat har bytts.
4. **Oavsiktliga filer:** inga okända filer utanför `docs/`, `artifacts/`, den nya drawable-filen och
   den nya testfilen. `release/*.apk` är git-ignorerat (`*.apk`) och måste force-addas vid en framtida
   publicering; det påverkar inte bygget.
5. **Tidigare releaseförfarande:** samma signeringskonfiguration (`shared`) för release som för
   debug, samma APK-väg och samma checksumma-format som 2.0.0–2.2.0. De tidigare
   publiceringsworkflowarna (`.github/workflows/upload-v2*-release-asset.yml`) bygger ingenting – de
   laddar upp en redan granskad APK som finns i en commit på `main`.

---

## 3. Tester

Hela sviten kördes från aktuell kodbas efter versionsbytet (ingen återanvändning av tidigare resultat):

```
~/gradle-lowmem.sh clean testDebugUnitTest --no-build-cache
```

`BUILD SUCCESSFUL in 5m 3s` (logg `artifacts/phase-12.7-test.log`), räknat ur `TEST-*.xml`:

| | Resultat | Förväntat |
| --- | --- | --- |
| Testklasser | **108** | 108 |
| Tester | **872** | 872 |
| Failures | **0** | 0 |
| Errors | **0** | 0 |
| Skipped | **0** | 0 |
| Byggresultat | **BUILD SUCCESSFUL** | – |

Antalet stämmer exakt med utgångspunkten; ingen skillnad att förklara och inget test har ändrats i
denna fas.

---

## 4. Release-APK

```
~/gradle-lowmem.sh assembleRelease --no-build-cache
```

`BUILD SUCCESSFUL in 1m 54s` (logg `artifacts/phase-12.7-build.log`).

| | Värde |
| --- | --- |
| Fil | `release/NorthStreamTV-2.2.1.apk` |
| Storlek | **12 057 389 byte** (2.2.0: 12 055 556 byte, +1 833) |
| SHA-256 | **`0a2e30deaf5fba9ce4983add619590465f22ef6819084df8e3d063041cf0ab54`** |
| Checksumma-fil | `release/NorthStreamTV-2.2.1.apk.sha256` (90 byte, `<hash>  NorthStreamTV-2.2.1.apk`) |

### 4.1 Identitet (`aapt dump badging`)

```
package: name='com.northstream.tv' versionCode='8' versionName='2.2.1' ...
sdkVersion:'24'
targetSdkVersion:'34'
application-label:'NorthStream TV'
launchable-activity: name='com.northstream.tv.MainActivity'
```

### 4.2 Signatur (`apksigner verify --verbose --print-certs`)

```
Verifies
Verified using v2 scheme (APK Signature Scheme v2): true
Number of signers: 1
Signer #1 certificate DN: CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE
Signer #1 certificate SHA-256 digest: 457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944
Signer #1 key algorithm: RSA
Signer #1 key size (bits): 2048
```

v1 JAR-signering är false och v2 true, vilket räcker från Android 7.0 (`minSdk 24`). Certifikatets
SHA-256 är exakt det tidigare verifierade.

### 4.3 Fullständighet

`unzip -tq release/NorthStreamTV-2.2.1.apk` → `No errors detected in compressed data`. APK:n är
komplett och installerbar (se avsnitt 5).

---

## 5. Uppdateringskontroll på emulator

Emulator `emulator-5554` fanns tillgänglig med 2.2.0 installerad.

**Före:**

| | Värde |
| --- | --- |
| Paket | `com.northstream.tv` |
| versionCode / versionName | 7 / 2.2.0 |
| firstInstallTime | 2026-12-07 20:20:59 |
| lastUpdateTime | 2026-12-08 08:35:03 |

**Installation:** `adb install -r release/NorthStreamTV-2.2.1.apk` → `Performing Streamed Install` /
`Success`. Ingen `adb uninstall`, ingen `pm clear`, ingen datarensning.

**Efter:**

| | Värde |
| --- | --- |
| versionCode / versionName | **8 / 2.2.1** |
| firstInstallTime | **2026-12-07 20:20:59** (oförändrad – uppdatering, inte ominstallation) |
| lastUpdateTime | 2026-12-08 10:20:16 |

**Appdata bevarad** – alla åtta filer har byte-identiska SHA-256 före och efter (jämfört med
`appdata-before-2.2.1.txt` respektive `appdata-after-2.2.1.txt` i hemkatalogen):

| Fil | SHA-256 (före = efter) |
| --- | --- |
| `files/profileInstalled` | `773d6aa2…68c227` |
| `shared_prefs/northstream_sources.xml` | `5ebe00ec…b998a` |
| `files/catalogs/890055e4…/live.stamp` | `18e84529…805f` |
| `files/catalogs/890055e4…/live.tsv` | `2e79a64e…22d5` |
| `files/catalogs/890055e4…/movies.stamp` | `4ea98ed6…9368` |
| `files/catalogs/890055e4…/movies.tsv` | `f2c2eb0d…ad0b` |
| `files/catalogs/890055e4…/series.stamp` | `72511b14…f094` |
| `files/catalogs/890055e4…/series.tsv` | `c3adb13d…a279` |

**Start:** `adb shell am start -W -n com.northstream.tv/.MainActivity` → `Status: ok`,
`LaunchState: COLD`, `TotalTime: 4022`. Efter 6 s: process `pid 6846` och
`ResumedActivity: com.northstream.tv/.MainActivity`. `logcat -b crash` är tom och inga
`FATAL`/`AndroidRuntime`-rader finns för paketet.

---

## 6. Release och publicering

**Förberett i arbetskatalogen (inte committat):**

* `release/NorthStreamTV-2.2.1.apk` – 12 057 389 byte, SHA-256 `0a2e30de…f0ab54`
* `release/NorthStreamTV-2.2.1.apk.sha256` – samma hash med filnamn, samma format som tidigare

**Publicering är inte genomförd.** Det befintliga, godkända förfarandet kan inte användas för 2.2.1:

1. Workflowen `upload-v2.2-release-asset.yml` är hårdkodad till `TAG v2.2.0`, `NorthStreamTV-2.2.0.apk`
   och 2.2.0:ns storlek/hash. Den skulle avvisa 2.2.1-filen.
2. Workflowen hämtar APK:n från en **commit på `main`** (`release/NorthStreamTV-2.2.0.apk` är
   force-addad trots `*.apk` i `.gitignore`). Att få dit 2.2.1 kräver en ny commit och push – och de
   godkända 12.6c/12.6e-ändringarna är fortfarande ocommittade på en chattbranch.
3. Ingen release `v2.2.1` finns, och ingen workflow för 2.2.1 finns. Att skapa dem är en ändring av
   releaseförfarandet.
4. `gh`-CLI finns inte i den här miljön, så uppladdningen kan inte ens verifieras härifrån.

Enligt stoppreglerna stoppade jag före publicering. **Ingen** release, tagg, asset, "latest"-flagga
eller tidigare release är ändrad. `make_latest: false` är därmed inte tillämpat någonstans.

Läget i GitHub kontrollerades read-only (GraphQL, `peternorlin7777/NorthStreamTV`):

| Tagg | Status | Publicerad |
| --- | --- | --- |
| `v2.2.0` | vanlig release | 2026-12-08 08:37 |
| `v2.1.0` | prerelease | 2026-12-06 22:03 |
| `v2.0.0` | vanlig release | 2026-12-06 19:28 |
| `latest` | rullande release | 2026-11-17 19:20 |

Ingen `v2.2.1` finns, och ingen av ovanstående är skapad, ändrad eller borttagen i den här fasen.

För att publicera krävs separat godkännande av: (a) commit och push av 12.6c/12.6e plus
`app/build.gradle.kts` och releasefilerna (APK:n force-addas), (b) en 2.2.1-workflow motsvarande
2.2.0:ns, och (c) en `v2.2.1`-release som inte blir "latest".

---

## 7. Ej verifierade moment

1. **Ingen publicering** – ingen release-URL och inga asset-URL:er finns att redovisa. GitHub-assetens
   SHA-256-digest är därför inte verifierad, och `make_latest: false` är inte applicerat.
2. **Ingen publicerad asset och ingen digest-kontroll** – releaselistan och avsaknaden av `v2.2.1` är
   verifierad read-only, men varken APK eller checksumma är uppladdade, så GitHub-assetens storlek och
   SHA-256-digest finns inte att jämföra. `gh`-CLI saknas i miljön; uppladdningen skulle kräva den
   nya workflowen och en commit (avsnitt 6).
3. **Ingen fysisk TV eller Android TV-box** – uppdateringstestet gjordes på emulatorn
   (`emulator-5554`), inte på en riktig enhet med TV-formfaktor och fjärrkontroll.
4. **Ingen visuell granskning** – appen startades och låg resumed, men det nya pekskärmsgränssnittet
   (12.6e) är inte klickat igenom på enheten i denna fas.
5. **Ingen play-/uppspelningskontroll** mot en riktig panel – appdata och start är verifierade, inte
   uppspelning.
6. **Ingen verifiering av APK:n på en enhet med annan Android-version** än emulatorns.

---

## 8. Bekräftelse

`applicationId`, signeringsnyckel och certifikat är oförändrade. Ingen datarensning eller avinstallation
har gjorts. Inga tidigare releaser eller "latest" är rörda. Ingen commit eller push har gjorts – endast
`app/build.gradle.kts` (versionen), `release/`-filerna och den här rapporten är nya ändringar i
arbetskatalogen. Arbetet stannar här och inväntar slutligt godkännande.
