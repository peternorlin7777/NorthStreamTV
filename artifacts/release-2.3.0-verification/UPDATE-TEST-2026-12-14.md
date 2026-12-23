# Uppdateringstest 2.2.3 → 2.3.0 (2026-12-14)

Miljö: AVD `phone`, Android 11 (API 31), google_apis x86_64, adb root, mockpanel `http://10.0.2.2:8091`
(konto `tvtest`, 14 kanaler / 12 filmer / 6 serier).

## Steg

1. Ren baseline: `adb uninstall com.northstream.tv` (AVD:n hade en äldre 2.3.0-installation).
2. `adb install release/NorthStreamTV-2.2.3.apk` → `Success`, versionCode 10 / 2.2.3.
3. Testdata skrevs som root i `/data/data/com.northstream.tv/shared_prefs/` med appens uid och
   `restorecon`, innan första start:
   - `northstream_sources.xml`: en Xtream-profil `qa` / "Testpanel", `http://10.0.2.2:8091`, `tvtest`.
   - `northstream_favorites.xml`: `favorites_qa` = `live:qa_101`, `live:qa_103`,
     `vod:vod_501`, `group:live|Nyheter`.
   - `northstream_catalogs.xml`: `refresh_interval_hours=24`, `live_sort=TITLE_ASC`.
4. Start av 2.2.3: profilen laddades, katalogerna hämtades (14/12/6), lösenordet migrerades av
   2.2.3 själv till `encryptedPassword` (`v1:…`). Två kanaler visade "Remove favorite".
5. Hashar före uppgradering:
   - `northstream_catalogs.xml` `06e956ad…81b33`
   - `northstream_favorites.xml` `9affc2a2…49950`
   - `northstream_sources.xml` `6ef5063e…bad78`
6. `adb install -r app/build/outputs/apk/debug/app-debug.apk` → `Success`, versionCode 11 / 2.3.0.
   Ingen avinstallation, ingen signaturkonflikt, ingen begäran om ominstallation.
7. Start av 2.3.0 (cold start 2,2 s): inga krascher i `logcat -b crash`.

## Resultat efter uppgradering

| Data | Bevis |
| --- | --- |
| Alla tre prefs-filer | Byte-identiska hashar före/efter (se ovan) |
| IPTV-profil | "Testpanel", 14 kanaler · 12 filmer · 6 serier; `encryptedPassword` dekrypteras |
| Favoritkanaler | Nyhetskanalen + Lokalnytt, fyllda stjärnor, "Remove favorite" |
| Favoritgrupp | Nyheter, "Remove group from favorites" |
| Favoritfilm | "Norrsken över fjällen" (`vod:vod_501`), fylld stjärna, "★ Favorite" |
| Inställningar | `northstream_catalogs.xml` oförändrad (24 h, TITLE_ASC) |
| Cache | Format 2 → 3 migrerad: `#northstream	3	…	0	12	…` (komplett, ingen `.v2`-backup kvar) |

## Fortsätt titta

2.2.3 saknar funktionen, så inget sådant data fanns att bevara. I 2.3.0:

- Film startad: `positionMs 8907`, `durationMs 400000` skrivet till `continue_qa`.
- Efter back: "▶ Continue from 00:19", "Continue watching · 00:19 watched of 06:40".
- Efter `force-stop` + omstart: Home visar "Continue watching" med filmen, `positionMs 19179` kvar.

## Bevisfiler

- `30-phone-update-home.png` – Home efter omstart (Fortsätt titta + favoritkanaler).
- `31-phone-update-movies.png` – Movies med favoritmarkerad film.
