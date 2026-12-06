# Fas 9.7d – explicit fokuskedja på SourcesScreen

Lösning A från fas 9.7c är implementerad. UP fungerar nu på startskärmen i båda layouterna, och
DOWN följer samma ordning. Inga commits eller pushar har gjorts.

## Ändrade filer

| Fil | Ändring |
| --- | --- |
| `app/src/main/java/com/northstream/tv/ui/sources/SourcesScreen.kt` | Fokuskedjan: `demoFocus`, en `FocusRequester` per profilrad (kort + `Ta bort`), `focusProperties` på de tre åtgärderna, på korten och på `Ta bort`, plus en synlighetsgrind för den lata listan. |
| `app/src/test/java/com/northstream/tv/ui/SourcesDpadFocusChainTest.kt` | **Ny.** 10 riktade DPAD-tester som trycker riktning och kontrollerar vilken kontroll som har fokus, med OK-bekräftelse där det är billigt. |
| `app/src/test/java/com/northstream/tv/ui/SourcesOneColumnInteractionTest.kt` | En testväg uppdaterad: `M3U` ↓ går nu till demon (enligt den nya kedjan) och därifrån vidare till profilkortet. |

Inget annat har rörts: `SourcesLayout.kt`, `ProfileList`-strukturen, `FocusableTile`, `TvButton`,
skrollarkitekturen från 9.5, andra skärmar och generella fokuskomponenter är oförändrade. Ingen
`onPreviewKeyEvent` har lagts till någonstans.

## Hur kedjan fungerar

| Från | Riktning | Till |
| --- | --- | --- |
| `Lägg till Xtream Codes` | down | `Lägg till M3U/M3U8` |
| `Lägg till M3U/M3U8` | up / down | Xtream / `Öppna demokanaler` |
| `Öppna demokanaler` | up | `Lägg till M3U/M3U8` |
| `Öppna demokanaler` | down | första profilkortet, annars Compose standard (`FocusRequester.Default`) |
| profilkort 1 | up | `Öppna demokanaler` |
| profilkort *n* (n > 1) | up | profilkort *n-1* |
| `Ta bort` | up | sitt eget profilkort |

Vänster/höger lämnas naturliga, så `kort → höger → Ta bort` fungerar som förut.

**Tom lista:** `rowFocus` är tom, alltså finns ingen `FocusRequester` att peka på. `demo.down` får
`FocusRequester.Default`, ingen nod saknas och tangenten gör ingenting – fokus stannar på demon.

**En profil:** `demo.down` → kortet, kortet `up` → demon, `Ta bort` `up` → kortet.

**Flera profiler:** varje rad får `up` → raden ovanför, rad 1 `up` → demon.

**När en profil tas bort:** raderna och deras requesters byggs om för den nya listan
(`remember(sources)`), så den borttagna raden refereras inte längre av någon levande nod. Compose
flyttar fokus enligt sitt eget beteende; testerna kräver att exakt en levande, synlig kontroll har
fokus efter borttagningen.

**Skyddsgrind för den lata listan (tvåkolumnsläget):** en `LazyColumn` komponerar bara de rader som
är på skärmen, och en `FocusRequester` som aldrig varit attachad kastar när den används som mål.
Därför sätts `up` bara när raden ovanför verkligen finns i trädet
(`LazyListState.layoutInfo.visibleItemsInfo`, läst via `derivedStateOf`). `demo.down` pekar på första
kortet bara när rad 0 är komponerad. I enkolumnsläget ligger alla rader i en vanlig `Column`, så där
är kedjan alltid komplett.

## Resultat per DPAD-rörelse

Enhet: APK `9dac5178…` installerad på `emulator-5554` och `emulator-5558`, fönster via
`wm size`/`wm density`, UP = keycode 19.

**Telefon 274×400 dp (720×1050 px @ 420 dpi), enkolumn:**

| Tryck | Fokus före | Fokus efter |
| --- | --- | --- |
| UP | `Lägg till M3U/M3U8` 31,549–499,682 | `Lägg till Xtream Codes` 30,407–540,540 ✔ |
| UP → OK | – | Xtream-formuläret öppnas (SERVERADRESS, Avbryt, Spara) ✔ |
| DOWN | Xtream | `Lägg till M3U/M3U8` ✔ |
| DOWN | M3U | `Öppna demokanaler` 31,691–496,824 ✔ |
| UP | demo | `Lägg till M3U/M3U8` ✔ |
| DOWN ×2 | M3U | profilkort 1 `M3U-spellista` 35,762–431,987 ✔ |
| DOWN ×3 → UP | profilkort 2 (y 762) | profilkort 1 (y 520) ✔ |
| RIGHT | profilkort | `Ta bort` 439,811–684,944 ✔ |
| UP | `Ta bort` | profilkortet 35,760–431,987 ✔ |

**TV 960×540 dp (1920×1080 px @ 320 dpi), tvåkolumn:**

| Tryck | Fokus före | Fokus efter |
| --- | --- | --- |
| UP | M3U 488,312–850,412 | `Lägg till Xtream Codes` 87,312–482,412 ✔ |
| DOWN | Xtream | M3U ✔ |
| DOWN | M3U | `Öppna demokanaler` 87,420–451,520 ✔ |
| UP | demo | M3U ✔ |
| DOWN | demo | profilkortet i högerkolumnen 1046,209–1638,384 ✔ (gick inte alls före 9.7d) |
| OK på kortet → OK på demon → BACK | – | profilen respektive demoskärmen öppnas, BACK återvänder till startskärmen med M3U fokuserad ✔ |

Skrollningen är oförändrad: ordmärket försvinner när man går ner till profilerna och sidan skrollar
tillbaka när fokus går upp igen, precis som i fas 9.7.

## Tester

- Två fullständiga körningar: **84 klasser / 602 tester, 0 fel, 0 skippade**, båda gångerna.
  Körning 1 med build-cache (3m11s), körning 2 utan (`--no-build-cache`, resultatmappen raderad
  före, 2m54s, `> Task :app:testDebugUnitTest` exekverades).
- Nya `SourcesDpadFocusChainTest`: 10 tester, 274×400 dp och 960×540 dp, alla gröna. De trycker
  riktning och kontrollerar `assertIsFocused()` på nästa kontroll; för Xtream, demon och profil-
  kortet trycks dessutom OK för att bevisa att det är rätt kontroll som reagerar.
- **Negativkontroll:** med `focusProperties`-blocken borttagna faller 6 av de 10 nya testerna (alla
  UP-vägar), medan tom-lista- och borttagningsfallen fortsatt håller. Testerna mäter alltså felet
  och inte bara klickbarhet. Filen återställdes till identiskt innehåll (SHA-256 verifierat).
- Uppdaterat test: `SourcesOneColumnInteractionTest."dpad walks from the actions down to the profile card"`
  går nu M3U → demo → kort, eftersom DOWN från M3U enligt kravet ska landa på demon. Övriga
  befintliga tester (bl.a. `SourcesResponsiveLayoutTest`, `SourcesWelcomeScrollTest`,
  `SourcesLayoutTest`) är oförändrade och gröna.

## APK

| | |
| --- | --- |
| Fil | `app/build/outputs/apk/debug/app-debug.apk` |
| Storlek | 17 064 834 byte (samma storlek som 9.7-APK:n, annat innehåll) |
| SHA-256 | `9dac5178ef50f2186d7b0ab6fbc9998fa4852c62039a7e803ac2b1425efdb5e7` |
| versionCode / versionName | 5 / 2.0.0 |
| Signeringscertifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |

Installerad på båda emulatorerna (`install -r -d`), versionCode 5 / versionName 2.0.0 bekräftat via
`dumpsys package`.

## Git

- HEAD: `2914281 Hide the phone player overlay until the viewer taps` (oförändrad).
- Inget staging-innehåll (`git diff --cached` tomt), inga commits, inga pushar.
- Fasens ändringar ligger ocommittade ovanpå det redan ocommittade arbetet från tidigare faser;
  bara de tre filerna ovan har ändrats i denna fas.

## Kvarstående begränsning

I tvåkolumnsläget kopplas UP mellan två profilkort bara när kortet ovanför är komponerat. Det är
avsiktligt: en `FocusRequester` som aldrig varit attachad kastar, och en `LazyColumn` komponerar inte
rader utanför skärmen. Första och sista raden samt `Ta bort` → kort är alltid kopplade. På enheten är
rad-till-rad-UP verifierad i enkolumnsläget (274×400 dp); i tvåkolumnsläget är den verifierad i
Robolectric (960×540 dp) med två profiler, men TV-emulatorn har bara en profil så den vägen är inte
körd på enheten.
