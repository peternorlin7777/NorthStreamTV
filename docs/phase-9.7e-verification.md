# Fas 9.7e – slutverifiering

Ren verifieringsfas. Inga produktionsfiler, tester, APK:er, beroenden eller Git-poster har ändrats.
Enda nya filerna är denna rapport och två QA-filer under `artifacts/qa/fas97e/` (en Gradle-logg och
en kopia av TV-harneset).

## 1. Testkörningen utan build-cache

### Vad som kunde bevisas om fas 9.7d

Den andra körningen i 9.7d rapporterades som
`~/gradle-lowmem.sh testDebugUnitTest --no-build-cache` efter `rm -rf app/build/test-results/testDebugUnitTest`,
med utdatan `> Task :app:testDebugUnitTest` och `BUILD SUCCESSFUL in 2m 54s`. Loggen från den körningen
sparades inte, så den kan inte längre läggas fram som bevis. Enligt uppdraget kördes därför hela sviten
om en gång med flaggan, med resultatmappen raderad före start, och loggen sparades.

### Exakt kommando

```bash
~/gradle-lowmem.sh testDebugUnitTest --no-build-cache
```

Skriptet expanderar till:

```bash
./gradlew --no-daemon --console=plain \
  -Dorg.gradle.jvmargs="-Xmx1700m -XX:MaxMetaspaceSize=512m" \
  -Dkotlin.compiler.execution.strategy=in-process \
  testDebugUnitTest --no-build-cache
```

Före start: `rm -rf app/build/test-results/testDebugUnitTest` → katalogen fanns inte
(`results-before=0`). Körningen startade 12:13:53 och slutade 12:16:33.

### Gradle-utdata (hela loggen: `artifacts/qa/fas97e/testrun-no-build-cache.log`)

```
> Task :app:testDebugUnitTest

BUILD SUCCESSFUL in 2m 39s
26 actionable tasks: 1 executed, 25 up-to-date
```

- `> Task :app:testDebugUnitTest` utan suffix betyder att tasken **exekverades**; hade den varit
  återanvänd hade raden saknats (plain console) eller burit `UP-TO-DATE`/`FROM-CACHE`.
- `1 executed, 25 up-to-date`: exakt en task kördes – testtasken.
- `grep -c 'FROM-CACHE'` i loggen: **0**.
- Resultatfilerna skapades på nytt: 84 XML-filer med mtime **12:16:32**, alltså under körningen och
  efter det att de gamla raderats.
- Summering ur XML-filerna: **84 klasser, 602 tester, 0 skippade, 0 fel, 0 errors**.

Samma 602 tester passerade alltså i en körning som bevisligen exekverades med build-cachen avstängd.

## 2. Två profiler i tvåkolumnsläget (TV 960×540 dp)

APK `9dac5178ef50f2186d7b0ab6fbc9998fa4852c62039a7e803ac2b1425efdb5e7` på `emulator-5558`
(1920×1080 px @ 320 dpi = 960×540 dp, tvåkolumnslayout).

**Profiler:** TV:n hade en sparad profil (`Xtream · qa`). En andra skapades genom appens eget
M3U-formulär med QA-harneset (`artifacts/qa/fas97b/verify.py m3u`, körd som kopia i `/tmp` med
`PHONE` utbytt mot TV-serien – originalet är orört; kopian ligger i `artifacts/qa/fas97e/verify_tv_harness.py`).
Efteråt: `Sparade profiler: 2.` med korten `Xtream · qa` och `M3U-spellista`.

| Steg | Fokus före | Fokus efter | Resultat |
| --- | --- | --- | --- |
| DOWN från `Öppna demokanaler` | demo 87,420–451,520 | kort 1 `Xtream · qa` 1046,209–1638,384 | första raden nås från demo ✔ |
| DOWN | kort 1 (y 209) | kort 2 `M3U-spellista` (y 394) | ✔ |
| **UP** | kort 2 (y 394) | **kort 1 (y 209)** | ✔ |
| **DOWN** | kort 1 (y 209) | **kort 2 (y 394)** | ✔ |
| OK på kort 1 (efter UP) | kort 1 | Xtream-profilens skärm (`Favoriter`, `Kanaler (1)`, `Barnkanalen Nord`) | OK öppnade **rätt** profil ✔ |
| OK på kort 2 | kort 2 | M3U-profilen (`M3U-spellista`, `Servern svarade HTTP 404.`) | OK öppnade **rätt** profil ✔ (404 är väntat: mocken saknar `qa.m3u`) |
| RIGHT → OK på `Ta bort` (kort 1) | `Ta bort` 1640,247–1829,347 | `Lägg till Xtream Codes` 87,312–482,412 | borttagning lämnar fokus på en **levande, synlig** kontroll, inte på den försvunna raden ✔ |
| Efter borttagning: DOWN, DOWN, UP | M3U-åtgärden | demo → återstående kort → demo | listan med en rad fungerar fortfarande ✔ |

Båda profilraderna låg synliga i högerkolumnen under hela mätningen, så `up`-kopplingen för rad 2 var
aktiv (grinden i `SourcesScreen` kräver att raden ovanför är komponerad).

## 3. Oförändrat arbetsträd

- **Filer:** `find app docs -newermt "2026-12-06 12:10"` gav endast `docs/phase-9.7d-report.md`
  (skriven i 9.7d). Inga filer under `app/` har rörts i denna fas.
- **APK:** `app/build/outputs/apk/debug/app-debug.apk`, 17 064 834 byte, SHA-256
  `9dac5178ef50f2186d7b0ab6fbc9998fa4852c62039a7e803ac2b1425efdb5e7` – oförändrad.
- **Installerad APK:** samma hash på båda emulatorerna (utdragen via `pm path` + `adb pull`):
  `emulator-5554` = `9dac5178…` (17 064 834 B), `emulator-5558` = `9dac5178…` (17 064 834 B).
- **Git:** HEAD `2914281 Hide the phone player overlay until the viewer taps`, `git diff --cached`
  tom (0 filer staged), inga commits och inga pushar. 107 porcelain-poster = det redan ocommittade
  arbetet från tidigare faser plus de otrackade `docs/`- och `artifacts/`-filerna.
- **Emulatorer:** `emulator-5554` 1080×2400 @ 420 dpi, `emulator-5558` 1920×1080 @ 320 dpi – båda
  tillbaka på fysisk storlek och densitet (`Physical size`/`Physical density`).

## Nya filer i denna fas

| Fil | Innehåll |
| --- | --- |
| `docs/phase-9.7e-verification.md` | Denna rapport. |
| `artifacts/qa/fas97e/testrun-no-build-cache.log` | Fullständig Gradle-utdata från körningen utan build-cache. |
| `artifacts/qa/fas97e/verify_tv_harness.py` | Kopia av 9.7b-harneset med TV-serien, använd för att skapa den andra profilen. |

## Enhetstillstånd efter mätningen

TV-emulatorn har nu en sparad M3U-profil (`M3U-spellista`) – Xtream-profilen `Xtream · qa` togs bort
i borttagningstestet. Telefonemulatorn har kvar de två M3U-profiler som skapades i fas 9.7c. Inget av
detta påverkar appens kod eller APK:n.
