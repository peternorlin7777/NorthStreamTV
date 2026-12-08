# NorthStream TV 2.2.3 – releaseförberedelse och verifiering

**Typ:** bygge, tester och verifiering. **Ingen commit, ingen push, ingen GitHub Release, ingen
ändring av `latest`, ingen annan versionsändring.** Endast `app/build.gradle.kts` (versionen) och
dokumentationen har tillkommit utöver de godkända 12.8.1-filerna.

**Resultat:** signerad release-APK byggd, verifierad och installerad som uppdatering på TV-emulatorn.
Alla 109 testklasser / 910 tester gröna. Appdata, profil och inställningar finns kvar;
`firstInstallTime` är oförändrad.

---

## 1. APK

| | |
| --- | --- |
| Sökväg | `app/build/outputs/apk/release/app-release.apk` (absolut: `/workspace/chats/4a15090805ccd3ef8c08d65d/app/build/outputs/apk/release/app-release.apk`) |
| Storlek | **12 074 217 byte** |
| SHA-256 | **`7852dab44598830b7425bb0c05fd5858fa6eb3f8c2ab0f86f93e6a6a5634fd62`** |
| applicationId | **`com.northstream.tv`** |
| versionName / versionCode | **2.2.3 / 10** |
| minSdk / targetSdk / compileSdk | 24 / 34 / 34 |
| Signaturschema | APK Signature Scheme **v2** = true (v1/v3/v4 = false), 1 signerare |
| Certifikat-DN | `CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE` |
| Certifikat SHA-256 | **`457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944`** (exakt som kravet) |

Verifierat med `aapt2 dump badging` (paket/versioner), `apksigner verify --print-certs --verbose`
(signatur och certifikat) samt `stat`/`sha256sum` (storlek och hash). `output-metadata.json`
bekräftar `versionCode: 10`, `versionName: "2.2.3"`.

**Kontroll att APK:n verkligen innehåller 12.8.1-koden:** `classes3.dex` i den byggda APK:n
innehåller symbolen `focusAfterGroupStar` (den nya regeln). APK:n har tre dex-filer
(`classes.dex`, `classes2.dex`, `classes3.dex`), 952 filer totalt.

## 2. Testresultat

| | |
| --- | --- |
| Kommando | `gradle-lowmem.sh --offline testDebugUnitTest` |
| Utfall | **BUILD SUCCESSFUL in 5m 36s** |
| Aggregerat ur Gradle-JUnit-XML | **classes=109 tests=910 failures=0 errors=0 skipped=0** |

Det matchar förväntan (minst 109 klasser och 910 tester, samtliga gröna). Körningen gjordes efter
versionsändringen, så den avser samma källkod som release-APK:n.

## 3. Omfattning i Git

`git status` / `git diff` före commit:

| Fil | Ändring |
| --- | --- |
| `app/build.gradle.kts` | `versionCode 9 → 10`, `versionName "2.2.2" → "2.2.3"` (+ kommentaren som nämner vilken version uppdateringen gäller) |
| `app/src/main/java/com/northstream/tv/ui/library/GroupOrder.kt` | 12.8.1 (godkänd) |
| `app/src/main/java/com/northstream/tv/ui/library/LivePane.kt` | 12.8.1 (godkänd) |
| `app/src/main/java/com/northstream/tv/ui/library/CatalogPane.kt` | 12.8.1 (godkänd) |
| `app/src/test/java/com/northstream/tv/ui/GroupFavoriteOrderTest.kt` | 12.8.1 (godkänd) |
| `app/src/test/java/com/northstream/tv/ui/library/GroupOrderTest.kt` | 12.8.1 (godkänd) |
| `docs/phase-12.8.1-*.md`, `docs/release-2.2.3-verification.md` | dokumentation |

Inga andra produktionsfiler, ingen mobilkod, ingen lagring, inga tidigare releaser och inga
releasefiler i `release/` är ändrade.

## 4. Installation och starttest

Enhet: TV-emulatorn `emulator-5556` (AVD `tv`, android-tv/x86, API 31) med den befintliga
2.2.2-installationen (debugbygge, samma delade signeringsnyckel).

| Kontroll | Före | Efter |
| --- | --- | --- |
| `adb install -r` | – | **`Success`** (uppdatering utan avinstallation) |
| versionCode / versionName | 9 / 2.2.2 | **10 / 2.2.3** |
| `firstInstallTime` | 2026-12-07 19:51:07 | **2026-12-07 19:51:07 (oförändrad)** |
| `lastUpdateTime` | 2026-12-08 12:34:36 | 2026-12-08 13:03:57 |
| Start | – | `mResumedActivity: com.northstream.tv/.MainActivity`, **0 FATAL EXCEPTION / 0 ANR** |

Appdata efter uppdateringen (läst i appens egna vyer, eftersom den här emulatorimagen är en
produktionsbuild utan root och release-APK:n inte är debuggable):

* Favoriter: **"16 saved"** – exakt de 5 live-, 6 film- och 5 serie-grupper som fanns före
  uppdateringen (`Channels (5)`), inklusive stjärnmarkeringarna.
* Profil: appen öppnar **direkt i biblioteket** med profilen `Xtream · qa` (ingen ny
  profilväljare), dvs. `shared_prefs/northstream_sources.xml` finns kvar.
* Inställning: **"Sort: Standard"** kvar (sparad sortering i `northstream_catalogs.xml`).
* Katalogcache: Live visar **"6 of 6 channels · fetched 8 Dec 12:38"**, dvs. `files/catalogs/…`
  från före uppdateringen används fortfarande.

Före uppdateringen togs en hashlista över appens datafiler via `run-as` (10 filer:
`shared_prefs/northstream_favorites.xml`, `northstream_sources.xml`, `northstream_catalogs.xml`,
`files/profileInstalled` samt `files/catalogs/<profil>/{live,movies,series}.{tsv,stamp}`) och sparades
i `/tmp/appdata-before.txt` i den här miljön.

## 5. Avvikelser och observationer

* **APK-storleken är identisk med 2.2.2** (12 074 217 byte). Det är en slump av samma resurs- och
  dex-uppsättning och lika långa versionssträngar – SHA-256 skiljer sig
  (`7852dab4…` mot 2.2.2:s `c0f267cc…`), certifikatet är detsamma och dex-kontrollen ovan visar den
  nya koden.
* **Byte-nivå-jämförelse av appdata efter uppdateringen kunde inte göras** på den här imagen: adbd
  vägrar root i produktionsbuild (`adbd cannot run as root in production builds`), `/data/data` är
  otillgängligt för `shell`, och release-APK:n är inte debuggable så `run-as` fungerar inte efter
  uppdateringen. Beviset för bevarad data är i stället `firstInstallTime` (ingen ominstallation),
  innehållet i appens vyer ovan samt att cachen från före uppdateringen används.
* Under ett försök att verifiera fokusbeteendet på den installerade release-APK:n träffade en
  TAB-navigering en **grupprad** i stället för dess stjärna, vilket valde ett gruppfilter. Filtret är
  tillfälligt UI-tillstånd; appen startades om och visade åter "16 saved" utan förändrade favoriter.
  Inga favoriter ändrades av misstaget.
* `release/NorthStreamTV-2.2.3.apk` och dess `.sha256` är **inte** skapade – de hör till
  commit-/publiceringssteget som väntar godkännande.

## 6. Kravuppfyllnad

| Krav | Utfall |
| --- | --- |
| Samma applicationId | `com.northstream.tv` |
| Befintlig signeringsnyckel/certifikat | Samma certifikat-DN, SHA-256 `457ea253…9e03d944` |
| versionCode strikt > 9 | 10 |
| Ingen appdata raderad/återställd | `firstInstallTime` oförändrad, 16 favoriter + profil + inställningar + cache kvar |
| Inga ytterligare funktionella ändringar | Endast versionsfältet utöver godkända 12.8.1-filer |
| Hela testsviten | 109 klasser / 910 tester / 0 fel / 0 överhoppade |
| Signerad release-APK | Byggd och verifierad (v2, 1 signerare) |
| `adb install -r` | `Success`, utan avinstallation |

## 7. Nästa steg – väntar godkännande

Inget är committat, pushat eller publicerat; `latest` och tidigare releaser är orörda. Efter
godkännande: kopiera APK:n till `release/NorthStreamTV-2.2.3.apk` med checksumma, commit och push,
samt eventuell GitHub Release enligt separat instruktion.
