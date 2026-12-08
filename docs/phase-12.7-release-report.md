# Fas 12.7 – Releasebygge 2.2.1

**Typ:** releasebygge, verifiering och publicering. Inga appfunktioner är ändrade utöver de godkända
faserna 12.6c/12.6e.

**Resultat:** signerad release-APK byggd och verifierad, uppdateringen installerad över 2.2.0 på
emulatorn utan datarensning, commit `e5112fe` pushad till `main`, och GitHub-releasen **v2.2.1**
publicerad med `make_latest: false`. Workflowen laddade upp exakt den verifierade APK:n, och GitHubs
digest för båda tillgångarna matchar de lokala hasharna. Se avsnitt 6.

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

## 6. Commit, push och publicering

### 6.1 Commit

`e5112fe3844d16612e30fa541a50eb31082470c5` – *Release NorthStream TV 2.2.1 with the touch player
controls [skip ci]*. 19 filer, 2 918 tillägg och 286 borttagningar:

| Status | Fil |
| --- | --- |
| M | `app/build.gradle.kts` |
| M | `app/src/main/java/com/northstream/tv/ui/player/PlayerScreen.kt` |
| M | `app/src/main/java/com/northstream/tv/ui/player/SeekTapAccumulator.kt` |
| A | `app/src/main/res/drawable/ic_player_audio.xml` |
| M | `app/src/main/res/values/strings.xml`, `values-sv/strings.xml` |
| M | `app/src/test/.../PlayerDoubleTapSeekTest.kt`, `PlayerSeekTouchTest.kt`, `SeekTapAccumulatorTest.kt` |
| A | `app/src/test/.../PlayerTouchUiTest.kt` |
| A | `docs/phase-12.6c-report.md`, `phase-12.6d-review.md`, `phase-12.6e-ui-inventory.md`, `phase-12.6e-ui-report.md`, `phase-12.6f-review.md`, `phase-12.7-release-report.md` |
| A | `release/NorthStreamTV-2.2.1.apk`, `release/NorthStreamTV-2.2.1.apk.sha256` |
| A | `.github/workflows/upload-v2.2.1-release-asset.yml` |

Ingen nyckel, `local.properties`, `artifacts/` eller `docs/screenshots/` ingick.

### 6.2 Push

`d96a934..e5112fe  HEAD -> main` – `main` och taggen `v2.2.1` pekar båda på `e5112fe`.

### 6.3 Release

| | |
| --- | --- |
| Release | **v2.2.1** – "NorthStream TV 2.2.1" |
| URL | https://github.com/peternorlin7777/NorthStreamTV/releases/tag/v2.2.1 |
| ID | 473561243 |
| Status | publicerad 2026-12-08 10:25:54, ej draft, ej prerelease |
| `make_latest` | **false** – `v2.2.1` är inte repositoryts latest |
| Tag | `v2.2.1` → `e5112fe3844d16612e30fa541a50eb31082470c5` |

### 6.4 Workflow

`.github/workflows/upload-v2.2.1-release-asset.yml` motsvarar 2.2.0:ns upplägg: `workflow_dispatch`,
`contents: read` globalt, kontroll av att releasen finns som vanlig publicerad release, att `latest`
inte är `v2.2.1`, att filerna finns i commiten, att storlek och SHA-256 stämmer, att paketet är
`com.northstream.tv 8 2.2.1` med rätt certifikat, att checksumman beskriver APK:n – och först därefter
en idempotent uppladdning som jämför GitHubs digest och avslutar med att verifiera båda asseternas
storlek och digest samt att tidigare releaser är orörda. Den bygger ingenting.

Körning: **#48039634989**, `workflow_dispatch` på `main`, `conclusion: success`
(2026-12-08 10:25:59–10:26:24).

### 6.5 Publicerade assets

| Asset | Storlek | GitHub-digest | Lokal SHA-256 |
| --- | --- | --- | --- |
| `NorthStreamTV-2.2.1.apk` | 12 057 389 | `sha256:0a2e30deaf5fba9ce4983add619590465f22ef6819084df8e3d063041cf0ab54` | identisk |
| `NorthStreamTV-2.2.1.apk.sha256` | 90 | `sha256:4d0bb8aea96446958184df8a8a7263d8a3cf562d6d72f823da320f73ad443e08` | identisk |

Direkta asset-URL:er:

* https://github.com/peternorlin7777/NorthStreamTV/releases/download/v2.2.1/NorthStreamTV-2.2.1.apk
* https://github.com/peternorlin7777/NorthStreamTV/releases/download/v2.2.1/NorthStreamTV-2.2.1.apk.sha256

Checksummefilen innehåller `0a2e30de…f0ab54  NorthStreamTV-2.2.1.apk`, och workflowens
`sha256sum --check` mot den publicerade filen gick igenom.

### 6.6 "latest" och tidigare releaser

| Release | Före publiceringen | Efter |
| --- | --- | --- |
| repositoryts "latest" | `v2.0.0` | **`v2.0.0`** (oförändrad) |
| rullande `latest` (updatedAt) | 2026-11-19 11:56:44 | 2026-11-19 11:56:44 |
| `v2.2.0` (updatedAt / digest) | 2026-12-08 08:43:37 / `9d17c35f…6bb6` | oförändrad / `9d17c35f…6bb6` |
| `v2.1.0` (updatedAt / digest) | 2026-12-06 22:04:11 / `e9be6948…a3b1` | oförändrad / `e9be6948…a3b1` |
| `v2.0.0` (updatedAt / digest) | 2026-12-06 19:41:49 / `6ff39fdc…80ae` | oförändrad / `6ff39fdc…80ae` |

Alla tre tidigare APK-digest matchar dessutom de lokala filerna i `release/`.

---

## 7. Ej verifierade moment

1. **Nedladdning över oautentiserad länk** – repositoryt är privat, så asset-URL:erna kräver
   inloggning. Tillgångarna är verifierade via GitHubs API (storlek och `digest`) och workflowens
   egen efterkontroll, men ingen oautentiserad `curl`-nedladdning har gjorts.
2. **Ingen fysisk TV eller Android TV-box** – uppdateringstestet gjordes på emulatorn
   (`emulator-5554`), inte på en riktig enhet med TV-formfaktor och fjärrkontroll.
3. **Ingen visuell granskning** – appen startades och låg resumed, men det nya pekskärmsgränssnittet
   (12.6e) är inte klickat igenom på enheten i denna fas.
4. **Ingen play-/uppspelningskontroll** mot en riktig panel – appdata och start är verifierade, inte
   uppspelning.
5. **Ingen verifiering av APK:n på en enhet med annan Android-version** än emulatorns.
6. **Workflowloggen är inte läst rad för rad** – resultatet är verifierat via `conclusion: success`,
   GitHubs asset-digest och API-metadata för releasen.

---

## 8. Bekräftelse

`applicationId`, signeringsnyckel och certifikat är oförändrade. Ingen datarensning eller avinstallation
har gjorts. Inga tidigare releaser och ingen "latest"-flagga är ändrade. Releasecommit
`e5112fe` är pushad till `main` och `v2.2.1` är publicerad med `make_latest: false`.

Publiceringsavsnittet (6) skrevs efter releasecommit `e5112fe` och lades in i en separat
dokumentationscommit på `main` – ingen kod, APK, tagg, release eller workflow ändrades i den.
