# Fas 12.9.1 – underlag (stor text och dialoger)

Skrivskyddat testunderlag. Ingen versionsändring, ingen APK publicerad, ingen commit/push.
Bygget som installerades på emulatorerna är ett lokalt `debug`-bygge av arbetskopian
(`versionCode 10`, `versionName 2.2.3`, samma delade signeringsnyckel som 2.2.3).

## Emulatorer

| Enhet | AVD | Upplösning | Densitet | API |
| --- | --- | --- | --- | --- |
| `emulator-5556` | `tv` | 1920×1080 | 320 dpi | 31 |
| `emulator-5554` | `phone` | 1080×2340 | 440 dpi | 31 |

Alla bilder är fullskärmsdumpar från emulatorn (`adb exec-out screencap`). Ingen fysisk
TV, mobil eller surfplatta användes. Textskalorna är simulerade med
`settings put system font_scale` (1.0 / 1.5 / 2.0).

## Skärmbilder

| Fil | Enhet | Textskala | Visar |
| --- | --- | --- | --- |
| `tv-guide-fel-1.0x.png` | tv | 1,0× | Guide-felet (P2) vid normal text: kortet ryms, "Try again" synlig |
| `tv-guide-fel-1.5x.png` | tv | 1,5× | Samma läge vid 1,5×; "Try again" kvar i kortet |
| `tv-guide-fel-2.0x.png` | tv | 2,0× | Samma läge vid 2×; förklaringen scrollar, åtgärdsraden sitter kvar |
| `tv-guide-fel-2.0x-after-retry.png` | tv | 2,0× | Efter tryck på "Try again" – åtgärden är klickbar och laddar om |
| `tv-2.0x-radera-profil.png` | tv | 2,0× | Profilraderingens bekräftelsedialog (P6) med Cancel/Delete synliga |
| `tv-2.0x-xtream-dialog.png` | tv | 2,0× | Xtream-dialogen (P6): titel, fält, Cancel/Save/Connect synliga |
| `mobil-1.0x-home.png` | phone | 1,0× | Referens: bottennavigationen vid normal text |
| `mobil-2.0x-home.png` | phone | 2,0× | Bottennavigationen vid 2× – etiketterna radbryts i stället för att klippas |
| `mobil-1.5x-seriedetalj.png` | phone | 1,5× | Seriedetaljens tomläge (P6/P7), stående |
| `mobil-2.0x-seriedetalj.png` | phone | 2,0× | Seriedetaljens tomläge vid 2×, stående; "Play the first episode" och "0 seasons" i sin helhet |
| `mobil-2.0x-seriedetalj-liggande.png` | phone | 2,0× | Samma vy i liggande läge |

## Mätvärden från uiautomator (guide-felet, TV)

| Textskala | "Try again" bounds (px) | Skärm |
| --- | --- | --- |
| 1,0× | `[982,773][1102,806]` | 1920×1080 |
| 1,5× | `[948,869][1136,921]` | 1920×1080 |
| 2,0× | `[931,907][1154,968]` | 1920×1080 |

## Återställda emulatorvärden (kontrollerade efter test)

| Enhet | font_scale | user_rotation | accelerometer_rotation | wm size | wm density |
| --- | --- | --- | --- | --- | --- |
| `emulator-5556` | 1.0 | 0 | 1 | 1920×1080 | 320 |
| `emulator-5554` | 1.0 | 0 | 1 | 1080×2340 | 440 |
