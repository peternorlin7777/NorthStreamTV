# Fas 11.1 – rapport: testrelease NorthStream TV 2.1.0 (gruppfavoriter)

Publiceringen bygger på den godkända implementationen i fas 11.0
(`docs/phase-11.0-report.md`). Ingen funktionalitet har ändrats i den här fasen: endast
versionsuppgifterna, releasefilerna och en manuell uppladdnings-workflow har tillkommit.

---

## 1. Utgångspunkt och inventering

Repot stod på `e2cfddb` (samma commit som fjärrens `main`) med fas 11.0-arbetet ocommittat:
8 modifierade produktionsfiler, 6 nya käll-/testfiler samt dokumentation. APK:n som verifierades i
fas 11.0 fanns kvar orörd (`app/build/outputs/apk/debug/app-debug.apk`, 16 802 103 byte,
`67fa1d6e…`), med `applicationId com.northstream.tv`, versionCode 5, versionName 2.0.0 och
certifikatet `457ea253…`.

## 2. Versionshantering

Endast `app/build.gradle.kts` ändrades:

| Fält | Före | Efter |
| --- | --- | --- |
| versionCode | 5 | **6** |
| versionName | 2.0.0 | **2.1.0** |

Oförändrat: `applicationId` (`com.northstream.tv`), `minSdk`/`targetSdk`, den delade
signeringsnyckeln (`keystore/northstream-debug.jks`) och all datalagring. versionCode 6 gör att
2.1.0 installeras som en uppdatering över 2.0.0 med bevarad appdata.

## 3. Test och bygge

* Rensade resultat (`app/build/test-results`, `app/build/reports/tests`) och körning med
  `testDebugUnitTest --rerun-tasks --no-build-cache`:
  **750 tester, 100 klasser, 0 failures, 0 errors, 0 skipped**, `BUILD SUCCESSFUL in 5m 49s`.
* `assembleDebug`: `BUILD SUCCESSFUL in 34s`.
* APK: `app/build/outputs/apk/debug/app-debug.apk`, 16 787 363 byte,
  SHA-256 `e9be69489f696d535d09169569fbe3322fb7d163b88dd9724f9686733fb7a3b1`.
* `aapt dump badging`: `package: name='com.northstream.tv' versionCode='6' versionName='2.1.0'`.
* `apksigner verify --print-certs`: `CN=NorthStream TV Debug, OU=Debug, O=NorthStream,
  L=Stockholm, C=SE`, SHA-256 `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944`
  (samma nyckel som 2.0.0).

## 4. Uppdateringsinstallation och datakontroll

`adb install -r` över den installerade 2.0.0-versionen:

| Enhet | Före | Efter | Appdata |
| --- | --- | --- | --- |
| `emulator-5554` (mobil, 1080×2400) | versionCode 5 / 2.0.0 | versionCode 6 / 2.1.0, `Success` | `northstream_favorites.xml`, `northstream_playback.xml`, `northstream_sources.xml` kvar; gruppfavoriter Drama/Nyheter/Kriminal och kanalfavoriten kvar |
| `emulator-5556` (TV, 1920×1080) | versionCode 5 / 2.0.0 | versionCode 6 / 2.1.0, `Success` | `northstream_catalogs.xml` tillkom oförändrad, `northstream_favorites.xml` med Komedi/Komediserie kvar, playback och sources kvar |

Båda apparna startade efter uppdateringen (`am start -W`: `Status: ok`, top-resumed) och
logcat visade inga `FATAL EXCEPTION`. Ingen signeringskonflikt, ingen ominstallation och ingen
förlorad data.

## 5. Releasefiler

* `release/NorthStreamTV-2.1.0.apk` – den verifierade APK:n (16 787 363 byte).
* `release/NorthStreamTV-2.1.0.apk.sha256` – `e9be6948…fb7a3b1  NorthStreamTV-2.1.0.apk`.
* `.github/workflows/upload-v2.1-release-asset.yml` – manuell (`workflow_dispatch`) workflow som
  **före** uppladdning kontrollerar att releasen `v2.1.0` finns och är en prerelease, att APK:ns
  storlek och SHA-256 stämmer med de godkända värdena och att kontrollsummefilen beskriver just den
  APK:n, samt **efter** uppladdning jämför `size` och GitHubs `digest` för båda assets. Den bygger
  ingenting, skapar ingen release/tagg och rör inte `v2.0.0` eller `latest` (de två senare läses
  bara ut i loggen som kvitto).

Releasen skapades som GitHub **prerelease** med taggen `v2.1.0`, titeln
"NorthStream TV 2.1.0 – Testrelease" och `make_latest: false`, så varken v2.0.0 eller `latest`
påverkas. Assets laddades upp av workflowen, inte för hand.

## 6. Skyddsregler – kvittens

* Committen innehåller fas 11.0-implementationen, versionbytet, releasefilerna, workflowen och
  rapporterna. QA-bilder, `artifacts/` och loggar är **inte** committade.
* Inga hemligheter tillagda; signeringsnyckeln är oförändrad och är projektets avsiktliga debugnyckel.
* Ingen spelar-, EPG- eller favoritlogik ändrad i den här fasen.
* `v2.0.0`-releasen samt den rullande `latest`-releasen lämnades orörda.

## 7. Publicerad release

| Fält | Värde |
| --- | --- |
| Branch / commit | `main` / `f37cece464166ad770c4fb86fdf3838681bbbf6f` |
| Release | https://github.com/peternorlin7777/NorthStreamTV/releases/tag/v2.1.0 |
| Titel | NorthStream TV 2.1.0 – Testrelease |
| Typ | GitHub prerelease (`isPrerelease: true`, `isLatest: false`) |
| APK-asset | `NorthStreamTV-2.1.0.apk`, 16 787 363 byte, `sha256:e9be69489f696d535d09169569fbe3322fb7d163b88dd9724f9686733fb7a3b1` |
| Checksumme-asset | `NorthStreamTV-2.1.0.apk.sha256`, 90 byte, `sha256:51f9e647a3a662e64559a57cd51cc24471d7419c10de611549fd060010e36ffb` |
| Direktlänk APK | https://github.com/peternorlin7777/NorthStreamTV/releases/download/v2.1.0/NorthStreamTV-2.1.0.apk |
| Direktlänk checksumma | https://github.com/peternorlin7777/NorthStreamTV/releases/download/v2.1.0/NorthStreamTV-2.1.0.apk.sha256 |
| Uppladdnings-workflow | `upload-v2.1-release-asset.yml`, run `47707741885`, `workflow_dispatch` på `main`, conclusion **success** (2026-12-06 22:04 UTC) |

Workflowens logg bekräftade storlek och hash före uppladdning och jämförde därefter GitHubs
`digest` för båda assets; båda stämde. Releasen är en prerelease och `make_latest` sattes till
`false`, så "Latest"-markeringen ligger kvar på v2.0.0.

Kontroll efter publicering:

* `v2.0.0`: `isLatest: true`, asset `NorthStreamTV-2.0.0.apk` 17 217 091 byte,
  `sha256:6ff39fdc…c80ae`, `updatedAt 2026-12-06T19:41:49Z` – oförändrad.
* `latest`: `isLatest: false`, asset `northstream-tv.apk` 15 620 463 byte,
  `sha256:0d1b9b99…ec299`, `updatedAt 2026-11-19T11:56:44Z` – oförändrad, inget nytt bygge startade
  eftersom commiten har `[skip ci]`.
* `v2.1.0`: `isPrerelease: true`, `isLatest: false`, två assets med samma storlekar och digest som
  de lokala filerna.
