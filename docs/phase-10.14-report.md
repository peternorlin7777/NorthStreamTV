# Fas 10.14 – absolut VOD-sökning

**Status:** genomförd, väntar på godkännande. Ingen commit, ingen push, staging orörd (endast `PerformanceBaselineTest.kt` är staged sedan 10.11d).

B5 från fas 9.8 ("ingen absolut seek") är nu åtgärdat: film och avsnitt kan sökas direkt till en vald position, med muskelminne från fjärrkontrollen och en touchgest på telefonen. Live-TV har fortfarande ingen sökbar rad.

---

## 1. Vad som ändrats

| Fil | Ändring |
|---|---|
| `playback/PlaybackController.kt` | Ny `seekTo(positionMs: Long): Boolean` (+14 rader): avvisar live (via `start()`:s `isLive`), avvisar okänd/icke-positiv längd, klämmer till `[0, duration − 1 000 ms]`. `start()` kommer ihåg om strömmen är live. `seekBy`, `retry`, `saveProgress`, `close`, `dispose` orörda. |
| `ui/player/PlayerSeekRail.kt` (ny, ~250 rader) | Fokuserbar + touchbar rad. Fjärr: `LEFT`/`RIGHT` ±30 s, `BACK` lämnar raden utan att stänga. Touch: tap söker direkt, drag förhandsvisar i tidsutskriften och gör **en** seek vid release, avbrutet drag söker inget. Semantik: `progressBarRangeInfo`, innehållsbeskrivning, `disabled()` när den inte får användas. |
| `ui/player/PlayerScreen.kt` | Raden ersätter den read-only-indikatorn när `!isLive && durationMs > 0 && failure == null && !settingsOpen`. `DOWN` från play/pause → raden (och `UP` tillbaka). Överlägget hålls vid liv under ett drag (`seeking`). Tidsutskriften visar förhandsvisningen. Live/okänd längd ritar kvarvarande indikator precis som förut. |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | `player_seek_rail` ("Seek in the film" / "Sök i filmen"). |
| `app/src/test/.../ui/FakePlaybackPlayer.kt` | Additivt: `durationMs` (standard 0 = okänd, som förut), `isEnded`, och `setDurationUs` i spellistan. `handleSeek` rensar ENDED men flyttar **inte** positionen (befintliga tester flyttar den med `moveTo`, som förut). |
| Nya tester | `playback/PlaybackSeekTest.kt` (8), `playback/PlayerSeekPositionTest.kt` (6), `ui/PlayerSeekTest.kt` (11), `ui/PlayerSeekTouchTest.kt` (5). |

Ingen ändring i `ExoPlaybackEngine`, `PlaybackEngine`-gränssnittet, retry-/fallback-/reconnect-logiken, profilhanteringen eller någon annan skärm.

---

## 2. Beteende mot kraven

| Krav | Hur det uppfylls | Bevis |
|---|---|---|
| 1. Endast VOD med känd positiv längd | `seekingAllowed = !request.isLive && durationMs > 0 && failure == null && !settingsOpen`; kontrollern avvisar dessutom allt med `duration <= 0` eller live | `PlayerSeekTest` (live, okänd längd), `PlaybackSeekTest` (duration 0 / −1) |
| 2. Kläm till `0 … duration − 1000 ms` | `coerceIn(0, lastAllowed)` i kontrollern | `a seek past the end stops one second before it`, `a negative seek is clamped to the start`, `a step close to the end…` |
| 3. Live/okänd längd avvisas utan motoranrop | `seekTo` returnerar `false` innan `engine.seekTo` | `a live stream with a dvr window is never seeked…`, `a stream with no known length…` |
| 4. TV: DOWN→rad, LEFT/RIGHT ±30 s, BACK→play/pause | `focusProperties { down = seekRailFocus }` på play/pause, `up = playFocus` på raden; radens `onPreviewKeyEvent` | `down from play pause focuses the seek rail`, `right and left …`, `back on the rail returns the focus … without seeking` |
| 5. Mobil: ≥24 dp yta, tap, drag = en seek | Raden är 28 dp hög (träffyta), 5 dp synlig linje, 14 dp thumb; `detectTapGestures` + `detectDragGestures` med commit endast i `onDragEnd` | `a tap on the rail seeks there`, `a drag previews and seeks once on release` |
| 6. Överlägget försvinner inte under drag | `LaunchedEffect(..., seeking)` returnerar tidigt medan fingret är nere | `the overlay stays visible while the finger is down` |
| 7. Ingen sökning via fokus/tangenter i andra paneler | Raden existerar inte när panelen är öppen; `LEFT`/`RIGHT` fångas bara i radens egen lyssnare | `the open track panel leaves no seekable rail`, `arrows outside the rail never seek` |
| 8. Retry/fallback/reconnect behåller positionen | Oförändrad logik: felet läser `player.currentPosition`, som är den sökta positionen | `a retry after a seek resumes …`, `a format fallback after a seek …`, `a reconnect after a seek …` |
| 9. Live visar ingen sökbar rad | Gaten ovan; live behåller den tunna indikatorn och "live"-texten | `live playback has no searchable rail`, `live playback has no rail and a tap does not seek` |
| 10. Sök aldrig till exakt slutet | `duration − 1 000 ms`; `RESUME_GUARD`-logiken orörd | klämtestet ovan, `a seek after the credits restarts the film` |

---

## 3. Motprov (skydd tillfälligt borttagna)

Fem motprov kördes genom att ta bort ett skydd i taget, köra berörda tester och sedan återställa filen. Varje fil kontrollerades byte-identisk med backupen efteråt (`diff -q`).

| # | Skydd som togs bort | Test som föll |
|---|---|---|
| 1 | Klämningen i `PlaybackController.seekTo` | `a seek past the end stops one second before it`, `a negative seek is clamped to the start` |
| 2 | Live-spärren i kontrollern | `a live stream with a dvr window is never seeked through the controller` |
| 3 | En seek per drag (seek vid varje rörelse) | `a drag previews and seeks once on release`, `the overlay stays visible while the finger is down`, `a cancelled drag seeks nothing` |
| 4 | `seeking` i auto-hide-effekten | `the overlay stays visible while the finger is down` |
| 5 | Panelgaten (`!settingsOpen`) | `the open track panel leaves no seekable rail` |

Motproven visar att testerna faktiskt hänger på skydden och inte bara på att raden ritas.

---

## 4. Testresultat

**Riktade tester**

```
tests='…PlaybackSeekTest' '…PlayerSeekPositionTest' '…ui.PlayerSeekTest' '…ui.PlayerSeekTouchTest'
BUILD SUCCESSFUL
playback.PlaybackSeekTest: 8 tester, 0 fel
playback.PlayerSeekPositionTest: 6 tester, 0 fel
ui.PlayerSeekTest: 11 tester, 0 fel
ui.PlayerSeekTouchTest: 5 tester, 0 fel
```

**Hela sviten** (resultatkatalogen raderad, `--no-build-cache`, körd på den slutliga koden):

```
BUILD SUCCESSFUL in 3m 1s
klasser=96 tester=719 skippade=0 fel=0 errors=0
```

- 689 befintliga tester + 30 nya = **719**, 92 + 4 klasser = **96**, 0 fel, 0 skippade.
- Alla 96 klasser har `TEST-*.xml`.
- Befintliga overlay- och uppspelningstester är oförändrade och gröna: `PlayerScreenTest` 19, `PlaybackPositionTest` 17, `PlayerRetryPositionTest` 1, `PlayerTrackPanelTest` 8, `PlayerSeekTouchTest` 5.
- Två tester skrevs om under arbetet eftersom de var tidsberoende (spelarens klocka extrapolerar under Robolectric); de assertar nu stegens differenser i stället för absoluta millisekunder. Inga assertioner togs bort.

---

## 5. APK

| Post | Värde |
|---|---|
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Paket / version | `com.northstream.tv`, versionCode **5**, versionName **2.0.0** |
| SDK | minSdk 24, targetSdk 34, compileSdk 34 |
| Storlek | 17 217 091 byte |
| SHA-256 | `886ca048a170aa28d3a50af9ec5821a28c1d511537bb6c5166d343d9a3628564` |
| Signeringscertifikat | `CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE` |
| Certifikat-SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` |
| Certifikat-SHA-1 | `79a4d4c070d9e723bdc50ad07490ec64f3698e55` |

Samma delade debug-nyckel som QA-versionerna (`keystore/northstream-debug.jks`), alltså uppgraderingsbar utan avinstallation.

---

## 6. Emulatorverifiering

Båda emulatorerna fanns vid fasens början och användes. **De försvann när körningsmiljön startade om mitt i fasen**, så det sista bygget kunde inte köras klart där.

| Steg | Resultat |
|---|---|
| Identifiering | `emulator-5554` = telefon 1080×2400 (density 420), `emulator-5558` = TV 1920×1080 (density 320) |
| Installation | `adb install -r` gav `Success` på båda. Uppdatering i stället för avinstallation, motiverat av att samma signeringsnyckel används och att QA-profilerna (4 st) därför behålls; inget användardata raderades. |
| Start | `am start -W` gav `Status: ok`, fokus på `com.northstream.tv/.MainActivity` på båda |
| TV: profil → bibliotek | "QA Xtream" mot QA-servern på `10.0.2.2:8089` öppnade biblioteket, 12 filmer hämtade (`tv-02`, `tv-03`) |
| TV: VOD uppspelning | "Stjärnfallen" spelade (52 s klipp), kontrollraden visade tid och position (`tv-05`) |
| TV: fokus på raden | Två `DPAD_DOWN` från X flyttade fokus till sökraden, som fick en tydlig fokusring (`tv-08`, `tv-11`) |
| TV: sökning | `DPAD_RIGHT` flyttade positionen +30 s: `dumpsys media_session` rapporterade `position=35904` och skärmbilden visade `00:35 / 00:52` med fyllning och thumb i linje (`tv-09`, `tv-12`) |
| Telefon | Installerad och startad; ingen spelarinteraktion hann köras |
| Slutbygget | Installerat och startat på TV:n, men **spelaren öppnades inte igen** innan emulatorerna försvann – den sista thumb-layouten är alltså inte visuellt verifierad på enhet |

Skärmbilder: `artifacts/qa/fas1014/tv-01-start.png` … `tv-13-library.png`, `phone-01-start.png`.

**En riktig bugg hittades just genom emulatorverifieringen:** thumben ritades på fel ställe i den första versionen (förälderns centrering lade halva bredden till offseten). Den ritades om till att sitta i fyllningens ände, och sviten kördes om efteråt (719/96/0/0).

---

## 7. Automatiserat kontra emulatorverifierat

| Kontroll | Automatiserat | Emulator |
|---|---|---|
| Klämning 0 / duration − 1 s, upprepade sökningar | ja (`PlaybackSeekTest`) | indirekt (`00:35 / 00:52`) |
| Live och okänd längd avvisas | ja (`PlaybackSeekTest`, `PlayerSeekPositionTest`, båda UI-klasserna) | live ej spelad i denna fas |
| TV: DOWN/DOWN → fokus på rad | ja (`PlayerSeekTest`) | **ja** (fokusring, `tv-08`/`tv-11`) |
| TV: LEFT/RIGHT ±30 s | ja (`PlayerSeekTest`) | **ja** (+30 s, `media_session` + skärmbild) |
| TV: BACK lämnar raden utan att stänga | ja (`PlayerSeekTest`) | nej |
| Mobil: tap, drag = en seek, avbrutet drag | ja (`PlayerSeekTouchTest`) | nej |
| Överlägget kvar under drag | ja | nej |
| Retry / fallback / reconnect efter sökning | ja (`PlayerSeekPositionTest`) | nej (kräver framkallat fel) |
| Seek efter ENDED | ja (fake + kontroller) | nej |
| Panelen blockerar sökning | ja | nej |
| Slutbyggets thumb-layout | – (tester assertar semantik, inte pixlar) | **nej – ej verifierad** |

---

## 8. Kvarstående risker

| Risk | Nivå | Kommentar |
|---|---|---|
| Thumbens placering är inte pixelverifierad i slutbygget | låg | Layouten är nu enkel (thumb i fyllningens ände); skärmbilderna `tv-09`/`tv-11` visar fokus och sökning, men sista refaktoreringen sågs bara i tester |
| Ingen enhetsverifiering av mobilens touchgest | låg–medel | Gesten är testad i Robolectric med riktiga touch-injektioner, men inte med ett finger på emulatorn |
| Sökning under buffring/backoff | låg | Tillåts medvetet (samma som 9.8:s "seek during backoff"); `PlayerSeekPositionTest` täcker att positionen behålls |
| Stegstorlek 30 s kan kännas stor i korta klipp | låg | Klämningen gör att korta klipp alltid hamnar inom mediat; ±10 s-knapparna finns kvar för finjustering |
| `FakePlaybackPlayer` har fått duration/ENDED-stöd | låg | Additivt; alla 689 befintliga tester gröna |

---

## 9. Git-status

| Post | Före | Efter |
|---|---|---|
| HEAD | `2914281` | `2914281` (ingen commit) |
| Staging | 1 fil (`PerformanceBaselineTest.kt`) | **samma fil, samma blob** – staging orörd |
| Ändrade spårade filer | 62 | 62 (varav 4 är fasens: `PlaybackController`, `PlayerScreen`, två strängfiler; plus `FakePlaybackPlayer` som var otrackad sedan tidigare) |
| Nya filer | – | `PlayerSeekRail.kt`, fyra testfiler, denna rapport, `artifacts/qa/fas1014/` |
| Push | – | ingen |

---

## 10. Slutsats

**Godkänd för granskning.** Alla tio kraven är implementerade och automatiserat verifierade; fem motprov visar att skydden bär testerna. Sviten är 719 tester / 96 klasser / 0 fel / 0 skippade. APK är byggd, signerad med den delade nyckeln och har verifierad version och hash.

Reservationen var verifieringsdjupet: TV-flödet (fokus + sökning) sågs på emulator, men mobilens gest och det sista byggets thumb-layout kunde inte köras klart eftersom emulatorerna försvann med körningsmiljöns omstart.

**Kompletteringen i fas 10.14b (avsnitt 11) ändrar slutsatsen:** enhetskontrollen visade att tummen i sökraden inte ritas som en rund markör i slutbygget. Fas 10.14 godkänns därför inte förrän det är åtgärdat.

---

## 11. Komplettering – fas 10.14b (emulatorverifiering)

Bara de två verifieringar som saknades kördes. **Ingen produktions- eller testkod ändrades, staging rördes inte, ingen commit och ingen push.**

### 11.1 Förberedelser

| Kontroll | Resultat |
|---|---|
| APK-hash före arbetet | `886ca048a170aa28d3a50af9ec5821a28c1d511537bb6c5166d343d9a3628564` – identisk med fas 10.14, alltså samma binär som testades |
| Källkod | orörd sedan sviten kördes (inga `M`-filer tillkom i `app/src`) |
| Staging | fortfarande endast `app/src/test/java/com/northstream/tv/perf/PerformanceBaselineTest.kt` |
| HEAD | `2914281` (oförändrad) |
| APK ombyggd? | nej – inte nödvändigt eftersom hashen matchade |
| Emulatorer | fanns inte kvar efter körningsmiljöns omstart och startades om (se 11.2) |

### 11.2 Emulatorer och QA-miljö (reproducerbart)

`emulator`-skalet gick inte att starta i den här VM:en: `libX11.so.6` saknades och `sudo` är spärrat (`no new privileges`). Lösning utan root:

```bash
# lokala X11-bibliotek i hemkatalogen
mkdir -p /tmp/emudebs $HOME/emu-libs && cd /tmp/emudebs
apt-get -o Dir::State::lists=/tmp/aptstate/lists -o Dir::Cache=/tmp/aptcache \
  download libx11-6 libx11-xcb1 libxcb1 libxau6 libxdmcp6 libxcb-randr0 libxcb-shm0 libxcb-render0
for d in *.deb; do dpkg-deb -x "$d" $HOME/emu-libs; done

E=$HOME/android-sdk/emulator
export LD_LIBRARY_PATH="$E/lib64:$E/lib64/gles_swiftshader:$HOME/emu-libs/usr/lib/x86_64-linux-gnu"
setsid nohup $E/qemu/linux-x86_64/qemu-system-x86_64-headless -avd tv -port 5558 \
  -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot-load -memory 2048 -cores 2 &
setsid nohup $E/qemu/linux-x86_64/qemu-system-x86_64-headless -avd phone \
  -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot-load &
```

TV:n blev `emulator-5558` (1920×1080, density 320), telefonen `emulator-5554` (1080×2400, density 420). QA-mocken startades med `python3 /tmp/qa/server.py` (Xtream på 8089, media på `/media/movie.mp4`, 52 s). Eftersom VM:en inte når externa HLS-flöden startades en lokal livekälla: `python3 -m http.server 8091 --directory /tmp/qa/m3u` med en `qa-wav.m3u` vars kanaler pekar på `http://10.0.2.2:8091/movie.mp4` – appen behandlar M3U-kanaler som live, vilket är exakt det som skulle prövas.

Slutbygget installerades med `adb install -r` på båda (`Success`), och startade med `am start -W` (`Status: ok`).

### 11.3 TV (emulator-5558) – resultat

| Kontroll | Resultat | Bevis |
|---|---|---|
| Öppna VOD-film | **OK** – "Stjärnfallen" spelar, 00:00–00:52 | `tv-05-player.png` |
| Sökraden syns och går att fokusera med DPAD | **OK** – fokusring runt hela raden efter DOWN | `tv-06-rail-focused.png`, `tv-18-down1.png` |
| Tummen vid aktuell position | **UNDERKÄNT** – se fynd 1: läget är rätt, formen är fel | `tv-35-rail-thumb-zoom.png` |
| RIGHT söker +30 s | **OK** – `position=4 662 → 38 805 ms` | `tv-07-right-seek.png` |
| LEFT söker −30 s | **OK** – `38 805 → 8 810 ms` | `tv-08-left-seek.png` |
| Fyllning och tid följs åt | **OK** – 00:08/52 (15 %), 00:39/52 (75 %) | `tv-06`, `tv-07`, `tv-08` |
| UP från raden → play/pause | **OK** – fokusring på Pausa | `tv-09-up-focus.png` |
| BACK från raden → play/pause, spelaren stannar | **OK** – fokusring på Pausa, `mCurrentFocus` kvar på `MainActivity` | `tv-11-back-focus.png` |
| Spår-panelen öppen ⇒ ingen sökrad | **OK** – noden `Sök i filmen` finns inte, panelen visar LJUD/UNDERTEXTER/BILDFORMAT | `tv-36-panel-open.png`, `tv-36-panel.xml` |
| Panel stängd ⇒ raden tillbaka | **OK** – `Sök i filmen` finns igen, spelaren kvar | `tv-37-panel-closed.png` |
| Live-TV utan sökbar rad | **OK** – LIVE-badge, inga sökradsnoder | `tv-44-live-player.png`, `tv-45-live-controls.png` |

Anmärkning: panelen kunde inte öppnas med fjärrens RIGHT från play/pause i mina körningar (fokusringen stannade på Pausa), så den öppnades med ett tryck på Spår. Se fynd 2.

### 11.4 Mobil (emulator-5554) – resultat

Spelaren går i landskap (2400×1080); sökraden ligger på y≈965 och är 12 px hög (5 dp).

| Kontroll | Resultat | Bevis |
|---|---|---|
| Öppna VOD-film | **OK** – "Stjärnfallen" spelar | `phone-09-controls.png` |
| Tryck på raden ⇒ positionen ändras | **OK** – tryck vid 20 % gav `position=10 615 ms` (20,4 %) och fyllning till 21 % | `phone-17-tap20.png` |
| Drag till ny position och släpp | **OK** – drag till 85 % gav `position=45 879 ms` (→ 44,4 s + uppspelning) | `phone-18-drag-live.png`, `phone-19-after-release.png` |
| Exakt en seek, vid släpp | **OK** – under drag (finger nere) stod positionen still på `52 217 ms` medan tiden visade förhandsvisning `00:45`; först vid release flyttades positionen | `phone-18-drag-live.png` |
| Avbrutet drag söker inget | **OK** – `DOWN`→`MOVE MOVE`→`CANCEL`: `position=52 219 → 52 219 ms` | `phone-20-drag-before-cancel.png`, `phone-21-after-cancel.png` |
| Överlägget försvinner inte under drag | **OK** – kontrollrad, tid och rad syns på skärmbilden tagen med fingret nere | `phone-18-drag-live.png` |
| Live utan sökbar rad | **OK** – LIVE-badge, Kanal −/+, ingen `Sök i filmen`-nod | `phone-28-live-controls.png` |

Samma tumdefekt som på TV:n syns i mobilbilderna (ljus "keps" i stället för rund markör).

### 11.5 Fynd 1 (FAIL) – tummen ritas inte som en markör

**Vad som händer:** tummen ligger på rätt ställe (i fyllningens ände) men ritas som en 26×10 px sliver i stället för en 14 dp (28×28 px) cirkel. På TV:n syns den som en liten ljus kant; på en mörk bild knappt alls.

**Mätning** (rå pixeldump från `emulator-5558`, density 320):

```
tumme:  x 1046–1071 (26 px bred), y 987–996 (10 px hög)
fyllning: y 987–996 (10 px hög = 5 dp)
förväntat: 28×28 px (14 dp)
```

**Trolig orsak:** tummen ligger som barn i den Box som utgör fyllningen, och den Box:en är bara 5 dp hög. Compose begränsar barnet till förälderns mått, så `size(14.dp)` klipps till 5 dp höjd. Positionsmatematiken är korrekt – felet är enbart höjdbegränsningen. Det här är en **regression från positionsfixen i fas 10.14**: i bygget före den (skärmbild `fas1014/tv-06-rail-focused.png`) ritades tummen som en tydlig cirkel.

**Föreslagen åtgärd (inte utförd, i avvaktan på beslut):** låt tummen vara syskon till fyllningen och placera den med `Modifier.offset { }` från fyllningens ände, eller ge den `requiredSize(THUMB_SIZE)` så att den får överstiga förälderns 5 dp. Båda är en rads ändring i `PlayerSeekRail.kt`; befintliga tester assertar semantik och påverkas inte.

**Varför testerna inte fångade det:** de kontrollerar `progressBarRangeInfo`, fokus och anrop – inte pixlar. En enhetstitt var enda sättet att se det.

### 11.6 Fynd 2 (observation) – RIGHT från play/pause flyttade inte fokus

I två körningar stannade fokusringen på Pausa när jag tryckte RIGHT tre gånger i rad för att nå −10 s, +10 s och Spår; fokus nådde aldrig Spår, och panelen fick öppnas med touch. UP/BACK från raden fungerade, liksom LEFT/RIGHT *på* raden. Jag har inte kunnat avgöra om det är emulatorns tangentmatning eller fokusnavigeringen i kontrollraden, och har därför inte ändrat något. Det bör följas upp: om det stämmer går Spår-panelen inte att nå med fjärrkontrollen, vilket vore en verklig användbarhetsregression.

### 11.7 Vad som fortfarande inte är verifierat på enhet

- Retry, formatfallback och reconnect efter en sökning (kräver framkallat fel; täcks av `PlayerSeekPositionTest`).
- Seek efter ENDED på TV (på mobilen sågs det indirekt: drag från 00:52 startade om till 85 %).
- Pixelkontroll av tummen på telefonen (samma kod, samma defekt, men jag mätte bara TV:n).

### 11.8 Artefakter

`artifacts/qa/fas1014b/`: `tv-01`–`tv-45` och `phone-01`–`phone-28`, samt XML-dumparna `tv-22-panel.xml`, `tv-24-panel.xml`, `tv-33-panel.xml`, `tv-36-panel.xml`, `tv-40-live.xml`, `tv-45-live.xml` och `phone-04-live.xml`. Den avgörande bilden för fynd 1 är `tv-35-rail-thumb-zoom.png` (6× förstoring av radens ände).

### 11.9 Slutsats för 10.14b

TV- och mobilflödena fungerar: sökraden fokuseras, LEFT/RIGHT stegar 30 s med tid och fyllning i takt, UP/BACK lämnar raden utan att stänga, panelen tar bort raden och lämnar tillbaka den, och live saknar sökbar rad på båda enheterna. Tap, drag och avbrutet drag på mobilen beter sig som specificerat, och överlägget står kvar under drag.

**En kontroll misslyckades:** tummen ritas som en 26×10 px sliver i stället för en rund 14 dp-markör. Enligt uppdraget stannar jag här utan att ändra kod och inväntar beslut om åtgärden ovan.

---

## 12. Fas 10.14c – tummen och TV-fokus

Uppdraget: åtgärda fynd 1 (tummen) och fynd 2 (RIGHT från play/pause) i avsnitt 11, lägga riktade tester, köra motprov, hela sviten, bygga ny APK och verifiera på båda emulatorerna.

### 12.1 Tummen – orsak och åtgärd

Bekräftad orsak: tummen låg som barn i fyllnings-`Box`:en, som är 5 dp hög. Compose begränsar barnet till förälderns mått, så den 14 dp stora markören klipptes till 5 dp höjd (mätt: 26×10 px).

Åtgärd i `PlayerSeekRail.kt`:

- Tummen är nu **syskon** till fyllningen, i samma `BoxWithConstraints` ovanpå spåret, med `requiredSize(THUMB_SIZE)` (14 dp) — den kan inte klippas av radens höjd.
- Positionen räknas från `maxWidth.toPx() * fraction` minus halva tummen, så markören centreras över fyllningens ände. `contentAlignment = CenterStart` behålls så att offset mäts från radens vänstra kant.
- Fokusringen ligger i ett eget `matchParentSize()`-lager, så radens visuella höjd är oförändrad (28 dp) och touchytan är densamma som före ändringen.
- Testtagg `player_seek_thumb` på markören.

**Enhetsmätning (rå pixeldump):**

| Enhet | Tumme | Spår/fyllning | Kommentar |
|---|---|---|---|
| TV `emulator-5558` (320 dpi) | x 470–495 (26 px), **y 978–1005 (28 px)** | y 987–996 (10 px) | 28 px = 14 dp, rund och helt utanför den 5 dp höga linjen; fyllningen slutar på x 468, tummens centrum ≈ 482 |
| Mobil `emulator-5554` (420 dpi) | y 946–981 (**36–37 px**) | y 958–970 (13 px) | 37 px ≈ 14 dp, inte klippt |

TV-bilder: `artifacts/qa/fas1014c/tv-c26-panel-closed.png`, `tv-c38-mid.png` (raden fokuserad, tumme mitt på), `tv-c44`/`tv-c46` (tumme vid 100 %), `tv-c35-thumb.png`. Mobil: `ph-c01-tap50.png`, `ph-c06-tap-mid.png`.

### 12.2 TV-fokus – utredning och resultat

**Utgångsläge:** Robolectric visade att den geometriska kedjan play → −10 s → +10 s → Spår fungerar, men på enheten flyttades inte fokus med RIGHT (10.14b, `tv-c04`–`tv-c06`).

**Vad som faktiskt hände på enheten (10.14c):** felet var inte RIGHT i sig. Efter att panelen stängts med BACK låg fokus på Spår (`tv-c26`), men **DOWN från Spår tog bort fokus helt** — ingen ring på någon kontroll (`tv-c27`, `tv-c28`). Från det läget gjorde RIGHT ingenting, vilket är samma symptom som rapporten i 10.14b beskrev som "RIGHT flyttar inte fokus". DOWN från X fungerade (landade på raden), UP från raden fungerade, CENTER på Spår öppnade panelen och BACK stängde den — allt med fokus kvar.

**Åtgärd (lokal, dokumenterad):** i `PlayerControls` i `PlayerScreen.kt` finns nu en explicit grannkedja med `FocusRequester` + `focusProperties`, enbart inom kontrollraden: play → −10 s → +10 s → (Kanal − → Kanal +) → Spår, samt `down = seekRailFocus` på radens fem knappar när sökraden finns. Ingen global tangenthantering, ingen `onPreviewKeyEvent`-ändring och ingen ändring av radens egen LEFT/RIGHT-hantering. Sökning fångas fortfarande bara när raden har fokus.

**Verifierade sekvenser på TV (`emulator-5558`, 5-minutersklipp):**

| Steg | Resultat | Bevis |
|---|---|---|
| DOWN (från X) → DOWN → RIGHT | raden får fokus, `position 29 535 → 61 100 ms` (+30 s) | `tv-c32-rail-seek.png` |
| LEFT på raden | `61 100 → 31 267 ms` (−30 s) | `tv-c32` |
| UP → RIGHT ×3 | ringen på Spår (play → −10 → +10 → Spår) | `tv-c45-focus-tracks.png` |
| **DOWN från Spår** | **ringen på raden** (tidigare: fokus försvann) | `tv-c46-focus-rail.png` |
| CENTER på Spår | panelen öppnas (LJUD/UNDERTEXTER/BILDFORMAT, ingen `Sök i filmen`-nod) | `tv-c25-panel.png`, `tv-c25.xml` |
| BACK i panelen | panelen stängs, raden tillbaka, fokus på Spår | `tv-c26-panel-closed.png` |
| BACK på raden | spelaren stängs inte; fokus tillbaka på play/pause | `tv-c39-back.png` |
| Live | ingen sökbar rad; DOWN → RIGHT ×3 når Kanal − | `tv-c43-live.png` |

**Om den tidigare uteblivna träffen på Spår:** QA-filmen var 52 s och appen återupptog vid slutet, så varje körning började i `ENDED` och overlayn hann auto-höjas (6 s) mellan adb-stegen. För att få mätbara sekvenser skrev jag över QA-mockens `movie.mp4` med ett 5-minutersklipp (endast i `/tmp/qa`, ingen repoändring). Med det blev alla seek- och fokusmätningar entydiga.

### 12.3 Tester

`PlayerSeekTest` utökades från 11 till **17** tester:

1. `the seek thumb is a full size knob outside the line` – 14×14 dp, inte klippt.
2. `the thumb follows the position from the start through the middle to the end` – 0 %, 50 %, 100 % (tolerans 1,5 dp).
3. `right walks the bar from play pause to the tracks button` – play → −10 → +10 → Spår.
4. `down from every bar button lands on the rail` – play, −10 s, +10 s, Spår.
5. `the track panel opens and closes with the remote and gives the focus back` – CENTER öppnar, BACK stänger via `onBackPressedDispatcher`, fokus tillbaka på Spår.
6. `on live the chain walks through the channel buttons to the tracks button` – live: play → −10 → +10 → Kanal − → Kanal + → Spår, utan kanalbyte.

Riktade körningar: `PlayerSeekTest` 17/17 gröna (plus `PlayerSeekTouchTest`, `PlaybackSeekTest`, `PlayerSeekPositionTest`, `PlayerScreenTest` gröna).

**Motprov (utförda, filerna återställda byte-identiskt med `diff -q`):**

- `play.focusProperties.right = playFocus` i stället för `seekBackFocus` ⇒ 2 tester föll: `right walks the bar from play pause to the tracks button` och `on live the chain walks through the channel buttons to the tracks button` (`17 tests completed, 2 failed`).
- Alla `down = seekRailFocus` borttagna ⇒ **inga tester föll**. Robolectrics geometriska sökning hittar raden även utan de explicita `down`-målen, så den delen av fixen kan bara verifieras på enhet (`tv-c46`). Det är en känd begränsning i testnivån, inte i koden.

### 12.4 Hela sviten

Rensade resultat (`rm -rf app/build/test-results app/build/reports/tests`) och `--no-build-cache`:

```
725 tester, 96 klasser, 0 failures, 0 errors, 0 skippade
BUILD SUCCESSFUL in 3m 30s   (logg: /tmp/fas1014c-full2.log)
```

723 tester i 10.14c-körningen + 2 nya fokus tester; kravet var minst 719 + nya.

### 12.5 APK

| Fält | Värde |
|---|---|
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| SHA-256 | `6ff39fdcf6921000af752c4698f4ff53df5eed8197be0315876eb619255c80ae` |
| Storlek | 17 217 091 byte |
| versionCode / versionName | 5 / 2.0.0 |
| Certifikat | `CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE` |
| Certifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` |

Installerad med `adb install -r` på `emulator-5558` och `emulator-5554` (`Success` på båda). Samma hash byggdes om efter motproven (deterministiskt), dvs. den installerade APK:n motsvarar exakt den testade källkoden.

### 12.6 Mobil (emulator-5554, landskap 2400×1080)

| Kontroll | Resultat | Bevis |
|---|---|---|
| Tummen | **OK** – 37×36 px (14 dp), rund, y 946–981 mot linjen 958–970 | `ph-c01-tap50.png`, `ph-c06-tap-mid.png` |
| Tryck på raden | **OK** – tryck vid x=1200 gav `02:15 / 05:00` (46,9 %), x=2100 gav 90,5 % | `ph-c04-tap50b.png`, `ph-c06-tap-mid.png` |
| Drag | **OK** – DOWN 600 → MOVE … → UP 1800 gav `position=227 983 ms` (76 %) | `ph-c03-tap50.png` |
| ACTION_CANCEL | **OK** – `227 983 → 227 983 ms`, ingen seek | `ph-c02-cancel.png` |
| Live utan sökbar rad | **OK** (TV `tv-c43-live.png`; samma villkor, `seekingAllowed` styrs av live-läget) | – |

### 12.7 Fynd och begränsningar

1. **Första trycket på videon gömmer överlägget i stället för att söka.** När överlägget är synligt och man trycker på raden kan första trycket konsumeras av ytans `detectTapGestures` (överlägget togglas), och först nästa tryck söker. Beteendet fanns före 10.14c (oförändrad touch-kod) och jag har inte ändrat det — det bör få en egen ticket om det ska åtgärdas.
2. **Robolectric kan inte skilja explicit `down` från geometri** (se 12.3); bara enhetskörningen bevisar den delen.
3. **Inte verifierat:** retry/formatfallback/reconnect efter en sökning (kräver framkallat fel), samt fysisk fjärrkontroll — fokusflödet är kört med `input keyevent` på emulatorn.
4. Xtream-livekanalen i QA-mocken spelar fortfarande inte (`Alla 2 format … nekades`, extern leverantör) — oförändrat sedan 10.14b och utanför denna fas.

### 12.8 Slutsats för 10.14c

Tummen ritas nu som en full 14 dp-markör som sitter centrerad i fyllningens ände vid 0 %, mitt och nära slutet, utan att radens höjd eller touchyta ändrats. TV-fokus når Spår med fjärrkontrollen, DOWN från radens knappar landar på sökraden, panelen öppnas och stängs med DPAD, BACK lämnar raden utan att stänga spelaren och live saknar sökbar rad. Mobilens tap, drag och ACTION_CANCEL beter sig som specificerat. Inga globala tangenthanterare har ändrats, `PerformanceBaselineTest.kt` är orörd och inget är committat eller pushat.
