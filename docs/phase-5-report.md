# Fas 5 – Ljudspår, undertexter och bildformat

**Datum:** 2026-12-05
**Utgångspunkt:** commit `2914281` (oförändrad – inga commits gjorda)
**Status:** genomförd. 345/345 tester gröna, APK bygger, signaturen oförändrad.

---

## 1. Vad Media3 redan gör – undersökt innan egen logik byggdes

Verifierat med `javap` mot `media3-common-1.4.1`, `media3-ui-1.4.1` och `media3-exoplayer-1.4.1`:

| Media3-funktion | Vad den ger oss | Används |
|---|---|---|
| `Player.getCurrentTracks()` → `Tracks.Group` | Per spår: `isTrackSupported`, `isTrackSelected`, `Format.language/label/sampleMimeType/channelCount/selectionFlags` | **Ja** – hela spårlistan byggs härifrån |
| `TrackSelectionOverride(TrackGroup, int)` | Tvingar ett specifikt spår i en specifik grupp | **Ja** – ljud- och textval |
| `TrackSelectionParameters.Builder.setOverrideForType / clearOverridesOfType / setTrackTypeDisabled` | Per-typ-regler utan att röra övriga spårtyper | **Ja** |
| `AspectRatioFrameLayout` (`PlayerView.resizeMode`) | `FIT`, `FILL`, `ZOOM`, `FIXED_WIDTH`, `FIXED_HEIGHT` | **Ja** – de tre första |
| `MediaItem.SubtitleConfiguration` | Sidoladdade undertexter som blir vanliga textspår | **Ja** – externa filer |
| `DefaultMediaSourceFactory` | Slår automatiskt ihop externa undertexter med strömmen | Ja, indirekt |

Två mätbara fakta som styrde designen:

* **Media3 normaliserar språkkoder.** En ström som anger `swe` rapporteras som `sv` (fångat av ett
  test: förväntat `[swe, eng]`, faktiskt `[sv, en]`). Därför visar gränssnittet språknamn via en
  ISO 639-2 → 639-1-tabell *innan* `Locale` slår upp namnet, så även manifest som behåller
  treställig kod får ett namn.
* **`TrackSelectionOverride` matchas på `TrackGroup`-likhet.** Ett gammalt spårval kan därför inte
  träffa en ny kanals grupp. Vi rensar ändå uttryckligen (avsnitt 4), eftersom *text avstängd* är en
  flagga som annars hade överlevt kanalbytet.

## 2. Modell (motorbegrepp, inga Media3-typer i gränssnittet)

| Typ | Innehåll |
|---|---|
| `TrackKind` | `AUDIO`, `TEXT` |
| `PlaybackTrack` | `id`, `kind`, `language`, `label`, `codec`, `channelCount`, `isSelected`, `isForced`, `isExternal` |
| `VideoScale` | `FIT`, `FILL`, `ZOOM` |
| `PlaybackState.audioTracks` / `textTracks` | Listor som överlagringen renderar |
| `PlaybackState.subtitlesEnabled` | Härledd: `textTracks.any { it.isSelected }` – kan aldrig gå isär med spelaren |

`id` är stabil för den aktuella strömmen och byggs om vid varje `onTracksChanged`. Containrar som
upprepar eller utelämnar `Format.id` får unika id:n (`…-grupp-index` respektive `id#grupp-index`).

Bildformatet ligger **inte** i motorn utan i `PlaybackController` (`videoScale: StateFlow`), eftersom
det inte ändrar något om mediet: värden skickas till värden (hosten) som sätter
`PlayerView.resizeMode`. En annan motor får samma värde och mappar det till sin egen skalning.

## 3. Motorns API

```kotlin
fun selectAudioTrack(trackId: String)
fun selectTextTrack(trackId: String?)   // null = undertexter av
```

* Ett okänt id gör **ingenting** (ingen sparad preferens, ingen kö). Det är detta som gör att ett
  sent klick i panelen från föregående kanal inte byter spår i den nya.
* `selectAudioTrack` sätter `setTrackTypeDisabled(AUDIO, false)` + override för vald grupp och
  rensar gamla ljud-overrides. Textvalet rörs inte.
* `selectTextTrack(null)` sätter `setTrackTypeDisabled(TEXT, true)` och rensar text-overrides;
  `selectTextTrack(id)` slår på typen igen och lägger override på vald grupp.
* Endast `TRACK_TYPE_AUDIO` och `TRACK_TYPE_TEXT` publiceras. Videospår lämnas till motorns
  adaptiva val, och **spår som enheten saknar dekoder för visas inte** – ett val som inte kan spelas
  är sämre än inget val.

## 4. Kanalbyte: inga gamla val

`prepare()` (nytt program eller ny kanal) kör `resetTrackSelection()` innan nya mediet laddas:

1. alla ljud- och text-overrides rensas,
2. `TEXT` slås på igen (Media3:s eget standardbeteende),
3. spårlistan i state töms.

Därmed startar varje ström från exakt samma läge som före fas 5. Ett format-fallback eller en
återanslutning rör däremot **inte** inställningarna: där är det samma innehåll, och tittarens val ska
tåla en tillfällig störning (test: `a format fallback keeps the viewer's choice`).

## 5. Externa undertexter

`PlaybackRequest` har fått ett valfritt fält `externalSubtitles: List<SubtitleSource>` (url, språk,
etikett, MIME, default). Motorn gör om dem till `MediaItem.SubtitleConfiguration` med id
`external-sub-<n>`, gissar MIME ur filändelsen när leverantören inte anger någon (`srt` → SubRip,
`vtt` → WebVTT, `ass/ssa` → SSA, `ttml/dfxp` → TTML) och markerar spåren som `isExternal` via just
de id:na. De dyker då upp i samma undertextlista som inbäddade spår och kan stängas av på samma sätt.

**Ingen leverantörskälla fyller fältet i dag** – Xtream-API:t och M3U har inget standardfält för
externa undertextfiler. Förmågan finns i spelaren, men appen skickar tom lista tills en källa har
filer att erbjuda. Det står också i koden, så ingen tror att funktionen används.

## 6. Gränssnitt

`PlayerMenus.kt` – en panel som öppnas med den nya knappen **Spår** i kontrollraden
(`btn_player_tracks`) och ligger ovanför kontrollerna, inte i stället för dem:

```
LJUD
  ✓ svenska · AAC · Stereo
    engelska · Dolby Digital · 5.1
UNDERTEXTER
  ✓ svenska · SubRip
    Av
BILDFORMAT
  [✓ Anpassa] [Fyll] [Beskär]
```

* Byggd på befintliga `TvButton`, som hanterar både touch och D-pad – samma panel på telefon och TV,
  ingen andra layout.
* Den valda raden har dels vit pill, dels en bock, så valet syns på håll.
* Fokus: panelen tar fokus på sin stäng-knapp när den öppnas och lämnar tillbaka till **Spår** när
  den stängs. Första kompositionen rör inte fokus (stäng-knappen behåller det som förut).
* Panelen håller överlagringen vid liv (ingen automatisk uttoning medan den är öppen), ett klick på
  videon stänger den inte, och **Tillbaka stänger panelen först** – spelaren stängs av nästa tryck.
* Ett kanalbyte stänger panelen, eftersom spårlistan då är en annan.

## 7. Ändrade och nya filer

| Fil | Ändring |
|---|---|
| `playback/PlaybackTracks.kt` | **Ny.** `TrackKind`, `PlaybackTrack`, `VideoScale`. |
| `playback/PlaybackState.kt` | `audioTracks`, `textTracks`, härledd `subtitlesEnabled`. |
| `playback/PlaybackEngine.kt` | `selectAudioTrack`, `selectTextTrack`. |
| `playback/PlaybackController.kt` | `videoScale` + `setVideoScale`, delegering av spårval. |
| `playback/internal/ExoPlaybackEngine.kt` | `onTracksChanged`/`publishTracks`, val av spår, nollställning vid ny ström, externa undertexter, MIME-gissning. |
| `data/playback/PlaybackRequest.kt` | `SubtitleSource` + valfritt `externalSubtitles` (övriga datalager orörda). |
| `ui/player/PlayerMenus.kt` | **Ny.** Panelen, spårtext, språknamn, codec-/kanalnamn. |
| `ui/player/PlayerScreen.kt` | Spår-knapp, panel, fokus, Tillbaka-ordning, panel spärrar uttoning. |
| `ui/player/Media3PlayerScreen.kt` | `videoScale` → `PlayerView.resizeMode`, ytan `internal` för test. |
| `res/values/strings.xml`, `res/values-sv/strings.xml` | 15 nya strängar på båda språken. |
| Test | `TrackSelectionTest` (13), `PlayerTrackPanelTest` (8), `PlayerVideoScaleTest` (1), `PlayerScreenTest` (+3), `FakePlaybackPlayer` (spårparametrar, undertextkonfigurationer, video-output). |

Inga nya beroenden. Xtream-, M3U-, EPG- och lagringslagren är orörda. Ljudfokus, livscykel,
återanslutning och generationsskyddet är orörda – deras tester är fortfarande gröna.

## 8. Testresultat

```
45 testklasser, 345 tester, 0 failures, 0 errors, 0 skipped
BUILD SUCCESSFUL in 1m 23s
```

320 befintliga + 25 nya. Krav för krav:

| Krav i uppdraget | Test |
|---|---|
| Välja annat ljudspår | `choosing another audio track overrides the default one`, `choosing an audio track reports its id` |
| Språk och information om ljudspår | `content with several audio tracks lists all of them`, `every audio track is listed with its details` |
| Stänga av och slå på undertexter | `subtitles can be turned off and on again`, `subtitles can be switched off and on again` |
| Undertextspår med språk/info | `forced subtitles are labelled as forced`, `forced and external subtitles are marked` |
| Inbyggda + externa undertexter | `external subtitle files are side-loaded with the stream`, `a stream without external subtitles loads a plain media item` |
| Alla bildformatslägen | `each picture format resizes the view without reloading the stream` (Fit, Fyll, Beskär mot riktig `PlayerView`), `every picture format is offered and reported` |
| Fungerar på telefon och TV | `the same panel is usable by touch on a phone` (411 dp), `the tracks button opens the panel and closes it again` (1280×720) |
| Innehåll med flera ljudspår | `content with several audio tracks lists all of them` |
| Innehåll utan undertexter | `content without subtitles has nothing to enable`, `content without subtitles says so instead of offering a choice` |
| Spår som ändras vid kanalbyte | `a channel change replaces the track list` |
| Gamla spårval påverkar inte ny kanal | `a track choice is not carried into the next stream` |
| Spårval startar inte om uppspelningen | `selecting a track never reloads or seeks the stream`, `each picture format resizes the view without reloading the stream` |

Extra skydd som inte efterfrågades men som följer av kraven: `an unsupported track is never offered`,
`a format fallback keeps the viewer's choice`, `track ids stay unique when the container repeats them`,
`back closes the panel before it closes playback`, `the panel stays open while playback controls would
have faded`.

De nio befintliga testtaggarna finns kvar, en förekomst var:
`player_surface`, `btn_close_player`, `btn_play_pause`, `btn_seek_back`, `btn_seek_forward`,
`btn_channel_prev`, `btn_channel_next`, `btn_retry_playback`, `btn_playback_back`.
Nya taggar: `btn_player_tracks`, `player_settings_panel`, `btn_close_player_settings`,
`track_audio_<n>`, `track_text_off`, `track_text_<n>`, `player_no_text_tracks`, `scale_fit`,
`scale_fill`, `scale_zoom`.

## 9. APK och signatur

| Mått | Fas 3 | Fas 4 | Fas 5 |
|---|---:|---:|---:|
| APK-fil | 15 701 111 B | 16 051 946 B | **15 677 274 B** |
| Dex-innehåll (okomprimerat) | 36 324 928 B | 36 334 692 B | **36 404 564 B** (+69 872) |
| Dex-filer / filer i APK | 18 / 433 | 18 / 433 | 18 / 433 |

APK-filen är 374 672 byte *mindre* än fas 4 trots att dex-innehållet vuxit. Samma 433 filer och 18
dex-filer finns kvar; skillnaden sitter i hur dex-posterna komprimeras vid paketeringen, inte i
innehåll. Den här byggden ligger i linje med fas 3 (15,70 MB vid 36,32 MB dex), medan fas 4:s
16,05 MB var den avvikande mätningen. **Dex-innehållet är det ärliga måttet** och det ökar som väntat.

Signaturen är oförändrad:

```
Signer #1 certificate DN: CN=NorthStream TV Debug, OU=Debug, O=NorthStream, L=Stockholm, C=SE
Signer #1 certificate SHA-256 digest: 457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944
```

Signeringskonfigurationen är orörd: `git diff --stat` mot `app/build.gradle.kts`, `gradle.properties`
och `keystore/` är tom, och `keystore/northstream-debug.jks` är inte modifierad.

## 10. Vad som är testat och vad som kräver enhet

**Testat (automatiskt, fejkad spelare/riktig `PlayerView`):**

* att spårlistan byggs rätt ur Media3:s `Tracks` – språk, codec, kanalantal, vald/tvingad/extern,
  att ospelbara spår filtreras bort och att dubbletter av `Format.id` blir unika,
* att ett ljudval blir rätt `TrackSelectionOverride` i rätt grupp och att ljudtypen förblir påslagen,
* att undertexter kan stängas av (hela texttypen avstängd, inga överblivna overrides) och slås på igen,
* att ett okänt id inte gör något, att kanalbyte rensar både spårlista och spårval samt slår på
  undertexter igen, och att format-fallback behåller valet,
* att externa undertextfiler hamnar som `SubtitleConfiguration` med rätt språk, MIME och id, och
  märks som externa,
* att inget spårval laddar om, söker eller spelar upp strömmen igen,
* att alla tre bildformatslägen når den riktiga `PlayerView.resizeMode` och att inget laddas om,
* att panelen listar spår, rapporterar val, visar "Av", säger till när undertexter saknas, och att
  Tillbaka stänger panelen före spelaren.

**Kräver fysisk enhet (inte verifierat):**

* att ljudet faktiskt byter språk på en riktig ström med två ljudspår – den fejkade spelaren byter
  `TrackSelectionParameters` men avkodar inget,
* att Media3:s eget standardval av ljudspår stämmer med leverantörens avsikt (förvalt språk, `default`
  -flaggor) för just deras HLS/DASH-paketering,
* hur undertexter ser ut och går att läsa (storlek, placering, teckenuppsättning, tvingade undertexter)
  – `PlayerView` ritar inga cues i Robolectric,
* att Fit/Fyll/Beskär ser rätt ut på en riktig panel, särskilt beskärning på 4:3-material,
* att en HLS-ström med två ljudrenderingar verkligen exponerar två grupper *efter* att manifestet
  parsats (det görs av `HlsMediaSource`, inte av den fejkade spelaren),
* externa undertexter över HTTP mot en riktig server (omdirigeringar, CORS, teckenkodning),
* D-pad-fokus i praktiken på en TV-box, inklusive att panelen går att nå med fjärrkontrollens piltangenter
  och att kanaltangenterna inte krockar med panelen,
* att ljudfokus, livscykel, återanslutning och generationsskydd beter sig som förut *på enhet* –
  regressionssviten är grön, men det är fortfarande en JVM.

## 11. Medvetna avvägningar och begränsningar

* **Tre bildformat, inte fyra.** `FILL` *är* Media3:s sträck-ut-läge (bilden töjs till skärmkanterna
  utan hänsyn till bildförhållandet); ett separat "Sträck ut" hade blivit samma sak två gånger.
  `FIXED_WIDTH`/`FIXED_HEIGHT` utelämnas: de är layoutlägen för inbäddad video, inte val en tittare
  känner igen.
* **Spårval sparas inte mellan appstarter.** Uppdraget krävde att valet fungerar under uppspelning
  och inte följer med till nästa kanal; en bestående preferens hör hemma i inställningarna (fas 6/7),
  och att införa den nu hade krävt ändringar i lagringslagret.
* **Bildformatet sparas inte heller** mellan starter, men det behålls över kanalbyten eftersom
  kontrollern lever vidare i samma spelarskärm.
* **Externa undertexter är en förmåga utan källa.** Ingen av appens källor kan leverera filerna i dag;
  fältet är tomt i praktiken. Det är dokumenterat i koden och i avsnitt 5.
* **Språknamn.** Media3 normaliserar till ISO 639-1; tabellen i `PlayerMenus.kt` täcker de vanliga
  treställiga koderna för manifest som inte normaliseras. Okända koder visas versalt (t.ex. `SRP`).
* **`isExternal` bygger på de id:n motorn själv sätter** på `SubtitleConfiguration`, inte på att gissa
  ur Media3:s genererade formatnamn.
