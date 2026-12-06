# Fas 10.11 – EPG-cache och anslutningsidentitet

**Status:** genomförd, väntar på godkännande före slutkontroll.
**Omfattning:** EPG-cachens identitet + tester. Ingen ändring av EPG-fönster, uppdateringsintervall, spelare, navigation eller profilmodell. Inga nya beroenden. `versionCode 5` / `versionName 2.0.0` och signeringsnyckeln orörda. Ingen commit, push eller staging.

---

## 1. Inventering (steg 1)

### 1.1 Hur cache-nyckeln byggdes

`XtreamGuide` (`data/xtream/XtreamGuide.kt`) är appens enda `GuideRepository` och håller en `LinkedHashMap` med maximalt två poster (`MAX_CACHED_PROFILES = 2`, LRU) och TTL 10 minuter (`CACHE_TTL_MS`).

Före ändringen:

```kotlin
val cached = cache[source.id]        // rad 66
…
cache[source.id] = CacheEntry(ready, clock())   // rad 111
```

Nyckeln var alltså **enbart `PlaylistSource.id`** – profilens stabila id, som medvetet överlever en redigering av anslutningsuppgifterna (favoriter och tittarhistorik hänger kvar på profilen). Cachen ligger i en processvid `XtreamGuide` som skapas en gång i `XtreamApi`/`AppContainer`, alltså **utanför** profilens `ViewModelStore`.

### 1.2 Fanns anslutningsfingeravtrycket i rätt lager?

Nej. Fas 10.1:s `workspaceKey()` låg i `ui/library/ProfileIdentity.kt` (UI-lagret, `internal`) och räknade SHA-256 över `url|username|password`. Datallagret kunde inte använda den utan att importera UI, och att kopiera hashkoden hade gett två definitioner av "samma anslutning".

Övriga fingeravtryck i appen: katalogcachen revaliderar sitt eget `url|username`-fingeravtryck vid läsning (fas 10.3) – en annan, redan säker mekanism som inte påverkas här.

### 1.3 Kunde poster återanvändas mellan två anslutningar med samma profil-id?

**Ja – det var felet.** Scenario: profilen `abc` öppnas mot panel A, EPG:n hämtas och cachas under `abc`. Användaren redigerar serveradress eller inloggning till panel B och sparar. Workspacen byggs korrekt om (10.1) och katalogerna hämtas från B, men `XtreamGuide` ligger kvar med posten `abc` och svarar **inom tio minuter** med panel A:s programtablå – kanaler, programtitlar och tider från den gamla anslutningen. Ingen force-refresh hjälper, eftersom `loadGuide` bara skickar `force` när fönstret gått ut eller användaren trycker *Uppdatera*; en vanlig öppning av guide-sektionen träffar cachen.

### 1.4 Force-refresh och expiration (oförändrade)

- `LibraryViewModel.loadGuide(force)` räknar `windowExpired = window == null || now >= window.endMillis - GUIDE_REFRESH_MARGIN_MS` (30 min) och skickar `force = force || (windowExpired && window != null)`, eftersom leverantörens svar cachas i tio minuter oavsett vilket fönster som efterfrågades.
- `guideNeedsRefresh(...)` behåller en tablå medan fönstret täcker "nu" med mer än 30 min marginal och åldern är under `GUIDE_MAX_AGE_MS` (6 h); ett bakåtflyttat urverk får den bara att se yngre ut.
- `XtreamGuide` svarar från cache när `!force && clock() - fetchedAt in 0..CACHE_TTL_MS`; annars ny `xmltv.php`-hämtning och ny cachepost.

Allt detta ligger kvar orört; ändringen rör bara **vilken nyckel** posten ligger under.

### 1.5 M3U-profiler

`XtreamGuide` är Xtream-only. En M3U-profil har ingen `username`/`password`, så `guide(...)` returnerar `guide_error_missing_credentials` innan någon nätverksbegäran görs. Dessutom öppnar en M3U-profil aldrig biblioteksskärmen med guide-sektionen: den går till browse-vyn (`‹ Tillbaka / 3 kanaler / Alla kanaler`), och mobilappen har ingen guide-destination alls. Ingen separat EPG-cache finns för M3U – ingen ändring behövdes där.

### 1.6 Per-kanal-EPG

`loadEpg(channel)` (guide-detalj per kanal) går via `repository.epg(source, channel)` direkt till leverantören, **utan cache**. Skyddet mot att kanal A:s sena svar skriver över kanal B ligger i `LibraryViewModel.loadEpg` (`if (_guideChannel.value?.id == channel.id)`), inte i cachen, och påverkas inte.

---

## 2. Åtgärd (steg 2)

### 2.1 Exakt ändring

**`data/model/Playlist.kt`** – en delad, dokumenterad fingerprint i datalagret:

```kotlin
fun PlaylistSource.connectionFingerprint(): String {
    val connection = "${url.trim()}|${username.orEmpty().trim()}|${password.orEmpty()}"
    return MessageDigest.getInstance("SHA-256")
        .digest(connection.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }
}
```

**`ui/library/ProfileIdentity.kt`** – ingen duplicerad implementation; workspace-nyckeln delegerar:

```kotlin
internal fun PlaylistSource.workspaceKey(): String = "$id@${connectionFingerprint()}"
```

Nyckelformatet för workspacen är oförändrat (`id@sha256`), så inga sparade nycklar eller tester påverkas.

**`data/xtream/XtreamGuide.kt`** – cachen nycklas av profil-id **och** anslutning:

```kotlin
private fun cacheKey(source: PlaylistSource): String =
    "${source.id}@${source.connectionFingerprint()}"
```

använd vid både läsning och skrivning. Klassdokumentationen beskriver identiteten.

### 2.2 Cacheidentitetens konstruktion

```
cacheKey = "<PlaylistSource.id>@<SHA-256(url.trim() | username.trim() | password)>"
```

- **Profil-id:t** är kvar, så samma profil återanvänder sin tablå och favoriter/historik binds som förut.
- **Adress, användarnamn och lösenord** ingår i digesten. Ändras någon av dem blir nyckeln en annan och den gamla tablån kan inte returneras.
- **Profilnamnet** ingår inte – att byta namn ger samma nyckel och därmed cache-träff, ingen onödig hämtning.
- **Inget lösenord i klartext**: bara SHA-256-digesten hamnar i nyckeln, precis som i workspace-nyckeln sedan 10.1.
- **En enda implementation** av fingerprintet: både workspace och EPG-cache anropar `connectionFingerprint()`.

### 2.3 Gamla poster

Poster som skrivits av tidigare versioner låg under det bara id:t (`"abc"`). Efter ändringen slås de aldrig upp igen (nycklarna har formen `"abc@<hash>"`), cachen rymmer två poster och LRU:n kastar ut dem vid nästa hämtning. Ingen migrering behövs, inget skrivs till disk (cachen är enbart i minnet och töms vid omstart). Strategin är dokumenterad i `XtreamGuide`s klassdokumentation och i `connectionFingerprint`s dokumentation.

### 2.4 Vad som medvetet inte ändrades

EPG-fönstrets storlek (`GuideWindow.around`), 30-minutersmarginalen, 6-timmarsregeln, TTL:n (10 min), antalet cachade profiler (2), force-refresh-semantiken, per-kanal-EPG:n, M3U-vägen, spelaren, navigeringen och profilmodellen.

---

## 3. Tester (steg 3)

Nya tester i `app/src/test/java/com/northstream/tv/data/xtream/XtreamGuideTest.kt` (klassen gick från 7 till 14 tester). De går genom den verkliga vägen `XtreamApi.guide(...)` → `XtreamGuide` mot en `MockWebServer` som svarar med olika XMLTV-innehåll per anslutning:

| # | Krav | Test |
|---|------|------|
| 1 | Samma profil + samma anslutning återanvänder cache | `the same profile and connection reuse the cached guide` |
| 2 | Ändrad URL → ny identitet | `a changed server address is a new guide cache identity` |
| 3 | Ändrat användarnamn → ny identitet | `a changed username is a new guide cache identity` |
| 4 | Ändrat lösenord → ny identitet | `a changed password is a new guide cache identity` |
| 5 | Namnbyte → ingen ny identitet | `a renamed profile keeps its guide cache identity` |
| 6 | Ingen läckning mellan två anslutningar | `an old connection's guide cannot be shown for a new connection` (gamla anslutningen får sitt eget svar igen – de två identiteterna blandas inte, och bara två HTTP-anrop görs) |
| 10 | M3U påverkas inte | `an m3u profile never reaches the xtream guide` (noll anrop, `guide_error_missing_credentials`) |

Krav 7–9 fanns redan och är oförändrade gröna i `ui/library/GuideRefreshTest`:

- 7: `an expired window is fetched again, with force`
- 8: `a guide older than six hours is fetched again` (+ de exakta gränserna `the refresh boundary is thirty minutes before the window ends`, `the six hour boundary is exact`)
- 9: `a stale channel epg cannot replace the newer selection`

Ingen befintlig test är ändrad, försvagad eller borttagen.

### 3.1 Riktade körningar

```
XtreamGuideTest   14 tester, 0 fel
GuideRefreshTest  15 tester, 0 fel
```

### 3.2 Motprov

`cacheKey` sattes tillbaka till `source.id` (den gamla identiteten), resten orört:

```
XtreamGuideTest > a changed server address is a new guide cache identity FAILED
XtreamGuideTest > an old connection's guide cannot be shown for a new connection FAILED
XtreamGuideTest > a changed username is a new guide cache identity FAILED
XtreamGuideTest > a changed password is a new guide cache identity FAILED
14 tests completed, 4 failed
```

Exakt de fyra tester som beskriver det gamla felet föll; återanvändnings-, namnbytes- och M3U-testet förblev grönt (de ska inte påverkas av identiteten). Filen återställdes därefter och är byte-identisk med den godkända versionen (`cmp` utan skillnad).

### 3.3 Hela sviten

```
rm -rf app/build/test-results/testDebugUnitTest app/build/reports/tests
~/gradle-lowmem.sh testDebugUnitTest --no-build-cache
BUILD SUCCESSFUL in 2m 45s
```

| Mätning | Värde |
|---|---|
| Testklasser | **91** |
| Tester | **682** |
| Skippade | 0 |
| Fel | **0** |

Källans 682 `@Test` i 91 testklasser matchar resultaten exakt (91 XML-filer, 682 tester). `XtreamGuideTest` bidrar med 14 (7 tidigare + 7 nya). Logg: `artifacts/qa/fas1011-full-suite.log`.

**Anmärkning om baslinjen:** fas 10.9 och 10.10 rapporterade 682 tester / 92 klasser. Dagens mätning av samma kod utan de sju nya testerna ger 675 / 91, alltså räknade de äldre rapporterna in en klass (och sju tester) mer än källan innehåller i dag. Inga testfiler har tagits bort – `git status` visar inga deletioner och samtliga 91 testklasser har ett resultat – men jag har inte kunnat återskapa differensen. Siffrorna i den här rapporten är de som mättes nu.

---

## 4. APK

```
~/gradle-lowmem.sh assembleDebug        # BUILD SUCCESSFUL in 29s
```

| Egenskap | Värde |
|---|---|
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | 17 217 903 B |
| SHA-256 | `68f1bae93cf4040928bbfcf10d273f2e16450e5d44a2a40ba250e7a4a8ebf31f` |
| versionCode / versionName | `5` / `2.0.0` (oförändrade) |
| Signeringscertifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |

---

## 5. Enhetsverifiering

APK:n installerades med `adb install -r` på båda emulatorerna och startades via launchern. QA-mocken på värdport 8089 (`player_api.php` + `xmltv.php`) svarade 200.

**TV (`emulator-5558`, 1920×1080)**

1. Profilistan visade fyra profiler (oförändrade): `M3U WAV`, `QA Xtream`, `M3U-spellista` + demokanaler-posten.
2. `QA Xtream` öppnades → workspace → guide-sektionen: **`TV-guide`, `sön 6 dec. · 24 timmar`, `Visar 08:45–14:45`, kanalgrid med `NORDSK 1` / `Nyheter` och timkolumnerna 09:00–11:30.** XMLTV-tablån hämtades och cachades alltså under den nya identiteten.
3. `Byt profil` (nederst i railen) → profilistan → `M3U WAV` → M3U:ns egen browse-vy (`‹ Tillbaka`, `M3U WAV`, `3 kanaler`, `Alla kanaler`, `Lokal Ett`) – ingen guide-sektion, ingen Xtream-väg.
4. Tillbaka → `QA Xtream` igen → guide-sektionen laddade på nytt (`TV-guide`, `Uppdatera`, samma kanalgrid). Profilbyte fungerar och EPG:n följer med rätt profil.
5. `logcat`: inga appkrascher eller `AndroidRuntime`-fel.

**Telefon (`emulator-5554`, 1080×2400)**

1. `Xtream · qa` öppnades → `14 kanaler · 12 filmer · 6 serier`.
2. `Live-TV`: `14 av 14 kanaler`, sökfält och `Hämta nu` som förut; inga krascher i `logcat`.
3. Mobilappen har ingen guide-destination (bottennav: Hem, Live-TV, Filmer, Serier, Sök), så EPG-cachen anropas inte där.

**Vad som inte drevs på enhet:** att redigera en profils serveradress i UI:t och se guiden hämta om från den nya panelen. Det kräver textinmatning i profilformuläret på emulatorn (telefonens `input text` tappar tecken) och skulle tillfälligt skriva om en QA-profil; beteendet är i stället täckt av de sju nya testerna och motprovet ovan. Profilernas data och spellistor är orörda.

---

## 6. Git-status

| Post | Värde |
|---|---|
| HEAD | `2914281` (oförändrad, inga commits) |
| Staging | tom (`git diff --cached` ger inget) |
| Ändrade filer i arbetsträdet | 121 poster, varav denna fas bidrar med tre spårade filer + en ny testfil (otrackad sedan tidigare faser) |

Faser 10.11:s filer:

- `app/src/main/java/com/northstream/tv/data/model/Playlist.kt` (+21)
- `app/src/main/java/com/northstream/tv/data/xtream/XtreamGuide.kt` (+15/−4)
- `app/src/main/java/com/northstream/tv/ui/library/ProfileIdentity.kt` (otrackad sedan 10.1, nu delegerande)
- `app/src/test/java/com/northstream/tv/data/xtream/XtreamGuideTest.kt` (+137)
- `docs/phase-10.11-report.md` (ny)
- `artifacts/qa/fas1011-full-suite.log` (ny testlogg)

Ingen commit, ingen push, ingen staging. Inga tillfälliga testfiler eller prober ligger kvar i källträdet.

---

## 7. Kvarstående begränsningar

1. **Cachen är i minnet och per process.** Den töms vid omstart och delas inte mellan processer; det var sant före ändringen och är det efter. Fördelen är att inga gamla poster kan ligga kvar på disk.
2. **Antalet poster är fortfarande två.** En användare som växlar mellan flera anslutningar med samma profil-id får plats för två samtidigt; den tredje tränger ut den äldsta (LRU). Det är samma beteende som förut, nu bara med rätt identitet.
3. **Per-kanal-EPG:n har ingen cache** och därför ingen identitet att skydda. Skyddet mot sena svar ligger kvar i ViewModeln.
4. **Redigering av en profil i UI:t verifierades inte på enhet** (se avsnitt 5); det är täckt av tester och motprov.
5. **Baslinjedifferensen** i avsnitt 3.3 är oförklarad. Antalet testfiler och tester i dag är verifierat mot både källa och resultat, men de äldre rapporternas 92 klasser kan inte reproduceras.

---

## 8. Sammanfattning

Rotorsaken var att `XtreamGuide` nycklade sin cache på enbart profil-id, medan profil-id:t medvetet överlever en ändrad anslutning. Posten låg dessutom utanför profilens `ViewModelStore`, så en ny workspace kunde få den gamla panelens tablå i upp till tio minuter. Fingeravtrycket flyttades till datalagret som `PlaylistSource.connectionFingerprint()`, workspace-nyckeln delegerar till samma funktion, och EPG-cachen nycklas nu av `id@sha256(url|användare|lösenord)`. Namnbyte ger cache-träff, adress-/inloggningsbyte ger ny identitet, gamla poster kan aldrig slås upp igen och faller ur den tvåpostiga cachen. Alla tio kraven är täckta: sju nya tester plus tre befintliga i `GuideRefreshTest`, motprovet fällde exakt de fyra identitetstesterna, hela sviten är grön (682/91/0) och APK:n är verifierad på båda emulatorerna.
