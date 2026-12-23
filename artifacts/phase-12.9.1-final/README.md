# Fas 12.9.1 – komplettering: underlag

Testat på emulatorer med ett lokalt debugbygge av arbetskopian (`versionCode 10`, `versionName 2.2.3`,
samma delade signeringsnyckel som 2.2.3). Ingen version höjd, ingen APK publicerad, ingen commit/push.
Testdata kom från en lokal Xtream-mock (`http://10.0.2.2:8089`) med 6 livekanaler, 12 filmer,
6 serier med 2 säsonger × 4 avsnitt och ett XMLTV-guidefönster på ±3 h.

## Byggen

| Bygge | Innehåll | Skärmbilder |
| --- | --- | --- |
| **B (slutligt)** | `StateCard`-omskrivning, villkorliga `maxLines`, guidefokus-fix | alla filer utom de fyra nedan som är märkta "före fokusfix" |
| A (före fokusfix) | samma som B utom `GuidePane`-fokuslänken | `tv-guide-fel-2.0x-fore-fokusfix.png`, `tv-guide-fel-2.0x-scrollad-fore-fokusfix.png`, `tv-rail-2.0x.png`, `tv-live-kanalrader-2.0x.png` |

De fyra filerna från bygge A togs innan fokuslänken lades till. Skillnaden mellan A och B är enbart
fokuskopplingen i `GuidePane` (ingen layout, ingen höjd, inget scrollområde), men de är märkta så att
ingen blandar byggen av misstag. A-bilderna är **behållna oförändrade**; de ersätts inte av den nya
serien.

Allt i den nya 1,5×-serien (`tv-xtream-dialog-1.5x-*`, `tv-xtream-1.5x-*`) och
`tv-guide-fel-2.0x-slutbygge-sista-raden-fokus.png` är taget på **bygge B, efter fokusfixen**, i samma
installation (`adb install -r -d` av `app/build/outputs/apk/debug/app-debug.apk`,
`lastUpdateTime=2026-12-08 18:10:40`).

## Emulatorer

| Enhet | AVD | Upplösning | Densitet | API |
| --- | --- | --- | --- | --- |
| `emulator-5556` | `tv` | 1920×1080 | 320 dpi | 31 |
| `emulator-5554` | `phone` | 1080×2340 | 440 dpi | 31 |

Textskalan sattes med `settings put system font_scale` (1.0 / 1.5 / 2.0). Ingen fysisk enhet användes.

## Skärmbilder

| Fil | Enhet | Skala | Visar |
| --- | --- | --- | --- |
| `tv-guide-fel-1.0x.png` | tv | 1,0× | Guidefelet vid normal text: hela kortet, "Try again" synlig |
| `tv-guide-fel-1.5x.png` | tv | 1,5× | Samma läge vid 1,5× |
| `tv-guide-fel-2.0x-dpad-fokus.png` | tv | 2,0× | Felet vid 2× **med DPAD-fokus (vit ring) på "Try again"** |
| `tv-guide-fel-2.0x-efter-dpad-aktivering.png` | tv | 2,0× | Efter DPAD-enter: hämtningen kördes om |
| `tv-guide-fel-2.0x-slutbygge-sista-raden-fokus.png` | tv | 2,0× | **Slutbygget, efter fokusfixen:** förklaringen scrollad till sista raden ("programs."), "Try again" kvar i kortet med synlig fokusring (DPAD-fokus) |
| `tv-guide-fel-2.0x-fore-fokusfix.png` | tv | 2,0× | Utgångsläget vid 2× (bygge A) |
| `tv-guide-fel-2.0x-scrollad-fore-fokusfix.png` | tv | 2,0× | Texten delvis scrollad (bygge A) |
| `tv-guide-grid-2.0x.png` | tv | 2,0× | Guide-grid med riktiga program, kanalkolumn, tidsräl |
| `tv-live-kanalrader-2.0x.png` | tv | 2,0× | Live TV med kanalrader vid 2× (bygge A) |
| `tv-rail-2.0x.png` | tv | 2,0× | TV-rälsen med etiketter vid 2× (bygge A) |
| `tv-radera-profil-2.0x.png` | tv | 2,0× | Profilraderingens dialog vid 2× |
| `tv-radera-profil-2.0x-fokus.png` | tv | 2,0× | Samma dialog med fokus på "Delete" |
| `tv-radera-profil-1.5x.png` | tv | 1,5× | Profilraderingens dialog vid 1,5× |
| `tv-radera-profil-1.5x-fokus.png` | tv | 1,5× | Samma dialog med fokus på "Cancel" |
| `tv-xtream-dialog-2.0x.png` | tv | 2,0× | Xtream-dialogen vid 2×, **med IME** (dokumenterar 12.9.2-problemet) |
| `tv-xtream-dialog-2.0x-utan-ime.png` | tv | 2,0× | Samma dialog utan tangentbord |
| `tv-xtream-dialog-2.0x-ifylld.png` | tv | 2,0× | Alla tre fält ifyllda |
| `tv-xtream-dialog-2.0x-knappar.png` | tv | 2,0× | Cancel/Save/Connect synliga, fokus på Cancel |
| `tv-xtream-dialog-2.0x-save-fokus.png` | tv | 2,0× | Fokus på Save (DPAD höger) |
| `tv-xtream-dialog-2.0x-connect-fokus.png` | tv | 2,0× | Fokus på Connect |
| `tv-xtream-dialog-1.5x-med-ime.png` | tv | 1,5× | Dialogen direkt efter öppning, med tangentbordet uppe (IME-läget, 12.9.2) |
| `tv-xtream-dialog-1.5x-utan-ime.png` | tv | 1,5× | Rubrik, alla fyra fältetiketter och Cancel/Save/Connect utan tangentbord |
| `tv-xtream-dialog-1.5x-ifylld.png` | tv | 1,5× | Alla fyra fält ifyllda: `qa15`, `http://10.0.2.2:8089`, `save15`, `••••••` |
| `tv-xtream-dialog-1.5x-cancel-fokus.png` | tv | 1,5× | DPAD-fokus på Cancel |
| `tv-xtream-dialog-1.5x-save-fokus.png` | tv | 1,5× | DPAD-fokus på Save (vit ring) |
| `tv-xtream-dialog-1.5x-connect-fokus.png` | tv | 1,5× | DPAD-fokus på Connect (vit ring) |
| `tv-xtream-dialog-1.5x-efter-save.png` | tv | 1,5× | Efter DPAD-enter på Save: dialogen stängd, profilväljaren synlig |
| `tv-xtream-1.5x-profil-lista-efter-save.png` | tv | 1,5× | Profilväljaren med den nya profilen `qa15` (`save15 · http://10.0.2.2:8089`) |
| `tv-xtream-dialog-1.5x-connect-ifylld.png` | tv | 1,5× | Andra omgången ifylld för Connect: `conn15` / `connect15` |
| `tv-xtream-dialog-1.5x-efter-connect-*.png` | tv | 1,5× | Tillståndet direkt efter DPAD-enter på Connect (fokus flyttat, tangentbord uppe) |
| `tv-xtream-dialog-1.5x-connect-resultat.png` | tv | 1,5× | **Connect-resultatet:** statusraden "Connected: Active account · connections 0/1 · valid until 2100-01-01 00:00 · format: m3u8, ts" |
| `tv-xtream-dialog-1.5x-connect-valideringsfel.png` | tv | 1,5× | Kontrollfall: Connect med tom server/username visar fältfel och behåller profilnamnet |
| `mobil-home-1.0x-staende.png` | phone | 1,0× | Mobil hem i stående med bottennav (1×-referens) |
| `mobil-nav-2.0x-liggande.png` | phone | 2,0× | Bottennav i liggande vid 2×, alla fem etiketter |
| `mobil-seriedetalj-2.0x-staende.png` | phone | 2,0× | Seriedetalj med riktiga avsnitt, stående |
| `mobil-seriedetalj-2.0x-liggande.png` | phone | 2,0× | Samma vy i liggande |

## Xtream-dialogen vid 1,5× – vad som prövades

Textskala 1,5 på `emulator-5556`, appens profilväljare → "Add Xtream Codes".

| Moment | Metod | Resultat |
| --- | --- | --- |
| Rubrik | uiautomator + bild | `Add Xtream Codes` synlig och fäst överst, även när fälten scrollats |
| Fältens etiketter | uiautomator | `PROFILE NAME (OPTIONAL)`, `SERVER ADDRESS (HTTP://SERVER:PORT)`, `USERNAME`, `PASSWORD` – alla fyra synliga utan tangentbord |
| Fält nåbara med DPAD | `input keyevent DPAD_UP/DOWN` + fokusdump per steg | fält 2 (server) har fokus när dialogen öppnas; DOWN → fält 3 `[134,494][1787,590]`; DOWN → fält 4 `[134,593][1787,689]`; UP → fält 3 → fält 2 → fält 1 `[134,278][1787,374]`. Alla fyra nås med DPAD |
| Fälten fyllbara | `input text` per fokuserat fält | `qa15`, `http://10.0.2.2:8089`, `save15`, `••••••` (lösenordet maskerat, 6 tecken) |
| Knappar synliga utan tangentbord | uiautomator | Cancel `[1095,889][1322,989]`, Save `[1346,889][1533,989]`, Connect `[1557,889][1815,989]` |
| DPAD-fokus på knapparna | DOWN från fält 4 → "Show password" `[1469,763][1823,864]`, DOWN → Cancel `[1089,887][1328,992]`, RIGHT → Save `[1341,887][1538,992]`, RIGHT → Connect `[1551,887][1821,992]` | fokusmarkering (2 dp vit ring) syns på alla tre i bilderna |
| **Save** | DPAD-enter på Save | dialogen stängdes och profilen `qa15` skapades: `save15 · http://10.0.2.2:8089` (2 profiler i listan efter) |
| **Connect** | DPAD-enter på Connect med `conn15` / `connect15` | anslutningen **lyckades**: statusraden visar mockserverns kontodata – `Connected: Active account · connections 0/1 · valid until 2100-01-01 00:00 · format: m3u8, ts` (mockens `status: Active`, `exp_date 4102444800` = 2100-01-01, `max_connections 1`, `allowed_output_formats m3u8, ts`). Inget felmeddelande |
| Connect, kontrollfall | Connect med tom server/username | fältfel `Enter a server address…` / `Enter a username.`, profilnamnet `zzz` behölls – dvs. valideringen sker före nätverksanropet |

Statusraden ligger under lösenordsfältet i den scrollande delen, så vid 1,5× måste den scrollas fram
(den syns i `tv-xtream-dialog-1.5x-connect-resultat.png`).

**Observation (ingen kodändring):** efter en lyckad Connect flyttades fokus till profilnamnsfältet,
tangentbordet öppnades och fältet visades tomt, medan server/användarnamn/lösenord behöll sina värden.
Fältet påverkar inte anslutningsresultatet och valideringsfallet ovan behåller namnet, så det ser ut som
en IME-sessionsfråga (samma område som 12.9.2). Den är dokumenterad, inte åtgärdad.

**IME-förbehåll:** så länge det stora TV-tangentbordet ligger uppe äter det DPAD, så UP/DOWN flyttar
ingen fokus; varje steg ovan gjordes därför efter att tangentbordet dolts med BACK (endast när
`dumpsys input_method` visade `mWindowVisible=true`, annars stängs dialogen). Detta är precis det som
12.9.2 ska lösa och IME-beteendet är orört.

## Guidefelet vid 2× – bilden från slutbygget

`tv-guide-fel-2.0x-slutbygge-sista-raden-fokus.png`, tagen på bygge B:

1. Guidepanelen öppnad via rälsen, guiden fallerade (`xmltv.php` → HTTP 404 i mocken).
2. Förklaringen scrollad med svep tills den slutade röra sig (två svep utan ändring = scrolländen):
   första textraden flyttades `y 351 → 259`, hinten `y 788 → 570`, sista raden `programs.` synlig.
3. Fokus satt med DPAD (rälsen → RIGHT → guidehuvudet → DOWN) på "Try again"
   `[879,880][1206,995]`, fokusringen synlig i bilden; knappen ligger kvar på `[925,905][1160,970]`.

Mätvärden för "Try again" (uiautomator, samma bygge):

| Skala | Bounds (px) |
| --- | --- |
| 1,0× | `[982,773][1102,806]` |
| 1,5× | `[948,869][1136,921]` |
| 2,0×, fokuserad | `[879,880][1206,995]` (ringens yta), text `[925,905][1160,970]` |

## Hjälpskript

`tools/focus.py <enhet> [focused|fields|all]` skriver ut fokuserad nod och EditText/Button-noder ur
uiautomator-trädet. `tools/xtream15.py` styr 1,5×-genomgången (fältnavigering, ifyllning, knappfokus)
och döljer tangentbordet bara när det faktiskt visas. Skripten är testverktyg, inte produktionskod.

## Återställda emulatorvärden (kontrollerade efter test)

| Enhet | font_scale | user_rotation | accelerometer_rotation | wm size | wm density |
| --- | --- | --- | --- | --- | --- |
| `emulator-5556` | 1.0 | 0 | 1 | 1920×1080 | 320 |
| `emulator-5554` | 1.0 | 0 | 1 | 1080×2340 | 440 |

TV-tangentborden (`LatinIME`, `LeanbackImeService`) är åter aktiverade och
`show_ime_with_hard_keyboard` är tillbaka på 1. Appen är force-stoppad på båda enheterna. Testprofilen
`qa15` (mock-inloggning `save15`/`save15`) ligger kvar i TV-emulatorn vid sidan av `Xtream · tvtest`.
