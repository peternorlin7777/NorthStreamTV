# Fas 3 – Snabbare kanalbyten och buffertprofiler

**Datum:** 2026-12-04
**Utgångspunkt:** commit `2914281` (oförändrad – inga commits gjorda)
**Status:** genomförd, 309/309 tester gröna, APK bygger, signaturen oförändrad.

---

## 1. Utgångsläget, dokumenterat före ändring

Fas 1 flyttade kanalbytet till motorn men ändrade inte dess strategi. Läget före den här fasen,
läst ur koden och verifierat med tester:

| Egenskap | Före |
|---|---|
| Spelarinstans per kanalbyte | Samma `ExoPlayer` – `remember { ExoPlaybackEngine(...) }` lever vidare |
| Kommandon per kanalbyte | `setMediaItem` → `prepare` → `play`, alltså 3. Ingen `stop()` emellan. |
| Buffertstyrning | Ingen `LoadControl` sattes → Media3 1.4.1:s `DefaultLoadControl`-defaultvärden: **50 000 / 50 000 / 2 500 / 5 000** ms |
| Återupptagning | Separat `seekTo` **efter** att spelaren nått READY |
| Skydd mot gamla strömmar | Inget: en callback från föregående kanal kunde i teorin påverka den nya |

**Vad som faktiskt kan mätas utan enhet:** kommandosekvensen, antalet spelarinstanser och
buffertkonfigurationen. Verklig tid till första bildruta kan **inte** mätas här – den beror på
manifest-hämtning, segmentstorlek, avkodarinitiering och nätverk.

**Ett viktigt API-fynd:** `ExoPlayer` i Media3 **1.4.1 har ingen `setLoadControl`** (verifierat med
`javap` mot `media3-exoplayer-1.4.1.aar`). En `LoadControl` sätts bara när spelaren byggs. Att byta
buffertprofil genom att bygga en ny spelare hade kostat yta, ljudfokus och position – alltså precis
det som inte får hända.

## 2. Nya och ändrade filer

| Fil | Ändring |
|---|---|
| `playback/PlaybackProfile.kt` | **Ny.** Två profiler med dokumenterade värden, samt `PlaybackRequest.playbackProfile()`. |
| `playback/internal/ProfileLoadControl.kt` | **Ny.** `LoadControl` som delegerar till en `DefaultLoadControl` per profil och kan byta mitt i uppspelningen. |
| `playback/internal/ExoPlaybackEngine.kt` | Profilval per ström, `mediaId` per laddning, generationsvakt i lyssnaren, konstruktorparameter för load-controlen. |
| `ui/player/Media3PlayerScreen.kt` | Fabriken är nu valfri (`null` i produktion) så att motorns egen spelare – med profilerna – används. |
| `app/src/test/.../FakePlaybackPlayer.kt` | Ekar mediaspelen den får, registrerar `setMediaItem`-anrop, URL:er och seeks. |
| `app/src/test/.../ChannelSwitchTest.kt` | **Ny.** 5 tester på motornivå. |
| `app/src/test/.../PlaybackProfileTest.kt` | **Ny.** 4 tester på profilval och load-control. |

Data-, Xtream-, M3U-, EPG- och lagringslagren är **orörda** (bekräftat med `git status`).

## 3. Buffertprofiler och motivering

| Profil | minBufferMs | maxBufferMs | bufferForPlaybackMs | afterRebufferMs |
|---|---:|---:|---:|---:|
| `ZAP` (live) | 6 000 | 20 000 | 800 | 1 500 |
| `STABLE` (VOD) | 50 000 | 50 000 | 2 500 | 5 000 |

**ZAP – livekanaler.** Varje värde har ett skäl, inget är fritt valt:

* `bufferForPlaybackMs = 800` ligger under den kortaste realistiska HLS-segmentlängden (2 s). Tröskeln
  slutar alltså kräva ett *andra* segment innan bilden släpps – det är den enda mekanismen i ExoPlayer
  som direkt fördröjer första bildrutan efter ett kanalbyte.
* `bufferForPlaybackAfterRebufferMs = 1 500` återupptar efter ungefär ett halvt segment. Över 1 s för
  att undvika start/stopp-fladder, långt under defaultens 5 s som annars ger en tydlig svart paus.
* `minBufferMs = 6 000` är två typiska 3-sekunderssegment: nog för att klara ett tappat segment, men
  litet nog att spelaren slutar ladda tidigt och kan svara på nästa zapp.
* `maxBufferMs = 20 000` eftersom 50 s buffert på en livekanal bara flyttar uppspelningen längre från
  livekanten – det enda live-TV inte har råd med.

**STABLE – film och avsnitt.** 50 000 / 50 000 / 2 500 / 5 000 är Media3:s egna defaultvärden, valda
av Googles Media3-team för streaming. De ändras inte, eftersom inget i den här miljön kan mäta om ett
annat värde vore bättre. Att göra det utan mätning vore precis den godtyckliga ändring uppdraget
förbjuder.

**Varför bara två profiler:** de två motsvarar de två faktiska användningsfallen (zappa live, titta
färdigt). En tredje, "live på dåligt nätverk", hade krävt mätdata för att välja värden – den finns inte.

## 4. Byte av profil utan ny spelare

`ProfileLoadControl` äger **en** `DefaultAllocator` (buffertminnet) och skickar varje anrop vidare
till en `DefaultLoadControl` byggd för aktiv profil. Profilbytet är en fältilldelning:

```
loadControl.profile = request.playbackProfile()   // i prepare(), på den körande spelaren
```

`DefaultLoadControl` fattar sina beslut utifrån de parametrar den får vid varje anrop, så ett byte
mitt i uppspelningen påverkar nästa laddningsbeslut och inget annat. Allokatorn delas, så
buffertminnet är detsamma före och efter bytet – det bevakas av
`a profile change keeps the same allocator`.

## 5. Skydd mot gamla strömmar

Varje laddad ström får ett unikt `MediaItem.mediaId` (`stream-<n>`). Lyssnaren jämför
`player.currentMediaItem?.mediaId` med den senaste laddningen innan den får göra något:

* `onPlayerError` från en övergiven kanal kan därför inte starta en format-fallback på den nya.
* En sen `STATE_READY` kan inte applicera den gamla kanalens återupptagningsposition.

Det är ett skyddsnät för kapplöpningar som en enhet kan producera men Robolectric inte. Det testas
därför indirekt: `the previous stream's position is never applied to the next one` visar att den gamla
positionen tillämpas högst en gång (för den gamla strömmen), aldrig på ersättaren.

## 6. Vad som inte ändrades, och varför

* **Ingen `stop()` före `setMediaItem`.** Det skulle riva ytan och fördröja nästa bild. Den befintliga
  kedjan (3 kommandon) är redan minimal.
* **Ingen `LiveConfiguration`-offset.** Att flytta startpunkten närmare livekanten kan ge färre
  sekunder bakom live men ökar risken för ombuffring – och kan inte mätas här.
* **Ingen ändring av VOD-bufferten.** Se avsnitt 3.
* **Ingen ändring av `targetBufferBytes`.** Skulle kräva mätning av minnesanvändning på enhet.
* **Ingen ändring i datalagren.** Inget behov uppstod.

## 7. Testresultat

```
39 → 41 testklasser, 309 tester, 0 failures, 0 errors, 0 skipped
BUILD SUCCESSFUL in 1m 48s
```

288 befintliga + 12 från fas 2 + 9 nya i fas 3.

| Nytt test | Vad det låser fast |
|---|---|
| `a channel change replaces the item on the same player` | En spelare, 2 `setMediaItem`, rätt URL:er i ordning |
| `rapid channel changes end on the last channel` | 6 snabba zappar: 1 spelare, 6 laddningar, sista kanalen vinner, inget fel |
| `the buffer profile follows the stream on the same player` | Live → `ZAP`, film → `STABLE`, fortfarande 1 spelare |
| `the previous stream's position is never applied to the next one` | Gammal position tillämpas högst en gång |
| `a released engine ignores everything that arrives afterwards` | Efter `release()` laddas inget mer |
| `live streams are zapped with the fast profile` / `movies keep the stable profile` | Profilvalet |
| `a profile change keeps the same allocator` | Inget nytt buffertminne vid profilbyte |
| `the zap profile starts before the stable one does` | Zap kräver mindre buffert och värdena är konsistenta |

De nio testtaggarna är oförändrade (`player_surface`, `btn_close_player`, `btn_play_pause`,
`btn_seek_back`, `btn_seek_forward`, `btn_channel_prev`, `btn_channel_next`, `btn_retry_playback`,
`btn_playback_back`).

## 8. APK och signatur

| Mått | Fas 2 | Fas 3 |
|---|---:|---:|
| APK-fil | 16 050 605 byte | **15 701 111 byte** |
| Dex-innehåll (okomprimerat) | 36 319 656 byte | 36 324 928 byte (+5 272) |
| Dex-filer / filer i APK | 18 / 433 | 18 / 433 |

Koden växte 5 KB okomprimerat medan den färdiga filen blev 349 KB mindre – samma
komprimeringsfenomen som i fas 1 och 2, inte en borttagen funktion (filantalet är oförändrat 433).

Signaturen är oförändrad:

```
DN:       CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE
SHA-256:  457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944
```

Signeringskonfigurationen är inte rörd.

## 9. Begränsningar

**Teoretiskt motiverat, inte uppmätt:**

1. Att `bufferForPlaybackMs = 800` ger snabbare första bild på riktiga HLS-strömmar. Mekanismen är
   säkerställd i Media3:s kod, men tidsvinsten är inte mätt.
2. Att `minBufferMs = 6 000` ger färre avbrott på livekanaler. Inget nätverk har testats.
3. Att `maxBufferMs = 20 000` håller uppspelningen närmare livekanten.
4. Att `bufferForPlaybackAfterRebufferMs = 1 500` känns bättre än 5 000 efter ett hack.

**Inte verifierat alls:** verklig kanalbytestid, tid till första bildruta, antal ombuffringar,
avkodarstart, minnesanvändning – allt kräver en fysisk enhet. Ingen upplevd förbättring påstås.

**Testgräns:** testerna kör mot en fejkad spelare, så de bevisar kommandosekvens, profilval och
vaktlogik – inte hur `DefaultLoadControl` beter sig med riktiga segment.

**Ett fel jag införde och rättade under arbetet:** `Media3PlayerScreen` skickade tidigare sin egen
spelarfabrik vidare, vilket hade kringgått profilerna även i produktion. Fabriken är nu valfri och
endast tester skickar en egen. Det upptäcktes av kompilatorn, inte av ett test – och det är därför
`the buffer profile follows the stream` testar motorn och inte skärmen.
